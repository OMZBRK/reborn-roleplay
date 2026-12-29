//! Orchestrateur du flow Microsoft -> Reborn.
//!
//! Commandes principales côté frontend :
//! - `auth_login_microsoft` : flow OAuth interactif complet
//! - `auth_resume_session`  : tente de réauthentifier au boot via les
//!   tokens stockés (refresh MS + refresh API)
//! - `auth_logout`          : révoque la session API + supprime les
//!   tokens locaux
//!
//! Aucun jeton (MS, Reborn, Minecraft) ne traverse l'IPC ni n'apparaît dans
//! les logs : ils vivent dans le keyring et en mémoire Rust uniquement.

mod error;
mod microsoft;
mod minecraft;
mod xbox;

pub use error::{AuthError, AuthResult};

use serde::Serialize;
use std::future::Future;
use std::time::{Duration, Instant};
use tauri::{AppHandle, Runtime, State};
use tauri_plugin_opener::OpenerExt;

use crate::api::{ApiClient, ApiUser, AuthResponse};
use crate::journal;
use crate::launcher::clock::Repere;
use crate::storage::secrets::{SecretKey, StorageError};
use crate::storage::SecretStore;

/// Écriture keyring non bloquante (slots du carousel, rotation de refresh) :
/// un échec ne doit pas casser la connexion en cours, mais on le trace.
fn warn_on_store_error(result: Result<(), StorageError>) {
    if let Err(e) = result {
        tracing::warn!("{e}");
    }
}

// 60s : timeout TOTAL de requete pour les calls API/OAuth (payloads petits,
// reponse rapide). NE PAS reutiliser ce client pour telecharger des
// fichiers : `.timeout()` borne la requete entiere *corps compris*, donc un
// gros jar (mcef, ReplayMod...) qui depasse 60s avorte systematiquement.
const DEFAULT_HTTP_TIMEOUT: std::time::Duration = std::time::Duration::from_secs(60);
/// Connexion seule à Microsoft, Xbox ou Mojang : au-delà, l'hôte est injoignable.
const DEFAULT_CONNECT_TIMEOUT: std::time::Duration = std::time::Duration::from_secs(10);
/// Reprise de session par Microsoft, les cinq échanges compris (2 à 5 s d'habitude).
const REPRISE_MICROSOFT_TIMEOUT: std::time::Duration = std::time::Duration::from_secs(30);

// Client de telechargement : PAS de timeout total (un fichier peut
// legitimement prendre plusieurs minutes sur une connexion lente). On borne
// uniquement :
//   - la connexion (`connect_timeout`) : detecte un hote injoignable,
//   - chaque lecture (`read_timeout`) : detecte une socket morte / stall
//     (aucun octet recu pendant ce delai) sans plafonner la duree totale.
// Resultat : les gros fichiers passent, les vraies connexions mortes sont
// coupees rapidement.
const DOWNLOAD_CONNECT_TIMEOUT: std::time::Duration = std::time::Duration::from_secs(30);
const DOWNLOAD_READ_TIMEOUT: std::time::Duration = std::time::Duration::from_secs(60);

/// Session renvoyée au frontend. L'access token API n'y figure PAS (cf
/// PLAN §3.1) : il reste dans le keyring et chaque commande le relit.
#[derive(Debug, Clone, Serialize)]
pub struct AuthSession {
    pub user: ApiUser,
}

/// State injecte dans Tauri — porte l'HTTP client + le store de secrets.
pub struct AuthState {
    pub http: reqwest::Client,
    /// Client dedie au telechargement de fichiers (manifest mods + assets/
    /// libraries/JRE du jeu). Sans timeout total, avec connect+read timeouts
    /// — cf [`DOWNLOAD_CONNECT_TIMEOUT`] / [`DOWNLOAD_READ_TIMEOUT`].
    pub download_http: reqwest::Client,
    pub api: ApiClient,
    pub store: SecretStore,
    /// Cache du dernier user authentifie. Necessaire pour construire le
    /// LaunchConfig (uuid + pseudo) sans recoupler launcher::game a la
    /// chaine API.
    pub user: tokio::sync::Mutex<Option<ApiUser>>,
    /// Cache memoire du Minecraft access token (Mojang sessionserver).
    /// Pas persiste : duree de vie courte (~24h) et `ensure_mc_token` sait
    /// le regenerer a la volee via le refresh token MS du keyring.
    mc_access_token: tokio::sync::Mutex<Option<CachedMcToken>>,
}

/// Durée de vie annoncée par Mojang quand `expires_in` manque (24 h).
const MC_TOKEN_DEFAULT_TTL: Duration = Duration::from_secs(24 * 3600);
/// Marge avant l'expiration : un jeton ne doit pas expirer en pleine partie
/// (ni pendant la préparation du lancement).
const MC_TOKEN_MARGIN: Duration = Duration::from_secs(3600);

/// Jeton Minecraft en cache, daté et rattaché au compte qui l'a obtenu.
struct CachedMcToken {
    token: String,
    /// UUID Minecraft du propriétaire (sans tirets, minuscules) : un jeton
    /// d'un autre compte (changement de compte) n'est jamais réutilisé.
    owner: String,
    obtenu: Repere,
    /// Au-delà, le jeton est considéré expiré et regénéré.
    duree: Duration,
}

impl CachedMcToken {
    fn new(token: String, owner: &str, expires_in: Option<u64>) -> Self {
        let ttl = expires_in
            .filter(|s| *s > 0)
            .map(Duration::from_secs)
            .unwrap_or(MC_TOKEN_DEFAULT_TTL);
        // Marge d'1 h, sans jamais descendre sous la moitié de la durée
        // annoncée (jeton exceptionnellement court).
        let duree = ttl.saturating_sub(MC_TOKEN_MARGIN).max(ttl / 2);
        Self {
            token,
            owner: normalize_uuid(owner),
            obtenu: Repere::maintenant(),
            duree,
        }
    }

    fn usable_for(&self, owner: &str) -> bool {
        self.usable_a(owner, &Repere::maintenant())
    }

    fn usable_a(&self, owner: &str, moment: &Repere) -> bool {
        self.owner == normalize_uuid(owner) && self.obtenu.ecoule_a(moment) < self.duree
    }
}

/// UUID comparable : sans tirets, minuscules (l'API et Mojang n'utilisent
/// pas la même forme).
fn normalize_uuid(uuid: &str) -> String {
    uuid.chars()
        .filter(|c| *c != '-')
        .map(|c| c.to_ascii_lowercase())
        .collect()
}

impl AuthState {
    pub fn new() -> Self {
        let http = reqwest::Client::builder()
            .user_agent(format!("RebornLauncher/{}", env!("CARGO_PKG_VERSION")))
            .timeout(DEFAULT_HTTP_TIMEOUT)
            .connect_timeout(DEFAULT_CONNECT_TIMEOUT)
            .build()
            .expect("reqwest client doit pouvoir s'initialiser");
        let download_http = reqwest::Client::builder()
            .user_agent(format!("RebornLauncher/{}", env!("CARGO_PKG_VERSION")))
            .connect_timeout(DOWNLOAD_CONNECT_TIMEOUT)
            .read_timeout(DOWNLOAD_READ_TIMEOUT)
            .build()
            .expect("reqwest download client doit pouvoir s'initialiser");
        Self {
            http,
            download_http,
            api: ApiClient::new(),
            store: SecretStore::new(),
            user: tokio::sync::Mutex::new(None),
            mc_access_token: tokio::sync::Mutex::new(None),
        }
    }

    pub async fn set_user(&self, user: Option<ApiUser>) {
        if let Some(user) = &user {
            taire_le_compte(user);
        }
        let mut lock = self.user.lock().await;
        *lock = user;
    }

    pub async fn current_user(&self) -> Option<ApiUser> {
        self.user.lock().await.clone()
    }

    /// Met en cache le jeton Minecraft de `owner` (UUID Minecraft), daté
    /// d'après `expires_in` (cf [`CachedMcToken`]).
    async fn cache_mc_token(&self, auth: &minecraft::MinecraftAuth, owner: &str) {
        *self.mc_access_token.lock().await = Some(CachedMcToken::new(
            auth.access_token.clone(),
            owner,
            auth.expires_in,
        ));
    }

    async fn clear_mc_token(&self) {
        *self.mc_access_token.lock().await = None;
    }

    /// Retourne un access token Minecraft valide pour le compte connecté, ou
    /// `None` si ce compte n'a pas de refresh MS stocké (typiquement :
    /// dev-login).
    ///
    /// Stratégie : le cache mémoire s'il appartient au compte connecté et
    /// n'approche pas de son expiration (~24 h chez Mojang, le launcher peut
    /// rester ouvert plus longtemps), sinon un refresh complet de la chaîne
    /// MS → XBL → XSTS → login_with_xbox via le refresh token persisté (celui
    /// du compte, puis le slot global). C'est aussi ce qui couvre le « boot
    /// via Reborn JWT refresh » et le changement de compte du carrousel, où
    /// `finalize_login` n'a pas tourné.
    pub async fn ensure_mc_token(&self) -> AuthResult<Option<String>> {
        let owner = self
            .current_user()
            .await
            .map(|u| u.minecraft_uuid)
            .unwrap_or_default();
        if let Some(cached) = self.mc_access_token.lock().await.as_ref() {
            if cached.usable_for(&owner) {
                return Ok(Some(cached.token.clone()));
            }
            tracing::info!("jeton Minecraft en cache expiré ou d'un autre compte : regénération");
        }

        let per_account = if owner.is_empty() {
            None
        } else {
            self.store.get_ms_refresh_token_for(&owner)?
        };
        let ms_refresh = match per_account {
            Some(token) => token,
            None => match self.store.get(SecretKey::MicrosoftRefresh)? {
                Some(token) => token,
                None => return Ok(None),
            },
        };
        let client_id = ms_client_id()?;
        let ms_tokens = microsoft::refresh_tokens(&self.http, &client_id, &ms_refresh).await?;

        // Microsoft fait tourner le refresh token : persiste le nouveau
        // (slot du compte + slot global de la session courante). Tout de
        // suite : un service Xbox trop lent ensuite ne doit pas le perdre.
        if let Some(new_refresh) = ms_tokens.refresh_token.as_deref() {
            warn_on_store_error(self.store.set(SecretKey::MicrosoftRefresh, new_refresh));
            if !owner.is_empty() {
                warn_on_store_error(self.store.set_ms_refresh_token_for(&owner, new_refresh));
            }
        }

        let xbl_token = xbox::authenticate_xbl(&self.http, &ms_tokens.access_token).await?;
        let xsts = xbox::authorize_xsts(&self.http, &xbl_token).await?;
        let mc_auth = minecraft::login_with_xbox(&self.http, &xsts.user_hash, &xsts.token).await?;

        self.cache_mc_token(&mc_auth, &owner).await;
        Ok(Some(mc_auth.access_token))
    }

    /// Prépare un compte ALT (2e instance dev, staff-only) SANS toucher la
    /// session courante : ne modifie ni `self.user`, ni `self.mc_access_token`,
    /// ni les slots keyring legacy — uniquement les slots per-uuid (refresh
    /// roté). Renvoie de quoi lancer une 2e instance : profil MC + JWT Reborn
    /// (pour le play-token) + access token Minecraft (pour Mojang session).
    ///
    /// Le compte doit avoir des tokens sauvegardés (carousel) : refresh Reborn
    /// per-uuid ET refresh MS per-uuid. Sinon `NoStoredCredentials`.
    pub async fn prepare_alt_account(&self, uuid: &str) -> AuthResult<AltAccountLaunch> {
        // 1) Access token Minecraft via la chaîne MS per-uuid (non-mutating :
        //    on n'appelle PAS cache_mc_token, qui écraserait le token courant).
        let ms_refresh = self
            .store
            .get_ms_refresh_token_for(uuid)?
            .ok_or(AuthError::NoStoredCredentials)?;
        let client_id = ms_client_id()?;
        let ms_tokens = microsoft::refresh_tokens(&self.http, &client_id, &ms_refresh).await?;
        // Tout de suite, comme dans `ensure_mc_token` : un service Xbox trop
        // lent ensuite ne doit pas perdre le nouveau jeton.
        if let Some(new_refresh) = ms_tokens.refresh_token.as_deref() {
            warn_on_store_error(self.store.set_ms_refresh_token_for(uuid, new_refresh));
        }
        let xbl_token = xbox::authenticate_xbl(&self.http, &ms_tokens.access_token).await?;
        let xsts = xbox::authorize_xsts(&self.http, &xbl_token).await?;
        let mc_auth = minecraft::login_with_xbox(&self.http, &xsts.user_hash, &xsts.token).await?;

        // 2) Échange le MC token contre un JWT Reborn FRAIS via /auth/login
        //    (comme finalize_login) plutôt que via le refresh Reborn per-uuid,
        //    qui peut être périmé/déjà consommé (→ 401). Toujours non-mutating :
        //    on ne touche NI self.user, NI self.mc_access_token, NI les slots
        //    legacy — seulement les slots keyring per-uuid (refresh rotés).
        let api_resp = self
            .api
            .login(&mc_auth.access_token)
            .await
            .map_err(AuthError::reborn_login)?;

        taire_le_compte(&api_resp.user);
        let acct_uuid = api_resp.user.minecraft_uuid.clone();
        // Le sélecteur peut avoir enregistré ce compte sous une autre écriture
        // de l'UUID (avec ou sans tirets) : le slot de l'API suit aussi.
        if let Some(new_refresh) = ms_tokens
            .refresh_token
            .as_deref()
            .filter(|_| acct_uuid != uuid)
        {
            warn_on_store_error(self.store.set_ms_refresh_token_for(&acct_uuid, new_refresh));
        }
        warn_on_store_error(
            self.store
                .set_reborn_refresh_token_for(&acct_uuid, &api_resp.refresh_token),
        );

        Ok(AltAccountLaunch {
            user: api_resp.user,
            reborn_jwt: api_resp.access_token,
            mc_access_token: mc_auth.access_token,
        })
    }
}

/// Le journal, que le joueur nous envoie, ne porte pas son nom (les UUID y sont
/// reconnus à leur forme).
fn taire_le_compte(user: &ApiUser) {
    let discord = user.discord.as_ref().map(|d| d.username.as_str());
    for nom in [
        Some(user.minecraft_username.as_str()),
        user.display_name.as_deref(),
        discord,
    ] {
        journal::taire(nom.unwrap_or_default(), "<pseudo>");
    }
}

/// Données prêtes-à-lancer d'un compte ALT (cf `prepare_alt_account`).
pub struct AltAccountLaunch {
    pub user: ApiUser,
    pub reborn_jwt: String,
    pub mc_access_token: String,
}

impl Default for AuthState {
    fn default() -> Self {
        Self::new()
    }
}

/// Priorité : env runtime > compile-time `MS_CLIENT_ID_BUILD` (baké
/// par le maintainer pour les builds release distribués). Sans aucune
/// des deux : erreur user-friendly.
fn ms_client_id() -> AuthResult<String> {
    if let Ok(v) = std::env::var("MS_CLIENT_ID") {
        return Ok(v);
    }
    if let Some(v) = option_env!("MS_CLIENT_ID_BUILD") {
        if !v.is_empty() {
            return Ok(v.to_string());
        }
    }
    Err(AuthError::Config(
        "identifiant d'application Microsoft absent (MS_CLIENT_ID) : ce launcher a été compilé sans MS_CLIENT_ID_BUILD. Contacte le staff.".into(),
    ))
}

/// Phase 1 (PKCE + URL) -> ouvre dans le navigateur -> attend callback ->
/// echange code -> chaine XBL/XSTS/MC -> profil MC -> /auth/login API ->
/// stocke les refresh tokens.
async fn run_full_login(
    state: &AuthState,
    app: &AppHandle<impl Runtime>,
) -> AuthResult<AuthSession> {
    let client_id = ms_client_id()?;
    tracing::info!(
        "lancement OAuth avec client_id prefix={}",
        client_id.chars().take(8).collect::<String>()
    );
    let req = microsoft::build_authorize_url(&client_id)?;

    // Ouvre l'URL d'autorisation dans le navigateur systeme.
    app.opener()
        .open_url(&req.url, None::<String>)
        .map_err(|e| AuthError::Browser(e.to_string()))?;
    tracing::info!("MS authorize URL ouverte, attente du callback…");

    let code = match microsoft::wait_for_code(&req.state).await {
        Ok(c) => {
            tracing::info!("callback reçu, code de longueur {}", c.len());
            c
        }
        Err(e) => {
            tracing::warn!("callback échoué : {e}");
            return Err(e);
        }
    };

    let ms_tokens =
        match microsoft::exchange_code(&state.http, &client_id, &code, &req.verifier).await {
            Ok(t) => {
                tracing::info!(
                    "MS tokens obtenus (refresh_token={})",
                    t.refresh_token.is_some()
                );
                t
            }
            Err(e) => {
                tracing::warn!("exchange_code échoué : {e}");
                return Err(e);
            }
        };

    finalize_login(state, ms_tokens).await
}

/// Un échange de la connexion : sa durée au journal, ou la cause de son échec.
async fn chronometrer<T>(
    etape: &str,
    echange: impl Future<Output = AuthResult<T>>,
) -> AuthResult<T> {
    let debut = Instant::now();
    let resultat = echange.await;
    match &resultat {
        Ok(_) => journal::duree(etape, debut),
        Err(e) => tracing::warn!(
            "{etape} : échec après {} ms : {e}",
            debut.elapsed().as_millis()
        ),
    }
    resultat
}

/// Reprend la chaine apres un refresh MS deja effectue (boot) ou apres
/// l'echange du code (login interactif).
async fn finalize_login(
    state: &AuthState,
    ms: microsoft::MicrosoftTokens,
) -> AuthResult<AuthSession> {
    let xbl_token = chronometrer(
        "connexion.xbox",
        xbox::authenticate_xbl(&state.http, &ms.access_token),
    )
    .await?;
    let xsts = chronometrer(
        "connexion.xsts",
        xbox::authorize_xsts(&state.http, &xbl_token),
    )
    .await?;
    let mc_auth = chronometrer(
        "connexion.minecraft",
        minecraft::login_with_xbox(&state.http, &xsts.user_hash, &xsts.token),
    )
    .await?;
    let profile = chronometrer(
        "connexion.profil",
        minecraft::fetch_profile(&state.http, &mc_auth.access_token),
    )
    .await?;

    // Cache memoire du MC access token — consomme par launcher::game pour le
    // --accessToken passe a la JVM. Sans ca, le serveur reject avec
    // "Invalid session" car le client se presente avec un token bidon.
    state.cache_mc_token(&mc_auth, &profile.id).await;

    // Echange contre un JWT Reborn — l'API revalide elle-meme le token
    // contre /minecraft/profile et cree/maj l'utilisateur.
    let api_resp = chronometrer("connexion.reborn", async {
        state
            .api
            .login(&mc_auth.access_token)
            .await
            .map_err(AuthError::reborn_login)
    })
    .await?;

    // Persiste les refresh tokens dans le keyring.
    //
    // Double-ecriture : slots legacy (clef unique globale, preserve la
    // session des staffs deja en beta + utilise par try_resume) ET slots
    // per-uuid (necessaires au switch silencieux du carousel — sans eux on
    // ne saurait pas distinguer plusieurs comptes).
    let uuid = api_resp.user.minecraft_uuid.as_str();
    if let Some(refresh) = ms.refresh_token.as_deref() {
        state.store.set(SecretKey::MicrosoftRefresh, refresh)?;
        state.store.set_ms_refresh_token_for(uuid, refresh)?;
    }
    state
        .store
        .set(SecretKey::RebornRefreshToken, &api_resp.refresh_token)?;
    state
        .store
        .set_reborn_refresh_token_for(uuid, &api_resp.refresh_token)?;
    state
        .store
        .set(SecretKey::RebornAccessToken, &api_resp.access_token)?;

    state.set_user(Some(api_resp.user.clone())).await;

    Ok(AuthSession {
        user: api_resp.user,
    })
}

/// À l'ouverture, 400 et 403 aussi, par prudence : la connexion complète dira
/// la vraie raison.
const REFUS_A_LA_REPRISE: &[u16] = &[400, 401, 403];

/// Prolonge la session auprès de l'API. `None` : l'API refuse ce jeton (un des
/// codes de `refus`), seul cas où il faut repasser par Microsoft. Une panne
/// (réseau, 5xx, 429) est une erreur : la session n'est pas en cause, et cinq
/// échanges avec Microsoft finiraient devant la même API muette.
async fn prolonger(
    api: &ApiClient,
    jeton: &str,
    refus: &[u16],
) -> AuthResult<Option<AuthResponse>> {
    match api.refresh(jeton).await {
        Ok(reponse) => Ok(Some(reponse)),
        Err(e) if e.status().is_some_and(|code| refus.contains(&code)) => {
            tracing::info!("session refusée par l'API : {e}");
            Ok(None)
        }
        Err(e) => Err(AuthError::reborn_api(e)),
    }
}

/// Range les jetons d'une session prolongée. L'ancien jeton vient d'être
/// consommé : le slot du carousel doit suivre, sinon revenir à ce compte le
/// rejouerait, et l'API fermerait la session.
async fn garder_session(state: &AuthState, reponse: AuthResponse) -> AuthResult<ApiUser> {
    let AuthResponse {
        access_token,
        refresh_token,
        user,
    } = reponse;
    state
        .store
        .set(SecretKey::RebornAccessToken, &access_token)?;
    state
        .store
        .set(SecretKey::RebornRefreshToken, &refresh_token)?;
    warn_on_store_error(
        state
            .store
            .set_reborn_refresh_token_for(&user.minecraft_uuid, &refresh_token),
    );
    state.set_user(Some(user.clone())).await;
    Ok(user)
}

/// Tente de reprendre une session existante (boot du launcher).
/// Strategie :
/// 1. Si on a un refresh API stocke -> /auth/refresh (chemin rapide). Une API
///    en panne arrete la tout, sans toucher aux jetons (cf [`prolonger`]).
/// 2. Sinon, si on a un refresh MS -> rejoue le flow MS sans UI.
/// 3. Sinon -> retourne `None` (le frontend affiche `/login`).
async fn try_resume(state: &AuthState) -> AuthResult<Option<AuthSession>> {
    if let Some(jeton) = state.store.get(SecretKey::RebornRefreshToken)? {
        if let Some(reponse) = prolonger(&state.api, &jeton, REFUS_A_LA_REPRISE).await? {
            let user = garder_session(state, reponse).await?;
            return Ok(Some(AuthSession { user }));
        }
    }

    if let Some(ms_refresh) = state.store.get(SecretKey::MicrosoftRefresh)? {
        let client_id = ms_client_id()?;
        let par_microsoft = async {
            let ms_tokens = chronometrer(
                "connexion.microsoft",
                microsoft::refresh_tokens(&state.http, &client_id, &ms_refresh),
            )
            .await?;
            // Tout de suite : si Xbox ou Mojang ne répond pas, le délai coupe
            // la suite, et le jeton que Microsoft vient de rendre serait perdu.
            if let Some(nouveau) = &ms_tokens.refresh_token {
                warn_on_store_error(state.store.set(SecretKey::MicrosoftRefresh, nouveau));
            }
            finalize_login(state, ms_tokens).await
        };
        return tokio::time::timeout(REPRISE_MICROSOFT_TIMEOUT, par_microsoft)
            .await
            .unwrap_or_else(|_| {
                Err(AuthError::Timeout(
                    "la reconnexion par Microsoft prend plus de 30 secondes. Vérifie ta connexion Internet puis réessaie.".into(),
                ))
            })
            .map(Some);
    }

    Ok(None)
}

// ──────────────────────────────────────────────────────
//  Tauri commands
// ──────────────────────────────────────────────────────

#[tauri::command]
pub async fn auth_login_microsoft<R: Runtime>(
    app: AppHandle<R>,
    state: State<'_, AuthState>,
) -> AuthResult<AuthSession> {
    run_full_login(state.inner(), &app).await
}

#[tauri::command]
pub async fn auth_resume_session(state: State<'_, AuthState>) -> AuthResult<Option<AuthSession>> {
    // Premier appel de la page : elle est chargée et s'exécute.
    static PAGE: std::sync::Once = std::sync::Once::new();
    PAGE.call_once(|| journal::ouverture("ouverture.page"));

    let _guard = REFRESH_LOCK.lock().await;
    let debut = Instant::now();
    let reprise = try_resume(state.inner()).await;
    match &reprise {
        Ok(Some(_)) => journal::duree("session", debut),
        Ok(None) => tracing::info!("aucune session à reprendre"),
        Err(e) => tracing::warn!(
            "session non reprise après {} ms : {e}",
            debut.elapsed().as_millis()
        ),
    }
    reprise
}

/// Serialise les refresh silencieux : le refresh token API tourne a chaque
/// appel, deux refresh concurrents avec le meme token feraient echouer le
/// second (token deja consomme).
static REFRESH_LOCK: tokio::sync::Mutex<()> = tokio::sync::Mutex::const_new(());

/// Keepalive de session : l'access token API vit 15 min (`JWT_ACCESS_TTL`)
/// et les commandes content/launcher le lisent tel quel dans le keyring.
/// Sans ce refresh periodique, tout appel API echoue en 401 apres 15 min
/// d'ouverture (mods optionnels qui disparaissent, patch notes vides...).
/// Le frontend l'appelle toutes les 10 min et au retour de focus.
///
/// Pas de fallback MS ici : si le refresh API est rejete, on remonte
/// l'erreur et le frontend laisse l'utilisateur en place (le prochain
/// boot repassera par `try_resume`).
///
/// Renvoie le user à jour : son grade peut avoir changé depuis la
/// connexion (whitelist acceptée pendant que le launcher est ouvert).
#[tauri::command]
pub async fn auth_refresh_access(state: State<'_, AuthState>) -> AuthResult<ApiUser> {
    let _guard = REFRESH_LOCK.lock().await;
    let inner = state.inner();
    let Some(token) = inner.store.get(SecretKey::RebornRefreshToken)? else {
        return Err(AuthError::NoStoredCredentials);
    };

    let resp = inner
        .api
        .refresh(&token)
        .await
        .map_err(AuthError::reborn_api)
        .inspect_err(|e| tracing::warn!("session non prolongée : {e}"))?;
    garder_session(inner, resp).await
}

/// Dev-only : login factice tant que MS_CLIENT_ID n'est pas approuvé.
/// En release build, retourne `Err(Config)` immédiatement (le binaire de
/// distribution n'expose donc pas ce chemin même s'il est câblé côté IPC).
#[tauri::command]
pub async fn auth_dev_login(
    state: State<'_, AuthState>,
    username: String,
) -> AuthResult<AuthSession> {
    if !cfg!(debug_assertions) {
        return Err(AuthError::Config(
            "la connexion de développement est désactivée dans cette version du launcher".into(),
        ));
    }

    let api_resp = state
        .api
        .dev_login(&username)
        .await
        .map_err(AuthError::reborn_api)?;

    state
        .store
        .set(SecretKey::RebornRefreshToken, &api_resp.refresh_token)?;
    state
        .store
        .set(SecretKey::RebornAccessToken, &api_resp.access_token)?;

    state.set_user(Some(api_resp.user.clone())).await;

    Ok(AuthSession {
        user: api_resp.user,
    })
}

/// "Switch silencieux" depuis le carousel : essaie de reconnecter le compte
/// identifie par son `minecraft_uuid` sans rouvrir la fenetre OAuth Microsoft.
///
/// Strategie (defensive, suit le contrat documente dans PLAN §7.2 etendu) :
///   1. Refresh JWT API per-uuid → si OK, persiste les nouveaux tokens et
///      retourne la session (chemin rapide, ~200ms).
///   2. Si l'API rejette (401) ou si on n'a pas de refresh API : essaie le
///      refresh MS per-uuid → chaine XBL/XSTS/MC → /v1/auth/login.
///   3. Sinon : retourne une erreur typee pour que le frontend declenche
///      l'OAuth interactif.
///
/// Erreurs typées consommées par le frontend :
///   - `NoStoredCredentials`     : aucun token trouvé pour cet UUID
///   - `StoredCredentialsExpired`: tokens révoqués côté MS (slots nettoyés)
///
/// Tout autre kind (`http`, `api`, `microsoft_response`, `internal`…) =
/// erreur réseau/serveur : le frontend doit afficher le message, PAS
/// basculer en OAuth automatiquement.
#[tauri::command]
pub async fn auth_login_with_saved_account(
    state: State<'_, AuthState>,
    uuid: String,
) -> AuthResult<AuthSession> {
    let inner = state.inner();

    // ── 1) Tentative refresh JWT API
    let api_refresh = inner.store.get_reborn_refresh_token_for(&uuid)?;

    if let Some(token) = api_refresh {
        // Réseau coupé, 5xx, 429… : on affiche l'erreur sans toucher aux
        // jetons ni rouvrir la fenêtre Microsoft.
        if let Some(reponse) = prolonger(&inner.api, &token, &[401]).await? {
            let user = garder_session(inner, reponse).await?;
            return Ok(AuthSession { user });
        }
    }

    // ── 2) Tentative refresh MS chain
    let ms_refresh = inner.store.get_ms_refresh_token_for(&uuid)?;

    let Some(ms_refresh) = ms_refresh else {
        return Err(AuthError::NoStoredCredentials);
    };

    let client_id = ms_client_id()?;
    match microsoft::refresh_tokens(&inner.http, &client_id, &ms_refresh).await {
        Ok(ms_tokens) => {
            if let Some(nouveau) = &ms_tokens.refresh_token {
                warn_on_store_error(inner.store.set_ms_refresh_token_for(&uuid, nouveau));
            }
            // finalize_login s'occupe de la double-ecriture (legacy + per-uuid)
            // a partir de l'UUID renvoye par l'API Reborn.
            finalize_login(inner, ms_tokens).await
        }
        Err(e) if e.is_revoked_grant() => {
            // MS a explicitement rejeté le refresh token (invalid_grant, etc.)
            // → tokens révoqués, on nettoie les slots per-uuid de ce compte
            // pour éviter que le carousel ré-essaie en boucle. La carte du
            // plugin-store reste (UX : l'utilisateur saura quel compte
            // ré-authentifier), elle pointera juste vers des slots vides → le
            // prochain clic ira directement en OAuth interactif via le
            // fallback frontend. Une panne Microsoft (5xx, 429) ne passe PAS
            // ici : on déconnecterait sinon des comptes pour rien.
            tracing::warn!("refresh MS révoqué : {e}");
            warn_on_store_error(inner.store.delete_account_tokens(&uuid));
            Err(AuthError::StoredCredentialsExpired)
        }
        Err(other) => Err(other),
    }
}

/// "Oublier ce compte" depuis le carousel : supprime les slots keyring
/// per-uuid (refresh MS + refresh API) pour qu'un futur clic sur la carte
/// re-bascule en OAuth interactif (chemin `NoStoredCredentials` cote
/// frontend). Tant qu'un user est connecte, les slots legacy ne sont PAS
/// touches : si c'est lui le compte oublie, sa session courante reste
/// intacte. Le retrait de l'entree saved-accounts.json est fait cote frontend
/// via le store Zustand (removeSavedAccount).
#[tauri::command]
pub async fn auth_forget_account(state: State<'_, AuthState>, uuid: String) -> AuthResult<()> {
    let store = state.store;
    store.delete_account_tokens(&uuid)?;
    // Personne n'est connecté (API injoignable au démarrage, par exemple) : les
    // slots legacy peuvent être ceux du compte oublié, et le reconnecteraient
    // tout seuls au prochain lancement. S'ils sont à un autre compte, celui-ci
    // garde ses slots per-uuid et revient d'un clic sur sa carte.
    if state.current_user().await.is_none() {
        store.delete(SecretKey::MicrosoftRefresh)?;
        store.delete(SecretKey::RebornAccessToken)?;
        store.delete(SecretKey::RebornRefreshToken)?;
    }
    Ok(())
}

#[tauri::command]
pub async fn auth_logout(state: State<'_, AuthState>) -> AuthResult<()> {
    let store = state.store;
    if let Some(token) = store.get(SecretKey::RebornAccessToken)? {
        // Best-effort : la déconnexion locale doit aboutir même hors ligne.
        if let Err(e) = state.api.logout(&token).await {
            tracing::warn!("révocation de session API ignorée : {e}");
        }
    }
    store.delete(SecretKey::MicrosoftRefresh)?;
    store.delete(SecretKey::RebornAccessToken)?;
    store.delete(SecretKey::RebornRefreshToken)?;
    state.set_user(None).await;
    state.clear_mc_token().await;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn jeton_mc_rattache_au_compte_et_date() {
        let t = CachedMcToken::new(
            "tok".into(),
            "069a79f4-44e9-4726-A5BE-fca90e38aaf5",
            Some(86_400),
        );
        assert!(t.usable_for("069a79f444e94726a5befca90e38aaf5"));
        assert!(!t.usable_for("00000000000000000000000000000000"));
        assert!(!t.usable_for(""));
        // 24 h annoncées → utilisable ~23 h (marge d'1 h).
        assert_eq!(t.duree, Duration::from_secs(23 * 3600));

        // Jeton très court : jamais moins de la moitié de sa durée.
        let short = CachedMcToken::new("tok".into(), "a", Some(600));
        assert_eq!(short.duree, Duration::from_secs(300));
    }

    /// API d'un seul appel : lit la requête, rend `reponse` (vide : ne répond
    /// jamais) et garde la connexion ouverte le temps du test.
    fn api_locale(reponse: &'static str) -> ApiClient {
        use std::io::{Read, Write};
        let ecoute = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let port = ecoute.local_addr().unwrap().port();
        std::thread::spawn(move || {
            let (mut flux, _) = ecoute.accept().unwrap();
            let _ = flux.read(&mut [0u8; 4096]);
            let _ = flux.write_all(reponse.as_bytes());
            std::thread::sleep(Duration::from_secs(2));
        });
        ApiClient {
            base_url: format!("http://127.0.0.1:{port}"),
            http: reqwest::Client::builder()
                .timeout(Duration::from_millis(500))
                .build()
                .unwrap(),
        }
    }

    fn reprise(api: &ApiClient) -> AuthResult<Option<AuthResponse>> {
        tauri::async_runtime::block_on(prolonger(api, "jeton", REFUS_A_LA_REPRISE))
    }

    #[test]
    fn seul_un_refus_de_l_api_mene_chez_microsoft() {
        let session = serde_json::json!({
            "accessToken": "a",
            "refreshToken": "b",
            "user": { "id": "1", "minecraftUuid": "2", "minecraftUsername": "Essai", "role": "PLAYER" },
        })
        .to_string();
        let reponse = format!(
            "HTTP/1.1 200 OK\r\nContent-Length: {}\r\n\r\n{session}",
            session.len()
        );
        let gardee = reprise(&api_locale(reponse.leak())).unwrap().unwrap();
        assert_eq!(gardee.refresh_token, "b");

        for refus in ["400 Bad Request", "401 Unauthorized", "403 Forbidden"] {
            let reponse = format!("HTTP/1.1 {refus}\r\nContent-Length: 0\r\n\r\n").leak();
            assert!(reprise(&api_locale(reponse)).unwrap().is_none(), "{refus}");
        }
    }

    #[test]
    fn une_panne_de_l_api_ne_met_pas_la_session_en_cause() {
        for panne in [
            // Serveur en redémarrage, derrière son proxy.
            "HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\n\r\n",
            "HTTP/1.1 429 Too Many Requests\r\nContent-Length: 0\r\n\r\n",
            // Wi-Fi à portail : une page à la place de la réponse.
            "HTTP/1.1 200 OK\r\nContent-Length: 13\r\n\r\n<html></html>",
            // Muet.
            "",
        ] {
            let erreur = reprise(&api_locale(panne)).unwrap_err();
            assert!(erreur.est_une_panne(), "{erreur}");
        }
        // Personne n'écoute.
        let mut api = api_locale("");
        api.base_url = "http://127.0.0.1:1".into();
        let erreur = reprise(&api).unwrap_err();
        assert!(erreur.est_une_panne());
        assert!(
            erreur.to_string().contains("Impossible de joindre"),
            "{erreur}"
        );
    }

    #[test]
    fn jeton_mc_expire_aussi_pendant_la_veille() {
        let heures = |h: u64| Duration::from_secs(h * 3600);
        let t = CachedMcToken::new("tok".into(), "a", None);
        let apres = |eveil, veille| t.usable_a("a", &t.obtenu.plus_tard(eveil, veille));
        assert!(apres(heures(22), heures(0)));
        assert!(!apres(heures(23), heures(0)));
        // Mac rabattu du lundi soir au mardi soir : 3 h éveillé, 22 h en veille.
        assert!(!apres(heures(3), heures(22)));
        assert!(apres(heures(3), heures(10)));
    }
}

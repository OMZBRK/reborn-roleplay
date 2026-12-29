//! Journal du launcher (`tracing`) : sortie standard, et fichier
//! `logs/launcher.log` du dossier de données. Un launcher installé n'a pas de
//! sortie standard lisible : sans ce fichier, ni les erreurs ni les durées
//! d'un joueur ne nous parviendraient.
//!
//! Petit : à 512 Ko, le fichier devient `launcher.1.log` (un seul ancien est
//! gardé) et un neuf commence. Il porte donc plusieurs ouvertures de suite, à
//! comparer entre elles.
//!
//! Le joueur l'envoie tel quel quand on l'aide. Il ne contient ni jeton, ni
//! adresse de serveur, ni pseudo, ni chemin personnel : les messages n'en
//! citent pas, et chaque ligne passe quand même par [`epurer`] avant d'être
//! écrite, car une erreur du système peut en porter.
//!
//! Durées : `tracing::info!(target: "duree", etape = "…", ms = …)` à la fin de
//! l'étape. Les étapes `ouverture.…` se comptent depuis le double clic
//! ([`ouverture`]), les autres depuis leur propre début ([`duree`]).

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{OnceLock, PoisonError, RwLock};
use std::time::{Duration, Instant};

use tracing::level_filters::LevelFilter;
use tracing_subscriber::filter::Targets;
use tracing_subscriber::layer::SubscriberExt;
use tracing_subscriber::util::SubscriberInitExt;
use tracing_subscriber::{fmt, EnvFilter, Layer};

/// À appeler une fois, au tout début. RUST_LOG=info,launcher_lib=debug pour
/// le dev : il ne règle que la sortie standard, jamais le fichier.
pub fn init() {
    debut();
    if let Ok(moi) = std::env::var(if cfg!(windows) { "USERPROFILE" } else { "HOME" }) {
        taire(moi.trim_end_matches(['/', '\\']), "~");
    }
    for hote in hotes_reborn() {
        taire(&hote, "<serveur>");
    }

    let console = fmt::layer()
        .with_filter(EnvFilter::try_from_default_env().unwrap_or_else(|_| EnvFilter::new("info")));
    let sortie = fichier::ouvrir();
    let ecrit = sortie.is_some();
    let fichier = sortie.map(|sortie| {
        fmt::layer()
            .with_ansi(false)
            .with_writer(move || sortie.clone())
            .with_filter(filtre_du_fichier())
    });
    let _ = tracing_subscriber::registry()
        .with(console)
        .with(fichier)
        .try_init();
    if ecrit {
        fichier::noter_les_paniques();
    }
}

/// Le launcher à partir d'« info », les bibliothèques à partir de « warn ».
/// Pas les alertes de la surveillance des fichiers : une par écriture du jeu
/// dans `config/`, elles chasseraient le reste.
fn filtre_du_fichier() -> Targets {
    Targets::new()
        .with_default(LevelFilter::WARN)
        .with_target("launcher_lib", LevelFilter::INFO)
        .with_target("launcher_lib::integrity::watcher", LevelFilter::ERROR)
        .with_target("duree", LevelFilter::INFO)
}

/// Vrai dans le launcher qui a la fenêtre : lui seul change de fichier. Un
/// second lancement, qui s'arrête aussitôt, y ajoute sa ligne sans y toucher.
static PRINCIPAL: AtomicBool = AtomicBool::new(false);

/// Première ligne d'une ouverture : de quoi lire les durées qui suivent. À
/// appeler une fois l'instance unique acquise.
pub fn demarrer() {
    PRINCIPAL.store(true, Ordering::SeqCst);
    let coeurs = std::thread::available_parallelism().map_or(0, |n| n.get());
    let ram = crate::hardware::total_ram_mb().unwrap_or(0);
    tracing::info!(
        "Reborn Launcher {} ({}), {} {}, {coeurs} cœurs logiques, {ram} Mo de mémoire",
        env!("CARGO_PKG_VERSION"),
        std::env::consts::ARCH,
        if crate::plateforme::MAC {
            "macOS"
        } else {
            std::env::consts::OS
        },
        sysinfo::System::os_version().unwrap_or_else(|| "version inconnue".to_string())
    );
}

// ──────────────────────────────────────────────────────
//  Durées
// ──────────────────────────────────────────────────────

/// Le double clic, à peu près : la création du processus. Le chargement du
/// programme et l'antivirus passent avant la première ligne de `run()`, et
/// comptent autant pour qui attend.
fn debut() -> Instant {
    static DEBUT: OnceLock<Instant> = OnceLock::new();
    *DEBUT.get_or_init(|| {
        let maintenant = Instant::now();
        age_du_processus()
            .and_then(|age| maintenant.checked_sub(age))
            .unwrap_or(maintenant)
    })
}

/// Étape de l'ouverture (`ouverture.fenetre`…), comptée depuis le double clic.
pub fn ouverture(etape: &str) {
    duree(etape, debut());
}

/// Étape finie maintenant et commencée à `depuis`.
pub fn duree(etape: &str, depuis: Instant) {
    tracing::info!(target: "duree", etape, ms = depuis.elapsed().as_millis() as u64);
}

#[cfg(windows)]
fn age_du_processus() -> Option<Duration> {
    use windows::Win32::Foundation::FILETIME;
    use windows::Win32::System::Threading::{GetCurrentProcess, GetProcessTimes};

    let (mut creation, mut fin, mut noyau, mut programme) = Default::default();
    // SAFETY : quatre structures à nous, et la poignée du processus courant,
    // toujours valable.
    unsafe {
        GetProcessTimes(
            GetCurrentProcess(),
            &mut creation,
            &mut fin,
            &mut noyau,
            &mut programme,
        )
    }
    .ok()?;
    let FILETIME {
        dwLowDateTime: bas,
        dwHighDateTime: haut,
    } = creation;
    let cree = Duration::from_nanos(((u64::from(haut) << 32) | u64::from(bas)).checked_mul(100)?);
    age_depuis_1601(cree, std::time::SystemTime::now())
}

#[cfg(not(windows))]
fn age_du_processus() -> Option<Duration> {
    None
}

/// Windows compte depuis 1601. Au-delà d'une minute, c'est l'horloge du PC qui
/// vient de changer : mieux vaut ne rien ajouter.
#[cfg(any(windows, test))]
fn age_depuis_1601(cree: Duration, maintenant: std::time::SystemTime) -> Option<Duration> {
    const DE_1601_A_1970: Duration = Duration::from_secs(11_644_473_600);
    maintenant
        .duration_since(std::time::UNIX_EPOCH)
        .ok()?
        .checked_add(DE_1601_A_1970)?
        .checked_sub(cree)
        .filter(|age| *age < Duration::from_secs(60))
}

// ──────────────────────────────────────────────────────
//  Ce qui n'entre pas dans le fichier
// ──────────────────────────────────────────────────────

/// Mots connus de ce PC, et ce qu'on écrit à leur place.
static A_TAIRE: RwLock<Vec<(String, &'static str)>> = RwLock::new(Vec::new());

/// Le mot (pseudo, nom affiché, adresse…) n'apparaîtra plus dans le fichier.
/// Moins de trois lettres : il masquerait n'importe quoi.
pub fn taire(mot: &str, a_la_place: &'static str) {
    let mot = mot.trim();
    if mot.chars().count() < 3 {
        return;
    }
    let mut mots = A_TAIRE.write().unwrap_or_else(PoisonError::into_inner);
    if !mots.iter().any(|(m, _)| m.eq_ignore_ascii_case(mot)) {
        mots.push((mot.to_string(), a_la_place));
    }
}

/// Hôtes de nos serveurs (jeu et API), tels que ce launcher les connaît.
fn hotes_reborn() -> Vec<String> {
    let mut hotes: Vec<String> = ["REBORN_SERVER_HOST", "REBORN_SERVER_DEV_HOST"]
        .iter()
        .filter_map(|variable| std::env::var(variable).ok())
        .collect();
    hotes.extend(
        [
            option_env!("REBORN_SERVER_HOST_BUILD"),
            option_env!("REBORN_SERVER_DEV_HOST_BUILD"),
        ]
        .into_iter()
        .flatten()
        .map(str::to_string),
    );
    let api = crate::api::default_api_url();
    hotes.extend(
        url::Url::parse(&api)
            .ok()
            .and_then(|u| u.host_str().map(str::to_string)),
    );
    hotes
}

/// La ligne sans rien de personnel : mots de [`taire`], dossier personnel,
/// identifiants de compte, jetons et adresses.
fn epurer(ligne: &str) -> String {
    let mots = A_TAIRE.read().unwrap_or_else(PoisonError::into_inner);
    let texte = mots
        .iter()
        .fold(ligne.to_string(), |texte, (mot, a_la_place)| {
            remplacer_mot(&texte, mot, a_la_place)
        });
    masquer_les_suites(&sans_dossier_personnel(&texte))
}

/// Lettre, chiffre ou « _ » : de quoi faire partie d'un même mot.
fn dans_un_mot(c: char) -> bool {
    c.is_alphanumeric() || c == '_'
}

/// Remplace le mot entier, sans tenir compte des majuscules : « Rio » ne
/// touche pas « scénario ».
fn remplacer_mot(texte: &str, mot: &str, a_la_place: &str) -> String {
    let mut sortie = String::with_capacity(texte.len());
    let mut reste = texte;
    while let Some(c) = reste.chars().next() {
        let trouve = reste
            .get(..mot.len())
            .is_some_and(|debut| debut.eq_ignore_ascii_case(mot))
            && !sortie.chars().next_back().is_some_and(dans_un_mot)
            && !reste[mot.len()..].chars().next().is_some_and(dans_un_mot);
        if trouve {
            sortie.push_str(a_la_place);
            reste = &reste[mot.len()..];
        } else {
            sortie.push(c);
            reste = &reste[c.len_utf8()..];
        }
    }
    sortie
}

/// `C:\Users\Alex\…`, `C:\\Users\\Alex\\…` (chemin écrit par `{:?}`),
/// `/Users/alex/…` et `/home/alex/…` deviennent `~…` : aussi dans un message de
/// Windows, avec un nom court (`ALEX~1`) ou un autre compte du PC.
fn sans_dossier_personnel(texte: &str) -> String {
    const RACINES: [&str; 4] = ["\\\\Users\\\\", "\\Users\\", "/Users/", "/home/"];
    let mut sortie = String::with_capacity(texte.len());
    let mut reste = texte;
    while let Some(c) = reste.chars().next() {
        let racine = RACINES.iter().find(|r| {
            reste
                .get(..r.len())
                .is_some_and(|debut| debut.eq_ignore_ascii_case(r))
        });
        let Some(racine) = racine else {
            sortie.push(c);
            reste = &reste[c.len_utf8()..];
            continue;
        };
        // La lettre du disque (« C: ») est déjà écrite.
        let mut fin = sortie.chars().rev();
        if fin.next() == Some(':')
            && fin.next().is_some_and(|c| c.is_ascii_alphabetic())
            && !fin.next().is_some_and(dans_un_mot)
        {
            sortie.truncate(sortie.len() - 2);
        }
        sortie.push('~');
        let apres = &reste[racine.len()..];
        let fin = apres
            .find(['\\', '/', '"', '»', '\r', '\n'])
            .unwrap_or(apres.len());
        reste = &apres[fin..];
    }
    sortie
}

/// Identifiants de compte, jetons et adresses, reconnus à leur forme.
fn masquer_les_suites(texte: &str) -> String {
    let de_suite = |c: char| c.is_ascii_alphanumeric() || "-_+.:".contains(c);
    let mut sortie = String::with_capacity(texte.len());
    let mut reste = texte;
    while let Some(c) = reste.chars().next() {
        if !de_suite(c) {
            sortie.push(c);
            reste = &reste[c.len_utf8()..];
            continue;
        }
        let fin = reste.find(|c| !de_suite(c)).unwrap_or(reste.len());
        let (suite, apres) = reste.split_at(fin);
        // La ponctuation de fin de phrase n'en fait pas partie.
        let nue = suite.trim_end_matches(['.', ':', '-']);
        sortie.push_str(&masquer(nue));
        sortie.push_str(&suite[nue.len()..]);
        reste = apres;
    }
    sortie
}

/// Une suite sans espace. Un jeton Microsoft ou Reborn est découpé par ses
/// points : chaque morceau long est masqué à part.
fn masquer(suite: &str) -> String {
    if est_ipv6(suite) {
        return "<adresse>".to_string();
    }
    if let Some((hote, port)) = suite.rsplit_once(':') {
        if port.len() <= 5 && port.parse::<u16>().is_ok() && est_un_hote(hote) {
            return format!("<adresse>:{port}");
        }
    }
    if est_ipv4(suite) {
        return "<adresse>".to_string();
    }
    suite
        .split_inclusive(['.', ':'])
        .map(|morceau| {
            let nu = morceau.trim_end_matches(['.', ':']);
            let separateur = &morceau[nu.len()..];
            if est_un_jeton(nu) {
                format!("<masqué>{separateur}")
            } else {
                format!("{}{separateur}", sans_identifiant(nu))
            }
        })
        .collect()
}

/// Adresse à quatre nombres, sauf la machine elle-même. « 25.0.4.1+1 », une
/// version de Java, n'en est pas une.
fn est_ipv4(suite: &str) -> bool {
    suite
        .parse::<std::net::Ipv4Addr>()
        .is_ok_and(|ip| !ip.is_loopback() && !ip.is_unspecified())
}

fn est_ipv6(suite: &str) -> bool {
    suite
        .parse::<std::net::Ipv6Addr>()
        .is_ok_and(|ip| !ip.is_loopback() && !ip.is_unspecified())
}

/// Hôte écrit devant un port : `jeu.exemple.fr`, `192.0.2.4`. Pas `lib.rs`,
/// l'endroit du code que cite une panique.
fn est_un_hote(hote: &str) -> bool {
    if est_ipv4(hote) {
        return true;
    }
    hote.rsplit_once('.').is_some_and(|(nom, domaine)| {
        !nom.is_empty()
            && domaine.len() >= 2
            && domaine.chars().all(|c| c.is_ascii_alphabetic())
            && !["rs", "java", "kt", "ts", "tsx", "js"].contains(&domaine)
    })
}

/// Longue suite sans mot : majuscules, minuscules et chiffres mêlés, ou début
/// d'un JWT. Un nom de mod ou une empreinte n'ont pas les trois.
fn est_un_jeton(suite: &str) -> bool {
    let a = |test: fn(&char) -> bool| suite.chars().any(|c| test(&c));
    (suite.len() >= 32
        && a(char::is_ascii_lowercase)
        && a(char::is_ascii_uppercase)
        && a(char::is_ascii_digit))
        || (suite.starts_with("eyJ") && suite.len() >= 12)
}

/// UUID d'un compte, avec ou sans tirets, même collé à un autre mot
/// (`reborn_refresh_token_…`).
fn sans_identifiant(suite: &str) -> String {
    let est_uuid = |s: &str| {
        s.chars().all(|c| c.is_ascii_hexdigit() || c == '-') && uuid::Uuid::try_parse(s).is_ok()
    };
    for longueur in [36, 32] {
        for debut in 0..=suite.len().saturating_sub(longueur) {
            let Some(morceau) = suite.get(debut..debut + longueur) else {
                break;
            };
            // Une empreinte plus longue n'est pas un compte.
            let colle = |c: Option<char>| c.is_some_and(|c| c.is_ascii_hexdigit());
            if est_uuid(morceau)
                && !colle(suite[..debut].chars().next_back())
                && !colle(suite[debut + longueur..].chars().next())
            {
                return format!("{}<compte>{}", &suite[..debut], &suite[debut + longueur..]);
            }
        }
    }
    suite.to_string()
}

mod fichier {
    use std::fs::{self, File, OpenOptions};
    use std::io::{self, Write};
    use std::path::{Path, PathBuf};
    use std::sync::atomic::Ordering;
    use std::sync::{Arc, Mutex, PoisonError};

    use crate::launcher::paths;

    /// Environ 5 000 lignes, une cinquantaine d'ouvertures.
    const PLAFOND: u64 = 512 * 1024;

    /// Écrit dans le fichier, chaque ligne épurée.
    #[derive(Clone)]
    pub struct Sortie(Arc<Mutex<Journal>>);

    struct Journal {
        chemin: PathBuf,
        /// `None` : fichier perdu en route. Le launcher marche sans.
        fichier: Option<File>,
        taille: u64,
        plafond: u64,
    }

    impl Journal {
        fn ouvrir(chemin: PathBuf, plafond: u64) -> io::Result<Self> {
            let fichier = en_ajout(&chemin)?;
            Ok(Self {
                taille: fichier.metadata().map_or(0, |m| m.len()),
                fichier: Some(fichier),
                chemin,
                plafond,
            })
        }

        fn ecrire(&mut self, ligne: &str) {
            if self.taille + ligne.len() as u64 > self.plafond
                && super::PRINCIPAL.load(Ordering::SeqCst)
            {
                self.tourner();
            }
            // Disque plein, dossier effacé : une ligne perdue, rien de plus.
            if let Some(fichier) = &mut self.fichier {
                let _ = fichier.write_all(ligne.as_bytes());
            }
            self.taille += ligne.len() as u64;
        }

        /// `launcher.log` devient `launcher.1.log`. En cas de refus (fichier
        /// ouvert dans un éditeur), on continue dans le même et on réessaie
        /// un plafond plus loin.
        fn tourner(&mut self) {
            self.fichier = None;
            let _ = fs::rename(&self.chemin, self.chemin.with_extension("1.log"));
            self.fichier = en_ajout(&self.chemin).ok();
            self.taille = 0;
        }
    }

    /// En ajout : un second lancement peut écrire au même moment.
    fn en_ajout(chemin: &Path) -> io::Result<File> {
        if let Some(dossier) = chemin.parent() {
            fs::create_dir_all(dossier)?;
        }
        OpenOptions::new().create(true).append(true).open(chemin)
    }

    impl Sortie {
        pub fn dans(chemin: PathBuf, plafond: u64) -> io::Result<Self> {
            Ok(Self(Arc::new(Mutex::new(Journal::ouvrir(
                chemin, plafond,
            )?))))
        }
    }

    impl Write for Sortie {
        /// `tracing` passe un message entier à chaque appel.
        fn write(&mut self, message: &[u8]) -> io::Result<usize> {
            let ligne = super::epurer(&String::from_utf8_lossy(message));
            self.0
                .lock()
                .unwrap_or_else(PoisonError::into_inner)
                .ecrire(&ligne);
            Ok(message.len())
        }

        fn flush(&mut self) -> io::Result<()> {
            Ok(())
        }
    }

    /// `None` si le dossier est inaccessible : le launcher marche sans.
    pub fn ouvrir() -> Option<Sortie> {
        let chemin = paths::game_dir().ok()?.join("logs").join("launcher.log");
        Sortie::dans(chemin, PLAFOND).ok()
    }

    /// Une panique s'écrit sur la sortie d'erreur, perdue elle aussi.
    pub fn noter_les_paniques() {
        let precedent = std::panic::take_hook();
        std::panic::set_hook(Box::new(move |panique| {
            tracing::error!("panique : {panique}");
            precedent(panique);
        }));
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::path::{Path, PathBuf};

    fn dossier_de_test() -> PathBuf {
        std::env::temp_dir().join(format!("reborn-journal-{}", uuid::Uuid::new_v4()))
    }

    /// Écrit par `tracing`, comme en vrai, et rend le fichier.
    fn journal_de(chemin: &Path, ecrire: impl FnOnce()) -> String {
        let sortie = fichier::Sortie::dans(chemin.to_path_buf(), 1 << 20).unwrap();
        let journal = tracing_subscriber::registry().with(
            fmt::layer()
                .without_time()
                .with_ansi(false)
                .with_writer(move || sortie.clone())
                .with_filter(filtre_du_fichier()),
        );
        tracing::subscriber::with_default(journal, ecrire);
        std::fs::read_to_string(chemin).unwrap()
    }

    #[test]
    fn rien_de_personnel_dans_le_fichier() {
        taire("Kaito_du_12", "<pseudo>");
        taire("jeu.reborn-essai.fr", "<serveur>");
        for (ligne, attendu) in [
            // Dossiers personnels, sous toutes leurs écritures.
            (r"lu : C:\Users\Alex\AppData\a.json", r"lu : ~\AppData\a.json"),
            (r"« D:\Users\Jean Dupont\mods »", r"« ~\mods »"),
            (r#"("C:\\Users\\Alex\\a.json")"#, r#"("~\\a.json")"#),
            (r"c:/users/ALEX~1/Temp/a", "~/Temp/a"),
            ("lu : /Users/alex/Library/a.json", "lu : ~/Library/a.json"),
            ("/home/alex", "~"),
            // Comptes.
            ("compte Kaito_du_12, lancé", "compte <pseudo>, lancé"),
            ("compte kaito_DU_12.", "compte <pseudo>."),
            ("Kaito_du_125 reste", "Kaito_du_125 reste"),
            (
                "pour 069a79f4-44e9-4726-a5be-fca90e38aaf5 : non",
                "pour <compte> : non",
            ),
            (
                "ms_refresh_token_069a79f444e94726a5befca90e38aaf5",
                "ms_refresh_token_<compte>",
            ),
            // Jetons.
            (
                "Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NSJ9.Qx7-abcDEF012345678901234567890xyz",
                "Bearer <masqué>.<masqué>.<masqué>",
            ),
            (
                "jeton=q8ZrT1vXy2LmN0pQrStUvWxYz3456789AbCdEfGh",
                "jeton=<masqué>",
            ),
            // Adresses.
            ("connexion à 203.0.113.7:25565 refusée", "connexion à <adresse>:25565 refusée"),
            ("hôte 203.0.113.7.", "hôte <adresse>."),
            ("hôte=203.0.113.7:25565", "hôte=<adresse>:25565"),
            ("hôte 2001:db8::7 muet", "hôte <adresse> muet"),
            ("play.exemple.fr:25570", "<adresse>:25570"),
            ("jeu.reborn-essai.fr muet", "<serveur> muet"),
        ] {
            assert_eq!(epurer(ligne), attendu);
        }
    }

    #[test]
    fn le_reste_de_la_ligne_est_intact() {
        for ligne in [
            "2026-12-29T15:57:03.123456Z  INFO launcher_lib::auth: retour sur 127.0.0.1:53682",
            "2026-12-29T15:57:03.123456Z  INFO duree: etape=\"ouverture.fenetre\" ms=1480",
            "panique : panicked at src/lib.rs:203:9:",
            "Fabric 0.20.1, API 0.169.0+26.3, JRE 25.0.4.1+1, Minecraft 26.3",
            "fabric-rendering-data-attachment-v1-0.3.48+26.3.jar supprimé",
            "empreinte da39a3ee5e6b4b0d3255bfef95601890afd80709 attendue",
            "Impossible de joindre le serveur Reborn (délai dépassé) — vérifie ta connexion.",
        ] {
            assert_eq!(epurer(ligne), ligne);
        }
    }

    #[test]
    fn le_fichier_garde_les_durees_et_pas_le_bruit() {
        let dossier = dossier_de_test();
        let texte = journal_de(&dossier.join("logs").join("launcher.log"), || {
            tracing::info!(target: "duree", etape = "pack", ms = 12u64);
            duree("session", Instant::now());
            tracing::info!("lancé");
            tracing::debug!("détail");
            tracing::info!(target: "hyper::client", "bavardage");
            tracing::warn!(target: "hyper::client", "souci");
            tracing::warn!(target: "launcher_lib::integrity::watcher", "tampering");
        });
        let lignes: Vec<_> = texte.lines().map(str::trim).collect();
        assert_eq!(lignes[0], "INFO duree: etape=\"pack\" ms=12");
        assert!(lignes[1].starts_with("INFO duree: etape=\"session\" ms="));
        assert_eq!(lignes[2], "INFO launcher_lib::journal::tests: lancé");
        assert_eq!(lignes[3], "WARN hyper::client: souci");
        assert_eq!(lignes.len(), 4);
        std::fs::remove_dir_all(&dossier).unwrap();
    }

    #[test]
    fn le_fichier_reste_petit_et_garde_un_ancien() {
        use std::io::Write;
        let dossier = dossier_de_test();
        let chemin = dossier.join("launcher.log");
        let ancien = dossier.join("launcher.1.log");
        let lire = |p: &Path| std::fs::read_to_string(p).unwrap();

        let ecrire = |ligne: &str| {
            // Rouvert à chaque fois : la taille d'avant compte aussi.
            let mut sortie = fichier::Sortie::dans(chemin.clone(), 20).unwrap();
            assert_eq!(sortie.write(ligne.as_bytes()).unwrap(), ligne.len());
        };
        // Second lancement : il ajoute sa ligne, le fichier ne tourne pas.
        PRINCIPAL.store(false, Ordering::SeqCst);
        ecrire("une ligne\n");
        ecrire("une deuxième\n");
        assert_eq!(lire(&chemin), "une ligne\nune deuxième\n");
        assert!(!ancien.exists());

        PRINCIPAL.store(true, Ordering::SeqCst);
        ecrire("une troisième\n");
        assert_eq!(lire(&ancien), "une ligne\nune deuxième\n");
        assert_eq!(lire(&chemin), "une troisième\n");
        ecrire("une quatrième\n");
        assert_eq!(lire(&ancien), "une troisième\n", "un seul ancien");
        assert_eq!(lire(&chemin), "une quatrième\n");
        std::fs::remove_dir_all(&dossier).unwrap();
    }

    #[test]
    fn l_age_du_processus_compte_depuis_1601() {
        let epoque = std::time::UNIX_EPOCH;
        let maintenant = epoque + Duration::from_secs(1_800_000_000);
        let cree = |il_y_a: u64| Duration::from_secs(11_644_473_600 + 1_800_000_000 - il_y_a);
        assert_eq!(
            age_depuis_1601(cree(3), maintenant),
            Some(Duration::from_secs(3))
        );
        assert_eq!(age_depuis_1601(cree(3_600), maintenant), None);
        // Horloge reculée pendant l'ouverture.
        assert_eq!(
            age_depuis_1601(cree(0) + Duration::from_secs(5), maintenant),
            None
        );
        #[cfg(windows)]
        assert!(age_du_processus().is_some());
    }
}

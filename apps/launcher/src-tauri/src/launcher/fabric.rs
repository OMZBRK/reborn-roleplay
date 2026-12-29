//! Installation du Fabric Loader.
//!
//! Référence : PLAN_CONCEPTION_LAUNCHER.md §9 (loader = Fabric côté client).
//!
//! Fabric publie via https://meta.fabricmc.net/v2 :
//! - la liste des versions du loader disponibles pour une version MC ;
//! - un « profile json » qui hérite de la version vanilla et apporte sa propre
//!   `mainClass` + des libraries supplémentaires.
//!
//! Pour le launch on a besoin de :
//! - la mainClass Fabric (override de la mainClass vanilla) ;
//! - les libraries Fabric ajoutées au classpath APRÈS les libraries vanilla
//!   et le client.jar.
//!
//! On garde toujours le dernier loader **stable** publié, mais le profil est
//! mis en cache (`versions/<mc>/fabric-profile.json`) : si Fabric Meta est
//! injoignable ou tarde trop, on relance avec le profil connu ; un nouveau
//! loader arrive alors un lancement plus tard.

use serde::{de::DeserializeOwned, Deserialize, Serialize};
use std::path::{Path, PathBuf};
use tokio::fs;

use super::mojang::{
    describe_http_error, ecrire_atomique, ensure_file_set, lire_metadonnees, reseau_ou_cache,
    MojangError, RemoteFile,
};

const META_BASE: &str = "https://meta.fabricmc.net/v2";
const MAX_CONCURRENT_DOWNLOADS: usize = 4;

#[derive(Debug, thiserror::Error)]
pub enum FabricError {
    #[error(
        "Service Fabric (meta.fabricmc.net) injoignable et aucun profil en cache : {}",
        describe_http_error(.0)
    )]
    Http(#[from] reqwest::Error),
    #[error(transparent)]
    Files(#[from] MojangError),
    #[error(
        "Aucune version stable de Fabric Loader n'est publiée pour Minecraft {0} — vérifie la \
         version configurée ou réessaie plus tard."
    )]
    NoStableLoader(String),
    #[error("Profil Fabric illisible ({0}) — réessaie plus tard ou mets à jour le launcher.")]
    Schema(String),
    #[error("Nom Maven invalide dans le profil Fabric : « {0} ».")]
    InvalidMaven(String),
}

impl FabricError {
    /// Vrai si la cause est réseau (cf [`MojangError::is_network`]).
    pub(crate) fn is_network(&self) -> bool {
        match self {
            Self::Http(_) => true,
            Self::Files(e) => e.is_network(),
            _ => false,
        }
    }
}

#[derive(Debug, Deserialize)]
struct LoaderVersion {
    loader: LoaderInfo,
}

#[derive(Debug, Deserialize)]
struct LoaderInfo {
    version: String,
    stable: bool,
}

#[derive(Debug, Deserialize)]
struct FabricProfile {
    #[serde(rename = "mainClass")]
    main_class: String,
    libraries: Vec<FabricLibrary>,
}

#[derive(Debug, Deserialize)]
struct FabricLibrary {
    name: String,
    url: String,
    /// Optionnel : les profils récents incluent hash + taille, les vieux non.
    #[serde(default)]
    sha1: Option<String>,
    #[serde(default)]
    size: Option<u64>,
}

/// Profil Fabric tel qu'enregistré dans le cache local.
#[derive(Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct CachedProfile {
    loader_version: String,
    profile: serde_json::Value,
}

/// Loader à installer : dernier publié, ou dernier connu si Fabric Meta tarde.
#[derive(Debug)]
pub struct ResolvedProfile {
    loader_version: String,
    profile: FabricProfile,
}

#[derive(Debug, Clone)]
pub struct FabricSetup {
    pub loader_version: String,
    pub main_class: String,
    /// Libraries Fabric à ajouter au classpath. Ordre conservé.
    pub library_jars: Vec<PathBuf>,
}

/// Dernière version *stable* du Fabric Loader pour la version Minecraft donnée,
/// avec son profil. Seulement du réseau et un petit fichier : se lance pendant
/// les autres étapes, puis [`ensure_fabric`] installe.
pub async fn resolve_profile(
    http: &reqwest::Client,
    game_dir: &Path,
    minecraft_version: &str,
) -> Result<ResolvedProfile, FabricError> {
    resolve_profile_depuis(http, META_BASE, game_dir, minecraft_version).await
}

async fn resolve_profile_depuis(
    http: &reqwest::Client,
    meta: &str,
    game_dir: &Path,
    minecraft_version: &str,
) -> Result<ResolvedProfile, FabricError> {
    let cache_path = game_dir
        .join("versions")
        .join(minecraft_version)
        .join("fabric-profile.json");
    let cache = load_cached_profile(&cache_path).await;

    let demande = {
        let (http, meta, version) = (
            http.clone(),
            meta.to_string(),
            minecraft_version.to_string(),
        );
        async move {
            let (raw, resolved) = fetch_latest_profile(&http, &meta, &version).await?;
            save_cached_profile(&cache_path, &resolved.loader_version, raw).await;
            Ok(resolved)
        }
    };
    reseau_ou_cache("Fabric Meta", demande, cache, |e| match e {
        FabricError::Http(source) => describe_http_error(source),
        autre => autre.to_string(),
    })
    .await
}

/// Vérifie les libraries de `resolved` dans `<game_dir>/libraries/...` (la même
/// racine que les libs vanilla — chemins Maven partagés). `on_progress` : octets
/// acquis sur le total (cf `mojang::download_all`).
pub async fn ensure_fabric(
    http: &reqwest::Client,
    game_dir: &Path,
    minecraft_version: &str,
    resolved: ResolvedProfile,
    on_progress: impl Fn(u64, u64),
) -> Result<FabricSetup, FabricError> {
    let ResolvedProfile {
        loader_version,
        profile,
    } = resolved;
    let libraries_root = game_dir.join("libraries");
    let mut files = Vec::with_capacity(profile.libraries.len());
    let mut classpath = Vec::with_capacity(profile.libraries.len());
    for lib in &profile.libraries {
        let maven_rel = maven_relative_path(&lib.name)?;
        let dest = libraries_root.join(&maven_rel);
        // Pas de hash publié (vieux profils) : téléchargé si absent, sans
        // vérification — documenté comme acceptable côté launcher
        // (https://fabricmc.net/wiki/install_with_launcher).
        files.push(RemoteFile {
            url: build_url(&lib.url, &maven_rel),
            sha1: lib.sha1.clone(),
            size: lib.size,
            dest: dest.clone(),
        });
        classpath.push(dest);
    }

    ensure_file_set(
        http,
        game_dir,
        &format!("fabric-{loader_version}-{minecraft_version}"),
        files,
        MAX_CONCURRENT_DOWNLOADS,
        on_progress,
    )
    .await?;

    Ok(FabricSetup {
        loader_version,
        main_class: profile.main_class,
        library_jars: classpath,
    })
}

/// (profil brut pour le cache, profil décodé).
async fn fetch_latest_profile(
    http: &reqwest::Client,
    meta: &str,
    minecraft_version: &str,
) -> Result<(serde_json::Value, ResolvedProfile), FabricError> {
    let loader_version = latest_stable_loader(http, meta, minecraft_version).await?;
    let url = format!("{meta}/versions/loader/{minecraft_version}/{loader_version}/profile/json");
    let raw: serde_json::Value = lire_json(http, &url).await?;
    let profile = parse_profile(&raw)?;
    Ok((
        raw,
        ResolvedProfile {
            loader_version,
            profile,
        },
    ))
}

async fn latest_stable_loader(
    http: &reqwest::Client,
    meta: &str,
    minecraft_version: &str,
) -> Result<String, FabricError> {
    let url = format!("{meta}/versions/loader/{minecraft_version}");
    let versions: Vec<LoaderVersion> = lire_json(http, &url).await?;

    versions
        .into_iter()
        .find(|v| v.loader.stable)
        .map(|v| v.loader.version)
        .ok_or_else(|| FabricError::NoStableLoader(minecraft_version.to_string()))
}

async fn lire_json<T: DeserializeOwned>(
    http: &reqwest::Client,
    url: &str,
) -> Result<T, FabricError> {
    let octets = lire_metadonnees(http, url).await.map_err(|e| match e {
        MojangError::Http(source) => FabricError::Http(source),
        MojangError::Schema { detail, .. } => FabricError::Schema(detail),
        autre => FabricError::Files(autre),
    })?;
    serde_json::from_slice(&octets).map_err(|e| FabricError::Schema(e.to_string()))
}

fn parse_profile(raw: &serde_json::Value) -> Result<FabricProfile, FabricError> {
    FabricProfile::deserialize(raw).map_err(|e| FabricError::Schema(e.to_string()))
}

async fn load_cached_profile(path: &Path) -> Option<ResolvedProfile> {
    let bytes = fs::read(path).await.ok()?;
    let cached: CachedProfile = serde_json::from_slice(&bytes).ok()?;
    let profile = parse_profile(&cached.profile).ok()?;
    Some(ResolvedProfile {
        loader_version: cached.loader_version,
        profile,
    })
}

/// Best-effort : sans cache, on perd seulement le repli hors ligne.
async fn save_cached_profile(path: &Path, loader_version: &str, profile: serde_json::Value) {
    let cached = CachedProfile {
        loader_version: loader_version.to_string(),
        profile,
    };
    let result = async {
        let bytes = serde_json::to_vec(&cached).map_err(std::io::Error::other)?;
        ecrire_atomique(path, &bytes).await
    }
    .await;
    if let Err(e) = result {
        tracing::warn!("profil Fabric non mis en cache ({}) : {e}", path.display());
    }
}

/// `group:artifact:version[:classifier]` → chemin Maven relatif.
/// Ex : `com.mojang:authlib:6.0.54` → `com/mojang/authlib/6.0.54/authlib-6.0.54.jar`.
fn maven_relative_path(name: &str) -> Result<PathBuf, FabricError> {
    let parts: Vec<&str> = name.split(':').collect();
    let (group, artifact, version, classifier) = match parts.as_slice() {
        [g, a, v] => (*g, *a, *v, None),
        [g, a, v, c] => (*g, *a, *v, Some(*c)),
        _ => return Err(FabricError::InvalidMaven(name.into())),
    };
    if [group, artifact, version].iter().any(|s| s.is_empty()) {
        return Err(FabricError::InvalidMaven(name.into()));
    }

    let mut path = PathBuf::new();
    for seg in group.split('.') {
        path.push(seg);
    }
    path.push(artifact);
    path.push(version);
    path.push(match classifier {
        Some(c) => format!("{artifact}-{version}-{c}.jar"),
        None => format!("{artifact}-{version}.jar"),
    });
    Ok(path)
}

fn build_url(repo_base: &str, maven_path: &Path) -> String {
    let trimmed = repo_base.trim_end_matches('/');
    let rel = maven_path.to_string_lossy().replace('\\', "/");
    format!("{trimmed}/{rel}")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn maven_path_basic() {
        let p = maven_relative_path("net.fabricmc:fabric-loader:0.16.10").unwrap();
        let s = p.to_string_lossy().replace('\\', "/");
        assert_eq!(
            s,
            "net/fabricmc/fabric-loader/0.16.10/fabric-loader-0.16.10.jar"
        );
    }

    #[test]
    fn maven_path_translates_dotted_group() {
        let p = maven_relative_path("com.mojang:authlib:6.0.54").unwrap();
        let s = p.to_string_lossy().replace('\\', "/");
        assert_eq!(s, "com/mojang/authlib/6.0.54/authlib-6.0.54.jar");
    }

    #[test]
    fn maven_path_with_classifier() {
        let p = maven_relative_path("org.lwjgl:lwjgl:3.3.3:natives-windows").unwrap();
        let s = p.to_string_lossy().replace('\\', "/");
        assert_eq!(s, "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-windows.jar");
    }

    #[test]
    fn maven_path_rejects_garbage() {
        assert!(maven_relative_path("pas-un-nom-maven").is_err());
        assert!(maven_relative_path("a::1").is_err());
    }

    #[test]
    fn build_url_normalises_trailing_slash() {
        let p = std::path::PathBuf::from("a/b/c.jar");
        assert_eq!(
            build_url("https://maven.fabricmc.net/", &p),
            "https://maven.fabricmc.net/a/b/c.jar"
        );
        assert_eq!(
            build_url("https://maven.fabricmc.net", &p),
            "https://maven.fabricmc.net/a/b/c.jar"
        );
    }

    fn profil(jar: &str) -> String {
        format!(r#"{{"mainClass":"Knot","libraries":[{{"name":"a:{jar}:1","url":"u"}}]}}"#)
    }

    /// Fabric Meta répond : loader stable retenu et rangé. Il se tait ensuite :
    /// 3 s d'attente au plus, puis ce profil.
    #[tokio::test]
    async fn profil_du_cache_quand_fabric_se_tait() {
        use super::super::mojang::serveur_essai::{corps, lancer, muet};
        use std::time::{Duration, Instant};

        let base = lancer(|chemin, _, connexion| match chemin {
            "/versions/loader/26.3" => corps(
                connexion,
                br#"[{"loader":{"version":"0.21.0-beta","stable":false}},
                     {"loader":{"version":"0.20.1","stable":true}}]"#,
            ),
            "/versions/loader/26.3/0.20.1/profile/json" => {
                corps(connexion, profil("loader").as_bytes())
            }
            autre => panic!("demande inattendue : {autre}"),
        });
        let muette = lancer(|_, _, _| muet());
        let dir = std::env::temp_dir().join(format!("reborn-fabric-test-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let http = reqwest::Client::new();

        let frais = resolve_profile_depuis(&http, &base, &dir, "26.3")
            .await
            .unwrap();
        assert_eq!(frais.loader_version, "0.20.1");

        let debut = Instant::now();
        let connu = resolve_profile_depuis(&http, &muette, &dir, "26.3")
            .await
            .unwrap();
        assert!(debut.elapsed() < Duration::from_millis(3800));
        assert_eq!(connu.loader_version, "0.20.1");
        assert_eq!(connu.profile.libraries[0].name, "a:loader:1");
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn parses_profile_with_optional_hashes() {
        let raw = serde_json::json!({
            "id": "fabric-loader-0.19.3-26.2",
            "mainClass": "net.fabricmc.loader.impl.launch.knot.KnotClient",
            "libraries": [
                {"name": "org.ow2.asm:asm:9.10.1", "url": "https://maven.fabricmc.net/",
                 "sha1": "ada2141c0cc52ee8f5c48cd5fa4ce0e794f22236", "size": 126151},
                {"name": "net.fabricmc:intermediary:26.2", "url": "https://maven.fabricmc.net/"}
            ]
        });
        let profile = parse_profile(&raw).unwrap();
        assert_eq!(profile.libraries.len(), 2);
        assert_eq!(profile.libraries[0].size, Some(126151));
        assert!(profile.libraries[1].sha1.is_none());
    }
}

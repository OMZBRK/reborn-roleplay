//! Essai réel de « Jouer » sur les Mac prêtés par GitHub, sans compte ni API
//! (.github/workflows/launcher-mac-jeu.yml).
//!
//! Deux tests ignorés par défaut, réservés à cette machine (cf [`sur_github`]) :
//! - [`preparer`] : les vrais mods du manifest, puis Java, Minecraft, ressources
//!   et Fabric par le vrai `prepare_install`, et un petit monde solo ;
//! - [`jouer`] : la vraie commande (`build_argv`) avec un joueur hors ligne
//!   inventé, jusqu'au menu principal, puis dans un monde solo.
//!
//! Module enfant de `game` : il appelle ses fonctions privées au lieu d'en tenir
//! une copie qui finirait par diverger. Tout ce qui est écrit dans
//! `REBORN_ESSAI_DOSSIER` est BRUT ; le workflow le nettoie avant de le montrer
//! (dépôt public).

use super::*;
use crate::launcher::diagnostics::{LogAnalyzer, Severity};
use futures::StreamExt;
use sha2::{Digest, Sha256};
use std::fmt::Write as _;
use std::time::{Instant, SystemTime};
use tokio::io::{AsyncBufReadExt, AsyncRead, BufReader};

/// Joueur inventé : UUID hors ligne de Mojang (MD5 de « OfflinePlayer:EssaiMac »).
const PSEUDO: &str = "EssaiMac";
const UUID: &str = "c0908e29ca2e316b810d8c4782f19eed";
/// Adresse locale fermée : ni l'API ni un serveur Reborn ne sont contactés.
const NULLE_PART: (&str, u16) = ("127.0.0.1", 9);

const MONDE: &str = "essai";
/// Relevé du banc FPS du mod (`REBORN_FPS_DEBUG`), écrit juste avant qu'il ferme le jeu.
const BANC: &str = "fps_banc.txt";

const MENU_MAX: Duration = Duration::from_secs(240);
const MONDE_MAX: Duration = Duration::from_secs(330);
/// Temps passé dans le monde si le banc n'est pas allé au bout (machine lente).
const MONDE_ASSEZ: Duration = Duration::from_secs(200);

/// Nos quatre mods du manifest 3.2.4 (releases publiques du dépôt). Les autres
/// sont lus dans scripts/modpack-26.3.json : mêmes adresses et mêmes sommes.
const RELEASES: &str = "https://github.com/OMZBRK/reborn-roleplay/releases/download";
const MODS_REBORN: [(&str, &str, &str); 4] = [
    (
        "mods-v3.2.4",
        "reborn-hud-0.5.4.jar",
        "6c2b41f034b5e28b7f7a780ffbf191bdd82cd954815d56ba68edb7eeae8a1df2",
    ),
    (
        "mods-v3.2.4",
        "reborn-combat-2.90.0-r3.jar",
        "804b2bd3ffecfd325d9c4496b78ef4d28298913fb7ba1cd463a62d8192e1dbc2",
    ),
    (
        "mods-v3.2.0",
        "reborn-ost-0.3.0.jar",
        "7bc3ac1d58a5c584316526573f8014c8a625637864ec166916fcd4ba31c9620c",
    ),
    (
        "mods-v3.2.0",
        "reborn-integrity-0.4.0.jar",
        "af67fbf0445ee0610921b63551e0ac88080b5eac1b04bacfaa6f5821c6c4e14b",
    ),
];

/// Personne ne doit lancer ça sur son PC : ça écrit dans le vrai dossier du
/// launcher et ça ouvre le jeu.
fn sur_github() -> PathBuf {
    assert!(
        std::env::var("GITHUB_ACTIONS").as_deref() == Ok("true"),
        "essai réservé aux machines de GitHub (launcher-mac-jeu.yml)"
    );
    let dossier = std::env::var("REBORN_ESSAI_DOSSIER").expect("REBORN_ESSAI_DOSSIER absent");
    std::fs::create_dir_all(&dossier).expect("dossier de l'essai");
    let _ = tracing_subscriber::fmt().with_ansi(false).try_init();
    PathBuf::from(dossier)
}

// ─────────────────────────────── Préparer ───────────────────────────────

struct Fichier {
    nom: String,
    url: String,
    sha256: String,
}

/// Ce que reçoit un joueur qui n'a rien coché : les mods obligatoires.
fn mods_du_joueur(modpack: &str) -> Vec<Fichier> {
    let tiers: Vec<serde_json::Value> = serde_json::from_str(modpack).expect("modpack illisible");
    let champ = |m: &serde_json::Value, k: &str| m[k].as_str().expect(k).to_string();
    let mut mods: Vec<Fichier> = tiers
        .iter()
        .filter(|m| m["required"].as_bool().unwrap_or(true))
        .map(|m| Fichier {
            nom: champ(m, "file"),
            url: champ(m, "url"),
            sha256: champ(m, "sha256"),
        })
        .collect();
    mods.extend(MODS_REBORN.iter().map(|(release, nom, sha256)| Fichier {
        nom: (*nom).into(),
        url: format!("{RELEASES}/{release}/{nom}"),
        sha256: (*sha256).into(),
    }));
    mods
}

async fn telecharger_mod(http: &reqwest::Client, dossier: &Path, f: &Fichier) {
    let dest = dossier.join(&f.nom);
    mojang::download_file(http, &f.url, None, &dest)
        .await
        .unwrap_or_else(|e| panic!("{} : {e}", f.nom));
    let octets = tokio::fs::read(&dest).await.expect("relecture du mod");
    let somme = hex::encode(Sha256::digest(&octets));
    assert_eq!(somme, f.sha256, "{} : somme SHA-256 inattendue", f.nom);
}

async fn installer(auth: &AuthState, dir: &Path, version: &str) -> InstallSetup {
    prepare_install(auth, dir, version, |_, _, _, _| {})
        .await
        .unwrap_or_else(|e| panic!("installation : {e}"))
}

#[tokio::test(flavor = "multi_thread")]
#[ignore = "télécharge Minecraft et les mods : machines de GitHub seulement"]
async fn preparer() {
    let brut = sur_github();
    let dir = data_dir().expect("dossier du launcher");
    let version = minecraft_version();
    let auth = AuthState::new();

    let modpack = Path::new(env!("CARGO_MANIFEST_DIR")).join("../../../scripts/modpack-26.3.json");
    let mods = mods_du_joueur(&std::fs::read_to_string(modpack).expect("modpack-26.3.json"));
    let dossier = dir.join("mods");
    futures::stream::iter(&mods)
        .for_each_concurrent(4, |f| telecharger_mod(&auth.download_http, &dossier, f))
        .await;

    // Première étape de « Jouer » : le launcher ne doit jeter aucun de nos mods.
    let jetes = mods_inspect::purge_incompatible_mods(&dossier, &version).expect("inspection");
    assert!(jetes.is_empty(), "mods jugés incompatibles : {jetes:?}");

    let debut = Instant::now();
    let setup = installer(&auth, &dir, &version).await;
    println!(
        "{} mods posés ; Minecraft {version}, Fabric {}, installés en {} s",
        mods.len(),
        setup.fabric.loader_version,
        debut.elapsed().as_secs()
    );
    let donnees = version_des_donnees(&setup.libraries.client_jar);
    for (fichier, octets) in monde_solo(donnees, &version) {
        let chemin = dir.join("saves").join(MONDE).join(fichier);
        std::fs::create_dir_all(chemin.parent().expect("dossier")).expect("dossier du monde");
        std::fs::write(chemin, octets).expect("monde");
    }
    // Témoin lu par le workflow : un nom de test faux ne lancerait rien, sans erreur.
    std::fs::write(brut.join("pret"), b"").expect("témoin");
}

// ───────────────────────────── Le monde solo ─────────────────────────────

enum Nbt {
    Octet(i8),
    Entier(i32),
    Long(i64),
    Texte(&'static str),
    TexteLibre(String),
    Bloc(Vec<(&'static str, Nbt)>),
}

impl Nbt {
    fn genre(&self) -> u8 {
        match self {
            Nbt::Octet(_) => 1,
            Nbt::Entier(_) => 3,
            Nbt::Long(_) => 4,
            Nbt::Texte(_) | Nbt::TexteLibre(_) => 8,
            Nbt::Bloc(_) => 10,
        }
    }

    fn ecrire(&self, out: &mut Vec<u8>) {
        match self {
            Nbt::Octet(v) => out.extend(v.to_be_bytes()),
            Nbt::Entier(v) => out.extend(v.to_be_bytes()),
            Nbt::Long(v) => out.extend(v.to_be_bytes()),
            Nbt::Texte(v) => ecrire_texte(v, out),
            Nbt::TexteLibre(v) => ecrire_texte(v, out),
            Nbt::Bloc(champs) => {
                for (nom, valeur) in champs {
                    out.push(valeur.genre());
                    ecrire_texte(nom, out);
                    valeur.ecrire(out);
                }
                out.push(0);
            }
        }
    }

    /// Fichier `.dat` de Minecraft : NBT dans un gzip (blocs non compressés).
    fn en_fichier(&self) -> Vec<u8> {
        let mut nbt = vec![self.genre(), 0, 0];
        self.ecrire(&mut nbt);
        let mut gz = vec![0x1f, 0x8b, 8, 0, 0, 0, 0, 0, 0, 0xff];
        let mut blocs = nbt.chunks(0xffff).peekable();
        while let Some(bloc) = blocs.next() {
            let taille = bloc.len() as u16;
            gz.push(u8::from(blocs.peek().is_none()));
            gz.extend(taille.to_le_bytes());
            gz.extend((!taille).to_le_bytes());
            gz.extend(bloc);
        }
        gz.extend(crc32(&nbt).to_le_bytes());
        gz.extend((nbt.len() as u32).to_le_bytes());
        gz
    }
}

fn ecrire_texte(texte: &str, out: &mut Vec<u8>) {
    out.extend((texte.len() as u16).to_be_bytes());
    out.extend(texte.as_bytes());
}

fn crc32(octets: &[u8]) -> u32 {
    !octets.iter().fold(!0u32, |crc, &o| {
        (0..8).fold(crc ^ u32::from(o), |c, _| {
            (c >> 1) ^ (0xEDB8_8320 & (c & 1).wrapping_neg())
        })
    })
}

/// Version des données de Minecraft, lue dans son jar (`version.json`).
fn version_des_donnees(client_jar: &Path) -> i32 {
    let jar = std::fs::File::open(client_jar).expect("jar de Minecraft");
    let mut jar = zip::ZipArchive::new(jar).expect("jar illisible");
    let v: serde_json::Value =
        serde_json::from_reader(jar.by_name("version.json").expect("version.json"))
            .expect("version.json illisible");
    v["world_version"].as_i64().expect("world_version") as i32
}

/// `level.dat` et réglages de génération : ce que l'écran « Créer un monde »
/// écrit, réduit à ce que 26.3 relit. `initialized` à 0 : le jeu choisit
/// lui-même le point d'apparition. Créatif et commandes, pour le banc du mod.
fn monde_solo(donnees: i32, version: &str) -> [(&'static str, Vec<u8>); 2] {
    use Nbt::*;
    let dimension =
        |genre: &'static str, reglages: &'static str, biomes: Vec<(&'static str, Nbt)>| {
            Bloc(vec![
                ("type", Texte(genre)),
                (
                    "generator",
                    Bloc(vec![
                        ("type", Texte("minecraft:noise")),
                        ("settings", Texte(reglages)),
                        ("biome_source", Bloc(biomes)),
                    ]),
                ),
            ])
        };
    let bruit = |preset| {
        vec![
            ("type", Texte("minecraft:multi_noise")),
            ("preset", Texte(preset)),
        ]
    };
    let niveau = Bloc(vec![(
        "Data",
        Bloc(vec![
            ("DataVersion", Entier(donnees)),
            ("version", Entier(19133)),
            (
                "Version",
                Bloc(vec![
                    ("Id", Entier(donnees)),
                    ("Name", TexteLibre(version.into())),
                    ("Series", Texte("main")),
                    ("Snapshot", Octet(0)),
                ]),
            ),
            ("LevelName", Texte("Essai Mac")),
            ("GameType", Entier(1)),
            ("allowCommands", Octet(1)),
            ("initialized", Octet(0)),
            ("Time", Long(0)),
            ("LastPlayed", Long(0)),
            (
                "difficulty_settings",
                Bloc(vec![
                    ("difficulty", Texte("peaceful")),
                    ("hardcore", Octet(0)),
                    ("locked", Octet(0)),
                ]),
            ),
        ]),
    )]);
    let generation = Bloc(vec![
        ("DataVersion", Entier(donnees)),
        (
            "data",
            Bloc(vec![
                ("seed", Long(20_270_115)),
                ("generate_structures", Octet(0)),
                ("bonus_chest", Octet(0)),
                (
                    "dimensions",
                    Bloc(vec![
                        (
                            "minecraft:overworld",
                            dimension(
                                "minecraft:overworld",
                                "minecraft:overworld",
                                bruit("minecraft:overworld"),
                            ),
                        ),
                        (
                            "minecraft:the_nether",
                            dimension(
                                "minecraft:the_nether",
                                "minecraft:nether",
                                bruit("minecraft:nether"),
                            ),
                        ),
                        (
                            "minecraft:the_end",
                            dimension(
                                "minecraft:the_end",
                                "minecraft:end",
                                vec![("type", Texte("minecraft:the_end"))],
                            ),
                        ),
                    ]),
                ),
            ]),
        ),
    ]);
    [
        ("level.dat", niveau.en_fichier()),
        (
            "data/minecraft/world_gen_settings.dat",
            generation.en_fichier(),
        ),
    ]
}

// ───────────────────────── Ce que dit le journal ─────────────────────────

/// Erreurs attendues sans compte ni réseau Reborn, ou sans effet (packs de mods tiers).
const BRUIT: [&str; 9] = [
    "Invalid path in mod resource-pack",
    "Failed to fetch user properties",
    "Failed to retrieve profile key pair",
    "Failed to verify authentication",
    "Couldn't connect to realms",
    "Could not authorize you against Realms",
    "Failed to fetch Realms feature flags",
    "127.0.0.1:9",
    "Connection refused",
];

/// Ce que le journal du jeu a raconté, au fil de l'eau.
#[derive(Default)]
struct Journal {
    analyse: LogAnalyzer,
    fabric: Option<String>,
    modules: Option<usize>,
    mods: Vec<String>,
    /// « OpenGL » ou « Vulkan », puis pilote et carte.
    moteur: Option<String>,
    carte: Option<String>,
    /// Moteurs que Minecraft n'a pas réussi à ouvrir, avec la raison.
    moteurs_refuses: Vec<String>,
    dernier_refus: Option<Duration>,
    menu: Option<Duration>,
    monde: Option<Duration>,
    /// Diagnostics du launcher lui-même (`diagnostics.rs`) : code, texte, fatal.
    diagnostics: Vec<(&'static str, String, bool)>,
    /// Shaders ou pipelines refusés par le pilote.
    shaders: Vec<String>,
    erreurs: Vec<String>,
    bruit: usize,
    /// Avertissements où l'un de nos mods est nommé.
    avertissements: Vec<String>,
}

/// Le message, sans l'heure ni le fil (`[09:21:03] [main/INFO]: …`).
fn message(ligne: &str) -> &str {
    ligne.split_once("]: ").map_or(ligne, |(_, m)| m).trim()
}

fn noter(liste: &mut Vec<String>, texte: &str) {
    let court: String = texte.chars().take(300).collect();
    if liste.len() < 25 && !liste.contains(&court) {
        liste.push(court);
    }
}

impl Journal {
    fn lire(&mut self, ligne: &str, quand: Duration) {
        let msg = message(ligne);
        if let Some(d) = self.analyse.ingest(ligne) {
            let texte = format!("{} {}", d.message, d.details.unwrap_or_default());
            self.diagnostics
                .push((d.code, texte, d.severity == Severity::Fatal));
        }

        if let Some((_, fabric)) = msg.split_once(" with Fabric Loader ") {
            self.fabric.get_or_insert_with(|| fabric.into());
        } else if let Some(n) = msg
            .strip_prefix("Loading ")
            .and_then(|r| r.strip_suffix(" mods:"))
        {
            self.modules = n.parse().ok();
        } else if let Some(m) = ligne.strip_prefix("\t- ") {
            self.mods.push(m.trim().into());
        } else if let Some(r) = msg.strip_prefix("Using graphics backend ") {
            let (nom, pilote) = r.split_once(", using drivers: ").unwrap_or((r, ""));
            self.moteur = Some(nom.into());
            self.carte = Some(pilote.into());
        } else if let Some(carte) = msg.strip_prefix("Using graphics device: ") {
            let pilote = self.carte.take().unwrap_or_default();
            self.carte = Some(format!("{carte}, {pilote}"));
        } else if let Some(nom) = msg.strip_prefix("Failed to create backend ") {
            self.moteurs_refuses.push(nom.into());
            self.dernier_refus = Some(quand);
        } else if msg.starts_with("Failed to create window") {
            self.moteurs_refuses.push(msg.into());
            self.moteur = None;
        } else if ligne.contains("BackendCreationException: ") {
            // La raison suit, sur la ligne de l'exception.
            if let (Some(refus), Some((_, raison))) = (
                self.moteurs_refuses.last_mut(),
                ligne.split_once("BackendCreationException: "),
            ) {
                if !refus.contains(" : ") {
                    let _ = write!(refus, " : {raison}");
                }
            }
        } else if msg.starts_with("title screen v5 :") {
            self.menu.get_or_insert(quand);
        } else if msg.starts_with(PSEUDO) && msg.contains(" logged in with entity id ") {
            self.monde.get_or_insert(quand);
        }

        if msg.starts_with("Couldn't compile") {
            noter(&mut self.shaders, msg);
        }
        if ligne.contains("/ERROR]") || ligne.contains("/FATAL]") {
            if BRUIT.iter().any(|b| ligne.contains(b)) {
                self.bruit += 1;
            } else {
                noter(&mut self.erreurs, msg);
            }
        } else if ligne.contains("/WARN]") && ligne.to_lowercase().contains("reborn") {
            noter(&mut self.avertissements, msg);
        }
    }

    /// Rendu par le processeur, faute de carte : lent, et rien à en conclure.
    fn rendu_logiciel(&self) -> bool {
        self.carte
            .as_deref()
            .is_some_and(|c| c.contains("Software") || c.contains("llvmpipe"))
    }
}

// ─────────────────────────────── Le verdict ───────────────────────────────

#[derive(Clone, Copy, PartialEq, Debug)]
enum Phase {
    Menu,
    Monde,
}

impl Phase {
    fn nom(self) -> &'static str {
        match self {
            Phase::Menu => "menu",
            Phase::Monde => "monde",
        }
    }
}

#[derive(Clone, Copy, PartialEq, Debug)]
enum Fin {
    /// But atteint, puis arrêt comme le bouton « Arrêter le jeu ».
    Arrete,
    /// Le jeu est sorti tout seul (banc terminé, ou plantage).
    Seul,
    /// But non atteint à temps : arrêt forcé.
    TropLong,
    /// Aucun moteur graphique : Minecraft attend derrière sa boîte d'erreur.
    SansImage,
}

#[derive(PartialEq, Debug)]
enum Verdict {
    Reussi,
    /// La machine virtuelle n'a pas de quoi afficher : rien à conclure sur le launcher.
    CarteGraphique(String),
    Memoire(String),
    /// À corriger chez nous.
    ANous(String),
    /// Ni image ni erreur dans le temps donné.
    Muet(String),
}

/// Bibliothèques d'affichage d'Apple et de MoltenVK, dans la pile native d'un
/// plantage de la JVM.
const AFFICHAGE: [&str; 9] = [
    "OpenGL",
    "GLEngine",
    "libGL",
    "Metal",
    "MoltenVK",
    "vulkan",
    "GPUSupport",
    "AGX",
    "IOGPU",
];

fn juger(
    phase: Phase,
    j: &Journal,
    fin: Fin,
    code: Option<i32>,
    plantage_natif: Option<&str>,
) -> Verdict {
    let atteint = match phase {
        Phase::Menu => j.menu,
        Phase::Monde => j.monde,
    };
    let cherche = |codes: &[&str]| {
        j.diagnostics
            .iter()
            .find(|(c, _, _)| codes.contains(c))
            .map(|(c, texte, _)| format!("{c} : {texte}"))
    };

    if fin == Fin::Arrete || (fin == Fin::Seul && atteint.is_some() && code == Some(0)) {
        return Verdict::Reussi;
    }
    if fin == Fin::SansImage || (j.moteur.is_none() && !j.moteurs_refuses.is_empty()) {
        return Verdict::CarteGraphique(j.moteurs_refuses.join(" ; "));
    }
    if let Some(texte) = cherche(&["GPU_DRIVER_ISSUE"]) {
        return Verdict::CarteGraphique(texte);
    }
    if let Some(cadre) = plantage_natif {
        let texte = format!("plantage natif dans {cadre}");
        return if AFFICHAGE.iter().any(|a| cadre.contains(a)) {
            Verdict::CarteGraphique(texte)
        } else {
            Verdict::ANous(texte)
        };
    }
    if let Some(texte) = cherche(&["JVM_OUT_OF_MEMORY"]) {
        return Verdict::Memoire(texte);
    }
    // 137 = tué par le système sans qu'on l'ait demandé.
    if fin == Fin::Seul && code == Some(137) {
        return Verdict::Memoire("jeu tué par macOS (code 137), mémoire épuisée sans doute".into());
    }
    if let Some(texte) = cherche(&["MC_CRASH_REPORT"]) {
        // Un shader refusé par le pilote : à nous s'il vient d'un de nos mods.
        let ours = |t: &str| t.to_lowercase().contains("reborn");
        let affichage = ["OpenGL", "Vulkan", "VK_ERROR", "renderpearl", "glGetError"];
        let par_pilote = affichage.iter().any(|a| texte.contains(a)) || !j.shaders.is_empty();
        return if par_pilote && !ours(&texte) && !j.shaders.iter().any(|s| ours(s)) {
            Verdict::CarteGraphique(texte)
        } else {
            Verdict::ANous(texte)
        };
    }
    if let Some((c, texte, _)) = j.diagnostics.iter().find(|(_, _, fatal)| *fatal) {
        return Verdict::ANous(format!("{c} : {texte}"));
    }
    if fin == Fin::Seul {
        return Verdict::ANous(format!(
            "le jeu s'est fermé tout seul, code {}",
            code.map_or("inconnu".into(), |c| c.to_string())
        ));
    }
    let lent = if j.rendu_logiciel() {
        " (rendu par le processeur, faute de carte graphique)"
    } else {
        ""
    };
    Verdict::Muet(format!("{} non atteint à temps{lent}", phase.nom()))
}

// ────────────────────────────── La mémoire ──────────────────────────────

/// Plus hautes valeurs vues pendant un essai, en Mo.
#[derive(Default)]
struct Memoire {
    /// Empreinte (colonne MEM de `top`, « Mémoire » du Moniteur d'activité) :
    /// ce que coûte vraiment le jeu, mémoire compressée et graphique comprises.
    empreinte: u64,
    residente: u64,
    echange: u64,
    /// 1 normale, 2 tendue, 4 critique.
    pression: u64,
}

/// « 2831M+ », « 1,5G », « 1024.00M » → Mo.
fn en_mo(texte: &str) -> Option<u64> {
    let t = texte.trim().trim_end_matches(['+', '-']).replace(',', ".");
    let unite = t.chars().last()?;
    let nombre: f64 = t.trim_end_matches(char::is_alphabetic).parse().ok()?;
    Some(match unite {
        'K' => nombre / 1024.0,
        'M' => nombre,
        'G' => nombre * 1024.0,
        _ => nombre / 1024.0 / 1024.0,
    } as u64)
}

impl Memoire {
    async fn relever(&mut self, pid: &str) {
        let args_top = ["-l", "1", "-pid", pid, "-stats", "mem"];
        let args_ps = ["-o", "rss=", "-p", pid];
        let args_systeme = ["-n", "vm.swapusage", "kern.memorystatus_vm_pressure_level"];
        let (top, ps, systeme) = tokio::join!(
            commande("top", &args_top),
            commande("ps", &args_ps),
            commande("sysctl", &args_systeme),
        );
        let empreinte = top.lines().last().and_then(en_mo).unwrap_or(0);
        let residente = ps.trim().parse::<u64>().unwrap_or(0) / 1024;
        let echange = systeme
            .split_once("used = ")
            .and_then(|(_, r)| en_mo(r.split_whitespace().next()?))
            .unwrap_or(0);
        let pression = systeme.lines().last().and_then(|l| l.trim().parse().ok());
        self.empreinte = self.empreinte.max(empreinte);
        self.residente = self.residente.max(residente);
        self.echange = self.echange.max(echange);
        self.pression = self.pression.max(pression.unwrap_or(0));
    }
}

/// Sortie d'une commande de macOS, vide si elle échoue ou ne répond pas : une
/// demande d'autorisation à l'écran ne doit pas bloquer l'essai.
async fn commande(programme: &str, args: &[&str]) -> String {
    let sortie = Command::new(programme)
        .args(args)
        .stdin(Stdio::null())
        .kill_on_drop(true)
        .output();
    match tokio::time::timeout(Duration::from_secs(10), sortie).await {
        Ok(Ok(s)) => String::from_utf8_lossy(&s.stdout).into_owned(),
        _ => String::new(),
    }
}

// ─────────────────────────────── Jouer ───────────────────────────────

struct Atelier {
    brut: PathBuf,
    dir: PathBuf,
    version: String,
    donnees: i32,
    setup: InstallSetup,
    prefs: Preferences,
    fin: Instant,
}

/// Essai témoin : Minecraft et Fabric, dossier de mods vide.
const SANS_MODS: &str = "sans-mods";

struct Bilan {
    phase: Phase,
    demande: Option<&'static str>,
    journal: Journal,
    memoire: Memoire,
    duree: Duration,
    fin: Fin,
    code: Option<i32>,
    verdict: Verdict,
    banc: Option<String>,
}

impl Atelier {
    fn reste(&self) -> Duration {
        self.fin.saturating_duration_since(Instant::now())
    }

    /// Réglages d'une partie déjà ouverte une fois : sans eux, le jeu s'arrête
    /// d'abord sur l'écran d'accessibilité de Mojang, qu'il faut fermer à la main.
    /// Distance de vue réduite, la machine n'a que trois ou quatre cœurs.
    fn ecrire_options(&self) {
        let options = format!(
            "version:{}\nonboardAccessibility:false\nstartedCleanly:true\npauseOnLostFocus:false\n\
             tutorialStep:none\nrenderDistance:6\nsimulationDistance:5\n",
            self.donnees
        );
        std::fs::write(self.dir.join("options.txt"), options).expect("options.txt");
    }

    async fn photo(&self, nom: &str) {
        let chemin = self.brut.join(format!("{nom}.png"));
        commande("screencapture", &["-x", &chemin.display().to_string()]).await;
    }

    /// Appuie sur une touche dans la fenêtre du jeu (code de touche Apple).
    async fn touche(&self, pid: &str, code: &str) {
        let script = format!(
            "tell application \"System Events\"\n\
             set frontmost of (first process whose unix id is {pid}) to true\n\
             delay 0.5\nkey code {code}\nend tell"
        );
        commande("osascript", &["-e", &script]).await;
    }

    /// Lance le jeu une fois, comme « Jouer », et suit ce qui se passe. `demande` :
    /// un moteur graphique imposé, ou [`SANS_MODS`].
    async fn essayer(&self, phase: Phase, demande: Option<&'static str>) -> Bilan {
        let nom = match demande {
            Some(m) => format!("{}-{m}", phase.nom()),
            None => phase.nom().to_string(),
        };
        self.ecrire_options();
        let banc = self.dir.join(BANC);
        let _ = std::fs::remove_file(&banc);
        let _ = std::fs::remove_dir_all(self.dir.join("screenshots"));

        let jetons = PlayTokens {
            main: self.dir.join(".reborn-play-token"),
            dev: None,
            scope: None,
            server_id: None,
            adresse: Some(jvm::ServerAddress {
                host: NULLE_PART.0.into(),
                port: NULLE_PART.1,
            }),
            targets: Vec::new(),
        };
        let mut argv = build_argv(
            &self.setup,
            &self.version,
            &self.dir,
            &self.prefs,
            &Identity {
                username: PSEUDO,
                uuid: UUID,
                is_staff: false,
            },
            DEV_PLACEHOLDER_TOKEN.into(),
            &jetons,
            &format!("http://{}:{}", NULLE_PART.0, NULLE_PART.1),
        );
        if demande == Some(SANS_MODS) {
            let vide = self.dir.join("mods-aucun");
            std::fs::create_dir_all(&vide).expect("dossier de mods vide");
            argv.insert(0, format!("-Dfabric.modsFolder={}", vide.display()));
        } else if let Some(moteur) = demande {
            // Minecraft refuse l'argument en double : celui du launcher s'efface.
            if let Some(i) = argv.iter().position(|a| a == jvm::MOTEUR_GRAPHIQUE) {
                argv.drain(i..i + 2);
            }
            argv.extend([jvm::MOTEUR_GRAPHIQUE.into(), moteur.into()]);
        }
        let mut java = Command::new(&self.setup.java_path);
        // L'environnement d'une application ouverte depuis le Finder : ni les
        // DYLD_* de cargo, ni les variables de GitHub (la JVM en recopie dans
        // ses rapports de plantage).
        java.env_clear()
            .env("PATH", "/usr/bin:/bin:/usr/sbin:/sbin");
        for nom in ["HOME", "USER", "LOGNAME", "SHELL", "TMPDIR"] {
            java.envs(std::env::var_os(nom).map(|v| (nom, v)));
        }
        if phase == Phase::Monde {
            argv.extend(["--quickPlaySingleplayer".into(), MONDE.into()]);
            java.env("REBORN_FPS_DEBUG", "1").env("REBORN_FPS_RD", "6");
        }

        println!("--- {nom} : le jeu démarre");
        let (depart, horloge) = (Instant::now(), SystemTime::now());
        let mut enfant = java
            .args(&argv)
            .stdout(Stdio::piped())
            .stderr(Stdio::piped())
            .stdin(Stdio::null())
            .current_dir(&self.dir)
            .kill_on_drop(true)
            .spawn()
            .unwrap_or_else(|e| panic!("{}", spawn_error(&self.setup.java_path, &e)));
        let pid = enfant.id().unwrap_or(0).to_string();
        let (tx, mut rx) = mpsc::unbounded_channel();
        suivre(enfant.stdout.take().expect("stdout"), depart, tx.clone());
        suivre(enfant.stderr.take().expect("stderr"), depart, tx);

        let limite = match phase {
            Phase::Menu => MENU_MAX,
            Phase::Monde => MONDE_MAX,
        }
        .min(self.reste());
        let mut journal = Journal::default();
        let mut texte = String::new();
        let mut memoire = Memoire::default();
        let mut battement = tokio::time::interval(Duration::from_secs(1));
        battement.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);
        let (mut releve, mut photo) = (Duration::ZERO, Duration::from_secs(15));
        let mut au_menu = None;

        let (fin, statut) = loop {
            tokio::select! {
                statut = enfant.wait() => break (Fin::Seul, statut.ok()),
                Some((quand, ligne)) = rx.recv() => {
                    journal.lire(&ligne, quand);
                    let _ = writeln!(texte, "{ligne}");
                    continue;
                }
                _ = battement.tick() => {}
            }
            let t = depart.elapsed();
            if t >= releve {
                memoire.relever(&pid).await;
                releve = t + Duration::from_secs(5);
            }
            if t >= photo {
                self.photo(&format!("{nom}-{:03}s", t.as_secs())).await;
                photo = t + Duration::from_secs(15);
            }

            let fin = match phase {
                // Sans nos mods, pas de repère du menu : une fenêtre ouverte qui
                // tient suffit à dire que Minecraft marche ici.
                Phase::Menu if demande == Some(SANS_MODS) => {
                    if journal.moteur.is_some() {
                        au_menu.get_or_insert(t);
                    }
                    au_menu
                        .filter(|m| t > *m + Duration::from_secs(20))
                        .map(|_| Fin::Arrete)
                }
                Phase::Menu if journal.menu.is_some_and(|m| t > m + Duration::from_secs(5)) => {
                    if au_menu.is_none() {
                        // Écran d'accroche, une touche, le menu, puis la capture du jeu (F2).
                        self.photo(&format!("{nom}-titre")).await;
                        self.touche(&pid, "49").await;
                        tokio::time::sleep(Duration::from_secs(4)).await;
                        self.photo(&format!("{nom}-entrees")).await;
                        self.touche(&pid, "120").await;
                        au_menu = Some(depart.elapsed());
                    }
                    // Encore un peu, pour une mémoire stable et voir s'il tient.
                    au_menu
                        .filter(|m| t > *m + Duration::from_secs(15))
                        .map(|_| Fin::Arrete)
                }
                Phase::Monde if journal.monde.is_some_and(|m| t > m + MONDE_ASSEZ) => {
                    Some(Fin::Arrete)
                }
                _ => None,
            };
            let sans_image = journal.moteurs_refuses.len() >= 2 && journal.moteur.is_none();
            let fin = match fin {
                Some(fin) => fin,
                None if sans_image
                    && journal
                        .dernier_refus
                        .is_some_and(|r| t > r + Duration::from_secs(5)) =>
                {
                    Fin::SansImage
                }
                // Dans le monde, mais plus le temps de finir le banc : c'est atteint.
                None if t > limite && phase == Phase::Monde && journal.monde.is_some() => {
                    Fin::Arrete
                }
                None if t > limite => Fin::TropLong,
                None => continue,
            };
            self.photo(&format!("{nom}-fin")).await;
            // Même arrêt que `launcher_stop_game`.
            let _ = enfant.start_kill();
            let statut = tokio::time::timeout(STOP_TIMEOUT, enfant.wait()).await;
            break (fin, statut.ok().and_then(Result::ok));
        };
        let duree = depart.elapsed();
        let code = statut.and_then(code_de_sortie);
        while let Ok(Some((quand, ligne))) =
            tokio::time::timeout(PIPELINE_DRAIN_TIMEOUT, rx.recv()).await
        {
            journal.lire(&ligne, quand);
            let _ = writeln!(texte, "{ligne}");
        }
        if fin == Fin::Seul && code != Some(0) {
            self.photo(&format!("{nom}-fin")).await;
            // Le temps que macOS écrive son rapport de plantage : souvent plus de
            // dix secondes sur ces machines, et sans lui on ne sait rien.
            for _ in 0..12 {
                tokio::time::sleep(Duration::from_secs(4)).await;
                if self.ramasser(&nom, horloge).is_some() {
                    break;
                }
            }
        }
        std::fs::write(self.brut.join(format!("journal-{nom}.txt")), &texte).expect("journal");
        let plantage = self.ramasser(&nom, horloge);

        let verdict = juger(phase, &journal, fin, code, plantage.as_deref());
        println!("--- {nom} : {verdict:?} après {} s", duree.as_secs());
        Bilan {
            phase,
            demande,
            journal,
            memoire,
            duree,
            fin,
            code,
            verdict,
            banc: std::fs::read_to_string(&banc).ok(),
        }
    }

    /// Copie captures du jeu et rapports de plantage de cet essai ; rend le
    /// « Problematic frame » de la JVM, ou à défaut la cause vue par macOS.
    fn ramasser(&self, nom: &str, depuis: SystemTime) -> Option<String> {
        let rapports_apple = std::env::var("HOME")
            .map(|h| Path::new(&h).join("Library/Logs/DiagnosticReports"))
            .unwrap_or_default();
        let mut cadre = None;
        for (dossier, prefixe, suffixe) in [
            (self.dir.join("screenshots"), "", ".png"),
            (self.dir.join("crash-reports"), "crash-", ".txt"),
            (self.dir.clone(), "hs_err_pid", ".log"),
            (rapports_apple, "java", ".ips"),
        ] {
            for f in std::fs::read_dir(dossier).into_iter().flatten().flatten() {
                let fichier = f.file_name().to_string_lossy().into_owned();
                let recent = f
                    .metadata()
                    .and_then(|m| m.modified())
                    .is_ok_and(|m| m >= depuis);
                if !recent || !fichier.starts_with(prefixe) || !fichier.ends_with(suffixe) {
                    continue;
                }
                let _ = std::fs::copy(f.path(), self.brut.join(format!("{nom}-jeu-{fichier}")));
                if prefixe == "hs_err_pid" {
                    let rapport = std::fs::read(f.path()).unwrap_or_default();
                    cadre = cadre_du_plantage(&String::from_utf8_lossy(&rapport));
                } else if suffixe == ".ips" && cadre.is_none() {
                    cadre = std::fs::read_to_string(f.path())
                        .ok()
                        .and_then(|t| cause_apple(&t));
                }
            }
        }
        cadre
    }

    /// Un essai, puis un autre avec Vulkan si OpenGL a pu être en cause.
    async fn avec_repli(&self, phase: Phase, moteur: Option<&'static str>) -> Vec<Bilan> {
        let mut bilans = vec![self.essayer(phase, moteur).await];
        let b = &bilans[0];
        let affichage = matches!(b.verdict, Verdict::CarteGraphique(_) | Verdict::Muet(_));
        // Minecraft essaie déjà Vulkan tout seul quand OpenGL refuse de s'ouvrir.
        let vulkan_vu =
            b.journal.moteur.as_deref() == Some("Vulkan") || b.journal.moteurs_refuses.len() >= 2;
        if affichage && !vulkan_vu && moteur.is_none() && self.reste() > Duration::from_secs(120) {
            bilans.push(self.essayer(phase, Some("vulkan")).await);
        }
        bilans
    }
}

/// Cause d'un arrêt brutal lue dans un rapport de macOS (`.ips` : une ligne
/// d'en-tête, puis un JSON). La JVM n'écrit rien elle-même quand une bibliothèque
/// du système appelle `abort` (code 134).
fn cause_apple(rapport: &str) -> Option<String> {
    let json: serde_json::Value = serde_json::from_str(rapport.split_once('\n')?.1).ok()?;
    let mut morceaux: Vec<String> = json["asi"]
        .as_object()
        .into_iter()
        .flatten()
        .flat_map(|(_, lignes)| lignes.as_array().into_iter().flatten())
        .filter_map(|l| l.as_str())
        .map(|l| l.chars().take(300).collect())
        .collect();
    let images = json["usedImages"].as_array();
    let fil = json["faultingThread"].as_u64().unwrap_or(0) as usize;
    let mut pile = Vec::new();
    for appel in json["threads"][fil]["frames"].as_array()?.iter().take(24) {
        let image = appel["imageIndex"]
            .as_u64()
            .and_then(|i| images?.get(i as usize)?["name"].as_str())
            .unwrap_or("?");
        pile.push(format!(
            "{image} {}",
            appel["symbol"].as_str().unwrap_or("?")
        ));
    }
    morceaux.push(pile.join(" < "));
    Some(morceaux.join(" | "))
}

/// Où la JVM a planté, avec la bibliothèque d'affichage qui l'y a menée s'il y
/// en a une dans la pile (le cadre fautif est souvent un `memmove` du système).
fn cadre_du_plantage(rapport: &str) -> Option<String> {
    let mut lignes = rapport.lines();
    lignes.find(|l| l.contains("Problematic frame"))?;
    let cadre = lignes.next()?.trim_start_matches('#').trim();
    let affichage = lignes
        .skip_while(|l| !l.starts_with("Native frames"))
        .take_while(|l| !l.trim().is_empty())
        .find(|l| AFFICHAGE.iter().any(|a| l.contains(a)));
    Some(match affichage {
        Some(appel) => format!("{cadre}, venu de {}", appel.trim()),
        None => cadre.to_string(),
    })
}

/// Envoie chaque ligne d'un flux du jeu, datée à sa lecture.
fn suivre(
    flux: impl AsyncRead + Unpin + Send + 'static,
    depart: Instant,
    tx: mpsc::UnboundedSender<(Duration, String)>,
) {
    tokio::spawn(async move {
        let mut flux = BufReader::new(flux);
        let mut octets = Vec::new();
        while matches!(flux.read_until(b'\n', &mut octets).await, Ok(n) if n > 0) {
            let ligne = String::from_utf8_lossy(&octets).trim_end().to_string();
            let _ = tx.send((depart.elapsed(), ligne));
            octets.clear();
        }
    });
}

#[tokio::test(flavor = "multi_thread")]
#[ignore = "ouvre Minecraft : machines de GitHub seulement"]
async fn jouer() {
    let brut = sur_github();
    let secondes = |nom: &str| std::env::var(nom).ok().and_then(|v| v.parse::<u64>().ok());
    // Heure de fin donnée par le workflow, pour garder le temps de tout rendre.
    let maintenant = SystemTime::now()
        .duration_since(SystemTime::UNIX_EPOCH)
        .expect("horloge")
        .as_secs();
    let budget = secondes("REBORN_ESSAI_FIN").map_or(600, |f| f.saturating_sub(maintenant));
    assert!(
        budget > 120,
        "préparation trop longue : {budget} s ne suffisent pas pour essayer, relancer"
    );

    let dir = data_dir().expect("dossier du launcher");
    let version = minecraft_version();
    // Deuxième passage, tout est déjà là : ce que vit un joueur à chaque lancement.
    let debut = Instant::now();
    let setup = installer(&AuthState::new(), &dir, &version).await;
    println!("installation relue en {} s", debut.elapsed().as_secs());

    let mut prefs = Preferences::default();
    let conseil = prefs.ram_mb;
    if let Some(mo) = secondes("REBORN_ESSAI_XMX_MO") {
        prefs.ram_mb = mo as u32;
    }
    let xmx = crate::hardware::clamp_ram_mb(prefs.ram_mb, crate::hardware::total_ram_mb());
    let atelier = Atelier {
        brut,
        dir,
        version,
        donnees: version_des_donnees(&setup.libraries.client_jar),
        setup,
        prefs,
        fin: Instant::now() + Duration::from_secs(budget),
    };

    let mut bilans = atelier.avec_repli(Phase::Menu, None).await;
    // Fermé avant même d'ouvrir une fenêtre : est-ce nous, ou Minecraft sur cette
    // machine ? Le même jeu sans aucun mod tranche. Puis nos mods en OpenGL, sans
    // laisser Minecraft interroger Vulkan.
    if bilans.last().is_some_and(ferme_sans_fenetre) {
        let temoin = atelier.essayer(Phase::Menu, Some(SANS_MODS)).await;
        let sans_nous = ferme_sans_fenetre(&temoin);
        bilans.push(temoin);
        bilans.push(atelier.essayer(Phase::Menu, Some("opengl")).await);
        if sans_nous {
            for b in bilans.iter_mut().filter(|b| ferme_sans_fenetre(b)) {
                if let Verdict::ANous(t) = &b.verdict {
                    b.verdict = Verdict::CarteGraphique(format!("sans aucun mod non plus ; {t}"));
                }
            }
        }
    }
    let menu = bilans.last().expect("un essai");
    if menu.verdict == Verdict::Reussi && atelier.reste() > Duration::from_secs(90) {
        let moteur = menu.demande;
        bilans.extend(atelier.avec_repli(Phase::Monde, moteur).await);
    }

    let poses = mods_inspect::inspect_mods_folder(&atelier.dir.join("mods"), &atelier.version)
        .expect("dossier mods");
    let ids: Vec<String> = poses.into_iter().filter_map(|m| m.mod_id).collect();
    let resume = resumer(&bilans, &ids, xmx, conseil);
    std::fs::write(atelier.brut.join("resume.md"), &resume).expect("resume.md");

    let defauts = annoncer(&bilans);
    assert!(defauts.is_empty(), "à corriger : {}", defauts.join(" | "));
}

// ────────────────────────────── Le résumé ──────────────────────────────

/// Le dernier essai de cette phase, sans compter le témoin sans mods.
fn dernier(bilans: &[Bilan], phase: Phase) -> Option<&Bilan> {
    bilans
        .iter()
        .rfind(|b| b.phase == phase && b.demande != Some(SANS_MODS))
}

/// Sorti tout seul sans avoir ouvert le moindre moteur graphique.
fn ferme_sans_fenetre(b: &Bilan) -> bool {
    b.fin == Fin::Seul && b.code != Some(0) && b.journal.moteur.is_none()
}

/// Annotations GitHub. Rend ce qui doit mettre l'essai au rouge : nos défauts,
/// la mémoire, et un menu resté muet sans que la machine l'explique.
fn annoncer(bilans: &[Bilan]) -> Vec<String> {
    let mut defauts = Vec::new();
    for phase in [Phase::Menu, Phase::Monde] {
        let Some(b) = dernier(bilans, phase) else {
            println!("::warning::{} non essayé", phase.nom());
            continue;
        };
        match &b.verdict {
            Verdict::Reussi => {}
            Verdict::CarteGraphique(t) => println!(
                "::warning title=Non concluant::carte graphique de la machine virtuelle : {t}"
            ),
            Verdict::Muet(t) if phase == Phase::Monde || b.journal.rendu_logiciel() => {
                println!("::warning title=Non concluant::{t}")
            }
            Verdict::Muet(t) | Verdict::Memoire(t) | Verdict::ANous(t) => {
                defauts.push(format!("{} : {t}", phase.nom()))
            }
        }
    }
    for d in &defauts {
        println!("::error title=À corriger::{d}");
    }
    defauts
}

fn go(mo: u64) -> String {
    if mo == 0 {
        return "?".into();
    }
    format!("{:.1} Go", mo as f64 / 1024.0).replace('.', ",")
}

fn resumer(bilans: &[Bilan], ids: &[String], xmx: u32, conseil: u32) -> String {
    let mut r = String::new();
    let atteint = |phase| match dernier(bilans, phase) {
        None => "non essayé".to_string(),
        Some(b) => match (phase, b.journal.menu, b.journal.monde) {
            (Phase::Menu, Some(t), _) | (Phase::Monde, _, Some(t)) => {
                format!("**oui**, {} s après le démarrage", t.as_secs())
            }
            _ => "**non**".to_string(),
        },
    };
    let _ = writeln!(r, "- Menu principal atteint : {}", atteint(Phase::Menu));
    let _ = writeln!(r, "- Monde solo atteint : {}", atteint(Phase::Monde));

    let premier = &bilans[0].journal;
    let charges: Vec<&str> = premier
        .mods
        .iter()
        .filter_map(|m| m.split_whitespace().next())
        .collect();
    let absents: Vec<&str> = ids
        .iter()
        .map(String::as_str)
        .filter(|id| !charges.is_empty() && !charges.contains(id))
        .collect();
    let _ = writeln!(
        r,
        "- Mods : {} posés, {} modules chargés par Fabric Loader {}{}",
        ids.len(),
        premier.modules.map_or("0".into(), |n| n.to_string()),
        premier.fabric.as_deref().unwrap_or("(non démarré)"),
        if absents.is_empty() {
            String::new()
        } else {
            format!(" ; **absents du jeu : {}**", absents.join(", "))
        }
    );
    if !premier.mods.is_empty() {
        let _ = writeln!(r, "- Chargés : {}", premier.mods.join(", "));
    }
    let _ = writeln!(
        r,
        "- Mémoire donnée au jeu : {} (le launcher conseille {} sur cette machine)\n",
        go(xmx.into()),
        go(conseil.into())
    );

    r.push_str("| Essai | Moteur graphique | Mémoire du jeu (max) | Échange (max) | Pression | Arrêt | Verdict |\n");
    r.push_str("|---|---|---|---|---|---|---|\n");
    for b in bilans {
        let moteur = match (&b.journal.moteur, &b.journal.carte) {
            (Some(m), Some(c)) => format!("**{m}** : {c}"),
            (Some(m), None) => format!("**{m}**"),
            _ => "aucun".into(),
        };
        let arret = match b.fin {
            Fin::Arrete => "comme le launcher",
            Fin::Seul => "tout seul",
            Fin::TropLong => "forcé, trop long",
            Fin::SansImage => "forcé, boîte d'erreur",
        };
        let verdict = match &b.verdict {
            Verdict::Reussi => "réussi".to_string(),
            Verdict::CarteGraphique(t) => format!("carte graphique de la machine virtuelle : {t}"),
            Verdict::Memoire(t) => format!("**mémoire** : {t}"),
            Verdict::ANous(t) => format!("**défaut à nous** : {t}"),
            Verdict::Muet(t) => t.clone(),
        };
        let _ = writeln!(
            r,
            "| {}{} ({} s) | {} | {} (résidente {}) | {} | {} | {arret}, code {} | {} |",
            b.phase.nom(),
            match b.demande {
                None => String::new(),
                Some(SANS_MODS) => ", témoin sans aucun mod".into(),
                Some(m) => format!(", {m} forcé"),
            },
            b.duree.as_secs(),
            cellule(&moteur),
            go(b.memoire.empreinte),
            go(b.memoire.residente),
            b.memoire.echange.to_string() + " Mo",
            match b.memoire.pression {
                0 => "?",
                1 => "normale",
                2 => "tendue",
                _ => "critique",
            },
            b.code.map_or("inconnu".into(), |c| c.to_string()),
            cellule(&verdict),
        );
    }

    for b in bilans {
        let j = &b.journal;
        let diagnostics: Vec<String> = j
            .diagnostics
            .iter()
            .map(|(c, t, _)| format!("{c} : {t}"))
            .collect();
        for (titre, lignes) in [
            ("moteurs refusés", &j.moteurs_refuses),
            ("diagnostics du launcher", &diagnostics),
            ("shaders refusés", &j.shaders),
            ("erreurs", &j.erreurs),
            ("avertissements de nos mods", &j.avertissements),
        ] {
            if !lignes.is_empty() {
                let _ = writeln!(
                    r,
                    "\n**{}, {titre}**\n```\n{}\n```",
                    b.phase.nom(),
                    lignes.join("\n").replace("```", "'''")
                );
            }
        }
        if j.bruit > 0 {
            let _ = writeln!(
                r,
                "\n{} : {} erreurs attendues mises de côté (sans compte ni API, ressources de mods tiers).",
                b.phase.nom(),
                j.bruit
            );
        }
        if let Some(banc) = &b.banc {
            let _ = writeln!(r, "\n**Images par seconde**\n```\n{}\n```", banc.trim());
        }
    }
    r
}

/// Une ligne de tableau Markdown : ni retour à la ligne, ni barre verticale.
fn cellule(texte: &str) -> String {
    texte.replace('|', "/").replace(['\n', '\r'], " ")
}

// ───────────────── Tests ordinaires (tous les systèmes) ─────────────────

const DEMARRAGE: &str = "\
[09:21:03] [main/INFO]: Loading Minecraft 26.3 with Fabric Loader 0.20.1
[09:21:03] [main/INFO]: Loading 92 mods:
\t- fabric-api 0.170.0+26.3
\t   |-- fabric-api-base 2.0.4
\t- reborn-hud 0.5.4
[09:21:10] [Render thread/INFO]: Using graphics backend OpenGL, using drivers: 4.1 Metal - 89
[09:21:10] [Render thread/INFO]: Using graphics device: Apple M1 (Apple)
[09:21:11] [Render thread/ERROR]: Invalid path in mod resource-pack x: y, ignoring
[09:21:12] [Render thread/ERROR]: Couldn't compile pipeline (reborn-hud:core/recharge): ";

fn lu(texte: &str) -> Journal {
    let mut j = Journal::default();
    for (i, ligne) in texte.lines().enumerate() {
        j.lire(ligne, Duration::from_secs(i as u64));
    }
    j
}

#[test]
fn journal_du_demarrage() {
    let j = lu(DEMARRAGE);
    assert_eq!(j.fabric.as_deref(), Some("0.20.1"));
    assert_eq!(j.modules, Some(92));
    assert_eq!(j.mods, ["fabric-api 0.170.0+26.3", "reborn-hud 0.5.4"]);
    assert_eq!(j.moteur.as_deref(), Some("OpenGL"));
    assert_eq!(j.carte.as_deref(), Some("Apple M1 (Apple), 4.1 Metal - 89"));
    assert_eq!((j.bruit, j.erreurs.len(), j.shaders.len()), (1, 1, 1));
    assert!(j.menu.is_none() && j.monde.is_none());
}

#[test]
fn reperes_du_menu_et_du_monde() {
    let j = lu("\
[1] [Render thread/INFO]: title screen v5 : 7 vanilla retirés, 5 entrées menu, étage=SPLASH
[2] [Render thread/INFO]: title screen v5 : 5 vanilla retirés, 5 entrées menu, étage=MENU
[3] [Server thread/INFO]: EssaiMac[local:E:17d58c56] logged in with entity id 18 at (13.5, 80.0, 56.5)");
    assert_eq!(j.menu, Some(Duration::ZERO));
    assert_eq!(j.monde, Some(Duration::from_secs(2)));
    assert_eq!(
        juger(Phase::Menu, &j, Fin::Arrete, Some(137), None),
        Verdict::Reussi
    );
    assert_eq!(
        juger(Phase::Monde, &j, Fin::Seul, Some(0), None),
        Verdict::Reussi
    );
    // Monde atteint, puis plantage : pas une réussite.
    let v = juger(Phase::Monde, &j, Fin::Seul, Some(255), None);
    assert!(matches!(v, Verdict::ANous(_)), "{v:?}");
}

#[test]
fn la_carte_graphique_de_la_machine_n_est_pas_notre_defaut() {
    let j = lu("\
[1] [Render thread/ERROR]: Failed to create backend OpenGL
com.mojang.renderpearl.api.device.BackendCreationException: Failed to create OpenGL 3.3 context, got OpenGL 2.1
\tat com.mojang.renderpearl.backend.opengl.GlDevice.<init>(GlDevice.java:90)
[1] [Render thread/ERROR]: Failed to create backend Vulkan
com.mojang.renderpearl.api.device.BackendCreationException: No Vulkan capable devices");
    assert_eq!(j.moteurs_refuses.len(), 2);
    let v = juger(Phase::Menu, &j, Fin::SansImage, Some(137), None);
    assert_eq!(
        v,
        Verdict::CarteGraphique(
            "OpenGL : Failed to create OpenGL 3.3 context, got OpenGL 2.1 ; Vulkan : No Vulkan capable devices"
                .into()
        )
    );

    let fenetre = "\n[2] [main/ERROR]: Failed to create window: \n";
    let j = lu(&format!("{DEMARRAGE}{fenetre}"));
    let v = juger(Phase::Menu, &j, Fin::Seul, Some(0), None);
    assert!(matches!(v, Verdict::CarteGraphique(_)), "{v:?}");

    let j = lu(DEMARRAGE);
    let natif = |cadre| juger(Phase::Menu, &j, Fin::Seul, Some(134), Some(cadre));
    assert!(matches!(
        natif("C  [GLEngine+0x1f2]  gleDraw"),
        Verdict::CarteGraphique(_)
    ));
    assert!(matches!(
        natif("V  [libjvm.dylib+0x1f2]"),
        Verdict::ANous(_)
    ));
}

#[test]
fn nos_defauts_restent_les_notres() {
    let rapport = |exception: &str, avant: &str| {
        lu(&format!(
            "{avant}\n---- Minecraft Crash Report ----\n// Oups\n\nTime: x\nDescription: Initializing game\n\n{exception}"
        ))
    };
    let verdict = |j: &Journal| juger(Phase::Menu, j, Fin::Seul, Some(255), None);
    let vulkan = "java.lang.IllegalStateException: Vulkan device lost";
    assert!(matches!(
        verdict(&rapport(vulkan, "")),
        Verdict::CarteGraphique(_)
    ));
    // Même plantage, mais un shader à nous vient d'être refusé par le pilote.
    assert!(matches!(
        verdict(&rapport(vulkan, DEMARRAGE)),
        Verdict::ANous(_)
    ));
    let mixin = "org.spongepowered.asm.mixin.transformer.throwables.MixinTransformerError: x";
    assert!(matches!(verdict(&rapport(mixin, "")), Verdict::ANous(_)));

    let vide = Journal::default();
    assert!(matches!(verdict(&vide), Verdict::ANous(_)));
    let tue = juger(Phase::Menu, &vide, Fin::Seul, Some(137), None);
    assert!(matches!(tue, Verdict::Memoire(_)));
    let muet = juger(Phase::Menu, &vide, Fin::TropLong, Some(137), None);
    assert!(matches!(muet, Verdict::Muet(_)));
}

#[test]
fn memoire_de_macos_en_mo() {
    assert_eq!(en_mo("2831M+"), Some(2831));
    assert_eq!(en_mo("3G"), Some(3072));
    assert_eq!(en_mo("1024.00M"), Some(1024));
    assert_eq!(en_mo("512K-"), Some(0));
    assert_eq!(en_mo("MEM"), None);
    assert_eq!(en_mo(""), None);
}

#[test]
fn cause_lue_dans_le_rapport_de_macos() {
    let ips = r#"{"app_name":"java"}
{"asi":{"libsystem_c.dylib":["abort() called"]},"faultingThread":1,
 "usedImages":[{"name":"libsystem_kernel.dylib"},{"name":"libMoltenVK.dylib"}],
 "threads":[{"frames":[]},{"frames":[{"imageIndex":0,"symbol":"__pthread_kill"},{"imageIndex":1}]}]}"#;
    let cause = cause_apple(ips).expect("cause");
    assert_eq!(
        cause,
        "abort() called | libsystem_kernel.dylib __pthread_kill < libMoltenVK.dylib ?"
    );
    assert_eq!(cause_apple("pas un rapport"), None);
    let v = juger(
        Phase::Menu,
        &Journal::default(),
        Fin::Seul,
        Some(134),
        Some(&cause),
    );
    assert!(matches!(v, Verdict::CarteGraphique(_)), "{v:?}");
}

#[test]
fn cadre_lu_dans_le_rapport_de_la_jvm() {
    let rapport = "#\n# Problematic frame:\n# C  [libMoltenVK.dylib+0x1]  vk\n#\n";
    assert_eq!(
        cadre_du_plantage(rapport).as_deref(),
        Some("C  [libMoltenVK.dylib+0x1]  vk")
    );
    let rapport = "# Problematic frame:\n# C  [libsystem_platform.dylib+0x1]\n\n\
                   Native frames: (J=compiled)\nC  [libsystem_platform.dylib+0x1]\n\
                   C  [GLEngine+0x2]  glTexSubImage2D\n\nJava frames:\n";
    let cadre = cadre_du_plantage(rapport).expect("cadre");
    assert!(cadre.ends_with("venu de C  [GLEngine+0x2]  glTexSubImage2D"));
    assert_eq!(cadre_du_plantage("rien"), None);
}

#[test]
fn monde_solo_bien_forme() {
    assert_eq!(crc32(b"123456789"), 0xCBF4_3926);
    let [(nom, niveau), (_, generation)] = monde_solo(5023, "26.3");
    assert_eq!(nom, "level.dat");
    for gz in [niveau, generation] {
        assert_eq!(gz[..3], [0x1f, 0x8b, 8]);
        // Un seul bloc, final, non compressé : le NBT est lisible tel quel.
        let taille = u16::from_le_bytes([gz[11], gz[12]]) as usize;
        let nbt = &gz[15..15 + taille];
        assert_eq!((gz[10], gz.len()), (1, 15 + taille + 8));
        assert_eq!(gz[15 + taille..][..4], crc32(nbt).to_le_bytes());
        assert_eq!((nbt[0], nbt[nbt.len() - 1]), (10, 0));
    }
}

#[test]
fn mods_du_manifest() {
    let mods = mods_du_joueur(
        r#"[{"file":"a.jar","url":"https://x/a.jar","sha256":"00","required":true},
            {"file":"b.jar","url":"https://x/b.jar","sha256":"00","required":false}]"#,
    );
    let noms: Vec<&str> = mods.iter().map(|m| m.nom.as_str()).collect();
    assert_eq!((noms.len(), noms[0]), (5, "a.jar"));
    assert!(mods[1].url.ends_with("/mods-v3.2.4/reborn-hud-0.5.4.jar"));
}

#[test]
fn resume_lisible() {
    let bilan = |phase, verdict| Bilan {
        phase,
        demande: None,
        journal: lu(DEMARRAGE),
        memoire: Memoire {
            empreinte: 3277,
            ..Memoire::default()
        },
        duree: Duration::from_secs(60),
        fin: Fin::Seul,
        code: Some(1),
        verdict,
        banc: None,
    };
    let bilans = [bilan(Phase::Menu, Verdict::ANous("a|b\nc".into()))];
    let ids = ["reborn-hud".to_string(), "sodium".to_string()];
    let r = resumer(&bilans, &ids, 3072, 2048);
    assert!(r.contains("Menu principal atteint : **non**"), "{r}");
    assert!(r.contains("Monde solo atteint : non essayé"), "{r}");
    assert!(r.contains("absents du jeu : sodium"), "{r}");
    assert!(r.contains("- Chargés : fabric-api 0.170.0+26.3, reborn-hud 0.5.4"));
    assert!(r.contains("3,2 Go"), "{r}");
    assert!(r.contains("**défaut à nous** : a/b c |"), "{r}");
    assert_eq!(annoncer(&bilans), ["menu : a|b\nc"]);
}

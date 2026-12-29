//! Musiques du mod OST (`reborn/ost/<catégorie>/*.ogg`), en arrière-plan.
//!
//! Plus de 800 Mo sur les 900 du pack, et aucune n'est nécessaire pour
//! entrer : le mod liste les pistes présentes au démarrage du jeu, et une
//! diffusion dont la piste manque ne laisse qu'une ligne dans le journal, sans
//! message à l'écran. « Jouer » ne les attend donc pas :
//!
//! - elles sont vérifiées puis reçues une fois les mods à jour, deux à la fois,
//!   les plus petites d'abord ;
//! - tout s'arrête dès qu'une partie se prépare ou tourne, et pendant une mise
//!   à jour des mods, puis reprend ;
//! - un témoin (`.reborn-verify/musiques.json`) retient taille et date des
//!   pistes vérifiées : elles ne sont pas relues à chaque ouverture, et un
//!   launcher fermé en route reprend où il en était. « Réparer » efface ce
//!   témoin, donc relit tout ;
//! - une piste qui ne vient pas n'est jamais une erreur pour le joueur.
//!
//! Une piste reçue pendant que le jeu est ouvert ne jouera qu'à la partie
//! suivante. Les mods n'ont pas ce régime : eux sont relus en entier, toujours.

use std::collections::{BTreeMap, HashSet};
use std::future::Future;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, AtomicUsize, Ordering};
use std::sync::{LazyLock, Mutex, MutexGuard, PoisonError};
use std::time::{Duration, Instant};

use futures::stream::{self, StreamExt};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use tauri::{AppHandle, Emitter, Manager, Runtime};
use tokio::sync::watch;
use tokio::time::sleep;

use super::mojang::Suivi;
use super::pack::{relever, Releve};
use super::{GameState, DOSSIER_TEMOINS};
use crate::manifest::{download_one, sha256_file, DownloadError, ManifestFile};

/// Avancement envoyé à la page, `null` quand il n'y a plus rien à recevoir.
const EVENEMENT: &str = "musiques:progress";
/// Au-delà, la page et la partie qui se prépare manqueraient de débit.
const RECEPTIONS: usize = 2;
/// Échecs d'affilée après lesquels on laisse le réseau (ou le disque) souffler.
const ECHECS_DE_SUITE: usize = 3;

/// Cadences, réduites dans les tests.
#[derive(Clone, Copy)]
struct Rythme {
    /// Avant de commencer : la page s'ouvre, ou le jeu se prépare.
    depart: Duration,
    /// Entre deux regards sur « une partie tourne-t-elle ? ».
    regard: Duration,
    /// Entre deux annonces à la page.
    annonce: Duration,
    /// Entre deux écritures du témoin pendant une longue réception.
    sauvegarde: Duration,
    /// Repos maximum après la relecture d'une piste.
    repos: Duration,
    /// Attente après des échecs, doublée à chaque fois jusqu'à `relance_max`.
    relance: Duration,
    relance_max: Duration,
}

const RYTHME: Rythme = Rythme {
    depart: Duration::from_secs(3),
    regard: Duration::from_millis(500),
    annonce: Duration::from_secs(1),
    sauvegarde: Duration::from_secs(15),
    repos: Duration::from_millis(200),
    relance: Duration::from_secs(60),
    relance_max: Duration::from_secs(30 * 60),
};

/// Où en sont les musiques, celles déjà sur le disque comprises.
#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MusiquesProgress {
    pub recues: usize,
    pub total: usize,
    pub octets_recus: u64,
    pub octets_total: u64,
}

// ──────────────────────────────────────────────────────
//  Le travail en cours : un seul, remplacé ou arrêté à la demande
// ──────────────────────────────────────────────────────

struct Service {
    /// Monte d'un cran pour arrêter le travail en cours.
    tour: watch::Sender<u64>,
    /// Empreinte de la liste en cours de traitement.
    liste: Mutex<Option<String>>,
    /// Tenu pendant tout le travail : jamais deux à la fois.
    seul: tokio::sync::Mutex<()>,
    /// Dernier avancement, pour une page qui revient sur l'accueil.
    progres: Mutex<Option<MusiquesProgress>>,
    /// Mises à jour des mods en cours (cf [`mettre_en_pause`]).
    pauses: AtomicUsize,
}

static SERVICE: LazyLock<Service> = LazyLock::new(Service::nouveau);

impl Service {
    fn nouveau() -> Self {
        Self {
            tour: watch::Sender::new(0),
            liste: Mutex::new(None),
            seul: tokio::sync::Mutex::new(()),
            progres: Mutex::new(None),
            pauses: AtomicUsize::new(0),
        }
    }

    /// Prend la place du travail en cours, qui s'arrête. `None` si cette liste
    /// est déjà celle en cours.
    fn prendre(&self, empreinte: String) -> Option<(u64, watch::Receiver<u64>)> {
        let mut liste = verrou(&self.liste);
        if liste.as_deref() == Some(&empreinte) {
            return None;
        }
        *liste = Some(empreinte);
        self.tour.send_modify(|t| *t += 1);
        let arret = self.tour.subscribe();
        let tour = *arret.borrow();
        Some((tour, arret))
    }

    /// Travail du tour `tour` fini. Une liste arrivée entre-temps garde sa
    /// place. On compare les tours : le receveur, lui, a déjà vu passer le
    /// changement qui l'a arrêté.
    fn rendre(&self, tour: u64) {
        let mut liste = verrou(&self.liste);
        if *self.tour.borrow() == tour {
            *liste = None;
        }
    }
}

fn verrou<T>(m: &Mutex<T>) -> MutexGuard<'_, T> {
    m.lock().unwrap_or_else(PoisonError::into_inner)
}

pub fn progres() -> Option<MusiquesProgress> {
    verrou(&SERVICE.progres).clone()
}

/// Pause tant que la valeur rendue existe : la mise à jour des mods, que le
/// joueur attend, garde tout le débit.
pub struct Pause(());

pub fn mettre_en_pause() -> Pause {
    SERVICE.pauses.fetch_add(1, Ordering::SeqCst);
    Pause(())
}

impl Drop for Pause {
    fn drop(&mut self) {
        SERVICE.pauses.fetch_sub(1, Ordering::SeqCst);
    }
}

/// Vérifie puis reçoit ces pistes en arrière-plan. Sans effet si la même liste
/// est déjà en cours ; une autre liste prend sa place.
pub fn lancer<R: Runtime>(
    app: &AppHandle<R>,
    http: &reqwest::Client,
    dir: &Path,
    musiques: Vec<ManifestFile>,
) {
    let Some((tour, mut arret)) = SERVICE.prendre(empreinte(&musiques)) else {
        return;
    };
    let (app, http, dir) = (app.clone(), http.clone(), dir.to_path_buf());
    tauri::async_runtime::spawn(async move {
        let _seul = SERVICE.seul.lock().await;
        let occupe =
            || SERVICE.pauses.load(Ordering::SeqCst) > 0 || app.state::<GameState>().is_busy();
        let signaler = |p: Option<MusiquesProgress>| {
            let mut dernier = verrou(&SERVICE.progres);
            if *dernier != p {
                let _ = app.emit(EVENEMENT, &p);
                *dernier = p;
            }
        };
        travailler(
            &http, &dir, &musiques, &mut arret, &occupe, &signaler, RYTHME,
        )
        .await;
        SERVICE.rendre(tour);
    });
}

/// Arrête le travail en cours. Tant que la garde rendue existe, rien ne touche
/// aux pistes ni à leur témoin.
pub async fn arreter() -> tokio::sync::MutexGuard<'static, ()> {
    loop {
        {
            let mut liste = verrou(&SERVICE.liste);
            *liste = None;
            SERVICE.tour.send_modify(|t| *t += 1);
        }
        // Un travail lancé juste avant nous pourrait prendre la place : on le
        // prévient à son tour plutôt que d'attendre qu'il ait tout reçu.
        if let Ok(garde) = tokio::time::timeout(RYTHME.regard, SERVICE.seul.lock()).await {
            return garde;
        }
    }
}

fn empreinte(musiques: &[ManifestFile]) -> String {
    let mut hacheur = Sha256::new();
    for m in musiques {
        hacheur.update(format!("{}|{}|{}\n", m.path, m.sha256, m.url));
    }
    hex::encode(hacheur.finalize())
}

// ──────────────────────────────────────────────────────
//  Témoin
// ──────────────────────────────────────────────────────

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
struct PisteVerifiee {
    sha256: String,
    #[serde(flatten)]
    releve: Releve,
}

/// Les pistes dont le contenu a déjà été vérifié, à la réception ou par une
/// relecture, avec leur taille et leur date à ce moment-là.
#[derive(Debug, Default)]
struct Temoin {
    pistes: BTreeMap<String, PisteVerifiee>,
    a_ecrire: bool,
}

impl Temoin {
    fn chemin(dir: &Path) -> PathBuf {
        dir.join(DOSSIER_TEMOINS).join("musiques.json")
    }

    async fn lire(dir: &Path) -> Self {
        let pistes = match tokio::fs::read(Self::chemin(dir)).await {
            Ok(octets) => serde_json::from_slice(&octets).unwrap_or_default(),
            Err(_) => BTreeMap::new(),
        };
        Self {
            pistes,
            a_ecrire: false,
        }
    }

    fn connait(&self, piste: &ManifestFile, releve: Releve) -> bool {
        self.pistes
            .get(&piste.path)
            .is_some_and(|p| p.releve == releve && p.sha256.eq_ignore_ascii_case(&piste.sha256))
    }

    fn noter(&mut self, piste: &ManifestFile, releve: Releve) {
        self.pistes.insert(
            piste.path.clone(),
            PisteVerifiee {
                sha256: piste.sha256.clone(),
                releve,
            },
        );
        self.a_ecrire = true;
    }

    /// D'un trait, sans point d'attente : un arrêt ne peut pas couper
    /// l'écriture en deux, et `arreter` ne rend la main qu'une fois finie. Un
    /// échec coûte seulement une relecture.
    fn ecrire(&mut self, dir: &Path) {
        if !std::mem::take(&mut self.a_ecrire) {
            return;
        }
        let chemin = Self::chemin(dir);
        let resultat = tokio::task::block_in_place(|| -> std::io::Result<()> {
            std::fs::create_dir_all(dir.join(DOSSIER_TEMOINS))?;
            let provisoire = chemin.with_extension("json.tmp");
            std::fs::write(&provisoire, serde_json::to_vec(&self.pistes)?)?;
            std::fs::rename(&provisoire, &chemin)
        });
        if let Err(e) = resultat {
            tracing::warn!("témoin des musiques non écrit ({e}) : elles seront relues");
        }
    }
}

// ──────────────────────────────────────────────────────
//  Le travail
// ──────────────────────────────────────────────────────

#[derive(Debug, PartialEq, Eq)]
enum Issue {
    /// Tout est là, ou ce qui manque ne viendra pas (cf [`definitif`]).
    Fini,
    /// Une partie ou une mise à jour commence.
    Pause,
    /// Réseau ou disque en panne : on retentera.
    Echec,
}

/// `None` si l'arrêt est demandé avant la fin de `f`, qui est alors abandonné.
async fn ou_arret<T>(arret: &mut watch::Receiver<u64>, f: impl Future<Output = T>) -> Option<T> {
    tokio::select! {
        biased;
        _ = arret.changed() => None,
        v = f => Some(v),
    }
}

async fn attendre(regard: Duration, condition: impl Fn() -> bool) {
    while !condition() {
        sleep(regard).await;
    }
}

async fn travailler(
    http: &reqwest::Client,
    dir: &Path,
    musiques: &[ManifestFile],
    arret: &mut watch::Receiver<u64>,
    occupe: &(impl Fn() -> bool + Sync),
    signaler: &(impl Fn(Option<MusiquesProgress>) + Sync),
    rythme: Rythme,
) {
    let mut temoin = Temoin::lire(dir).await;
    let mut refusees = HashSet::new();
    let mut relance = rythme.relance;
    let mut attente = rythme.depart;
    loop {
        let pret = async {
            sleep(attente).await;
            attendre(rythme.regard, || !occupe()).await;
        };
        if ou_arret(arret, pret).await.is_none() {
            break;
        }
        let passage = async {
            tokio::select! {
                biased;
                // Les réceptions en cours sont abandonnées sur-le-champ : la
                // connexion revient au jeu, la piste repartira du début.
                () = attendre(rythme.regard, occupe) => Issue::Pause,
                issue = passe(http, dir, musiques, &mut temoin, &mut refusees, signaler, rythme) => issue,
            }
        };
        let issue = ou_arret(arret, passage).await;
        temoin.ecrire(dir);
        attente = match issue {
            None | Some(Issue::Fini) => break,
            Some(Issue::Pause) => Duration::ZERO,
            Some(Issue::Echec) => {
                // Rien n'avance : la ligne de l'accueil se tait.
                signaler(None);
                let attente = relance;
                relance = (relance * 2).min(rythme.relance_max);
                attente
            }
        };
    }
    signaler(None);
}

/// Un passage : relit les pistes que le témoin ne connaît pas, puis reçoit
/// celles qui manquent.
async fn passe(
    http: &reqwest::Client,
    dir: &Path,
    musiques: &[ManifestFile],
    temoin: &mut Temoin,
    refusees: &mut HashSet<String>,
    signaler: &(impl Fn(Option<MusiquesProgress>) + Sync),
    rythme: Rythme,
) -> Issue {
    let manquantes = verifier(dir, musiques, temoin, rythme).await;
    let mut a_recevoir: Vec<ManifestFile> = manquantes
        .into_iter()
        .filter(|m| !refusees.contains(&m.sha256))
        .collect();
    if a_recevoir.is_empty() {
        return Issue::Fini;
    }
    // Les petites d'abord : un joueur qui ne laisse que quelques minutes au
    // launcher aura le plus de pistes possible.
    a_recevoir.sort_by_key(|m| m.size);

    let debut = Instant::now();
    let total = musiques.len();
    let octets_total: u64 = musiques.iter().map(|m| m.size).sum();
    let deja = octets_total - a_recevoir.iter().map(|m| m.size).sum::<u64>();
    let mut recues = total - a_recevoir.len();
    let (mut echecs, mut de_suite) = (0usize, 0usize);

    let compteur = std::sync::Arc::new(AtomicU64::new(0));
    let mut receptions = stream::iter(a_recevoir)
        .map(|piste| {
            let (http, dir) = (http.clone(), dir.to_path_buf());
            let mut suivi = Suivi::new(compteur.clone(), piste.size);
            async move {
                let issue = download_one(&http, &piste, &dir, &mut suivi).await;
                (piste, issue)
            }
        })
        .buffer_unordered(RECEPTIONS);
    let mut annonce = tokio::time::interval(rythme.annonce);
    annonce.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Skip);
    let mut sauvegarde = Instant::now();

    let issue = loop {
        tokio::select! {
            arrivee = receptions.next() => match arrivee {
                None => break if echecs == 0 { Issue::Fini } else { Issue::Echec },
                Some((piste, Ok(_))) => {
                    recues += 1;
                    de_suite = 0;
                    // Vérifiée pendant la réception : pas besoin de la relire.
                    if let Some(releve) = relever_posee(dir.join(&piste.path)).await {
                        temoin.noter(&piste, releve);
                    }
                }
                Some((piste, Err(e))) => {
                    tracing::warn!("musique non reçue : {e}");
                    if definitif(&e) {
                        refusees.insert(piste.sha256);
                        continue;
                    }
                    echecs += 1;
                    de_suite += 1;
                    if de_suite >= ECHECS_DE_SUITE {
                        break Issue::Echec;
                    }
                }
            },
            _ = annonce.tick() => {
                signaler(Some(MusiquesProgress {
                    recues,
                    total,
                    octets_recus: (deja + compteur.load(Ordering::Relaxed)).min(octets_total),
                    octets_total,
                }));
                if sauvegarde.elapsed() >= rythme.sauvegarde {
                    temoin.ecrire(dir);
                    sauvegarde = Instant::now();
                }
            }
        }
    };
    tracing::info!(
        target: "duree",
        etape = "musiques_reception",
        ms = debut.elapsed().as_millis() as u64,
        mo = compteur.load(Ordering::Relaxed) / 1_000_000,
        presentes = recues,
        total,
    );
    issue
}

/// Relève une piste reçue, une fois ses octets vraiment sur le disque. Sans
/// ça, une coupure de courant pouvait garder le témoin et une piste vide à la
/// bonne taille, jamais relue. `None` : elle le sera au prochain passage.
async fn relever_posee(piste: PathBuf) -> Option<Releve> {
    let chemin = piste.clone();
    tokio::task::spawn_blocking(move || {
        // Windows n'accepte de vider le tampon que d'un fichier ouvert en écriture.
        std::fs::File::options()
            .write(true)
            .open(chemin)?
            .sync_all()
    })
    .await
    .ok()?
    .ok()?;
    relever(vec![piste]).await.pop().flatten()
}

/// Le serveur répond, mais pas avec la piste attendue (absente, ou différente
/// de celle du manifeste) : la redemander donnerait la même chose. On la laisse
/// jusqu'à la prochaine ouverture du launcher.
fn definitif(e: &DownloadError) -> bool {
    match e {
        DownloadError::HashMismatch { .. } => true,
        DownloadError::Http { source, .. } => {
            matches!(source.status().map(|s| s.as_u16()), Some(403 | 404 | 410))
        }
        _ => false,
    }
}

/// Les pistes absentes ou abîmées. Seules celles que le témoin ne connaît pas
/// sont relues, une à la fois, avec des repos : après l'installation de cette
/// version ou un « Réparer », ce sont 800 Mo, et le launcher sert pendant ce
/// temps-là.
async fn verifier(
    dir: &Path,
    musiques: &[ManifestFile],
    temoin: &mut Temoin,
    rythme: Rythme,
) -> Vec<ManifestFile> {
    let debut = Instant::now();
    let (mut relues, mut octets) = (0usize, 0u64);
    let mut manquantes = Vec::new();
    let mut sauvegarde = Instant::now();
    let releves = relever(musiques.iter().map(|m| dir.join(&m.path)).collect()).await;
    for (piste, releve) in musiques.iter().zip(releves) {
        let Some(releve) = releve else {
            manquantes.push(piste.clone());
            continue;
        };
        if temoin.connait(piste, releve) {
            continue;
        }
        let lecture = Instant::now();
        match sha256_file(&dir.join(&piste.path)).await {
            Ok(Some(vu)) if vu.eq_ignore_ascii_case(&piste.sha256) => temoin.noter(piste, releve),
            _ => manquantes.push(piste.clone()),
        }
        relues += 1;
        octets += releve.taille;
        if sauvegarde.elapsed() >= rythme.sauvegarde {
            temoin.ecrire(dir);
            sauvegarde = Instant::now();
        }
        // Autant de repos que de lecture : le disque reste disponible.
        sleep(lecture.elapsed().min(rythme.repos)).await;
    }
    tracing::info!(
        target: "duree",
        etape = "musiques_verification",
        ms = debut.elapsed().as_millis() as u64,
        fichiers = musiques.len(),
        relues,
        mo_relus = octets / 1_000_000,
        manquantes = manquantes.len(),
    );
    manquantes
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashMap;
    use std::sync::atomic::AtomicBool;
    use std::sync::Arc;
    use tokio::io::{AsyncReadExt, AsyncWriteExt};

    const VITE: Rythme = Rythme {
        depart: Duration::ZERO,
        regard: Duration::from_millis(5),
        annonce: Duration::from_millis(5),
        sauvegarde: Duration::from_millis(5),
        repos: Duration::ZERO,
        relance: Duration::from_millis(20),
        relance_max: Duration::from_millis(40),
    };

    /// Petit serveur de pistes local, qui compte les demandes et peut servir
    /// lentement (moitié du corps, attente, moitié).
    struct Serveur {
        adresse: String,
        demandes: Arc<AtomicUsize>,
        lenteur: Arc<AtomicU64>,
        en_panne: Arc<AtomicBool>,
    }

    impl Serveur {
        async fn ouvrir(contenus: HashMap<String, Vec<u8>>) -> Self {
            let ecoute = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
            let serveur = Self {
                adresse: format!("http://{}", ecoute.local_addr().unwrap()),
                demandes: Arc::default(),
                lenteur: Arc::default(),
                en_panne: Arc::default(),
            };
            let (demandes, lenteur, en_panne) = (
                serveur.demandes.clone(),
                serveur.lenteur.clone(),
                serveur.en_panne.clone(),
            );
            let contenus = Arc::new(contenus);
            tokio::spawn(async move {
                while let Ok((mut prise, _)) = ecoute.accept().await {
                    let (demandes, lenteur, en_panne, contenus) = (
                        demandes.clone(),
                        lenteur.clone(),
                        en_panne.clone(),
                        contenus.clone(),
                    );
                    tokio::spawn(async move {
                        let mut lu = [0u8; 2048];
                        let n = prise.read(&mut lu).await.unwrap_or(0);
                        let demande = String::from_utf8_lossy(&lu[..n]).to_string();
                        demandes.fetch_add(1, Ordering::SeqCst);
                        let chemin = demande.split(' ').nth(1).unwrap_or("/")[1..].to_string();
                        let (code, corps) = if en_panne.load(Ordering::SeqCst) {
                            ("503 En panne", Vec::new())
                        } else {
                            match contenus.get(&chemin) {
                                Some(c) => ("200 OK", c.clone()),
                                None => ("404 Absent", Vec::new()),
                            }
                        };
                        let tete = format!(
                            "HTTP/1.1 {code}\r\ncontent-length: {}\r\nconnection: close\r\n\r\n",
                            corps.len()
                        );
                        let (debut, fin) = corps.split_at(corps.len() / 2);
                        let _ = prise.write_all(tete.as_bytes()).await;
                        let _ = prise.write_all(debut).await;
                        sleep(Duration::from_millis(lenteur.load(Ordering::SeqCst))).await;
                        let _ = prise.write_all(fin).await;
                    });
                }
            });
            serveur
        }

        fn demandes(&self) -> usize {
            self.demandes.load(Ordering::SeqCst)
        }
    }

    fn corps(i: usize) -> Vec<u8> {
        format!("piste {i} ").repeat(400 + i).into_bytes()
    }

    fn nom(i: usize) -> String {
        format!("reborn/ost/combat/piste-{i}.ogg")
    }

    async fn banc(n: usize) -> (PathBuf, Serveur, Vec<ManifestFile>) {
        let dir = std::env::temp_dir().join(format!("reborn-ost-{}", uuid::Uuid::new_v4()));
        std::fs::create_dir_all(&dir).unwrap();
        let serveur = Serveur::ouvrir((0..n).map(|i| (nom(i), corps(i))).collect()).await;
        let pistes = (0..n)
            .map(|i| ManifestFile {
                path: nom(i),
                sha256: hex::encode(Sha256::digest(corps(i))),
                size: corps(i).len() as u64,
                url: format!("{}/{}", serveur.adresse, nom(i)),
                required: true,
            })
            .collect();
        (dir, serveur, pistes)
    }

    /// Un travail complet, sans partie ni arrêt.
    async fn tout_recevoir(dir: &Path, pistes: &[ManifestFile]) -> Vec<Option<MusiquesProgress>> {
        let annonces = Mutex::new(Vec::new());
        let tour = watch::Sender::new(0);
        travailler(
            &reqwest::Client::new(),
            dir,
            pistes,
            &mut tour.subscribe(),
            &|| false,
            &|p| verrou(&annonces).push(p),
            VITE,
        )
        .await;
        annonces.into_inner().unwrap()
    }

    fn intactes(dir: &Path, n: usize) -> usize {
        (0..n)
            .filter(|i| std::fs::read(dir.join(nom(*i))).ok() == Some(corps(*i)))
            .count()
    }

    #[tokio::test(flavor = "multi_thread")]
    async fn les_pistes_arrivent_puis_ne_sont_plus_relues() {
        let (dir, serveur, pistes) = banc(5).await;
        let annonces = tout_recevoir(&dir, &pistes).await;
        assert_eq!(intactes(&dir, 5), 5);
        assert_eq!(serveur.demandes(), 5);
        assert_eq!(annonces.last(), Some(&None), "la ligne disparaît à la fin");
        let vue = annonces.iter().flatten().next().unwrap();
        assert_eq!(vue.total, 5);
        assert_eq!(vue.octets_total, pistes.iter().map(|p| p.size).sum::<u64>());

        // Même taille, même date, autre contenu : si le témoin sert, la piste
        // n'est pas relue et la retouche passe inaperçue.
        let retouchee = dir.join(nom(2));
        let date = std::fs::metadata(&retouchee).unwrap().modified().unwrap();
        let mut faux = corps(2);
        faux[0] = b'X';
        std::fs::write(&retouchee, &faux).unwrap();
        let fichier = std::fs::File::options()
            .write(true)
            .open(&retouchee)
            .unwrap();
        fichier.set_modified(date).unwrap();
        drop(fichier);
        tout_recevoir(&dir, &pistes).await;
        assert_eq!((intactes(&dir, 5), serveur.demandes()), (4, 5));

        // « Réparer » efface les témoins : tout est relu, la piste revient.
        crate::launcher::mojang::force_full_verify(&dir)
            .await
            .unwrap();
        tout_recevoir(&dir, &pistes).await;
        assert_eq!((intactes(&dir, 5), serveur.demandes()), (5, 6));

        // Piste supprimée, ou date changée avec un contenu abîmé : retrouvées.
        std::fs::remove_file(dir.join(nom(0))).unwrap();
        std::fs::write(dir.join(nom(1)), b"abime").unwrap();
        tout_recevoir(&dir, &pistes).await;
        assert_eq!((intactes(&dir, 5), serveur.demandes()), (5, 8));
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[tokio::test(flavor = "multi_thread")]
    async fn rien_n_est_demande_pendant_une_partie() {
        let (dir, serveur, pistes) = banc(4).await;
        serveur.lenteur.store(500, Ordering::SeqCst);
        let partie = Arc::new(AtomicBool::new(true));
        let tour = watch::Sender::new(0);
        let travail = {
            let (dir, pistes, partie) = (dir.clone(), pistes.clone(), partie.clone());
            let mut arret = tour.subscribe();
            tokio::spawn(async move {
                let http = reqwest::Client::new();
                let occupe = || partie.load(Ordering::SeqCst);
                travailler(&http, &dir, &pistes, &mut arret, &occupe, &|_| {}, VITE).await;
            })
        };
        sleep(Duration::from_millis(400)).await;
        assert_eq!(serveur.demandes(), 0, "partie en cours");

        // La partie se ferme : deux pistes à la fois. Une autre commence avant
        // la fin de la première réception : tout est lâché.
        partie.store(false, Ordering::SeqCst);
        while serveur.demandes() < RECEPTIONS {
            sleep(Duration::from_millis(5)).await;
        }
        partie.store(true, Ordering::SeqCst);
        sleep(Duration::from_millis(800)).await;
        assert_eq!((serveur.demandes(), intactes(&dir, 4)), (RECEPTIONS, 0));

        serveur.lenteur.store(0, Ordering::SeqCst);
        partie.store(false, Ordering::SeqCst);
        travail.await.unwrap();
        assert_eq!(intactes(&dir, 4), 4);
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[tokio::test(flavor = "multi_thread")]
    async fn un_launcher_ferme_en_route_reprend_ou_il_en_etait() {
        let (dir, serveur, pistes) = banc(6).await;
        serveur.lenteur.store(60, Ordering::SeqCst);
        // Fermeture : la tâche meurt sans rien pouvoir enregistrer de plus.
        let travail = {
            let (dir, pistes) = (dir.clone(), pistes.clone());
            tokio::spawn(async move { tout_recevoir(&dir, &pistes).await })
        };
        while intactes(&dir, 6) < 3 {
            sleep(Duration::from_millis(5)).await;
        }
        travail.abort();
        let _ = travail.await;
        let (recues, demandes) = (intactes(&dir, 6), serveur.demandes());
        assert!(recues < 6, "le test doit couper avant la fin");

        serveur.lenteur.store(0, Ordering::SeqCst);
        tout_recevoir(&dir, &pistes).await;
        assert_eq!(intactes(&dir, 6), 6);
        assert_eq!(
            serveur.demandes() - demandes,
            6 - recues,
            "seules les pistes manquantes sont redemandées"
        );
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[tokio::test(flavor = "multi_thread")]
    async fn une_piste_introuvable_ou_differente_n_arrete_rien() {
        let (dir, serveur, mut pistes) = banc(4).await;
        pistes[0].url = format!("{}/ailleurs.ogg", serveur.adresse);
        pistes[1].sha256 = "0".repeat(64);
        tout_recevoir(&dir, &pistes).await;
        assert_eq!(intactes(&dir, 4), 2);
        assert_eq!(serveur.demandes(), 4, "une seule demande chacune");
        let _ = std::fs::remove_dir_all(&dir);
    }

    /// Nouveau patch pendant une réception : l'ancienne liste s'arrête, et ne
    /// libère pas la place de la nouvelle. Sinon, chaque vérification suivante
    /// couperait les pistes en cours pour tout reprendre.
    #[tokio::test]
    async fn une_liste_remplacee_ne_libere_pas_la_place_de_la_suivante() {
        let service = Service::nouveau();
        let (ancien_tour, mut ancienne) = service.prendre("ancienne".into()).unwrap();
        assert!(
            service.prendre("ancienne".into()).is_none(),
            "déjà en cours"
        );
        let (tour, nouvelle) = service.prendre("nouvelle".into()).unwrap();
        let jamais = std::future::pending::<()>();
        assert!(ou_arret(&mut ancienne, jamais).await.is_none());
        service.rendre(ancien_tour);
        assert!(service.prendre("nouvelle".into()).is_none(), "en cours");
        assert!(!nouvelle.has_changed().unwrap(), "pas coupée");
        service.rendre(tour);
        assert!(service.prendre("nouvelle".into()).is_some(), "finie");
    }

    #[tokio::test(flavor = "multi_thread")]
    async fn un_arret_rend_la_main_et_laisse_un_temoin_juste() {
        let (dir, serveur, pistes) = banc(4).await;
        serveur.lenteur.store(2_000, Ordering::SeqCst);
        let tour = watch::Sender::new(0);
        let travail = {
            let (dir, pistes) = (dir.clone(), pistes.clone());
            let mut arret = tour.subscribe();
            tokio::spawn(async move {
                let http = reqwest::Client::new();
                travailler(&http, &dir, &pistes, &mut arret, &|| false, &|_| {}, VITE).await;
            })
        };
        sleep(Duration::from_millis(60)).await;
        let demande = Instant::now();
        tour.send_modify(|t| *t += 1);
        travail.await.unwrap();
        assert!(demande.elapsed() < Duration::from_secs(1));
        assert_eq!(Temoin::lire(&dir).await.pistes.len(), 0);
        let _ = std::fs::remove_dir_all(&dir);
    }
}

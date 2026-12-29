//! Vérification du pack de mods : une seule à la fois, partagée par ceux qui
//! l'attendent, et gardée quelques minutes pour l'accueil.
//!
//! Lire et hacher tous les mods occupe le disque : deux passages rapprochés
//! sur l'accueil empilaient deux lectures complètes, et la première finissait
//! pour rien. Ici, qui arrive pendant une vérification reçoit son résultat.
//!
//! La vue « récente » ne sert qu'à l'affichage du bouton. Elle exige que rien
//! n'ait bougé dans `mods/`, et ne remplace jamais le contrôle du départ :
//! « Jouer » redemande une vérification complète (cf PlayButton.tsx).

use std::collections::BTreeMap;
use std::future::Future;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{Duration, Instant, UNIX_EPOCH};

use serde::{Deserialize, Serialize};
use tokio::sync::{Mutex, MutexGuard};

use super::clock::Repere;

/// Taille et date d'un fichier : de quoi voir qu'il a bougé, sans le lire.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub(crate) struct Releve {
    pub taille: u64,
    /// Date de modification, en nanosecondes depuis 1970.
    pub modifie: u64,
}

impl Releve {
    fn de(meta: &std::fs::Metadata) -> Option<Self> {
        let modifie = meta.modified().ok()?.duration_since(UNIX_EPOCH).ok()?;
        meta.is_file().then_some(Self {
            taille: meta.len(),
            modifie: u64::try_from(modifie.as_nanos()).ok()?,
        })
    }
}

/// Relève ces fichiers en un seul aller-retour sur le pool bloquant. `None`
/// pour un fichier absent ou illisible.
pub(crate) async fn relever(chemins: Vec<PathBuf>) -> Vec<Option<Releve>> {
    let total = chemins.len();
    tokio::task::spawn_blocking(move || {
        chemins
            .iter()
            .map(|c| std::fs::metadata(c).ok().as_ref().and_then(Releve::de))
            .collect()
    })
    .await
    .unwrap_or_else(|_| vec![None; total])
}

/// Ce que le disque contenait pendant une vérification : les fichiers exigés
/// par le manifeste, et tout ce qui se trouve dans `mods/` (un jar ajouté
/// compte autant qu'un jar modifié).
#[derive(Debug, Clone, PartialEq, Eq)]
pub(crate) struct EtatPack {
    dir: PathBuf,
    exiges: Vec<String>,
    releves: BTreeMap<String, Option<Releve>>,
}

impl EtatPack {
    pub async fn lire(dir: &Path, exiges: Vec<String>) -> Option<Self> {
        let dir = dir.to_path_buf();
        tokio::task::spawn_blocking(move || {
            let mut releves = BTreeMap::new();
            match std::fs::read_dir(dir.join("mods")) {
                Ok(entrees) => {
                    for entree in entrees {
                        let entree = entree.ok()?;
                        let nom = format!("mods/{}", entree.file_name().to_string_lossy());
                        // `fs::metadata` et non `entree.metadata()` : sous
                        // Windows, la liste d'un dossier peut garder un temps
                        // l'ancienne taille d'un fichier.
                        let releve = std::fs::metadata(entree.path()).ok();
                        releves.insert(nom, releve.as_ref().and_then(Releve::de));
                    }
                }
                Err(e) if e.kind() == std::io::ErrorKind::NotFound => {}
                Err(_) => return None,
            }
            for chemin in &exiges {
                if !releves.contains_key(chemin) {
                    let releve = std::fs::metadata(dir.join(chemin)).ok();
                    releves.insert(chemin.clone(), releve.as_ref().and_then(Releve::de));
                }
            }
            Some(Self {
                dir,
                exiges,
                releves,
            })
        })
        .await
        .ok()
        .flatten()
    }

    async fn inchange(&self) -> bool {
        Self::lire(&self.dir, self.exiges.clone()).await.as_ref() == Some(self)
    }

    /// Cet état, relevé après une mise à jour, s'il ne contient que du vérifié :
    /// tout est là, et seuls les fichiers `recus`, hachés à la réception, ont
    /// bougé depuis `avant`.
    pub fn si_verifie(self, avant: &Self, recus: &[String]) -> Option<Self> {
        let mut attendu = avant.clone();
        for chemin in recus {
            let releve = self.releves.get(chemin).copied().flatten();
            attendu.releves.insert(chemin.clone(), releve);
        }
        let present = |c: &String| matches!(self.releves.get(c), Some(Some(_)));
        (attendu == self && self.exiges.iter().all(present)).then_some(self)
    }
}

/// Lit le pack (`lire`) entre deux relevés du disque. Un relevé fait après
/// coup ne suffirait pas : un jar retiré par l'antivirus juste après sa lecture
/// passerait pour vérifié. Si quelque chose a bougé, on relit une fois ; si ça
/// bouge encore, le résultat vaut pour cette fois et ne se réutilise pas.
pub(crate) async fn lire_au_calme<T, E, Fut>(
    dir: &Path,
    exiges: Vec<String>,
    lire: impl Fn() -> Fut,
) -> Result<(T, Option<EtatPack>), E>
where
    Fut: Future<Output = Result<T, E>>,
{
    let avant = EtatPack::lire(dir, exiges.clone()).await;
    let vu = lire().await?;
    let apres = EtatPack::lire(dir, exiges.clone()).await;
    if avant == apres {
        return Ok((vu, apres));
    }
    tracing::info!("mods/ a changé pendant sa lecture : relu");
    let vu = lire().await?;
    let fin = EtatPack::lire(dir, exiges).await;
    let etat = if apres == fin { fin } else { None };
    Ok((vu, etat))
}

/// Le dernier résultat, et de quoi savoir s'il vaut encore.
pub(crate) struct Memoire<T> {
    valeur: T,
    fin: Instant,
    /// La même fin, pour mesurer son âge veille comprise : sur Mac, une
    /// vérification de la veille au soir passerait sinon pour récente au matin.
    repere: Repere,
    epoque: u64,
    compte: String,
    /// `None` : ce résultat ne se réutilise pas (échec, mise à jour à faire,
    /// partie en cours).
    etat: Option<EtatPack>,
}

impl<T> Memoire<T> {
    fn nouvelle(valeur: T, epoque: u64, compte: &str, etat: Option<EtatPack>) -> Self {
        Self {
            valeur,
            fin: Instant::now(),
            repere: Repere::maintenant(),
            epoque,
            compte: compte.to_string(),
            etat,
        }
    }

    fn recente(&self, age: Duration, maintenant: &Repere) -> bool {
        self.repere.ecoule_a(maintenant) < age
    }
}

/// Une vérification à la fois ; son résultat sert à tous ceux qui attendaient.
pub(crate) struct Registre<T> {
    dernier: Mutex<Option<Memoire<T>>>,
    /// Monte d'un cran quand un choix du joueur (mod optionnel, réparation)
    /// périme ce qui a été vérifié, ou ce qui est en train de l'être.
    epoque: AtomicU64,
}

impl<T: Clone> Registre<T> {
    pub const fn new() -> Self {
        Self {
            dernier: Mutex::const_new(None),
            epoque: AtomicU64::new(0),
        }
    }

    pub fn perimer(&self) {
        self.epoque.fetch_add(1, Ordering::SeqCst);
    }

    /// Rend le résultat et `true`, ou `false` s'il vient d'une vérification
    /// d'avant la demande. Cela n'arrive que si `recente` donne un âge
    /// maximum, et que rien n'a bougé sur le disque depuis.
    pub async fn verifier<F, Fut>(
        &self,
        compte: &str,
        recente: Option<Duration>,
        faire: F,
    ) -> (T, bool)
    where
        F: FnOnce() -> Fut,
        Fut: Future<Output = (T, Option<EtatPack>)>,
    {
        let demande = Instant::now();
        let mut dernier = self.dernier.lock().await;
        let epoque = self.epoque.load(Ordering::SeqCst);
        if let Some(m) = dernier
            .as_ref()
            .filter(|m| m.epoque == epoque && m.compte == compte)
        {
            // Finie pendant qu'on attendait son tour : c'est la réponse.
            if m.fin >= demande {
                return (m.valeur.clone(), true);
            }
            if let (Some(age), Some(etat)) = (recente, &m.etat) {
                if m.recente(age, &Repere::maintenant()) && etat.inchange().await {
                    return (m.valeur.clone(), false);
                }
            }
        }
        let (valeur, etat) = faire().await;
        *dernier = Some(Memoire::nouvelle(valeur.clone(), epoque, compte, etat));
        (valeur, true)
    }

    /// Prend la place d'une vérification (mise à jour des fichiers) : celles
    /// qui arrivent attendent la fin, au lieu de lire un pack à moitié écrit.
    pub async fn reserver(&self) -> Reservation<'_, T> {
        let mut dernier = self.dernier.lock().await;
        *dernier = None;
        Reservation {
            epoque: self.epoque.load(Ordering::SeqCst),
            dernier,
        }
    }
}

pub(crate) struct Reservation<'a, T> {
    dernier: MutexGuard<'a, Option<Memoire<T>>>,
    epoque: u64,
}

impl<T> Reservation<'_, T> {
    /// Tout vient d'être vérifié ou reçu : la prochaine demande en profite.
    pub fn conclure(mut self, compte: &str, valeur: T, etat: Option<EtatPack>) {
        *self.dernier = Some(Memoire::nouvelle(valeur, self.epoque, compte, etat));
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::atomic::AtomicUsize;

    const MINUTE: Option<Duration> = Some(Duration::from_secs(60));

    fn dossier(nom: &str) -> PathBuf {
        let dir = std::env::temp_dir().join(format!("reborn-pack-{nom}-{}", uuid::Uuid::new_v4()));
        std::fs::create_dir_all(dir.join("mods")).unwrap();
        std::fs::write(dir.join("mods/a.jar"), b"mod a").unwrap();
        dir
    }

    async fn etat(dir: &Path) -> Option<EtatPack> {
        EtatPack::lire(dir, vec!["mods/a.jar".into(), "config/x.json".into()]).await
    }

    #[tokio::test]
    async fn deux_demandes_en_meme_temps_font_une_seule_verification() {
        let registre = Registre::new();
        let lectures = AtomicUsize::new(0);
        let verifier = || {
            registre.verifier("joueur", None, || async {
                lectures.fetch_add(1, Ordering::SeqCst);
                tokio::time::sleep(Duration::from_millis(40)).await;
                (lectures.load(Ordering::SeqCst), None)
            })
        };
        let (a, b, c) = tokio::join!(verifier(), verifier(), verifier());
        assert_eq!((a, b, c), ((1, true), (1, true), (1, true)));
        // Demandée après coup : sans `recente`, une vraie vérification.
        assert_eq!(verifier().await, (2, true));
    }

    #[tokio::test]
    async fn un_choix_du_joueur_perime_la_verification_en_cours() {
        let registre = Registre::new();
        let lectures = AtomicUsize::new(0);
        let verifier = || {
            registre.verifier("joueur", None, || async {
                let n = lectures.fetch_add(1, Ordering::SeqCst);
                if n == 0 {
                    // Mod optionnel activé pendant la première lecture.
                    registre.perimer();
                }
                tokio::time::sleep(Duration::from_millis(20)).await;
                (n, None)
            })
        };
        let (a, b) = tokio::join!(verifier(), verifier());
        assert_eq!((a.0, b.0), (0, 1));
    }

    #[tokio::test]
    async fn une_verification_recente_sert_tant_que_rien_ne_bouge() {
        let dir = dossier("recente");
        let registre = Registre::new();
        let lectures = AtomicUsize::new(0);
        let (d, l, r) = (&dir, &lectures, &registre);
        let demander = |compte: &'static str, recente| {
            r.verifier(compte, recente, move || async move {
                (l.fetch_add(1, Ordering::SeqCst), etat(d).await)
            })
        };
        assert_eq!(demander("a", MINUTE).await, (0, true));
        assert_eq!(demander("a", MINUTE).await, (0, false), "rien n'a bougé");
        assert_eq!(demander("a", None).await, (1, true), "départ du jeu");
        assert_eq!(demander("b", MINUTE).await, (2, true), "autre compte");
        assert_eq!(demander("b", Some(Duration::ZERO)).await, (3, true));

        // Jar ajouté, jar modifié, fichier exigé apparu : on relit tout.
        std::fs::write(dir.join("mods/triche.jar"), b"x").unwrap();
        assert_eq!(demander("b", MINUTE).await, (4, true), "jar ajouté");
        std::fs::write(dir.join("mods/a.jar"), b"mod A modifie").unwrap();
        assert_eq!(demander("b", MINUTE).await, (5, true), "jar modifié");
        std::fs::create_dir_all(dir.join("config")).unwrap();
        std::fs::write(dir.join("config/x.json"), b"{}").unwrap();
        assert_eq!(demander("b", MINUTE).await, (6, true), "fichier apparu");
        assert_eq!(demander("b", MINUTE).await, (6, false));
        registre.perimer();
        assert_eq!(demander("b", MINUTE).await, (7, true), "choix du joueur");
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn une_verification_vieillit_aussi_pendant_la_veille() {
        let minute = Duration::from_secs(60);
        let m = Memoire::nouvelle((), 0, "a", None);
        assert!(m.recente(minute, &m.repere.plus_tard(minute / 2, Duration::ZERO)));
        assert!(!m.recente(minute, &m.repere.plus_tard(minute / 2, minute * 480)));
    }

    /// Jar mis en quarantaine juste après sa lecture : la vérification le voit
    /// manquer, au lieu de rendre « tout est là » pendant dix minutes.
    #[tokio::test]
    async fn un_jar_retire_pendant_la_lecture_est_relu() {
        let dir = dossier("retire");
        let jar = dir.join("mods/a.jar");
        let lectures = AtomicUsize::new(0);
        let (present, etat) = lire_au_calme(&dir, vec!["mods/a.jar".into()], || async {
            lectures.fetch_add(1, Ordering::SeqCst);
            let present = jar.is_file();
            let _ = std::fs::remove_file(&jar);
            Ok::<_, ()>(present)
        })
        .await
        .unwrap();
        assert!(!present);
        assert!(etat.is_some(), "rien n'a bougé pendant la deuxième lecture");
        assert_eq!(lectures.load(Ordering::SeqCst), 2);
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[tokio::test]
    async fn un_pack_calme_n_est_lu_qu_une_fois_et_un_pack_agite_deux() {
        let dir = dossier("calme");
        let lectures = AtomicUsize::new(0);
        let exiges = || vec!["mods/a.jar".to_string()];
        let (_, etat) = lire_au_calme(&dir, exiges(), || async {
            lectures.fetch_add(1, Ordering::SeqCst);
            Ok::<_, ()>(())
        })
        .await
        .unwrap();
        assert!(etat.is_some());
        assert_eq!(lectures.load(Ordering::SeqCst), 1);

        let (_, etat) = lire_au_calme(&dir, exiges(), || async {
            let n = lectures.fetch_add(1, Ordering::SeqCst);
            std::fs::write(dir.join(format!("mods/ajout{n}.jar")), b"x").unwrap();
            Ok::<_, ()>(())
        })
        .await
        .unwrap();
        assert!(etat.is_none(), "jamais calme : ne se réutilise pas");
        assert_eq!(lectures.load(Ordering::SeqCst), 3);
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[tokio::test]
    async fn apres_une_mise_a_jour_seuls_les_fichiers_recus_ont_pu_changer() {
        let dir = dossier("recus");
        let exiges = || vec!["mods/a.jar".to_string(), "mods/b.jar".to_string()];
        let recus = ["mods/b.jar".to_string()];
        let avant = EtatPack::lire(&dir, exiges()).await.unwrap();
        std::fs::write(dir.join("mods/b.jar"), b"recu").unwrap();
        let apres = EtatPack::lire(&dir, exiges()).await.unwrap();
        assert!(apres.clone().si_verifie(&avant, &recus).is_some());
        assert!(apres.si_verifie(&avant, &[]).is_none(), "b jamais vérifié");

        std::fs::write(dir.join("mods/ajout.jar"), b"x").unwrap();
        let ajoute = EtatPack::lire(&dir, exiges()).await.unwrap();
        assert!(ajoute.si_verifie(&avant, &recus).is_none(), "jar en trop");

        std::fs::remove_file(dir.join("mods/ajout.jar")).unwrap();
        std::fs::remove_file(dir.join("mods/b.jar")).unwrap();
        let retire = EtatPack::lire(&dir, exiges()).await.unwrap();
        assert!(retire.si_verifie(&avant, &recus).is_none(), "b reparti");
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[tokio::test]
    async fn un_echec_ou_une_mise_a_jour_a_faire_ne_se_reutilise_pas() {
        let registre = Registre::new();
        let lectures = AtomicUsize::new(0);
        for attendu in 0..2 {
            let vu = registre
                .verifier("a", MINUTE, || async {
                    (lectures.fetch_add(1, Ordering::SeqCst), None)
                })
                .await;
            assert_eq!(vu, (attendu, true));
        }
    }

    #[tokio::test]
    async fn apres_une_mise_a_jour_l_accueil_ne_relit_pas_tout() {
        let dir = dossier("maj");
        let registre = Registre::new();
        let place = registre.reserver().await;
        place.conclure("a", 7, etat(&dir).await);
        let vu = registre.verifier("a", MINUTE, || async { (0, None) }).await;
        assert_eq!(vu, (7, false));
        let _ = std::fs::remove_dir_all(&dir);
    }

    /// « Réinstaller » : la vérification demandée pendant la suppression
    /// attend, puis relit tout, même si celle d'avant était récente.
    #[tokio::test]
    async fn une_reinstallation_fait_attendre_puis_tout_relire() {
        let dir = dossier("reinstalle");
        let registre = Registre::new();
        registre
            .verifier("a", None, || async { (true, etat(&dir).await) })
            .await;
        let place = registre.reserver().await;
        let jar = dir.join("mods/a.jar");
        let accueil = registre.verifier("a", MINUTE, || async { (jar.is_file(), None) });
        let suppression = async {
            tokio::time::sleep(Duration::from_millis(40)).await;
            std::fs::remove_file(&jar).unwrap();
            drop(place);
        };
        let (vu, ()) = tokio::join!(accueil, suppression);
        assert_eq!(vu, (false, true));
        let _ = std::fs::remove_dir_all(&dir);
    }
}

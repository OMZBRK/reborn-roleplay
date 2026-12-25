//! Mac : tous les jetons dans UNE seule entrée du trousseau.
//!
//! macOS reconnaît une application sans certificat Apple à l'empreinte exacte
//! de sa version : après chaque mise à jour, il redemande le mot de passe de
//! session pour CHAQUE entrée du trousseau. D'où :
//! - une seule entrée, un petit JSON qui porte tous les jetons, écrite d'un
//!   bloc : jamais la moitié d'une connexion ;
//! - lue une fois, puis servie depuis la mémoire ;
//! - recréée par chaque nouvelle version : la nouvelle entrée lui appartient,
//!   macOS ne demande plus rien jusqu'à la mise à jour suivante, même si le
//!   joueur a cliqué « Autoriser » et non « Toujours autoriser ».
//!
//! Un refus du joueur n'est jamais une erreur : les jetons restent en mémoire,
//! il joue normalement et se reconnectera au prochain lancement.
//!
//! Les versions jusqu'à la 0.4.1 avaient une entrée par jeton (la 0.3.40
//! tourne encore sur des Mac) : chacune est reprise la première fois qu'on
//! demande son jeton, puis effacée.
//!
//! Compilé sur Mac, et partout pour les tests : l'accès au trousseau est
//! derrière [`Coffre`].

use std::collections::{BTreeMap, BTreeSet};
use std::fmt::Display;
use std::sync::{Mutex, MutexGuard, PoisonError};

use serde::{Deserialize, Serialize};

/// Nom de l'entrée unique.
const ENTREE: &str = "jetons";

/// Refus (lecture ou écriture) après lesquels on n'insiste plus de la session.
/// Deux : le joueur qui refuse au démarrage peut encore accepter en se
/// connectant.
const REFUS_MAX: u8 = 2;

/// Accès brut au coffre : une entrée = un nom et une valeur.
pub trait Coffre {
    type Erreur: Display;
    /// `Ok(None)` si l'entrée n'existe pas.
    fn lire(&self, nom: &str) -> Result<Option<String>, Self::Erreur>;
    fn ecrire(&self, nom: &str, valeur: &str) -> Result<(), Self::Erreur>;
    /// Supprimer une entrée absente n'est pas une erreur. Sans relire la
    /// valeur (macOS redemanderait l'accord du joueur), et `Ok` seulement si
    /// l'entrée a bien disparu.
    fn supprimer(&self, nom: &str) -> Result<(), Self::Erreur>;
}

/// Contenu de l'entrée unique.
#[derive(Default, Serialize, Deserialize)]
#[serde(default)]
struct Contenu {
    /// Version du launcher qui a créé l'entrée.
    version: String,
    jetons: BTreeMap<String, String>,
    /// Jetons déjà repris, écrits ou effacés ici : leur ancienne entrée
    /// séparée ne fait plus foi.
    repris: BTreeSet<String>,
}

#[derive(Default)]
struct Etat {
    contenu: Contenu,
    /// L'entrée a été lue (ou n'existe pas encore). Sinon `contenu` ne porte
    /// que ce qui a été fait depuis le démarrage.
    lu: bool,
    refus: u8,
    /// Le joueur a refusé une ancienne entrée : on ne touche plus aux autres.
    anciennes_refusees: bool,
}

impl Etat {
    /// L'entrée finit par être lue après un refus : ce qui a changé entre-temps
    /// l'emporte, les autres comptes enregistrés sont conservés.
    fn fusionner(&mut self, lu: Contenu) {
        let recent = std::mem::replace(&mut self.contenu, lu);
        for nom in &recent.repris {
            self.contenu.jetons.remove(nom);
        }
        self.contenu.jetons.extend(recent.jetons);
        self.contenu.repris.extend(recent.repris);
    }
}

/// Jetons regroupés, partagés par toutes les commandes. Aucun journal ne
/// contient de valeur.
pub struct Groupe<C> {
    coffre: C,
    version: &'static str,
    etat: Mutex<Option<Etat>>,
}

impl<C: Coffre> Groupe<C> {
    pub const fn new(coffre: C, version: &'static str) -> Self {
        Self {
            coffre,
            version,
            etat: Mutex::new(None),
        }
    }

    pub fn lire(&self, nom: &str) -> Option<String> {
        let mut verrou = self.verrou();
        let etat = verrou.get_or_insert_with(Etat::default);
        if etat.refus == 0 {
            self.charger(etat);
        }
        if let Some(valeur) = etat.contenu.jetons.get(nom) {
            return Some(valeur.clone());
        }
        self.reprendre(etat, nom)
    }

    pub fn ecrire(&self, nom: &str, valeur: &str) {
        let mut verrou = self.verrou();
        let etat = verrou.get_or_insert_with(Etat::default);
        self.charger(etat);
        if etat.contenu.jetons.get(nom).is_some_and(|v| v == valeur) {
            return;
        }
        etat.contenu.jetons.insert(nom.into(), valeur.into());
        etat.contenu.repris.insert(nom.into());
        self.enregistrer(etat);
    }

    pub fn supprimer(&self, nom: &str) {
        let mut verrou = self.verrou();
        let etat = verrou.get_or_insert_with(Etat::default);
        self.charger(etat);
        // L'ancienne entrée aussi : « se déconnecter » ne laisse rien.
        if etat.lu && !etat.anciennes_refusees {
            self.effacer_ancienne(etat, nom);
        }
        let present = etat.contenu.jetons.remove(nom).is_some();
        let nouveau = etat.contenu.repris.insert(nom.into());
        if present || nouveau {
            self.enregistrer(etat);
        }
    }

    fn verrou(&self) -> MutexGuard<'_, Option<Etat>> {
        self.etat.lock().unwrap_or_else(PoisonError::into_inner)
    }

    /// Lit l'entrée unique si ce n'est pas déjà fait.
    fn charger(&self, etat: &mut Etat) {
        if etat.lu || etat.refus >= REFUS_MAX {
            return;
        }
        let texte = match self.coffre.lire(ENTREE) {
            Ok(texte) => texte,
            Err(e) => {
                etat.refus += 1;
                tracing::warn!("trousseau : jetons non lus, gardés en mémoire seulement ({e})");
                return;
            }
        };
        etat.lu = true;
        etat.refus = 0;
        let Some(texte) = texte else {
            etat.contenu.version = self.version.into();
            return;
        };
        etat.fusionner(serde_json::from_str(&texte).unwrap_or_else(|_| {
            // Jamais le détail de l'erreur : il pourrait citer un jeton.
            tracing::warn!("trousseau : entrée illisible, une reconnexion sera demandée");
            Contenu::default()
        }));
        if etat.contenu.version != self.version {
            self.recreer(etat);
        }
    }

    /// Entrée créée par une autre version : on la remplace par la nôtre. Si
    /// l'effacement est refusé, elle garde sa version et on réessaiera au
    /// prochain lancement.
    fn recreer(&self, etat: &mut Etat) {
        match self.coffre.supprimer(ENTREE) {
            Ok(()) => {
                etat.contenu.version = self.version.into();
                self.enregistrer(etat);
            }
            Err(e) => tracing::warn!("trousseau : entrée d'une autre version conservée ({e})"),
        }
    }

    /// Écrit tout le groupe d'un bloc. Faux si rien n'a été enregistré : les
    /// jetons restent en mémoire, l'écriture suivante réessaie.
    fn enregistrer(&self, etat: &mut Etat) -> bool {
        if !etat.lu || etat.refus >= REFUS_MAX {
            return false;
        }
        let resultat = match serde_json::to_string(&etat.contenu) {
            Ok(texte) => self
                .coffre
                .ecrire(ENTREE, &texte)
                .map_err(|e| e.to_string()),
            Err(e) => Err(e.to_string()),
        };
        match resultat {
            Ok(()) => {
                etat.refus = 0;
                true
            }
            Err(e) => {
                etat.refus += 1;
                tracing::warn!("trousseau : jetons non enregistrés, gardés en mémoire ({e})");
                false
            }
        }
    }

    /// Reprend un jeton rangé dans une entrée séparée par une ancienne version.
    fn reprendre(&self, etat: &mut Etat, nom: &str) -> Option<String> {
        if !etat.lu || etat.anciennes_refusees || etat.contenu.repris.contains(nom) {
            return None;
        }
        let valeur = match self.coffre.lire(nom) {
            Ok(valeur) => valeur,
            // Pas noté comme repris : on le redemandera au prochain lancement.
            Err(e) => {
                etat.anciennes_refusees = true;
                tracing::warn!("trousseau : ancien jeton non repris ({e})");
                return None;
            }
        };
        etat.contenu.repris.insert(nom.into());
        let valeur = valeur?;
        etat.contenu.jetons.insert(nom.into(), valeur.clone());
        // Effacée seulement une fois le jeton à l'abri dans le groupe.
        if self.enregistrer(etat) {
            self.effacer_ancienne(etat, nom);
        }
        Some(valeur)
    }

    fn effacer_ancienne(&self, etat: &mut Etat, nom: &str) {
        if let Err(e) = self.coffre.supprimer(nom) {
            etat.anciennes_refusees = true;
            tracing::warn!("trousseau : ancienne entrée non effacée ({e})");
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::cell::{Cell, RefCell};

    /// Trousseau de test : compte les accès, refuse à la demande.
    #[derive(Default)]
    struct Faux {
        entrees: RefCell<BTreeMap<String, String>>,
        lectures: RefCell<Vec<String>>,
        ecritures: Cell<u32>,
        refuse_lecture: Cell<bool>,
        refuse_ecriture: Cell<bool>,
    }

    impl Coffre for &Faux {
        type Erreur = &'static str;

        fn lire(&self, nom: &str) -> Result<Option<String>, Self::Erreur> {
            self.lectures.borrow_mut().push(nom.into());
            if self.refuse_lecture.get() {
                return Err("refusé");
            }
            Ok(self.entrees.borrow().get(nom).cloned())
        }

        fn ecrire(&self, nom: &str, valeur: &str) -> Result<(), Self::Erreur> {
            self.ecritures.set(self.ecritures.get() + 1);
            if self.refuse_ecriture.get() {
                return Err("refusé");
            }
            self.entrees.borrow_mut().insert(nom.into(), valeur.into());
            Ok(())
        }

        fn supprimer(&self, nom: &str) -> Result<(), Self::Erreur> {
            if self.refuse_lecture.get() {
                return Err("refusé");
            }
            self.entrees.borrow_mut().remove(nom);
            Ok(())
        }
    }

    impl Faux {
        fn noms(&self) -> Vec<String> {
            self.entrees.borrow().keys().cloned().collect()
        }

        /// Entrées séparées d'un Mac resté en 0.3.40.
        fn ancien() -> Self {
            let faux = Self::default();
            for (nom, valeur) in [
                ("ms_refresh_token", "ms"),
                ("reborn_refresh_token", "rb"),
                ("reborn_refresh_token:u1", "rb1"),
            ] {
                faux.entrees.borrow_mut().insert(nom.into(), valeur.into());
            }
            faux
        }
    }

    #[test]
    fn une_seule_entree_lue_une_seule_fois() {
        let faux = Faux::default();
        let groupe = Groupe::new(&faux, "1");
        groupe.ecrire("a", "1");
        groupe.ecrire("b", "2");
        assert_eq!(faux.noms(), [ENTREE]);

        // Nouveau démarrage : tout revient en une lecture.
        faux.lectures.borrow_mut().clear();
        let groupe = Groupe::new(&faux, "1");
        assert_eq!(groupe.lire("a").as_deref(), Some("1"));
        assert_eq!(groupe.lire("b").as_deref(), Some("2"));
        assert_eq!(groupe.lire("a").as_deref(), Some("1"));
        assert_eq!(*faux.lectures.borrow(), [ENTREE]);
    }

    #[test]
    fn valeur_inchangee_non_reecrite() {
        let faux = Faux::default();
        let groupe = Groupe::new(&faux, "1");
        groupe.ecrire("a", "1");
        groupe.ecrire("a", "1");
        assert_eq!(faux.ecritures.get(), 1);
    }

    #[test]
    fn anciennes_entrees_reprises_a_la_demande() {
        let faux = Faux::ancien();
        let groupe = Groupe::new(&faux, "1");
        assert_eq!(groupe.lire("reborn_refresh_token").as_deref(), Some("rb"));
        // Seule l'entrée demandée a été ouverte, puis effacée.
        assert_eq!(*faux.lectures.borrow(), [ENTREE, "reborn_refresh_token"]);
        assert_eq!(
            faux.noms(),
            [ENTREE, "ms_refresh_token", "reborn_refresh_token:u1"]
        );
        assert_eq!(
            groupe.lire("reborn_refresh_token:u1").as_deref(),
            Some("rb1")
        );

        // Un jeton récrit ici ne redevient jamais l'ancien.
        groupe.ecrire("ms_refresh_token", "neuf");
        let groupe = Groupe::new(&faux, "1");
        assert_eq!(groupe.lire("ms_refresh_token").as_deref(), Some("neuf"));

        // Se déconnecter efface aussi l'ancienne entrée.
        groupe.supprimer("ms_refresh_token");
        assert_eq!(faux.noms(), [ENTREE]);
        let groupe = Groupe::new(&faux, "1");
        assert_eq!(groupe.lire("ms_refresh_token"), None);
    }

    #[test]
    fn ancienne_entree_gardee_si_le_groupe_n_est_pas_ecrit() {
        let faux = Faux::ancien();
        faux.refuse_ecriture.set(true);
        let groupe = Groupe::new(&faux, "1");
        assert_eq!(groupe.lire("reborn_refresh_token").as_deref(), Some("rb"));
        assert!(faux.noms().contains(&"reborn_refresh_token".to_string()));
    }

    #[test]
    fn ancienne_entree_refusee_redemandee_au_lancement_suivant() {
        let faux = Faux::ancien();
        let groupe = Groupe::new(&faux, "1");
        assert_eq!(groupe.lire("ms_refresh_token").as_deref(), Some("ms"));
        faux.refuse_lecture.set(true);
        assert_eq!(groupe.lire("reborn_refresh_token:u1"), None);
        faux.refuse_lecture.set(false);
        // Pas redemandée de la session, et l'écriture suivante ne la marque
        // pas comme reprise.
        assert_eq!(groupe.lire("reborn_refresh_token:u1"), None);
        groupe.ecrire("ms_refresh_token", "neuf");

        let groupe = Groupe::new(&faux, "1");
        assert_eq!(
            groupe.lire("reborn_refresh_token:u1").as_deref(),
            Some("rb1")
        );
        assert_eq!(groupe.lire("ms_refresh_token").as_deref(), Some("neuf"));
    }

    #[test]
    fn refus_puis_accord_a_la_connexion() {
        let faux = Faux::default();
        let groupe = Groupe::new(&faux, "1");
        groupe.ecrire("a", "vieux");
        groupe.ecrire("autre", "garde");
        faux.lectures.borrow_mut().clear();

        faux.refuse_lecture.set(true);
        let groupe = Groupe::new(&faux, "1");
        assert_eq!(groupe.lire("a"), None);
        assert_eq!(groupe.lire("autre"), None);
        // Une seule demande, malgré deux lectures.
        assert_eq!(faux.lectures.borrow().len(), 1);

        // Le joueur se connecte et accepte : l'autre compte n'est pas perdu.
        faux.refuse_lecture.set(false);
        groupe.ecrire("a", "neuf");
        assert_eq!(groupe.lire("autre").as_deref(), Some("garde"));
        let groupe = Groupe::new(&faux, "1");
        assert_eq!(groupe.lire("a").as_deref(), Some("neuf"));
        assert_eq!(groupe.lire("autre").as_deref(), Some("garde"));
    }

    #[test]
    fn double_refus_la_session_vit_en_memoire() {
        let faux = Faux::default();
        Groupe::new(&faux, "1").ecrire("a", "disque");
        faux.lectures.borrow_mut().clear();
        faux.ecritures.set(0);

        faux.refuse_lecture.set(true);
        let groupe = Groupe::new(&faux, "1");
        assert_eq!(groupe.lire("a"), None);
        for valeur in ["1", "2", "3"] {
            groupe.ecrire("a", valeur);
            assert_eq!(groupe.lire("a").as_deref(), Some(valeur));
        }
        groupe.supprimer("a");
        assert_eq!(groupe.lire("a"), None);
        assert_eq!(faux.lectures.borrow().len(), usize::from(REFUS_MAX));
        // L'entrée du disque n'a pas été écrasée à l'aveugle.
        assert_eq!(faux.ecritures.get(), 0);
    }

    #[test]
    fn ecriture_refusee_on_n_insiste_pas() {
        let faux = Faux::default();
        faux.refuse_ecriture.set(true);
        let groupe = Groupe::new(&faux, "1");
        for valeur in ["1", "2", "3", "4"] {
            groupe.ecrire("a", valeur);
        }
        assert_eq!(groupe.lire("a").as_deref(), Some("4"));
        assert_eq!(faux.ecritures.get(), u32::from(REFUS_MAX));
    }

    #[test]
    fn nouvelle_version_recree_l_entree() {
        let faux = Faux::default();
        Groupe::new(&faux, "0.4.2").ecrire("a", "1");
        faux.ecritures.set(0);

        let groupe = Groupe::new(&faux, "0.4.3");
        assert_eq!(groupe.lire("a").as_deref(), Some("1"));
        assert_eq!(faux.ecritures.get(), 1);
        assert!(faux.entrees.borrow()[ENTREE].contains("0.4.3"));

        // Même version au lancement suivant : plus aucune écriture.
        assert_eq!(Groupe::new(&faux, "0.4.3").lire("a").as_deref(), Some("1"));
        assert_eq!(faux.ecritures.get(), 1);
    }

    #[test]
    fn entree_illisible_repart_de_zero() {
        let faux = Faux::default();
        faux.entrees
            .borrow_mut()
            .insert(ENTREE.into(), "pas du json".into());
        let groupe = Groupe::new(&faux, "1");
        assert_eq!(groupe.lire("a"), None);
        groupe.ecrire("a", "1");
        assert_eq!(Groupe::new(&faux, "1").lire("a").as_deref(), Some("1"));
    }
}

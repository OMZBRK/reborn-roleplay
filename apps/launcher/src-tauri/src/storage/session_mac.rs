//! Mac : la connexion est gardée dans un fichier privé du launcher.
//!
//! Pas dans le trousseau (décision du 26/12/2026) : sans certificat Apple,
//! macOS y prend chaque version du launcher pour une nouvelle application, et
//! redemande le mot de passe du Mac après chaque mise à jour.
//!
//! Le fichier n'est lisible que par le compte Mac du joueur (0600). Il reste à
//! la portée d'un programme lancé sous ce compte, comme le Gestionnaire
//! d'identification de Windows. Deux précautions :
//! - hors du dossier du jeu, qu'un joueur peut envoyer entier à l'équipe ;
//! - une liste, pas un objet JSON : `tauri-plugin-store`, seul accès de
//!   l'interface à des fichiers, ne sait pas l'ouvrir.
//!
//! Écrit d'un bloc (fichier provisoire puis renommage) : jamais la moitié d'une
//! connexion. Si le disque refuse, les jetons restent en mémoire : le joueur
//! joue normalement et se reconnectera au prochain lancement.
//!
//! Compilé sur Mac, et partout pour les tests. Aucun journal ne contient de
//! valeur, ni le détail d'une erreur de lecture du JSON, qui en citerait une.

use std::collections::BTreeMap;
use std::io::{ErrorKind, Write};
use std::path::{Path, PathBuf};

/// Jetons en mémoire, et le fichier qui les garde.
pub struct Session {
    /// `None` : dossier personnel inconnu, tout reste en mémoire.
    chemin: Option<PathBuf>,
    jetons: BTreeMap<String, String>,
}

impl Session {
    /// Lit le fichier. Le booléen est vrai s'il n'existait pas encore : premier
    /// lancement, ou launcher d'avant ce fichier.
    pub fn ouvrir(chemin: Option<PathBuf>) -> (Self, bool) {
        let (jetons, premier) = match chemin.as_deref().map(std::fs::read) {
            None => {
                tracing::warn!("session : dossier personnel introuvable, gardée en mémoire");
                (BTreeMap::new(), false)
            }
            Some(Ok(octets)) => (depuis(&octets), false),
            Some(Err(e)) if e.kind() == ErrorKind::NotFound => (BTreeMap::new(), true),
            Some(Err(e)) => {
                tracing::warn!("session : fichier non lu, une reconnexion sera demandée ({e})");
                (BTreeMap::new(), false)
            }
        };
        (Self { chemin, jetons }, premier)
    }

    pub fn lire(&self, nom: &str) -> Option<String> {
        self.jetons.get(nom).cloned()
    }

    pub fn ecrire(&mut self, nom: &str, valeur: &str) {
        if self.jetons.get(nom).is_some_and(|v| v == valeur) {
            return;
        }
        self.jetons.insert(nom.into(), valeur.into());
        self.enregistrer();
    }

    pub fn supprimer(&mut self, nom: &str) {
        if self.jetons.remove(nom).is_none() || self.enregistrer() {
            return;
        }
        // Disque plein ou dossier verrouillé : se déconnecter ne doit pas
        // laisser le jeton derrière soi, quitte à oublier les autres comptes.
        if let Some(chemin) = &self.chemin {
            if let Err(e) = std::fs::remove_file(chemin) {
                tracing::warn!("session : fichier non effacé ({e})");
            }
        }
    }

    /// Faux si rien n'a été enregistré ; l'écriture suivante réessaie.
    pub fn enregistrer(&self) -> bool {
        let Some(chemin) = &self.chemin else {
            return false;
        };
        let liste: Vec<_> = self.jetons.iter().collect();
        let resultat = serde_json::to_vec(&liste)
            .map_err(std::io::Error::from)
            .and_then(|octets| remplacer(chemin, &octets));
        if let Err(e) = &resultat {
            tracing::warn!("session : non enregistrée, gardée en mémoire ({e})");
        }
        resultat.is_ok()
    }
}

fn depuis(octets: &[u8]) -> BTreeMap<String, String> {
    match serde_json::from_slice::<Vec<(String, String)>>(octets) {
        Ok(liste) => liste.into_iter().collect(),
        Err(_) => {
            tracing::warn!("session : fichier illisible, une reconnexion sera demandée");
            BTreeMap::new()
        }
    }
}

/// Remplace le fichier d'un bloc. Le provisoire est créé privé : à aucun moment
/// un autre compte du Mac ne peut lire les jetons.
fn remplacer(chemin: &Path, octets: &[u8]) -> std::io::Result<()> {
    if let Some(dossier) = chemin.parent() {
        std::fs::create_dir_all(dossier)?;
    }
    let provisoire = chemin.with_extension("nouveau");
    // Reste d'un arrêt brutal : `create_new` refuserait de l'écraser.
    match std::fs::remove_file(&provisoire) {
        Err(e) if e.kind() != ErrorKind::NotFound => return Err(e),
        _ => {}
    }
    let mut options = std::fs::OpenOptions::new();
    options.write(true).create_new(true);
    #[cfg(unix)]
    std::os::unix::fs::OpenOptionsExt::mode(&mut options, 0o600);

    let ecrit = options.open(&provisoire).and_then(|mut fichier| {
        fichier.write_all(octets)?;
        // Un dossier personnel sur un partage réseau refuse cette demande alors
        // que les octets sont bien écrits : ce n'est pas un échec.
        let _ = fichier.sync_all();
        Ok(())
    });
    let resultat = ecrit.and_then(|()| std::fs::rename(&provisoire, chemin));
    if resultat.is_err() {
        let _ = std::fs::remove_file(&provisoire);
    }
    resultat
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Dossier jetable, effacé à la fin du test.
    struct Dossier(PathBuf);

    impl Dossier {
        fn neuf() -> Self {
            Self(std::env::temp_dir().join(format!("reborn-session-{}", uuid::Uuid::new_v4())))
        }

        fn fichier(&self) -> PathBuf {
            self.0.join("launcher").join("session")
        }

        fn ouvrir(&self) -> Session {
            Session::ouvrir(Some(self.fichier())).0
        }
    }

    impl Drop for Dossier {
        fn drop(&mut self) {
            let _ = std::fs::remove_dir_all(&self.0);
        }
    }

    #[test]
    fn la_connexion_survit_au_redemarrage() {
        let d = Dossier::neuf();
        let (mut session, premier) = Session::ouvrir(Some(d.fichier()));
        assert!(premier);
        assert_eq!(session.lire("a"), None);
        session.ecrire("a", "1");
        session.ecrire("a", "2");
        session.ecrire("b:u1", "é\"\\");

        let (session, premier) = Session::ouvrir(Some(d.fichier()));
        assert!(!premier);
        assert_eq!(session.lire("a").as_deref(), Some("2"));
        assert_eq!(session.lire("b:u1").as_deref(), Some("é\"\\"));
        // Aucun provisoire oublié.
        assert_eq!(std::fs::read_dir(d.0.join("launcher")).unwrap().count(), 1);
    }

    #[test]
    fn deconnexion_retire_le_jeton_du_disque() {
        let d = Dossier::neuf();
        let mut session = d.ouvrir();
        session.ecrire("a", "jeton-a");
        session.ecrire("b", "jeton-b");
        session.supprimer("a");
        session.supprimer("absent");

        let contenu = std::fs::read_to_string(d.fichier()).unwrap();
        assert!(!contenu.contains("jeton-a"));
        assert_eq!(d.ouvrir().lire("b").as_deref(), Some("jeton-b"));

        // Plus aucun compte : le fichier reste, vide, ce n'est plus un premier
        // lancement.
        session.supprimer("b");
        assert!(!Session::ouvrir(Some(d.fichier())).1);
    }

    #[test]
    fn deconnexion_efface_tout_si_le_disque_refuse_l_ecriture() {
        let d = Dossier::neuf();
        let mut session = d.ouvrir();
        session.ecrire("a", "1");
        session.ecrire("b", "2");
        // Un dossier non vide à la place du provisoire : écriture impossible.
        let obstacle = d.fichier().with_extension("nouveau");
        std::fs::create_dir_all(obstacle.join("plein")).unwrap();
        session.supprimer("a");
        assert!(!d.fichier().exists());
        assert_eq!(session.lire("b").as_deref(), Some("2"));

        // Le disque revient : l'écriture suivante remet tout.
        std::fs::remove_dir_all(&obstacle).unwrap();
        session.ecrire("c", "3");
        assert_eq!(d.ouvrir().lire("b").as_deref(), Some("2"));
    }

    #[test]
    fn fichier_abime_repart_de_zero() {
        let d = Dossier::neuf();
        d.ouvrir().ecrire("a", "1");
        std::fs::write(d.fichier(), "[[\"a\",").unwrap();
        let (mut session, premier) = Session::ouvrir(Some(d.fichier()));
        assert!(!premier);
        assert_eq!(session.lire("a"), None);
        session.ecrire("a", "2");
        assert_eq!(d.ouvrir().lire("a").as_deref(), Some("2"));
    }

    #[test]
    fn sans_dossier_personnel_la_session_vit_en_memoire() {
        let (mut session, premier) = Session::ouvrir(None);
        assert!(!premier);
        session.ecrire("a", "1");
        assert_eq!(session.lire("a").as_deref(), Some("1"));
        session.supprimer("a");
        assert_eq!(session.lire("a"), None);
    }

    /// L'interface ouvre des fichiers par `tauri-plugin-store`, qui attend un
    /// objet JSON : elle ne doit pas pouvoir lire celui-ci.
    #[test]
    fn l_interface_ne_peut_pas_l_ouvrir() {
        let d = Dossier::neuf();
        let mut session = d.ouvrir();
        let objet = |octets: Vec<u8>| {
            serde_json::from_slice::<std::collections::HashMap<String, serde_json::Value>>(&octets)
        };
        session.ecrire("a", "1");
        assert!(objet(std::fs::read(d.fichier()).unwrap()).is_err());
        session.supprimer("a");
        assert!(objet(std::fs::read(d.fichier()).unwrap()).is_err());
    }

    #[cfg(unix)]
    #[test]
    fn lisible_par_le_seul_compte_du_joueur() {
        use std::os::unix::fs::PermissionsExt;
        let d = Dossier::neuf();
        // Même après un reste d'arrêt brutal, ouvert à tous.
        std::fs::create_dir_all(d.0.join("launcher")).unwrap();
        std::fs::write(d.fichier().with_extension("nouveau"), "vieux").unwrap();
        let mut session = d.ouvrir();
        for valeur in ["1", "2"] {
            session.ecrire("a", valeur);
            let droits = std::fs::metadata(d.fichier()).unwrap().permissions().mode();
            assert_eq!(droits & 0o777, 0o600);
        }
    }
}

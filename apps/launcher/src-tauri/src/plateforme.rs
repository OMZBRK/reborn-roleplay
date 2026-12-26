//! Ce qui change d'un système à l'autre : les textes montrés au joueur qui
//! nomment Windows ou le Mac, et la question « le launcher est-il installé au
//! bon endroit ? » (Mac).
//!
//! Chaque texte a sa version Windows (gardée aussi sous Linux) et sa version
//! Mac. Dans un `#[error("…")]` de thiserror, passer la constante en argument
//! (`{}`) : `{NOM}` y serait lu comme un champ de l'erreur.

use std::path::Path;

use serde::Serialize;

pub const MAC: bool = cfg!(target_os = "macos");

/// Texte du système en cours.
const fn selon(autres: &'static str, mac: &'static str) -> &'static str {
    if MAC {
        mac
    } else {
        autres
    }
}

// Zone de notification, barre des menus.
pub const RESTE_OUVERT: &str = selon(
    "Reborn tourne toujours : clique sur son icône, dans les icônes cachées (flèche ^ près de l'horloge), pour le rouvrir.",
    "Reborn tourne toujours : clique sur son icône dans le Dock ou dans la barre des menus, en haut à droite, pour le rouvrir.",
);

// L'ordinateur et ses outils.
pub const TON_ORDINATEUR: &str = selon("ton PC", "ton Mac");
pub const DEUX_ORDINATEURS: &str = selon("deux PC", "deux ordinateurs");
pub const COFFRE_SESSION: &str = selon("le coffre de Windows", "le dossier du launcher");
pub const EXPLORATEUR: &str = selon("l'explorateur", "le Finder");
pub const PROGRAMMES_QUI_BLOQUENT: &str = selon("antivirus, explorateur", "antivirus, Finder");
pub const DONNEES_INTROUVABLES: &str = selon(
    "la variable d'environnement APPDATA est absente de ta session",
    "ton dossier personnel est introuvable",
);

// Arrêt forcé du jeu.
pub const TERMINER_JAVA: &str = selon(
    "termine « javaw.exe » dans le Gestionnaire des tâches",
    "force « java » à quitter dans le Moniteur d'activité",
);
/// Même consigne, en début de phrase.
pub const TERMINER_JAVA_MAJ: &str = selon(
    "Termine « javaw.exe » dans le Gestionnaire des tâches",
    "Force « java » à quitter dans le Moniteur d'activité",
);

// Dossiers et fichiers refusés.
pub const JETON_NON_ECRIT: &str = selon(
    "vérifie que ton antivirus ne bloque pas le dossier du launcher",
    "vérifie que le dossier du launcher n'est pas en lecture seule",
);
pub const JAVA_REFUSE: &str = selon(
    "accès refusé : ton antivirus bloque probablement Java, ajoute le dossier du launcher à ses exceptions.",
    "accès refusé : macOS bloque probablement Java, regarde dans Réglages Système › Confidentialité et sécurité.",
);
pub const JAVA_DISPARU: &str = selon(
    " — ton antivirus l'a peut-être mis en quarantaine ; lance « Réparer »",
    " ; lance « Réparer »",
);
/// Conseil ajouté à une erreur disque (cf `storage::describe_io_error`).
pub const DOSSIER_REFUSE: &str = selon(
    " — accès refusé : vérifie que le dossier n'est pas en lecture seule ni bloqué par l'antivirus.",
    " — accès refusé : vérifie que le dossier n'est pas en lecture seule.",
);
/// Idem, pour les fichiers du jeu (cf `launcher::mojang::describe_io_error`).
pub const FICHIER_REFUSE: &str = selon(
    " — un antivirus, un dossier en lecture seule ou un programme qui garde le fichier ouvert bloque l'accès",
    " — un dossier en lecture seule ou un programme qui garde le fichier ouvert bloque l'accès",
);
pub const PREFS_NON_ECRITES: &str = selon(
    "vérifie que le dossier n'est pas en lecture seule ou bloqué par un antivirus",
    "vérifie que le dossier n'est pas en lecture seule",
);

// Réseau.
/// Suite de « vérifie ta connexion internet ».
pub const PARE_FEU: &str = selon(", ton pare-feu ou ton antivirus", " ou ton pare-feu");
pub const ALTERE_TELECHARGEMENTS: &str = selon("antivirus ou un proxy", "proxy ou un antivirus");

// Pannes reconnues dans le journal du jeu.
pub const SORTIE_AUDIO: &str = selon(
    "Vérifie qu'un casque ou des haut-parleurs sont branchés et activés dans Windows, puis relance le jeu.",
    "Vérifie qu'un casque ou des haut-parleurs sont branchés et choisis dans Réglages Système › Son, puis relance le jeu.",
);
pub const PILOTE_GRAPHIQUE: &str = selon(
    "Mets à jour le pilote de ta carte graphique (NVIDIA / AMD / Intel) depuis le site du fabricant.",
    "Mets macOS à jour : le pilote graphique en fait partie.",
);

/// Réponse de [`launcher_emplacement`].
#[derive(Debug, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Emplacement {
    pub ok: bool,
    /// `dmg` : lancé depuis un volume en lecture seule, donc depuis l'image
    /// disque d'installation. `translocation` : macOS l'exécute depuis une
    /// copie temporaire (application jamais déplacée avec le Finder), elle
    /// aussi en lecture seule. La mise à jour ne peut pas s'y installer. Un
    /// disque externe où l'on peut écrire convient.
    pub raison: Option<&'static str>,
}

/// Pourquoi ce chemin d'exécutable n'est pas un bon emplacement sur Mac.
/// `lecture_seule` : le volume qui le porte.
fn mauvais_emplacement(exe: &Path, lecture_seule: bool) -> Option<&'static str> {
    if exe.to_string_lossy().contains("/AppTranslocation/") {
        Some("translocation")
    } else if lecture_seule {
        Some("dmg")
    } else {
        None
    }
}

/// Le volume qui porte ce fichier est-il monté en lecture seule ? Non si macOS
/// ne répond pas (ne rien bloquer).
#[cfg(target_os = "macos")]
fn volume_en_lecture_seule(chemin: &Path) -> bool {
    use std::os::unix::ffi::OsStrExt;

    let Ok(chemin) = std::ffi::CString::new(chemin.as_os_str().as_bytes()) else {
        return false;
    };
    let mut volume = std::mem::MaybeUninit::<libc::statfs>::uninit();
    // SAFETY : chemin terminé par un zéro, et `volume` n'est lu que si statfs
    // l'a rempli (retour 0).
    unsafe {
        libc::statfs(chemin.as_ptr(), volume.as_mut_ptr()) == 0
            && volume.assume_init().f_flags & libc::MNT_RDONLY as u32 != 0
    }
}

#[cfg(not(target_os = "macos"))]
fn volume_en_lecture_seule(_chemin: &Path) -> bool {
    false
}

/// Le launcher tourne-t-il depuis un endroit où il peut se mettre à jour ?
/// Toujours oui hors Mac, ou si le chemin est illisible (ne rien bloquer).
#[tauri::command]
pub fn launcher_emplacement() -> Emplacement {
    let raison = if MAC {
        std::env::current_exe()
            .ok()
            .and_then(|exe| mauvais_emplacement(&exe, volume_en_lecture_seule(&exe)))
    } else {
        None
    };
    Emplacement {
        ok: raison.is_none(),
        raison,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reconnait_le_dmg_et_la_copie_temporaire() {
        let raison = |dossier: &str, lecture_seule| {
            let exe = format!("{dossier}/RebornLauncher.app/Contents/MacOS/launcher");
            mauvais_emplacement(Path::new(&exe), lecture_seule)
        };
        assert_eq!(raison("/Volumes/RebornLauncher", true), Some("dmg"));
        // Reconnue à son chemin, quoi que dise le volume.
        let copie = "/private/var/folders/x1/T/AppTranslocation/0A1B/d";
        assert_eq!(raison(copie, true), Some("translocation"));
        assert_eq!(raison(copie, false), Some("translocation"));
        assert_eq!(raison("/Applications", false), None);
        assert_eq!(raison("/Users/alex/Applications", false), None);
        // Disque externe où l'on peut écrire : la mise à jour marche.
        assert_eq!(raison("/Volumes/SSD/Applications", false), None);
    }

    /// Le volume système d'un Mac est scellé, donc en lecture seule ; le
    /// dossier temporaire est sur le volume des données.
    #[cfg(target_os = "macos")]
    #[test]
    fn lit_l_etat_reel_du_volume() {
        assert!(volume_en_lecture_seule(Path::new("/")));
        assert!(!volume_en_lecture_seule(&std::env::temp_dir()));
        assert!(!volume_en_lecture_seule(Path::new("/chemin/absent")));
    }

    #[test]
    fn forme_attendue_par_l_interface() {
        let json = |e: &Emplacement| serde_json::to_string(e).unwrap();
        assert_eq!(
            json(&Emplacement {
                ok: true,
                raison: None
            }),
            r#"{"ok":true,"raison":null}"#
        );
        assert_eq!(
            json(&Emplacement {
                ok: false,
                raison: Some("dmg")
            }),
            r#"{"ok":false,"raison":"dmg"}"#
        );
    }

    #[cfg(not(target_os = "macos"))]
    #[test]
    fn toujours_bien_place_hors_mac() {
        assert_eq!(
            launcher_emplacement(),
            Emplacement {
                ok: true,
                raison: None
            }
        );
    }
}

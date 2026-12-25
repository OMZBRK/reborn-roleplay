//! Journal du launcher (`tracing`) : sortie standard partout et, sur Mac,
//! aussi le fichier `logs/launcher.log` du dossier de données. Lancée depuis
//! le Finder, une application Mac perd sa sortie standard : sans ce fichier,
//! aider un joueur à distance demanderait de lui faire ouvrir le Terminal.
//!
//! Le fichier repart de zéro à chaque démarrage. Il ne contient aucun jeton :
//! les messages du launcher n'en citent jamais.

use tracing_subscriber::EnvFilter;

/// À appeler une fois, au tout début. RUST_LOG=info,launcher_lib=debug pour
/// le dev.
pub fn init() {
    let journal = tracing_subscriber::fmt().with_env_filter(
        EnvFilter::try_from_default_env().unwrap_or_else(|_| EnvFilter::new("info")),
    );
    #[cfg(target_os = "macos")]
    if let Some(sortie) = fichier::ouvrir() {
        use tracing_subscriber::fmt::writer::MakeWriterExt;
        let _ = journal
            .with_ansi(false)
            .with_writer(sortie.and(std::io::stdout))
            .try_init();
        fichier::noter_les_paniques();
        return;
    }
    let _ = journal.try_init();
}

/// Mac : vide le fichier et note la version. À appeler une fois l'instance
/// unique acquise : un second lancement, qui s'arrête aussitôt, ne doit pas
/// effacer le journal du launcher déjà ouvert.
#[cfg(target_os = "macos")]
pub fn repartir_de_zero() {
    fichier::vider();
    tracing::info!(
        "Reborn Launcher {} ({}), macOS {}",
        env!("CARGO_PKG_VERSION"),
        std::env::consts::ARCH,
        sysinfo::System::os_version().unwrap_or_else(|| "inconnu".to_string())
    );
}

#[cfg(any(target_os = "macos", test))]
#[cfg_attr(not(target_os = "macos"), allow(dead_code))]
mod fichier {
    use std::fs::{self, File, OpenOptions};
    use std::io;
    use std::path::{Path, PathBuf};

    use crate::launcher::paths;

    fn chemin() -> Option<PathBuf> {
        Some(paths::game_dir().ok()?.join("logs").join("launcher.log"))
    }

    /// `None` si le dossier est inaccessible : le launcher marche sans.
    pub fn ouvrir() -> Option<File> {
        ouvrir_dans(&chemin()?).ok()
    }

    /// En ajout : après [`vider`], l'écriture reprend au début du fichier au
    /// lieu de laisser un trou.
    pub fn ouvrir_dans(chemin: &Path) -> io::Result<File> {
        if let Some(dossier) = chemin.parent() {
            fs::create_dir_all(dossier)?;
        }
        OpenOptions::new().create(true).append(true).open(chemin)
    }

    pub fn vider() {
        if let Some(chemin) = chemin() {
            let _ = vider_dans(&chemin);
        }
    }

    pub fn vider_dans(chemin: &Path) -> io::Result<()> {
        File::create(chemin).map(drop)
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
    use super::fichier::{ouvrir_dans, vider_dans};
    use std::io::Write;

    #[test]
    fn le_journal_repart_du_debut_apres_remise_a_zero() {
        let dossier = std::env::temp_dir().join(format!("reborn-journal-{}", uuid::Uuid::new_v4()));
        let chemin = dossier.join("logs").join("launcher.log");
        let mut fichier = ouvrir_dans(&chemin).unwrap();
        writeln!(fichier, "session d'avant").unwrap();
        vider_dans(&chemin).unwrap();
        writeln!(fichier, "session en cours").unwrap();
        assert_eq!(
            std::fs::read_to_string(&chemin).unwrap(),
            "session en cours\n"
        );
        std::fs::remove_dir_all(&dossier).unwrap();
    }
}

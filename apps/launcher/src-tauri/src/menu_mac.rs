//! Menu de l'application sur Mac (barre en haut de l'écran), en français.
//!
//! Sans menu à nous, Tauri en met un en anglais. Le menu Édition n'est pas
//! décoratif : c'est lui qui fait marcher Cmd+C, Cmd+V et Cmd+A dans les
//! champs. Cmd+W passe par `tray::on_close_requested` (cache la fenêtre),
//! Cmd+Q par `RunEvent::Exit` (quitte vraiment).

use tauri::menu::{AboutMetadata, Menu, PredefinedMenuItem as Element, Submenu, WINDOW_SUBMENU_ID};
use tauri::{AppHandle, Runtime};

const NOM: &str = "Reborn Launcher";

pub fn creer<R: Runtime>(app: &AppHandle<R>) -> tauri::Result<Menu<R>> {
    let a_propos = AboutMetadata {
        name: Some(NOM.into()),
        version: Some(app.package_info().version.to_string()),
        copyright: app.config().bundle.copyright.clone(),
        ..Default::default()
    };
    // macOS affiche toujours le nom de l'application à la place de ce titre.
    let reborn = Submenu::with_items(
        app,
        "Reborn",
        true,
        &[
            &Element::about(app, Some("À propos de Reborn"), Some(a_propos))?,
            &Element::separator(app)?,
            &Element::hide(app, Some("Masquer Reborn"))?,
            &Element::hide_others(app, Some("Masquer les autres"))?,
            &Element::show_all(app, Some("Tout afficher"))?,
            &Element::separator(app)?,
            &Element::quit(app, Some("Quitter Reborn"))?,
        ],
    )?;
    let edition = Submenu::with_items(
        app,
        "Édition",
        true,
        &[
            &Element::undo(app, Some("Annuler"))?,
            &Element::redo(app, Some("Rétablir"))?,
            &Element::separator(app)?,
            &Element::cut(app, Some("Couper"))?,
            &Element::copy(app, Some("Copier"))?,
            &Element::paste(app, Some("Coller"))?,
            &Element::select_all(app, Some("Tout sélectionner"))?,
        ],
    )?;
    let fenetre = Submenu::with_id_and_items(
        app,
        WINDOW_SUBMENU_ID,
        "Fenêtre",
        true,
        &[
            &Element::minimize(app, Some("Réduire"))?,
            &Element::close_window(app, Some("Fermer"))?,
        ],
    )?;
    Menu::with_items(app, &[&reborn, &edition, &fenetre])
}

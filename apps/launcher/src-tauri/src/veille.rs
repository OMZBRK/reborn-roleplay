//! Page endormie quand personne ne la voit (Windows).
//!
//! WebView2 ne sait pas que sa fenêtre est réduite ou cachée dans la zone de
//! notification : c'est à l'application de le lui dire (`IsVisible`). Sans cela,
//! la page se croit à l'écran, garde ses minuteries à pleine cadence et ses
//! images en mémoire pendant toute la partie. Endormie, elle voit
//! `document.hidden`, ne dessine plus rien et rend ses textures. Les événements
//! Tauri continuent d'arriver.
//!
//! Elle passe aussi au niveau de mémoire « bas » de WebView2, qui rend alors à
//! Windows ce qu'il peut : sur un PC de 4 Go, le jeu en a besoin. La page n'est
//! pas suspendue, elle renouvelle la session toutes les 10 min.
//!
//! Sur Mac, WebKit suit déjà la visibilité de la fenêtre : rien à faire.
//!
//! `REBORN_SANS_VEILLE=1` coupe le mécanisme, pour comparer ou dépanner.

use std::sync::atomic::{AtomicU64, Ordering};

use tauri::{AppHandle, Manager, Runtime, Webview, WebviewWindow};

const MAIN_WINDOW: &str = "main";
/// Laisse Windows finir son animation, et ignore un aller-retour rapide.
const DELAI: std::time::Duration = std::time::Duration::from_millis(400);

/// Impair : la page dort, ou va dormir. Pair : éveillée. Chaque changement
/// d'avis incrémente, un sommeil en attente se sait donc périmé.
static TOUR: AtomicU64 = AtomicU64::new(0);

/// La page, et non la fenêtre : `win.hide()` cacherait toute la fenêtre.
fn page<R: Runtime>(win: &WebviewWindow<R>) -> &Webview<R> {
    win.as_ref()
}

/// Niveau de mémoire de WebView2 (`basse` : page endormie). Tauri ne l'expose
/// pas. Un WebView2 d'avant la version 114 ne connaît pas ce réglage : la page
/// dort alors comme avant.
#[cfg(windows)]
fn memoire<R: Runtime>(win: &WebviewWindow<R>, basse: bool) {
    use webview2_com::Microsoft::Web::WebView2::Win32::{
        ICoreWebView2_19, COREWEBVIEW2_MEMORY_USAGE_TARGET_LEVEL_LOW,
        COREWEBVIEW2_MEMORY_USAGE_TARGET_LEVEL_NORMAL,
    };
    use windows::core::Interface;

    let niveau = if basse {
        COREWEBVIEW2_MEMORY_USAGE_TARGET_LEVEL_LOW
    } else {
        COREWEBVIEW2_MEMORY_USAGE_TARGET_LEVEL_NORMAL
    };
    let demande = win.with_webview(move |vue| {
        // SAFETY : `with_webview` passe par le fil principal, le seul où
        // WebView2 accepte d'être appelé, et la page existe encore.
        let resultat = unsafe { vue.controller().CoreWebView2() }
            .and_then(|page| page.cast::<ICoreWebView2_19>())
            .and_then(|page| unsafe { page.SetMemoryUsageTargetLevel(niveau) });
        if let Err(e) = resultat {
            tracing::debug!("niveau de mémoire de la page inchangé : {e}");
        }
    });
    if let Err(e) = demande {
        tracing::debug!("niveau de mémoire de la page non demandé : {e}");
    }
}

#[cfg(not(windows))]
fn memoire<R: Runtime>(_win: &WebviewWindow<R>, _basse: bool) {}

/// Passe au tour voulu ; `None` si on y est déjà.
fn changer(tour: &AtomicU64, dormir: bool) -> Option<u64> {
    tour.fetch_update(Ordering::SeqCst, Ordering::SeqCst, |t| {
        ((t % 2 == 1) != dormir).then_some(t + 1)
    })
    .ok()
    .map(|avant| avant + 1)
}

/// Fenêtre réduite ou cachée.
pub fn endormir<R: Runtime>(app: &AppHandle<R>) {
    if !cfg!(windows) || std::env::var_os("REBORN_SANS_VEILLE").is_some() {
        return;
    }
    let Some(tour) = changer(&TOUR, true) else {
        return;
    };
    let app = app.clone();
    tauri::async_runtime::spawn(async move {
        tokio::time::sleep(DELAI).await;
        // Sur le fil principal, où passent aussi la croix et la réduction.
        let cible = app.clone();
        let _ = app.run_on_main_thread(move || {
            if TOUR.load(Ordering::SeqCst) != tour {
                return;
            }
            if let Some(win) = cible.get_webview_window(MAIN_WINDOW) {
                // La fin d'une partie rouvre la fenêtre depuis un autre fil : cliquer
                // sur la croix au même instant endormirait la page d'une fenêtre à
                // l'écran, qui resterait vide. L'état réel tranche.
                if win.is_visible().unwrap_or(false) && !win.is_minimized().unwrap_or(false) {
                    changer(&TOUR, false);
                    return;
                }
                match page(&win).hide() {
                    // Après `hide` : une page visible reprendrait sa mémoire aussitôt.
                    Ok(()) => {
                        memoire(&win, true);
                        tracing::debug!("page endormie");
                    }
                    Err(e) => tracing::warn!("page impossible à endormir : {e}"),
                }
            }
        });
    });
}

/// Fenêtre de nouveau visible. À appeler avant de la montrer.
pub fn reveiller<R: Runtime>(app: &AppHandle<R>) {
    if changer(&TOUR, false).is_none() {
        return;
    }
    let Some(win) = app.get_webview_window(MAIN_WINDOW) else {
        return;
    };
    memoire(&win, false);
    if let Err(e) = page(&win).show() {
        tracing::error!("page impossible à réveiller : {e}");
    }
    // Windows rend le clavier à la fenêtre avant que la page soit là : sans
    // cela, il faudrait cliquer avant de pouvoir taper.
    if win.is_focused().unwrap_or(false) {
        let _ = page(&win).set_focus();
    }
    tracing::debug!("page réveillée");
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn un_reveil_perime_le_sommeil_en_attente() {
        let tour = AtomicU64::new(0);
        assert_eq!(changer(&tour, false), None, "déjà éveillée");
        let sommeil = changer(&tour, true).unwrap();
        assert_eq!(changer(&tour, true), None, "un seul sommeil à la fois");
        changer(&tour, false).unwrap();
        assert_ne!(tour.load(Ordering::SeqCst), sommeil);
        assert_ne!(changer(&tour, true).unwrap(), sommeil);
    }
}

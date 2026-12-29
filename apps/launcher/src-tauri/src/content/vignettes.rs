//! Vignettes de « Mes captures » : une copie réduite de chaque capture.
//!
//! Une capture occupe 8 Mo une fois affichée (15 Mo en 2560 × 1440), même
//! dans une carte de 206 px de haut : une vingtaine de cartes suffisait à
//! essouffler un petit PC. La vignette, elle, tient dans moins d'1 Mo.
//!
//! Fabriquée à la demande (la page ne la demande que pour les cartes proches
//! de l'écran), une à la fois, puis gardée dans le cache du système. Sans
//! vignette possible, la page montre la capture d'origine.

use std::collections::HashSet;
use std::fs::{self, Metadata};
use std::io::{self, BufRead, BufReader, Seek};
use std::path::{Path, PathBuf};
use std::sync::{Mutex, PoisonError};
use std::time::Instant;

use sha2::{Digest, Sha256};
use tauri::{AppHandle, Manager, Runtime};

use super::{hors_du_fil, is_safe_file_name, screenshots_dir, ContentError};

/// Dans le cache de l'application (`$APPCACHE`), autorisé au protocole asset
/// par tauri.conf.json.
const DOSSIER: &str = "vignettes";

/// Cadre que la vignette couvre au moins, dans les proportions de la capture.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(super) struct Cadre {
    largeur: u32,
    hauteur: u32,
}

impl Cadre {
    /// Une carte de 206 px de haut en demande 360 sur un écran réglé à 175 %.
    /// Au-delà (Mac, écrans 4K), 640 px seraient flous : `nette`.
    pub(super) fn pour(nette: bool) -> Self {
        let (largeur, hauteur) = if nette { (960, 540) } else { (640, 360) };
        Self { largeur, hauteur }
    }

    /// Dimensions de la vignette ; `None` si la capture n'est pas plus grande.
    fn couvrir(self, largeur: u32, hauteur: u32) -> Option<(u32, u32)> {
        if largeur <= self.largeur || hauteur <= self.hauteur {
            return None;
        }
        let (l, h) = (u64::from(largeur), u64::from(hauteur));
        let (cl, ch) = (u64::from(self.largeur), u64::from(self.hauteur));
        let arrondi = |n: u64, d: u64| ((n + d / 2) / d) as u32;
        // Le côté qui atteint le cadre en premier commande.
        if l * ch >= h * cl {
            Some((arrondi(l * ch, h), self.hauteur))
        } else {
            Some((self.largeur, arrondi(h * cl, l)))
        }
    }
}

/// Entre dans le nom des vignettes : à changer avec la façon de les fabriquer,
/// pour que les anciennes soient refaites (et effacées à la liste suivante).
const RECETTE: u32 = 1;

/// Au-delà, la durée est notée dans le journal : la page l'attend.
const LENTE_MS: u128 = 400;

/// Une seule vignette à la fois : deux décodages en parallèle prendraient les
/// deux cœurs d'un petit PC.
static ATELIER: Mutex<()> = Mutex::new(());

/// Dossier des vignettes ; `None` si le système ne donne pas de cache.
pub(super) fn dossier<R: Runtime>(app: &AppHandle<R>) -> Option<PathBuf> {
    Some(app.path().app_cache_dir().ok()?.join(DOSSIER))
}

/// Date de modification d'un fichier, en millisecondes epoch.
pub(super) fn date_ms(meta: &Metadata) -> u64 {
    meta.modified()
        .ok()
        .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
        .map_or(0, |d| d.as_millis() as u64)
}

/// Nom de la vignette d'une capture. Date et taille comprises : un fichier
/// remplacé sous le même nom ne montre jamais l'ancienne image.
pub(super) fn nom(file_name: &str, meta: &Metadata, cadre: Cadre) -> String {
    let (date, taille) = (date_ms(meta), meta.len());
    let cle = format!("{RECETTE}|{}|{date}|{taille}|{file_name}", cadre.largeur);
    format!("{}.png", hex::encode(&Sha256::digest(cle)[..16]))
}

/// Vignettes déjà faites (dossier absent = aucune).
pub(super) fn presentes(dossier: &Path) -> HashSet<String> {
    fs::read_dir(dossier)
        .into_iter()
        .flatten()
        .flatten()
        .map(|e| e.file_name().to_string_lossy().into_owned())
        .collect()
}

/// Efface les vignettes dont la capture n'existe plus, et les fichiers
/// provisoires laissés par un arrêt brutal.
pub(super) fn nettoyer(dossier: &Path, presentes: &HashSet<String>, utiles: &HashSet<String>) {
    // Atelier occupé : le fichier provisoire est celui de la vignette en cours.
    let libre = ATELIER.try_lock();
    for orpheline in presentes.difference(utiles) {
        if libre.is_ok() || !orpheline.ends_with(".tmp") {
            let _ = fs::remove_file(dossier.join(orpheline));
        }
    }
}

/// Capture supprimée : sa vignette part avec elle. Appelé avec ce que le disque
/// disait de la capture juste avant.
pub(super) fn oublier(dossier: &Path, file_name: &str, meta: &Metadata) {
    for nette in [false, true] {
        let _ = fs::remove_file(dossier.join(nom(file_name, meta, Cadre::pour(nette))));
    }
}

/// Vignette d'une capture, fabriquée si besoin. `null` : cette capture n'en a
/// pas (photo JPEG, image déjà petite), la page montre l'originale.
/// `nette` : comme pour `screenshots_list`.
#[tauri::command]
pub async fn screenshots_thumbnail<R: Runtime>(
    app: AppHandle<R>,
    file_name: String,
    nette: bool,
) -> Result<Option<String>, ContentError> {
    if !is_safe_file_name(&file_name) {
        return Err(ContentError::invalid_file_name(&file_name));
    }
    let capture = screenshots_dir()?.join(&file_name);
    let Some(dossier) = dossier(&app) else {
        return Ok(None);
    };
    hors_du_fil(move || {
        preparer(&dossier, &capture, Cadre::pour(nette))
            .map(|v| v.map(|chemin| chemin.to_string_lossy().into_owned()))
            .map_err(|e| ContentError::io("réduire", &capture, &e))
    })
    .await
}

/// Chemin de la vignette de `capture`, fabriquée dans `dossier` si elle n'y
/// est pas encore.
fn preparer(dossier: &Path, capture: &Path, cadre: Cadre) -> io::Result<Option<PathBuf>> {
    let nom_capture = capture.file_name().unwrap_or_default().to_string_lossy();
    if !nom_capture.to_ascii_lowercase().ends_with(".png") {
        return Ok(None);
    }
    let vignette = dossier.join(nom(&nom_capture, &fs::metadata(capture)?, cadre));
    if vignette.is_file() {
        return Ok(Some(vignette));
    }

    let _seul = ATELIER.lock().unwrap_or_else(PoisonError::into_inner);
    let debut = Instant::now();
    let source = BufReader::with_capacity(64 * 1024, fs::File::open(capture)?);
    let Some(image) = reduire(source, cadre)? else {
        return Ok(None);
    };
    // Écrite à côté puis renommée : la page ne lit jamais une moitié d'image.
    fs::create_dir_all(dossier)?;
    let provisoire = vignette.with_extension("tmp");
    fs::write(&provisoire, image.en_png()?)?;
    fs::rename(&provisoire, &vignette)?;

    let ms = debut.elapsed().as_millis();
    if ms >= LENTE_MS {
        tracing::info!(target: "duree", etape = "vignette_lente", ms);
    }
    Ok(Some(vignette))
}

/// Image réduite, trois octets par pixel.
struct Reduite {
    largeur: u32,
    hauteur: u32,
    pixels: Vec<u8>,
}

impl Reduite {
    fn en_png(&self) -> io::Result<Vec<u8>> {
        let mut sortie = Vec::new();
        let mut png = png::Encoder::new(&mut sortie, self.largeur, self.hauteur);
        png.set_color(png::ColorType::Rgb);
        png.set_depth(png::BitDepth::Eight);
        let mut png = png.write_header()?;
        png.write_image_data(&self.pixels)?;
        png.finish()?;
        Ok(sortie)
    }
}

/// Réduit un PNG : chaque pixel est la moyenne exacte de ceux qu'il recouvre.
/// Lu ligne par ligne, jamais entier en mémoire. `None` pour les images que le
/// jeu ne produit pas (petites, transparentes, entrelacées) : l'originale
/// convient.
fn reduire<S: BufRead + Seek>(
    source: S,
    cadre: Cadre,
) -> Result<Option<Reduite>, png::DecodingError> {
    let mut png = png::Decoder::new(source);
    png.set_transformations(png::Transformations::normalize_to_color8());
    let mut lecteur = png.read_info()?;
    let (l, h) = lecteur.info().size();
    let Some((vl, vh)) = cadre.couvrir(l, h).filter(|_| !lecteur.info().interlaced) else {
        return Ok(None);
    };
    let canaux = lecteur.output_color_type().0.samples();

    // Tout se compte en entiers : une colonne de la capture vaut `vl` parts,
    // une colonne de la vignette en réunit `l`. De même en hauteur.
    let total = u64::from(l) * u64::from(h);
    let mut ligne = vec![0u32; vl as usize * 3];
    let mut sommes = vec![0u64; vl as usize * 3];
    let mut manque = h;
    let mut pixels = Vec::with_capacity(vl as usize * vh as usize * 3);

    while let Some(rangee) = lecteur.next_row()? {
        ligne.fill(0);
        let (mut colonne, mut place) = (0, l);
        for p in rangee.data().chunks_exact(canaux) {
            let (rvb, opaque) = match *p {
                [g] => ([g, g, g], true),
                [g, a] => ([g, g, g], a == 255),
                [r, v, b] => ([r, v, b], true),
                [r, v, b, a] => ([r, v, b], a == 255),
                _ => return Ok(None),
            };
            if !opaque {
                return Ok(None);
            }
            let mut parts = vl;
            while parts > 0 {
                let prises = parts.min(place);
                for (somme, c) in ligne[colonne..colonne + 3].iter_mut().zip(rvb) {
                    *somme += u32::from(c) * prises;
                }
                parts -= prises;
                place -= prises;
                if place == 0 {
                    colonne += 3;
                    place = l;
                }
            }
        }

        let mut parts = vh;
        while parts > 0 {
            let prises = parts.min(manque);
            for (somme, c) in sommes.iter_mut().zip(&ligne) {
                *somme += u64::from(*c) * u64::from(prises);
            }
            parts -= prises;
            manque -= prises;
            if manque == 0 {
                pixels.extend(sommes.iter().map(|s| ((s + total / 2) / total) as u8));
                sommes.fill(0);
                manque = h;
            }
        }
    }
    Ok(Some(Reduite {
        largeur: vl,
        hauteur: vh,
        pixels,
    }))
}

#[cfg(test)]
mod tests {
    use super::*;

    const ORDINAIRE: Cadre = Cadre {
        largeur: 640,
        hauteur: 360,
    };

    /// Dossier jetable, effacé à la fin du test.
    struct Essai(PathBuf);

    impl Essai {
        fn neuf() -> Self {
            let dir =
                std::env::temp_dir().join(format!("reborn-vignettes-{}", uuid::Uuid::new_v4()));
            fs::create_dir_all(&dir).unwrap();
            Self(dir)
        }
        fn cache(&self) -> PathBuf {
            self.0.join("cache")
        }
        fn capture(&self, nom: &str, octets: &[u8]) -> PathBuf {
            let chemin = self.0.join(nom);
            fs::write(&chemin, octets).unwrap();
            chemin
        }
    }

    impl Drop for Essai {
        fn drop(&mut self) {
            let _ = fs::remove_dir_all(&self.0);
        }
    }

    /// PNG RVBA comme ceux du jeu, chaque pixel donné par `couleur`.
    fn png_rvba(l: u32, h: u32, couleur: impl Fn(u32, u32) -> [u8; 4]) -> Vec<u8> {
        let pixels: Vec<u8> = (0..h)
            .flat_map(|y| (0..l).map(move |x| (x, y)))
            .flat_map(|(x, y)| couleur(x, y))
            .collect();
        let mut sortie = Vec::new();
        let mut png = png::Encoder::new(&mut sortie, l, h);
        png.set_color(png::ColorType::Rgba);
        png.set_compression(png::Compression::Fast);
        let mut png = png.write_header().unwrap();
        png.write_image_data(&pixels).unwrap();
        png.finish().unwrap();
        sortie
    }

    fn lire(chemin: &Path) -> (u32, u32, Vec<u8>) {
        let fichier = BufReader::new(fs::File::open(chemin).unwrap());
        let mut lecteur = png::Decoder::new(fichier).read_info().unwrap();
        let mut pixels = vec![0; lecteur.output_buffer_size().unwrap()];
        let info = lecteur.next_frame(&mut pixels).unwrap();
        (info.width, info.height, pixels)
    }

    #[test]
    fn dimensions_dans_les_proportions_de_la_capture() {
        assert_eq!(ORDINAIRE.couvrir(1920, 1080), Some((640, 360)));
        assert_eq!(ORDINAIRE.couvrir(2560, 1440), Some((640, 360)));
        assert_eq!(ORDINAIRE.couvrir(1366, 768), Some((640, 360)));
        // Écran ultra-large, puis écran 16:10 : le cadre reste couvert.
        assert_eq!(ORDINAIRE.couvrir(3440, 1440), Some((860, 360)));
        assert_eq!(ORDINAIRE.couvrir(1680, 1050), Some((640, 400)));
        // Jamais agrandie.
        assert_eq!(ORDINAIRE.couvrir(640, 360), None);
        assert_eq!(ORDINAIRE.couvrir(1920, 300), None);
    }

    #[test]
    fn chaque_pixel_est_la_moyenne_de_ceux_qu_il_recouvre() {
        // 1920 × 1080 : blocs de 3 × 3. Un bloc sur deux est blanc, avec un
        // pixel noir ; les autres sont rouges.
        let source = png_rvba(1920, 1080, |x, y| match (x / 3 + y / 3) % 2 {
            0 if x % 3 == 1 && y % 3 == 1 => [0, 0, 0, 255],
            0 => [255, 255, 255, 255],
            _ => [200, 10, 30, 255],
        });
        let image = reduire(io::Cursor::new(source), ORDINAIRE)
            .unwrap()
            .unwrap();
        assert_eq!((image.largeur, image.hauteur), (640, 360));
        assert_eq!(image.pixels.len(), 640 * 360 * 3);
        assert_eq!(image.pixels[..6], [227, 227, 227, 200, 10, 30]);
        assert_eq!(
            image.pixels[640 * 3..640 * 3 + 6],
            [200, 10, 30, 227, 227, 227]
        );
    }

    #[test]
    fn rapport_non_entier_sans_decalage() {
        // 1366 × 768 : un dégradé doit rester un dégradé, jusqu'aux bords.
        let source = png_rvba(1366, 768, |x, y| {
            [(x * 255 / 1365) as u8, (y * 255 / 767) as u8, 128, 255]
        });
        let image = reduire(io::Cursor::new(source), ORDINAIRE)
            .unwrap()
            .unwrap();
        assert_eq!(image.pixels.len(), 640 * 360 * 3);
        for (i, p) in image.pixels.chunks_exact(3).enumerate() {
            let (x, y) = ((i % 640) as f64, (i / 640) as f64);
            assert!((f64::from(p[0]) - (x + 0.5) * 255.0 / 640.0).abs() < 1.5);
            assert!((f64::from(p[1]) - (y + 0.5) * 255.0 / 360.0).abs() < 1.5);
            assert_eq!(p[2], 128);
        }
    }

    #[test]
    fn fabriquee_une_fois_puis_reprise() {
        let essai = Essai::neuf();
        let capture = essai.capture("a.png", &png_rvba(1280, 720, |x, _| [x as u8, 0, 0, 255]));
        let premiere = preparer(&essai.cache(), &capture, ORDINAIRE)
            .unwrap()
            .unwrap();
        assert_eq!(lire(&premiere).0, 640);
        let faite = fs::metadata(&premiere).unwrap().modified().unwrap();
        assert_eq!(
            preparer(&essai.cache(), &capture, ORDINAIRE)
                .unwrap()
                .unwrap(),
            premiere
        );
        assert_eq!(fs::metadata(&premiere).unwrap().modified().unwrap(), faite);
        // Aucun fichier provisoire ne reste.
        assert_eq!(presentes(&essai.cache()).len(), 1);

        // Écran à forte densité : une autre, plus grande. Les deux partent avec
        // la capture.
        let grande = preparer(&essai.cache(), &capture, Cadre::pour(true));
        assert_eq!(lire(&grande.unwrap().unwrap()).0, 960);
        oublier(&essai.cache(), "a.png", &fs::metadata(&capture).unwrap());
        assert!(presentes(&essai.cache()).is_empty());

        // Même nom, autre contenu : une autre vignette, jamais l'ancienne image.
        essai.capture("a.png", &png_rvba(1290, 730, |_, y| [0, y as u8, 0, 255]));
        assert_ne!(
            preparer(&essai.cache(), &capture, ORDINAIRE)
                .unwrap()
                .unwrap(),
            premiere
        );
    }

    #[test]
    fn sans_vignette_possible_l_originale_suffit() {
        let essai = Essai::neuf();
        let petite = essai.capture("p.png", &png_rvba(320, 180, |_, _| [9, 9, 9, 255]));
        let photo = essai.capture("photo.jpg", b"\xff\xd8\xff");
        let percee = essai.capture(
            "t.png",
            &png_rvba(1280, 720, |x, _| [9, 9, 9, (x % 256) as u8]),
        );
        for capture in [petite, photo, percee] {
            assert!(preparer(&essai.cache(), &capture, ORDINAIRE)
                .unwrap()
                .is_none());
        }
        // Rien de créé pour rien.
        assert!(!essai.cache().exists());
    }

    #[test]
    fn capture_abimee_erreur_sans_reste() {
        let essai = Essai::neuf();
        let entiere = png_rvba(1280, 720, |x, y| [(x * y) as u8, x as u8, y as u8, 255]);
        // Coupée : le jeu est en train de l'écrire, ou le disque l'a perdue.
        let coupee = essai.capture("c.png", &entiere[..entiere.len() / 2]);
        assert!(preparer(&essai.cache(), &coupee, ORDINAIRE).is_err());
        assert!(preparer(
            &essai.cache(),
            &essai.capture("n.png", b"rien d'un png"),
            ORDINAIRE
        )
        .is_err());
        assert!(preparer(&essai.cache(), &essai.0.join("absente.png"), ORDINAIRE).is_err());
        assert!(presentes(&essai.cache()).is_empty());
    }

    /// Une vignette hors de la portée du protocole asset ne s'afficherait pas.
    #[test]
    fn dossier_autorise_au_protocole_asset() {
        let conf: serde_json::Value =
            serde_json::from_str(include_str!("../../tauri.conf.json")).unwrap();
        let portee = conf["app"]["security"]["assetProtocol"]["scope"]
            .as_array()
            .unwrap();
        assert!(portee.contains(&format!("$APPCACHE/{DOSSIER}/**").into()));
    }

    /// Mesure à la main : dossier d'images dans REBORN_ESSAI_CAPTURES, vignettes
    /// rendues à côté. `cargo test --lib vignettes -- --ignored --nocapture`.
    #[test]
    #[ignore = "mesure, avec des images à fournir"]
    fn mesure_sur_de_vraies_images() {
        let dossier = PathBuf::from(std::env::var("REBORN_ESSAI_CAPTURES").unwrap());
        for e in fs::read_dir(&dossier).unwrap().flatten() {
            if e.path().extension().is_none_or(|x| x != "png") {
                continue;
            }
            let source = fs::read(e.path()).unwrap();
            for (nette, sortie) in [(false, "vignettes"), (true, "vignettes-nettes")] {
                let t0 = Instant::now();
                let image = reduire(io::Cursor::new(&source), Cadre::pour(nette));
                let image = image.unwrap().unwrap();
                let t1 = Instant::now();
                let png = image.en_png().unwrap();
                println!(
                    "{} : {} Ko, réduite à {} px en {} ms, écrite en {} ms, {} Ko",
                    e.file_name().to_string_lossy(),
                    source.len() / 1024,
                    image.largeur,
                    (t1 - t0).as_millis(),
                    t1.elapsed().as_millis(),
                    png.len() / 1024
                );
                let sortie = dossier.join(sortie);
                fs::create_dir_all(&sortie).unwrap();
                fs::write(sortie.join(e.file_name()), png).unwrap();
            }
        }
    }
}

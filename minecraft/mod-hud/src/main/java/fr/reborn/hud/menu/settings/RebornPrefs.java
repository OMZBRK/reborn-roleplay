package fr.reborn.hud.menu.settings;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.SerializedName;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * État global des préférences UI Reborn — persisté en JSON dans
 * {@code <config_dir>/reborn_prefs.json}.
 *
 * <p>Pas de connection au gameplay (options.txt) pour la PR #3 : on
 * persiste seulement entre sessions du launcher. Quand le câblage
 * options.txt sera nécessaire (PR ultérieure), on ajoute un sync
 * dans {@link #save()}.
 *
 * <p>Les réglages de Minecraft (FPS, VSync, etc.) restent dans {@code options.txt} : Paramètres › Graphismes les
 * écrit directement ; « Compte › Avancé » ouvre les écrans d'options d'origine.
 *
 * <p>Singleton chargé une fois au boot du title screen.
 */
public final class RebornPrefs {

    private static final Logger LOG = LoggerFactory.getLogger("reborn-hud/prefs");

    public static final RebornPrefs INSTANCE = new RebornPrefs();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILENAME = "reborn_prefs.json";

    // ────────────────── Video ──────────────────
    public String resolution = "fhd";     // hd | fhd | qhd | 4k
    public String windowMode = "fullscreen"; // fullscreen | borderless | windowed
    public int fpsMax = 144;              // 30..240
    public int renderDistance = 16;       // 4..32 chunks
    public boolean vsync = true;

    // ────────────────── Audio ──────────────────
    public int volumeMaster = 80;
    public int volumeMusic = 62;
    public int volumeSfx = 75;
    public int volumeVoice = 90;
    public boolean muteOnUnfocus = true;

    // ────────────────── Discord ────────────────
    public boolean discordEnabled = true;
    public boolean discordShowCharacter = true;
    public boolean discordShowMap = false;

    // ────────────────── Viseur (crosshair) ──────
    public boolean crosshairEnabled = false; // false = crosshair vanilla
    public int crosshairPreset = 0;          // index 0..(N-1)
    public int crosshairScale = 100;         // % (50..200), 100 = 1.0
    public int crosshairColor = 0xFFFFFFFF;  // ARGB, blanc par défaut
    public boolean crosshairRainbow = false;
    public boolean crosshairDynamic = false;   // réagit au cooldown d'attaque
    public boolean crosshairHitMarker = true;  // croix au moment du hit
    // Style : "preset" (PNG) | "cross" | "dot" | "circle" (procéduraux).
    public String crosshairStyle = "preset";
    public int crosshairGap = 4;        // px depuis le centre (procédural)
    public int crosshairLength = 6;     // longueur des branches / rayon (procédural)
    public int crosshairThickness = 2;  // épaisseur (procédural)

    // ────────────────── Caméra épaule (3e pers. RP) ──────
    public double camDistance = 3.4;    // blocs (2.0..6.5)
    public double camRight = 0.50;      // décalage latéral magnitude (0..1.2)
    public double camUp = 0.15;         // décalage vertical (-0.6..1.2)
    public int camSide = 1;             // +1 épaule droite, -1 gauche
    public double camTurnSpeed = 0.5;   // vitesse de rotation du corps (0.1..1.0)
    public int camPreset = 0;           // index CameraPreset
    public boolean camImpact = false;   // dip caméra à l'atterrissage (off par défaut)
    public boolean camVanilla = false;  // true = caméra Minecraft vanilla (F5), false = Reborn
    /** Caméra sur les murs (marche sur les murs) : faux = « Suit la paroi » (la paroi devient le sol, défaut), vrai = « Droite ». */
    public boolean camMurDroite = false;

    // ────────────────── Animations de mouvement (GTA-RP) ──────
    public int walkStyle = 0;           // index du style de marche choisi

    // ────────────────── Tablist ──────
    /** true = maintenir Tab (overlay lecture seule) ; false = presser pour ouvrir l'écran interactif. */
    public boolean tablistHold = false;
    /**
     * Style du nametag au-dessus des têtes : 0 détouré, 1 filet doré, 2 emblème du village, 3 ruban laqué. Clé JSON
     * {@code nameplateStyle} gardée (fichiers reborn_prefs.json déjà écrits).
     */
    @SerializedName("nameplateStyle")
    public int nametagStyle = 0;

    // ────────────────── Inventaire ──────
    /** true = la touche E ouvre la SACOCHE RP (si ShinobiCore présent) ; false = inventaire
     *  vanilla. Basculable via {@code /rpinv}. (Sur un serveur sans le plugin, l'inventaire
     *  reste vanilla quoi qu'il arrive — cf. HudKeybinds.) */
    public boolean sacocheInventory = true;
    /** Lueur de rareté des objets au sol (petit halo pixel art) — Réglages → Interface. */
    public boolean aurasSol = true;

    // ────────────────── Radio ──────
    /** Élément HUD « Escouade » : toute l'escouade (ceux qui se taisent en retrait) au lieu de ceux qui parlent seulement. */
    public boolean radioToutEscouade = false;

    // ────────────────── Musique (OST) ──────
    /** Élément HUD « Musique » : le lecteur s'efface après ses 10 s pleines (fondu de 800 ms) au lieu de rester à 70 %. */
    public boolean ostMasquerApres10s = false;

    // ────────────────── Touches ──────
    /** Carte des touches déjà migrée ({@code keybind/TouchesMigration.VERSION}) : 0 = jamais (anciens défauts). */
    public int touchesVersion = 0;
    /** Touches de Reborn Combat accordées à la carte ({@code keybind/TouchesArmes}) : 0 = jamais. */
    public int touchesArmes = 0;
    /** Avis déjà montrés en jeu sur les touches de combat et de course : en double, ou sans touche ({@code keybind/TouchesConflits}). */
    public java.util.List<String> touchesDites = new java.util.ArrayList<>();
    /** Raccourci « couper le micro » de Plasmo Voice (M, conflit avec la carte) déjà migré. */
    public boolean touchesPv = false;
    /** Raccourcis de Plasmo Voice fusionnés avec les touches Reborn (lot 3, {@code voice/PlasmoTouches}) : 0 = jamais. */
    public int touchesPvVersion = 0;

    // ────────────────── Menus Reborn (lot 3) ──────
    /**
     * « Taille des menus Reborn » (Paramètres › Graphismes › Affichage) : false = Automatique (hauteur logique visée
     * 540, la règle du 10/10), true = Petite (hauteur visée 720 : échelle 2 au lieu de 3 en 1440p, 3 au lieu de 4 en
     * 4K, identique en 1080p). Lu par {@code ui/MenuScale#cibleH}.
     */
    public boolean menusPetits = false;

    // ────────────────── Rappels de touches (lot 3) ──────
    /** Paramètres › Interface › Rappels de touches › « Avec des notifications » : false = rappels masqués tant
     *  qu'une notification est affichée (lu par {@code keybind/RappelsTouches}). */
    public boolean rappelsAvecNotifs = true;
    /** « Portée de la voix » : la ligne « Voix : chuchotée » 2,5 s après un appui sur H (lu par RappelsTouches). */
    public boolean rappelsPortee = true;

    // ────────────────── Vitals (Game Plan n° 18, 05/11) ──────
    /** Paramètres › Interface › HUD › « Vitals toujours détaillés » : true = bloc complet en permanence (l'affichage
     *  d'avant), false = compact hors combat (lu par {@code runtime/VitalsMode}). */
    public boolean vitalsToujoursDetailles = false;

    // ────────────────── Images par seconde ──────
    /** Réglages d'images par seconde déjà migrés ({@code runtime/FpsDefauts.VERSION}) : 0 = jamais. */
    public int fpsVersion = 0;

    // ────────────────── Plaques (lot 4, planche c6) ──────
    /** Outil « Plaques » du Poste de garde : les 4 dernières couleurs de halo « Personnalisée » posées (RVB), la plus
     *  récente en tête (lu par {@code staff/GardePlaques}). Préférence locale, jamais envoyée au serveur. */
    public int[] haloRecentes = new int[0];

    // ────────────────── Traces de pas (lot 4, planche c7, 08/11) ──────
    /** Couleur automatique (défaut, décision du 08/11) : blanc sur un sol sombre, sombre sur un sol clair. Faux : {@link #tracesCouleur}.
     *  Préférence locale, jamais envoyée au serveur (lu par {@code concentration/Traces}). */
    public boolean tracesAuto = true;
    /** Couleur choisie à la main pour les traces de pas <b>sur cet écran</b> (RVB, toutes les mêmes : l'anonymat reste entier). */
    public int tracesCouleur = fr.reborn.hud.concentration.Traces.IVOIRE;
    /** Les 4 dernières couleurs de traces « Personnalisée » de ce poste, la plus récente en tête. */
    public int[] tracesRecentes = new int[0];

    private boolean loaded = false;

    private RebornPrefs() {}

    /** Lazy load — appelé automatiquement au premier accès depuis l'UI. */
    public void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        Path path = configPath();
        if (path == null) return;
        if (!Files.exists(path)) {
            LOG.info("prefs file not found ({}), using defaults", path);
            return;
        }
        try {
            String json = Files.readString(path);
            RebornPrefs loaded = GSON.fromJson(json, RebornPrefs.class);
            if (loaded != null) {
                copyFrom(loaded);
                LOG.info("loaded prefs from {}", path);
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("failed to load prefs: {}", e.getMessage());
        }
    }

    /** Sauvegarde immédiate sur disque. */
    public void save() {
        Path path = configPath();
        if (path == null) return;
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(this));
            LOG.debug("saved prefs to {}", path);
        } catch (IOException e) {
            LOG.warn("failed to save prefs: {}", e.getMessage());
        }
    }

    private Path configPath() {
        try {
            return FabricLoader.getInstance().getConfigDir().resolve(FILENAME);
        } catch (Exception e) {
            return null;
        }
    }

    private void copyFrom(RebornPrefs other) {
        this.resolution = other.resolution != null ? other.resolution : this.resolution;
        this.windowMode = other.windowMode != null ? other.windowMode : this.windowMode;
        this.fpsMax = other.fpsMax;
        this.renderDistance = other.renderDistance;
        this.vsync = other.vsync;
        this.volumeMaster = other.volumeMaster;
        this.volumeMusic = other.volumeMusic;
        this.volumeSfx = other.volumeSfx;
        this.volumeVoice = other.volumeVoice;
        this.muteOnUnfocus = other.muteOnUnfocus;
        this.discordEnabled = other.discordEnabled;
        this.discordShowCharacter = other.discordShowCharacter;
        this.discordShowMap = other.discordShowMap;
        this.crosshairEnabled = other.crosshairEnabled;
        this.crosshairPreset = other.crosshairPreset;
        this.crosshairScale = other.crosshairScale;
        this.crosshairColor = other.crosshairColor;
        this.crosshairRainbow = other.crosshairRainbow;
        this.crosshairDynamic = other.crosshairDynamic;
        this.crosshairHitMarker = other.crosshairHitMarker;
        this.crosshairStyle = other.crosshairStyle != null ? other.crosshairStyle : this.crosshairStyle;
        this.crosshairGap = other.crosshairGap;
        this.crosshairLength = other.crosshairLength;
        this.crosshairThickness = other.crosshairThickness;
        this.camDistance = other.camDistance;
        this.camRight = other.camRight;
        this.camUp = other.camUp;
        this.camSide = other.camSide;
        this.camTurnSpeed = other.camTurnSpeed;
        this.camPreset = other.camPreset;
        this.camImpact = other.camImpact;
        this.camVanilla = other.camVanilla;
        this.camMurDroite = other.camMurDroite;
        this.walkStyle = other.walkStyle;
        this.tablistHold = other.tablistHold;
        this.nametagStyle = other.nametagStyle;
        this.sacocheInventory = other.sacocheInventory;
        this.aurasSol = other.aurasSol;
        this.radioToutEscouade = other.radioToutEscouade;
        this.ostMasquerApres10s = other.ostMasquerApres10s;
        this.touchesVersion = other.touchesVersion;
        this.touchesArmes = other.touchesArmes;
        this.touchesDites = other.touchesDites != null ? other.touchesDites : this.touchesDites;
        this.touchesPv = other.touchesPv;
        this.touchesPvVersion = other.touchesPvVersion;
        this.fpsVersion = other.fpsVersion;
        this.menusPetits = other.menusPetits;
        this.rappelsAvecNotifs = other.rappelsAvecNotifs;
        this.rappelsPortee = other.rappelsPortee;
        this.vitalsToujoursDetailles = other.vitalsToujoursDetailles;
        this.haloRecentes = other.haloRecentes != null ? other.haloRecentes : new int[0];
        this.tracesAuto = other.tracesAuto;
        this.tracesCouleur = other.tracesCouleur;
        this.tracesRecentes = other.tracesRecentes != null ? other.tracesRecentes : new int[0];
    }
}

package fr.reborn.hud.cosmetic;

import fr.reborn.hud.animation.MovementAnimations;
import fr.reborn.hud.camera.RebornCamera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Caméra en orbite autour du personnage, dans le vrai monde, le temps d'un écran : {@code CameraRepositionMixin} lit cet
 * état à chaque image. Deux usages :
 * <ul>
 *   <li>{@link #begin} : orbite simple, de face (teinture, bancs) ;</li>
 *   <li>{@link #placer} : outil de placement ({@code RepositionScreen}). En plus : champ de vision fixe, personnage au
 *       milieu de la place laissée par le panneau, vues animées, tête droite, aperçu en mouvement.</li>
 * </ul>
 */
public final class RepositionMode {

    public static final RepositionMode INSTANCE = new RepositionMode();

    private static final double DIST_MIN = 1.8, DIST_MAX = 7.0;
    /** Champ de vision de l'outil de placement (vertical, degrés) : le même réglage chez tout le monde, sans fuite des bords. */
    public static final float CHAMP = 50f;
    private static final double TAN = Math.tan(Math.toRadians(CHAMP / 2));

    /** Aperçu en mouvement, joué sur place et pour soi seul. */
    public enum Allure { DEBOUT, MARCHE, ACCROUPI, COURSE }

    private boolean active, placement, champFixe;

    private float camYaw = 0f;
    private float camPitch = 6f;
    private double distance = 3.2;

    /* outil de placement */
    private Allure allure = Allure.DEBOUT;
    private double foyer = 1, foyerVise = 1, portee = 3, porteeVisee = 3, zoom = 1, cadreX, cadreY;
    private float yawVise, pitchVise;
    private boolean vueAnimee;
    private long avant;

    // Sauvegarde de l'état caméra pour restauration à la sortie.
    private CameraType savedPerspective = CameraType.FIRST_PERSON;
    private RebornCamera.Mode savedCamMode = RebornCamera.Mode.SHOULDER;

    private RepositionMode() {}

    public boolean isActive() { return active; }

    /** L'outil de placement est ouvert : {@link AncrageReel} capte les os et les objets. */
    public boolean enPlacement() { return placement; }

    /** L'image du monde prend {@link #CHAMP}, quel que soit le réglage du joueur (teinture des armures et de l'éventail). */
    public boolean champFixe() { return champFixe; }

    public float camYaw() { return camYaw; }
    public float camPitch() { return camPitch; }

    /** Démarre l'orbite, de face : force la 3e personne arrière et neutralise la caméra épaule. */
    public void begin(Minecraft mc, String cosmeticId, String cosmeticLabel, CosmeticTransform.Anchor defaultAnchor) {
        if (mc.player != null) {
            this.camYaw = mc.player.getYRot() + 180f;
            this.camPitch = 6f;
        }
        this.distance = 3.2;
        if (mc.options != null) {
            savedPerspective = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
        // Neutralise la caméra épaule Reborn le temps du mode (sinon tickView la
        // reforce et CameraThirdPersonMixin la décale en over-the-shoulder).
        savedCamMode = RebornCamera.INSTANCE.mode();
        RebornCamera.INSTANCE.setMode(RebornCamera.Mode.SHOULDER);
        active = true;
    }

    public void end(Minecraft mc) {
        active = champFixe = false;
        if (placement) {
            placement = false;
            allure(Allure.DEBOUT);
            AncrageReel.oublier();
        }
        if (mc.options != null) mc.options.setCameraType(savedPerspective);
        RebornCamera.INSTANCE.setMode(savedCamMode);
    }

    // ─────────────────── Contrôles orbite ───────────────────
    public void orbit(double dx, double dy) {
        vueAnimee = false;
        camYaw = (float) ((camYaw + dx * 0.5) % 360.0);
        camPitch = (float) clamp(camPitch - dy * 0.5, -85.0, 85.0);
    }

    public void zoom(double scrollY) {
        if (placement) zoom = clamp(zoom * Math.pow(0.88, scrollY), 0.35, 2.2);
        else distance = clamp(distance - scrollY * 0.3, DIST_MIN, DIST_MAX);
    }

    // ─────────────────── Outil de placement ───────────────────

    public void placer(Minecraft mc) {
        begin(mc, null, null, null);
        placement = true;
        zoom = 1;
        vueAnimee = false;
        avant = 0;
        allure(Allure.DEBOUT);
    }

    /** Le même cadrage, au champ de vision près : le personnage tombe exactement au milieu de la place libre. */
    public void placerChampFixe(Minecraft mc) {
        placer(mc);
        champFixe = true;
    }

    /**
     * Point de vue : {@code angle} en degrés autour du personnage (0 de face, 180 de dos, −90 son côté gauche, 90 son côté
     * droit), animé ou posé d'un coup.
     */
    public void vue(Minecraft mc, float angle, float plongee, boolean anime) {
        yawVise = (mc.player == null ? 0 : mc.player.yBodyRot) + 180f + angle;
        pitchVise = plongee;
        vueAnimee = anime;
        zoom = 1;
        if (!anime) {
            camYaw = yawVise;
            camPitch = pitchVise;
        }
    }

    /** Angle de la vue courante autour du personnage (voir {@link #vue}), entre −180 et 180. */
    public float angle(Minecraft mc) {
        return (float) PlacementCalcul.tour((vueAnimee ? yawVise : camYaw) - 180 - (mc.player == null ? 0 : mc.player.yBodyRot));
    }

    /**
     * Cadrage, en parts de la hauteur de l'écran : place libre de {@code lx} × {@code ly}, décalée de ({@code dx},
     * {@code dy}) du milieu de l'écran. {@code tete} : gros plan sur la tête.
     */
    public void cadrer(boolean tete, double lx, double ly, double dx, double dy) {
        foyerVise = tete ? 1.5 : 0.98;
        porteeVisee = Math.max((tete ? 1.35 : 2.35) / ly, (tete ? 1.1 : 1.5) / lx) / (2 * TAN);
        cadreX = dx;
        cadreY = dy;
        long t = System.nanoTime();
        double k = avant == 0 ? 1 : 1 - Math.exp(-(t - avant) / 7e7);
        avant = t;
        foyer += (foyerVise - foyer) * k;
        portee += (porteeVisee - portee) * k;
        if (vueAnimee) {
            double r = PlacementCalcul.tour(yawVise - camYaw);
            camYaw += (float) (r * k);
            camPitch += (float) ((pitchVise - camPitch) * k);
            if (Math.abs(r) < 0.05 && Math.abs(pitchVise - camPitch) < 0.05) {
                camYaw = yawVise;
                vueAnimee = false;
            }
        }
    }

    public Allure allure() { return allure; }

    public void allure(Allure a) {
        allure = a;
        MovementAnimations.INSTANCE.apercu(a == Allure.MARCHE ? 1 : a == Allure.COURSE ? 2 : 0);
    }

    /** Fin de l'extraction d'un avatar ({@code AvatarRendererMurMixin}) : tête droite, aperçu accroupi, joueur local seul. */
    public void poser(Entity e, AvatarRenderState s) {
        if (!placement || e != Minecraft.getInstance().player) return;
        s.yRot = 0;
        s.xRot = 0;
        s.isCrouching = allure == Allure.ACCROUPI;
    }

    // ─────────────────── Géométrie caméra ───────────────────

    /** Direction de visée de la caméra (unité) depuis yaw/pitch (repère vanilla). */
    public Vec3 look() {
        double yr = Math.toRadians(camYaw), pr = Math.toRadians(camPitch);
        return new Vec3(-Math.sin(yr) * Math.cos(pr), -Math.sin(pr), Math.cos(yr) * Math.cos(pr));
    }

    /** Point autour duquel la caméra tourne. */
    public Vec3 focus(Minecraft mc) {
        Player p = mc.player;
        if (p == null) return Vec3.ZERO;
        return new Vec3(p.getX(), p.getY() + (placement ? foyer * p.getScale() : 1.0), p.getZ());
    }

    /** Position caméra = focus reculé le long de la visée, décalé pour que le personnage tombe au milieu de la place libre. */
    public Vec3 cameraPosition(Minecraft mc) {
        if (!placement) return focus(mc).subtract(look().scale(distance));
        double recul = portee * zoom * (mc.player == null ? 1 : mc.player.getScale()), h = 2 * TAN * recul;
        double yr = Math.toRadians(camYaw), pr = Math.toRadians(camPitch);
        Vec3 droite = new Vec3(-Math.cos(yr), 0, -Math.sin(yr));
        Vec3 haut = new Vec3(-Math.sin(yr) * Math.sin(pr), Math.cos(pr), Math.cos(yr) * Math.sin(pr));
        return focus(mc).subtract(look().scale(recul)).add(droite.scale(-cadreX * h)).add(haut.scale(cadreY * h));
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}

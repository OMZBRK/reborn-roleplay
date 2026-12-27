package fr.reborn.affinite.scene;

import fr.reborn.affinite.Eleve;
import fr.reborn.affinite.Regles;
import fr.reborn.affinite.aura.AuraTestReborn;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Ce que tout le monde voit : l'aura, la flamme, la braise, le vent. La même scène pour l'élève et pour ceux qui le regardent. */
public final class Scene {

    /** Au-delà, un élève se dessine au plus simple. */
    private static final double LOIN = 24;
    /** Le manteau serre le corps de près. */
    private static final float TAILLE = 0.92f;

    private Scene() {}

    /** Au lancement du jeu. */
    public static void preparer() { Feu.inscrire(); }

    public static void vider() {
        Chaleur.vider();
        Braises.vider();
        Qualite.oublier();
    }

    public static void dessiner(LevelRenderContext ctx) {
        Chaleur.vider();
        // Personne n'apprend : ce mod ne coûte rien.
        if (Eleve.tous().isEmpty() && Braises.vide()) return;
        Qualite.image(Minecraft.getInstance());
        long now = System.currentTimeMillis();
        var vue = ctx.levelState().cameraRenderState;
        Feu f = new Feu(ctx, now);
        for (Eleve e : List.copyOf(Eleve.tous())) {
            var j = Minecraft.getInstance().level.getPlayerByUUID(e.id);
            if (j == null) continue;
            double d = vue.pos.distanceToSqr(e.place);
            e.loin = !e.moi && d > LOIN * LOIN;
            Braises.pour(e.moi);
            e.image(now);
            if (!e.moi && !vue.cullFrustum.isVisible(AABB.ofSize(e.place.add(0, 1.2, 0), 5, 4, 5))) continue;
            chakra(ctx, f, e, now);
            if (e.nature != null) e.nature.dessiner(f, now, e.temps(now));
            else flamme(f, e, now);
        }
        Braises.dessiner(f, now);
        f.soumettre(ctx);
    }

    /** L'aura de TestReborn, à la mesure du flux ; elle prend la couleur de l'élément à mesure qu'il est maîtrisé. */
    private static void chakra(LevelRenderContext ctx, Feu f, Eleve e, long now) {
        if (e.phase == Regles.Phase.PARCHEMIN || e.phase == Regles.Phase.MUDRAS) {
            // Le chakra de l'élément couve dans ses mains jusqu'à l'épreuve.
            float bat = 0.8f + 0.2f * (float) Math.sin(now * 0.005);
            int c = e.teinte(1);
            float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
            f.halo(e.foyer, 0.30f, r, g, b, 0.32f * bat);
            f.sol(e.place.add(0, 0.03, 0), 1.2f, r, g, b, 0.10f * bat);
            return;
        }
        if (e.phase != Regles.Phase.CHAKRA) return;
        long t = e.temps(now);
        float fait = (float) Math.min(1, e.flux.acquis), q = e.qualite, force = Math.clamp(0.12f + (float) e.flux.flux * 0.3f + 0.4f * q, 0, 0.8f) * Math.min(1, t / 900f);
        if (e.finLe > 0) {
            float s = (now - e.finLe) / 1000f;
            force = e.finOk ? Math.max(0, 1 - s / 1.4f) : Math.max(0, 0.4f - s);
        }
        int c = e.teinte(fait * (0.35f + 0.65f * q));
        float plein = AuraTestReborn.presente() && !e.loin ? Qualite.manteau() : 0;
        if (force > 0.03f && plein > 0.02f) {
            AuraTestReborn.envelopper(ctx, e.place, TAILLE, now % 1_000_000 / 1000f, 0.15f + 0.45f * (1 - q), Math.min(1, 0.35f + force), 0.62f * force * plein, c);
            Qualite.porter();
        }
        float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
        if (plein < 0.98f) auraLegere(f, e, ctx.levelState().cameraRenderState.pos, now, r, g, b, force * (1 - plein));
        f.sol(e.place.add(0, 0.03, 0), 1.1f + 0.7f * q, r, g, b, 0.30f * force);
        // Entre ses mains, un point de lumière qui se fait net quand le flux est juste.
        float bat = 0.85f + 0.15f * (float) Math.sin(now * 0.012);
        f.halo(e.foyer, 0.16f + 0.22f * q, r, g, b, (0.15f + 0.45f * q) * bat * Math.min(1, t / 900f));
        if (q > 0.35f) f.etincelle(e.foyer, 0.02f + 0.03f * fait * bat, r, g, b, q);
    }

    /** Une lueur dans son dos et des voiles qui montent en tournant : la même idée que le manteau, pour presque rien. */
    private static void auraLegere(Feu f, Eleve e, Vec3 oeil, long now, float r, float g, float b, float force) {
        if (force < 0.03f) return;
        Vec3 dos = e.place.add(0, 1.05, 0);
        f.halo(dos.add(dos.subtract(oeil).normalize().scale(0.6)), 1.5f, r, g, b, 0.5f * force);
        double s = now % 1_000_000 / 1000.0;
        int voiles = e.loin ? 3 : 7, points = e.loin ? 6 : 11;
        for (int k = 0; k < voiles; k++) {
            var l = new java.util.ArrayList<Feu.Point>(points);
            double vie = (s * 0.55 + k * 0.618) % 1, haut = 1.25 + 0.55 * Math.sin(k * 2.4);
            for (int i = 0; i < points; i++) {
                double u = i / (points - 1.0), y = 0.05 + vie * 0.55 + u * haut, o = k * Math.PI * 2 / voiles + s * 0.45 + 0.55 * Math.sin(y * 2.1 - s * 2.4 + k);
                double loin = 0.56 + 0.10 * Math.sin(y * 3.1 + s * 1.7 + k * 1.3) - 0.10 * u;
                float bord = (float) Math.sin(Math.PI * u), a = force * bord * (float) Math.sin(Math.PI * vie);
                l.add(new Feu.Point(e.place.add(Math.cos(o) * loin, y, Math.sin(o) * loin), 0.015f + 0.085f * bord, r, g, b, 0.95f * a, k * 40 + i));
            }
            f.ligne(true, l, 0, 0, 0);
        }
    }

    private static void flamme(Feu f, Eleve e, long now) {
        long t = e.temps(now);
        Vec3 p = e.foyer;
        float h = e.hauteur * (1 + 0.38f * e.elan), vent = e.vent * f.cote(e.droite());
        int g = (int) (e.id.getLeastSignificantBits() & 63);
        if (h > 0.03f) {
            // Deux épaisseurs : une nappe sombre au fond, le corps devant.
            Vec3 a = e.avant();
            f.halo(p.add(0, h * 0.42, 0), 0.55f + h * 1.5f, 1, 0.42f, 0.12f, 0.17f + 0.10f * Math.max(0, e.elan));
            f.halo(p.add(0, h * 0.25, 0), 0.14f + h * 0.45f, 1, 0.62f, 0.22f, 0.30f);
            if (!e.loin) f.flamme(p.subtract(a.scale(0.05)), h * 1.12f, vent * 1.1f, Math.min(1, e.agite + 0.18f), 0, g + 17, 0.8f);
            f.flamme(p.add(a.scale(0.03)), h, vent, e.agite, e.chaud, g, 1);
            // Sa lumière sur la terre, sous lui.
            f.sol(new Vec3(p.x, e.place.y + 0.025, p.z), 1.0f + h * 1.4f, 1, 0.45f, 0.13f, 0.20f + 0.10f * Math.max(0, e.elan));
            Chaleur.ajouter(p.add(0, h * 0.95, 0), 0.20f + h * 0.28f, Math.min(1, 0.45f + h * 0.6f));
        }
        Regles.Temps x = e.enVol(t);
        if (x == null) return;
        // La braise, sa traîne, puis la paume qui l'appelle quand elle retombe.
        Vec3 la = e.lieu(x, t);
        for (int i = 9; i > 0; i--) if (t - i * 16L > x.debut()) {
            float k = 1 - i / 10f;
            f.etincelle(e.lieu(x, t - i * 16L), 0.012f + 0.026f * k, 1, 0.45f + 0.25f * k, 0.12f, 0.55f * k);
        }
        f.halo(la, 0.17f, 1, 0.55f, 0.18f, 0.55f);
        f.etincelle(la, 0.052f, 1, 0.78f, 0.30f, 1);
        float pres = Math.clamp(1 - (x.fin() - t) / 420f, 0, 1);
        if (pres > 0) f.halo(e.foyer.add(0, -0.02, 0), 0.16f + 0.12f * pres, 1, 0.80f, 0.42f, 0.75f * pres * pres);
    }
}

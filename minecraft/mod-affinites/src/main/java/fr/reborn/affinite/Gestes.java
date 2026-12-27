package fr.reborn.affinite;

import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.animation.layered.IAnimation;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;

/** Les gestes de l'élève, calculés à chaque image. Une couche de PlayerAnimationLib, donc vue de tous ceux qui ont le mod. */
public final class Gestes implements IAnimation {

    /** Rangs dans une pose : hauteur du corps (pixels), dos, tête, puis bras et jambes (x, y, z, pli), en radians. */
    static final int HAUT = 0, DOS = 1, TETE = 2, BD = 5, BG = 9, JD = 13, JG = 17, N = 21;
    /** Au-dessus des démarches et des signes de reborn-hud : pendant les mudras, on les laisse passer. */
    private static final int PRIORITE = 2300;

    private final Avatar qui;

    private Gestes(Avatar qui) { this.qui = qui; }

    static void brancher() {
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(Identifier.fromNamespaceAndPath("reborn-affinites", "gestes"), PRIORITE, Gestes::new);
    }

    @Override
    public boolean isActive() {
        Eleve e = Eleve.de(qui.getUUID());
        return e != null && (e.phase != Regles.Phase.MUDRAS || e.prise > 0.02f);
    }

    @Override
    public void get3DTransform(PlayerAnimBone b) {
        Eleve e = Eleve.de(qui.getUUID());
        if (e == null) return;
        float[] p = e.pose(System.currentTimeMillis());
        float k = e.prise;
        switch (b.getName()) {
            case "body" -> {
                b.position.mul(1 - k).add(0, p[HAUT] * k, 0);
                b.rotation.mul(1 - k);
            }
            case "torso" -> {
                b.rotation.mul(1 - k);
                b.bend += (p[DOS] - b.bend) * k;
            }
            case "head" -> tourner(b, p, TETE, k);
            case "right_arm" -> membre(b, p, BD, k);
            case "left_arm" -> membre(b, p, BG, k);
            case "right_leg" -> membre(b, p, JD, k);
            case "left_leg" -> membre(b, p, JG, k);
            default -> { }
        }
    }

    private static void tourner(PlayerAnimBone b, float[] p, int i, float k) { b.rotation.mul(1 - k).add(p[i] * k, p[i + 1] * k, p[i + 2] * k); }

    private static void membre(PlayerAnimBone b, float[] p, int i, float k) {
        b.position.mul(1 - k);
        tourner(b, p, i, k);
        b.bend += (p[i + 3] - b.bend) * k;
    }

    /* ================================================================ les poses */

    static void poser(float[] p, Eleve e, long now) {
        java.util.Arrays.fill(p, 0);
        float s = now % 1_000_000 / 1000f, r = (float) Math.sin(s * 1.9f);
        long t = e.temps(now);
        jambe(p, JD, 0, -0.9f, 0.10f);
        jambe(p, JG, 0, 0.9f, -0.10f);
        switch (e.phase) {
            case CHAKRA -> {
                // Mains jointes devant la poitrine ; l'effort le tasse, le bon flux le redresse.
                float q = e.qualite, effort = e.finLe == 0 ? Math.min(1, (float) Math.abs(e.flux.ecart()) * 0.5f) : 0, tremble = effort * 0.02f * (float) Math.sin(s * 41);
                p[HAUT] = -0.8f + 0.5f * q + 0.12f * r;
                p[DOS] = 0.16f * effort + 0.02f * r;
                p[TETE] = 0.20f - 0.16f * q + tremble;
                bras(p, BD, -0.86f + tremble, -0.62f, 0, -1.12f);
                bras(p, BG, -0.86f - tremble, 0.62f, 0, -1.12f);
                jambe(p, JD, p[HAUT], -1.2f, 0.09f);
                jambe(p, JG, p[HAUT], 1.3f, -0.09f);
                if (e.finLe > 0 && e.finOk) {
                    // Il relâche : les bras s'ouvrent.
                    float k = Eleve.doux((now - e.finLe) / 260f) * (1 - Eleve.doux((now - e.finLe - 900) / 500f));
                    vers(p, BD, k, -0.35f, 0, 0.55f, -0.35f);
                    vers(p, BG, k, -0.35f, 0, -0.55f, -0.35f);
                    p[TETE] -= 0.22f * k;
                }
            }
            case PARCHEMIN -> {
                p[TETE] = 0.34f;
                p[DOS] = 0.04f + 0.02f * r;
                bras(p, BD, -0.60f, -0.40f, 0, -1.0f);
                bras(p, BG, -0.60f, 0.40f, 0, -1.0f);
            }
            case MUDRAS -> { }
            case EPREUVE -> {
                if (e.nature == null) eprouver(p, e, now, t, s, r);
                else maitriser(p, e, now, s, r);
            }
            case BILAN -> {
                if (e.ok && (e.element.equals("doton") || e.element.equals("futon"))) {
                    // L'élément tourne seul autour de lui : il le laisse faire.
                    p[TETE] = -0.06f + 0.03f * r;
                    p[DOS] = -0.05f + 0.02f * r;
                    p[HAUT] = -0.2f + 0.1f * r;
                    bras(p, BD, -0.42f + 0.05f * r, 0.10f, 0.42f, -0.42f);
                    bras(p, BG, -0.42f - 0.05f * r, -0.10f, -0.42f, -0.42f);
                } else if (e.ok) {
                    // La flamme tient seule dans sa main droite.
                    p[TETE] = 0.12f;
                    p[TETE + 1] = 0.30f;
                    p[DOS] = -0.03f + 0.02f * r;
                    bras(p, BD, -0.62f + 0.02f * r, 0.10f, 0.10f, -0.98f);
                    bras(p, BG, 0.05f, 0, -0.08f, -0.18f);
                } else {
                    // Il tousse, puis s'essuie le front.
                    float c = (now - e.phaseLe) / 1000f, toux = c < 2.1f ? Math.max(0, (float) Math.sin(c * 9)) * (1 - c / 2.6f) : 0, essuie = Eleve.doux((c - 2.4f) / 0.4f) * (1 - Eleve.doux((c - 4.2f) / 0.5f));
                    p[DOS] = 0.18f + 0.30f * toux;
                    p[TETE] = 0.25f + 0.25f * toux - 0.25f * essuie;
                    p[HAUT] = -0.8f * toux;
                    bras(p, BG, 0.05f, 0, -0.10f, -0.25f);
                    bras(p, BD, c < 2.3f ? -1.35f : -0.1f, c < 2.3f ? -0.55f : 0, 0.05f, c < 2.3f ? -1.75f : -0.25f);
                    vers(p, BD, essuie, -2.05f + 0.10f * (float) Math.sin(c * 8), -0.62f + 0.22f * (float) Math.sin(c * 5), 0, -1.45f);
                    jambe(p, JD, p[HAUT], -1.6f, 0.12f);
                    jambe(p, JG, p[HAUT], 1.6f, -0.12f);
                }
            }
        }
    }

    /** L'eau, la foudre, la terre, le vent : le corps suit ce que la main mène. */
    private static void maitriser(float[] p, Eleve e, long now, float s, float r) {
        float dep = e.noteLe == 0 || e.note == null ? 9 : (now - e.noteLe) / 1000f, coup = (float) Math.exp(-6 * dep), faute = e.note != null && e.note.faute() ? coup : 0;
        p[HAUT] = -0.6f + 0.12f * r - 0.9f * coup;
        p[DOS] = 0.05f + 0.02f * r + 0.16f * faute;
        p[TETE] = 0.12f;
        var x = e.epreuve;
        switch (x) {
            case Epreuves.Eau a -> {
                // Les paumes autour de la sphère tournent avec le courant.
                float c = (float) Math.cos(a.angle), h = (float) Math.sin(a.angle), n = Eleve.doux((e.temps(now) - 200) / 1800f);
                bras(p, BD, -0.92f - 0.13f * h, -0.02f - 0.10f * c, 0.10f, -0.66f);
                bras(p, BG, -0.92f + 0.13f * h, 0.02f - 0.10f * c, -0.10f, -0.66f);
                p[TETE] = 0.24f - 0.07f * h * n;
                p[TETE + 1] = -0.12f * c * n;
                p[DOS] += 0.04f * h;
            }
            case Epreuves.Foudre f -> {
                // La charge entre les mains écartées ; la main du côté où elle fuit la retient.
                float t = 0.03f * (float) Math.sin(s * 43) * (0.4f + 1.6f * (1 - (float) f.stabilite()) + 3 * faute);
                bras(p, BD, -1.02f + t, 0.06f, 0.10f, -0.72f);
                bras(p, BG, -1.02f - t, -0.06f, -0.10f, -0.72f);
                p[TETE] = 0.18f + t;
                var o = f.enCours();
                if (o != null) {
                    int c = o.montre(e.temps(now));
                    if (c == Epreuves.GAUCHE) { p[TETE + 1] = 0.30f; vers(p, BD, 0.5f, -1.15f, 0.42f, 0.2f, -0.5f); }
                    if (c == Epreuves.DROITE) { p[TETE + 1] = -0.30f; vers(p, BG, 0.5f, -1.15f, -0.42f, -0.2f, -0.5f); }
                    if (c == Epreuves.HAUT) p[TETE] = -0.22f;
                    if (c == Epreuves.BAS) p[TETE] = 0.42f;
                }
                p[HAUT] -= 0.6f;
            }
            case Epreuves.Terre t when t.pierre() < 0 && t.lancee() -> {
                // Le sol tremble : bien campé, paumes ouvertes, il retient tout.
                float k = t.tenu ? 1 : 0, v = 0.05f * (float) Math.sin(s * 47) * (1 - 0.6f * k);
                p[HAUT] = -1.2f - 1.4f * k;
                p[DOS] = 0.12f + v;
                p[TETE] = -0.05f + v;
                bras(p, BD, -0.75f - 0.6f * k + v, 0.35f, 0.45f, -0.55f + 0.3f * k);
                bras(p, BG, -0.75f - 0.6f * k - v, -0.35f, -0.45f, -0.55f + 0.3f * k);
            }
            case Epreuves.Terre t -> pointer(p, t.prise ? t.px : t.vise ? t.x : t.px, t.prise ? t.py : t.vise ? t.y : 1.2, r, t.prise ? 0.10f : 0);
            case Epreuves.Vent v -> pointer(p, v.vise ? v.tx : 0.6 * Math.cos(s * 2.6), v.vise ? v.ty : 1.3, r, 0);
            default -> { }
        }
        float large = 1.3f + (x instanceof Epreuves.Terre ? 0.7f : 0);
        jambe(p, JD, p[HAUT], -large, 0.13f);
        jambe(p, JG, p[HAUT], large, -0.13f);
        if (e.finLe > 0) {
            float f = (now - e.finLe) / 1000f, k = Eleve.doux(f / (e.finOk ? 0.35f : 0.12f));
            if (e.finOk) {
                vers(p, BD, k, -0.95f, 0.15f, 0.35f, -0.5f);
                vers(p, BG, k, -0.95f, -0.15f, -0.35f, -0.5f);
                p[TETE] += (-0.20f - p[TETE]) * k;
                p[DOS] += (-0.08f - p[DOS]) * k;
            } else {
                vers(p, BD, k, -1.15f, 0.40f, 0.35f, -1.1f);
                vers(p, BG, k, -1.15f, -0.40f, -0.35f, -1.1f);
                p[TETE] += (-0.40f - p[TETE]) * k;
                p[DOS] += (-0.24f - p[DOS]) * k;
            }
        }
    }

    /** Un bras se tend vers ce point du plan, l'autre l'accompagne ; à gauche de l'image, c'est sa main droite. */
    private static void pointer(float[] p, double x, double y, float r, float effort) {
        float d = Eleve.doux((float) (0.5 - x / 0.5)), h = (float) y - 1.35f;
        for (int i = 0; i < 2; i++) {
            boolean droit = i == 0;
            double cote = droit ? 1 : -1, lat = -x - cote * 0.31, haut = Math.atan2(h, Math.hypot(lat, 0.5));
            int b = droit ? BD : BG;
            bras(p, b, -0.72f + 0.03f * r, -0.12f * (float) cote, 0.16f * (float) cote, -0.85f);
            vers(p, b, droit ? d : 1 - d, (float) (-Math.PI / 2 - Math.clamp(haut, -1.1, 1.05)) + 0.10f, (float) Math.clamp(Math.atan2(lat, 0.5), -0.75, 1.2) * (droit ? 1 : 1), 0, -0.16f - effort);
        }
        p[TETE] = (float) Math.clamp(-h * 0.55, -0.5, 0.45);
        p[TETE + 1] = (float) Math.clamp(-x * 0.45, -0.55, 0.55);
        p[DOS] += effort;
    }

    /** Les deux mains en coupe sous la flamme ; elles accompagnent la braise, et l'une d'elles coupe le vent. */
    private static void eprouver(float[] p, Eleve e, long now, long t, float s, float r) {
        Regles.Temps x = e.enVol(t);
        double[] b = x == null ? new double[]{0, 0} : Regles.Flamme.braise(x, t);
        // La paume cède un peu quand la braise y retombe.
        float dep = e.noteLe == 0 ? 9 : (now - e.noteLe) / 1000f, cede = (float) (Math.exp(-7 * dep) * Math.sin(dep * 16));
        float tremble = 0.022f * e.agite * (float) Math.sin(s * 37);
        p[HAUT] = -0.45f + 0.12f * r - 0.8f * Math.max(0, cede);
        p[DOS] = 0.05f + 0.02f * r + 0.10f * e.agite;
        // Son regard suit la braise.
        p[TETE] = 0.36f - 0.46f * (float) b[0];
        p[TETE + 1] = -0.32f * (float) b[1];
        float haut = -0.46f + 0.02f * r + 0.10f * cede - 0.06f * (float) b[0];
        bras(p, BD, haut + tremble, -0.34f, 0.02f, -1.02f);
        bras(p, BG, haut - tremble, 0.34f, -0.02f, -1.02f);
        jambe(p, JD, p[HAUT], -1.1f, 0.10f);
        jambe(p, JG, p[HAUT], 1.1f, -0.10f);
        float v = e.souffle(t);
        if (v > 0) {
            int c = e.cote();
            // Il se penche contre le vent ; à l'abri, la main de ce côté se dresse devant la flamme.
            p[TETE + 1] = 0.22f * c * v;
            p[TETE + 2] = 0.06f * c * v;
            int i = c > 0 ? BD : BG;
            vers(p, i, e.abri, -1.30f, 0.12f * -c, 0.10f * c, -1.05f);
            p[DOS] += 0.14f * e.abri;
        }
        if (e.finLe > 0) {
            float f = (now - e.finLe) / 1000f;
            if (e.finOk) {
                float k = Eleve.doux(f / 0.35f);
                vers(p, BD, k, -1.25f, -0.25f, 0.05f, -0.75f);
                vers(p, BG, k, -1.25f, 0.25f, -0.05f, -0.75f);
                p[TETE] = -0.18f * k;
                p[DOS] = -0.08f * k;
            } else {
                // Il recule la tête, mains écartées.
                float k = Eleve.doux(f / 0.12f);
                vers(p, BD, k, -0.95f, 0.45f, 0.35f, -0.9f);
                vers(p, BG, k, -0.95f, -0.45f, -0.35f, -0.9f);
                p[TETE] = -0.42f * k;
                p[DOS] = -0.22f * k;
            }
        }
    }

    private static void vers(float[] p, int i, float k, float x, float y, float z, float pli) {
        p[i] += (x - p[i]) * k;
        p[i + 1] += (y - p[i + 1]) * k;
        p[i + 2] += (z - p[i + 2]) * k;
        p[i + 3] += (pli - p[i + 3]) * k;
    }

    private static void bras(float[] p, int i, float x, float y, float z, float pli) {
        p[i] = x;
        p[i + 1] = y;
        p[i + 2] = z;
        p[i + 3] = pli;
    }

    /** Une jambe dont la semelle doit être {@code avant} pixels devant la hanche. */
    private static void jambe(float[] p, int i, float haut, float avant, float ecart) {
        float h = 12 + haut, d = Math.min(11.98f, (float) Math.hypot(avant, h));
        float pli = 2 * (float) Math.acos(d / 12), vers = (float) Math.atan2(avant, h);
        p[i] = -vers - pli / 2;
        p[i + 1] = 0;
        p[i + 2] = ecart;
        p[i + 3] = pli;
    }
}

package fr.reborn.affinite.scene;

import com.mojang.blaze3d.platform.InputConstants;
import fr.reborn.affinite.Eleve;
import fr.reborn.affinite.Epreuves;
import fr.reborn.affinite.Regles;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Joue l'épreuve à la place d'un joueur, par les vraies entrées du jeu (clavier, souris), et mesure. Ordres, relus en continu dans le
 * fichier de {@code -Dreborn.affinite.banc} : {@code joue oui|non|mal}, {@code suite 2 5 7} (les signes, quand la partie est à faire de
 * mémoire), {@code ab oui|non}, {@code captures <préfixe>|non}, {@code particules tout|reduites}, {@code echap},
 * {@code rapport}.
 */
public final class Robot implements ClientModInitializer {

    private static final int[] CHIFFRES = {InputConstants.KEY_1, InputConstants.KEY_2, InputConstants.KEY_3, InputConstants.KEY_4, InputConstants.KEY_5, InputConstants.KEY_6,
        InputConstants.KEY_7, InputConstants.KEY_8, InputConstants.KEY_9, InputConstants.KEY_0, InputConstants.KEY_MINUS, InputConstants.KEY_EQUALS};

    private static Path ordres;
    private static int lus;
    private static String joue = "oui", captures = "non", photo;
    private static boolean ab, coupee;
    private static int[] suite = {};
    private static long luLe, tourneLe, image, signeLe, prises;
    private static int rang, sauter, fait;
    private static Regles.Phase phase;
    private static boolean fini, espace, clic;
    private static final Map<String, List<Float>> TEMPS = new TreeMap<>();

    @Override
    public void onInitializeClient() {
        String f = System.getProperty("reborn.affinite.banc");
        if (f == null) return;
        ordres = Path.of(f);
        LevelRenderEvents.COLLECT_SUBMITS.register(c -> image(Minecraft.getInstance()));
        // Entre deux images : la cible du jeu porte alors la dernière image entière, interface comprise.
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (photo == null) return;
            Screenshot.grab(mc.gameDirectory, photo, mc.gameRenderer.mainRenderTarget(), 1, m -> { });
            photo = null;
            sauter = 8;
        });
        System.out.println("[robot] ordres : " + ordres);
    }

    public static boolean coupee() { return coupee; }

    private static void dire(String s) { System.out.println("[robot] " + s); }

    private static void lire(Minecraft mc, long now) {
        if (now - luLe < 150) return;
        luLe = now;
        List<String> l;
        try {
            l = Files.readAllLines(ordres);
        } catch (IOException e) {
            return;
        }
        for (; lus < l.size(); lus++) {
            String[] a = l.get(lus).strip().split("\\s+");
            switch (a[0]) {
                case "joue" -> joue = a[1];
                case "ab" -> { ab = a[1].equals("oui"); coupee = false; }
                case "captures" -> captures = a[1];
                case "suite" -> suite = Arrays.stream(a).skip(1).mapToInt(Integer::parseInt).toArray();
                case "particules" -> mc.options.particles().set(a[1].equals("reduites") ? net.minecraft.server.level.ParticleStatus.DECREASED : net.minecraft.server.level.ParticleStatus.ALL);
                case "echap" -> { touche(mc, InputConstants.KEY_ESCAPE, true); touche(mc, InputConstants.KEY_ESCAPE, false); }
                case "rapport" -> rapport();
                default -> { }
            }
        }
    }

    private static void touche(Minecraft mc, int k, boolean bas) {
        mc.keyboardHandler.keyPress(mc.getWindow().handle(), bas ? InputConstants.PRESS : InputConstants.RELEASE, new KeyEvent(k, 0, 0));
    }

    private static void frapper(Minecraft mc, KeyMapping k) {
        int c = KeyMappingCode.de(k);
        touche(mc, c, true);
        touche(mc, c, false);
    }

    private static void image(Minecraft mc) {
        long now = System.currentTimeMillis(), ns = System.nanoTime();
        lire(mc, now);
        Eleve e = null;
        for (Eleve x : Eleve.tous()) if (x.moi) e = x;
        String ou = e == null ? "rien" : e.element + " " + e.phase;
        float ms = (ns - image) / 1e6f;
        image = ns;
        if (e != null && ms > 60 && sauter == 0) dire(String.format(java.util.Locale.ROOT, "image lente %.0f ms, %s a %d ms", ms, ou, now - e.phaseLe));
        if (sauter > 0) sauter--;
        else if (e == null || e.finLe == 0) TEMPS.computeIfAbsent(ou + (e == null || !ab ? "" : coupee ? " sans" : " avec"), k -> new ArrayList<>()).add(ms);
        if (ab && now - tourneLe > 1000) {
            tourneLe = now;
            coupee = e != null && !coupee;
            sauter = 4;
            if (coupee) Chaleur.vider();
        }
        if (e == null) { phase = null; return; }
        if (e.phase != phase) {
            phase = e.phase;
            prises = 0;
            fait = 0;
            fini = false;
            signeLe = now;
            sauter = 4;
            espace = clic = false;
            dire("phase " + phase + " " + e.element + " rang " + e.rang);
        }
        long t = e.temps(now);
        if (coupee) {
            if (e.flux != null && e.finLe == 0) e.flux.avancer(t);
            else if (phase == Regles.Phase.EPREUVE && e.finLe == 0) e.epreuve.avancer(t);
        }
        photos(mc, e, now);
        if (e.finLe > 0) {
            if (!fini) dire("fin " + phase + " " + (e.finOk ? "reussi" : "rate") + (e.epreuve == null || phase != Regles.Phase.EPREUVE ? "" : " fautes " + e.epreuve.fautes) + " t " + t);
            fini = true;
            if (espace) { espace = false; touche(mc, InputConstants.KEY_SPACE, false); }
            if (clic) { clic = false; bouton(mc, false); }
            return;
        }
        if (joue.equals("non")) return;
        switch (phase) {
            case CHAKRA -> { if (mc.gui.screen() instanceof EcranAffinite) espace(mc, (e.flux.flux - e.flux.milieu() + e.flux.vitesse * 0.28 < 0) != joue.equals("mal")); }
            case MUDRAS -> {
                int[] s = suite.length > 0 ? suite : e.suite;
                if (s == null || fait >= s.length || now - signeLe < 700) return;
                signeLe = now;
                touche(mc, CHIFFRES[s[fait]], true);
                touche(mc, CHIFFRES[s[fait]], false);
                if (++fait == s.length) {
                    dire("signes faits");
                    // Le chiffre de trop, comme un joueur pressé : la barre d'objets ne doit pas bouger.
                    touche(mc, InputConstants.KEY_7, true);
                    touche(mc, InputConstants.KEY_7, false);
                }
            }
            case EPREUVE -> epreuve(mc, e, t);
            default -> { }
        }
    }

    private static void epreuve(Minecraft mc, Eleve e, long t) {
        if (!(mc.gui.screen() instanceof EcranAffinite) || joue.equals("mal") || e.epreuve.fin != 0) return;
        Vec3 but = null;
        switch (e.epreuve) {
            case Epreuves.Eau a -> {
                double q = a.angle + a.elan * 0.05;
                but = e.plan(Epreuves.Eau.CX + Epreuves.Eau.RAYON * Math.cos(q), Epreuves.Eau.CY + Epreuves.Eau.RAYON * Math.sin(q));
            }
            case Epreuves.Vent v -> {
                double[] f = v.feuille(v.suivant, t);
                but = e.plan(f[0], f[1]);
            }
            case Epreuves.Terre x -> {
                int p = x.pierre();
                if (p >= 0) but = x.prise ? e.plan(x.place[p][0], x.place[p][1]) : e.plan(x.px, x.py);
                boolean veut = p >= 0 && x.lancee();
                if (veut != clic) { clic = veut; bouton(mc, veut); }
                long s = x.secousse(t);
                espace(mc, s > -100 && s < Epreuves.Terre.SECOUSSE - 60);
            }
            case Epreuves.Foudre f -> {
                var c = f.enCours();
                if (c == null || t < c.bascule() + 260) return;
                int k = f.pris < 0 || f.pris == c.autre() ? c.cote() : c.autre();
                if (rang == f.suivant * 2 + (f.pris < 0 ? 0 : 1) && t - signeLe < 400) return;
                rang = f.suivant * 2 + (f.pris < 0 ? 0 : 1);
                signeLe = t;
                var o = mc.options;
                frapper(mc, new KeyMapping[]{o.keyUp, o.keyLeft, o.keyDown, o.keyRight}[k - Epreuves.HAUT]);
            }
            case Regles.Flamme f -> {
                if (f.suivant >= f.temps.size()) return;
                Regles.Temps x = f.temps.get(f.suivant);
                espace(mc, x.genre() == Regles.Genre.RAFALE ? t > x.debut() - 80 && t < x.fin() : t > x.fin() - 8 && t < x.fin() + 90);
            }
            default -> { }
        }
        if (but == null) return;
        // Le pointeur glisse vers son but, à la vitesse d'une main.
        double[] p = CameraAffinite.INSTANCE.projeter(but);
        var w = mc.getWindow();
        double vx = (p[0] + 1) / 2 * w.getScreenWidth(), vy = (1 - p[1]) / 2 * w.getScreenHeight(), ax = mc.mouseHandler.xpos(), ay = mc.mouseHandler.ypos();
        double k = e.epreuve instanceof Epreuves.Eau ? 0.6 : 0.16 * Math.min(3, 60 * TEMPO.pas());
        mc.mouseHandler.onMove(w.handle(), ax + (vx - ax) * k, ay + (vy - ay) * k, 0, 0);
    }

    /** Durée de l'image d'avant, pour que la main aille à la même vitesse à 40 ou à 400 images par seconde. */
    private static final class TEMPO {
        private static long avant;

        static double pas() {
            long n = System.nanoTime();
            double d = Math.clamp((n - avant) / 1e9, 0.001, 0.05);
            avant = n;
            return d;
        }
    }

    private static void espace(Minecraft mc, boolean bas) {
        if (bas == espace) return;
        espace = bas;
        touche(mc, InputConstants.KEY_SPACE, bas);
    }

    private static void bouton(Minecraft mc, boolean bas) {
        mc.mouseHandler.onButton(mc.getWindow().handle(), new MouseButtonInfo(KeyMappingCode.de(mc.options.keyAttack), 0), bas ? 1 : 0);
    }

    /** Des images choisies de chaque étape. */
    private static void photos(Minecraft mc, Eleve e, long now) {
        if (captures.equals("non") || coupee) return;
        long[] quand = switch (e.phase) {
            case CHAKRA -> new long[]{1200, 5000};
            case PARCHEMIN -> new long[]{1800};
            case MUDRAS -> new long[]{900};
            case EPREUVE -> new long[]{1500, 5200, 9000, 13000};
            case BILAN -> new long[]{1600};
        };
        for (int i = 0; i < quand.length; i++) if ((prises & 1L << i) == 0 && now - e.phaseLe >= quand[i]) {
            prises |= 1L << i;
            photo = captures + "_" + e.element + "_" + e.phase.name().toLowerCase() + "_" + i + ".png";
        }
    }

    private static void rapport() {
        TEMPS.forEach((k, l) -> {
            float[] v = new float[l.size()];
            double s = 0;
            for (int i = 0; i < v.length; i++) s += v[i] = l.get(i);
            Arrays.sort(v);
            if (v.length > 20) dire(String.format(java.util.Locale.ROOT, "MESURE %-26s n %5d  moy %6.2f ms  med %6.2f  p99 %6.2f  max %6.2f", k, v.length, s / v.length, v[v.length / 2], v[v.length * 99 / 100], v[v.length - 1]));
        });
        TEMPS.clear();
    }
}

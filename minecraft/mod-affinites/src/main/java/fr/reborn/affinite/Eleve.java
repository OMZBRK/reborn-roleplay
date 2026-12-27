package fr.reborn.affinite;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import fr.reborn.affinite.scene.Braises;
import fr.reborn.affinite.scene.Lumiere;
import fr.reborn.affinite.scene.Nature;
import fr.reborn.affinite.scene.Qualite;
import fr.reborn.affinite.scene.Sons;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Quelqu'un qui apprend une affinité, à l'image : moi, et les autres tels que le serveur les raconte. Les deux se dessinent pareil. */
public final class Eleve {

    private static final Map<UUID, Eleve> TOUS = new HashMap<>();
    /** Par numéro d'entité, pour les étapes de l'image qui ne connaissent plus que lui. */
    private static final Int2ObjectOpenHashMap<Eleve> NUMEROS = new Int2ObjectOpenHashMap<>();
    /** Chez les autres, on regarde un peu en arrière : les appuis ont le temps d'arriver. */
    private static final long RECUL = 350;

    public final UUID id;
    public final boolean moi;
    public final String element;
    public final int rang;
    public final Vec3 place;
    /** Le nom de la technique quand c'est une vraie séance, vide en essai ; et si un maître est là. */
    public final String seance;
    public final boolean aide;
    public final float cap;
    /** Devant lui et à sa droite : il ne tourne pas de toute l'épreuve. */
    private final Vec3 face, cote;
    /** Trop loin de la caméra pour les détails. */
    public boolean loin;

    public Regles.Phase phase = Regles.Phase.CHAKRA, avant = Regles.Phase.CHAKRA;
    /** Quand l'étape a commencé, et quand le serveur l'a dite finie (0 tant qu'elle dure). */
    public long phaseLe = System.currentTimeMillis(), finLe;
    public boolean finOk, ok;
    public String pourquoi = "";
    public int[] suite = {};
    public Regles.Flux flux;
    /** La première étape est-elle arrivée ? Elle suit l'ouverture dans un second message : une image peut se glisser entre les deux. */
    public boolean prete;
    /** L'épreuve de l'élément ; {@code flamme} la même quand c'est le feu, nulle sinon. */
    public Epreuves.Epreuve epreuve;
    public Regles.Flamme flamme;
    /** L'élément à l'image, sauf le feu. */
    public final Nature nature;
    private long pret;

    /** Les paumes dans le monde, relevées sur le modèle ; vieilles s'il n'est pas à l'image. */
    Vec3 paumeD, paumeG;
    long mainsLe;

    /** La flamme telle qu'on la voit : tout y glisse, rien n'y saute. */
    public float hauteur, agite = 0.2f, chaud = 0.4f, vent, elan, abri;
    public Vec3 foyer;
    /** De 0 à 1 : la qualité du flux de chakra, et combien la suie marque son visage. */
    public float qualite, suie;
    public Regles.Note note;
    public long noteLe;
    private int vus;
    private long imageLe, semeLe, ventLe;
    private final Lumiere lumiere = new Lumiere();

    private final float[] voulue = new float[Gestes.N], pose = new float[Gestes.N];
    /** À quel point nos gestes tiennent son corps : zéro pendant les mudras, qui ont les leurs. */
    float prise;
    private long poseLe;

    private Eleve(UUID id, boolean moi, JsonObject o) {
        this.id = id;
        this.moi = moi;
        element = o.get("element").getAsString();
        rang = Math.clamp(o.get("rang").getAsInt(), 0, 4);
        JsonArray p = o.getAsJsonArray("place");
        place = new Vec3(p.get(0).getAsDouble(), p.get(1).getAsDouble(), p.get(2).getAsDouble());
        cap = p.get(3).getAsFloat();
        face = Vec3.directionFromRotation(0, cap);
        cote = new Vec3(-Math.cos(Math.toRadians(cap)), 0, -Math.sin(Math.toRadians(cap)));
        seance = o.has("seance") ? o.get("seance").getAsString() : "";
        aide = o.has("aide");
        foyer = paumes();
        nature = Nature.de(this);
        flux = new Regles.Flux(rang, 0, aide);
    }

    /* ================================================================ qui apprend */

    static Eleve ouvrir(UUID id, boolean moi, JsonObject o) {
        fermer(id);
        Eleve e = new Eleve(id, moi, o);
        TOUS.put(id, e);
        return e;
    }

    public static void fermer(UUID id) {
        Eleve e = TOUS.remove(id);
        if (e == null) return;
        NUMEROS.values().removeIf(l -> l == e);
        e.lumiere.oublier();
        Braises.pour(e.moi);
        if (e.hauteur > 0.1f) Braises.fumee(e.foyer, 5, 0.12f, 1100, 0.5f);
    }

    static void oublier() {
        TOUS.values().forEach(e -> e.lumiere.oublier());
        TOUS.clear();
        NUMEROS.clear();
        Braises.vider();
    }

    public static Collection<Eleve> tous() { return TOUS.values(); }

    static Eleve de(UUID id) { return TOUS.get(id); }

    public static Eleve voir(Entity e) {
        if (TOUS.isEmpty()) return null;
        Eleve l = TOUS.get(e.getUUID());
        if (l != null) NUMEROS.put(e.getId(), l);
        else NUMEROS.remove(e.getId());
        return l;
    }

    static Eleve numero(int n) { return TOUS.isEmpty() ? null : NUMEROS.get(n); }

    /** Ce corps suit-il l'épreuve plutôt que sa garde de combat ? */
    public static boolean tenu(Entity e) { return !TOUS.isEmpty() && TOUS.containsKey(e.getUUID()); }

    /* ================================================================ ce que dit le serveur */

    void recevoir(JsonObject o) {
        long now = System.currentTimeMillis();
        Braises.pour(moi);
        switch (o.get("t").getAsString()) {
            case "phase" -> {
                prete = true;
                avant = phase;
                phase = Regles.Phase.values()[o.get("phase").getAsInt()];
                phaseLe = now - (o.has("age") ? o.get("age").getAsLong() : 0);
                pret = now + (o.has("age") ? 400 : 0);
                finLe = 0;
                note = null;
                vus = 0;
                long graine = o.get("graine").getAsLong();
                flux = phase == Regles.Phase.CHAKRA ? new Regles.Flux(rang, graine, aide) : null;
                if (phase == Regles.Phase.EPREUVE) {
                    epreuve = Epreuves.creer(element, rang, graine);
                    flamme = epreuve instanceof Regles.Flamme f ? f : null;
                    naitre();
                }
                if (phase != Regles.Phase.BILAN) suie = 0;
                if (o.has("suite")) suite = o.getAsJsonArray("suite").asList().stream().mapToInt(x -> x.getAsInt()).toArray();
                if (o.has("ok")) ok = o.get("ok").getAsBoolean();
            }
            case "appui" -> {
                JsonArray l = o.getAsJsonArray("l");
                for (int i = 0; i + 3 < l.size(); i += 4) agir(l.get(i).getAsLong(), l.get(i + 1).getAsInt(), l.get(i + 2).getAsInt(), l.get(i + 3).getAsInt());
            }
            case "fin" -> {
                finLe = now;
                finOk = o.get("ok").getAsBoolean();
                pourquoi = o.get("pourquoi").getAsString();
                finir(now);
            }
            default -> { }
        }
    }

    /** Un geste à l'instant {@code t} de l'étape ; le point visé est en millimètres. */
    public void agir(long t, int g, int x, int y) {
        if (finLe > 0 || !prete) return;
        if (flux != null) flux.appuyer(t, g == Epreuves.TIENT);
        else if (phase == Regles.Phase.EPREUVE) epreuve.geste(t, g, x / 1000.0, y / 1000.0);
    }

    /** L'instant de l'étape que l'on voit. */
    public long temps(long now) { return now - phaseLe - (moi ? 0 : RECUL); }

    public boolean tient() { return flux != null ? flux.tenu : phase == Regles.Phase.EPREUVE && epreuve.tenu; }

    /* ================================================================ image par image */

    public Vec3 avant() { return face; }

    /** Sa droite à lui. */
    public Vec3 droite() { return cote; }

    /** À quelle distance devant lui se tient le plan de l'épreuve. */
    public double devant() { return element.equals("suiton") ? 0.62 : 0.50; }

    /** Un point du plan de l'épreuve : x vers la droite de son écran (sa gauche à lui), y au-dessus du sol. */
    public Vec3 plan(double x, double y) { return place.add(avant().scale(devant())).add(droite().scale(-x)).add(0, y, 0); }

    /** Sa paume, telle qu'on la voit, ou là où elle devrait être. */
    public Vec3 paume(boolean droite) {
        if (mains(System.currentTimeMillis())) return droite ? paumeD : paumeG;
        return paumes().add(droite().scale(droite ? 0.2 : -0.2));
    }

    /** Combien de jugements l'image a déjà montrés. */
    public int vus() { return vus; }

    private Vec3 paumes() { return place.add(avant().scale(0.42)).add(0, 1.16, 0); }

    private boolean mains(long now) { return paumeD != null && paumeG != null && now - mainsLe < 400; }

    /** Le vent souffle-t-il, de 0 à 1 ; il s'annonce avant. */
    public float souffle(long t) {
        if (phase != Regles.Phase.EPREUVE || flamme == null || finLe > 0 || flamme.suivant >= flamme.temps.size()) return 0;
        Regles.Temps x = flamme.temps.get(flamme.suivant);
        if (x.genre() != Regles.Genre.RAFALE) return 0;
        return t < x.debut() ? 0.22f * doux((t - x.debut() + Regles.ANNONCE) / (float) Regles.ANNONCE) : 0.22f + 0.78f * doux((t - x.debut()) / 260f);
    }

    /** D'où vient le vent de la rafale en cours : 1 de sa droite, -1 de sa gauche. */
    public int cote() { return flamme == null || flamme.suivant >= flamme.temps.size() ? 1 : flamme.temps.get(flamme.suivant).cote(); }

    /** La braise en l'air, ou nul. */
    public Regles.Temps enVol(long t) {
        if (phase != Regles.Phase.EPREUVE || flamme == null || finLe > 0 || flamme.suivant >= flamme.temps.size()) return null;
        Regles.Temps x = flamme.temps.get(flamme.suivant);
        return x.genre() == Regles.Genre.RAFALE || t < x.debut() ? null : x;
    }

    /** Où elle est dans le monde : elle s'envole de la flamme, de côté et un peu vers l'avant, puis retombe dans la paume. */
    public Vec3 lieu(Regles.Temps x, long t) {
        double[] b = Regles.Flamme.braise(x, t);
        return foyer.add(0, 0.02 + b[0] * (0.52 + 0.42 * hauteur), 0).add(droite().scale(-b[1] * 0.30)).add(avant().scale(0.10 * Math.abs(b[1])));
    }

    public void image(long now) {
        float dt = Math.min(0.1f, (now - imageLe) / 1000f);
        imageLe = now;
        long t = temps(now);
        if (finLe == 0 && now >= pret) {
            if (flux != null) flux.avancer(t);
            else if (phase == Regles.Phase.EPREUVE) epreuve.avancer(t);
        }
        if (phase == Regles.Phase.EPREUVE) while (vus < epreuve.jugements.size()) juger(epreuve.jugements.get(vus++), now);
        boolean droiteSeule = phase == Regles.Phase.BILAN;
        Vec3 but = !mains(now) ? paumes() : droiteSeule ? paumeD : paumeD.lerp(paumeG, 0.5);
        but = but.add(0, 0.06, 0);
        if (nature != null && (phase == Regles.Phase.EPREUVE || droiteSeule)) but = nature.coeur();
        // La main qui se lève contre le vent n'emporte pas la flamme avec elle.
        if (abri > 0.02f && phase == Regles.Phase.EPREUVE) but = foyer;
        foyer = foyer.distanceToSqr(but) > 1 ? but : foyer.lerp(but, 1 - Math.exp(-14 * dt));
        bruler(now, t, dt);
        if (nature != null) nature.image(now, t, dt);
        remuer(now, t, dt);
    }

    /** Vers quoi va la flamme : sa taille dit la maîtrise, son agitation les fautes. */
    private void bruler(long now, long t, float dt) {
        float h = 0, g = 0.22f, c = 0.45f, vite = 5, v = 0, abrite = 0;
        if (phase == Regles.Phase.EPREUVE && flamme != null) {
            float stable = (float) flamme.stabilite(), fait = (float) flamme.avancement();
            h = (0.35f + 0.22f * fait) * (0.45f + 0.55f * stable) * doux((t - 250) / 1900f);
            g = 0.16f + 0.75f * (1 - stable);
            c = 0.30f + 0.45f * fait * stable;
            float s = souffle(t);
            abrite = s > 0 && flamme.tenu ? 1 : 0;
            v = -cote() * s * (1 - 0.72f * abri);
            g = Math.min(1, g + 0.55f * s * (1 - abri));
            h *= 1 - 0.42f * s * (1 - abri);
            if (finLe > 0) {
                float s2 = (now - finLe) / 1000f;
                h = finOk ? 0.66f : s2 < 0.18f ? 0.62f : 0;
                g = finOk ? 0.12f : 1;
                c = finOk ? 1 : 0.1f;
                vite = finOk ? 4 : 16;
            }
        } else if (phase == Regles.Phase.BILAN && flamme != null && ok && avant == Regles.Phase.EPREUVE) {
            h = 0.30f;
            g = 0.10f;
            c = 0.75f;
        }
        // Un frisson lent, jamais deux fois le même.
        float s = now % 1_000_000 / 1000f;
        h *= 1 + 0.035f * (float) Math.sin(s * 3.1) + 0.03f * (float) Math.sin(s * 7.3);
        float k = 1 - (float) Math.exp(-vite * dt);
        hauteur += (h - hauteur) * k;
        agite += (g - agite) * k;
        chaud += (c - chaud) * k;
        abri += (abrite - abri) * (1 - (float) Math.exp(-11 * dt));
        vent += (v - vent) * (1 - (float) Math.exp(-7 * dt));
        elan *= (float) Math.exp(-5 * dt);
        // La flamme éclaire vraiment ; le chakra aussi, moins fort.
        int clarte = hauteur > 0.05f ? 6 + Math.round(Math.min(8, hauteur * 11 + elan * 3)) : phase == Regles.Phase.CHAKRA && finLe == 0 ? 5 + Math.round(4 * qualite) : phase == Regles.Phase.PARCHEMIN || phase == Regles.Phase.MUDRAS ? 7 : 0;
        if (nature != null && (phase == Regles.Phase.EPREUVE || phase == Regles.Phase.BILAN)) clarte = nature.clarte(now);
        // Chez les autres, elle ne vaut pas de refaire le terrain sur un petit PC.
        lumiere.eclairer(foyer.add(0, 0.12, 0), !moi && (loin || Qualite.reduite()) ? 0 : clarte, now);
        if (phase == Regles.Phase.CHAKRA) {
            float q = finLe > 0 ? finOk ? 1 : 0 : (float) Math.clamp(1.25 - Math.abs(flux.ecart()) * 0.55, 0, 1) * Math.min(1, t / 1200f);
            qualite += (q - qualite) * (1 - (float) Math.exp(-4 * dt));
        } else if (phase != Regles.Phase.PARCHEMIN) qualite *= (float) Math.exp(-2 * dt);
    }

    /** Ce qui vole autour de lui. */
    private void remuer(long now, long t, float dt) {
        var h = ThreadLocalRandom.current();
        if (phase == Regles.Phase.CHAKRA && now - semeLe > 55) {
            semeLe = now;
            float a = (float) flux.acquis;
            // Le chakra monte du sol vers ses mains ; plus il est juste, plus il prend la couleur du feu.
            double r = h.nextDouble(0.7, 1.35), q = h.nextDouble(Math.PI * 2);
            Vec3 p = place.add(Math.cos(q) * r, h.nextDouble(0.02, 0.35), Math.sin(q) * r);
            Vec3 tour = new Vec3(-Math.sin(q), 0.5, Math.cos(q)).scale(0.7 * (0.4 + qualite));
            if (h.nextFloat() < 0.35f + 0.65f * qualite) Braises.jeter(Braises.Sorte.ETINCELLE, p, tour, -0.1f, 0.4f, h.nextFloat(0.010f, 0.022f), teinte(a * qualite), 0.95f, h.nextInt(900, 1500), foyer);
            // Mal tenu, il gratte la terre.
            if (Math.abs(flux.ecart()) > 1.05 && t > 1500 && h.nextFloat() < 0.6f) {
                double d = h.nextDouble(Math.PI * 2);
                Braises.jeter(Braises.Sorte.FUMEE, place.add(Math.cos(d) * 0.4, 0.05, Math.sin(d) * 0.4), new Vec3(Math.cos(d) * 1.2, 0.25, Math.sin(d) * 1.2), 0, 0.3f, 0.09f, 0x8A7A66, 0.45f, 700, null);
            }
        }
        if ((phase == Regles.Phase.PARCHEMIN || phase == Regles.Phase.MUDRAS) && now - semeLe > 170) {
            semeLe = now;
            if (nature == null) Braises.feu(foyer, 1, 0.10, 0.12, 0.45);
            else Braises.jeter(Braises.Sorte.ETINCELLE, foyer.add(h.nextDouble(-0.1, 0.1), h.nextDouble(-0.1, 0.1), h.nextDouble(-0.1, 0.1)), new Vec3(0, 0.3, 0), -0.2f, 0.8f, 0.016f, teinte(1), 1, 800, null);
        }
        if (hauteur > 0.08f && now - semeLe > 260 - 170 * agite - 60 * chaud) {
            semeLe = now;
            Braises.feu(foyer.add(0, hauteur * 0.45, 0), 1, 0.04, 0.12 + 0.35 * agite, 0.55 + 0.5 * agite);
            if (agite > 0.55f && h.nextFloat() < 0.35f) Braises.fumee(foyer.add(0, hauteur * 0.85, 0), 1, 0.05f, 900, 0.32f);
        }
        float s = souffle(t);
        if (s > 0 && now - ventLe > 60 - 38 * s) {
            ventLe = now;
            // Le vent traverse la scène de part en part, et emporte des cendres.
            Vec3 d = droite().scale(-cote()), p = place.add(d.scale(-h.nextDouble(1.2, 2.6))).add(avant().scale(h.nextDouble(-0.5, 1.1))).add(0, h.nextDouble(0.3, 2.0), 0);
            double v = 3 + 5 * s;
            Braises.jeter(Braises.Sorte.SOUFFLE, p, d.scale(v).add(0, h.nextDouble(-0.25, 0.25), 0), 0, 0.8f, h.nextFloat(0.18f, 0.50f), 0xDCE6EA, 0.16f + 0.26f * s, h.nextInt(320, 620), null);
            if (h.nextFloat() < 0.5f) Braises.jeter(Braises.Sorte.CENDRE, p, d.scale(v * 0.7).add(0, h.nextDouble(-0.1, 0.5), 0), 0.4f, 3, h.nextFloat(0.012f, 0.025f), h.nextBoolean() ? 0x6E5A45 : 0x8B8F55, 0.9f, 900, null);
            if (hauteur > 0.1f && abri < 0.5f && h.nextFloat() < 0.5f * s) Braises.jeter(Braises.Sorte.ETINCELLE, foyer.add(0, hauteur * 0.3, 0), d.scale(1.5 + h.nextDouble(1.5)).add(0, 0.5, 0), 0, 2, 0.02f, 0xFF8A28, 1, 600, null);
        }
        Regles.Temps x = enVol(t);
        if (x != null && h.nextFloat() < dt * 22) Braises.jeter(Braises.Sorte.ETINCELLE, lieu(x, t), new Vec3(h.nextDouble(-0.1, 0.1), -0.1, h.nextDouble(-0.1, 0.1)), 0.3f, 0.6f, h.nextFloat(0.008f, 0.015f), 0xFFA63A, 0.9f, 420, null);
    }

    /** La couleur du chakra quand il a pris celle de l'élément. */
    private static final Map<String, Integer> COULEURS = Map.of("katon", 0xFF8A2A, "suiton", 0x35D6E8, "raiton", 0xFFE45A, "doton", 0xD99A4E, "futon", 0x9CFFCB);

    /** Du chakra pur à celui de l'élément. */
    public int teinte(float k) {
        int de = fr.reborn.affinite.aura.AuraTestReborn.couleur(), a = COULEURS.getOrDefault(element, 0xFF8A2A), r = 0;
        k = Math.clamp(k * 1.15f, 0, 1);
        for (int s = 16; s >= 0; s -= 8) r |= Math.round((de >> s & 255) + ((a >> s & 255) - (de >> s & 255)) * k) << s;
        return r;
    }

    /* ================================================================ les moments */

    private void naitre() {
        if (nature != null) {
            nature.naitre();
            return;
        }
        hauteur = 0;
        elan = 0.5f;
        Sons.ici("minecraft:item.flintandsteel.use", place.add(0, 1.2, 0), 0.7f, 0.8f);
        Sons.ici("minecraft:item.firecharge.use", place.add(0, 1.2, 0), 0.35f, 1.4f);
        Braises.feu(foyer, 14, 0.02, 0.9, 1.1);
    }

    private void juger(Regles.Jugement j, long now) {
        note = j.note();
        noteLe = now;
        Vec3 la = foyer.add(0, hauteur * 0.3, 0);
        if (nature != null) nature.juger(j.note(), foyer);
        else switch (j.note()) {
            case PARFAIT -> {
                elan = 1;
                Braises.feu(foyer, 16, 0.03, 0.9, 1.5);
                Sons.ici("minecraft:item.firecharge.use", la, 0.35f, 1.5f);
                Sons.ici("minecraft:block.amethyst_block.chime", la, 0.8f, 1.2f);
            }
            case JUSTE -> {
                elan = 0.6f;
                Braises.feu(foyer, 8, 0.03, 0.6, 1.1);
                Sons.ici("minecraft:item.firecharge.use", la, 0.25f, 1.3f);
            }
            case ABRITEE -> {
                elan = 0.7f;
                Braises.feu(foyer, 10, 0.04, 0.4, 1.3);
                Sons.ici("minecraft:block.amethyst_block.chime", la, 0.8f, 1);
            }
            case TOT -> {
                // Elle déborde entre les doigts.
                agite = 1;
                elan = -0.35f;
                Braises.feu(foyer, 22, 0.05, 2.2, 0.8);
                Braises.fumee(la, 3, 0.07f, 800, 0.4f);
                Sons.ici("minecraft:block.fire.extinguish", la, 0.35f, 1.5f);
            }
            case TARD -> {
                hauteur *= 0.45f;
                agite = 0.9f;
                Braises.fumee(la, 7, 0.09f, 1100, 0.5f);
                Sons.ici("minecraft:block.fire.extinguish", la, 0.45f, 1.1f);
            }
            case SOUFFLEE -> {
                hauteur *= 0.35f;
                Braises.fumee(la, 8, 0.09f, 1000, 0.5f);
                Sons.ici("minecraft:block.fire.extinguish", la, 0.45f, 0.9f);
            }
        }
        if (moi) fr.reborn.affinite.scene.CameraAffinite.INSTANCE.choc(j.note().faute() ? 1.4f : j.note() == Regles.Note.PARFAIT ? 0.5f : 0.2f);
    }

    private void finir(long now) {
        Vec3 coeur = place.add(0, 1.1, 0);
        switch (phase) {
            case CHAKRA -> {
                if (finOk) {
                    var h = ThreadLocalRandom.current();
                    for (int i = 0; i < 46; i++) {
                        double a = i * Math.PI * 2 / 46;
                        Braises.jeter(Braises.Sorte.ETINCELLE, place.add(Math.cos(a) * 0.45, h.nextDouble(0.05, 0.9), Math.sin(a) * 0.45), new Vec3(Math.cos(a) * 1.6, h.nextDouble(0.6, 2.2), Math.sin(a) * 1.6), 0.2f, 0.8f, h.nextFloat(0.012f, 0.028f), teinte(h.nextFloat(0.6f, 1)), 1, h.nextInt(700, 1500), null);
                    }
                    Sons.ici("minecraft:block.beacon.activate", coeur, 0.5f, 1.6f);
                } else {
                    Braises.fumee(coeur, 8, 0.16f, 1000, 0.35f);
                    Sons.ici("minecraft:block.beacon.deactivate", coeur, 0.5f, 1.5f);
                }
            }
            case EPREUVE -> {
                if (nature != null) {
                    nature.finir(finOk, now);
                    if (!finOk && element.equals("raiton")) suie = 1;
                    if (!finOk && moi) fr.reborn.affinite.scene.CameraAffinite.INSTANCE.choc(3);
                } else if (finOk) {
                    elan = 1.4f;
                    Braises.feu(foyer, 60, 0.05, 1.5, 2.4);
                    Sons.ici("minecraft:item.firecharge.use", foyer, 0.7f, 0.9f);
                    Sons.ici("minecraft:block.amethyst_block.resonate", foyer, 1, 1);
                } else {
                    // Une dernière bouffée au visage, et de la suie.
                    suie = 1;
                    Braises.feu(foyer, 40, 0.06, 2.4, 1.2);
                    Braises.fumee(foyer.add(0, 0.15, 0), 13, 0.17f, 1700, 0.9f);
                    Sons.ici("minecraft:entity.generic.extinguish_fire", foyer, 0.7f, 0.8f);
                    if (moi) fr.reborn.affinite.scene.CameraAffinite.INSTANCE.choc(3);
                }
            }
            default -> { }
        }
    }

    /* ================================================================ le corps */

    /** La pose de cette image : elle rejoint celle que l'on veut. */
    float[] pose(long now) {
        if (now == poseLe) return pose;
        Gestes.poser(voulue, this, now);
        float s = poseLe == 0 ? 0 : Math.min(0.1f, (now - poseLe) / 1000f), k = 1 - (float) Math.exp(-(finLe > 0 && !finOk ? 18 : 9) * s);
        if (poseLe == 0) System.arraycopy(voulue, 0, pose, 0, pose.length);
        poseLe = now;
        prise += ((phase == Regles.Phase.MUDRAS ? 0 : 1) - prise) * (1 - (float) Math.exp(-12 * s));
        for (int i = 0; i < pose.length; i++) pose[i] += (voulue[i] - pose[i]) * k;
        return pose;
    }

    float coude(boolean droit) { return pose[(droit ? Gestes.BD : Gestes.BG) + 3]; }

    public static float doux(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** À moi : le joueur de ce client, s'il apprend. */
    public static Eleve moi() {
        var p = Minecraft.getInstance().player;
        return p == null ? null : TOUS.get(p.getUUID());
    }

    static List<Eleve> copie() { return List.copyOf(TOUS.values()); }
}

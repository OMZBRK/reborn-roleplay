package fr.reborn.hud.audit;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import fr.reborn.hud.lumiere.LumiereLien;
import fr.reborn.hud.meteo.MeteoClient;
import fr.reborn.hud.runtime.RebornSession;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Banc de mesure, <b>inactif en production</b> : rien ne tourne, et la boucle d'images n'est pas touchée, sans la variable
 * {@code REBORN_PERF_BANC=1} (client de dev). Il se joue seul depuis le menu principal : monde solo ouvert ou créé, heure,
 * météo, place, regard et distance de rendu fixés, ni synchro verticale ni limite d'images, puis chaque case est mesurée
 * deux fois. Résultats dans {@code run/perf/rapport.txt} et {@code rapport.json}, une capture par case dans
 * {@code run/screenshots/perf/}, puis le jeu se ferme.
 *
 * <p>Réglages (docs/technique/LUMIERE.md §7) : {@code REBORN_PERF_CASES} (cases, voir {@link PerfCalcul#lire}),
 * {@code REBORN_PERF_MONDE} (dossier dans {@code saves/} : une copie, le banc y change des règles),
 * {@code REBORN_PERF_POS} (« x y z lacet tangage »), {@code REBORN_PERF_RD} (distance de rendu, 12),
 * {@code REBORN_PERF_TAILLE} (1920x1080), {@code REBORN_PERF_DUREE} (secondes par mesure, 15), {@code REBORN_PERF_CHAUFFE}
 * (secondes jouées avant la première case, 240 : un portable ralentit de 25 % en chauffant, la première case paraîtrait trop
 * rapide), {@code REBORN_LUMIERE_FINESSE} (0 à 3, finesse de l'image des cases « complete » et « cinema »).
 *
 * <p>La fenêtre doit rester <b>au premier plan</b> et le PC inutilisé : derrière une autre, Windows la bride (vers 135
 * images par seconde), et tout paraît gratuit.
 *
 * <p>La mesure est <b>refusée</b> si une case a été mesurée hors du premier plan, si le joueur n'était pas à sa place
 * (commandes refusées), ou si la case « rien » de la fin s'écarte de plus de 5 % de celle du début : la machine n'a pas
 * tenu le même rythme (autre programme, chauffe), les autres chiffres ne se comparent pas.
 */
public final class PerfBanc {

    private static final int MESURES = 2;
    /** Classe d'un autre chantier (créatures), appelée par son nom ; {@code poser(0)} les retire. */
    private static final String CREATURES = "fr.reborn.hud.creature.CreaturesDebug";

    private static final class Resultat {
        final PerfCalcul.Cas cas;
        /** Vide : la case a été mesurée. Sinon pourquoi elle ne l'a pas été. */
        String absente = "";
        boolean lumiereDessinee;
        final PerfCalcul.Bilan[] images = new PerfCalcul.Bilan[MESURES], carte = new PerfCalcul.Bilan[MESURES];
        final double[] octets = new double[MESURES], filMs = new double[MESURES];
        double memoireMo, lumiereMs;
        private long sommeLumiere;
        private int nLumiere;
        /** Ticks de mesure, et ceux où la fenêtre était devant. */
        private int ticks, devant;
        /** Pourquoi la case a été mesurée au mauvais endroit ; vide : elle était à sa place. */
        String malPlace = "";

        Resultat(PerfCalcul.Cas cas) { this.cas = cas; }

        boolean mesuree() { return absente.isEmpty() && images[MESURES - 1] != null; }
        String raison() { return absente.isEmpty() ? "jamais jouée" : absente; }
        double devantPc() { return ticks == 0 ? 0 : 100.0 * devant / ticks; }
        double moyenneMs() { return moyenne(images, 0); }
        double lentesMs() { return moyenne(images, 1); }
        double pireMs() { return Math.max(images[0].pireMs(), images[MESURES - 1].pireMs()); }
        /** 0 : la carte ne donne pas son temps. */
        double carteMs() { return moyenne(carte, 0); }
        double filMs() { return (filMs[0] + filMs[MESURES - 1]) / MESURES; }
        double octetsParImage() { return (octets[0] + octets[MESURES - 1]) / MESURES; }

        private static double moyenne(PerfCalcul.Bilan[] b, int quoi) {
            double s = 0;
            for (PerfCalcul.Bilan x : b) s += quoi == 0 ? x.moyenneMs() : x.lentesMs();
            return s / b.length;
        }
    }

    private static final BancEtapes BANC = new BancEtapes("perf");
    private static final List<Resultat> RESULTATS = new ArrayList<>();
    private static BancMonde monde;
    private static long demarrageMs;
    private static int duree, distance;
    private static boolean creaturesPosees;
    /** Dernière case vraiment jouée (une case absente ne change pas la météo), et chauffe de celle en cours. */
    private static PerfCalcul.Cas avant;
    private static int chauffe;
    /** Place réelle du joueur à la dernière mesure. */
    private static String lieu = "?";

    private PerfBanc() {}

    public static void init() {
        if (!BancMixins.pose("REBORN_PERF_BANC")) return;
        List<PerfCalcul.Cas> cas;
        try {
            cas = PerfCalcul.lire(BancMonde.env("REBORN_PERF_CASES", "rien,lumiere,rien"));
        } catch (IllegalArgumentException e) {
            BANC.log.error("REBORN_PERF_CASES : {} ; banc non lancé", e.getMessage());
            return;
        }
        duree = Math.max(1, BancMonde.env("REBORN_PERF_DUREE", 15));
        distance = Math.max(2, Math.min(32, BancMonde.env("REBORN_PERF_RD", 12)));
        String[] taille = BancMonde.env("REBORN_PERF_TAILLE", "1920x1080").toLowerCase(Locale.ROOT).split("x");
        monde = new BancMonde(BANC, System.getenv("REBORN_PERF_MONDE"), "reborn-banc");

        BANC.chaqueTick = monde::tenir;
        monde.ouvrir(Integer.parseInt(taille[0].trim()), Integer.parseInt(taille[1].trim()), distance,
            BancMonde.env("REBORN_PERF_POS", (String) null), () -> demarrageMs = PerfImages.Memoire.depuisLancement());
        BANC.pas("HUD du RP", mc -> RebornSession.debugForceRp = true);
        monde.devant();
        int chaleur = Math.max(0, BancMonde.env("REBORN_PERF_CHAUFFE", 240)) * 20;
        BANC.etape("chauffe de la machine", (mc, t) -> t >= chaleur);
        int n = 0;
        for (PerfCalcul.Cas c : cas) jouer(c, ++n);
        BANC.pas("retour au calme", mc -> {
            MeteoClient.clear();
            RebornSession.debugForceRp = false;
        });
        BANC.attendre(40);   // les captures finissent de s'écrire
        BANC.pas("rapport", mc -> {
            monde.rendre(mc);
            ecrire(mc);
            mc.stop();
        });
        BANC.demarrer();
    }

    /* ================================================================ une case */

    private static void jouer(PerfCalcul.Cas c, int rang) {
        Resultat r = new Resultat(c);
        RESULTATS.add(r);
        BANC.pas("case " + rang + " : " + c.nom(), mc -> {
            BancMonde.cmd(mc, "kill @e[tag=reborn_perf]");
            if (creaturesPosees) poserCreatures(0);
            if (c.lumiere() && !LumiereLien.disponible()) {
                r.absente = !LumiereLien.present() ? "Reborn Light n'est pas installé"
                    : "lumière améliorée indisponible : " + LumiereLien.raison();
            } else if (c.niveau() > LumiereLien.niveauMax()) {
                r.absente = "niveau refusé sur cette machine : " + LumiereLien.raison();
            } else if (c.creatures() > 0) {
                r.absente = poserCreatures(c.creatures());
            }
            if (!r.absente.isEmpty()) {
                BANC.log.warn("case « {} » absente : {}", c.nom(), r.absente);
                return;
            }
            if (c.meteo() == MeteoClient.CLAIR) MeteoClient.clear();
            else MeteoClient.update(c.meteo(), c.intensite());
            if (c.cochons() > 0) cochons(mc, c.cochons());
            chauffe = PerfCalcul.chauffe(avant, c);
            avant = c;
        });
        // changement de lumière, fondus de la météo, puis le reste de la chauffe : une brume met 16 s de plus à se remplir
        siPresente(r, () -> {
            monde.lumiere(c.niveau(), PerfCalcul.FONDUS);
            BANC.etape(null, (mc, t) -> t >= chauffe - PerfCalcul.FONDUS);
        });
        for (int m = 0; m < MESURES; m++) {
            int k = m;
            BANC.etape("mesure " + (k + 1) + "/" + MESURES, (mc, t) -> {
                if (!r.absente.isEmpty()) return true;
                if (t == 0) {
                    r.lumiereDessinee = BancMonde.lumiereLa(c.niveau());
                    PerfImages.demarrer(duree * 1_000_000_000L);
                }
                r.ticks++;
                if (BancMonde.premierPlan(mc)) r.devant++;
                lieu = BancMonde.lieu(mc);
                if (r.malPlace.isEmpty()) r.malPlace = monde.malPlace(mc);
                if (t == 0) return false;
                if (c.lumiere()) {
                    long carte = LumiereLien.tempsCarteNanos();
                    if (carte > 0) { r.sommeLumiere += carte; r.nLumiere++; }
                }
                if (PerfImages.enCours()) {
                    if (t < (duree + 30) * 20) return false;
                    r.absente = "aucune image comptée (greffon du banc absent)";
                    return true;
                }
                r.images[k] = PerfCalcul.bilan(PerfImages.DUREES, PerfImages.nDurees);
                r.carte[k] = PerfCalcul.bilan(PerfImages.CARTE, PerfImages.nCarte);
                r.octets[k] = PerfImages.octets < 0 ? -1 : (double) PerfImages.octets / Math.max(1, PerfImages.nDurees);
                r.filMs[k] = PerfImages.fil < 0 ? -1 : PerfImages.fil / 1e6 / Math.max(1, PerfImages.nDurees);
                BANC.log.info(String.format(Locale.ROOT,
                    "%s, mesure %d : %.1f i/s, 1 %% bas %.1f i/s, pire %.1f ms, carte %.2f ms, fil %.2f ms",
                    c.nom(), k + 1, r.images[k].moyenneIps(), r.images[k].lentesIps(), r.images[k].pireMs(), r.carte[k].moyenneMs(),
                    r.filMs[k]));
                return true;
            });
            BANC.attendre(10);
        }
        BANC.pas(null, mc -> {
            if (r.nLumiere > 0) r.lumiereMs = r.sommeLumiere / 1e6 / r.nLumiere;
            if (c.lumiere() && r.absente.isEmpty() && !(r.lumiereDessinee && BancMonde.lumiereLa(c.niveau()))) {
                String pourquoi = LumiereLien.raison();
                r.absente = "la lumière améliorée ne dessinait pas" + (pourquoi.isEmpty() ? "" : " : " + pourquoi);
            }
            if (r.absente.isEmpty()) BANC.capture(mc, "perf", String.format(Locale.ROOT, "%02d_%s", rang, c.fichier()));
        });
        BANC.attendre(10);
        BANC.pas(null, mc -> { System.gc(); System.gc(); });
        BANC.attendre(10);
        BANC.pas(null, mc -> r.memoireMo = PerfImages.Memoire.occupee() / 1048576.0);
    }

    /** Joue les étapes ajoutées par {@code ajout}, sautées si la case est absente au moment de les jouer. */
    private static void siPresente(Resultat r, Runnable ajout) {
        BANC.condition = () -> r.absente.isEmpty();
        ajout.run();
        BANC.condition = null;
    }

    /** Cochons immobiles, en rangs de six, de 6 à 20 blocs devant la caméra, posés sur le sol. */
    private static void cochons(Minecraft mc, int n) {
        for (int i = 0; i < n; i++) {
            double cote = (i % 6 - 2.5) * 2.2, devant = 6 + (i / 6) * 2.8;
            BancMonde.cmd(mc, "execute rotated ~ 0 positioned ^%.1f ^ ^%.1f positioned over motion_blocking_no_leaves run summon "
                + "minecraft:pig ~ ~ ~ {NoAI:1b,Silent:1b,PersistenceRequired:1b,DeathLootTable:\"minecraft:empty\","
                + "Rotation:[%df,0f],Tags:[\"reborn_perf\"]}", cote, devant, (i * 47) % 360);
        }
    }

    /** @return vide si c'est fait, sinon pourquoi la case est absente */
    private static String poserCreatures(int n) {
        try {
            Class.forName(CREATURES).getMethod("poser", int.class).invoke(null, n);
            creaturesPosees = n > 0;
            return "";
        } catch (ClassNotFoundException | NoSuchMethodException e) {
            return "les créatures ne sont pas dans cette version du mod";
        } catch (InvocationTargetException e) {
            BANC.log.warn("créatures", e.getCause());
            return "les créatures ont échoué : " + e.getCause();
        } catch (IllegalAccessException | RuntimeException | LinkageError e) {
            return "les créatures ont échoué : " + e;
        }
    }

    /* ================================================================ rapport */

    /** Pourquoi la mesure est refusée ; vide : elle est bonne. */
    private static String refus() {
        Resultat a = RESULTATS.getFirst(), b = RESULTATS.getLast();
        if (!a.mesuree() || !b.mesuree()) return "les cases « rien » du début et de la fin n'ont pas pu être mesurées";
        for (Resultat r : RESULTATS) {
            if (r.mesuree() && !r.malPlace.isEmpty()) return "case « " + r.cas.nom() + " » : " + r.malPlace;
        }
        for (Resultat r : RESULTATS) {
            if (r.mesuree() && r.devant < r.ticks) {
                return String.format(Locale.FRENCH, "case « %s » : fenêtre du jeu au premier plan pendant %.0f %% de la mesure seulement ; "
                    + "Windows bride le reste. Recommence sans toucher au PC", r.cas.nom(), Math.floor(r.devantPc()));
            }
        }
        double e = PerfCalcul.ecart(a.moyenneMs(), b.moyenneMs());
        return e <= PerfCalcul.ECART_MAX ? "" : String.format(Locale.FRENCH,
            "la case « rien » a changé de %.1f %% entre le début et la fin (%.0f %% au plus) : ferme les autres programmes et recommence",
            e, PerfCalcul.ECART_MAX);
    }

    private static void ecrire(Minecraft mc) {
        String refus = refus();
        JsonObject json = json(mc, refus);
        String texte = texte(json, refus);
        BANC.log.info("\n{}", texte);
        try {
            Path dossier = mc.gameDirectory.toPath().resolve("perf");
            Files.createDirectories(dossier);
            Files.writeString(dossier.resolve("rapport.json"),
                new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().serializeNulls().create().toJson(json), StandardCharsets.UTF_8);
            Files.writeString(dossier.resolve("rapport.txt"), texte, StandardCharsets.UTF_8);
        } catch (IOException e) {
            BANC.log.error("Rapport impossible à écrire", e);
        }
    }

    private static JsonObject json(Minecraft mc, String refus) {
        JsonObject o = new JsonObject();
        o.addProperty("date", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
        o.addProperty("valide", refus.isEmpty());
        o.addProperty("refus", refus);

        JsonObject machine = new JsonObject();
        try {
            var d = RenderSystem.getDevice().getDeviceInfo();
            machine.addProperty("carte", d.name());
            machine.addProperty("vendeur", d.vendorName());
            machine.addProperty("pilote", d.driverInfo());
            machine.addProperty("moteur", d.backendName());
        } catch (RuntimeException e) {
            machine.addProperty("carte", "?");
            machine.addProperty("moteur", "?");
        }
        machine.addProperty("systeme", System.getProperty("os.name") + " " + System.getProperty("os.arch"));
        machine.addProperty("java", System.getProperty("java.version"));
        machine.addProperty("coeurs", Runtime.getRuntime().availableProcessors());
        machine.addProperty("memoireMaxMo", Runtime.getRuntime().maxMemory() / 1048576);
        o.add("machine", machine);

        JsonObject jeu = new JsonObject();
        jeu.addProperty("resolution", mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight());
        jeu.addProperty("distanceRendu", distance);
        jeu.addProperty("monde", monde.nom());
        jeu.addProperty("place", String.format(Locale.ROOT, "%s, regard %.1f %.1f", lieu, monde.lacet, monde.tangage));
        jeu.addProperty("placeVoulue", String.format(Locale.ROOT, "%.1f %.1f %.1f", monde.x, monde.y, monde.z));
        jeu.addProperty("secondesParMesure", duree);
        jeu.addProperty("demarrageMs", demarrageMs);
        JsonObject mods = new JsonObject();
        FabricLoader.getInstance().getAllMods().stream().filter(m -> m.getContainingMod().isEmpty())
            .sorted(java.util.Comparator.comparing(m -> m.getMetadata().getId()))
            .forEach(m -> mods.addProperty(m.getMetadata().getId(), m.getMetadata().getVersion().getFriendlyString()));
        jeu.add("mods", mods);
        o.add("jeu", jeu);

        JsonArray cases = new JsonArray();
        for (Resultat r : RESULTATS) cases.add(json(r));
        o.add("cases", cases);
        return o;
    }

    private static JsonObject json(Resultat r) {
        JsonObject o = new JsonObject();
        o.addProperty("nom", r.cas.nom());
        o.addProperty("etat", r.mesuree() ? "mesuree" : "absente");
        if (!r.mesuree()) {
            o.addProperty("raison", r.raison());
            return o;
        }
        o.addProperty("moyenneMs", rond(r.moyenneMs()));
        o.addProperty("moyenneIps", rond(PerfCalcul.ips(r.moyenneMs())));
        o.addProperty("bas1pcIps", rond(PerfCalcul.ips(r.lentesMs())));
        o.addProperty("pireMs", rond(r.pireMs()));
        nombre(o, "carteMs", r.carteMs(), r.carte[0].images() > 0);
        nombre(o, "filMs", r.filMs(), r.filMs[0] >= 0);
        nombre(o, "carteLumiereMs", r.lumiereMs, r.lumiereMs > 0);
        nombre(o, "octetsParImage", Math.rint(r.octetsParImage()), r.octets[0] >= 0);
        o.addProperty("memoireMo", rond(r.memoireMo));
        o.addProperty("premierPlanPc", rond(r.devantPc()));
        o.addProperty("ecartEntreMesuresPc", rond(PerfCalcul.ecart(r.images[0].moyenneMs(), r.images[1].moyenneMs())));
        JsonArray mesures = new JsonArray();
        for (int i = 0; i < MESURES; i++) {
            JsonObject m = new JsonObject();
            m.addProperty("images", r.images[i].images());
            m.addProperty("moyenneMs", rond(r.images[i].moyenneMs()));
            m.addProperty("lentes1pcMs", rond(r.images[i].lentesMs()));
            m.addProperty("pireMs", rond(r.images[i].pireMs()));
            nombre(m, "carteMs", r.carte[i].moyenneMs(), r.carte[i].images() > 0);
            nombre(m, "octetsParImage", Math.rint(r.octets[i]), r.octets[i] >= 0);
            mesures.add(m);
        }
        o.add("mesures", mesures);
        return o;
    }

    /** Valeur, ou null quand la machine ne la donne pas (jamais un faux zéro). */
    private static void nombre(JsonObject o, String nom, double v, boolean connu) {
        if (connu) o.addProperty(nom, rond(v));
        else o.add(nom, JsonNull.INSTANCE);
    }

    private static double rond(double v) { return Math.round(v * 1000.0) / 1000.0; }

    private static String texte(JsonObject json, String refus) {
        JsonObject machine = json.getAsJsonObject("machine"), jeu = json.getAsJsonObject("jeu");
        StringBuilder s = new StringBuilder();
        s.append("Banc de mesure Reborn, ").append(json.get("date").getAsString()).append("\n\n");
        s.append(refus.isEmpty() ? "MESURE BONNE" : "MESURE REFUSÉE : " + refus).append("\n\n");
        s.append("Carte      ").append(machine.get("carte").getAsString()).append(", moteur ")
            .append(machine.get("moteur").getAsString()).append('\n');
        s.append("Machine    ").append(machine.get("systeme").getAsString()).append(", Java ")
            .append(machine.get("java").getAsString()).append(", ").append(machine.get("coeurs").getAsInt())
            .append(" cœurs, ").append(machine.get("memoireMaxMo").getAsLong()).append(" Mo permis\n");
        s.append("Image      ").append(jeu.get("resolution").getAsString()).append(", distance de rendu ").append(distance).append('\n');
        s.append("Monde      ").append(monde.nom()).append(", place ").append(jeu.get("place").getAsString()).append('\n');
        s.append("Démarrage  ").append(String.format(Locale.FRENCH, "%.1f s jusqu'au menu", demarrageMs / 1000.0)).append('\n');

        s.append("Fenêtre    au premier plan ").append(String.format(Locale.FRENCH, "%.0f %% du temps dans la case la moins bonne",
            Math.floor(RESULTATS.stream().filter(Resultat::mesuree).mapToDouble(Resultat::devantPc).min().orElse(0)))).append("\n\n");

        double repere = RESULTATS.getFirst().mesuree() && RESULTATS.getLast().mesuree()
            ? (RESULTATS.getFirst().moyenneMs() + RESULTATS.getLast().moyenneMs()) / 2 : 0;
        s.append(String.format("%-26s %8s %8s %9s %9s %9s %8s %11s %9s %10s%n", "case", "i/s", "1 % bas", "ms/image", "pire ms",
            "carte ms", "fil ms", "octets/im.", "Java Mo", "écart ms"));
        for (Resultat r : RESULTATS) {
            if (!r.mesuree()) {
                s.append(String.format("%-26s absente : %s%n", r.cas.nom(), r.raison()));
                continue;
            }
            s.append(String.format(Locale.FRENCH, "%-26s %8.1f %8.1f %9.2f %9.1f %9s %8s %11s %9.0f %10s%n", r.cas.nom(),
                PerfCalcul.ips(r.moyenneMs()), PerfCalcul.ips(r.lentesMs()), r.moyenneMs(), r.pireMs(),
                r.carte[0].images() > 0 ? String.format(Locale.FRENCH, "%.2f", r.carteMs()) : "?",
                r.filMs[0] >= 0 ? String.format(Locale.FRENCH, "%.2f", r.filMs()) : "?",
                r.octets[0] >= 0 ? String.format(Locale.FRENCH, "%.0f", r.octetsParImage()) : "?", r.memoireMo,
                repere <= 0 ? "?" : String.format(Locale.FRENCH, "%+.2f", r.moyenneMs() - repere)));
            if (r.lumiereMs > 0) {
                s.append(String.format(Locale.FRENCH, "%-26s dont %.2f ms de carte comptées par Reborn Light%n", "", r.lumiereMs));
            }
        }
        s.append("\n« 1 % bas » : vitesse moyenne pendant les 1 % d'images les plus lentes. « écart » : temps en plus par image,\n")
            .append("face à la moyenne des deux cases « rien ». Chaque ligne est la moyenne de deux mesures de ").append(duree)
            .append(" s.\n« carte » compte aussi les attentes de la carte ; « fil » est le temps de processeur du fil de rendu. Fil proche de\n")
            .append("ms/image : c'est le processeur qui freine ; bien plus bas : c'est la carte.\n\nMods\n");
        jeu.getAsJsonObject("mods").entrySet().forEach(e ->
            s.append("  ").append(e.getKey()).append(' ').append(e.getValue().getAsString()).append('\n'));
        return s.toString();
    }
}

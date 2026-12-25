package fr.reborn.hud.technique;

import com.google.gson.JsonObject;
import fr.reborn.hud.technique.Emplacements.Avis;
import fr.reborn.hud.technique.Emplacements.Barre;
import fr.reborn.hud.technique.Emplacements.Case;
import fr.reborn.hud.technique.Emplacements.Etat;
import fr.reborn.hud.technique.Emplacements.Tech;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

import java.util.List;
import java.util.function.Consumer;

/**
 * Les huit techniques du personnage, telles que le serveur les donne ({@link TechniquesCanal}). Tout se lit et s'écrit sur
 * le fil client. Tant que le serveur n'a pas dit « actif » (système éteint, ancien serveur, solo), {@link #actif()} est
 * faux et rien ne change : la barre libre du combat, son écran F8, l'onglet Techniques d'avant.
 */
public final class TechniquesClient {

    /** Deux clics rapprochés ne font qu'une demande ; un refus muet du serveur ne bloque pas l'écran. */
    private static final long ATTENTE_MS = 1200L, DEMANDE_MS = 1000L, AVIS_MS = 4000L;

    private static boolean actif;
    /** Une case prend n'importe quel rang ; faux = répartition par rang. */
    private static boolean sansRang;
    private static List<Case> cases = List.of();
    private static Etat etat;
    /** Reçue après l'écran, une barre (technique apprise, oubliée, changée) ou un refus dit qu'il n'est plus à jour. */
    private static boolean perime;
    /** Époque locale où un changement redevient permis (0 = tout de suite). */
    private static long libreA;
    private static Avis avis;
    private static long avisA, demandeA, envoiA;
    private static int version;

    private TechniquesClient() {}

    public static void init() {
        TechniquesCanal.init();
        // Au départ, le jeu peut vider sa file avant cet oubli ; à l'arrivée, il passe toujours avant le premier message du serveur.
        ClientPlayConnectionEvents.JOIN.register((h, s, c) -> oublier());
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> c.execute(TechniquesClient::oublier));
    }

    static void oublier() {
        actif = sansRang = false;
        cases = List.of();
        etat = null;
        avis = null;
        perime = false;
        libreA = avisA = demandeA = envoiA = 0L;
        TechniqueIcone.oublier();
        version++;
    }

    /** Un message du serveur (ou du banc). */
    static void recevoir(String brut) {
        JsonObject o = Emplacements.lire(brut);
        if (o == null || !o.has("t") || !o.get("t").isJsonPrimitive()) return;
        switch (o.get("t").getAsString()) {
            case "barre" -> {
                Barre b = Emplacements.barre(o);
                if (b == null) return;
                actif = b.actif();
                sansRang = b.libre();
                cases = b.cases();
                if (!actif) etat = null;
                perime = true;
            }
            case "etat" -> {
                Etat e = Emplacements.etat(o);
                if (e == null) return;
                etat = e;
                sansRang = e.libre();
                cases = e.cases();
                perime = false;
                libreA = e.prochain() > 0 ? System.currentTimeMillis() + e.prochain() : 0L;
            }
            case "avis" -> {
                Avis a = Emplacements.avis(o);
                if (a == null) return;
                avis = a;
                if (!a.ok() && envoiA > 0L) perime = true;
                avisA = System.currentTimeMillis();
            }
            default -> { return; }
        }
        envoiA = 0L;
        version++;
    }

    /* ================================================================ lecture */

    /** Le serveur impose les emplacements de ce personnage. */
    public static boolean actif() { return actif; }

    /** N'importe quel rang va dans n'importe quelle case ; faux = chaque case attend le sien. */
    public static boolean sansRang() { return sansRang; }

    public static List<Case> cases() { return cases; }

    /** L'écran complet ; null tant que le serveur n'a pas répondu à {@link #demander()}. */
    public static Etat etat() { return etat; }

    /** Change à chaque message : ce qui est mis en page se refait. */
    public static int version() { return version; }

    /** Ms avant le prochain changement permis, décomptées ici. */
    public static long prochain() { return libreA == 0L ? 0L : Math.max(0L, libreA - System.currentTimeMillis()); }

    /** La technique telle que l'écran la décrit, ou null si le personnage ne la connaît pas (ou plus). */
    public static Tech connue(String id) {
        if (etat != null && id != null) for (Tech t : etat.techniques()) if (t.id().equals(id)) return t;
        return null;
    }

    /** Le message {@code barre} peut taire les noms : celui de l'écran d'abord. */
    public static String nom(Case c) {
        Tech t = connue(c.id());
        return t != null ? t.nom() : c.nom();
    }

    /** La dernière réponse du serveur, quelques secondes. */
    public static Avis avis() {
        return avis != null && System.currentTimeMillis() - avisA < AVIS_MS ? avis : null;
    }

    /** Une demande est partie, la réponse n'est pas encore là. */
    public static boolean attente() { return System.currentTimeMillis() - envoiA < ATTENTE_MS; }

    /* ================================================================ demandes */

    /** L'écran est-il à redemander ? */
    public static boolean aDemander() { return actif && (etat == null || perime); }

    /** Quelque chose a changé sans que le serveur renvoie l'écran : il sera redemandé. */
    public static void perimer() { perime = true; }

    /** Redemande l'écran, au plus une fois par seconde. */
    public static void demander() {
        long now = System.currentTimeMillis();
        if (now - demandeA < DEMANDE_MS) return;
        demandeA = now;
        TechniquesCanal.ouvrir();
    }

    /** {@code jeton} : le joueur a vu et accepté la dépense. */
    public static void poser(int n, String id, boolean jeton) {
        if (!partir()) return;
        TechniquesCanal.poser(n, id, jeton);
    }

    public static void echanger(int n, int avec) {
        if (!partir()) return;
        TechniquesCanal.echanger(n, avec);
    }

    private static boolean partir() {
        if (attente()) return false;
        envoiA = System.currentTimeMillis();
        avis = null;
        return true;
    }

    /* ================================================================ bancs */

    /** Serveur simulé (null = réseau) et message reçu de lui. */
    public static void debugServeur(Consumer<JsonObject> serveur) { TechniquesCanal.debugServeur = serveur; }

    public static void debugRecevoir(String brut) { recevoir(brut); }

    public static void debugOublier() { oublier(); }
}

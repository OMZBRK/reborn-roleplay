package com.reborn.shinobicore.emplacement;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Les règles des huit emplacements de techniques (docs/gameplay/EMPLACEMENTS_TECHNIQUES.md §2) : rang d'une technique,
 * cases d'un personnage, poser, échanger, délai et jeton. Rien de Bukkit ici ; {@link EmplacementsService} vérifie en plus
 * que le joueur est hors combat.
 *
 * <p>Deux façons d'ouvrir les emplacements, au choix du serveur ({@link Places}) : <b>libres</b>, chacun accepte tous les
 * rangs, ou <b>répartis</b> par rang.
 */
public final class EmplacementsRegles {

    /** Les touches 1 à 8. */
    public static final int MAX = 8;
    public static final int JETONS_MAX = 999;
    public static final double DELAI_MAX_JOURS = 365;
    private static final long MINUTE = 60_000L, HEURE = 60 * MINUTE, JOUR = 24 * HEURE;

    private EmplacementsRegles() { }

    /* ================================================================ rangs */

    public enum Rang {
        D, C, B, A, S;

        /** Lettre seule, casse libre ; null si ce n'est pas un rang. */
        public static Rang lire(String s) {
            if (s == null) return null;
            try { return valueOf(s.trim().toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return null; }
        }
    }

    /**
     * Rang d'une technique que personne n'a réglée : sa ligne pour une nature, ses points d'arbre pour un style. Le combat
     * compte cinq lignes (0 à 4), une par rang, et règle dessus la force de la technique.
     */
    public static Rang rangDeduit(boolean nature, int palier, int points) {
        return Rang.values()[Math.clamp(nature ? palier : points, 0, 4)];
    }

    /* ================================================================ natures */

    /** Les natures qui ont une voie d'apprentissage : parchemins, séances, professeur. */
    private static final Set<String> NATURES = Set.of("katon", "suiton", "futon", "doton", "raiton");
    /** Début du nom d'une technique dont la nature n'existe pas chez nous : le moteur la donne sans nature. */
    private static final String KAMINARI = "kaminari";

    /** La nature d'une technique, celle du moteur ou, pour le Kaminari, celle de son nom ; null pour un style ou un clan. */
    public static String nature(String nature, String id) {
        return nature != null ? nature : id != null && id.startsWith(KAMINARI + "_") ? KAMINARI : null;
    }

    /**
     * Une nature sans voie d'apprentissage reste fermée : aucun parchemin, et seul le staff peut l'apprendre à quelqu'un,
     * technique par technique ({@code /emplacements apprendre}).
     */
    public static boolean fermee(String nature) { return nature != null && !NATURES.contains(nature); }

    /* ================================================================ description */

    /** « Trois signes (Tigre, Coq, Rat), puis » : le morceau de phrase du moteur, et ce qui l'entoure. */
    private static final Pattern SIGNES = Pattern.compile("(^|[.,;:!?]\\s+)[^.,;:!?()]*(?<!\\p{L})signes?(?!\\p{L})[^.,;:!?()]*"
            + "(?:\\([^)]*\\)[^.,;:!?()]*)?([.,;:!?]|$)\\s*(?:puis\\s+)?(\\p{L}?)", Pattern.CASE_INSENSITIVE);

    /**
     * La description du moteur sans les signes qu'elle annonce : ce sont ceux de son animation, pas ceux du parchemin et de la
     * séance ({@code Mudra.suiteStable}). Un joueur qui les suivrait raterait sa séance.
     */
    public static String sansSignes(String description) {
        if (description == null) return "";
        return SIGNES.matcher(description.strip()).replaceAll(m -> {
            String avant = m.group(1), suite = m.group(3);
            boolean debut = avant.isEmpty() || ".!?".indexOf(avant.charAt(0)) >= 0;
            return Matcher.quoteReplacement(debut ? avant + suite.toUpperCase(Locale.ROOT) : m.group(2) + " " + suite);
        }).strip();
    }

    /**
     * Une description trop longue s'arrête à la fin d'une phrase ; si cela en coûte plus de la moitié, au dernier mot, avec
     * « … ».
     */
    static String courte(String d, int max) {
        if (d.length() <= max) return d;
        for (int i = max - 1; i >= max / 2; i--) if (".!?".indexOf(d.charAt(i)) >= 0 && d.charAt(i + 1) == ' ') return d.substring(0, i + 1);
        int mot = d.lastIndexOf(' ', max - 1);
        return d.substring(0, mot > 0 ? mot : max - 1) + "…";
    }

    /* ================================================================ réglages */

    /**
     * Les emplacements d'un personnage, {@value #MAX} au plus.
     *
     * @param libres  emplacements sans rang ; 0 = répartis par rang
     * @param nombre  emplacements par rang ; vide s'ils sont libres
     */
    public record Places(int libres, Map<Rang, Integer> nombre) {
        public boolean libre() { return libres > 0; }

        public List<Case> cases(List<String> lignes) {
            return libre() ? casesLibres(lignes, libres) : EmplacementsRegles.cases(lignes, nombre);
        }
    }

    /**
     * @param delaiJours  jours entre deux changements payés (décimales permises, 0 = aucun délai)
     * @param rangs       techniques dont le rang est réglé ; les autres : {@link #rangDeduit}
     */
    public record Reglages(boolean actif, Places places, double delaiJours, int jetonsDepart, Map<String, Rang> rangs) {
        public long delaiMs() { return Math.round(delaiJours * JOUR); }
    }

    public static boolean nombreValide(Map<Rang, Integer> nombre) {
        int total = 0;
        for (Rang r : Rang.values()) {
            int n = nombre.getOrDefault(r, 0);
            if (n < 0 || n > MAX) return false;
            total += n;
        }
        return total >= 1 && total <= MAX;
    }

    public static boolean delaiValide(double jours) { return jours >= 0 && jours <= DELAI_MAX_JOURS; }   // NaN : faux

    public static boolean jetonsValides(int n) { return n >= 0 && n <= JETONS_MAX; }

    /* ================================================================ cases d'un personnage */

    /**
     * Marque d'un emplacement libre et vide dans le personnage. Ce n'est pas un rang : une version d'avant les emplacements
     * libres la lit comme une case vide, et garde les autres.
     */
    static final String VIDE = "VIDE";

    /**
     * Un emplacement ; {@code id} null = vide. {@code rang} : celui de l'emplacement s'ils sont répartis ; s'ils sont libres,
     * celui de la technique quand elle a été posée, null si la case est vide. Le garder permet de revenir un jour à une
     * répartition.
     */
    public record Case(Rang rang, String id) {

        private static final Case LIBRE = new Case(null, null);

        public boolean vide() { return id == null; }

        /** Telle qu'elle est rangée dans le personnage : {@code RANG:identifiant}, {@code RANG} ou {@value #VIDE}. */
        public String ligne() { return !vide() ? rang + ":" + id : rang == null ? VIDE : rang.name(); }

        /**
         * Null si la ligne n'a pas de rang lisible, donc aussi pour {@value #VIDE}. L'identifiant n'est jamais jugé : une
         * technique retirée peut revenir.
         */
        public static Case lire(String ligne) {
            if (ligne == null) return null;
            int i = ligne.indexOf(':');
            Rang r = Rang.lire(i < 0 ? ligne : ligne.substring(0, i));
            String id = i < 0 ? "" : ligne.substring(i + 1).trim();
            return r == null ? null : new Case(r, id.isEmpty() ? null : id);
        }
    }

    public static List<String> lignes(List<Case> cases) { return cases.stream().map(Case::ligne).toList(); }

    /**
     * Les cases d'un personnage pour les réglages du moment. Quand {@code emplacements} a changé, une technique posée garde
     * sa touche si son rang a encore une place ; sinon elle quitte les emplacements, sans jeton pour la reposer plus tard.
     * Rien n'est écrit ici : tant que le joueur ne change rien, revenir aux anciens réglages lui rend tout.
     */
    public static List<Case> cases(List<String> lignes, Map<Rang, Integer> nombre) {
        Map<Rang, Integer> reste = new EnumMap<>(Rang.class);
        int total = 0;
        for (Rang r : Rang.values()) {
            int n = nombre.getOrDefault(r, 0);
            reste.put(r, n);
            total += n;
        }
        Case[] out = new Case[total];
        List<Case> aCaser = new ArrayList<>();
        Set<String> vues = new HashSet<>();   // une technique ne prend qu'un emplacement, même dans un fichier retouché
        List<Case> lues = lignes.stream().map(Case::lire).toList();
        for (int i = 0; i < lues.size(); i++) {
            Case c = lues.get(i);
            if (c == null || c.vide() || reste.get(c.rang()) == 0 || !vues.add(c.id())) continue;
            reste.merge(c.rang(), -1, Integer::sum);
            if (i < total) out[i] = c;
            else aCaser.add(c);
        }
        for (int i = 0; i < Math.min(total, lues.size()); i++) {
            Case c = lues.get(i);
            if (out[i] != null || c == null || reste.get(c.rang()) == 0) continue;
            reste.merge(c.rang(), -1, Integer::sum);
            out[i] = new Case(c.rang(), null);
        }
        for (Rang r : Rang.values()) for (int k = reste.get(r); k > 0; k--) aCaser.add(new Case(r, null));
        int suivante = 0;
        for (int i = 0; i < total; i++) if (out[i] == null) out[i] = aCaser.get(suivante++);
        return List.of(out);
    }

    /**
     * {@code n} emplacements qui acceptent tous les rangs : chaque technique garde sa touche, qu'elle ait été posée libre ou du
     * temps d'une répartition. Au-delà de {@code n}, elle prend une touche vide s'il en reste. Rien n'est écrit ici non plus.
     */
    static List<Case> casesLibres(List<String> lignes, int n) {
        Case[] out = new Case[n];
        List<Case> aCaser = new ArrayList<>();
        Set<String> vues = new HashSet<>();
        for (int i = 0; i < lignes.size(); i++) {
            Case c = Case.lire(lignes.get(i));
            if (c == null || c.vide() || !vues.add(c.id())) continue;
            if (i < n) out[i] = c;
            else aCaser.add(c);
        }
        int suivante = 0;
        for (int i = 0; i < n; i++) if (out[i] == null) out[i] = suivante < aCaser.size() ? aCaser.get(suivante++) : Case.LIBRE;
        return List.of(out);
    }

    /**
     * Technique oubliée ou retirée du jeu : affichée éteinte, remplacée sans jeton ni délai. Passée à un autre rang aussi,
     * mais seulement si les emplacements sont répartis : libres, ils acceptent tous les rangs. Une technique payée dans
     * l'arbre n'est jamais « oubliée » : le joueur peut le remettre à zéro puis la débloquer de nouveau, et changerait ainsi
     * de technique sans jeton.
     *
     * @param libre     les emplacements n'ont pas de rang
     * @param rang      son rang d'aujourd'hui, null si le combat ne la connaît plus
     * @param horsArbre l'arbre n'y peut rien : une nature s'apprend, une technique à 0 point ou réservée tient au clan ou au
     *                  serveur. Le joueur ne peut pas la perdre exprès
     */
    public static boolean perdue(boolean libre, Case c, Rang rang, boolean horsArbre, boolean connue) {
        return !c.vide() && (rang == null || !libre && rang != c.rang() || horsArbre && !connue);
    }

    /**
     * Retirées pour de bon : par le combat 1.74 (son {@code Techniques.RETIREES}, et les deux qui étaient gratuites), puis par
     * le 1.209, qui refait tout le Suiton.
     */
    static final Set<String> RETIREES = Set.of("poing_crit", "poing_xy", "poing_crit_dash", "poing_crit_air", "poing_xxy",
            "poing_phenix", "poing_rafale", "poing_xxxy", "poing_tornade", "div_flux", "div_poing", "div_rafale", "div_ultime",
            "suiton_aiguilles", "suiton_balles", "suiton_cloche", "suiton_muraille", "suiton_maelstrom");

    /**
     * Les lignes d'un personnage, cases des {@link #RETIREES} vidées ; la touche garde son rang. Une technique que le combat
     * donne encore ({@code duCombat}) reste : le serveur tourne avec l'ancienne version.
     */
    static List<String> sansRetirees(List<String> lignes, Set<String> duCombat) {
        return lignes.stream().map(l -> {
            Case c = Case.lire(l);
            return c == null || c.vide() || !RETIREES.contains(c.id()) || duCombat.contains(c.id()) ? l : c.rang().name();
        }).toList();
    }

    /**
     * Pourquoi cette technique ne part pas, ou null.
     *
     * @param rang son rang d'aujourd'hui, null si le combat ne la connaît pas
     */
    public static String refusLancer(Etat e, String id, Rang rang, boolean connue) {
        if (rang == null) return "Cette technique n'est pas disponible.";
        if (!connue) return "Tu ne connais pas cette technique.";
        int n = place(e.cases(), id);
        if (n < 0) return "Cette technique n'est pas dans tes emplacements.";
        return e.libre() || e.cases().get(n).rang() == rang ? null : "Cette technique a changé de rang : remplace-la dans ta fiche.";
    }

    /* ================================================================ poser, échanger */

    /**
     * Ce que le personnage garde : ses cases, ses jetons, la date (ms) de son dernier changement payé (0 = jamais).
     *
     * @param libre les emplacements du serveur n'ont pas de rang ({@link Places#libre})
     */
    public record Etat(boolean libre, List<Case> cases, int jetons, long changeeLe) {
        private Etat avec(List<Case> cases) { return new Etat(libre, cases, jetons, changeeLe); }
    }

    /** Réponse à une demande : {@code etat} null = refusée. {@code texte} est prêt à afficher. */
    public record Resultat(Etat etat, boolean paye, String texte) {
        public boolean ok() { return etat != null; }

        public static Resultat refus(String texte) { return new Resultat(null, false, texte); }
    }

    /**
     * Le joueur pose une technique. Gratuit dans une case vide ou perdue ; sinon un jeton, confirmé ({@code jeton}), et le
     * délai écoulé.
     *
     * @param n      case, de 0 à 7
     * @param rang   rang d'aujourd'hui de la technique
     * @param perdue dit si la technique d'une case est perdue ({@link #perdue(boolean, Case, Rang, boolean, boolean)})
     */
    public static Resultat poser(Etat e, int n, String id, Rang rang, boolean connue, Predicate<Case> perdue,
                                 boolean jeton, long maintenant, long delaiMs) {
        if (n < 0 || n >= e.cases().size()) return Resultat.refus("Cet emplacement n'existe pas.");
        if (!connue) return Resultat.refus("Tu ne connais pas cette technique.");
        Case voulue = e.cases().get(n);
        if (!e.libre() && voulue.rang() != rang) return Resultat.refus("Emplacement de rang " + voulue.rang() + ", technique de rang " + rang + ".");
        int deja = place(e.cases(), id);
        if (deja >= 0 && !perdue.test(e.cases().get(deja))) return Resultat.refus("Déjà posée, touche " + (deja + 1) + ".");
        Etat posee = placer(e, n, id, rang);
        if (voulue.vide() || perdue.test(voulue)) return new Resultat(posee, false, "Technique posée.");
        long attente = attente(e.changeeLe(), maintenant, delaiMs);
        if (attente > 0) return Resultat.refus("Prochain changement dans " + duree(attente) + ".");
        if (e.jetons() <= 0) return Resultat.refus("Il te faut un jeton pour changer cette technique.");
        if (!jeton) return Resultat.refus("Ce changement coûte un jeton.");
        return new Resultat(new Etat(e.libre(), posee.cases(), e.jetons() - 1, maintenant), true,
                delaiMs > 0 ? "Technique changée. Prochain changement dans " + duree(delaiMs) + "." : "Technique changée.");
    }

    /** Le staff pose ({@code id}) ou vide ({@code id} null) : ni jeton, ni délai ; le rang d'un emplacement compte toujours. */
    public static Resultat poserStaff(Etat e, int n, String id, Rang rang) {
        if (n < 0 || n >= e.cases().size()) return Resultat.refus("Cet emplacement n'existe pas.");
        Case voulue = e.cases().get(n);
        if (id != null && !e.libre() && voulue.rang() != rang) {
            return Resultat.refus("Emplacement " + (n + 1) + " de rang " + voulue.rang() + ", technique de rang " + rang + ".");
        }
        return new Resultat(placer(e, n, id, rang), false,
                id == null ? "Emplacement " + (n + 1) + " vidé." : "Technique posée, touche " + (n + 1) + ".");
    }

    /** Échange deux touches, rang compris : toujours gratuit. */
    public static Resultat echanger(Etat e, int a, int b) {
        int n = e.cases().size();
        if (a < 0 || b < 0 || a >= n || b >= n) return Resultat.refus("Cet emplacement n'existe pas.");
        if (a == b || e.libre() && e.cases().get(a).vide() && e.cases().get(b).vide()) return Resultat.refus("Rien à échanger.");
        List<Case> cases = new ArrayList<>(e.cases());
        cases.set(a, e.cases().get(b));
        cases.set(b, e.cases().get(a));
        return new Resultat(e.avec(List.copyOf(cases)), false, "Touches échangées.");
    }

    /** La case de cette technique, ou -1. */
    public static int place(List<Case> cases, String id) {
        for (int i = 0; i < cases.size(); i++) if (id != null && id.equals(cases.get(i).id())) return i;
        return -1;
    }

    /** {@code id} (null = rien) dans la case {@code n}, et nulle part ailleurs. */
    private static Etat placer(Etat e, int n, String id, Rang rang) {
        List<Case> l = new ArrayList<>(e.cases());
        int avant = place(l, id);
        if (avant >= 0) l.set(avant, videe(e, avant));
        l.set(n, id == null ? videe(e, n) : new Case(rang, id));
        return e.avec(List.copyOf(l));
    }

    /** Un emplacement réparti garde son rang quand on le vide ; un emplacement libre n'en a pas. */
    private static Case videe(Etat e, int n) { return e.libre() ? Case.LIBRE : new Case(e.cases().get(n).rang(), null); }

    /* ================================================================ délai et jetons */

    /** Ms avant le prochain changement permis. Jamais plus que le délai : une horloge reculée ne bloque personne. */
    public static long attente(long changeeLe, long maintenant, long delaiMs) {
        if (changeeLe <= 0 || delaiMs <= 0) return 0;
        return Math.clamp(changeeLe + delaiMs - maintenant, 0, delaiMs);
    }

    /** Solde après un don (ou une reprise, négative) du staff. */
    public static int jetons(int solde, int plus) { return Math.clamp((long) solde + plus, 0, JETONS_MAX); }

    /** « 7 jours », « 3 j 4 h », « 5 h 12 min », « 12 min » ; arrondi à la minute au-dessus. */
    public static String duree(long ms) {
        long min = Math.max(1, (ms + MINUTE - 1) / MINUTE);
        long j = min / 1440, h = min / 60 % 24, m = min % 60;
        if (j > 0) return h > 0 ? j + " j " + h + " h" : j == 1 ? "1 jour" : j + " jours";
        if (h > 0) return m > 0 ? h + " h " + m + " min" : h + " h";
        return m + " min";
    }
}

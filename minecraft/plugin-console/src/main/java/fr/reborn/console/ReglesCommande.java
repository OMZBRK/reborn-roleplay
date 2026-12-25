package fr.reborn.console;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ce que le serveur refuse de lancer, quoi que dise l'API. Les droits de chaque grade sont décidés par l'API ; ici, il
 * ne reste que les garde-fous du serveur lui-même.
 *
 * <p>{@code vraiNom} rend le nom de la commande qui répond à un nom écrit ({@code essentials:esudo} → {@code sudo}), ou
 * null si aucune n'y répond : un autre nom d'une commande de la liste est refusé comme elle.
 */
final class ReglesCommande {

    static final int LONGUEUR_MAX = 256;

    /** Commandes qui en font exécuter une autre, écrite après « run ». */
    private static final Set<String> AVEC_RUN = Set.of("execute", "return");
    /** Commandes qui en font exécuter une autre à un joueur : « sudo Toto op Toto ». */
    private static final Set<String> AVEC_JOUEUR = Set.of("sudo", "esudo");
    private static final Pattern RUN = Pattern.compile("(?<= )run (?=.)");
    private static final Pattern APRES_JOUEUR = Pattern.compile("\\S+ \\S+ (?=.)");

    // Réservé au propriétaire : ce qui cache une autre commande. Mêmes motifs et mêmes essais que console.regles.ts.
    /** Lancer un sort ou une compétence, qui peut porter une commande de console ; jouer une fonction du jeu. */
    private static final List<String> LANCENT_AUTRE_CHOSE = List.of("c", "cast", "ms cast", "magicspells cast", "mm cast",
            "mm test", "mythicmobs cast", "mythicmobs test", "debug function");
    /** Bloc ou wagonnet de commande, sa clé {@code Command}, texte cliquable ou boîte de dialogue. */
    private static final Pattern CACHEE = Pattern.compile(
            "command_?block|run_?command|click_?event|[\\s{,\"'.]command[\"']?\\s*[:=]", Pattern.CASE_INSENSITIVE);
    /** Un caractère écrit par son code, qui cacherait ces mots. */
    private static final Pattern ECHAPPEMENT = Pattern.compile("\\\\[xuUN]");
    /** Un bloc de commande déjà posé se réécrit par {@code data}. */
    private static final Pattern DATA_COMMANDE = Pattern.compile("[\\s.{,\"']command(?:[\"'\\s]|$)",
            Pattern.CASE_INSENSITIVE);
    /** Du texte montré tel quel : rien n'y est lancé. */
    private static final Set<String> TEXTE_SEUL = Set.of("say", "tell", "msg", "w", "me");

    private final boolean actives;
    private final List<String> toujoursRefusees;

    ReglesCommande(boolean actives, List<String> toujoursRefusees) {
        this.actives = actives;
        this.toujoursRefusees = toujoursRefusees.stream()
                .map(ReglesCommande::nettoyer).filter(c -> !c.isEmpty()).toList();
    }

    /** Raison du refus, ou null si la commande peut partir. */
    String refus(Commande c, long maintenantNs, UnaryOperator<String> vraiNom) {
        if (!actives) return "commandes coupées sur ce serveur";
        String texte = c.commande();
        if (texte == null || nettoyer(texte).isEmpty() || texte.length() > LONGUEUR_MAX
                || texte.chars().anyMatch(Character::isISOControl)) {
            return "commande mal formée";
        }
        if (c.expiree(maintenantNs)) return "expirée avant d'être lancée";
        if (interdite(texte, toujoursRefusees, vraiNom)) return "toujours refusée sur ce serveur";
        if (!c.proprietaire() && (cacheUneCommande(texte) || interdite(texte, LANCENT_AUTRE_CHOSE, vraiNom))) {
            return "réservée au propriétaire";
        }
        return null;
    }

    private static boolean cacheUneCommande(String texte) {
        String nom = sansPrefixe(nettoyer(texte).split(" ", 2)[0]);
        if (TEXTE_SEUL.contains(nom)) return false;
        return CACHEE.matcher(texte).find() || ECHAPPEMENT.matcher(texte).find()
                || nom.equals("data") && DATA_COMMANDE.matcher(texte).find();
    }

    /** Vrai si la commande, ou une commande qu'elle fait exécuter, est dans la liste sous un nom ou un autre. */
    private static boolean interdite(String commande, List<String> refusees, UnaryOperator<String> vraiNom) {
        List<String> liste = refusees.stream().flatMap(r -> formes(r, vraiNom).stream()).toList();
        Deque<String> aVoir = new ArrayDeque<>(List.of(nettoyer(commande)));
        // Chaque commande imbriquée est une fin de la première : la file se vide vite, même devant « run run run ».
        Set<String> vues = new HashSet<>(aVoir);
        while (!aVoir.isEmpty()) {
            for (String forme : formes(aVoir.pop(), vraiNom)) {
                if (liste.stream().anyMatch(r -> forme.equals(r) || forme.startsWith(r + " "))) return true;
                for (String suite : lancees(forme)) {
                    if (vues.add(suite)) aVoir.add(suite);
                }
            }
        }
        return false;
    }

    /** Les commandes que celle-ci fait exécuter : {@code execute … run op Toto}, {@code sudo Toto op Toto}. */
    private static List<String> lancees(String commande) {
        String nom = commande.split(" ", 2)[0];
        if (AVEC_RUN.contains(nom)) {
            return RUN.matcher(commande).results().map(m -> nettoyer(commande.substring(m.end()))).toList();
        }
        Matcher joueur = APRES_JOUEUR.matcher(commande);
        return AVEC_JOUEUR.contains(nom) && joueur.lookingAt()
                ? List.of(nettoyer(commande.substring(joueur.end()))) : List.of();
    }

    /** La commande nettoyée sous chacun de ses noms : sans préfixe de plugin, et sous son vrai nom. */
    private static Collection<String> formes(String commande, UnaryOperator<String> vraiNom) {
        int espace = commande.indexOf(' ');
        String ecrit = espace < 0 ? commande : commande.substring(0, espace);
        String suite = espace < 0 ? "" : commande.substring(espace);
        String nom = sansPrefixe(ecrit);
        Set<String> formes = new LinkedHashSet<>(List.of(nom + suite));
        for (String essai : List.of(ecrit, nom)) {
            String vrai = vraiNom.apply(essai);
            if (vrai != null) formes.add(sansPrefixe(vrai.toLowerCase(Locale.ROOT)) + suite);
        }
        return formes;
    }

    /** « /Minecraft:OP  Toto » → « minecraft:op toto » : barres, casse et espaces en trop retirés. */
    private static String nettoyer(String commande) {
        return commande.replaceAll("[\\s\\h]+", " ").replaceAll("^[/ ]+| $", "").toLowerCase(Locale.ROOT);
    }

    /** « minecraft:op » → « op » ; « c:/op », qui fait dire « /op » à un joueur, aussi. */
    private static String sansPrefixe(String mot) {
        return mot.substring(mot.lastIndexOf(':') + 1).replaceAll("^/+", "");
    }
}

package fr.reborn.console;

import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Retire d'une ligne ce qui ne doit pas quitter le serveur : adresses IP, jetons, mots de passe. */
final class Masquage {

    static final String IP = "[ip masquée]";
    static final String SECRET = "[masqué]";

    private static final String OCTET = "(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)";
    private static final String ADRESSE_V4 = "(?:" + OCTET + "\\.){3}" + OCTET;
    private static final Pattern V4 = Pattern.compile(
            "(?<![\\d.])" + ADRESSE_V4 + "(?::\\d{1,5})?(?!\\d|\\.\\d)");
    /** Candidat IPv6, avec ou sans crochets, zone et port ; {@link #estV6} écarte les heures et « a::b ». */
    private static final Pattern V6 = Pattern.compile(
            "(?<![\\w.])\\[?((?:[0-9a-f]{0,4}:){2,7}(?:" + ADRESSE_V4 + "|[0-9a-f]{0,4}))(?:%[\\w.-]+)?\\]?"
                    + "(?::\\d{1,5})?(?!\\w|:[\\w:])", Pattern.CASE_INSENSITIVE);

    /**
     * « /login xxx », « /authme:register xxx xxx » : toute la fin de la ligne part. Derrière une autre commande aussi,
     * dans « CONSOLE issued server command: /sudo Toto login xxx ».
     */
    private static final Pattern COMMANDE = Pattern.compile(
            "((?:/|issued server command: .{0,300}?\\s)(?:[\\w-]+:)?(?:login|register|unregister|changepassword)\\s+).+",
            Pattern.CASE_INSENSITIVE);
    /** « password=xxx », « game-secret: 'xxx' », « "token":"xxx" ». */
    private static final Pattern CHAMP = Pattern.compile(
            "((?:password|passwd|pwd|mot[ _-]?de[ _-]?passe|token|jeton|secret|api[_-]?key)[\\w-]{0,16}[\"']?\\s*[=:]\\s*)"
                    + "(?:\"[^\"]*\"|'[^']*'|[^\\s,;&}]+)", Pattern.CASE_INSENSITIVE);
    /** La même, dans une commande sans barre ou derrière une autre : « sudo Toto login xxx ». */
    private static final Pattern IMBRIQUEE = Pattern.compile(
            "((?:^|\\s)(?:[\\w-]+:)?(?:login|register|unregister|changepassword)\\s+).+", Pattern.CASE_INSENSITIVE);
    /**
     * Jetons reconnaissables à leur forme : en-têtes Bearer et Basic (« basic settings » n'en est pas un), JWT et jeton
     * de jeu, jeton de bot et webhook Discord. Le JWT se cherche au début d'un mot, tiret compris : « -eyJ-eyJ… »
     * reste rapide.
     */
    private static final Pattern JETON = Pattern.compile(
            "((?i:bearer)\\s+)[\\w.~+/=-]{8,}"
                    + "|(\\b(?:[Bb]asic|BASIC)\\s+)(?=[\\w+/]{0,200}[A-Z0-9=])[\\w+/]{8,}=*"
                    + "|(?<![\\w-])eyJ[\\w-]{10,}+(?:\\.[\\w-]{10,}+)+"
                    + "|\\b[\\w-]{24,28}\\.[\\w-]{6}\\.[\\w-]{27,}"
                    + "|(?i:(/api/webhooks/\\d+/))[\\w-]+");

    /** « mysql://compte:mdp@hôte ». */
    private static final Pattern ADRESSE = Pattern.compile("(://[^\\s:/@]{1,64}:)[^\\s@/]{1,200}(?=@)");

    private final List<String> valeurs;

    /** @param valeurs secrets connus du plugin, à retirer où qu'ils apparaissent. */
    Masquage(List<String> valeurs) {
        this.valeurs = valeurs;
    }

    String appliquer(String texte) {
        String t = texte;
        for (String valeur : valeurs) t = t.replace(valeur, SECRET);
        t = COMMANDE.matcher(t).replaceAll("$1" + SECRET);
        t = JETON.matcher(t).replaceAll(m -> Matcher.quoteReplacement(garde(m) + SECRET));
        t = CHAMP.matcher(t).replaceAll("$1" + SECRET);
        t = ADRESSE.matcher(t).replaceAll("$1" + SECRET);
        // IPv6 d'abord : « ::ffff:1.2.3.4 » contient une IPv4.
        t = V6.matcher(t).replaceAll(m -> Matcher.quoteReplacement(estV6(m.group(1)) ? IP : m.group()));
        return V4.matcher(t).replaceAll(Matcher.quoteReplacement(IP));
    }

    /** Une commande reçue du panel, avec ou sans sa barre. */
    String commande(String texte) {
        return appliquer(IMBRIQUEE.matcher(texte).replaceAll("$1" + SECRET));
    }

    /** Ce qui précède le jeton et reste lisible (« Bearer », début de l'adresse). */
    private static String garde(MatchResult m) {
        for (int i = 1; i <= m.groupCount(); i++) {
            if (m.group(i) != null) return m.group(i);
        }
        return "";
    }

    /** Huit groupes pleins, ou un seul « :: » avec au moins un chiffre. */
    private static boolean estV6(String adresse) {
        int groupes = 0;
        for (String groupe : adresse.split(":")) {
            if (!groupe.isEmpty()) groupes += groupe.indexOf('.') < 0 ? 1 : 2;
        }
        int abrege = adresse.indexOf("::");
        if (abrege < 0) return groupes == 8 && !adresse.startsWith(":") && !adresse.endsWith(":");
        return groupes >= 1 && groupes <= 7 && adresse.indexOf("::", abrege + 1) < 0;
    }
}

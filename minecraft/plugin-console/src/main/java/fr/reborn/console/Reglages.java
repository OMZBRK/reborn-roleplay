package fr.reborn.console;

import org.bukkit.configuration.ConfigurationSection;

import java.net.URI;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * Réglages du plugin. Un réglage vide est repris du {@code config.yml} de ShinobiCore (section {@code reborn}).
 *
 * @param probleme ce qui empêche de se relier à l'API, sans jamais la valeur du secret ; null si tout est prêt
 */
record Reglages(URI adresse, String serveur, String secret, boolean commandes, List<String> toujoursRefusees,
                boolean carte, String probleme) {

    private static final String ROUTE = "/game/console/echange";
    private static final List<String> REFUSEES_PAR_DEFAUT = List.of("op", "deop");
    /** Même forme que {@code SERVER_ID_PATTERN} de l'API. */
    private static final Pattern SERVEUR = Pattern.compile("[a-z0-9][a-z0-9-]{0,31}");

    /** @param env lecture d'une variable d'environnement, null si elle n'est pas posée. */
    static Reglages lire(ConfigurationSection siens, ConfigurationSection shinobi, UnaryOperator<String> env) {
        String adresse = premier(siens.getString("api-url"), shinobi.getString("reborn.api-url"));
        String serveur = premier(siens.getString("server-id"), shinobi.getString("reborn.server-id"),
                env.apply("REBORN_SERVER_ID"));
        String secret = premier(env.apply("REBORN_GAME_SECRET"), siens.getString("game-secret"),
                shinobi.getString("reborn.game-secret"));
        URI route = route(adresse);
        return new Reglages(route, serveur, secret,
                // Un « true » entre guillemets ou mal écrit coupe les commandes : le doute ferme, il n'ouvre pas.
                Boolean.TRUE.equals(siens.get("commandes")),
                refusees(siens.get("toujours-refusees")),
                // Absent d'un fichier écrit par la 1.1.0 : la carte marche sans y toucher.
                Boolean.TRUE.equals(siens.get("carte.actif", true)),
                probleme(route, serveur, secret));
    }

    private static String probleme(URI route, String serveur, String secret) {
        if (route == null) return "api-url absente ou invalide";
        if (!SERVEUR.matcher(serveur).matches()) {
            return "server-id absent ou invalide (minuscules, chiffres, tirets ; 32 au plus)";
        }
        if (secret.isEmpty()) return "aucun secret du jeu (variable REBORN_GAME_SECRET ou game-secret)";
        if (secret.length() < Signature.SECRET_MIN) {
            return "secret du jeu trop court (" + Signature.SECRET_MIN + " caractères au moins)";
        }
        return null;
    }

    private static URI route(String adresse) {
        try {
            URI uri = URI.create(adresse.replaceAll("/+$", "") + ROUTE);
            boolean web = "http".equals(uri.getScheme()) || "https".equals(uri.getScheme());
            return web && uri.getHost() != null ? uri : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Où partent les tuiles de la carte, à côté de l'échange. */
    URI adresseTuiles() {
        return adresse.resolve("../carte/tuiles");
    }

    /** Vrai si les lignes de la console voyageraient en clair hors de cette machine. */
    boolean enClair() {
        String hote = adresse.getHost();
        return "http".equals(adresse.getScheme()) && !hote.equals("localhost") && !hote.startsWith("127.");
    }

    /** Clé absente ou vide : liste par défaut. Un mot seul, sans tiret devant, compte aussi. */
    private static List<String> refusees(Object brut) {
        if (brut == null) return REFUSEES_PAR_DEFAUT;
        return brut instanceof List<?> liste ? liste.stream().map(String::valueOf).toList() : List.of(brut.toString());
    }

    private static String premier(String... valeurs) {
        for (String v : valeurs) {
            if (v != null && !v.isBlank()) return v.strip();
        }
        return "";
    }

    /** Le secret ne doit pas sortir par un message de journal. */
    @Override
    public String toString() {
        return "Reglages[serveur=" + serveur + ", probleme=" + probleme + "]";
    }
}

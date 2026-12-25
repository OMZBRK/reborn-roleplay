package fr.reborn.console;

/**
 * Une commande demandée depuis le panel. {@code finNs} : valeur de {@link System#nanoTime()} où elle ne part plus.
 * {@code proprietaire} : l'API dit qu'elle vient du propriétaire ; faux si elle ne dit rien.
 */
record Commande(String id, String commande, String acteur, boolean proprietaire, long finNs) {

    boolean expiree(long maintenantNs) {
        return maintenantNs - finNs >= 0;
    }
}

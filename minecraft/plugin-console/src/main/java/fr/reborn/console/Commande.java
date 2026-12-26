package fr.reborn.console;

/**
 * Une commande demandée depuis le panel. {@code finNs} : valeur de {@link System#nanoTime()} où elle ne part plus.
 * {@code proprietaire} : l'API dit qu'elle vient du propriétaire ; faux si elle ne dit rien.
 */
record Commande(String id, String commande, String acteur, boolean proprietaire, long finNs) {

    boolean expiree(long maintenantNs) {
        return maintenantNs - finNs >= 0;
    }

    /** Un nom reçu du panel, tel qu'il s'écrit au journal : sans couleur ni caractère invisible, 40 au plus. */
    static String nomCourt(String texte) {
        return Tampon.couper(texte == null ? "?" : texte.replaceAll("[\\p{Cntrl}§]", ""), 40);
    }
}

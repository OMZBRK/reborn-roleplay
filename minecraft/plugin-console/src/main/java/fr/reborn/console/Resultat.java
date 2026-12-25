package fr.reborn.console;

/** L'issue d'une commande, rendue à l'API. {@code etat} : l'un des cinq mots du contrat. */
record Resultat(String id, String etat, String detail) {

    static Resultat faite(Commande c) {
        return new Resultat(c.id(), "faite", "");
    }

    static Resultat refusee(Commande c, String raison) {
        return new Resultat(c.id(), "refusee", raison);
    }

    static Resultat inconnue(Commande c) {
        return new Resultat(c.id(), "inconnue", "commande inconnue de ce serveur");
    }

    static Resultat malEcrite(Commande c, String detail) {
        return new Resultat(c.id(), "mal_ecrite", Tampon.couper(detail, 200));
    }

    static Resultat erreur(Commande c, String detail) {
        return new Resultat(c.id(), "erreur", Tampon.couper(detail, 200));
    }
}

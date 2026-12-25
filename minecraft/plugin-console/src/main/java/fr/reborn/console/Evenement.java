package fr.reborn.console;

/** Un message du journal, tel que capté : rien n'est encore découpé, nettoyé ni masqué. */
record Evenement(long t, String niveau, String source, String message, Throwable erreur) {}

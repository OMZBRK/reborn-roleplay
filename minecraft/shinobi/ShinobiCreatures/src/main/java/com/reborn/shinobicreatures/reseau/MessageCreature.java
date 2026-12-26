package com.reborn.shinobicreatures.reseau;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/** Le seul message du canal {@code reborn:creatures}, du serveur vers le client : 9 octets, plus l'id de l'espèce. */
public final class MessageCreature {

    public static final String CANAL = "reborn:creatures";
    static final byte VERSION = 1;

    private MessageCreature() {}

    public static byte[] ecrire(int entite, Action action, int age, String espece) {
        byte[] nom = espece.getBytes(StandardCharsets.US_ASCII);
        return ByteBuffer.allocate(9 + nom.length)   // gros-boutiste par défaut
                .put(VERSION)
                .putInt(entite)
                .put((byte) action.ordinal())
                .putShort((short) Math.clamp(age, 0, Short.MAX_VALUE))
                .put((byte) nom.length)
                .put(nom)
                .array();
    }
}

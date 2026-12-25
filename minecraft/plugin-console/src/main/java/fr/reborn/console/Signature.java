package fr.reborn.console;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Signatures échangées avec l'API : la requête suit le contrat {@code REBORN-GAME-V1}
 * ({@code apps/api/src/game/game-signature.ts}), la réponse le contrat {@code REBORN-REPONSE-V1}
 * ({@code docs/design/PANEL_V3.md} §6.1). Hex minuscule de HMAC-SHA256(secret, chaîne UTF-8).
 */
final class Signature {

    /** Longueur minimale d'un secret du jeu : l'API ignore un secret plus court. */
    static final int SECRET_MIN = 32;

    private Signature() {}

    /** Signature d'une requête. {@code chemin} : tel qu'envoyé, préfixe {@code /v1} compris. */
    static String requete(String secret, String methode, String chemin, String serveur, String horodatage,
                          String nonce, byte[] corps) {
        String entete = String.join("\n", "REBORN-GAME-V1", methode, chemin, serveur, horodatage, nonce, "");
        return HexFormat.of().formatHex(hmac(secret, entete, corps));
    }

    /**
     * Vrai si l'API a bien signé cette réponse pour cette requête. Le nonce lie les deux : une ancienne réponse ne
     * peut pas être rejouée. Comparaison en temps constant.
     */
    static boolean reponseValide(String secret, String nonce, byte[] corps, String fournie) {
        byte[] recue;
        try {
            recue = HexFormat.of().parseHex(fournie == null ? "" : fournie.strip());
        } catch (IllegalArgumentException e) {
            return false;
        }
        return MessageDigest.isEqual(hmac(secret, "REBORN-REPONSE-V1\n" + nonce + "\n", corps), recue);
    }

    private static byte[] hmac(String secret, String entete, byte[] corps) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update(entete.getBytes(StandardCharsets.UTF_8));
            return mac.doFinal(corps);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 indisponible", e);
        }
    }
}

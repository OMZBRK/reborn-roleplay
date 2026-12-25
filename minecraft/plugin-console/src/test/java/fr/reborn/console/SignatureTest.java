package fr.reborn.console;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Vecteurs fixes calculés avec {@code node:crypto}, sur la chaîne décrite par game-signature.ts et PANEL_V3 §6.1. */
class SignatureTest {

    private static final String SECRET = "secret-de-test-pour-le-jeu-0123456789";
    private static final String NONCE = "7f1c2b0a-1111-4222-8333-944455556666";
    private static final byte[] REPONSE =
            "{\"commandes\":[],\"ecoute\":true,\"depuis\":0,\"prochainMs\":1000}".getBytes(StandardCharsets.UTF_8);
    private static final String SIGNATURE_REPONSE = "b189c608b5bfe20e5c4872e7f7318f3986e8b7bc9b598722dcdd211b59a4a248";

    @Test
    void requeteIdentiqueACelleDeNode() {
        byte[] corps = "{\"protocole\":1,\"texte\":\"é\"}".getBytes(StandardCharsets.UTF_8);
        assertEquals("bdaa1dc8dfd897808fe9e25000d0e911f3bb1de976e41a1cd5108b0fbd062893",
                Signature.requete(SECRET, "POST", "/v1/game/console/echange", "dev", "1798200294", NONCE, corps));
    }

    @Test
    void reponseSigneeParNodeAcceptee() {
        assertTrue(Signature.reponseValide(SECRET, NONCE, REPONSE, SIGNATURE_REPONSE));
    }

    @Test
    void touteAutreReponseRefusee() {
        assertFalse(Signature.reponseValide(SECRET, NONCE, "{}".getBytes(StandardCharsets.UTF_8), SIGNATURE_REPONSE));
        assertFalse(Signature.reponseValide(SECRET, "un-autre-nonce-000", REPONSE, SIGNATURE_REPONSE));
        assertFalse(Signature.reponseValide("un-autre-secret-de-test-0123456789", NONCE, REPONSE, SIGNATURE_REPONSE));
        assertFalse(Signature.reponseValide(SECRET, NONCE, REPONSE, null));
        assertFalse(Signature.reponseValide(SECRET, NONCE, REPONSE, ""));
        assertFalse(Signature.reponseValide(SECRET, NONCE, REPONSE, "pas de l'hexadécimal"));
        assertFalse(Signature.reponseValide(SECRET, NONCE, REPONSE, SIGNATURE_REPONSE.substring(2)));
    }
}

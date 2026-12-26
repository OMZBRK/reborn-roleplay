package fr.reborn.hud.creature;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/** Canal {@code reborn:creatures} : une exception du décodeur déconnecterait le joueur. */
class CreaturePayloadTest {

    private static byte[] message(int version, int entite, int action, int age, String nom) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeByte(version);
        b.writeInt(entite);
        b.writeByte(action);
        b.writeShort(age);
        b.writeByte(nom.length());
        b.writeBytes(nom.getBytes(StandardCharsets.ISO_8859_1));
        byte[] lu = new byte[b.readableBytes()];
        b.readBytes(lu);
        return lu;
    }

    private static CreaturePayload lire(byte[] message) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.wrappedBuffer(message));
        CreaturePayload p = CreaturePayload.CODEC.decode(b);
        assertEquals(0, b.readableBytes(), "le message doit être lu jusqu'au bout");
        return p;
    }

    @Test
    void messageDuContrat() {
        byte[] m = message(1, 1234, 4, 12, "sanglier");
        assertEquals(17, m.length);
        assertEquals(new CreaturePayload(1234, CreaturePayload.CHARGE, 12, "sanglier"), lire(m));
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        CreaturePayload.CODEC.encode(b, new CreaturePayload(1234, 4, 12, "sanglier"));
        assertEquals(Unpooled.wrappedBuffer(m), b.asByteBuf());
    }

    @Test
    void tronqueNImporteOu() {
        byte[] m = message(1, 1234, 2, 5, "loup_blanc");
        for (int n = 0; n < m.length; n++) assertSame(CreaturePayload.VIDE, lire(Arrays.copyOf(m, n)), n + " octets");
    }

    @Test
    void octetsEnTropIgnores() {
        byte[] m = message(1, 7, 1, 0, "loup");
        assertEquals(new CreaturePayload(7, 1, 0, "loup"), lire(Arrays.copyOf(m, m.length + 5000)));
    }

    @Test
    void autreVersionIgnoree() {
        for (int v : new int[] {0, 2, 127, 255}) assertSame(CreaturePayload.VIDE, lire(message(v, 7, 1, 0, "loup")));
    }

    @Test
    void valeursHorsBornes() {
        for (int a : new int[] {7, 8, 200, 255}) assertEquals(0, lire(message(1, 7, a, 0, "loup")).action());
        assertEquals(0, lire(message(1, 7, 1, -5, "loup")).age());
        assertEquals(32767, lire(message(1, 7, 1, 32767, "loup")).age());
    }

    @Test
    void nomsRefuses() {
        for (String n : new String[] {"", "Loup", "9loup", "_loup", "loup blanc", "loup/..", "\u00e9lan", "a".repeat(33), "a".repeat(200)}) {
            assertSame(CreaturePayload.VIDE, lire(message(1, 7, 1, 0, n)), n);
        }
        assertEquals("a".repeat(32), lire(message(1, 7, 1, 0, "a".repeat(32))).espece());
    }

    @Test
    void nImporteQuoiSansException() {
        Random hasard = new Random(26);
        for (int i = 0; i < 20_000; i++) {
            byte[] m = new byte[hasard.nextInt(60)];
            hasard.nextBytes(m);
            if (m.length > 0 && i % 2 == 0) m[0] = 1;
            lire(m);
        }
    }
}

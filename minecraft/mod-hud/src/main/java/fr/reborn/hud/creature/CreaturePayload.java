package fr.reborn.hud.creature;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Canal {@code reborn:creatures} (S → C, plugin ShinobiCreatures) : « l'entité 1234 est un sanglier, elle charge depuis 12
 * ticks ». Format et sens des actions : {@code docs/technique/CREATURES.md} §1. Chaque message dit tout.
 *
 * <p>Une exception ici déconnecterait le joueur : un message tronqué, trop long, d'une autre version ou mal écrit donne
 * {@link #VIDE}, que {@link CreaturesClient} ignore.
 */
public record CreaturePayload(int entite, int action, int age, String espece) implements CustomPacketPayload {

    static final int VERSION = 1, NOM_MAX = 32;
    static final int RIEN = 0, AVERTIT = 1, ATTAQUE = 2, PREPARE = 3, CHARGE = 4, BONDIT = 5, ETOURDIE = 6;

    public static final CreaturePayload VIDE = new CreaturePayload(0, RIEN, 0, "");
    public static final CustomPacketPayload.Type<CreaturePayload> ID =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("reborn", "creatures"));
    public static final StreamCodec<FriendlyByteBuf, CreaturePayload> CODEC = new StreamCodec<>() {
        @Override
        public CreaturePayload decode(FriendlyByteBuf buf) {
            CreaturePayload p = lire(buf);
            buf.skipBytes(buf.readableBytes());   // champs ajoutés plus tard, ou reste d'un message refusé
            return p;
        }

        @Override
        public void encode(FriendlyByteBuf buf, CreaturePayload p) {
            buf.writeByte(VERSION);
            buf.writeInt(p.entite);
            buf.writeByte(p.action);
            buf.writeShort(p.age);
            buf.writeByte(p.espece.length());
            for (int i = 0; i < p.espece.length(); i++) buf.writeByte(p.espece.charAt(i));
        }
    };

    static CreaturePayload lire(ByteBuf buf) {
        if (buf.readableBytes() < 9 || buf.readByte() != VERSION) return VIDE;
        int entite = buf.readInt();
        int action = buf.readUnsignedByte();
        int age = Math.max(0, buf.readShort());
        int n = buf.readUnsignedByte();
        if (n == 0 || n > NOM_MAX || buf.readableBytes() < n) return VIDE;
        StringBuilder nom = new StringBuilder(n);
        for (int i = 0; i < n; i++) nom.append((char) buf.readUnsignedByte());
        String espece = nom.toString();
        return nomValable(espece) ? new CreaturePayload(entite, action > ETOURDIE ? RIEN : action, age, espece) : VIDE;
    }

    /** {@code [a-z][a-z0-9_]{0,31}} : le même nom partout (JSON, PNG, réglages du serveur, message). */
    static boolean nomValable(String nom) {
        if (nom.isEmpty() || nom.length() > NOM_MAX || nom.charAt(0) < 'a' || nom.charAt(0) > 'z') return false;
        for (int i = 1; i < nom.length(); i++) {
            char c = nom.charAt(i);
            if ((c < 'a' || c > 'z') && (c < '0' || c > '9') && c != '_') return false;
        }
        return true;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}

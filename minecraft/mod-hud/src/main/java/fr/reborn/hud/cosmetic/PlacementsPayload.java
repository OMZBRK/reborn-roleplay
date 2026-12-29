package fr.reborn.hud.cosmetic;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;

/**
 * Canal {@code reborn:placements} (S2C) : la table entière des placements par défaut réglés par le staff, en JSON UTF-8 brut
 * ({@code {"<modèle>":{transform}}}), à la connexion et à chaque changement. Lue par {@link PlacementsServeur}.
 */
public record PlacementsPayload(String json) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PlacementsPayload> ID =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("reborn", "placements"));

    public static final StreamCodec<FriendlyByteBuf, PlacementsPayload> CODEC = new StreamCodec<>() {
        @Override
        public PlacementsPayload decode(FriendlyByteBuf buf) {
            byte[] bytes = new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            return new PlacementsPayload(new String(bytes, StandardCharsets.UTF_8));
        }

        @Override
        public void encode(FriendlyByteBuf buf, PlacementsPayload value) {
            buf.writeBytes(value.json.getBytes(StandardCharsets.UTF_8));
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}

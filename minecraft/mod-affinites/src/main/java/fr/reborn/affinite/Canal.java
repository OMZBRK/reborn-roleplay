package fr.reborn.affinite;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** Canal {@code reborn:affinite}, JSON UTF-8 brut, avec ShinobiAbilities. */
public final class Canal {

    private record Message(String json) implements CustomPacketPayload {
        static final Type<Message> ID = new Type<>(Identifier.fromNamespaceAndPath("reborn", "affinite"));
        static final StreamCodec<FriendlyByteBuf, Message> CODEC = StreamCodec.of(
            (b, m) -> b.writeBytes(m.json.getBytes(StandardCharsets.UTF_8)),
            b -> {
                byte[] x = new byte[b.readableBytes()];
                b.readBytes(x);
                return new Message(new String(x, StandardCharsets.UTF_8));
            });
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    private Canal() {}

    static void ouvrir(Consumer<JsonObject> recevoir) {
        PayloadTypeRegistry.clientboundPlay().register(Message.ID, Message.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Message.ID, Message.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(Message.ID, (m, c) -> c.client().execute(() -> recevoir.accept(JsonParser.parseString(m.json).getAsJsonObject())));
    }

    /** Un geste et ses champs, déjà en forme. */
    public static void envoyer(String nom, JsonObject o) {
        o.addProperty("a", nom);
        if (ClientPlayNetworking.canSend(Message.ID)) ClientPlayNetworking.send(new Message(o.toString()));
    }

    /** Un geste, avec ses champs : {@code geste("choisit", "rang", 2)}. */
    public static void geste(String nom, Object... champs) {
        JsonObject o = new JsonObject();
        o.addProperty("a", nom);
        for (int i = 0; i < champs.length; i += 2) {
            if (champs[i + 1] instanceof Number n) o.addProperty((String) champs[i], n);
            else o.addProperty((String) champs[i], champs[i + 1].toString());
        }
        if (ClientPlayNetworking.canSend(Message.ID)) ClientPlayNetworking.send(new Message(o.toString()));
    }
}

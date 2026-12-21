package fr.reborn.hud.corde;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;

/**
 * Canal {@code reborn:corde} (S2C, JSON UTF-8 brut sans préfixe, ShinobiCore {@code corde/}, 20/12), version 1 :
 * {@code {"v":1,"t":"liens","l":[{"e":<entityId>,"m":"haut"|"complet"}]}}. Chaque paquet est la liste complète des
 * ligotés à dessiner (soi compris) : elle remplace ce que le serveur avait donné, sans toucher aux entrées posées par le
 * banc {@code SteleCordeDebug}. Une liste vide libère tout ; la déconnexion vide {@link CordeLigotes}
 * ({@link CordeClient}). Une version inconnue ou un JSON illisible est ignoré.
 */
public final class CordeCanal {

    /** Charge utile JSON brute. */
    public record Payload(String json) implements CustomPacketPayload {
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static final CustomPacketPayload.Type<Payload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("reborn", "corde"));

    private static final StreamCodec<FriendlyByteBuf, Payload> CODEC = new StreamCodec<>() {
        @Override public Payload decode(FriendlyByteBuf buf) {
            byte[] b = new byte[buf.readableBytes()];
            buf.readBytes(b);
            return new Payload(new String(b, StandardCharsets.UTF_8));
        }
        @Override public void encode(FriendlyByteBuf buf, Payload p) { buf.writeBytes(p.json().getBytes(StandardCharsets.UTF_8)); }
    };

    /** Identifiants posés par le serveur au dernier paquet (les seuls que le paquet suivant peut retirer). */
    private static final int[] DU_SERVEUR = new int[CordeLigotes.CAPACITE];
    private static int nServeur;

    private CordeCanal() {}

    static void init() {
        PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
        ClientPlayNetworking.registerGlobalReceiver(TYPE, (p, ctx) -> ctx.client().execute(() -> recevoir(p.json())));
    }

    /** Oublie ce que le serveur avait posé (la liste elle-même est vidée par {@link CordeClient}). */
    static void oublier() { nServeur = 0; }

    /** Applique un paquet ; {@code false} s'il est ignoré (illisible, autre version, autre type). */
    static boolean recevoir(String json) {
        int[] ids = new int[CordeLigotes.CAPACITE];
        byte[] var = new byte[CordeLigotes.CAPACITE];
        int n = 0;
        try {
            JsonElement racine = JsonParser.parseString(json);
            if (!racine.isJsonObject()) return false;
            JsonObject o = racine.getAsJsonObject();
            if (!o.has("v") || o.get("v").getAsInt() != 1) return false;
            if (!o.has("t") || !"liens".equals(o.get("t").getAsString())) return false;
            JsonArray l = o.has("l") && o.get("l").isJsonArray() ? o.getAsJsonArray("l") : new JsonArray();
            for (JsonElement e : l) {
                if (n >= CordeLigotes.CAPACITE || !e.isJsonObject()) continue;
                JsonObject x = e.getAsJsonObject();
                if (!x.has("e") || !x.has("m")) continue;
                byte v = variante(x.get("m").getAsString());
                if (v == CordeLigotes.AUCUNE) continue;
                ids[n] = x.get("e").getAsInt();
                var[n] = v;
                n++;
            }
        } catch (RuntimeException ex) {
            return false;
        }
        appliquer(ids, var, n);
        return true;
    }

    /** {@code "haut"} → {@link CordeLigotes#HAUT}, {@code "complet"} → {@link CordeLigotes#COMPLET}, sinon aucune. */
    static byte variante(String m) {
        if ("haut".equals(m)) return CordeLigotes.HAUT;
        if ("complet".equals(m)) return CordeLigotes.COMPLET;
        return CordeLigotes.AUCUNE;
    }

    private static void appliquer(int[] ids, byte[] var, int n) {
        for (int i = 0; i < nServeur; i++) {
            boolean garde = false;
            for (int j = 0; j < n && !garde; j++) garde = ids[j] == DU_SERVEUR[i];
            if (!garde) CordeLigotes.retirer(DU_SERVEUR[i]);
        }
        for (int j = 0; j < n; j++) {
            CordeLigotes.poser(ids[j], var[j]);
            DU_SERVEUR[j] = ids[j];
        }
        nServeur = n;
    }
}

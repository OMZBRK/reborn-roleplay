package fr.reborn.hud.technique;

import com.google.gson.JsonObject;
import fr.reborn.hud.staff.CanalJson;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;

/**
 * Canal {@code reborn:techniques} côté mod (docs/gameplay/EMPLACEMENTS_TECHNIQUES.md §5) : JSON UTF-8 brut dans les deux
 * sens. C → S : {@code ouvrir}, {@code poser}, {@code echanger} ; S → C : {@code barre}, {@code etat}, {@code avis}, passés
 * à {@link TechniquesClient} sur le fil client.
 */
final class TechniquesCanal {

    static final CustomPacketPayload.Type<CanalJson> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("reborn", "techniques"));

    /** Banc : les demandes partent vers ce serveur simulé au lieu du vrai (null = réseau). */
    static Consumer<JsonObject> debugServeur;

    private TechniquesCanal() {}

    static void init() {
        PayloadTypeRegistry.clientboundPlay().register(TYPE, CanalJson.codec(TYPE));
        PayloadTypeRegistry.serverboundPlay().register(TYPE, CanalJson.codec(TYPE));
        ClientPlayNetworking.registerGlobalReceiver(TYPE, (p, c) -> c.client().execute(() -> TechniquesClient.recevoir(p.json())));
    }

    static void ouvrir() { envoyer(base("ouvrir")); }

    static void poser(int n, String id, boolean jeton) {
        JsonObject o = base("poser");
        o.addProperty("c", n);
        o.addProperty("id", id);
        o.addProperty("jeton", jeton);
        envoyer(o);
    }

    static void echanger(int n, int avec) {
        JsonObject o = base("echanger");
        o.addProperty("c", n);
        o.addProperty("d", avec);
        envoyer(o);
    }

    private static JsonObject base(String action) {
        JsonObject o = new JsonObject();
        o.addProperty("v", Emplacements.VERSION);
        o.addProperty("a", action);
        return o;
    }

    private static void envoyer(JsonObject o) {
        if (debugServeur != null) debugServeur.accept(o);
        else if (ClientPlayNetworking.canSend(TYPE)) ClientPlayNetworking.send(new CanalJson(TYPE, o.toString()));
    }
}

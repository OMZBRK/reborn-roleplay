package fr.reborn.hud.cosmetic;

import com.google.gson.Gson;
import fr.reborn.hud.menu.inventory.InventoryPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import java.util.Map;

/**
 * Placements par défaut réglés par le staff. <b>Version minimale du lot Placement</b>, pour compiler : la réception de la
 * table ({@code reborn:placements}) est dans celle du lot Serveur, que l'assemblage garde.
 */
public final class PlacementsServeur {

    private static final Map<String, CosmeticTransform> TABLE = Map.of();

    private PlacementsServeur() {}

    public static CosmeticTransform get(String id) {
        CosmeticTransform t = id == null ? null : TABLE.get(id);
        return t == null ? null : t.copy();
    }

    public static boolean staff() { return false; }

    public static int version() { return 0; }

    public static void definir(String id, CosmeticTransform t) { envoyer("placement:defaut:" + id + ":" + new Gson().toJson(t)); }

    public static void oublier(String id) { envoyer("placement:oublier:" + id); }

    private static void envoyer(String ordre) {
        if (ClientPlayNetworking.canSend(InventoryPayload.ID)) ClientPlayNetworking.send(new InventoryPayload(ordre));
    }
}

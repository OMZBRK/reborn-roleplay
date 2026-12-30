package fr.reborn.hud.cosmetic;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.reborn.hud.menu.inventory.InventoryPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

import java.util.HashMap;
import java.util.Map;

/**
 * Placements <b>par défaut pour tous</b>, réglés par le staff et envoyés par ShinobiCore ({@link PlacementsPayload}) : la
 * version que voit tout joueur qui n'a pas réglé la sienne. Clé = identifiant du modèle, là où il est porté
 * ({@link CosmeticFeatureRenderer#cleServeur}). Vidé à la déconnexion.
 */
public final class PlacementsServeur {

    private static final Gson GSON = new Gson();
    /** Remplacée d'un bloc à chaque réception, jamais modifiée : lisible depuis le rendu. */
    private static volatile Table table = new Table(Map.of(), false);
    private static volatile int version;

    record Table(Map<String, CosmeticTransform> parModele, boolean staff) {}

    private PlacementsServeur() {}

    public static void init() {
        PayloadTypeRegistry.clientboundPlay().register(PlacementsPayload.ID, PlacementsPayload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(PlacementsPayload.ID,
            (payload, context) -> context.client().execute(() -> poser(lire(payload.json()))));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> poser(new Table(Map.of(), false)));
    }

    /** Copie du placement par défaut de ce modèle (libre à modifier), ou null si le staff n'en a pas réglé. */
    public static CosmeticTransform get(String id) {
        CosmeticTransform t = id == null ? null : table.parModele().get(id);
        return t == null ? null : t.copy();
    }

    /** Ce joueur peut-il régler pour tous ? Sert à montrer le bouton ; le serveur vérifie de toute façon. */
    public static boolean staff() { return table.staff(); }

    /** Change à chaque réception (et à la déconnexion) : de quoi savoir s'il faut relire {@link #get}. */
    public static int version() { return version; }

    /** Demande au serveur d'en faire le placement par défaut de tous (staff). */
    public static void definir(String id, CosmeticTransform t) {
        if (id != null && t != null) envoyer("placement:defaut:" + id + ":" + GSON.toJson(t));
    }

    /** Demande au serveur d'oublier le placement par défaut de ce modèle (staff). */
    public static void oublier(String id) {
        if (id != null) envoyer("placement:oublier:" + id);
    }

    private static void envoyer(String ordre) {
        if (ClientPlayNetworking.canSend(InventoryPayload.ID)) ClientPlayNetworking.send(new InventoryPayload(ordre));
    }

    private static void poser(Table t) {
        if (t == null) return;
        table = t;
        version++;
    }

    /** Les limites de l'outil de placement : une valeur folle cacherait le monde à tous. */
    private static boolean dansLesBornes(CosmeticTransform t) {
        for (float p : new float[] {t.posX, t.posY, t.posZ}) if (!(Math.abs(p) <= PlacementCalcul.POS_MAX)) return false;   // NaN refusé aussi
        return t.anchor != null && Float.isFinite(t.rotX) && Float.isFinite(t.rotY) && Float.isFinite(t.rotZ)
            && t.scale >= PlacementCalcul.TAILLE_MIN && t.scale <= PlacementCalcul.TAILLE_MAX;
    }

    /** Table lue du JSON du serveur ; null s'il est illisible (on garde la précédente). Une entrée douteuse est sautée. */
    static Table lire(String json) {
        JsonObject o;
        try {
            o = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException e) {
            return null;
        }
        Map<String, CosmeticTransform> m = new HashMap<>();
        boolean staff = false;
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            try {
                if (e.getKey().equals("@staff")) staff = e.getValue().getAsBoolean();
                else if (!e.getKey().startsWith("@")) {
                    CosmeticTransform t = GSON.fromJson(e.getValue(), CosmeticTransform.class);
                    if (t != null && dansLesBornes(t)) m.put(e.getKey(), t);
                }
            } catch (RuntimeException ignored) {
                // champ inconnu d'une version plus récente
            }
        }
        return new Table(Map.copyOf(m), staff);
    }
}

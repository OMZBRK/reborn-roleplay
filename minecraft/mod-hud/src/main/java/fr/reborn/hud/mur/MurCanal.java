package fr.reborn.hud.mur;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.reborn.hud.staff.CanalJson;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;

/**
 * Canal {@code reborn:mur} côté mod (marche sur les murs, lot 5, essai C0 puis étapes C1a et C1b ; ShinobiAbilities
 * {@code mobility/MurTest}) : JSON UTF-8 brut dans les deux sens, champ {@code v} = {@value #VERSION}, champs inconnus
 * ignorés.
 * <ul>
 *   <li>S → C : {@code permis} (on ; accordé, étape C1b : vm et vc, les vitesses au mur en blocs/s, ce = 1 si la course
 *       de chakra est exigée pour s'accrocher, d = 1 pour le permis forcé du staff, vb (20/12) la vitesse du bond depuis
 *       le mur, absente si le serveur ne l'ouvre pas ; retiré : r, la raison courte),
 *       {@code etat} (e = identifiant d'entité, f = face ou « - », n = numéro de la demande
 *       à laquelle il répond, seulement dans l'exemplaire du joueur lui-même), {@code refus} (m, a = action refusée,
 *       n), passés à {@link MurClient} sur le fil client ;</li>
 *   <li>C → S : {@code accroche} (f, n, et b = 1 pour une raccroche en plein bond), {@code face} (f, n : changement de
 *       face à un coin ; l'ancienne face annule), {@code lache} (c = corrections de position reçues pendant la marche),
 *       {@code bond} (f, d = direction unitaire [x, y, z], c, n : quitte le mur en bondissant, à la place de
 *       {@code lache}). {@code n} est un numéro croissant par session, tenu par {@link MurClient}.</li>
 * </ul>
 * Sans plugin (canal jamais annoncé par le serveur), rien n'est reçu ni envoyé : la marche sur les murs reste éteinte.
 */
public final class MurCanal {

    public static final int VERSION = 1;
    public static final CustomPacketPayload.Type<CanalJson> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("reborn", "mur"));

    /** Banc : les demandes partent vers ce serveur simulé au lieu du vrai (null = réseau). */
    public static volatile Consumer<JsonObject> debugServeur;

    private MurCanal() {}

    static void init() {
        PayloadTypeRegistry.clientboundPlay().register(TYPE, CanalJson.codec(TYPE));
        PayloadTypeRegistry.serverboundPlay().register(TYPE, CanalJson.codec(TYPE));
        ClientPlayNetworking.registerGlobalReceiver(TYPE, (p, c) -> c.client().execute(() -> recevoir(p.json())));
    }

    /** Un message du serveur (fil client ; le banc y passe des messages simulés). Un message mal formé est ignoré. */
    public static void recevoir(String raw) {
        try {
            JsonObject o = JsonParser.parseString(raw).getAsJsonObject();
            if (!o.has("v") || o.get("v").getAsInt() != VERSION) return;
            MurClient.recevoir(o);
        } catch (RuntimeException e) {
            // message tronqué ou d'un autre format : ignoré
        }
    }

    /** Le serveur (ou le banc) peut-il recevoir une demande ? */
    static boolean disponible() {
        return debugServeur != null || ClientPlayNetworking.canSend(TYPE);
    }

    /** Demande d'accroche ; {@code raccroche} : en plein bond, contre un mur heurté ({@code b} = 1). */
    static void accroche(MurFace face, int n, boolean raccroche) {
        JsonObject o = base("accroche");
        o.addProperty("f", face.code);
        o.addProperty("n", n);
        if (raccroche) o.addProperty("b", 1);
        envoyer(o);
    }

    /**
     * Bond depuis la face {@code face} vers la direction unitaire {@code d} ; il tient lieu de {@code lache} et en porte
     * les corrections. Les composantes sont arrondies au millième (le message reste court).
     */
    static void bond(MurFace face, double[] d, int corrections, int n) {
        JsonObject o = base("bond");
        o.addProperty("f", face.code);
        com.google.gson.JsonArray a = new com.google.gson.JsonArray();
        for (int i = 0; i < 3; i++) a.add(Math.round(d[i] * 1000.0) / 1000.0);
        o.add("d", a);
        o.addProperty("c", corrections);
        o.addProperty("n", n);
        envoyer(o);
    }

    /** Changement de face à un coin ; renvoyer l'ancienne face annule la demande précédente. */
    static void face(MurFace face, int n) {
        JsonObject o = base("face");
        o.addProperty("f", face.code);
        o.addProperty("n", n);
        envoyer(o);
    }

    /** Petit saut sur la paroi (22/12) : le serveur tolère l'écart au mur le temps qu'il dure. */
    static void saut(int n) {
        JsonObject o = base("saut");
        o.addProperty("n", n);
        envoyer(o);
    }

    static void lache(int corrections) {
        JsonObject o = base("lache");
        o.addProperty("c", corrections);
        envoyer(o);
    }

    private static JsonObject base(String action) {
        JsonObject o = new JsonObject();
        o.addProperty("v", VERSION);
        o.addProperty("a", action);
        return o;
    }

    private static void envoyer(JsonObject o) {
        Consumer<JsonObject> d = debugServeur;
        if (d != null) { d.accept(o); return; }
        if (ClientPlayNetworking.canSend(TYPE)) ClientPlayNetworking.send(new CanalJson(TYPE, o.toString()));
    }
}

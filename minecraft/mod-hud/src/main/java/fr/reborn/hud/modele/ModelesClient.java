package fr.reborn.hud.modele;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;

/** Branche les modèles du pack : lecture au rechargement, envoi et oubli des textures à chaque tick. */
public final class ModelesClient {

    private ModelesClient() {}

    /** Banc : des textures demandées ne sont pas encore prêtes. */
    public static boolean enAttente() { return TexturesModele.enAttente(); }

    /** Banc : commence une mesure ({@code vrai}), ou rend ce que les armures ont coûté depuis. */
    public static String mesure(boolean debut) {
        String r = ArmureCouche.bilan() + String.format(java.util.Locale.ROOT, " ; textures : %d, %.1f Mo", TexturesModele.enMemoire(), TexturesModele.octets() / 1048576.0);
        ArmureCouche.mesurer(debut);
        return r;
    }

    public static void init() {
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
            Identifier.fromNamespaceAndPath("reborn-hud", "modeles"), new Modeles());
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            TexturesModele.tick();
            ArmureCouche.tick();
        });
    }
}

package fr.reborn.affinite.scene;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/** Le code de la touche que le joueur a choisie. */
final class KeyMappingCode {

    private KeyMappingCode() {}

    static int de(KeyMapping k) { return KeyMappingHelper.getBoundKeyOf(k).getValue(); }
}

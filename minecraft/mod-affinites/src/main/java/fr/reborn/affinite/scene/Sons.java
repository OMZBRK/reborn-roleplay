package fr.reborn.affinite.scene;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** Les sons de l’exercice : ceux du jeu. */
public final class Sons {

    private Sons() {}

    private static SoundEvent de(String id) {
        Identifier i = Identifier.parse(id);
        return Minecraft.getInstance().getSoundManager().getSoundEvent(i) == null ? null : SoundEvent.createVariableRangeEvent(i);
    }

    static void jouer(String id, float volume, float hauteur) {
        SoundEvent s = de(id);
        if (s != null) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(s, hauteur, volume));
    }

    /** Un son qui vient d'un endroit du monde. */
    public static void ici(String id, Vec3 l, float volume, float hauteur) {
        SoundEvent s = de(id);
        var monde = Minecraft.getInstance().level;
        if (s != null && monde != null) monde.playLocalSound(l.x, l.y, l.z, s, SoundSource.PLAYERS, volume, hauteur, false);
    }
}

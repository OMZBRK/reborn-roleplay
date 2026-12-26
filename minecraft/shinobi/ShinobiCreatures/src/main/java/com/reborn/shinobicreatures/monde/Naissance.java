package com.reborn.shinobicreatures.monde;

import com.reborn.shinobicreatures.espece.Espece;
import org.bukkit.Location;

/** Fait naître une créature. {@link Troupe} en vrai, une liste dans les essais. */
@FunctionalInterface
public interface Naissance {

    /**
     * @param fin  ms Unix pour une créature du staff, 0 sinon
     * @param zone zone d'apparition d'une créature automatique, null pour le staff
     * @return null si le serveur ou un autre plugin refuse
     */
    Creature poser(Espece e, Location ou, Origine origine, long fin, Case zone, int groupe);
}

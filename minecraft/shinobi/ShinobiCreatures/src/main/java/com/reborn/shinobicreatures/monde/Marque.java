package com.reborn.shinobicreatures.monde;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Notre signature sur une entité. Le plugin ne modifie, ne compte et ne retire que des entités qui la portent : jamais un
 * animal de décor ou d'un autre plugin.
 */
public final class Marque {

    static final NamespacedKey ESPECE = new NamespacedKey("shinobicreatures", "espece");
    static final NamespacedKey ORIGINE = new NamespacedKey("shinobicreatures", "origine");
    static final NamespacedKey FIN = new NamespacedKey("shinobicreatures", "fin");

    private Marque() {}

    static void poser(Entity e, String espece, Origine origine, long fin) {
        PersistentDataContainer c = e.getPersistentDataContainer();
        c.set(ESPECE, PersistentDataType.STRING, espece);
        c.set(ORIGINE, PersistentDataType.STRING, origine.id());
        c.set(FIN, PersistentDataType.LONG, fin);
    }

    public static boolean porte(Entity e) {
        return e.getPersistentDataContainer().has(ESPECE, PersistentDataType.STRING);
    }
}

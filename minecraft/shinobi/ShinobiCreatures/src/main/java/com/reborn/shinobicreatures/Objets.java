package com.reborn.shinobicreatures;

import com.reborn.shinobicreatures.espece.Espece;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Fabrique le butin : objets du jeu, ou objets Nexo par leur id ({@code nexo:<id>}). Nexo n'est pas obligatoire. */
final class Objets {

    private Objets() {}

    static List<ItemStack> tirer(Espece e, java.util.function.Consumer<String> avis) {
        List<ItemStack> objets = new ArrayList<>();
        ThreadLocalRandom h = ThreadLocalRandom.current();
        for (Espece.Butin b : e.butin()) {
            if (h.nextDouble() >= b.chance()) continue;
            int n = h.nextInt(b.min(), b.max() + 1);
            if (n <= 0) continue;
            ItemStack objet = fabriquer(b.objet());
            if (objet == null) {
                avis.accept("Butin de « " + e.id() + " » : objet introuvable « " + b.objet() + " ».");
                continue;
            }
            objet.setAmount(Math.min(n, objet.getMaxStackSize()));
            objets.add(objet);
        }
        return objets;
    }

    private static ItemStack fabriquer(String id) {
        if (id.startsWith("nexo:")) return nexo(id.substring(5));
        Material m = Material.matchMaterial(id);
        return m == null || !m.isItem() ? null : new ItemStack(m);
    }

    private static ItemStack nexo(String id) {
        try {
            Object fabrique = Class.forName("com.nexomc.nexo.api.NexoItems").getMethod("itemFromId", String.class)
                    .invoke(null, id);
            return fabrique == null ? null : (ItemStack) fabrique.getClass().getMethod("build").invoke(fabrique);
        } catch (ReflectiveOperationException | LinkageError absent) {
            return null;
        }
    }
}

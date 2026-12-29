package com.reborn.shinobicore.inventory;

import org.bukkit.Color;
import org.bukkit.inventory.ItemStack;

import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

import static io.papermc.paper.datacomponent.DataComponentTypes.DYED_COLOR;
import static io.papermc.paper.datacomponent.item.DyedItemColor.dyedItemColor;

/**
 * Teindre un objet porté : bandeau (18/10), armures et éventail (30/12). L'objet reste à sa place et garde tout le reste,
 * seule sa couleur change : rien n'est retiré ni rendu, donc rien ne peut être perdu ou doublé.
 */
final class Teinture {

    /** Couleur d'un objet : RGB, −1 = la sienne. */
    interface Couleur {
        int lire(ItemStack s);

        void poser(ItemStack s, int rgb);
    }

    /** Le composant {@code minecraft:dyed_color}. */
    static final Couleur COMPOSANT = new Couleur() {
        @Override public int lire(ItemStack s) {
            var d = s != null && s.hasData(DYED_COLOR) ? s.getData(DYED_COLOR) : null;
            return d == null ? -1 : d.color().asRGB() & 0xFFFFFF;
        }

        @Override public void poser(ItemStack s, int rgb) {
            if (rgb < 0) s.resetData(DYED_COLOR);
            else s.setData(DYED_COLOR, dyedItemColor(Color.fromRGB(rgb)));
        }
    };

    private Teinture() {}

    /**
     * @param valeur {@code RRGGBB}, ou {@code origine} : l'objet reprend sa couleur
     * @return la ligne de journal, ou null si rien n'a changé (rien de porté là, non teintable, valeur invalide, même couleur)
     */
    static String teindre(Map<CosmeticSlot, ItemStack> portes, CosmeticSlot cs, String valeur, Predicate<String> teintable, Couleur c) {
        ItemStack it = portes.get(cs);
        if (it == null || it.getType().isAir() || it.getAmount() <= 0 || !teintable.test(RareteItems.itemId(it))) return null;
        String h = valeur == null ? "" : valeur.startsWith("#") ? valeur.substring(1) : valeur;
        boolean origine = "origine".equalsIgnoreCase(valeur);
        if (!origine && !h.matches("[0-9A-Fa-f]{6}")) return null;
        int avant = c.lire(it), apres = origine ? -1 : Integer.parseInt(h, 16);
        if (avant == apres) return null;
        c.poser(it, apres);
        portes.put(cs, it);
        return RareteItems.nom(it) + " (" + cs.name().toLowerCase(Locale.ROOT) + ") : " + dire(avant) + " → " + dire(apres);
    }

    private static String dire(int rgb) { return rgb < 0 ? "couleur d'origine" : String.format(Locale.ROOT, "#%06X", rgb); }
}

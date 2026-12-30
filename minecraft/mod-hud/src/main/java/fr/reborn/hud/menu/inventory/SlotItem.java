package fr.reborn.hud.menu.inventory;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Item <b>rendu</b> dans la Sacoche, reconstruit depuis le JSON serveur. Depuis
 * le passage « base = hotbar vanilla », le contenu du sac est fait de vrais
 * items MC/Nexo : le serveur n'envoie que ce qu'il faut pour reconstruire un
 * {@link ItemStack} affichable ({@code mat} = matériau vanilla de base,
 * {@code model} = {@code item_model} custom Nexo si présent, {@code count},
 * {@code name}), et le client rend le vrai modèle via le resource pack.
 */
public final class SlotItem {

    public final String mat;      // "minecraft:paper", "minecraft:diamond_sword"…
    public final String model;    // "nexo:sac_sacoche" ou null
    public final int count;
    public final String name;     // nom affiché ou null
    public final double weight;
    public final String desc;     // description (lore), \n = retours ligne, ou null
    public final String rarity;   // "Rare"… ou null
    public final String actionId; // action contextuelle ("tirage"…) ou null
    public final String actionLabel; // libellé du bouton d'action, ou null
    /** Peut aller dans l'emplacement Arme (étui) — décidé par le serveur. */
    public boolean arme;
    /** S'enfile dans l'emplacement Armure (29/12) — décidé par le serveur. */
    public boolean armure;
    /** Emplacement cosmétique conseillé par le serveur (masque, cape, collier…), ou null : bouton « Porter ». */
    public CosmeticSlot slot;
    /** Objet unique (rouleau, relique) : jamais détruit au sol. */
    public boolean unique;
    /** Bourse (15/10) : montant en ryo, −1 si ce n'est pas une bourse. */
    public long ryo = -1;
    /** Teinture (18/10) : couleur RGB du composant {@code dyed_color} ({@code "dye"} du serveur), −1 = aucune. */
    public int dye = -1;
    /** Le tissu de l'objet se teint (bandeaux) — décidé par le serveur ({@code "teinte"}) : propose « Teinture… ». */
    public boolean teintable;

    private ItemStack cached;

    public SlotItem(String mat, String model, int count, String name, double weight,
                    String desc, String rarity, String actionId, String actionLabel) {
        this.mat = mat;
        this.model = empty(model);
        this.count = Math.max(1, count);
        this.name = empty(name);
        this.weight = weight;
        this.desc = empty(desc);
        this.rarity = empty(rarity);
        this.actionId = empty(actionId);
        this.actionLabel = empty(actionLabel);
    }

    /** Raccourci sans métadonnées (test solo). */
    public SlotItem(String mat, String model, int count, String name, double weight) {
        this(mat, model, count, name, weight, null, null, null, null);
    }

    private static String empty(String s) {
        return (s == null || s.isEmpty()) ? null : s;
    }

    public boolean hasAction() {
        return actionId != null;
    }

    /** Reconstruit (et met en cache) l'ItemStack affichable. */
    public ItemStack toStack() {
        if (cached != null) return cached;
        Item base;
        if (model != null) {
            base = Items.PAPER; // les items Nexo sont des PAPER habillés par item_model
        } else {
            Identifier mid = safeId(mat);
            base = mid != null ? BuiltInRegistries.ITEM.getOptional(mid).orElse(Items.PAPER) : Items.PAPER;
        }
        ItemStack s = new ItemStack(base, count);
        if (model != null) {
            Identifier mm = safeId(model);
            if (mm != null) s.set(DataComponents.ITEM_MODEL, mm);
        }
        if (name != null) s.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        if (ryo >= 0) {
            fr.reborn.hud.monnaie.BourseClient.marquer(s, ryo);
            s.set(DataComponents.MAX_STACK_SIZE, 1);
        }
        // Teinture : la source de teinte minecraft:dye du modèle lit ce composant (sinon sa couleur par défaut).
        if (dye >= 0) s.set(DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(dye & 0xFFFFFF));
        cached = s;
        return s;
    }

    /** Copie avec une autre teinte ({@code -1} = couleur d'origine du modèle) — MAJ optimiste après « Teinture… ». */
    public SlotItem avecTeinte(int rgb) {
        SlotItem c = new SlotItem(mat, model, count, name, weight, desc, rarity, actionId, actionLabel);
        c.arme = arme;
        c.armure = armure;
        c.slot = slot;
        c.unique = unique;
        c.ryo = ryo;
        c.teintable = teintable;
        c.dye = rgb < 0 ? -1 : rgb & 0xFFFFFF;
        return c;
    }

    /** Nom du tier de sac si cet item est un objet-sac équipable, sinon null. */
    public String bagTierName() {
        if (model == null) return null;
        BagTiers t = BagTiers.fromModel(model);
        return t != null ? t.name() : null;
    }

    public boolean isBag() {
        return bagTierName() != null;
    }

    private static Identifier safeId(String s) {
        try {
            return Identifier.parse(s);
        } catch (Exception e) {
            return null;
        }
    }
}

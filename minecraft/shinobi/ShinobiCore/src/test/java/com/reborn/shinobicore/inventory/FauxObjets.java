package com.reborn.shinobicore.inventory;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;

/** Objets, joueur et sol sans serveur : juste ce que la sacoche regarde. Toute autre question répond « rien ». */
final class FauxObjets {

    private FauxObjets() {}

    /** Sans serveur, {@code Material} ne sait pas si le papier est un bloc d'air (il interroge les registres) : on répond non. */
    static {
        try {
            for (Field f : Material.class.getDeclaredFields()) {
                if (f.getType() != Supplier.class || Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                f.set(Material.PAPER, (Supplier<Object>) () -> null);
            }
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @SuppressWarnings("unchecked")
    static <T> T objet(Class<T> type, Map<String, Function<Object[], Object>> reponses) {
        return (T) Proxy.newProxyInstance(FauxObjets.class.getClassLoader(), new Class<?>[] {type}, (moi, m, args) -> {
            Function<Object[], Object> r = reponses.get(m.getName());
            if (r != null) return r.apply(args == null ? new Object[0] : args);
            Class<?> t = m.getReturnType();
            return switch (m.getName()) {
                case "equals" -> moi == args[0];
                case "hashCode" -> System.identityHashCode(moi);
                case "toString" -> type.getSimpleName();
                default -> !t.isPrimitive() || t == void.class ? null : t == boolean.class ? (Object) false
                    : t == double.class ? (Object) 0.0 : t == float.class ? (Object) 0f : t == long.class ? (Object) 0L : (Object) 0;
            };
        });
    }

    /** Un objet du pack : un id Nexo, une pile, une taille de pile. */
    static final class Objet extends ItemStack {
        final String id;
        final int pileMax;
        int n;

        Objet(String id, int n, int pileMax) {
            this.id = id;
            this.n = n;
            this.pileMax = pileMax;
        }

        @Override public Material getType() { return Material.PAPER; }
        @Override public int getAmount() { return n; }
        @Override public void setAmount(int a) { n = a; }
        @Override public int getMaxStackSize() { return pileMax; }
        @Override public boolean hasItemMeta() { return true; }
        @Override public boolean setItemMeta(ItemMeta m) { return true; }
        @Override public boolean isEmpty() { return n <= 0; }
        @Override public ItemStack clone() { return new Objet(id, n, pileMax); }
        @Override public boolean isSimilar(ItemStack o) { return o instanceof Objet x && x.id.equals(id); }
        @Override public boolean equals(Object o) { return o instanceof Objet x && x.id.equals(id) && x.n == n; }
        @Override public int hashCode() { return id.hashCode() * 31 + n; }
        @Override public String toString() { return n + "x" + id; }

        @Override public ItemMeta getItemMeta() {
            PersistentDataContainer pdc = objet(PersistentDataContainer.class, Map.of(
                "get", a -> a[0].toString().equals("nexo:id") ? id : null));
            return objet(ItemMeta.class, Map.of("getPersistentDataContainer", a -> pdc));
        }
    }

    /** Un joueur, sa barre, ce qui est tombé à ses pieds. */
    static final class Porteur {
        final ItemStack[] barre = new ItemStack[RpBag.HOTBAR_SLOTS];
        final List<ItemStack> sol = new ArrayList<>();
        final RpBag sac;
        final Player joueur;
        boolean connecte = true;
        int main;

        Porteur(BagTier tier) {
            sac = new RpBag(tier);
            PlayerInventory inv = objet(PlayerInventory.class, Map.of(
                "getItem", a -> a[0] instanceof Integer i ? barre[i] : null,
                "setItem", a -> {
                    ItemStack s = (ItemStack) a[1];
                    barre[(int) a[0]] = s == null || s.getAmount() <= 0 ? null : s;
                    return null;
                },
                "getHeldItemSlot", a -> main));
            Item jete = objet(Item.class, Map.of());
            World monde = objet(World.class, Map.of("dropItemNaturally", a -> {
                sol.add(((ItemStack) a[1]).clone());
                return jete;
            }));
            joueur = objet(Player.class, Map.of(
                "getUniqueId", a -> new java.util.UUID(0, 1),
                "getName", a -> "Essai",
                "isConnected", a -> connecte,
                "getInventory", a -> inv,
                "getWorld", a -> monde,
                "getLocation", a -> new Location(null, 0, 64, 0)));
        }

        /** Tout ce que le joueur possède, au sol compris : ne doit jamais changer. */
        Map<String, Integer> compte() {
            Map<String, Integer> m = new TreeMap<>();
            for (ItemStack s : barre) ajouter(m, s);
            for (ItemStack s : sac.storage()) ajouter(m, s);
            for (ItemStack s : sac.equipped().values()) ajouter(m, s);
            for (ItemStack s : sol) ajouter(m, s);
            ajouter(m, sac.wornBag());
            return m;
        }

        private static void ajouter(Map<String, Integer> m, ItemStack s) {
            if (s instanceof Objet o && o.n > 0) m.merge(o.id, o.n, Integer::sum);
        }

        ItemStack porte(CosmeticSlot s) { return sac.equipped().get(s); }
    }
}

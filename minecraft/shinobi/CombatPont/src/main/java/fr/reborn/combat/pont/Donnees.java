package fr.reborn.combat.pont;

import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.UUID;

/**
 * Données du joueur rangées <b>par personnage</b>. Le moteur lit et écrit le conteneur du compte Minecraft avec ses
 * propres clés ; ce filtre ajoute l'identifiant du personnage actif à chaque clé ({@code arbre_points} →
 * {@code arbre_points_<personnage>}). Le moteur ne voit aucune différence, deux personnages ne partagent plus rien.
 */
public final class Donnees {

    private Donnees() { }

    public static PersistentDataContainer pour(PersistentDataContainer compte, UUID personnage) {
        if (personnage == null) return compte;
        return (PersistentDataContainer) Proxy.newProxyInstance(Donnees.class.getClassLoader(),
                new Class<?>[] {PersistentDataContainer.class}, (proxy, methode, args) -> {
                    Object[] a = args == null ? null : args.clone();
                    for (int i = 0; a != null && i < a.length; i++) {
                        if (a[i] instanceof NamespacedKey k) a[i] = cle(k, personnage);
                    }
                    try {
                        return methode.invoke(compte, a);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    /** Clé d'un personnage : stable, elle ne dépend que de la clé d'origine et de l'identifiant du personnage. */
    static NamespacedKey cle(NamespacedKey k, UUID personnage) {
        return new NamespacedKey(k.getNamespace(), k.getKey() + "_" + personnage.toString().replace("-", ""));
    }
}

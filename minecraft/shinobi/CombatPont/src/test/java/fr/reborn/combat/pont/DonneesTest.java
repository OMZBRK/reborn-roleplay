package fr.reborn.combat.pont;

import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DonneesTest {

    private static final NamespacedKey POINTS = new NamespacedKey("reborncombat", "arbre_points");

    /** Un conteneur de compte en mémoire. */
    private static PersistentDataContainer compte(Map<NamespacedKey, Object> m) {
        return (PersistentDataContainer) Proxy.newProxyInstance(DonneesTest.class.getClassLoader(),
                new Class<?>[] {PersistentDataContainer.class}, (p, methode, a) -> switch (methode.getName()) {
                    case "set" -> m.put((NamespacedKey) a[0], a[2]);
                    case "getOrDefault" -> m.getOrDefault((NamespacedKey) a[0], a[2]);
                    case "has" -> m.containsKey((NamespacedKey) a[0]);
                    case "remove" -> throw new IllegalStateException("refusé");
                    default -> null;
                });
    }

    @Test
    void deuxPersonnagesNePartagentRien() {
        Map<NamespacedKey, Object> m = new HashMap<>();
        PersistentDataContainer c = compte(m);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        Donnees.pour(c, a).set(POINTS, PersistentDataType.INTEGER, 7);
        assertEquals(7, Donnees.pour(c, a).getOrDefault(POINTS, PersistentDataType.INTEGER, 0));
        assertEquals(0, Donnees.pour(c, b).getOrDefault(POINTS, PersistentDataType.INTEGER, 0));
        assertFalse(m.containsKey(POINTS), "rien sur le compte");
    }

    @Test
    void cleStableEtValide() {
        UUID a = UUID.fromString("01234567-89ab-cdef-0123-456789abcdef");
        assertEquals("reborncombat:arbre_points_0123456789abcdef0123456789abcdef", Donnees.cle(POINTS, a).toString());
    }

    @Test
    void sansPersonnageLeCompteEstRenduTelQuel() {
        PersistentDataContainer c = compte(new HashMap<>());
        assertSame(c, Donnees.pour(c, null));
    }

    @Test
    void lesErreursPassentSansEtreEmballees() {
        PersistentDataContainer c = Donnees.pour(compte(new HashMap<>()), UUID.randomUUID());
        assertThrows(IllegalStateException.class, () -> c.remove(POINTS));
    }
}

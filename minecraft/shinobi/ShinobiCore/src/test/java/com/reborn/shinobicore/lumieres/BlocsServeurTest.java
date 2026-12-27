package com.reborn.shinobicore.lumieres;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Light;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ce que la vraie API du serveur reçoit, avec un seul bloc et sans serveur. */
class BlocsServeurTest {

    private static final Endroit ICI = new Endroit("world", 100, 70, -45);
    private final Blocs blocs = new BlocsServeur();
    private Material type = Material.AIR;
    private int niveau;
    private boolean mouille;
    private int sol = 63;
    private Object terrain = faux(Chunk.class, Map.of());

    @SuppressWarnings("unchecked")
    private static <T> T faux(Class<T> type, Map<String, Function<Object[], Object>> reponses) {
        return (T) Proxy.newProxyInstance(BlocsServeurTest.class.getClassLoader(), new Class<?>[]{type}, (o, m, a) -> {
            if (!reponses.containsKey(m.getName())) throw new AssertionError("appel inattendu : " + m.getName());
            return reponses.get(m.getName()).apply(a);
        });
    }

    private static void serveur(Server s) throws ReflectiveOperationException {
        Field f = Bukkit.class.getDeclaredField("server");
        f.setAccessible(true);
        f.set(null, s);
    }

    @BeforeEach
    void preparer() throws ReflectiveOperationException {
        Light lumiere = faux(Light.class, Map.of("isWaterlogged", a -> mouille, "setLevel", a -> { niveau = (int) a[0]; return null; }));
        Block bloc = faux(Block.class, Map.of(
                "getType", a -> type,
                "isEmpty", a -> type == Material.AIR,
                "isLiquid", a -> type == Material.WATER,
                "getBlockData", a -> type == Material.LIGHT ? lumiere : faux(BlockData.class, Map.of()),
                "setBlockData", a -> { assertFalse((boolean) a[1]); type = Material.LIGHT; return null; },
                "setType", a -> { assertFalse((boolean) a[1]); type = (Material) a[0]; return null; }));
        World monde = faux(World.class, Map.of(
                "getBlockAt", a -> { assertEquals("[100, 70, -45]", Arrays.toString(a)); return bloc; },
                "getChunkAtAsync", a -> { assertEquals("[6, -3, false]", Arrays.toString(a)); return CompletableFuture.completedFuture(terrain); },
                "getName", a -> "world", "getHighestBlockYAt", a -> sol, "getMinHeight", a -> -64, "getMaxHeight", a -> 320));
        serveur(faux(Server.class, Map.of("getWorld", a -> "world".equalsIgnoreCase((String) a[0]) ? monde : null, "createBlockData", a -> lumiere)));
    }

    @AfterEach
    void ranger() throws ReflectiveOperationException { serveur(null); }

    @Test
    void ceQuIlYADansLeBloc() {
        for (var e : Map.of(Material.AIR, Blocs.Genre.AIR, Material.LIGHT, Blocs.Genre.LUMIERE, Material.WATER,
                Blocs.Genre.LIQUIDE, Material.STONE, Blocs.Genre.BLOC, Material.SHORT_GRASS, Blocs.Genre.BLOC).entrySet()) {
            type = e.getKey();
            assertEquals(e.getValue(), blocs.lire(ICI), type.name());
        }
    }

    @Test
    void poserPuisEnleverRendLAirOuLEau() {
        blocs.poser(ICI, 12);
        assertEquals(Material.LIGHT, type);
        assertEquals(12, niveau);
        blocs.poser(ICI, 4);
        assertEquals(4, niveau);
        blocs.enlever(ICI);
        assertEquals(Material.AIR, type);
        blocs.poser(ICI, 12);
        mouille = true;
        blocs.enlever(ICI);
        assertEquals(Material.WATER, type, "l'eau versée dessus reste");
    }

    @Test
    void leTerrainNEstJamaisGenere() {
        assertTrue(blocs.charger("world", 100, -45).toCompletableFuture().join());
        terrain = null;
        assertFalse(blocs.charger("world", 100, -45).toCompletableFuture().join());
        assertFalse(blocs.charger("autre", 100, -45).toCompletableFuture().join());
    }

    @Test
    void leVraiNomDuMonde() {
        assertEquals("world", blocs.monde("WORLD"));
        assertNull(blocs.monde("autre"));
    }

    @Test
    void lesHauteurs() {
        assertEquals(63, blocs.sol("world", 1, 1));
        sol = -65;
        assertNull(blocs.sol("world", 1, 1));
        assertTrue(blocs.dansLeMonde(new Endroit("world", 0, 319, 0)));
        assertFalse(blocs.dansLeMonde(new Endroit("world", 0, 320, 0)));
    }
}

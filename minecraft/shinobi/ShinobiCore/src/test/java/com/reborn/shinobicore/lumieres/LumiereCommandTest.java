package com.reborn.shinobicore.lumieres;

import com.reborn.shinobicore.panel.FichierJson;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LumiereCommandTest {

    /** Un monde vide où tout se pose. */
    private static final Blocs AIR = new Blocs() {
        @Override public String monde(String nom) { return nom; }
        @Override public CompletionStage<Boolean> charger(String monde, int x, int z) { return CompletableFuture.completedFuture(true); }
        @Override public Integer sol(String monde, int x, int z) { return 63; }
        @Override public boolean dansLeMonde(Endroit e) { return true; }
        @Override public Genre lire(Endroit e) { return Genre.AIR; }
        @Override public void poser(Endroit e, int niveau) {}
        @Override public void enlever(Endroit e) {}
    };

    @TempDir
    Path dossier;
    private final List<String> journal = new ArrayList<>();

    @SuppressWarnings("unchecked")
    private static <T> T faux(Class<T> type, Map<String, Function<Object[], Object>> reponses) {
        return (T) Proxy.newProxyInstance(LumiereCommandTest.class.getClassLoader(), new Class<?>[]{type},
                (o, m, a) -> reponses.get(m.getName()).apply(a));
    }

    /** Un geste fait en jeu laisse sa trace même si le disque refuse ; un refus n'en laisse pas. */
    @Test
    void leJournalSuitLeGestePasLeDisque() throws IOException {
        World monde = faux(World.class, Map.of("getName", a -> "world"));
        Location ici = new Location(monde, 5.5, 65.6, 5.5);   // Location ne retient le monde que faiblement
        Player lea = faux(Player.class, Map.of("getName", a -> "Léa", "getEyeLocation", a -> ici, "getWorld", a -> monde, "sendMessage", a -> null));
        Path fichier = dossier.resolve("poses/lumieres.json");
        Lumieres lumieres = new Lumieres(AIR, new FichierJson(fichier, Runnable::run, a -> {}), Runnable::run, () -> 0);
        LumiereCommand commande = new LumiereCommand(null, lumieres, (p, detail) -> journal.add(p.getName() + " " + detail));

        commande.onCommand(lea, null, "lumiere", new String[]{"poser", "12"});
        commande.onCommand(lea, null, "lumiere", new String[]{"poser", "12"});   // place déjà prise
        Files.delete(fichier);
        Files.delete(fichier.getParent());
        Files.writeString(fichier.getParent(), "un fichier à la place du dossier");
        commande.onCommand(lea, null, "lumiere", new String[]{"retirer"});
        assertEquals(List.of("Léa Lumière n°1 posée en 5, 65, 5 (world), niveau 12.",
                "Léa Fait, mais perdu au redémarrage : le fichier n'a pas pu être écrit. 1 lumière retirée."), journal);
    }
}

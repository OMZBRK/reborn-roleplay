package com.reborn.shinobicore.fiche;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.ApprenticeshipService;
import com.reborn.shinobicore.character.ShinobiCharacter;
import com.reborn.shinobicore.technique.Ability;
import com.reborn.shinobicore.technique.AbilityRegistry;
import com.reborn.shinobicore.technique.Difficulty;
import com.reborn.shinobicore.technique.ExecutionType;
import com.reborn.shinobicore.technique.JutsuRank;
import com.reborn.shinobicore.technique.MinigameType;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sun.reflect.ReflectionFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** La section « apprentissage » de la fiche, quand une technique étudiée n'existe plus (les cinq Suiton retirées en 1.209). */
class FicheJsonTest {

    private static final String CONNUE = "kaminari_sphere", RETIREE = "suiton_muraille";

    private FicheJson fiche;

    @BeforeEach
    void preparer() throws ReflectiveOperationException {
        // un JavaPlugin ne se construit pas hors serveur
        ShinobiCore plugin = (ShinobiCore) ReflectionFactory.getReflectionFactory()
                .newConstructorForSerialization(ShinobiCore.class, Object.class.getDeclaredConstructor()).newInstance();
        Logger muet = Logger.getAnonymousLogger();
        muet.setUseParentHandlers(false);
        champ(JavaPlugin.class, plugin, "logger", muet);
        AbilityRegistry techniques = new AbilityRegistry(plugin);
        techniques.complement(List.of(new Ability(CONNUE, "Sphère noire", "ninjutsu/raiton", JutsuRank.A, ExecutionType.PHYSICAL,
                MinigameType.MUDRA, Difficulty.MEDIUM, List.of(), List.of(), "", null, List.of(), null)));
        champ(ShinobiCore.class, plugin, "techniqueRegistry", techniques);
        fiche = new FicheJson(plugin);
    }

    private static void champ(Class<?> classe, Object plugin, String nom, Object valeur) throws ReflectiveOperationException {
        Field f = classe.getDeclaredField(nom);
        f.setAccessible(true);
        f.set(plugin, valeur);
    }

    /** La fiche d'un joueur qui étudie ces techniques, 3 séances sur 12 chacune. */
    private JsonObject sections(String... etudiees) {
        Player p = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (o, m, a) -> null);
        ApprenticeshipService etudes = new ApprenticeshipService() {
            @Override public List<Learning> inProgress(Player joueur, ShinobiCharacter c) {
                return Stream.of(etudiees).map(id -> new Learning(id, 3, 12, 0, false, true)).toList();
            }
            @Override public boolean masterNearby(Player joueur, String id) { return false; }
            @Override public boolean canTeach(ShinobiCharacter c, String id) { return false; }
            @Override public Long learnedAt(UUID perso, String id) { return null; }
        };
        return fiche.sections(p, new ShinobiCharacter(UUID.randomUUID(), "Kaito"), etudes, null);
    }

    @Test
    void techniqueRetiree_seule_aucuneSection() {
        assertFalse(sections(RETIREE).has("apprentissage"));
    }

    @Test
    void techniqueRetiree_parmiDautres_neMontreQueLaConnue() {
        JsonArray l = sections(RETIREE, CONNUE).getAsJsonArray("apprentissage");
        assertEquals(1, l.size());
        JsonObject o = l.get(0).getAsJsonObject();
        assertEquals(CONNUE, o.get("id").getAsString());
        assertEquals("Sphère noire", o.get("name").getAsString());
        assertEquals("A", o.get("letter").getAsString());
        assertEquals("RAITON", o.get("nature").getAsString());
        assertEquals(3, o.get("done").getAsInt());
        assertEquals("PRET", o.get("etat").getAsString());
    }
}

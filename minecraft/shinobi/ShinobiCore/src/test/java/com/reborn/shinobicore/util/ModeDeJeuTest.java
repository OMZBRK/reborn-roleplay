package com.reborn.shinobicore.util;

import org.bukkit.GameMode;
import org.junit.jupiter.api.Test;

import static org.bukkit.GameMode.ADVENTURE;
import static org.bukkit.GameMode.CREATIVE;
import static org.bukkit.GameMode.SPECTATOR;
import static org.bukkit.GameMode.SURVIVAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModeDeJeuTest {

    @Test
    void sansModeDAvant_leModeDuServeur() {
        assertEquals(ADVENTURE, ModeDeJeu.choisir(null, ADVENTURE));
        assertEquals(SURVIVAL, ModeDeJeu.choisir(null, SURVIVAL));
        assertEquals(SURVIVAL, ModeDeJeu.choisir(null, CREATIVE));
        assertEquals(SURVIVAL, ModeDeJeu.choisir(null, SPECTATOR));
        assertEquals(SURVIVAL, ModeDeJeu.choisir(null, null));
    }

    @Test
    void leModeDAvantPasseAvantCeluiDuServeur() {
        assertEquals(SURVIVAL, ModeDeJeu.choisir(SURVIVAL, ADVENTURE));
        assertEquals(ADVENTURE, ModeDeJeu.choisir(ADVENTURE, SURVIVAL));
        assertEquals(ADVENTURE, ModeDeJeu.choisir(CREATIVE, ADVENTURE), "déjà en créatif avant /staff build");
    }

    @Test
    void jamaisCreatifNiSpectateur() {
        for (GameMode avant : GameMode.values()) {
            for (GameMode serveur : GameMode.values()) {
                GameMode m = ModeDeJeu.choisir(avant, serveur);
                assertTrue(m == SURVIVAL || m == ADVENTURE, avant + " / " + serveur + " → " + m);
            }
        }
    }
}

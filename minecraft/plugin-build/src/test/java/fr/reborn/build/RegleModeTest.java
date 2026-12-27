package fr.reborn.build;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.bukkit.GameMode;
import org.junit.jupiter.api.Test;

class RegleModeTest {

    @Test
    void seulsLeCreatifEtLeSpectateurSontPermis() {
        for (GameMode mode : GameMode.values()) {
            boolean attendu = mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR;
            assertEquals(attendu, RegleMode.permis(mode), mode.name());
        }
    }
}

package fr.reborn.combat;

import com.reborn.shinobicore.api.CombatService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MoteurRebornTest {

    /** Le service tel qu'il était avant la recharge maintenue (en ligne le 24/12). */
    interface AncienService {
        boolean recharger(org.bukkit.entity.Player p, boolean tenue);
    }

    @Test
    void unShinobiCoreTropAncienFermeLeCombat() {
        assertTrue(MoteurReborn.complet(CombatService.class));
        assertFalse(MoteurReborn.complet(AncienService.class));
    }
}

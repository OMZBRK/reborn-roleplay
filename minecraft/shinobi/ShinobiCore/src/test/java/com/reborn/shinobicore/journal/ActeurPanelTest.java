package com.reborn.shinobicore.journal;

import com.reborn.shinobicore.journal.JournalServiceImpl.Personne;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ActeurPanelTest {

    /** Une ligne du fichier se relit telle qu'elle a été écrite, et un pseudo du réseau ne peut pas s'y donner un grade. */
    @Test
    void seRelitPareil() {
        assertEquals("Pseudo (panel)", Personne.panel("Pseudo").texte());
        assertEquals(Personne.panel("Pseudo").texte(), Personne.parse(Personne.panel("Pseudo").texte()).texte());
        assertFalse(Personne.panel("§cPseudo | [Owner]").texte().contains("|"));
    }
}

package com.reborn.shinobicreatures.ia;

import com.reborn.shinobicore.api.etat.Cadre;
import com.reborn.shinobicore.api.etat.Controle;
import com.reborn.shinobicore.api.etat.Vital;
import com.reborn.shinobicreatures.Faux;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Chaque ligne du §3.4 : qui une créature a le droit d'attaquer. */
class CiblesTest {

    private final Faux.Monde monde = new Faux.Monde("world");
    private final Faux.Corps loup = new Faux.Corps(monde, 0, 0);
    private final Faux.Joueur joueur = new Faux.Joueur(monde, 5, 0);
    private final Faux.Etats etats = new Faux.Etats();
    private final Cibles cibles = new Cibles(() -> etats.service, e -> {});

    private boolean permise() { return cibles.permiseMaintenant(loup.mob, joueur.player); }

    @Test
    void joueurOrdinaire() {
        assertTrue(permise());
        assertTrue(cibles.permise(loup.mob, joueur.player, 1));
    }

    @Test
    void sansShinobiCorePersonne() {
        assertFalse(new Cibles(() -> null, e -> {}).permiseMaintenant(loup.mob, joueur.player));
    }

    /** Mode staff, invisible, sélection, Douane, cinématique : c'est peutCibler qui répond. */
    @Test
    void nonCiblable() {
        etats.ciblable = false;
        assertFalse(permise());
    }

    @ParameterizedTest
    @EnumSource(Vital.class)
    void vital(Vital v) {
        etats.vital = v;
        assertEquals(v == Vital.VALIDE || v == Vital.DOULEUR, permise());
    }

    @ParameterizedTest
    @EnumSource(Cadre.class)
    void cadre(Cadre c) {
        etats.cadre = c;
        assertEquals(c == Cadre.MONDE || c == Cadre.ENTRAINEMENT, permise());
    }

    @ParameterizedTest
    @EnumSource(Controle.class)
    void controle(Controle c) {
        etats.controle = c;
        assertEquals(c == Controle.LIBRE || c == Controle.GARDE || c == Controle.ETOURDI, permise());
    }

    @ParameterizedTest
    @EnumSource(GameMode.class)
    void modeDeJeu(GameMode g) {
        joueur.mode = g;
        assertEquals(g == GameMode.SURVIVAL || g == GameMode.ADVENTURE, permise());
    }

    @Test
    void partiMortAilleursOuPaisible() {
        joueur.enLigne = false;
        assertFalse(permise());
        joueur.enLigne = true;
        joueur.mort = true;
        assertFalse(permise());
        joueur.mort = false;
        joueur.monde = new Faux.Monde("autre");
        assertFalse(permise());
        joueur.monde = monde;
        monde.difficulte = Difficulty.PEACEFUL;   // le jeu n'y fait aucun dégât : inutile de poursuivre
        assertFalse(permise());
    }

    @Test
    void uneMeuteNeRelitPasLEtatPourChacun() {
        for (int i = 0; i < 7; i++) assertTrue(cibles.permise(new Faux.Corps(monde, i, 0).mob, joueur.player, 10));
        assertEquals(1, etats.lectures);
        etats.vital = Vital.A_TERRE;
        assertFalse(cibles.permiseMaintenant(loup.mob, joueur.player));   // le coup, lui, relit toujours
        assertFalse(cibles.permise(loup.mob, joueur.player, 14));         // et la poursuite, quatre ticks plus tard
    }

    @Test
    void unAutrePluginPeutRefuser() {
        assertTrue(cibles.annoncer(loup.mob, joueur.player, false));
        assertFalse(new Cibles(() -> etats.service, e -> e.setCancelled(true)).annoncer(loup.mob, joueur.player, false));
        assertFalse(new Cibles(() -> etats.service, e -> e.setTarget(null)).annoncer(loup.mob, joueur.player, false));
    }
}

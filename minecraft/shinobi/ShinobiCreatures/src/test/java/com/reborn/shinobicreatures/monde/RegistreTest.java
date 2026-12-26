package com.reborn.shinobicreatures.monde;

import com.reborn.shinobicreatures.Faux;
import com.reborn.shinobicreatures.Reglages;
import com.reborn.shinobicreatures.espece.Espece;
import com.reborn.shinobicreatures.ia.Cerveau;
import com.reborn.shinobicreatures.ia.Cibles;
import com.reborn.shinobicreatures.ia.Coups;
import com.reborn.shinobicreatures.ia.Milieu;
import com.reborn.shinobicreatures.regles.Regles;
import com.reborn.shinobicreatures.regles.ZoneInterdite;
import org.bukkit.GameMode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegistreTest {

    private final Faux.Monde monde = new Faux.Monde("world");
    private final Espece sanglier = Faux.espece("sanglier");
    private final Registre registre = new Registre();
    private final Joueurs joueurs = new Joueurs();

    private Creature poser(double x, double z, Origine o) {
        Faux.Corps corps = new Faux.Corps(monde, x, z);
        Creature c = new Creature(corps.mob, sanglier, o, 0, null, 0);
        registre.ajouter(c, Case.de("world", x, z));
        return c;
    }

    private Regles plafonds(int joueur, int serveur) { return Regles.origine().avecPlafonds(joueur, serveur); }

    private int libres(Regles r, double x, double z) { return Apparitions.libres(registre, joueurs, r, "world", x, z); }

    @Test
    void casesNegatives() {
        assertEquals(new Case("world", -1, 0), Case.de("world", -0.5, 0.5));
        assertEquals(new Case("world", -1, -2), Case.de("world", -64, -64.5));
        assertEquals(new Case("world", 1, 0), Case.de("world", 64, 63.9));
    }

    @Test
    void compteAuDelaDesBordsDeCase() {
        poser(-1, -1, Origine.AUTO);
        poser(63, 0, Origine.AUTO);
        poser(65, 0, Origine.AUTO);   // trop loin de 0,0
        poser(10, 10, Origine.STAFF);
        assertEquals(2, registre.compter("world", 0, 0, 64, Origine.AUTO));
        assertEquals(3, registre.compter("world", 0, 0, 64, null));
        assertEquals(0, registre.compter("nether", 0, 0, 64, null));
        assertEquals(3, registre.auto());
        assertEquals(1, registre.staff());
    }

    @Test
    void uneMorteNeCompteePlusEtNEstRetireeQuUneFois() {
        Creature c = poser(0, 0, Origine.AUTO);
        registre.tuer(c);
        registre.tuer(c);
        assertEquals(0, registre.auto());
        assertEquals(0, registre.compter("world", 0, 0, 64, null));
        assertEquals(c, registre.trouver(c.id()));   // encore à nous, le temps de sa chute
        assertEquals(c, registre.retirer(c.id()));
        assertNull(registre.retirer(c.id()));
        assertEquals(0, registre.auto());
        assertTrue(registre.toutes().isEmpty());
    }

    @Test
    void suitUnDeplacement() {
        Creature c = poser(0, 0, Origine.AUTO);
        registre.deplacer(c, new Case("world", 5, 5));
        assertEquals(new Case("world", 5, 5), c.place());
        assertEquals(0, registre.compter("world", 0, 0, 10, null));   // on ne regarde plus l'ancienne case
    }

    /* ================================================================ plafonds */

    @Test
    void plafondDuServeur() {
        for (int i = 0; i < 5; i++) poser(1000 * (i + 1), 0, Origine.AUTO);
        assertEquals(1, libres(plafonds(6, 6), 0, 0));
        assertEquals(0, libres(plafonds(6, 5), 0, 0));
        assertEquals(0, libres(plafonds(6, 3), 0, 0));
    }

    @Test
    void leStaffEstAPart() {
        for (int i = 0; i < 16; i++) poser(i, 0, Origine.STAFF);
        assertEquals(6, libres(plafonds(6, 60), 0, 0));
    }

    @Test
    void plafondDUnJoueurPlusLoinQueLaPlace() {
        // Le joueur est à 60 blocs de la place ; ses six sangliers sont de l'autre côté, à plus de 64 blocs d'elle.
        Faux.Joueur j = new Faux.Joueur(monde, 60, 0);
        joueurs.noter(List.of(j.player));
        for (int i = 0; i < 6; i++) poser(110 + i, 0, Origine.AUTO);
        assertEquals(0, libres(plafonds(6, 60), 0, 0));
        assertEquals(2, libres(plafonds(8, 60), 0, 0));
        j.mode = GameMode.SPECTATOR;   // il ne compte pas : seul reste ce qu'il y a autour de la place
        assertEquals(6, libres(plafonds(6, 60), 0, 0));
    }

    @Test
    void sansJoueurProcheLaPlaceEllememeEstLimitee() {
        for (int i = 0; i < 4; i++) poser(i * 10, 0, Origine.AUTO);
        assertEquals(2, libres(plafonds(6, 60), 0, 0));
        assertEquals(0, libres(plafonds(0, 60), 0, 0));
    }

    /* ================================================================ joueurs et veille */

    @Test
    void unJoueurPartiNEstPlusProche() {
        Faux.Joueur j = new Faux.Joueur(monde, 40, 0);
        joueurs.noter(List.of(j.player));
        assertTrue(joueurs.unSeul("world", 0, 0, 48));
        assertFalse(joueurs.unSeul("world", 0, 0, 39));
        j.enLigne = false;
        assertFalse(joueurs.unSeul("world", 0, 0, 48));
        j.enLigne = true;
        j.monde = new Faux.Monde("nether");
        assertFalse(joueurs.unSeul("world", 0, 0, 48));
    }

    @Test
    void uneCreatureSeulePartAuBoutDUneMinute() {
        Creature c = poser(0, 0, Origine.AUTO);
        for (int i = 1; i < Veille.SECONDES_SEULE; i++) assertFalse(Veille.doitPartir(c, false, 0));
        assertTrue(Veille.doitPartir(c, false, 0));
        assertFalse(Veille.doitPartir(c, true, 0));    // quelqu'un revient : le compte repart
        assertFalse(Veille.doitPartir(c, false, 0));
    }

    /** Enfermée dans une cour du village, elle ne trouve pas la sortie : elle part dès que personne ne la voit. */
    @Test
    void uneCreatureCoinceeDansUneZoneInterditeSEnVaHorsDeVue() {
        Faux.Joueur j = new Faux.Joueur(monde, 0, -10);
        Faux.serveur(List.of(monde), List.of(j));
        Reglages reglages = Faux.reglages();
        Regles village = Regles.origine().avecMondes(List.of("world"),
                List.of(new ZoneInterdite("Village", "world", -50, -50, 50, 50)));
        Milieu milieu = new Milieu(() -> reglages, () -> village, registre, joueurs, new Cibles(() -> null, e -> {}),
                new Coups());
        Veille veille = new Veille(registre, joueurs, new Troupe(registre, new MemoireZones(() -> 0.5, 0)),
                () -> reglages, () -> village, () -> 0);
        Faux.Corps corps = new Faux.Corps(monde, 0, 0);
        Creature coincee = new Creature(corps.mob, sanglier, Origine.AUTO, 0, null, 0);
        registre.ajouter(coincee, Case.de("world", 0, 0));
        Creature staff = poser(5, 0, Origine.STAFF), dehors = poser(60, 0, Origine.AUTO);
        for (Creature c : List.of(coincee, staff, dehors)) c.cerveau(new Cerveau(c, milieu));

        for (int i = 0; i < 100; i++) veille.passer(i);
        assertEquals(3, registre.toutes().size());   // un joueur la regarde
        j.z = 45;                                    // il s'éloigne, dos à elle
        corps.enLaisse = true;
        veille.passer(100);
        assertEquals(3, registre.toutes().size());
        corps.enLaisse = false;
        veille.passer(101);
        assertNull(registre.trouver(coincee.id()));
        assertFalse(corps.valide);
        for (int i = 0; i < 100; i++) veille.passer(i);
        assertEquals(2, registre.toutes().size());   // celle du staff est là où il l'a voulue
    }

    @Test
    void uneCreatureDuStaffPartASonHeureEtPasAvant() {
        Creature c = new Creature(new Faux.Corps(monde, 0, 0).mob, sanglier, Origine.STAFF, 5000, null, 0);
        for (int i = 0; i < 200; i++) assertFalse(Veille.doitPartir(c, false, 4999));
        assertTrue(Veille.doitPartir(c, true, 5000));
    }
}

package com.reborn.shinobicreatures.ia;

import com.reborn.shinobicore.api.etat.Cadre;
import com.reborn.shinobicore.api.etat.Vital;
import com.reborn.shinobicreatures.Faux;
import com.reborn.shinobicreatures.Reglages;
import com.reborn.shinobicreatures.espece.Espece;
import com.reborn.shinobicreatures.monde.Case;
import com.reborn.shinobicreatures.monde.Creature;
import com.reborn.shinobicreatures.monde.Joueurs;
import com.reborn.shinobicreatures.monde.Origine;
import com.reborn.shinobicreatures.monde.Registre;
import com.reborn.shinobicreatures.regles.Regles;
import com.reborn.shinobicreatures.regles.ZoneInterdite;
import com.reborn.shinobicreatures.reseau.Action;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le comportement, tick par tick, sans serveur. */
class CerveauTest {

    private final Faux.Monde monde = new Faux.Monde("world");
    private final Faux.Joueur joueur = new Faux.Joueur(monde, 10, 0);
    private final Faux.Etats etats = new Faux.Etats();
    private final Registre registre = new Registre();
    private final Joueurs joueurs = new Joueurs();
    private final Reglages reglages = Faux.reglages();
    private boolean refuse;
    private Regles regles = Regles.origine();
    private final Milieu milieu = new Milieu(() -> reglages, () -> regles, registre, joueurs,
            new Cibles(() -> etats.service, e -> { if (refuse) e.setCancelled(true); }), new Coups());
    private final List<Faux.Corps> corps = new ArrayList<>();
    private final List<Creature> creatures = new ArrayList<>();
    private int tick = 100;

    private Creature poser(Espece e, double x, double z) { return poser(e, x, z, Origine.AUTO); }

    private Creature poser(Espece e, double x, double z, Origine origine) {
        Faux.Corps m = new Faux.Corps(monde, x, z);
        Creature c = new Creature(m.mob, e, origine, 0, null, 0);
        c.cerveau(new Cerveau(c, milieu));
        registre.ajouter(c, Case.de("world", x, z));
        reveiller(c);
        corps.add(m);
        creatures.add(c);
        return c;
    }

    /** En jeu, c'est la veille qui le fait, une fois par seconde. */
    private static void reveiller(Creature c) {
        try {
            var m = Creature.class.getDeclaredMethod("eveillee", boolean.class);
            m.setAccessible(true);
            m.invoke(c, true);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private void tick() {
        tick++;
        joueurs.noter(joueur.enLigne ? List.of(joueur.player) : List.of());
        for (Creature c : creatures) c.cerveau().tick(tick);
        corps.forEach(Faux.Corps::avancer);
    }

    private void jusqua(int max, BooleanSupplier fini) {
        for (int i = 0; i < max; i++) {
            if (fini.getAsBoolean()) return;
            tick();
        }
        assertTrue(fini.getAsBoolean(), "toujours pas au bout de " + max + " ticks");
    }

    /* ================================================================ avertir, chasser, mordre */

    @Test
    void leLoupGrogneDAbordPuisAttaque() {
        Creature loup = poser(Faux.espece("loup_blanc", "type: bond", "type: aucune"), 0, 0);
        jusqua(20, () -> loup.action() == Action.AVERTIT);
        int debut = tick;
        assertEquals(joueur.player, corps.getFirst().cible);
        jusqua(60, () -> loup.cerveau().etat() == Cerveau.Etat.CHASSE);
        assertEquals(48, tick - debut);
        assertEquals(300, joueur.vie);
        jusqua(20, () -> corps.getFirst().poursuit == joueur.player);
        joueur.x = 1.5;
        jusqua(10, () -> loup.action() == Action.ATTAQUE);
        jusqua(20, () -> joueur.vie < 300);
        assertEquals(294, joueur.vie);
        jusqua(20, () -> loup.action() == Action.RIEN);
        for (int i = 0; i < 15; i++) tick();
        assertEquals(294, joueur.vie);   // il attend sa recharge : 40 ticks entre deux coups
    }

    @Test
    void leLoupNeVoitPasATraversUnMur() {
        Creature loup = poser(Faux.espece("loup_blanc"), 0, 0);
        corps.getFirst().voit = false;
        for (int i = 0; i < 100; i++) tick();
        assertNull(loup.cerveau().cible());
    }

    @Test
    void reculerPendantLAvertissementSuffit() {
        Creature loup = poser(Faux.espece("loup_blanc"), 0, 0);
        jusqua(20, () -> loup.action() == Action.AVERTIT);
        joueur.x = 30;
        tick();
        assertEquals(Action.RIEN, loup.action());
        assertNull(loup.cerveau().cible());
        assertNull(corps.getFirst().cible);
    }

    @Test
    void frapperUnLoupQuiGrogneLeLance() {
        Creature loup = poser(Faux.espece("loup_blanc"), 0, 0);
        jusqua(20, () -> loup.action() == Action.AVERTIT);
        loup.cerveau().blessee(joueur.player, tick);
        assertEquals(Cerveau.Etat.CHASSE, loup.cerveau().etat());
    }

    @Test
    void leSanglierNeFaitRienTantQuOnNeLeFrappePas() {
        Creature s = poser(Faux.espece("sanglier"), 0, 0);
        joueur.x = 2;
        for (int i = 0; i < 200; i++) tick();
        assertNull(s.cerveau().cible());
        s.cerveau().blessee(joueur.player, tick);
        assertEquals(joueur.player, s.cerveau().cible());
        jusqua(60, () -> joueur.vie < 300);
        assertEquals(292, joueur.vie);
    }

    @Test
    void unPassifFuitEtNeFrappeJamais() {
        Creature s = poser(Faux.espece("sanglier", "caractere: neutre", "caractere: passif"), 0, 0);
        joueur.x = 2;
        s.cerveau().blessee(joueur.player, tick);
        assertEquals(Cerveau.Etat.FUITE, s.cerveau().etat());
        assertTrue(corps.getFirst().but.getX() < 0, "il fuit vers le joueur");
        for (int i = 0; i < 260; i++) tick();
        assertEquals(300, joueur.vie);
        assertEquals(Cerveau.Etat.CALME, s.cerveau().etat());
    }

    @Test
    void laMeuteVientAider() {
        Espece e = Faux.espece("loup_blanc", "detection: 16", "detection: 0");
        Creature frappe = poser(e, 0, 0), proche = poser(e, 10, 5), loin = poser(e, 0, 40);
        Creature sanglier = poser(Faux.espece("sanglier"), 3, 3);
        frappe.cerveau().blessee(joueur.player, tick);
        assertEquals(joueur.player, frappe.cerveau().cible());
        assertEquals(joueur.player, proche.cerveau().cible());
        assertNull(loin.cerveau().cible());
        assertNull(sanglier.cerveau().cible());
    }

    @Test
    void ilAbandonneTropLoin() {
        Creature s = poser(Faux.espece("sanglier"), 0, 0);
        s.cerveau().blessee(joueur.player, tick);
        joueur.x = 25;
        tick();
        assertNull(s.cerveau().cible());
        assertEquals(Cerveau.Etat.CALME, s.cerveau().etat());
    }

    /** Perché ou derrière une rivière : ses charges ratées ne relancent pas le compteur. */
    @Test
    void ilSeLasseDUnJoueurHorsDAtteinte() {
        Creature s = poser(Faux.espece("sanglier"), 0, 0);
        joueur.y = 66.5;
        s.cerveau().blessee(joueur.player, tick);
        int debut = tick;
        jusqua(500, () -> s.cerveau().cible() == null);
        assertTrue(tick - debut >= 400, "trop vite : " + (tick - debut));
        assertEquals(300, joueur.vie);
        assertEquals(Cerveau.Etat.CALME, s.cerveau().etat());
    }

    /* ================================================================ chemins */

    @Test
    void unJoueurImmobileNeFaitChercherQuUnChemin() {
        Creature s = poser(Faux.espece("sanglier", "type: charge", "type: aucune"), 0, 0);
        s.cerveau().blessee(joueur.player, tick);
        for (int i = 0; i < 200; i++) tick();
        assertEquals(1, corps.getFirst().recherches);
        joueur.x = 8;
        jusqua(10, () -> corps.getFirst().recherches == 2);
    }

    /** Perché et remuant : sans cette pause, une meute chercherait en vain toutes les demi-secondes. */
    @Test
    void sansCheminElleEspaceSesRecherches() {
        Creature s = poser(Faux.espece("sanglier", "type: charge", "type: aucune"), 0, 0);
        corps.getFirst().mene = false;
        joueur.y = 70;
        s.cerveau().blessee(joueur.player, tick);
        for (int i = 0; i < 200; i++) {
            joueur.x = i % 20 < 10 ? 10 : 7;
            if (i % 5 == 0) corps.getFirst().chemin = false;   // arrivée au pied du mur
            tick();
        }
        int n = corps.getFirst().recherches;
        assertTrue(n >= 4 && n <= 5, n + " recherches en 200 ticks");
    }

    /** Un joueur contre un mur ou en plein saut : le chemin finit à côté, ce qui suffit pour frapper. */
    @Test
    void unCheminQuiFinitACoteNeLaPlantePas() {
        Creature s = poser(Faux.espece("sanglier", "type: charge", "type: aucune"), 0, 0);
        Faux.Corps m = corps.getFirst();
        m.mene = false;
        m.fin = new Location(monde.world, 9, 64, 0);
        s.cerveau().blessee(joueur.player, tick);
        jusqua(10, () -> m.recherches == 1);
        joueur.x = 8;
        jusqua(10, () -> m.recherches == 2);
    }

    /** Le jeu refuse de chercher un chemin en l'air : elle réessaie au tour suivant, pas deux secondes plus tard. */
    @Test
    void enLAirElleAttendSonTourSansEtrePunie() {
        Creature s = poser(Faux.espece("sanglier", "type: charge", "type: aucune"), 0, 0);
        Faux.Corps m = corps.getFirst();
        m.auSol = false;
        s.cerveau().blessee(joueur.player, tick);
        for (int i = 0; i < 10; i++) tick();
        assertEquals(0, m.recherches);
        m.auSol = true;
        jusqua(10, () -> m.recherches == 1);
    }

    @Test
    void uneMeuteQuiLacheNePartPasDUnSeulCoup() {
        Espece e = Faux.espece("loup_blanc", "type: bond", "type: aucune");
        for (int i = 0; i < 10; i++) poser(e, 4, i - 5);   // assez près pour devoir s'éloigner
        jusqua(80, () -> creatures.stream().allMatch(c -> c.cerveau().etat() == Cerveau.Etat.CHASSE));
        for (int i = 0; i < 20; i++) tick();
        int avant = corps.stream().mapToInt(c -> c.recherches).sum();
        etats.vital = Vital.INCONSCIENT;
        int pire = 0;
        for (int i = 0; i < 15; i++) {
            tick();
            int n = corps.stream().mapToInt(c -> c.recherches).sum();
            pire = Math.max(pire, n - avant);
            avant = n;
        }
        assertTrue(creatures.stream().allMatch(c -> c.cerveau().etat() == Cerveau.Etat.FUITE));
        assertEquals(1, pire);
    }

    /** La portée passe à travers une porte fermée ; le coup, non. */
    @Test
    void unePorteFermeePendantLeCoupProtege() {
        Creature s = poser(Faux.espece("sanglier", "type: charge", "type: aucune"), 0, 0);
        joueur.x = 1.5;
        s.cerveau().blessee(joueur.player, tick);
        jusqua(10, () -> s.action() == Action.ATTAQUE);
        corps.getFirst().voit = false;
        for (int i = 0; i < 60; i++) tick();
        assertEquals(300, joueur.vie);
    }

    /* ================================================================ cible interdite */

    @Test
    void unAutrePluginRefuseLaCible() {
        refuse = true;
        Creature loup = poser(Faux.espece("loup_blanc"), 0, 0);
        for (int i = 0; i < 100; i++) tick();
        assertNull(loup.cerveau().cible());
        assertEquals(Action.RIEN, loup.action());
        assertNull(corps.getFirst().cible);
    }

    @Test
    void joueurATerreLeLoupSEloigneEtLaisseToutLeMondeHuitSecondes() {
        Creature loup = poser(Faux.espece("loup_blanc", "type: bond", "type: aucune"), 0, 0);
        jusqua(80, () -> loup.cerveau().etat() == Cerveau.Etat.CHASSE);
        etats.vital = Vital.INCONSCIENT;
        jusqua(5, () -> loup.cerveau().cible() == null);
        int fin = tick;
        assertEquals(Cerveau.Etat.FUITE, loup.cerveau().etat());
        assertEquals(Action.RIEN, loup.action());
        assertNull(corps.getFirst().cible);
        jusqua(10, () -> corps.getFirst().but != null);
        assertTrue(corps.getFirst().but.getX() < 0);
        etats.vital = Vital.VALIDE;   // relevé tout de suite : la trêve tient quand même
        loup.cerveau().blessee(joueur.player, tick);
        while (tick < fin + Cerveau.TREVE - 1) {
            tick();
            assertNull(loup.cerveau().cible(), "vise après " + (tick - fin) + " ticks");
        }
        jusqua(30, () -> loup.cerveau().cible() != null);
        assertEquals(300, joueur.vie);
    }

    @Test
    void leCoupDejaPartiNeTombePasSurUnJoueurQuiVientDeTomber() {
        Creature s = poser(Faux.espece("sanglier"), 0, 0);
        joueur.x = 1.5;
        s.cerveau().blessee(joueur.player, tick);
        jusqua(5, () -> s.action() == Action.ATTAQUE);
        for (int i = 0; i < 7; i++) tick();
        etats.cadre = Cadre.DUEL;
        for (int i = 0; i < 40; i++) tick();
        assertEquals(300, joueur.vie);
        assertNull(s.cerveau().cible());
    }

    /* ================================================================ zone interdite */

    private void interdire(int x1, int x2) {
        regles = regles.avecMondes(List.of("world"), List.of(new ZoneInterdite("Village", "world", x1, -50, x2, 50)));
    }

    @Test
    void unJoueurAuVillageNEstPasVise() {
        interdire(8, 100);
        Creature loup = poser(Faux.espece("loup_blanc"), 0, 0);
        for (int i = 0; i < 100; i++) tick();
        assertNull(loup.cerveau().cible());
        joueur.x = 7;
        jusqua(20, () -> loup.cerveau().cible() == joueur.player);
    }

    @Test
    void laChasseSArreteALEntreeDuVillage() {
        interdire(12, 100);
        Creature loup = poser(Faux.espece("loup_blanc", "type: bond", "type: aucune"), 0, 0);
        jusqua(80, () -> loup.cerveau().etat() == Cerveau.Etat.CHASSE);
        joueur.x = 12;
        tick();
        assertNull(loup.cerveau().cible());
        assertNull(corps.getFirst().cible);
        assertEquals(Cerveau.Etat.CALME, loup.cerveau().etat());
        for (int i = 0; i < 200; i++) tick();
        assertNull(loup.cerveau().cible());
    }

    /** Emportée par sa charge, ou zone tracée autour d'elle : elle n'attaque plus personne et cherche la sortie. */
    @Test
    void dansLeVillageElleNAttaquePlusEtEnSort() {
        Creature loup = poser(Faux.espece("loup_blanc"), 0, 0);
        jusqua(80, () -> loup.cerveau().etat() == Cerveau.Etat.CHASSE);
        interdire(-3, 5);
        joueur.x = 6;   // lui est dehors
        jusqua(60, () -> corps.getFirst().but != null);
        assertNull(loup.cerveau().cible());
        assertEquals(-4, corps.getFirst().but.getX(), 1e-9);   // le bord le plus proche
        assertEquals(0, corps.getFirst().but.getZ(), 1e-9);
        loup.cerveau().blessee(joueur.player, tick);           // frappée, elle s'éloigne au lieu de mordre
        assertEquals(Cerveau.Etat.FUITE, loup.cerveau().etat());
        for (int i = 0; i < 100; i++) tick();
        assertNull(loup.cerveau().cible());
        assertEquals(300, joueur.vie);
        corps.getFirst().x = -6;   // sortie : elle reprend sa vie
        joueur.x = -8;
        jusqua(400, () -> loup.cerveau().cible() == joueur.player);
    }

    @Test
    void laChargeSArreteAuBordDuVillage() {
        Creature s = enCharge();
        tick();
        double x = corps.getFirst().x;
        interdire((int) Math.ceil(x) + 1, 100);
        jusqua(4, () -> s.action() == Action.RIEN);
        assertNull(s.cerveau().cible());
        for (int i = 0; i < 40; i++) tick();
        assertEquals(300, joueur.vie);
        assertNull(joueur.projection);
    }

    @Test
    void frappeeDepuisLeVillageElleSEloigne() {
        interdire(8, 100);
        Creature s = poser(Faux.espece("sanglier"), 0, 0);
        s.cerveau().blessee(joueur.player, tick);
        assertNull(s.cerveau().cible());
        assertEquals(Cerveau.Etat.FUITE, s.cerveau().etat());
        assertTrue(corps.getFirst().but.getX() < 0);
    }

    @Test
    void uneCreatureDuStaffChasseMemeAuVillage() {
        interdire(-100, 100);
        Creature loup = poser(Faux.espece("loup_blanc"), 0, 0, Origine.STAFF);
        joueur.x = 7;
        jusqua(20, () -> loup.cerveau().cible() == joueur.player);
        jusqua(200, () -> joueur.vie < 300);
    }

    /* ================================================================ charge */

    private Creature enCharge() {
        Creature s = poser(Faux.espece("sanglier"), 0, 0);
        s.cerveau().blessee(joueur.player, tick);
        jusqua(120, () -> s.action() == Action.PREPARE);
        int debut = tick;
        jusqua(30, () -> s.action() == Action.CHARGE);
        assertEquals(20, tick - debut);
        return s;
    }

    @Test
    void laChargeToucheEtProjette() {
        Creature s = enCharge();
        jusqua(30, () -> s.action() == Action.RIEN);
        assertEquals(285, joueur.vie);
        assertNotNull(joueur.projection);
        assertTrue(joueur.projection.getX() > 1 && joueur.projection.getY() > 0.5);
    }

    /** ShinobiCore met à terre pendant l'événement du coup : un corps à terre ne s'envole pas. */
    @Test
    void laChargeNeProjettePasUnJoueurQuElleMetATerre() {
        Creature s = enCharge();
        joueur.quandFrappe = () -> etats.vital = Vital.INCONSCIENT;
        jusqua(30, () -> joueur.vie < 300);
        assertNull(joueur.projection);
        jusqua(5, () -> s.cerveau().cible() == null);
        assertNull(joueur.projection);
    }

    @Test
    void unPasDeCoteEviteLaCharge() {
        Creature s = enCharge();
        joueur.z = 4;
        jusqua(31, () -> s.action() == Action.RIEN);
        assertEquals(300, joueur.vie);
        assertTrue(corps.getFirst().x > 15, "elle va tout droit : " + corps.getFirst().x);
    }

    /** Dans le code reçu, un commentaire avalait ce contrôle : la charge continuait vers un joueur parti. */
    @Test
    void laChargeSArreteQuandLaCiblePart() {
        List<Runnable> departs = List.of(() -> joueur.enLigne = false, () -> joueur.monde = new Faux.Monde("nether"),
                () -> joueur.mort = true, () -> etats.vital = Vital.A_TERRE, () -> etats.cadre = Cadre.DUEL,
                () -> etats.ciblable = false);
        for (Runnable depart : departs) {
            corps.clear();
            creatures.clear();
            Creature s = enCharge();
            depart.run();
            jusqua(4, () -> s.action() == Action.RIEN);
            assertNull(s.cerveau().cible());
            assertEquals(300, joueur.vie);
            joueur.enLigne = true;
            joueur.monde = monde;
            joueur.mort = false;
            etats.vital = Vital.VALIDE;
            etats.cadre = Cadre.MONDE;
            etats.ciblable = true;
            for (int i = 0; i < 5; i++) tick();   // la réponse gardée en mémoire expire
        }
    }

    @Test
    void unMurLaSonne() {
        monde.mur(5, 64, 0);
        monde.mur(5, 65, 0);
        Creature s = enCharge();
        jusqua(20, () -> s.action() == Action.ETOURDIE);
        int debut = tick;
        assertTrue(corps.getFirst().x < 5);
        jusqua(60, () -> s.action() != Action.ETOURDIE);
        assertEquals(40, tick - debut);
        assertEquals(300, joueur.vie);
    }

    @Test
    void ellesArreteAuBordDeLEau() {
        for (int z = -1; z <= 1; z++) for (int x = 5; x < 8; x++) monde.liquides.add(x + ",63," + z);
        Creature s = enCharge();
        jusqua(20, () -> s.action() == Action.RIEN);
        assertTrue(corps.getFirst().x < 5);
        assertEquals(300, joueur.vie);
    }

    /* ================================================================ bond */

    private Creature enBond() {
        Creature loup = poser(Faux.espece("loup_blanc"), 0, 0);
        joueur.x = 7;
        loup.cerveau().blessee(joueur.player, tick);
        jusqua(120, () -> loup.action() == Action.BONDIT);
        return loup;
    }

    @Test
    void leBondMordUneSeuleFois() {
        Creature loup = enBond();
        jusqua(30, () -> loup.action() == Action.RIEN);
        assertEquals(290, joueur.vie);
    }

    @Test
    void leBondSArreteQuandLaCibleTombe() {
        Creature loup = enBond();
        etats.vital = Vital.A_TERRE;
        jusqua(5, () -> loup.action() == Action.RIEN);
        for (int i = 0; i < 30; i++) tick();
        assertEquals(300, joueur.vie);
        assertNull(loup.cerveau().cible());
    }

    /* ================================================================ étourdissement */

    @Test
    void etourdieParRebornCombatElleNeFaitPlusRien() {
        Creature s = enCharge();
        corps.getFirst().aware = false;
        tick();
        assertEquals(Action.ETOURDIE, s.action());
        corps.getFirst().vitesse.zero();
        s.cerveau().blessee(joueur.player, tick);
        joueur.x = corps.getFirst().x + 1;
        for (int i = 0; i < 50; i++) tick();
        assertEquals(300, joueur.vie);
        assertEquals(Action.ETOURDIE, s.action());
        corps.getFirst().aware = true;
        tick();
        assertFalse(s.action() == Action.ETOURDIE);
        jusqua(60, () -> joueur.vie < 300);   // et elle repart
    }

    @Test
    void endormieElleOublieTout() {
        Creature s = enCharge();
        s.cerveau().endormir(tick);
        assertNull(s.cerveau().cible());
        assertNull(corps.getFirst().cible);
        assertEquals(Action.RIEN, s.action());
        assertEquals(Cerveau.Etat.CALME, s.cerveau().etat());
    }
}

package com.reborn.shinobicore.emplacement;

import com.reborn.shinobicore.emplacement.EmplacementsRegles.Case;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Etat;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Rang;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Resultat;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static com.reborn.shinobicore.emplacement.EmplacementsRegles.Rang.A;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.Rang.B;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.Rang.C;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.Rang.D;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.Rang.S;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.attente;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.cases;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.duree;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.echanger;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.lignes;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.nombreValide;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.perdue;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.poser;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.poserStaff;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.rangDeduit;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.refusLancer;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.sansSignes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Les règles des emplacements de techniques (docs/gameplay/EMPLACEMENTS_TECHNIQUES.md §2). */
class EmplacementsReglesTest {

    private static final Map<Rang, Integer> LIVRE = Map.of(D, 2, C, 2, B, 2, A, 1, S, 1);
    private static final long JOUR = 86_400_000L, SEMAINE = 7 * JOUR, MAINTENANT = 1_800_000_000_000L;
    private static final Predicate<Case> AUCUNE_PERDUE = c -> false;

    private static Etat etat(int jetons, long changeeLe, String... lignes) {
        return new Etat(cases(List.of(lignes), LIVRE), jetons, changeeLe);
    }

    private static List<String> apres(Resultat r) { return lignes(r.etat().cases()); }

    /* ---------------------------------------------------------------- rangs */

    @Test
    void rangDeduit_natureParLigne_styleParPoints() {
        assertEquals(List.of(D, C, B, B, B), List.of(rangDeduit(true, 0, 0), rangDeduit(true, 1, 0), rangDeduit(true, 2, 0),
                rangDeduit(true, 3, 0), rangDeduit(true, 9, 9)));
        assertEquals(List.of(D, C, B, A, S, S), List.of(rangDeduit(false, 3, 0), rangDeduit(false, 0, 1), rangDeduit(false, 0, 2),
                rangDeduit(false, 0, 3), rangDeduit(false, 0, 4), rangDeduit(false, 0, 12)));
        assertEquals(D, rangDeduit(true, -1, 5));
        assertEquals(D, rangDeduit(false, 5, -1));
    }

    @Test
    void rang_seLitCasseLibre_etRienDAutre() {
        assertEquals(S, Rang.lire(" s "));
        assertNull(Rang.lire("E"));
        assertNull(Rang.lire("HIDEN"));
        assertNull(Rang.lire(""));
        assertNull(Rang.lire(null));
    }

    /* ---------------------------------------------------------------- cases */

    @Test
    void personnageNeuf_huitCasesVidesDansLOrdreDesRangs() {
        assertEquals(List.of("D", "D", "C", "C", "B", "B", "A", "S"), lignes(cases(List.of(), LIVRE)));
    }

    @Test
    void casesRangees_relisesALIdentique_ordreDesTouchesCompris() {
        List<String> l = List.of("S:katon_soleil", "D", "C:katon_boule", "B", "D:katon_souffle", "A", "C", "B:jambes_xxxy");
        assertEquals(l, lignes(cases(l, LIVRE)));
    }

    @Test
    void identifiantInconnu_jamaisEfface() {
        assertEquals("D:technique_retiree_du_jeu", lignes(cases(List.of("D:technique_retiree_du_jeu"), LIVRE)).getFirst());
    }

    @Test
    void moinsDePlacesPourUnRang_lesPremieresRestentALeurTouche() {
        List<String> l = List.of("D:a", "D:b", "C:c", "C", "B:d", "B:e", "A:f", "S:g");
        // un D de moins, un S de plus : b sort, sa touche prend le nouveau S
        assertEquals(List.of("D:a", "S", "C:c", "C", "B:d", "B:e", "A:f", "S:g"),
                lignes(cases(l, Map.of(D, 1, C, 2, B, 2, A, 1, S, 2))));
        assertEquals(l, lignes(cases(l, LIVRE)), "les lignes rangées n'ont pas bougé : revenir aux réglages rend tout");
    }

    @Test
    void placeQuiManque_laCaseVidePartAvantLaTechniquePosee() {
        assertEquals(List.of("C", "D:a"), lignes(cases(List.of("D", "D:a"), Map.of(D, 1, C, 1))));
    }

    @Test
    void moinsDeHuitEmplacements_uneTechniqueTropLoinRevientDansUneToucheLibre() {
        assertEquals(List.of("D:a", "S:g", "C"),
                lignes(cases(List.of("D:a", "D", "C", "C", "B", "B", "A", "S:g"), Map.of(D, 1, C, 1, S, 1))));
    }

    @Test
    void fichierRetouche_doublonsEtLignesIllisibles() {
        assertEquals(List.of("D:a", "D", "C", "C", "B", "B", "A", "S"),
                lignes(cases(List.of("D:a", "D:a", "Z:x", "", "B: "), LIVRE)));
    }

    @Test
    void nombreDEmplacements_deUnAHuit() {
        assertTrue(nombreValide(LIVRE));
        assertTrue(nombreValide(Map.of(S, 1)));
        assertFalse(nombreValide(Map.of(D, 3, C, 2, B, 2, A, 1, S, 1)), "neuf");
        assertFalse(nombreValide(Map.of()), "aucun");
        assertFalse(nombreValide(Map.of(D, 9, C, -1)), "négatif");
        assertFalse(nombreValide(Map.of(D, Integer.MAX_VALUE, C, Integer.MAX_VALUE)), "débordement");
    }

    /* ---------------------------------------------------------------- description */

    @Test
    void description_sansLesSignesDuMoteur() {
        assertEquals("Un mur monte.", sansSignes("Trois signes (Tigre, Bœuf, Coq), puis un mur monte."));
        assertEquals("Le bras levé. Une pierre tombe.", sansSignes("Cinq signes, le bras levé. Une pierre tombe."));
        assertEquals("Un vent se lève, puis retombe.", sansSignes("Trois signes (Rat, Chien). Un vent se lève, puis retombe."));
        assertEquals("Élan, puis un trait (12 blocs).", sansSignes("Six signes des mains (Rat, Coq) très vite, élan, puis un trait (12 blocs)."));
        assertEquals("Grand souffle, un trait file.", sansSignes("Grand souffle, trois signes (Rat, Coq), puis un trait file."));
        assertEquals("Grand souffle. Un trait file.", sansSignes("Grand souffle, trois signes. Un trait file."));
        assertEquals("Un trait file.", sansSignes("Un trait file. Trois signes (Rat, Coq)."));
        assertEquals("", sansSignes("Trois signes (Rat, Coq)."));
        assertEquals("", sansSignes(null));
        for (String s : List.of("Coude, genou, puis coup de pied (3 blocs).", "Désigne une cible, puis la frappe.", "Il s'assigne un rival.")) {
            assertEquals(s, sansSignes(s));
        }
    }

    /* ---------------------------------------------------------------- technique perdue */

    @Test
    void perdue_oublieeRetireeOuDUnAutreRang() {
        Case c = new Case(C, "katon_boule");
        assertFalse(perdue(c, C, true, true));
        assertTrue(perdue(c, C, true, false), "oubliée");
        assertTrue(perdue(c, null, false, true), "retirée du jeu");
        assertTrue(perdue(c, B, true, true), "autre rang");
        assertFalse(perdue(new Case(C, null), null, false, false), "une case vide n'a rien à perdre");
    }

    @Test
    void arbreRemisAZero_uneTechniqueDeStyleGardeSonPrix() {
        Etat e = etat(0, 0, "D:katana_iai");
        Predicate<Case> perdue = c -> perdue(c, D, false, false);
        assertFalse(perdue.test(e.cases().getFirst()));
        assertFalse(poser(e, 0, "x", D, true, perdue, true, MAINTENANT, SEMAINE).ok(), "sans jeton");
        assertTrue(poser(etat(1, 0, "D:katana_iai"), 0, "x", D, true, perdue, true, MAINTENANT, SEMAINE).paye());
        assertTrue(perdue(e.cases().getFirst(), null, false, false), "style fermé sur le serveur : elle n'y peut rien");
    }

    @Test
    void lancer_seulementUneTechniqueConnueEtPoseeAuBonRang() {
        List<Case> l = cases(List.of("D:a", "D", "C:b"), LIVRE);
        assertNull(refusLancer(l, "a", D, true));
        assertEquals("Cette technique n'est pas dans tes emplacements.", refusLancer(l, "x", D, true));
        assertEquals("Tu ne connais pas cette technique.", refusLancer(l, "a", D, false));
        assertEquals("Cette technique n'est pas disponible.", refusLancer(l, "a", null, false));
        assertEquals("Cette technique a changé de rang : remplace-la dans ta fiche.", refusLancer(l, "b", B, true));
    }

    /* ---------------------------------------------------------------- poser */

    @Test
    void caseVide_gratuitMemeSansJetonNiDelai() {
        Resultat r = poser(etat(0, MAINTENANT), 1, "x", D, true, AUCUNE_PERDUE, false, MAINTENANT, SEMAINE);
        assertTrue(r.ok());
        assertFalse(r.paye());
        assertEquals("D:x", apres(r).get(1));
        assertEquals(0, r.etat().jetons());
        assertEquals(MAINTENANT, r.etat().changeeLe());
    }

    @Test
    void casePrise_unJetonEtLaDateChangentAvecLaTechnique() {
        Etat e = etat(2, 0, "D:a");
        assertFalse(poser(e, 0, "x", D, true, AUCUNE_PERDUE, false, MAINTENANT, SEMAINE).ok(), "pas confirmé");
        Resultat r = poser(e, 0, "x", D, true, AUCUNE_PERDUE, true, MAINTENANT, SEMAINE);
        assertTrue(r.paye());
        assertEquals("D:x", apres(r).getFirst());
        assertEquals(1, r.etat().jetons());
        assertEquals(MAINTENANT, r.etat().changeeLe());
        assertEquals("Technique changée. Prochain changement dans 7 jours.", r.texte());
    }

    @Test
    void casePrise_refusSansJeton_ouAvantLeDelai() {
        assertFalse(poser(etat(0, 0, "D:a"), 0, "x", D, true, AUCUNE_PERDUE, true, MAINTENANT, SEMAINE).ok());
        Etat recent = etat(3, MAINTENANT - 2 * JOUR, "D:a");
        Resultat r = poser(recent, 0, "x", D, true, AUCUNE_PERDUE, true, MAINTENANT, SEMAINE);
        assertFalse(r.ok());
        assertEquals("Prochain changement dans 5 jours.", r.texte());
        assertTrue(poser(recent, 0, "x", D, true, AUCUNE_PERDUE, true, MAINTENANT + 5 * JOUR, SEMAINE).ok(), "délai écoulé");
        assertTrue(poser(recent, 0, "x", D, true, AUCUNE_PERDUE, true, MAINTENANT, 0).ok(), "délai à zéro");
    }

    @Test
    void techniquePerdue_remplaceeSansJetonNiDelai() {
        Resultat r = poser(etat(0, MAINTENANT, "D:a"), 0, "x", D, true, c -> "a".equals(c.id()), false, MAINTENANT, SEMAINE);
        assertTrue(r.ok());
        assertFalse(r.paye());
        assertEquals("D:x", apres(r).getFirst());
    }

    @Test
    void refus_caseAbsente_inconnue_mauvaisRang_dejaPosee() {
        Etat e = etat(1, 0, "D:a");
        assertFalse(poser(e, -1, "x", D, true, AUCUNE_PERDUE, true, MAINTENANT, SEMAINE).ok());
        assertFalse(poser(e, 8, "x", D, true, AUCUNE_PERDUE, true, MAINTENANT, SEMAINE).ok());
        assertFalse(poser(e, 1, "x", D, false, AUCUNE_PERDUE, true, MAINTENANT, SEMAINE).ok());
        assertEquals("Emplacement de rang D, technique de rang S.",
                poser(e, 1, "x", S, true, AUCUNE_PERDUE, true, MAINTENANT, SEMAINE).texte());
        assertEquals("Déjà posée, touche 1.", poser(e, 1, "a", D, true, AUCUNE_PERDUE, true, MAINTENANT, SEMAINE).texte());
        assertFalse(poser(e, 0, "a", D, true, AUCUNE_PERDUE, true, MAINTENANT, SEMAINE).ok(), "jamais un jeton pour rien");
    }

    @Test
    void techniqueChangeeDeRang_quitteSonAncienneCase() {
        // « a » était de rang D, elle est de rang C : la poser en C libère la case D
        Resultat r = poser(etat(0, 0, "D:a"), 2, "a", C, true, c -> c.rang() == D && "a".equals(c.id()), false, MAINTENANT, SEMAINE);
        assertEquals(List.of("D", "D", "C:a", "C", "B", "B", "A", "S"), apres(r));
    }

    /* ---------------------------------------------------------------- staff, échange */

    @Test
    void staff_poseEtVide_sansJetonNiDelai() {
        Etat e = etat(0, MAINTENANT, "D:a", "D:b");
        Resultat r = poserStaff(e, 0, "b", D);
        assertEquals(List.of("D:b", "D"), apres(r).subList(0, 2), "une technique ne prend qu'un emplacement");
        assertEquals("D", apres(poserStaff(e, 0, null, null)).getFirst());
        assertFalse(poserStaff(e, 7, "x", D).ok(), "le rang compte aussi pour le staff");
        assertFalse(poserStaff(e, -1, null, null).ok());
    }

    @Test
    void echange_deuxTouchesRangCompris_gratuit() {
        Resultat r = echanger(etat(0, MAINTENANT, "D:a"), 0, 7);
        assertEquals(List.of("S", "D", "C", "C", "B", "B", "A", "D:a"), apres(r));
        assertFalse(r.paye());
        assertEquals(apres(r), lignes(cases(apres(r), LIVRE)), "relu tel quel ensuite");
        assertFalse(echanger(etat(0, 0), 3, 3).ok());
        assertFalse(echanger(etat(0, 0), 0, 8).ok());
        assertFalse(echanger(etat(0, 0), -1, 2).ok());
    }

    /* ---------------------------------------------------------------- délai, jetons */

    @Test
    void attente_jamaisPlusQueLeDelai() {
        assertEquals(0, attente(0, MAINTENANT, SEMAINE), "jamais changé");
        assertEquals(SEMAINE, attente(MAINTENANT, MAINTENANT, SEMAINE));
        assertEquals(0, attente(MAINTENANT - SEMAINE, MAINTENANT, SEMAINE));
        assertEquals(SEMAINE, attente(MAINTENANT + 400 * JOUR, MAINTENANT, SEMAINE), "horloge du serveur reculée");
    }

    @Test
    void jetons_bornes() {
        assertEquals(3, EmplacementsRegles.jetons(1, 2));
        assertEquals(0, EmplacementsRegles.jetons(1, -5));
        assertEquals(EmplacementsRegles.JETONS_MAX, EmplacementsRegles.jetons(5, Integer.MAX_VALUE));
    }

    @Test
    void duree_lisible() {
        assertEquals("7 jours", duree(SEMAINE));
        assertEquals("1 jour", duree(JOUR));
        assertEquals("3 j 4 h", duree(3 * JOUR + 4 * 3_600_000L));
        assertEquals("5 h 12 min", duree(5 * 3_600_000L + 12 * 60_000L));
        assertEquals("2 h", duree(2 * 3_600_000L));
        assertEquals("1 min", duree(1));
        assertEquals("1 min", duree(0));
    }
}

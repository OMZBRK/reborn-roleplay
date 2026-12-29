package com.reborn.shinobicore.emplacement;

import com.reborn.shinobicore.emplacement.EmplacementsRegles.Case;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Etat;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Places;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Rang;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Resultat;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.sansRetirees;
import static com.reborn.shinobicore.emplacement.EmplacementsRegles.sansSignes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Les règles des emplacements de techniques (docs/gameplay/EMPLACEMENTS_TECHNIQUES.md §2). */
class EmplacementsReglesTest {

    private static final Map<Rang, Integer> REPARTI = Map.of(D, 2, C, 2, B, 2, A, 1, S, 1);
    private static final Places HUIT = new Places(8, Map.of()), PAR_RANG = new Places(0, REPARTI);
    private static final long JOUR = 86_400_000L, SEMAINE = 7 * JOUR, MAINTENANT = 1_800_000_000_000L;
    private static final Predicate<Case> AUCUNE_PERDUE = c -> false;

    private static Etat etat(int jetons, long changeeLe, String... lignes) {
        return new Etat(false, cases(List.of(lignes), REPARTI), jetons, changeeLe);
    }

    /** Huit emplacements libres, ce qui est livré. */
    private static Etat libre(int jetons, long changeeLe, String... lignes) {
        return new Etat(true, HUIT.cases(List.of(lignes)), jetons, changeeLe);
    }

    private static List<String> apres(Resultat r) { return lignes(r.etat().cases()); }

    /* ---------------------------------------------------------------- rangs */

    @Test
    void rangDeduit_natureParLigne_styleParPoints() {
        assertEquals(List.of(D, C, B, A, S, S), List.of(rangDeduit(true, 0, 0), rangDeduit(true, 1, 0), rangDeduit(true, 2, 0),
                rangDeduit(true, 3, 0), rangDeduit(true, 4, 0), rangDeduit(true, 9, 9)));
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

    @Test
    void nature_leKaminariSeReconnaitASonNom_etResteFerme() {
        assertEquals("katon", EmplacementsRegles.nature("katon", "katon_boule"));
        assertNull(EmplacementsRegles.nature(null, "ken_lune"));
        assertNull(EmplacementsRegles.nature(null, null));
        assertEquals("kaminari", EmplacementsRegles.nature(null, "kaminari_sphere"));
        assertTrue(EmplacementsRegles.fermee("kaminari"));
        for (String n : List.of("katon", "suiton", "futon", "doton", "raiton")) assertFalse(EmplacementsRegles.fermee(n), n);
        assertFalse(EmplacementsRegles.fermee(null), "un style se débloque dans son arbre");
    }

    @Test
    void description_coupeeALaFinDUnePhrase() {
        assertEquals("Un. Deux.", EmplacementsRegles.courte("Un. Deux.", 9));
        assertEquals("Un mur. Il tombe !", EmplacementsRegles.courte("Un mur. Il tombe ! Il se relève encore.", 25));
        assertEquals("Un. Deux 1.5 blocs…", EmplacementsRegles.courte("Un. Deux 1.5 blocs de large.", 20), "ni un nombre, ni une phrase trop tôt");
        assertEquals("Une vague qui…", EmplacementsRegles.courte("Une vague qui emporte tout sur son passage", 15));
        assertEquals("aaaaaaaaa…", EmplacementsRegles.courte("a".repeat(30), 10));
        assertEquals("Fin.", EmplacementsRegles.courte("Fin. Suite", 4));
    }

    /* ---------------------------------------------------------------- cases */

    @Test
    void personnageNeuf_huitCasesVidesDansLOrdreDesRangs() {
        assertEquals(List.of("D", "D", "C", "C", "B", "B", "A", "S"), lignes(cases(List.of(), REPARTI)));
    }

    @Test
    void casesRangees_relisesALIdentique_ordreDesTouchesCompris() {
        List<String> l = List.of("S:katon_soleil", "D", "C:katon_boule", "B", "D:katon_souffle", "A", "C", "B:jambes_xxxy");
        assertEquals(l, lignes(cases(l, REPARTI)));
    }

    @Test
    void identifiantInconnu_jamaisEfface() {
        assertEquals("D:technique_retiree_du_jeu", lignes(cases(List.of("D:technique_retiree_du_jeu"), REPARTI)).getFirst());
    }

    @Test
    void moinsDePlacesPourUnRang_lesPremieresRestentALeurTouche() {
        List<String> l = List.of("D:a", "D:b", "C:c", "C", "B:d", "B:e", "A:f", "S:g");
        // un D de moins, un S de plus : b sort, sa touche prend le nouveau S
        assertEquals(List.of("D:a", "S", "C:c", "C", "B:d", "B:e", "A:f", "S:g"),
                lignes(cases(l, Map.of(D, 1, C, 2, B, 2, A, 1, S, 2))));
        assertEquals(l, lignes(cases(l, REPARTI)), "les lignes rangées n'ont pas bougé : revenir aux réglages rend tout");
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
                lignes(cases(List.of("D:a", "D:a", "Z:x", "", "B: "), REPARTI)));
    }

    @Test
    void nombreDEmplacements_deUnAHuit() {
        assertTrue(nombreValide(REPARTI));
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
        assertEquals("Rang A. Une boule de feu file.", sansSignes("Rang A. Six signes (Rat, Coq), puis une boule de feu file."));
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
        assertFalse(perdue(false, c, C, true, true));
        assertTrue(perdue(false, c, C, true, false), "oubliée, ou réservée à un autre clan");
        assertTrue(perdue(false, c, null, false, true), "retirée du jeu");
        assertTrue(perdue(false, c, B, true, true), "autre rang");
        assertFalse(perdue(false, new Case(C, null), null, false, false), "une case vide n'a rien à perdre");
    }

    @Test
    void retirees_caseVideeUneFois_leResteNeBougePas() {
        List<String> l = List.of("D:katon_souffle", "C:poing_phenix", "VIDE", "S:div_ultime", "A", "D:poing_xy", "Z:x");
        List<String> apres = sansRetirees(l, Set.of("katon_souffle"));
        assertEquals(List.of("D:katon_souffle", "C", "VIDE", "S", "A", "D", "Z:x"), apres);
        assertEquals(apres, sansRetirees(apres, Set.of()), "une seule fois");
        assertEquals(List.of("katon_souffle", "", "", "", "", "", "", ""), ids(HUIT.cases(apres)));
        // le serveur tourne encore avec l'ancien combat, qui les donne : rien ne part
        assertEquals(l, sansRetirees(l, EmplacementsRegles.RETIREES));
        // le Suiton refait par le 1.209 : la touche est rendue, la Cataracte reste
        assertEquals(List.of("D", "B", "S:suiton_cataracte"), sansRetirees(
                List.of("D:suiton_balles", "B:suiton_muraille", "S:suiton_cataracte"), Set.of("suiton_cataracte", "suiton_paume")));
        // retirée sans être dans la liste (technique fermée, style coupé) : elle peut revenir
        assertEquals(List.of("D:claw_xy"), sansRetirees(List.of("D:claw_xy"), Set.of()));
    }

    @Test
    void arbreRemisAZero_uneTechniqueDeStyleGardeSonPrix() {
        Etat e = etat(0, 0, "D:katana_iai");
        Predicate<Case> perdue = c -> perdue(false, c, D, false, false);
        assertFalse(perdue.test(e.cases().getFirst()));
        assertFalse(poser(e, 0, "x", D, true, perdue, true, MAINTENANT, SEMAINE).ok(), "sans jeton");
        assertTrue(poser(etat(1, 0, "D:katana_iai"), 0, "x", D, true, perdue, true, MAINTENANT, SEMAINE).paye());
        assertTrue(perdue(false, e.cases().getFirst(), null, false, false), "style fermé sur le serveur : elle n'y peut rien");
    }

    @Test
    void lancer_seulementUneTechniqueConnueEtPoseeAuBonRang() {
        Etat l = etat(0, 0, "D:a", "D", "C:b");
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
        assertEquals(apres(r), lignes(cases(apres(r), REPARTI)), "relu tel quel ensuite");
        assertFalse(echanger(etat(0, 0), 3, 3).ok());
        assertFalse(echanger(etat(0, 0), 0, 8).ok());
        assertFalse(echanger(etat(0, 0), -1, 2).ok());
    }

    /* ---------------------------------------------------------------- emplacements libres */

    private static final List<String> NEUF = Collections.nCopies(8, "VIDE");
    /** Un personnage réglé du temps des 2 D, 2 C, 2 B, 1 A, 1 S. */
    private static final List<String> ANCIEN = List.of("S:katon_soleil", "D", "C:katon_boule", "B", "D:katon_souffle", "A", "C", "B:jambes_xxxy");

    private static List<String> ids(List<Case> cases) { return cases.stream().map(c -> c.vide() ? "" : c.id()).toList(); }

    @Test
    void libre_personnageNeuf_huitCasesVides() {
        assertEquals(NEUF, lignes(HUIT.cases(List.of())));
        assertEquals(3, new Places(3, Map.of()).cases(List.of()).size());
        assertTrue(HUIT.libre());
        assertFalse(PAR_RANG.libre());
    }

    @Test
    void libre_unAncienPersonnageGardeTout_auxMemesTouches() {
        assertEquals(List.of("S:katon_soleil", "VIDE", "C:katon_boule", "VIDE", "D:katon_souffle", "VIDE", "VIDE", "B:jambes_xxxy"),
                lignes(HUIT.cases(ANCIEN)));
        // en poser une ne déplace pas les autres et ne coûte rien
        Resultat r = poser(new Etat(true, HUIT.cases(ANCIEN), 1, 0), 1, "x", S, true, AUCUNE_PERDUE, false, MAINTENANT, 0);
        assertEquals(List.of("S:katon_soleil", "S:x", "C:katon_boule", "VIDE", "D:katon_souffle", "VIDE", "VIDE", "B:jambes_xxxy"), apres(r));
        assertFalse(r.paye());
        assertEquals(1, r.etat().jetons());
        assertEquals(0, r.etat().changeeLe());
    }

    @Test
    void libre_puisRepartition_puisLibre_rienNeBouge() {
        List<String> l = lignes(HUIT.cases(ANCIEN));
        // la répartition d'avant retrouve les mêmes techniques, aux mêmes touches, et les huit rangs d'emplacement
        List<Case> reparti = PAR_RANG.cases(l);
        assertEquals(ids(HUIT.cases(ANCIEN)), ids(reparti));
        assertEquals(List.of(D, D, C, C, B, B, A, S), reparti.stream().map(Case::rang).sorted().toList());
        // même si le personnage a été enregistré entre-temps
        assertEquals(l, lignes(HUIT.cases(lignes(reparti))));
        assertEquals(l, lignes(HUIT.cases(l)));
    }

    @Test
    void libre_puisRepartition_leSurplusDUnRangSortSansEtrePerdu() {
        List<String> l = List.of("S:a", "S:b", "VIDE", "D:c", "VIDE", "S:d", "VIDE", "VIDE");
        assertEquals(List.of("a", "", "", "c", "", "", "", ""), ids(PAR_RANG.cases(l)), "un seul emplacement S");
        assertEquals(l, lignes(HUIT.cases(l)), "les lignes rangées n'ont pas bougé : redevenir libre rend tout");
    }

    @Test
    void libre_moinsDeHuit_doublonsEtLignesIllisibles() {
        Places trois = new Places(3, Map.of());
        assertEquals(List.of("D:a", "S:g", "VIDE"), lignes(trois.cases(List.of("D:a", "D", "C", "C", "B", "B", "A", "S:g"))));
        assertEquals(List.of("D:a", "D:b", "D:c"), lignes(trois.cases(List.of("D:a", "D:b", "D:c", "D:d"))), "plus de place");
        assertEquals(List.of("D:a", "VIDE", "VIDE", "VIDE", "VIDE", "C:b", "VIDE", "VIDE"),
                lignes(HUIT.cases(List.of("D:a", "D:a", "Z:x", "", "B: ", "C:b"))));
    }

    @Test
    void libre_nImporteQuelRangNImporteOu() {
        Etat e = libre(0, 0);
        for (int i = 0; i < 8; i++) {
            Resultat r = poser(e, i, "s" + i, S, true, AUCUNE_PERDUE, false, MAINTENANT, 0);
            assertTrue(r.ok(), r.texte());
            assertFalse(r.paye());
            e = r.etat();
        }
        assertEquals(List.of("S:s0", "S:s1", "S:s2", "S:s3", "S:s4", "S:s5", "S:s6", "S:s7"), lignes(e.cases()));
        assertFalse(poser(e, 8, "x", D, true, AUCUNE_PERDUE, false, MAINTENANT, 0).ok());
    }

    @Test
    void libre_remplacerCouteUnJetonConfirme_sansDelai() {
        Etat e = libre(2, MAINTENANT, "D:a");
        assertEquals("Ce changement coûte un jeton.", poser(e, 0, "x", S, true, AUCUNE_PERDUE, false, MAINTENANT, 0).texte());
        Resultat r = poser(e, 0, "x", S, true, AUCUNE_PERDUE, true, MAINTENANT, 0);
        assertTrue(r.paye());
        assertEquals("S:x", apres(r).getFirst());
        assertEquals("Technique changée.", r.texte(), "aucun délai annoncé");
        // tout de suite après, un autre changement : seul le jeton compte
        Resultat encore = poser(r.etat(), 0, "y", C, true, AUCUNE_PERDUE, true, MAINTENANT, 0);
        assertTrue(encore.paye());
        assertEquals(0, encore.etat().jetons());
        assertEquals("Il te faut un jeton pour changer cette technique.",
                poser(encore.etat(), 0, "z", D, true, AUCUNE_PERDUE, true, MAINTENANT, 0).texte());
    }

    @Test
    void libre_unDelaiRegleParLeServeurCompteEncore() {
        assertEquals("Prochain changement dans 5 jours.",
                poser(libre(3, MAINTENANT - 2 * JOUR, "D:a"), 0, "x", S, true, AUCUNE_PERDUE, true, MAINTENANT, SEMAINE).texte());
        assertEquals("Technique changée. Prochain changement dans 7 jours.",
                poser(libre(3, 0, "D:a"), 0, "x", S, true, AUCUNE_PERDUE, true, MAINTENANT, SEMAINE).texte());
    }

    @Test
    void libre_unChangementDeRangNePerdRien() {
        Case c = new Case(C, "katon_boule");
        assertFalse(perdue(true, c, S, true, true), "passée au rang S");
        assertTrue(perdue(true, c, C, true, false), "oubliée");
        assertTrue(perdue(true, c, null, true, true), "retirée du jeu");
        assertFalse(perdue(true, c, C, false, false), "style refermé dans l'arbre");
        assertFalse(perdue(true, HUIT.cases(List.of()).getFirst(), null, false, false), "vide");

        Etat e = libre(0, 0, "C:katon_boule");
        assertNull(refusLancer(e, "katon_boule", S, true));
        assertEquals("Cette technique n'est pas dans tes emplacements.", refusLancer(e, "x", S, true));
        assertEquals("Tu ne connais pas cette technique.", refusLancer(e, "katon_boule", C, false));
        assertEquals("Cette technique n'est pas disponible.", refusLancer(e, "katon_boule", null, false));
    }

    @Test
    void libre_uneTechniqueNePrendQuUnEmplacement() {
        Etat e = libre(1, 0, "D:a", "VIDE");
        assertEquals("Déjà posée, touche 1.", poser(e, 1, "a", D, true, AUCUNE_PERDUE, true, MAINTENANT, 0).texte());
        assertFalse(poser(e, 1, "x", D, false, AUCUNE_PERDUE, true, MAINTENANT, 0).ok(), "inconnue");
        // oubliée puis réapprise ailleurs : l'ancienne case se vide, sans marque de rang
        assertEquals(List.of("VIDE", "D:a"), apres(poser(e, 1, "a", D, true, c -> "a".equals(c.id()), false, MAINTENANT, 0)).subList(0, 2));
    }

    @Test
    void libre_staffEtEchange() {
        Etat e = libre(0, MAINTENANT, "D:a", "C:b");
        assertEquals(List.of("VIDE", "C:b", "VIDE", "VIDE", "VIDE", "VIDE", "VIDE", "D:a"), apres(poserStaff(e, 7, "a", D)));
        assertEquals(List.of("VIDE", "C:b"), apres(poserStaff(e, 0, null, null)).subList(0, 2));
        assertEquals(List.of("VIDE", "C:b", "VIDE", "VIDE", "D:a", "VIDE", "VIDE", "VIDE"), apres(echanger(e, 0, 4)));
        assertFalse(echanger(e, 0, 4).paye());
        assertEquals("Rien à échanger.", echanger(e, 4, 5).texte(), "deux cases vides");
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

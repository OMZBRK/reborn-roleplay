package fr.reborn.hud.creature;

import fr.reborn.hud.creature.CreatureAnimation.Mode;
import fr.reborn.hud.creature.CreatureAnimation.Nom;
import fr.reborn.hud.creature.CreatureAnimation.Piste;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Animations en boucle, une fois, figées ; choix selon l'action, la vitesse et la mort ; créatures détaillées. */
class CreatureAnimationTest {

    private static CreatureAnimation animation(float duree, Mode mode) { return new CreatureAnimation(duree, mode, new Piste[0]); }

    /** Espèce sans corps, avec ces seules animations. */
    private static CreatureEspece espece(Object... nomPuisAnimation) {
        CreatureAnimation[] a = new CreatureAnimation[Nom.values().length];
        for (int i = 0; i < nomPuisAnimation.length; i += 2) a[((Nom) nomPuisAnimation[i]).ordinal()] = (CreatureAnimation) nomPuisAnimation[i + 1];
        return new CreatureEspece("essai", 1, 1, 1, 1, -1, new int[] {-1}, new float[3], new float[3], new float[][] {{}}, new float[][] {{}}, a);
    }

    private static float[] valeur(Piste p, float t) {
        float[] v = new float[6];
        p.ajouter(t, v);
        return v;
    }

    @Test
    void modes() {
        CreatureAnimation boucle = animation(2, Mode.BOUCLE), une = animation(2, Mode.UNE_FOIS), fige = animation(2, Mode.FIGE);
        assertEquals(1, boucle.instant(1), 1e-6);
        assertEquals(1, boucle.instant(5), 1e-6);
        assertFalse(boucle.finie(500));
        assertEquals(2, une.instant(5), 1e-6);
        assertFalse(une.finie(1.99));
        assertTrue(une.finie(2));
        assertEquals(2, fige.instant(500), 1e-6);
        assertFalse(fige.finie(500));
        for (CreatureAnimation a : new CreatureAnimation[] {boucle, une, fige}) assertEquals(0, a.instant(-3));
    }

    @Test
    void clesLineaires() {
        Piste p = new Piste(1, true, new float[] {0.5f, 1, 2}, new float[] {1, 0, 0, 3, 0, 4, 3, 8, 4});
        assertArrayEquals(new float[] {0, 0, 0, 1, 0, 0}, valeur(p, 0));      // avant la première clé
        assertArrayEquals(new float[] {0, 0, 0, 2, 0, 2}, valeur(p, 0.75f));
        assertArrayEquals(new float[] {0, 0, 0, 3, 0, 4}, valeur(p, 1));
        assertArrayEquals(new float[] {0, 0, 0, 3, 4, 4}, valeur(p, 1.5f));
        assertArrayEquals(new float[] {0, 0, 0, 3, 8, 4}, valeur(p, 9));      // après la dernière
    }

    @Test
    void allureSelonLaVitesse() {
        CreatureAnimation repos = animation(1, Mode.BOUCLE), marche = animation(1, Mode.BOUCLE), course = animation(1, Mode.BOUCLE);
        CreatureEspece e = espece(Nom.REPOS, repos, Nom.MARCHE, marche, Nom.COURSE, course);
        assertSame(repos, e.allure(0.01f));
        assertSame(marche, e.allure(0.011f));
        assertSame(marche, e.allure(0.14f));
        assertSame(course, e.allure(0.141f));
        assertSame(marche, espece(Nom.MARCHE, marche).allure(1));
        assertSame(repos, espece(Nom.REPOS, repos).allure(1));
        assertNull(espece().allure(1));

        CreatureEntree c = new CreatureEntree(1);
        for (int i = 0; i <= 30; i++) c.avancer(i * 0.2, 0);
        assertEquals(0.2f, c.vitesse, 1e-3);
        c.avancer(500, 0);   // téléportée : elle ne court pas
        assertEquals(0.12f, c.vitesse, 1e-3);
    }

    @Test
    void actionsEtRemplacements() {
        CreatureAnimation repos = animation(1, Mode.BOUCLE), course = animation(1, Mode.BOUCLE), bond = animation(1, Mode.FIGE);
        CreatureEspece e = espece(Nom.REPOS, repos, Nom.COURSE, course, Nom.BOND, bond);
        CreatureAnimation[] attendues = {null, repos, null, repos, course, bond, repos};
        for (int a = 0; a < attendues.length; a++) assertSame(attendues[a], e.action(a), "action " + a);
    }

    @Test
    void attaqueFinieRetourALAllure() {
        CreatureAnimation repos = animation(1, Mode.BOUCLE), attaque = animation(0.5f, Mode.UNE_FOIS);
        CreatureEspece e = espece(Nom.REPOS, repos, Nom.ATTAQUE, attaque);
        CreatureEntree c = new CreatureEntree(16);
        c.action = CreaturePayload.ATTAQUE;
        c.debut = 100;
        c.choisir(e, 105.5, 0);
        assertSame(attaque, c.animation);
        assertEquals(0.275f, c.instant, 1e-6);
        c.choisir(e, 110, 0);
        assertSame(repos, c.animation);
    }

    @Test
    void mortEtaleeSurVingtTicks() {
        CreatureAnimation repos = animation(1, Mode.BOUCLE), mort = animation(3, Mode.UNE_FOIS), attaque = animation(9, Mode.FIGE);
        CreatureEspece e = espece(Nom.REPOS, repos, Nom.MORT, mort, Nom.ATTAQUE, attaque);
        CreatureEntree c = new CreatureEntree(16);
        c.action = CreaturePayload.ATTAQUE;
        c.choisir(e, 0, 10);
        assertSame(mort, c.animation);
        assertEquals(1.5f, c.instant, 1e-6);
        c.choisir(e, 0, 35);
        assertEquals(3f, c.instant, 1e-6);   // la dernière image tient
        c.choisir(espece(Nom.REPOS, repos, Nom.ATTAQUE, attaque), 0, 10);
        assertSame(repos, c.animation);      // sans animation de mort : la chute du jeu
    }

    @Test
    void lesPlusProchesSeulementSontDetaillees() {
        CreatureEntree[] e = new CreatureEntree[40];
        CreatureEntree.Proches proches = new CreatureEntree.Proches(24);
        for (int max : new int[] {24, 8, 0}) {
            proches.vider(max);
            for (int i = 0; i < e.length; i++) {
                e[i] = new CreatureEntree(i);
                e[i].distance2 = i * 17 % 40;
                proches.proposer(e[i]);
            }
            proches.marquer();
            for (CreatureEntree c : e) assertEquals(c.distance2 < max, c.detail, max + " au plus, distance " + c.distance2);
        }
    }
}

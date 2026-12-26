package com.reborn.shinobicreatures.monde;

import com.reborn.shinobicreatures.Faux;
import com.reborn.shinobicreatures.Reglages;
import com.reborn.shinobicreatures.espece.Catalogue;
import com.reborn.shinobicreatures.ia.Cerveau;
import com.reborn.shinobicreatures.ia.Cibles;
import com.reborn.shinobicreatures.ia.Coups;
import com.reborn.shinobicreatures.ia.Milieu;
import com.reborn.shinobicreatures.regles.Apparition;
import com.reborn.shinobicreatures.regles.GroupeBiomes;
import com.reborn.shinobicreatures.regles.Regles;
import com.reborn.shinobicreatures.regles.ZoneInterdite;
import org.bukkit.Location;
import org.bukkit.Material;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Les apparitions automatiques, de bout en bout, sur une plaine sans fin. */
class ApparitionsTest {

    private static final int MINUTE = 1200;

    @TempDir
    Path dossier;
    private final Faux.Monde monde = new Faux.Monde("world");
    private final Faux.Joueur joueur = new Faux.Joueur(monde, 32, 32);
    private final List<Faux.Joueur> enLigne = new ArrayList<>(List.of(joueur));
    private final Registre registre = new Registre();
    private final Joueurs joueurs = new Joueurs();
    /** Jamais une échéance dans les cinq premières secondes : la montée peu à peu se vérifie sans hasard. */
    private final MemoireZones zones = new MemoireZones(() -> ThreadLocalRandom.current().nextDouble(0.01, 1), 0);
    private final Reglages reglages = Faux.reglages();
    private final List<Location> places = new ArrayList<>();
    private final Milieu milieu = new Milieu(() -> reglages, () -> this.regles, registre, joueurs,
            new Cibles(() -> new Faux.Etats().service, e -> {}), new Coups());
    private Regles regles = Regles.origine();
    private Apparitions apparitions;
    private long tick;

    @BeforeEach
    void preparer() throws Exception {
        Files.writeString(dossier.resolve("sanglier.yml"), Faux.ressource("creatures/sanglier.yml"));
        Catalogue catalogue = Catalogue.lire(dossier, a -> { throw new AssertionError(a); });
        Faux.serveur(List.of(monde), enLigne);
        Naissance naissance = (e, ou, origine, fin, zone, groupe) -> {
            places.add(ou);
            Creature c = new Creature(new Faux.Corps(monde, ou.getX(), ou.getZ()).mob, e, origine, fin, zone, groupe);
            c.cerveau(new Cerveau(c, milieu));
            registre.ajouter(c, Case.de("world", ou.getX(), ou.getZ()));
            return c;
        };
        apparitions = new Apparitions(registre, joueurs, zones, naissance, this::partir, () -> reglages, () -> catalogue,
                () -> regles, (w, x, y, z) -> monde.biome);
    }

    /** Comme la troupe : la zone apprend chaque départ. */
    private void partir(Creature c) {
        registre.retirer(c.id());
        zones.partie(c.zone(), c.espece().id(), c.groupe(), tick);
    }

    private void reglerForets(double quantite) { reglerForets(quantite, 3); }

    private void reglerForets(double quantite, int groupeMax) {
        changer(regles.avecPause(false).avecMondes(List.of("world"), regles.zones()).avecGroupes(Map.of(GroupeBiomes.FORETS,
                List.of(new Apparition("sanglier", quantite, Apparition.Habitat.SURFACE, 1, groupeMax, 10)))));
    }

    private void changer(Regles r) {
        Apparitions.changement(zones, regles, r, tick);
        regles = r;
    }

    private void passer(int ticks) {
        for (int i = 0; i < ticks; i++) {
            tick++;
            if (tick % 20 == 0) joueurs.noter(enLigne.stream().map(j -> j.player).toList());
            apparitions.tick(tick);
        }
    }

    @Test
    void livreEteint() {
        passer(30 * MINUTE);
        assertEquals(0, places.size());
    }

    @Test
    void mondeNonAutorise() {
        reglerForets(10);
        changer(regles.avecMondes(List.of("autre"), List.of()));
        passer(30 * MINUTE);
        assertEquals(0, places.size());
    }

    @Test
    void peuAPeuJamaisPresJamaisTrop() {
        reglerForets(10);
        passer(100);
        assertEquals(0, places.size());   // jamais tout d'un coup au démarrage
        passer(30 * MINUTE);
        assertTrue(places.size() > 0);
        for (Location l : places) {
            assertEquals(64, l.getY());
            assertTrue(Math.hypot(l.getX() - 32, l.getZ() - 32) >= 32, "trop près : " + l.getX() + ", " + l.getZ());
            // Il regarde vers +Z : rien n'apparaît devant lui à moins de 64 blocs.
            double dx = l.getX() - 32, dz = l.getZ() - 32, d = Math.hypot(dx, dz);
            assertTrue(d >= 64 || dz / d <= 0.51, "sous ses yeux : " + l.getX() + ", " + l.getZ());
        }
        assertTrue(registre.compter("world", 32, 32, 64, Origine.AUTO) <= 6);
        assertTrue(registre.auto() <= 60);
    }

    @Test
    void cinquanteJoueursAuMemeEndroitNeMultiplientRien() {
        for (int i = 0; i < 49; i++) enLigne.add(new Faux.Joueur(monde, 32 + i % 7, 32 + i / 7));
        reglerForets(3);
        passer(30 * MINUTE);
        for (Faux.Joueur j : enLigne) assertTrue(registre.compter("world", j.x, j.z, 64, Origine.AUTO) <= 6);
    }

    @Test
    void plafondDuServeur() {
        for (int i = 1; i < 30; i++) enLigne.add(new Faux.Joueur(monde, 32 + i * 1000, 32));
        reglerForets(10);
        changer(regles.avecPlafonds(15, 20));
        passer(40 * MINUTE);
        assertEquals(20, registre.auto());
    }

    @Test
    void jamaisDansUneZoneInterditeNiSurUnToit() {
        regles = regles.avecMondes(List.of(), List.of(new ZoneInterdite("Ouest", "world", -1000, -1000, 31, 1000)));
        reglerForets(5);
        passer(30 * MINUTE);
        assertTrue(places.size() > 0);
        for (Location l : places) assertTrue(l.getX() >= 32, "dans la zone : " + l.getX());

        // Un toit de planches, puis de pierre brute : le sol le plus haut n'est pas de la terre.
        for (Material toit : List.of(Material.OAK_PLANKS, Material.STONE, Material.DEEPSLATE)) {
            List.copyOf(registre.toutes()).forEach(this::partir);
            places.clear();
            monde.sol = toit;
            zones.relancer(tick);
            passer(30 * MINUTE);
            assertEquals(0, places.size(), toit.name());
        }
    }

    @Test
    void laPierreConvientSousTerre() {
        joueur.y = 40;
        for (int x = -64; x < 128; x++) {   // une galerie de deux blocs de haut, sans lumière du ciel
            for (int z = -64; z < 128; z++) for (int y = 40; y < 42; y++) monde.vides.add(x + "," + y + "," + z);
        }
        changer(regles.avecPause(false).avecMondes(List.of("world"), List.of()).avecGroupes(Map.of(GroupeBiomes.FORETS,
                List.of(new Apparition("sanglier", 5, Apparition.Habitat.SOUTERRAIN, 1, 1, 10)))));
        monde.sol = Material.STONE_BRICKS;
        passer(20 * MINUTE);
        assertEquals(0, places.size());
        monde.sol = Material.STONE;
        passer(20 * MINUTE);
        assertTrue(places.size() > 0);
        for (Location l : places) assertEquals(40, l.getY());
    }

    /* ================================================================ une zone occupée ne se remplit pas */

    /** Trente joueurs loin les uns des autres, 270 zones : le nombre d'animaux reste celui du réglage, heure après heure. */
    @Test
    void rareResteRarePendantSixHeures() {
        for (int i = 1; i < 30; i++) enLigne.add(new Faux.Joueur(monde, 32 + i * 1024, 32));
        reglerForets(0.2, 1);
        changer(regles.avecPlafonds(15, 120));
        double somme = 0;
        passer(60 * MINUTE);
        for (int i = 0; i < 30; i++) {
            passer(10 * MINUTE);
            somme += registre.auto();
        }
        assertEquals(0.2, somme / 30 / (30 * 9), 0.03);
    }

    @Test
    void unGroupeEnTropNePartQueHorsDeVueEtAuCalme() {
        reglerForets(1, 1);
        passer(30 * MINUTE);
        Creature c = registre.toutes().iterator().next();
        List.copyOf(registre.toutes()).stream().filter(x -> x != c).forEach(this::partir);
        double x = c.corps().getX(), z = c.corps().getZ();
        reglerForets(0.005, 1);   // le hasard de cet essai ne descend jamais sous 0,01 : le tirage n'en veut aucun

        joueur.x = x;             // il est à côté
        joueur.z = z + 10;
        passer(25 * MINUTE);
        assertNotNull(registre.trouver(c.id()));

        joueur.z = z + 50;        // il s'éloigne et lui tourne le dos, mais elle est en chasse
        c.cerveau().blessee(joueur.player, (int) tick);
        assertEquals(Cerveau.Etat.CHASSE, c.cerveau().etat());
        passer(5 * MINUTE);
        assertNotNull(registre.trouver(c.id()));

        c.cerveau().endormir((int) tick);
        passer(2 * MINUTE);
        assertNull(registre.trouver(c.id()));
    }

    @Test
    void serveurPleinLesGroupesEnTropFontDeLaPlace() {
        for (int i = 1; i < 30; i++) enLigne.add(new Faux.Joueur(monde, 32 + i * 1024, 32));
        reglerForets(3, 1);
        changer(regles.avecPlafonds(15, 20));
        passer(40 * MINUTE);
        assertEquals(20, registre.auto());
        reglerForets(0.005, 1);
        passer(25 * MINUTE);
        assertEquals(0, registre.auto());
    }

    @Test
    void autreBiomeAutreFaune() {
        monde.biome = "desert";
        reglerForets(10);
        passer(30 * MINUTE);
        assertEquals(0, places.size());
    }

    @Test
    void terrainNonChargeRienNEstForce() {
        monde.charge = false;
        reglerForets(10);
        passer(20 * MINUTE);
        assertEquals(0, places.size());
    }

    @Test
    void uneZoneVideeRestVideDixMinutes() {
        reglerForets(1);
        passer(30 * MINUTE);
        assertTrue(registre.auto() > 0);
        List.copyOf(registre.toutes()).forEach(this::partir);
        Case zone = Case.de("world", places.getLast().getX(), places.getLast().getZ());
        places.clear();
        passer(9 * MINUTE);
        assertTrue(places.stream().noneMatch(l -> Case.de("world", l.getX(), l.getZ()).equals(zone)));
    }
}

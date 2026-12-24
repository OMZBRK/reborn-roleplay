package com.reborn.shinobicore.etat;

import com.reborn.shinobicore.api.CombatService.Action;
import com.reborn.shinobicore.api.etat.Capacite;
import com.reborn.shinobicore.api.etat.Capacites;
import com.reborn.shinobicore.api.etat.Vital;
import com.reborn.shinobicore.combat.CombatRegles;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le vrai {@code etats.yml}, lu comme au démarrage : ses clés à point avaient rendu la matrice muette. */
class MatriceFichierTest {

    private static final List<String> ERREURS = new ArrayList<>();
    private static Matrice matrice;

    @BeforeAll
    static void lire() throws Exception {
        YamlConfiguration y = EtatServiceImpl.yaml();
        try (var in = MatriceFichierTest.class.getResourceAsStream("/etats.yml")) {
            y.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        matrice = Matrice.lire(EtatServiceImpl.racine(y), ERREURS);
    }

    private static void interdit(Vital vital, String ligne, Action... actions) {
        Capacites c = matrice.calculer(vital, ligne);
        for (Action a : actions) {
            Capacite cap = CombatRegles.capacite(a);
            assertFalse(c.peut(cap), ligne + " laisse " + a);
            assertFalse(c.verdict(cap).refus().isBlank(), ligne + " refuse " + a + " sans raison");
        }
    }

    @Test
    void toutesLesLignesSontLues() {
        assertEquals(List.of(), ERREURS);
        assertTrue(matrice.lignes().size() >= 40, "lignes lues : " + matrice.lignes().keySet());
        assertTrue(matrice.lignes().containsKey("vital.A_TERRE"));
    }

    @Test
    void sansEtatToutEstPermis() {
        Capacites c = matrice.calculer(Vital.VALIDE);
        for (Action a : Action.values()) assertTrue(c.peut(CombatRegles.capacite(a)), a.name());
    }

    @Test
    void laGardeDUnStyleLaisseLeMoteurAgir() {
        Capacites c = matrice.calculer(Vital.VALIDE, "mod.garde_style");
        for (Action a : Action.values()) assertTrue(c.peut(CombatRegles.capacite(a)), a.name());
        for (Capacite cap : new Capacite[] {Capacite.RAMASSER, Capacite.PORTER, Capacite.EXECUTER}) assertFalse(c.peut(cap), cap.name());
    }

    @Test
    void unePersonneHorsDeCombatNeFaitRien() {
        interdit(Vital.A_TERRE, "vital.A_TERRE", Action.values());
        interdit(Vital.INCONSCIENT, "vital.INCONSCIENT", Action.values());
        interdit(Vital.VALIDE, "cadre.STAFF", Action.STYLE, Action.COUP_MAINS, Action.COUP_ARME, Action.GARDE, Action.ESQUIVE,
                Action.TECHNIQUE, Action.RECHARGE);
        for (String l : new String[] {"cadre.HORS_JEU", "cadre.HORS_JEU.DOUANE", "mod.gel_staff", "controle.PORTE", "controle.ETOURDI"}) {
            interdit(Vital.VALIDE, l, Action.COUP_MAINS, Action.COUP_ARME, Action.GARDE, Action.ESQUIVE, Action.TECHNIQUE);
        }
    }
}

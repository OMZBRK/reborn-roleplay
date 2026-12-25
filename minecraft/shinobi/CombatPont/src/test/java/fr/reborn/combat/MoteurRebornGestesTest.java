package fr.reborn.combat;

import com.reborn.shinobicore.api.CombatService.Action;
import com.reborn.shinobicore.api.CombatService.Issue;
import fr.reborn.combat.pont.Regles;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Le pont face à un moteur et à un ShinobiCore de papier ({@link MoteurDePapier}) : joueur, PNJ, KO, duel, personnage. */
class MoteurRebornGestesTest {

    private static final int POINGS = 3, KENJUTSU = 8, JUKEN = 9;
    private static final String STOP = "stop", OEIL = "[43, 21, 0, 0]", COPIE = "[43, 20, 0, 0, 0, 0]", OEIL_ID = "clan_uchiha_sharingan";

    private MoteurDePapier m;
    private Player a, b;
    private LivingEntity pnj;

    @BeforeEach
    void moteur() {
        m = new MoteurDePapier();
        a = m.joueur("Akira", POINGS);
        b = m.joueur("Botan", POINGS);
        pnj = MoteurDePapier.vivant(Villager.class, "PNJ", Set.of());
    }

    private PState geste(Player p, String id) {
        PState s = m.combat.state(p);
        s.move = new Move(id);
        return s;
    }

    private void ouvrirOeil(Player p) { Uchiha.OUVERTS.add(p.getUniqueId()); }

    private boolean recevoir(Player p, int... octets) {
        byte[] d = new byte[octets.length];
        for (int i = 0; i < d.length; i++) d[i] = (byte) octets[i];
        return MoteurReborn.entree(m.combat, p, d);
    }

    private boolean demander(Player p, String id) {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(bo)) {
            o.writeByte(Regles.TECHNIQUE);
            o.writeUTF(id);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return MoteurReborn.entree(m.combat, p, bo.toByteArray());
    }

    /* ------------------------------------------------------------------ coups */

    @Test
    void unCoupAuCorpsResteUnCoup_memePendantUneTechnique() {
        Weapon.STYLES.put(a, KENJUTSU);
        geste(a, "katon_boule");
        assertTrue(MoteurReborn.corps(m.combat, a, b, 5f), "le croissant lancé avant le Katon");
        assertTrue(m.coups.getLast().arme());
        assertNull(m.coups.getLast().technique());

        Weapon.STYLES.put(a, JUKEN);
        geste(a, "juken_64_rafale");
        MoteurReborn.corps(m.combat, a, b, 5f);
        assertFalse(m.coups.getLast().arme(), "le Juken frappe à mains nues");
        assertNull(m.coups.getLast().technique());

        geste(a, "div_flux");
        MoteurReborn.corps(m.combat, a, b, 5f);
        assertEquals("div_flux", m.coups.getLast().technique());
    }

    @Test
    void lesTechniquesPayantesFrappentPlusFort_lesCoupsGratuitsNon_etLeReglageSeRelit() {
        List<String> payantes = List.of("ken_lune", "ken_ombre", "ken_ruee", "juken_kaiten", "juken_64", "juken_64_rafale");
        List<String> autres = List.of("ken_x1", "ken_crit", "juken_x1", "juken_crit", "juken_lion_y", "juken_lion_x1b", "poing_x1", "katon_boule", "clan_uchiha_boule");
        for (List<String> l : List.of(payantes, autres)) for (String id : l) Move.ALL.put(id, new Move(id));
        try {
            for (double facteur : new double[] {2, 2, 3, 1}) {
                MoteurReborn.renforcer(facteur);
                for (String id : payantes) assertEquals(1.1f * facteur, Move.ALL.get(id).mult, 1e-5, id);
                for (String id : autres) assertEquals(1.1f, Move.ALL.get(id).mult, id);
            }
        } finally {
            Move.ALL.clear();
        }
    }

    @Test
    void lesFeuxUchihaFrappentEnKaton() {
        assertTrue(MoteurReborn.sort(m.combat, a, b, 5f, "clan_uchiha_boule"));
        assertEquals("clan_uchiha_boule", m.coups.getLast().technique());
        assertEquals("katon", m.coups.getLast().nature());
    }

    @Test
    void uneTechniqueGardeeNAPasPorte_unKoSi() {
        m.combat.accepte = false;
        assertFalse(MoteurReborn.sort(m.combat, a, b, 5f, "corbeau_feu"));
        m.issue = Issue.KO;
        assertTrue(MoteurReborn.sort(m.combat, a, b, 5f, "corbeau_feu"));
    }

    @Test
    void lePnjFrappeSansPasserParShinobiCore() {
        assertTrue(MoteurReborn.corps(m.combat, pnj, a, 5f));
        assertTrue(m.coups.isEmpty());
    }

    @Test
    void lesSoixanteQuatrePoingsSArretentQuandLaCibleTombe() {
        PState s = geste(a, "juken_64_rafale");
        assertTrue(MoteurReborn.corps(m.combat, a, b, 1f));
        assertNotNull(s.move);
        m.issue = Issue.KO;
        assertTrue(MoteurReborn.corps(m.combat, a, b, 1f), "le coup qui couche a porté");
        assertNull(s.move);
        assertTrue(m.combat.degeles.contains(a), "son auteur n'est plus tenu sur place");
        assertEquals(List.of(STOP), Proto.diffuses);
        assertEquals(2, m.coups.size());
    }

    @Test
    void uneRafaleNAchevePersonne_unCoupChoisiSi() {
        m.ko.add(b);
        PState s = geste(a, "juken_kaiten");
        assertFalse(MoteurReborn.corps(m.combat, a, b, 1f));
        assertNotNull(s.move, "le Tourbillon continue pour les autres");
        geste(a, "juken_64_rafale").moveTick = 90;
        assertFalse(MoteurReborn.corps(m.combat, a, b, 1f));
        assertNotNull(s.move, "au dernier coup, le geste finit seul");
        assertTrue(m.coups.isEmpty());
        geste(a, "poing_x1");
        assertTrue(MoteurReborn.corps(m.combat, a, b, 1f));
    }

    @Test
    void uneTechniqueNAchevePasCeluiQuElleCouche_laSuivanteSi() {
        PState s = geste(a, "clan_uchiha_flamme");
        m.issue = Issue.KO;
        assertTrue(MoteurReborn.sort(m.combat, a, b, 1f, "clan_uchiha_boule"), "le souffle le couche");
        assertFalse(MoteurReborn.sort(m.combat, a, b, 1f, "clan_uchiha_boule"), "et brûle encore");
        MoteurReborn.payer(100f, 0f, a, s, "katon_eruption");
        m.ko.clear();
        assertTrue(MoteurReborn.sort(m.combat, a, b, 1f), "la première mare");
        assertFalse(MoteurReborn.sort(m.combat, a, b, 1f), "les autres");
        assertEquals(2, m.coups.size());
        assertTrue(MoteurReborn.corps(m.combat, b, a, 1f), "les coups des autres passent");
        MoteurReborn.payer(100f, 0f, a, s, "katon_boule");
        assertTrue(MoteurReborn.sort(m.combat, a, b, 1f), "relancée : son auteur a choisi");
    }

    /* ------------------------------------------------------------------ cibles */

    @Test
    void laRueeNeSArretePasSurUnCorpsATerre() {
        assertTrue(MoteurReborn.visableDebout(a, b));
        assertTrue(MoteurReborn.visableDebout(a, pnj));
        m.ko.add(b);
        assertFalse(MoteurReborn.visableDebout(a, b));
        geste(a, "juken_64");
        assertFalse(MoteurReborn.corps(m.combat, a, b, 1f), "tombé pendant la ruée");
    }

    @Test
    void visable_laRegleDuMoteurEtLaNotre() {
        assertFalse(MoteurReborn.visable(a, a));
        assertTrue(MoteurReborn.visable(a, b));
        m.ko.add(b);
        assertTrue(MoteurReborn.visable(a, b), "achever reste possible");
        m.intouchables.add(b);
        assertFalse(MoteurReborn.visable(a, b));
        assertFalse(MoteurReborn.visable(pnj, b), "ni le PNJ d'entraînement");
        assertTrue(MoteurReborn.visable(a, pnj));
    }

    @Test
    void enDuelSeulLAdversaire() {
        Player passant = m.joueur("Passant", POINGS);
        m.duels.put(a, b);
        assertTrue(MoteurReborn.visable(a, b));
        assertFalse(MoteurReborn.visable(a, passant));
        assertEquals(List.of(b), List.copyOf(MoteurReborn.cibles(List.of(b, passant), a)));
    }

    @Test
    void unCorpsATerreNEstNiTenuNiDeplace() {
        assertTrue(MoteurReborn.geler(b));
        assertTrue(MoteurReborn.deplacer(b, null));
        assertTrue(MoteurReborn.geler(pnj));
        assertTrue(MoteurReborn.deplacer(pnj, null));
        m.auMur.add(b);
        assertFalse(MoteurReborn.deplacer(b, null));
        m.auMur.clear();
        m.ko.add(b);
        assertFalse(MoteurReborn.geler(b));
        assertFalse(MoteurReborn.deplacer(b, null));
        assertTrue(MoteurReborn.replacer(b, null), "le lanceur : sa place vient de sa propre technique");
    }

    /* ------------------------------------------------------------------ étourdi et genjutsu */

    @Test
    void lEtourdiRefuseParLeMoteurNEstPasAnnonce() {
        assertTrue(MoteurReborn.etourdir(m.combat, b, 20));
        assertEquals(List.of(1000L), m.etourdis);
        m.combat.jutsuEnCours = true;
        assertFalse(MoteurReborn.etourdir(m.combat, b, 20));
        m.combat.jutsuEnCours = false;
        Hakke.DOMES.add(b);
        assertFalse(MoteurReborn.etourdir(m.combat, b, 20));
        assertEquals(1, m.etourdis.size());
    }

    @Test
    void leRoyaumeTientCinqSecondes_etSeulLeReveilLibere() {
        assertTrue(MoteurReborn.enfermer(m.combat, b));
        assertEquals(List.of(5000L), m.etourdis);
        Uchiha.CAPTIFS.add(b.getUniqueId());
        MoteurReborn.finEtourdi(b);
        assertEquals(0, m.finsEtourdi, "un étourdi plus court se finit : il reste captif");
        MoteurReborn.liberer(b);
        assertEquals(1, m.finsEtourdi);
        Uchiha.CAPTIFS.clear();
        MoteurReborn.liberer(b);
        assertEquals(1, m.finsEtourdi, "le moteur l'appelle aussi pour qui n'était pas captif");
    }

    @Test
    void leReveilLaisseUnEtourdiPlusLong() {
        MoteurReborn.etourdir(m.combat, b, 200);
        MoteurReborn.enfermer(m.combat, b);
        Uchiha.CAPTIFS.add(b.getUniqueId());
        m.combat.maintenant += 101;
        MoteurReborn.liberer(b);
        assertEquals(List.of(10_000L, 5000L, 99 * 50L), m.etourdis, "il lui en reste 99 ticks");
        assertEquals(0, m.finsEtourdi);
        MoteurReborn.finEtourdi(b);   // le moteur le lève avant l'heure, encore captif
        MoteurReborn.liberer(b);
        assertEquals(1, m.finsEtourdi);
    }

    @Test
    void unEtourdiCourtNeRaccourcitPasLeRoyaume() {
        Uchiha.CAPTIFS.add(b.getUniqueId());
        assertTrue(MoteurReborn.etourdir(m.combat, b, 10));
        assertTrue(m.etourdis.isEmpty());
        MoteurReborn.liberer(b);
        assertEquals(List.of(500L), m.etourdis);
    }

    @Test
    void onNEnfermeNiUnCorpsATerre_etLePnjSuitLeMoteur() {
        m.ko.add(b);
        assertFalse(MoteurReborn.enfermer(m.combat, b));
        assertTrue(MoteurReborn.enfermer(m.combat, pnj));
        assertTrue(m.etourdis.isEmpty());
    }

    /* ------------------------------------------------------------------ chakra */

    @Test
    void laReserveCommandePourUnJoueur_paslePourLePnj() {
        assertFalse(MoteurReborn.energie(a, m.combat.state(a)));
        PState s = new PState();
        s.energie = 40f;
        assertTrue(MoteurReborn.energie(pnj, s));
        assertEquals(40f, s.energie);
        assertEquals(75, MoteurReborn.coutPnj(12000));
    }

    @Test
    void uneCopieTropChereLeDit() {
        PState s = m.combat.state(a);
        RebornCombat.unique.energieCout.put("suiton_canon", 12000);
        demander(a, "suiton_canon");
        assertEquals("", MoteurReborn.refusChakra("Pas assez.", a, s, "suiton_canon"), "le mod l'a déjà dit");
        demander(a, "clan_uchiha_copie");
        assertEquals("Pas assez.", MoteurReborn.refusChakra("Pas assez.", a, s, "suiton_canon"));
    }

    @Test
    void uneCleAbsenteDuFichierPrendLaValeurDuJar() {
        YamlConfiguration livres = new YamlConfiguration(), serveur = new YamlConfiguration();
        livres.set("energie.cout.juken_64", 12000);
        livres.set("energie.cout.div_flux", 5000);
        livres.set("techniques-fermees", List.of("clan_uchiha_royaume"));
        serveur.set("energie.cout.div_flux", 1);
        serveur.set("techniques-fermees", List.of());
        serveur.setDefaults(livres);
        MoteurReborn.completer(serveur);
        assertEquals(12000, serveur.getInt("energie.cout.juken_64", 45));
        assertEquals(1, serveur.getInt("energie.cout.div_flux", 45), "la valeur du serveur reste");
        assertEquals(List.of(), serveur.getStringList("techniques-fermees"));
        MoteurReborn.completer(new YamlConfiguration());   // sans valeurs livrées : rien
    }

    /* ------------------------------------------------------------------ lignées */

    private void reserver() {
        Techniques.ajouter(7, "os_pluie");
        Techniques.ajouter(3, "clan_uchiha_boule", "katon_boule", OEIL_ID);
        RebornCombat.unique.config.set("styles-reserves.shikotsumyaku", List.of("Kaguya"));
        RebornCombat.unique.config.set("techniques-reservees.clan_uchiha", List.of("Uchiha"));
        RebornCombat.unique.config.set("techniques-fermees", List.of("clan_uchiha_royaume"));
        StylesReserves.charger(RebornCombat.unique);
        m.clans.put(a, "Uchiha");
        m.clans.put(b, "Nara");
    }

    @Test
    void uneTechniqueDeLigneeNEstQuAuClan() {
        reserver();
        assertNull(TechniquesReservees.refus(a, "clan_uchiha_boule"));
        assertEquals("Technique réservée au clan Uchiha.", TechniquesReservees.refus(b, "clan_uchiha_boule"));
        assertEquals("Technique fermée sur ce serveur.", TechniquesReservees.refus(a, "clan_uchiha_royaume"));
        assertEquals("Style Shikotsumyaku réservé au clan Kaguya.", TechniquesReservees.refus(a, "os_pluie"));
        assertNull(TechniquesReservees.refus(b, "katon_boule"));
        Player staff = m.staff("Staff");
        for (String id : List.of("clan_uchiha_boule", "clan_uchiha_royaume", "os_pluie", OEIL_ID)) assertNull(TechniquesReservees.refus(staff, id), id);
    }

    @Test
    void leSharinganSuitLaFiche() {
        reserver();
        assertEquals("Ton Sharingan n'est pas encore éveillé.", TechniquesReservees.refus(a, OEIL_ID));
        assertEquals("Technique réservée au clan Uchiha.", TechniquesReservees.refus(b, OEIL_ID));
        m.yeux.put(a, 2);
        m.yeux.put(b, 1);
        assertTrue(MoteurReborn.autorise(a, OEIL_ID));
        assertTrue(MoteurReborn.autorise(b, OEIL_ID), "œil greffé");
        m.combat.state(a);
        m.stadesLus = 0;
        assertEquals(2, MoteurReborn.tomoe(a));
        assertEquals(2, MoteurReborn.tomoe(a));
        assertEquals(1, m.stadesLus, "la fiche se lit une fois par tick");
        m.yeux.clear();
        m.combat.maintenant++;
        assertEquals(1, MoteurReborn.tomoe(a), "sert d'indice dans le moteur : jamais 0");
        assertFalse(MoteurReborn.autorise(a, OEIL_ID));
        assertEquals(List.of("recharge clan_uchiha_sharingan 0"), Proto.envois);
        assertEquals(1, RebornCombat.unique.arbre.envois, "l'arbre du mod se remet");
        ouvrirOeil(a);
        assertTrue(MoteurReborn.autorise(a, OEIL_ID), "le fermer reste permis");
    }

    @Test
    void laCommandeNEcritPlusLeNombreDeTomoe_etLeCauchemarEstAuStaff() {
        Player staff = m.staff("Staff");
        for (String[] args : new String[][]{{"tomoe"}, {"tomoe", "3"}, {"TOMOE", "2", "Akira"}}) assertTrue(ContenuTiers.commandeTomoe(null, staff, args));
        assertTrue(ContenuTiers.commandeTomoe(null, a, new String[]{"royaume"}));
        assertEquals(0, Tomoe.commandes);
        ContenuTiers.commandeTomoe(null, staff, new String[]{"royaume"});
        ContenuTiers.commandeTomoe(null, a, new String[]{});
        assertEquals(2, Tomoe.commandes);
    }

    @Test
    void lancerUneTechniqueReserveeEstRefuseEtRendLaCase() {
        reserver();
        assertTrue(demander(a, "clan_uchiha_boule"), "le clan suffit : pas d'affinité Katon");
        assertFalse(demander(b, "clan_uchiha_boule"));
        assertEquals(List.of("recharge clan_uchiha_boule 0"), Proto.envois);
        m.refusNature.put(a, "Ton personnage n'a pas l'affinité Katon.");
        assertTrue(demander(a, "clan_uchiha_boule"));
        assertFalse(demander(a, "katon_boule"));
    }

    @Test
    void laCopieNePrendRienDUneLignee() {
        reserver();
        for (String id : List.of("clan_uchiha_boule", "juken_64", "os_y", "os_pluie")) assertNull(MoteurReborn.copiable(id, b), id);
        assertNull(MoteurReborn.copiable(null, b));
        assertEquals("katon_boule", MoteurReborn.copiable("katon_boule", b));
        assertEquals("ken_lune", MoteurReborn.copiable("ken_lune", b));
    }

    @Test
    void laCopieNePrendRienDUnStyleReserve_saufLesNatures() {
        RebornCombat.unique.config.set("styles-reserves.griffes", List.of("Inuzuka"));
        reserver();
        Weapon.STYLES.put(b, 2);
        assertNull(MoteurReborn.copiable("claw_xxy", b), "un coup, que rien ne range dans un style");
        assertEquals("katon_boule", MoteurReborn.copiable("katon_boule", b));
        Weapon.STYLES.put(b, POINGS);
        assertEquals("poing_xy", MoteurReborn.copiable("poing_xy", b));
    }

    @Test
    void laCopieNePrendPasCeQuiNePourraJamaisPartir() {
        assertTrue(MoteurReborn.observer(a), "personne en vue : le moteur le dira lui-même");
        Uchiha.regardee = b;
        assertTrue(MoteurReborn.observer(a), "rien lancé : pareil");
        Uchiha.VUS.put(b.getUniqueId(), new Uchiha.Vu("suiton_canon", 0, 0));
        assertTrue(MoteurReborn.observer(a));
        m.refusNature.put(a, "Ton personnage n'a pas l'affinité Suiton.");
        assertFalse(MoteurReborn.observer(a), "refusée avant d'être payée");
        assertEquals("recharge clan_uchiha_copie 0", Proto.envois.getLast());
        Uchiha.VUS.put(b.getUniqueId(), new Uchiha.Vu("poing_xy", 0, 0));
        assertTrue(MoteurReborn.observer(a), "un coup n'a pas de nature");
    }

    @Test
    void envoyerUneCopieDemandeSonAffinite_sinonElleEstOubliee() {
        reserver();
        Uchiha.COPIES.put(a.getUniqueId(), "suiton_canon");
        assertTrue(MoteurReborn.envoyer(a, "suiton_canon"));
        m.refus.put(Action.TECHNIQUE, "Tu es menotté.");
        assertFalse(MoteurReborn.envoyer(a, "suiton_canon"));
        assertFalse(Uchiha.COPIES.isEmpty(), "refus passager : la copie reste");
        m.refus.clear();
        m.refusNature.put(a, "Ton personnage n'a pas l'affinité Suiton.");
        assertFalse(MoteurReborn.envoyer(a, "suiton_canon"));
        assertTrue(Uchiha.COPIES.isEmpty());
        assertEquals(COPIE, Proto.envois.getLast());
    }

    /* ------------------------------------------------------------------ rien ne survit au geste */

    private PState toutEnCours() {
        PState s = geste(a, "corbeau_air_p");
        s.proie = s.lotusCible = b;
        s.emportes.add(b);
        ouvrirOeil(a);
        m.yeux.put(a, 1);
        Tomoe.CACHES.add(a);
        Uchiha.COPIES.put(a.getUniqueId(), "ken_lune");
        Uchiha.REGARDS.put(a.getUniqueId(), b);
        Uchiha.EMPRUNTS.put(a.getUniqueId(), "ken_lune");
        MoteurReborn.avant(m.combat);
        assertTrue(Uchiha.ouvert(a));
        assertTrue(Tomoe.CACHES.contains(a));
        return s;
    }

    private void toutEstOublie(PState s) {
        assertNull(s.move);
        assertNull(s.proie);
        assertNull(s.lotusCible);
        assertTrue(s.emportes.isEmpty());
        assertFalse(Tomoe.CACHES.contains(a), "visible de nouveau");
        assertFalse(Uchiha.ouvert(a));
        assertTrue(Uchiha.COPIES.isEmpty() && Uchiha.REGARDS.isEmpty() && Uchiha.EMPRUNTS.isEmpty());
        assertTrue(Proto.envois.containsAll(List.of(OEIL, COPIE)), Proto.envois.toString());
    }

    @Test
    void unKoRangeTout() {
        PState s = toutEnCours();
        m.ko.add(a);
        MoteurReborn.avant(m.combat);
        assertEquals(0, Weapon.style(a));
        toutEstOublie(s);
    }

    @Test
    void rangerSonStyleParLaRoueAussi() {
        PState s = toutEnCours();
        s.move = null;   // ce que fait le moteur
        m.combat.setStyle(a, 0, true);
        MoteurReborn.avant(m.combat);
        toutEstOublie(s);
    }

    @Test
    void changerDePersonnageAussi_memeAccrocheAUnMur() {
        PState s = toutEnCours();
        s.mod = true;
        MoteurReborn.avant(m.combat);
        m.auMur.add(a);
        MoteurReborn.avant(m.combat);
        assertTrue(Uchiha.ouvert(a));
        m.personnages.put(a, UUID.randomUUID());
        MoteurReborn.avant(m.combat);
        toutEstOublie(s);
    }

    @Test
    void accrocheAUnMurLOeilResteOuvert_puisSuitLeStyle() {
        PState s = toutEnCours();
        m.auMur.add(a);
        MoteurReborn.avant(m.combat);
        assertEquals(0, Weapon.style(a));
        assertFalse(Tomoe.CACHES.contains(a));
        assertTrue(Uchiha.ouvert(a));
        m.auMur.clear();
        m.ko.add(a);   // tombé du mur : le style ne revient pas
        MoteurReborn.avant(m.combat);
        toutEstOublie(s);
    }

    @Test
    void unOeilPerduSeFerme() {
        reserver();
        toutEnCours().move = null;
        m.yeux.clear();
        m.combat.maintenant = 40;
        MoteurReborn.avant(m.combat);
        assertFalse(Uchiha.ouvert(a));
        assertEquals(POINGS, Weapon.style(a));
    }

    /* ------------------------------------------------------------------ départ, retour, panne */

    @Test
    void partirNeRendPasLesRecharges_etLaisseRienDansLeMoteur() {
        PState s = m.combat.state(a);
        s.techReady.put("katon_boule", 100L);
        s.techReady.put("katon_mur", 1L);
        Juken.ONDES.put(a.getUniqueId(), List.of());
        Hakke.RECENTS.put(a.getUniqueId(), "feu");
        MoteurReborn.adieu(m.combat, a);
        assertTrue(Juken.ONDES.isEmpty() && Hakke.RECENTS.isEmpty());
        m.combat.etats.clear();
        m.combat.maintenant = 40;
        assertTrue(recevoir(a, Regles.BONJOUR));
        PState revenu = m.combat.state(a);
        assertEquals(100L, revenu.techReady.get("katon_boule"));
        revenu.mod = true;
        MoteurReborn.avant(m.combat);
        assertTrue(Proto.envois.contains("recharge katon_boule 60"), Proto.envois.toString());
        assertFalse(Proto.envois.toString().contains("katon_mur"), "finie");
    }

    @Test
    void uneErreurChezUnJoueurNArretePasLesAutres() {
        List<LivingEntity> tous = List.of(a, b, pnj);
        m.combat.enPanne = a;
        PState s = geste(a, "poing_x1");
        for (LivingEntity e : tous) MoteurReborn.vivre(m.combat, e, m.combat.state(e));
        assertEquals(2, m.combat.ticks);
        assertNull(s.move);
        assertEquals(0, Weapon.style(a));
        assertEquals(POINGS, Weapon.style(b));
        m.combat.enPanne = pnj;
        MoteurReborn.vivre(m.combat, pnj, m.combat.state(pnj));   // sans style ni barre d'action : rien ne remonte
    }

    @Test
    void unRapportNePasseQuApresUneDemande() {
        int[] recu = {Regles.RAPPORT, 0, 0, 0, 0, 0, 1};
        m.combat.maintenant = 1000;
        assertFalse(recevoir(a, recu));
        assertTrue(recevoir(a, Regles.RAPPORT, 1), "la touche d'une technique tenue");
        Debug.demande++;
        assertTrue(recevoir(a, recu));
        m.combat.maintenant += 61;
        assertFalse(recevoir(a, recu));
    }

    @Test
    void uneTechniqueRouverteRetrouveSonCout() {
        Techniques.ajouter(1, "katana_iai");
        Techniques.ajouter(JUKEN, "juken_64");
        ContenuTiers.charger(RebornCombat.unique, null);
        assertTrue(Techniques.PAR_STYLE.isEmpty(), "aucun style ouvert sans l'outil");
        RebornCombat.unique.config.set("contenu-tiers", true);
        MoteurReborn.defauts(RebornCombat.unique);
        assertEquals(Set.of(1, JUKEN), Techniques.PAR_STYLE.keySet(), "le moteur lit les coûts juste après");
    }

    /* ------------------------------------------------------------------ geste refusé, geste arrêté */

    @Test
    void unCoupOuUneEsquiveRefusesSArretentChezLeJoueur() {
        assertTrue(recevoir(a, Regles.COUP, 0));
        assertTrue(Proto.envois.isEmpty());
        m.refus.put(Action.COUP_MAINS, "Tu es menotté.");
        m.refus.put(Action.ESQUIVE, "Tu es menotté.");
        assertFalse(recevoir(a, Regles.COUP, 0));
        assertEquals(List.of(STOP), Proto.envois);
        assertFalse(recevoir(a, Regles.ESQUIVE, 2));
        assertEquals(1, Proto.envois.size(), "esquive pas encore jouée : rien à arrêter");
        assertFalse(recevoir(a, Regles.ESQUIVE, 2 | 128));
        assertEquals(2, Proto.envois.size());
        m.combat.etourdis.add(a);
        assertFalse(recevoir(a, Regles.COUP, 0));
        assertEquals(2, Proto.envois.size(), "étourdi : le mod n'a rien joué, sa réaction au coup continue");
    }
}

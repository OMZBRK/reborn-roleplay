package fr.reborn.combat;

import com.reborn.shinobicore.api.CombatService.Action;
import com.reborn.shinobicore.api.CombatService.Issue;
import fr.reborn.combat.pont.Regles;
import org.bukkit.Location;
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

    private static final int POINGS = 3, KENJUTSU = 8, LOURD = 9, JUKEN = 10;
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
        List<String> payantes = List.of("ken_lune", "ken_ombre", "ken_ruee", "ken_hmeule", "ken_hrevers", "tai_monde", "juken_kaiten", "juken_64", "juken_64_rafale");
        List<String> autres = List.of("ken_x1", "ken_crit", "ken_h1", "ken_hcrit", "ken_hriposte", "ken_ascension3", "juken_x1", "juken_crit", "juken_lion_y", "juken_lion_x1b", "poing_x1", "katon_boule", "clan_uchiha_boule");
        for (List<String> l : List.of(payantes, autres)) for (String id : l) Move.ALL.put(id, new Move(id));
        try {
            for (double facteur : new double[] {2, 2, 3, 1}) {
                RebornCombat.unique.config.set("degats-techniques-style", facteur);
                MoteurReborn.defauts(RebornCombat.unique);
                assertEquals(1.1f, Move.ALL.get("juken_64").mult, "la force d'origine revient");
                Move.ALL.get("ken_lune").mult = 1.6f;   // le moteur recalcule celles qu'il range par rang
                MoteurReborn.forces(RebornCombat.unique);
                for (String id : payantes) assertEquals((id.equals("ken_lune") ? 1.6f : 1.1f) * facteur, Move.ALL.get(id).mult, 1e-5, id);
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
        assertFalse(MoteurReborn.replacer(b, null), "la Percée noire ou le Harpon d'un lanceur tombé ne l'emmène plus");
        assertTrue(MoteurReborn.replacer(pnj, null));
    }

    @Test
    void quiNeCombatPlusNEstNiEnglueNiEnfermeNiSuivi() {
        Arts arts = new Arts();
        assertFalse(MoteurReborn.horsCombat(b));
        assertTrue(MoteurReborn.ralentir(b, true));
        assertTrue(MoteurReborn.prendre(arts, a, b, 1));
        m.issue = Issue.KO;
        MoteurReborn.sort(m.combat, a, b, 1f, "suiton_prison");
        assertFalse(MoteurReborn.horsCombat(b), "tombé à l'instant : il part avec le coup");
        assertFalse(MoteurReborn.prendre(arts, a, b, 1), "mais la bulle ne l'enferme pas");
        assertEquals(List.of(b), Arts.creves, "elle éclate");
        MoteurReborn.avant(m.combat);
        assertTrue(MoteurReborn.horsCombat(b));
        assertFalse(MoteurReborn.ralentir(b, true));
        assertTrue(MoteurReborn.ralentir(b, false), "relâcher, toujours");
        assertFalse(MoteurReborn.horsCombat(pnj));
        assertTrue(MoteurReborn.ralentir(pnj, true) && MoteurReborn.prendre(arts, a, pnj, 1));
    }

    @Test
    void unCaptifEmmeneLoinOuATerreEstRelacheChezLui() {
        Location ici = b.getLocation(), loin = ici.clone().add(80, 0, 0);
        MoteurReborn.relacher(b, ici, 1f, 1);
        assertTrue(Arts.fins.isEmpty() && Proto.diffuses.isEmpty(), "le moteur l'a déjà dit autour de la bulle");
        MoteurReborn.relacher(b, loin, 1f, 1);
        assertEquals(List.of("suiton_prison"), Arts.fins);
        m.ko.add(b);
        MoteurReborn.relacher(b, ici, 1f, 1);
        assertEquals(List.of(STOP), Proto.diffuses, "sa pose de captif s'arrête");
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
        Hakke.DOMES.clear();
        m.combat.inebranlables.add(b);
        assertFalse(MoteurReborn.etourdir(m.combat, b, 20), "pendant les Cinq entailles, rien ne l'interrompt");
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
    void lAuraSePaieChaqueSeconde_etSEteintAvecLaReserve() {
        PState s = m.combat.state(a);
        s.aura = true;
        for (int t = 0; t < 41; t++, m.combat.maintenant++) MoteurReborn.avant(m.combat);
        assertEquals(List.of(320.0, 320.0, 320.0), m.payes, "2 % de la réserve d'un personnage neuf par seconde");
        assertEquals(1, m.combat.aurasMontrees, "renvoyée avant de s'éteindre à l'écran");
        assertTrue(s.aura);
        assertTrue(demander(a, "tai_aura"));
        m.refus.put(Action.TECHNIQUE, "Pas maintenant.");
        assertTrue(demander(a, "tai_aura"), "l'éteindre ne demande aucun droit");
        m.refus.clear();
        m.chakra = 300;
        for (int t = 0; t < 20; t++, m.combat.maintenant++) MoteurReborn.avant(m.combat);
        assertFalse(s.aura);
    }

    @Test
    void uneAuraImpayeeNeBrulePas() {
        PState s = m.combat.state(a);
        RebornCombat.unique.energieCout.put("ken_aura", 700);
        m.chakra = 100;
        assertEquals(50f, MoteurReborn.payer(50f, 700f, a, s, "ken_aura"));
        s.aura = true;   // ce que le moteur fait juste après
        MoteurReborn.avant(m.combat);
        assertFalse(s.aura);
        assertTrue(m.payes.isEmpty());
    }

    /* ------------------------------------------------------------------ endurance */

    @Test
    void uneSeuleEndurance_celleDeReborn() {
        m.endurance = 60;
        PState s = m.combat.state(a);
        MoteurReborn.avant(m.combat);
        assertEquals(50f, s.endurance, "60 points sur 120");
        assertEquals(Long.MAX_VALUE, s.enduranceDes, "le moteur ne la fait plus remonter");
        assertFalse(MoteurReborn.essouffler(a, s));
        assertEquals(60, m.endurance, "ni coup simple ni coup lourd : rien à payer");
        s.saisie = 1;
        assertFalse(MoteurReborn.essouffler(a, s));
        assertEquals(55, m.endurance);
        s.saisie = 2;
        Weapon.STYLES.put(a, LOURD);
        MoteurReborn.essouffler(a, s);
        assertEquals(30, m.endurance);
        assertEquals(25f, s.endurance);
        assertFalse(s.aBout);
        m.endurance = 10;
        MoteurReborn.essouffler(a, s);
        assertEquals(0, m.endurance, "le dernier coup part quand même");
        assertTrue(s.aBout);
    }

    @Test
    void sansEnduranceRebornOuPourUnPnj_laJaugeDuMoteurSert() {
        PState s = m.combat.state(a);
        s.saisie = 1;
        MoteurReborn.avant(m.combat);
        assertTrue(MoteurReborn.essouffler(a, s));
        assertEquals(0, s.enduranceDes);
        m.endurance = 60;
        assertTrue(MoteurReborn.essouffler(pnj, s));
        RebornCombat.unique.endurance = false;
        assertFalse(MoteurReborn.essouffler(a, s));
        assertEquals(60, m.endurance, "endurance.active : false");
    }

    @Test
    void uneCopieTropChereLeDit() {
        PState s = m.combat.state(a);
        RebornCombat.unique.energieCout.put("suiton_canon", 12000);
        m.chakra = 5000;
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

    /** Un serveur déjà installé a sa propre liste techniques-fermees : une famille se ferme par une clé à elle. */
    @Test
    void uneFamilleFermeeNEstQuAuStaff_etNeSeCopiePas() {
        assertNull(TechniquesReservees.refus(a, "kaminari_sphere"));
        RebornCombat.unique.config.set("familles-fermees", List.of("kaminari"));
        reserver();
        assertEquals("Technique fermée sur ce serveur.", TechniquesReservees.refus(a, "kaminari_sphere"));
        assertNull(TechniquesReservees.refus(a, "raiton_dards"));
        assertNull(TechniquesReservees.refus(m.staff("Staff"), "kaminari_sphere"));
        assertNull(MoteurReborn.copiable("kaminari_sphere", b));
        assertFalse(demander(a, "kaminari_sphere"));
        RebornCombat.unique.config.set("familles-fermees", List.of());
        reserver();
        assertTrue(demander(a, "kaminari_sphere"));
        assertEquals("kaminari_sphere", MoteurReborn.copiable("kaminari_sphere", b), "ouverte, elle se copie comme les autres Raiton");
    }

    /** Kaminari était livrée fermée jusqu'au 29/12/2026. Ouverte une fois, seul le staff la referme. */
    @Test
    void kaminariSOuvreUneSeuleFoisParServeur() throws Exception {
        YamlConfiguration livres = new YamlConfiguration();
        livres.loadFromString("# livrée\nfamilles-fermees: []\n# repère\nversion-reglages: 2\n");

        YamlConfiguration ancien = new YamlConfiguration();
        ancien.loadFromString("degats-base: 7\n# en attente\nfamilles-fermees: [\"kaminari\", \"hyoton\"]\n");
        ancien.setDefaults(livres);
        assertTrue(TechniquesReservees.ouvrirKaminari(ancien));
        YamlConfiguration relu = new YamlConfiguration();
        relu.loadFromString(ancien.saveToString());
        assertEquals(List.of("hyoton"), relu.getStringList("familles-fermees"), "le reste de la liste ne bouge pas");
        assertEquals(List.of("livrée"), relu.getComments("familles-fermees").stream().map(String::strip).toList());
        assertEquals(7, relu.getInt("degats-base"));

        relu.setDefaults(livres);
        relu.set("familles-fermees", List.of("kaminari"));   // le staff la referme plus tard
        assertFalse(TechniquesReservees.ouvrirKaminari(relu));
        assertEquals(List.of("kaminari"), relu.getStringList("familles-fermees"));

        YamlConfiguration plusAncien = new YamlConfiguration();
        plusAncien.loadFromString("degats-base: 7\n");
        plusAncien.setDefaults(livres);
        assertTrue(TechniquesReservees.ouvrirKaminari(plusAncien), "le repère se pose aussi : refermer plus tard doit tenir");
        assertEquals(Set.of("degats-base", "version-reglages"), plusAncien.getKeys(false));

        YamlConfiguration illisible = new YamlConfiguration();   // Bukkit rend un fichier abîmé comme un fichier vide
        illisible.setDefaults(livres);
        assertFalse(TechniquesReservees.ouvrirKaminari(illisible), "l'enregistrer effacerait celui du staff");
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
        s.proie = s.lotusCible = s.portee = b;
        s.emportes.add(b);
        s.prison = new Object();
        s.harpon = a.getLocation();
        s.ancre = s.tient = true;
        m.combat.cloue(a, true);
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
        assertNull(s.portee);
        assertNull(s.harpon);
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
        assertNull(s.prison, "sa bulle relâche son captif");
        assertFalse(s.ancre || s.tient || m.combat.cloues.contains(a), "il peut de nouveau bouger et sauter");
    }

    @Test
    void rangerSonStyleParLaRoueAussi() {
        PState s = toutEnCours();
        s.move = null;   // ce que fait le moteur
        m.combat.setStyle(a, 0, true);
        MoteurReborn.avant(m.combat);
        toutEstOublie(s);
        assertFalse(s.ancre || m.combat.cloues.contains(a), "planté pour la Cataracte : il saute de nouveau");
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

    /** Envoyé avant, l'arbre serait celui du compte, vide : le suivant ferait ranger toutes les techniques dans les barres. */
    @Test
    void lArbreAttendLeChoixDuPersonnage() {
        assertTrue(MoteurReborn.arbrePret(a));
        m.personnages.remove(a);
        assertFalse(MoteurReborn.arbrePret(a));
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

    private byte[] visee(double x, double y, double z) {
        return java.nio.ByteBuffer.allocate(37).put((byte) Regles.VISEE).putDouble(x).putDouble(y).putDouble(z).putFloat(1).putFloat(0).putFloat(0).array();
    }

    @Test
    void onNeViseQuAutourDeSoi() {
        assertTrue(MoteurReborn.entree(m.combat, a, visee(130, 64, -200)));
        assertFalse(MoteurReborn.entree(m.combat, a, visee(1000, 64, -200)), "un effet posé à l'autre bout du village");
        assertFalse(MoteurReborn.entree(m.combat, a, visee(Double.NaN, 64, -200)));
        assertFalse(recevoir(a, Regles.VISEE, 1), "message coupé");
        assertTrue(recevoir(a, Regles.TENUE, 1));
    }

    @Test
    void lesDegatsDeQuiEstPartiNePassentPlus() {
        Player parti = MoteurDePapier.faux(Player.class, x -> x.nom().equals("getUniqueId") ? UUID.randomUUID() : null);
        assertFalse(MoteurReborn.sort(m.combat, parti, b, 5f, "suiton_dragon"));
        assertTrue(m.coups.isEmpty());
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

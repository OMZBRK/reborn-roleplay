package fr.reborn.outil.combat;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * La liaison jouée sur un moteur factice de même forme que le vrai (moteur-factice.txt) : chaque accroche appelle la bonne
 * méthode du pont, et une accroche qui manque ou qui se dédouble arrête la livraison.
 */
class TissageTest {

    /** Correctifs, liaison et refus, dans l'ordre d'Adapter. */
    private static Journal tisser(Jar jar, Jar pont) throws Exception {
        Journal j = new Journal();
        new CorrectifsPlugin().appliquer(jar, j);
        new TissagePont(pont).appliquer(jar, j);
        new RefusTiers(pont).appliquer(jar, j);
        return j;
    }

    private static Jar tisse() throws Exception {
        Jar jar = MoteurFactice.moteur();
        assertEquals(List.of(), tisser(jar, MoteurFactice.pont()).erreurs);
        return jar;
    }

    private static List<String> jouer(String corps) throws Exception { return List.copyOf(MoteurFactice.jouer(tisse(), corps)); }

    @Test
    void leJarTisseSeTientEtSeCharge() throws Exception {
        Jar jar = tisse();
        Journal j = new Journal();
        Liens.verifier(jar, List.of(), j);
        assertEquals(List.of(), j.erreurs);
        ClassLoader l = MoteurFactice.charger(jar.entrees);
        for (String n : jar.classes()) Class.forName(n.replace('/', '.'), true, l);
    }

    @Test
    void personneNAppellePlusLesDegatsDuMoteurEnDirect() throws Exception {
        Jar jar = tisse();
        Map<String, Integer> appels = new LinkedHashMap<>();
        for (String n : jar.classes()) {
            if (n.equals(Noms.P + "MoteurReborn")) continue;
            for (MethodNode m : jar.classe(n).methods) for (AbstractInsnNode i : m.instructions) {
                assertFalse(Code.appel(i, Noms.P + "Combat", "damage") || Code.appel(i, Noms.P + "Combat", "degatsMoteur"), n + "." + m.name);
                for (String porte : List.of("corps", "frapper", "sort")) if (Code.appel(i, Noms.P + "MoteurReborn", porte)) appels.merge(porte, 1, Integer::sum);
            }
        }
        assertEquals(Map.of("corps", 1, "frapper", 2, "sort", 4), appels, "coup ; doHits et l'os ; boule, flamme, corbeau et onde");
    }

    @Test
    void unCoupResteUnCoupEtUneTechniqueDitSonNom() throws Exception {
        assertEquals(List.of("corps", "frapper"), jouer("c.doHits(joueur, List.of(pnj), false);"), "le poing, puis l'os");
        assertEquals(List.of("frapper", "frapper"), jouer("c.doHits(joueur, List.of(pnj), true);"));
        assertEquals(List.of("sort clan_uchiha_boule", "sort clan_uchiha_boule", "sort corbeau_feu", "sort"), jouer("""
                Uchiha.eclate(c, joueur, ici, 4f);
                Uchiha.flamme(c, joueur, ici, 1f);
                Tomoe.eclate(c, joueur, ici, 2f);
                c.onde(joueur, ici);
                """));
    }

    @Test
    void lesTechniquesDeClanPaientDansLaReserve() throws Exception {
        String prets = "pl.energieCout.putAll(java.util.Map.of(\"clan_uchiha_copie\", 5000, \"clan_uchiha_royaume\", 9000, \"katon_boule\", 3000));\n";
        assertEquals(List.of("payer katon_boule 6000"), jouer(prets + "c.technique(joueur, s, \"katon_boule\");"));
        assertEquals(List.of("observer", "cibles true", "payer clan_uchiha_copie 10000"), jouer(prets + "Uchiha.observe(c, joueur, s);"));
        assertEquals(List.of("envoyer katon_boule", "payer katon_boule 6000"),
                jouer(prets + "Uchiha.envoie(c, joueur, s, new Uchiha.Copie(\"katon_boule\", \"Boule\"));"));
        assertEquals(List.of("payer clan_uchiha_royaume 18000", "2000.0"), jouer(prets + "Uchiha.royaume(c, joueur, s); recu.add(\"\" + s.energie);"));
        assertEquals(List.of("[refus clan_uchiha_royaume, refus katon_boule]"), jouer(prets + """
                s.energie = 10f;
                Uchiha.DITS.clear();
                Uchiha.royaume(c, joueur, s);
                c.technique(joueur, s, "katon_boule");
                recu.add(Uchiha.DITS.toString());
                """));
    }

    @Test
    void lePnjGardeSaJaugeEtSesCouts() throws Exception {
        assertEquals(List.of("true 70.0", "false 70.0", "true", "vivre false", "71.0", "vivre true", "70.0"), jouer("""
                pl.energieCout.putAll(java.util.Map.of("katon_boule", 4800, "katon_mur", 16000));
                s.energie = 100f;
                recu.add(c.techniquePnj(pnj, s, "katon_boule") + " " + s.energie);
                recu.add(c.techniquePnj(pnj, s, "katon_mur") + " " + s.energie);
                recu.add("" + c.bete.jutsu(s, "katon_boule"));
                c.bete.tick(pnj, s);
                recu.add("" + s.energie);
                s.energie = 70f;
                pl.combat.bete.tick(joueur, s);
                recu.add("" + s.energie);
                """));
    }

    /** Le pont tient chaque tour de combattant (une panne n'arrête que lui), et son départ avant que le moteur n'oublie tout. */
    @Test
    void lePontTientLesToursEtLesDeparts() throws Exception {
        assertEquals(List.of("vivre true", "vivre false", "adieu 0", "1"), jouer("""
                c.present = joueur;
                c.tick();
                c.bete.tick(pnj, s);
                c.cleanup(joueur);
                recu.add("" + c.partis);
                """));
    }

    /** Un {@code teleport} sans cause rend le joueur intouchable et inoffensif chez EssentialsX. */
    @Test
    void lesDeplacementsDuLanceurPassentParLePont() throws Exception {
        assertEquals(List.of("replacer"), jouer("c.passe(joueur, ici);"));
    }

    @Test
    void laRueeDemandeUneCibleDebout() throws Exception {
        assertEquals(List.of("debout", "true"), jouer("recu.add(\"\" + (Hakke.premier(joueur, ici) == pnj));"));
    }

    @Test
    void unFauxDuPontArreteLeMoteur() throws Exception {
        assertEquals(List.of("geler", "enfermer", "deplacer", "autorise clan_uchiha_sharingan", "autorise katon_boule", "envoyer katon_boule",
                "0 false false false 20000.0"), jouer("""
                MoteurReborn.oui = false;
                Arbre arbre = new Arbre();
                c.freeze(pnj, 4);
                Uchiha.emprisonne(c, pnj);
                Hakke.fixe(pnj, ici);
                Uchiha.bascule(c, joueur, s);
                arbre.action(joueur, "katon_boule");
                Uchiha.envoie(c, joueur, s, new Uchiha.Copie("katon_boule", "Boule"));
                recu.add(c.geles + " " + Uchiha.tenu + " " + Uchiha.ouvert + " " + arbre.ouverte + " " + s.energie);
                """));
        assertEquals(List.of("enfermer", "geler", "liberer", "autorise clan_uchiha_sharingan", "autorise katon_boule", "1 false true true"), jouer("""
                Arbre arbre = new Arbre();
                Uchiha.emprisonne(c, pnj);
                Uchiha.reveille(c, pnj, true);
                Uchiha.bascule(c, joueur, s);
                arbre.action(joueur, "katon_boule");
                recu.add(c.geles + " " + Uchiha.tenu + " " + Uchiha.ouvert + " " + arbre.ouverte);
                """));
    }

    @Test
    void lePontReprendLaCopieEtLesTomoe() throws Exception {
        assertEquals(List.of("null", "null", "juken_64", "katon_boule", "2"), jouer("""
                Object[][] vus = {{pnj, "corbeau_feu"}, {pnj, "juken_64_rafale"}, {joueur, "juken_64_rafale"}, {pnj, "katon_boule"}};
                for (Object[] v : vus) {
                    Uchiha.VUS.clear();
                    s.move = Move.get((String) v[1]);
                    Uchiha.tick(c, (LivingEntity) v[0], s);
                    recu.add("" + Uchiha.VUS.get(v[0]));
                }
                recu.add("" + Tomoe.reglage(joueur));
                """), "le pont sait de qui vient la technique");
    }

    @Test
    void lesReglagesPassentParLePontEtDepassentCent() throws Exception {
        assertEquals(List.of("defauts 2 0", "charger 2", "{div_poing=4000, katon_boule=15, juken_kaiten=5000, juken_64=45, clan_uchiha_copie=5000}"), jouer("""
                pl.config.putAll(java.util.Map.of("energie.cout.div_poing", 4000, "energie.cout.juken_kaiten", 5000, "energie.cout.clan_uchiha_copie", 5000));
                pl.energieCout.clear();
                pl.loadSettings();
                recu.add(pl.energieCout.toString());
                """), "defauts juste après la relecture, avant toute lecture");
    }

    @Test
    void laChuteBlesseUnJoueurPasLePnj() throws Exception {
        assertEquals(List.of("false", "true"), jouer("""
                for (LivingEntity e : List.of(joueur, pnj)) {
                    EntityDamageEvent ev = new EntityDamageEvent();
                    ev.cause = EntityDamageEvent.DamageCause.FALL;
                    ev.entite = e;
                    c.dealing = true;
                    c.onDamage(ev);
                    recu.add("" + ev.annule);
                }
                """));
    }

    @Test
    void leBlocageEnCourantDisparuEstDitCorrige() throws Exception {
        Journal j = tisser(MoteurFactice.moteur(), MoteurFactice.pont());
        assertTrue(j.faits.contains("blocage en courant : déjà corrigé par le développeur"), j.faits.toString());
        assertTrue(j.alertes.stream().noneMatch(a -> a.contains("courant")), j.alertes.toString());
    }

    /** Une accroche retirée, renommée, dédoublée ou d'une autre forme : l'erreur la nomme. */
    @Test
    void uneAccrocheQuiManqueArreteLaLivraison() throws Exception {
        String[][] cas = {
                {"0 coup au corps", "return damage(p, t, montant);", "return true;"},
                {"2 coup au corps", "return damage(p, t, montant);", "return damage(p, t, montant) | damage(p, t, 1f);"},
                {"2 effets nommés", " flamme(", " flammes("},
                {"0 regard", " vise(Player p)", " vise(Player p, int n)", "vise(p)", "vise(p, 1)"},
                {"0 déplacement", "e.teleport(ancre)", "ancre.hashCode()"},
                {"Combat.passe", "p.teleport(l)", "p.teleport(l, \"plugin\")"},
                {"Combat.visable", "visable(", "visible("},
                {"Combat.energie", "energie(LivingEntity e", "regen(LivingEntity e", "energie(e, s)", "regen(e, s)"},
                {"Combat.freeze", "freeze(", "gel("},
                {"Uchiha.emprisonne", " emprisonne(", " prison("},
                {"Uchiha.reveille", " reveille(", " reveil("},
                {"Uchiha.bascule", " bascule(", " regard("},
                {"Uchiha.envoie", " envoie(", " lance("},
                {"Uchiha.observe", " observe(", " epie("},
                {"Uchiha.tick introuvable", "static void tick(Combat c, LivingEntity e, PState s)", "static void tick(Combat c, PState s, LivingEntity e)"},
                {"Uchiha.tick : 0 lecture", "copiable(", "copie("},
                {"0 ruée", " premier(", " devant("},
                {"Combat.tickFighter", "tickFighter(", "tour("},
                {"Combat.cleanup", "void cleanup(Player p)", "void cleanup(LivingEntity p)"},
                {"Tomoe.reglage", "int reglage(Player p)", "int reglage(LivingEntity p)"},
                {"Arbre.debloquer", "debloquer(", "ouvrir("},
                {"Combat.techniquePnj", "techniquePnj(", "techniqueBete("},
                {"Bete.jutsu", " jutsu(PState", " sort(PState"},
                {"royaume : coût", "Royaume : pas assez de chakra", "Royaume : chakra insuffisant"},
                {"envoie : coût", "getOrDefault(k.id, 0)", "getOrDefault(k.id, 0) + c.pl.energieCout.size()"},
                {"gratuite : Uchiha.seul", "static void bascule(", "static void seul(PState s) { s.energie -= 5f; }\n    static void bascule("},
                {"loadSettings", "        reloadConfig();\n        energieCout", "        energieCout"},
                {"borne des coûts : Uchiha.borne", "Math.min(100, v)", "Math.min(200, v)"},
                {"borne des coûts : Hakke.couts, 0", "Math.min(100, pl.getInt(\"energie.cout.\" + c[0]", "Math.min(200, pl.getInt(\"energie.cout.\" + c[0]"},
                {"chute des joueurs", "ev.getEntity() instanceof Player ||", "ev.getEntity() != null ||"},
                {"1 commandes", "Tomoe.commande(this, q, a) || ", ""},
                {"2 listes de propositions", "Juken.completion(Debug.completion(List.of(\"style\"), a), a)", "Debug.completion(List.of(\"style\"), a)"},
        };
        Jar pont = MoteurFactice.pont();
        for (String[] c : cas) {
            Journal j = tisser(MoteurFactice.moteur(java.util.Arrays.copyOfRange(c, 1, c.length)), pont);
            assertTrue(j.erreurs.stream().anyMatch(e -> e.contains(c[0])), c[0] + " attendu, reçu " + j.erreurs);
        }
    }

    @Test
    void unPontQuiNeTientPasLeContratEstRefuse() throws Exception {
        String[][] cas = {
                {"MoteurReborn.tomoe(Lorg/bukkit/entity/Player;)I absente", "static int tomoe(Player p) { return 2; }", ""},
                {"MoteurReborn.coutPnj(I)I absente", "static int coutPnj(int cout) { return cout / 160; }", "static float coutPnj(float cout) { return cout; }"},
                {"MoteurReborn.geler(Lorg/bukkit/entity/LivingEntity;)Z doit être", "static boolean geler(", "private static boolean geler("},
                {"StylesReserves.permis", "static boolean permis(", "boolean permis("},
                {"ContenuTiers.completionJuken", "completionJuken(", "propositionsJuken("},
        };
        for (String[] c : cas) {
            Journal j = tisser(MoteurFactice.moteur(), MoteurFactice.pont(c[1], c[2]));
            assertTrue(j.erreurs.stream().anyMatch(e -> e.contains(c[0])), c[0] + " attendu, reçu " + j.erreurs);
        }
    }
}

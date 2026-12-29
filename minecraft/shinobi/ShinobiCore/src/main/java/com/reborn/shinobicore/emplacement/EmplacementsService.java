package com.reborn.shinobicore.emplacement;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.CombatService;
import com.reborn.shinobicore.api.CombatService.CatalogueCombat;
import com.reborn.shinobicore.api.CombatService.TechniqueCombat;
import com.reborn.shinobicore.api.JournalService.Categorie;
import com.reborn.shinobicore.character.ShinobiCharacter;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Case;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Etat;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Places;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Rang;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Reglages;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Resultat;
import com.reborn.shinobicore.etat.Verrous;
import com.reborn.shinobicore.journal.Journal;
import com.reborn.shinobicore.technique.Ability;
import com.reborn.shinobicore.technique.Difficulty;
import com.reborn.shinobicore.technique.ExecutionType;
import com.reborn.shinobicore.technique.JutsuRank;
import com.reborn.shinobicore.technique.MinigameType;
import com.reborn.shinobicore.technique.Mudra;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * Les huit techniques d'un personnage (docs/gameplay/EMPLACEMENTS_TECHNIQUES.md). Le serveur décide de tout : ce que le
 * personnage connaît, ce qu'il a posé, ce qui part en combat ; le mod affiche ({@link EmplacementsCanal}).
 *
 * <p>Les techniques viennent du moteur de combat, qui les donne lui-même ({@link #catalogue}) : une technique ajoutée par
 * un développeur apparaît seule, avec un rang déduit de sa place. Celles de nature entrent aussi au catalogue
 * d'apprentissage. Règles pures dans {@link EmplacementsRegles}, réglages dans {@code techniques.yml}. Livré éteint : tant
 * que {@link #actif} est faux, rien n'est refusé. Fil principal seulement.
 */
public final class EmplacementsService {

    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,48}");
    private static final int MAITRISE_MAX = 100;

    private final ShinobiCore plugin;
    private final ReglagesTechniques fichier;
    private final EmplacementsCanal canal;
    private Reglages reglages;
    /** Null tant qu'aucun moteur de combat ne s'est présenté. */
    private CatalogueCombat catalogue;
    /** Identifiants donnés par le combat la dernière fois qu'il s'est présenté. */
    private Set<String> duCombat = Set.of();
    /** Essai libre des développeurs : en mémoire, oublié à la déconnexion. */
    private final Set<UUID> libres = new HashSet<>();

    public EmplacementsService(ShinobiCore plugin) {
        this.plugin = plugin;
        try (InputStream in = plugin.getResource(ReglagesTechniques.FICHIER)) {
            this.fichier = new ReglagesTechniques(plugin.getDataFolder(), new String(in.readAllBytes(), StandardCharsets.UTF_8),
                    plugin.getLogger());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        this.canal = new EmplacementsCanal(plugin, this);
        fichier.relire();
        this.reglages = fichier.reglages();
    }

    public void demarrer() {
        canal.demarrer();
        PluginCommand pc = plugin.getCommand("emplacements");
        if (pc == null) {
            plugin.getLogger().warning("Commande 'emplacements' absente du plugin.yml.");
            return;
        }
        EmplacementsCommand c = new EmplacementsCommand(plugin, this);
        pc.setExecutor(c);
        pc.setTabCompleter(c);
    }

    public void arreter() { canal.arreter(); }

    /** {@code /sc reload} : {@code techniques.yml} relu ; illisible, les réglages d'avant restent. */
    public void recharger() { if (fichier.relire()) appliquer(); }

    private void appliquer() {
        reglages = fichier.reglages();
        fiches();
        canal.pousserATous();
    }

    /* ================================================================ lectures */

    /** Le système est-il allumé ({@code /emplacements systeme on}) ? */
    public boolean actif() { return reglages.actif(); }

    /** Un moteur de combat s'est-il présenté depuis le démarrage ? Sans lui, aucune de ses techniques n'est au catalogue. */
    public boolean combatVu() { return !duCombat.isEmpty(); }

    /** Cette technique vient-elle du moteur de combat (et non des fichiers de ShinobiAbilities) ? */
    public boolean duCombat(String id) { return id != null && duCombat.contains(id.trim().toLowerCase(Locale.ROOT)); }

    Reglages reglages() { return reglages; }

    /** En essai libre ({@code /emplacements libre}) ; rien à voir avec {@link Places#libre}, des emplacements sans rang. */
    boolean libre(Player p) { return libres.contains(p.getUniqueId()); }

    /** Les emplacements s'appliquent-ils à ce joueur ? Sans moteur de combat rien n'est refusé : aucune barre à imposer. */
    boolean impose(Player p) { return actif() && combatPresent() && !libre(p); }

    boolean combatPresent() { return catalogue != null; }

    ShinobiCharacter perso(Player p) {
        return plugin.characters() == null ? null : plugin.characters().getActive(p.getUniqueId());
    }

    /** Toutes les techniques du combat, par identifiant : relues à chaque besoin, la liste change avec {@code /combat reload}. */
    Map<String, TechniqueCombat> techniques() {
        Map<String, TechniqueCombat> l = new LinkedHashMap<>();
        if (catalogue == null) return l;
        for (TechniqueCombat t : catalogue.techniques()) {
            if (t != null && t.id() != null && ID.matcher(t.id()).matches()) l.putIfAbsent(t.id(), t);
        }
        return l;
    }

    Rang rang(TechniqueCombat t) {
        Rang r = reglages.rangs().get(t.id());
        return r != null ? r : EmplacementsRegles.rangDeduit(nature(t) != null, t.palier(), t.points());
    }

    static String nature(TechniqueCombat t) { return EmplacementsRegles.nature(t.nature(), t.id()); }

    /**
     * Une nature s'apprend (parchemin, séances, staff) ; le reste, c'est le combat qui le dit : payé dans son arbre, ouvert à
     * ce clan. Même à 0 point : un style réservé a aussi des techniques gratuites. Il ne répond que pour un joueur en ligne
     * sur ce personnage : {@code p} null = supposée ouverte.
     */
    boolean connue(Player p, ShinobiCharacter c, TechniqueCombat t) { return connue(catalogue, p, c.knowsAbility(t.id()), t); }

    static boolean connue(CatalogueCombat catalogue, Player p, boolean apprise, TechniqueCombat t) {
        return (nature(t) == null || apprise) && (p == null || catalogue != null && catalogue.debloquee(p, t.id()));
    }

    Etat etat(ShinobiCharacter c) {
        Places places = reglages.places();
        return new Etat(places.libre(), places.cases(c == null ? List.of() : c.techniquesPosees()),
                c == null || c.jetonsTechnique() < 0 ? reglages.jetonsDepart() : c.jetonsTechnique(),
                c == null ? 0 : c.techniqueChangeeLe());
    }

    /** {@link EmplacementsRegles#perdue} ; sans moteur de combat on ne sait rien : aucune case n'est déclarée perdue. */
    boolean perdue(Player p, ShinobiCharacter c, Case k, Map<String, TechniqueCombat> techniques) {
        if (k.vide() || catalogue == null) return false;
        TechniqueCombat t = techniques.get(k.id());
        return EmplacementsRegles.perdue(reglages.places().libre(), k, t == null ? null : rang(t),
                t != null && horsArbre(catalogue, p, t), t != null && connue(p, c, t));
    }

    /** L'arbre n'y peut rien : une nature, une technique gratuite, ou celle d'un clan que ce personnage n'a plus. */
    static boolean horsArbre(CatalogueCombat catalogue, Player p, TechniqueCombat t) {
        return nature(t) != null || t.points() <= 0 || p != null && !catalogue.permise(p, t.id());
    }

    long attente(ShinobiCharacter c) {
        return EmplacementsRegles.attente(c.techniqueChangeeLe(), System.currentTimeMillis(), reglages.delaiMs());
    }

    /** Pourquoi ce joueur ne peut pas régler ses emplacements maintenant, ou null : tout se règle hors combat. */
    String verrou(Player p) {
        String r = Verrous.changementPerso(p.getUniqueId());
        CombatService combat = plugin.combat();
        if (r != null || combat == null) return r;
        if (combat.enStyle(p)) return "Range ton style d'abord.";
        return combat.enGeste(p) ? "Termine ton geste d'abord." : null;
    }

    /* ================================================================ moteur de combat (CombatServiceImpl) */

    /** Le moteur se présente, à son démarrage et après chaque rechargement ; null quand il s'arrête. */
    public void catalogue(CatalogueCombat c) {
        catalogue = c;
        if (c != null) fiches();   // sinon elles restent : une séance en cours ne doit pas perdre sa technique
        canal.pousserATous();
    }

    /**
     * null = la technique part ; sinon une phrase courte prête à afficher. Une nature fermée l'est aussi quand les
     * emplacements sont éteints ; l'essai libre du staff passe toujours.
     */
    public String refusTechnique(Player p, String id) {
        if (p == null) return null;
        ShinobiCharacter c = perso(p);
        if (!libre(p) && EmplacementsRegles.fermee(EmplacementsRegles.nature(null, id)) && (c == null || !c.knowsAbility(id))) {
            return "Cette technique n'est pas encore ouverte.";
        }
        if (!impose(p)) return null;
        if (c == null) return "Choisis d'abord un personnage.";
        TechniqueCombat t = techniques().get(id);
        boolean connue = t != null && connue(p, c, t);
        if (t != null && !connue && nature(t) == null) return !horsArbre(catalogue, p, t)
                ? "Débloque d'abord cette technique dans l'arbre (F9)." : "Cette technique n'est pas ouverte à ton personnage.";
        return EmplacementsRegles.refusLancer(etat(c), id, t == null ? null : rang(t), connue);
    }

    /** La technique vient de partir. Donner de la maîtrise apprend la technique : il faut donc déjà la connaître. */
    public void lancee(Player p, String id) {
        ShinobiCharacter c = p == null ? null : perso(p);
        if (c == null || !c.knowsAbility(id) || c.abilityMastery(id) >= MAITRISE_MAX) return;
        TechniqueCombat t = techniques().get(id);
        if (t != null && nature(t) != null) c.addAbilityMastery(id, 1);
    }

    /**
     * Une fiche d'apprentissage par technique de nature du combat, pour les parchemins, les séances et la fiche du joueur.
     * Jamais lançable par l'ancien système ({@code PHYSICAL}). Pas de fiche pour les coups de style : elle changerait les
     * étiquettes de leurs dégâts. Pas de fiche non plus pour une nature fermée : aucun parchemin ne la montre.
     */
    private void fiches() {
        if (catalogue == null) return;
        Map<String, TechniqueCombat> l = techniques();
        duCombat = Set.copyOf(l.keySet());
        List<Ability> fiches = new ArrayList<>();
        for (TechniqueCombat t : l.values()) if (t.nature() != null && !EmplacementsRegles.fermee(t.nature())) fiches.add(fiche(t, rang(t)));
        plugin.techniques().complement(fiches);
    }

    static Ability fiche(TechniqueCombat t, Rang r) {
        JutsuRank rang = JutsuRank.from(r.name());   // S = HIDEN
        return new Ability(t.id(), nom(t), "ninjutsu/" + t.nature(), rang, ExecutionType.PHYSICAL, MinigameType.MUDRA,
                Difficulty.MEDIUM, Mudra.suiteStable(t.id(), rang.defaultMudraCount()), List.of(),
                EmplacementsRegles.sansSignes(t.description()), null, List.of(), null);
    }

    /** Sans le « [B] » que le combat écrit devant certains noms : le rang s'affiche à côté, et le staff peut le changer. */
    static String nom(TechniqueCombat t) {
        String s = t.nom() == null ? "" : t.nom().replaceFirst("^\\s*\\[[DCBAS]]\\s*", "");
        return s.isBlank() ? nom(t.id()) : s;
    }

    /** Nom de repli d'une technique que le combat ne connaît plus : {@code katon_boule} → « Katon boule ». */
    static String nom(String id) {
        String s = id.replace('_', ' ').trim();
        return s.isEmpty() ? id : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /* ================================================================ demandes du joueur (canal) */

    /** Pourquoi une demande de ce joueur est refusée d'entrée, ou null. */
    private String refus(Player p) {
        if (!actif()) return "Les emplacements sont éteints.";
        if (!combatPresent()) return "Le combat est fermé : rien à poser.";
        if (libre(p)) return "Essai libre : rien à poser.";
        if (perso(p) == null) return "Choisis d'abord un personnage.";
        return verrou(p);
    }

    Resultat poser(Player p, int n, String id, boolean jeton) {
        String refus = refus(p);
        if (refus != null) return Resultat.refus(refus);
        ShinobiCharacter c = perso(p);
        Map<String, TechniqueCombat> l = techniques();
        TechniqueCombat t = l.get(id);
        if (t == null) return Resultat.refus("Cette technique n'est pas disponible.");
        Etat avant = etat(c);
        Resultat r = EmplacementsRegles.poser(avant, n, id, rang(t), connue(p, c, t), k -> perdue(p, c, k, l), jeton,
                System.currentTimeMillis(), reglages.delaiMs());
        if (r.ok()) {
            ranger(c, r.etat(), r.paye());
            if (r.paye()) Journal.entree(Categorie.JOUEUR, "TECHNIQUE_CHANGEE").acteur(p).ciblePersonnage(c.ownerId(), c.id())
                    .detail(avant.cases().get(n).id() + " → " + id + " · jetons restants : " + r.etat().jetons()).ecrire();
        }
        return r;
    }

    Resultat echanger(Player p, int a, int b) {
        String refus = refus(p);
        if (refus != null) return Resultat.refus(refus);
        ShinobiCharacter c = perso(p);
        Resultat r = EmplacementsRegles.echanger(etat(c), a, b);
        if (r.ok()) ranger(c, r.etat(), false);
        return r;
    }

    /** Cases, date et jetons dans le personnage, puis une sauvegarde. Un solde jamais touché reste au réglage du serveur. */
    private void ranger(ShinobiCharacter c, Etat e, boolean jetons) {
        c.setTechniques(EmplacementsRegles.lignes(e.cases()), e.changeeLe(), jetons ? e.jetons() : c.jetonsTechnique());
        plugin.characters().save(c);
    }

    /**
     * Vide les emplacements d'une technique retirée pour de bon ({@link EmplacementsRegles#RETIREES}), une fois par
     * personnage : après, elle n'y est plus. Rien ne dit quelle case un jeton a payée : un seul est rendu, à celui qui a déjà
     * payé un changement.
     */
    void nettoyer(Player p, Map<String, TechniqueCombat> techniques) {
        ShinobiCharacter c = techniques.isEmpty() || !impose(p) ? null : perso(p);
        if (c == null) return;
        List<String> avant = c.techniquesPosees(), apres = EmplacementsRegles.sansRetirees(avant, techniques.keySet());
        if (apres.equals(avant)) return;
        boolean paye = c.techniqueChangeeLe() > 0;
        c.setTechniques(apres, c.techniqueChangeeLe(), paye ? EmplacementsRegles.jetons(etat(c).jetons(), 1) : c.jetonsTechnique());
        plugin.characters().save(c);
        Journal.entree(Categorie.JOUEUR, "TECHNIQUE_RETIREE").acteur(p).ciblePersonnage(c.ownerId(), c.id())
                .detail(avant + " → " + apres + (paye ? " · 1 jeton rendu" : "")).ecrire();
        long n = IntStream.range(0, avant.size()).filter(i -> !avant.get(i).equals(apres.get(i))).count();
        p.sendMessage(EmplacementsCommand.TITRE + (n == 1 ? "Une technique que tu avais posée n'existe plus : sa touche est libre"
                : n + " techniques que tu avais posées n'existent plus : leurs touches sont libres")
                + (paye ? ", et un jeton t'est rendu." : "."));
    }

    /* ================================================================ staff (EmplacementsCommand) */

    /** Le joueur en ligne sur ce personnage, ou null. */
    static Player joueur(ShinobiCore plugin, ShinobiCharacter c) {
        Player p = Bukkit.getPlayer(c.ownerId());
        ShinobiCharacter actif = p == null ? null : plugin.characters().getActive(p.getUniqueId());
        return actif != null && actif.id().equals(c.id()) ? p : null;
    }

    Resultat poserStaff(ShinobiCharacter c, int n, TechniqueCombat t) {
        if (t != null && !connue(joueur(plugin, c), c, t)) return Resultat.refus(nom(t) + " : technique inconnue de ce personnage.");
        Resultat r = EmplacementsRegles.poserStaff(etat(c), n, t == null ? null : t.id(), t == null ? null : rang(t));
        if (r.ok()) {
            ranger(c, r.etat(), false);
            montrer(c);
        }
        return r;
    }

    public int soldeJetons(ShinobiCharacter c) { return etat(c).jetons(); }

    /**
     * Donne ({@code n} négatif : reprend) des jetons ; faux si la fiche n'a pas pu être écrite, rien n'a alors changé. Le staff
     * passe par {@link com.reborn.shinobicore.jetons.JetonsService}, qui écrit au journal et prévient le joueur.
     */
    public boolean jetons(ShinobiCharacter c, int n) {
        Etat e = etat(c);
        int avant = c.jetonsTechnique();
        c.setTechniques(c.techniquesPosees(), e.changeeLe(), EmplacementsRegles.jetons(e.jetons(), n));
        plugin.characters().save(c);
        boolean ecrit = !c.dirty();   // save ne marque « propre » que ce qui est vraiment sur le disque
        if (!ecrit) c.setTechniques(c.techniquesPosees(), e.changeeLe(), avant);
        montrer(c);
        return ecrit;
    }

    void effacerDelai(ShinobiCharacter c) {
        c.setTechniques(c.techniquesPosees(), 0, c.jetonsTechnique());
        plugin.characters().save(c);
        montrer(c);
    }

    /** Une technique vient d'être apprise ou oubliée par une commande : sauvegarde et mod prévenu. */
    void changee(ShinobiCharacter c) {
        plugin.characters().save(c);
        montrer(c);
    }

    private void montrer(ShinobiCharacter c) {
        Player p = joueur(plugin, c);
        if (p == null) return;
        canal.pousser(p, true);
        if (impose(p)) canal.etat(p);
    }

    /** Faux si {@code techniques.yml} n'a pas pu être écrit : rien n'a changé. */
    boolean allumer(boolean oui) { return regler("actif", oui); }

    /** {@code rang} null = revenir à la valeur livrée, sinon au rang déduit. */
    boolean regler(TechniqueCombat t, Rang rang) { return regler("rangs." + t.id(), rang == null ? null : rang.name()); }

    private boolean regler(String cle, Object valeur) {
        if (!fichier.ecrire(cle, valeur)) return false;
        appliquer();
        return true;
    }

    /** Bascule l'essai libre d'un joueur ; rend le nouvel état. */
    boolean basculerLibre(Player p) {
        boolean oui = libres.add(p.getUniqueId());
        if (!oui) libres.remove(p.getUniqueId());
        canal.pousser(p, true);
        return oui;
    }

    void oublier(UUID joueur) { libres.remove(joueur); }
}

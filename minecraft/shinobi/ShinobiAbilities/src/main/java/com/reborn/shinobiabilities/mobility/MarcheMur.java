package com.reborn.shinobiabilities.mobility;

import com.reborn.shinobiabilities.CoreServices;
import com.reborn.shinobiabilities.mobility.MurRegles.AllureMur;
import com.reborn.shinobiabilities.mobility.MurRegles.BudgetVitesse;
import com.reborn.shinobiabilities.mobility.MurRegles.Compteurs;
import com.reborn.shinobiabilities.mobility.MurRegles.Permis;
import com.reborn.shinobiabilities.mobility.MurRegles.Reglages;
import com.reborn.shinobicore.api.EtatService;
import com.reborn.shinobicore.api.InventoryService;
import com.reborn.shinobicore.api.JournalService;
import com.reborn.shinobicore.api.ModificateurService;
import com.reborn.shinobicore.api.etat.Capacite;
import com.reborn.shinobicore.api.etat.Verdict;
import com.reborn.shinobicore.character.ShinobiCharacter;
import com.reborn.shinobicore.journal.Journal;
import com.reborn.shinobicore.util.Players;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * <b>Marche sur les murs, la mobilité</b> (lot 5, étape C1b, Game Plan n° 17) : ce que la fonctionnalité ajoute au
 * moteur de {@link MurTest} (canal, tenue au mur, coins, retraits), qui l'appelle aux endroits utiles. Le diagnostic
 * du staff ({@code /murtest}) et la fonctionnalité se lisent ainsi séparément ; les règles pures sont dans
 * {@link MurRegles} (réglages, allure, débit, budget de vitesse).
 *
 * <h2>Permis automatique</h2>
 * Sur le patron de {@link MarcheEau} : toutes les {@value #PERIODE} ticks, chaque joueur qui écoute le canal est jugé
 * ({@link #raison}). Éligible : personnage actif qui a débloqué {@link MobilityActionSlot#MARCHE_MUR} (parcours
 * récompensé ou {@code /sa unlock}, sans voie exigée), survie ou aventure, capacité {@code MOBILITE} accordée,
 * modificateur {@code MARCHE_MUR} non refusé, chakra non vide. Le permis n'est poussé qu'à un changement
 * ({@link MurTest#accorder}) : accordé avec les vitesses ({@code vm}, {@code vc}) et la course exigée ({@code ce}),
 * retiré avec sa raison courte ({@code r}). Un joueur qui n'a jamais eu le permis ne reçoit rien. Quand les vitesses de
 * la config changent, le permis forcé du staff est renvoyé lui aussi ({@link MurTest#renvoyerForce}).
 *
 * <h2>Au mur</h2>
 * <ul>
 *   <li><b>Accroche</b> ({@link #refusAccroche}) : en plus des contrôles du moteur, l'éligibilité relue, la course de
 *       chakra active si {@code course-exigee} (la Voie du Flux court aussi par {@link NarutoRun}). Acceptée, elle paie
 *       d'avance une fenêtre de chakra ({@link #debut}) ; après un lâcher « Trop vite. », elle est refusée
 *       {@value #PAUSE_VITESSE} ticks ;</li>
 *   <li><b>Contrôle</b> ({@link #controler}, toutes les {@value MurRegles#PERIODE_CONTROLE} ticks) : le déplacement
 *       réel en 3D sur la fenêtre est comparé au budget de vitesse ({@link MurRegles#budgetDistance}) ;
 *       {@value MurRegles#DEPASSEMENTS_MAX} dépassements de suite font lâcher (« Trop vite. ») et écrivent une ligne
 *       au journal staff. Puis le chakra de la fenêtre est débité en part de la réserve, selon l'allure
 *       ({@link MurRegles#allureMur}), sans creuser la satiété ({@code consumeEntretien}) ; réserve épuisée : on lâche
 *       (« Plus de chakra. ») et le permis tombe jusqu'à ce que le chakra remonte ({@link MurRegles#chakraPermet}). La
 *       réserve n'est jamais débitée jusqu'à zéro ({@link MurRegles#peutDebiter}) : le joueur tombe, il n'est pas KO ;</li>
 *   <li><b>Coup reçu</b> : {@link #lacheAuCoup} dit si {@link MurTest} doit lâcher ;</li>
 *   <li><b>Bond depuis le mur</b> (20/12, {@link #payerBond}) : sa vitesse part dans le permis ({@code vb},
 *       {@code bond-vitesse}, 0 le ferme) ; chaque bond paie {@code bond-chakra-pourcent} de la réserve et attend
 *       {@code bond-recharge-ticks} après le précédent. La raccroche qui suit n'exige pas la course
 *       ({@link #refusAccroche}).</li>
 * </ul>
 * Sous le permis forcé du staff ({@code /murtest on}) : ni déblocage, ni chakra, ni course, ni lâcher au coup ; le
 * budget de vitesse s'applique.
 */
public final class MarcheMur {

    /** Période du jugement des permis (ticks). */
    private static final int PERIODE = 5;
    /** Toutes les combien de passes on oublie les joueurs partis (garde, la déconnexion les retire déjà). */
    private static final int PASSES_MENAGE = 240;
    /** Pause avant de pouvoir se raccrocher après un lâcher pour vitesse (ticks). */
    private static final int PAUSE_VITESSE = 100;

    static final String R_DESACTIVEE = "Marche sur les murs désactivée.";
    static final String R_PAS_DEBLOQUEE = "Marche sur les murs non débloquée.";
    static final String R_MODE = "Passe en survie ou en aventure.";
    static final String R_PERSONNAGE = "Pas de personnage actif.";
    static final String R_HORS_JEU = "Hors jeu.";
    static final String R_KO = "Tu es au KO.";
    static final String R_ETAT = "Ton état ne permet pas la mobilité.";
    static final String R_SURCHARGE = "Trop chargé.";
    static final String R_CHAKRA = "Plus de chakra.";
    static final String R_COURSE = "Il faut courir (course de chakra).";
    static final String R_VITESSE = "Trop vite.";
    static final String R_BOND_RECHARGE = "Pas encore.";
    static final String R_BOND_FERME = "Le bond n'est pas ouvert.";

    private final JavaPlugin plugin;
    private final CoreServices core;
    private final MobilityModule mobility;
    private final MurTest mur;

    /** Le dernier permis poussé à chaque joueur ; absent : rien n'a jamais été envoyé (le mod part sans permis). */
    private final Map<UUID, Permis> dernier = new HashMap<>();
    /** Personnages dont la réserve est épuisée : le permis attend que le chakra remonte, même après une reconnexion. */
    private final Set<UUID> coupes = new HashSet<>();
    /** Les mesures de chaque marcheur, de l'accroche au lâcher. */
    private final Map<UUID, Mesure> mesures = new HashMap<>();
    /** Tick du serveur jusqu'auquel l'accroche est refusée après « Trop vite. ». */
    private final Map<UUID, Integer> tropVite = new HashMap<>();
    /** Tick du serveur à partir duquel un nouveau bond est permis. */
    private final Map<UUID, Integer> repriseBond = new HashMap<>();
    /** Le permis forcé du staff à la dernière passe : s'il change (config rechargée), il est renvoyé à ses porteurs. */
    private Permis dernierForce;
    private BukkitTask tache;
    private int passes;
    private ModificateurService modifs;

    /** La position et l'heure de la dernière mesure d'un marcheur, et sa suite de dépassements. */
    private static final class Mesure {
        World monde;
        double x, y, z;
        long nanos;
        final BudgetVitesse budget = new BudgetVitesse();

        Mesure(Location l) { poser(l); }

        void poser(Location l) {
            monde = l.getWorld();
            x = l.getX();
            y = l.getY();
            z = l.getZ();
            nanos = System.nanoTime();
        }
    }

    MarcheMur(JavaPlugin plugin, CoreServices core, MobilityModule mobility, MurTest mur) {
        this.plugin = plugin;
        this.core = core;
        this.mobility = mobility;
        this.mur = mur;
    }

    /* ================================================================ réglages */

    /** Les réglages {@code mobility.marche-mur}, relus à chaque appel (un rechargement de la config s'applique). */
    Reglages reglages() {
        FileConfiguration c = plugin.getConfig();
        Reglages d = Reglages.DEFAUT;
        String k = "mobility.marche-mur.";
        String pct = k + "chakra-pourcent-par-seconde.";
        return new Reglages(
                c.getBoolean(k + "enabled", d.actif()),
                c.getBoolean(k + "course-exigee", d.courseExigee()),
                c.getDouble(k + "vitesse-marche", d.vitesseMarche()),
                c.getDouble(k + "vitesse-course", d.vitesseCourse()),
                c.getDouble(pct + "immobile", d.pctImmobile()),
                c.getDouble(pct + "marche", d.pctMarche()),
                c.getDouble(pct + "course", d.pctCourse()),
                c.getBoolean(k + "coup-fait-tomber", d.lacheAuCoup()),
                c.getDouble(k + "tolerance-vitesse", d.tolerance()),
                c.getDouble(k + "bond-vitesse", d.bondVitesse()),
                c.getDouble(k + "bond-chakra-pourcent", d.bondPct()),
                c.getInt(k + "bond-recharge-ticks", d.bondRecharge()),
                c.getInt(k + "bond-enchaine-ticks", d.bondEnchaine())).bornes();
    }

    /** Le permis forcé du staff, aux vitesses de la config. */
    Permis permisForce() {
        Reglages r = reglages();
        return Permis.force(r.vitesseMarche(), r.vitesseCourse(), r.bondVitesse(), r.bondRecharge()).enchaine(r.bondEnchaine());
    }

    /** Un coup reçu fait-il lâcher ({@code coup-fait-tomber}) ? */
    boolean lacheAuCoup() {
        return reglages().lacheAuCoup();
    }

    /* ================================================================ cycle de vie */

    void demarrer() {
        if (tache == null) tache = plugin.getServer().getScheduler().runTaskTimer(plugin, this::boucle, 20L, PERIODE);
    }

    void arreter() {
        if (tache != null) {
            tache.cancel();
            tache = null;
        }
        dernier.clear();
        coupes.clear();
        mesures.clear();
        tropVite.clear();
        repriseBond.clear();
        dernierForce = null;
    }

    /** Le joueur part, ou son permis doit être réévalué de zéro (fin du permis forcé) : on oublie ce qu'il a reçu. */
    void oublier(UUID id) {
        dernier.remove(id);
        mesures.remove(id);
        tropVite.remove(id);
        repriseBond.remove(id);
    }

    /* ================================================================ permis */

    private void boucle() {
        passes++;
        if (passes % 4 == 1) modifs = Bukkit.getServicesManager().load(ModificateurService.class);
        if (passes % PASSES_MENAGE == 0) {
            dernier.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
            tropVite.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
            repriseBond.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
        }
        Reglages r = reglages();
        Permis force = permisForce();
        if (!force.equals(dernierForce)) {
            dernierForce = force;
            mur.renvoyerForce(force);
        }
        for (Player p : Bukkit.getOnlinePlayers()) evaluer(p, r);
    }

    /** Juge le permis du joueur tout de suite (après un lâcher pour chakra, par exemple) et le pousse s'il a changé. */
    void evaluer(Player p) {
        evaluer(p, reglages());
    }

    private void evaluer(Player p, Reglages r) {
        UUID id = p.getUniqueId();
        if (!p.isOnline() || !p.getListeningPluginChannels().contains(MurRegles.CANAL)) return;   // client sans le mod récent
        String refus = raison(p, r);
        Permis voulu = refus != null ? Permis.retire(refus)
                : Permis.accorde(r.vitesseMarche(), charge(id) ? r.vitesseMarche() : r.vitesseCourse(), r.courseExigee(),
                        r.bondVitesse(), r.bondRecharge()).enchaine(r.bondEnchaine());
        Permis avant = dernier.get(id);
        if (Objects.equals(avant, voulu)) return;
        // jamais eu de permis : le mod n'en a pas, rien à lui dire
        if (avant == null && !voulu.on()) return;
        dernier.put(id, voulu);
        mur.accorder(p, voulu);
    }

    /** Chargé (palier 1 de la sacoche) : le mur reste permis, sans la vitesse de course. */
    private boolean charge(UUID id) {
        return core.inventory() != null && core.inventory().palier(id) >= InventoryService.CHARGE;
    }

    /**
     * Pourquoi le joueur ne peut pas marcher sur les murs maintenant (null : rien ne s'y oppose). Le déblocage est lu
     * tôt : un joueur qui ne l'a pas ne coûte qu'une lecture de personnage et d'ensemble.
     */
    String raison(Player p, Reglages r) {
        if (!r.actif()) return R_DESACTIVEE;
        UUID id = p.getUniqueId();
        ShinobiCharacter c = Players.active(core.characters(), p);
        if (c == null) return R_PERSONNAGE;
        if (!mobility.toggles().isEnabled(c.id(), MobilityActionSlot.MARCHE_MUR)) return R_PAS_DEBLOQUEE;
        GameMode gm = p.getGameMode();
        if (gm != GameMode.SURVIVAL && gm != GameMode.ADVENTURE) return R_MODE;
        if (core.ko() != null) {
            if (core.ko().isOutOfPlay(id)) return R_HORS_JEU;
            if (core.ko().isKo(id)) return R_KO;
        }
        EtatService etats = EtatService.get();
        if (etats != null) {
            Verdict v = etats.verifier(id, Capacite.MOBILITE);
            // la garde ne retire pas le permis : elle se tient au mur (combat au mur, 22/12)
            if (v != null && !v.ok() && etats.etat(id).controle() != com.reborn.shinobicore.api.etat.Controle.GARDE) {
                return v.refus() != null ? v.refus() : R_ETAT;
            }
        } else if (core.ko() != null && core.ko().mobilityDenial(id) != null) {
            return core.ko().mobilityDenial(id);
        }
        if (core.surcharge(p)) return R_SURCHARGE;
        if (modifs != null) {
            String refusModif = modifs.raison(id, "MARCHE_MUR");
            if (refusModif != null) return refusModif;
        }
        boolean coupe = coupes.contains(c.id());
        // après une coupure, la réserve doit aussi payer la fenêtre la plus chère : un débit réglé très haut dépasse 1 %
        double pctMax = Math.max(r.pctCourse(), Math.max(r.pctMarche(), r.pctImmobile()));
        if (!MurRegles.chakraPermet(c.chakra().current(), c.chakra().max(), coupe)
                || coupe && !MurRegles.peutDebiter(c.chakra().current(),
                        MurRegles.coutChakra(c.chakra().max(), pctMax, MurRegles.PERIODE_CONTROLE / 20.0))) {
            coupes.add(c.id());
            return R_CHAKRA;
        }
        if (coupe) coupes.remove(c.id());
        return null;
    }

    /* ================================================================ au mur */

    /**
     * Refus d'une accroche neuve sous le permis automatique (null : acceptée par la mobilité ; le moteur juge
     * ensuite la paroi). L'éligibilité est relue, puis la pause qui suit un lâcher pour vitesse, puis la course de
     * chakra si elle est exigée, sauf pour une raccroche en plein bond ({@code bond}).
     */
    String refusAccroche(Player p, boolean bond) {
        Reglages r = reglages();
        String refus = raison(p, r);
        if (refus != null) return refus;
        Integer reprise = tropVite.get(p.getUniqueId());
        if (reprise != null) {
            if (Bukkit.getCurrentTick() < reprise) return R_VITESSE;
            tropVite.remove(p.getUniqueId());
        }
        if (!bond && r.courseExigee() && (mobility.narutoRun() == null || !mobility.narutoRun().isActive(p))) return R_COURSE;
        return null;
    }

    /** Vitesse du bond des réglages (blocs par seconde ; 0 : fermé). */
    double vitesseBond() {
        return reglages().bondVitesse();
    }

    /**
     * Un bond depuis le mur : ouvert par les réglages, recharge passée, puis chakra payé (sauf permis forcé du staff,
     * qui n'attend que la recharge). Rend la raison d'un refus, ou null : le bond est payé et la recharge repart.
     */
    String payerBond(Player p, boolean force) {
        Reglages r = reglages();
        if (r.bondVitesse() <= 0) return R_BOND_FERME;
        UUID id = p.getUniqueId();
        int maintenant = Bukkit.getCurrentTick();
        Integer reprise = repriseBond.get(id);
        // deux ticks de marge : la gigue du réseau peut avancer d'un ou deux ticks le bond que le mod a retenu
        if (reprise != null && maintenant + 2 < reprise) return R_BOND_RECHARGE;
        if (!force) {
            ShinobiCharacter ch = Players.active(core.characters(), p);
            if (ch == null) return R_PERSONNAGE;
            double cout = ch.chakra().max() * r.bondPct() / 100.0;
            if (!debiter(ch, cout)) return R_CHAKRA;
        }
        repriseBond.put(id, maintenant + r.bondRecharge());
        return null;
    }

    /** Raccroche acceptée en plein bond : le bond suivant n'attend plus que l'enchaînement court (mur à mur, 22/12). */
    void raccroche(Player p) {
        int bientot = Bukkit.getCurrentTick() + reglages().bondEnchaine();
        repriseBond.computeIfPresent(p.getUniqueId(), (id, reprise) -> Math.min(reprise, bientot));
    }

    /**
     * Accroche acceptée : la première mesure part de la position debout. Une fenêtre de chakra au débit de la course est
     * payée d'avance (sauf permis forcé) : lâcher et se raccrocher avant le premier contrôle ne rend pas le mur gratuit.
     * Réserve trop basse pour la payer : le permis tombe à la prochaine passe de la boucle ({@value #PERIODE} ticks au
     * plus), qui fait lâcher.
     */
    void debut(Player p, boolean force) {
        UUID id = p.getUniqueId();
        mesures.put(id, new Mesure(p.getLocation()));
        if (force) return;
        ShinobiCharacter ch = Players.active(core.characters(), p);
        if (ch == null) return;
        debiter(ch, MurRegles.coutChakra(ch.chakra().max(), reglages().pctCourse(), MurRegles.PERIODE_CONTROLE / 20.0));
    }

    /**
     * Débite l'entretien du mur, jamais jusqu'à vider la réserve ({@link MurRegles#peutDebiter}) : à zéro, le joueur
     * serait KO au lieu de tomber. Faux si elle ne le paie plus : le permis attendra que le chakra remonte.
     */
    private boolean debiter(ShinobiCharacter ch, double cout) {
        if (cout <= 0) return true;
        if (MurRegles.peutDebiter(ch.chakra().current(), cout) && ch.chakra().consumeEntretien(cout)) return true;
        coupes.add(ch.id());
        return false;
    }

    /** Fin de la marche, quelle qu'en soit la cause. */
    void fin(Player p) {
        mesures.remove(p.getUniqueId());
    }

    /**
     * Le contrôle de la mobilité, toutes les {@value MurRegles#PERIODE_CONTROLE} ticks au mur : budget de vitesse,
     * puis chakra (sauf sous le permis forcé). Rend la raison du lâcher, ou null.
     *
     * @param ticks   ticks depuis l'accroche (la bascule ajoute sa longueur au budget tant qu'elle peut être en cours)
     * @param bascule la bascule de l'accroche peut être en cours
     * @param virage  la longueur d'un virage en cours ({@link MurRegles.Tenue#virageEnCours}), 0 sinon
     * @param force   permis forcé du staff
     * @param c       les compteurs du bilan
     */
    String controler(Player p, int ticks, boolean bascule, double virage, boolean force, Compteurs c) {
        UUID id = p.getUniqueId();
        Location l = p.getLocation();
        Mesure m = mesures.get(id);
        if (m == null) {
            mesures.put(id, new Mesure(l));
            return null;
        }
        Reglages r = reglages();
        double distance = -1;
        double secondes = MurRegles.PERIODE_CONTROLE / 20.0;
        if (m.monde == l.getWorld()) {
            double dx = l.getX() - m.x, dy = l.getY() - m.y, dz = l.getZ() - m.z;
            distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            secondes = MurRegles.fenetreSecondes(System.nanoTime() - m.nanos, MurRegles.PERIODE_CONTROLE);
        }
        m.poser(l);

        if (distance >= 0) {
            double vitesse = !force && charge(id) ? r.vitesseMarche() : r.vitesseCourse();
            double extra = virage + (bascule ? MurRegles.LONGUEUR_BASCULE : 0);
            double budget = MurRegles.budgetDistance(vitesse, secondes, r.tolerance(), extra);
            if (distance > budget) c.depassementsVitesse++;
            if (m.budget.mesurer(distance, budget)) {
                c.lachersVitesse++;
                journalVitesse(p, l, distance, budget, secondes, ticks);
                tropVite.put(id, Bukkit.getCurrentTick() + PAUSE_VITESSE);
                return R_VITESSE;
            }
        }

        if (force) return null;
        GameMode gm = p.getGameMode();
        if (gm != GameMode.SURVIVAL && gm != GameMode.ADVENTURE) return null;
        ShinobiCharacter ch = Players.active(core.characters(), p);
        if (ch == null) return null;
        double nominal = MurRegles.PERIODE_CONTROLE / 20.0;
        AllureMur allure = MurRegles.allureMur(Math.max(0, distance), secondes, p.isSprinting(),
                r.vitesseMarche(), r.vitesseCourse());
        double cout = MurRegles.coutChakra(ch.chakra().max(), r.pct(allure), nominal);
        return debiter(ch, cout) ? null : R_CHAKRA;
    }

    /** Une ligne au journal staff et à la console : un marcheur a dépassé son budget trois fois de suite. */
    private void journalVitesse(Player p, Location l, double distance, double budget, double secondes, int ticks) {
        String detail = String.format(Locale.ROOT,
                "%.2f blocs en %.2f s pour un budget de %.2f, %d fois de suite, %d ticks après l'accroche",
                distance, secondes, budget, MurRegles.DEPASSEMENTS_MAX, ticks);
        plugin.getLogger().info("[mur] " + p.getName() + " lâché, trop vite : " + detail);
        try {
            Journal.entree(JournalService.Categorie.STAFF, "MUR_TROP_VITE").acteur(p).lieu(l).detail(detail).ecrire();
        } catch (RuntimeException e) {
            // journal indisponible (ShinobiCore en cours d'arrêt) : la ligne de console reste
        }
    }
}

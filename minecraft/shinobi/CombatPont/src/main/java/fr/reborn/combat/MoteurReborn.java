package fr.reborn.combat;

import com.reborn.shinobicore.api.CastAttribution;
import com.reborn.shinobicore.api.CombatService;
import com.reborn.shinobicore.api.CombatService.Action;
import com.reborn.shinobicore.api.CombatService.Coup;
import com.reborn.shinobicore.api.CombatService.Issue;
import com.reborn.shinobicore.api.CombatService.TechniqueCombat;
import fr.reborn.combat.pont.Catalogue;
import fr.reborn.combat.pont.Donnees;
import fr.reborn.combat.pont.Regles;
import fr.reborn.combat.pont.Suivi;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataHolder;
import org.bukkit.util.Vector;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Le pont entre le moteur de combat et Reborn : le moteur garde ses coups, ses animations et ses combos ; droit d'agir,
 * chakra, stats, KO et personnage viennent de {@link CombatService}. {@code tools/combat-adapter} remplace les accès du
 * moteur par ces méthodes ; le jour où son développeur appelle {@link CombatService} lui-même, ce fichier disparaît.
 *
 * <p>Sans le service (ShinobiCore trop ancien), le combat reste fermé plutôt que de tourner sans règles.
 */
final class MoteurReborn {

    /** Posé par ShinobiAbilities pendant un saut chargé : le double saut du moteur dévierait l'arrivée. */
    static final String SAUT_CHARGE = "reborn_bond";
    private static final int VERIF_COUTS = 40;

    private static CombatService service;
    private static Recharge recharge;
    /** Mis KO depuis le dernier tick : le coup qui couche projette encore, ensuite plus rien ne pousse le corps. */
    private static final Set<UUID> TOMBES = new HashSet<>();

    private MoteurReborn() { }

    /* ------------------------------------------------------------------ cycle de vie */

    /** Fin de {@code onEnable}. */
    static void demarrer(RebornCombat plugin, Combat combat) {
        service = complet(CombatService.class) ? CombatService.get() : null;
        if (service == null) {
            plugin.getLogger().severe("ShinobiCore ne fournit pas CombatService (version trop ancienne ?) : combat fermé.");
        } else {
            recharge = new Recharge(combat, service);
            plugin.getServer().getPluginManager().registerEvents(recharge, plugin);
            plugin.getLogger().info("Relié à ShinobiCore : chakra, stats, KO et droit d'agir de Reborn.");
            annoncer();
        }
    }

    /**
     * Les méthodes ajoutées le 24/12 sont-elles là ? Un ShinobiCore plus ancien enregistre le service sans elles : chaque
     * tick, ou chaque technique, finirait en {@code NoSuchMethodError}.
     */
    static boolean complet(Class<?> api) {
        try {
            api.getMethod("regenerer", Player.class, double.class);
            api.getMethod("garde", Player.class, boolean.class);
            api.getMethod("geste", Player.class, boolean.class, boolean.class);
            api.getMethod("refusTechnique", Player.class, String.class);   // emplacements : catalogue et lancee sont venus avec
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

    /**
     * Tête de {@code onDisable} : plus de garde, de style ni de techniques annoncés. Les recharges en cours, c'est le moteur
     * qui les arrête juste après.
     */
    static void arreter() {
        if (service != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                service.garde(p, false);
                service.geste(p, false, false);
            }
            service.catalogue(null);
        }
        service = null;
    }

    /* ------------------------------------------------------------------ techniques du personnage */

    /**
     * Le moteur présente ses techniques à Reborn : au démarrage, puis après chaque {@code /combat reload}. Rien à dire avant
     * {@link #demarrer} : la configuration est lue une première fois plus tôt.
     */
    static void annoncer() {
        if (service != null) Catalogue.presenter(service, MoteurReborn::techniques, MoteurReborn::debloquee);
    }

    /** Toutes les techniques ouvertes, lues dans le moteur à chaque appel : un style ou une technique fermés n'y sont plus. */
    private static List<TechniqueCombat> techniques() {
        Map<String, TechniqueCombat> l = new LinkedHashMap<>();
        Techniques.PAR_STYLE.forEach((s, techs) -> {
            String style = s >= 0 && s < Weapon.NOMS.length ? Weapon.NOMS[s] : null;
            for (Techniques.Tech t : techs) Catalogue.ajouter(l, t.id(), t.nom(), style, t.ligne(), t.cout(), t.desc());
        });
        return List.copyOf(l.values());
    }

    /** L'arbre est rangé dans les données du personnage actif : sans personnage, on lirait celles du compte. */
    private static boolean debloquee(Player p, String id) {
        Arbre arbre = RebornCombat.get().arbre;
        return service != null && arbre != null && service.personnage(p) != null && arbre.possede(p, Techniques.get(id));
    }

    private static Suivi suivi(PState s) {
        if (s.reborn == null) s.reborn = new Suivi();
        return s.reborn;
    }

    /* ------------------------------------------------------------------ droit d'agir */

    /** Tête de {@code onInput} : vrai si le moteur peut lire ce message. */
    static boolean entree(Combat c, Player p, byte[] data) {
        if (data.length == 0) return false;
        int op = data[0] & 255;
        PState s = c.state(p);
        Suivi v = suivi(s);
        if (!v.debit.passe(op, data.length, System.currentTimeMillis())) return false;
        if (op == Regles.BONJOUR || op == Regles.RAPPORT) return true;
        if (service == null) return false;
        int valeur = data.length > 1 ? data[1] & 255 : 0;
        int style = Weapon.style(p);
        return switch (op) {
            case Regles.STYLE -> style(c, p, s, v, valeur);
            case Regles.COUP, Regles.COUP_LOURD -> style != 0 && permis(p, v, Regles.coup(style));
            case Regles.SAUT -> (valeur & 128) != 0 || !p.hasMetadata(SAUT_CHARGE) && permis(p, v, Action.SAUT);
            case Regles.ESQUIVE -> style != 0 && permis(p, v, Action.ESQUIVE);
            case Regles.GARDE -> valeur == 0 || style != 0 && permis(p, v, Action.GARDE);
            case Regles.TECHNIQUE -> style != 0 && technique(p, s, v, data);
            case Regles.RECHARGE -> {
                if (v.recharge.recue(valeur != 0)) permis(p, v, Action.RECHARGE);   // un refus se dit une fois, à l'appui
                yield false;   // la suite est dans Recharge, avec ou sans style
            }
            case Regles.ARBRE, Regles.COULEUR -> service.personnage(p) != null;
            default -> true;   // relâchements, double appui, fourreau
        };
    }

    private static boolean permis(Player p, Suivi v, Action a) {
        String refus = service.refus(p, a);
        if (refus != null) avis(p, v, refus);
        return refus == null;
    }

    private static void avis(Player p, Suivi v, String texte) {
        if (!texte.isEmpty() && v.avis(System.currentTimeMillis())) p.sendActionBar(Component.text(texte, NamedTextColor.GRAY));
    }

    /** Changer de style remet le mouvement à zéro : jamais au milieu d'un coup, sinon la récupération est gratuite. */
    private static boolean style(Combat c, Player p, PState s, Suivi v, int style) {
        if (!Regles.peutChangerDeStyle(Weapon.style(p), s.busy() || c.now() < s.dodgeUntil, c.stunned(p))) {
            avis(p, v, "Termine ton geste avant de changer de style.");
            return false;
        }
        v.styleAuMur = 0;
        return style == 0 || permis(p, v, Action.STYLE);
    }

    private static boolean technique(Player p, PState s, Suivi v, byte[] data) {
        String id;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data, 1, data.length - 1))) {
            id = in.readUTF();
        } catch (IOException e) {
            return false;
        }
        if (!Regles.idValide(id)) return false;
        String refus = service.refus(p, Action.TECHNIQUE);
        if (refus == null) refus = service.refusNature(p, Regles.nature(id));
        if (refus == null) refus = service.refusTechnique(p, id);
        if (refus == null) {
            chakra(p, s);
            return true;
        }
        avis(p, v, refus);
        Proto.send(p, Techniques.recharge(id, 0));   // le mod avait déjà grisé la case
        return false;
    }

    /** Tête de {@code tick} : le droit de combattre, puis ce que Reborn doit savoir du style, puis la recharge. */
    static void avant(Combat c) {
        TOMBES.clear();
        if (service == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            PState s = c.peek(p);
            if (s != null && s.mod) synchroniser(c, p, suivi(s));
            verifier(c, p, s);
            s = c.peek(p);
            if (s == null) continue;
            Suivi v = suivi(s);
            if (v.garde != s.guarding) service.garde(p, v.garde = s.guarding);
            boolean pris = Weapon.style(p) != 0, geste = pris && (s.busy() || c.now() < s.dodgeUntil);
            if (v.style != pris || v.geste != geste) service.geste(p, v.style = pris, v.geste = geste);
            recharge.tick(p, s, v);
        }
    }

    /** Range l'arme et coupe le geste de celui qui n'a plus le droit de combattre. */
    private static void verifier(Combat c, Player p, PState s) {
        int style = Weapon.style(p);
        if (style == 0) {
            if (s != null && s.reborn != null && s.reborn.styleAuMur != 0 && !service.auMur(p)) {
                int rendu = s.reborn.styleAuMur;
                s.reborn.styleAuMur = 0;
                if (service.peut(p, Action.STYLE)) c.setStyle(p, rendu, false);
            }
            return;
        }
        s = c.state(p);
        boolean mur = service.auMur(p);
        String reserve = StylesReserves.refus(p, style);   // clan changé, ou droit de staff retiré
        if (mur || reserve != null || !service.peut(p, Action.STYLE)) {
            couper(c, p, s);
            c.setStyle(p, 0, false);
            if (reserve != null) avis(p, suivi(s), reserve);
            else if (mur) suivi(s).styleAuMur = style;
            return;
        }
        if (s.move != null && !service.peut(p, Regles.technique(s.move.id) ? Action.TECHNIQUE : Regles.coup(style))) {
            couper(c, p, s);
        }
        if (s.guarding && !service.peut(p, Action.GARDE)) {
            s.guardHeld = false;
            c.lowerGuard(p, s);
        }
    }

    private static void couper(Combat c, Player p, PState s) {
        boolean geste = s.move != null || s.guarding;
        s.move = null;
        s.bufferedInput = null;
        s.pendingY = null;
        s.yHeld = false;
        s.guardHeld = false;
        if (s.guarding) c.lowerGuard(p, s);
        if (s.blade) c.closeBlade(p, s, false);
        if (geste) Proto.broadcast(p.getLocation(), Proto.stop(p.getEntityId()));
    }

    /** Arbre, couleur, coûts et roue suivent le personnage actif, sa réserve et son clan. */
    private static void synchroniser(Combat c, Player p, Suivi v) {
        if (v.fermes == null || c.now() % VERIF_COUTS == 0 || !Objects.equals(service.personnage(p), v.personnage)) {
            byte[] m = fermes(p);
            if (!Arrays.equals(m, v.fermes)) {
                v.fermes = m;
                Proto.send(p, m);
            }
        }
        UUID perso = service.personnage(p);
        if (!Objects.equals(perso, v.personnage)) {
            boolean change = v.personnage != null;
            v.personnage = perso;
            v.derniereTechnique = null;
            v.styleAuMur = 0;
            if (change && Weapon.style(p) != 0) c.setStyle(p, 0, false);
            if (perso != null) {
                RebornCombat.get().arbre.sync(p);
                Proto.broadcast(p.getLocation(), Proto.couleur(p.getEntityId(), Couleur.de(p)));
            }
            v.couts = null;
        }
        if (perso != null && (v.couts == null || c.now() % VERIF_COUTS == 0)) {
            byte[] m = couts(p);
            if (!Arrays.equals(m, v.couts)) {
                v.couts = m;
                Proto.send(p, m);
            }
        }
    }

    /** Styles que ce joueur ne peut pas prendre : sa roue et son arbre ne les montrent plus. */
    private static byte[] fermes(Player p) {
        ByteArrayOutputStream l = new ByteArrayOutputStream();
        for (int s = 1; s < Weapon.NOMS.length; s++) if (!ContenuTiers.permis(s) || StylesReserves.refus(p, s) != null) l.write(s);
        byte[] m = new byte[l.size() + 2];
        m[0] = (byte) Regles.STYLES_FERMES;
        m[1] = (byte) l.size();
        System.arraycopy(l.toByteArray(), 0, m, 2, l.size());
        return m;
    }

    /* ------------------------------------------------------------------ chakra */

    /** Remplace la jauge du moteur : {@code PState.energie} devient le chakra Reborn, en points. */
    static void energie(Player p, PState s) { chakra(p, s); }

    /** Un point de moins que la réserve : la vider mettrait le lanceur KO d'épuisement, le service le refuse. */
    private static void chakra(Player p, PState s) {
        if (service == null) {
            s.energie = 0f;
            return;
        }
        s.energie = (float) Math.max(0, service.chakra(p) - 1);
        suivi(s).chakraMax = (float) Math.max(1, service.chakraMax(p));
    }

    /** Coût du moteur (config) → coût réel de ce personnage, arrondi au-dessus. */
    static int cout(int base, Player p) { return service == null ? base : (int) Math.ceil(service.cout(p, base)); }

    /**
     * Remplace {@code energie - cout} : débite la réserve du personnage. Le moteur ne passe ici qu'une fois par technique, le
     * geste déjà commencé, même quand elle est gratuite ; jamais pour un coup de R.
     */
    static float payer(float energie, float cout, Player p, PState s, String id) {
        int base = RebornCombat.get().energieCout.getOrDefault(id, 0);
        if (Regles.technique(id)) suivi(s).derniereTechnique = id;
        if (base <= 0 || service != null && service.payer(p, base)) {
            if (service != null) service.lancee(p, id);
            return Math.max(0f, energie - cout);
        }
        s.move = null;   // réserve vidée entre la vérification et le lancer
        Proto.broadcast(p.getLocation(), Proto.stop(p.getEntityId()));
        return energie;
    }

    /**
     * Le refus du moteur « pas assez de chakra (x / y) ». Le mod prévient déjà le joueur dès l'appui quand sa jauge ne
     * suffit pas : le texte ne part que si elle lui disait oui (arrondi, réserve débitée entre-temps).
     */
    static String refusChakra(String texte, Player p, PState s, String id) {
        int cout = Regles.coutPourcent(cout(RebornCombat.get().energieCout.getOrDefault(id, 0), p), suivi(s).chakraMax);
        return Regles.modAccepte(pourcent(s), cout) ? texte : "";
    }

    /** Ce que la jauge du mod affiche : une part de la réserve, de 0 à 100. */
    static float pourcent(PState s) { return Regles.pourcent(s.energie, suivi(s).chakraMax); }

    /** Message des coûts, dans l'unité de la jauge (part de la réserve de ce personnage). */
    static byte[] couts(Player p) {
        Map<String, Integer> l = RebornCombat.get().energieCout;
        double max = service == null ? 0 : service.chakraMax(p);
        ByteArrayOutputStream bo = new ByteArrayOutputStream(512);
        try (DataOutputStream o = new DataOutputStream(bo)) {
            o.writeByte(15);
            o.writeByte(l.size());
            for (Map.Entry<String, Integer> e : l.entrySet()) {
                o.writeUTF(e.getKey());
                o.writeByte(Regles.coutPourcent(cout(e.getValue(), p), max));
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bo.toByteArray();
    }

    /* ------------------------------------------------------------------ dégâts */

    /** Remplace {@code Combat.damage} dans les coups : arme ou mains selon le style, technique si le mouvement en est une. */
    static boolean frapper(Combat c, LivingEntity p, LivingEntity t, float montant) {
        PState s = p instanceof Player ? c.peek(p) : null;
        String id = s == null || s.move == null ? null : s.move.id;
        return porter(c, p, t, montant, Regles.technique(id) ? id : null);
    }

    /**
     * Remplace {@code Combat.damage} partout ailleurs (projectiles, zones, secondes frappes). Le moteur ne dit pas de
     * quelle technique vient un effet : c'est la dernière payée par ce lanceur.
     */
    static boolean sort(Combat c, LivingEntity p, LivingEntity t, float montant) {
        PState s = p instanceof Player ? c.peek(p) : null;
        String id = s == null ? null : suivi(s).derniereTechnique;
        if (id == null && s != null && s.move != null && Regles.technique(s.move.id)) id = s.move.id;
        return porter(c, p, t, montant, id);
    }

    private static boolean porter(Combat c, LivingEntity p, LivingEntity t, float montant, String technique) {
        if (!(p instanceof Player a)) return c.degatsMoteur(p, t, montant);   // le PNJ d'entraînement
        if (service == null) return false;
        Coup coup = technique != null ? Coup.technique(a, t, montant, technique, Regles.nature(technique))
                : Regles.arme(Weapon.style(a)) ? Coup.arme(a, t, montant) : Coup.mains(a, t, montant);
        Issue issue = service.porter(coup, d -> c.degatsMoteur(a, t, (float) d));
        if (issue == Issue.KO) {
            TOMBES.add(t.getUniqueId());
            RebornCombat.get().arbre.gagnerMaitrise(a, RebornCombat.get().arbreXpKillJoueur);
        }
        return issue.porte();
    }

    /**
     * Entrée de {@code onDamage}. Le moteur annule le clic de Minecraft d'un joueur en style (ses propres coups le
     * remplacent) ou étourdi. Une technique de Reborn arrive avec la même cause que ce clic : elle passe, elle a été
     * vérifiée au lancer.
     */
    static boolean passe(boolean coupDuMoteur, EntityDamageEvent ev) {
        if (coupDuMoteur || !(ev instanceof EntityDamageByEntityEvent e) || !(e.getDamager() instanceof Player)) return coupDuMoteur;
        CastAttribution a = Bukkit.getServicesManager().load(CastAttribution.class);
        return a != null && !a.isGenuineMelee(e);
    }

    /** Autour de chaque {@code getNearbyLivingEntities} : ni staff, ni douane, ni personne hors jeu parmi les cibles. */
    static Collection<LivingEntity> cibles(Collection<LivingEntity> proches) { return cibles(proches, null); }

    /**
     * La même chose quand l'attaquant est connu : en duel, l'adversaire seulement. Un coup s'arrête à 8 ou 10 cibles, les
     * spectateurs du duel ne doivent pas prendre ces places.
     */
    static Collection<LivingEntity> cibles(Collection<LivingEntity> proches, LivingEntity attaquant) {
        if (service == null) return List.of();
        Player a = attaquant instanceof Player p ? p : null;
        List<LivingEntity> l = new ArrayList<>(proches.size());
        for (LivingEntity e : proches) if (!(e instanceof Player) || service.peutViser(a, e)) l.add(e);
        return l;
    }

    /** Remplace {@code setVelocity} : on ne pousse ni quelqu'un d'accroché à un mur, ni un corps KO, ni un intouchable. */
    static void pousser(Entity e, Vector v) {
        if (e instanceof Player p && service != null && (service.auMur(p) || !service.peutViser(null, p)
                || service.estKo(p) && !TOMBES.contains(p.getUniqueId()))) return;
        e.setVelocity(v);
    }

    /** Tête de {@code stun} : faux si cette personne ne combat pas (KO, porté, ligoté, au mur, en douane…). */
    static boolean etourdir(Combat c, LivingEntity e, int ticks) {
        if (!(e instanceof Player p) || service == null) return true;
        if (!service.peut(p, Action.STYLE)) return false;
        // Comme le moteur : un petit étourdi ne raccourcit pas un long.
        Suivi v = suivi(c.state(p));
        v.finEtourdi = Math.max(c.now() + ticks, c.stunned(p) ? v.finEtourdi : 0);
        service.etourdir(p, (v.finEtourdi - c.now()) * 50L);
        return true;
    }

    /** Tête de {@code unstun}. */
    static void finEtourdi(LivingEntity e) {
        if (e instanceof Player p && service != null) service.finEtourdi(p);
    }

    /* ------------------------------------------------------------------ personnage */

    /** Remplace {@code getPersistentDataContainer} dans l'arbre et la couleur : rangé par personnage, pas par compte. */
    static PersistentDataContainer donnees(PersistentDataHolder h) {
        PersistentDataContainer compte = h.getPersistentDataContainer();
        return h instanceof Player p && service != null ? Donnees.pour(compte, service.personnage(p)) : compte;
    }
}

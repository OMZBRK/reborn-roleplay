package fr.reborn.combat;

import com.reborn.shinobicore.api.CastAttribution;
import com.reborn.shinobicore.api.CombatService;
import com.reborn.shinobicore.api.CombatService.Action;
import com.reborn.shinobicore.api.CombatService.Coup;
import com.reborn.shinobicore.api.CombatService.Issue;
import com.reborn.shinobicore.api.CombatService.TechniqueCombat;
import com.reborn.shinobicore.api.EnduranceService;
import fr.reborn.combat.pont.Catalogue;
import fr.reborn.combat.pont.Donnees;
import fr.reborn.combat.pont.Regles;
import fr.reborn.combat.pont.Suivi;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.configuration.Configuration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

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
    private static final String COPIE = "clan_uchiha_copie";
    /** Durée du Royaume Cauchemardesque dans le moteur. */
    private static final long CAUCHEMAR_MS = 5000;
    /** Ticks laissés aux mods pour répondre à une demande de rapport : le moteur l'écrit après ce délai. */
    private static final int RAPPORT_TICKS = 60;
    /** Messages 43 du mod : Sharingan (21) fermé ; copie (20) sans identifiant ni nom, donc oubliée. */
    private static final byte[] OEIL_FERME = {43, 21, 0, 0}, COPIE_OUBLIEE = {43, 20, 0, 0, 0, 0};

    private static CombatService service;
    private static Recharge recharge;
    /** Mis KO depuis le dernier tick : le coup qui couche projette encore, ensuite plus rien ne pousse le corps. */
    private static final Set<UUID> TOMBES = new HashSet<>();
    /** Recharges de techniques de ceux qui sont partis : se reconnecter ne les rend pas. */
    private static final Map<UUID, Map<String, Long>> RECHARGES = new HashMap<>();
    /** Erreurs du moteur déjà écrites au journal. */
    private static final Set<String> INCIDENTS = new HashSet<>();
    /** Force des techniques payantes avant {@code degats-techniques-style} : {@code /combat reload} repart d'elle. */
    private static final Map<String, Float> FORCES = new HashMap<>();
    /** En ticks : l'aura de chakra se paie chaque seconde, et se renvoie avant de s'éteindre à l'écran (qui arrive la voit aussi). */
    private static final int AURA_PAIE = 20, AURA_RELANCE = 40;
    /** Le mod reçoit ses effets à moins de 64 blocs. */
    private static final double PORTEE_EFFETS = 60;
    /** Dernière demande de rapport vue, et le tick où l'on cesse d'attendre les réponses. */
    private static int rapport;
    private static long rapportFin = -1;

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
     * Après la lecture de config.yml : une clé que ce serveur n'a pas encore prend la valeur livrée avec le plugin. Le moteur
     * lit ses réglages avec une valeur de secours à son échelle (un coût de 45), qui passait avant celle du jar. Les forces
     * d'origine reviennent aussi : il les recalcule juste après, et {@link #forces} les multiplie de nouveau.
     */
    static void defauts(RebornCombat plugin) {
        if (TechniquesReservees.ouvrirKaminari(plugin.getConfig())) {
            plugin.saveConfig();
            plugin.getLogger().info("Kaminari ouverte aux personnages Raiton : config.yml mis à jour, une seule fois.");
        }
        completer(plugin.getConfig());
        ContenuTiers.rouvrir();
        FORCES.forEach((id, force) -> { if (Move.ALL.get(id) != null) Move.ALL.get(id).mult = force; });
        FORCES.clear();
    }

    /** Juste après {@code Move.degatsParGrade}, qui pose la force de chaque technique selon son rang. */
    static void forces(RebornCombat plugin) { renforcer(plugin.getConfig().getDouble("degats-techniques-style", 2)); }

    /**
     * Croissant, Météore, 64 Poings… : des coups, donc ni facteur de technique ni stat Chakra, mais payés en chakra. Le moteur
     * calcule tous leurs dégâts, même différés, à partir de la force du mouvement : c'est elle qu'on multiplie, une seule fois.
     */
    static void renforcer(double facteur) {
        Move.ALL.forEach((id, m) -> {
            if (Regles.payante(id)) m.mult = FORCES.merge(id, m.mult, (avant, x) -> avant) * (float) Math.max(0, facteur);
        });
    }

    /** En mémoire seulement : le fichier ne change que si une commande l'enregistre. */
    static void completer(Configuration c) {
        Configuration livres = c.getDefaults();
        if (livres != null) for (String cle : livres.getKeys(true)) {
            if (!livres.isConfigurationSection(cle) && !c.contains(cle, true)) c.set(cle, livres.get(cle));
        }
    }

    /**
     * Les méthodes ajoutées depuis le 24/12 sont-elles là ? Un ShinobiCore plus ancien enregistre le service sans elles : chaque
     * tick, ou chaque technique, finirait en {@code NoSuchMethodError}.
     */
    static boolean complet(Class<?> api) {
        try {
            api.getMethod("regenerer", Player.class, double.class);
            api.getMethod("garde", Player.class, boolean.class);
            api.getMethod("geste", Player.class, boolean.class, boolean.class);
            api.getMethod("refusTechnique", Player.class, String.class);   // emplacements : catalogue et lancee sont venus avec
            api.getMethod("dojutsu", Player.class, String.class);
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

    /**
     * Tête de {@code onDisable} : plus de garde, de style ni de techniques annoncés, plus personne de caché par les corbeaux
     * (le serveur enregistrerait un joueur invisible). Les recharges en cours, c'est le moteur qui les arrête juste après.
     */
    static void arreter() {
        if (service != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                service.garde(p, false);
                service.geste(p, false, false);
                Tomoe.montre(p);
            }
            service.catalogue(null);
        }
        service = null;
    }

    /**
     * Tête de {@code cleanup}, au départ d'un joueur : ses recharges l'attendront, et les ondes du Juken et le dernier élément
     * lancé, que le moteur garde pour toujours, s'en vont.
     */
    static void adieu(Combat c, Player p) {
        UUID id = p.getUniqueId();
        Juken.ONDES.remove(id);
        Hakke.RECENTS.remove(id);
        RECHARGES.values().removeIf(l -> l.values().stream().allMatch(fin -> fin <= c.now()));
        PState s = c.peek(p);
        if (s != null && !s.techReady.isEmpty()) RECHARGES.put(id, new HashMap<>(s.techReady));
    }

    /**
     * Remplace {@code tickFighter} : sans cela, une erreur chez un combattant arrêtait le tick de tous ceux qui le suivent,
     * vingt fois par seconde. Le sien est coupé et son style rangé ; l'erreur s'écrit une fois au journal.
     */
    static void vivre(Combat c, LivingEntity e, PState s) {
        try {
            c.tickMoteur(e, s);
        } catch (RuntimeException | LinkageError x) {
            incident(c, e, s, x);
        }
    }

    private static void incident(Combat c, LivingEntity e, PState s, Throwable x) {
        try {
            if (s != null) s.move = null;
            if (e instanceof Player p && Weapon.style(p) != 0) {
                if (s != null) couper(c, p, s);
                c.setStyle(p, 0, false);
                p.sendActionBar(Component.text("Ton style s'est rangé : le combat a rencontré une erreur.", NamedTextColor.GRAY));
            }
        } catch (RuntimeException | LinkageError y) {
            x.addSuppressed(y);
        }
        StackTraceElement[] pile = x.getStackTrace();
        if (INCIDENTS.add(x.getClass().getName() + (pile.length == 0 ? "" : pile[0]))) {
            RebornCombat.get().getLogger().log(Level.SEVERE, "Erreur du combat chez " + e.getName() + " (écrite une seule fois)", x);
        }
    }

    /* ------------------------------------------------------------------ techniques du personnage */

    /**
     * Le moteur présente ses techniques à Reborn : au démarrage, puis après chaque {@code /combat reload}. Rien à dire avant
     * {@link #demarrer} : la configuration est lue une première fois plus tôt.
     */
    static void annoncer() {
        if (service != null) Catalogue.presenter(service, MoteurReborn::techniques, MoteurReborn::debloquee, MoteurReborn::permise);
    }

    /** Toutes les techniques ouvertes, lues dans le moteur à chaque appel : un style ou une technique fermés n'y sont plus. */
    private static List<TechniqueCombat> techniques() {
        Map<String, TechniqueCombat> l = new LinkedHashMap<>();
        Techniques.PAR_STYLE.forEach((s, techs) -> {
            String style = s >= 0 && s < Weapon.NOMS.length ? Weapon.NOMS[s] : null;
            for (Techniques.Tech t : techs) Catalogue.ajouter(l, t.id(), t.nom(), style, t.ligne(), t.cout(), Regles.resume(t.desc()));
        });
        return List.copyOf(l.values());
    }

    /** Payée dans l'arbre. Il est rangé dans les données du personnage : sans personnage, on lirait celles du compte. */
    private static boolean debloquee(Player p, String id) {
        Arbre arbre = RebornCombat.get().arbre;
        return service != null && arbre != null && service.personnage(p) != null && arbre.possede(p, Techniques.get(id));
    }

    /** Ouverte à ce personnage : ni fermée, ni réservée à un clan qu'il n'a pas. */
    private static boolean permise(Player p, String id) { return service != null && TechniquesReservees.refus(p, id) == null; }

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
        Map<String, Long> recharges = RECHARGES.remove(p.getUniqueId());
        if (recharges != null) recharges.forEach(s.techReady::putIfAbsent);
        if (op == Regles.BONJOUR) return true;
        // Deux octets : la touche d'une technique tenue. Plus long : un rapport, que nous n'avons peut-être pas demandé.
        if (op == Regles.RAPPORT) return data.length == 2 || rapportAttendu(c);
        if (service == null) return false;
        int valeur = data.length > 1 ? data[1] & 255 : 0;
        int style = Weapon.style(p);
        return switch (op) {
            case Regles.STYLE -> style(c, p, s, v, valeur);
            case Regles.COUP, Regles.COUP_LOURD -> style != 0 && permis(p, v, Regles.coup(style)) || arrete(p, s.move == null && !c.stunned(p));
            case Regles.SAUT -> (valeur & 128) != 0 || !p.hasMetadata(SAUT_CHARGE) && permis(p, v, Action.SAUT);
            case Regles.ESQUIVE -> style != 0 && permis(p, v, Action.ESQUIVE) || arrete(p, (valeur & 128) != 0);
            case Regles.GARDE -> valeur == 0 || style != 0 && permis(p, v, Action.GARDE);
            case Regles.TECHNIQUE -> style != 0 && technique(p, s, v, data);
            case Regles.RECHARGE -> {
                if (v.recharge.recue(valeur != 0)) permis(p, v, Action.RECHARGE);   // un refus se dit une fois, à l'appui
                yield false;   // la suite est dans Recharge, avec ou sans style
            }
            case Regles.ARBRE, Regles.COULEUR -> service.personnage(p) != null;
            case Regles.VISEE -> visee(p, data);
            default -> true;   // relâchements, double appui, fourreau, technique tenue
        };
    }

    /** Le point visé à la troisième personne : le moteur y pose ses effets, chez tout le monde. */
    private static boolean visee(Player p, byte[] data) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data, 1, data.length - 1))) {
            Location l = p.getLocation();
            return Regles.viseeValide(in.readDouble() - l.getX(), in.readDouble() - l.getY(), in.readDouble() - l.getZ());
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean rapportAttendu(Combat c) {
        if (rapport != Debug.demande) {
            rapport = Debug.demande;
            rapportFin = c.now() + RAPPORT_TICKS;
        }
        return c.now() <= rapportFin;
    }

    /**
     * Le mod joue le coup, et souvent l'esquive, sans attendre la réponse : refusés, il faut les lui faire arrêter. Pas au
     * milieu d'un vrai geste ni étourdi : il n'a alors rien joué, et on couperait autre chose. Toujours faux.
     */
    private static boolean arrete(Player p, boolean joue) {
        if (joue) Proto.send(p, Proto.stop(p.getEntityId()));
        return false;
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
        v.demandee = id;
        if (ouvert(p, id) || s.aura && Regles.aura(id)) return true;   // éteindre ne demande aucun droit
        String refus = service.refus(p, Action.TECHNIQUE);
        if (refus == null) refus = TechniquesReservees.refus(p, id);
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

    /** Le Sharingan déjà ouvert : le fermer ne demande aucun droit. */
    private static boolean ouvert(Player p, String id) { return id.equals(TechniquesReservees.SHARINGAN) && Uchiha.ouvert(p); }

    /** Tête de {@code Uchiha.bascule} et du déblocage dans l'arbre : faux si cette technique n'est pas à ce personnage. */
    static boolean autorise(Player p, String id) {
        if (service == null || !Regles.idValide(id)) return false;
        String refus = ouvert(p, id) ? null : TechniquesReservees.refus(p, id);
        if (refus == null) return true;
        avis(p, suivi(RebornCombat.get().combat.state(p)), refus);
        Proto.send(p, Techniques.recharge(id, 0));
        RebornCombat.get().arbre.sync(p);   // le mod a déjà montré la case débloquée
        return false;
    }

    /** Ce que {@code Uchiha.tick} retient du geste de ce combattant pour la Copie de Jutsu : rien d'une lignée ni d'un style réservé. */
    static String copiable(String id, LivingEntity auteur) {
        return id == null || Regles.lignee(id) || TechniquesReservees.reservee(id, Uchiha.style(auteur)) ? null : id;
    }

    /**
     * Tête de {@code Uchiha.observe} : la Copie se paie avant de partir, elle ne prend donc pas ce que ce personnage ne pourra
     * jamais renvoyer (nature qu'il n'a pas). Ce que la cible a lancé se lit comme le moteur va le lire juste après.
     */
    static boolean observer(Player p) {
        LivingEntity cible = service == null ? null : Uchiha.vise(p);
        Uchiha.Vu vu = cible == null ? null : Uchiha.VUS.get(cible.getUniqueId());
        String refus = vu == null ? null : service.refusNature(p, Regles.nature(vu.id()));
        if (refus == null) return true;
        avis(p, suivi(RebornCombat.get().combat.state(p)), refus);
        Proto.send(p, Techniques.recharge(COPIE, 0));
        return false;
    }

    /**
     * Tête de {@code Uchiha.envoie} : lancer la technique copiée demande les mêmes droits que la sienne, sauf l'emplacement. La
     * copie que ce personnage ne pourra jamais envoyer est oubliée, sinon il ne pourrait plus en prendre d'autre.
     */
    static boolean envoyer(Player p, String id) {
        if (service == null) return false;
        String refus = service.refus(p, Action.TECHNIQUE);
        boolean jamais = refus == null;
        if (refus == null) refus = TechniquesReservees.refus(p, id);
        if (refus == null) refus = service.refusNature(p, Regles.nature(id));
        if (refus == null) return true;
        avis(p, suivi(RebornCombat.get().combat.state(p)), refus);
        Proto.send(p, Techniques.recharge(COPIE, 0));
        if (jamais) oublierCopie(p);
        return false;
    }

    /**
     * Remplace {@code Tomoe.reglage}, rangé sur le compte : le stade écrit dans la fiche du personnage, de 1 à 3. Lu une fois
     * par tick.
     */
    static int tomoe(Player p) {
        if (service == null) return 1;
        Combat c = RebornCombat.get().combat;
        PState s = c.peek(p);
        Suivi v = s == null ? new Suivi() : suivi(s);
        if (v.tomoeLu != c.now()) {
            v.tomoeLu = c.now();
            v.tomoe = Math.clamp(service.dojutsu(p, "sharingan"), 1, 3);
        }
        return v.tomoe;
    }

    /** Tête de {@code tick} : le droit de combattre, puis ce que Reborn doit savoir du style, puis la recharge. */
    static void avant(Combat c) {
        TOMBES.clear();
        rapportAttendu(c);
        if (service == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            try {
                suivre(c, p);
            } catch (RuntimeException | LinkageError x) {
                incident(c, p, c.peek(p), x);
            }
        }
    }

    private static void suivre(Combat c, Player p) {
        PState s = c.peek(p);
        if (s != null && s.mod) synchroniser(c, p, s, suivi(s));
        verifier(c, p, s);
        s = c.peek(p);
        if (s == null) return;
        Suivi v = suivi(s);
        if (v.garde != s.guarding) service.garde(p, v.garde = s.guarding);
        boolean pris = Weapon.style(p) != 0, geste = pris && (s.busy() || c.now() < s.dodgeUntil);
        if (pris) v.aRanger = true;
        else if (v.aRanger && v.styleAuMur == 0) ranger(p, s, v);
        if (c.now() % VERIF_COUTS == 0 && Uchiha.ouvert(p) && TechniquesReservees.refus(p, TechniquesReservees.SHARINGAN) != null) {
            fermerOeil(p);   // œil perdu, clan ou fiche changés
        }
        if (v.style != pris || v.geste != geste) service.geste(p, v.style = pris, v.geste = geste);
        if (pris) {
            aura(c, p, s, v);
            souffle(p, s);
        }
        recharge.tick(p, s, v);
    }

    /**
     * L'aura de chakra des poings et du sabre. Le moteur la fait brûler dans {@code energie}, que les joueurs ne traversent plus :
     * elle se paie donc ici, chaque seconde, dans la réserve du personnage, et s'éteint avec elle. Pas pendant la recharge.
     */
    private static void aura(Combat c, Player p, PState s, Suivi v) {
        if (!s.aura) {
            v.aura = 0;
            v.auraRefusee = false;
            return;
        }
        if (v.aura == 0) v.aura = c.now();
        long age = c.now() - v.aura;
        double cout = Regles.points(RebornCombat.get().auraConso);
        if (v.auraRefusee || age % AURA_PAIE == 0 && !s.charging && cout > 0 && !service.payer(p, cout)) c.eteintAura(p, s);
        else if (age > 0 && age % AURA_RELANCE == 0) c.montreAura(p);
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
        if (s.move != null && !service.peut(p, Regles.technique(s.move.id) || Regles.clan(s.move.id) ? Action.TECHNIQUE : Regles.coup(style))) {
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
        s.tient = false;
        s.prison = null;   // la bulle ou la vague le voit au tick suivant et relâche sa prise
        s.ancre = false;
        c.cloue(p, false);   // planté pour la Cataracte ou la Prison : sans style, le moteur ne le libérerait plus
        if (s.guarding) c.lowerGuard(p, s);
        if (s.blade) c.closeBlade(p, s, false);
        lacher(p, s);
        if (geste) Proto.broadcast(p.getLocation(), Proto.stop(p.getEntityId()));
    }

    /** Un geste coupé rend la vue des corbeaux et oublie qui il visait ou emportait. */
    private static void lacher(Player p, PState s) {
        Tomoe.montre(p);
        Uchiha.REGARDS.remove(p.getUniqueId());
        s.proie = null;
        s.portee = null;
        s.harpon = null;
        s.kamiElan = null;
        s.lotusCible = null;
        s.emportes.clear();
    }

    /**
     * Style rangé, par la roue, un KO ou un autre personnage (accroché à un mur, il va revenir) : le moteur ne fait plus vivre
     * ce joueur, qui garderait sinon un Sharingan ouvert sans pouvoir le fermer, ou une onde du Juken en l'air. {@code Tomoe.adieu} ferait tout, mais
     * rendrait aussi l'esquive.
     */
    private static void ranger(Player p, PState s, Suivi v) {
        v.aRanger = false;
        lacher(p, s);
        if (s.ancre) {   // rangé dans les derniers ticks de la Cataracte : il ne sauterait plus
            s.ancre = false;
            RebornCombat.get().combat.cloue(p, false);
        }
        Uchiha.EMPRUNTS.remove(p.getUniqueId());
        Juken.ONDES.remove(p.getUniqueId());
        fermerOeil(p);
        oublierCopie(p);
    }

    private static void fermerOeil(Player p) {
        if (!Uchiha.OUVERTS.remove(p.getUniqueId())) return;
        Proto.send(p, OEIL_FERME);
        Tomoe.annonce(p);   // aux autres : plus de tomoe
    }

    private static void oublierCopie(Player p) {
        if (Uchiha.COPIES.remove(p.getUniqueId()) != null) Proto.send(p, COPIE_OUBLIEE);
    }

    /** Arbre, couleur, coûts, recharges et roue suivent le personnage actif, sa réserve et son clan. */
    private static void synchroniser(Combat c, Player p, PState s, Suivi v) {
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
                s.techReady.forEach((id, fin) -> { if (fin > c.now()) Proto.send(p, Techniques.recharge(id, (int) (fin - c.now()))); });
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

    /** Tête de {@code Arbre.sync} : l'arbre d'un personnage ne part pas avant que son personnage soit choisi. */
    static boolean arbrePret(Player p) { return service == null || service.personnage(p) != null; }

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

    /**
     * Tête de {@code Combat.energie}. Joueur : {@code PState.energie} devient son chakra Reborn, en points, et le moteur n'y
     * touche plus (faux). PNJ d'entraînement : sa jauge d'origine continue (vrai).
     */
    static boolean energie(LivingEntity e, PState s) {
        if (!(e instanceof Player p)) return true;
        chakra(p, s);
        return false;
    }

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

    /** Le PNJ d'entraînement compare son énergie, de 0 à 100, à des coûts en milliers de points. */
    static int coutPnj(int base) { return Regles.coutPnj(base); }

    /**
     * Remplace {@code energie - cout} : débite la réserve du personnage. Le moteur ne passe ici qu'une fois par technique, le
     * geste déjà commencé, même quand elle est gratuite ; jamais pour un coup de R.
     */
    static float payer(float energie, float cout, Player p, PState s, String id) {
        int base = RebornCombat.get().energieCout.getOrDefault(id, 0);
        if (Regles.technique(id) && !Regles.clan(id)) suivi(s).derniereTechnique = id;   // les feux du clan disent leur nom
        if (base <= 0 || service != null && service.payer(p, base)) {
            suivi(s).couches.clear();
            if (service != null) service.lancee(p, id);
            return Math.max(0f, energie - cout);
        }
        s.move = null;   // réserve vidée entre la vérification et le lancer
        suivi(s).auraRefusee = Regles.aura(id);   // le moteur l'allume juste après
        Proto.broadcast(p.getLocation(), Proto.stop(p.getEntityId()));
        return energie;
    }

    /**
     * Le refus du moteur « pas assez de chakra (x / y) ». Le mod prévient déjà le joueur dès l'appui quand sa jauge ne
     * suffit pas : le texte ne part que si elle lui disait oui (arrondi, réserve débitée entre-temps), ou s'il ne pouvait pas
     * savoir : en envoyant une copie, il n'a regardé que le prix de la Copie.
     */
    static String refusChakra(String texte, Player p, PState s, String id) {
        if (!id.equals(suivi(s).demandee)) return texte;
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

    /* ------------------------------------------------------------------ endurance */

    private static EnduranceService endurance() { return Bukkit.getServicesManager().load(EnduranceService.class); }

    /**
     * Une seule endurance, celle de Reborn : courir et frapper la partagent, sa remontée et son anneau aussi. Le moteur en lit
     * une copie en pourcentage et garde sa règle : à bout de souffle, plus de coup avant {@code endurance.reprise}.
     */
    private static void souffle(Player p, PState s) {
        EnduranceService e = endurance();
        if (e == null) return;   // sans ShinobiCombat, la jauge du moteur continue seule
        s.endurance = Regles.pourcent(e.current(p), e.max(p));
        s.enduranceDes = Long.MAX_VALUE;   // il ne la fait plus remonter
    }

    /**
     * Tête de {@code paie} : le coup qui part ({@code saisie} : 1 simple, 2 lourd) se paie dans l'endurance de Reborn. Le dernier
     * part même s'il en manque un peu, comme chez le moteur, et met à bout de souffle. Vrai : au moteur de payer dans sa jauge.
     */
    static boolean essouffler(LivingEntity e, PState s) {
        EnduranceService reserve = e instanceof Player && service != null ? endurance() : null;
        if (reserve == null) return true;
        Player p = (Player) e;
        RebornCombat pl = RebornCombat.get();
        if (s.saisie == 0 || !pl.endurance) return false;
        int arme = Weapon.holdingLourd(p) ? 2 : Weapon.holdingKen(p) ? 1 : 0;
        double cout = (s.saisie == 1 ? pl.enduranceM1 : pl.enduranceR)[arme], reste = reserve.current(p);
        if (!reserve.tryConsume(p, Math.min(cout, reste)) || reste - cout <= 0.01) {
            s.aBout = true;
            p.getWorld().playSound(p.getLocation(), "minecraft:entity.player.breath", SoundCategory.PLAYERS, 0.9f, 0.85f);
        }
        souffle(p, s);
        return false;
    }

    /* ------------------------------------------------------------------ dégâts */

    private static String enCours(PState s) { return s == null || s.move == null ? null : s.move.id; }

    /** Remplace {@code Combat.damage} dans {@code doHits} : technique si le mouvement en est une, sinon arme ou mains. */
    static boolean frapper(Combat c, LivingEntity p, LivingEntity t, float montant) {
        String id = p instanceof Player ? enCours(c.peek(p)) : null;
        return porter(c, p, t, montant, Regles.technique(id) ? id : null);
    }

    /**
     * Remplace {@code Combat.damage} dans {@code Combat.coup} : un coup au corps, même différé. Un croissant de sabre qui
     * touche pendant un Katon reste un coup de sabre ; seule l'énergie divergente (essais du staff) est une technique. Une rafale
     * n'insiste pas sur quelqu'un à terre, et celle des 64 Poings, qui n'a qu'une cible, s'arrête là.
     */
    static boolean corps(Combat c, LivingEntity p, LivingEntity t, float montant) {
        PState s = p instanceof Player ? c.peek(p) : null;
        String id = enCours(s);
        boolean continu = service != null && Regles.continu(id);
        boolean touche = !(continu && service.estKo(t))
                && porter(c, p, t, montant, Regles.technique(id) && Regles.natureDuCoup(id) == null ? id : null);
        if (continu && id.equals("juken_64_rafale") && s.moveTick < s.move.hits[s.move.hits.length - 1] && service.estKo(t)) {
            s.move = null;
            c.unfreeze(p);
            Proto.broadcast(p.getLocation(), Proto.stop(p.getEntityId()));
        }
        return touche;
    }

    /** Un effet dont l'outil connaît la technique : feux du clan Uchiha et de ses corbeaux. */
    static boolean sort(Combat c, LivingEntity p, LivingEntity t, float montant, String technique) {
        return porter(c, p, t, montant, technique);
    }

    /**
     * Remplace {@code Combat.damage} partout ailleurs (projectiles et zones des natures). Le moteur ne dit pas de quelle
     * technique vient un effet : c'est la dernière payée par ce lanceur.
     */
    static boolean sort(Combat c, LivingEntity p, LivingEntity t, float montant) {
        PState s = p instanceof Player ? c.peek(p) : null;
        String id = s == null ? null : suivi(s).derniereTechnique;
        if (id == null && s != null && s.move != null && Regles.technique(s.move.id)) id = s.move.id;
        return porter(c, p, t, montant, id);
    }

    private static boolean porter(Combat c, LivingEntity p, LivingEntity t, float montant, String technique) {
        if (!(p instanceof Player a)) return c.degatsMoteur(p, t, montant);   // le PNJ d'entraînement
        if (service == null || !a.isOnline()) return false;   // parti : sa boule de feu ou son dragon ne blesse plus
        PState s = c.peek(a);
        // Souffle, éruption, cyclone… durent plus que la grâce donnée à quelqu'un qui tombe : la même technique l'achèverait.
        if (technique != null && s != null && suivi(s).couches.contains(t.getUniqueId()) && service.estKo(t)) return false;
        Coup coup = technique != null ? Coup.technique(a, t, montant, technique, Regles.natureDuCoup(technique))
                : Regles.arme(Weapon.style(a)) ? Coup.arme(a, t, montant) : Coup.mains(a, t, montant);
        boolean[] accepte = {false};
        Issue issue = service.porter(coup, d -> accepte[0] = c.degatsMoteur(a, t, (float) d));
        if (issue == Issue.KO) {
            TOMBES.add(t.getUniqueId());
            if (technique != null && s != null) suivi(s).couches.add(t.getUniqueId());
            RebornCombat.get().arbre.gagnerMaitrise(a, RebornCombat.get().arbreXpKillJoueur);
        }
        return Regles.porte(issue, accepte[0]);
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
        List<LivingEntity> l = new ArrayList<>(proches.size());
        for (LivingEntity e : proches) if (accepte(attaquant, e)) l.add(e);
        return l;
    }

    /**
     * Remplace {@code Combat.visable}, la règle que le moteur pose à chaque cible : la sienne, et la nôtre. Quelqu'un à terre
     * reste visable, sinon personne ne pourrait l'achever.
     */
    static boolean visable(LivingEntity attaquant, LivingEntity e) { return Combat.visableMoteur(attaquant, e) && accepte(attaquant, e); }

    /** La même chose dans {@code Hakke.premier} : la ruée des 64 Poings traverse les corps à terre, elle ne s'y arrête pas. */
    static boolean visableDebout(LivingEntity attaquant, LivingEntity e) { return visable(attaquant, e) && !service.estKo(e); }

    private static boolean accepte(LivingEntity attaquant, LivingEntity e) {
        return service != null && (!(e instanceof Player) || service.peutViser(attaquant instanceof Player p ? p : null, e));
    }

    /** Accroché à un mur, ou intouchable : il ne bouge que de lui-même. */
    private static boolean immuable(Player p) { return service.auMur(p) || !service.peutViser(null, p); }

    /** Remplace {@code setVelocity} : on ne pousse ni quelqu'un d'accroché à un mur, ni un corps KO, ni un intouchable. */
    static void pousser(Entity e, Vector v) {
        if (e instanceof Player p && service != null && (immuable(p) || service.estKo(p) && !TOMBES.contains(p.getUniqueId()))) return;
        e.setVelocity(v);
    }

    /** Remplace le {@code teleport} qui ramène sans cesse la cible du Juken à sa place : jamais un corps à terre. */
    static boolean deplacer(Entity e, Location l) {
        return !(e instanceof Player p && service != null && (immuable(p) || service.estKo(p))) && replacer(e, l);
    }

    /**
     * Ne combat plus : mort, à terre, ligoté, porté, accroché à un mur, en douane… Remplace {@code isDead} dans les techniques
     * qui durent : chez Reborn on ne meurt presque jamais, et une bulle ou un dragon tenait un corps à terre jusqu'au bout.
     * Celui qui vient de tomber compte encore : il part avec le coup.
     */
    static boolean horsCombat(Entity e) {
        return e.isDead() || e instanceof Player p && service != null && !TOMBES.contains(p.getUniqueId()) && !service.peut(p, Action.STYLE);
    }

    /**
     * Remplace tout {@code teleport(Location)} du moteur. Sans cause, c'est une téléportation de plugin : EssentialsX rend alors
     * le joueur intouchable et inoffensif quelques secondes ({@code teleport-invulnerability}). Le Pas de l'ombre ne blessait
     * personne, et une cible ramenée à sa place par le Jūken ne prenait plus rien. Celui qui ne combat plus (Percée noire ou
     * Harpon coupés par un KO, des menottes, un mur) reste où il est.
     */
    static boolean replacer(Entity e, Location l) {
        return !(e instanceof Player p && service != null && !service.peut(p, Action.STYLE)) && e.teleport(l, PlayerTeleportEvent.TeleportCause.UNKNOWN);
    }

    /** Tête de {@code freeze} (gel d'impact, arrêt du monde) : faux pour qui ne combat pas, la chaîne KO et les menottes le tiennent déjà. */
    static boolean geler(LivingEntity e) { return !(e instanceof Player p) || service == null || service.peut(p, Action.STYLE); }

    /** Tête de {@code englue} (Sphère noire) et {@code trempe} (Suiton) : on ne ralentit que qui combat ; relâcher, toujours. */
    static boolean ralentir(LivingEntity e, boolean oui) {
        return !oui || !(e instanceof Player p) || service == null || service.peut(p, Action.STYLE) && service.peutViser(null, p);
    }

    /**
     * Tête de {@code Arts.prend} : la Prison aqueuse éclate sur quelqu'un qui ne combat pas ou plus (son premier coup vient
     * peut-être de le mettre à terre) au lieu de l'enfermer, intouchable.
     */
    static boolean prendre(Arts arts, LivingEntity p, LivingEntity e, int num) {
        if (!(e instanceof Player j) || service == null || service.peut(j, Action.STYLE) && accepte(p, j)) return true;
        arts.creve(p, e, e.getLocation(), num);
        return false;
    }

    /**
     * Tête de {@code Arts.libere}. Le moteur annonce la fin autour de la bulle et ne rend sa pose qu'à un vivant : un captif
     * emmené loin, ou à terre, restait figé dans l'eau chez lui.
     */
    static void relacher(LivingEntity e, Location bulle, float force, int num) {
        if (!(e instanceof Player p)) return;
        Location ici = p.getLocation();
        if (!Objects.equals(ici.getWorld(), bulle.getWorld()) || ici.distanceSquared(bulle) > PORTEE_EFFETS * PORTEE_EFFETS) Arts.fin("suiton_prison", ici, force, num);
        if (horsCombat(p)) Proto.broadcast(ici, Proto.stop(p.getEntityId()));
    }

    /**
     * Tête de {@code stun} : faux si cette personne ne combat pas (KO, porté, ligoté, au mur, en douane…), ou si le moteur va
     * refuser juste après : Tourbillon Divin, technique qui n'étourdit pas, geste que rien n'interrompt.
     */
    static boolean etourdir(Combat c, LivingEntity e, int ticks) {
        if (c.inebranlable(e) || Hakke.intouchable(c, e) || Uchiha.jutsuEnCours(c)) return false;
        if (!(e instanceof Player p) || service == null) return true;
        if (!service.peut(p, Action.STYLE)) return false;
        // Comme le moteur : un petit étourdi ne raccourcit pas un long.
        Suivi v = suivi(c.state(p));
        v.finEtourdi = Math.max(c.now() + ticks, c.stunned(p) ? v.finEtourdi : 0);
        if (!Uchiha.captif(p)) etourdir(c, p, v);   // sinon au réveil : le Royaume dure peut-être plus longtemps
        return true;
    }

    private static void etourdir(Combat c, Player p, Suivi v) { service.etourdir(p, (v.finEtourdi - c.now()) * 50L); }

    /** Tête de {@code unstun}. La fin d'un étourdi plus court ne libère pas du Royaume Cauchemardesque. */
    static void finEtourdi(LivingEntity e) {
        if (!(e instanceof Player p) || service == null) return;
        PState s = RebornCombat.get().combat.peek(p);
        if (s != null) suivi(s).finEtourdi = 0;
        if (!Uchiha.captif(p)) service.finEtourdi(p);
    }

    /** Tête de {@code Uchiha.emprisonne}, qui n'étourdit pas lui-même : sans nous, le captif garderait ses techniques Reborn. */
    static boolean enfermer(Combat c, LivingEntity e) {
        if (!(e instanceof Player p) || service == null) return true;
        if (!service.peut(p, Action.STYLE)) return false;
        service.etourdir(p, CAUCHEMAR_MS);
        return true;
    }

    /**
     * Tête de {@code Uchiha.reveille}, que le moteur appelle aussi pour qui n'était pas captif. Un coup reçu avant ou pendant
     * peut l'étourdir plus longtemps que le Royaume : le moteur l'y laisse, ShinobiCore aussi.
     */
    static void liberer(LivingEntity e) {
        if (!(e instanceof Player p) || service == null || !Uchiha.captif(p)) return;
        Combat c = RebornCombat.get().combat;
        PState s = c.peek(p);
        if (s != null && suivi(s).finEtourdi > c.now()) etourdir(c, p, suivi(s));
        else service.finEtourdi(p);
    }

    /* ------------------------------------------------------------------ personnage */

    /** Remplace {@code getPersistentDataContainer} dans l'arbre et la couleur : rangé par personnage, pas par compte. */
    static PersistentDataContainer donnees(PersistentDataHolder h) {
        PersistentDataContainer compte = h.getPersistentDataContainer();
        return h instanceof Player p && service != null ? Donnees.pour(compte, service.personnage(p)) : compte;
    }
}

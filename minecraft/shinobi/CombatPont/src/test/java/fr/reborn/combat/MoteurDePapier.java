package fr.reborn.combat;

import com.reborn.shinobicore.api.CombatService;
import com.reborn.shinobicore.api.CombatService.Action;
import com.reborn.shinobicore.api.CombatService.Coup;
import com.reborn.shinobicore.api.CombatService.Issue;
import com.reborn.shinobicore.api.EnduranceService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
import sun.reflect.ReflectionFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleConsumer;
import java.util.function.Function;
import java.util.logging.Logger;

/**
 * Un moteur de combat et un ShinobiCore de papier : ils notent ce que le pont leur demande et répondent ce que l'essai a
 * décidé. Les classes plus bas portent les noms des patrons de signature et les remplacent pendant les essais.
 */
final class MoteurDePapier {

    final Combat combat = new Combat();
    final Map<Action, String> refus = new HashMap<>();
    final Set<Object> ko = new HashSet<>(), intouchables = new HashSet<>(), auMur = new HashSet<>();
    final Map<Object, Object> duels = new HashMap<>();
    final Map<Object, String> clans = new HashMap<>(), refusNature = new HashMap<>();
    final Map<Object, Integer> yeux = new HashMap<>();
    final Map<Object, UUID> personnages = new HashMap<>();
    final List<Player> enLigne = new ArrayList<>();
    final List<Coup> coups = new ArrayList<>();
    final List<Long> etourdis = new ArrayList<>();
    int finsEtourdi, stadesLus;
    /** Ce que rend le prochain coup ; {@link Issue#KO} met la cible à terre. */
    Issue issue = Issue.TOUCHE;
    /** Réserve de chakra de tous ; ce qu'on en a pris. */
    double chakra = 16000;
    final List<Double> payes = new ArrayList<>();
    /** Endurance de Reborn, sur 120 points ; négative : pas de ShinobiCombat. */
    double endurance = -1;
    static final World MONDE = faux(World.class, a -> null);

    MoteurDePapier() {
        Weapon.STYLES.clear();
        Techniques.PAR_STYLE.clear();
        Hakke.DOMES.clear();
        Hakke.RECENTS.clear();
        Juken.ONDES.clear();
        Uchiha.toutOublier();
        Tomoe.CACHES.clear();
        Tomoe.commandes = 0;
        Proto.envois.clear();
        Proto.diffuses.clear();
        CombatService service = service();
        ServicesManager services = faux(ServicesManager.class, a -> !a.nom.equals("load") ? null
                : a.args[0] == CombatService.class ? service : a.args[0] == EnduranceService.class && endurance >= 0 ? souffle() : null);
        ecrire(Bukkit.class, null, "server", faux(Server.class, a -> switch (a.nom) {
            case "getServicesManager" -> services;
            case "getOnlinePlayers" -> enLigne;
            default -> null;
        }));
        ecrire(MoteurReborn.class, null, "service", service);
        ecrire(MoteurReborn.class, null, "recharge", new Recharge(combat, service));
        RebornCombat.unique = sansConstructeur(RebornCombat.class);
        RebornCombat.unique.combat = combat;
        RebornCombat.unique.arbre = new Arbre();
        RebornCombat.unique.config = new YamlConfiguration();
        RebornCombat.unique.energieCout = new HashMap<>();
        RebornCombat.unique.endurance = true;
        RebornCombat.unique.auraConso = 2;
        RebornCombat.unique.enduranceM1 = new float[] {5, 6, 9};
        RebornCombat.unique.enduranceR = new float[] {18, 20, 25};
        Arts.creves.clear();
        Arts.fins.clear();
        ecrire(JavaPlugin.class, RebornCombat.unique, "logger", Logger.getAnonymousLogger());
        RebornCombat.unique.getLogger().setUseParentHandlers(false);
        MoteurReborn.avant(combat);   // oublie les KO de l'essai d'avant
    }

    /** Un joueur en ligne, avec un personnage et ce style en main. */
    Player joueur(String nom, int style) {
        Player p = vivant(Player.class, nom, Set.of());
        personnages.put(p, UUID.randomUUID());
        enLigne.add(p);
        Weapon.STYLES.put(p, style);
        return p;
    }

    Player staff(String nom) { return vivant(Player.class, nom, Set.of("reborncombat.admin")); }

    static <T extends LivingEntity> T vivant(Class<T> type, String nom, Set<String> permissions) {
        UUID id = UUID.randomUUID();
        return faux(type, a -> switch (a.nom) {
            case "getUniqueId" -> id;
            case "getName" -> nom;
            case "getEntityId" -> nom.hashCode();
            case "isOnline" -> true;
            case "getWorld" -> MONDE;
            case "getLocation" -> new Location(MONDE, 100, 64, -200);
            case "hasPermission" -> permissions.contains(a.args[0]);
            // sans cette cause, EssentialsX rend le joueur intouchable et inoffensif
            case "teleport" -> a.args.length == 2 && a.args[1] == org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.UNKNOWN;
            default -> null;
        });
    }

    private EnduranceService souffle() {
        return faux(EnduranceService.class, a -> switch (a.nom) {
            case "current" -> endurance;
            case "max" -> 120.0;
            case "tryConsume" -> {
                boolean assez = endurance >= (double) a.args[1];
                if (assez) endurance -= (double) a.args[1];
                yield assez;
            }
            default -> null;
        });
    }

    private CombatService service() {
        return faux(CombatService.class, a -> switch (a.nom) {
            case "refus" -> refus.get((Action) a.args[1]);
            case "peut" -> !refus.containsKey((Action) a.args[1]) && !ko.contains(a.args[0]);
            case "peutViser" -> !intouchables.contains(a.args[1])
                    && (a.args[0] == null || !duels.containsKey(a.args[0]) || duels.get(a.args[0]) == a.args[1]);
            case "estKo" -> ko.contains(a.args[0]);
            case "auMur" -> auMur.contains(a.args[0]);
            case "personnage" -> personnages.get(a.args[0]);
            case "clan" -> clans.get(a.args[0]);
            case "dojutsu" -> {
                stadesLus++;
                yield yeux.getOrDefault(a.args[0], 0);
            }
            case "refusNature" -> a.args[1] == null ? null : refusNature.get(a.args[0]);
            case "cout" -> a.args[1];
            case "chakraMax" -> 16000.0;
            case "chakra" -> chakra;
            case "payer" -> {
                boolean assez = chakra > (double) a.args[1];
                if (assez) {
                    chakra -= (double) a.args[1];
                    payes.add((double) a.args[1]);
                }
                yield assez;
            }
            case "etourdir" -> etourdis.add((Long) a.args[1]);
            case "finEtourdi" -> ++finsEtourdi;
            case "porter" -> {
                Coup c = (Coup) a.args[0];
                coups.add(c);
                ((DoubleConsumer) a.args[1]).accept(c.base());
                if (issue == Issue.KO) ko.add(c.cible());
                yield issue;
            }
            default -> null;
        });
    }

    record Appel(String nom, Object[] args) { }

    @SuppressWarnings("unchecked")
    static <T> T faux(Class<T> type, Function<Appel, Object> reponse) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (moi, m, args) -> switch (m.getName()) {
            case "hashCode" -> System.identityHashCode(moi);
            case "equals" -> moi == args[0];
            case "toString" -> type.getSimpleName();
            default -> {
                Object r = reponse.apply(new Appel(m.getName(), args));
                Class<?> t = m.getReturnType();
                if (t == void.class) yield null;
                yield r != null || !t.isPrimitive() ? r : t == boolean.class ? (Object) false : t == double.class ? (Object) 0.0 : (Object) 0;
            }
        });
    }

    /** Un JavaPlugin ne se construit pas hors serveur. */
    private static <T> T sansConstructeur(Class<T> type) {
        try {
            return type.cast(ReflectionFactory.getReflectionFactory()
                    .newConstructorForSerialization(type, Object.class.getDeclaredConstructor()).newInstance());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void ecrire(Class<?> classe, Object objet, String champ, Object valeur) {
        try {
            Field f = classe.getDeclaredField(champ);
            f.setAccessible(true);
            f.set(objet, valeur);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}

final class Combat {
    final Map<LivingEntity, PState> etats = new HashMap<>();
    final Set<LivingEntity> etourdis = new HashSet<>(), degeles = new HashSet<>();
    long maintenant = 1;
    /** Ce que le moteur répond au coup : faux pour une technique gardée. */
    boolean accepte = true;
    boolean jutsuEnCours;
    final Set<LivingEntity> inebranlables = new HashSet<>(), cloues = new HashSet<>();
    int aurasMontrees;
    /** Celui dont le tick échoue. */
    LivingEntity enPanne;
    int ticks;

    PState state(LivingEntity e) { return etats.computeIfAbsent(e, x -> new PState()); }
    PState peek(LivingEntity e) { return etats.get(e); }
    long now() { return maintenant; }
    boolean stunned(LivingEntity e) { return etourdis.contains(e); }
    void setStyle(Player p, int style, boolean son) { Weapon.STYLES.put(p, style); }
    void lowerGuard(LivingEntity e, PState s) { s.guarding = false; }
    void tickMoteur(LivingEntity e, PState s) {
        if (e == enPanne) throw new IllegalStateException("panne");
        ticks++;
    }
    void unfreeze(LivingEntity e) { degeles.add(e); }
    boolean inebranlable(LivingEntity e) { return inebranlables.contains(e); }
    void cloue(LivingEntity e, boolean oui) {
        if (oui) cloues.add(e);
        else cloues.remove(e);
    }
    void eteintAura(LivingEntity e, PState s) { s.aura = false; }
    void montreAura(LivingEntity e) { aurasMontrees++; }
    boolean degatsMoteur(LivingEntity p, LivingEntity t, float montant) { return accepte; }
    static boolean visableMoteur(LivingEntity p, LivingEntity e) { return p != e; }
}

final class PState {
    fr.reborn.combat.pont.Suivi reborn;
    boolean mod;
    Move move;
    int moveTick;
    String bufferedInput, pendingY;
    boolean yHeld, guarding, guardHeld, blade, charging;
    long dodgeUntil, chargePause;
    float energie, endurance = 100;
    boolean aura, aBout, tient, ancre;
    long enduranceDes;
    int saisie;
    Object prison;
    Location harpon;
    Vector kamiElan;
    LivingEntity lotusCible, proie, portee;
    final List<LivingEntity> emportes = new ArrayList<>();
    final Map<String, Long> techReady = new HashMap<>();
    boolean busy() { return move != null; }
}

final class Move {
    public final String id;
    public String anim;
    public int[] hits = {4, 90};
    public float mult = 1.1f;
    public static final Map<String, Move> ALL = new HashMap<>();
    Move(String id) { this.id = anim = id; }
    static Move get(String id) { return new Move(id); }
}

final class RebornCombat extends JavaPlugin {
    static RebornCombat unique;
    FileConfiguration config;
    Combat combat;
    Arbre arbre;
    int arbreXpKillJoueur;
    boolean endurance;
    float auraConso;
    float[] enduranceM1, enduranceR;
    Map<String, Integer> energieCout;
    static RebornCombat get() { return unique; }
    @Override public FileConfiguration getConfig() { return config; }
}

final class Arbre {
    int envois;
    void sync(Player p) { envois++; }
    void gagnerMaitrise(Player p, int xp) { }
}

final class Weapon {
    static final String[] NOMS = {"Hors combat", "Katana", "Griffes", "Taijutsu", "Jambes", "Tanto", "Chaines", "Shikotsumyaku", "Kenjutsu", "Kenjutsu lourd", "Juken"};
    static final Map<Player, Integer> STYLES = new HashMap<>();
    static int style(Player p) { return STYLES.getOrDefault(p, 0); }
    static boolean holdingKen(LivingEntity e) { return e instanceof Player p && (style(p) == 8 || style(p) == 9); }
    static boolean holdingLourd(LivingEntity e) { return e instanceof Player p && style(p) == 9; }
    static int styleParNom(String nom) { return Arrays.stream(NOMS).map(String::toLowerCase).toList().indexOf(nom); }
}

final class Techniques {
    static final Map<Integer, List<Tech>> PAR_STYLE = new LinkedHashMap<>();
    static byte[] recharge(String id, int ticks) { return ("recharge " + id + " " + ticks).getBytes(); }
    static void ajouter(int style, String... ids) {
        PAR_STYLE.put(style, Arrays.stream(ids).map(id -> new Tech(id, id, 0, Ou.SOL, 0, 0, 0, List.of(), "")).toList());
    }
    enum Ou { SOL, AIR, LIBRE }
    record Tech(String id, String nom, int recharge, Ou ou, int cout, int col, int ligne, List<String> requis, String desc) { }
}

final class Proto {
    static final List<String> envois = new ArrayList<>(), diffuses = new ArrayList<>();
    static void send(Player p, byte[] m) { envois.add(texte(m)); }
    static void broadcast(Location l, byte[] m) { diffuses.add(texte(m)); }
    static byte[] stop(int entite) { return "stop".getBytes(); }
    static byte[] couleur(int entite, int couleur) { return "couleur".getBytes(); }
    private static String texte(byte[] m) { return m[0] == 43 ? Arrays.toString(m) : new String(m); }
}

final class Arts {
    static final List<LivingEntity> creves = new ArrayList<>();
    static final List<String> fins = new ArrayList<>();
    boolean creve(LivingEntity lanceur, LivingEntity sur, Location o, int num) {
        creves.add(sur);
        return false;
    }
    static void fin(String nom, Location l, float force, int num) { fins.add(nom); }
}

final class Hakke {
    static final Set<LivingEntity> DOMES = new HashSet<>();
    static final Map<UUID, Object> RECENTS = new HashMap<>();
    static boolean intouchable(Combat c, LivingEntity e) { return DOMES.contains(e); }
}

final class Juken {
    static final Map<UUID, Object> ONDES = new HashMap<>();
}

final class Uchiha {
    static final Set<UUID> OUVERTS = new HashSet<>(), CAPTIFS = new HashSet<>();
    static final Map<UUID, Object> COPIES = new HashMap<>(), REGARDS = new HashMap<>(), EMPRUNTS = new HashMap<>();
    static final Map<UUID, Vu> VUS = new HashMap<>();
    static LivingEntity regardee;
    record Vu(String id, int style, long quand) { }
    static LivingEntity vise(Player p) { return regardee; }
    static void toutOublier() {
        VUS.clear();
        regardee = null;
        OUVERTS.clear();
        CAPTIFS.clear();
        COPIES.clear();
        REGARDS.clear();
        EMPRUNTS.clear();
    }
    static boolean ouvert(Player p) { return OUVERTS.contains(p.getUniqueId()); }
    static boolean captif(LivingEntity e) { return CAPTIFS.contains(e.getUniqueId()); }
    static boolean jutsuEnCours(Combat c) { return c.jutsuEnCours; }
    static int style(LivingEntity e) { return e instanceof Player p ? Weapon.style(p) : 0; }
}

final class Tomoe {
    static final Set<LivingEntity> CACHES = new HashSet<>();
    static int commandes;
    static void annonce(Player p) { }
    static void montre(LivingEntity e) { CACHES.remove(e); }
    static boolean commande(RebornCombat plugin, CommandSender qui, String[] args) { return ++commandes > 0; }
}

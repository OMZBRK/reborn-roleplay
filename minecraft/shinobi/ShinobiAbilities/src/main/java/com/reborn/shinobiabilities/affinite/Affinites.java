package com.reborn.shinobiabilities.affinite;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.reborn.shinobicore.technique.Mudra;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * L'épreuve d'une affinité élémentaire : canaliser son chakra, composer les mudras, maîtriser l'élément. Le serveur tire les épreuves,
 * rejoue chaque appui et juge seul ; le mod filme et dessine, pour le joueur comme pour ceux qui regardent.
 *
 * <p>Un seul objet par plugin. {@link #refus} dit si l'épreuve peut s'ouvrir, {@link #commencer} l'ouvre, et la {@link Demande} reçoit la
 * {@link Fin} une seule fois. Rien n'est dépensé, gagné ni écrit ici : c'est à celui qui demande d'en tirer les conséquences.
 */
public final class Affinites implements Listener, PluginMessageListener {

    static final String CANAL = "reborn:affinite";
    private static final int MESSAGE_MAX = 256;
    private static final long SILENCE = 10_000, OUBLI = 120_000;
    /** Le retard et l'avance admis entre l'horloge du joueur et la nôtre. */
    private static final long RETARD = 600, AVANCE = 120;
    /** Le temps de la carte de fin, quand quelqu'un attend le résultat. */
    private static final long CARTE = 7_000;
    private static final double VUE = 64;
    private static final int APPUIS_MAX = 6000;
    static final List<String> ELEMENTS = List.of("katon", "suiton", "raiton", "doton", "futon");
    /** Banc d'essai : écrit la partie dans la console, pour la faire jouer par un robot. */
    private static final boolean JOURNAL = Boolean.getBoolean("reborn.affinite.journal");

    /** RATE : il a manqué, ou renoncé. COUPE : interrompu par un coup, un KO, un départ ; à ne pas compter. */
    public enum Fin { REUSSI, RATE, COUPE }

    /**
     * Ce que l'on veut faire passer.
     *
     * @param element  katon, suiton, raiton, doton ou futon
     * @param rang     de 0 (D) à 4 (S)
     * @param titre    écrit au-dessus de la barre de mudras et sur la carte de fin
     * @param suite    les signes à composer ; nul : ceux de la maîtrise de l'élément
     * @param parSigne le temps par signe en millisecondes, sans la marge de ShinobiCore ; 0 : celui du rang
     * @param montrer  le parchemin montre la suite avant ; faux : elle se fait de mémoire
     * @param aide     un maître est là : la zone de chakra s'élargit d'un quart
     * @param fin      appelé une fois, quand tout est rangé ; nul : partie libre, que l'on peut rejouer
     */
    public record Demande(String element, int rang, String titre, List<Mudra> suite, long parSigne, boolean montrer, boolean aide, Consumer<Fin> fin) {}

    private static final class Seance {
        final Demande demande;
        final String element;
        final int rang;
        final Location origine;
        final Set<UUID> vus = new HashSet<>();
        Regles.Phase phase = Regles.Phase.CHAKRA;
        Regles.Flux flux;
        Epreuves.Epreuve epreuve;
        long graine, depuis, suite, nouvelles = System.currentTimeMillis(), geste = nouvelles;
        Regles.Phase apres;
        boolean reussi, porte;
        final List<long[]> appuis = new ArrayList<>();

        /** Le verdict, dès qu'il est connu : la carte de fin peut encore être à l'écran. */
        Fin verdict;

        Seance(Demande demande, Location origine) {
            this.demande = demande;
            this.element = demande.element();
            this.rang = demande.rang();
            this.origine = origine;
        }
    }

    private final Map<UUID, Seance> seances = new HashMap<>();
    private final JavaPlugin plugin;
    private final boolean shinobi;

    public Affinites(JavaPlugin plugin) {
        this.plugin = plugin;
        shinobi = Bukkit.getPluginManager().isPluginEnabled("ShinobiCore");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getMessenger().registerOutgoingPluginChannel(plugin, CANAL);
        Bukkit.getMessenger().registerIncomingPluginChannel(plugin, CANAL, this);
        Bukkit.getScheduler().runTaskTimer(plugin, this::avancer, 1, 1);
    }

    /* ================================================================ de l'extérieur */

    /** L'élément d'un nom (« Fūton », « katon »…), ou nul si ce n'en est pas un. */
    public static String element(String nom) {
        String m = nom == null ? "" : Normalizer.normalize(nom, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        return ELEMENTS.contains(m) ? m : null;
    }

    /** Le rang d'une lettre, de 0 (D, et E) à 4 (S). */
    public static int rang(char lettre) { return Math.max(0, Regles.RANGS.indexOf(Character.toUpperCase(lettre))); }

    public static boolean aLeMod(Player p) { return p.getListeningPluginChannels().contains(CANAL); }

    public boolean enCours(Player p) { return seances.containsKey(p.getUniqueId()); }

    /** Ce qui empêche ce joueur de commencer maintenant, à lui dire tel quel ; nul si rien. */
    public String refus(Player p) {
        if (!aLeMod(p)) return "Il manque le mod des affinités dans ton dossier mods.";
        if (enCours(p)) return "Termine d'abord ton entraînement en cours.";
        if (p.isInsideVehicle() || p.getGameMode() == GameMode.SPECTATOR || p.isFlying() || p.isInWater() || !((org.bukkit.entity.Entity) p).isOnGround()) return "Pose d'abord les pieds au sol.";
        return null;
    }

    /** Ouvre l'épreuve. Faux : refusée, et {@code fin} ne sera pas appelé. */
    public boolean commencer(Player p, Demande d) {
        if (refus(p) != null) return false;
        commencer(p, d, Regles.Phase.CHAKRA);
        return true;
    }

    /** Range tout sans prévenir celui qui a demandé : c'est lui qui arrête. */
    public void annuler(Player p) {
        Seance s = seances.get(p.getUniqueId());
        if (s != null) ranger(p, s, true);
    }

    /** À l'arrêt du plugin. */
    public void arreter() {
        for (UUID id : new ArrayList<>(seances.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) annuler(p);
        }
    }

    /* ================================================================ les étapes */

    void commencer(Player p, Demande d, Regles.Phase de) {
        Seance avant = seances.get(p.getUniqueId());
        Location la = avant == null ? p.getLocation() : avant.origine;
        if (avant != null) {
            couperMudras(p, avant);
            effacer(p, avant);
        }
        la.setPitch(0);
        Seance s = new Seance(d, la);
        seances.put(p.getUniqueId(), s);
        porter(p, s, la);
        passer(p, s, de);
    }

    private static void dire(Player p, String m) { p.sendMessage(Component.text(m, NamedTextColor.GRAY)); }

    /** Une étape s'ouvre : tirée ici, annoncée à tous. */
    private void passer(Player p, Seance s, Regles.Phase f) {
        s.phase = f;
        s.apres = null;
        s.appuis.clear();
        s.flux = null;
        s.epreuve = null;
        s.graine = ThreadLocalRandom.current().nextLong(1L << 48);
        s.depuis = System.currentTimeMillis();
        switch (f) {
            case CHAKRA -> s.flux = new Regles.Flux(s.rang, s.graine, s.demande.aide());
            case EPREUVE -> s.epreuve = Epreuves.creer(s.element, s.rang, s.graine);
            case PARCHEMIN -> {
                String non = shinobi ? Mudras.empechement(p) : "ShinobiCore n'est pas sur ce serveur.";
                if (non != null && s.demande.fin() != null) {
                    dire(p, "Entraînement interrompu : " + non);
                    fermer(p, true, Fin.COUPE);
                    return;
                }
                if (non == null && !s.demande.montrer()) {
                    composer(p, s);
                    return;
                }
                if (non != null) {
                    dire(p, "Mudras passés : " + non);
                    passer(p, s, Regles.Phase.EPREUVE);
                    return;
                }
            }
            default -> { }
        }
        if (JOURNAL) plugin.getLogger().info("ELEMENT " + s.element);
        if (JOURNAL) plugin.getLogger().info("PHASE " + f + " " + s.rang + " " + s.graine + " " + s.depuis);
        JsonObject o = message("phase", p);
        decrire(s, o);
        publier(p, s, o, true);
    }

    private void decrire(Seance s, JsonObject o) {
        o.addProperty("phase", s.phase.ordinal());
        o.addProperty("graine", s.graine);
        if (s.phase == Regles.Phase.PARCHEMIN) {
            JsonArray l = new JsonArray();
            for (int i : Mudras.rangs(s.demande)) l.add(i);
            o.add("suite", l);
        }
        if (s.phase == Regles.Phase.BILAN) o.addProperty("ok", s.reussi);
    }

    /** L'étape est jouée : tous le voient, puis la suivante s'ouvre. */
    private void clore(Player p, Seance s, boolean ok, String pourquoi) {
        s.reussi = ok;
        s.geste = System.currentTimeMillis();
        s.apres = !ok ? Regles.Phase.BILAN : switch (s.phase) {
            case CHAKRA -> Regles.Phase.PARCHEMIN;
            case MUDRAS -> Regles.Phase.EPREUVE;
            default -> Regles.Phase.BILAN;
        };
        if (s.apres == Regles.Phase.BILAN) s.verdict = ok ? Fin.REUSSI : Fin.RATE;
        s.suite = s.geste + (ok ? s.phase == Regles.Phase.CHAKRA ? 1700 : 1100 : 500);
        if (JOURNAL) plugin.getLogger().info("FIN " + s.phase + " " + ok + " " + pourquoi);
        JsonObject o = message("fin", p);
        o.addProperty("phase", s.phase.ordinal());
        o.addProperty("ok", ok);
        o.addProperty("pourquoi", pourquoi);
        publier(p, s, o, true);
    }

    /** À chaque tic du serveur : le jugement avance, l'étape suivante, les absents. */
    private void avancer() {
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Seance> e : new ArrayList<>(seances.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            Seance s = e.getValue();
            if (p == null) {
                seances.remove(e.getKey());
                continue;
            }
            if (p.isDead() || !p.getWorld().equals(s.origine.getWorld())) { lacherPrise(p); continue; }
            if (now - s.nouvelles > SILENCE) { fermer(p, true, Fin.COUPE); continue; }
            // Plus un geste depuis deux minutes : il a renoncé. Et la carte de fin d'une vraie séance ne reste pas.
            if (now - s.geste > OUBLI || s.demande.fin() != null && s.phase == Regles.Phase.BILAN && now - s.depuis > CARTE) {
                fermer(p, true, Fin.RATE);
                continue;
            }
            if (s.apres != null) {
                if (now >= s.suite) passer(p, s, s.apres);
                continue;
            }
            switch (s.phase) {
                case CHAKRA, EPREUVE -> juger(p, s, now - s.depuis - RETARD);
                case PARCHEMIN -> { if (now - s.depuis > Regles.lecture(s.rang)) composer(p, s); }
                default -> { }
            }
        }
    }

    /** La vraie barre de mudras de ShinobiCore, avec ses règles. */
    private void composer(Player p, Seance s) {
        s.phase = Regles.Phase.MUDRAS;
        s.depuis = System.currentTimeMillis();
        JsonObject o = message("phase", p);
        decrire(s, o);
        publier(p, s, o, true);
        boolean ouverte = Mudras.guider(p, s.demande, f -> {
            if (seances.get(p.getUniqueId()) != s || s.phase != Regles.Phase.MUDRAS || s.apres != null) return;
            if (f.equals("FERME")) fermer(p, true, Fin.RATE);
            else if (f.equals("COUPE") && s.demande.fin() != null) fermer(p, true, Fin.COUPE);
            else clore(p, s, f.equals("OK"), f.toLowerCase(Locale.ROOT));
        });
        if (JOURNAL) plugin.getLogger().info("MUDRAS " + ouverte + " " + java.util.Arrays.toString(Mudras.rangs(s.demande)));
        if (ouverte) return;
        if (s.demande.fin() != null) {
            dire(p, "Tu ne peux pas composer de signes maintenant : la séance ne compte pas.");
            fermer(p, true, Fin.COUPE);
        } else {
            dire(p, "Mudras passés : ton personnage ne peut pas composer maintenant.");
            clore(p, s, true, "passe");
        }
    }

    /** Le calcul rattrape l'instant {@code t} de l'étape, et dit si elle est finie. */
    private void juger(Player p, Seance s, long t) {
        int fin;
        if (s.flux != null) {
            s.flux.avancer(t);
            fin = s.flux.fin;
        } else {
            s.epreuve.avancer(t);
            fin = s.epreuve.fin;
        }
        if (fin != 0 && s.apres == null) clore(p, s, fin > 0, s.flux != null ? "chakra" : s.epreuve.fautes + " fautes");
    }

    /* ================================================================ les gestes du joueur */

    @Override
    public void onPluginMessageReceived(String canal, Player p, byte[] octets) {
        Seance s = seances.get(p.getUniqueId());
        if (s == null || octets.length > MESSAGE_MAX) return;
        try {
            recevoir(p, s, JsonParser.parseString(new String(octets, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (RuntimeException e) {
            plugin.getLogger().fine("Message illisible de " + p.getName() + " : " + e);
        }
    }

    private void recevoir(Player p, Seance s, JsonObject o) {
        long now = System.currentTimeMillis();
        s.nouvelles = now;
        switch (o.get("a").getAsString()) {
            case "appui" -> {
                if (s.apres != null || s.flux == null && s.epreuve == null || o.get("phase").getAsInt() != s.phase.ordinal() || s.appuis.size() >= APPUIS_MAX) return;
                long passe = now - s.depuis, deja = s.flux != null ? s.flux.t : s.epreuve.t;
                long t = Math.max(deja, Math.clamp(o.get("t").getAsLong(), Math.max(0, passe - RETARD), passe + AVANCE));
                int g = o.get("g").getAsInt();
                if (g < 0 || g > Epreuves.POSE || s.flux != null && g > Epreuves.TIENT) return;
                // Le point visé, en millimètres ; il ne sort pas de l'image.
                int x = o.has("x") ? Math.clamp(o.get("x").getAsInt(), -4000, 4000) : 0, y = o.has("y") ? Math.clamp(o.get("y").getAsInt(), -4000, 4000) : 0;
                s.geste = now;
                s.appuis.add(new long[]{t, g, x, y});
                if (s.flux != null) s.flux.appuyer(t, g == Epreuves.TIENT);
                else s.epreuve.geste(t, g, x / 1000.0, y / 1000.0);
                if (JOURNAL && g != Epreuves.POINT) plugin.getLogger().info("APPUI " + t + " " + g);
                JsonObject m = message("appui", p);
                m.add("l", liste(t, g, x, y));
                publier(p, s, m, false);
                juger(p, s, 0);
            }
            // Après un bilan : on reprend là où l'on a échoué, ou tout depuis le début.
            case "rejoue" -> { if (s.phase == Regles.Phase.BILAN && s.demande.fin() == null) commencer(p, s.demande, Regles.Phase.CHAKRA); }
            case "ferme" -> fermer(p, false, Fin.RATE);
            default -> { }
        }
    }

    /* ================================================================ la place */

    private void porter(Player p, Seance s, Location l) {
        s.porte = true;
        p.setFallDistance(0);
        p.teleport(l);
        s.porte = false;
    }

    /** Il reste où il est ; seule sa tête peut tourner. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void bouger(PlayerMoveEvent e) {
        if (e instanceof PlayerTeleportEvent) return;
        Seance s = seances.get(e.getPlayer().getUniqueId());
        if (s == null || !e.hasChangedPosition() || e.getTo().distanceSquared(s.origine) < 0.25) return;
        Location l = s.origine.clone();
        l.setYaw(e.getTo().getYaw());
        l.setPitch(e.getTo().getPitch());
        e.setTo(l);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void teleporter(PlayerTeleportEvent e) {
        Seance s = seances.get(e.getPlayer().getUniqueId());
        if (s != null && !s.porte && e.getTo().distanceSquared(e.getFrom()) > 9) lacherPrise(e.getPlayer());
    }

    /** Un vrai coup arrête l'exercice : l'épreuve ne protège personne. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void blesser(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) lacherPrise(p);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void quitter(PlayerQuitEvent e) { fermer(e.getPlayer(), false, Fin.COUPE); }

    /** Tout s'arrête. {@code sinon} : ce que l'on dit si rien n'était encore joué. */
    private void fermer(Player p, boolean prevenir, Fin sinon) {
        Seance s = seances.get(p.getUniqueId());
        if (s == null) return;
        ranger(p, s, prevenir);
        if (s.demande.fin() != null) s.demande.fin().accept(s.verdict != null ? s.verdict : sinon);
    }

    private void ranger(Player p, Seance s, boolean prevenir) {
        seances.remove(p.getUniqueId());
        couperMudras(p, s);
        if (prevenir) envoyer(p, message("ferme", p));
        effacer(p, s);
    }

    private void lacherPrise(Player p) { fermer(p, true, Fin.COUPE); }

    private void couperMudras(Player p, Seance s) { if (shinobi && s.phase == Regles.Phase.MUDRAS && s.apres == null) Mudras.annuler(p); }

    /* ================================================================ envoyer */

    private static JsonArray liste(long... l) {
        JsonArray a = new JsonArray();
        for (long n : l) a.add(n);
        return a;
    }

    private static JsonObject message(String t, Player p) {
        JsonObject o = new JsonObject();
        o.addProperty("t", t);
        o.addProperty("de", p.getUniqueId().toString());
        return o;
    }

    /** À tous ceux qui sont là ; qui arrive en cours de route reçoit d'abord où en est l'exercice, appuis compris. */
    private void publier(Player p, Seance s, JsonObject o, boolean aussiLui) {
        for (Player v : s.origine.getWorld().getPlayers()) {
            if (v == p && !aussiLui || v != p && (v.getLocation().distanceSquared(s.origine) > VUE * VUE || !v.canSee(p))) continue;
            if (!v.getListeningPluginChannels().contains(CANAL)) continue;
            if (s.vus.add(v.getUniqueId())) {
                JsonObject d = message("debut", p);
                d.addProperty("element", s.element);
                d.addProperty("rang", s.rang);
                if (s.demande.aide()) d.addProperty("aide", true);
                if (s.demande.fin() != null) d.addProperty("seance", s.demande.titre());
                JsonArray l = new JsonArray();
                for (double x : new double[]{s.origine.getX(), s.origine.getY(), s.origine.getZ(), s.origine.getYaw()}) l.add(x);
                d.add("place", l);
                envoyer(v, d);
                if (v != p && !o.get("t").getAsString().equals("phase")) {
                    JsonObject f = message("phase", p);
                    decrire(s, f);
                    f.addProperty("age", System.currentTimeMillis() - s.depuis);
                    envoyer(v, f);
                    JsonObject m = message("appui", p);
                    JsonArray tous = new JsonArray();
                    for (long[] a : s.appuis) for (long n : a) tous.add(n);
                    m.add("l", tous);
                    envoyer(v, m);
                    if (o.get("t").getAsString().equals("appui")) continue;
                }
            }
            envoyer(v, o);
        }
    }

    private void effacer(Player p, Seance s) {
        for (UUID id : s.vus) {
            Player v = Bukkit.getPlayer(id);
            if (v != null && v != p) envoyer(v, message("rien", p));
        }
    }

    private void envoyer(Player p, JsonObject o) {
        if (p.getListeningPluginChannels().contains(CANAL)) p.sendPluginMessage(plugin, CANAL, o.toString().getBytes(StandardCharsets.UTF_8));
    }
}

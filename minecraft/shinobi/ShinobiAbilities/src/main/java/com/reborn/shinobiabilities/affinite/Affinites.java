package com.reborn.shinobiabilities.affinite;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.reborn.shinobicore.api.EtatService;
import com.reborn.shinobicore.api.etat.Capacite;
import com.reborn.shinobicore.technique.Mudra;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.util.Vector;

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
    private static final long OUBLI = 120_000;
    /**
     * Le joueur est jugé à son heure à lui : son mod dit quatre fois par seconde où il en est, et le calcul ne dépasse pas ce qu'il a dit.
     * Un Wi-Fi qui hoquette ou un petit PC qui se fige ne coûtent donc rien ; l'heure qu'il donne ne peut pas traîner de plus de
     * {@code PATIENCE}. S'il se tait, rien n'avance sans lui : muet plus longtemps que cela, sa connexion est tenue pour coupée, à son
     * retour ou au bout de {@code SILENCE}. {@code MUET} : de même, quand le temps d'un signe s'est écoulé sans lui.
     */
    private static final long PATIENCE = 3000, AVANCE = 120, SILENCE = 10_000, MUET = 1000;
    /** Le temps de la carte de fin, quand quelqu'un attend le résultat. */
    private static final long CARTE = 7_000;
    private static final double VUE = 64;
    private static final int APPUIS_MAX = 6000;
    static final List<String> ELEMENTS = List.of("katon", "suiton", "raiton", "doton", "futon");
    /** Banc d'essai : écrit la partie dans la console, pour la faire jouer par un robot. */
    private static final boolean JOURNAL = Boolean.getBoolean("reborn.affinite.journal");

    /**
     * RATE : il a manqué, ou renoncé, ou il perdait pied quand on l'a interrompu. COUPE : interrompu par un coup, un KO, un départ alors que
     * tout allait bien ; à ne pas compter, mais pas à recommencer dans la seconde. ANNULE : rien n'a eu lieu (mudras éteints, shaders, arrêt du serveur).
     */
    public enum Fin { REUSSI, RATE, COUPE, ANNULE }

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
        long graine, depuis, suite, geste = System.currentTimeMillis();
        /** L'instant de l'étape où en est le joueur, d'après lui ; et quand son mod a parlé pour la dernière fois. */
        long entendu, parole = System.currentTimeMillis();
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

        /** Perdait-il pied ? La moitié de ses fautes, ou de son temps hors de la zone, déjà dépensée. */
        boolean perdait() {
            if (phase == Regles.Phase.CHAKRA && flux != null) return flux.dehors > flux.permis() / 2;
            return phase == Regles.Phase.EPREUVE && epreuve != null && perd(epreuve.fautes, rang);
        }
    }

    /** Dès une faute au rang S, B et A, deux aux rangs D et C : sinon, se faire interrompre sauverait un échec. */
    static boolean perd(int fautes, int rang) { return fautes * 2 >= Regles.FAUTES[rang]; }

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
        String etat = etat(p);
        if (etat != null) return etat;
        if (p.isInsideVehicle() || p.getGameMode() == GameMode.SPECTATOR || p.isFlying() || p.isInWater() || !((org.bukkit.entity.Entity) p).isOnGround()) return "Pose d'abord les pieds au sol.";
        if (Float.isNaN(face(p.getLocation()))) return "Il te faut un peu de place autour de toi pour cet entraînement.";
        return null;
    }

    /** Ce que la matrice des états interdit à ce joueur (gelé, menotté, étourdi, porté…), ou nul. */
    private String etat(Player p) {
        if (!shinobi) return null;
        EtatService e = EtatService.get();
        return e == null ? null : e.refus(p.getUniqueId(), Capacite.CANALISER);
    }

    /** Ce que la caméra de l'épreuve occupe devant l'élève : sa distance, ses angles, et la largeur du plan où l'on vise. */
    private static final double RECUL = 4.15, LARGE = 1.35;
    private static final double[] TOURS = {0, 17, 34};

    /**
     * Vers où le tourner pour que la caméra ait sa place devant lui : au plus près de son regard. Face à un mur ou à une étagère, l'image se
     * collerait à lui et il ne pourrait plus viser. NaN s'il n'y a pas la place.
     */
    private static float face(Location la) {
        float serre = Float.NaN;
        for (int i = 0; i < 16; i++) {
            float cap = la.getYaw() + (i + 1) / 2 * (i % 2 == 0 ? 22.5f : -22.5f);
            double a = Math.toRadians(cap);
            Vector avant = new Vector(-Math.sin(a), 0, Math.cos(a)), droite = new Vector(-Math.cos(a), 0, -Math.sin(a));
            boolean libre = true;
            for (double t : TOURS) {
                double b = Math.toRadians(t);
                Vector d = avant.clone().multiply(Math.cos(b)).add(droite.clone().multiply(Math.sin(b)));
                libre = libre && libre(la.clone().add(0, 1.3, 0), d, RECUL);
            }
            if (!libre) continue;
            Location plan = la.clone().add(avant.clone().multiply(0.55)).add(0, 1.3, 0);
            if (libre(plan, droite, LARGE) && libre(plan, droite.clone().multiply(-1), LARGE)) return cap;
            if (Float.isNaN(serre)) serre = cap;
        }
        return serre;
    }

    private static boolean libre(Location de, Vector vers, double loin) { return de.getWorld().rayTraceBlocks(de, vers, loin, FluidCollisionMode.NEVER, true) == null; }

    /** Ouvre l'épreuve. Faux : refusée, et {@code fin} ne sera pas appelé. */
    public boolean commencer(Player p, Demande d) {
        if (refus(p) != null) return false;
        commencer(p, d, Regles.Phase.CHAKRA);
        return true;
    }

    /** KO, départ, changement de personnage : l'exercice s'arrête là ; un verdict déjà affiché reste acquis. */
    public void interrompre(Player p) { lacherPrise(p); }

    /** À l'arrêt du plugin : personne n'y est pour rien. */
    public void arreter() {
        for (UUID id : new ArrayList<>(seances.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) fermer(p, false, Fin.ANNULE);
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
        if (avant == null) {
            float cap = face(la);
            if (!Float.isNaN(cap)) la.setYaw(cap);
        }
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
        s.depuis = s.parole = System.currentTimeMillis();
        s.entendu = 0;
        switch (f) {
            case CHAKRA -> s.flux = new Regles.Flux(s.rang, s.graine, s.demande.aide());
            case EPREUVE -> s.epreuve = Epreuves.creer(s.element, s.rang, s.graine);
            case PARCHEMIN -> {
                String non = shinobi ? Mudras.empechement(p) : "ShinobiCore n'est pas sur ce serveur.";
                if (non != null && s.demande.fin() != null) {
                    plugin.getLogger().info("Épreuve de " + p.getName() + " interrompue : " + non);
                    dire(p, "Entraînement interrompu : les mudras ne sont pas disponibles. Ta séance ne compte pas.");
                    fermer(p, true, Fin.ANNULE);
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
            // Gelé, menotté ou étourdi en cours de route : la matrice des états a le dernier mot.
            if (Bukkit.getCurrentTick() % 10 == 0 && s.verdict == null) {
                String non = etat(p);
                if (non != null) {
                    dire(p, non);
                    lacherPrise(p);
                    continue;
                }
            }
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
                case CHAKRA, EPREUVE -> {
                    if (now - s.parole > SILENCE) lacherPrise(p);
                    else juger(p, s, Math.min(now - s.depuis, s.entendu));
                }
                case PARCHEMIN -> { if (now - s.depuis > Regles.lecture(s.rang)) composer(p, s); }
                default -> { }
            }
        }
    }

    /** La vraie barre de mudras de ShinobiCore, avec ses règles. */
    private void composer(Player p, Seance s) {
        s.phase = Regles.Phase.MUDRAS;
        s.depuis = s.parole = System.currentTimeMillis();
        JsonObject o = message("phase", p);
        decrire(s, o);
        publier(p, s, o, true);
        boolean ouverte = Mudras.guider(p, s.demande, f -> {
            if (seances.get(p.getUniqueId()) != s || s.phase != Regles.Phase.MUDRAS || s.apres != null) return;
            if (f.equals("FERME")) fermer(p, true, Fin.RATE);
            // Le temps d'un signe a filé sans nouvelles de lui : c'est sa connexion, pas sa mémoire. Un signe faux, lui, est arrivé jusqu'ici.
            else if (s.demande.fin() != null && (f.equals("COUPE") || f.equals("TEMPS") && System.currentTimeMillis() - s.parole > MUET)) lacherPrise(p);
            else clore(p, s, f.equals("OK"), f.toLowerCase(Locale.ROOT));
        });
        if (JOURNAL) plugin.getLogger().info("MUDRAS " + ouverte + " " + java.util.Arrays.toString(Mudras.rangs(s.demande)));
        if (ouverte) return;
        if (s.demande.fin() != null) {
            dire(p, "Tu ne peux pas composer de signes maintenant : la séance ne compte pas.");
            fermer(p, true, Fin.ANNULE);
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
        long muet = System.currentTimeMillis() - s.parole;
        s.parole += muet;
        // Rattraper d'un coup tout ce temps le ferait rater, sa dernière touche figée.
        if (muet > PATIENCE && s.apres == null && (s.phase == Regles.Phase.CHAKRA || s.phase == Regles.Phase.EPREUVE)) { lacherPrise(p); return; }
        try {
            recevoir(p, s, JsonParser.parseString(new String(octets, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (RuntimeException e) {
            plugin.getLogger().fine("Message illisible de " + p.getName() + " : " + e);
        }
    }

    private void recevoir(Player p, Seance s, JsonObject o) {
        long now = System.currentTimeMillis();
        switch (o.get("a").getAsString()) {
            case "appui" -> {
                if (s.apres != null || s.flux == null && s.epreuve == null || o.get("phase").getAsInt() != s.phase.ordinal() || s.appuis.size() >= APPUIS_MAX) return;
                long deja = s.flux != null ? s.flux.t : s.epreuve.t, t = Math.max(deja, heure(s, o, now));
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
            // Il est là, et dit où il en est : tout geste d'avant cet instant nous est déjà parvenu.
            case "ici" -> { if (s.apres == null && o.has("t") && o.get("phase").getAsInt() == s.phase.ordinal()) heure(s, o, now); }
            // Un pack de shaders ne dessine ni l'eau, ni les pierres, ni les feuilles : il jouerait à l'aveugle.
            case "shaders" -> {
                // Le mod le dit à l'ouverture, une fois. Plus tard, ce serait une façon d'effacer un échec.
                if (s.phase != Regles.Phase.CHAKRA || !s.appuis.isEmpty() || now - s.depuis > 5000) { lacherPrise(p); return; }
                dire(p, "Coupe ton pack de shaders le temps de l'entraînement : il cache l'épreuve. Ta séance ne compte pas.");
                fermer(p, true, Fin.ANNULE);
            }
            // Après un bilan : on reprend là où l'on a échoué, ou tout depuis le début.
            case "rejoue" -> { if (s.phase == Regles.Phase.BILAN && s.demande.fin() == null) commencer(p, s.demande, Regles.Phase.CHAKRA); }
            case "ferme" -> fermer(p, false, Fin.RATE);
            default -> { }
        }
    }

    /** L'instant que donne le joueur, ramené à ce qui est possible. */
    private static long heure(Seance s, JsonObject o, long now) {
        long passe = now - s.depuis, t = Math.clamp(o.get("t").getAsLong(), Math.max(0, passe - PATIENCE), passe + AVANCE);
        s.entendu = Math.max(s.entendu, t);
        return t;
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
        if (s == null || !e.hasChangedPosition() || !s.origine.getWorld().equals(e.getTo().getWorld()) || e.getTo().distanceSquared(s.origine) < 0.25) return;
        Location l = s.origine.clone();
        l.setYaw(e.getTo().getYaw());
        l.setPitch(e.getTo().getPitch());
        e.setTo(l);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void teleporter(PlayerTeleportEvent e) {
        Seance s = seances.get(e.getPlayer().getUniqueId());
        if (s != null && !s.porte && (!e.getTo().getWorld().equals(e.getFrom().getWorld()) || e.getTo().distanceSquared(e.getFrom()) > 9)) lacherPrise(e.getPlayer());
    }

    /** Les chiffres composent les signes et choisissent aussi l'objet en main : le rouleau n'en bouge pas de tout l'exercice. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void tenir(PlayerItemHeldEvent e) { if (enCours(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void echanger(PlayerSwapHandItemsEvent e) { if (enCours(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void lacher(PlayerDropItemEvent e) { if (enCours(e.getPlayer())) e.setCancelled(true); }

    /** Il a les mains prises : il ne frappe personne pendant l'exercice. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void frapper(EntityDamageByEntityEvent e) { if (e.getDamager() instanceof Player p && enCours(p)) e.setCancelled(true); }

    /** Ce qui ronge sans frapper ne déconcentre pas. */
    private static final Set<EntityDamageEvent.DamageCause> LENTS = Set.of(EntityDamageEvent.DamageCause.STARVATION, EntityDamageEvent.DamageCause.POISON,
        EntityDamageEvent.DamageCause.WITHER, EntityDamageEvent.DamageCause.FIRE_TICK, EntityDamageEvent.DamageCause.FREEZE);

    /** Un vrai coup arrête l'exercice : l'épreuve ne protège personne. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void blesser(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && !LENTS.contains(e.getCause())) lacherPrise(p);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void quitter(PlayerQuitEvent e) {
        lacherPrise(e.getPlayer());
        // Spectateur parti : à son retour, il devra tout recevoir de nouveau.
        for (Seance s : seances.values()) s.vus.remove(e.getPlayer().getUniqueId());
    }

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

    /** Interrompu de l'extérieur. Un ami qui frappe ou une partie quittée n'effacent pas un échec déjà bien engagé. */
    private void lacherPrise(Player p) {
        Seance s = seances.get(p.getUniqueId());
        if (s != null) fermer(p, true, s.perdait() ? Fin.RATE : Fin.COUPE);
    }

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
        byte[] octets = null;
        for (Player v : s.origine.getWorld().getPlayers()) {
            if (v == p && !aussiLui) continue;
            if (v != p && (v.getLocation().distanceSquared(s.origine) > VUE * VUE || !v.canSee(p))) {
                // Sorti de portée : on l'oublie, et il reprendra tout depuis le début de l'étape s'il revient.
                if (s.vus.remove(v.getUniqueId())) envoyer(v, message("rien", p));
                continue;
            }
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
            if (octets == null) octets = octets(o);
            envoyer(v, octets);
        }
    }

    private void effacer(Player p, Seance s) {
        for (UUID id : s.vus) {
            Player v = Bukkit.getPlayer(id);
            if (v != null && v != p) envoyer(v, message("rien", p));
        }
    }

    private static byte[] octets(JsonObject o) { return o.toString().getBytes(StandardCharsets.UTF_8); }

    private void envoyer(Player p, JsonObject o) { envoyer(p, octets(o)); }

    /** Bukkit ne transmet qu'à ceux qui écoutent ce canal. Plugin déjà éteint (arrêt du serveur) : rien ne part, rien ne casse. */
    private void envoyer(Player p, byte[] octets) {
        if (!plugin.isEnabled() || !p.isOnline()) return;
        try {
            p.sendPluginMessage(plugin, CANAL, octets);
        } catch (RuntimeException e) {
            plugin.getLogger().fine("Message non envoyé à " + p.getName() + " : " + e);
        }
    }
}

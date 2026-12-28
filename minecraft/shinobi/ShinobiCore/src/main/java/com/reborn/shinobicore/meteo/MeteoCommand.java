package com.reborn.shinobicore.meteo;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.JournalService;
import com.reborn.shinobicore.panel.Champs;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.reborn.shinobicore.meteo.Meteo.*;

/**
 * {@code /meteo <type> [intensité] [durée] [cible]} — météo visuelle du mod client (mod-hud {@code MeteoClient} :
 * brouillard, filtre plein écran, particules, sons), tenue et envoyée par {@link MeteoService}.
 *
 * <p><b>Types</b> : {@code clair} (0), {@code pluie} (1), {@code sable} (2, vent de sable), {@code brume} (3),
 * {@code blizzard} (4, tempête de neige) et {@code tempetesable} (5, tempête de sable dense). Les alias
 * {@code /blizzard}, {@code /tempetedeneige} et {@code /tempetedesable} lancent directement le type correspondant.
 *
 * <p><b>Intensité</b> : 0-100, {@code leger} (25), {@code moyen} (55), {@code fort}/{@code tempete} (90), ou pour le
 * blizzard et la tempête de sable une <b>visibilité en blocs</b> {@code v8} (convertie par la courbe
 * {@link #visibilite(float)} que le mod applique à l'identique).
 *
 * <p><b>Durée</b> (facultative) : {@code 30s}, {@code 10m}, {@code 2h} ; à l'échéance la météo posée s'efface.
 *
 * <p><b>Cible</b> : {@code tous} (défaut : météo globale, efface les autres sauf les zones posées depuis le panel),
 * {@code monde} (le monde de l'émetteur), {@code ici [rayon]} (une zone ronde autour de l'émetteur, fondue sur son bord),
 * ou un joueur. Priorité : joueur &gt; zone &gt; monde &gt; globale. {@code /meteo clair ici} retire les zones où l'on se
 * trouve, {@code /meteo clair monde} la météo du monde, {@code /meteo liste} affiche ce qui est posé.
 *
 * <p>Rien de ce que pose la commande n'est sauvegardé au redémarrage, même à la place d'une météo du panel.
 * Chaque pose est <b>journalisée</b> ({@code STAFF / METEO}).
 */
public final class MeteoCommand implements TabExecutor {

    private final ShinobiCore plugin;
    private final MeteoService service;
    private final Meteos meteos;

    public MeteoCommand(ShinobiCore plugin, MeteoService service) {
        this.plugin = plugin;
        this.service = service;
        this.meteos = service.meteos();
    }

    /* ------------------------------------------------------------------ commande */

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String l = label.toLowerCase(Locale.ROOT);
        if (l.contains(":")) l = l.substring(l.indexOf(':') + 1);
        // /blizzard, /tempetedeneige, /tempetedesable : le type est dans le nom de la commande
        Byte impose = switch (l) {
            case "blizzard", "tempetedeneige" -> BLIZZARD;
            case "tempetedesable" -> TEMPETE_SABLE;
            default -> null;
        };
        if (impose == null && args.length >= 1 && (args[0].equalsIgnoreCase("liste") || args[0].equalsIgnoreCase("list"))) {
            liste(sender);
            return true;
        }
        int debut = impose != null ? 0 : 1;
        Byte type = impose != null ? impose : args.length >= 1 ? type(args[0]) : null;
        if (type == null) {
            sender.sendMessage("§cUsage : /" + label + " <pluie|sable|brume|blizzard|tempetesable|clair> [intensité 0-100 | "
                    + "leger | moyen | fort | v<blocs>] [durée 30s|10m|2h] [tous|monde|ici [rayon]|joueur] — /" + label + " liste");
            return true;
        }
        float intensite = type == CLAIR ? 0f : 0.8f;
        long dureeMs = 0L;
        String cible = "tous";
        double rayon = plugin.getConfig().getDouble("meteo.zone-rayon-defaut", 150.0);
        boolean intensiteLue = false, dureeLue = false, cibleLue = false;
        for (int i = debut; i < args.length; i++) {
            String a = args[i];
            if (!intensiteLue && type != CLAIR) {
                Float n = niveau(a, type);
                if (n != null) { intensite = n; intensiteLue = true; continue; }
            }
            if (!dureeLue) {
                Long d = duree(a);
                if (d != null) { dureeMs = d; dureeLue = true; continue; }
            }
            if (!cibleLue) {
                cible = a;
                cibleLue = true;
                if ((a.equalsIgnoreCase("ici") || a.equalsIgnoreCase("zone")) && i + 1 < args.length) {
                    try { rayon = Math.max(8, Math.min(2000, Double.parseDouble(args[i + 1]))); i++; }
                    catch (NumberFormatException ignored) { }
                }
                continue;
            }
            sender.sendMessage("§cArgument inattendu : " + a);
            return true;
        }
        long fin = dureeMs > 0 ? System.currentTimeMillis() + dureeMs : 0L;
        Meteo meteo = new Meteo(type, intensite, fin);
        String desc = meteo.description(dureeMs);
        String portee;
        Location lieu = sender instanceof Player sp ? sp.getLocation() : null;

        switch (cible.toLowerCase(Locale.ROOT)) {
            case "tous", "all", "global", "partout" -> {
                meteos.tous(meteo);
                portee = "partout";
            }
            case "monde", "world" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("§cDepuis la console : « tous » ou un joueur."); return true; }
                meteos.monde(p.getWorld().getName(), type == CLAIR && dureeMs == 0 ? null : meteo);
                portee = "monde " + p.getWorld().getName();
            }
            case "ici", "zone" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("§cDepuis la console : « tous » ou un joueur."); return true; }
                Location c = p.getLocation();
                if (type == CLAIR) {
                    portee = meteos.retirerIci(c.getWorld().getName(), c.getX(), c.getZ()) + " zone(s) retirée(s)";
                } else {
                    Zone z = meteos.ajouter(null, c.getWorld().getName(), c.getX(), c.getZ(), rayon, meteo,
                            Champs.auteur(p.getName()));
                    portee = "zone n°" + z.id() + " (rayon " + Math.round(rayon) + ")";
                }
            }
            default -> {
                Player p = com.reborn.shinobicore.character.PlayerIds.online(sender, cible);
                if (p == null) { sender.sendMessage("§cJoueur introuvable : " + cible); return true; }
                meteos.joueur(p.getUniqueId(), meteo);   // « clair » = beau temps forcé pour ce joueur
                portee = "joueur " + p.getName();
                lieu = p.getLocation();
            }
        }
        sender.sendMessage("§aMétéo : §f" + desc + " §7— " + portee);
        journaliser(sender, desc + " · " + portee, lieu);
        service.appliquer();   // envoi immédiat
        return true;
    }

    private void liste(CommandSender s) {
        long now = System.currentTimeMillis();
        s.sendMessage("§6Météo globale : §f" + texte(meteos.globale(), now));
        for (var e : meteos.mondes().entrySet()) {
            s.sendMessage("§6Monde " + monde(e.getKey()) + " : §f" + texte(e.getValue(), now));
        }
        for (Zone z : meteos.zones()) {
            // une zone du panel attend son monde : son nom dit lequel
            s.sendMessage("§6" + z.titre() + " §7(" + (z.panel() ? z.monde() : monde(z.monde())) + ", rayon "
                    + Math.round(z.rayon()) + ") : §f" + texte(z.meteo(), now));
        }
        for (var e : meteos.individuelles().entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            s.sendMessage("§6Joueur " + (p == null ? e.getKey() : p.getName()) + " : §f" + texte(e.getValue(), now));
        }
    }

    private static String texte(Meteo m, long now) { return m.description(m.reste(now)); }

    private static String monde(String nom) { return Bukkit.getWorld(nom) == null ? "?" : nom; }

    private void journaliser(CommandSender sender, String detail, Location lieu) {
        try {
            JournalService j = plugin.journal();
            if (j == null) return;
            JournalService.Entree e = j.entree(JournalService.Categorie.STAFF, "METEO").acteur(sender).detail(detail);
            if (lieu != null) e.lieu(lieu);
            e.ecrire();
        } catch (RuntimeException ignored) {
            // journal indisponible (démarrage) : la commande reste valable
        }
    }

    /* ------------------------------------------------------------------ analyse des arguments */

    private static Byte type(String s) {
        String n = java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace("_", "").replace("-", "");
        return switch (n) {
            case "clair", "beau", "aucune" -> CLAIR;
            case "pluie", "orage" -> PLUIE;
            case "sable", "ventdesable", "vent" -> SABLE;
            case "brume", "brouillard" -> BRUME;
            case "blizzard", "neige", "tempetedeneige", "tempeteneige" -> BLIZZARD;
            case "tempetesable", "tempetedesable", "simoun" -> TEMPETE_SABLE;
            default -> null;
        };
    }

    /**
     * Intensité : un pourcentage 0-100, un niveau nommé (leger 25, moyen 55, fort / tempete 90) ou, pour le blizzard et
     * la tempête de sable, une visibilité en blocs ({@code v8}, {@code 8b}).
     */
    private static Float niveau(String s, byte type) {
        String t = s.toLowerCase(Locale.ROOT);
        switch (t) {
            case "leger", "léger", "faible" -> { return 0.25f; }
            case "moyen" -> { return 0.55f; }
            case "fort", "tempete", "tempête" -> { return 0.9f; }
            case "max", "extreme", "extrême" -> { return 1f; }
            default -> { }
        }
        if (type == BLIZZARD || type == TEMPETE_SABLE) {
            String b = t.startsWith("v") ? t.substring(1) : t.endsWith("blocs") ? t.substring(0, t.length() - 5)
                    : t.endsWith("b") ? t.substring(0, t.length() - 1) : null;
            if (b != null) {
                try { return intensitePourVisibilite(Float.parseFloat(b.replace(',', '.'))); }
                catch (NumberFormatException ignored) { return null; }
            }
        }
        try {
            return Math.max(0, Math.min(100, Integer.parseInt(t))) / 100f;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Durée : {@code 30s}, {@code 10m} / {@code 10min}, {@code 2h} ; null si ce n'en est pas une. */
    private static Long duree(String s) {
        var m = java.util.regex.Pattern.compile("^(\\d{1,5})(s|sec|m|min|h)$").matcher(s.toLowerCase(Locale.ROOT));
        if (!m.matches()) return null;
        long n = Long.parseLong(m.group(1));
        return switch (m.group(2)) {
            case "s", "sec" -> n * 1000L;
            case "m", "min" -> n * 60_000L;
            default -> n * 3_600_000L;
        };
    }

    /**
     * Visibilité (blocs) du blizzard et de la tempête de sable selon l'intensité — <b>même courbe que le mod</b>
     * ({@code MeteoCourbes.visibilite}) : 100 % → 6 blocs, 90 % → ~8, 75 % → 12, 55 % → ~21, 25 % → ~48.
     */
    public static float visibilite(float i) {
        return (float) (6.0 * Math.exp(K_VIS * (1.0 - Math.max(0f, Math.min(1f, i)))));
    }

    private static final double K_VIS = 4.0 * Math.log(2.0);   // 12 blocs à 75 %

    public static float intensitePourVisibilite(float blocs) {
        double b = Math.max(6.0, Math.min(96.0, blocs));
        return (float) Math.max(0.0, Math.min(1.0, 1.0 - Math.log(b / 6.0) / K_VIS));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        String debut = args[args.length - 1].toLowerCase(Locale.ROOT);
        String l = alias.toLowerCase(Locale.ROOT);
        int decal = (l.equals("blizzard") || l.equals("tempetedeneige") || l.equals("tempetedesable")) ? 1 : 0;
        int pos = args.length + decal;
        if (pos == 1) {
            out.addAll(TYPES);
            out.add("liste");
        } else if (pos == 2) {
            out.addAll(List.of("leger", "moyen", "fort", "100", "v8", "v12"));
        } else if (pos == 3) {
            out.addAll(List.of("5m", "15m", "1h", "tous", "monde", "ici"));
        } else {
            out.addAll(List.of("tous", "monde", "ici"));
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        }
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(debut));
        return out;
    }
}

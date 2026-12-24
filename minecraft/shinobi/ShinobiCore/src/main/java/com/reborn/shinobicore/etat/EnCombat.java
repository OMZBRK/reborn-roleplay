package com.reborn.shinobicore.etat;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.JournalService.Categorie;
import com.reborn.shinobicore.journal.Journal;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * État « <b>en combat</b> » (décision du 14/10, docs/technique/ETATS_JOUEUR.md §11 n° 4) : un joueur qui porte ou reçoit
 * un coup d'un autre joueur est en combat pendant {@code combat.duree-secondes} (15 s par défaut) après le dernier coup.
 *
 * <ul>
 *   <li>Lu par {@link Verrous#changementPerso} et {@link Verrous#teleportation} : pas de changement de personnage ni de
 *       départ de parcours en plein combat (évasion).</li>
 *   <li><b>Déconnexion en combat</b> : journal ({@code COMBAT / DECO_EN_COMBAT}) et alerte au Poste de garde ; pas de
 *       sanction automatique.</li>
 * </ul>
 * Mémoire seulement (un redémarrage met fin aux combats). Une déconnexion n'y met pas fin : partir et revenir aurait levé
 * le verrou en plein affrontement.
 */
public final class EnCombat implements Listener {

    /** Dernier coup donné ou reçu : sa date (ms) et l'autre joueur. */
    record Coup(long quand, UUID adversaire) { }

    static final Map<UUID, Coup> derniers = new ConcurrentHashMap<>();
    private static volatile long dureeMs = 15_000L;

    private final ShinobiCore plugin;

    public EnCombat(ShinobiCore plugin) {
        this.plugin = plugin;
        reloadConfig();
    }

    public void reloadConfig() {
        dureeMs = Math.max(1, plugin.getConfig().getLong("combat.duree-secondes", 15)) * 1000L;
    }

    /** Temps de combat restant (ms), 0 hors combat. Règle pure : {@link #reste(long, long, long)}. */
    public static long resteMs(UUID id) {
        Coup c = id == null ? null : derniers.get(id);
        return c == null ? 0 : reste(c.quand(), System.currentTimeMillis(), dureeMs);
    }

    public static boolean actif(UUID id) { return resteMs(id) > 0; }

    /** Règle pure : temps restant d'un combat dont le dernier coup date de {@code dernier}. */
    static long reste(long dernier, long maintenant, long duree) {
        return Math.max(0, dernier + duree - maintenant);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent ev) {
        if (!(ev.getEntity() instanceof Player victime)) return;
        Player auteur = auteur(ev.getDamager());
        if (auteur == null || auteur.equals(victime)) return;
        noter(auteur.getUniqueId(), victime.getUniqueId(), System.currentTimeMillis());
    }

    static void noter(UUID auteur, UUID victime, long maintenant) {
        derniers.put(victime, new Coup(maintenant, auteur));
        derniers.put(auteur, new Coup(maintenant, victime));
    }

    /** Un joueur s'en va : son combat en cours, qui l'attendra à son retour, ou null. Les combats finis sont oubliés ici. */
    static Coup depart(UUID id, long maintenant, long duree) {
        derniers.values().removeIf(c -> reste(c.quand(), maintenant, duree) <= 0);
        return derniers.get(id);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent ev) {
        Player p = ev.getPlayer();
        long now = System.currentTimeMillis();
        Coup c = depart(p.getUniqueId(), now, dureeMs);
        if (c == null) return;
        Player ap = Bukkit.getPlayer(c.adversaire());
        String contre = ap != null ? ap.getName() : c.adversaire().toString();
        Journal.entree(Categorie.COMBAT, "DECO_EN_COMBAT").acteur(p).lieu(p.getLocation())
                .detail("déconnecté " + ((now - c.quand()) / 1000) + " s après le dernier coup · contre " + contre)
                .cible(c.adversaire()).ecrire();
        if (plugin.staffPanel() != null) plugin.staffPanel().onDecoEnCombat(p, contre, p.getLocation());
    }

    private static Player auteur(Entity d) {
        if (d instanceof Player p) return p;
        if (d instanceof Projectile pr && pr.getShooter() instanceof Player p) return p;
        return null;
    }
}

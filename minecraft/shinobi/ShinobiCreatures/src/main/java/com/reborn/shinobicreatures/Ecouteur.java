package com.reborn.shinobicreatures;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import com.destroystokyo.paper.event.entity.EntityZapEvent;
import com.reborn.shinobicreatures.ia.Cibles;
import com.reborn.shinobicreatures.ia.Coups;
import com.reborn.shinobicreatures.monde.Creature;
import com.reborn.shinobicreatures.monde.Marque;
import com.reborn.shinobicreatures.monde.Registre;
import com.reborn.shinobicreatures.monde.Troupe;
import com.reborn.shinobicreatures.reseau.Diffusion;
import com.reborn.shinobicreatures.reseau.MessageCreature;
import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityEnterLoveModeEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.EntityTameEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.plugin.Plugin;

import java.util.function.IntSupplier;

/** Ce qui arrive aux créatures. Chaque écouteur commence par la même question : est-elle à nous ? Sinon, il ne fait rien. */
final class Ecouteur implements Listener {

    private final Plugin plugin;
    private final Registre registre;
    private final Troupe troupe;
    private final Diffusion diffusion;
    private final Cibles cibles;
    private final Coups coups;
    private final IntSupplier horloge;

    Ecouteur(Plugin plugin, Registre registre, Troupe troupe, Diffusion diffusion, Cibles cibles, Coups coups,
             IntSupplier horloge) {
        this.plugin = plugin;
        this.registre = registre;
        this.troupe = troupe;
        this.diffusion = diffusion;
        this.cibles = cibles;
        this.coups = coups;
        this.horloge = horloge;
    }

    private Creature aNous(Entity e) { return registre.trouver(e.getUniqueId()); }

    /* ================================================================ affichage */

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void voit(PlayerTrackEntityEvent e) {
        Creature c = aNous(e.getEntity());
        if (c != null) diffusion.envoyer(e.getPlayer(), c, horloge.getAsInt());
    }

    @EventHandler
    public void declareLeCanal(PlayerRegisterChannelEvent e) {
        if (e.getChannel().equals(MessageCreature.CANAL)) diffusion.toutRedire(e.getPlayer(), horloge.getAsInt());
    }

    /* ================================================================ coups */

    /**
     * Tout premier : remet le montant écrit dans le fichier de l'espèce, que la difficulté du serveur a changé. La garde,
     * la parade et le KO passent ensuite, sur le bon montant.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void frappe(EntityDamageByEntityEvent e) {
        double montant = coups.montant(e.getDamager());
        if (montant >= 0) e.setDamage(montant);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void estBlessee(EntityDamageEvent e) {
        Creature c = aNous(e.getEntity());
        if (c == null || c.morte() || c.enPanne() || e.getFinalDamage() >= c.corps().getHealth()) return;
        c.crier(c.espece().sons().blessure());
        if (e.getDamageSource().getCausingEntity() instanceof Player p) c.cerveau().blessee(p, horloge.getAsInt());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void meurt(EntityDeathEvent e) {
        Creature c = aNous(e.getEntity());
        if (c == null) return;
        e.setDroppedExp(0);
        e.getDrops().clear();
        e.getDrops().addAll(Objets.tirer(c.espece(), plugin.getLogger()::warning));
        c.crier(c.espece().sons().mort());
        troupe.morte(c);
    }

    /* ================================================================ ce qui est interdit sur nos créatures */

    /** Ni selle, ni nourriture, ni œuf, ni seau, ni os. Une étiquette et une laisse marchent, comme sur tout animal. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void touche(PlayerInteractEntityEvent e) {
        Creature c = aNous(e.getRightClicked());
        if (c == null) return;
        Material tenu = e.getPlayer().getInventory().getItem(e.getHand()).getType();
        boolean permis = tenu == Material.NAME_TAG || tenu == Material.LEAD
                || tenu == Material.AIR && c.corps().isLeashed();
        if (!permis) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void reproduction(EntityBreedEvent e) {
        if (aNous(e.getMother()) != null || aNous(e.getFather()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void humeur(EntityEnterLoveModeEvent e) { refuser(e.getEntity(), e); }

    @EventHandler(ignoreCancelled = true)
    public void apprivoisement(EntityTameEvent e) { refuser(e.getEntity(), e); }

    @EventHandler(ignoreCancelled = true)
    public void transformation(EntityTransformEvent e) { refuser(e.getEntity(), e); }

    /** La foudre sur un cochon a son propre événement, qui ne passe pas par le précédent. */
    @EventHandler(ignoreCancelled = true)
    public void foudre(EntityZapEvent e) { refuser(e.getEntity(), e); }

    @EventHandler(ignoreCancelled = true)
    public void monture(EntityMountEvent e) { refuser(e.getMount(), e); }

    @EventHandler(ignoreCancelled = true)
    public void portail(EntityPortalEvent e) { refuser(e.getEntity(), e); }

    private void refuser(Entity e, Cancellable evenement) {
        if (aNous(e) != null) evenement.setCancelled(true);
    }

    /* ================================================================ arrivées et départs */

    @EventHandler
    public void quitteLeMonde(EntityRemoveFromWorldEvent e) {
        troupe.partie(e.getEntity().getUniqueId());
    }

    /** Une copie (Axiom, WorldEdit) porte notre marque sans avoir de cerveau : elle s'en va. */
    @EventHandler
    public void arrive(EntityAddToWorldEvent e) {
        Entity x = e.getEntity();
        if (!(x instanceof Mob) || !Marque.porte(x) || aNous(x) != null) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> { if (aNous(x) == null) x.remove(); });
    }

    @EventHandler
    public void deconnexion(PlayerQuitEvent e) {
        cibles.oublier(e.getPlayer().getUniqueId());
    }
}

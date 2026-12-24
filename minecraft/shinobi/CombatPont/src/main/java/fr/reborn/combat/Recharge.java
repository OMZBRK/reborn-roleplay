package fr.reborn.combat;

import com.reborn.shinobicore.api.CombatService;
import com.reborn.shinobicore.api.CombatService.Action;
import fr.reborn.combat.pont.Regles;
import fr.reborn.combat.pont.Suivi;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.Objects;
import java.util.UUID;

/**
 * Recharge du chakra, touche maintenue : celle du moteur de combat (immobile, pose, aura, sons, éclat à la réserve pleine,
 * pause sur coup reçu), remplie par {@link CombatService#regenerer} dans la réserve du personnage.
 *
 * <p><b>Avec ou sans style.</b> Le moteur ne fait vivre que ceux qui ont un style en main : le pont conduit donc la recharge
 * lui-même, pour tous, en tête de tick ({@link #tick}).
 *
 * <p><b>L'immobilité ne reste jamais.</b> Elle se retire à un seul endroit, le {@code stopCharge} du moteur, que ses propres
 * sorties appellent aussi : coup, changement de style, déconnexion, arrêt du plugin. Tout le reste (KO, étourdi, mur, eau,
 * monture, autre personnage, autre monde…) est revu ici à chaque tick. Un client modifié peut l'ignorer : le serveur
 * vérifie aussi que le joueur reste à sa place ({@link fr.reborn.combat.pont.Place}).
 */
final class Recharge implements Listener {

    private static final double SECONDES = 1 / 20.0;
    /** En ticks : pause après un coup reçu, son du souffle, aura renouvelée avant d'expirer (qui arrive la voit aussi). */
    private static final int PAUSE = 12, SOUFFLE = 11, AURA = 60, AURA_RELANCE = 40;
    /** Le niveau d'aura que le mod dessine comme une recharge. */
    private static final int NIVEAU = 4;

    private final Combat c;
    private final CombatService service;

    Recharge(Combat c, CombatService service) {
        this.c = c;
        this.service = service;
    }

    void tick(Player p, PState s, Suivi v) {
        boolean avant = s.charging;
        if (!avant && !v.recharge.active()) return;
        UUID perso = service.personnage(p), monde = p.getWorld().getUID();
        if (avant && !(Objects.equals(perso, v.rechargePerso) && monde.equals(v.rechargeMonde))) v.recharge.finir();
        boolean peut = v.recharge.active() && c.now() >= s.chargePause && libre(p, s) && pose(p);
        if (peut && (avant ? continuer(p, v) : v.place.prete(c.now()) && utile(p))) {
            if (!avant) {
                v.rechargePerso = perso;
                v.rechargeMonde = monde;
                Location l = p.getLocation();
                v.place.partir(c.now(), l.getX(), l.getZ());
                partir(p, s);
            }
            durer(p, s, v);
        } else if (avant) {
            c.stopCharge(p, s, libre(p, s));
        }
        // Le moteur n'envoie l'état qu'à ceux qui ont un style : sans lui, la jauge du mod resterait figée.
        if (Weapon.style(p) == 0 && (avant || s.charging)) {
            MoteurReborn.energie(p, s);
            c.sendState(p, s, false);
        }
    }

    /** Un tick de recharge de plus ; le chakra ne remonte qu'une fois le joueur posé. Faux : elle s'arrête. */
    private boolean continuer(Player p, Suivi v) {
        Location l = p.getLocation();
        if (!v.place.tenir(c.now(), l.getX(), l.getZ())) return false;
        return v.place.posee() ? service.regenerer(p, SECONDES) > 0 : utile(p);
    }

    /** Recharger est permis, et la réserve n'est pas pleine. */
    private boolean utile(Player p) {
        return service.refus(p, Action.RECHARGE) == null && service.chakra(p) < service.chakraMax(p);
    }

    /** Aucun geste du moteur en cours : ni coup, ni garde, ni esquive, ni étourdi. */
    private boolean libre(Player p, PState s) {
        return !s.busy() && !s.guarding && !s.blade && !c.stunned(p) && c.now() >= s.dodgeUntil;
    }

    /** Debout sur le sol. Le mur, la course de chakra et le KO sont refusés par le service. */
    private static boolean pose(Player p) {
        return p.isOnGround() && !p.isInWater() && !p.isInLava() && !p.isInsideVehicle() && !p.isSleeping()
                && !p.hasMetadata(MoteurReborn.SAUT_CHARGE);
    }

    private void partir(Player p, PState s) {
        s.charging = true;
        s.chargeTicks = 0;
        s.move = null;
        Combat.addMod(p, Attribute.MOVEMENT_SPEED, c.kChargeSpeed, -1.0);
        Combat.addMod(p, Attribute.JUMP_STRENGTH, c.kChargeJump, -1.0);
        c.anim(p, "poing/chakra_charge", 1f, 99f, 0f, false);
        aura(p);
        son(p, "efn:circulate_qi", 1f, 0.8f);
        son(p, "efn:magic1", 0.6f, 0.6f);
    }

    private void durer(Player p, PState s, Suivi v) {
        double chakra = service.chakra(p), max = service.chakraMax(p);
        s.chargeTicks++;
        if (s.chargeTicks % SOUFFLE == 0) son(p, "efn:circulate_qi", 0.6f, 0.8f + 0.7f * Regles.pourcent(chakra, max) / 100f);
        if (s.chargeTicks % AURA_RELANCE == 0) aura(p);
        if (chakra < max) return;
        v.recharge.finir();
        c.stopCharge(p, s, false);
        c.anim(p, "poing/chakra_plein", 1f, 0.3f, 0f, false);
        Combat.vfxEnergie("pix_plein", p.getLocation(), p.getLocation().getYaw(), 0f, 0f, 1f, p);
        son(p, "efn:magic1", 1f, 0.9f);
        son(p, "epicfight:entity.hit.blunt_hard", 0.7f, 0.6f);
    }

    /** Un coup reçu coupe la recharge ; elle reprend après la pause si la touche est encore tenue. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCoup(EntityDamageByEntityEvent ev) {
        if (!(ev.getEntity() instanceof Player p)) return;
        PState s = c.peek(p);
        if (s != null && s.charging) s.chargePause = c.now() + PAUSE;
    }

    private static void aura(Player p) {
        Proto.broadcast(p.getLocation(), Proto.aura(p.getEntityId(), AURA, NIVEAU, Couleur.de(p)));
    }

    /** Par le tri des sons : le mod livré n'a pas ceux d'origine. */
    private static void son(Player p, String son, float volume, float hauteur) {
        Location l = p.getLocation();
        ContenuTiers.son(p.getWorld(), l, son, SoundCategory.PLAYERS, volume, hauteur);
    }
}

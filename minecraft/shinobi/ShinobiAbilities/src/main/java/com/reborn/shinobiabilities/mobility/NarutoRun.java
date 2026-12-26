package com.reborn.shinobiabilities.mobility;

import com.reborn.shinobiabilities.util.Keys;
import com.reborn.shinobiabilities.CoreServices;
import com.reborn.shinobicore.api.CombatService;
import com.reborn.shinobicore.character.ShinobiCharacter;
import com.reborn.shinobicore.util.Players;
import com.reborn.shinobicore.util.Tps;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Naruto Run — sneak-TAP toggle. While active: movement-speed attribute
 * multiplier, periodic chakra drain, wind SFX loop, subtle trail, and a
 * boost multiplier applied to DJ/WJ velocities.
 *
 * <h2>Attribute hygiene (the fix-#5 lesson)</h2>
 * The modifier is keyed by a stable {@link org.bukkit.NamespacedKey} —
 * removal matches by key, never by display name. Cleanup runs on
 * toggle-off, character switch, KO, quit, join (stale-state sweep) and
 * plugin disable.
 */
public final class NarutoRun {

    private static final String KEY_NAME = "naruto_run_speed";
    /** Modificateur d'auto-step (monter une marche sans sauter) pendant la course. */
    private static final String KEY_STEP = "naruto_run_step";

    /** Métadonnée posée pendant la course : pas de recharge du chakra en courant (lue par ShinobiCore). */
    public static final String META_COURSE = "reborn_course";

    private final JavaPlugin plugin;
    private final CoreServices core;
    private final ToggleStore toggles;
    private final Set<UUID> active = new HashSet<>();
    /** Dernière interruption (dégâts) par joueur — base du verrou de relance. */
    private final Map<UUID, Long> lastInterruptMs = new HashMap<>();
    /** Live speed multiplier per running player (base → max while moving). */
    private final Map<UUID, Double> currentMult = new HashMap<>();
    /** Accumulated MOVING time (ms) — the ramp only advances while moving. */
    private final Map<UUID, Long> rampAccumMs = new HashMap<>();
    /** Consecutive not-moving time (ms); the ramp resets after the grace. */
    private final Map<UUID, Long> stoppedMs = new HashMap<>();
    private BukkitTask ticker;
    private int tickCounter;
    /** Path registry (injected after construction). Voie du Flux (Path Two)
     *  owns its own movement speed, so for a Path-Two runner we skip BOTH the
     *  per-slot unlock gate and our own speed attribute — here Naruto Run is
     *  just the run-state (chakra drain, SFX, particles) for the Flux module. */
    private MobilityPaths paths;

    public NarutoRun(JavaPlugin plugin, CoreServices core, ToggleStore toggles) {
        this.plugin = plugin;
        this.core = core;
        this.toggles = toggles;
    }

    /** Wire the path registry once it exists (built after MobilityModule). */
    public void setPaths(MobilityPaths paths) { this.paths = paths; }

    /** True when this player's active character runs the Voie du Flux. */
    private boolean isFlux(Player p) {
        return paths != null && paths.pathOf(p) == MobilityPaths.Path.TWO;
    }

    /* ------------------------------------------------------------- config */

    private boolean enabled() {
        return plugin.getConfig().getBoolean("mobility.naruto-run.enabled", true);
    }

    private double speedMultiplier() {
        return plugin.getConfig().getDouble("mobility.naruto-run.speed-multiplier", 1.6);
    }

    /** Top speed multiplier reached at the end of the accel ramp ("speed 20"). */
    private double maxSpeedMultiplier() {
        return plugin.getConfig().getDouble("mobility.naruto-run.max-speed-multiplier", 10.0);
    }

    /** Live movement-speed multiplier (1.0 when not running) — other mobility
     *  abilities scale their velocity by this so they speed up with the run. */
    public double speedFactor(Player p) {
        return p == null ? 1.0 : currentMult.getOrDefault(p.getUniqueId(), 1.0);
    }

    /** Verrou de ré-activation après une interruption (coup reçu) — empêche de
     *  relancer la course instantanément. Bien plus court avec un style de combat
     *  pris : on se bat, on ne fuit pas. Config : {@code interrupt-lockout-ms} et
     *  {@code interrupt-lockout-style-ms}. */
    private long interruptLockoutMs(Player p) {
        return CombatService.styleDe(p)
                ? plugin.getConfig().getLong("mobility.naruto-run.interrupt-lockout-style-ms", 5_000L)
                : plugin.getConfig().getLong("mobility.naruto-run.interrupt-lockout-ms", 30_000L);
    }

    /** Bonus d'auto-step appliqué pendant la course : le shinobi gravit marches,
     *  slabs et blocs isolés sans sauter (STEP_HEIGHT vanilla = 0.6 → 0.6 + bonus).
     *  1.0 franchit un bloc plein. 0 = désactivé. */
    private double stepHeightBonus() {
        return plugin.getConfig().getDouble("mobility.naruto-run.step-height-bonus", 1.0);
    }

    private double costPerSecond() {
        return plugin.getConfig().getDouble("mobility.naruto-run.chakra-cost-per-second", 3.0);
    }

    private double minChakraToStart() {
        return plugin.getConfig().getDouble("mobility.naruto-run.min-chakra-to-start", 5.0);
    }

    public long tapMaxMs() {
        return plugin.getConfig().getLong("mobility.naruto-run.toggle-tap-max-ms", 300L);
    }

    /** Horizontal boost for other mobility abilities — scales with the live
     *  run-speed ramp, so dashes/leaps get faster as the run accelerates. */
    public double hBoost(Player p) {
        if (!isActive(p)) return 1.0;
        double max = plugin.getConfig().getDouble("mobility.naruto-run.boost.max-horizontal", 2.5);
        return 1.0 + (max - 1.0) * boostFrac(p.getUniqueId());
    }

    /** Vertical boost for other mobility abilities — ramps with moving time. */
    public double vBoost(Player p) {
        if (!isActive(p)) return 1.0;
        double max = plugin.getConfig().getDouble("mobility.naruto-run.boost.max-vertical", 2.5);
        return 1.0 + (max - 1.0) * boostFrac(p.getUniqueId());
    }

    /** Ability-boost ramp 0..1 — reaches full over {@code boost.ramp-ms} of
     *  moving time (2 min by default), separate from the speed ramp. */
    private double boostFrac(UUID id) {
        long rampMs = Math.max(1L,
                plugin.getConfig().getLong("mobility.naruto-run.boost.ramp-ms", 120000L));
        return Math.min(1.0, rampAccumMs.getOrDefault(id, 0L) / (double) rampMs);
    }

    /* -------------------------------------------------------------- state */

    public boolean isActive(Player p) {
        return p != null && active.contains(p.getUniqueId());
    }

    /** Demande explicite du client : « démarre la course ». No-op si déjà active. */
    public boolean requestStart(Player p) {
        if (isActive(p)) { syncToClient(p, true); return false; }
        return toggle(p);
    }

    /** Demande explicite du client : « arrête la course ». No-op si déjà à l'arrêt. */
    public boolean requestStop(Player p) {
        if (!isActive(p)) { syncToClient(p, false); return false; }
        stop(p, true);
        return true;
    }

    /** Sneak-tap entry point. Returns true when the toggle flipped. */
    public boolean toggle(Player p) {
        if (isActive(p)) { stop(p, true); return true; }
        if (!enabled()) { syncToClient(p, false); return false; }

        // Verrou post-interruption : après un coup reçu, la course est bloquée
        // un moment pour éviter une relance instantanée.
        long lockout = interruptLockoutMs(p);
        long sinceInterrupt = System.currentTimeMillis()
                - lastInterruptMs.getOrDefault(p.getUniqueId(), 0L);
        if (sinceInterrupt < lockout) {
            long left = (lockout - sinceInterrupt + 999L) / 1000L;
            p.sendActionBar(Component.text(
                    "Trop tôt pour repartir — reprends ton souffle (" + left + " s).",
                    NamedTextColor.RED));
            syncToClient(p, false);
            return false;
        }

        ShinobiCharacter c = Players.active(core.characters(), p);
        if (c == null) { syncToClient(p, false); return false; }
        if (core.ko() != null && (core.ko().isKo(p.getUniqueId()) || core.ko().isImpaired(p.getUniqueId()))) {
            p.sendActionBar(Component.text("Trop blessé pour courir.", NamedTextColor.RED));
            syncToClient(p, false);
            return false;
        }
        String refus = core.ko() != null ? core.ko().mobilityDenial(p.getUniqueId()) : null;   // étourdi, garde, gel…
        if (refus != null) {
            p.sendActionBar(Component.text(refus, NamedTextColor.RED));
            syncToClient(p, false);
            return false;
        }
        // Faim, Fatigue (nourriture, 14/10) : pas de course ninja.
        String refusModif = com.reborn.shinobicore.api.ModificateurService.refusDe(p, "COURSE_NINJA");
        if (refusModif != null) {
            p.sendActionBar(Component.text(refusModif + " : pas de course ninja.", NamedTextColor.RED));
            syncToClient(p, false);
            return false;
        }
        // Sacoche trop lourde (palier « Surchargé ») : pas de course de chakra.
        if (core.surcharge(p)) {
            syncToClient(p, false);
            return false;
        }
        // Path Two: the run IS the path — no separate per-slot unlock needed.
        if (!isFlux(p) && !toggles.isEnabled(c.id(), MobilityActionSlot.NARUTO_RUN)) {
            p.sendActionBar(Component.text("Course Shinobi non débloquée.", NamedTextColor.GRAY));
            syncToClient(p, false);
            return false;
        }
        if (c.chakra().current() < minChakraToStart()) {
            p.sendActionBar(Component.text("Chakra insuffisant pour courir.",
                    NamedTextColor.AQUA));
            syncToClient(p, false);
            return false;
        }

        UUID id = p.getUniqueId();
        active.add(id);
        p.setMetadata(META_COURSE, new FixedMetadataValue(plugin, true));
        double base = speedMultiplier();
        currentMult.put(id, base);
        rampAccumMs.put(id, 0L);
        stoppedMs.put(id, 0L);
        applyModifierAt(p, base);             // start at base run speed; ramp advances only while moving
        ensureTicker();
        // Small launch kick when starting from a near-standstill so the run
        // "kicks" in instead of easing from a dead stop.
        double launch = plugin.getConfig().getDouble("mobility.naruto-run.launch-impulse", 0.25);
        if (launch > 0 && p.getVelocity().clone().setY(0).lengthSquared() < 0.02) {
            MobilityMath.applyImpulse(p, MobilityMath.intentDir(p, 0.85), launch, 0.0,
                    0.6, 1.0, MobilityMath.VMode.ADD);
        }
        applyStepHeight(p);                   // auto-step : plus besoin de sauter les marches
        p.playSound(p.getLocation(), Sound.ENTITY_BREEZE_IDLE_AIR, 0.6f, 1.4f);
        p.sendActionBar(Component.text("Course Shinobi activée", NamedTextColor.GREEN));
        syncToClient(p, true);
        return true;
    }

    /** Stop the run and remove the modifier. Always safe to call. */
    public void stop(Player p, boolean feedback) {
        if (p == null) return;
        UUID id = p.getUniqueId();
        boolean was = active.remove(id);
        if (was) p.removeMetadata(META_COURSE, plugin);
        currentMult.remove(id);
        rampAccumMs.remove(id);
        stoppedMs.remove(id);
        removeModifier(p);
        removeStepHeight(p);
        if (was) syncToClient(p, false);      // le client sort du mode (anims + mouvement)
        if (was && feedback && p.isOnline()) {
            p.sendActionBar(Component.text("Course Shinobi désactivée", NamedTextColor.GRAY));
            p.playSound(p.getLocation(), Sound.ENTITY_BREEZE_LAND, 0.5f, 1.0f);
        }
    }

    /**
     * Interruption par un coup reçu : stoppe la course (avec feedback) et arme le
     * verrou de relance ({@link #interruptLockoutMs}). Le
     * {@link #stop} qui suit pousse l'état au client, donc le mod sort du mode
     * course tout seul — c'est ce qui rend « le retrait du mode à chaque coup »
     * visible côté joueur et pas seulement côté serveur.
     */
    public void interrupt(Player p) {
        if (p == null) return;
        lastInterruptMs.put(p.getUniqueId(), System.currentTimeMillis());
        stop(p, true);
    }

    public void stopAll() {
        for (UUID id : active.toArray(new UUID[0])) {
            Player p = plugin.getServer().getPlayer(id);
            if (p != null) stop(p, false);
            else active.remove(id);
        }
        if (ticker != null) { ticker.cancel(); ticker = null; }
    }

    /* ----------------------------------------------------------- attribute */

    /** Apply the speed modifier for the current ramp multiplier (≤1.0 = none).
     *  Removes by key first — fix #5. */
    private void applyModifierAt(Player p, double mult) {
        AttributeInstance inst = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (inst == null) return;
        // Voie du Flux owns movement speed via its own (momentum-scaled) modifier;
        // applying ours on top would double the speed. Stay state-only here.
        double scalar = isFlux(p) ? 0.0 : Math.max(0.0, mult - 1.0);
        if (scalar > 0.0 && MobilityPathTwoModule.deja(inst, Keys.key(KEY_NAME), scalar,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1)) return;
        removeModifier(p); // never stack
        if (scalar <= 0.0) return;
        inst.addTransientModifier(new AttributeModifier(
                Keys.key(KEY_NAME), scalar,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                EquipmentSlotGroup.ANY));
    }

    /** Ease the run speed up to the target over {@code accel-ramp-ms}; driven
     *  from {@code MobilityListener.onMove} so acceleration is smooth (§4.2). */
    /** Deprecated: the ramp is now driven by the movement-gated ticker (so it
     *  pauses when the player stops and resets after a grace period). Kept as a
     *  no-op so the move listener still compiles. */
    public void rampTick(Player p) {
        // intentionally empty — see ensureTicker()
    }

    /** Ramp progress 0..1 (1 = at full speed) for feedback scaling. */
    private double rampFrac(UUID id) {
        double base = speedMultiplier();
        double span = Math.max(0.001, maxSpeedMultiplier() - base);
        return Math.min(1.0, (currentMult.getOrDefault(id, base) - base) / span);
    }

    /** Remove by KEY — name-based removal silently fails on Paper 1.21. */
    public void removeModifier(Player p) {
        AttributeInstance inst = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (inst == null) return;
        var key = Keys.key(KEY_NAME);
        for (AttributeModifier m : inst.getModifiers().toArray(new AttributeModifier[0])) {
            if (key.equals(m.getKey())) inst.removeModifier(m);
        }
    }

    /* ------------------------------------------------------------ auto-step */

    /** Auto-step : le coureur gravit marches / slabs / blocs isolés sans sauter.
     *  ADD_NUMBER sur STEP_HEIGHT (0.6 vanilla + bonus). Même hygiène que la
     *  vitesse : on retire d'abord par clé pour ne jamais empiler. */
    private void applyStepHeight(Player p) {
        AttributeInstance inst = p.getAttribute(Attribute.STEP_HEIGHT);
        if (inst == null) return;
        removeStepHeight(p);
        // Voie du Flux pose déjà son propre step-height (step-height-bonus du
        // module Path Two) — empiler les deux doublerait la marche franchissable.
        if (isFlux(p)) return;
        double bonus = stepHeightBonus();
        if (bonus <= 0.0) return;
        inst.addTransientModifier(new AttributeModifier(
                Keys.key(KEY_STEP), bonus,
                AttributeModifier.Operation.ADD_NUMBER,
                EquipmentSlotGroup.ANY));
    }

    /** Retire l'auto-step par clé. Toujours sûr à appeler (stop / quit / KO / join). */
    public void removeStepHeight(Player p) {
        AttributeInstance inst = p.getAttribute(Attribute.STEP_HEIGHT);
        if (inst == null) return;
        var key = Keys.key(KEY_STEP);
        for (AttributeModifier m : inst.getModifiers().toArray(new AttributeModifier[0])) {
            if (key.equals(m.getKey())) inst.removeModifier(m);
        }
    }

    /* ---------------------------------------------------------- sync client */

    /**
     * Pousse l'état <b>autoritaire</b> au mod client (canal {@code reborn:run},
     * 1 octet). Sans ça le mod restait bloqué en mode course quand le serveur la
     * coupait (coup reçu, chakra épuisé, KO) ou la refusait : le joueur gardait
     * l'animation et le mouvement libre sans le moindre bonus.
     *
     * <p>Silencieux si le joueur n'écoute pas le canal (client vanilla / mod
     * absent) — {@code sendPluginMessage} lèverait sinon sur un canal non
     * enregistré côté plugin, d'où le garde + le catch.
     */
    private void syncToClient(Player p, boolean state) {
        if (p == null || !p.isOnline()) return;
        try {
            p.sendPluginMessage(plugin, RunChannelListener.CHANNEL, new byte[]{ (byte) (state ? 1 : 0) });
        } catch (RuntimeException ignored) {
            // canal non enregistré (plugin en cours de désactivation) → rien à faire.
        }
    }

    /* -------------------------------------------------------------- ticker */

    private void ensureTicker() {
        if (ticker != null) return;
        ticker = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (active.isEmpty()) { ticker.cancel(); ticker = null; return; }
            if (Tps.shouldDefer()) return;
            tickCounter++;
            // Souffle : nouvelles clés (15/10). Les anciennes wind-* (élytre relancée chaque seconde, jugée pénible)
            // restent dans les config.yml déjà déployés mais ne sont plus lues.
            long windLoop = Math.max(10L, plugin.getConfig()
                    .getLong("mobility.naruto-run.souffle-periode-ticks", 40L));
            boolean playWind = (tickCounter * 10L) % windLoop < 10L;

            for (UUID id : active.toArray(new UUID[0])) {
                Player p = plugin.getServer().getPlayer(id);
                if (p == null || !p.isOnline()) { active.remove(id); continue; }
                ShinobiCharacter c = Players.active(core.characters(), p);
                if (c == null) { stop(p, false); continue; }
                if (core.ko() != null && core.ko().isImpaired(p.getUniqueId())) { stop(p, true); continue; }
                if (core.ko() != null && core.ko().mobilityDenial(p.getUniqueId()) != null) { stop(p, true); continue; }
                if (core.surcharge(p)) { stop(p, true); continue; }
                if (com.reborn.shinobicore.api.ModificateurService.refusDe(p, "COURSE_NINJA") != null) { stop(p, true); continue; }

                // Drain : task runs every 10 ticks = half the per-second cost. Au mur (MarcheMur), la course reste
                // active comme état mais son débit est suspendu : un seul coût, celui du mur. Jamais débité jusqu'à 0 :
                // KoManager met KO toute réserve vide, à court de chakra la course doit seulement s'arrêter.
                double drain = MurTest.auMur(p) ? 0.0 : costPerSecond() / 2.0;
                if (drain > 0
                        && (!MurRegles.peutDebiter(c.chakra().current(), drain) || !c.chakra().consume(drain))) {
                    stop(p, true);
                    continue;
                }

                // Movement-gated ramp: advance only while moving; pause when
                // stopped; reset to base after the stop grace (default 5 s).
                long rampMs = Math.max(1L, plugin.getConfig()
                        .getLong("mobility.naruto-run.accel-ramp-ms", 600000L));
                long grace = Math.max(0L, plugin.getConfig()
                        .getLong("mobility.naruto-run.stop-reset-ms", 5000L));
                double base = speedMultiplier();
                // Vitesse FIXE dès l'activation (« speed 3 » = base 1.6 = +60 %, cf.
                // config speed-multiplier) — plus de montée en régime lente ni de
                // plafond scalé au niveau : la course donne la même vitesse forte
                // pour tous, tout de suite. (Ajuster via mobility.naruto-run.speed-multiplier.)
                double target = base;
                boolean moving = p.getVelocity().clone().setY(0).lengthSquared() > 0.0025;
                if (moving) {
                    stoppedMs.put(id, 0L);
                    long accum = Math.min(rampMs, rampAccumMs.getOrDefault(id, 0L) + 500L);
                    rampAccumMs.put(id, accum);
                    double mult = base + (target - base) * (accum / (double) rampMs);
                    currentMult.put(id, mult);
                    applyModifierAt(p, mult);
                } else {
                    long stopped = stoppedMs.getOrDefault(id, 0L) + 500L;
                    stoppedMs.put(id, stopped);
                    if (stopped >= grace) {            // standing too long -> reset to base
                        rampAccumMs.put(id, 0L);
                        currentMult.put(id, base);
                        applyModifierAt(p, base);
                    }
                    // else: pause — keep the current multiplier
                }

                if (playWind && p.getVelocity().clone().setY(0).lengthSquared() > 0.01) {
                    try {
                        Sound s = Sound.valueOf(plugin.getConfig()
                                .getString("mobility.naruto-run.souffle-son", "ENTITY_BREEZE_IDLE_AIR"));
                        float ton = (float) plugin.getConfig().getDouble("mobility.naruto-run.souffle-ton", 1.0)
                                + (float) (Math.random() * 0.2 - 0.1);   // varie un peu : pas la même boucle
                        p.playSound(p.getLocation(), s,
                                (float) plugin.getConfig().getDouble("mobility.naruto-run.souffle-volume", 0.2), ton);
                    } catch (IllegalArgumentException ignore) { }
                }
                if (plugin.getConfig().getBoolean("mobility.naruto-run.particles", true)
                        && p.getVelocity().lengthSquared() > 0.01) {
                    int pc = 2 + (int) Math.round(4 * rampFrac(id));   // denser with speed
                    p.getWorld().spawnParticle(Particle.CLOUD,
                            p.getLocation().add(0, 0.15, 0), pc, 0.08, 0.02, 0.08, 0.005);
                }
            }
        }, 10L, 10L);
    }
}

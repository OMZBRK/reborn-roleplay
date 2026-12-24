package fr.reborn.hud.combat;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * État client du combat taïjutsu, alimenté par le canal {@code reborn:combat}.
 * Lu par {@link CombatHud}. Purement visuel ; le serveur reste autoritaire.
 */
public final class CombatState {

    public static final CombatState INSTANCE = new CombatState();

    public static final long DMG_LIFE_MS = 1100L;
    public static final long COMBO_HOLD_MS = 2500L;
    public static final long COMBO_FADE_MS = 500L;
    /** Le réticule de combat reste visible ce délai après la dernière activité. */
    public static final long COMBAT_MODE_MS = 5000L;

    /** Nombre de dégâts flottant au-dessus d'une entité (avec dispersion). */
    public static final class DamageIndicator {
        public final int entityId;
        public final float amount;
        public final long spawnMs;
        public final float dx;   // dispersion horizontale (px écran)
        public final float dy;   // dispersion verticale de départ (px écran)
        DamageIndicator(int entityId, float amount, long spawnMs, float dx, float dy) {
            this.entityId = entityId; this.amount = amount; this.spawnMs = spawnMs;
            this.dx = dx; this.dy = dy;
        }
    }

    private final List<DamageIndicator> indicators = new ArrayList<>();

    private float staminaCurrent = 100f;
    private float staminaMax = 100f;
    private long lastStaminaMs = 0L;
    /** La dernière dépense d'endurance venait du sprint (pas du combat). */
    private boolean depenseSprint = false;
    /** Dernière dépense d'endurance hors sprint (coup, technique d'endurance) ; 0 = aucune. */
    private long lastDepenseMs = 0L;
    /** Endurance juste dépensée : reste affichée en laque puis rejoint la jauge. */
    private float trail = 1f;
    private long trailHoldUntil = 0L;
    private long trailUpdatedMs = 0L;

    private double comboTotal = 0.0;
    private long lastHitMs = 0L;
    private long attaqueMs = 0L;

    /** Durée du flash de parade à l'écran (ms). */
    public static final long PARRY_FLASH_MS = 420L;
    private long lastParryMs = 0L;
    private int parryRole = 0;   // 0 = a paré / 1 = s'est fait parer

    private CombatState() {}

    // ── mutations (thread client) ──
    public void onHit(int entityId, float amount, long now) {
        // coups rapprochés sur la même cible : les chiffres s'empilent en quinconce au lieu de se chevaucher
        int stacked = 0;
        for (DamageIndicator d : indicators) if (d.entityId == entityId && now - d.spawnMs < 700L) stacked++;
        float side = stacked % 2 == 0 ? -1f : 1f;
        float dx = stacked == 0 ? (float) (Math.random() * 12.0 - 6.0) : side * (float) (8.0 + Math.random() * 6.0);
        float dy = (float) (Math.random() * 4.0 - 2.0) - stacked * 10f;
        indicators.add(new DamageIndicator(entityId, amount, now, dx, dy));
        if (now - lastHitMs > COMBO_HOLD_MS + COMBO_FADE_MS) comboTotal = 0.0;
        comboTotal += amount;
        lastHitMs = now;
    }

    public void onStamina(float current, float max, long now) {
        float before = staminaFraction();
        float after = Math.max(0f, Math.min(1f, current / (max <= 0 ? 100f : max)));
        if (after < before) {
            trail = Math.max(trailFraction(now), before);
            trailHoldUntil = now + 380L;
            trailUpdatedMs = now;
            // Le sprint (allures, 14/10) paie dans la même endurance : sa dépense et sa récupération ne doivent pas
            // allumer le HUD de combat (ensō, barre). Une dépense hors sprint (coup, technique) reste du combat.
            fr.reborn.hud.allure.Allure al = fr.reborn.hud.allure.Allure.INSTANCE;
            depenseSprint = al.sprinte() || now - al.dernierSprintMs() < 600L;
            if (!depenseSprint) lastDepenseMs = now;
        }
        this.staminaCurrent = current;
        this.staminaMax = max <= 0 ? 100f : max;
        if (!depenseSprint) this.lastStaminaMs = now;
    }

    /** Parade timée reçue du serveur ({@code role} : 0 = a paré / 1 = s'est fait parer). */
    public void onParry(int role, long now) {
        this.lastParryMs = now;
        this.parryRole = role;
        // Parade réussie (rôle 0) : coup de garde sur son propre avatar. Les autres le reçoivent par
        // TYPE_ANIM 7 (ShinobiCombat), que la réception ignore pour soi (anti-double).
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (role == 0 && mc.player != null) CombatAnimations.INSTANCE.play(mc.player, CombatAnimations.ANIM_PARRY);
    }

    /** Intensité du flash de parade [0..1] (0 = plus de flash). */
    public float parryFlashAlpha(long now) {
        if (lastParryMs == 0L) return 0f;
        long age = now - lastParryMs;
        if (age >= PARRY_FLASH_MS) return 0f;
        return 1f - age / (float) PARRY_FLASH_MS;
    }

    /** Rôle du dernier flash de parade (0 = a paré / 1 = s'est fait parer). */
    public int parryRole() { return parryRole; }

    public void clear() {
        indicators.clear();
        comboTotal = 0.0;
        lastHitMs = attaqueMs = 0L;
        staminaCurrent = staminaMax;
        lastStaminaMs = 0L;
        lastDepenseMs = 0L;
        lastParryMs = 0L;
    }

    // ── lecture (rendu) ──
    /** Haut de la part dépensée (laque) : figée un instant puis redescend vers l'endurance courante. */
    public float trailFraction(long now) {
        float cur = staminaFraction();
        if (trail <= cur) return cur;
        if (now <= trailHoldUntil) return trail;
        float t = trail - (now - Math.max(trailHoldUntil, trailUpdatedMs)) / 1000f * 0.9f;
        return Math.max(cur, t);
    }

    public float staminaFraction() {
        return Math.max(0f, Math.min(1f, staminaCurrent / staminaMax));
    }

    /** Combat « actif » = activité récente (coup porté ou stamina non pleine). */
    public boolean inCombat(long now) {
        long last = Math.max(lastHitMs, lastStaminaMs);
        return last != 0L && (now - last) < COMBAT_MODE_MS;
    }

    /** Un personnage ou une bête vient de me toucher (rappels de touches : « Prendre un style »). */
    public void onAttaque(long now) { attaqueMs = now; }
    public boolean attaque(long now) { return attaqueMs != 0L && now - attaqueMs < COMBAT_MODE_MS; }

    /** Alpha du réticule de combat (1 puis fondu sur les 800 dernières ms). */
    public float combatModeAlpha(long now) {
        long last = Math.max(lastHitMs, lastStaminaMs);
        if (last == 0L) return 0f;
        long age = now - last;
        if (age >= COMBAT_MODE_MS) return 0f;
        long fadeStart = COMBAT_MODE_MS - 800L;
        return age <= fadeStart ? 1f : 1f - (age - fadeStart) / 800f;
    }

    public float comboAlpha(long now) {
        if (comboTotal <= 0) return 0f;
        long age = now - lastHitMs;
        if (age <= COMBO_HOLD_MS) return 1f;
        if (age <= COMBO_HOLD_MS + COMBO_FADE_MS) {
            return 1f - (age - COMBO_HOLD_MS) / (float) COMBO_FADE_MS;
        }
        return 0f;
    }

    public double comboTotal() { return comboTotal; }

    /** Horodatage du dernier coup porté (0 = aucun) : lu par les vitals compacts (entrée en combat). */
    public long dernierCoupMs() { return lastHitMs; }

    /** Horodatage de la dernière parade, donnée ou subie (0 = aucune). */
    public long derniereParadeMs() { return lastParryMs; }

    /**
     * Horodatage de la dernière dépense d'endurance hors sprint (0 = aucune) : coup, technique payée en endurance
     * (taïjutsu). La remontée de l'endurance ne le bouge pas.
     */
    public long derniereDepenseMs() { return lastDepenseMs; }

    public List<DamageIndicator> liveIndicators(long now) {
        for (Iterator<DamageIndicator> it = indicators.iterator(); it.hasNext(); ) {
            if (now - it.next().spawnMs > DMG_LIFE_MS) it.remove();
        }
        return indicators;
    }
}

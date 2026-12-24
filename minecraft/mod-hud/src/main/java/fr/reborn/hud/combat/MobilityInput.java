package fr.reborn.hud.combat;

import fr.reborn.hud.camera.RebornCamera;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * <b>Double saut</b> : DOUBLE-TAP barre espace (le 1er saut décolle, le 2e en l'air
 * = double saut) — sans sneak (sneak+espace maintenus = saut de chakra). Visé à la
 * SOURIS/caméra. Désormais gouverné par un <b>cooldown de 10 s</b>
 * ({@link CooldownState.Ability#DOUBLE_JUMP}) au lieu d'une recharge au sol — pour
 * que le PvP ne repose pas que sur la mobilité. Pas de particules (retour user).
 *
 * <p>Le dash 8-dir, lui, est sur la touche G ({@link CombatInput#dash}).
 */
public final class MobilityInput {

    public static final MobilityInput INSTANCE = new MobilityInput();

    private static final long DTAP_MS = 300L;

    private boolean wasSpace = false;
    private long lastSpaceTap = 0L;
    /** Double saut fait depuis le dernier contact avec le sol, et fin de sa recharge. */
    private boolean fait;
    private long pretMs;

    private MobilityInput() {}

    /** Notre double saut a servi dans ce vol, ou recharge encore : celui du style attend aussi. */
    public boolean doubleSautPris() { return fait || System.currentTimeMillis() < pretMs; }

    /** Recharges remises à zéro par le staff. */
    public void oublier() { pretMs = 0L; }

    public void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || p.onGround()) fait = false;
        if (p == null || mc.level == null || mc.gui.screen() != null) { wasSpace = false; return; }
        // Style pris : Reborn Combat a son propre double saut, sur le même geste.
        if (!fr.reborn.hud.armes.ArmesRegles.mobiliteReborn()) { wasSpace = mc.options.keyJump.isDown(); lastSpaceTap = 0L; return; }
        // Pas de double saut sous garde/parade : le joueur est immobilisé.
        if (CombatInput.INSTANCE.isBlocking()) { wasSpace = mc.options.keyJump.isDown(); return; }
        // Saut chargé en vol : aucune poussée en l'air, sinon l'aperçu d'arrivée mentirait (lot 5).
        if (ChakraJump.INSTANCE.enVol() || ChakraJump.INSTANCE.pasRetombe()) { wasSpace = mc.options.keyJump.isDown(); return; }
        // Marche sur les murs (lot 5, essai C0) : au mur, Espace lâche la paroi, elle ne lance pas de double saut.
        if (fr.reborn.hud.mur.MurClient.corpsPris) { wasSpace = mc.options.keyJump.isDown(); return; }
        long now = System.currentTimeMillis();
        boolean sneaking = mc.options.keyShift.isDown();

        boolean sp = mc.options.keyJump.isDown();
        if (sp && !wasSpace) {   // front montant d'un appui espace
            if (!sneaking && now - lastSpaceTap <= DTAP_MS) {
                // 2e tap → double saut si en l'air ET cooldown prêt (10 s).
                if (!p.onGround()
                        && CooldownState.INSTANCE.fraction(CooldownState.Ability.DOUBLE_JUMP, now) <= 0f) {
                    doDoubleJump(p);
                    fait = true;
                    pretMs = now + CooldownState.DOUBLE_JUMP_CD_MS;
                    CooldownState.INSTANCE.trigger(
                        CooldownState.Ability.DOUBLE_JUMP, CooldownState.DOUBLE_JUMP_CD_MS);
                }
                lastSpaceTap = 0;
            } else {
                lastSpaceTap = now;
            }
        }
        wasSpace = sp;
    }

    /** Double saut visé à la souris/caméra (toujours un peu de lift). Sans particules. */
    private void doDoubleJump(LocalPlayer p) {
        Vec3 aim = aimDir(p);
        double h = 1.0;
        double vy = 0.7 + Math.max(0.0, aim.y) * 0.7;   // vise haut → plus de hauteur
        if (ClientPlayNetworking.canSend(CombatInputPayload.ID)) {
            ClientPlayNetworking.send(CombatInputPayload.kerioxDash(
                (float) (aim.x * h), (float) vy, (float) (aim.z * h)));
        }
    }

    /** Direction de visée = orbite caméra Reborn (souris) en vue épaule, sinon regard joueur. */
    static Vec3 aimDir(LocalPlayer p) {
        RebornCamera cam = RebornCamera.INSTANCE;
        float yaw, pitch;
        if (cam.isEnabled()) { yaw = (float) cam.camYaw(); pitch = (float) cam.camPitch(); }
        else { yaw = p.getYRot(); pitch = p.getXRot(); }
        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
        double x = -Math.sin(yr) * Math.cos(pr);
        double y = -Math.sin(pr);
        double z = Math.cos(yr) * Math.cos(pr);
        return new Vec3(x, y, z);
    }
}

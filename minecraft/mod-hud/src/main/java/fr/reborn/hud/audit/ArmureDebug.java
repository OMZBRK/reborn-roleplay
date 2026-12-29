package fr.reborn.hud.audit;

import com.mojang.blaze3d.platform.InputConstants;
import fr.reborn.hud.keybind.Entrees;
import fr.reborn.hud.menu.inventory.CosmeticSlot;
import fr.reborn.hud.menu.inventory.InventoryData;
import fr.reborn.hud.menu.inventory.InventoryScreen;
import fr.reborn.hud.menu.inventory.SlotItem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.world.InteractionHand;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Banc de l'emplacement Armure (29/12), <b>inactif en production</b> : {@code REBORN_ARMURE_DEBUG=1}, client de dev
 * connecté à un serveur local qui porte ShinobiCore et a mis dans la barre : 0 une armure, 1 une arme, 2 un masque, 3 une
 * autre armure. Joue les vrais gestes (clic droit en main, puis souris dans la sacoche), relit la sacoche renvoyée par le
 * serveur et enregistre {@code run/screenshots/armure_*.png}, puis ferme le jeu.
 */
public final class ArmureDebug {

    private static final int LIBRE = 6;
    private static final Deque<Object[]> PAS = new ArrayDeque<>();
    private static int attente = -1;
    private static String porteeAvant, reserve;

    private ArmureDebug() {}

    public static void init() {
        if (System.getenv("REBORN_ARMURE_DEBUG") != null) ClientTickEvents.END_CLIENT_TICK.register(ArmureDebug::tick);
    }

    private interface Geste { void faire(Minecraft mc); }

    private static void pas(int ticks, Geste g) { PAS.add(new Object[] {ticks, g}); }

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        if (attente < 0) {   // le serveur a envoyé la barre garnie : on commence
            if (!InventoryData.fromServer() || barre(0) == null || !barre(0).armure) return;
            fr.reborn.hud.runtime.RebornSession.debugForceRp = true;
            derouler();
            attente = 60;
        }
        if (attente-- > 0) return;
        Object[] p = PAS.poll();
        if (p == null) { mc.stop(); return; }
        attente = (int) p[0];
        ((Geste) p[1]).faire(mc);
    }

    private static void derouler() {
        pas(15, mc -> { porteeAvant = barre(0).name; reserve = barre(3).name; mc.player.getInventory().setSelectedSlot(0); });
        pas(15, mc -> mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND));
        pas(2, mc -> { dire("clic droit en main : enfilée", porteeAvant.equals(portee()) && barre(0) == null); mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); });
        pas(12, mc -> { });
        pas(4, mc -> photo(mc, "0_en_jeu"));
        pas(20, mc -> { mc.options.setCameraType(CameraType.FIRST_PERSON); InventoryScreen.debugOnglet(true); mc.setScreenAndShow(new InventoryScreen()); });
        pas(15, mc -> viser(mc, "ARMURE"));
        pas(5, mc -> photo(mc, "1_portee_infobulle"));
        pas(10, mc -> clic(mc, "ARMURE", InputConstants.MOUSE_BUTTON_RIGHT));
        pas(5, mc -> photo(mc, "2_panneau_portee"));
        pas(10, mc -> clic(mc, "H3", InputConstants.MOUSE_BUTTON_RIGHT));
        pas(10, mc -> clic(mc, "H3", InputConstants.MOUSE_BUTTON_RIGHT));
        pas(5, mc -> photo(mc, "3_panneau_enfiler"));
        pas(15, mc -> clic(mc, "bouton0", InputConstants.MOUSE_BUTTON_LEFT));
        pas(10, mc -> dire("« Enfiler l'armure » : échangées", reserve.equals(portee()) && barre(3) != null && porteeAvant.equals(barre(3).name)));
        pas(3, mc -> { viser(mc, "ARMURE"); bouton(mc, InputConstants.MOUSE_BUTTON_LEFT, true); });
        pas(3, mc -> glisser(mc, "H" + LIBRE));
        pas(3, mc -> photo(mc, "4_glisser"));
        pas(15, mc -> bouton(mc, InputConstants.MOUSE_BUTTON_LEFT, false));
        pas(10, mc -> { dire("glissée vers la case " + (LIBRE + 1) + " : retirée", portee() == null && barre(LIBRE) != null && reserve.equals(barre(LIBRE).name)); viser(mc, "ARMURE"); });
        pas(5, mc -> photo(mc, "5_vide_infobulle"));
        pas(3, mc -> { viser(mc, "H" + LIBRE); bouton(mc, InputConstants.MOUSE_BUTTON_LEFT, true); });
        pas(3, mc -> glisser(mc, "ARMURE"));
        pas(3, mc -> photo(mc, "6_plaque_prete"));
        pas(15, mc -> bouton(mc, InputConstants.MOUSE_BUTTON_LEFT, false));
        pas(10, mc -> dire("glissée sur la plaque : enfilée", reserve.equals(portee()) && barre(LIBRE) == null));
        pas(10, mc -> clic(mc, "H2", InputConstants.MOUSE_BUTTON_RIGHT));
        pas(5, mc -> photo(mc, "7_panneau_porter"));
        pas(15, mc -> clic(mc, "bouton0", InputConstants.MOUSE_BUTTON_LEFT));
        pas(5, mc -> dire("« Porter » : masque en place", InventoryData.get().equipped().get(CosmeticSlot.MASQUE) != null && barre(2) == null));
        pas(10, mc -> { mc.setScreenAndShow(null); mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); });
        pas(4, mc -> photo(mc, "8_en_jeu_face"));
        pas(3, mc -> { mc.options.setCameraType(CameraType.FIRST_PERSON); dire("placements reçus, version " + fr.reborn.hud.cosmetic.PlacementsServeur.version(),
            fr.reborn.hud.cosmetic.PlacementsServeur.get("reborn:lance_marlin") != null); });
    }

    private static SlotItem barre(int i) { return InventoryData.get().hotbarMeta(i); }

    private static String portee() {
        SlotItem a = InventoryData.get().equipped().get(CosmeticSlot.ARMURE);
        return a == null ? null : a.name;
    }

    private static void dire(String quoi, boolean ok) {
        org.slf4j.LoggerFactory.getLogger("banc-armure").info("[armure] {} {}{}", ok ? "ok    " : "ECHEC ", quoi,
            ok ? "" : " (portée " + portee() + ", barre " + java.util.stream.IntStream.range(0, 9)
                .mapToObj(i -> barre(i) == null ? "-" : barre(i).name).toList() + ")");
    }

    /** Pose la souris au centre d'un élément de la sacoche ; false s'il n'existe pas. */
    private static boolean viser(Minecraft mc, String quoi) {
        int[] p = mc.gui.screen() instanceof InventoryScreen s ? s.bancPoint(quoi) : null;
        if (p == null) { dire("point introuvable : " + quoi, false); return false; }
        double k = mc.getWindow().getGuiScale();
        Entrees.poserCurseur(p[0] * k, p[1] * k);
        try {
            for (String c : new String[] {"xpos", "ypos"}) {
                var f = MouseHandler.class.getDeclaredField(c);
                f.setAccessible(true);
                f.setDouble(mc.mouseHandler, p[c.equals("xpos") ? 0 : 1] * k);
            }
        } catch (ReflectiveOperationException e) { dire("souris : " + e, false); }
        return true;
    }

    private static void clic(Minecraft mc, String quoi, int b) {
        if (!viser(mc, quoi)) return;
        bouton(mc, b, true);
        bouton(mc, b, false);
    }

    private static void glisser(Minecraft mc, String vers) {
        if (!viser(mc, vers) || !(mc.gui.screen() instanceof InventoryScreen s)) return;
        int[] p = s.bancPoint(vers);
        s.mouseDragged(new net.minecraft.client.input.MouseButtonEvent(p[0], p[1], new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), 9, 9);
    }

    private static void bouton(Minecraft mc, int b, boolean appui) {
        try {
            var m = MouseHandler.class.getDeclaredMethod("onButton", long.class, MouseButtonInfo.class, int.class);
            m.setAccessible(true);
            m.invoke(mc.mouseHandler, mc.getWindow().handle(), new MouseButtonInfo(b, 0), appui ? InputConstants.PRESS : InputConstants.RELEASE);
        } catch (ReflectiveOperationException e) { dire("bouton : " + e, false); }
    }

    private static void photo(Minecraft mc, String nom) {
        Screenshot.grab(mc.gameDirectory, "armure_" + nom + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> { });
    }
}

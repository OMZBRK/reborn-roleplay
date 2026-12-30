package fr.reborn.hud.cosmetic;

import com.mojang.blaze3d.platform.InputConstants;
import fr.reborn.hud.anchor.TeteAncre;
import fr.reborn.hud.audit.FenetreBanc;
import fr.reborn.hud.keybind.Entrees;
import fr.reborn.hud.menu.cosmetic.RepositionScreen;
import fr.reborn.hud.menu.cosmetic.TeintureScreen;
import fr.reborn.hud.menu.inventory.CosmeticSlot;
import fr.reborn.hud.menu.inventory.InventoryData;
import fr.reborn.hud.menu.inventory.InventoryScreen;
import fr.reborn.hud.menu.inventory.SlotItem;
import fr.reborn.hud.skin.RebornSkins;
import fr.reborn.hud.skin.SkinSpec;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Banc de l'outil de placement, <b>inactif en production</b> : {@code REBORN_PLACEMENT_DEBUG=<fichier>}, monde solo de
 * dev. Le scénario est un fichier texte relu en continu, comme {@code audit/ArmesDebug} : une ligne ajoutée pendant le jeu
 * est jouée aussitôt. Sacoche simulée, dalle dans le ciel (rendue par « quitter »).
 *
 * <pre>
 * scene                              dalle, personnage, midi, inventaire vide
 * pack nom                           active run/resourcepacks/nom
 * porter DOS reborn:katana Katana    ajoute un objet porté ; « porter » seul vide
 * ouvrir DOS                         l'écran, comme depuis la sacoche ; « teinture MASQUE » ; « fermer »
 * teint ARMURE 1F6B4F                teinture d'un objet porté (« origine ») ; « porter » à nouveau pour rafraîchir la sacoche
 * sacoche                            la sacoche, onglet Équipement
 * main reborn:katana [1F6B4F]        l'objet en main ; « main » seul la vide
 * voisin 2 3 180 armure_madara [1F6B4F]  un autre joueur 2 blocs à gauche et 3 devant, tourné de 180°, vêtu comme le
 *                                    serveur l'annoncerait ; « habit 0 armure_madara [1F6B4F] » change celui du premier
 * plaque ARMURE [1]                  clic (droit par défaut) sur une case de la sacoche, ou sur « bouton0 » de son panneau
 * camera 0                           première personne, 1 de dos, 2 de face
 * va 120 80                          curseur (coordonnées de l'écran)
 * clic 120 80 [1]                    appui et relâchement (1 gauche)
 * bouton enregistrer                 clic au milieu d'une zone de l'écran ; « survole symetrie » s'y pose
 * poignee 1 [survol]                 attrape une flèche (0-2), un anneau (3-5), le rond (6), l'objet (7), ou la survole
 * attrape 1                          clic sur le deuxième objet porté, là où il est dessiné
 * ctrl z                             raccourci à lettre, quel que soit le clavier (touche : la position)
 * etat                               écrit le placement en cours et le centre de l'objet à l'écran
 * maj 1 / staff 1                    comme si Maj était tenue ; comme si le serveur nous disait staff
 * table {"@staff":true,"reborn:katana":{…}}   comme si le serveur envoyait ses placements par défaut
 * appui 120 80 / tire 10 5 / lache   glisser, par pas
 * molette 120 80 1 / molette -1      cran de molette, là ou sous le curseur
 * touche key.keyboard.tab [3]        touche donnée à l'écran, modificateurs éventuels (3 Maj, 192 Ctrl)
 * texte 12,5                         caractères tapés
 * taille 1280 720 / echelle 3        fenêtre, réglage d'interface du joueur
 * regard 0 10 / serveur time set 0 / attendre 10
 * capture nom                        run/screenshots/placement_nom.png
 * quitter
 * </pre>
 */
public final class PlacementDebug {

    private static Path fichier;
    private static int ligne, repos;
    /** La ligne suivante attend que l'écran ait été redessiné deux fois. */
    private static long dessine;
    private static BlockPos base;
    private static double sx, sy;
    /** Lus par l'écran ; toujours faux hors du banc. */
    public static boolean maj, staff;
    private static final Map<CosmeticSlot, SlotItem> PORTES = new EnumMap<>(CosmeticSlot.class);

    private PlacementDebug() {}

    public static void init() {
        String v = System.getenv("REBORN_PLACEMENT_DEBUG");
        if (v == null || v.isBlank()) return;
        fichier = Path.of(v);
        ClientTickEvents.END_CLIENT_TICK.register(PlacementDebug::tick);
        dire("scénario : " + fichier);
    }

    /** L'écran vient d'envoyer ceci au serveur. */
    public static void envoi(String s) { if (fichier != null) dire("envoi : " + s.replace("\n", " | ")); }

    static void dire(String s) { System.out.println("[placement] " + s); }

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.gui.overlay() != null) return;
        mc.getFramerateLimitTracker().onInputReceived();
        if (repos > 0) { repos--; return; }
        if (TeteAncre.image() < dessine) return;
        for (int n = 0; n < 30 && repos == 0; n++) {
            List<String> l = lire();
            if (ligne >= l.size()) return;
            String s = l.get(ligne++).strip();
            if (s.isEmpty() || s.startsWith("#")) continue;
            dire("> " + s);
            try {
                jouer(mc, s.split("\\s+"), s.contains(" ") ? s.substring(s.indexOf(' ') + 1).strip() : "");
            } catch (RuntimeException e) {
                dire("ECHEC " + s + " : " + e);
                e.printStackTrace(System.out);
            }
            if (mc.gui.screen() instanceof RepositionScreen) { dessine = TeteAncre.image() + 2; return; }
        }
    }

    private static List<String> lire() {
        try {
            String s = Files.readString(fichier, StandardCharsets.UTF_8);
            return s.isEmpty() ? List.of() : List.of(s.substring(0, s.lastIndexOf('\n') + 1).split("\n"));
        } catch (IOException e) {
            return List.of();
        }
    }

    private static void jouer(Minecraft mc, String[] a, String reste) {
        Screen e = mc.gui.screen();
        switch (a[0]) {
            case "attendre" -> repos = Integer.parseInt(a[1]);
            case "scene" -> scene(mc);
            case "pack" -> pack(mc, "file/" + a[1]);
            case "porter" -> porter(a);
            case "ouvrir" -> ouvrir(mc, CosmeticSlot.valueOf(a[1]));
            case "teint" -> PORTES.get(CosmeticSlot.valueOf(a[1])).dye = InventoryData.teinte(a[2]);
            case "sacoche" -> { InventoryScreen.debugOnglet(true); mc.gui.setScreen(new InventoryScreen()); }
            case "main" -> main(mc, a);
            case "voisin" -> voisin(mc, a);
            case "habit" -> habit(Integer.parseInt(a[1]), a[2], a.length > 3 ? a[3] : null);
            case "camera" -> mc.options.setCameraType(net.minecraft.client.CameraType.values()[Integer.parseInt(a[1])]);
            case "plaque" -> { int[] z = ((InventoryScreen) e).bancPoint(a[1]); curseur(mc, z[0], z[1]);
                e.mouseClicked(souris(a.length > 2 ? Integer.parseInt(a[2]) : 3), false); if (mc.gui.screen() == e) e.mouseReleased(souris(1)); repos = 1; }
            case "teinture" -> { CosmeticSlot cs = CosmeticSlot.valueOf(a[1]); mc.gui.setScreen(TeintureScreen.de(cs, PORTES.get(cs))); }
            case "fermer" -> mc.gui.setScreen(null);
            case "va" -> curseur(mc, nb(a[1]), nb(a[2]));
            case "clic" -> { curseur(mc, nb(a[1]), nb(a[2])); int b = a.length > 3 ? Integer.parseInt(a[3]) : 1;
                e.mouseClicked(souris(b), false); e.mouseReleased(souris(b)); }
            case "survole" -> { int[] z = ((RepositionScreen) e).bancZone(a[1]); curseur(mc, z[0], z[1]); repos = 1; }
            case "bouton" -> { int[] z = ((RepositionScreen) e).bancZone(a[1]); curseur(mc, z[0], z[1]);
                e.mouseClicked(souris(1), false); if (mc.gui.screen() == e) e.mouseReleased(souris(1)); }
            case "poignee" -> { float[] z = ((RepositionScreen) e).bancPoignee(Integer.parseInt(a[1])); curseur(mc, z[0], z[1]);
                if (a.length < 3) e.mouseClicked(souris(1), false); dire("prise en " + z[0] + " ; " + z[1]); repos = 1; }
            case "attrape" -> { float[] z = ((RepositionScreen) e).bancObjet(Integer.parseInt(a[1])); curseur(mc, z[0], z[1]);
                e.mouseClicked(souris(1), false); e.mouseReleased(souris(1)); }
            case "ctrl" -> { for (int k = InputConstants.KEY_A; k <= InputConstants.KEY_Z; k++)
                if (Entrees.lettre(k) == InputConstants.KEY_A + a[1].charAt(0) - 'a') { e.keyPressed(Entrees.evenement(k, 192)); break; } }
            case "etat" -> dire("etat " + ((RepositionScreen) e).bancEtat());
            case "maj" -> maj = a[1].equals("1");
            case "staff" -> staff = a[1].equals("1");
            case "table" -> table(reste);
            case "appui" -> { curseur(mc, nb(a[1]), nb(a[2])); e.mouseClicked(souris(1), false); }
            case "tire" -> { double dx = nb(a[1]), dy = nb(a[2]); curseur(mc, sx + dx, sy + dy); e.mouseDragged(souris(a.length > 3 ? Integer.parseInt(a[3]) : 1), dx, dy); repos = 1; }
            case "lache" -> e.mouseReleased(souris(1));
            case "molette" -> { if (a.length > 2) curseur(mc, nb(a[1]), nb(a[2])); e.mouseScrolled(sx, sy, 0, nb(a[a.length - 1])); }
            case "touche" -> e.keyPressed(Entrees.evenement(InputConstants.getKey(a[1]).getValue(), a.length > 2 ? Integer.parseInt(a[2]) : 0));
            case "texte" -> reste.chars().forEach(c -> e.charTyped(new CharacterEvent(c)));
            case "taille" -> FenetreBanc.taille(mc, Integer.parseInt(a[1]), Integer.parseInt(a[2]));
            case "echelle" -> { mc.options.guiScale().set(Integer.parseInt(a[1])); mc.resizeGui(); }
            case "regard" -> { mc.player.setYRot((float) nb(a[1])); mc.player.setYHeadRot((float) nb(a[1])); mc.player.setYBodyRot((float) nb(a[1])); mc.player.setXRot((float) nb(a[2])); }
            case "serveur" -> mc.getConnection().sendCommand(reste);
            case "capture" -> { Screenshot.grab(mc.gameDirectory, "placement_" + a[1] + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> { });
                dire("capture " + a[1] + " (" + mc.getFps() + " i/s, écran " + mc.getWindow().getGuiScaledWidth() + "x" + mc.getWindow().getGuiScaledHeight() + ")"); repos = 1; }
            case "quitter" -> { if (base != null) dalle(mc, false); mc.stop(); }
            default -> dire("inconnu : " + a[0]);
        }
    }

    /** Par réflexion : la réception est privée. */
    private static void table(String json) {
        try {
            var lire = PlacementsServeur.class.getDeclaredMethod("lire", String.class);
            var poser = PlacementsServeur.class.getDeclaredMethod("poser", lire.getReturnType());
            lire.setAccessible(true);
            poser.setAccessible(true);
            poser.invoke(null, lire.invoke(null, json));
        } catch (ReflectiveOperationException e) {
            dire("ECHEC table : " + e);
        }
    }

    private static double nb(String s) { return Double.parseDouble(s); }

    private static MouseButtonEvent souris(int b) { return new MouseButtonEvent(sx, sy, new MouseButtonInfo(b, 0)); }

    private static void porter(String[] a) {
        if (a.length < 3) PORTES.clear();
        else {
            SlotItem it = new SlotItem("minecraft:paper", a[2], 1, a.length > 3 ? String.join(" ", List.of(a).subList(3, a.length)) : null, 0.5);
            it.teintable = TeintureScreen.possible(it) || a[2].contains("bandeau");
            PORTES.put(CosmeticSlot.valueOf(a[1]), it);
        }
        InventoryData.setLocal(new InventoryData.Snapshot("SACOCHE", 9, 9, 20.0, 3.2,
            new SlotItem("minecraft:leather", null, 1, "Sacoche", 0.6), new SlotItem[9], new EnumMap<>(PORTES)));
    }

    private static void main(Minecraft mc, String[] a) {
        SlotItem it = a.length < 2 ? null : new SlotItem("minecraft:paper", a[1], 1, null, 0.5);
        if (it != null && a.length > 2) it.dye = InventoryData.teinte(a[2]);
        var pile = it == null ? net.minecraft.world.item.ItemStack.EMPTY : it.toStack();
        mc.player.getInventory().setItem(mc.player.getInventory().getSelectedSlot(), pile);
        var srv = mc.getSingleplayerServer();   // sinon le serveur la reprend
        var id = mc.player.getUUID();
        srv.execute(() -> { var sp = srv.getPlayerList().getPlayer(id); sp.getInventory().setItem(sp.getInventory().getSelectedSlot(), pile.copy()); });
    }

    private static int voisins;

    private static java.util.UUID voisin(int n) { return java.util.UUID.nameUUIDFromBytes(("voisin" + n).getBytes(StandardCharsets.UTF_8)); }

    private static void voisin(Minecraft mc, String[] a) {
        var j = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(voisin(voisins), "Voisin" + voisins));
        float angle = (float) nb(a[3]);
        j.setId(-800_000 - voisins);
        j.snapTo(mc.player.getX() + nb(a[1]), mc.player.getY(), mc.player.getZ() + nb(a[2]), angle, 0);
        j.setYBodyRot(angle);
        j.setYHeadRot(angle);
        j.yBodyRotO = j.yHeadRotO = angle;
        mc.level.addEntity(j);
        habit(voisins++, a[4], a.length > 5 ? a[5] : null);
    }

    private static void habit(int n, String modele, String teinte) {
        RemoteCosmetics.apply(voisin(n) + "\n{\"" + (modele.startsWith("armure") ? "ARMURE" : "ARME")
            + "\":{\"mat\":\"minecraft:paper\",\"model\":\"reborn:" + modele + "\"" + (teinte == null ? "" : ",\"dye\":\"" + teinte + "\"") + "}}");
    }

    private static void ouvrir(Minecraft mc, CosmeticSlot cs) {
        // sur un vrai serveur, rien n'est simulé : ce que la sacoche porte vraiment
        SlotItem porte = PORTES.containsKey(cs) ? PORTES.get(cs) : InventoryData.get().equipped().get(cs);
        mc.gui.setScreen(new RepositionScreen(CosmeticFeatureRenderer.cosmeticId(cs, porte), cs.label,
            CosmeticFeatureRenderer.anchorForSlot(cs)));
    }

    /* ================================================================ la scène */

    private static void scene(Minecraft mc) {
        var c = mc.player.connection;
        mc.options.pauseOnLostFocus = false;
        for (String s : new String[]{"gamerule sendCommandFeedback false", "gamemode survival", "time set 4000", "weather clear",
            "gamerule advance_time false", "clear @s", "effect give @s minecraft:resistance infinite 4 true"}) c.sendCommand(s);
        base = new BlockPos((int) Math.floor(mc.player.getX()), 250, (int) Math.floor(mc.player.getZ()));
        dalle(mc, true);
        c.sendCommand(String.format(Locale.ROOT, "tp @s %d.5 %d %d.5 0 0", base.getX(), base.getY() + 1, base.getZ()));
        SkinSpec s = new SkinSpec();
        s.hairId = "Cheveux_Ebouriffe";
        s.hairColor = 0xFF3A2618;
        s.skinColor = 0xFFD9A47A;
        s.eyeColor = s.eyeColorRight = 0xFF2E2014;
        s.browColor = 0xFF2E1E12;
        s.outfitId = "tenueh46";
        RebornSkins.applySpec(mc.player.getUUID(), s);
        repos = 20;
    }

    private static void dalle(Minecraft mc, boolean poser) {
        var srv = mc.getSingleplayerServer();
        if (srv == null) return;
        var uuid = mc.player.getUUID();
        BlockPos b = base;
        srv.execute(() -> {
            var sp = srv.getPlayerList().getPlayer(uuid);
            if (sp == null) return;
            for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
                boolean bord = Math.abs(x) == 7 || Math.abs(z) == 7;
                sp.level().setBlock(b.offset(x, 0, z), (!poser ? Blocks.AIR : bord ? Blocks.DARK_OAK_PLANKS : Blocks.SPRUCE_PLANKS)
                    .defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        });
    }

    private static void pack(Minecraft mc, String id) {
        var repo = mc.getResourcePackRepository();
        repo.reload();
        if (!repo.isAvailable(id)) { dire("ECHEC pack absent : " + id + " " + repo.getAvailableIds()); return; }
        Collection<String> sel = new ArrayList<>(repo.getSelectedIds());
        if (!sel.contains(id)) sel.add(id);
        repo.setSelected(sel);
        mc.reloadResourcePacks();
        repos = 5;
    }

    private static void curseur(Minecraft mc, double x, double y) {
        sx = x;
        sy = y;
        double k = mc.getWindow().getGuiScale();
        Entrees.poserCurseur(x * k, y * k);
        try {
            for (String n : new String[]{"xpos", "ypos"}) {
                var f = mc.mouseHandler.getClass().getDeclaredField(n);
                f.setAccessible(true);
                f.setDouble(mc.mouseHandler, (n.equals("xpos") ? x : y) * k);
            }
        } catch (ReflectiveOperationException ex) {
            dire("ECHEC curseur : " + ex);
        }
    }
}

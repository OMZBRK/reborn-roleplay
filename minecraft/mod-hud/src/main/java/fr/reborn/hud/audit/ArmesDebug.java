package fr.reborn.hud.audit;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import fr.reborn.hud.animation.MovementAnimations;
import fr.reborn.hud.animation.NarutoRun;
import fr.reborn.hud.armes.ArmesLien;
import fr.reborn.hud.armes.ArmesRegles;
import fr.reborn.hud.armes.RechargeChakra;
import fr.reborn.hud.camera.RebornCamera;
import fr.reborn.hud.combat.ChakraJump;
import fr.reborn.hud.combat.CombatInput;
import fr.reborn.hud.cosmetic.CosmeticFeatureRenderer;
import fr.reborn.hud.interaction.InteractionMode;
import fr.reborn.hud.lumiere.LumiereLien;
import fr.reborn.hud.meditation.MeditationClient;
import fr.reborn.hud.menu.inventory.CosmeticSlot;
import fr.reborn.hud.menu.inventory.SlotItem;
import fr.reborn.hud.menu.screens.ConfigShellScreen;
import fr.reborn.hud.mur.MurClient;
import fr.reborn.hud.runtime.VitalsMode;
import fr.reborn.hud.skin.RebornSkins;
import fr.reborn.hud.skin.SkinSpec;
import fr.reborn.hud.staff.StaffClient;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Banc du <b>combat d'armes</b> ({@code armes/}), <b>inactif en production</b> : {@code REBORN_ARMES_DEBUG=<fichier>}, sur un
 * serveur <b>local</b> qui fait tourner le moteur ({@code -PcombatJar} ajoute le mod, docs/technique/MOD_HUD.md §5). Le
 * scénario est un fichier texte relu en continu : une ligne ajoutée pendant le jeu est jouée aussitôt, sans relancer. Un
 * scénario complet est dans {@code tools/banc_armes.txt}.
 *
 * <pre>
 * attendre 20                       ticks
 * present 200                       jusqu'à ce que la liaison réponde (ou pas : « absent 60 »), au plus tant de ticks
 * style 3 60                        jusqu'à ce style (0 = aucun)
 * prendre 3                         demande ce style au serveur, comme la roue
 * clic key.mouse.left               un appui, par le chemin du jeu : toutes les touches liées au même bouton le reçoivent
 * tenir key.keyboard.c 20           tenue 20 ticks
 * concentration 30                  touche de Concentration tenue (lue au clavier, pas par le jeu)
 * interagir 0.5 0.4                 concentration tenue : clic à cet endroit (parts de l'écran), ouvre le menu du joueur visé
 * serveur gamemode creative         commande du joueur
 * staff {"a":"jetons","t":"…"}      message brut du Poste de garde, comme l'enverrait un client modifié ; sans texte : dernière réponse Jetons
 * regard 0 10                       lacet, tangage
 * presser key.keyboard.return       touche donnée à l'écran ouvert
 * souris 0.5 0.6 1                  clic dans l'écran ouvert (parts de l'écran, bouton : 1 gauche, 2 milieu, 3 droit, SDL)
 * ecran EcranArbre 1                écran du mod (style facultatif) ; « ecran » seul ferme
 * lumiere 1                         Reborn Light ({@code -PlumiereJar}) : 0 Normale, 1 Améliorée, 2 Complète, 3 Cinéma
 * reglages                          Paramètres → Commandes → Combat
 * taille 854 480                    fenêtre (l'échelle d'interface suit) ; « echelle 0 » : réglage du joueur, 0 = automatique
 * vue premiere                      caméra Reborn : epaule, premiere, libre (celle de Minecraft) ou devant (de face, sans style : le combat impose le dos)
 * cosmetique DOS reborn:rouleau_vert  cosmétique porté pour soi seul, comme au tailleur (pack de ressources actif) ; « cosmetique » : rien
 * apparence Essai Cheveux_Epi A9ADB4 tenueh46  coupe, couleur et tenue du mod posées sur ce joueur, pour cet écran seulement
 * os                                os, chaînes et chakra du Jūken suivis par le mod, et images où il en restait sans corps, depuis la dernière fois
 * paquets                           ce que le client a envoyé depuis la dernière fois (coups, canaux)
 * etat                              qui commande, caméra, champ de vision, garde, course de chakra, touche de recharge
 * touches                           toute la carte des touches, dans run/armes_touches.txt
 * capture nom                       run/screenshots/armes_nom.png
 * quitter
 * </pre>
 */
public final class ArmesDebug {

    private static Path fichier;
    private static int ligne, repos, attente, imagesAvant, concentration;
    private static long images;
    private static int osMaintenant, osPlus, imagesOs, imagesFantomes;
    private static String capture;
    private static final Map<InputConstants.Key, Integer> TENUES = new HashMap<>();
    private static final Map<String, Integer> PAQUETS = new TreeMap<>();
    private static Connection ecoutee;

    private ArmesDebug() {}

    public static void init() {
        String v = System.getenv("REBORN_ARMES_DEBUG");
        if (v == null || v.isBlank()) return;
        fichier = Path.of(v);
        RechargeChakra.debugSansFenetre = true;
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("reborn-hud", "banc_armes"), (g, dt) -> { images++; relever(); });
        ClientTickEvents.END_CLIENT_TICK.register(ArmesDebug::tick);
        dire("scénario : " + fichier);
    }

    private static void dire(String s) { System.out.println("[armes] " + s); }

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        mc.getFramerateLimitTracker().onInputReceived();
        ecouter(mc);
        TENUES.entrySet().removeIf(e -> {
            boolean fini = e.setValue(e.getValue() - 1) <= 1;
            KeyMapping.set(e.getKey(), !fini);
            return fini;
        });
        if (concentration > 0 && --concentration == 0) ClavierBanc.retirer();
        if (capture != null) {
            // écran ouvert : pas d'image de HUD à compter, trois ticks suffisent
            if (images - imagesAvant < 3 && --attente > 0) return;
            Screenshot.grab(mc.gameDirectory, "armes_" + capture + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> { });
            dire("capture " + capture + " (" + mc.getFps() + " i/s)");
            capture = null;
            attente = 0;
            return;
        }
        if (repos > 0) { repos--; return; }
        for (int n = 0; n < 20 && repos == 0 && capture == null; n++) {
            List<String> l = lire();
            if (ligne >= l.size()) return;
            String s = l.get(ligne).strip();
            if (s.isEmpty() || s.startsWith("#")) { ligne++; continue; }
            if (attente == 0) dire("> " + s);
            try {
                if (!jouer(mc, s.split("\\s+", 3), s)) return;
            } catch (RuntimeException e) {
                dire("ECHEC " + s + " : " + e);
            }
            attente = capture == null ? 0 : attente;
            ligne++;
        }
    }

    private static List<String> lire() {
        try {
            String s = Files.readString(fichier, StandardCharsets.UTF_8);
            // une ligne en cours d'écriture attend sa fin
            return s.isEmpty() ? List.of() : List.of(s.substring(0, s.lastIndexOf('\n') + 1).split("\n"));
        } catch (IOException e) {
            return List.of();
        }
    }

    /** @return faux pour rejouer la même ligne au tick suivant (attente d'une condition) */
    private static boolean jouer(Minecraft mc, String[] a, String s) {
        String reste = s.contains(" ") ? s.substring(s.indexOf(' ') + 1).strip() : "";
        switch (a[0]) {
            case "attendre" -> repos = Integer.parseInt(a[1]);
            case "present" -> { return jusqua(ArmesLien.present() && ArmesLien.complet(), a[1], s); }
            case "absent" -> { return jusqua(!ArmesLien.present(), a[1], s); }
            case "style" -> { return jusqua(ArmesLien.style() == Integer.parseInt(a[1]), a[2], s); }
            case "prendre" -> ArmesLien.choisir(Integer.parseInt(a[1]));
            // Entre deux ticks, comme au clavier : ici, en fin de tick, le mod du combat lirait parfois la touche avant nous.
            case "clic" -> mc.schedule(mc.wrapRunnable(() -> KeyMapping.click(InputConstants.getKey(a[1]))));
            case "tenir" -> {
                InputConstants.Key k = InputConstants.getKey(a[1]);
                KeyMapping.click(k);
                KeyMapping.set(k, true);
                TENUES.put(k, Integer.parseInt(a[2]));
            }
            case "serveur" -> mc.getConnection().sendCommand(reste);
            case "staff" -> {
                if (reste.isBlank()) dire("jetons " + StaffClient.jetons());
                else StaffClient.send(JsonParser.parseString(reste).getAsJsonObject());
            }
            case "regard" -> regard(mc, Float.parseFloat(a[1]), Float.parseFloat(a[2]));
            case "ecran" -> mc.gui.setScreen(a.length < 2 ? null : a.length < 3 ? ArmesLien.ecran(a[1])
                : ArmesLien.ecran(a[1], a[2].matches("true|false") ? (Object) Boolean.valueOf(a[2]) : (Object) Integer.valueOf(a[2])));
            case "concentration" -> { ClavierBanc.tenir(true); concentration = Integer.parseInt(a[1]); }
            case "interagir" -> {
                InteractionMode m = InteractionMode.INSTANCE;
                m.debugCursor(Double.parseDouble(a[1]) * mc.getWindow().getGuiScaledWidth(),
                    Double.parseDouble(a[2]) * mc.getWindow().getGuiScaledHeight());
                m.onClick();
                dire((m.menuOuvert() ? "OK" : "ECHEC") + " menu du joueur visé");
            }
            case "presser" -> {
                int k = InputConstants.getKey(a[1]).getValue();
                if (mc.gui.screen() != null) mc.gui.screen().keyPressed(fr.reborn.hud.keybind.Entrees.evenement(k, 0));
            }
            case "souris" -> {
                Screen e = mc.gui.screen();
                if (e == null) break;
                double x = Double.parseDouble(a[1]) * e.width, y = Double.parseDouble(a[2].split(" ")[0]) * e.height;
                var ev = new MouseButtonEvent(x, y, new MouseButtonInfo(Integer.parseInt(a[2].split(" ")[1]), 0));
                e.mouseClicked(ev, false);
                e.mouseReleased(ev);
            }
            case "lumiere" -> LumiereLien.niveau(Integer.parseInt(a[1]));
            case "reglages" -> mc.gui.setScreen(new ConfigShellScreen(null, ConfigShellScreen.Onglet.COMMANDES, 1));
            case "taille" -> FenetreBanc.taille(mc, Integer.parseInt(a[1]), Integer.parseInt(a[2]));
            case "echelle" -> { mc.options.guiScale().set(Integer.parseInt(a[1])); mc.resizeGui(); }
            case "vue" -> {
                RebornCamera.INSTANCE.setMode(switch (a[1]) {
                    case "premiere" -> RebornCamera.Mode.FIRST;
                    case "libre", "devant" -> RebornCamera.Mode.VANILLA;
                    default -> RebornCamera.Mode.SHOULDER;
                });
                if (a[1].equals("devant")) mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                RebornCamera.INSTANCE.tickView(mc);
            }
            case "cosmetique" -> {
                if (a.length < 3) CosmeticFeatureRenderer.ESSAI.clear();
                else CosmeticFeatureRenderer.ESSAI.put(CosmeticSlot.valueOf(a[1]), new SlotItem("minecraft:paper", a[2], 1, null, 0.1));
            }
            case "apparence" -> {
                String[] q = reste.split("\\s+");
                mc.level.players().stream().filter(p -> p.getScoreboardName().equals(q[0])).forEach(p -> {
                    SkinSpec spec = new SkinSpec();
                    spec.hairId = q[1];
                    spec.hairColor = 0xFF000000 | Integer.parseInt(q[2], 16);
                    spec.outfitId = q[3];
                    RebornSkins.applySpec(p.getUUID(), spec);
                });
            }
            case "os" -> {
                dire(String.format(Locale.ROOT, "os maintenant=%d plus=%d imagesAvecOs=%d imagesFantomes=%d styles=%d",
                    osMaintenant, osPlus, imagesOs, imagesFantomes, ArmesLien.nombre()));
                osPlus = imagesOs = imagesFantomes = 0;
            }
            case "paquets" -> { dire("paquets " + PAQUETS); PAQUETS.clear(); }
            case "etat" -> dire(etat(mc));
            case "touches" -> touches(mc);
            case "capture" -> { capture = a[1]; imagesAvant = (int) images; attente = 6; }
            case "recharger" -> mc.reloadResourcePacks();
            case "quitter" -> mc.stop();
            default -> dire("ECHEC commande inconnue : " + s);
        }
        return true;
    }

    /** À chaque image, après le monde : combien de corps gardent des os ou des chaînes, et combien n'y ont plus droit. */
    private static void relever() {
        if (!ArmesLien.present()) return;
        int n = 0, fantomes = 0;
        for (String c : new String[] {"OsFx", "ChaineFx", "JukenFx"}) {
            try {
                Field f = Class.forName("fr.reborn.combat.client." + c).getDeclaredField("ETATS");
                f.setAccessible(true);
                for (Object id : ((Map<?, ?>) f.get(null)).keySet()) {
                    n++;
                    if (!ArmesRegles.osVisibles((Integer) id)) fantomes++;
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                // livraison sans ce style : rien à relever
            }
        }
        osMaintenant = n;
        osPlus = Math.max(osPlus, n);
        if (n > 0) imagesOs++;
        if (fantomes > 0) imagesFantomes++;
    }

    private static boolean jusqua(boolean ok, String max, String quoi) {
        if (ok) { dire("OK " + quoi + " (" + attente + " ticks)"); return true; }
        if (++attente > Integer.parseInt(max)) { dire("ECHEC " + quoi); return true; }
        return false;
    }

    private static void regard(Minecraft mc, float lacet, float tangage) {
        mc.player.setYRot(lacet);
        mc.player.setXRot(tangage);
        mc.player.setYHeadRot(lacet);
        RebornCamera.INSTANCE.initOrientation(lacet, tangage);
    }

    private static String etat(Minecraft mc) {
        Screen e = mc.gui.screen();
        return String.format(Locale.ROOT, "etat style=%d present=%b gestesBloques=%b vueBloquee=%b corpsPris=%b m1Reborn=%b garde=%b "
                + "gardeReborn=%b coup=%b course=%b recharge=%b emote=%b medite=%b mur=%b saut=%s vue=%s type=%s fov=%.1f chakra=%.2f pos=%.2f %.2f %.2f "
                + "corps=%.0f regard=%.0f ecran=%s", ArmesLien.style(), ArmesLien.present(), ArmesRegles.gestesBloques(), ArmesRegles.vueBloquee(),
            ArmesRegles.corpsPris(mc.player), ArmesRegles.m1Reborn(), ArmesLien.enGarde(), CombatInput.INSTANCE.isBlocking(),
            ArmesLien.enCoup(mc.player), NarutoRun.INSTANCE.isActive(), RechargeChakra.tenue(), MovementAnimations.isEmotePlaying(mc.player), MeditationClient.jeMedite(), MurClient.corpsPris,
            ChakraJump.INSTANCE.phase(), RebornCamera.INSTANCE.mode(), mc.options.getCameraType(), mc.gameRenderer.mainCamera().getFov(),
            VitalsMode.chakraPart(), mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.yBodyRot, mc.player.getYRot(),
            e == null ? "-" : e.getClass().getSimpleName());
    }

    /** Toutes les touches : nom interne, libellé, liée, défaut, et les autres mappings sur la même. */
    private static void touches(Minecraft mc) {
        List<String> out = new ArrayList<>();
        for (KeyMapping k : mc.options.keyMappings) {
            if (KeyMapping.Category.DEBUG.equals(k.getCategory())) continue;
            InputConstants.Key b = KeyMappingHelper.getBoundKeyOf(k);
            StringBuilder p = new StringBuilder();
            if (!k.isUnbound()) for (KeyMapping o : mc.options.keyMappings) {
                if (o != k && !KeyMapping.Category.DEBUG.equals(o.getCategory()) && KeyMappingHelper.getBoundKeyOf(o).equals(b)) {
                    p.append(p.isEmpty() ? "" : ", ").append(o.getName());
                }
            }
            out.add(k.getName() + " | " + net.minecraft.client.resources.language.I18n.get(k.getName()) + " | "
                + k.getTranslatedKeyMessage().getString() + " | " + b.getName() + " | " + k.getDefaultKey().getName() + " | " + p);
        }
        out.sort(null);
        try {
            Files.write(mc.gameDirectory.toPath().resolve("armes_touches.txt"), out, StandardCharsets.UTF_8);
        } catch (IOException e) {
            dire("ECHEC " + e);
        }
    }

    /** Compte ce qui part vraiment au serveur : un coup se voit à ses paquets, pas à l'écran. */
    private static void ecouter(Minecraft mc) {
        Connection c = mc.getConnection() == null ? null : mc.getConnection().getConnection();
        if (c == null || c == ecoutee) return;
        ecoutee = c;
        try {
            Field f = Connection.class.getDeclaredField("channel");
            f.setAccessible(true);
            ((Channel) f.get(c)).pipeline().addBefore("packet_handler", "banc_armes", new ChannelOutboundHandlerAdapter() {
                @Override public void write(ChannelHandlerContext ctx, Object m, ChannelPromise p) throws Exception {
                    noter(m);
                    super.write(ctx, m, p);
                }
            });
        } catch (ReflectiveOperationException | RuntimeException e) {
            dire("ECHEC écoute des paquets : " + e);
        }
    }

    private static void noter(Object m) {
        String n;
        if (m instanceof ServerboundCustomPayloadPacket c) {
            n = c.payload().type().id() + suffixe(c.payload());
        } else {
            n = m.getClass().getSimpleName().replace("Serverbound", "").replace("Packet", "");
            if (n.contains("MovePlayer") || n.isEmpty() || n.length() < 4 || n.contains("TickEnd") || n.contains("KeepAlive")
                || n.contains("PlayerInput")) return;
        }
        String cle = n;
        Minecraft.getInstance().execute(() -> PAQUETS.merge(cle, 1, Integer::sum));
    }

    /** L'octet de tête du canal du combat (nature du message), le genre de l'entrée pour le nôtre. */
    private static String suffixe(Object payload) {
        if (payload instanceof fr.reborn.hud.combat.CombatInputPayload in) return "#" + in.kind();
        for (Field f : payload.getClass().getDeclaredFields()) {
            if (f.getType() != byte[].class) continue;
            try {
                f.setAccessible(true);
                byte[] d = (byte[]) f.get(payload);
                return d == null || d.length == 0 ? "" : "#" + d[0];
            } catch (ReflectiveOperationException | RuntimeException e) {
                return "";
            }
        }
        return "";
    }
}

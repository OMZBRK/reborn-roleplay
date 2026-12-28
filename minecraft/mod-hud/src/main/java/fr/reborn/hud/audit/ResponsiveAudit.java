package fr.reborn.hud.audit;

import fr.reborn.hud.chat.ChatDebug;
import fr.reborn.hud.combat.CombatState;
import fr.reborn.hud.ko.KoClient;
import fr.reborn.hud.ko.KoDebug;
import fr.reborn.hud.parchemin.BibliothequeScreen;
import fr.reborn.hud.parchemin.BibliothequeStaffScreen;
import fr.reborn.hud.parchemin.ParcheminClient;
import fr.reborn.hud.parchemin.ParcheminDebug;
import fr.reborn.hud.runtime.RebornSession;
import fr.reborn.hud.runtime.VitalsFeed;
import fr.reborn.hud.staff.InfirmerieDebug;
import fr.reborn.hud.staff.StaffDebug;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Audit responsive, <b>inactif en production</b> : ne fait rien sauf si {@code REBORN_AUDIT=1} (client de dev).
 * Ouvre chaque écran et chaque état du HUD du mod aux échelles d'interface 2, 3 et 4 (ou celles de
 * {@code REBORN_AUDIT_SCALES}, ex. « 2,3 »), et enregistre une capture nommée {@code audit_<écran>__s<échelle>.png}
 * dans run/screenshots/. Filtre optionnel : {@code REBORN_AUDIT_ONLY=garde,parch} (préfixes).
 */
public final class ResponsiveAudit {

    private record Case(String name, int settle, Consumer<Minecraft> setup) {}

    private static final List<Case> CASES = new ArrayList<>();
    private static int[] scales = {2, 3, 4};
    private static int ticks = -1, index = 0, phase = 0, local = 0, applied = -1;

    private ResponsiveAudit() {}

    /** Réglage de l'élément « recharges » avant les cas à l'échelle forcée, rendu par {@code hud_normal}. */
    private static fr.reborn.hud.element.HudElementState echelleCooldowns;

    public static void init() {
        if (!"1".equals(System.getenv("REBORN_AUDIT"))) return;
        String sc = System.getenv("REBORN_AUDIT_SCALES");
        if (sc != null && !sc.isBlank()) {
            String[] p = sc.split(",");
            scales = new int[p.length];
            for (int i = 0; i < p.length; i++) scales[i] = Integer.parseInt(p[i].trim());
        }
        build();
        String only = System.getenv("REBORN_AUDIT_ONLY");
        if (only != null && !only.isBlank()) {
            List<String> pre = List.of(only.split(","));
            CASES.removeIf(c -> pre.stream().noneMatch(p -> c.name.startsWith(p.trim())));
        }
        ClientTickEvents.END_CLIENT_TICK.register(ResponsiveAudit::tick);
        // règle 7 (DA §6) : éléments GUI de l'image, relevés après le rendu de chaque écran
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((mc0, ecran, w0, h0) ->
            net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterExtract(ecran).register((s0, g, mx, my, d) ->
                dernierCompte = GuiCompte.compter(g)));
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "audit-compte"),
            (ctx, t) -> dernierCompteHud = GuiCompte.compter(ctx));
    }

    private static GuiCompte.Compte dernierCompteHud;

    /** Dernier compte d'éléments GUI d'un écran (null tant qu'aucun écran n'a été rendu depuis le dernier relevé). */
    private static GuiCompte.Compte dernierCompte;

    private static void noterCompte(Minecraft mc, String file) {
        String l = file + "  " + (mc.gui.screen() == null ? "hud " + dernierCompteHud : dernierCompte == null ? "?" : dernierCompte)
            + System.lineSeparator();
        try {
            java.nio.file.Files.writeString(mc.gameDirectory.toPath().resolve("audit_elements.txt"), l,
                java.nio.charset.StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE,
                java.nio.file.StandardOpenOption.APPEND);
        } catch (java.io.IOException ignored) { }
        System.out.println("[audit] " + l.trim());
    }

    private static void add(String name, int settle, Consumer<Minecraft> setup) { CASES.add(new Case(name, settle, setup)); }

    private static void screen(String name, java.util.function.Supplier<Screen> s) {
        add(name, 14, mc -> mc.setScreenAndShow(s.get()));
    }

    /** La fiche dans un cas de son banc ({@code FicheScreen.debugCas}). */
    private static void fiche(String name, String cas) {
        add(name, 14, mc -> {
            if (cas.startsWith("empl_")) fr.reborn.hud.technique.TechniquesDemo.charger(cas);
            else fr.reborn.hud.technique.TechniquesDemo.eteindre();
            var f = new fr.reborn.hud.menu.fiche.FicheScreen();
            mc.setScreenAndShow(f);
            f.debugCas(cas);
        });
    }

    private static void build() {
        // ── HUD en jeu ──
        add("hud_chat_ferme", 8, mc -> { ChatDebug.fillDemo(mc); mc.setScreenAndShow(null); });
        add("hud_chat_ouvert", 10, mc -> { ChatDebug.fillDemo(mc); mc.setScreenAndShow(new ChatScreen("", false)); });
        add("hud_combat", 4, mc -> {
            mc.setScreenAndShow(null);
            long now = System.currentTimeMillis();
            CombatState st = CombatState.INSTANCE;
            st.onHit(mc.player.getId(), 9, now);
            st.onStamina(55, 100, now);
        });
        add("hud_ko_a_terre", 30, mc -> { mc.setScreenAndShow(null); KoClient.update(KoDebug.ko(1, 0, 38, 45, false)); });
        add("hud_ko_carte", 8, mc -> { KoClient.event(KoClient.EV_KO); KoClient.update(KoDebug.ko(2, 0, 170, 300, true)); });
        add("hud_ko_inconscient", 70, mc -> { });
        add("hud_ko_ata", 30, mc -> { KoClient.update(KoDebug.ata(2, 0.6f, 12, 20, true, true)); });
        add("hud_volonte_relever", 8, mc -> {
            KoClient.update(KoDebug.ko(1, 0, 38, 45, false));
            fr.reborn.hud.ko.VolonteHud.debugReceive("{\"t\":\"avail\",\"left\":1}");
        });
        add("hud_volonte_qte", 6, mc -> {
            long t0 = 900;
            fr.reborn.hud.ko.VolonteHud.debugReceive("{\"t\":\"start\",\"keys\":[0,1,2,0],\"times\":[" + t0 + ","
                + (t0 + 900) + "," + (t0 + 1700) + "," + (t0 + 2500) + "],\"win\":160,\"left\":1}");
            fr.reborn.hud.ko.VolonteHud.debugAt(1, 200);
        });
        add("hud_cooldowns", 6, mc -> {
            fr.reborn.hud.ko.VolonteHud.clear();
            KoClient.update(null);
            mc.setScreenAndShow(null);
            var cd = fr.reborn.hud.combat.CooldownState.INSTANCE;
            cd.trigger(fr.reborn.hud.combat.CooldownState.Ability.DASH, 7000);
            cd.trigger(fr.reborn.hud.combat.CooldownState.Ability.DOUBLE_JUMP, 30000);
            cd.trigger(fr.reborn.hud.combat.CooldownState.Ability.CHAKRA_JUMP, 35000);
            cd.debugActifs.add(fr.reborn.hud.combat.CooldownState.Ability.COMBAT);       // icônes peintes du 14/10
            cd.debugActifs.add(fr.reborn.hud.combat.CooldownState.Ability.COURSE_CHAKRA);
        });
        // Recharges à l'échelle de l'éditeur de HUD (15/10 : sous 1,0 les icônes tombaient à la moitié)
        for (float e : new float[]{0.75f, 0.9f, 0.95f, 1.25f, 1.5f}) {
            add("hud_cooldowns_e" + Math.round(e * 100), 4, mc -> {
                var cfg = fr.reborn.hud.RebornHudClient.config();
                var el = fr.reborn.hud.element.HudElement.COOLDOWNS;
                if (echelleCooldowns == null) echelleCooldowns = cfg.stateOf(el);
                cfg.setState(el, echelleCooldowns.withScale(e));
            });
        }
        add("hud_normal", 6, mc -> {
            if (echelleCooldowns != null) {
                fr.reborn.hud.RebornHudClient.config().setState(fr.reborn.hud.element.HudElement.COOLDOWNS,
                    echelleCooldowns);
                echelleCooldowns = null;
            }
            fr.reborn.hud.combat.CooldownState.INSTANCE.debugActifs.clear();
            KoClient.update(null);
            mc.setScreenAndShow(null);
        });

        // ── Poste de garde ──
        for (String tab : new String[]{"alerts", "players", "journal", "annonces", "chat", "cmds"}) {
            add("garde_" + tab, 22, mc -> StaffDebug.openDemo(mc, tab, false));
        }
        add("garde_fiche", 22, mc -> StaffDebug.openDemo(mc, "players", true));
        // ── Infirmerie ──
        for (String tab : new String[]{"blesses", "zones", "hopitaux", "reglages"}) {
            add("infirmerie_" + tab, 22, mc -> InfirmerieDebug.openDemo(mc, tab));
        }
        // ── Parchemins ──
        add("parch_bibliotheque", 14, mc -> {
            ParcheminClient.debugReceive(ParcheminDebug.libJson().toString());
            if (mc.gui.screen() instanceof BibliothequeScreen b) b.debugHover = b.firstFilled();
        });
        add("parch_lecture", 22, mc -> {
            com.google.gson.JsonObject o = new com.google.gson.JsonObject();
            o.addProperty("t", "read");
            o.add("tech", ParcheminDebug.tech(ParcheminDebug.find("katon_gokakyu")));
            o.addProperty("done", 1);
            o.addProperty("nextIn", "maintenant");
            o.addProperty("master", true);
            ParcheminClient.debugReceive(o.toString());
        });
        for (int p = 0; p < 3; p++) {
            final int page = p;
            add("parch_reglages_" + p, 12, mc -> {
                ParcheminClient.debugReceive(ParcheminDebug.cfgJson().toString());
                if (mc.gui.screen() instanceof BibliothequeStaffScreen s) s.setPage(page);
            });
        }

        // ── Menus du mod ──
        screen("menu_echap", () -> new PauseScreen(true));
        screen("menu_options", () -> new net.minecraft.client.gui.screens.options.OptionsScreen(null, Minecraft.getInstance().options));
        screen("menu_config", () -> new fr.reborn.hud.menu.screens.ConfigShellScreen(null));
        if (fr.reborn.hud.lumiere.LumiereLien.installe()) {   // page Lumière, de toutes ses lignes à une seule
            for (int n : new int[] {fr.reborn.hud.lumiere.LumiereLien.COMPLETE, fr.reborn.hud.lumiere.LumiereLien.AMELIOREE,
                    fr.reborn.hud.lumiere.LumiereLien.NORMALE}) {
                screen("menu_config_lumiere_" + LumiereDebug.SUFFIXES[n], () -> {
                    fr.reborn.hud.lumiere.LumiereLien.niveau(n);
                    return new fr.reborn.hud.menu.screens.ConfigShellScreen(null,
                        fr.reborn.hud.menu.screens.ConfigShellScreen.Onglet.GRAPHISMES,
                        fr.reborn.hud.menu.settings.GraphismesTab.LUMIERE);
                });
            }
        }
        screen("menu_hud_edit", () -> new fr.reborn.hud.ui.HudEditScreen(null));
        screen("menu_hud_aide", () -> new fr.reborn.hud.ui.HudHelpScreen(null));
        screen("menu_chat_reglages", () -> new fr.reborn.hud.chat.ChatSettingsScreen(null));
        screen("menu_viseur", () -> new fr.reborn.hud.crosshair.CrosshairScreen(null));
        screen("menu_camera", () -> new fr.reborn.hud.camera.CameraScreen(null));
        screen("menu_animations", () -> new fr.reborn.hud.animation.AnimationMenuScreen(null));
        screen("menu_galerie", () -> new fr.reborn.hud.ui.GalleryScreen(null));
        screen("menu_galerie_detail", () -> new fr.reborn.hud.ui.ScreenshotDetailScreen(null,
            fr.reborn.hud.screenshot.ScreenshotLibrary.list(false), 0));
        screen("menu_galerie_retouche", () -> new fr.reborn.hud.ui.ScreenshotEditorScreen(null,
            fr.reborn.hud.screenshot.ScreenshotLibrary.list(false).getFirst()));
        screen("menu_galerie_partage", () -> new fr.reborn.hud.ui.ScreenshotShareScreen(null,
            fr.reborn.hud.screenshot.ScreenshotLibrary.list(false).getFirst()));
        screen("menu_cosmetique", () -> new fr.reborn.hud.menu.cosmetic.RepositionScreen("audit_chapeau", "Chapeau",
            fr.reborn.hud.cosmetic.CosmeticTransform.Anchor.HEAD));
        screen("menu_sacoche", fr.reborn.hud.menu.inventory.InventoryScreen::new);
        screen("menu_fiche", () -> new fr.reborn.hud.menu.fiche.FicheScreen(fr.reborn.hud.menu.fiche.FicheScreen.IDENTITE));
        fiche("menu_fiche_emplacements", "empl_rangee");
        fiche("menu_fiche_emplacements_choix", "empl_liste");
        fiche("menu_fiche_emplacements_confirmation", "empl_confirmation");
        fiche("menu_fiche_techniques", "techniques");           // en dernier : sans emplacements, comme un ancien serveur
        screen("menu_tablist", fr.reborn.hud.menu.tablist.TablistScreen::new);
        screen("menu_carte", fr.reborn.hud.map.WorldMapScreen::new);
        // test de la Feuille (14/10) : signes, confirmation, concentration, réaction et résultat par nature, double nature
        screen("menu_tirage_signes", () -> fr.reborn.hud.menu.tirage.TirageScreen.banc("RAITON", null, 0));
        screen("menu_tirage_confirmer", () -> fr.reborn.hud.menu.tirage.TirageScreen.confirm("Uchiha"));
        screen("menu_tirage_concentration", () -> fr.reborn.hud.menu.tirage.TirageScreen.banc("RAITON", null, 1));
        for (String n : new String[]{"KATON", "SUITON", "DOTON", "FUTON", "RAITON"}) {
            String bas = n.toLowerCase(java.util.Locale.ROOT);
            screen("menu_tirage_reaction_" + bas, () -> fr.reborn.hud.menu.tirage.TirageScreen.banc(n, null, 2));
            add("menu_tirage_resultat_" + bas, 30, mc -> mc.setScreenAndShow(fr.reborn.hud.menu.tirage.TirageScreen.banc(n, null, 3)));
        }
        add("menu_tirage_resultat_double", 30, mc -> mc.setScreenAndShow(fr.reborn.hud.menu.tirage.TirageScreen.banc("RAITON", "SUITON", 3)));
        screen("menu_tirage_reaction_double", () -> fr.reborn.hud.menu.tirage.TirageScreen.banc("KATON", "FUTON", 2));
        screen("menu_echoppe", () -> new fr.reborn.hud.menu.widget.ShopScreen(null));
        screen("menu_regles", () -> new fr.reborn.hud.menu.screens.RulesLoreScreen(null));
        screen("menu_signaler", () -> new fr.reborn.hud.menu.widget.ReportScreen(null));
        screen("menu_quitter", () -> new fr.reborn.hud.menu.widget.QuitConfirmScreen(null));
        screen("menu_deconnexion", () -> new fr.reborn.hud.menu.widget.DisconnectConfirmScreen(null));
        screen("perso_selection", fr.reborn.hud.menu.character.CharacterSelectScreen::new);
        screen("perso_creation", fr.reborn.hud.menu.character.CharacterCreateScreen::new);
        screen("perso_chargement", () -> new fr.reborn.hud.menu.character.CharacterLoadingScreen("Kazuki Uchiha", 0xFFC01E35));
        screen("menu_photo", fr.reborn.hud.ui.PhotoModeScreen::new);
        screen("titre", () -> new net.minecraft.client.gui.screens.TitleScreen());
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) { ticks = -1; return; }
        ticks++;
        if (ticks == 30) {
            RebornSession.debugForceRp = true;
            mc.player.connection.sendCommand("time set 6000");
            mc.player.connection.sendCommand("weather clear");
            VitalsFeed.update(82, 100, 64, 100);
            mc.gui.hud.getChat().clearMessages(false);
        }
        if (ticks < 50) return;
        if (phase >= scales.length) {
            if (local++ == 10) mc.stop();
            return;
        }
        if (applied != phase) {
            applied = phase;
            mc.options.guiScale().set(scales[phase]);
            mc.resizeGui();
            local = -15;   // laisse le rendu se stabiliser après le changement d'échelle
            return;
        }
        if (local < 0) { local++; return; }
        Case c = CASES.get(index);
        if (local == 2) {
            try {
                c.setup.accept(mc);
            } catch (RuntimeException e) {
                System.out.println("[audit] " + c.name + " : échec à l'ouverture — " + e);
            }
        }
        if (local == 2 + c.settle) {
            String file = "audit_" + c.name + "__s" + scales[phase] + ".png";
            Screenshot.grab(mc.gameDirectory, file, mc.gameRenderer.mainRenderTarget(), 1, msg -> { });
            noterCompte(mc, file);
        }
        if (++local > 4 + c.settle) {
            local = 0;
            if (++index >= CASES.size()) { index = 0; phase++; }
        }
    }
}

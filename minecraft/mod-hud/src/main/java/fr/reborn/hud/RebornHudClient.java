package fr.reborn.hud;

import fr.reborn.hud.config.HudConfig;
import fr.reborn.hud.keybind.HudKeybinds;
import fr.reborn.hud.ui.style.IconTextures;
import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entree client du mod Reborn HUD.
 *
 * <p>Init :
 * <ol>
 *   <li>Charge {@link HudConfig} (positions des elements HUD vanilla,
 *       presets, prefs chat) depuis {@code config/reborn-hud.json}.</li>
 *   <li>Enregistre les textures du pack {@code reborn-hud} (icones de
 *       l'editeur, ressources UI).</li>
 *   <li>Enregistre les touches Reborn ({@link HudKeybinds}, carte du 15/10 ; H = portée de la voix depuis le
 *       31/10, l'éditeur de HUD s'ouvre par Échap → Interface).</li>
 * </ol>
 *
 * <p>Le singleton static {@link #config()} est expose parce que les
 * Mixins ont besoin de lire les offsets au moment du render, depuis
 * du code qui ne peut pas passer par DI.
 */
public final class RebornHudClient implements ClientModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger("reborn-hud");

    private static HudConfig CONFIG;

    @Override
    public void onInitializeClient() {
        CONFIG = HudConfig.load();
        LOGGER.info("config loaded");

        IconTextures.registerAll();
        HudKeybinds.registerClient();
        fr.reborn.hud.camera.RebornCamera.INSTANCE.loadFromPrefs();
        // First-Person Model (tr7zw) piloté par la caméra Reborn : neutralise sa
        // touche de bascule dédiée pour que seule la caméra Reborn (Y) contrôle
        // la 1ère personne avec corps. No-op si le mod est absent.
        fr.reborn.hud.camera.FirstPersonIntegration.registerClient();
        fr.reborn.hud.animation.MovementAnimations.INSTANCE.register();
        fr.reborn.hud.combat.CombatAnimations.INSTANCE.register();
        fr.reborn.hud.menu.tirage.TirageAnimations.INSTANCE.register();
        fr.reborn.hud.menu.tirage.CameraTirage.init();   // caméra du test de la Feuille (filet de sécurité) + banc
        fr.reborn.hud.chat.ChatBlockCommands.register();
        fr.reborn.hud.skin.SkinCommands.register();
        fr.reborn.hud.menu.inventory.InventoryCommands.register();

        // Cécité d'un œil (orbite vide / œil abîmé) : sous tout le reste du HUD.
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "cecite"),
            (ctx, tickCounter) -> fr.reborn.hud.yeux.CeciteHud.render(ctx, ctx.guiWidth(), ctx.guiHeight()));

        // Duel consenti (invitation, bandeau, compte à rebours, fin) : SOUS le menu d'interaction, dont le curseur
        // doit rester visible au-dessus des boutons du duel.
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "duel"),
            (ctx, tickCounter) -> fr.reborn.hud.duel.DuelHud.render(ctx));

        // Overlay du menu d'interaction live (curseur de la Concentration et menu) : couche posée plus bas, juste après
        // le texte au centre (RecitHud.init), pour passer au-dessus du texte d'une plaque (lot 4, CADRAGE §2.3 piège 4).

        // Panneau RP vitals (tête + vie + chakra + faim) — repositionnable/scalable
        // via l'élément HudElement.VITALS (comme les autres, dans l'éditeur).
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "vitals"),
            (ctx, tickCounter) -> {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                if (mc.player == null || mc.options == null || mc.gui.hud.isHidden()) return;
                // Serveur build / non-Reborn : pas de panneau vitals RP.
                if (!fr.reborn.hud.runtime.RebornSession.rpFeaturesEnabled()) return;
                fr.reborn.hud.element.HudElementState st;
                try { st = config().stateOf(fr.reborn.hud.element.HudElement.VITALS); }
                catch (RuntimeException e) { return; }
                if (!st.visible()) return;
                int w = mc.getWindow().getGuiScaledWidth();
                int h = mc.getWindow().getGuiScaledHeight();
                fr.reborn.hud.element.HudElementBounds b = fr.reborn.hud.element.HudElementBounds.currentFor(
                    fr.reborn.hud.element.HudElement.VITALS, st, w, h);
                fr.reborn.hud.runtime.VitalsHud.render(ctx, mc, b.x(), b.y(), st.scale());
                // Surcharge (sacoche) : un mot, un pourcentage, une jauge d'1 px, sous les barres — dès « Chargé ».
                float sc = st.scale();
                fr.reborn.hud.notif.SurchargeHud.render(ctx, b.x() + 56 * sc, b.y() + (fr.reborn.hud.runtime.VitalsHud.HEIGHT + 1) * sc,
                    fr.reborn.hud.runtime.VitalsHud.WIDTH - 59, sc);
            });
        // Vitals compacts (Game Plan n° 18, 05/11) : compact hors combat, bloc complet en combat (signaux relevés au tick).
        fr.reborn.hud.runtime.VitalsMode.init();
        fr.reborn.hud.runtime.VitalsDebug.init();   // banc des vitals compacts (REBORN_VITALS_DEBUG, dev uniquement)
        // Zone d'effets et boussole (GAMEPLAN §4, 19/10) : éléments EFFETS et BOUSSOLE de l'éditeur de HUD.
        fr.reborn.hud.nourriture.EffetsHud.init();
        fr.reborn.hud.boussole.BoussoleHud.init();
        // Lecteur OST en haut à droite (lot 2, élément MUSIQUE) : état publié par reborn-ost (ObjectShare), dépôt de
        // reborn-hud:ost-rendu (mod-ost coupe son bandeau de secours). Enregistré ici, avant staff-effets : l'écran noir
        // du staff le couvre.
        fr.reborn.hud.ost.OstHud.init();

        // Overlay tablist en mode Hold (maintenir la touche liste-joueurs).
        // Rendu HUD fiable — même en solo où Minecraft ne rend PAS le
        // PlayerListHud vanilla (1 seul joueur, pas d'objectif scoreboard).
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "tablist-hold"),
            (ctx, tickCounter) -> {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc == null || mc.player == null || mc.gui.screen() != null || mc.options == null) return;
            if (!fr.reborn.hud.menu.settings.RebornPrefs.INSTANCE.tablistHold) return;
            if (!mc.options.keyPlayerList.isDown()) return;
            // Sans feed serveur (plugin absent) : on laisse l'overlay vanilla.
            if (!fr.reborn.hud.menu.tablist.TablistData.hasData()) return;
            fr.reborn.hud.menu.tablist.TablistScreen.renderHoldOverlay(ctx);
        });

        // Réception du tablist serveur (canal reborn:tablist depuis ShinobiCore).
        // Le mod ne fait que rendre ; les données sont server-authoritative.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.menu.tablist.TablistPayload.ID,
            fr.reborn.hud.menu.tablist.TablistPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.menu.tablist.TablistPayload.ID,
            (payload, context) -> context.client().execute(
                () -> fr.reborn.hud.menu.tablist.TablistData.update(payload.json())));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.menu.tablist.TablistData.clear());

        // Vitals RP en DIRECT (canal reborn:vitals depuis ShinobiCore, ~5×/s) :
        // vie/chakra du joueur local poussés indépendamment du tablist (2 s) pour un
        // HUD réellement live. Alimente VitalsFeed, lu en priorité par VitalsHud.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.runtime.VitalsPayload.ID, fr.reborn.hud.runtime.VitalsPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.runtime.VitalsPayload.ID,
            (payload, context) -> context.client().execute(() -> {
                fr.reborn.hud.runtime.VitalsFeed.update(payload.hp(), payload.maxHp(), payload.chakra(), payload.maxChakra());
                fr.reborn.hud.runtime.VitalsFeed.satiete(payload.ext());
            }));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.runtime.VitalsFeed.clear());

        // Boutique de tenues (canal reborn:shop, bidirectionnel avec ShinobiCore).
        // S2C : état {ryo,price,owned,appearance,toast} → ShopData ; C2S : open/buy/equip
        // envoyés par ShopScreen. Le mod ne fait qu'afficher ; ShinobiCore est autoritaire.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.menu.shop.ShopPayload.ID, fr.reborn.hud.menu.shop.ShopPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(
            fr.reborn.hud.menu.shop.ShopPayload.ID, fr.reborn.hud.menu.shop.ShopPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.menu.shop.ShopPayload.ID,
            (payload, context) -> context.client().execute(
                () -> fr.reborn.hud.menu.shop.ShopData.update(payload.content())));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.menu.shop.ShopData.clear());

        // Course chakraïque (« Naruto run ») : canal reborn:run, BIDIRECTIONNEL avec
        // ShinobiAbilities. C2S = l'état demandé par la touche ; S2C = l'état
        // autoritaire du plugin, qui coupe le mode client quand la course est
        // interrompue serveur (coup reçu + cooldown, chakra épuisé, KO) ou refusée.
        // Le mouvement client, lui, marche sans le serveur (solo / build).
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(
            fr.reborn.hud.animation.NarutoRunPayload.ID,
            fr.reborn.hud.animation.NarutoRunPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.animation.NarutoRunPayload.ID,
            fr.reborn.hud.animation.NarutoRunPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.animation.NarutoRunPayload.ID,
            (payload, context) -> context.client().execute(
                () -> fr.reborn.hud.animation.NarutoRun.INSTANCE.setActive(payload.active())));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.animation.NarutoRun.INSTANCE.reset());
        // Trois allures (14/10) : marche par défaut, trot (sprint maintenu), sprint (double appui) — canal reborn:allure.
        fr.reborn.hud.allure.AllureClient.init();
        // Saut chargé (lot 5, étape A) : la jauge de charge près du réticule, seule (plus rien dans le monde depuis le 20/12).
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "saut"),
            (ctx, tickCounter) -> fr.reborn.hud.combat.SautHud.render(ctx));

        // Synchro des démarches ENTRE JOUEURS (canal reborn:anim, bidirectionnel avec
        // ShinobiAbilities). C2S : {uuid,state,walk} quand notre état change (+ heartbeat).
        // S2C : le relais rediffuse l'état des joueurs proches → on anime leurs avatars.
        // Les états observables (marche/course/saut) jouent même sans le plugin.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(
            fr.reborn.hud.animation.AnimSyncPayload.ID, fr.reborn.hud.animation.AnimSyncPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.animation.AnimSyncPayload.ID, fr.reborn.hud.animation.AnimSyncPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.animation.AnimSyncPayload.ID,
            (payload, context) -> context.client().execute(() ->
                fr.reborn.hud.animation.MovementAnimations.INSTANCE.onRemoteState(
                    payload.uuid(), payload.state(), payload.walk())));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.animation.MovementAnimations.INSTANCE.clearRemote());

        // Sélection / création de personnage (canal reborn:character, bidirectionnel
        // avec ShinobiCore). S2C : roster du joueur ({slotLimit, characters[],
        // candidature}) → ouvre l'écran de sélection Reborn. C2S : select:<id> /
        // create / create\n<...> / open (envoyés par les écrans). Le mod ne fait
        // que l'UI ; ShinobiCore est autoritaire (setActive, création, limites).
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.menu.character.CharacterPayload.ID,
            fr.reborn.hud.menu.character.CharacterPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(
            fr.reborn.hud.menu.character.CharacterPayload.ID,
            fr.reborn.hud.menu.character.CharacterPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.menu.character.CharacterPayload.ID,
            (payload, context) -> context.client().execute(() -> {
                net.minecraft.client.Minecraft mc = context.client();
                String content = payload.content();
                // Confirmation serveur « selected » : le perso a bien été appliqué
                // (setActive OK). On ferme l'écran de sélection/chargement → le joueur
                // entre en jeu. Pilote la fermeture par le SERVEUR (fin d'application)
                // plutôt que par un simple minuteur, évitant de lâcher un joueur
                // NON sélectionné dans le monde si l'application échoue.
                if (content != null && content.strip().equals("selected")) {
                    if (isCharacterScreen(mc.gui.screen())) mc.setScreenAndShow(null);
                    return;
                }
                // Refus de création par le serveur (« create-refus\n<étape>\n<message> », lot J) : l'écran de création
                // annule sa sortie et rouvre l'étape fautive ; ailleurs, le message de chat du serveur suffit.
                if (content != null && content.startsWith("create-refus\n")) {
                    String[] r = content.split("\n", 3);
                    if (mc.gui.screen() instanceof fr.reborn.hud.menu.character.perso.PersoCreationScreen pc) {
                        pc.refusServeur(r.length > 1 ? r[1] : "", r.length > 2 ? r[2] : "");
                    }
                    return;
                }
                fr.reborn.hud.menu.character.CharacterData.update(content);
                if (mc.player == null) return;
                // Le serveur n'envoie ce roster QUE pendant la sélection → le joueur
                // DOIT choisir avant de jouer. On (r)ouvre l'écran s'il n'y est pas
                // déjà (bat la course « un autre écran était ouvert quand le roster
                // est arrivé » qui laissait le joueur bloqué sans menu).
                if (!isCharacterScreen(mc.gui.screen())) {
                    mc.setScreenAndShow(fr.reborn.hud.menu.character.CharacterScreens.select(mc));
                }
            }));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.menu.character.CharacterData.clear());

        // Test de la feuille (canal reborn:tirage, S2C) : ShinobiCore a tiré la
        // nature (autoritaire, pondérée par le clan) et l'a attribuée → ouvre le
        // popup client avec le VRAI résultat. Contenu = "<NATURE>|<clan>[|<AUTRES>]" (AUTRES = natures déjà éveillées).
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.menu.tirage.TiragePayload.ID, fr.reborn.hud.menu.tirage.TiragePayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(
            fr.reborn.hud.menu.tirage.TiragePayload.ID, fr.reborn.hud.menu.tirage.TiragePayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.menu.tirage.TiragePayload.ID,
            (payload, context) -> context.client().execute(() -> {
                net.minecraft.client.Minecraft mc = context.client();
                if (mc.player == null) return;
                String[] parts = payload.content().split("\\|", 2);
                String head = parts.length > 0 ? parts[0] : "";
                String clan = parts.length > 1 && !parts[1].isBlank() ? parts[1] : null;
                if (head.equalsIgnoreCase("confirm")) {
                    // Item/commande : popup de confirmation avant le test.
                    mc.setScreenAndShow(fr.reborn.hud.menu.tirage.TirageScreen.confirm(clan));
                } else if (head.equalsIgnoreCase("deny")) {
                    // Refus serveur après confirmation (devenu inéligible) → ferme.
                    if (mc.gui.screen() instanceof fr.reborn.hud.menu.tirage.TirageScreen ts && ts.isAwaiting()) {
                        mc.setScreenAndShow(null);
                    }
                } else {
                    String nature = !head.isBlank() ? head : "KATON";
                    if (mc.gui.screen() instanceof fr.reborn.hud.menu.tirage.TirageScreen ts && ts.isAwaiting()) {
                        // Test déjà en cours (post-Confirmer) : on injecte la nature
                        // dans l'écran existant → aucun aller-retour caméra.
                        ts.applyServerResult(nature, parts.length > 1 ? parts[1] : null);   // « clan|AUTRES »
                    } else {
                        mc.setScreenAndShow(new fr.reborn.hud.menu.tirage.TirageScreen(nature, clan));
                    }
                }
            }));

        // Sacoche RP (canal reborn:inventory, bidirectionnel) : ShinobiCore pousse
        // le sac du perso ACTIF (S2C JSON = bag + cases + cosmétiques équipés) ;
        // le client renvoie les actions (equip/use/drop) en C2S. Data-driven, lié
        // au personnage → changer de perso repousse un sac différent.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.menu.inventory.InventoryPayload.ID, fr.reborn.hud.menu.inventory.InventoryPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(
            fr.reborn.hud.menu.inventory.InventoryPayload.ID, fr.reborn.hud.menu.inventory.InventoryPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.menu.inventory.InventoryPayload.ID,
            (payload, context) -> context.client().execute(() -> {
                net.minecraft.client.Minecraft mc = context.client();
                if (mc.player == null) return;
                fr.reborn.hud.menu.inventory.InventoryData.update(payload.content());
                // Rafraîchit l'écran ouvert EN PLACE (préserve filtre/onglet/recherche,
                // évite le flash de catégorie) ; sinon ouvre le sac.
                if (mc.gui.screen() instanceof fr.reborn.hud.menu.inventory.InventoryScreen inv) {
                    inv.refresh();
                } else if (mc.gui.screen() == null && fr.reborn.hud.menu.inventory.InventoryData.get().ouvrir()) {
                    // « ouvrir » = touche E / commande ; un don, un ramassage ou une action ne rouvrent rien.
                    mc.setScreenAndShow(new fr.reborn.hud.menu.inventory.InventoryScreen());
                }
            }));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.menu.inventory.InventoryData.clear());

        // Fiche shinobi (canal reborn:stats, bidirectionnel) : ShinobiCore pousse les
        // six stats + leviers + techniques du perso ACTIF ; le client renvoie
        // open / alloc:… / respec. open=true → ouvre l'écran ; sinon rafraîchit en place.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.menu.stats.StatsPayload.ID, fr.reborn.hud.menu.stats.StatsPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(
            fr.reborn.hud.menu.stats.StatsPayload.ID, fr.reborn.hud.menu.stats.StatsPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.menu.stats.StatsPayload.ID,
            (payload, context) -> context.client().execute(() -> {
                net.minecraft.client.Minecraft mc = context.client();
                if (mc.player == null) return;
                boolean open = fr.reborn.hud.menu.stats.StatsData.update(payload.content());
                fr.reborn.hud.menu.fiche.FicheData.update(payload.content());
                if (mc.gui.screen() instanceof fr.reborn.hud.menu.fiche.FicheScreen st) {
                    st.refresh();
                } else if (fr.reborn.hud.menu.esc.EscTokonoma.consumeSilentStatsRequest()) {
                    // réponse à la demande d'identité du menu Échap : ne pas ouvrir la fiche
                } else if (open && mc.gui.screen() == null) {
                    mc.setScreenAndShow(new fr.reborn.hud.menu.fiche.FicheScreen());
                }
            }));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> {
                fr.reborn.hud.menu.stats.StatsData.clear();
                fr.reborn.hud.menu.fiche.FicheData.clear();
            });

        // Carte du monde (canal reborn:map, bidirectionnel) : ShinobiCore pousse la carte
        // du monde courant + ses lieux ; le client renvoie open / tp:<id> (staff).
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.map.MapPayload.ID, fr.reborn.hud.map.MapPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(
            fr.reborn.hud.map.MapPayload.ID, fr.reborn.hud.map.MapPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.map.MapPayload.ID,
            (payload, context) -> context.client().execute(() -> {
                net.minecraft.client.Minecraft mc = context.client();
                if (mc.player == null) return;
                boolean open = fr.reborn.hud.map.MapData.update(payload.content());
                if (mc.gui.screen() instanceof fr.reborn.hud.map.WorldMapScreen m) {
                    m.refresh();
                } else if (open && mc.gui.screen() == null) {
                    mc.setScreenAndShow(new fr.reborn.hud.map.WorldMapScreen());
                }
            }));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.map.MapData.clear());

        // Diffusion des apparences RP (canal reborn:skins, S2C) : ShinobiCore pousse
        // <uuid>\n<serialize()> pour chaque joueur actif → chacun voit le skin composé
        // des autres. Apparence vide = retrait de l'override.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.skin.SkinPayload.ID, fr.reborn.hud.skin.SkinPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.skin.SkinPayload.ID,
            (payload, context) -> context.client().execute(() ->
                fr.reborn.hud.skin.RebornSkins.applyBroadcast(payload.content())));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.skin.RebornSkins.clearAll());

        // Diffusion des cosmétiques équipés (canal reborn:cosmetics, S2C) : ShinobiCore
        // pousse <uuid>\n<json slot->{mat,model}> pour chaque joueur → chacun voit les
        // modèles 3D portés par les autres (reborn:inventory ne porte que le sac local).
        // Corps vide = retrait. Le CosmeticFeatureRenderer lit ce store pour les avatars
        // distants, et InventoryData (autoritaire local) pour le joueur local.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.cosmetic.CosmeticsPayload.ID, fr.reborn.hud.cosmetic.CosmeticsPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.cosmetic.CosmeticsPayload.ID,
            (payload, context) -> context.client().execute(
                () -> fr.reborn.hud.cosmetic.RemoteCosmetics.apply(payload.content())));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.cosmetic.RemoteCosmetics.clearAll());
        fr.reborn.hud.cosmetic.PlacementsServeur.init();   // placements par défaut réglés par le staff (reborn:placements)

        // Voix Reborn (PlasmoVoice) : addon client (radio, réglages Reborn de Plasmo Voice : icônes au-dessus des têtes
        // masquées, cercle de portée aux couleurs du micro) ; qui parle, portée et micro sont relus à chaque tick par
        // VoiceState (touches). Se désactive proprement si PlasmoVoice n'est pas dans le modpack.
        try {
            su.plo.voice.api.client.PlasmoVoiceClient.getAddonsLoader()
                .load(new fr.reborn.hud.voice.RebornVoiceAddon());
            LOGGER.info("addon voix Reborn enregistré (PlasmoVoice)");
        } catch (Throwable t) {
            LOGGER.warn("PlasmoVoice absent — indicateur voix désactivé ({})", t.toString());
        }

        // Indicateur de frappe (canal reborn:typing, bidirectionnel avec ShinobiCore).
        // C2S : "1"/"0" quand le joueur ouvre/ferme le chat. S2C : liste des joueurs
        // proches en train d'écrire → 3 points au-dessus de leur tête.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(
            fr.reborn.hud.chat.TypingPayload.ID, fr.reborn.hud.chat.TypingPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.chat.TypingPayload.ID, fr.reborn.hud.chat.TypingPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.chat.TypingPayload.ID,
            (payload, context) -> context.client().execute(
                () -> fr.reborn.hud.chat.TypingState.update(payload.content())));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.chat.TypingState.clear());

        // Bulle au-dessus des têtes : voix (3 barres, si PlasmoVoice présent) ou
        // frappe chat (3 points). Toujours enregistré ; la partie voix no-op sans PV.
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "head-bubbles"),
            (ctx, tickCounter) -> fr.reborn.hud.voice.SpeechBubbles.render(ctx));

        // Nametags RP au-dessus des têtes (remplacent le pseudo MC, masqué serveur) :
        // « Prénom [Clan] » si le joueur est connu / « Inconnu » sinon, au REGARD (puis
        // maintien 2,5 s et fondu). Rendu 2D projeté sur la tête rendue, data = roster reborn:tablist.
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "nametags"),
            (ctx, tickCounter) -> fr.reborn.hud.nametag.Nametags.render(ctx));
        fr.reborn.hud.anchor.TeteAncre.init();   // ancre de tête rendue (nametags, bulles, /me) + croix -Dreborn.teteAncreDebug
        fr.reborn.hud.nametag.CalqueTete.init();   // pile au-dessus de la tête (nametag, bulle, /me, staff) + banc REBORN_NAMETAG_DEBUG

        // /me au-dessus de la tête (canal reborn:me, S → C) : le type est enregistré dès l'init du client, sinon le
        // canal n'est pas annoncé au serveur (getListeningPluginChannels) et il garde sa bulle TextDisplay.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.chat.MePayload.ID, fr.reborn.hud.chat.MePayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.chat.MePayload.ID,
            (payload, context) -> context.client().execute(
                () -> fr.reborn.hud.voice.MeBulles.recevoir(payload.json())));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.voice.MeBulles.vider());
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "me-bulles"),
            (ctx, tickCounter) -> fr.reborn.hud.voice.MeBulles.render(ctx));

        // Menu Échap : coupe l'ambiance et joue la fermeture quand on le quitte.
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(
            fr.reborn.hud.menu.esc.EscTokonoma::tick);

        // Envoie l'état de frappe au serveur quand on ouvre/ferme le chat (C2S).
        final boolean[] wasChatOpen = {false};
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean open = client.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen;
            if (open != wasChatOpen[0]) {
                wasChatOpen[0] = open;
                fr.reborn.hud.chat.TypingState.sendTyping(open);
            }
        });

        // Bandes noires cinéma (immersion) — toggle touche F1 (remplace le
        // « masquer l'ATH » vanilla, cf KeyboardCinemaMixin).
        fr.reborn.hud.immersion.CinemaBars.INSTANCE.registerClient();

        // Preview auto après capture d'écran.
        fr.reborn.hud.screenshot.CapturePreview.INSTANCE.registerClient();

        // Désactive le narrateur Minecraft (demande user) — une fois, quand les
        // options sont prêtes.
        final boolean[] narratorDone = {false};
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (narratorDone[0] || client.options == null) return;
            narratorDone[0] = true;
            if (client.options.narrator().get() != net.minecraft.client.NarratorStatus.OFF) {
                client.options.narrator().set(net.minecraft.client.NarratorStatus.OFF);
                client.options.save();
                LOGGER.info("narrateur Minecraft désactivé");
            }
        });

        // SPLASH → MENU : SEULEMENT une touche clavier sur le TitleScreen fait
        // passer l'ecran d'accroche au menu (pas la souris — demande user : le
        // clic ne doit PAS fermer le splash). On passe par le Screen API Fabric
        // parce qu'un Mixin sur TitleScreen ne peut pas hooker keyPressed (herite
        // de Screen, non redeclare par TitleScreen).
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register(
            (client, screen, scaledW, scaledH) -> {
                if (!(screen instanceof net.minecraft.client.gui.screens.TitleScreen)) return;
                net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents
                    .afterKeyPress(screen)
                    .register((scr, keyEvent) ->
                        fr.reborn.hud.menu.MainMenuFlow.advanceFromSplash());
            });

        // Combat taïjutsu (canal reborn:combat, S2C depuis ShinobiCombat).
        // HIT → damage indicator + cumul combo ; STAMINA → anneau curseur.
        // Purement visuel ; le serveur reste autoritaire.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.combat.CombatPayload.ID, fr.reborn.hud.combat.CombatPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.combat.CombatPayload.ID,
            (payload, context) -> context.client().execute(() -> {
                long now = System.currentTimeMillis();
                if (payload.msgType() == fr.reborn.hud.combat.CombatPayload.TYPE_HIT) {
                    fr.reborn.hud.combat.CombatState.INSTANCE.onHit(
                        payload.victimEntityId(), payload.damage(), now);
                } else if (payload.msgType() == fr.reborn.hud.combat.CombatPayload.TYPE_STAMINA) {
                    fr.reborn.hud.combat.CombatState.INSTANCE.onStamina(
                        payload.staminaCurrent(), payload.staminaMax(), now);
                } else if (payload.msgType() == fr.reborn.hud.combat.CombatPayload.TYPE_ANIM) {
                    int eid = payload.victimEntityId();     // = attackerEntityId pour TYPE_ANIM
                    int animId = payload.animId();
                    // Garde (5/6) du joueur LOCAL : déjà jouée par CombatInput → on ignore
                    // le broadcast pour soi (anti-double). Les coups (1-4) sur soi, eux, viennent
                    // du serveur (pas de trigger local M1).
                    net.minecraft.client.player.LocalPlayer lp = context.client().player;
                    // Sur SOI : garde (5/6) ET coups (1-4) à mains nues sont déjà joués
                    // localement par CombatInput → on ignore le broadcast (anti-double).
                    boolean self = lp != null && eid == lp.getId();
                    boolean skipSelf = self && (animId >= 5 || lp.getMainHandItem().isEmpty());
                    if (!skipSelf) fr.reborn.hud.combat.CombatAnimations.INSTANCE.playByEntityId(eid, animId);
                } else if (payload.msgType() == fr.reborn.hud.combat.CombatPayload.TYPE_COOLDOWN_RESET) {
                    // Commande staff /resetcd : le serveur nous dit de vider nos CD client.
                    fr.reborn.hud.combat.CooldownState.INSTANCE.clear();
                    fr.reborn.hud.combat.CombatInput.INSTANCE.clearDashCd();
                } else if (payload.msgType() == fr.reborn.hud.combat.CombatPayload.TYPE_PARRY) {
                    // Parade timée : flash HUD (rôle dans animId : 0=paré / 1=fait parer).
                    // Le son de deflect est joué serveur-side à la position (audible à portée mêlée).
                    fr.reborn.hud.combat.CombatState.INSTANCE.onParry(payload.animId(), now);
                } else if (payload.msgType() == fr.reborn.hud.combat.CombatPayload.TYPE_SAUT
                        || payload.msgType() == fr.reborn.hud.combat.CombatPayload.TYPE_SAUT_REGLES) {
                    // Saut chargé (lot 5) : GO / NON du serveur, ou ses réglages à la connexion.
                    fr.reborn.hud.combat.ChakraJump.INSTANCE.recevoir(payload.msgType(), payload.corps());
                } else if (payload.msgType() == fr.reborn.hud.combat.CombatPayload.TYPE_LOOK_DOWN) {
                    // Commande /lookdown : en vue épaule le regard est asservi à l'orbite
                    // caméra (le pitch de l'entité posé par le téléport est ignoré) → on
                    // incline la caméra plein bas ici. Sans effet en 1ère perso / vanilla.
                    fr.reborn.hud.camera.RebornCamera.INSTANCE.lookDown();
                }
            }));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.combat.CombatState.INSTANCE.clear());

        // Emotes Reborn (canal reborn:emote, S2C depuis ShinobiCore). Le serveur
        // ordonne aux clients proches de jouer une emote EmoteCraft NOMMÉE sur
        // l'avatar d'un joueur (nom vide = arrêt), comme reborn:combat/TYPE_ANIM pour
        // les coups. Le rendu passe par l'API cliente EmoteCraft ({@link EmoteAnimations})
        // en réutilisant les emotes déjà chargées — aucune animation n'est bundlée.
        // No-op propre si EmoteCraft est absent du modpack.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.emote.EmotePayload.ID, fr.reborn.hud.emote.EmotePayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.emote.EmotePayload.ID,
            (payload, context) -> context.client().execute(
                () -> fr.reborn.hud.emote.EmoteAnimations.INSTANCE.playByEntityId(
                    payload.entityId(), payload.key())));

        // Distribution des emotes SERVEUR (canal reborn:emotepack, bidirectionnel) : les
        // emotes déposées par les devs dans plugins/ShinobiCore/emotes/ sont poussées à
        // CHAQUE client → visibles par tous, sans MAJ du mod ni serveur Fabric. À la
        // connexion, le client demande le pack (belt-and-suspenders avec le push serveur).
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(
            fr.reborn.hud.emote.EmotePackPayload.ID, fr.reborn.hud.emote.EmotePackPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.emote.EmotePackPayload.ID, fr.reborn.hud.emote.EmotePackPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.emote.EmotePackPayload.ID,
            (payload, context) -> context.client().execute(
                () -> fr.reborn.hud.emote.EmoteAnimations.INSTANCE.registerChunk(
                    payload.name(), payload.idx(), payload.total(), payload.data())));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register(
            (handler, sender, client) -> {
                if (net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(
                        fr.reborn.hud.emote.EmotePackPayload.ID)) {
                    net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                        fr.reborn.hud.emote.EmotePackPayload.request());
                }
            });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.emote.EmoteAnimations.INSTANCE.clearCustom());

        // Distribution des ASSETS DU CREATOR (canal reborn:creatorpack, bidirectionnel) :
        // tenues/cheveux/yeux… déposés par les devs dans plugins/ShinobiCore/creator-assets/
        // sont poussés à chaque client → visibles dans le character creator SANS MAJ du mod.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(
            fr.reborn.hud.skin.CreatorPackPayload.ID, fr.reborn.hud.skin.CreatorPackPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.skin.CreatorPackPayload.ID, fr.reborn.hud.skin.CreatorPackPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.skin.CreatorPackPayload.ID,
            (payload, context) -> context.client().execute(
                () -> fr.reborn.hud.skin.CreatorAssets.INSTANCE.registerChunk(
                    payload.name(), payload.idx(), payload.total(), payload.data())));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register(
            (handler, sender, client) -> {
                if (net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(
                        fr.reborn.hud.skin.CreatorPackPayload.ID)) {
                    net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                        fr.reborn.hud.skin.CreatorPackPayload.request());
                }
            });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.skin.CreatorAssets.INSTANCE.clear());

        // Input de garde M2 (C2S reborn:combatin) — ShinobiCombat applique la réduction
        // + rediffuse l'anim. Inerte via canSend si le plugin est absent.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(
            fr.reborn.hud.combat.CombatInputPayload.ID, fr.reborn.hud.combat.CombatInputPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.combat.CombatInput.INSTANCE.reset());
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.combat.ChakraJump.INSTANCE.oublierServeur());
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "combat"),
            (ctx, tickCounter) -> fr.reborn.hud.combat.CombatHud.render(ctx));
        // Barre d'endurance de combat — élément HUD DÉPLAÇABLE (éditeur de HUD : Échap → Interface).
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "combat-endurance"),
            (ctx, tickCounter) -> {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                if (mc.player == null || mc.options == null || mc.gui.hud.isHidden() || mc.gui.screen() != null) return;
                fr.reborn.hud.element.HudElementState st;
                try { st = config().stateOf(fr.reborn.hud.element.HudElement.COMBAT_ENDURANCE); }
                catch (RuntimeException e) { return; }
                if (!st.visible()) return;
                int w = mc.getWindow().getGuiScaledWidth();
                int h = mc.getWindow().getGuiScaledHeight();
                fr.reborn.hud.element.HudElementBounds b = fr.reborn.hud.element.HudElementBounds.currentFor(
                    fr.reborn.hud.element.HudElement.COMBAT_ENDURANCE, st, w, h);
                fr.reborn.hud.combat.CombatHud.renderEnduranceBar(ctx, b.x(), b.y(), st.scale());
            });
        // HUD de cooldowns (dash, sauts…) — élément déplaçable (éditeur de HUD : Échap → Interface).
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "cooldowns"),
            (ctx, tickCounter) -> {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                if (mc.player == null || mc.options == null || mc.gui.hud.isHidden() || mc.gui.screen() != null) return;
                fr.reborn.hud.element.HudElementState st;
                try { st = config().stateOf(fr.reborn.hud.element.HudElement.COOLDOWNS); }
                catch (RuntimeException e) { return; }
                if (!st.visible()) return;
                int w = mc.getWindow().getGuiScaledWidth();
                int h = mc.getWindow().getGuiScaledHeight();
                fr.reborn.hud.element.HudElementBounds b = fr.reborn.hud.element.HudElementBounds.currentFor(
                    fr.reborn.hud.element.HudElement.COOLDOWNS, st, w, h);
                fr.reborn.hud.combat.CooldownHud.render(ctx, b.x(), b.y(), st.scale());
            });

        // Byakugan (lot 5, étape B, refait le 09/11) : touche O, canal reborn:dojutsu (ShinobiCore), monde pâle et froid
        // cerné de l'encre blanche de Ketto (filtre reborn-hud:byakugan), personnes en cyan (ChakraNetworkLayer, mixins
        // LivingEntityRenderer*Byakugan), liseré derrière les murs, fondu 0,35 / 0,27 s, yeux pâles des porteurs proches.
        fr.reborn.hud.byakugan.ByakuganClient.init();
        // Mudras au clavier (14/11) : barre des douze signes sur U, rangée des chiffres, canal reborn:mudra (ShinobiCore
        // mudra/) ; portes scellées et apprentissage côté serveur. Sans règles du serveur, la touche ne fait rien.
        fr.reborn.hud.mudra.MudraClient.init();
        // Ancien canal reborn:byakugan (ShinobiSense, S2C {actif, portée}) : toujours écouté, pour que ShinobiSense voie le
        // mod et ne pose ni armure de chakra ni barre de boss ; suivi seulement si ShinobiCore ne parle pas reborn:dojutsu.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.byakugan.ByakuganPayload.ID, fr.reborn.hud.byakugan.ByakuganPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.byakugan.ByakuganPayload.ID,
            (payload, context) -> context.client().execute(
                () -> fr.reborn.hud.byakugan.ByakuganClient.ancienCanal(payload.active(), payload.range())));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(
            client -> { fr.reborn.hud.effets.FiltresEcran.tick(); fr.reborn.hud.meteo.MeteoClient.tick(); });

        // Météo (canal reborn:meteo depuis ShinobiCore, commande /meteo) : S2C {type, intensité}.
        // Pluie, tempête de sable, brume : brouillard en distance (FogRendererMeteoMixin) + filtre plein écran
        // reborn-hud:meteo animé par une texture de paramètres (MeteoClient) + ambiance sonore.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.meteo.MeteoPayload.ID, fr.reborn.hud.meteo.MeteoPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.meteo.MeteoPayload.ID,
            (payload, context) -> context.client().execute(
                () -> fr.reborn.hud.meteo.MeteoClient.update(payload.meteo(), payload.intensity())));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.meteo.MeteoClient.clear());
        fr.reborn.hud.meteo.MeteoDebug.init();

        // Créatures (canal reborn:creatures depuis ShinobiCreatures) : le corps d'un animal du jeu remplacé par un modèle du
        // pack de ressources (mixins *Creature*). Bancs REBORN_CREATURES_DEBUG et REBORN_CREATURES=banc.
        fr.reborn.hud.creature.CreaturesClient.init();
        fr.reborn.hud.creature.CreaturesDebug.init();

        // Reborn Light (mod à part, facultatif) : voile du soleil selon notre météo, page « Lumière » des Paramètres.
        // Inscrit après la météo : il lit son intensité du tick. Inerte sans lui (docs/technique/LUMIERE.md).
        fr.reborn.hud.lumiere.LumiereLien.init();

        // Marche sur l'eau (canal reborn:eau depuis ShinobiAbilities, 15/10) : surface solide pour le joueur local quand
        // le serveur le permet, petites flaques à chaque pas vues de tous (eau/Ondes, eau/EauRendu).
        fr.reborn.hud.eau.MarcheEauClient.init();

        // KO / ATA (canaux reborn:ko + reborn:ko_event depuis ShinobiCore KoHudSync, lot KO-6) : filtre de douleur
        // reborn-hud:ko (prioritaire), affichage dans la DA Reborn à la place des titres / barres vanilla, sons.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.ko.KoPayload.ID, fr.reborn.hud.ko.KoPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(
            fr.reborn.hud.ko.KoEventPayload.ID, fr.reborn.hud.ko.KoEventPayload.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.ko.KoPayload.ID,
            (payload, context) -> context.client().execute(() -> fr.reborn.hud.ko.KoClient.update(payload)));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            fr.reborn.hud.ko.KoEventPayload.ID,
            (payload, context) -> context.client().execute(() -> fr.reborn.hud.ko.KoClient.event(payload.kind())));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.ko.KoClient.clear());
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "ko"),
            (ctx, tickCounter) -> fr.reborn.hud.ko.KoHud.render(ctx));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(
            client -> fr.reborn.hud.ko.KoClient.tick());
        fr.reborn.hud.ko.KoDebug.init();
        // KO-5 : QTE « Volonté » (canal reborn:volonte), par-dessus le HUD du KO.
        fr.reborn.hud.ko.VolonteHud.init();
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "volonte"),
            (ctx, tickCounter) -> fr.reborn.hud.ko.VolonteHud.render(ctx));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.ko.VolonteHud.clear());
        // Micro « à terre » (31/10) : le micro seul, vert (chuchoté), à sa place quand le KO masque les vitals.
        fr.reborn.hud.ko.MicroATerreHud.init();
        // KO-7 : corps (menu d'interaction) + scène de mort (canal reborn:corps).
        fr.reborn.hud.ko.CorpsClient.init();
        fr.reborn.hud.yeux.YeuxClient.init();
        // Duel consenti (canal reborn:duel, ShinobiCore DuelService) : invitation, bandeau, compte à rebours, fin.
        fr.reborn.hud.duel.DuelClient.init();
        fr.reborn.hud.duel.DuelDebug.init();
        // Radio en escouades (14/10, canal reborn:radio, ShinobiRadio) : élément HUD « Escouade » (éditeur de HUD),
        // invitation (Entrée / Retour), écran N ; le son radio passe par l'addon Plasmo Voice (voice/RadioVoix).
        fr.reborn.hud.radio.RadioClient.init();
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "escouade"),
            (ctx, tickCounter) -> fr.reborn.hud.radio.RadioHud.render(ctx));
        fr.reborn.hud.radio.RadioDebug.init();
        // Faction et sections (16/10, canal reborn:faction, ShinobiCore FactionCanal) : volet J, invitation (Entrée /
        // Retour), « Inviter dans … » du menu R, outil staff du Poste de garde ; banc REBORN_FACTION_DEBUG.
        fr.reborn.hud.faction.FactionClient.init();
        // Cloche du village et volières (16/10, canal reborn:communication, ShinobiCore CommCanal) : menu R sur la cloche
        // et le perchoir, écrans centrés, bande du haut ; bancs REBORN_CLOCHE_DEBUG / REBORN_VOLIERE_DEBUG.
        fr.reborn.hud.communication.CommClient.init();
        // Nourriture (14/10) : canaux reborn:nourriture (préparer, manger, tendre, plat en main) et reborn:modifs
        // (effets) ; ligne + filet au-dessus de la barre d'action, offre « F prendre · Retour refuser ».
        fr.reborn.hud.nourriture.NourritureClient.init();
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "nourriture"),
            (ctx, tickCounter) -> fr.reborn.hud.nourriture.NourritureHud.render(ctx));
        fr.reborn.hud.nourriture.NourritureDebug.init();
        fr.reborn.hud.boussole.HudQuatreDebug.init();
        // Monnaie et banque (15/10) : canaux reborn:monnaie (bourse, « Combien ? », fouille d'un corps) et reborn:banque
        // (guichet) ; montant de la bourse en or sur la case (mixin ItemCountBourseMixin) ; filet « Fouille de… ».
        fr.reborn.hud.monnaie.MonnaieClient.init();
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "fouille"),
            (ctx, tickCounter) -> fr.reborn.hud.monnaie.FouilleHud.render(ctx));
        fr.reborn.hud.monnaie.MonnaieDebug.init();
        // Boutiques-lieux (15/10) : canal reborn:boutique (tailleur avec caméra d'essayage dans le monde, bazar) ; banc
        // REBORN_BOUTIQUE_DEBUG.
        fr.reborn.hud.boutique.BoutiqueClient.init();
        fr.reborn.hud.boutique.BoutiqueDebug.init();
        // Inventaire du 13/10 : notifications en bas à droite + état de charge (canal reborn:notif), ramassage volontaire
        // (touche F quand un objet est visé), aura de rareté au sol, indicateur de surcharge (sous les vitals).
        fr.reborn.hud.notif.NotifClient.init();
        // États du joueur tenus par le serveur (reborn:etat, ETATS_JOUEUR §7.2) : blocages en avance (saut, coup, menu R…).
        fr.reborn.hud.etat.EtatClient.init();
        fr.reborn.hud.sol.RamasserClient.init();
        fr.reborn.hud.sol.AuraSol.init();
        // Halo de méditation (18/10) : disque de lumière au sol + lueurs qui montent, vu de tous (reborn:meditation).
        fr.reborn.hud.meditation.MeditationClient.init();
        // Les huit techniques du personnage (24/12) : canal reborn:techniques, barre imposée en combat, rangée de la fiche.
        fr.reborn.hud.technique.TechniquesClient.init();
        // Reborn Combat (styles d'armes, mod à part) : qui commande, une seule jauge, un seul coup par clic. Inerte sans lui.
        fr.reborn.hud.armes.ArmesRegles.init();
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "ramasser"),
            (ctx, tickCounter) -> fr.reborn.hud.sol.RamasserClient.render(ctx));
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "notifs"),
            (ctx, tickCounter) -> fr.reborn.hud.notif.NotifHud.render(ctx));
        // Colonne bas-droite (lot 2, éléments QUI_PARLE et RAPPELS de l'éditeur) : qui parle au-dessus des notifications,
        // rappels de touches dessous ; avant staff-effets (l'écran noir du staff les couvre, comme les notifications).
        fr.reborn.hud.voice.QuiParleHud.init();
        fr.reborn.hud.keybind.RappelsTouches.init();
        // (recharge de chakra : RechargeClient.init() à rebrancher à la reprise de l étape 1, hors 0.4.210)
        fr.reborn.hud.audit.InventaireDebug.init();
        fr.reborn.hud.cosmetic.TeintureDebug.init();   // banc de la teinture du bandeau (REBORN_TEINTURE_DEBUG, dev)
        fr.reborn.hud.cosmetic.PlacementDebug.init();  // banc de l'outil de placement (REBORN_PLACEMENT_DEBUG=<fichier>, dev)
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.ko.CorpsClient.clear());
        // Concentration du chakra (ShinobiAbilities, canal reborn:parchemin {"t":"conc"}) : plaque au-dessus de la barre d'action.
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "concentration"),
            (ctx, tickCounter) -> fr.reborn.hud.parchemin.ConcentrationHud.render(ctx));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler, client) -> fr.reborn.hud.parchemin.ConcentrationHud.clear());

        // Poste de garde (panel staff, canal reborn:staff, touche F7 ou /garde) : alertes, fiche joueur, casier,
        // sanctions au sceau, chat staff, journal, commandes. Le serveur (ShinobiCore StaffPanel) décide de tout.
        fr.reborn.hud.staff.StaffClient.init();
        fr.reborn.hud.staff.MondePlaques.init();   // outil « Plaques » : repères dans le monde (lot 4, étape B)
        // Texte au centre (lot 2, étape 2c : narration du staff à l'étape 2d, lecture des plaques au lot 4) : couche posée
        // juste après staff-effets (au-dessus de l'écran noir), donc après StaffClient.init ; viseur et titre vanilla masqués
        // pendant l'affichage.
        fr.reborn.hud.recit.RecitHud.init();
        // Curseur et menu d'interaction (moteur de la Concentration) : au-dessus du texte au centre et du duel.
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.attachElementAfter(
            fr.reborn.hud.recit.RecitHud.ID,
            net.minecraft.resources.Identifier.fromNamespaceAndPath("reborn-hud", "interaction"),
            (ctx, tickCounter) -> fr.reborn.hud.interaction.InteractionMode.INSTANCE.extractRenderState(ctx));
        // Mode Concentration (lot 4, étape A) : touche Y, effet d'écran, contour au survol, rappels ; banc REBORN_LOT4_DEBUG.
        fr.reborn.hud.concentration.ModeConcentration.init();
        fr.reborn.hud.audit.Lot4Debug.init();
        fr.reborn.hud.audit.Lot4bDebug.init();   // banc de l'étape B (REBORN_LOT4_DEBUG=b, dev)
        fr.reborn.hud.audit.Lot4v5Debug.init();  // banc du retrait de R, migration 5 (REBORN_LOT4_DEBUG=v5, dev)
        fr.reborn.hud.audit.Lot4c6Debug.init();  // banc de la couleur du halo, planche c6 (REBORN_LOT4_DEBUG=c6, dev)
        fr.reborn.hud.audit.Lot4c7Debug.init();  // banc des traces de pas, planche c7 (REBORN_LOT4_DEBUG=c7, dev)
        fr.reborn.hud.audit.Lot4dDebug.init();   // banc de la touche maintenue et de l'effet réduit (REBORN_LOT4_DEBUG=d, dev)
        fr.reborn.hud.audit.Lot5Debug.init();    // banc du saut chargé (REBORN_LOT5_DEBUG=saut, dev)
        fr.reborn.hud.audit.Lot5ByakDebug.init();   // banc du Byakugan (REBORN_LOT5_DEBUG=byak, dev)
        fr.reborn.hud.audit.Lot6MudraDebug.init();  // banc de la barre de mudras (REBORN_LOT6_DEBUG=mudra, dev)
        fr.reborn.hud.audit.Lot6PortesDebug.init(); // banc de l'outil « Portes » du Poste de garde (REBORN_LOT6_DEBUG=portes, dev)
        // Marche sur les murs, essai technique C0 (lot 5, canal reborn:mur, ShinobiAbilities MurTest) : inerte tant qu'un
        // membre du staff n'a pas fait /murtest on pour lui-même ; banc REBORN_MUR_SPIKE=1.
        fr.reborn.hud.mur.MurClient.init();
        fr.reborn.hud.audit.MurSpike.init();
        fr.reborn.hud.audit.TechniquesDebug.init();  // banc des emplacements de techniques (REBORN_TECHNIQUES_DEBUG=1, dev)
        fr.reborn.hud.audit.ArmesDebug.init();       // banc du combat d armes (REBORN_ARMES_DEBUG=<fichier>, dev)
        fr.reborn.hud.audit.SteleCordeDebug.init();  // banc des maquettes v2 stèle et corde (REBORN_STELE_CORDE=1, dev)
        fr.reborn.hud.corde.CordeClient.init();      // corde de ligotage dessinée par le mod (prototype client, liste vide en prod)
        // Narration du staff (lot 2, étape 2d, canal reborn:narration, ShinobiCore Narrations) : type S2C enregistré (le
        // serveur sait que le joueur a le mod, sinon repli tchat), message passé au texte au centre ; oubli à la connexion.
        fr.reborn.hud.recit.NarrationClient.init();
        // Douane (25/10, canal reborn:douane, ShinobiCore DouaneCanal) : ligne du haut, attente, appel, question,
        // Bienvenue, résultat, nametags (candidat) ; onglet Douane du Poste de garde (examinateur) ; banc REBORN_DOUANE_DEBUG.
        fr.reborn.hud.douane.DouaneClient.init();
        fr.reborn.hud.douane.DouaneDebug.init();
        fr.reborn.hud.parchemin.ParcheminClient.init();
        fr.reborn.hud.staff.StaffDebug.init();
        fr.reborn.hud.staff.InfirmerieDebug.init();
        fr.reborn.hud.chat.ChatDebug.init();
        fr.reborn.hud.combat.CombatDebug.init();
        fr.reborn.hud.parchemin.ParcheminDebug.init();
        fr.reborn.hud.yeux.YeuxDebug.init();
        fr.reborn.hud.menu.fiche.FicheDebug.init();
        fr.reborn.hud.audit.ResponsiveAudit.init();
        fr.reborn.hud.audit.ConcentrationPreview.init();
        fr.reborn.hud.audit.FeaturePreview.init();
        fr.reborn.hud.audit.PanoramaBench.init();
        fr.reborn.hud.audit.PerfBanc.init();      // banc de mesure (REBORN_PERF_BANC=1, dev)
        fr.reborn.hud.audit.LumiereDebug.init();  // captures lumière Normale / Améliorée (REBORN_LUMIERE_DEBUG=1, dev)
        fr.reborn.hud.menu.esc.EscDebug.init();   // banc du menu Échap (REBORN_ESC_DEBUG, dev uniquement)
        fr.reborn.hud.audit.Lot3Debug.init();   // banc du lot 3 : Paramètres, touches, rappels (REBORN_LOT3_DEBUG, dev)
        fr.reborn.hud.menu.character.SceneMockups.init();
        fr.reborn.hud.menu.character.scene.ScenePreview.init();
        fr.reborn.hud.menu.character.perso.PersoDebug.init();
        fr.reborn.hud.menu.character.perso.SlimDebug.init();   // banc carrure fine Homme (REBORN_SLIM_DEBUG, dev)
        fr.reborn.hud.interaction.InteractionDebug.init();   // banc du menu R (REBORN_INTERACTION_DEBUG, dev)
        fr.reborn.hud.audit.FpsDebug.init();   // banc de FPS (REBORN_FPS_DEBUG, dev)
        // Moteur de texte du lot 2 (TexteRaster : FreeType sur le fil Reborn-Texte, couches posées à 1:1) : fermeture
        // propre de FreeType et des textures à l'arrêt du client ; banc REBORN_TEXTE_BANC (dev).
        fr.reborn.hud.ui.TexteCache.init();
        fr.reborn.hud.audit.TexteBanc.init();
        fr.reborn.hud.audit.ModelesDebug.init();   // banc des modèles et armures (REBORN_MODELES_DEBUG, dev)
        fr.reborn.hud.runtime.FpsDefauts.init();   // 120 i/s + VSync + 30 i/s « AFK » levés une fois (24/10)
        // Trajet vers le serveur (15/10) : scène « nuit de pleine lune » (connexion, pack serveur, monde), fondu vers
        // le jeu, banc REBORN_CHARGEMENT_DEBUG.
        fr.reborn.hud.menu.connect.ChargementScene.init();

        // Cosmétiques 3D sur le joueur : rend chaque cosmétique ÉQUIPÉ avec son
        // modèle d'item Nexo réel, ancré sur le corps + transform par-cosmétique.
        // Ajoute le FeatureRenderer au renderer du joueur (default ET slim — le
        // callback est appelé une fois par renderer, donc AvatarRenderer couvre les
        // deux modèles). Les placements persistés sont rechargés paresseusement au
        // premier rendu (CosmeticFeatureRenderer.live → CosmeticPresets.loadApplied).
        fr.reborn.hud.cosmetic.CosmeticModelLayers.register();
        fr.reborn.hud.modele.ModelesClient.init();   // modèles et armures du pack (MOD_HUD.md, « Modèles et armures »)
        fr.reborn.hud.cosmetic.CosmeticPresets.ensureLoaded();
        net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback.EVENT.register(
            (entityType, entityRenderer, registrationHelper, context) -> {
                if (entityRenderer instanceof net.minecraft.client.renderer.entity.player.AvatarRenderer) {
                    @SuppressWarnings("unchecked")
                    net.minecraft.client.renderer.entity.RenderLayerParent<
                        net.minecraft.client.renderer.entity.state.AvatarRenderState,
                        net.minecraft.client.model.player.PlayerModel> parent =
                        (net.minecraft.client.renderer.entity.RenderLayerParent<
                            net.minecraft.client.renderer.entity.state.AvatarRenderState,
                            net.minecraft.client.model.player.PlayerModel>) entityRenderer;
                    registrationHelper.register(
                        new fr.reborn.hud.cosmetic.CosmeticFeatureRenderer(parent, context.getModelSet()));
                    registrationHelper.register(new fr.reborn.hud.modele.ArmureCouche(parent));
                }
                // Byakugan : réseau de chakra sur la silhouette des joueurs et des mobs humanoïdes
                // (même disposition de texture que le skin joueur) ; veines des tempes d'un porteur, vues de près.
                if (entityRenderer.getModel() instanceof net.minecraft.client.model.HumanoidModel<?>) {
                    @SuppressWarnings({"unchecked", "rawtypes"})
                    net.minecraft.client.renderer.entity.layers.RenderLayer layer =
                        new fr.reborn.hud.byakugan.ChakraNetworkLayer(entityRenderer);
                    registrationHelper.register(layer);
                    @SuppressWarnings({"unchecked", "rawtypes"})
                    net.minecraft.client.renderer.entity.layers.RenderLayer signe =
                        new fr.reborn.hud.byakugan.ByakuganSigneLayer(entityRenderer);
                    registrationHelper.register(signe);
                }
            });

        LOGGER.info("Reborn HUD mod ready.");
    }

    public static HudConfig config() {
        if (CONFIG == null) {
            throw new IllegalStateException("HudConfig not initialized yet");
        }
        return CONFIG;
    }

    /** {@code true} si l'écran courant est un écran du flux perso (sélection /
     *  création / chargement) — sert à ne pas rouvrir/fermer par-dessus lui. */
    private static boolean isCharacterScreen(net.minecraft.client.gui.screens.Screen s) {
        return fr.reborn.hud.menu.character.CharacterScreens.isCharacterScreen(s);
    }
}

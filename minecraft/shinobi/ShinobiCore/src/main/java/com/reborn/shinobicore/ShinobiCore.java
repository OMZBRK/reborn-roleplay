package com.reborn.shinobicore;

import com.reborn.shinobicore.chakra.ChakraDisplay;
import com.reborn.shinobicore.chakra.ChakraManager;
import com.reborn.shinobicore.character.CharacterAutoSave;
import com.reborn.shinobicore.character.CharacterManager;
import com.reborn.shinobicore.character.MeditationManager;
import com.reborn.shinobicore.character.NoCharacterLockdown;
import com.reborn.shinobicore.character.FriendshipManager;
import com.reborn.shinobicore.character.RencontrerManager;
import com.reborn.shinobicore.character.VisibilityManager;
import com.reborn.shinobicore.character.command.CharacterCommand;
import com.reborn.shinobicore.character.command.MeCommand;
import com.reborn.shinobicore.character.command.MeditationCommand;
import com.reborn.shinobicore.character.command.AmitierCommand;
import com.reborn.shinobicore.character.command.RencontrerCommand;
import com.reborn.shinobicore.character.gui.ChatInputListener;
import com.reborn.shinobicore.character.gui.ChatInputManager;
import com.reborn.shinobicore.character.listener.CharacterLifecycleListener;
import com.reborn.shinobicore.character.listener.CharacterNicknameListener;
import com.reborn.shinobicore.character.repository.CharacterRepository;
import com.reborn.shinobicore.character.repository.YamlCharacterRepository;
import com.reborn.shinobicore.lore.LoreCalendar;
import com.reborn.shinobicore.lore.TabListManager;
import com.reborn.shinobicore.mobility.ShinobiMobilityModule;
import com.reborn.shinobicore.mobility.hud.CooldownHud;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

/**
 * Main entry point for ShinobiCore.
 *
 * Boot order:
 * <ol>
 *   <li>{@link CharacterRepository} (storage backend)</li>
 *   <li>{@link CharacterManager} (roster + active-character tracking)</li>
 *   <li>{@link ChakraManager} + {@link ChakraDisplay}</li>
 *   <li>{@link ShinobiMobilityModule} + {@link CooldownHud}</li>
 *   <li>{@link MeditationManager}</li>
 *   <li>{@link ChatInputManager} / listener + GUI listener + lifecycle listener</li>
 *   <li>Commands: {@code /character}, {@code /meditation}</li>
 * </ol>
 */
public final class ShinobiCore extends JavaPlugin {

    private static ShinobiCore instance;

    private CharacterRepository characterRepository;
    private CharacterManager characterManager;
    private com.reborn.shinobicore.character.LeafTestManager leafTest;
    private CharacterAutoSave characterAutoSave;
    private ChakraManager chakraManager;
    private ChakraDisplay chakraDisplay;
    private ShinobiMobilityModule mobilityModule;
    private CooldownHud cooldownHud;
    private com.reborn.shinobicore.sit.SitListener sitListener;
    private com.reborn.shinobicore.sit.PostureManager postureManager;
    private com.reborn.shinobicore.optimization.OptimizationModule optimization;
    private MeditationManager meditationManager;
    private NoCharacterLockdown noCharacterLockdown;
    private ChatInputManager chatInputs;
    private LoreCalendar loreCalendar;
    private TabListManager tabList;
    private com.reborn.shinobicore.character.select.CharacterSelectManager characterSelect;
    /** Temps de jeu par personnage et synchronisation vers l'API (lot J). */
    private com.reborn.shinobicore.character.sync.SynchroPersonnages synchroPersonnages;
    private com.reborn.shinobicore.chat.TypingManager typing;
    private com.reborn.shinobicore.inventory.InventoryManager rpInventory;
    private RencontrerManager rencontrer;
    private FriendshipManager friendships;
    private VisibilityManager visibility;
    // TechniquesService removed alongside the jutsu / techniques rebuild.
    // Legacy chestplate-slot Backpack system removed — the RP bag lives
    // in com.reborn.shinobicore.inventory (RpBag / InventoryManager).
    private com.reborn.shinobicore.ko.KoManager koManager;
    private com.reborn.shinobicore.ko.zone.TrainingZones trainingZones;
    private com.reborn.shinobicore.ko.HospitalRegistry hospitals;
    private com.reborn.shinobicore.ko.ata.AtaManager ataManager;
    private com.reborn.shinobicore.medic.PalmHealing palmHealing;
    private com.reborn.shinobicore.ko.KoHudSync koHudSync;
    private com.reborn.shinobicore.staff.panel.StaffPanel staffPanel;
    private com.reborn.shinobicore.journal.JournalServiceImpl journal;
    /** Lot 4 « Concentration », étape B : plaques lues en concentration (canal reborn:concentration, /plaque). */
    private com.reborn.shinobicore.concentration.ConcentrationModule concentration;
    /** Lot 5 « Mobilité », étape B : le Byakugan (touche O du mod, canal reborn:dojutsu). */
    private com.reborn.shinobicore.dojutsu.ByakuganService byakugan;
    /** Mudras au clavier et portes scellées (14/11) : canal reborn:mudra, /porte, plugins/ShinobiCore/mudras.yml. */
    private com.reborn.shinobicore.mudra.MudraModule mudras;
    /** Météo RP (null si la commande manque) : lue par les traces de pas (lot 4, étape C). */
    private com.reborn.shinobicore.meteo.MeteoCommand meteoCommand;
    private com.reborn.shinobicore.staff.outils.OutilsStaff outilsStaff;
    /** Douane en jeu (CANDIDATURE_ET_DOUANE.md §3.3-3.10) ; null en mode build. */
    private com.reborn.shinobicore.douane.DouaneManager douane;
    private com.reborn.shinobicore.ko.HospitalBeds hospitalBeds;
    private com.reborn.shinobicore.chakra.ExhaustionManager exhaustionManager;
    private com.reborn.shinobicore.ko.action.PorterManager porterManager;
    private com.reborn.shinobicore.ko.DouleurManager douleurManager;
    private com.reborn.shinobicore.ko.action.KillRequestManager killRequestManager;
    private com.reborn.shinobicore.ko.injury.InjuryHealer injuryHealer;
    private com.reborn.shinobicore.dummy.DummyManager dummyManager;
    private com.reborn.shinobicore.medic.MedicArmoirManager medicArmoirManager;
    private com.reborn.shinobicore.medic.TreatmentApplier medicApplier;
    private com.reborn.shinobicore.cinematic.CinematicManager cinematicManager;
    private com.reborn.shinobicore.vanish.VanishManager vanishManager;
    private com.reborn.shinobicore.emote.EmoteManager emoteManager;
    private com.reborn.shinobicore.creator.CreatorAssetManager creatorAssetManager;
    private com.reborn.shinobicore.character.VitalsPush vitalsPush;
    private com.reborn.shinobicore.shop.ShopManager shopManager;
    private ItemGiveRegistry itemGiveRegistry;
    private com.reborn.shinobicore.technique.AbilityRegistry techniqueRegistry;
    private com.reborn.shinobicore.gui.CoreGuiRouter coreGuiRouter;
    private com.reborn.shinobicore.staff.StaffBuildManager staffBuild;
    private com.reborn.shinobicore.panel.PanelBridge panelBridge;
    private com.reborn.shinobicore.stats.StatsServiceImpl statsService;
    private com.reborn.shinobicore.stats.CastAttributionImpl castAttribution;
    private com.reborn.shinobicore.combat.CombatServiceImpl combat;
    /** Emplacements de techniques (24/12) : canal reborn:techniques, /emplacements, plugins/ShinobiCore/techniques.yml. */
    private com.reborn.shinobicore.emplacement.EmplacementsService emplacements;
    private com.reborn.shinobicore.stats.StatsChannel statsChannel;
    private com.reborn.shinobicore.fiche.ServiceLogStore serviceLogStore;
    private com.reborn.shinobicore.fiche.ServiceRecords serviceRecords;
    private com.reborn.shinobicore.map.PlaceRegistry placeRegistry;
    // Jutsu / techniques managers moved out to the standalone
    // ShinobiAbilities plugin. See ShinobiAbilities_RECREATION_PROMPT.md.

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        // Journal universel (14/10) : avant tout le reste, pour que chaque système puisse journaliser.
        this.journal = com.reborn.shinobicore.journal.JournalDemarrage.demarrer(this);

        // Mode serveur. « build » = serveur créatif staff : on saute toutes les
        // features RP (character selector, lockdown, HUD vitals/chakra, tablist,
        // sacoche, typing…) pour que le builder bâtisse tranquille — seul le canal
        // reborn:tablist manquant suffit à éteindre toute l'UI RP côté mod client.
        // « dev » (ou absent) = serveur RP complet. Chaque serveur porte son propre
        // config.yml → le flag est naturellement par-serveur. Prend effet à l'enable
        // (restart / reload), pas à chaud via /sc reload.
        final boolean buildMode = getConfig().getString("mode", "dev").equalsIgnoreCase("build");
        if (buildMode) {
            getLogger().warning("mode=build : features RP desactivees (serveur de build creatif staff).");
        }

        this.itemGiveRegistry = new ItemGiveRegistry(this);

        // 0a. Stat levers (SPEC_STATS_SERVICE §6) — BEFORE the roster loads:
        //     the legacy-character conversion reads points-per-rank.
        com.reborn.shinobicore.stats.StatFormulas.load(getConfig().getConfigurationSection("stats"));
        com.reborn.shinobicore.stats.GradeRules.load(getConfig().getConfigurationSection("grades"));

        // 0b. Technique registry — engine-owned catalog shell. Registered
        //     empty here (before ANY reader can boot); the active world's
        //     content pack (ShinobiAbilities for Naruto) loads its data
        //     file into it at its own boot step 1.
        this.techniqueRegistry = new com.reborn.shinobicore.technique.AbilityRegistry(this);

        // 1. Persistence.
        this.characterRepository = new YamlCharacterRepository(this);
        this.characterRepository.init();
        // 1b. Player ID (N° de personnage, décision du 13/10) : index + migration idempotente des personnages
        //     existants, avant tout chargement de roster.
        this.playerIdRegistry = new com.reborn.shinobicore.character.PlayerIdRegistry(this);
        this.playerIdRegistry.load();
        this.playerIdRegistry.migrate(new java.io.File(getDataFolder(), "characters"));

        // 2. Character roster + active selection.
        this.characterManager = new CharacterManager(this, characterRepository);
        this.characterManager.startWelcomeTicker();

        // 2b. Periodic auto-save — snapshot HP / chakra / position /
        //     inventory for every online player's active character on
        //     a timer, so a crash doesn't roll sessions back to the
        //     last voluntary disconnect. Interval from config; 60s
        //     default. Flushed on onDisable for graceful shutdowns.
        this.characterAutoSave = new CharacterAutoSave(this);
        this.characterAutoSave.start();

        // 3. Chakra (per-character via active lookup) + XP-bar display.
        this.chakraManager = new ChakraManager(this);
        this.chakraManager.start();
        this.chakraDisplay = new ChakraDisplay(this);
        if (!buildMode) this.chakraDisplay.start();

        // 4. Mobility utilities (Grappin / Zipline only) + cooldown HUD.
        this.mobilityModule = new ShinobiMobilityModule(this);
        this.mobilityModule.enable(chakraManager);
        Bukkit.getPluginManager().registerEvents(
                new com.reborn.shinobicore.mobility.listener.GrappleListener(
                        this, mobilityModule.grapple()), this);
        Bukkit.getPluginManager().registerEvents(
                new com.reborn.shinobicore.mobility.listener.ZiplineListener(
                        this, mobilityModule.zipline()), this);
        this.cooldownHud = new CooldownHud(this);
        if (!buildMode) this.cooldownHud.start();

        // 4b. Sit on slabs & stairs + RP postures (sit-in-place / lay / crawl).
        //     SitListener: right-click a slab/stair to sit (seat armour stand).
        //     PostureManager: /allonger (lie) + /ramper (crawl) via forced pose.
        //     PostureCommand: /assoir, /allonger, /ramper.
        this.sitListener = new com.reborn.shinobicore.sit.SitListener(this);
        Bukkit.getPluginManager().registerEvents(sitListener, this);
        this.postureManager = new com.reborn.shinobicore.sit.PostureManager(this);
        Bukkit.getPluginManager().registerEvents(postureManager, this);
        com.reborn.shinobicore.sit.PostureCommand postureCmd =
                new com.reborn.shinobicore.sit.PostureCommand(this);
        for (String c : new String[]{"assoir", "allonger", "ramper"}) {
            PluginCommand pc = getCommand(c);
            if (pc != null) pc.setExecutor(postureCmd);
            else getLogger().warning("Command '" + c + "' is not declared in plugin.yml.");
        }

        // 5. Meditation.
        this.meditationManager = new MeditationManager(this);
        Bukkit.getPluginManager().registerEvents(meditationManager, this);

        // 5b. No-character lockdown (infinite blindness + French title).
        this.noCharacterLockdown = new NoCharacterLockdown(this);
        if (!buildMode) this.noCharacterLockdown.start();

        // 6. Chat-input flow.
        this.chatInputs = new ChatInputManager(this);
        Bukkit.getPluginManager().registerEvents(new ChatInputListener(chatInputs), this);

        // 6b. Rencontrer state manager — transient pending requests + save
        //     prompts for the /rencontrer (meet) identity flow.
        this.rencontrer = new RencontrerManager(this);

        // 6b'. Friendship manager — per-character mutual friend graph
        //      + pending /amitier request state. Persistence lives on
        //      each ShinobiCharacter (mirrored edges), this class just
        //      owns the "both sides together" invariant and the
        //      transient handshake state.
        this.friendships = new FriendshipManager(this);

        // 6b''. Visibility manager — hides every online player who
        //       isn't a current-character friend. Registers as a
        //       listener to catch join events; the CharacterManager
        //       + FriendshipManager call into it on switch / edge flip.
        this.visibility = new VisibilityManager(this);
        if (!buildMode) Bukkit.getPluginManager().registerEvents(visibility, this);

        // 6c. (Techniques + jutsu init removed — now owned by
        //      the ShinobiAbilities plugin.)

        // 6d. (Legacy chestplate-slot Backpack system removed — the RP
        //      bag is now the tiered Sacoche in the inventory package.)

        // 6e. KO / Tuer / Fouiller / Porter system. Owns the unconscious
        //     state machine, the proximity staff approval flow for
        //     Tuer, the carry mechanic, and the injury healing ticker.
        //     Persistence: ko-state.yml + injuries on each character.
        this.koManager = new com.reborn.shinobicore.ko.KoManager(this);
        this.koManager.start();
        // Douleur (Pain RP) : sous 5 % des PV, avant le KO — exécution et portage sans accord possibles.
        this.douleurManager = new com.reborn.shinobicore.ko.DouleurManager(this);
        this.douleurManager.start();
        Bukkit.getPluginManager().registerEvents(douleurManager, this);
        this.porterManager = new com.reborn.shinobicore.ko.action.PorterManager(this);
        this.porterManager.start();
        Bukkit.getPluginManager().registerEvents(porterManager, this);
        this.killRequestManager = new com.reborn.shinobicore.ko.action.KillRequestManager(this);
        // KO-7 : actions sur le corps (menu d'interaction du mod) + scène de mort.
        this.corps = new com.reborn.shinobicore.ko.action.CorpsService(this);
        this.corps.start();
        Bukkit.getPluginManager().registerEvents(this.corps, this);
        if (getCommand("corps") != null) getCommand("corps").setExecutor(this.corps);
        this.deathScene = new com.reborn.shinobicore.ko.action.DeathScene(this);
        this.deathScene.start();
        Bukkit.getPluginManager().registerEvents(this.deathScene, this);
        if (getCommand("execution") != null) {
            var exCmd = new com.reborn.shinobicore.ko.command.ExecutionCommand(this);
            getCommand("execution").setExecutor(exCmd);
            getCommand("execution").setTabCompleter(exCmd);
        }
        this.injuryHealer = new com.reborn.shinobicore.ko.injury.InjuryHealer(this);
        this.injuryHealer.start();
        Bukkit.getPluginManager().registerEvents(
                new com.reborn.shinobicore.ko.KoListener(this), this);
        // Correctifs urgents des états (ETATS_JOUEUR §9 étape 0) : « en combat » 15 s + déco en combat signalée,
        // nettoyage à la connexion des drapeaux vanilla laissés par un arrêt (Invulnerable, potions infinies…).
        Bukkit.getPluginManager().registerEvents(new com.reborn.shinobicore.etat.EnCombat(this), this);
        Bukkit.getPluginManager().registerEvents(new com.reborn.shinobicore.etat.NettoyageConnexion(this), this);
        // Terrains d'entraînement + PV persistants hors zone + journal des
        // agressions (lot KO-1, docs/gameplay/KO_ET_MORT_RP.md).
        this.trainingZones = new com.reborn.shinobicore.ko.zone.TrainingZones(this);
        this.trainingZones.start();
        Bukkit.getPluginManager().registerEvents(trainingZones, this);
        Bukkit.getPluginManager().registerEvents(
                new com.reborn.shinobicore.ko.AggressionLog(this), this);
        // Player ID : « #00042 » accepté dans /tp, /kick… pour le staff (remplacé par le pseudo).
        Bukkit.getPluginManager().registerEvents(
                new com.reborn.shinobicore.character.PlayerIdCommandAlias(), this);
        // Duel consenti n'importe où (décision du 2026-10-13) : terrain d'entraînement portatif à deux.
        this.duelService = new com.reborn.shinobicore.duel.DuelService(this);
        this.duelService.start();
        Bukkit.getPluginManager().registerEvents(duelService, this);
        // Lits d'hôpital (rapatriement, KO-2) + ATA PainRP / FearRP (KO-3).
        this.hospitals = new com.reborn.shinobicore.ko.HospitalRegistry(this);
        this.ataManager = new com.reborn.shinobicore.ko.ata.AtaManager(this);
        this.ataManager.start();
        this.volonte = new com.reborn.shinobicore.ko.VolonteQte(this);
        com.reborn.shinobicore.stats.Progression.load(getConfig().getConfigurationSection("progression"));
        this.progression = new com.reborn.shinobicore.stats.Progression(this);
        this.progression.start();
        getServer().getPluginManager().registerEvents(this.progression, this);
        if (getCommand("xp") != null) {
            var xpCmd = new com.reborn.shinobicore.stats.XpCommand(this);
            getCommand("xp").setExecutor(xpCmd);
            getCommand("xp").setTabCompleter(xpCmd);
        }
        Bukkit.getPluginManager().registerEvents(ataManager, this);
        // Habillage KO / ATA par le mod client (KO-6) : canaux reborn:ko + reborn:ko_event.
        this.koHudSync = new com.reborn.shinobicore.ko.KoHudSync(this);
        this.koHudSync.start();
        // Poste de garde : panel staff en jeu (alertes, fiche, casier, chat staff, journal).
        this.staffPanel = new com.reborn.shinobicore.staff.panel.StaffPanel(this);
        Bukkit.getPluginManager().registerEvents(staffPanel, this);
        // Infirmerie : gestion visuelle du KO (blessés, zones sur la carte, lits Nexo, réglages).
        this.hospitalBeds = new com.reborn.shinobicore.ko.HospitalBeds(this);
        Bukkit.getPluginManager().registerEvents(staffPanel.infirmerie(), this);
        // Soins (KO-4) : paume de soin maintenue + bandages.
        this.palmHealing = new com.reborn.shinobicore.medic.PalmHealing(this);
        Bukkit.getPluginManager().registerEvents(palmHealing, this);
        Bukkit.getPluginManager().registerEvents(
                new com.reborn.shinobicore.medic.BandageListener(this), this);
        // Chirurgie des yeux : orbites par personnage, fiole d'œil, canal reborn:yeux, /yeux et /bandage.
        this.yeuxService = new com.reborn.shinobicore.medic.yeux.YeuxService(this);
        Bukkit.getPluginManager().registerEvents(this.yeuxService, this);
        com.reborn.shinobicore.medic.yeux.YeuxCommand yeuxCmd =
                new com.reborn.shinobicore.medic.yeux.YeuxCommand(this, this.yeuxService);
        Bukkit.getPluginManager().registerEvents(yeuxCmd, this);
        if (getCommand("yeux") != null) getCommand("yeux").setExecutor(yeuxCmd);
        if (getCommand("bandage") != null) {
            getCommand("bandage").setExecutor(new com.reborn.shinobicore.medic.yeux.BandageCommand(this, this.yeuxService));
        }

        // 6e-bis. Chakra exhaustion — the overdraw economy. Casting beyond
        //         your pool pushes it into debt; this ticks the debuff ladder
        //         and collapses the host after a deficit-scaled fuse. Needs
        //         ko + chakra (both initialised above).
        this.exhaustionManager = new com.reborn.shinobicore.chakra.ExhaustionManager(this);
        this.exhaustionManager.start();

        // 6f. Dummy training NPCs — Villager-shaped sandbags with
        //     virtual HP / chakra, used to test combat + KO flow
        //     without needing two real players. Owns dummies.yml.
        this.dummyManager = new com.reborn.shinobicore.dummy.DummyManager(this);
        this.dummyManager.load();
        Bukkit.getPluginManager().registerEvents(
                new com.reborn.shinobicore.dummy.DummyListener(this), this);

        // 6f-bis. Cinematics — GM camera tours + the first-play "bienvenue"
        //     intro. Owns cinematics.yml + the playback engine + the in-world
        //     anchor editor. CinematicListener handles GUI clicks, the editor
        //     hotbar, freeze enforcement and the first-play hook.
        this.cinematicManager = new com.reborn.shinobicore.cinematic.CinematicManager(this);
        this.cinematicManager.load();
        Bukkit.getPluginManager().registerEvents(
                new com.reborn.shinobicore.cinematic.CinematicListener(this), this);

        // 6f-ter. Vanish — staff invisibility (GUI-configured), layered on top
        //     of normal visibility. Transient (cleared on logout).
        this.vanishManager = new com.reborn.shinobicore.vanish.VanishManager(this);
        Bukkit.getPluginManager().registerEvents(
                new com.reborn.shinobicore.vanish.VanishListener(this), this);

        // 6g. Medic / Soin module — medicines, /soigner flow, the
        //     placeable Armoire à Pharmacie iron door, and the
        //     "Les Blessures Majeures" encyclopedia. Owns
        //     medic-armoirs.yml.
        this.medicArmoirManager =
                new com.reborn.shinobicore.medic.MedicArmoirManager(this);
        this.medicArmoirManager.start();
        this.medicApplier =
                new com.reborn.shinobicore.medic.TreatmentApplier(this);
        Bukkit.getPluginManager().registerEvents(
                new com.reborn.shinobicore.medic.MedicArmoirListener(this), this);
        Bukkit.getPluginManager().registerEvents(
                new com.reborn.shinobicore.medic.PiluleConsumeListener(this), this);

        // 6h. (Jutsu listeners removed — now owned by ShinobiAbilities.)

        // 6i. Optimization — vanilla feature kill switches driven by
        //     config.yml → optimization. Registered before the lifecycle
        //     listeners so its WorldLoad handler catches every world,
        //     including ones that load mid-startup.
        this.optimization =
                new com.reborn.shinobicore.optimization.OptimizationModule(this);
        Bukkit.getPluginManager().registerEvents(this.optimization, this);
        this.optimization.apply();

        // 7. GUI + lifecycle listeners. Every Core screen rides the
        //    engine screen framework through CoreGuiRouter; the old
        //    GuiListener switchboard is gone.
        this.coreGuiRouter = new com.reborn.shinobicore.gui.CoreGuiRouter(this);
        coreGuiRouter.bindMedic(
                new com.reborn.shinobicore.medic.gui.SoignerScreen(coreGuiRouter),
                new com.reborn.shinobicore.medic.gui.InjuryListScreen(coreGuiRouter),
                new com.reborn.shinobicore.medic.gui.TreatmentScreen(coreGuiRouter));
        coreGuiRouter.bindKo(
                new com.reborn.shinobicore.ko.gui.KoActionScreen(coreGuiRouter),
                new com.reborn.shinobicore.ko.gui.EtatScreen(coreGuiRouter),
                new com.reborn.shinobicore.ko.gui.FouillerScreen(coreGuiRouter));
        coreGuiRouter.bindCharacter(
                new com.reborn.shinobicore.character.gui.CharacterListScreen(coreGuiRouter));
        coreGuiRouter.bindRencontrer(
                new com.reborn.shinobicore.character.gui.RencontrerRootScreen(coreGuiRouter),
                new com.reborn.shinobicore.character.gui.GiveNameScreen(coreGuiRouter),
                new com.reborn.shinobicore.character.gui.GiveNickPickerScreen(coreGuiRouter),
                new com.reborn.shinobicore.character.gui.GiveTargetScreen(coreGuiRouter),
                new com.reborn.shinobicore.character.gui.NameRequestScreen(coreGuiRouter));
        // 7a-bis. Staff panel cluster — in-game hub + GMod-style spawn menu
        //     (blocks/items palette) + custom-item browser. The build-mode
        //     manager guards the per-character inventory snapshot from
        //     creative junk (see StaffBuildManager).
        this.staffBuild = new com.reborn.shinobicore.staff.StaffBuildManager(this);
        Bukkit.getPluginManager().registerEvents(staffBuild, this);
        coreGuiRouter.bindStaff(
                new com.reborn.shinobicore.gui.staff.StaffPanelScreen(coreGuiRouter),
                new com.reborn.shinobicore.gui.staff.SpawnMenuScreen(coreGuiRouter),
                new com.reborn.shinobicore.gui.staff.CustomItemScreen(coreGuiRouter));
        Bukkit.getPluginManager().registerEvents(coreGuiRouter.screens(), this);
        if (!buildMode) Bukkit.getPluginManager().registerEvents(new CharacterLifecycleListener(this), this);
        // Character nickname rendering: rewrites chat to show
        // "Name Clan »" instead of the Minecraft username, and re-applies
        // display-name on join / world change so tab + nametag stay in sync.
        Bukkit.getPluginManager().registerEvents(new CharacterNicknameListener(this), this);

        // 7b. Lore calendar + custom tab list (keeps the vanilla roster but
        //     dresses it with a lore-flavoured header/footer; player entries
        //     in the roster pick up the character nickname from step 7).
        this.loreCalendar = new LoreCalendar(this);
        this.loreCalendar.start();
        this.tabList = new TabListManager(this, loreCalendar);
        if (!buildMode) {
            Bukkit.getPluginManager().registerEvents(tabList, this);
            this.tabList.start();
        }

        // 7d. Sélection de personnage pilotée par le mod client (reborn:character).
        this.characterSelect = new com.reborn.shinobicore.character.select.CharacterSelectManager(this);
        if (!buildMode) {
            Bukkit.getPluginManager().registerEvents(characterSelect, this);
            this.characterSelect.start();
        }

        // 7d bis. Temps de jeu par personnage + photos POST /v1/game/characters/sync (lot J, CANDIDATURE_ET_DOUANE.md
        //        §4.5) : rattrapage complet au démarrage, file de reprise sur disque. Coupée par reborn.sync-personnages.
        this.synchroPersonnages = new com.reborn.shinobicore.character.sync.SynchroPersonnages(this);
        this.synchroPersonnages.demarrer();

        // 7e. Indicateur de frappe chat (reborn:typing) → 3 points au-dessus des têtes.
        this.typing = new com.reborn.shinobicore.chat.TypingManager(this);
        if (!buildMode) {
            Bukkit.getPluginManager().registerEvents(typing, this);
            this.typing.start();
        }

        // 7f. Sacoche RP (reborn:inventory) — inventaire custom lié au perso actif
        //     (capacité en cases + poids + cosmétiques), persisté à part.
        this.rpInventory = new com.reborn.shinobicore.inventory.InventoryManager(this);
        if (!buildMode) {
            Bukkit.getPluginManager().registerEvents(rpInventory, this);
            this.rpInventory.start();
        }
        PluginCommand sacocheCmd = getCommand("sacoche");
        if (sacocheCmd != null) sacocheCmd.setExecutor(rpInventory);
        else getLogger().warning("Command 'sacoche' is not declared in plugin.yml.");

        // 7c. Expansion PlaceholderAPI 'shinobi' (HUD in-game via BetterHUD) —
        //     enregistrée seulement si PlaceholderAPI est présent (soft dep).
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new com.reborn.shinobicore.integration.ShinobiPlaceholders(this).register();
            getLogger().info("Expansion PlaceholderAPI 'shinobi' enregistree (BetterHUD).");
        } else {
            getLogger().info("PlaceholderAPI absent — HUD in-game (placeholders shinobi) desactive.");
        }

        // 7g. Stats (SPEC_STATS_SERVICE) — service, fiche client (reborn:stats),
        //     attribution des dégâts MS / MM / ME aux techniques, /stats.
        // États de service (fiche shinobi v2) — journal append-only par personnage.
        this.serviceLogStore = new com.reborn.shinobicore.fiche.ServiceLogStore(this);
        this.serviceLogStore.start();
        this.serviceRecords = new com.reborn.shinobicore.fiche.ServiceRecords(this, serviceLogStore);
        this.statsService = new com.reborn.shinobicore.stats.StatsServiceImpl(this);
        this.castAttribution = new com.reborn.shinobicore.stats.CastAttributionImpl(this);
        this.castAttribution.register();
        this.statsChannel = new com.reborn.shinobicore.stats.StatsChannel(this, statsService,
                new com.reborn.shinobicore.stats.RespecTokens(this));
        if (!buildMode) this.statsChannel.start();
        PluginCommand statsCmd = getCommand("stats");
        if (statsCmd != null) {
            var exec = new com.reborn.shinobicore.stats.StatsCommand(this, statsService, statsChannel);
            statsCmd.setExecutor(exec);
            statsCmd.setTabCompleter(exec);
        } else getLogger().warning("Command 'stats' is not declared in plugin.yml.");

        // 7h. Carte du monde (touche M du mod, canal reborn:map) + /carte. Démarrée
        //     aussi en mode build : c'est là que le staff place et vérifie les lieux.
        this.placeRegistry = new com.reborn.shinobicore.map.PlaceRegistry(this);
        placeRegistry.load();
        var mapChannel = new com.reborn.shinobicore.map.MapChannel(this, placeRegistry);
        mapChannel.start();
        getServer().getPluginManager().registerEvents(mapChannel, this); // clic droit avec la carte
        PluginCommand carteCmd = getCommand("carte");
        if (carteCmd != null) {
            var exec = new com.reborn.shinobicore.map.MapCommand(this, placeRegistry, mapChannel);
            carteCmd.setExecutor(exec);
            carteCmd.setTabCompleter(exec);
        } else getLogger().warning("Command 'carte' is not declared in plugin.yml.");

        // 8. Commands.
        PluginCommand characterCmd = getCommand("character");
        if (characterCmd != null) {
            CharacterCommand exec = new CharacterCommand(this);
            characterCmd.setExecutor(exec);
            characterCmd.setTabCompleter(exec);
        } else {
            getLogger().warning("Command 'character' is not declared in plugin.yml.");
        }
        PluginCommand cinematicCmd = getCommand("cinematic");
        if (cinematicCmd != null) {
            com.reborn.shinobicore.cinematic.CinematicCommand cine =
                    new com.reborn.shinobicore.cinematic.CinematicCommand(this);
            cinematicCmd.setExecutor(cine);
            cinematicCmd.setTabCompleter(cine);
        } else {
            getLogger().warning("Command 'cinematic' is not declared in plugin.yml.");
        }
        PluginCommand vanishCmd = getCommand("vanish");
        if (vanishCmd != null) {
            com.reborn.shinobicore.vanish.VanishCommand v =
                    new com.reborn.shinobicore.vanish.VanishCommand(this);
            vanishCmd.setExecutor(v);
            vanishCmd.setTabCompleter(v);
        } else {
            getLogger().warning("Command 'vanish' is not declared in plugin.yml.");
        }
        PluginCommand med = getCommand("meditation");
        if (med != null) med.setExecutor(new MeditationCommand(this));
        else getLogger().warning("Command 'meditation' is not declared in plugin.yml.");

        // Test de la feuille : manager (canal in/out reborn:tirage + clic droit
        // sur l'item) + commande. Le serveur tire la nature (pondérée par le clan),
        // l'attribue, et pousse le résultat au client (popup animé).
        this.leafTest = new com.reborn.shinobicore.character.LeafTestManager(this);
        Bukkit.getPluginManager().registerEvents(leafTest, this);
        leafTest.start();
        PluginCommand tfCmd = getCommand("testfeuille");
        if (tfCmd != null) tfCmd.setExecutor(new com.reborn.shinobicore.character.command.TestFeuilleCommand(this));
        else getLogger().warning("Command 'testfeuille' is not declared in plugin.yml.");


        PluginCommand staffCmd = getCommand("staff");
        if (staffCmd != null) {
            com.reborn.shinobicore.staff.command.StaffCommand sc =
                    new com.reborn.shinobicore.staff.command.StaffCommand(this);
            staffCmd.setExecutor(sc);
            staffCmd.setTabCompleter(sc);
        } else getLogger().warning("Command 'staff' is not declared in plugin.yml.");

        // Emotes RP : canal reborn:emote (S2C) + /playemote /stopemote. Le catalogue
        // emotes.yml est éditable par les devs via le panel (« /playemote reload »).
        this.emoteManager = new com.reborn.shinobicore.emote.EmoteManager(this);
        this.emoteManager.start();
        com.reborn.shinobicore.emote.PlayEmoteCommand emoteCmd =
                new com.reborn.shinobicore.emote.PlayEmoteCommand(this);
        for (String c : new String[]{"playemote", "stopemote"}) {
            PluginCommand pc = getCommand(c);
            if (pc != null) { pc.setExecutor(emoteCmd); pc.setTabCompleter(emoteCmd); }
            else getLogger().warning("Command '" + c + "' is not declared in plugin.yml.");
        }

        // Assets du character creator : canal reborn:creatorpack (push serveur→client) +
        // /creator reload. Les devs déposent PNG + catalog.json via le panel (dossier
        // creator-assets/) → nouveaux cosmétiques dans le creator sans republier le mod.
        this.creatorAssetManager = new com.reborn.shinobicore.creator.CreatorAssetManager(this);
        this.creatorAssetManager.start();
        PluginCommand creatorCmd = getCommand("creator");
        if (creatorCmd != null) {
            com.reborn.shinobicore.creator.CreatorCommand cc =
                    new com.reborn.shinobicore.creator.CreatorCommand(this.creatorAssetManager);
            creatorCmd.setExecutor(cc);
            creatorCmd.setTabCompleter(cc);
        } else getLogger().warning("Command 'creator' is not declared in plugin.yml.");

        // Flux vitals LIVE (reborn:vitals) : vie/chakra RP poussés ~5×/s pour un HUD
        // de vitals réactif (indépendant du tablist à 2 s).
        this.vitalsPush = new com.reborn.shinobicore.character.VitalsPush(this);
        if (!buildMode) this.vitalsPush.start();

        // Boutique de tenues (canal reborn:shop) : monnaie ryo + tenues possédées,
        // écran client mod-hud. Commande staff /ryo.
        this.shopManager = new com.reborn.shinobicore.shop.ShopManager(this);
        this.shopManager.start();
        PluginCommand ryoCmd = getCommand("ryo");
        if (ryoCmd != null) ryoCmd.setExecutor(this.shopManager);
        else getLogger().warning("Command 'ryo' is not declared in plugin.yml.");

        PluginCommand meCmd = getCommand("me");
        if (meCmd != null) meCmd.setExecutor(new MeCommand(this));
        else getLogger().warning("Command 'me' is not declared in plugin.yml.");

        PluginCommand rencontrerCmd = getCommand("rencontrer");
        if (rencontrerCmd != null) rencontrerCmd.setExecutor(new RencontrerCommand(this));
        else getLogger().warning("Command 'rencontrer' is not declared in plugin.yml.");

        PluginCommand amitierCmd = getCommand("amitier");
        if (amitierCmd != null) amitierCmd.setExecutor(new AmitierCommand(this));
        else getLogger().warning("Command 'amitier' is not declared in plugin.yml.");

        PluginCommand etatCmd = getCommand("etat");
        if (etatCmd != null) {
            etatCmd.setExecutor(
                    new com.reborn.shinobicore.ko.command.EtatCommand(this));
        } else getLogger().warning("Command 'etat' is not declared in plugin.yml.");

        PluginCommand osculterCmd = getCommand("osculter");
        if (osculterCmd != null) {
            osculterCmd.setExecutor(
                    new com.reborn.shinobicore.ko.command.OsculterCommand(this));
        } else getLogger().warning("Command 'osculter' is not declared in plugin.yml.");

        PluginCommand killVoteCmd = getCommand("sckillvote");

        if (killVoteCmd != null) {
            killVoteCmd.setExecutor(
                    new com.reborn.shinobicore.ko.command.SckillVoteCommand(this));
        } else getLogger().warning("Command 'sckillvote' is not declared in plugin.yml.");

        PluginCommand soignerCmd = getCommand("soigner");
        if (soignerCmd != null) {
            soignerCmd.setExecutor(
                    new com.reborn.shinobicore.medic.command.SoignerCommand(this));
        } else getLogger().warning("Command 'soigner' is not declared in plugin.yml.");

        PluginCommand dummyCmd = getCommand("dummy");
        if (dummyCmd != null) {
            com.reborn.shinobicore.dummy.DummyCommand exec =
                    new com.reborn.shinobicore.dummy.DummyCommand(this);
            dummyCmd.setExecutor(exec);
            dummyCmd.setTabCompleter(exec);
        } else getLogger().warning("Command 'dummy' is not declared in plugin.yml.");

        // KO / PainRP (docs/gameplay/KO_ET_MORT_RP.md) : zones RP, hôpital, appel à l'aide, ATA.
        PluginCommand zoneRpCmd = getCommand("zonerp");
        if (zoneRpCmd != null) {
            com.reborn.shinobicore.ko.zone.ZoneRpCommand exec =
                    new com.reborn.shinobicore.ko.zone.ZoneRpCommand(trainingZones);
            zoneRpCmd.setExecutor(exec);
            zoneRpCmd.setTabCompleter(exec);
        } else getLogger().warning("Command 'zonerp' is not declared in plugin.yml.");
        PluginCommand duelCmd = getCommand("duel");
        if (duelCmd != null) {
            com.reborn.shinobicore.duel.DuelCommand exec = new com.reborn.shinobicore.duel.DuelCommand(duelService);
            duelCmd.setExecutor(exec);
            duelCmd.setTabCompleter(exec);
        } else getLogger().warning("Command 'duel' is not declared in plugin.yml.");
        PluginCommand pidCmd = getCommand("pid");
        if (pidCmd != null) {
            com.reborn.shinobicore.character.command.PidCommand exec =
                    new com.reborn.shinobicore.character.command.PidCommand(this);
            pidCmd.setExecutor(exec);
            pidCmd.setTabCompleter(exec);
        } else getLogger().warning("Command 'pid' is not declared in plugin.yml.");
        PluginCommand gradeCmd = getCommand("grade");
        if (gradeCmd != null) {
            com.reborn.shinobicore.character.command.GradeCommand exec =
                    new com.reborn.shinobicore.character.command.GradeCommand(this);
            gradeCmd.setExecutor(exec);
            gradeCmd.setTabCompleter(exec);
        }
        PluginCommand hopitalCmd = getCommand("hopital");
        if (hopitalCmd != null) {
            com.reborn.shinobicore.ko.command.HopitalCommand exec =
                    new com.reborn.shinobicore.ko.command.HopitalCommand(this);
            hopitalCmd.setExecutor(exec);
            hopitalCmd.setTabCompleter(exec);
        } else getLogger().warning("Command 'hopital' is not declared in plugin.yml.");
        PluginCommand aideCmd = getCommand("aide");
        if (aideCmd != null) {
            aideCmd.setExecutor(new com.reborn.shinobicore.ko.command.AideCommand(this));
        } else getLogger().warning("Command 'aide' is not declared in plugin.yml.");
        PluginCommand infCmd = getCommand("infirmerie");
        if (infCmd != null) infCmd.setExecutor((s, cmd, l, args) -> {
            if (s instanceof org.bukkit.entity.Player pl) staffPanel.infirmerie().open(pl);
            return true;
        });
        else getLogger().warning("Command 'infirmerie' is not declared in plugin.yml.");
        for (String c : new String[]{"garde", "staffchat", "signaler"}) {
            PluginCommand pc = getCommand(c);
            if (pc != null) pc.setExecutor(new com.reborn.shinobicore.staff.panel.StaffPanelCommands(staffPanel));
            else getLogger().warning("Command '" + c + "' is not declared in plugin.yml.");
        }
        PluginCommand paumeCmd = getCommand("paume");
        if (paumeCmd != null) {
            com.reborn.shinobicore.medic.command.PaumeCommand exec =
                    new com.reborn.shinobicore.medic.command.PaumeCommand(this);
            paumeCmd.setExecutor(exec);
            paumeCmd.setTabCompleter(exec);
        } else getLogger().warning("Command 'paume' is not declared in plugin.yml.");
        PluginCommand ataCmd = getCommand("ata");
        if (ataCmd != null) {
            com.reborn.shinobicore.ko.ata.AtaCommand exec =
                    new com.reborn.shinobicore.ko.ata.AtaCommand(this);
            ataCmd.setExecutor(exec);
            ataCmd.setTabCompleter(exec);
        } else getLogger().warning("Command 'ata' is not declared in plugin.yml.");

        // Météo visuelle (mod client) — actif aussi en mode build.
        PluginCommand meteoCmd = getCommand("meteo");
        if (meteoCmd != null) {
            com.reborn.shinobicore.meteo.MeteoCommand meteo = new com.reborn.shinobicore.meteo.MeteoCommand(this);
            this.meteoCommand = meteo;
            meteoCmd.setExecutor(meteo);
            meteoCmd.setTabCompleter(meteo);
            Bukkit.getPluginManager().registerEvents(meteo, this);
        } else getLogger().warning("Command 'meteo' is not declared in plugin.yml.");

        // Tab-completion for /shinobi (a.k.a. /sc) \u2014 top-level subcommands,
        // itemgive registry tokens, CHARACTER names for heal/chakra (these
        // take a character name, not a player name!), percentage presets,
        // and welcome on|off.
        PluginCommand shinobiCmd = getCommand("shinobi");
        if (shinobiCmd != null) {
            shinobiCmd.setTabCompleter((sender, command, alias, args) -> {
                if (args.length == 1) {
                    java.util.List<String> subs = new java.util.ArrayList<>(
                            java.util.List.of("help", "chakra", "drop", "welcome", "competences"));
                    if (sender.hasPermission("shinobicore.staff")) {
                        subs.add("roll");
                        subs.add("overdraw");
                    }
                    if (sender.hasPermission("shinobicore.admin")) {
                        subs.addAll(java.util.List.of("reload", "heal", "itemgive"));
                    }
                    return prefixFilter(subs, args[0]);
                }
                String sub = args[0].toLowerCase();
                switch (sub) {
                    case "itemgive", "give" -> {
                        if (args.length == 2) {
                            // Original-case tokens, case-insensitive match.
                            return prefixFilter(itemGiveRegistry.tokens(), args[1]);
                        }
                    }
                    case "heal", "chakra" -> {
                        // Argument is a CHARACTER name across every loaded
                        // roster \u2014 not a player name.
                        if (args.length == 2
                                && sender.hasPermission("shinobicore.admin")) {
                            return prefixFilter(loadedCharacterNames(), args[1]);
                        }
                        if (args.length == 3) {
                            return prefixFilter(
                                    java.util.List.of("25", "50", "75", "100"), args[2]);
                        }
                    }
                    case "welcome" -> {
                        if (args.length == 2) {
                            return prefixFilter(java.util.List.of("on", "off"), args[1]);
                        }
                    }
                    case "roll", "jet" -> {
                        if (args.length == 2) return prefixFilter(loadedCharacterNames(), args[1]);
                        if (args.length == 3) {
                            java.util.List<String> sn = new java.util.ArrayList<>();
                            for (var sk : com.reborn.shinobicore.skill.Skill.values()) sn.add(sk.displayName());
                            return prefixFilter(sn, args[2]);
                        }
                        if (args.length == 4) {
                            return prefixFilter(
                                    com.reborn.shinobicore.skill.RollService.presetNames(), args[3]);
                        }
                    }
                    case "competences", "compétences", "skills" -> {
                        if (args.length == 2) {
                            java.util.List<String> sn = new java.util.ArrayList<>();
                            sn.add("give");
                            for (var sk : com.reborn.shinobicore.skill.Skill.values()) sn.add(sk.displayName());
                            return prefixFilter(sn, args[1]);
                        }
                        if (args.length == 3) {
                            return prefixFilter(java.util.List.of("1", "2", "3", "5"), args[2]);
                        }
                    }
                    case "overdraw", "surcharge" -> {
                        if (args.length == 2) return prefixFilter(loadedCharacterNames(), args[1]);
                        if (args.length == 3) return prefixFilter(java.util.List.of("500", "1000", "2000"), args[2]);
                    }
                    default -> { }
                }
                return java.util.List.of();
            });
        }

        // 9. API seam \u2014 publish the engine services through Bukkit's
        //    ServicesManager. Dependents compile against the interfaces
        //    in com.reborn.shinobicore.api and resolve them here; the
        //    concrete accessors below remain as an @Internal facade.
        var services = getServer().getServicesManager();
        services.register(com.reborn.shinobicore.api.CharacterService.class,
                characterManager, this, org.bukkit.plugin.ServicePriority.Normal);
        services.register(com.reborn.shinobicore.api.ResourceService.class,
                chakraManager, this, org.bukkit.plugin.ServicePriority.Normal);
        services.register(com.reborn.shinobicore.api.KoService.class,
                koManager, this, org.bukkit.plugin.ServicePriority.Normal);
        services.register(com.reborn.shinobicore.api.SkillService.class,
                new com.reborn.shinobicore.skill.SkillServiceImpl(),
                this, org.bukkit.plugin.ServicePriority.Normal);
        services.register(com.reborn.shinobicore.api.HudService.class,
                cooldownHud, this, org.bukkit.plugin.ServicePriority.Normal);
        services.register(com.reborn.shinobicore.api.ItemGiveService.class,
                itemGiveRegistry, this, org.bukkit.plugin.ServicePriority.Normal);
        services.register(com.reborn.shinobicore.api.MobilityService.class,
                mobilityModule, this, org.bukkit.plugin.ServicePriority.Normal);
        services.register(com.reborn.shinobicore.api.ProgressionLadder.class,
                new com.reborn.shinobicore.character.RankLadder(),
                this, org.bukkit.plugin.ServicePriority.Normal);
        services.register(com.reborn.shinobicore.api.XpService.class,
                (com.reborn.shinobicore.api.XpService) (id, source, fallback, mult) -> {
                    var pl = getServer().getPlayer(id);
                    if (pl == null || progression == null) return -1;
                    double base = getConfig().getDouble("progression.gains." + source, fallback);
                    return progression.grant(pl, base * mult, source);
                }, this, org.bukkit.plugin.ServicePriority.Normal);
        services.register(com.reborn.shinobicore.api.StatsService.class,
                statsService, this, org.bukkit.plugin.ServicePriority.Normal);
        services.register(com.reborn.shinobicore.api.CastAttribution.class,
                castAttribution, this, org.bukkit.plugin.ServicePriority.Normal);
        // Emplacements de techniques (24/12) : ce que lancent les touches 1 à 8. Avant le service de combat, qui s'en sert.
        // Livrés éteints : interrupteur « actif » de plugins/ShinobiCore/techniques.yml (/emplacements systeme on|off).
        emplacements = new com.reborn.shinobicore.emplacement.EmplacementsService(this);
        emplacements.demarrer();
        // Porte unique d'un moteur de combat (RebornCombat) : droit d'agir, chakra, stats, KO.
        combat = new com.reborn.shinobicore.combat.CombatServiceImpl(this);
        getServer().getPluginManager().registerEvents(combat, this);
        services.register(com.reborn.shinobicore.api.CombatService.class,
                combat, this, org.bukkit.plugin.ServicePriority.Normal);
        services.register(com.reborn.shinobicore.api.TechniqueRegistry.class,
                techniqueRegistry, this, org.bukkit.plugin.ServicePriority.Normal);
        services.register(com.reborn.shinobicore.api.ServiceRecordService.class,
                serviceRecords, this, org.bukkit.plugin.ServicePriority.Normal);
        // Concrete type too: the world pack needs load()/reload access,
        // which is deliberately NOT on the read-only api interface.
        services.register(com.reborn.shinobicore.technique.AbilityRegistry.class,
                techniqueRegistry, this, org.bukkit.plugin.ServicePriority.Normal);

        // 10. Panel command bridge \u2014 outbound poller that lets the web panel
        //     trigger a short whitelist of console reloads (/nexo reload etc.)
        //     WITHOUT RCON or any inbound port. Disabled unless panel-bridge.
        //     enabled=true with a resolvable HMAC secret. All HTTP is async;
        //     dispatched commands hop back to the main thread.
        this.panelBridge = new com.reborn.shinobicore.panel.PanelBridge(this);
        this.panelBridge.start();

        // Outils staff à la RedLine (14/10) : gel persistant, notes, annonces, écran noir, séisme, mode staff…
        this.outilsStaff = new com.reborn.shinobicore.staff.outils.OutilsStaff(this);
        this.outilsStaff.demarrer();

        // Concentration, étape B (lot 4) : plaques posées par le staff, texte envoyé au seul joueur concentré devant
        // (canal reborn:concentration), outil « Plaques » du Poste de garde, /plaque, plugins/ShinobiCore/plaques.yml.
        this.concentration = new com.reborn.shinobicore.concentration.ConcentrationModule(this);
        this.concentration.demarrer();

        // Byakugan (lot 5, étape B) : vision tenue sur la touche O du mod, droits (clans, yeux), coût, coupure au KO ;
        // reprend /sense dojutsu (clans du Byakugan) et /sense byakugan avant ShinobiSense. Canal reborn:dojutsu.
        this.byakugan = new com.reborn.shinobicore.dojutsu.ByakuganService(this);
        this.byakugan.demarrer();

        // Mudras au clavier et portes scellées (14/11) : barre de 12 mudras du mod composée en temps compté (canal
        // reborn:mudra), dalles qui se lèvent sur la bonne suite, /porte. Livré éteint : interrupteur « actif » de
        // plugins/ShinobiCore/mudras.yml (/porte systeme on|off), pas du config.yml.
        this.mudras = new com.reborn.shinobicore.mudra.MudraModule(this);
        this.mudras.demarrer();

        // Douane (CANDIDATURE_ET_DOUANE.md §3.3-3.10) : aiguillage à la connexion (refus par défaut), monde « douane »,
        // hall, file, bureaux, mode examinateur, /douane, canal reborn:douane. Coupée tant que douane.enabled: false.
        if (!buildMode) {
            this.douane = new com.reborn.shinobicore.douane.DouaneManager(this);
            this.douane.demarrer();
        }

        // Nourriture (GAMEPLAN §12, NOURRITURE.md v3) : registre des modificateurs (reborn:modifs), entreprises
        // (/entreprise), satiété + régénération (reborn:vitals étendu), cuisine, repas, geste « tendre » (/tendre).
        if (!buildMode) {
            this.nourriture = new com.reborn.shinobicore.nourriture.NourritureModule(this);
            this.nourriture.start();
        }

        // Corde de ligotage (20/12) : /ligoter, état en mémoire diffusé par reborn:corde, outil d'essai visuel sans effet
        // de jeu (le mod dessine la corde et la pose).
        this.ligoter = new com.reborn.shinobicore.corde.LigoterService(this);
        this.ligoter.demarrer();

        // Monnaie et banque (GAMEPLAN §19-20, MONNAIE_ET_BANQUE.md, décisions du 15/10) : bourse-objet, compte et
        // guichets, échange garanti, solde du dimanche, vol sur un corps ; /ryo, /banque, /testament.
        if (!buildMode) {
            this.monnaie = new com.reborn.shinobicore.monnaie.MonnaieModule(this);
            this.monnaie.start();
        }

        // Boutiques-lieux (BOUTIQUES.md, décisions du 15/10) : tailleur (essayage sur l'estrade, caméra côté mod) et
        // bazar ; comptoirs à catégories configurables par le staff ; canal reborn:boutique, /boutique.
        if (!buildMode) {
            this.boutiques = new com.reborn.shinobicore.boutique.BoutiqueService(this);
            this.boutiques.start();
        }

        // Factions et sections (FACTION.md, 16/10) : registre, villages d'office, sections, grades de section, charges,
        // caisse et taxe, annonces, invitations ; canal reborn:faction (volet J), /faction.
        if (!buildMode) {
            this.factions = new com.reborn.shinobicore.faction.FactionService(this);
            this.factions.start();
            // Cloche du village et volières (CLOCHE_ET_MISSIVES.md, 16/10) : points posés par le staff, annonces,
            // missives par corbeau ; canal reborn:communication, /cloche /voliere /missive.
            this.communication = new com.reborn.shinobicore.communication.CommService(this);
            this.communication.start();
        }

        // États du joueur (ETATS_JOUEUR.md, refonte codée le 17/10) : service « peut-il X ? » + matrice (etats.yml),
        // suivi chaque tick (journal ETAT, paquet reborn:etat), applicateur unique (vitesse, saut, faim), porte des
        // dégâts (ciblable, peut frapper, défenses), actions longues, prison, /etats. Après tous les détenteurs.
        this.etatsModule = new com.reborn.shinobicore.etat.EtatsModule(this);
        this.etatsModule.demarrer();

        getLogger().info("ShinobiCore enabled \u2014 mobility + character + chakra systems online.");
    }

    @Override
    public void onDisable() {
        // Restore any staff builder to survival + their real RP inventory
        // BEFORE the flush below, so the capture records the survival
        // inventory rather than creative build junk.
        if (panelBridge != null) panelBridge.stop();
        if (synchroPersonnages != null) synchroPersonnages.arreter();
        // Douane d'abord : les examinateurs reviennent à leur point avant la sauvegarde des personnages.
        if (douane != null) douane.arreter();
        if (etatsModule != null) etatsModule.arreter();
        if (outilsStaff != null) outilsStaff.arreter();
        if (nourriture != null) nourriture.stop();
        if (ligoter != null) ligoter.arreter();
        if (monnaie != null) monnaie.stop();
        if (boutiques != null) boutiques.stop();
        if (communication != null) communication.stop();
        if (factions != null) factions.stop();
        if (vitalsPush != null) vitalsPush.stop();
        if (progression != null) progression.stop();
        if (deathScene != null) deathScene.stop();
        if (corps != null) corps.stop();
        if (staffBuild != null) staffBuild.restoreAll();
        // Duels en cours : chacun retrouve PV / chakra d'avant le duel avant le flush.
        if (duelService != null) duelService.stop();
        // Entraînements en cours : remettre PV / chakra d'entrée avant le flush.
        if (trainingZones != null) trainingZones.stop();
        // Flush live player state (HP / chakra / position / inventory)
        // before the roster save so graceful shutdowns preserve the
        // moment-to-moment session rather than the last ticker tick.
        if (characterAutoSave != null) {
            characterAutoSave.flushAll();
            characterAutoSave.stop();
        }
        if (characterManager != null) {
            for (var entry : characterManager.rosterView().entrySet()) {
                characterManager.saveAll(entry.getKey());
            }
        }
        if (meditationManager != null) meditationManager.shutdown();
        if (noCharacterLockdown != null) noCharacterLockdown.stop();
        if (tabList != null) tabList.stop();
        if (loreCalendar != null) loreCalendar.stop();
        if (cooldownHud != null) cooldownHud.stop();
        if (chakraDisplay != null) chakraDisplay.stop();
        if (mobilityModule != null) mobilityModule.disable();
        if (chakraManager != null) chakraManager.stop();
        if (characterManager != null) characterManager.stopWelcomeTicker();
        if (rpInventory != null) rpInventory.flush();
        if (porterManager != null) porterManager.stop();
        if (douleurManager != null) douleurManager.stop();
        if (injuryHealer != null) injuryHealer.stop();
        if (koManager != null) koManager.stop();
        if (ataManager != null) ataManager.stop();
        if (palmHealing != null) palmHealing.stopAll();
        if (koHudSync != null) koHudSync.stop();
        if (staffPanel != null) staffPanel.infirmerie().stop();
        if (concentration != null) concentration.arreter();
        if (byakugan != null) byakugan.arreter();
        if (mudras != null) mudras.arreter();
        if (emplacements != null) emplacements.arreter();
        if (exhaustionManager != null) exhaustionManager.stop();
        if (dummyManager != null) dummyManager.save();
        if (cinematicManager != null) cinematicManager.shutdown();
        if (medicArmoirManager != null) medicArmoirManager.stop();
        if (serviceLogStore != null) serviceLogStore.stop();
        if (characterRepository != null) characterRepository.close();
        com.reborn.shinobicore.journal.JournalDemarrage.arreter(journal);
        getLogger().info("ShinobiCore disabled.");
    }

    /**
     * Reload everything that reads from {@code config.yml}. Used by both
     * {@code /shinobi reload} and {@code /sc reload}.
     */
    public void reloadAll(CommandSender to) {
        reloadConfig();
        // Stat levers are hot-reloadable: re-read, then re-derive every loaded pool.
        com.reborn.shinobicore.stats.StatFormulas.load(getConfig().getConfigurationSection("stats"));
        com.reborn.shinobicore.stats.GradeRules.load(getConfig().getConfigurationSection("grades"));
        if (characterManager != null) {
            for (var roster : characterManager.rosterView().values()) {
                for (var c : roster) com.reborn.shinobicore.stats.StatsServiceImpl.pushIfOnline(c);
            }
        }
        if (chakraManager       != null) chakraManager.reloadConfig();
        if (chakraDisplay       != null) chakraDisplay.reloadConfig();
        if (cooldownHud         != null) cooldownHud.reloadConfig();
        if (noCharacterLockdown != null) noCharacterLockdown.reloadConfig();
        if (loreCalendar        != null) loreCalendar.reloadConfig();
        if (tabList             != null) tabList.reloadConfig();
        if (characterSelect     != null) characterSelect.reloadConfig();
        if (optimization        != null) optimization.apply();
        if (nourriture          != null) nourriture.reload();
        if (monnaie             != null) monnaie.reload();
        if (boutiques           != null) boutiques.recharger();
        if (etatsModule         != null) etatsModule.service().charger();
        if (douane              != null) douane.recharger();
        if (concentration       != null) concentration.plaques().recharger();
        if (byakugan            != null) byakugan.recharger();
        if (mudras              != null) mudras.recharger();
        if (emplacements        != null) emplacements.recharger();
        if (to != null) {
            to.sendMessage(Component.text("Configuration ShinobiCore rechargée.", NamedTextColor.GREEN));
        }
    }

    /* -------------------------------------------------- /shinobi command */

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command cmd,
                             @NotNull String label, @NotNull String[] args) {
        if (!"shinobi".equalsIgnoreCase(cmd.getName())) return false;

        if (args.length == 0 || "help".equalsIgnoreCase(args[0])) {
            // RP-related commands are intentionally NOT listed here —
            // /me, /rencontrer, /meditation are discoverable through
            // roleplay, not through a command-list dump. Players see
            // only the tooling that supports core gameplay (character
            // picker) plus the social commands. Jutsu / techniques /
            // mobility commands are surfaced by the ShinobiAbilities
            // plugin's own /help. Staff additionally see admin entries.
            sender.sendMessage(Component.text("Commandes ShinobiCore :", NamedTextColor.GOLD));
            sender.sendMessage(Component.text("  /character",  NamedTextColor.YELLOW));
            sender.sendMessage(Component.text("  /me",         NamedTextColor.YELLOW));
            sender.sendMessage(Component.text("  /rencontrer", NamedTextColor.YELLOW));
            sender.sendMessage(Component.text("  /amitier",    NamedTextColor.YELLOW));
            sender.sendMessage(Component.text("  /sc competences", NamedTextColor.YELLOW));
            if (sender.hasPermission("shinobicore.staff")) {
                sender.sendMessage(Component.text("Staff :", NamedTextColor.AQUA));
                sender.sendMessage(Component.text("  /sc roll <perso> <compétence> [difficulté] <texte>", NamedTextColor.GRAY));
                sender.sendMessage(Component.text("  /sc overdraw <perso> <montant>", NamedTextColor.GRAY));
            }
            if (sender.hasPermission("shinobicore.admin")) {
                sender.sendMessage(Component.text("Admin :", NamedTextColor.LIGHT_PURPLE));
                sender.sendMessage(Component.text("  /sc reload",                      NamedTextColor.GRAY));
                sender.sendMessage(Component.text("  /sc itemgive <objet>",            NamedTextColor.GRAY));
                sender.sendMessage(Component.text("  /sc heal <perso> <%>",            NamedTextColor.GRAY));
                sender.sendMessage(Component.text("  /sc chakra <perso> <%>",          NamedTextColor.GRAY));
            }
            return true;
        }

        if ("reload".equalsIgnoreCase(args[0])) {
            if (!sender.hasPermission("shinobicore.admin")) {
                sender.sendMessage(Component.text("Permission insuffisante.", NamedTextColor.RED));
                return true;
            }
            reloadAll(sender);
            return true;
        }

        // /sc itemgive <name> — unified handout for every custom item
        // the plugin ships. Replaces /grappin, /zipline, /learnshelf,
        // /sac give, /medic armoir, /medic bookall, /medic give.
        if ("itemgive".equalsIgnoreCase(args[0])
                || "give".equalsIgnoreCase(args[0])) {
            if (!sender.hasPermission("shinobicore.admin")) {
                sender.sendMessage(Component.text("Permission insuffisante.",
                        NamedTextColor.RED));
                return true;
            }
            if (!(sender instanceof Player p)) {
                sender.sendMessage(Component.text(
                        "Cette commande nécessite un joueur.",
                        NamedTextColor.RED));
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage(Component.text(
                        "Usage : /sc itemgive <objet>", NamedTextColor.GRAY));
                return true;
            }
            String token = args[1];
            ItemGiveRegistry.GiveResult res = itemGiveRegistry.give(p, token);
            if (res == null) {
                sender.sendMessage(Component.text(
                        "Objet inconnu : " + token, NamedTextColor.RED));
                return true;
            }
            // Barre 1-9, puis sac, puis sol — jamais les cases cachées 9-35 (inventaire du 13/10).
            com.reborn.shinobicore.inventory.InventoryManager.donner(p, res.item());
            p.sendMessage(Component.text(
                    res.label() + " ajouté à ton inventaire.",
                    NamedTextColor.GREEN));
            return true;
        }

        // /sc roll <perso> <compétence> [difficulté] <narration> — GM skill check.
        // Placed before the player gate so a staff console can roll too.
        if ("roll".equalsIgnoreCase(args[0]) || "jet".equalsIgnoreCase(args[0])) {
            return com.reborn.shinobicore.skill.SkillCommands.handleRoll(this, sender, args);
        }

        // /sc overdraw <perso> <montant> — staff: force chakra debt (demo +
        // GM narrative tool for inflicting exhaustion).
        if ("overdraw".equalsIgnoreCase(args[0]) || "surcharge".equalsIgnoreCase(args[0])) {
            return com.reborn.shinobicore.chakra.ExhaustionManager.handleOverdraw(this, sender, args);
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Cette sous-commande nécessite un joueur.", NamedTextColor.RED));
            return true;
        }

        // /sc competences [<compétence> <points> | give <perso> <points>]
        if ("competences".equalsIgnoreCase(args[0]) || "compétences".equalsIgnoreCase(args[0])
                || "skills".equalsIgnoreCase(args[0])) {
            return com.reborn.shinobicore.skill.SkillCommands.handleSkills(this, player, args);
        }

        if ("chakra".equalsIgnoreCase(args[0])) {
            // Two forms:
            //   /sc chakra                — print self's current chakra
            //   /sc chakra <char> <pct>   — admin restore (sets to pct% of max)
            if (args.length >= 3) {
                if (!sender.hasPermission("shinobicore.admin")) {
                    sender.sendMessage(Component.text(
                            "Permission insuffisante.", NamedTextColor.RED));
                    return true;
                }
                handleStatRestore(sender, args[1], args[2], /*hp=*/false);
                return true;
            }
            var pool = chakraManager.get(player);
            player.sendMessage(Component.text(
                    "Chakra : " + String.format("%.1f", pool.current())
                            + " / " + String.format("%.1f", pool.max()),
                    NamedTextColor.AQUA));
            return true;
        }

        if ("heal".equalsIgnoreCase(args[0])) {
            if (!sender.hasPermission("shinobicore.admin")) {
                sender.sendMessage(Component.text(
                        "Permission insuffisante.", NamedTextColor.RED));
                return true;
            }
            if (args.length < 3) {
                sender.sendMessage(Component.text(
                        "Usage : /sc heal <Personnage> <Pourcent (0-100)>",
                        NamedTextColor.RED));
                return true;
            }
            handleStatRestore(sender, args[1], args[2], /*hp=*/true);
            return true;
        }

        // /sc drop — drops anyone (or any dummy) the player is carrying.
        // Backup for the sneak-to-drop hook, which the vanilla client
        // sometimes suppresses while a passenger is on top of the player.
        if ("drop".equalsIgnoreCase(args[0])
                || "deposer".equalsIgnoreCase(args[0])
                || "déposer".equalsIgnoreCase(args[0])) {
            if (porterManager != null) porterManager.dropEverything(player);
            player.sendMessage(Component.text(
                    "Tu déposes ce que tu portais.", NamedTextColor.GRAY));
            return true;
        }

        // /sc welcome on|off — toggles the per-character welcome reminder.
        // Intentionally undocumented in /sc help: the only discovery
        // surface is the "[Ne plus afficher ce message]" button rendered
        // at the end of the welcome message itself, which runs
        // "/sc welcome off" via a runCommand click event.
        if ("welcome".equalsIgnoreCase(args[0])) {
            var active = characterManager.getActive(player.getUniqueId());
            if (active == null) {
                player.sendMessage(Component.text(
                        "Aucun personnage actif.", NamedTextColor.RED));
                return true;
            }
            String mode = args.length >= 2 ? args[1].toLowerCase() : "off";
            switch (mode) {
                case "off" -> {
                    active.setWelcomeDisabled(true);
                    characterRepository.save(active);
                    player.sendMessage(Component.text(
                            "Rappels de bienvenue désactivés pour ce personnage.",
                            NamedTextColor.GRAY));
                }
                case "on" -> {
                    active.setWelcomeDisabled(false);
                    characterRepository.save(active);
                    player.sendMessage(Component.text(
                            "Rappels de bienvenue réactivés pour ce personnage.",
                            NamedTextColor.GRAY));
                }
                default -> player.sendMessage(Component.text(
                        "Usage : /sc welcome on|off", NamedTextColor.RED));
            }
            return true;
        }

        sender.sendMessage(Component.text("Sous-commande inconnue. Essaie /sc help", NamedTextColor.RED));
        return true;
    }

    /* ----------------------------------------------- tab-complete helpers */

    /** Names of every loaded character, alphabetical, deduplicated. */
    private java.util.List<String> loadedCharacterNames() {
        java.util.TreeSet<String> names =
                new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (var roster : characterManager.rosterView().values()) {
            for (var c : roster) names.add(c.name());
        }
        return new java.util.ArrayList<>(names);
    }

    /** Case-insensitive prefix filter preserving original casing. */
    private static java.util.List<String> prefixFilter(
            java.util.List<String> options, String prefix) {
        String low = prefix == null ? "" : prefix.toLowerCase();
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String o : options) {
            if (o.toLowerCase().startsWith(low)) out.add(o);
        }
        return out;
    }

    /* -------------------------------------------- /sc heal & /sc chakra */

    /**
     * Resolve {@code charName} across every loaded roster + every
     * online player's roster, then bump the chosen stat to
     * {@code pct%} of its max. When the heal pushes the player above
     * the KO heal threshold, {@link com.reborn.shinobicore.ko.KoManager#checkHealRevive}
     * wakes them on the next tick.
     *
     * @param hp true → heal HP, false → restore chakra
     */
    private void handleStatRestore(CommandSender sender, String charName,
                                   String pctRaw, boolean hp) {
        double pct;
        try { pct = Double.parseDouble(pctRaw); }
        catch (NumberFormatException ex) {
            sender.sendMessage(Component.text(
                    "Pourcentage invalide : " + pctRaw, NamedTextColor.RED));
            return;
        }
        if (pct < 0) pct = 0;
        if (pct > 100) pct = 100;
        double frac = pct / 100.0;

        // Search loaded characters across every player. Case-insensitive
        // exact match.
        com.reborn.shinobicore.character.ShinobiCharacter target = null;
        java.util.UUID owner = null;
        for (var entry : characterManager.rosterView().entrySet()) {
            for (var c : entry.getValue()) {
                if (c.name().equalsIgnoreCase(charName)) {
                    target = c;
                    owner = entry.getKey();
                    break;
                }
            }
            if (target != null) break;
        }

        // Dummy fallback — if nothing matches a real character, look
        // for a Dummy NPC of that name. /sc heal/chakra should work on
        // dummies too so test loops don't need a separate command.
        if (target == null && dummyManager != null) {
            var d = dummyManager.byName(charName);
            if (d != null) {
                if (hp) {
                    d.setCurrentHp(d.maxHp() * frac);
                } else {
                    d.setCurrentChakra(d.maxChakra() * frac);
                }
                dummyManager.save();
                dummyManager.refreshVisual(d);
                sender.sendMessage(Component.text(
                        (hp ? "PV " : "Chakra ")
                                + "du dummy " + d.name() + " : "
                                + String.format("%.0f%%", pct),
                        NamedTextColor.GREEN));
                return;
            }
        }

        if (target == null) {
            sender.sendMessage(Component.text(
                    "Aucun personnage trouvé pour : " + charName,
                    NamedTextColor.RED));
            return;
        }

        if (hp) {
            double newHp = target.maxHp() * frac;
            target.setCurrentHp(newHp);
            // Mirror to live player attribute if they're online.
            org.bukkit.entity.Player p = Bukkit.getPlayer(owner);
            if (p != null && p.isOnline()) {
                p.setHealth(Math.min(newHp, p.getMaxHealth()));
                if (koManager != null) koManager.checkHealRevive(p);
            }
        } else {
            double newCh = target.chakra().max() * frac;
            target.chakra().setCurrent(newCh);
        }
        characterRepository.save(target);
        sender.sendMessage(Component.text(
                (hp ? "PV " : "Chakra ")
                        + "de " + target.name() + " : "
                        + String.format("%.0f%%", pct),
                NamedTextColor.GREEN));
    }

    /* ---------------------------------------------------------- accessors
     *
     * @Internal facade. The stable contract is the interface set in
     * com.reborn.shinobicore.api, resolved via Bukkit's ServicesManager.
     * These concrete accessors remain for Core-internal wiring and
     * backwards compatibility; they may change without notice. Do not
     * add new cross-module call sites against them.
     */

    @com.reborn.shinobicore.api.Internal
    public static ShinobiCore get() { return instance; }
    /** Core's own screen router (character/KO/medic/rencontrer GUIs). */
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.gui.CoreGuiRouter coreGui() { return coreGuiRouter; }
    /** Staff builder creative-mode manager (guards the inventory snapshot). */
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.staff.StaffBuildManager staffBuild() { return staffBuild; }
    /** True while {@code player} is in staff build mode — capture sites
     *  (auto-save) skip these players so creative junk never overwrites
     *  the character's RP inventory. */
    @com.reborn.shinobicore.api.Internal
    public boolean isStaffBuilding(java.util.UUID playerId) {
        return staffBuild != null && staffBuild.isBuilding(playerId);
    }
    /** Givable-item registry — addon plugins register their own
     *  {@code /sc itemgive} tokens here at boot. */
    @com.reborn.shinobicore.api.Internal
    public ItemGiveRegistry itemGive() { return itemGiveRegistry; }

    /** Cartes de la carte du monde (places.yml) — null avant l'init. Lu par la Boutique. */
    public com.reborn.shinobicore.map.PlaceRegistry places() { return placeRegistry; }
    @com.reborn.shinobicore.api.Internal
    public CharacterRepository characterRepository() { return characterRepository; }
    @com.reborn.shinobicore.api.Internal
    public CharacterManager characters() { return characterManager; }

    private com.reborn.shinobicore.character.PlayerIdRegistry playerIdRegistry;

    /** Index des Player ID (player-ids.yml) — null avant l'init. */
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.character.PlayerIdRegistry playerIds() { return playerIdRegistry; }

    /** Technique catalog (engine-owned, filled by the world pack). */
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.technique.AbilityRegistry techniques() { return techniqueRegistry; }

    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.stats.StatsServiceImpl stats() { return statsService; }

    /** États de service des personnages (fiche shinobi v2). */
    public com.reborn.shinobicore.fiche.ServiceRecords serviceRecords() { return serviceRecords; }

    public com.reborn.shinobicore.inventory.InventoryManager rpInventory() { return rpInventory; }

    /** Manager du test de la feuille (tirage de nature pondéré par le clan). */
    public com.reborn.shinobicore.character.LeafTestManager leafTest() { return leafTest; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.character.select.CharacterSelectManager characterSelect() { return characterSelect; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.character.sync.SynchroPersonnages synchroPersonnages() { return synchroPersonnages; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.chakra.ExhaustionManager exhaustion() { return exhaustionManager; }
    @com.reborn.shinobicore.api.Internal
    public ChakraManager chakra() { return chakraManager; }
    @com.reborn.shinobicore.api.Internal
    public ChakraDisplay chakraDisplay() { return chakraDisplay; }
    @com.reborn.shinobicore.api.Internal
    public ShinobiMobilityModule mobility() { return mobilityModule; }
    @com.reborn.shinobicore.api.Internal
    public CooldownHud cooldownHud() { return cooldownHud; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.sit.SitListener sit() { return sitListener; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.sit.PostureManager posture() { return postureManager; }
    @com.reborn.shinobicore.api.Internal
    public MeditationManager meditation() { return meditationManager; }
    @com.reborn.shinobicore.api.Internal
    public NoCharacterLockdown noCharacterLockdown() { return noCharacterLockdown; }
    @com.reborn.shinobicore.api.Internal
    public ChatInputManager chatInputs() { return chatInputs; }
    @com.reborn.shinobicore.api.Internal
    public LoreCalendar loreCalendar() { return loreCalendar; }
    @com.reborn.shinobicore.api.Internal
    public TabListManager tabList() { return tabList; }
    @com.reborn.shinobicore.api.Internal
    public RencontrerManager rencontrer() { return rencontrer; }
    @com.reborn.shinobicore.api.Internal
    public FriendshipManager friendships() { return friendships; }
    @com.reborn.shinobicore.api.Internal
    public VisibilityManager visibility() { return visibility; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.ko.KoManager ko() { return koManager; }
    /** Douleur (PV sous le seuil, avant le KO). */
    public com.reborn.shinobicore.ko.DouleurManager douleur() { return douleurManager; }
    public com.reborn.shinobicore.ko.zone.TrainingZones trainingZones() { return trainingZones; }

    private com.reborn.shinobicore.duel.DuelService duelService;

    /** Duel consenti n'importe où ({@code /duel}, canal reborn:duel). */
    public com.reborn.shinobicore.duel.DuelService duels() { return duelService; }
    public com.reborn.shinobicore.ko.HospitalRegistry hospitals() { return hospitals; }
    public com.reborn.shinobicore.ko.ata.AtaManager ata() { return ataManager; }

    private com.reborn.shinobicore.ko.VolonteQte volonte;

    private com.reborn.shinobicore.stats.Progression progression;
    private com.reborn.shinobicore.ko.action.CorpsService corps;
    private com.reborn.shinobicore.ko.action.DeathScene deathScene;

    /** KO-7 : actions sur un corps (gorge, porter, RPK, achever, exécutions). */
    public com.reborn.shinobicore.ko.action.CorpsService corps() { return corps; }

    /** KO-7 : scène de mort (le joueur reste spectateur de son corps). */
    public com.reborn.shinobicore.ko.action.DeathScene deathScene() { return deathScene; }

    private com.reborn.shinobicore.medic.yeux.YeuxService yeuxService;

    /** Chirurgie des yeux : {@code yeux().eyes(uuid)}, {@code yeux().hasWorkingEye(uuid, "sharingan")}. */
    public com.reborn.shinobicore.medic.yeux.YeuxService yeux() { return yeuxService; }

    /** XP, niveaux et points de stats par niveau. */
    public com.reborn.shinobicore.stats.Progression progression() { return progression; }

    /** KO-5 : QTE « Volonté » (relèves, second souffle). */
    public com.reborn.shinobicore.ko.VolonteQte volonte() { return volonte; }
    public com.reborn.shinobicore.medic.PalmHealing palm() { return palmHealing; }
    public com.reborn.shinobicore.ko.KoHudSync koHud() { return koHudSync; }
    public com.reborn.shinobicore.staff.panel.StaffPanel staffPanel() { return staffPanel; }
    /** Lot 4 : plaques lues en concentration (null avant le démarrage). */
    public com.reborn.shinobicore.concentration.ConcentrationModule concentration() { return concentration; }
    /** Lot 5 : le Byakugan (null avant le démarrage). */
    public com.reborn.shinobicore.dojutsu.ByakuganService byakugan() { return byakugan; }
    /** Mudras au clavier et portes scellées (null avant le démarrage) : API {@code guider}, {@code annuler}, {@code enCours}. */
    public com.reborn.shinobicore.mudra.MudraModule mudras() { return mudras; }
    /** Emplacements de techniques (null avant la fin du démarrage) : {@code actif}, {@code duCombat} pour les autres plugins. */
    public com.reborn.shinobicore.emplacement.EmplacementsService emplacements() { return emplacements; }
    /** Fiche des stats et jetons de réinitialisation du compte. */
    public com.reborn.shinobicore.stats.StatsChannel statsChannel() { return statsChannel; }
    private final com.reborn.shinobicore.jetons.JetonsService jetons = new com.reborn.shinobicore.jetons.JetonsService(this);
    /** Don de jetons par le staff : Poste de garde, {@code /emplacements jeton} et {@code /stats jeton}. */
    public com.reborn.shinobicore.jetons.JetonsService jetons() { return jetons; }

    public com.reborn.shinobicore.meteo.MeteoCommand meteo() { return meteoCommand; }
    /** Journal universel (14/10) ; les add-ons passent par le service {@code JournalService}. */
    public com.reborn.shinobicore.journal.JournalServiceImpl journal() { return journal; }
    public com.reborn.shinobicore.staff.outils.OutilsStaff outilsStaff() { return outilsStaff; }
    /** Douane en jeu ; null en mode build ou avant l'init. */
    public com.reborn.shinobicore.douane.DouaneManager douane() { return douane; }

    private com.reborn.shinobicore.nourriture.NourritureModule nourriture;
    private com.reborn.shinobicore.corde.LigoterService ligoter;

    /** Corde de ligotage (20/12) ; null avant l'init. */
    public com.reborn.shinobicore.corde.LigoterService ligoter() { return ligoter; }

    /** Nourriture, satiété, entreprises, modificateurs (14/10) ; null en mode build ou avant l'init. */
    public com.reborn.shinobicore.nourriture.NourritureModule nourriture() { return nourriture; }

    private com.reborn.shinobicore.monnaie.MonnaieModule monnaie;

    /** Monnaie et banque (15/10) ; null en mode build ou avant l'init. */
    public com.reborn.shinobicore.monnaie.MonnaieModule monnaie() { return monnaie; }

    private com.reborn.shinobicore.boutique.BoutiqueService boutiques;

    private com.reborn.shinobicore.faction.FactionService factions;

    /** Factions et sections (16/10) ; null en mode build ou avant l'init. */
    public com.reborn.shinobicore.faction.FactionService factions() { return factions; }

    private com.reborn.shinobicore.communication.CommService communication;

    /** Cloche du village et volières (16/10) ; null en mode build ou avant l'init. */
    public com.reborn.shinobicore.communication.CommService communication() { return communication; }

    /** Boutiques-lieux (15/10) ; null en mode build ou avant l'init. */
    public com.reborn.shinobicore.boutique.BoutiqueService boutiques() { return boutiques; }

    private com.reborn.shinobicore.etat.EtatsModule etatsModule;

    /** Service des états du joueur (ETATS_JOUEUR §8), ou null avant l'init. */
    public com.reborn.shinobicore.etat.EtatServiceImpl etats() { return etatsModule == null ? null : etatsModule.service(); }

    /** Fenêtres d'attribution des dégâts (porte des dégâts, §6). */
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.stats.CastAttributionImpl castAttributionImpl() { return castAttribution; }

    /** Porte du moteur de combat (null avant la fin du démarrage). */
    public com.reborn.shinobicore.api.CombatService combat() { return combat; }

    /** Registre des modificateurs (ETATS_JOUEUR §4.4), ou null. */
    public com.reborn.shinobicore.modificateur.ModificateurRegistry modificateurs() {
        return nourriture == null ? null : nourriture.modifs();
    }
    public com.reborn.shinobicore.ko.HospitalBeds beds() { return hospitalBeds; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.ko.action.PorterManager porter() { return porterManager; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.ko.action.KillRequestManager killRequests() { return killRequestManager; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.ko.injury.InjuryHealer injuryHealer() { return injuryHealer; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.dummy.DummyManager dummies() { return dummyManager; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.cinematic.CinematicManager cinematics() { return cinematicManager; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.vanish.VanishManager vanish() { return vanishManager; }
    public com.reborn.shinobicore.emote.EmoteManager emotes() { return emoteManager; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.medic.MedicArmoirManager armoirs() { return medicArmoirManager; }
    @com.reborn.shinobicore.api.Internal
    public com.reborn.shinobicore.medic.TreatmentApplier medicApplier() { return medicApplier; }
}

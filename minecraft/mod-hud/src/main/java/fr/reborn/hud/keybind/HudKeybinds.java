package fr.reborn.hud.keybind;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.List;

/**
 * Les touches Reborn (carte réduite du 15/10, docs/technique/MOD_HUD.md §2) : K fiche, M carte, R interaction,
 * F ramasser, Z dégainer, B radio (maintenir = parler, appui bref = écran de l'escouade), H portée de la voix (31/10),
 * Entrée / Retour, « . » animations (démarches et émotes), Alt gauche regard libre, F1 cinéma, P photo (la galerie
 * s'ouvre depuis le mode photo), G dash, C parade ; F7 (staff) est dans {@code StaffClient}, N (OST) dans mod-ost.
 * La <b>vue</b> est la
 * touche vanilla « Changer de vue » (F5) : en caméra Reborn elle bascule épaule ↔ 1ʳᵉ personne. Éditeur de HUD et
 * viseur : Échap → Interface ; caméra : Réglages → Caméra ; personnage : Échap (carte d'identité) ; course de chakra :
 * touche X seule (le triple appui sur le sprint est retiré le 16/10). Lot 3 (05/11) : Y concentration, I couper le
 * micro, couper le son et appuyer pour parler sans touche (les trois dernières fusionnées avec Plasmo Voice,
 * {@link TouchesPlasmo}).
 *
 * <p>Catégorie « Reborn » ({@link RebornKeyCategory}) dans le menu Commandes vanilla ; tout reste réglable dans
 * Réglages → Contrôles ({@code ControlsTab}, qui itère {@link #REBORN_KEYS}). Les anciens défauts des joueurs existants
 * sont migrés une fois par {@link TouchesMigration}.
 */
public final class HudKeybinds {

    /** Exposée pour que l'écran Photo affiche/teste la touche de sortie. */
    public static KeyMapping PHOTO;

    /** Garde / parade timée (touche dédiée, MAINTENIR = garde, taper à l'impact =
     *  parade). Lue par {@link fr.reborn.hud.combat.CombatInput#tick} via isDown() —
     *  clic droit laissé libre pour les armes/kunai. Rebindable ; avec Reborn Combat, elle et le dash suivent les touches
     *  du mod et ne se montrent plus ({@link TouchesArmes#cachee}). */
    public static KeyMapping PARRY;
    /** Fiche shinobi (stats) — lue aussi par StatsScreen pour se refermer. */
    public static KeyMapping STATS;

    /**
     * Bascule des bandes cinéma / mode sans HUD. Défaut <b>F1</b> : ça remplace
     * le « masquer l'ATH » vanilla (redondant avec le mode CLEAN de Reborn) et
     * ça libère la touche K. Exposée pour {@code KeyboardCinemaMixin}, qui
     * neutralise le F1 vanilla UNIQUEMENT tant que ce bind est resté sur F1.
     */
    public static KeyMapping CINEMA;

    /** Carte du monde (lieux, et « Y aller » pour le staff). M, rebindable. */
    public static KeyMapping MAP;

    /** Duel consenti : accepter / refuser l'invitation affichée (sans effet sans invitation). Rebindables. */
    public static KeyMapping DUEL_ACCEPT, DUEL_REFUSE;

    /**
     * Ramasser l'objet au sol visé (inventaire du 13/10). Défaut <b>F</b> : interceptée par {@code sol/RamasserClient}
     * SEULEMENT quand un objet est visé et que le serveur gère le ramassage ; sinon F garde son rôle (techniques,
     * tyrolienne, grappin). Dégainer / rengainer l'arme de l'étui : <b>Z</b>. Rebindables.
     */
    public static KeyMapping PICKUP, DEGAINER;

    /**
     * Radio en escouades (docs/gameplay/RADIO.md) : <b>B</b> maintenu = parler à l'escouade (la touche est recopiée dans
     * l'activation « radio » de Plasmo Voice, cf. {@code voice/RadioVoix}) ; <b>appui bref</b> (moins de
     * {@link #RADIO_BREF_MS} ms) = écran de l'escouade. Rebindable.
     */
    public static KeyMapping RADIO_PARLER;

    /**
     * Portée de la voix (31/10) : fait tourner les portées de proximité du serveur Plasmo Voice, <b>un cran plus bas</b>
     * à chaque appui (normale → chuchotée → criée → normale : chuchoter tient en un appui, et baisser la voix ne passe
     * plus par la plus grande portée), annoncées en bas à droite ; la couleur du micro suit. À terre : refusée
     * (chuchoter seulement) ; voix refusée par l'état (mort RP, cinématique…) : refusée, avec la raison du serveur. Défaut <b>H</b>, libre : Minecraft 26.2 n'y met que F3 + H (infobulles
     * avancées, raccourci de débogage : géré, il ne déclenche pas les autres touches) ; même lettre au même endroit en
     * AZERTY, QWERTY et QWERTZ (aucune migration ; les autres, I, O, U, sont sous la main droite, et O est la liste d'amis
     * de 26.2) ; hors des touches Reborn, F7 et N compris (H n'est plus l'éditeur de HUD depuis le 15/10), de Plasmo
     * Voice (Alt gauche parler, M micro, V menu) et des mods du modpack vérifiés dans leurs jars (Emotecraft,
     * EntityCulling ; First-person : F6). À portée de l'index gauche depuis ZQSD / WASD. Rebindable.
     */
    public static KeyMapping VOIX_PORTEE;

    /**
     * Ancienne touche du menu d'interaction (défaut R). Déliée par la migration 5 ({@link TouchesMigration#retirerInteraction})
     * si elle est restée sur R et que Concentration a une touche ; gardée (alias de la Concentration) chez un joueur dont
     * Concentration n'a pas de touche, ou qui l'a mise sur une autre touche. Le défaut reste R pour que la migration
     * reconnaisse la valeur d'origine dans {@code options.txt}.
     */
    public static KeyMapping INTERACTION;

    /** Menu des animations (« . ») : démarches et émotes ; la même touche le referme. */
    public static KeyMapping ANIMATIONS;

    /** Dash de combat (G) et regard libre (Alt gauche, maintenu). */
    public static KeyMapping DASH, FREELOOK;

    /** Course de chakra en bascule (X) : un appui la lance, un autre l'arrête ; le triple appui sur le sprint est retiré (16/10). */
    public static KeyMapping COURSE_CHAKRA;

    /** Volet Faction (J, 16/10, FACTION.md) : ta section, ton village, les annonces ; la même touche le referme. */
    public static KeyMapping FACTION;

    /**
     * Concentration (lot 3, 05/11 ; comportement au lot 4 : traces de pas, plaques, menu d'interaction). Défaut : la
     * touche <b>gravée Y</b> (TOUCHES_LIBRES.md) : libre dans Minecraft 26.2, Plasmo Voice, Emotecraft, mod-ost et le
     * modpack, en AZERTY, QWERTY et QWERTZ ; l'index gauche l'atteint en avançant. En QWERTZ, la gravée Y est la position
     * US Z : {@link TouchesMigration} l'y pose (échange avec Dégainer). Catégorie Monde. Touche <b>maintenue</b> : son
     * état physique est relu par {@link fr.reborn.hud.concentration.ModeConcentration} à chaque tick.
     */
    public static KeyMapping CONCENTRATION;

    /**
     * Voix et escouade (lot 3, fusion avec Plasmo Voice, CADRAGE §10) : une seule liaison par action. Ces touches n'ont
     * <b>aucun code d'action</b> chez nous : elles sont recopiées dans les raccourcis de Plasmo Voice (et inversement,
     * {@code voice/PlasmoTouches}), c'est Plasmo qui agit, une seule fois. <b>Couper le micro</b> : I (libre partout, à
     * la même place sur les trois claviers, loin de Y) ; <b>Couper le son</b> et <b>Appuyer pour parler</b> (proximité) :
     * aucune par défaut (la voix est en détection automatique ; Alt gauche reste au Regard libre). Sans Plasmo Voice,
     * elles existent mais ne font rien, et les Paramètres les masquent.
     */
    public static KeyMapping MICRO, SON, PARLER;

    /**
     * Byakugan (lot 5, étape B, 09/11) : <b>O</b>, en bascule. Vanilla 26.2 y met « Amis », déliée et cachée par la
     * migration 4 ; même lettre au même endroit en AZERTY, QWERTY et QWERTZ (la migration 6 applique la règle du clavier aux
     * autres dispositions). Sans le Byakugan (clan, yeux), elle ne fait rien. Lue par {@code ByakuganClient}.
     */
    public static KeyMapping BYAKUGAN;
    /**
     * Barre de mudras (14/11) : un appui demande l'ouverture, un autre referme. U par défaut (libre dans Minecraft et le
     * modpack, voisine de Y / I / O ; même lettre en AZERTY, QWERTY et QWERTZ). Lue par {@code mudra/MudraClient}.
     */
    public static KeyMapping MUDRAS;

    /** Appui plus court que ça sur la touche radio (sans la tenir) = écran de l'escouade. */
    public static final long RADIO_BREF_MS = 250L;
    private static long radioDepuis = -1L;
    private static boolean radioRappel;

    /**
     * Tous les binds Reborn de ce mod, dans l'ordre d'affichage — l'onglet
     * Contrôles ({@code ControlsTab}) les liste pour rebind inline. Rempli à
     * {@link #registerClient()}.
     */
    public static final List<KeyMapping> REBORN_KEYS = new ArrayList<>();

    /**
     * Aucune touche par défaut : le code de {@link InputConstants#UNKNOWN}. En 26.3, -1 ferait une vraie touche « -1 »,
     * lue hors du tableau de SDL à chaque prise de la souris (plantage).
     */
    private static final int AUCUNE = InputConstants.UNKNOWN.getValue();

    private HudKeybinds() {}

    /** Crée + enregistre un bind Reborn (catégorie « Reborn ») et le référence ; {@link #AUCUNE} = aucune touche par défaut. */
    private static KeyMapping bind(String translationKey, int touche) {
        KeyMapping km = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            translationKey, InputConstants.Type.KEYBOARD, touche, RebornKeyCategory.REBORN));
        REBORN_KEYS.add(km);
        return km;
    }

    /**
     * Nom de la touche tel que le clavier du joueur l'affiche (AZERTY : « M » de la carte = touche « ; » US), en
     * majuscules pour les aides en ArcadePix ; {@code def} si la liaison est absente ou vide. À utiliser dans toutes les
     * invites au lieu d'une lettre écrite en dur.
     */
    /**
     * Touche qui ouvre réellement la Concentration : {@link #CONCENTRATION}, ou l'ancienne touche Interaction
     * ({@link #INTERACTION}, gardée par la migration 5) quand Concentration n'a pas de touche (Y déjà prise). Lue par les
     * invites, les aides et les rappels : aucun texte n'écrit « R » en dur.
     */
    public static KeyMapping concentrationEffective() {
        if (CONCENTRATION != null && !CONCENTRATION.isUnbound()) return CONCENTRATION;
        if (INTERACTION != null && !INTERACTION.isUnbound()) return INTERACTION;
        return CONCENTRATION;
    }

    public static String nom(KeyMapping km, String def) {
        if (km == null || km.isUnbound()) return def;
        return km.getTranslatedKeyMessage().getString().toUpperCase(java.util.Locale.ROOT);
    }

    /**
     * Touches dont chaque clic est une action : en jeu, la répétition du clavier les rejouerait tant qu'on les tient
     * ({@code mixin/KeyboardMudraMixin}). Style pris, les cases 1 à 9 lancent des techniques : elles en sont.
     */
    public static boolean sansRepetition(net.minecraft.client.input.KeyEvent e) {
        for (KeyMapping km : new KeyMapping[] {MUDRAS, BYAKUGAN, COURSE_CHAKRA, DASH, PICKUP, DEGAINER, STATS}) if (touche(km, e)) return true;
        if (TouchesArmes.compteLesAppuis(e)) return true;
        var o = Minecraft.getInstance().options;
        if (o == null) return false;
        if (touche(o.keySwapOffhand, e)) return true;   // F tenue après un ramassage ou une exécution échangeait les mains
        if (fr.reborn.hud.armes.ArmesLien.actif()) for (KeyMapping km : o.keyHotbarSlots) if (touche(km, e)) return true;
        return false;
    }

    /** Cette touche du clavier est-elle celle de {@code km} ? Faux si la liaison manque ou n'a pas de touche. */
    public static boolean touche(KeyMapping km, net.minecraft.client.input.KeyEvent e) {
        return km != null && !km.isUnbound() && km.matches(e);
    }

    /** Nom affiché d'une touche fixe ({@code InputConstants.KEY_…}) sur le clavier du joueur. */
    public static String nom(int touche) {
        return InputConstants.Type.KEYBOARD.getOrCreate(touche).getDisplayName().getString().toUpperCase(java.util.Locale.ROOT);
    }

    /** Copie d'une liste d'aides où l'entrée {@code lettre} est remplacée par le nom réel de la touche {@code km}. */
    public static String[][] aides(String[][] items, String lettre, KeyMapping km) {
        String n = nom(km, lettre);
        if (n.equals(lettre)) return items;
        String[][] out = new String[items.length][];
        for (int i = 0; i < items.length; i++) {
            out[i] = lettre.equals(items[i][0]) ? new String[]{n, items[i][1]} : items[i];
        }
        return out;
    }

    /** La caméra Reborn pilote-t-elle la touche « Changer de vue » (F5) ? Sinon F5 reste vanilla. */
    public static boolean vueReborn(Minecraft mc) {
        return mc.player != null && fr.reborn.hud.runtime.RebornSession.rpFeaturesEnabled()
            && !fr.reborn.hud.camera.RebornCamera.INSTANCE.isVanilla()
            && !fr.reborn.hud.immersion.PhotoMode.INSTANCE.isActive();
    }

    /** Menu personnage : sur serveur, ShinobiCore (r)ouvre la sélection ; en solo, l'écran de démonstration. */
    public static void ouvrirPersonnage(Minecraft mc) {
        if (mc.player == null) return;
        if (net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(
                fr.reborn.hud.menu.character.CharacterPayload.ID)) {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                new fr.reborn.hud.menu.character.CharacterPayload("open"));
        } else {
            mc.setScreenAndShow(fr.reborn.hud.menu.character.CharacterScreens.select(mc));
        }
    }

    /**
     * Touche radio, lue chaque tick : tenue au-delà de {@link #RADIO_BREF_MS} = on veut parler (rappel discret si
     * l'on ne peut pas émettre) ; relâchée avant = écran de l'escouade. Plasmo Voice émet de son côté tant qu'elle est
     * tenue (activation « radio » en push-to-talk).
     */
    private static void tickRadio(Minecraft mc) {
        long now = System.currentTimeMillis();
        boolean libre = mc.gui.screen() == null && mc.player != null;
        int clics = 0;
        while (RADIO_PARLER.consumeClick()) clics++;
        boolean tenue = RADIO_PARLER.isDown();
        if (tenue) {
            if (radioDepuis < 0) {
                if (!libre) return;
                radioDepuis = now;
                radioRappel = false;
            } else if (!radioRappel && now - radioDepuis >= RADIO_BREF_MS) {
                radioRappel = true;
                fr.reborn.hud.radio.RadioClient.appuiB();
            }
            return;
        }
        boolean bref = radioDepuis >= 0 ? now - radioDepuis < RADIO_BREF_MS : clics > 0;
        radioDepuis = -1L;
        if (bref && libre) mc.setScreenAndShow(new fr.reborn.hud.radio.RadioScreen());
    }

    /**
     * Touche « Portée de la voix » : un cran plus bas parmi les portées du serveur Plasmo Voice, annoncé en bas à droite
     * (« Voix : chuchotée / normale / criée », « Voix : N blocs » au-delà de trois portées), micro à la couleur de la
     * portée. Lot 2 : sur la ligne de rappel « Portée de la voix [H] » quand elle est affichée (elle devient « Voix : … »
     * pendant 2,5 s, puce à la couleur de la portée, {@link RappelsTouches#voix}), en notification sinon. À terre
     * (chuchoté imposé) : refus posé à côté du micro à terre, les notifications étant masquées. Voix refusée par l'état
     * (capacité {@code voc} = 0) : « Voix coupée — » et la raison du serveur.
     */
    private static void voixPortee() {
        int r = fr.reborn.hud.voice.VoiceState.changerPortee();
        switch (r) {
            case fr.reborn.hud.voice.VoiceState.REFUS_COUPEE -> {
                String raison = fr.reborn.hud.etat.EtatClient.raison("voc");
                boolean dite = raison != null && !raison.isBlank();
                if (fr.reborn.hud.ko.KoMasqueHud.masque()) {
                    fr.reborn.hud.ko.MicroATerreHud.refus(dite ? raison : "Voix coupée");
                } else {
                    annonceVoix(fr.reborn.hud.runtime.VitalsHud.MIC_GRIS, "Voix coupée", dite ? "— " + raison : null);
                }
            }
            case fr.reborn.hud.voice.VoiceState.REFUS_A_TERRE -> {
                if (fr.reborn.hud.ko.KoMasqueHud.masque()) fr.reborn.hud.ko.MicroATerreHud.refus();
                else annonceVoix(fr.reborn.hud.runtime.VitalsHud.MIC_VERT, null, "À terre, tu ne peux que chuchoter");
            }
            case fr.reborn.hud.voice.VoiceState.REFUS_PORTEE_FIXE -> annonceVoix(
                fr.reborn.hud.runtime.VitalsHud.couleurPortee(fr.reborn.hud.voice.VoiceState.portee()), "Voix",
                ": une seule portée ici");
            case fr.reborn.hud.voice.VoiceState.REFUS_INDISPONIBLE -> annonceVoix(
                fr.reborn.hud.runtime.VitalsHud.MIC_GRIS, "Voix", ": indisponible");
            default -> {
                int rang = fr.reborn.hud.voice.VoiceState.portee();
                String quoi = fr.reborn.hud.voice.VoiceState.nombrePortees() > 3 ? r + " blocs"
                    : rang == fr.reborn.hud.voice.VoiceState.CHUCHOTE ? "chuchotée"
                    : rang == fr.reborn.hud.voice.VoiceState.CRIEE ? "criée" : "normale";
                annonceVoix(fr.reborn.hud.runtime.VitalsHud.couleurPortee(rang), "Voix", ": " + quoi);
            }
        }
    }

    /**
     * Annonce de la touche H : sur la ligne de rappel si elle est affichée (« Voix : chuchotée », « Voix coupée — … » ;
     * la typographie du moteur pose l'espace fine avant « : »), sinon la notification « Voix ».
     */
    private static void annonceVoix(int teinte, String gras, String texte) {
        String ligne = gras == null ? texte : texte == null ? gras : gras + " " + texte;
        if (!RappelsTouches.voix(teinte, ligne)) fr.reborn.hud.notif.NotifHud.voix(teinte, gras, texte);
    }

    /**
     * Le serveur connaît-il {@code /stopemote} (ShinobiCore) ? Une émote en cours s'arrête alors à la touche
     * « Animations » (lot 2), et le rappel « Arrêter l'animation [.] » s'affiche.
     */
    public static boolean arretEmoteDisponible(Minecraft mc) {
        var conn = mc.getConnection();
        return conn != null && conn.getCommands().getRoot().getChild("stopemote") != null;
    }

    /**
     * Touche « Animations » pendant une émote (lot 2, brief §4.3) : elle l'arrête ({@code /stopemote}, comme la ligne
     * « Arrêter l'emote » du menu) au lieu d'ouvrir le menu — ouvrir le menu pendant une émote demande donc deux appuis
     * (risque 11 du brief, accepté). Faux s'il n'y a pas d'émote ou pas de commande : le menu s'ouvre comme avant.
     */
    private static boolean arreterEmote(Minecraft mc) {
        if (!fr.reborn.hud.animation.MovementAnimations.isEmotePlaying(mc.player) || !arretEmoteDisponible(mc)) return false;
        mc.getConnection().sendCommand("stopemote");
        return true;
    }

    public static void registerClient() {
        // S'assure que les prefs (dont tablistHold) sont chargées avant lecture.
        fr.reborn.hud.menu.settings.RebornPrefs.INSTANCE.ensureLoaded();
        REBORN_KEYS.clear();

        // Ordre = ordre d'affichage dans Réglages → Contrôles (carte des touches du 15/10).
        STATS = bind("key.reborn-hud.stats", InputConstants.KEY_K);
        MAP = bind("key.reborn-hud.map", InputConstants.KEY_M);
        // Volet Faction (16/10) : J, libre dans Minecraft et le modpack ; même lettre en AZERTY et QWERTZ.
        FACTION = bind("key.reborn-hud.faction", InputConstants.KEY_J);
        INTERACTION = bind("key.reborn-hud.open_interaction", InputConstants.KEY_R);
        // Ramasser (F, partagée avec « main gauche » : prise seulement quand un objet au sol est visé) et dégainer (Z).
        PICKUP = bind("key.reborn-hud.ramasser", InputConstants.KEY_F);
        DEGAINER = bind("key.reborn-hud.degainer", InputConstants.KEY_Z);
        RADIO_PARLER = bind("key.reborn-hud.radio_parler", InputConstants.KEY_B);
        // Portée de la voix (31/10) : H, libre dans Minecraft, Plasmo Voice et le modpack (cf. VOIX_PORTEE).
        VOIX_PORTEE = bind("key.reborn-hud.voix_portee", InputConstants.KEY_H);
        // Entrée / Retour arrière, libres en jeu (le tchat a ses propres touches quand il est ouvert).
        DUEL_ACCEPT = bind("key.reborn-hud.duel_accept", InputConstants.KEY_RETURN);
        DUEL_REFUSE = bind("key.reborn-hud.duel_refuse", InputConstants.KEY_BACKSPACE);
        ANIMATIONS = bind("key.reborn-hud.walk_menu", InputConstants.KEY_PERIOD);
        // Regard libre (free-look) : MAINTENIR ALT gauche → la caméra orbite autour du perso sans le réorienter.
        FREELOOK = bind("key.reborn-hud.cam_freelook", InputConstants.KEY_LALT);
        // F1 : remplace le « masquer l'ATH » vanilla (cf KeyboardCinemaMixin qui annule le F1 de Minecraft tant que
        // ce bind vaut F1).
        CINEMA = bind("key.reborn-hud.toggle_cinema", InputConstants.KEY_F1);
        PHOTO = bind("key.reborn-hud.toggle_photo", InputConstants.KEY_P);
        // Dash de combat 8-dir (formules Keriox : rapide + lift). G depuis le 15/10 (V = réglages de Plasmo Voice,
        // puis recharge du chakra avec Reborn Combat : TouchesArmes).
        DASH = bind("key.reborn-hud.dash", InputConstants.KEY_G);
        // Garde / parade (touche dédiée MAINTENUE). Lue par CombatInput.tick.
        PARRY = bind("key.reborn-hud.parry", InputConstants.KEY_C);
        // Course de chakra (X, 15/10 au soir, demande du user : seule touche depuis le 16/10, triple appui retiré). Même
        // position en AZERTY et QWERTZ. Conflit voulu avec « charger la barre » du créatif (X + chiffre), comme C.
        COURSE_CHAKRA = bind("key.reborn-hud.course_chakra", InputConstants.KEY_X);
        // Lot 3 (05/11) : Concentration sur la gravée Y (lot 4 pour l'effet), puis la voix fusionnée avec Plasmo Voice.
        CONCENTRATION = bind("key.reborn-hud.concentration", InputConstants.KEY_Y);
        MICRO = bind("key.reborn-hud.couper_micro", InputConstants.KEY_I);
        SON = bind("key.reborn-hud.couper_son", AUCUNE);
        PARLER = bind("key.reborn-hud.parler", AUCUNE);
        // Lot 5 (09/11) : Byakugan sur O (« Amis » de 26.2, déliée par la migration 4), en bascule.
        BYAKUGAN = bind("key.reborn-hud.byakugan", InputConstants.KEY_O);
        // Mudras (14/11) : barre des douze signes sur U, en bascule ; sans effet tant que le serveur ne l'a pas activée.
        MUDRAS = bind("key.reborn-hud.mudras", InputConstants.KEY_U);

        TouchesMigration.init();
        TouchesArmes.init();   // après : les touches de Reborn Combat suivent la carte déjà migrée
        TouchesPlasmo.init();
        TouchesDebug.init();

        // La touche INVENTAIRE vanilla (E par defaut) ouvre la SACOCHE au lieu de
        // l'inventaire Minecraft. On draine les clics en START_CLIENT_TICK (AVANT
        // handleKeybinds) pour que MC n'ouvre pas son inventaire ; la fermeture par
        // la meme touche est geree dans InventoryScreen.keyPressed. (Ancien raccourci
        // dedie C retire : l'inventaire est UNIQUEMENT sur la touche Inventaire.)
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (client.player == null || client.options == null) return;
            // Vue (touche vanilla « Changer de vue », F5 par défaut) : en caméra Reborn, bascule épaule ↔ 1ʳᵉ personne,
            // drainée AVANT handleKeybinds pour que Minecraft ne fasse pas défiler ses trois vues. Caméra vanilla,
            // serveur build, mode photo : F5 reste celle de Minecraft.
            if (vueReborn(client)) {
                while (client.options.keyTogglePerspective.consumeClick()) {
                    // en combat d'armes, la vue reste à l'épaule jusqu'à ce que le style soit rangé
                    if (client.gui.screen() == null && !fr.reborn.hud.armes.ArmesRegles.tientLaVue()) fr.reborn.hud.camera.RebornCamera.INSTANCE.toggleFirstPerson(client);
                }
            }
            // On ne détourne la touche E vers la sacoche QUE si : (1) ShinobiCore est
            // présent (canal reborn:inventory enregistré → canSend), et (2) la pref
            // sacoche est active (basculable par /rpinv). Sinon on NE draine PAS le clic
            // → Minecraft ouvre son inventaire VANILLA. C'est ce qui rend l'inventaire
            // vanilla sur le build / les serveurs sans plugin, et permet le retour vanilla.
            boolean sacoche = fr.reborn.hud.menu.settings.RebornPrefs.INSTANCE.sacocheInventory
                && net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(
                        fr.reborn.hud.menu.inventory.InventoryPayload.ID);
            if (!sacoche) return;
            while (client.options.keyInventory.consumeClick()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.gui.screen() == null && mc.player != null) {
                    net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                        new fr.reborn.hud.menu.inventory.InventoryPayload("open"));
                }
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // État de la voix (portée, parle, micro coupé, qui parle autour) relu une fois par tick : le HUD le lit à
            // chaque image sans rappeler Plasmo Voice ; avant la touche de portée, qui part de cet état.
            fr.reborn.hud.voice.VoiceState.tick(client);
            // wasPressed() drain le queue d'events — false sur les frames
            // sans transition pressed.
            // Ancienne touche du menu d'interaction : déliée par la migration 5 chez presque tous ; gardée, elle reste un
            // alias de la Concentration, maintenu comme elle (ModeConcentration lit l'état physique) : file vidée, rien de plus.
            while (INTERACTION.consumeClick()) { }
            while (CINEMA.consumeClick()) {
                fr.reborn.hud.immersion.CinemaBars.INSTANCE.toggle();
            }
            while (PHOTO.consumeClick()) {
                Minecraft mc = Minecraft.getInstance();
                // À terre, inconscient, scène de mort, écran noir du staff : pas de mode photo (il levait le voile).
                if (mc.gui.screen() == null && !fr.reborn.hud.etat.EtatClient.voileBloqueImmersion()) {
                    mc.setScreenAndShow(new fr.reborn.hud.ui.PhotoModeScreen());
                }
            }
            while (DASH.consumeClick()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null && mc.gui.screen() == null) {
                    fr.reborn.hud.combat.CombatInput.INSTANCE.dash(mc);
                }
            }
            while (ANIMATIONS.consumeClick()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.gui.screen() == null && mc.player != null && !arreterEmote(mc)) {
                    mc.setScreenAndShow(new fr.reborn.hud.animation.AnimationMenuScreen(null));
                }
            }
            while (STATS.consumeClick()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.gui.screen() == null && mc.player != null) {
                    // Sur serveur : ShinobiCore pousse la fiche (open=true) → l'écran s'ouvre
                    // à réception. Solo/dev : écran direct sur la fiche de démonstration.
                    if (net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(
                            fr.reborn.hud.menu.stats.StatsPayload.ID)) {
                        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                            new fr.reborn.hud.menu.stats.StatsPayload("open"));
                    } else {
                        mc.setScreenAndShow(new fr.reborn.hud.menu.fiche.FicheScreen());
                    }
                }
            }
            while (FACTION.consumeClick()) fr.reborn.hud.faction.FactionClient.appuiJ();
            // Concentration : maintenue, lue par ModeConcentration ; voix : Plasmo agit sur la même touche
            // (voice/PlasmoTouches). On ne fait que vider les files.
            while (CONCENTRATION.consumeClick()) { }
            while (MICRO.consumeClick()) { }
            while (SON.consumeClick()) { }
            while (PARLER.consumeClick()) { }
            while (DUEL_ACCEPT.consumeClick()) {
                if (Minecraft.getInstance().gui.screen() != null) continue;
                // Entrée : l'invitation radio d'abord (10 s), puis celle d'une section (Faction), une demande (porter, fouiller),
                // sinon le duel proposé.
                if (fr.reborn.hud.radio.RadioClient.accepter()) continue;
                if (fr.reborn.hud.faction.FactionClient.accepter()) continue;
                if (!fr.reborn.hud.ko.CorpsClient.accepterDemande()) fr.reborn.hud.duel.DuelClient.accept();
            }
            while (DUEL_REFUSE.consumeClick()) {
                if (Minecraft.getInstance().gui.screen() != null) continue;
                // Retour : refuse l'invitation radio, sinon le duel proposé, sinon ce qu'on me tend (nourriture, 14/10).
                if (fr.reborn.hud.radio.RadioClient.refuser()) continue;
                if (fr.reborn.hud.faction.FactionClient.refuser()) continue;
                if (fr.reborn.hud.ko.CorpsClient.refuserDemande()) continue;   // porter / fouiller (14 · 24/10)
                if (fr.reborn.hud.duel.DuelClient.hasInvite()) fr.reborn.hud.duel.DuelClient.refuse();
                else fr.reborn.hud.nourriture.NourritureClient.refuser();
            }
            tickRadio(Minecraft.getInstance());
            while (VOIX_PORTEE.consumeClick()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.gui.screen() == null && mc.player != null) voixPortee();
            }
            while (MAP.consumeClick()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.gui.screen() == null && mc.player != null) {
                    // Sur serveur : ShinobiCore pousse la carte (open=true) → l'écran s'ouvre
                    // à réception. Solo/dev : écran direct sur l'aperçu hors ligne.
                    if (net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(
                            fr.reborn.hud.map.MapPayload.ID)) {
                        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                            new fr.reborn.hud.map.MapPayload("open"));
                    } else {
                        mc.setScreenAndShow(new fr.reborn.hud.map.WorldMapScreen());
                    }
                }
            }
            // Tablist Reborn (touche liste-joueurs = Tab). Mode Toggle (défaut) :
            // presser ouvre l'écran interactif. Mode Hold : on ne fait rien ici,
            // l'overlay lecture seule est dessiné par PlayerListHudMixin tant que
            // la touche est maintenue. On draine toujours la file d'events.
            if (client.options != null) {
                boolean hold = fr.reborn.hud.menu.settings.RebornPrefs.INSTANCE.tablistHold;
                while (client.options.keyPlayerList.consumeClick()) {
                    Minecraft mc = Minecraft.getInstance();
                    // N'ouvre l'écran Reborn QUE si le serveur pousse le feed
                    // (plugin présent) ; sinon on laisse le tablist vanilla.
                    if (!hold && fr.reborn.hud.menu.tablist.TablistData.hasData()
                            && mc.gui.screen() == null && mc.player != null) {
                        mc.setScreenAndShow(new fr.reborn.hud.menu.tablist.TablistScreen());
                    }
                }
            }
            // Regard libre : actif tant que ALT est maintenu (hors écran/ingame).
            {
                Minecraft mc = Minecraft.getInstance();
                boolean fl = FREELOOK.isDown() && mc.gui.screen() == null && mc.player != null;
                fr.reborn.hud.camera.RebornCamera.INSTANCE.setFreeLook(fl);
                // Amortissement d'atterrissage (no-op si désactivé dans le menu caméra).
                fr.reborn.hud.camera.RebornCamera.INSTANCE.tickImpact(mc.player);
            }
            // Verrouille la vue selon le mode (épaule par défaut) + neutralise F5.
            fr.reborn.hud.camera.RebornCamera.INSTANCE.tickView(Minecraft.getInstance());
            // Anims de mouvement (marche/course/naruto-run) du joueur local.
            fr.reborn.hud.animation.MovementAnimations.INSTANCE.tick(Minecraft.getInstance());
            // Garde M2 (clic droit maintenu à mains nues) → anim + C2S.
            fr.reborn.hud.combat.CombatInput.INSTANCE.tick(Minecraft.getInstance());
            // Saut de chakra (sneak + espace maintenus → charge + saut).
            fr.reborn.hud.combat.ChakraJump.INSTANCE.tick(Minecraft.getInstance());
            // Double saut : double-tap barre espace (le 2e appui en l'air).
            fr.reborn.hud.combat.MobilityInput.INSTANCE.tick(Minecraft.getInstance());

            // Déplacement free-cam du mode photo (lecture clavier brute).
            fr.reborn.hud.immersion.PhotoMode.INSTANCE.tickMovement(Minecraft.getInstance());
        });
    }
}

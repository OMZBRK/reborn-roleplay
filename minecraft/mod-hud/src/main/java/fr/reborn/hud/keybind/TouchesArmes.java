package fr.reborn.hud.keybind;

import com.mojang.blaze3d.platform.InputConstants;
import fr.reborn.hud.armes.ArmesLien;
import fr.reborn.hud.menu.settings.RebornPrefs;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;

/**
 * Les touches de Reborn Combat dans la carte de Reborn (décisions des 23 et 24/12) : C garde et parade, G esquive, V
 * recharge du chakra, R coup lourd, L prend ou range le style ; X reste la course de chakra, partout. Le mod les déclare,
 * {@code tools/combat-adapter} fixe leurs défauts ; ici, elles sont accordées au clavier et aux choix du joueur, une fois
 * par version ({@link RebornPrefs#touchesArmes}) :
 * <ol>
 *   <li>première rencontre avec le mod ;</li>
 *   <li>la recharge quitte X pour V, et les réglages de Plasmo Voice, qui étaient sur V, passent sur F10 ; les raccourcis
 *       d'Iris (R, K, I) et le zoom de Zoomify (C), restés sur leur défaut, rendent leur touche ({@link #ETRANGERES}).</li>
 * </ol>
 *
 * <p><b>Une action, une touche</b> : Garde et Parer, Esquive et Dash sont le même geste, avec ou sans style
 * ({@code armes/ArmesRegles} dit laquelle agit). Le joueur ne voit et ne règle que celle du mod ; la nôtre la suit
 * ({@link #suivre}, {@link #cachee}).
 *
 * <p><b>Garde et Esquive cèdent</b> : si leur touche d'origine sert aussi à autre chose chez ce joueur (C pour s'accroupir), elles
 * restent sans touche ({@link #ceder}). Le clic droit garde toujours, au mur aussi ({@code combat/CombatInput}) ;
 * {@link TouchesConflits#prevenir} le dit une fois.
 */
public final class TouchesArmes {

    private static final Logger LOG = LoggerFactory.getLogger("reborn-hud/touches");
    private static final String P = "key.reborn-combat.";

    public static final String COMBAT = P + "combat", GARDE = P + "guard", ESQUIVE = P + "dodge", RECHARGE = P + "charge",
        LOURD = P + "heavy", TECHNIQUES = P + "techniques", ARBRE = P + "arbre", FOURREAU = P + "sheath_roar";

    private static final int VERSION = 2;

    /**
     * Raccourcis du pack posés d'office sur une touche de Reborn : recharger les shaders (R, le coup lourd ne pouvait plus la
     * prendre), les couper (K, la fiche), les choisir (I, le micro), zoomer (C, la garde). Sans touche, ils se lient dans les
     * Commandes ; le choix des shaders reste dans les options graphiques.
     */
    private static final List<String> ETRANGERES = List.of("iris.keybind.reload", "iris.keybind.toggleShaders",
        "iris.keybind.shaderPackSelection", "zoomify.key.zoom");

    private TouchesArmes() {}

    static void init() {
        if (!ArmesLien.installe()) return;
        ClientLifecycleEvents.CLIENT_STARTED.register(TouchesArmes::migrer);
        ClientTickEvents.START_CLIENT_TICK.register(TouchesArmes::suivre);
    }

    /** La touche du mod, ou null s'il est absent. */
    public static KeyMapping de(String nom) { return ArmesLien.installe() ? KeyMapping.get(nom) : null; }

    static boolean est(KeyMapping km) { return km != null && km.getName().startsWith(P); }

    /** Nom affichable de la touche liée (« L »), vide si elle n'en a pas. */
    public static String nom(String nom) {
        KeyMapping km = de(nom);
        return km == null || km.isUnbound() ? "" : km.getTranslatedKeyMessage().getString();
    }

    /** Ce que porte la touche de la case {@code i} (0 à 8) de la barre : le chiffre, sinon son nom, trois lettres au plus. */
    public static String chiffre(int i) {
        KeyMapping km = Minecraft.getInstance().options.keyHotbarSlots[i];
        // rangée des chiffres : le chiffre, pas ce qu'elle tape sans Maj (« & », « é »… en AZERTY)
        if (km.isDefault()) return Integer.toString(i + 1);
        if (km.isUnbound()) return "–";
        String nom = km.getTranslatedKeyMessage().getString();
        return nom.length() > 3 ? nom.substring(0, 3) : nom;
    }

    /** La case de la barre que lance cette touche du clavier, sinon celle que nomme son chiffre ; -1 = aucune. */
    public static int caseDe(int code) {
        KeyMapping[] l = Minecraft.getInstance().options.keyHotbarSlots;
        for (int i = 0; i < l.length; i++) if (code == TouchesMigration.code(KeyMappingHelper.getBoundKeyOf(l[i]))) return i;
        return code >= InputConstants.KEY_1 && code <= InputConstants.KEY_9 ? code - InputConstants.KEY_1 : -1;
    }

    public static boolean tenue(String nom) {
        KeyMapping km = de(nom);
        return km != null && km.isDown();
    }

    /** Ces touches du mod comptent les appuis : leur répétition est ignorée ({@link HudKeybinds#sansRepetition}). */
    static boolean compteLesAppuis(net.minecraft.client.input.KeyEvent e) {
        if (!ArmesLien.installe()) return false;
        for (String nom : List.of(COMBAT, GARDE, ESQUIVE, RECHARGE, LOURD, FOURREAU, TECHNIQUES)) if (HudKeybinds.touche(KeyMapping.get(nom), e)) return true;
        return false;
    }

    /** L'ancienne Interaction, restée sur la touche du coup lourd, n'ouvre pas la Concentration pendant le combat. */
    public static boolean prisParLeLourd(KeyMapping km) {
        KeyMapping l = ArmesLien.actif() ? KeyMapping.get(LOURD) : null;
        return l != null && km == HudKeybinds.INTERACTION && km != null && !l.isUnbound() && l.same(km);
    }

    /** Notre Parer et notre Dash ne se montrent plus quand le mod a la même action. */
    public static boolean cachee(KeyMapping km) {
        return km != null && (km == HudKeybinds.PARRY && de(GARDE) != null || km == HudKeybinds.DASH && de(ESQUIVE) != null);
    }

    /** Parer et Dash prennent la touche de Garde et d'Esquive dès qu'elle change, d'où que vienne le changement. */
    private static void suivre(Minecraft mc) {
        if (mc.options == null || RebornPrefs.INSTANCE.touchesArmes < VERSION) return;
        TouchesConflits.prevenir(mc);
        if (!(copier(GARDE, HudKeybinds.PARRY) | copier(ESQUIVE, HudKeybinds.DASH))) return;
        KeyMapping.resetMapping();
        mc.options.save();
        TouchesConflits.invalider();
    }

    private static boolean copier(String armes, KeyMapping notre) {
        KeyMapping km = KeyMapping.get(armes);
        if (km == null || notre == null || km.same(notre)) return false;
        notre.setKey(KeyMappingHelper.getBoundKeyOf(km));
        return true;
    }

    /** Vide les clics que le mod n'a pas lus (il ne lit ces touches que style pris). */
    public static void vider() {
        vider(GARDE);
        vider(ESQUIVE);
        vider(RECHARGE);
        vider(LOURD);
        vider(FOURREAU);
    }

    private static void vider(String nom) {
        KeyMapping km = KeyMapping.get(nom);
        if (km != null) while (km.consumeClick()) { }
    }

    /** Partage voulu entre une touche du combat et la nôtre (dans un sens ou dans l'autre). */
    static boolean partagees(KeyMapping a, KeyMapping b) {
        return est(a) ? soeur(a) == b && b != null : est(b) && soeur(b) == a && a != null;
    }

    /** Notre touche qui se tait quand celle-ci agit. */
    private static KeyMapping soeur(KeyMapping armes) {
        return switch (armes.getName()) {
            case GARDE -> HudKeybinds.PARRY;
            case ESQUIVE -> HudKeybinds.DASH;
            case LOURD -> HudKeybinds.INTERACTION;
            default -> null;
        };
    }

    /**
     * Première rencontre avec le mod. Chaque touche encore sur son défaut : garde et esquive prennent la touche que le joueur
     * a donnée à Parer et Dash ; les autres suivent la lettre affichée par le clavier. Une touche déjà tenue par autre chose
     * n'est jamais prise : la nôtre reste alors sans touche, à lier dans les Paramètres. Chez un joueur de la version 1, seuls
     * bougent Parer et Dash changées depuis (Garde et Esquive restées sur leur défaut les suivent), les réglages de la voix
     * et la recharge ; le coup lourd, la recharge et le micro qu'un autre mod avait laissés sans touche reprennent la leur.
     * Dans les deux cas, Garde et Esquive cèdent ensuite leur touche d'origine si elle sert à autre chose ; une touche choisie reste.
     */
    static void migrer(Minecraft mc) {
        RebornPrefs prefs = RebornPrefs.INSTANCE;
        prefs.ensureLoaded();
        int v = prefs.touchesArmes;
        if (v >= VERSION || mc.options == null || KeyMapping.get(COMBAT) == null) return;
        // Iris tenait R et I : le coup lourd et le micro étaient restés sans touche à cause de lui
        boolean lourdPris = surSonDefaut(ETRANGERES.get(0)), microPris = surSonDefaut(ETRANGERES.get(2));
        int n = liberer(ETRANGERES);
        if (v < 1) n += accorder(mc, List.of(GARDE, ESQUIVE, LOURD, COMBAT, TECHNIQUES, ARBRE));
        else {
            for (String nom : List.of(GARDE, ESQUIVE)) n += reprendre(KeyMapping.get(nom));
            if (lourdPris && rendre(KeyMapping.get(LOURD))) n += 1 + accorder(mc, List.of(LOURD));
            if (rendre(KeyMapping.get(RECHARGE))) n++;   // laissée sans touche quand X était prise ; placée juste après
        }
        n += ceder(mc, GARDE) + ceder(mc, ESQUIVE);
        if (microPris && rendre(HudKeybinds.MICRO)) {
            n += 1 + TouchesMigration.clavier(List.of(HudKeybinds.MICRO)) + TouchesMigration.jamaisPrises(mc, HudKeybinds.MICRO);
        }
        n += reglagesVoix(mc) + recharge(mc);   // la voix d'abord : elle libère V
        prefs.touchesArmes = VERSION;
        prefs.save();
        if (n > 0) {
            KeyMapping.resetMapping();
            mc.options.save();
        }
        LOG.info("touches de combat : accordées à la carte, version {} à {} ({} changement(s))", v, VERSION, n);
    }

    /**
     * « Réinitialiser la section » : mêmes règles, sur les touches remises à leur défaut. Parer et Dash lâchent d'abord la
     * leur : Garde et Esquive reviennent à la carte, au lieu de reprendre l'ancien choix qu'elles avaient suivi.
     */
    static void reinitialisees(Minecraft mc, List<KeyMapping> cles) {
        if (de(COMBAT) == null) return;
        liberer(cles.stream().filter(java.util.Objects::nonNull).map(KeyMapping::getName).filter(ETRANGERES::contains).toList());
        if (cles.stream().anyMatch(km -> km != null && km == TouchesPlasmo.reglages())) reglagesVoix(mc);
        List<String> noms = new ArrayList<>();
        boolean recharge = false;
        for (KeyMapping km : cles) {
            if (!est(km)) continue;
            switch (km.getName()) {
                case RECHARGE -> recharge = true;
                case GARDE, ESQUIVE -> {
                    if (soeur(km) != null) soeur(km).setKey(InputConstants.UNKNOWN);
                    noms.add(km.getName());
                }
                default -> noms.add(km.getName());
            }
        }
        if (!noms.isEmpty()) accorder(mc, noms);
        if (recharge) recharge(mc);
        suivre(mc);
    }

    /* ================================================================ garde et esquive cèdent leur touche */

    /** Même venue de Parer ou de Dash : tenue, elle ferait deux choses à la fois (accroupi et en garde, plus de saut chargé). */
    private static int ceder(Minecraft mc, String nom) {
        KeyMapping km = KeyMapping.get(nom);
        if (km == null) return 0;
        InputConstants.Key k = KeyMappingHelper.getBoundKeyOf(km);
        return poser(km, cibleDefense(TouchesMigration.code(k), origine(km), c -> tenuePar(mc, k, km) != null));
    }

    /**
     * Où va la touche de Garde ou d'Esquive (pure, testée) : {@code prise} par une action qui n'est pas sa soeur, la touche
     * du joueur gagne et la nôtre reste sans touche (-1). Null : rien à changer, dont une touche autre que celle d'origine : le
     * joueur l'a choisie, {@link TouchesConflits#prevenir} lui dit seulement qu'elle sert deux fois.
     */
    static Integer cibleDefense(int actuelle, int origine, IntPredicate prise) {
        return actuelle != -1 && actuelle == origine && prise.test(actuelle) ? -1 : null;
    }

    /** Nom de la touche d'origine de cette action sur le clavier du joueur (« C » pour la garde). */
    static String nomOrigine(KeyMapping km) { return HudKeybinds.nom(origine(km)); }

    /** L'action qui tient cette touche d'origine, s'accroupir d'abord ; null si elle est libre. */
    static KeyMapping preneur(Minecraft mc, KeyMapping km) {
        InputConstants.Key k = InputConstants.Type.KEYBOARD.getOrCreate(origine(km));
        return KeyMappingHelper.getBoundKeyOf(mc.options.keyShift).equals(k) ? mc.options.keyShift : tenuePar(mc, k, km);
    }

    private static int origine(KeyMapping km) {
        int us = km.getDefaultKey().getValue();
        Integer lettre = TouchesMigration.cible(us, Entrees::nom);
        return lettre == null ? us : lettre;
    }

    /* ================================================================ version 2 : recharge sur V, voix sur F10 */

    /** Un raccourci d'un autre mod encore sur son défaut rend sa touche ; celle qu'un joueur a choisie reste. */
    private static int liberer(List<String> noms) {
        int n = 0;
        for (String nom : noms) {
            if (!surSonDefaut(nom)) continue;
            KeyMapping km = KeyMapping.get(nom);
            LOG.info("touche {} : {} -> aucune (c'est une touche de Reborn)", nom, KeyMappingHelper.getBoundKeyOf(km).getName());
            km.setKey(InputConstants.UNKNOWN);
            n++;
        }
        return n;
    }

    /** Une touche restée sans rien revient sur son défaut, que la suite accorde au clavier et aux choix du joueur. */
    private static boolean rendre(KeyMapping km) {
        if (km == null || !km.isUnbound() || km.getDefaultKey().equals(InputConstants.UNKNOWN)) return false;
        km.setKey(km.getDefaultKey());
        return true;
    }

    private static boolean surSonDefaut(String nom) {
        KeyMapping km = KeyMapping.get(nom);
        return km != null && !km.isUnbound() && km.isDefault();
    }

    private static int recharge(Minecraft mc) {
        KeyMapping km = KeyMapping.get(RECHARGE), course = HudKeybinds.COURSE_CHAKRA;
        if (km == null) return 0;
        return poser(km, cibleRecharge(code(km), TouchesMigration.code(km.getDefaultKey()), course == null ? -1 : code(course),
            Entrees::nom, k -> prise(mc, k, km)));
    }

    private static int reglagesVoix(Minecraft mc) {
        KeyMapping km = TouchesPlasmo.reglages();
        return km == null ? 0 : poser(km, cibleVoix(code(km), k -> prise(mc, k, km)));
    }

    /**
     * Où va la recharge du chakra (pure, testée ; codes de {@link TouchesMigration#code}, -1 = aucune). Sur son ancien défaut
     * (X), sur la touche de la course de chakra ({@code course}, où la version 1 l'avait mise) ou sur son défaut du jour,
     * elle prend la touche qui affiche « v » ; {@code prise} par autre chose, elle reste sans touche. Null : rien à changer,
     * dont une touche choisie par le joueur.
     */
    static Integer cibleRecharge(int actuelle, int defaut, int course, IntFunction<String> nom, IntPredicate prise) {
        if (actuelle == -1 || actuelle != InputConstants.KEY_X && actuelle != course && actuelle != defaut) return null;
        Integer lettre = TouchesMigration.cible(InputConstants.KEY_V, nom);
        int v = lettre == null ? InputConstants.KEY_V : lettre;
        if (prise.test(v)) return -1;
        return v == actuelle ? null : v;
    }

    /** Où vont les réglages de Plasmo Voice (pure, testée) : de V, leur défaut, à F10. Null : rien à changer. */
    static Integer cibleVoix(int actuelle, IntPredicate prise) {
        if (actuelle != InputConstants.KEY_V) return null;
        return prise.test(InputConstants.KEY_F10) ? -1 : InputConstants.KEY_F10;
    }

    private static int code(KeyMapping km) { return TouchesMigration.code(KeyMappingHelper.getBoundKeyOf(km)); }

    private static boolean prise(Minecraft mc, int code, KeyMapping par) {
        return tenuePar(mc, InputConstants.Type.KEYBOARD.getOrCreate(code), par) != null;
    }

    private static int poser(KeyMapping km, Integer code) {
        if (code == null) return 0;
        InputConstants.Key avant = KeyMappingHelper.getBoundKeyOf(km);
        km.setKey(code == -1 ? InputConstants.UNKNOWN : InputConstants.Type.KEYBOARD.getOrCreate(code));
        LOG.info("touche {} : {} -> {}", km.getName(), avant.getName(),
            code == -1 ? "aucune (sa touche est déjà prise, à lier dans les Paramètres)" : KeyMappingHelper.getBoundKeyOf(km).getName());
        return 1;
    }

    /* ================================================================ version 1 */

    /** Garde ou Esquive encore sur son défaut : elle prend la touche que le joueur a donnée à Parer ou Dash. */
    private static int reprendre(KeyMapping km) {
        KeyMapping s = km == null || !km.isDefault() ? null : soeur(km);
        if (s == null || s.isUnbound() || s.same(km)) return 0;
        km.setKey(KeyMappingHelper.getBoundKeyOf(s));
        LOG.info("touche {} : suit {} sur {}", km.getName(), s.getName(), KeyMappingHelper.getBoundKeyOf(s).getName());
        return 1;
    }

    private static int accorder(Minecraft mc, List<String> noms) {
        int n = 0;
        List<KeyMapping> lettres = new ArrayList<>();
        for (String nom : noms) {
            KeyMapping km = KeyMapping.get(nom);
            if (km == null || !km.isDefault()) continue;
            KeyMapping s = soeur(km);
            if (s == null || s == HudKeybinds.INTERACTION || s.isUnbound()) {
                lettres.add(km);
                continue;
            }
            n += reprendre(km);
        }
        n += TouchesMigration.clavier(lettres);
        for (KeyMapping km : lettres) {
            if (km.isUnbound()) continue;
            KeyMapping autre = tenuePar(mc, KeyMappingHelper.getBoundKeyOf(km), km);
            if (autre == null) continue;
            LOG.info("touche {} : {} déjà prise par {}, laissée au joueur -> aucune (à lier dans les Paramètres)", km.getName(),
                KeyMappingHelper.getBoundKeyOf(km).getName(), autre.getName());
            km.setKey(InputConstants.UNKNOWN);
            n++;
        }
        return n;
    }

    /** Ni les raccourcis F3, ni ceux du jeu cachés des Paramètres et jamais touchés (« sauver la barre » du créatif, sur C). */
    private static KeyMapping tenuePar(Minecraft mc, InputConstants.Key k, KeyMapping sauf) {
        for (KeyMapping km : mc.options.keyMappings) {
            if (km == sauf || partagees(km, sauf) || KeyMapping.Category.DEBUG.equals(km.getCategory())
                || km.isDefault() && TouchesMigration.CACHEES.contains(km.getName())) continue;
            if (KeyMappingHelper.getBoundKeyOf(km).equals(k)) return km;
        }
        return null;
    }
}

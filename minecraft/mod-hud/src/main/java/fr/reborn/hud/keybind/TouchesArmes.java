package fr.reborn.hud.keybind;

import com.mojang.blaze3d.platform.InputConstants;
import fr.reborn.hud.armes.ArmesLien;
import fr.reborn.hud.menu.settings.RebornPrefs;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Les touches de Reborn Combat dans la carte de Reborn (décision du 23/12 : <b>en combat</b>, C garde, G esquive, X
 * recharge, R coup lourd ; L prend ou range le style). Le mod les déclare, {@code tools/combat-adapter} fixe leurs défauts ;
 * ici, elles sont accordées au clavier et aux choix du joueur, une fois ({@link RebornPrefs#touchesArmes}).
 *
 * <p>Trois touches sont <b>partagées exprès</b> : Garde avec Parer, Esquive avec Dash, Recharge avec Course de chakra. Une
 * seule des deux agit selon qu'un style est pris ou non ({@code armes/ArmesRegles}) : ce n'est pas un conflit
 * ({@link #partagees}).
 */
public final class TouchesArmes {

    private static final Logger LOG = LoggerFactory.getLogger("reborn-hud/touches");
    private static final String P = "key.reborn-combat.";

    public static final String COMBAT = P + "combat", GARDE = P + "guard", ESQUIVE = P + "dodge", RECHARGE = P + "charge",
        LOURD = P + "heavy", TECHNIQUES = P + "techniques", ARBRE = P + "arbre", FOURREAU = P + "sheath_roar";

    private static final int VERSION = 1;

    private TouchesArmes() {}

    static void init() {
        if (ArmesLien.installe()) ClientLifecycleEvents.CLIENT_STARTED.register(TouchesArmes::migrer);
    }

    /** La touche du mod, ou null s'il est absent. */
    public static KeyMapping de(String nom) { return ArmesLien.installe() ? KeyMapping.get(nom) : null; }

    static boolean est(KeyMapping km) { return km != null && km.getName().startsWith(P); }

    /** Nom affichable de la touche liée (« L »), vide si elle n'en a pas. */
    public static String nom(String nom) {
        KeyMapping km = de(nom);
        return km == null || km.isUnbound() ? "" : km.getTranslatedKeyMessage().getString();
    }

    public static boolean tenue(String nom) {
        KeyMapping km = de(nom);
        return km != null && km.isDown();
    }

    /** L'ancienne Interaction, restée sur la touche du coup lourd, n'ouvre pas la Concentration pendant le combat. */
    public static boolean prisParLeLourd(KeyMapping km) {
        KeyMapping l = ArmesLien.actif() ? KeyMapping.get(LOURD) : null;
        return l != null && km == HudKeybinds.INTERACTION && km != null && !l.isUnbound() && l.same(km);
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
            case RECHARGE -> HudKeybinds.COURSE_CHAKRA;
            case LOURD -> HudKeybinds.INTERACTION;
            default -> null;
        };
    }

    /**
     * Première rencontre avec le mod. Chaque touche encore sur son défaut : garde, esquive et recharge prennent la touche
     * que le joueur a donnée à Parer, Dash et Course de chakra ; les autres suivent la lettre affichée par le clavier. Une
     * touche déjà tenue par autre chose n'est jamais prise : la nôtre reste alors sans touche, à lier dans les Paramètres.
     */
    static void migrer(Minecraft mc) {
        RebornPrefs prefs = RebornPrefs.INSTANCE;
        prefs.ensureLoaded();
        if (prefs.touchesArmes >= VERSION || mc.options == null || KeyMapping.get(COMBAT) == null) return;
        int n = accorder(mc, List.of(GARDE, ESQUIVE, RECHARGE, LOURD, COMBAT, TECHNIQUES, ARBRE));
        prefs.touchesArmes = VERSION;
        prefs.save();
        if (n > 0) {
            KeyMapping.resetMapping();
            mc.options.save();
        }
        LOG.info("touches de combat : accordées à la carte ({} changement(s))", n);
    }

    /** « Réinitialiser la section » : même règle que la première rencontre, sur les touches remises à leur défaut. */
    static void reinitialisees(Minecraft mc, List<KeyMapping> cles) {
        List<String> noms = new ArrayList<>();
        for (KeyMapping km : cles) if (est(km)) noms.add(km.getName());
        if (!noms.isEmpty()) accorder(mc, noms);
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
            InputConstants.Key k = KeyMappingHelper.getBoundKeyOf(s);
            if (k.equals(KeyMappingHelper.getBoundKeyOf(km))) continue;
            km.setKey(k);
            n++;
            LOG.info("touche {} : suit {} sur {}", nom, s.getName(), k.getName());
        }
        n += TouchesMigration.clavier(lettres);
        for (KeyMapping km : lettres) {
            if (km.isUnbound()) continue;
            KeyMapping autre = tenuePar(mc, km);
            if (autre == null) continue;
            LOG.info("touche {} : {} déjà prise par {}, laissée au joueur -> aucune (à lier dans les Paramètres)", km.getName(),
                KeyMappingHelper.getBoundKeyOf(km).getName(), autre.getName());
            km.setKey(InputConstants.UNKNOWN);
            n++;
        }
        return n;
    }

    private static KeyMapping tenuePar(Minecraft mc, KeyMapping sauf) {
        InputConstants.Key k = KeyMappingHelper.getBoundKeyOf(sauf);
        for (KeyMapping km : mc.options.keyMappings) {
            if (km == sauf || partagees(km, sauf) || KeyMapping.Category.DEBUG.equals(km.getCategory())) continue;
            if (KeyMappingHelper.getBoundKeyOf(km).equals(k)) return km;
        }
        return null;
    }
}

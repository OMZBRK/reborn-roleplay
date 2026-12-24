package fr.reborn.hud.armes;

import fr.reborn.hud.technique.Emplacements;
import fr.reborn.hud.technique.Emplacements.Case;
import fr.reborn.hud.technique.TechniquesClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.util.Arrays;
import java.util.List;

/**
 * Les huit emplacements du personnage à la place de la barre libre du combat (docs/gameplay/EMPLACEMENTS_TECHNIQUES.md
 * §3) : {@code mixin/armes/TechniquesArmesMixin} rend ces cases à tout ce qui lit la barre du mod, qui n'est pas modifié.
 * Rien d'imposé par le serveur : le mod garde la sienne. Si le mod change de noms, sa barre libre revient et le serveur
 * refuse toujours ce qui n'est pas posé.
 */
public final class BarreImposee {

    private static boolean verifiee;

    private BarreImposee() {}

    /** Les neuf cases pour ce style, dans un tableau neuf ; null = celles du mod. */
    public static String[] pour(int style) {
        if (!TechniquesClient.actif()) return null;
        return Emplacements.imposee(TechniquesClient.cases(), id -> lancable(style, id));
    }

    /** Liaison éteinte (un nom a changé) : on ne sait plus ce que connaît le style, le serveur tranche. */
    private static boolean lancable(int style, String id) {
        return !ArmesLien.complet() || ArmesLien.technique(style, id) != null;
    }

    /** Le premier style qui sait lancer cette technique (0 = aucun). */
    static int styleRequis(String id) {
        for (int s = 1; s <= ArmesLien.nombre(); s++) if (ArmesLien.technique(s, id) != null) return s;
        return 0;
    }

    /** {@code barre} : ce que le mod vient de rendre. Est-ce bien la nôtre ? Sinon, une ligne au journal, une fois. */
    static boolean prise(int style, String[] barre) {
        String[] voulue = pour(style);
        if (voulue == null) return false;
        boolean ok = Arrays.equals(voulue, barre);
        if (!ok && !verifiee) {
            verifiee = true;
            ArmesLien.LOG.warn("{} : la barre des techniques ne suit pas les emplacements du personnage "
                + "(Techniques.barre a changé ?), sa barre libre reste", ArmesLien.MOD);
        }
        return ok;
    }

    /**
     * Juste avant que le mod lise les chiffres : une case qui ne peut pas partir (autre style, technique perdue) est retirée
     * de la file, et {@link ArmesHud} dit pourquoi.
     */
    public static void avantChiffres(Minecraft mc) {
        if (!ArmesLien.actif() || !TechniquesClient.actif() || mc.options == null || mc.gui.screen() != null) return;
        List<Case> cases = TechniquesClient.cases();
        KeyMapping[] touches = mc.options.keyHotbarSlots;
        for (int i = 0; i < Math.min(cases.size(), touches.length); i++) {
            Case c = cases.get(i);
            if (c.vide() || !c.perdu() && lancable(ArmesLien.style(), c.id())) continue;
            boolean appui = false;
            while (touches[i].consumeClick()) appui = true;
            if (appui) ArmesHud.pasPrete(c);
        }
    }
}

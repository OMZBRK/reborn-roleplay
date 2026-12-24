package com.reborn.shinobiabilities.gui;

import com.reborn.shinobiabilities.parchemin.ScrollCatalog;
import com.reborn.shinobiabilities.util.Lignes;
import com.reborn.shinobicore.technique.Ability;
import com.reborn.shinobicore.technique.JutsuRank;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared ability presentation — lore lines and chat details, used by
 * the catalogue, the known-techniques screen and the binding editor so
 * a technique always reads the same everywhere.
 *
 * <p>Lore lines use the {@code &}-prefix encoding consumed by
 * {@code GuiIcons} / {@link com.reborn.shinobicore.gui.framework.Ui}
 * (supported codes: a e c b 6 d 7 8).
 */
public final class AbilityText {

    /** Une description du combat fait jusqu'à 200 caractères : sur une seule ligne, la bulle sort de l'écran. */
    private static final int LARGEUR = 44;

    private AbilityText() {}

    /** Rank → supported GuiIcons colour code. */
    public static String rankCode(JutsuRank rank) {
        return switch (rank) {
            case E -> "&8";
            case D -> "&7";
            case C -> "&a";
            case B -> "&b";
            case A -> "&6";
            case HIDEN -> "&d";
        };
    }

    /**
     * Standard lore block: rank, category, cost line (castables), then
     * any trailing lines the caller appends ("&eClique pour…").
     */
    public static String[] loreOf(Ability a, String... trailing) {
        List<String> out = new ArrayList<>();
        out.add(rankCode(a.rank()) + "Rang " + ScrollCatalog.rank(a));   // « S » comme sur le rouleau, pas « Hiden »
        out.add("&7" + a.category());
        if (a.isCastable()) {
            out.add("&b" + com.reborn.shinobiabilities.jutsu.TechniqueCosts.label(a) + " · "
                    + (a.jutsu().cooldownMillis() / 1000.0) + "s");
            out.add("&dScaling : " + a.profile().scalingLabel());
        }
        for (String l : Lignes.couper(a.description(), LARGEUR)) out.add("&8" + l);
        for (String t : trailing) out.add(t);
        return out.toArray(new String[0]);
    }

    /** The uniform chat detail print (catalogue + techniques screens). */
    public static void printDetails(Player p, Ability a) {
        p.sendMessage(Component.text("— " + a.name() + " —", NamedTextColor.GOLD));
        p.sendMessage(Component.text("Rang " + ScrollCatalog.rank(a)
                + " · " + a.category(), a.rank().color()));
        if (!a.description().isBlank()) {
            p.sendMessage(Component.text(a.description(), NamedTextColor.GRAY));
        }
        if (a.isCastable()) {
            p.sendMessage(Component.text(
                    "Canal : " + a.jutsu().itemType().displayName()
                            + " · " + com.reborn.shinobiabilities.jutsu.TechniqueCosts.label(a) + " · "
                            + (a.jutsu().cooldownMillis() / 1000.0) + "s de recharge"
                            + " · scaling " + a.profile().scalingLabel(),
                    NamedTextColor.DARK_AQUA));
        }
    }
}

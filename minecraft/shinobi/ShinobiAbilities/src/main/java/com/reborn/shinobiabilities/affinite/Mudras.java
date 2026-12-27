package com.reborn.shinobiabilities.affinite;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.mudra.MudraModule;
import com.reborn.shinobicore.mudra.MudraService;
import com.reborn.shinobicore.technique.Mudra;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.Consumer;

/** Le seul lien avec ShinobiCore : l'API publique de ses mudras. La barre, les touches, les sons et le jugement sont les siens. */
final class Mudras {

    private Mudras() {}

    /** Les signes demandés ; à défaut ceux de l'élément, les mêmes pour tous, où chaque rang prolonge celui d'avant. */
    private static List<Mudra> suite(Affinites.Demande d) { return d.suite() != null ? d.suite() : Mudra.suiteStable("maitrise_" + d.element(), Regles.SIGNES[d.rang()]); }

    static int[] rangs(Affinites.Demande d) { return suite(d).stream().mapToInt(Mudra::ordinal).toArray(); }

    /** Pourquoi la barre ne s'ouvrirait pas, ou nul. */
    static String empechement(Player p) {
        MudraModule m = ShinobiCore.get() == null ? null : ShinobiCore.get().mudras();
        if (m == null) return "ShinobiCore n'a pas de mudras.";
        if (!m.actif()) return "les mudras sont éteints sur ce serveur. Un admin peut taper : /porte systeme on";
        if (!p.getListeningPluginChannels().contains(MudraService.CANAL)) return "il manque le mod reborn-hud.";
        return null;
    }

    /** {@code fin} reçoit OK, RATE, TEMPS, COUPE ou FERME. */
    static boolean guider(Player p, Affinites.Demande d, Consumer<String> fin) {
        MudraModule m = ShinobiCore.get().mudras();
        long temps = d.parSigne() > 0 ? d.parSigne() : Regles.PAR_SIGNE[d.rang()];
        return m.guiderAvecRaison(p, suite(d), d.titre(), temps + m.reglages().guideMargeMs(), f -> fin.accept(f.name()));
    }

    static void annuler(Player p) {
        if (ShinobiCore.get() != null && ShinobiCore.get().mudras() != null) ShinobiCore.get().mudras().annuler(p);
    }
}

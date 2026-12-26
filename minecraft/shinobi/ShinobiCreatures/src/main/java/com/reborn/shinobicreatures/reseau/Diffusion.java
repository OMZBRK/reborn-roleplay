package com.reborn.shinobicreatures.reseau;

import com.reborn.shinobicreatures.monde.Creature;
import com.reborn.shinobicreatures.monde.Registre;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Dit aux clients quel corps dessiner et quelle animation jouer. Rien ne part à intervalle régulier : seulement quand un
 * joueur commence à voir une créature, quand son client déclare le canal, et quand l'action change.
 */
public final class Diffusion {

    private final Plugin plugin;
    private final Registre registre;

    public Diffusion(Plugin plugin, Registre registre) {
        this.plugin = plugin;
        this.registre = registre;
    }

    /** Une fois par tick, après la réflexion : au plus un message par créature, le dernier état gagne. */
    public void vider(int tick) {
        for (Creature c : registre.toutes()) {
            if (!c.aDire()) continue;
            byte[] message = message(c, tick);
            for (Player p : c.corps().getTrackedBy()) envoyer(p, message);
        }
    }

    public void envoyer(Player p, Creature c, int tick) {
        envoyer(p, message(c, tick));
    }

    /** Le client vient de déclarer le canal : on lui redit tout ce qu'il voit déjà. */
    public void toutRedire(Player p, int tick) {
        for (Creature c : registre.toutes()) {
            if (c.corps().getTrackedBy().contains(p)) p.sendPluginMessage(plugin, MessageCreature.CANAL, message(c, tick));
        }
    }

    private void envoyer(Player p, byte[] message) {
        if (p.getListeningPluginChannels().contains(MessageCreature.CANAL)) {
            p.sendPluginMessage(plugin, MessageCreature.CANAL, message);
        }
    }

    private static byte[] message(Creature c, int tick) {
        return MessageCreature.ecrire(c.corps().getEntityId(), c.action(), c.age(tick), c.espece().id());
    }
}

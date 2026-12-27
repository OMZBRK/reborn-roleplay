package com.reborn.shinobicore.staff.panel;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.JournalService.Categorie;
import com.reborn.shinobicore.character.PlayerIds;
import com.reborn.shinobicore.character.ShinobiCharacter;
import com.reborn.shinobicore.jetons.JetonsRegles;
import com.reborn.shinobicore.jetons.JetonsRegles.Type;
import com.reborn.shinobicore.jetons.JetonsService;
import com.reborn.shinobicore.journal.Journal;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Poste de garde › Outils › <b>Jetons</b> (canal {@value StaffPanel#CHANNEL}, docs/technique/PLUGINS_REFERENCE.md §4 bis).
 * <ul>
 *   <li>{@code jetons} ({@code t} = compte) → réponse {@code jetons} : soldes et personnages du compte ;</li>
 *   <li>{@code jetons_donner} ({@code t}, {@code type}, {@code c} = personnage pour un jeton de technique, {@code n},
 *       {@code motif}, {@code req}) → {@code jetons} avec {@code dernier}.</li>
 * </ul>
 * Le client ne fait qu'afficher : grade, compte, personnage, type et quantité sont tous revérifiés ici. Une demande déjà
 * reçue ({@code req}) est ignorée, une autre trop rapprochée est refusée : un double clic ne donne jamais deux fois.
 */
final class JetonsPanel {

    private static final long ENTRE_DEUX_MS = 500;

    /** Dernier don d'un membre du staff : sa demande et son heure. */
    private record Dernier(String req, long at) { }

    private final ShinobiCore plugin;
    private final StaffPanel panel;
    private final Map<UUID, Dernier> derniers = new HashMap<>();

    JetonsPanel(ShinobiCore plugin, StaffPanel panel) {
        this.plugin = plugin;
        this.panel = panel;
    }

    /** Dans l'instantané : sa présence dit au mod que ce serveur sait donner des jetons. */
    static JsonObject annonce() {
        JsonObject o = new JsonObject();
        o.addProperty("min", JetonsRegles.GRADE_MIN);
        o.addProperty("max", JetonsRegles.PAR_DON_MAX);
        return o;
    }

    void handle(Player p, int grade, String a, JsonObject in) {
        if (grade < JetonsRegles.GRADE_MIN) {
            panel.toast(p, JetonsService.RESERVE);
            if (a.equals("jetons_donner")) Journal.entree(Categorie.STAFF, "JETONS_REFUS").acteur(p)
                    .detail("grade " + StaffGrades.name(grade) + " · Poste de garde").ecrire();
            return;
        }
        UUID compte = StaffPanel.uuid(in, "t");
        if (compte == null || !connu(compte)) { panel.toast(p, "Joueur introuvable."); return; }
        if (a.equals("jetons")) { envoyer(p, compte, null); return; }
        String req = StaffPanel.str(in, "req");
        long maintenant = System.currentTimeMillis();
        Dernier d = derniers.get(p.getUniqueId());
        if (req.isEmpty() || d != null && d.req().equals(req)) return;
        if (d != null && maintenant - d.at() < ENTRE_DEUX_MS) {
            repondre(p, compte, req, new JetonsService.Don(false, "Trop rapide : ce don n'a pas été fait.", 0, 0));
            return;
        }
        derniers.put(p.getUniqueId(), new Dernier(req, maintenant));
        donner(p, compte, in, req);
    }

    /** Un compte que le serveur a déjà vu, ou qui a un personnage ici : jamais un UUID inventé par un client modifié. */
    private boolean connu(UUID compte) {
        return Bukkit.getPlayer(compte) != null || Bukkit.getOfflinePlayer(compte).hasPlayedBefore()
                || plugin.playerIds() != null && plugin.playerIds().entries().stream().anyMatch(e -> compte.equals(e.ownerId()));
    }

    private void donner(Player p, UUID compte, JsonObject in, String req) {
        JetonsRegles.Demande d = JetonsRegles.lire(in);
        JetonsService.Don don;
        if (d.refus() != null) don = new JetonsService.Don(false, d.refus(), 0, 0);
        else {
            UUID id = d.type() == Type.TECHNIQUE ? StaffPanel.uuid(in, "c") : null;
            ShinobiCharacter perso = id == null ? null : plugin.characters().findById(compte, id).orElse(null);
            don = id != null && perso == null ? new JetonsService.Don(false, "Ce personnage n'existe plus.", 0, 0)
                    : plugin.jetons().changer(p, d.type(), compte, perso, d.n(), d.motif());
            if (don.ok()) panel.log(p, "staff", "Jetons donnés", don.message());
        }
        repondre(p, compte, req, don);
    }

    private void repondre(Player p, UUID compte, String req, JetonsService.Don don) {
        panel.toast(p, don.message());
        JsonObject r = new JsonObject();
        r.addProperty("req", req);
        r.addProperty("ok", don.ok());
        r.addProperty("m", don.message());
        envoyer(p, compte, r);
    }

    private void envoyer(Player p, UUID compte, JsonObject dernier) {
        Player en = Bukkit.getPlayer(compte);
        ShinobiCharacter actif = en == null ? null : plugin.characters().getActive(compte);
        JsonObject o = new JsonObject();
        o.addProperty("t", "jetons");
        o.addProperty("uuid", compte.toString());
        o.addProperty("pseudo", en != null ? en.getName() : panel.store().nameOf(compte));
        o.addProperty("online", en != null);
        o.addProperty("systeme", plugin.emplacements().actif());
        o.addProperty("respec", plugin.statsChannel().tokens().mode().name());
        o.addProperty("stats", plugin.jetons().solde(Type.STATS, compte, null));
        JsonArray l = new JsonArray();
        for (ShinobiCharacter c : List.copyOf(plugin.characters().getAll(compte))) {
            JsonObject j = new JsonObject();
            j.addProperty("id", c.id().toString());
            j.addProperty("pid", c.hasPlayerId() ? PlayerIds.format(c.playerId()) : "");
            j.addProperty("nom", c.name());
            j.addProperty("actif", actif != null && actif.id().equals(c.id()));
            j.addProperty("mort", c.dead());
            j.addProperty("technique", plugin.jetons().solde(Type.TECHNIQUE, compte, c));
            l.add(j);
        }
        o.add("persos", l);
        if (dernier != null) o.add("dernier", dernier);
        panel.send(p, o);
    }
}

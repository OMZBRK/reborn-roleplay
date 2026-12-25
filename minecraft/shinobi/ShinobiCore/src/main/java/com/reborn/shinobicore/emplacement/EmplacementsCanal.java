package com.reborn.shinobicore.emplacement;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.CombatService.TechniqueCombat;
import com.reborn.shinobicore.api.event.CharacterSwitchEvent;
import com.reborn.shinobicore.character.ShinobiCharacter;
import com.reborn.shinobicore.concentration.plaque.PlaqueRegles;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Case;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Etat;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Rang;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Resultat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Canal {@value #CANAL} (JSON UTF-8 brut, champ {@code v}, champs inconnus ignorés ; messages dans
 * docs/gameplay/EMPLACEMENTS_TECHNIQUES.md §5). Le mod affiche, {@link EmplacementsService} décide.
 *
 * <p>Une technique s'apprend ou s'oublie par bien des chemins (parchemin, académie, {@code /sa}, arbre du combat…) : au
 * lieu de les suivre tous, la barre de chaque joueur est recomposée chaque seconde et n'est renvoyée que si elle a changé.
 */
final class EmplacementsCanal implements PluginMessageListener, Listener {

    static final String CANAL = "reborn:techniques";
    private static final int TAILLE_MAX = 512, DEMANDES_S = 5, DESCRIPTION_MAX = 300;

    private final ShinobiCore plugin;
    private final EmplacementsService service;
    private final Gson gson = new Gson();
    /** Ce que le mod de chaque joueur affiche en ce moment. */
    private final Map<UUID, String> derniere = new HashMap<>();
    private final PlaqueRegles.Limiteur<UUID> debit = new PlaqueRegles.Limiteur<>(DEMANDES_S, 1000);
    private int tache = -1;

    EmplacementsCanal(ShinobiCore plugin, EmplacementsService service) {
        this.plugin = plugin;
        this.service = service;
    }

    void demarrer() {
        var m = Bukkit.getMessenger();
        if (!m.isOutgoingChannelRegistered(plugin, CANAL)) m.registerOutgoingPluginChannel(plugin, CANAL);
        m.registerIncomingPluginChannel(plugin, CANAL, this);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        tache = Bukkit.getScheduler().runTaskTimer(plugin, () -> pousser(false), 20L, 20L).getTaskId();
    }

    void arreter() {
        if (tache >= 0) Bukkit.getScheduler().cancelTask(tache);
        Bukkit.getMessenger().unregisterIncomingPluginChannel(plugin, CANAL, this);
        derniere.clear();
    }

    /* ================================================================ réception */

    @Override
    public void onPluginMessageReceived(String channel, Player p, byte[] bytes) {
        if (!CANAL.equals(channel) || bytes.length > TAILLE_MAX) return;
        Demande d = Demande.lire(new String(bytes, StandardCharsets.UTF_8));
        if (d != null) Bukkit.getScheduler().runTask(plugin, () -> recevoir(p, d));
    }

    private void recevoir(Player p, Demande d) {
        if (!p.isOnline()) return;
        boolean ouvrir = d.action().equals("ouvrir");
        if (!debit.essayer(p.getUniqueId(), System.currentTimeMillis())) {
            if (!ouvrir) avis(p, Resultat.refus("Trop vite."));
            return;
        }
        if (!ouvrir) {
            Resultat r = d.action().equals("poser") ? service.poser(p, d.c(), d.id(), d.jeton()) : service.echanger(p, d.c(), d.d());
            avis(p, r);
            if (!r.ok()) return;
            pousser(p, true, service.techniques());
        }
        // Éteint ou en essai libre, il n'y a pas d'écran à remplir : le mod apprend seulement que la barre d'origine vaut.
        if (service.impose(p)) etat(p);
        else pousser(p, true);
    }

    /* ================================================================ envoi */

    void pousserATous() { pousser(true); }

    private void pousser(boolean force) {
        Map<String, TechniqueCombat> techniques = service.actif() ? service.techniques() : Map.of();
        for (Player p : Bukkit.getOnlinePlayers()) {
            service.nettoyer(p, techniques);
            pousser(p, force, techniques);
        }
    }

    void pousser(Player p, boolean force) { pousser(p, force, service.techniques()); }

    /** La barre, si elle a changé (ou {@code force}) ; repart aussi quand le personnage apprend ou oublie une technique. */
    private void pousser(Player p, boolean force, Map<String, TechniqueCombat> techniques) {
        if (!p.getListeningPluginChannels().contains(CANAL)) return;
        JsonObject o = base("barre");
        boolean impose = service.impose(p);
        o.addProperty("actif", impose);
        String vu = "";
        if (impose) {
            ShinobiCharacter c = service.perso(p);
            cases(o, p, c, service.etat(c), techniques);
            vu = c == null ? "" : c.id() + "/" + c.knownAbilities().hashCode();
        }
        String json = gson.toJson(o);
        if (!json.concat(vu).equals(derniere.put(p.getUniqueId(), json.concat(vu))) || force) envoyer(p, json);
    }

    /** L'écran : cases, jetons, délai, techniques connues, et pourquoi rien ne peut changer maintenant. */
    void etat(Player p) {
        ShinobiCharacter c = service.perso(p);
        if (c == null) {
            avis(p, Resultat.refus("Choisis d'abord un personnage."));
            return;
        }
        Map<String, TechniqueCombat> techniques = service.techniques();
        Etat e = service.etat(c);
        JsonObject o = base("etat");
        cases(o, p, c, e, techniques);
        o.addProperty("jetons", e.jetons());
        o.addProperty("prochain", service.attente(c));
        double jours = service.reglages().delaiJours();
        if (jours == Math.rint(jours)) o.addProperty("delai", (int) jours);
        else o.addProperty("delai", jours);
        String verrou = service.verrou(p);
        if (verrou != null) o.addProperty("verrou", verrou);
        JsonArray l = new JsonArray();
        for (TechniqueCombat t : techniques.values()) if (service.connue(p, c, t)) l.add(technique(t));
        o.add("techniques", l);
        envoyer(p, gson.toJson(o));
    }

    private void avis(Player p, Resultat r) {
        JsonObject o = base("avis");
        o.addProperty("ok", r.ok());
        o.addProperty("texte", r.texte());
        envoyer(p, gson.toJson(o));
    }

    private void cases(JsonObject message, Player p, ShinobiCharacter c, Etat e, Map<String, TechniqueCombat> techniques) {
        cases(message, e, techniques, service::rang, k -> service.perdue(p, c, k, techniques));
    }

    /**
     * {@code cases}, et {@code libre} si les emplacements n'ont pas de rang. Le {@code r} d'une case est alors le rang de la
     * technique posée, aujourd'hui : une simple information, absente d'une case vide ou d'une technique retirée.
     */
    static void cases(JsonObject message, Etat e, Map<String, TechniqueCombat> techniques, Function<TechniqueCombat, Rang> rang,
                      Predicate<Case> perdue) {
        if (e.libre()) message.addProperty("libre", true);
        JsonArray l = new JsonArray();
        for (Case k : e.cases()) {
            JsonObject o = new JsonObject();
            TechniqueCombat t = k.vide() ? null : techniques.get(k.id());
            Rang r = !e.libre() ? k.rang() : t == null ? null : rang.apply(t);
            if (r != null) o.addProperty("r", r.name());
            if (!k.vide()) {
                o.addProperty("id", k.id());
                o.addProperty("nom", t == null ? EmplacementsService.nom(k.id()) : EmplacementsService.nom(t));
                if (perdue.test(k)) o.addProperty("perdu", true);
            }
            l.add(o);
        }
        message.add("cases", l);
    }

    private JsonObject technique(TechniqueCombat t) {
        JsonObject o = new JsonObject();
        o.addProperty("id", t.id());
        o.addProperty("nom", EmplacementsService.nom(t));
        o.addProperty("r", service.rang(t).name());
        if (t.nature() != null) o.addProperty("nature", t.nature());
        if (t.style() != null) o.addProperty("style", t.style());
        String d = EmplacementsRegles.sansSignes(t.description());
        o.addProperty("desc", d.length() <= DESCRIPTION_MAX ? d : d.substring(0, DESCRIPTION_MAX - 1) + "…");
        return o;
    }

    static JsonObject base(String t) {
        JsonObject o = new JsonObject();
        o.addProperty("v", Demande.VERSION);
        o.addProperty("t", t);
        return o;
    }

    private void envoyer(Player p, String json) {
        if (!plugin.isEnabled() || !p.getListeningPluginChannels().contains(CANAL)) return;
        p.sendPluginMessage(plugin, CANAL, json.getBytes(StandardCharsets.UTF_8));
    }

    /* ================================================================ moments où la barre part d'office */

    /** Le mod vient d'annoncer qu'il écoute. */
    @EventHandler
    public void canal(PlayerRegisterChannelEvent e) {
        if (CANAL.equals(e.getChannel())) plusTard(e.getPlayer());
    }

    /** L'événement part avant que le nouveau personnage soit actif : un tick plus tard, c'est bien sa barre. */
    @EventHandler
    public void personnage(CharacterSwitchEvent e) { plusTard(e.player()); }

    private void plusTard(Player p) {
        Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) pousser(p, true); });
    }

    @EventHandler
    public void quitter(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        derniere.remove(id);
        debit.oublier(id);
        service.oublier(id);
    }
}

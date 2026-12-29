package com.reborn.shinobicore.emplacement;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.api.CharacterService.ResolvedCharacter;
import com.reborn.shinobicore.api.CombatService.TechniqueCombat;
import com.reborn.shinobicore.api.JournalService.Categorie;
import com.reborn.shinobicore.character.LearnOrigin;
import com.reborn.shinobicore.character.PlayerIds;
import com.reborn.shinobicore.character.ShinobiCharacter;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Case;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Etat;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Rang;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Reglages;
import com.reborn.shinobicore.emplacement.EmplacementsRegles.Resultat;
import com.reborn.shinobicore.jetons.JetonsRegles;
import com.reborn.shinobicore.jetons.JetonsService;
import com.reborn.shinobicore.journal.Journal;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * {@code /emplacements} (docs/gameplay/EMPLACEMENTS_TECHNIQUES.md §4). Un joueur y lit où régler ses techniques ; tout le
 * reste demande {@value #STAFF}. Les cibles acceptent un pseudo, un nom RP ou un {@code #N°}, même hors ligne. Chaque
 * changement d'un personnage s'écrit au journal {@code STAFF}.
 */
final class EmplacementsCommand implements TabExecutor {

    static final String TITRE = "§6[Emplacements] §f";
    private static final String STAFF = "shinobicore.emplacements.staff";
    private static final List<String> SOUS = List.of("systeme", "voir", "apprendre", "oublier", "poser", "jeton", "delai",
            "rang", "liste", "libre");
    private static final List<String> AVEC_CIBLE = List.of("voir", "apprendre", "oublier", "poser", "jeton", "jetons", "delai", "libre");
    /** Ouvertes aux grades du Poste de garde ({@link JetonsRegles#GRADE_MIN}), sans {@value #STAFF}. */
    private static final List<String> POUR_LES_GRADES = List.of("voir", "jeton", "jetons");
    private static final List<String> RANGS = List.of("D", "C", "B", "A", "S");
    private static final String TOUT = "tout", VIDE = "vide", AUTO = "auto";

    private final ShinobiCore plugin;
    private final EmplacementsService svc;

    EmplacementsCommand(ShinobiCore plugin, EmplacementsService svc) {
        this.plugin = plugin;
        this.svc = svc;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        boolean staff = s.hasPermission(STAFF);
        String sous = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        if (POUR_LES_GRADES.contains(sous) && !staff) {   // un Modérateur sans la permission op : ces deux-là seulement
            if (!JetonsService.peut(s, STAFF)) err(s, JetonsService.RESERVE);
            else if (sous.equals("voir")) voir(s, a);
            else jeton(s, a);
            return true;
        }
        if (a.length == 0 || !staff) {
            if (s instanceof Player) s.sendMessage(svc.actif()
                    ? TITRE + "Tes huit techniques se règlent dans ta fiche (§eK§f), onglet Techniques, ou avec §eF8§f."
                    : TITRE + "Les emplacements sont éteints : ta barre de combat reste libre.");
            if (staff) aide(s);
            return true;
        }
        switch (sous) {
            case "systeme", "système" -> systeme(s, a);
            case "voir" -> voir(s, a);
            case "apprendre" -> savoir(s, a, true);
            case "oublier" -> savoir(s, a, false);
            case "poser" -> poser(s, a);
            case "jeton", "jetons" -> jeton(s, a);
            case "delai", "délai" -> delai(s, a);
            case "rang" -> rang(s, a);
            case "liste" -> liste(s, a);
            case "libre" -> libre(s, a);
            default -> aide(s);
        }
        return true;
    }

    /* ================================================================ réglages du serveur */

    private void systeme(CommandSender s, String[] a) {
        String v = a.length < 2 ? "" : a[1].toLowerCase(Locale.ROOT);
        if (!v.equals("on") && !v.equals("off")) {
            s.sendMessage(TITRE + resume() + " · §e/emplacements systeme on|off");
            return;
        }
        if (!svc.allumer(v.equals("on"))) { nonEcrit(s); return; }
        Journal.entree(Categorie.STAFF, "EMPLACEMENTS_SYSTEME").acteur(s).detail(v).ecrire();
        s.sendMessage(TITRE + (svc.actif() ? "§aAllumés§f pour tout le serveur : seules les techniques connues et posées partent."
                : "§cÉteints§f pour tout le serveur : la barre libre revient."));
        if (svc.actif() && !svc.combatPresent()) err(s, "Aucun moteur de combat ne s'est présenté : rien à poser pour l'instant.");
    }

    /** « Système allumé · 8 emplacements de tout rang, sans délai » : les réglages en cours, relus après {@code /sc reload}. */
    private String resume() {
        return "Système " + (svc.actif() ? "§aallumé" : "§céteint") + "§f · " + reglage(svc.reglages());
    }

    static String reglage(Reglages r) {
        String places = r.places().libre() ? r.places().libres() + " emplacement(s) de tout rang"
                : "emplacements par rang : " + String.join(", ", Arrays.stream(Rang.values())
                        .filter(x -> r.places().nombre().getOrDefault(x, 0) > 0).map(x -> r.places().nombre().get(x) + " " + x).toList());
        return places + (r.delaiMs() > 0 ? ", " + EmplacementsRegles.duree(r.delaiMs()) + " entre deux changements" : ", sans délai");
    }

    private void rang(CommandSender s, String[] a) {
        if (a.length < 3) { err(s, "/emplacements rang <technique> <D|C|B|A|S|auto>"); return; }
        TechniqueCombat t = technique(s, a[1]);
        if (t == null) return;
        Rang r = Rang.lire(a[2]);
        if (r == null && !a[2].equalsIgnoreCase(AUTO)) { err(s, "Rang inconnu : D, C, B, A, S ou auto."); return; }
        Rang avant = svc.rang(t);
        if (!svc.regler(t, r)) { nonEcrit(s); return; }
        Rang apres = svc.rang(t);
        Journal.entree(Categorie.STAFF, "EMPLACEMENTS_RANG").acteur(s).detail(t.id() + " · " + avant + " → " + apres).ecrire();
        ok(s, EmplacementsService.nom(t) + " : rang " + apres + (r != null ? "." : regle(t) ? " (réglage livré)." : " (sa place dans l'arbre)."));
        if (apres != avant) s.sendMessage(svc.reglages().places().libre() ? "§7Ceux qui l'ont posée la gardent : les emplacements acceptent tous les rangs."
                : "§7Ceux qui l'avaient posée la remplacent sans jeton.");
    }

    private void liste(CommandSender s, String[] a) {
        Rang r = a.length < 2 ? null : Rang.lire(a[1]);
        String nature = a.length < 2 || r != null ? null : a[1].toLowerCase(Locale.ROOT);
        if (nature != null && !natures().contains(nature)) { err(s, "/emplacements liste [rang|nature]"); return; }
        List<TechniqueCombat> l = svc.techniques().values().stream()
                .filter(t -> (r == null || svc.rang(t) == r) && (nature == null || nature.equals(EmplacementsService.nature(t)))).toList();
        s.sendMessage(TITRE + l.size() + " technique(s)" + (l.isEmpty() && !svc.combatPresent() ? " : aucun moteur de combat." : "."));
        for (Rang x : Rang.values()) {
            List<String> noms = l.stream().filter(t -> svc.rang(t) == x)
                    .map(t -> "§f" + t.id() + (regle(t) ? "§e*" : "")).toList();
            if (!noms.isEmpty()) s.sendMessage("§6" + x + " §7(" + noms.size() + ") " + String.join("§7, ", noms));
        }
        if (l.stream().anyMatch(this::regle)) s.sendMessage("§e*§7 rang réglé à la main ; les autres viennent de l'arbre du combat.");
    }

    private void libre(CommandSender s, String[] a) {
        Player p = a.length > 1 ? PlayerIds.online(s, a[1]) : s instanceof Player x ? x : null;
        if (p == null) { err(s, a.length > 1 ? "Joueur introuvable en ligne : " + a[1] : "/emplacements libre <joueur>"); return; }
        boolean oui = svc.basculerLibre(p);
        Journal.entree(Categorie.STAFF, "EMPLACEMENTS_LIBRE").acteur(s).cible(p).detail(oui ? "on" : "off").ecrire();
        ok(s, p.getName() + (oui ? " : essai libre jusqu'à sa déconnexion, ni emplacement ni apprentissage." : " : essai libre terminé."));
        if (p != s) p.sendMessage(TITRE + (oui ? "Essai libre : toutes les techniques, jusqu'à ta déconnexion." : "Essai libre terminé."));
    }

    /* ================================================================ un personnage */

    private void voir(CommandSender s, String[] a) {
        ShinobiCharacter c = a.length < 2 ? cible(s, a, 2, "voir <joueur>") : vise(s, nom(a, 1, a.length));
        if (c == null) return;
        Player p = EmplacementsService.joueur(plugin, c);
        Map<String, TechniqueCombat> l = svc.techniques();
        Etat e = svc.etat(c);
        long attente = svc.attente(c);
        s.sendMessage(TITRE + nom(c) + " · " + e.jetons() + " jeton(s)" + (svc.reglages().delaiMs() <= 0 ? ""
                : " · prochain changement : " + (attente > 0 ? "dans " + EmplacementsRegles.duree(attente) : "possible")));
        for (int i = 0; i < e.cases().size(); i++) {
            Case k = e.cases().get(i);
            TechniqueCombat t = l.get(k.id());
            s.sendMessage(ligne(e.libre(), i, k, t == null ? null : svc.rang(t), svc.perdue(p, c, k, l), t != null && !svc.connue(p, c, t)));
        }
        if (p == null) s.sendMessage("§7Pas en jeu sur ce personnage : son arbre de compétences n'est pas vérifié.");
    }

    /**
     * Une touche dans {@code voir}. Réparti, le rang est celui de l'emplacement ; libre, c'est celui de la technique posée.
     *
     * @param rang rang d'aujourd'hui de la technique, null si la case est vide ou la technique retirée
     */
    static String ligne(boolean libre, int i, Case k, Rang rang, boolean perdue, boolean fermee) {
        return "§e" + (i + 1) + (libre ? " " : " §7rang " + k.rang() + " · ") + (k.vide() ? "§8vide" : "§f" + k.id()
                + (libre && rang != null ? " §7rang " + rang : "")
                + (perdue ? libre ? " §c(oubliée, réservée ou retirée)" : " §c(oubliée, réservée, retirée ou d'un autre rang)"
                : fermee ? " §7(pas débloquée dans son arbre, F9)" : ""));
    }

    /**
     * {@code apprendre} et {@code oublier} : une technique, une nature ou toutes. Jamais un style, qui se débloque dans l'arbre.
     * « tout » ne donne jamais une nature fermée : il faut la nommer.
     */
    private void savoir(CommandSender s, String[] a, boolean apprendre) {
        ShinobiCharacter c = cible(s, a, 3, (apprendre ? "apprendre" : "oublier") + " <joueur> <technique|nature|tout>");
        if (c == null) return;
        String quoi = a[2].toLowerCase(Locale.ROOT);
        List<TechniqueCombat> l;
        if (quoi.equals(TOUT) || natures().contains(quoi)) {
            l = svc.techniques().values().stream()
                    .filter(t -> quoi.equals(EmplacementsService.nature(t)) || quoi.equals(TOUT) && EmplacementsService.nature(t) != null
                            && !(apprendre && EmplacementsRegles.fermee(EmplacementsService.nature(t)))).toList();
            if (l.isEmpty()) { err(s, "Aucune technique de nature : le moteur de combat ne s'est pas présenté."); return; }
        } else if (!apprendre && svc.techniques().get(quoi) == null && c.knowsAbility(quoi)) {
            // retirée du jeu depuis : le staff peut encore la faire oublier
            c.forgetAbility(quoi);
            fini(s, c, false, quoi, 1);
            return;
        } else {
            TechniqueCombat t = technique(s, quoi);
            if (t == null) return;
            if (EmplacementsService.nature(t) == null) {
                err(s, EmplacementsService.nom(t) + " est une technique de style : elle se débloque dans l'arbre de compétences (F9).");
                return;
            }
            l = List.of(t);
        }
        int n = 0;
        for (TechniqueCombat t : l) if (apprendre ? c.learnAbility(t.id(), LearnOrigin.STAFF) : c.forgetAbility(t.id())) n++;
        if (n == 0) { err(s, nom(c) + (apprendre ? " connaît déjà tout cela." : " ne connaît rien de cela.")); return; }
        fini(s, c, apprendre, l.size() == 1 ? EmplacementsService.nom(l.getFirst()) : quoi, n);
    }

    private void fini(CommandSender s, ShinobiCharacter c, boolean apprendre, String quoi, int n) {
        svc.changee(c);
        journal(s, c, apprendre ? "EMPLACEMENTS_APPRENDRE" : "EMPLACEMENTS_OUBLIER", quoi + " · " + n + " technique(s)");
        ok(s, nom(c) + " : " + quoi + (apprendre ? ", " + n + " apprise(s)." : ", " + n + " oubliée(s)."));
        Player p = EmplacementsService.joueur(plugin, c);
        if (apprendre && p != null) p.sendMessage(TITRE + (n == 1 ? "Nouvelle technique : " + quoi + "." : n + " nouvelles techniques."));
    }

    private void poser(CommandSender s, String[] a) {
        ShinobiCharacter c = cible(s, a, 4, "poser <joueur> <1-8> <technique|vide>");
        if (c == null) return;
        TechniqueCombat t = null;
        if (!a[3].equalsIgnoreCase(VIDE) && (t = technique(s, a[3])) == null) return;
        Integer n = entier(a[2]);
        Resultat r = svc.poserStaff(c, n == null ? -1 : n - 1, t);
        if (!r.ok()) { err(s, r.texte()); return; }
        journal(s, c, "EMPLACEMENTS_POSER", "touche " + n + " · " + (t == null ? VIDE : t.id()));
        ok(s, nom(c) + " : " + r.texte());
    }

    /** Le nombre est le dernier mot : tout ce qui est avant est le nom, qui peut contenir des espaces. */
    private void jeton(CommandSender s, String[] a) {
        Integer n = a.length < 3 ? null : entier(a[a.length - 1]);
        if (n == null || n == 0) { err(s, "/emplacements jeton <joueur|#N°> <+n|-n>"); return; }
        JetonsService.Cible c = plugin.jetons().cible(s, nom(a, 1, a.length - 1), JetonsRegles.Type.TECHNIQUE);
        if (c.perso() == null) { err(s, c.refus()); return; }
        JetonsService.Don d = plugin.jetons().changer(s, JetonsRegles.Type.TECHNIQUE, c.compte(), c.perso(), n, "");
        if (d.ok()) ok(s, d.message()); else err(s, d.message());
    }

    private static String nom(String[] a, int de, int a2) { return String.join(" ", Arrays.copyOfRange(a, de, a2)); }

    /** Comme {@link #jeton} : en ligne ou non, et jamais au hasard entre deux personnages du même nom. */
    private ShinobiCharacter vise(CommandSender s, String nom) {
        JetonsService.Cible c = plugin.jetons().cible(s, nom, JetonsRegles.Type.TECHNIQUE);
        if (c.perso() == null) err(s, c.refus());
        return c.perso();
    }

    private void delai(CommandSender s, String[] a) {
        if (svc.reglages().delaiMs() <= 0) { err(s, "Aucun délai entre deux changements sur ce serveur : rien à effacer."); return; }
        ShinobiCharacter c = cible(s, a, 2, "delai <joueur>");
        if (c == null) return;
        svc.effacerDelai(c);
        journal(s, c, "EMPLACEMENTS_DELAI", "effacé");
        ok(s, nom(c) + " : délai effacé, il peut changer une technique tout de suite.");
    }

    /* ================================================================ aides */

    /** Le personnage visé par {@code a[1]}, ou null (le staff a déjà sa réponse). */
    private ShinobiCharacter cible(CommandSender s, String[] a, int mots, String usage) {
        if (a.length < mots) { err(s, "/emplacements " + usage); return null; }
        ResolvedCharacter r = PlayerIds.character(s, a[1]);
        if (r == null) err(s, "Personnage introuvable : " + a[1] + ".");
        return r == null ? null : r.character();
    }

    private TechniqueCombat technique(CommandSender s, String id) {
        TechniqueCombat t = svc.techniques().get(id.toLowerCase(Locale.ROOT));
        if (t == null) err(s, svc.combatPresent() ? "Technique inconnue : " + id + "." : "Le moteur de combat ne s'est pas présenté.");
        return t;
    }

    private List<String> natures() {
        return svc.techniques().values().stream().map(EmplacementsService::nature).filter(Objects::nonNull).distinct().toList();
    }

    private boolean regle(TechniqueCombat t) { return svc.reglages().rangs().containsKey(t.id()); }

    /** « 3 », « +3 », « -3 » ; null si ce n'est pas un nombre. */
    private static Integer entier(String s) {
        try { return Integer.valueOf(s); } catch (NumberFormatException e) { return null; }
    }

    private static String nom(ShinobiCharacter c) { return PlayerIds.prefix(c) + c.name(); }

    private static void journal(CommandSender s, ShinobiCharacter c, String action, String detail) {
        Journal.entree(Categorie.STAFF, action).acteur(s).ciblePersonnage(c.ownerId(), c.id()).detail(detail).ecrire();
    }

    private static void nonEcrit(CommandSender s) {
        err(s, "techniques.yml n'a pas pu être écrit : rien n'a changé (détail dans la console).");
    }

    private static void ok(CommandSender s, String m) { s.sendMessage("§a" + m); }

    private static void err(CommandSender s, String m) { s.sendMessage("§c" + m); }

    private void aide(CommandSender s) {
        s.sendMessage(TITRE + resume() + ".");
        for (String l : List.of("systeme <on|off>", "voir <joueur>", "apprendre|oublier <joueur> <technique|nature|tout>",
                "poser <joueur> <1-8> <technique|vide>", "jeton <joueur> <+n|-n>", "delai <joueur>",
                "rang <technique> <D|C|B|A|S|auto>", "liste [rang|nature]", "libre [joueur]")) {
            s.sendMessage("§e/emplacements " + l);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>();
        boolean staff = s.hasPermission(STAFF);
        String op = a[0].toLowerCase(Locale.ROOT);
        if (!staff && (!JetonsService.peut(s, STAFF) || a.length > 1 && !POUR_LES_GRADES.contains(op))) return out;
        if (a.length == 1) out.addAll(staff ? SOUS : List.of("voir", "jeton"));
        else if (a.length == 2 && AVEC_CIBLE.contains(op)) for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        else if (a.length == 2) switch (op) {
            case "systeme" -> out.addAll(List.of("on", "off"));
            case "rang" -> out.addAll(svc.techniques().keySet());
            case "liste" -> { out.addAll(RANGS); out.addAll(natures()); }
            default -> { }
        }
        else if (a.length == 3) switch (op) {
            case "apprendre", "oublier" -> {
                out.add(TOUT);
                out.addAll(natures());
                for (TechniqueCombat t : svc.techniques().values()) if (EmplacementsService.nature(t) != null) out.add(t.id());
            }
            case "poser" -> { for (int i = 1; i <= EmplacementsRegles.MAX; i++) out.add(String.valueOf(i)); }
            case "jeton", "jetons" -> out.addAll(List.of("+1", "+2", "+3", "+5", "+10", "-1"));
            case "rang" -> { out.addAll(RANGS); out.add(AUTO); }
            default -> { }
        }
        else if (a.length == 4 && op.equals("poser")) { out.add(VIDE); out.addAll(svc.techniques().keySet()); }
        String debut = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(debut));
        return out;
    }
}

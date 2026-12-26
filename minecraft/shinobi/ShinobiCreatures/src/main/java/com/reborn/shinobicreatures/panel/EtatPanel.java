package com.reborn.shinobicreatures.panel;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.reborn.shinobicreatures.espece.Catalogue;
import com.reborn.shinobicreatures.espece.Espece;
import com.reborn.shinobicreatures.monde.Apparitions;
import com.reborn.shinobicreatures.monde.Creature;
import com.reborn.shinobicreatures.monde.Origine;
import com.reborn.shinobicreatures.monde.Registre;
import com.reborn.shinobicreatures.regles.FormatRegles;
import com.reborn.shinobicreatures.regles.GestionRegles;
import com.reborn.shinobicreatures.regles.GroupeBiomes;
import com.reborn.shinobicreatures.regles.Regles;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Ce que le panel voit : l'état léger, chaque seconde, et le détail, seulement quand il change (CREATURES.md §4.4, §4.5). */
public final class EtatPanel {

    private static final int JOUEURS_MAX = 200;
    /** L'état ne doit pas dépasser 16 Ko en tout : la liste s'arrête avant, le reste (32 espèces) tient dans la marge. */
    static final int OCTETS_JOUEURS = 12 * 1024;
    private static final int MONDES_MAX = 100;
    private static final int PHRASE_MAX = 300;

    private final GestionRegles gestion;
    private final Registre registre;
    private final Supplier<Catalogue> catalogue;
    private final IntSupplier lecture;
    private final String demarrage;

    /**
     * @param lecture   numéro qui augmente quand les espèces ou les mondes changent
     * @param demarrage heure de démarrage du plugin, en ms Unix
     */
    public EtatPanel(GestionRegles gestion, Registre registre, Supplier<Catalogue> catalogue, IntSupplier lecture,
                     long demarrage) {
        this.gestion = gestion;
        this.registre = registre;
        this.catalogue = catalogue;
        this.lecture = lecture;
        this.demarrage = Long.toString(demarrage, 36);
    }

    public JsonObject etat() { return etat(Bukkit.getOnlinePlayers()); }

    JsonObject etat(Collection<? extends Player> enLigne) {
        Regles r = gestion.regles();
        JsonObject o = new JsonObject();
        o.addProperty("pause", r.pause());
        o.addProperty("versionRegles", r.version());
        o.add("presentes", nombres(registre.auto(), registre.staff()));

        Map<String, int[]> parEspece = new TreeMap<>();
        catalogue.get().toutes().keySet().forEach(id -> parEspece.put(id, new int[2]));
        for (Creature c : registre.toutes()) {
            if (!c.morte()) parEspece.computeIfAbsent(c.espece().id(), k -> new int[2])[c.origine() == Origine.AUTO ? 0 : 1]++;
        }
        JsonArray especes = new JsonArray();
        parEspece.forEach((id, n) -> {
            JsonObject e = new JsonObject();
            e.addProperty("id", id);
            e.addProperty("auto", n[0]);
            e.addProperty("staff", n[1]);
            especes.add(e);
        });
        o.add("especes", especes);
        o.add("joueurs", joueurs(enLigne));
        phrase(o, "alerte", gestion.alerte());
        return o;
    }

    private JsonArray joueurs(Collection<? extends Player> enLigne) {
        JsonArray joueurs = new JsonArray();
        int octets = 0;
        for (Player p : enLigne) {
            String monde = p.getWorld().getName();
            JsonObject j = new JsonObject();
            j.addProperty("uuid", p.getUniqueId().toString());
            j.addProperty("pseudo", p.getName());
            j.addProperty("monde", monde);
            j.addProperty("autour", registre.compter(monde, p.getX(), p.getZ(), Apparitions.RAYON_PLAFOND, null));
            octets += j.toString().getBytes(StandardCharsets.UTF_8).length + 1;
            if (joueurs.size() >= JOUEURS_MAX || octets > OCTETS_JOUEURS) break;
            joueurs.add(j);
        }
        return joueurs;
    }

    /**
     * Change dès que le détail change. L'heure de démarrage en fait partie : un fichier d'espèce modifié serveur éteint
     * laisse les deux numéros pareils, et le panel garderait l'ancien détail.
     */
    public String empreinte() { return gestion.regles().version() + "-" + lecture.getAsInt() + "-" + demarrage; }

    public JsonObject detail() {
        return detail(Bukkit.getWorlds().stream().map(w -> w.getName()).toList());
    }

    JsonObject detail(List<String> mondesCharges) {
        Regles r = gestion.regles();
        JsonObject regles = new JsonObject();
        regles.addProperty("version", r.version());
        regles.addProperty("modifieA", r.modifieA());
        regles.addProperty("modifiePar", r.modifiePar());
        FormatRegles.contenu(regles, r);

        JsonArray especes = new JsonArray();
        catalogue.get().toutes().forEach((id, lue) -> {
            Espece e = lue.espece();
            JsonObject j = new JsonObject();
            j.addProperty("id", id);
            j.addProperty("nom", lue.nom());
            j.addProperty("pluriel", lue.pluriel());
            j.addProperty("feminin", lue.feminin());
            j.addProperty("caractere", e == null ? "" : e.caractere().name().toLowerCase(Locale.ROOT));
            j.addProperty("vie", e == null ? 0 : e.vie());
            j.addProperty("degats", e == null ? 0 : e.degats());
            phrase(j, "probleme", lue.probleme());
            especes.add(j);
        });
        JsonArray groupes = new JsonArray();
        for (GroupeBiomes g : GroupeBiomes.values()) {
            JsonObject j = new JsonObject();
            j.addProperty("id", g.id());
            j.addProperty("nom", g.nom());
            groupes.add(j);
        }
        JsonArray mondes = new JsonArray();
        mondesCharges.stream().limit(MONDES_MAX).forEach(mondes::add);
        JsonObject cat = new JsonObject();
        cat.add("especes", especes);
        cat.add("groupes", groupes);
        cat.add("mondes", mondes);

        JsonObject limites = new JsonObject();
        limites.addProperty("parOrdre", Ordres.PAR_ORDRE);
        limites.addProperty("staff", Ordres.STAFF_MAX);

        JsonObject o = new JsonObject();
        o.add("regles", regles);
        o.add("catalogue", cat);
        o.add("limites", limites);
        return o;
    }

    private static JsonObject nombres(int auto, int staff) {
        JsonObject o = new JsonObject();
        o.addProperty("auto", auto);
        o.addProperty("staff", staff);
        return o;
    }

    private static void phrase(JsonObject o, String nom, String s) {
        if (s == null) o.add(nom, JsonNull.INSTANCE);
        else o.addProperty(nom, s.length() > PHRASE_MAX ? s.substring(0, PHRASE_MAX) : s);
    }
}

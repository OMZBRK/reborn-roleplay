package com.reborn.shinobicreatures.panel;

import com.google.gson.JsonObject;
import com.reborn.shinobicore.api.EtatService;
import com.reborn.shinobicore.api.etat.Cadre;
import com.reborn.shinobicreatures.Issue;
import com.reborn.shinobicreatures.Reglages;
import com.reborn.shinobicreatures.ValeurInvalide;
import com.reborn.shinobicreatures.espece.Catalogue;
import com.reborn.shinobicreatures.espece.Espece;
import com.reborn.shinobicreatures.monde.Naissance;
import com.reborn.shinobicreatures.monde.Origine;
import com.reborn.shinobicreatures.monde.Places;
import com.reborn.shinobicreatures.monde.Registre;
import com.reborn.shinobicreatures.monde.Troupe;
import com.reborn.shinobicreatures.regles.Apparition;
import com.reborn.shinobicreatures.regles.Champs;
import com.reborn.shinobicreatures.regles.FormatRegles;
import com.reborn.shinobicreatures.regles.GestionRegles;
import com.reborn.shinobicreatures.regles.GroupeBiomes;
import com.reborn.shinobicreatures.regles.Regles;
import com.reborn.shinobicreatures.regles.ZoneInterdite;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Les ordres du panel (docs/technique/CREATURES.md §4.6). Rien de ce qui arrive n'est cru : chaque champ est contrôlé de
 * nouveau ici, avec les mêmes bornes que l'API. Fil principal.
 */
public final class Ordres {

    static final int PAR_ORDRE = 8;
    static final int STAFF_MAX = 16;
    private static final int ESSAIS = 12;

    static final String INDISPONIBLE = "Cette créature n'est pas disponible sur ce serveur.";
    static final String MONDE_INCONNU = "Ce monde n'existe pas sur ce serveur.";

    private final GestionRegles gestion;
    private final Registre registre;
    private final Troupe troupe;
    private final Naissance naissance;
    private final Supplier<Catalogue> catalogue;
    private final Supplier<Reglages> reglages;
    private final Supplier<EtatService> etats;
    private final LongSupplier horloge;

    public Ordres(GestionRegles gestion, Registre registre, Troupe troupe, Naissance naissance,
                  Supplier<Catalogue> catalogue, Supplier<Reglages> reglages, Supplier<EtatService> etats, LongSupplier horloge) {
        this.gestion = gestion;
        this.registre = registre;
        this.troupe = troupe;
        this.naissance = naissance;
        this.catalogue = catalogue;
        this.reglages = reglages;
        this.etats = etats;
        this.horloge = horloge;
    }

    /** Rend toujours une issue : un champ mal écrit n'est pas une panne. */
    public CompletionStage<Issue> executer(String action, JsonObject d, String acteur) {
        try {
            return switch (action) {
                case "apparaitre" -> CompletableFuture.completedFuture(apparaitre(d));
                case "retirer" -> CompletableFuture.completedFuture(retirer(d));
                case "pause" -> gestion.pause(Champs.booleen(d, "pause"));
                case "plafonds" -> plafonds(d, acteur);
                case "mondes" -> mondes(d, acteur);
                case "regles" -> regles(d, acteur);
                default -> CompletableFuture.completedFuture(Issue.inconnue(action));
            };
        } catch (ValeurInvalide e) {
            return CompletableFuture.completedFuture(Issue.malEcrite(e.getMessage()));
        }
    }

    /* ================================================================ réglages */

    private CompletionStage<Issue> plafonds(JsonObject d, String acteur) {
        int joueur = FormatRegles.plafondJoueur(d), serveur = FormatRegles.plafondServeur(d);
        return gestion.changer(version(d), acteur, r -> r.avecPlafonds(joueur, serveur),
                r -> "Plafonds enregistrés : " + joueur + " par joueur, " + serveur + " sur le serveur.");
    }

    private CompletionStage<Issue> mondes(JsonObject d, String acteur) {
        int base = version(d);
        List<String> mondes = FormatRegles.mondes(d);
        List<ZoneInterdite> zones = FormatRegles.zones(d);
        Regles avant = gestion.regles();
        // Un monde déchargé reste permis s'il était déjà réglé : sinon, impossible de changer autre chose.
        for (String m : mondes) if (!avant.mondes().contains(m) && Bukkit.getWorld(m) == null) return refus(MONDE_INCONNU);
        for (ZoneInterdite z : zones) {
            boolean dejaLa = avant.mondes().contains(z.monde())
                    || avant.zones().stream().anyMatch(a -> a.monde().equals(z.monde()));
            if (!dejaLa && Bukkit.getWorld(z.monde()) == null) return refus(MONDE_INCONNU);
        }
        return gestion.changer(base, acteur, r -> r.avecMondes(mondes, zones), r -> "Mondes et zones enregistrés.");
    }

    private CompletionStage<Issue> regles(JsonObject d, String acteur) {
        int base = version(d);
        Map<GroupeBiomes, List<Apparition>> groupes = FormatRegles.groupes(d);
        List<String> dejaLa = gestion.regles().especes();
        for (List<Apparition> liste : groupes.values()) {
            for (Apparition a : liste) {
                if (!catalogue.get().connait(a.espece()) && !dejaLa.contains(a.espece())) return refus(INDISPONIBLE);
            }
        }
        return gestion.changer(base, acteur, r -> r.avecGroupes(groupes),
                r -> "Réglages enregistrés (version " + r.version() + ").");
    }

    private static int version(JsonObject d) { return Champs.entier(d, "versionBase", 1, Integer.MAX_VALUE); }

    private static CompletionStage<Issue> refus(String raison) {
        return CompletableFuture.completedFuture(Issue.refusee(raison));
    }

    /* ================================================================ créatures */

    private Issue retirer(JsonObject d) {
        if (!d.has("espece")) throw new ValeurInvalide("espece : nom de créature, ou null pour toutes.");
        String espece = Champs.absent(d, "espece") ? null : FormatRegles.espece(d, "espece");
        String texte = Champs.texte(d, "origine", 1, 10);
        Origine origine = switch (texte) {
            case "toutes" -> null;
            case "auto" -> Origine.AUTO;
            case "staff" -> Origine.STAFF;
            default -> throw new ValeurInvalide("origine : toutes, auto ou staff.");
        };
        int n = troupe.retirer(c -> (espece == null || c.espece().id().equals(espece))
                && (origine == null || c.origine() == origine));
        return Issue.faite(n == 0 ? "Aucune créature à retirer." : n == 1 ? "1 créature retirée." : n + " créatures retirées.");
    }

    private Issue apparaitre(JsonObject d) {
        String id = FormatRegles.espece(d, "espece");
        int nombre = Champs.entier(d, "nombre", 1, PAR_ORDRE);
        int duree = Champs.absent(d, "dureeMin") ? reglages.get().dureeStaffMinutes() : Champs.entier(d, "dureeMin", 5, 120);
        JsonObject lieu = Champs.objet(d.get("lieu"), "lieu");
        Lieu ou = switch (Champs.texte(lieu, "type", 1, 20)) {
            case "joueur" -> pres(lieu);
            case "endroit" -> endroit(lieu);
            default -> throw new ValeurInvalide("lieu : joueur ou endroit.");
        };
        Espece e = catalogue.get().trouver(id);
        if (e == null) return Issue.refusee(INDISPONIBLE);
        int libres = STAFF_MAX - registre.staff();
        if (libres <= 0) return Issue.refusee("Limite atteinte : " + STAFF_MAX + " créatures posées par le staff.");
        if (ou.refus() != null) return Issue.refusee(ou.refus());

        int voulues = Math.min(nombre, libres);
        long fin = horloge.getAsLong() + duree * 60_000L;
        int posees = 0;
        for (int i = 0; i < voulues; i++) {
            Location place = ou.placeur().chercher(e, i, voulues);
            if (place == null) continue;
            place.setYaw(ThreadLocalRandom.current().nextFloat() * 360);
            if (naissance.poser(e, place, Origine.STAFF, fin, null, 0) != null) posees++;
        }
        if (posees == 0) return Issue.refusee("Pas de place libre à cet endroit.");
        String phrase = posees + " " + e.compter(posees) + " posé" + e.accord(posees);
        if (posees < voulues) return Issue.faite(phrase + " sur " + nombre + " : pas assez de place.");
        if (voulues < nombre) {
            return Issue.faite(phrase + " sur " + nombre + " : limite de " + STAFF_MAX + " créatures posées par le staff.");
        }
        return Issue.faite(phrase + " " + ou.phrase() + ".");
    }

    /* ================================================================ lieu */

    private interface Placeur {
        /** Une place pour la créature numéro {@code i} sur {@code n}, ou null. */
        Location chercher(Espece e, int i, int n);
    }

    private record Lieu(String refus, String phrase, Placeur placeur) {
        static Lieu refus(String raison) { return new Lieu(raison, null, null); }
    }

    private Lieu pres(JsonObject l) {
        UUID uuid;
        try {
            uuid = UUID.fromString(Champs.texte(l, "uuid", 36, 36));
        } catch (IllegalArgumentException e) {
            throw new ValeurInvalide("uuid : identifiant de joueur attendu.");
        }
        double distance = Champs.absent(l, "distance") ? 12 : Champs.nombre(l, "distance", 6, 32);
        Player p = Bukkit.getPlayer(uuid);
        if (p == null) return Lieu.refus("Ce joueur n'est plus en ligne.");
        EtatService s = etats.get();
        if (s != null && s.etat(uuid).cadre() == Cadre.HORS_JEU) {
            return Lieu.refus("Ce joueur n'est pas en jeu pour l'instant.");
        }
        Location centre = p.getLocation();
        double depart = ThreadLocalRandom.current().nextDouble(2 * Math.PI);
        // En rond autour de lui ; si la place est prise, un peu à côté, sans jamais se rapprocher à moins de 6 blocs.
        return new Lieu(null, "près de " + p.getName(), (e, i, n) -> {
            ThreadLocalRandom h = ThreadLocalRandom.current();
            for (int essai = 0; essai < ESSAIS; essai++) {
                double angle = depart + 2 * Math.PI * i / n + (essai == 0 ? 0 : h.nextDouble(-0.6, 0.6));
                double d = Math.max(6, distance + (essai == 0 ? 0 : h.nextDouble(-4, 4)));
                Location place = Places.pres(centre.getWorld(), (int) Math.floor(centre.getX() + Math.cos(angle) * d),
                        centre.getBlockY(), (int) Math.floor(centre.getZ() + Math.sin(angle) * d), e);
                if (place != null) return place;
            }
            return null;
        });
    }

    private Lieu endroit(JsonObject l) {
        String monde = Champs.texte(l, "monde", 1, 128);
        int x = FormatRegles.coordonnee(l, "x"), z = FormatRegles.coordonnee(l, "z");
        Integer y = Champs.absent(l, "y") ? null : Champs.entier(l, "y", -2048, 2048);
        World w = Bukkit.getWorld(monde);
        if (w == null) return Lieu.refus(MONDE_INCONNU);
        if (!w.isChunkLoaded(x >> 4, z >> 4)) {
            return Lieu.refus("Personne n'est près de cet endroit : le terrain n'est pas chargé.");
        }
        return new Lieu(null, "à l'endroit choisi", (e, i, n) -> {
            ThreadLocalRandom h = ThreadLocalRandom.current();
            for (int essai = 0; essai < ESSAIS; essai++) {
                boolean pile = i == 0 && essai == 0;   // la première exactement là, les autres autour
                int px = x + (pile ? 0 : h.nextInt(-3, 4)), pz = z + (pile ? 0 : h.nextInt(-3, 4));
                Location place = y == null ? Places.dessus(w, px, pz, e) : Places.pres(w, px, y, pz, e);
                if (place != null) return place;
            }
            return null;
        });
    }
}

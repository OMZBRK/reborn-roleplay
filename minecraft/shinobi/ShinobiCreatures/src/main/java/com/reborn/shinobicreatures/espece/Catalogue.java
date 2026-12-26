package com.reborn.shinobicreatures.espece;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Toutes les espèces lues dans {@code creatures/}, y compris celles en panne, par ordre alphabétique d'id. */
public final class Catalogue {

    public static final Pattern ID = Pattern.compile("[a-z][a-z0-9_]{0,31}");
    public static final int MAX = 32;
    private static final long TAILLE_MAX = 64 * 1024;

    private final Map<String, LecteurEspece.Resultat> especes;

    private Catalogue(Map<String, LecteurEspece.Resultat> especes) {
        this.especes = especes;
    }

    public static Catalogue vide() { return new Catalogue(Map.of()); }

    public static Catalogue lire(Path dossier, Consumer<String> avis) {
        List<Path> fichiers = new ArrayList<>();
        try (Stream<Path> s = Files.list(dossier)) {
            s.filter(p -> p.getFileName().toString().endsWith(".yml")).sorted().forEach(fichiers::add);
        } catch (IOException e) {
            avis.accept("dossier creatures/ illisible : " + e.getMessage());
        }
        Map<String, LecteurEspece.Resultat> especes = new TreeMap<>();
        for (Path f : fichiers) {
            String nom = f.getFileName().toString();
            String id = nom.substring(0, nom.length() - 4);
            if (!ID.matcher(id).matches()) {
                avis.accept("creatures/" + nom + " ignoré : le nom s'écrit en minuscules, chiffres et _, 32 au plus.");
                continue;
            }
            if (especes.size() >= MAX) {
                avis.accept("creatures/" + nom + " ignoré : " + MAX + " espèces au plus.");
                continue;
            }
            LecteurEspece.Resultat r = lire(id, f, a -> avis.accept("creatures/" + nom + ", " + a));
            if (r.probleme() != null) avis.accept("Créature " + id + " éteinte : " + r.probleme());
            especes.put(id, r);
        }
        return new Catalogue(especes);
    }

    private static LecteurEspece.Resultat lire(String id, Path f, Consumer<String> avis) {
        try {
            if (Files.size(f) > TAILLE_MAX) {
                return new LecteurEspece.Resultat(null, id, id, false, "Le fichier " + id + ".yml est trop gros.");
            }
            return LecteurEspece.lire(id, Files.readString(f, StandardCharsets.UTF_8), avis);
        } catch (IOException e) {
            return new LecteurEspece.Resultat(null, id, id, false,
                    "Le fichier " + id + ".yml est illisible (enregistre-le en UTF-8).");
        }
    }

    /** L'espèce prête à servir, ou null si elle est inconnue ou en panne. */
    public Espece trouver(String id) {
        LecteurEspece.Resultat r = id == null ? null : especes.get(id);
        return r == null ? null : r.espece();
    }

    /** Connue, même en panne. */
    public boolean connait(String id) { return especes.containsKey(id); }

    public Map<String, LecteurEspece.Resultat> toutes() { return especes; }
}

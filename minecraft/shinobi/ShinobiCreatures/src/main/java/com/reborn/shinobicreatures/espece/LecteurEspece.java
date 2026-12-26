package com.reborn.shinobicreatures.espece;

import com.reborn.shinobicreatures.Lecture;
import com.reborn.shinobicreatures.ValeurInvalide;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.yaml.snakeyaml.error.MarkedYAMLException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Transforme un fichier {@code creatures/<id>.yml} en espèce. Un fichier abîmé n'éteint que son espèce. */
public final class LecteurEspece {

    /** L'espèce, ou null avec le problème écrit en français. Les noms servent au panel même en panne. */
    public record Resultat(Espece espece, String nom, String pluriel, boolean feminin, String probleme) {}

    private static final Pattern SON = Pattern.compile("[a-z0-9_.:/-]*");
    private static final Pattern NEXO = Pattern.compile("nexo:[A-Za-z0-9_-]{1,64}");

    private LecteurEspece() {}

    public static Resultat lire(String id, String yaml, Consumer<String> avis) {
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.loadFromString(yaml);
        } catch (InvalidConfigurationException e) {
            return new Resultat(null, id, id, false, "Le fichier " + id + ".yml est mal écrit" + ligne(e) + ".");
        }
        String nom = id;
        String pluriel = id;
        boolean feminin = false;
        try {
            Lecture l = new Lecture(y, avis);
            nom = l.texte("nom", id, 40);
            if (nom.isEmpty()) nom = id;
            pluriel = l.texte("pluriel", nom, 40);
            if (pluriel.isEmpty()) pluriel = nom;
            feminin = l.booleen("feminin", false);
            if (l.entier("version", 1, 0, 1_000_000) != 1) throw new ValeurInvalide("version : 1 est attendu.");
            return new Resultat(espece(id, nom, pluriel, feminin, y, l, avis), nom, pluriel, feminin, null);
        } catch (ValeurInvalide e) {
            return new Resultat(null, nom, pluriel, feminin, id + ".yml, " + e.getMessage());
        }
    }

    private static Espece espece(String id, String nom, String pluriel, boolean feminin, YamlConfiguration y, Lecture l,
                                 Consumer<String> avis) {
        Espece.Special special = new Espece.Special(
                l.choix("special.type", Espece.Genre.AUCUNE, Espece.Genre.class),
                l.nombre("special.degats", 10, 0, 80),
                l.entier("special.recharge-ticks", 160, 60, 1200),
                l.nombre("special.portee-min", 4, 2, 24),
                l.nombre("special.portee-max", 12, 2, 24));
        if (special.porteeMin() > special.porteeMax()) {
            throw new ValeurInvalide("special.portee-min : plus grand que special.portee-max.");
        }
        return new Espece(id, nom, pluriel, feminin,
                l.choix("entite", Base.PIG, Base.class),
                l.nombre("vie", 40, 1, 1000),
                l.nombre("degats", 5, 0, 60),
                l.nombre("vitesse", 0.25, 0.05, 0.6),
                l.nombre("taille", 1, 0.5, 3),
                l.choix("caractere", Espece.Caractere.NEUTRE, Espece.Caractere.class),
                new Espece.Combat(
                        l.nombre("combat.detection", 0, 0, 32),
                        l.nombre("combat.abandon-distance", 24, 8, 48),
                        l.entier("combat.abandon-ticks", 400, 100, 2400),
                        l.nombre("combat.poursuite", 1.5, 1, 2.5),
                        l.entier("combat.recharge-ticks", 50, 20, 200),
                        l.nombre("combat.appel-rayon", 0, 0, 24),
                        l.entier("combat.appel-nombre", 0, 0, 7)),
                special,
                new Espece.Durees(
                        l.entier("animations.avertissement", 0, 0, 200),
                        l.entier("animations.attaque", 16, 4, 100),
                        l.entier("animations.preparation", 20, 0, 100),
                        l.entier("animations.charge", 30, 5, 100),
                        l.entier("animations.bond", 21, 10, 60),
                        l.entier("animations.etourdi", 40, 0, 200)),
                new Espece.Sons(son(l, "ambiance"), son(l, "blessure"), son(l, "mort"), son(l, "attaque"),
                        son(l, "avertissement")),
                butin(y, avis));
    }

    private static Espece.Son son(Lecture l, String nom) {
        String chemin = "sons." + nom;
        String son = l.texte(chemin + ".son", "", 120);
        if (!SON.matcher(son).matches()) throw new ValeurInvalide(chemin + ".son : nom de son invalide.");
        return new Espece.Son(son, (float) l.nombre(chemin + ".volume", 1, 0, 4),
                (float) l.nombre(chemin + ".hauteur", 1, 0.5, 2));
    }

    /** Un objet refusé (inconnu, en or, en andésite) est signalé et ignoré : l'espèce, elle, marche. */
    private static List<Espece.Butin> butin(YamlConfiguration y, Consumer<String> avis) {
        List<Espece.Butin> liste = new ArrayList<>();
        Object brut = y.get("butin");
        if (brut == null) return liste;
        if (!(brut instanceof List<?> lignes)) throw new ValeurInvalide("butin : une liste est attendue.");
        for (Object ligne : lignes) {
            if (!(ligne instanceof Map<?, ?> m)) throw new ValeurInvalide("butin : { objet, min, max, chance } attendu.");
            ConfigurationSection s = new MemoryConfiguration();
            m.forEach((k, v) -> s.set(String.valueOf(k), v));
            Lecture l = new Lecture(s, a -> avis.accept("butin, " + a));
            String objet = l.texte("objet", "", 80);
            String refus = refus(objet);
            if (refus != null) {
                avis.accept("butin : « " + objet + " » refusé, " + refus + ".");
                continue;
            }
            int min = l.entier("min", 1, 0, 64);
            liste.add(new Espece.Butin(objet, min, Math.max(min, l.entier("max", Math.max(1, min), 1, 64)),
                    l.nombre("chance", 1, 0, 1)));
        }
        return List.copyOf(liste);
    }

    /** Pourquoi cet objet est refusé, ou null. L'or et l'andésite sont notre monnaie et nos matériaux : jamais ici. */
    static String refus(String objet) {
        String nom = objet.toUpperCase(Locale.ROOT);
        if (nom.contains("GOLD") || nom.contains("ANDESITE")) return "ni or ni andésite";
        if (NEXO.matcher(objet).matches()) return null;   // Nexo peut démarrer après nous : vérifié au premier butin
        if (nom.startsWith("MINECRAFT:")) nom = nom.substring("MINECRAFT:".length());
        return nom.isEmpty() || Material.getMaterial(nom) == null ? "objet inconnu" : null;
    }

    private static String ligne(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof MarkedYAMLException m && m.getProblemMark() != null) {
                return " (ligne " + (m.getProblemMark().getLine() + 1) + ")";
            }
        }
        return "";
    }
}

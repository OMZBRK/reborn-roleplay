package com.reborn.shinobicreatures.regles;

import java.util.Locale;

/** Groupes de biomes, figés en version 1 : le premier dont un mot est dans le nom du biome gagne, dans cet ordre. */
public enum GroupeBiomes {
    NETHER("Nether", "nether", "crimson", "warped", "soul_sand", "basalt"),
    END("End", "the_end", "end_"),
    GROTTES("Grottes", "cave", "deep_dark"),
    OCEANS("Océans", "ocean"),
    RIVIERES("Rivières et plages", "river", "beach", "shore"),
    SAVANES("Savanes", "savanna"),
    JUNGLES("Jungles", "jungle"),
    DESERTS("Déserts et badlands", "desert", "badlands"),
    MARAIS("Marais", "swamp"),
    MONTAGNES("Montagnes", "peaks", "slopes", "hills", "meadow", "grove"),
    TAIGAS("Taïgas", "taiga"),
    NEIGE("Neige", "snowy", "frozen", "ice"),
    FORETS("Forêts", "forest", "garden"),
    PLAINES("Plaines", "plains"),
    AUTRES("Autres");

    private final String nom;
    private final String[] mots;

    GroupeBiomes(String nom, String... mots) {
        this.nom = nom;
        this.mots = mots;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public String nom() { return nom; }

    /** @param biome nom du biome, avec ou sans son espace de noms */
    public static GroupeBiomes de(String biome) {
        String b = biome.substring(biome.indexOf(':') + 1);
        for (GroupeBiomes g : values()) {
            for (String mot : g.mots) if (b.contains(mot)) return g;
        }
        return AUTRES;
    }

    /** Le groupe de cet id, ou null. */
    public static GroupeBiomes parId(String id) {
        for (GroupeBiomes g : values()) if (g.id().equals(id)) return g;
        return null;
    }
}

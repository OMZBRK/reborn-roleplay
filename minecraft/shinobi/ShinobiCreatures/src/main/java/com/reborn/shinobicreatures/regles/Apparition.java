package com.reborn.shinobicreatures.regles;

/** Une espèce dans un groupe de biomes. {@code quantite} : groupes d'animaux par zone de 64 × 64. */
public record Apparition(String espece, double quantite, Habitat habitat, int groupeMin, int groupeMax,
                         int repeuplementMin) {

    public enum Habitat { SURFACE, SOUTERRAIN }
}

package fr.reborn.hud.menu.settings;

import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Options;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.server.level.ParticleStatus;

/**
 * Les trois qualités proposées dans Paramètres › Graphismes › Rendu. Elles partent des préréglages de Minecraft et
 * corrigent ce qui ne nous va pas : « Détaillée » de Minecraft demande une distance de 16 et un filtre qui lit cinq fois
 * chaque pixel, trop pour une puce intégrée ; « Petit PC » descend plus bas que son « Rapide ».
 *
 * <p>Changer une seule option fait passer Minecraft en « Personnalisée » : la qualité affichée se reconnaît donc aux
 * valeurs, pas au nom.
 */
public enum QualiteGraphique {

    PETIT_PC("Petit PC", GraphicsPreset.FAST,
        new Reglages(6, 5, 0, false, CloudStatus.OFF, ParticleStatus.DECREASED, false, 0.5, false, false, 5, TextureFilteringMethod.NONE)),
    RAPIDE("Rapide", GraphicsPreset.FAST,
        new Reglages(8, 6, 1, false, CloudStatus.FAST, ParticleStatus.DECREASED, false, 0.75, false, false, 5, TextureFilteringMethod.NONE)),
    DETAILLEE("Détaillée", GraphicsPreset.FANCY,
        new Reglages(12, 12, 2, true, CloudStatus.FANCY, ParticleStatus.ALL, true, 1.0, true, false, 10, TextureFilteringMethod.NONE));

    /** Ce qu'une qualité fixe, et ce à quoi on la reconnaît. */
    record Reglages(int distance, int simulation, int biomes, boolean occlusion, CloudStatus nuages, ParticleStatus particules,
                    boolean ombres, double entites, boolean feuilles, boolean transparence, int meteo,
                    TextureFilteringMethod filtre) {

        static Reglages lire(Options o) {
            return new Reglages(o.renderDistance().get(), o.simulationDistance().get(), o.biomeBlendRadius().get(),
                o.ambientOcclusion().get(), o.cloudStatus().get(), o.particles().get(), o.entityShadows().get(),
                o.entityDistanceScaling().get(), o.cutoutLeaves().get(), o.improvedTransparency().get(), o.weatherRadius().get(),
                o.textureFiltering().get());
        }

        void poser(Options o) {
            o.renderDistance().set(distance);
            o.simulationDistance().set(simulation);
            o.biomeBlendRadius().set(biomes);
            o.ambientOcclusion().set(occlusion);
            o.cloudStatus().set(nuages);
            o.particles().set(particules);
            o.entityShadows().set(ombres);
            o.entityDistanceScaling().set(entites);
            o.cutoutLeaves().set(feuilles);
            o.improvedTransparency().set(transparence);
            o.weatherRadius().set(meteo);
            o.textureFiltering().set(filtre);
        }
    }

    public final String libelle;
    private final GraphicsPreset base;
    private final Reglages reglages;

    QualiteGraphique(String libelle, GraphicsPreset base, Reglages reglages) {
        this.libelle = libelle;
        this.base = base;
        this.reglages = reglages;
    }

    /** La qualité en place, ou {@code null} si le joueur a changé un réglage. */
    static QualiteGraphique actuelle(Options o) {
        Reglages r = Reglages.lire(o);
        for (QualiteGraphique q : values()) if (q.reglages.equals(r)) return q;
        return null;
    }

    /**
     * Applique tout d'un coup. La liste passe d'une qualité à l'autre à chaque clic : ne rien changer ici qui se verrait
     * encore une fois arrivé sur la suivante (la lumière, par exemple).
     */
    void poser(Options o) {
        int mipmaps = o.mipmapLevels().get();
        o.graphicsPreset().set(base);   // ce qu'on ne corrige pas : flou des menus, portée des nuages, ordre du terrain
        o.mipmapLevels().set(mipmaps);  // ne prendrait effet qu'au prochain lancement : les textures changeraient toutes seules
        reglages.poser(o);
        o.save();
    }
}

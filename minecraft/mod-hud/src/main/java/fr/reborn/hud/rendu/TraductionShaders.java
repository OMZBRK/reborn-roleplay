package fr.reborn.hud.rendu;

/**
 * Un seul fil à la fois dans {@code spirv-cross.dll}. Minecraft 26.3 lit et traduit ses shaders sur tous ses fils de
 * travail à chaque chargement de ressources, et le jeu s'y arrête parfois net. Le verrou rend ces arrêts plus rares, il ne
 * les supprime pas : mesures dans MIGRATION_26.3.md §3 (« Arrêts nets au rechargement et en quittant »).
 */
public final class TraductionShaders {

    /** À prendre autour de tout appel qui entre dans la bibliothèque. */
    public static final Object TOUR = new Object();

    private TraductionShaders() {}
}

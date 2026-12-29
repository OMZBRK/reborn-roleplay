package fr.reborn.hud.rendu;

/**
 * Un seul fil à la fois dans {@code spirv-cross.dll}. Minecraft 26.3 lit et traduit ses shaders sur tous ses fils de
 * travail à chaque chargement de ressources, et la bibliothèque arrête alors parfois le jeu net (code 0xC0000409 ou
 * 0xC0000005, sans rapport) : mesures dans MIGRATION_26.3.md §3 (« Arrêt net au rechargement »).
 */
public final class TraductionShaders {

    /** À prendre autour de tout appel qui entre dans la bibliothèque. */
    public static final Object TOUR = new Object();

    private TraductionShaders() {}
}

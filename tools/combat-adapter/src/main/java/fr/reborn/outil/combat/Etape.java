package fr.reborn.outil.combat;

/** Une étape indépendante : elle peut être retirée ou remplacée sans toucher aux autres. */
public interface Etape {

    String nom();

    void appliquer(Jar jar, Journal j) throws Exception;
}

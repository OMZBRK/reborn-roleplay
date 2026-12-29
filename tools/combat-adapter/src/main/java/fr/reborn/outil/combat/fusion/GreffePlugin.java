package fr.reborn.outil.combat.fusion;

import fr.reborn.outil.combat.Jar;

import java.util.List;

/** Côté serveur : le Juken, les Uchiha, les tomoe et les adversaires d'essai dans le nouveau moteur. */
public final class GreffePlugin extends Greffe {

    public GreffePlugin(Jar clans) { super(clans); }

    @Override
    public String nom() { return "Clans du second développeur (plugin)"; }

    @Override
    List<String> racines() { return List.of("Hakke", "Juken", "Tomoe", "Uchiha", "Pnj"); }

    @Override
    void greffer() { j.erreur("accroches du plugin : pas encore écrites"); }
}

package fr.reborn.outil.combat.fusion;

import fr.reborn.outil.combat.Jar;

import java.util.List;

/** Côté mod. Ébauche : l'agent du client la remplace. */
public final class GreffeClient extends Greffe {

    public GreffeClient(Jar clans) { super(clans); }

    @Override
    public String nom() { return "Clans du second développeur (mod)"; }

    @Override
    List<String> racines() { return List.of(); }

    @Override
    void greffer() { j.erreur("accroches du mod : pas encore écrites"); }
}

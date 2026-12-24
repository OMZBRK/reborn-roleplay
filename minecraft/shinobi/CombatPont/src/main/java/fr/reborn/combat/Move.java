package fr.reborn.combat;

/** PATRON DE SIGNATURE, voir package-info : jamais livré, le vrai code est dans le jar du plugin de combat. */
public final class Move {
    public final String id;
    public String anim;
    public int duration;
    private Move(String id) { this.id = id; }
    public static Move get(String id) { return null; }
}

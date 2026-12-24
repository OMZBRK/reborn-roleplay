package fr.reborn.combat.pont;

import java.util.UUID;

/** Ce que le pont retient d'un combattant, à côté de l'état du moteur. */
public final class Suivi {

    public final Debit debit = new Debit();
    /** Chakra maximal du personnage, relu chaque tick : la jauge du mod est en part de la réserve. */
    public float chakraMax = 1f;
    /** Dernière technique de chakra partie : ses projectiles touchent après la fin du mouvement. */
    public String derniereTechnique;
    /** Style rangé en s'accrochant à un mur, rendu en le quittant ; 0 = aucun. */
    public int styleAuMur;
    /** Personnage pour lequel l'arbre, la couleur et les coûts ont été envoyés au mod. */
    public UUID personnage;
    /** Derniers coûts envoyés au mod : ils changent avec la réserve et la stat Contrôle. */
    public byte[] couts;
    /** Dernière liste des styles fermés envoyée au mod : elle change avec le clan, le personnage et la configuration. */
    public byte[] fermes;
    /** Fin, en ticks du moteur, de l'étourdi annoncé à ShinobiCore. */
    public long finEtourdi;
    private long dernierAvis;

    /** Vrai si on peut réafficher une raison de refus (une par seconde, le joueur tient souvent la touche). */
    public boolean avis(long maintenant) {
        if (maintenant - dernierAvis < 1000L && maintenant >= dernierAvis) return false;
        dernierAvis = maintenant;
        return true;
    }
}

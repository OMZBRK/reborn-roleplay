package fr.reborn.combat.pont;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Ce que le pont retient d'un combattant, à côté de l'état du moteur. */
public final class Suivi {

    public final Debit debit = new Debit();
    /** Chakra maximal du personnage, relu chaque tick : la jauge du mod est en part de la réserve. */
    public float chakraMax = 1f;
    /** Dernière technique de chakra partie : ses projectiles touchent après la fin du mouvement. */
    public String derniereTechnique;
    /** Dernière technique demandée par le mod : la seule dont il a lui-même vérifié le coût. */
    public String demandee;
    /** Touche de recharge, et le personnage et le monde où la recharge en cours a commencé : ailleurs, elle s'arrête. */
    public final Touche recharge = new Touche();
    public final Place place = new Place();
    public UUID rechargePerso, rechargeMonde;
    /** Garde, style et geste annoncés à ShinobiCore. */
    public boolean garde, style, geste;
    /** Style rangé en s'accrochant à un mur, rendu en le quittant ; 0 = aucun. */
    public int styleAuMur;
    /** A pris un style : Sharingan, copie et style emprunté se rangent avec lui, une fois rangé pour de bon. */
    public boolean aRanger;
    /** Personnage pour lequel l'arbre, la couleur et les coûts ont été envoyés au mod. */
    public UUID personnage;
    /** Derniers coûts envoyés au mod : ils changent avec la réserve et la stat Contrôle. */
    public byte[] couts;
    /** Dernière liste des styles fermés envoyée au mod : elle change avec le clan, le personnage et la configuration. */
    public byte[] fermes;
    /** Tick du moteur où l'aura de chakra s'est allumée ; 0 = éteinte. Et si sa première dépense a été refusée. */
    public long aura;
    public boolean auraRefusee;
    /** Fin, en ticks du moteur, de l'étourdi annoncé à ShinobiCore ; 0 = le moteur l'a levé. */
    public long finEtourdi;
    /** Ceux que sa dernière technique a mis à terre : elle brûle encore, mais ne les achève pas. La suivante, si. */
    public final Set<UUID> couches = new HashSet<>();
    /** Stade du Sharingan et tick où il a été lu : le moteur le demande plusieurs fois par tick. */
    public int tomoe;
    public long tomoeLu = -1;
    private long dernierAvis;

    /** Vrai si on peut réafficher une raison de refus (une par seconde, le joueur tient souvent la touche). */
    public boolean avis(long maintenant) {
        if (maintenant - dernierAvis < 1000L && maintenant >= dernierAvis) return false;
        dernierAvis = maintenant;
        return true;
    }
}

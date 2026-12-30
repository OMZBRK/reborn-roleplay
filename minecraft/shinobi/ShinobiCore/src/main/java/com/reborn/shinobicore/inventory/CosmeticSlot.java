package com.reborn.shinobicore.inventory;

/** Emplacements d'équipement cosmétique 3D — alignés sur l'enum client. */
public enum CosmeticSlot {
    // Legacy (référencés par des RpItemType existants — ne pas retirer).
    BANDEAU,
    MASQUE,
    MANTEAU,
    DOS,
    // Nouveaux emplacements (autour du perso). Additif : ne casse pas la persistance.
    CHAPEAU,
    BOUCLE,
    HAUT,
    TENUE,
    CEINTURE,
    BAS,
    /**
     * Emplacement <b>Arme</b> de l'onglet Équipement = l'<b>étui</b> (décision du 2026-10-13) : l'arme rangée ici se
     * voit à la ceinture (diffusée comme un cosmétique, ancrée au bassin) ; on la dégaine dans la barre et on la
     * rengaine. N'accepte que les armes ({@link RareteItems#arme}).
     */
    ARME,
    /**
     * Emplacement <b>Armure</b> de l'onglet Équipement (29/12) : l'armure entière (cuirasse, épaulières, gantelets, pans)
     * en un seul objet, dessinée sur le corps par le mod. N'accepte que les armures ({@link RareteItems#armure}).
     * Toujours en dernier, comme dans l'enum du mod.
     */
    ARMURE;

    /** Emplacements qui n'acceptent qu'un genre d'objet (étui, armure) : un cosmétique ordinaire n'y va pas. */
    public boolean reserve() {
        return this == ARME || this == ARMURE;
    }

    public static CosmeticSlot fromName(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return CosmeticSlot.valueOf(s.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (Exception e) {
            return null;
        }
    }
}

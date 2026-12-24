package com.reborn.shinobiabilities.util;

import com.reborn.shinobicore.ShinobiCore;
import com.reborn.shinobicore.emplacement.EmplacementsService;

/**
 * Les emplacements de techniques de ShinobiCore, vus d'ici (docs/gameplay/EMPLACEMENTS_TECHNIQUES.md). Avec un ShinobiCore plus
 * ancien : système éteint, aucune technique du combat, tout marche comme avant.
 */
public final class Emplacements {

    private Emplacements() {}

    private static EmplacementsService service() {
        try {
            ShinobiCore core = ShinobiCore.get();
            return core == null ? null : core.emplacements();
        } catch (LinkageError ancien) {
            return null;
        }
    }

    /**
     * {@code /emplacements systeme on}, et un moteur de combat s'est présenté : sans ses techniques, les bibliothèques
     * n'auraient plus rien à tirer et se videraient à la première ouverture.
     */
    public static boolean actif() {
        EmplacementsService s = service();
        return s != null && s.actif() && s.combatVu();
    }

    /** Le moteur de combat a donné ses techniques : une technique absente du registre n'existe vraiment plus. */
    public static boolean combatVu() {
        EmplacementsService s = service();
        return s != null && s.combatVu();
    }

    /** Une technique du moteur de combat, pas un sort d'{@code abilities.yml}. */
    public static boolean duCombat(String id) {
        EmplacementsService s = service();
        return s != null && id != null && s.duCombat(id);
    }

    /** À poser dans la fiche avant de pouvoir la lancer. */
    public static boolean aPoser(String id) { return actif() && duCombat(id); }
}

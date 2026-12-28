package com.reborn.shinobicore.util;

import com.reborn.shinobicore.character.repository.FichiersPersonnages;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Un petit fichier d'état réécrit en entier à chaque changement, <b>hors du fil principal</b> ({@code ko-state.yml},
 * {@code ata-state.yml}). L'appelant prépare le texte sur le fil principal : aucun objet Bukkit n'arrive ici.
 *
 * <ul>
 *   <li>Une écriture à la fois, dans l'ordre ; seule la dernière version demandée attend son tour.</li>
 *   <li>Fichier temporaire puis remplacement atomique : jamais de fichier à moitié écrit.</li>
 *   <li>{@link #fermer} (arrêt du plugin) ne rend la main qu'une fois la dernière version sur le disque ; une tâche
 *       en retard ne trouve alors plus rien à écrire.</li>
 * </ul>
 */
public final class FichierDiffere {

    /** Pose un texte sur le disque (remplacée dans les tests). */
    interface Ecriture {
        void poser(Path fichier, String texte) throws IOException;
    }

    private final Path fichier;
    private final Executor fond;
    private final Logger log;
    private final Ecriture ecriture;

    /** Tenu pendant toute une écriture. Toujours pris avant {@link #etat}. */
    private final Object disque = new Object();
    /** Garde les trois champs qui suivent, jamais pendant une écriture : le fil principal n'attend pas le disque. */
    private final Object etat = new Object();
    /** Dernière version demandée, pas encore prise par une écriture. */
    private String attente;
    /** Une tâche de fond est prévue et prendra {@link #attente}. */
    private boolean prevue;
    private boolean ferme;

    /** Fichier du dossier de {@code plugin}, écrit par les tâches de fond du serveur. */
    public FichierDiffere(Plugin plugin, String nom) {
        this(plugin.getDataFolder().toPath().resolve(nom),
                tache -> Bukkit.getScheduler().runTaskAsynchronously(plugin, tache),
                plugin.getLogger(), FichiersPersonnages::ecritureAtomique);
    }

    FichierDiffere(Path fichier, Executor fond, Logger log, Ecriture ecriture) {
        this.fichier = fichier;
        this.fond = fond;
        this.log = log;
        this.ecriture = ecriture;
    }

    /** Demande l'écriture de {@code texte} et rend la main. Une fois {@link #fermer fermé}, écrit sur place. */
    public void ecrire(String texte) {
        boolean surPlace;
        synchronized (etat) {
            attente = texte;
            surPlace = ferme;
            if (!surPlace) {
                if (prevue) return;
                prevue = true;
            }
        }
        if (!surPlace) {
            try {
                fond.execute(this::vider);
                return;
            } catch (RuntimeException e) {
                // Plugin en cours d'arrêt : le serveur refuse ses tâches de fond, on écrit sur place.
            }
        }
        vider();
    }

    /** Arrêt : écrit {@code texte} avant de rendre la main, après l'écriture en cours. Un second appel ne fait rien. */
    public void fermer(String texte) {
        synchronized (etat) {
            if (ferme) return;
            ferme = true;
            attente = texte;
        }
        vider();
    }

    /** Écrit la dernière version demandée, s'il y en a une. */
    private void vider() {
        synchronized (disque) {
            String texte;
            synchronized (etat) {
                texte = attente;
                attente = null;
                prevue = false;
            }
            if (texte == null) return;
            try {
                ecriture.poser(fichier, texte);
            } catch (IOException | RuntimeException e) {
                // L'état complet est gardé en mémoire par l'appelant : la prochaine sauvegarde, ou l'arrêt, le réécrit.
                log.log(Level.WARNING, "Écriture de " + fichier.getFileName() + " impossible", e);
            }
        }
    }
}

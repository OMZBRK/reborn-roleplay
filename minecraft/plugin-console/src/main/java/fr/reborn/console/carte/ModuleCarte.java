package fr.reborn.console.carte;

import com.google.gson.JsonObject;
import fr.reborn.console.ApiJeu;
import fr.reborn.console.carte.Tuile.Cle;
import fr.reborn.console.pont.ModulePanel;
import fr.reborn.console.pont.OrdrePanel;
import fr.reborn.console.pont.ResultatOrdre;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Le module {@code carte} : le monde vu du ciel, où le panel pose créatures, météo et lumières (CONSOLE_SERVEUR.md §7).
 * Fil principal seulement. Il copie les terrains, {@link Atelier} fait le reste ; il n'en génère jamais aucun.
 */
public final class ModuleCarte implements ModulePanel {

    static final int COPIES_PAR_TIC = 2;
    static final int CHARGEMENTS_MAX = 4;
    /** Au-dessus, le serveur a mieux à faire que la carte. */
    static final double TIC_MAX_MS = 45;
    /** Trier tous les terrains d'un serveur plein se verrait sur un tic : le reste attend l'inventaire suivant. */
    private static final int INVENTAIRE_MAX = 2_000;
    private static final long REGARD_NS = TimeUnit.MINUTES.toNanos(1);
    private static final long FRAIS_NS = TimeUnit.MINUTES.toNanos(10);
    private static final long INVENTAIRE_NS = TimeUnit.SECONDS.toNanos(30);

    /** Le dessin demandé par le panel. */
    private static final class Travail {
        final String monde;
        final Zone zone;
        final int total;
        final Deque<Cle> tuiles;
        /** Les terrains de la tuile en cours. */
        final Deque<Morceau> reste = new ArrayDeque<>();
        int enVol;
        int fait;

        Travail(String monde, Zone zone, List<Cle> tuiles) {
            this.monde = monde;
            this.zone = zone;
            this.total = zone.total();
            this.tuiles = new ArrayDeque<>(tuiles);
        }

        Morceau suivant() {
            if (reste.isEmpty() && !tuiles.isEmpty()) reste.addAll(zone.morceaux(tuiles.poll()));
            return reste.poll();
        }
    }

    /** Un terrain copié, lisible de tout fil. */
    private record Copie(ChunkSnapshot terrain, int bas, int haut) implements Dessin.Colonnes {
        @Override
        public int sommet(int x, int z) {
            return terrain.getHighestBlockYAt(x, z);
        }

        @Override
        public int couleur(int x, int y, int z) {
            return terrain.getBlockData(x, y, z).getMapColor().asRGB();
        }
    }

    private final Server serveur;
    private final String version;
    private final ApiJeu api;
    private final Tuiles tuiles;
    private final Atelier atelier;

    private Travail travail;
    /** Copies encore permises d'ici le prochain tic ; aucune quand le serveur rame. */
    private int permises;
    /** Terrains déjà chargés par le jeu, à redessiner. */
    private final Deque<Morceau> visibles = new ArrayDeque<>();
    private final Map<Morceau, Long> dessines = new HashMap<>();
    private long inventaireNs = System.nanoTime() - INVENTAIRE_NS;
    private long regardeNs = System.nanoTime() - REGARD_NS;

    /** @param api fermée par {@link #arreter} */
    public ModuleCarte(Server serveur, String version, Path dossier, ApiJeu api, URI adresse, Logger journal) {
        this.serveur = serveur;
        this.version = version;
        this.api = api;
        this.tuiles = new Tuiles(dossier);
        this.atelier = new Atelier(tuiles, new Envoi(tuiles, api, adresse, journal, System::nanoTime), journal);
        atelier.demarrer();
    }

    public void arreter() {
        atelier.arreter();
        api.fermer();
    }

    // ──────────────────────────── Dessin ────────────────────────────

    /** À chaque tic du serveur. */
    public void tic() {
        permises = 0;
        long maintenant = System.nanoTime();
        boolean regarde = maintenant - regardeNs < REGARD_NS;
        if (!regarde) visibles.clear();
        boolean inventaire = regarde && visibles.isEmpty() && maintenant - inventaireNs >= INVENTAIRE_NS;
        if (travail == null && visibles.isEmpty() && !inventaire) return;
        if (serveur.getAverageTickTime() > TIC_MAX_MS) return;
        permises = COPIES_PAR_TIC;

        if (inventaire) inventorier(maintenant);
        // Un dessin demandé garde toujours sa part.
        for (int i = travail == null ? 0 : 1; i < COPIES_PAR_TIC && atelier.libre(); i++) {
            Morceau m = visibles.poll();
            World monde = m == null ? null : serveur.getWorld(m.monde());
            // Déchargé depuis l'inventaire : le relire ici le chargerait d'un coup, sur ce fil.
            if (monde != null && monde.isChunkLoaded(m.x(), m.z()) && tuiles.place(Set.of(m.tuile()))) {
                copier(m, monde.getChunkAt(m.x(), m.z()));
            }
        }
        if (travail != null) charger(travail);
        if (travail != null && travail.fait == travail.total) travail = null;
    }

    /** Demande les terrains suivants, sans rien générer. Ils se déchargent d'eux-mêmes ensuite. */
    private void charger(Travail t) {
        World monde = serveur.getWorld(t.monde);
        if (monde == null) {
            travail = null;
            return;
        }
        // Un terrain déjà chargé arrive tout de suite, pendant la boucle.
        for (int n = t.enVol; n < CHARGEMENTS_MAX && permises > 0 && atelier.libre(); n++) {
            Morceau m = t.suivant();
            if (m == null) return;
            t.enVol++;
            monde.getChunkAtAsync(m.x(), m.z(), false, terrain -> recevoir(t, m, terrain));
        }
    }

    /**
     * Copié pendant cet appel, ou redemandé : le serveur ne tient le terrain que le temps de l'appel. Un
     * {@code addPluginChunkTicket} le tiendrait, mais il ferait générer ses voisins.
     *
     * @param terrain null s'il n'a jamais été généré
     */
    private void recevoir(Travail t, Morceau m, Chunk terrain) {
        t.enVol--;
        if (t != travail) return;
        if (terrain != null) {
            if (permises == 0 || !atelier.libre()) {
                t.reste.addFirst(m);
                return;
            }
            copier(m, terrain);
        }
        t.fait++;
    }

    private void inventorier(long maintenant) {
        inventaireNs = maintenant;
        dessines.values().removeIf(quand -> maintenant - quand >= FRAIS_NS);
        List<Morceau> liste = new ArrayList<>();
        for (World monde : serveur.getWorlds()) {
            if (monde.hasCeiling()) continue;
            for (Chunk c : monde.getLoadedChunks()) {
                Morceau m = new Morceau(monde.getName(), c.getX(), c.getZ());
                if (liste.size() < INVENTAIRE_MAX && !dessines.containsKey(m)) liste.add(m);
            }
        }
        liste.sort(Morceau.ORDRE);
        visibles.addAll(liste);
    }

    private void copier(Morceau m, Chunk terrain) {
        permises--;
        World monde = terrain.getWorld();
        atelier.dessiner(m, new Copie(terrain.getChunkSnapshot(true, false, false, false),
                monde.getMinHeight(), monde.getMaxHeight()));
        dessines.put(m, System.nanoTime());
    }

    // ──────────────────────────── Panel ────────────────────────────

    @Override
    public String nom() {
        return "carte";
    }

    @Override
    public String version() {
        return version;
    }

    @Override
    public JsonObject etat() {
        regardeNs = System.nanoTime();
        Map<String, Boolean> mondes = new LinkedHashMap<>();
        for (World m : serveur.getWorlds()) mondes.put(m.getName(), !m.hasCeiling());
        List<EtatCarte.Joueur> joueurs = serveur.getOnlinePlayers().stream()
                .filter(j -> j.getGameMode() != GameMode.SPECTATOR).limit(EtatCarte.JOUEURS_MAX)
                .map(j -> {
                    Location ou = j.getLocation();
                    return new EtatCarte.Joueur(j.getUniqueId(), j.getName(), j.getWorld().getName(),
                            ou.getBlockX(), ou.getBlockY(), ou.getBlockZ());
                }).toList();
        Travail t = travail;
        return EtatCarte.json(mondes, joueurs,
                t == null ? null : new EtatCarte.Avancee(t.monde, t.fait, t.total), tuiles.attente());
    }

    /** Le détail ne change qu'avec le code. */
    @Override
    public String empreinte() {
        return version;
    }

    @Override
    public JsonObject detail() {
        JsonObject limites = new JsonObject();
        limites.addProperty("rayonMax", Zone.RAYON_MAX);
        JsonObject detail = new JsonObject();
        detail.add("limites", limites);
        return detail;
    }

    @Override
    public CompletionStage<ResultatOrdre> executer(OrdrePanel ordre) {
        return CompletableFuture.completedFuture(switch (ordre.action()) {
            case "dessiner" -> dessiner(ordre.donnees());
            case "arreter" -> abandonner();
            default -> ResultatOrdre.inconnue("carte " + ordre.action());
        });
    }

    private ResultatOrdre dessiner(JsonObject donnees) {
        Zone zone;
        try {
            zone = Zone.lire(donnees);
        } catch (IllegalArgumentException e) {
            return ResultatOrdre.malEcrite(e.getMessage());
        }
        World monde = serveur.getWorld(zone.monde());
        if (monde == null) return ResultatOrdre.refusee("Ce monde n'existe pas sur ce serveur.");
        if (monde.hasCeiling()) return ResultatOrdre.refusee("Ce monde a un plafond : il ne se voit pas du ciel.");
        if (travail != null) return ResultatOrdre.refusee("Un dessin est déjà en cours.");
        List<Cle> cles = zone.tuiles(monde.getName());
        if (!tuiles.place(cles)) {
            return ResultatOrdre.refusee("Limite atteinte : " + Tuiles.MAX + " tuiles de carte sur ce serveur.");
        }
        travail = new Travail(monde.getName(), zone, cles);
        atelier.renvoyer(cles);
        return ResultatOrdre.faite("Dessin lancé : " + zone.rayon() + " blocs autour de " + zone.x() + ", " + zone.z() + ".");
    }

    private ResultatOrdre abandonner() {
        if (travail == null) return ResultatOrdre.refusee("Aucun dessin en cours.");
        String phrase = "Dessin arrêté à " + 100 * travail.fait / travail.total + " %.";
        travail = null;
        return ResultatOrdre.faite(phrase);
    }
}

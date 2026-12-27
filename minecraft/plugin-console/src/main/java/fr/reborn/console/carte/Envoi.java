package fr.reborn.console.carte;

import com.google.gson.JsonObject;
import fr.reborn.console.ApiJeu;
import fr.reborn.console.carte.Tuile.Cle;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

/** Les tuiles changées partent vers l'API, une à la fois. Fil de la carte seulement. */
final class Envoi {

    static final int PROTOCOLE = 1;
    static final long API_ANCIENNE_MS = TimeUnit.MINUTES.toMillis(10);

    private final Tuiles tuiles;
    private final ApiJeu api;
    private final URI adresse;
    private final Logger journal;
    private final LongSupplier horloge;

    private int echecs;
    private String raisonSignalee;
    /** Rien ne part avant cette heure ; null : tout de suite. */
    private Long repriseNs;

    /** @param horloge en nanosecondes, ne recule jamais */
    Envoi(Tuiles tuiles, ApiJeu api, URI adresse, Logger journal, LongSupplier horloge) {
        this.tuiles = tuiles;
        this.api = api;
        this.adresse = adresse;
        this.journal = journal;
        this.horloge = horloge;
    }

    /** Une tuile au plus. */
    void passer() throws IOException, InterruptedException {
        long maintenantNs = horloge.getAsLong();
        if (repriseNs != null && maintenantNs - repriseNs < 0) return;
        Cle cle = tuiles.prete(maintenantNs);
        if (cle == null) return;
        byte[] png = tuiles.png(cle);
        if (png == null) {
            tuiles.retirer(cle);
            return;
        }
        try {
            api.poster(adresse, corps(cle, png));
            echecs = 0;
            repriseNs = null;
            tuiles.retirer(cle);
            // Pas avant : une tuile toujours refusée entre deux envois réussis remplirait le journal.
            if (tuiles.attente() == 0) raisonSignalee = null;
        } catch (ApiJeu.Echec e) {
            // L'heure d'après l'essai : une API muette vient de prendre plusieurs secondes.
            long echecNs = horloge.getAsLong();
            repriseNs = echecNs + TimeUnit.MILLISECONDS.toNanos(echouer(e));
            // Refusée pour ce qu'elle est, ou peut-être seule en cause : dans les deux cas, aux autres de passer.
            if (e.statut() == 400 || e.statut() == 413) tuiles.retirer(cle);
            else tuiles.enfiler(cle, echecNs);
        }
    }

    /** Note l'échec, une seule ligne au journal tant que la raison ne change pas ; rend l'attente. */
    private long echouer(ApiJeu.Echec e) {
        echecs++;
        boolean ancienne = e.statut() == 404;
        if ((ancienne || echecs > 1) && !e.getMessage().equals(raisonSignalee)) {
            raisonSignalee = e.getMessage();
            journal.warning(ancienne
                    ? "L'API ne connaît pas encore la carte : nouvel essai toutes les 10 minutes, sans autre message."
                    : "Carte non envoyée au panel : " + raisonSignalee + ". Nouveaux essais sans autre message.");
        }
        return ancienne ? API_ANCIENNE_MS : Math.max(e.attenteMs(), ApiJeu.recul(echecs));
    }

    static byte[] corps(Cle cle, byte[] png) {
        JsonObject corps = new JsonObject();
        corps.addProperty("protocole", PROTOCOLE);
        corps.addProperty("monde", cle.monde());
        corps.addProperty("tx", cle.tx());
        corps.addProperty("tz", cle.tz());
        corps.addProperty("png", Base64.getEncoder().encodeToString(png));
        return corps.toString().getBytes(StandardCharsets.UTF_8);
    }
}

package com.reborn.shinobiradio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exclusion et numéros d'oreillettes, avec le cas du 23/12 : la même oreillette n° 8 copiée chez deux joueurs. */
class EscouadesTest {

    @TempDir File dossier;

    private final UUID createur = UUID.randomUUID(), exclu = UUID.randomUUID();

    private Escouade avecDeuxNumeros8(Escouades r) {
        Escouade e = r.creer("Essai", createur, 1L);
        r.ajouter(e, new Escouade.Membre(createur, null, "Créateur", null, 1L, 8));
        r.ajouter(e, new Escouade.Membre(exclu, null, "Exclu", createur, 2L, 8));
        return e;
    }

    @Test void exclureUneCopieNeCoupePasLeCreateur() {
        Escouades r = new Escouades(dossier, Logger.getAnonymousLogger());
        Escouade e = avecDeuxNumeros8(r);
        r.retirer(e, exclu);
        assertTrue(e.capte(createur, createur, 8), "le créateur garde sa radio");
        assertFalse(e.capte(exclu, exclu, 8), "l'exclu ne capte plus");
        assertFalse(e.capte(createur, exclu, 8), "l'oreillette de l'exclu ne capte pas non plus sur un membre");
    }

    @Test void exclureLOreilletteDUnMembreLeCoupe() {
        Escouades r = new Escouades(dossier, Logger.getAnonymousLogger());
        Escouade e = r.creer("Essai", createur, 1L);
        Escouade.Membre m = new Escouade.Membre(exclu, null, "Volé", createur, 2L, 5);
        r.ajouter(e, m);
        e.exclues.add(5);
        m.oreillette = -1;                                     // ce que fait Radio.exclureOreillette
        assertFalse(e.capte(exclu, exclu, 5));
    }

    @Test void unNumeroDejaPorteParUnAutreEstPris() {
        Escouades r = new Escouades(dossier, Logger.getAnonymousLogger());
        Escouade e = r.creer("Essai", createur, 1L);
        Escouade.Membre m = new Escouade.Membre(createur, null, "Créateur", null, 1L, 8);
        r.ajouter(e, m);
        assertTrue(r.numeroPris(8, exclu), "copie : il faut un nouveau numéro");
        assertFalse(r.numeroPris(8, createur), "la sienne garde son numéro");
        m.prise = true;
        assertFalse(r.numeroPris(8, exclu), "volée : elle garde son numéro");
    }
}

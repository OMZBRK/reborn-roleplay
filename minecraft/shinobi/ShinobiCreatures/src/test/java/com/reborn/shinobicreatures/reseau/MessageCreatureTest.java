package com.reborn.shinobicreatures.reseau;

import com.reborn.shinobicreatures.Faux;
import com.reborn.shinobicreatures.monde.Case;
import com.reborn.shinobicreatures.monde.Creature;
import com.reborn.shinobicreatures.monde.Origine;
import com.reborn.shinobicreatures.monde.Registre;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class MessageCreatureTest {

    @Test
    void octetsDuContrat() throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(b);
        d.writeByte(1);
        d.writeInt(0x01020304);
        d.writeByte(4);
        d.writeShort(300);
        d.writeByte(10);
        d.write("loup_blanc".getBytes(StandardCharsets.US_ASCII));
        assertArrayEquals(b.toByteArray(), MessageCreature.ecrire(0x01020304, Action.CHARGE, 300, "loup_blanc"));
    }

    @Test
    void quaranteEtUnOctetsAuPlus() {
        assertEquals(41, MessageCreature.ecrire(1, Action.RIEN, 0, "a".repeat(32)).length);
        byte[] vieux = MessageCreature.ecrire(1, Action.RIEN, 1_000_000, "a");
        assertEquals(0x7F, vieux[6]);
        assertEquals((byte) 0xFF, vieux[7]);
    }

    @Test
    void numerosDesActions() {
        assertEquals(0, Action.RIEN.ordinal());
        assertEquals(1, Action.AVERTIT.ordinal());
        assertEquals(2, Action.ATTAQUE.ordinal());
        assertEquals(3, Action.PREPARE.ordinal());
        assertEquals(4, Action.CHARGE.ordinal());
        assertEquals(5, Action.BONDIT.ordinal());
        assertEquals(6, Action.ETOURDIE.ordinal());
    }

    @Test
    void unSeulMessageParTickEtSeulementAuxClientsQuiEcoutent() {
        Faux.Monde w = new Faux.Monde("world");
        Faux.Corps corps = new Faux.Corps(w, 0, 0);
        Faux.Joueur moderne = new Faux.Joueur(w, 1, 0), ancien = new Faux.Joueur(w, 2, 0);
        moderne.canaux.add(MessageCreature.CANAL);
        corps.regarde.add(moderne.player);
        corps.regarde.add(ancien.player);
        Registre r = new Registre();
        Creature c = new Creature(corps.mob, Faux.espece("loup_blanc"), Origine.AUTO, 0, null, 0);
        r.ajouter(c, Case.de("world", 0, 0));
        Diffusion d = new Diffusion(null, r);
        d.vider(1);
        assertEquals(0, moderne.messages.size());

        c.agir(Action.AVERTIT, 2);
        c.agir(Action.RIEN, 2);
        c.agir(Action.BONDIT, 2);
        d.vider(2);
        d.vider(3);
        assertEquals(1, moderne.messages.size());
        assertEquals(5, moderne.messages.getFirst()[5]);
        assertEquals(0, ancien.messages.size());

        d.toutRedire(moderne.player, 12);
        assertEquals(10, moderne.messages.getLast()[7]);   // commencée il y a dix ticks
    }
}

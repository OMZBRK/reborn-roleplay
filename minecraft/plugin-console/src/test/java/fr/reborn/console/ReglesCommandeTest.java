package fr.reborn.console;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class ReglesCommandeTest {

    private static final long MAINTENANT = Long.MAX_VALUE - 10;
    private static final UnaryOperator<String> AUCUN = nom -> null;
    /** Ce que rend un serveur avec EssentialsX, LuckPerms et un alias « opme » de op. */
    private static final Map<String, String> VRAIS_NOMS = Map.of("op", "op", "minecraft:op", "op", "opme", "op",
            "sudo", "sudo", "esudo", "sudo", "essentials:esudo", "sudo", "faire", "sudo", "lp", "luckperms",
            "luckperms", "luckperms", "perm", "luckperms");

    private final ReglesCommande regles =
            new ReglesCommande(true, List.of("op", "/Minecraft:DEOP", "whitelist  off", "", "lp"));

    private String refus(String commande) {
        return refus(commande, AUCUN);
    }

    private String refus(String commande, UnaryOperator<String> vraiNom) {
        return regles.refus(new Commande("id", commande, "Omar", false, MAINTENANT + 30_000), MAINTENANT, vraiNom);
    }

    @ParameterizedTest
    @ValueSource(strings = {"list", "/list", "say bonjour op", "opérer", "options", "whitelist on", "whitelist",
            "say run op Toto", "execute as @a run say op", "tellraw @a \"run\"", "sudo Toto say op", "sudo op",
            "sudo op list", "execute run", "tell Toto op Toto"})
    void commandesOrdinaires(String commande) {
        assertNull(refus(commande));
        assertNull(refus(commande, VRAIS_NOMS::get));
    }

    @ParameterizedTest
    @ValueSource(strings = {"op Toto", "OP Toto", "/op Toto", "  //  op Toto", "op", "minecraft:op Toto",
            "/Minecraft:Op Toto", "bukkit:minecraft:op Toto", "deop Toto", "whitelist off", "Whitelist   OFF",
            "minecraft:whitelist off", "execute run op Toto", "minecraft:execute as @a at @s run  minecraft:op Toto",
            "execute as @a run execute run op Toto", "return run op Toto", "sudo Toto op Toto", "sudo * /op Toto",
            "esudo Toto minecraft:op Toto", "essentials:esudo Toto op Toto", "sudo Toto c:/op Toto",
            "sudo Toto sudo Toto op Toto", "execute as @a run sudo Toto execute run op Toto",
            "op\u00A0Toto", "\u2003/op Toto"})
    void toujoursRefusees(String commande) {
        assertEquals("toujours refusée sur ce serveur", refus(commande));
        assertEquals("toujours refusée sur ce serveur", refus(commande, VRAIS_NOMS::get));
    }

    // Mêmes essais que console.regles.spec.ts, « une commande cachée dans une autre ».
    private static final String CACHEE = "réservée au propriétaire";

    @ParameterizedTest
    @ValueSource(strings = {
            "summon minecraft:command_block_minecart ~ ~ ~ {Command:\"lp editor\"}",
            "setblock 0 64 0 minecraft:chain_command_block{Command:\"lp editor\"}",
            "setblock 0 64 0 REPEATING_COMMAND_BLOCK",
            "give Eve command_block",
            "summon falling_block ~ ~ ~ {BlockState:{Name:\"minecraft:command\\x5fblock\"}}",
            "summon falling_block ~ ~ ~ {BlockState:{Name:\"minecraft:\\u0063ommand_bloc\"}}",
            "data merge block 0 64 0 {Command:\"lp editor\"}",
            "data modify block 0 64 0 Command set value \"lp editor\"",
            "gamerule command_blocks_work true",
            "gamerule commandBlocksEnabled true",
            "tellraw @p {text:\"ici\",click_event:{action:\"run_command\",command:\"/lp editor\"}}",
            "tellraw @p {\"text\":\"ici\",\"clickEvent\":{\"action\":\"open_url\"}}",
            "dialog show @p {type:\"notice\",action:{action:{type:\"run_command\"}}}",
            "debug function a:b", "minecraft:debug FUNCTION a:b",
            "cast forcecast Eve sort", "c Eve", "ms cast as Eve sort", "magicspells:ms CAST Eve sort",
            "magicspells cast self sort", "mm test cast sort", "mythicmobs cast sort"})
    void cacheUneAutreCommande(String commande) {
        assertEquals(CACHEE, refus(commande));
        assertNull(regles.refus(new Commande("id", commande, "Omar", true, MAINTENANT + 30_000), MAINTENANT, AUCUN));
    }

    @ParameterizedTest
    @ValueSource(strings = {"say un command_block est posé", "tell Toto run_command", "minecraft:say command: oui",
            "tellraw @p \"ligne\\nsuivante\"", "tellraw @p {text:\"bonjour\"}", "setblock 0 64 0 stone",
            "summon cow ~ ~ ~", "data get entity Toto", "debug start", "ms reload", "mm reload", "clear Toto",
            "gamerule keepInventory true", "commande x"})
    void neCacheRien(String commande) {
        assertNull(refus(commande));
    }

    /** Un autre nom de la même commande : seul le serveur le sait, donc seulement avec son vrai nom. */
    @ParameterizedTest
    @ValueSource(strings = {"opme Toto", "/OPME Toto", "execute run opme Toto", "faire Toto op Toto",
            "faire Toto opme Toto", "luckperms user Toto parent set owner", "perm editor"})
    void autresNomsRefuses(String commande) {
        assertNull(refus(commande));
        assertEquals("toujours refusée sur ce serveur", refus(commande, VRAIS_NOMS::get));
    }

    @Test
    void imbricationPiegeeTraiteeVite() {
        String piege = "execute " + "run ".repeat(62);
        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
            for (int i = 0; i < 200; i++) assertNull(refus(piege, VRAIS_NOMS::get));
            assertNull(refus("execute " + "run execute ".repeat(20), VRAIS_NOMS::get));
        });
    }

    @Test
    void malFormees() {
        assertNotNull(refus(null));
        assertNotNull(refus(""));
        assertNotNull(refus(" / "));
        assertNotNull(refus("list\nop Toto"));
        assertNotNull(refus("say \u001B[31m"));
        assertNotNull(refus("say " + "x".repeat(ReglesCommande.LONGUEUR_MAX)));
    }

    @Test
    void expiree() {
        assertEquals("expirée avant d'être lancée",
                regles.refus(new Commande("id", "list", "Omar", false, MAINTENANT), MAINTENANT, AUCUN));
        assertNotNull(regles.refus(new Commande("id", "list", "Omar", false, MAINTENANT - 1), MAINTENANT, AUCUN));
    }

    @Test
    void commandesCoupees() {
        ReglesCommande coupees = new ReglesCommande(false, List.of());
        assertEquals("commandes coupées sur ce serveur",
                coupees.refus(new Commande("id", "list", "Omar", false, MAINTENANT + 1), MAINTENANT, AUCUN));
    }
}

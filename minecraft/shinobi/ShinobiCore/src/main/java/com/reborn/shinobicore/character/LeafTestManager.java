package com.reborn.shinobicore.character;

import com.reborn.shinobicore.ShinobiCore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Orchestration du <b>test de la feuille</b> (serveur autoritaire).
 *
 * <p>Flux : item/commande → {@link #beginConfirm} envoie {@code confirm|<clan>}
 * au client (popup Confirmer/Refuser) → le client répond {@code go} quand le joueur a fini de canaliser (jauge
 * pleine, mod 16/10 ; renoncer avant n'envoie rien et ne consomme rien) → {@link
 * #onPluginMessageReceived} lance {@link #runTest} : tirage <b>pondéré par le
 * clan</b> (Uchiha→Katon…), attribution ({@code addChakraAffinity}+save, cadenas
 * niveau 6/12, max 3), effet in-world (particules + son, vu par tous), puis envoi
 * du résultat {@code <NATURE>|<clan>|<AUTRES>} qui ouvre le test animé du mod ({@code AUTRES} = natures déjà
 * éveillées, séparées par des virgules, vide pour la première).
 *
 * <p>Staff ({@link #staff}, 21/12) : test à volonté — pas de niveau requis, la feuille ne s'use pas, et une fois les
 * natures au complet le tirage suivant repart de zéro.
 */
public final class LeafTestManager implements Listener, PluginMessageListener {

    public static final String CHANNEL = "reborn:tirage";
    private static final int LEVEL_GATE_SECOND = 6;
    private static final int LEVEL_GATE_THIRD = 12;

    private final ShinobiCore plugin;

    public LeafTestManager(ShinobiCore plugin) {
        this.plugin = plugin;
    }

    public void start() {
        var m = plugin.getServer().getMessenger();
        if (!m.isOutgoingChannelRegistered(plugin, CHANNEL)) {
            m.registerOutgoingPluginChannel(plugin, CHANNEL);
        }
        if (!m.isIncomingChannelRegistered(plugin, CHANNEL)) {
            m.registerIncomingPluginChannel(plugin, CHANNEL, this);
        }
    }

    // ── Item : clic droit → confirmation ──────────────────────────────
    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        if (!LeafTestItem.isLeafTest(plugin, e.getItem())) return;
        e.setCancelled(true);
        beginConfirm(e.getPlayer());
    }

    // ── Client → serveur : "go" (Confirmer) ───────────────────────────
    @Override
    public void onPluginMessageReceived(String channel, Player p, byte[] message) {
        if (!CHANNEL.equals(channel)) return;
        String msg = new String(message, StandardCharsets.UTF_8).trim();
        if (msg.equals("go")) {
            if (runTest(p)) { if (!staff(p)) consumeOne(p); }   // staff : la feuille ne s'use pas
            else send(p, "deny");   // devenu inéligible → le client ferme l'écran
        }
    }

    // ── API ──────────────────────────────────────────────────────────
    /** Droit staff du test (21/12) : console, opérateur, {@code shinobicore.staff} ou Modérateur du Poste de garde. */
    public static boolean staff(org.bukkit.command.CommandSender s) {
        return !(s instanceof Player p) || p.isOp() || p.hasPermission("shinobicore.staff")
                || com.reborn.shinobicore.staff.panel.StaffGrades.of(p)
                        >= com.reborn.shinobicore.staff.panel.StaffGrades.MODO;
    }

    /**
     * Rend le personnage vierge de toute nature et sauvegarde ; renvoie les natures retirées. Appelé par
     * {@code /testfeuille reset} ; la boutique vendra la même remise à zéro plus tard (décision du 21/12).
     */
    public List<ChakraAffinity> resetNatures(ShinobiCharacter c) {
        List<ChakraAffinity> avant = List.copyOf(c.chakraAffinities());
        if (avant.isEmpty()) return avant;
        c.clearChakraAffinities();
        plugin.characters().save(c);
        return avant;
    }

    public void giveItem(Player p) {
        com.reborn.shinobicore.inventory.InventoryManager.donner(p, LeafTestItem.create(plugin));
        p.sendMessage(Component.text("Tu reçois une Feuille de test.", NamedTextColor.GREEN));
    }

    /** Ouvre le popup de confirmation client si le joueur est éligible. */
    public boolean beginConfirm(Player p) {
        ShinobiCharacter c = plugin.characters().getActive(p.getUniqueId());
        if (c == null) {
            p.sendMessage(Component.text("Aucun personnage actif.", NamedTextColor.RED));
            return false;
        }
        if (!eligible(p, c)) return false;
        if (complet(c)) {   // staff seulement (eligible refuse les joueurs)
            p.sendMessage(Component.text("Staff : tes " + c.chakraAffinities().size()
                    + " natures seront remises à zéro au prochain tirage.", NamedTextColor.YELLOW));
        }
        String clan = c.clan() == null ? "" : c.clan();
        send(p, "confirm|" + clan);
        return true;
    }

    /** Exécute réellement le test : tire, attribue, effet, envoie le résultat. */
    public boolean runTest(Player p) {
        ShinobiCharacter c = plugin.characters().getActive(p.getUniqueId());
        if (c == null) {
            p.sendMessage(Component.text("Aucun personnage actif.", NamedTextColor.RED));
            return false;
        }
        if (!eligible(p, c)) return false;
        if (complet(c)) resetNatures(c);   // staff seulement : le test repart d'un personnage vierge

        ChakraAffinity picked = rollWeighted(c.clan(), pool(c));
        if (picked == null || !c.addChakraAffinity(picked)) {
            p.sendMessage(Component.text("La feuille reste inerte...", NamedTextColor.RED));
            return false;
        }
        plugin.characters().save(c);

        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.3f);
        elementBurst(p, picked);

        // 3e champ : natures déjà éveillées (double nature → la feuille du mod réagit en bandes, une par nature)
        StringBuilder autres = new StringBuilder();
        for (ChakraAffinity a : ChakraAffinity.ROLLABLE) {
            if (a != picked && c.hasChakraAffinity(a)) autres.append(autres.length() == 0 ? "" : ",").append(a.name());
        }
        send(p, picked.name() + "|" + (c.clan() == null ? "" : c.clan()) + "|" + autres);
        p.sendMessage(Component.text("La feuille réagit — affinité " + picked.displayName() + " éveillée.",
                NamedTextColor.GREEN));
        return true;
    }

    // ── Helpers ───────────────────────────────────────────────────────
    /** Plus aucune nature à éveiller. */
    private boolean complet(ShinobiCharacter c) {
        return c.chakraAffinities().size() >= ShinobiCharacter.MAX_CHAKRA_AFFINITIES || pool(c).isEmpty();
    }

    private boolean eligible(Player p, ShinobiCharacter c) {
        if (staff(p)) return true;   // staff : ni niveau requis ni plafond (21/12)
        int owned = c.chakraAffinities().size();
        if (complet(c)) {
            p.sendMessage(Component.text("Tes affinités sont déjà éveillées.", NamedTextColor.YELLOW));
            return false;
        }
        if (owned == 1 && c.level() < LEVEL_GATE_SECOND) {
            p.sendMessage(Component.text("La deuxième affinité s'éveille au niveau " + LEVEL_GATE_SECOND + ".",
                    NamedTextColor.RED));
            return false;
        }
        if (owned == 2 && c.level() < LEVEL_GATE_THIRD) {
            p.sendMessage(Component.text("La troisième affinité s'éveille au niveau " + LEVEL_GATE_THIRD + ".",
                    NamedTextColor.RED));
            return false;
        }
        return true;
    }

    private List<ChakraAffinity> pool(ShinobiCharacter c) {
        List<ChakraAffinity> pool = new ArrayList<>();
        for (ChakraAffinity a : ChakraAffinity.ROLLABLE) {
            if (!c.hasChakraAffinity(a)) pool.add(a);
        }
        return pool;
    }

    /** 1/5 pondéré : base 20, +40 sur l'affinité du clan (fidèle à l'animé). */
    private ChakraAffinity rollWeighted(String clan, List<ChakraAffinity> pool) {
        if (pool.isEmpty()) return null;
        ChakraAffinity fav = clanFavored(clan);
        double[] w = new double[pool.size()];
        double total = 0;
        for (int i = 0; i < pool.size(); i++) {
            w[i] = 20.0 + (fav != null && pool.get(i) == fav ? 40.0 : 0.0);
            total += w[i];
        }
        double x = ThreadLocalRandom.current().nextDouble() * total, acc = 0;
        for (int i = 0; i < pool.size(); i++) {
            acc += w[i];
            if (x < acc) return pool.get(i);
        }
        return pool.get(pool.size() - 1);
    }

    private ChakraAffinity clanFavored(String clan) {
        if (clan == null) return null;
        String c = clan.toLowerCase();
        if (c.contains("uchiha") || c.contains("sarutobi")) return ChakraAffinity.KATON;
        if (c.contains("hozuki") || c.contains("hōzuki") || c.contains("senju")) return ChakraAffinity.SUITON;
        if (c.contains("yotsuki") || c.contains("kaminari") || c.contains("raikage")) return ChakraAffinity.RAITON;
        if (c.contains("kaguya") || c.contains("sabaku") || c.contains("kazekage")) return ChakraAffinity.FUTON;
        if (c.contains("kamizuru") || c.contains("iwa") || c.contains("onoki")) return ChakraAffinity.DOTON;
        return null;
    }

    /**
     * Effet vu des joueurs proches (16/10) : la réaction de la feuille, sobre, à la main droite levée devant le visage
     * (pose du mod, {@code feuille_canal}) — une bouffée de chakra bleu, puis la nature : flammèches et fumée (Katon),
     * gouttes (Suiton), poussière de terre (Doton), étincelles (Raiton), souffle (Fūton) ; une seconde bouffée plus
     * discrète une seconde après (la feuille finit de réagir).
     */
    private void elementBurst(Player p, ChakraAffinity a) {
        double r = Math.toRadians(p.getLocation().getYaw());
        double fx = -Math.sin(r), fz = Math.cos(r), dx = -Math.cos(r), dz = -Math.sin(r);
        Location main = p.getLocation().add(fx * 0.42 + dx * 0.16, 1.52, fz * 0.42 + dz * 0.16);
        p.getWorld().spawnParticle(Particle.DUST, main, 10, 0.12, 0.16, 0.12, 0,
                new Particle.DustOptions(org.bukkit.Color.fromRGB(124, 196, 255), 0.6f));
        reaction(main, a, 1.0);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && p.getWorld().equals(main.getWorld())) reaction(main, a, 0.5);
        }, 20L);
    }

    private static void reaction(Location l, ChakraAffinity a, double force) {
        var w = l.getWorld();
        int n = (int) Math.round(10 * force);
        switch (a) {
            case KATON -> {
                w.spawnParticle(Particle.SMALL_FLAME, l, n, 0.10, 0.14, 0.10, 0.01);
                w.spawnParticle(Particle.SMOKE, l.clone().add(0, 0.15, 0), n / 2 + 1, 0.08, 0.1, 0.08, 0.01);
            }
            case SUITON -> w.spawnParticle(Particle.DRIPPING_WATER, l.clone().add(0, -0.15, 0), n, 0.12, 0.08, 0.12, 0);
            case RAITON -> w.spawnParticle(Particle.ELECTRIC_SPARK, l, n + 2, 0.14, 0.16, 0.14, 0.04);
            case FUTON -> w.spawnParticle(Particle.SWEEP_ATTACK, l, 1, 0, 0, 0, 0);
            case DOTON -> w.spawnParticle(Particle.FALLING_DUST, l.clone().add(0, -0.1, 0), n, 0.12, 0.08, 0.12, 0,
                    org.bukkit.Material.DIRT.createBlockData());
            default -> w.spawnParticle(Particle.ENCHANT, l, n, 0.2, 0.2, 0.2, 0.2);
        }
    }

    /** Retire une Feuille de test de la main (si présente). */
    private void consumeOne(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (LeafTestItem.isLeafTest(plugin, hand)) {
            hand.setAmount(hand.getAmount() - 1);
        }
    }

    private void send(Player p, String content) {
        try {
            p.sendPluginMessage(plugin, CHANNEL, content.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            // Client sans le mod → pas de canal ; on ignore.
        }
    }
}

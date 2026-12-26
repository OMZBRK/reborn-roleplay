package com.reborn.shinobicreatures.monde;

import com.destroystokyo.paper.entity.ai.Goal;
import com.destroystokyo.paper.entity.ai.MobGoals;
import com.destroystokyo.paper.entity.ai.VanillaGoal;
import com.reborn.shinobicreatures.espece.Espece;
import com.reborn.shinobicreatures.ia.Cerveau;
import com.reborn.shinobicreatures.ia.Milieu;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** Fait naître et partir les créatures. Seul endroit du plugin qui crée ou retire une entité. */
public final class Troupe implements Naissance {

    private final Registre registre;
    private final MemoireZones zones;
    private Milieu milieu;
    private long tick;

    public Troupe(Registre registre, MemoireZones zones) {
        this.registre = registre;
        this.zones = zones;
    }

    /** Branché après coup : le milieu a lui-même besoin du registre. */
    public void milieu(Milieu m) { milieu = m; }

    public void tick(long t) { tick = t; }

    @Override
    public Creature poser(Espece e, Location ou, Origine origine, long fin, Case zone, int groupe) {
        World w = ou.getWorld();
        Creature[] nee = {null};
        // Tout est prêt AVANT l'arrivée dans le monde : dès cet instant des joueurs la voient, et il faut leur dire quoi.
        // Sans données au hasard (false) : ni bébé, ni variante. La raison d'apparition est CUSTOM.
        Mob corps = w.spawn(ou, e.base().classe(), false, m -> {
            preparer(m, e, origine, fin);
            Creature c = new Creature(m, e, origine, fin, zone, groupe);
            c.cerveau(new Cerveau(c, milieu));
            registre.ajouter(c, Case.de(w.getName(), ou.getX(), ou.getZ()));
            nee[0] = c;
        });
        if (nee[0] != null && !corps.isValid()) {   // refusée : elle n'a jamais existé
            registre.retirer(nee[0].id());
            return null;
        }
        if (nee[0] != null) nee[0].eveillee(true);
        return nee[0];
    }

    private static void preparer(Mob m, Espece e, Origine origine, long fin) {
        Marque.poser(m, e.id(), origine, fin);
        m.setPersistent(false);          // ne s'écrit jamais sur le disque : part avec son terrain
        m.setRemoveWhenFarAway(false);   // c'est nous qui décidons du départ
        m.setSilent(true);               // nos sons remplacent ceux de l'animal
        m.setCanPickupItems(false);
        if (m instanceof Ageable a) a.setAdult();
        regler(m, Attribute.SCALE, e.taille());
        regler(m, Attribute.MAX_HEALTH, e.vie());
        regler(m, Attribute.MOVEMENT_SPEED, e.vitesse());
        regler(m, Attribute.KNOCKBACK_RESISTANCE, 1);
        regler(m, Attribute.EXPLOSION_KNOCKBACK_RESISTANCE, 1);
        // Portée de la recherche de chemin : assez pour sa chasse, pas plus (son coût grandit avec elle).
        regler(m, Attribute.FOLLOW_RANGE, Math.clamp(e.combat().abandonDistance(), 16, 32));
        m.setHealth(e.vie());
        // Le comportement de l'animal disparaît en entier, sauf nager : une créature endormie ne doit pas couler.
        MobGoals objectifs = Bukkit.getMobGoals();
        for (Goal<Mob> g : new ArrayList<>(objectifs.getAllGoals(m))) {
            if (!g.getKey().getNamespacedKey().equals(VanillaGoal.FLOAT.getNamespacedKey())) objectifs.removeGoal(m, g);
        }
    }

    private static void regler(Mob m, Attribute a, double valeur) {
        AttributeInstance i = m.getAttribute(a);
        if (i != null) i.setBaseValue(valeur);
    }

    /* ================================================================ départs */

    /** Retire une créature du monde. */
    public void retirer(Creature c) {
        c.corps().remove();   // l'événement de départ appelle partie(), mais un corps déjà parti n'en émet pas
        partie(c.id());
    }

    /** @return le nombre de créatures vivantes retirées */
    public int retirer(Predicate<Creature> lesquelles) {
        List<Creature> choix = new ArrayList<>();
        for (Creature c : registre.toutes()) if (!c.morte() && lesquelles.test(c)) choix.add(c);
        choix.forEach(this::retirer);
        return choix.size();
    }

    /** L'entité a quitté le monde, pour n'importe quelle raison. */
    public void partie(UUID id) {
        Creature c = registre.retirer(id);
        if (c != null && !c.morte()) prevenirZone(c);
    }

    public void morte(Creature c) {
        if (c.morte()) return;
        registre.tuer(c);
        prevenirZone(c);
    }

    private void prevenirZone(Creature c) {
        if (c.zone() != null) zones.partie(c.zone(), c.espece().id(), c.groupe(), tick);
    }

    /**
     * Au démarrage : une entité qui porte notre marque sans être dans le registre vient d'un plugin rechargé à chaud ou
     * d'une copie (Axiom, WorldEdit). Sans cerveau, elle ne sert à rien.
     */
    public int ramasser() {
        int n = 0;
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e instanceof Mob && Marque.porte(e) && registre.trouver(e.getUniqueId()) == null) {
                    e.remove();
                    n++;
                }
            }
        }
        return n;
    }
}

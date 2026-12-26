package com.reborn.shinobicreatures.monde;

import com.reborn.shinobicreatures.Reglages;
import com.reborn.shinobicreatures.regles.Regles;
import org.bukkit.Bukkit;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Le passage d'une fois par seconde : qui est près de qui, quelles créatures réfléchissent, lesquelles s'en vont. Le reste
 * du temps, une créature endormie ne coûte rien.
 */
public final class Veille {

    /** Une créature automatique seule à cette distance pendant {@link #SECONDES_SEULE} s'en va. */
    static final double DISTANCE_SEULE = 128;
    static final int SECONDES_SEULE = 60;
    /** Une créature automatique qui ne trouve pas la sortie d'une zone interdite s'en va, une fois hors de vue. */
    static final int SECONDES_INTERDITES = 60;

    private final Registre registre;
    private final Joueurs joueurs;
    private final Troupe troupe;
    private final Supplier<Reglages> reglages;
    private final Supplier<Regles> regles;
    private final LongSupplier horloge;
    private final List<Creature> eveillees = new ArrayList<>();

    public Veille(Registre registre, Joueurs joueurs, Troupe troupe, Supplier<Reglages> reglages, Supplier<Regles> regles,
                  LongSupplier horloge) {
        this.registre = registre;
        this.joueurs = joueurs;
        this.troupe = troupe;
        this.reglages = reglages;
        this.regles = regles;
        this.horloge = horloge;
    }

    /** Les créatures à faire réfléchir jusqu'au prochain passage. */
    public List<Creature> eveillees() { return eveillees; }

    public void passer(int tick) {
        joueurs.noter(Bukkit.getOnlinePlayers());
        eveillees.clear();
        if (registre.toutes().isEmpty()) return;
        Reglages reg = reglages.get();
        Regles r = regles.get();
        double reveil = reg.distanceReveil();
        long maintenant = horloge.getAsLong();
        List<Creature> departs = null;
        for (Creature c : registre.toutes()) {
            if (c.morte()) continue;
            String monde = c.corps().getWorld().getName();
            double x = c.corps().getX(), z = c.corps().getZ();
            registre.deplacer(c, Case.de(monde, x, z));
            boolean pres = joueurs.unSeul(monde, x, z, reveil);
            if (c.eveillee() && !pres) c.cerveau().endormir(tick);
            c.eveillee(pres);
            if (pres) eveillees.add(c);
            boolean interdite = c.origine() == Origine.AUTO && r.interdit(monde, x, z);
            c.secondesInterdites(interdite ? c.secondesInterdites() + 1 : 0);
            if (doitPartir(c, pres || joueurs.unSeul(monde, x, z, DISTANCE_SEULE), maintenant)
                    || c.secondesInterdites() >= SECONDES_INTERDITES && Places.departDiscret(c, joueurs, reg)) {
                if (departs == null) departs = new ArrayList<>();
                departs.add(c);
            }
        }
        if (departs != null) departs.forEach(troupe::retirer);
    }

    /** @param entouree un joueur est à moins de {@link #DISTANCE_SEULE} blocs */
    static boolean doitPartir(Creature c, boolean entouree, long maintenant) {
        if (c.origine() == Origine.STAFF) return c.fin() > 0 && maintenant >= c.fin();
        c.secondesSeule(entouree ? 0 : c.secondesSeule() + 1);
        return c.secondesSeule() >= SECONDES_SEULE;
    }
}

package com.reborn.shinobicreatures.ia;

import com.reborn.shinobicore.api.EtatService;
import com.reborn.shinobicore.api.etat.Cadre;
import com.reborn.shinobicore.api.etat.Controle;
import com.reborn.shinobicore.api.etat.Etat;
import com.reborn.shinobicore.api.etat.Vital;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityTargetEvent.TargetReason;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Qui a-t-on le droit d'attaquer ? L'état du joueur vient de ShinobiCore. Sans ce service, personne : mieux vaut un
 * sanglier paisible qu'une attaque sur un joueur à la Douane.
 */
public final class Cibles {

    /** Une réponse sert quelques ticks : calculer un état coûte, et tous les loups d'une meute posent la même question. */
    private static final int VALIDITE = 4;
    private static final Set<Cadre> CADRES_REFUSES = EnumSet.of(Cadre.DUEL, Cadre.PRISON, Cadre.STAFF, Cadre.HORS_JEU,
            Cadre.CONSTRUCTION);
    private static final Set<Controle> CONTROLES_REFUSES = EnumSet.of(Controle.PORTE, Controle.ENTRAVE,
            Controle.CONTROLE, Controle.CORPS_VIDE);

    private record Avis(int tick, boolean oui) {}

    private final Supplier<EtatService> etats;
    private final Consumer<EntityTargetLivingEntityEvent> annonce;
    private final Map<UUID, Avis> avis = new HashMap<>();

    /** @param annonce transmet l'événement aux autres plugins ({@code callEvent}) */
    public Cibles(Supplier<EtatService> etats, Consumer<EntityTargetLivingEntityEvent> annonce) {
        this.etats = etats;
        this.annonce = annonce;
    }

    /** Pour viser et poursuivre : relu tous les {@value #VALIDITE} ticks au plus. */
    public boolean permise(Mob m, Player p, int tick) {
        if (!abordable(m, p)) return false;
        Avis a = avis.get(p.getUniqueId());
        if (a == null || tick - a.tick() >= VALIDITE || tick < a.tick()) {
            a = new Avis(tick, etatPermis(m, p));
            avis.put(p.getUniqueId(), a);
        }
        return a.oui();
    }

    /** Pour le coup lui-même : relu à l'instant. */
    public boolean permiseMaintenant(Mob m, Player p) {
        return abordable(m, p) && etatPermis(m, p);
    }

    /** Prévient les autres plugins qu'elle va viser ce joueur. Faux si l'un d'eux refuse (mode staff, par exemple). */
    public boolean annoncer(Mob m, Player p, boolean riposte) {
        EntityTargetLivingEntityEvent e = new EntityTargetLivingEntityEvent(m, p,
                riposte ? TargetReason.TARGET_ATTACKED_ENTITY : TargetReason.CLOSEST_PLAYER);
        annonce.accept(e);
        return !e.isCancelled() && p.equals(e.getTarget());
    }

    public void oublier(UUID joueur) { avis.remove(joueur); }

    private static boolean abordable(Mob m, Player p) {
        if (!p.isOnline() || p.isDead() || !p.getWorld().equals(m.getWorld())) return false;
        GameMode g = p.getGameMode();
        return (g == GameMode.SURVIVAL || g == GameMode.ADVENTURE) && p.getWorld().getDifficulty() != Difficulty.PEACEFUL;
    }

    private boolean etatPermis(Mob m, Player p) {
        EtatService s = etats.get();
        if (s == null || !s.peutCibler(m, p, Set.of())) return false;
        Etat e = s.etat(p.getUniqueId());
        // peutCibler accepte un joueur à terre, en duel ou en prison : une créature, elle, le laisse tranquille.
        return e != null && !e.ko() && e.vital() != Vital.MORT && !CADRES_REFUSES.contains(e.cadre())
                && !CONTROLES_REFUSES.contains(e.controle());
    }
}

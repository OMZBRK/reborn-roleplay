package fr.reborn.combat.pont;

import com.reborn.shinobicore.api.CombatService;
import com.reborn.shinobicore.api.CombatService.CatalogueCombat;
import com.reborn.shinobicore.api.CombatService.TechniqueCombat;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

/**
 * Les techniques du moteur de combat, telles que ShinobiCore les demande. Les types du moteur ne se voient pas d'ici :
 * {@code MoteurReborn} fournit la lecture de sa liste et celle de son arbre.
 */
public final class Catalogue implements CatalogueCombat {

    private final Supplier<List<TechniqueCombat>> liste;
    private final BiPredicate<Player, String> arbre;

    public Catalogue(Supplier<List<TechniqueCombat>> liste, BiPredicate<Player, String> arbre) {
        this.liste = liste;
        this.arbre = arbre;
    }

    /**
     * Présente les techniques du moteur à ShinobiCore. Ici plutôt que dans {@code MoteurReborn} : devant un ShinobiCore sans
     * {@link CatalogueCombat}, la classe qui le nomme ne se charge pas, et c'est MoteurReborn qui doit pouvoir le dire.
     */
    public static void presenter(CombatService s, Supplier<List<TechniqueCombat>> liste, BiPredicate<Player, String> arbre) {
        s.catalogue(new Catalogue(liste, arbre));
    }

    @Override public List<TechniqueCombat> techniques() { return liste.get(); }

    @Override public boolean debloquee(Player p, String id) { return p != null && Regles.idValide(id) && arbre.test(p, id); }

    /**
     * Une technique du moteur dans la langue de Reborn, une seule fois par identifiant. Celles de nature sont rangées dans un
     * style par le moteur, mais tous les lancent : elles n'en ont donc pas. Un identifiant que le pont refuserait de lancer
     * n'est pas annoncé.
     */
    public static void ajouter(Map<String, TechniqueCombat> l, String id, String nom, String style, int ligne, int cout,
                               String description) {
        if (!Regles.idValide(id)) return;
        String nature = Regles.nature(id);
        l.putIfAbsent(id, new TechniqueCombat(id, nom == null || nom.isBlank() ? id : nom, nature, nature == null ? style : null,
                Math.max(0, ligne), Math.max(0, cout), description == null ? "" : description));
    }
}

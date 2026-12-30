package fr.reborn.hud.modele;

import com.zigythebird.bendable_cuboids.api.BendableCube;
import com.zigythebird.bendable_cuboids.api.BendableModelPart;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.geom.ModelPart;

/** Lit la pliure des membres du joueur. Sans Bendable Cuboids : jamais de pliure, et la bibliothèque n'est pas chargée. */
final class LienPliure {

    private static boolean la = FabricLoader.getInstance().isModLoaded("bendable_cuboids");

    private LienPliure() {}

    static float pliure(ModelPart membre) {
        if (!la) return 0;
        try {
            return Lecture.pliure(membre);
        } catch (LinkageError | ClassCastException e) {   // une autre version de la bibliothèque : l'armure reste droite, le jeu tourne
            la = false;
            TexturesModele.LOG.warn("Pliure des membres illisible, armures laissées droites : {}", e.toString());
            return 0;
        }
    }

    static boolean la() { return la; }

    /** À part : la classe de la bibliothèque n'est cherchée que si le mod est là. */
    private static final class Lecture {
        static float pliure(ModelPart membre) {
            BendableCube c = ((BendableModelPart) (Object) membre).bc$getCuboid(0);
            return c == null ? 0 : c.getBend();
        }
    }
}

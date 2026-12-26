package fr.reborn.hud.audit;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Suite d'étapes d'un banc, jouée au rythme des ticks (menu principal compris). Une étape ne laisse la place à la
 * suivante qu'après {@value #IMAGES} images rendues : fenêtre à l'arrière-plan, plusieurs ticks passent par image et une
 * capture montrerait l'état d'avant. Une étape qui échoue est écrite au journal et n'arrête pas la suite.
 */
final class BancEtapes {

    /** Une étape : appelée à chaque tick avec le nombre de ticks écoulés depuis son début, jusqu'à ce qu'elle rende vrai. */
    interface Action { boolean faire(Minecraft mc, int t); }

    /** {@code si} : null (toujours), ou condition relue au début de l'étape ; fausse, l'étape est sautée. */
    private record Etape(String nom, Action action, BooleanSupplier si) {}

    private static final int IMAGES = 3;
    /** Sans compteur d'images (greffon du banc refusé), la suite avance quand même. */
    private static final int SANS_IMAGES = 100;

    final Logger log;
    private final List<Etape> etapes = new ArrayList<>();
    private int index, t, imagesAvant, bloque;
    /** Fait à chaque tick, quelle que soit l'étape. */
    Consumer<Minecraft> chaqueTick = mc -> { };
    /** Condition donnée aux étapes ajoutées tant qu'elle est posée. */
    BooleanSupplier condition;

    BancEtapes(String nom) { log = LoggerFactory.getLogger("reborn-hud/" + nom); }

    void etape(String nom, Action a) { etapes.add(new Etape(nom, a, condition)); }

    void pas(String nom, Consumer<Minecraft> a) { etape(nom, (mc, n) -> { a.accept(mc); return true; }); }

    void attendre(int ticks) { etape(null, (mc, n) -> n >= ticks); }

    /** Attend une condition, {@code max} ticks au plus ; le dépassement est écrit au journal. */
    void jusqua(String nom, int max, Predicate<Minecraft> cond) {
        etape(nom, (mc, n) -> {
            if (cond.test(mc)) return true;
            if (n < max) return false;
            log.warn("ÉCHEC : attente trop longue ({} s) : {}", max / 20, nom);
            return true;
        });
    }

    void demarrer() { ClientTickEvents.END_CLIENT_TICK.register(this::tick); }

    /** Saute droit à la dernière étape (qui rend les réglages et ferme le jeu). */
    void finir() { index = Math.max(index, etapes.size() - 2); }

    private void tick(Minecraft mc) {
        if (index >= etapes.size()) return;
        mc.getFramerateLimitTracker().onInputReceived();   // sans activité, Minecraft bride les images
        chaqueTick.accept(mc);
        Etape e = etapes.get(index);
        if (t == 0) {
            if (e.si != null && !e.si.getAsBoolean()) {
                index++;
                return;
            }
            if (PerfImages.images - imagesAvant < IMAGES && ++bloque < SANS_IMAGES) return;
            bloque = 0;
            if (e.nom != null) log.info("{}", e.nom);
        }
        boolean fini;
        try {
            fini = e.action.faire(mc, t++);
        } catch (RuntimeException | LinkageError x) {
            log.error("ÉCHEC : étape « {} »", e.nom, x);
            fini = true;
        }
        if (fini) {
            index++;
            t = 0;
            imagesAvant = PerfImages.images;
        }
    }

    /** Capture dans {@code screenshots/<dossier>/<nom>.png}. */
    void capture(Minecraft mc, String dossier, String nom) {
        try {
            Files.createDirectories(mc.gameDirectory.toPath().resolve("screenshots").resolve(dossier));
        } catch (IOException e) {
            log.warn("Dossier de captures impossible à créer : {}", e.toString());
            return;
        }
        Screenshot.grab(mc.gameDirectory, dossier + "/" + nom + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> { });
        log.info("capture {}/{}.png", dossier, nom);
    }
}

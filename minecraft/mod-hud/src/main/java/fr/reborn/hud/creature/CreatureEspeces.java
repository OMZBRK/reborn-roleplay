package fr.reborn.hud.creature;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Espèces du pack de ressources, relues à chaque rechargement : fichiers et images lus hors du fil de rendu, échangés d'un
 * seul coup à la fin. Un modèle refusé n'emporte que son espèce, avec une ligne au journal.
 */
final class CreatureEspeces extends SimplePreparableReloadListener<Map<String, CreatureEspeces.Lue>> {

    static final Logger LOG = LoggerFactory.getLogger("reborn-hud/creatures");
    static final int ESPECES_MAX = 32;
    /** Une image de 512 × 512 sans compression pèse 1 Mo : au-delà, ce n'est pas une texture de créature. */
    private static final int PNG_MAX = 2 << 20;
    private static final long PNG = 0x89504E470D0A1A0AL;
    private static final String DOSSIER = "creatures/", FIN = ".json";

    record Lue(CreatureEspece espece, NativeImage image) {}

    private static Map<String, CreatureEspece> especes = Map.of();
    private static final Set<String> INCONNUES = new HashSet<>();
    private static int lot;

    static CreatureEspece trouver(String id) {
        CreatureEspece e = especes.get(id);
        if (e == null && INCONNUES.size() < 64 && INCONNUES.add(id)) {
            LOG.info("Créature « {} » absente du pack de ressources : l'animal du jeu s'affiche", id);
        }
        return e;
    }

    /** Change à chaque rechargement : les entrées retrouvent alors leur espèce. */
    static int lot() { return lot; }

    static Collection<CreatureEspece> toutes() { return especes.values(); }

    @Override
    protected Map<String, Lue> prepare(ResourceManager pack, ProfilerFiller profiler) {
        Map<String, Resource> fichiers = new TreeMap<>();
        pack.listResources("creatures", id -> id.getNamespace().equals("reborn") && id.getPath().endsWith(FIN)).forEach((id, r) ->
            fichiers.put(id.getPath().substring(DOSSIER.length(), id.getPath().length() - FIN.length()), r));
        Map<String, Lue> lues = new HashMap<>();
        for (Map.Entry<String, Resource> f : fichiers.entrySet()) {
            String nom = f.getKey();
            try {
                if (lues.size() == ESPECES_MAX) throw new CreatureLecteur.Refus("déjà " + ESPECES_MAX + " espèces");
                lues.put(nom, lire(nom, f.getValue(), pack));
            } catch (CreatureLecteur.Refus e) {
                LOG.warn("Créature {} refusée : {}", nom, e.getMessage());
            } catch (IOException | RuntimeException e) {
                LOG.warn("Créature {} refusée : lecture impossible ({})", nom, e.toString());
            }
        }
        return lues;
    }

    static Lue lire(String nom, Resource json, ResourceManager pack) throws IOException, CreatureLecteur.Refus {
        byte[] texte = octets(json, CreatureLecteur.OCTETS_MAX, "modèle");
        if (!CreaturePayload.nomValable(nom)) throw new CreatureLecteur.Refus("nom de fichier : minuscules, chiffres et _ seulement, 32 au plus");
        Identifier texture = CreatureEspece.texture(nom);
        Resource image = pack.getResource(texture).orElse(null);
        if (image == null) throw new CreatureLecteur.Refus("image absente : " + texture);
        byte[] png = octets(image, PNG_MAX, "image");
        // taille lue dans l'en-tête, avant de décoder quoi que ce soit
        if (png.length < 24 || (entier(png, 0) << 32 | entier(png, 4)) != PNG) throw new CreatureLecteur.Refus("l'image n'est pas un PNG");
        CreatureEspece e = CreatureLecteur.lire(nom, new String(texte, StandardCharsets.UTF_8), (int) entier(png, 16), (int) entier(png, 20));
        return new Lue(e, NativeImage.read(png));
    }

    private static byte[] octets(Resource r, int max, String quoi) throws IOException, CreatureLecteur.Refus {
        try (InputStream in = r.open()) {
            byte[] lu = in.readNBytes(max + 1);
            if (lu.length > max) throw new CreatureLecteur.Refus(quoi + " de plus de " + max / 1024 + " Ko");
            return lu;
        }
    }

    private static long entier(byte[] b, int i) {
        return (b[i] & 255L) << 24 | (b[i + 1] & 255L) << 16 | (b[i + 2] & 255L) << 8 | b[i + 3] & 255L;
    }

    @Override
    protected void apply(Map<String, Lue> lues, ResourceManager pack, ProfilerFiller profiler) {
        var textures = Minecraft.getInstance().getTextureManager();
        for (CreatureEspece e : especes.values()) {
            if (!lues.containsKey(e.id)) textures.release(e.texture);
        }
        Map<String, CreatureEspece> nouvelles = new HashMap<>();
        lues.forEach((nom, l) -> {
            nouvelles.put(nom, l.espece);
            textures.register(l.espece.texture, new DynamicTexture(() -> "creature " + nom, l.image));   // ferme l'ancienne
        });
        especes = nouvelles;
        INCONNUES.clear();
        lot++;
        if (!nouvelles.isEmpty()) LOG.info("{} créature(s) dans le pack : {}", nouvelles.size(), String.join(", ", new TreeMap<>(nouvelles).keySet()));
    }
}

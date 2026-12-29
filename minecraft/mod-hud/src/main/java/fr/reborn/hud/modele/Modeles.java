package fr.reborn.hud.modele;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.reborn.hud.cosmetic.CosmeticTransform;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Formes ({@code modeles/<forme>.json}) et fiches d'objets ({@code modeles/objets/<id>.json}) du pack de ressources, relues à
 * chaque rechargement. Lecture hors du fil de rendu, échange d'un seul coup. Un fichier faux est écarté avec une ligne au
 * journal ; l'objet garde alors le modèle ordinaire du pack.
 *
 * <p>Nexo jette une définition d'objet de type inconnu : la définition reste donc ordinaire (avec les bonnes poses), et
 * {@code ModelManagerModeleMixin} demande ici si l'objet {@code <espace>:<id>} a une fiche.
 */
public final class Modeles extends SimplePreparableReloadListener<Modeles.Lot> {

    private static final String DOSSIER = "modeles/", OBJETS = DOSSIER + "objets/", FIN = ".json";

    /** Une fiche : ce qu'il faut dessiner à la place du modèle ordinaire. {@code dos} : l'objet porté au dos ou à l'étui. */
    record Fiche(Forme forme, Identifier texture, Forme dos, Identifier textureDos, int ticks) {}

    record Lot(Map<Identifier, Fiche> fiches, int formes) {}

    private static Map<Identifier, ModeleObjet> objets = Map.of();
    private static int lot;

    /* ================================================================ réponses au jeu */

    /** Le modèle de cet objet : le nôtre s'il a une fiche, sinon celui du jeu. */
    public static ItemModel habiller(Identifier id, ItemModel duJeu) {
        ModeleObjet o = objets.get(id);
        return o == null ? duJeu : o.sur(duJeu);
    }

    /** L'armure de cet objet, ou null. */
    static ModeleObjet armure(Identifier id) {
        ModeleObjet o = id == null ? null : objets.get(id);
        if (o == null && id != null && id.getNamespace().equals("nexo")) o = objets.get(Identifier.fromNamespaceAndPath("reborn", id.getPath()));
        return o == null || o.fiche.forme().armure() == null ? null : o;
    }

    /** Change à chaque rechargement du pack. */
    static int lot() { return lot; }

    /**
     * Placement par défaut d'un objet que son auteur a réglé pour être porté au dos ou à l'étui ; null s'il ne l'a pas fait. C'est
     * le repère du casque du jeu, posé sur le buste : {@link ModeleObjet} y applique la pose « head » de la version portée.
     */
    public static CosmeticTransform placementPorte(String modele) {
        ModeleObjet o = modele == null ? null : objets.get(Identifier.tryParse(modele));
        if (o == null || !o.portable()) return null;
        return new CosmeticTransform(CosmeticTransform.Anchor.TORSO, 0f, -0.60f, 0f, 180f, 180f, 0f, 0.625f);
    }

    /* ================================================================ lecture */

    @Override
    protected Lot prepare(ResourceManager pack, ProfilerFiller profiler) {
        Map<Identifier, Resource> fichiers = pack.listResources("modeles", id -> id.getPath().endsWith(FIN));
        Map<Identifier, Forme> formes = new HashMap<>();
        fichiers.forEach((id, r) -> {
            if (id.getPath().startsWith(OBJETS)) return;
            Identifier nom = court(id, DOSSIER);
            try {
                formes.put(nom, FormeLecteur.lire(nom.toString(), texte(r)));
            } catch (FormeLecteur.Refus e) {
                TexturesModele.LOG.warn("Forme {} refusée : {}", nom, e.getMessage());
            } catch (IOException | RuntimeException e) {
                TexturesModele.LOG.warn("Forme {} refusée : lecture impossible ({})", nom, e.toString());
            }
        });
        Map<Identifier, Fiche> fiches = new HashMap<>();
        fichiers.forEach((id, r) -> {
            if (!id.getPath().startsWith(OBJETS)) return;
            Identifier nom = court(id, OBJETS);
            try {
                fiches.put(nom, fiche(texte(r), formes));
            } catch (FormeLecteur.Refus e) {
                TexturesModele.LOG.warn("Objet {} laissé au modèle ordinaire : {}", nom, e.getMessage());
            } catch (IOException | RuntimeException e) {
                TexturesModele.LOG.warn("Objet {} laissé au modèle ordinaire : fiche illisible ({})", nom, e.toString());
            }
        });
        return new Lot(fiches, formes.size());
    }

    private static Identifier court(Identifier id, String dossier) {
        return id.withPath(p -> p.substring(dossier.length(), p.length() - FIN.length()));
    }

    private static String texte(Resource r) throws IOException, FormeLecteur.Refus {
        try (InputStream in = r.open()) {
            byte[] lu = in.readNBytes(FormeLecteur.OCTETS_MAX + 1);
            if (lu.length > FormeLecteur.OCTETS_MAX) throw new FormeLecteur.Refus("fichier de plus de " + (FormeLecteur.OCTETS_MAX >> 20) + " Mo");
            return new String(lu, StandardCharsets.UTF_8);
        }
    }

    static Fiche fiche(String json, Map<Identifier, Forme> formes) throws FormeLecteur.Refus {
        JsonElement racine = JsonParser.parseString(json);
        if (!racine.isJsonObject()) throw new FormeLecteur.Refus("objet attendu");
        JsonObject o = racine.getAsJsonObject();
        if (!o.has("format") || o.get("format").getAsInt() != 1) throw new FormeLecteur.Refus("« format » " + o.get("format") + ", seul le 1 est connu");
        Forme forme = forme(o, "forme", formes);
        Identifier texture = identifiant(o, "texture"), textureDos = texture;
        if (forme == null || texture == null) throw new FormeLecteur.Refus("« forme » et « texture » sont obligatoires");
        Forme dos = forme(o, "dos", formes);
        if (o.has("dos_texture")) textureDos = identifiant(o, "dos_texture");
        int ticks = 1;
        if (o.has("anim")) {
            JsonObject a = o.getAsJsonObject("anim");
            int images = a.has("images") ? a.get("images").getAsInt() : forme.rangement().images;
            ticks = a.has("ticks") ? a.get("ticks").getAsInt() : 1;
            if (images != forme.rangement().images) throw new FormeLecteur.Refus("anim : " + images + " images, la forme en a " + forme.rangement().images);
            if (ticks < 1 || ticks > 1200) throw new FormeLecteur.Refus("anim : une image tous les " + ticks + " ticks");
        }
        return new Fiche(forme, texture, dos, textureDos, ticks);
    }

    private static Forme forme(JsonObject o, String cle, Map<Identifier, Forme> formes) throws FormeLecteur.Refus {
        Identifier id = identifiant(o, cle);
        if (id == null) return null;
        Forme f = formes.get(id);
        if (f == null) throw new FormeLecteur.Refus("« " + cle + " » : forme " + id + " absente ou refusée");
        return f;
    }

    private static Identifier identifiant(JsonObject o, String cle) throws FormeLecteur.Refus {
        if (!o.has(cle)) return null;
        Identifier id = Identifier.tryParse(o.get(cle).getAsString());
        if (id == null) throw new FormeLecteur.Refus("« " + cle + " » : identifiant invalide");
        return id;
    }

    @Override
    protected void apply(Lot lu, ResourceManager pack, ProfilerFiller profiler) {
        Map<Identifier, ModeleObjet> r = new HashMap<>();
        lu.fiches.forEach((id, f) -> r.put(id, new ModeleObjet(f)));
        objets = r;
        lot++;
        TexturesModele.vider();
        if (lu.formes > 0) TexturesModele.LOG.info("{} forme(s) et {} objet(s) dans le pack", lu.formes, r.size());
    }
}

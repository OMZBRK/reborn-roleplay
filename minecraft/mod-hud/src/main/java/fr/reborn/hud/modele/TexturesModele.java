package fr.reborn.hud.modele;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Textures des modèles, hors de l'atlas du jeu (il y faudrait ~900 Mo). Une image n'est lue que quand un objet qui l'utilise
 * est vu : lecture et réduction sur un fil à part, envoi à la carte graphique par morceaux, oubli après un moment sans usage.
 *
 * <p>Tout se passe sur le fil de rendu, sauf {@link #lire}.
 */
final class TexturesModele {

    static final Logger LOG = LoggerFactory.getLogger("reborn-hud/modeles");

    /** Une image plus vue depuis ce temps est rendue. Au-delà de {@link #MEMOIRE}, les plus anciennes partent plus tôt. */
    private static final long OUBLI = 60_000, OUBLI_PRESSE = 3_000;
    private static final long MEMOIRE = 192L << 20;
    /** Envoyé à la carte par tick : une image de 1024 × 1024 part en deux ticks, sans à-coup. */
    private static final int ENVOI = 3 << 20;
    private static final int PNG_MAX = 32 << 20, COTE_MAX = 8192;
    /** Réductions pour le lointain : jusqu'à ce qu'une case de {@link Rangement} ne fasse plus qu'un point. */
    private static final int NIVEAUX = Integer.numberOfTrailingZeros(Rangement.CASE);

    private static final Map<Cle, Suivi> SUIVIS = new HashMap<>();
    private static ExecutorService lecteur;
    private static int lot, numero;
    /** Temps de jeu, en ms : il n'avance que tick par tick, un long gel n'est pas « un moment sans usage ». */
    private static long maintenant;
    private static long dernierTick = System.currentTimeMillis();
    private static final long TICK_MAX = 250;
    private static long octets;

    private TexturesModele() {}

    private record Cle(Identifier image, Rangement rangement) {}

    /** Une texture dessinable, jusqu'à ce qu'on l'oublie. */
    static final class Prete {
        private final Suivi suivi;

        private Prete(Suivi suivi) { this.suivi = suivi; }

        Identifier carte() { return suivi.carte; }

        /** Encore en mémoire ? Si oui, y reste. */
        boolean garder() {
            if (suivi.prete != this) return false;
            suivi.vu = maintenant;
            return true;
        }
    }

    private static final class Suivi {
        final Identifier carte;
        Libre texture;
        NativeImage[] images;
        int niveau, ligne;
        Prete prete;
        boolean perdue;
        long vu, poids;

        Suivi(Identifier carte) { this.carte = carte; }
    }

    /** Une texture à nous : le jeu ne la recharge pas, et la voit nette de près, réduite de loin. */
    private static final class Libre extends AbstractTexture {
        Libre(String nom, int l, int h, int niveaux) {
            GpuDevice carte = RenderSystem.getDevice();
            texture = carte.createTexture(nom, 5, GpuFormat.RGBA8_UNORM, l, h, 1, niveaux);
            textureView = carte.createTextureView(texture);
            sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
                FilterMode.NEAREST, FilterMode.NEAREST, true);
        }
    }

    /**
     * La texture prête à dessiner, ou null si elle n'est pas encore là (ou n'existe pas). La demander la garde en mémoire.
     *
     * @param image     {@code espace:modeles/<nom>}, comme dans un modèle du jeu
     * @param rangement celui de la forme qui la porte
     */
    static Prete demander(Identifier image, Rangement rangement) {
        Cle cle = new Cle(image, rangement);
        Suivi s = SUIVIS.get(cle);
        if (s == null) {
            s = new Suivi(Identifier.fromNamespaceAndPath("reborn-hud", "modele/" + image.getPath() + "_" + numero++));
            SUIVIS.put(cle, s);
            lancer(cle, s);
        }
        s.vu = maintenant;
        return s.prete;
    }

    /** Demandée, et illisible ou absente du pack : elle ne viendra jamais. */
    static boolean perdue(Identifier image, Rangement rangement) {
        Suivi s = SUIVIS.get(new Cle(image, rangement));
        return s != null && s.perdue;
    }

    private static void lancer(Cle cle, Suivi s) {
        if (lecteur == null) {
            lecteur = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "Reborn modèles");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY + 1);
                return t;
            });
        }
        int monLot = lot;
        Minecraft mc = Minecraft.getInstance();
        lecteur.execute(() -> {
            NativeImage[] lue = null;
            String souci = null;
            try {
                lue = lire(mc, cle.image, cle.rangement);
            } catch (Exception | OutOfMemoryError e) {
                souci = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            NativeImage[] r = lue;
            String pourquoi = souci;
            mc.execute(() -> recevoir(cle, s, monLot, r, pourquoi));
        });
    }

    private static NativeImage[] lire(Minecraft mc, Identifier image, Rangement rangement) throws Exception {
        Identifier fichier = image.withPath(p -> "textures/" + p + ".png");
        Resource r = mc.getResourceManager().getResource(fichier).orElseThrow(() -> new java.io.IOException("image absente du pack"));
        byte[] png;
        try (InputStream in = r.open()) {
            png = in.readNBytes(PNG_MAX + 1);
        }
        if (png.length > PNG_MAX) throw new java.io.IOException("image de plus de " + (PNG_MAX >> 20) + " Mo");
        try (NativeImage pleine = NativeImage.read(png)) {
            int l = pleine.getWidth(), h = pleine.getHeight();
            if (l > COTE_MAX || h > COTE_MAX || h < rangement.images) {
                throw new java.io.IOException("image de " + l + " × " + h + " pour " + rangement.images + " image(s), " + COTE_MAX + " au plus");
            }
            return reduire(rangement.ranger(pleine.getPixelsABGR(), l, h), rangement.largeur, rangement.hauteur * rangement.images);
        }
    }

    private static void recevoir(Cle cle, Suivi s, int sonLot, NativeImage[] images, String souci) {
        if (sonLot != lot || SUIVIS.get(cle) != s) {   // le pack a changé, ou plus personne ne l'attend
            fermer(images);
            return;
        }
        if (images == null) {
            s.perdue = true;
            LOG.warn("Texture {} illisible : {}", cle.image, souci);
            return;
        }
        s.images = images;
        for (NativeImage i : images) s.poids += 4L * i.getWidth() * i.getHeight();
        s.texture = new Libre("reborn " + cle.image, images[0].getWidth(), images[0].getHeight(), images.length);
        octets += s.poids;
    }

    private static void fermer(NativeImage[] images) {
        if (images != null) for (NativeImage i : images) i.close();
    }

    /** À chaque tick : avance les envois, puis oublie ce qui ne sert plus. */
    static void tick() {
        long t = System.currentTimeMillis();
        maintenant += Math.clamp(t - dernierTick, 0, TICK_MAX);
        dernierTick = t;
        if (SUIVIS.isEmpty()) return;
        int reste = ENVOI;
        for (Suivi s : SUIVIS.values()) {
            while (reste > 0 && s.images != null) reste -= envoyer(s, reste);
        }
        long delai = octets > MEMOIRE ? OUBLI_PRESSE : OUBLI;
        for (Iterator<Suivi> i = SUIVIS.values().iterator(); i.hasNext(); ) {
            Suivi s = i.next();
            if (s.perdue || s.texture == null || maintenant - s.vu < delai) continue;   // un échec reste noté : pas de relecture en boucle
            oublier(s);
            i.remove();
        }
    }

    private static int envoyer(Suivi s, int budget) {
        NativeImage image = s.images[s.niveau];
        int l = image.getWidth(), h = image.getHeight(), lignes = Math.clamp(budget / (4 * l), 1, h - s.ligne);
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(s.texture.getTexture(),
            MemoryUtil.memByteBuffer(image.getPointer() + 4L * l * s.ligne, 4 * l * lignes), s.niveau, 0, 0, s.ligne, l, lignes);
        s.ligne += lignes;
        if (s.ligne == h) {
            s.ligne = 0;
            if (++s.niveau == s.images.length) {
                fermer(s.images);
                s.images = null;
                Minecraft.getInstance().getTextureManager().register(s.carte, s.texture);
                s.prete = new Prete(s);
            }
        }
        return 4 * l * lignes;
    }

    private static void oublier(Suivi s) {
        octets -= s.poids;
        fermer(s.images);
        s.images = null;
        if (s.prete != null) Minecraft.getInstance().getTextureManager().release(s.carte);
        else if (s.texture != null) s.texture.close();
        s.prete = null;
    }

    /** Le pack change : tout est relu à la prochaine vue. */
    static void vider() {
        lot++;
        SUIVIS.values().forEach(TexturesModele::oublier);
        SUIVIS.clear();
        octets = 0;
    }

    static long octets() { return octets; }

    static int enMemoire() { return (int) SUIVIS.values().stream().filter(s -> s.prete != null).count(); }

    static boolean enAttente() { return SUIVIS.values().stream().anyMatch(s -> s.prete == null && !s.perdue); }

    /* ================================================================ réductions */

    /**
     * L'image et ses réductions. Les textures n'ont que des points pleins ou vides : on le garde (un point réduit est plein s'il
     * en couvre au moins deux sur quatre), et un point vide prend la couleur de ses voisins pour ne pas noircir les bords.
     */
    private static NativeImage[] reduire(int[] points, int l, int h) {
        NativeImage[] r = new NativeImage[NIVEAUX + 1];
        border(points, l, h);
        for (int i = 0; i <= NIVEAUX; i++) {
            if (i > 0) points = moitie(points, l >> i - 1, h >> i - 1);
            r[i] = new NativeImage(l >> i, h >> i, false);
            MemoryUtil.memIntBuffer(r[i].getPointer(), points.length).put(0, points);
        }
        return r;
    }

    private static void border(int[] p, int l, int h) {
        for (int y = 0, i = 0; y < h; y++) {
            for (int x = 0; x < l; x++, i++) {
                if (p[i] >>> 24 != 0) continue;
                int voisin = x > 0 && p[i - 1] >>> 24 != 0 ? p[i - 1] : x < l - 1 && p[i + 1] >>> 24 != 0 ? p[i + 1]
                    : y > 0 && p[i - l] >>> 24 != 0 ? p[i - l] : y < h - 1 && p[i + l] >>> 24 != 0 ? p[i + l] : 0;
                p[i] = voisin & 0xFFFFFF;
            }
        }
    }

    static int[] moitie(int[] p, int l, int h) {
        int[] r = new int[(l / 2) * (h / 2)];
        for (int y = 0, i = 0; y < h / 2; y++) {
            for (int x = 0; x < l / 2; x++, i++) {
                int k = 2 * y * l + 2 * x;
                r[i] = melange(p[k], p[k + 1], p[k + l], p[k + l + 1]);
            }
        }
        return r;
    }

    private static int melange(int a, int b, int c, int d) {
        int pleins = (a >>> 24 > 127 ? 1 : 0) + (b >>> 24 > 127 ? 1 : 0) + (c >>> 24 > 127 ? 1 : 0) + (d >>> 24 > 127 ? 1 : 0);
        int r = 0;
        for (int dec = 0; dec < 24; dec += 8) {
            float somme = 0;
            int n = 0;
            for (int i = 0; i < 4; i++) {
                int v = i == 0 ? a : i == 1 ? b : i == 2 ? c : d;
                if (pleins > 0 && v >>> 24 <= 127) continue;
                int canal = v >> dec & 255;
                somme += canal * canal;   // la lumière s'additionne au carré, pas la valeur écrite
                n++;
            }
            r |= Math.round((float) Math.sqrt(somme / n)) << dec;
        }
        return pleins >= 2 ? r | 0xFF000000 : r;
    }
}

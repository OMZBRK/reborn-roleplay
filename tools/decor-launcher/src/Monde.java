import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * Le monde en mémoire : sections de 16×16×16 chargées depuis les fichiers de région (lecture seule).
 * Les sections vides ou d'une seule matière ne coûtent rien ; les sections enfouies sont remplacées par de la pierre.
 */
final class Monde {
    /** Choix des chunks à charger. */
    interface Filtre { boolean garder(int chunkX, int chunkZ); }

    static final class Section {
        int[] palette;
        byte[] petit;   // indices si palette ≤ 256
        short[] grand;  // sinon
        int unique = -1; // état unique si la section est uniforme
        long occupe;    // 1 bit par cube de 4×4×4 non vide

        int etat(int i) {
            if (unique >= 0) return unique;
            return palette[petit != null ? petit[i] & 255 : grand[i] & 0xFFFF];
        }
    }

    // Emprise en sections
    int sx0, sz0, sy0, nx, nz, ny;
    Section[] sections;

    /** États de blocs : « nom[prop=valeur,…] » ; l'état 0 est l'air. */
    final List<String> etats = new ArrayList<>();
    private final Map<String, Integer> numeros = new HashMap<>();

    /** Biome de surface, une case pour 4×4 blocs. */
    short[] biomeSurface;
    final List<String> biomes = new ArrayList<>();

    int yMax = -999;

    /** Remplacement d'un bloc par un autre, partout ou dans une zone {x0,y0,z0,x1,y1,z1} (à la section près). */
    record Regle(String bloc, String par, double[] zone) {}
    final List<Regle> regles = new ArrayList<>();
    final java.util.Set<String> remplaces = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private String remplacer(String nom, int sx, int sy, int sz) {
        for (Regle r : regles) {
            if (!nom.equals("minecraft:" + r.bloc)) continue;
            double[] q = r.zone;
            int x = (sx + sx0) * 16, y = (sy + sy0) * 16, z = (sz + sz0) * 16;
            if (q != null && (x + 15 < q[0] || x > q[3] || y + 15 < q[1] || y > q[4] || z + 15 < q[2] || z > q[5])) continue;
            remplaces.add(r.bloc + " → " + r.par);
            return r.par;
        }
        return null;
    }

    Monde() { etats.add("air"); numeros.put("air", 0); }

    synchronized int numero(String e) {
        Integer n = numeros.get(e);
        if (n == null) { n = etats.size(); etats.add(e); numeros.put(e, n); }
        return n;
    }

    private synchronized int numeroBiome(String e) {
        int n = biomes.indexOf(e);
        if (n < 0) { n = biomes.size(); biomes.add(e); }
        return n;
    }

    void charger(Path region, Filtre filtre, int fils) throws Exception {
        List<int[]> regions = new ArrayList<>();
        int rx0 = 9999, rz0 = 9999, rx1 = -9999, rz1 = -9999;
        try (var flux = Files.list(region)) {
            for (Path f : (Iterable<Path>) flux::iterator) {
                String[] m = f.getFileName().toString().split("\\.");
                if (m.length != 4 || !m[0].equals("r") || !m[3].equals("mca")) continue;
                int rx = Integer.parseInt(m[1]), rz = Integer.parseInt(m[2]);
                boolean utile = false;
                for (int c = 0; c < 1024 && !utile; c++) utile = filtre.garder(rx * 32 + (c & 31), rz * 32 + (c >> 5));
                if (!utile) continue;
                regions.add(new int[] {rx, rz});
                rx0 = Math.min(rx0, rx); rz0 = Math.min(rz0, rz); rx1 = Math.max(rx1, rx); rz1 = Math.max(rz1, rz);
            }
        }
        sx0 = rx0 * 32; sz0 = rz0 * 32; sy0 = -4;
        nx = (rx1 - rx0 + 1) * 32; nz = (rz1 - rz0 + 1) * 32; ny = 24;
        sections = new Section[nx * nz * ny];
        biomeSurface = new short[(nx * 4) * (nz * 4)];
        ExecutorService ex = Executors.newFixedThreadPool(Math.min(4, fils));
        List<Future<?>> taches = new ArrayList<>();
        for (int[] r : regions) taches.add(ex.submit(() -> { chargerRegion(region, r[0], r[1], filtre); return null; }));
        for (Future<?> t : taches) t.get();
        ex.shutdown();
        for (int y = 0; y < ny; y++) for (int k = y * nz * nx; k < (y + 1) * nz * nx; k++) if (sections[k] != null) { yMax = (y + sy0) * 16 + 16; break; }
    }

    private void chargerRegion(Path dossier, int rx, int rz, Filtre filtre) throws IOException {
        byte[] brut = Files.readAllBytes(dossier.resolve("r." + rx + "." + rz + ".mca"));
        if (brut.length < 8192) return;
        int[] basColonne = new int[1024]; // plus basse surface de chaque chunk
        Arrays.fill(basColonne, -999);
        for (int c = 0; c < 1024; c++) {
            int cx = rx * 32 + (c & 31), cz = rz * 32 + (c >> 5);
            if (!filtre.garder(cx, cz)) continue;
            int o = ((brut[c * 4] & 255) << 16 | (brut[c * 4 + 1] & 255) << 8 | (brut[c * 4 + 2] & 255)) * 4096;
            if (o == 0 || o + 5 > brut.length) continue;
            int n = (brut[o] & 255) << 24 | (brut[o + 1] & 255) << 16 | (brut[o + 2] & 255) << 8 | (brut[o + 3] & 255);
            int mode = brut[o + 4];
            InputStream in = new ByteArrayInputStream(brut, o + 5, n - 1);
            byte[] donnees;
            if (mode == 2) donnees = new InflaterInputStream(in).readAllBytes();
            else if (mode == 1) donnees = new GZIPInputStream(in).readAllBytes();
            else if (mode == 3) donnees = in.readAllBytes();
            else { System.err.println("chunk " + cx + "," + cz + " : compression " + mode + " non lue"); continue; }
            basColonne[c] = chargerChunk(Nbt.racine(donnees), cx - sx0, cz - sz0);
        }
        // Sections enfouies (sous la surface la plus basse des chunks voisins) → pierre
        int pierre = numero("minecraft:stone");
        for (int c = 0; c < 1024; c++) {
            int x = c & 31, z = c >> 5;
            if (x == 0 || z == 0 || x == 31 || z == 31 || basColonne[c] == -999) continue;
            int bas = 9999;
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) bas = Math.min(bas, basColonne[(z + dz) * 32 + x + dx]);
            for (int y = 0; y < ny; y++) {
                if ((y + sy0) * 16 + 16 >= bas - 3) break;
                Section s = new Section(); s.unique = pierre; s.occupe = -1L;
                sections[(y * nz + rz * 32 + z - sz0) * nx + rx * 32 + x - sx0] = s;
            }
        }
    }

    private int chargerChunk(Map<String, Object> racine, int x, int z) {
        List<Object> liste = Json.liste(racine.get("sections"));
        if (liste == null) return -999;
        Section[] col = new Section[ny];
        short[][] biomeCol = new short[ny][];
        for (Object o : liste) {
            Map<String, Object> s = Json.objet(o);
            int y = ((Integer) s.get("Y")) - sy0;
            if (y < 0 || y >= ny) continue;
            Map<String, Object> bl = Json.objet(s.get("block_states"));
            if (bl != null) col[y] = section(bl, x, y, z);
            Map<String, Object> bi = Json.objet(s.get("biomes"));
            if (bi != null) {
                List<Object> pal = Json.liste(bi.get("palette"));
                short[] r = new short[64];
                long[] d = (long[]) bi.get("data");
                int bits = d == null ? 0 : Math.max(1, 32 - Integer.numberOfLeadingZeros(pal.size() - 1));
                for (int i = 0; i < 64; i++) {
                    int k = d == null ? 0 : (int) (d[i / (64 / bits)] >>> ((i % (64 / bits)) * bits)) & ((1 << bits) - 1);
                    r[i] = (short) numeroBiome((String) pal.get(k));
                }
                biomeCol[y] = r;
            }
        }
        for (int y = 0; y < ny; y++) sections[(y * nz + z) * nx + x] = col[y];
        int bas = 9999;
        for (int cz = 0; cz < 16; cz++) for (int cx = 0; cx < 16; cx++) {
            int h = -64;
            boucle:
            for (int y = ny - 1; y >= 0; y--) {
                if (col[y] == null) continue;
                for (int k = 15; k >= 0; k--) if (col[y].etat(k << 8 | cz << 4 | cx) != 0) { h = (y + sy0) * 16 + k; break boucle; }
            }
            bas = Math.min(bas, h);
            if ((cx & 3) == 0 && (cz & 3) == 0) {
                int y = (h >> 4) - sy0;
                if (biomeCol[y] != null)
                    biomeSurface[(z * 4 + (cz >> 2)) * nx * 4 + x * 4 + (cx >> 2)] = biomeCol[y][((h & 15) >> 2) << 4 | (cz >> 2) << 2 | cx >> 2];
            }
        }
        return bas;
    }

    private Section section(Map<String, Object> bl, int sx, int sy, int sz) {
        List<Object> pal = Json.liste(bl.get("palette"));
        int[] p = new int[pal.size()];
        for (int k = 0; k < p.length; k++) {
            Map<String, Object> e = Json.objet(pal.get(k));
            String nom = (String) e.get("Name");
            if (nom.equals("minecraft:air") || nom.equals("minecraft:cave_air") || nom.equals("minecraft:void_air")
                || nom.equals("minecraft:barrier") || nom.equals("minecraft:light") || nom.equals("minecraft:structure_void")) { p[k] = 0; continue; }
            String autre = regles.isEmpty() ? null : remplacer(nom, sx, sy, sz);
            if (autre != null) { p[k] = autre.equals("air") ? 0 : numero("minecraft:" + autre); continue; }
            Map<String, Object> props = Json.objet(e.get("Properties"));
            if (props != null && !props.isEmpty()) {
                StringBuilder sb = new StringBuilder(nom).append('[');
                boolean un = true;
                for (var pr : new TreeMap<>(props).entrySet()) {
                    if (!un) sb.append(',');
                    un = false;
                    sb.append(pr.getKey()).append('=').append(pr.getValue());
                }
                nom = sb.append(']').toString();
            }
            p[k] = numero(nom);
        }
        long[] d = (long[]) bl.get("data");
        Section s = new Section();
        if (d == null || p.length == 1) {
            if (p[0] == 0) return null;
            s.unique = p[0]; s.occupe = -1L;
            return s;
        }
        int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(p.length - 1));
        int par = 64 / bits, masque = (1 << bits) - 1;
        s.palette = p;
        if (p.length <= 256) s.petit = new byte[4096]; else s.grand = new short[4096];
        long occ = 0;
        int premier = -1;
        boolean uniforme = true;
        for (int i = 0; i < 4096; i++) {
            int k = (int) (d[i / par] >>> ((i % par) * bits)) & masque;
            if (s.petit != null) s.petit[i] = (byte) k; else s.grand[i] = (short) k;
            if (premier < 0) premier = p[k]; else if (p[k] != premier) uniforme = false;
            if (p[k] != 0) occ |= 1L << (((i >> 10) & 3) << 4 | ((i >> 6) & 3) << 2 | ((i >> 2) & 3));
        }
        if (occ == 0) return null;
        if (uniforme) { s.unique = premier; s.palette = null; s.petit = null; s.grand = null; }
        s.occupe = occ;
        return s;
    }

    /** État du bloc aux coordonnées du monde (0 hors du monde chargé). */
    int etat(int x, int y, int z) {
        int cx = (x >> 4) - sx0, cy = (y >> 4) - sy0, cz = (z >> 4) - sz0;
        if (cx < 0 || cy < 0 || cz < 0 || cx >= nx || cy >= ny || cz >= nz) return 0;
        Section s = sections[(cy * nz + cz) * nx + cx];
        return s == null ? 0 : s.etat((y & 15) << 8 | (z & 15) << 4 | (x & 15));
    }

    /** Blocs posés pour l'éclairage de nuit (fenêtres, lanternes) : jamais écrits dans la map, seulement en mémoire. */
    final java.util.Set<Long> poses = new java.util.HashSet<>();

    static long cle(int x, int y, int z) { return (long) (x + 100000) << 40 | (long) (z + 100000) << 12 | (y + 64); }

    /** Pose un bloc dans l'air. */
    boolean poser(int x, int y, int z, String etat) {
        int cx = (x >> 4) - sx0, cy = (y >> 4) - sy0, cz = (z >> 4) - sz0;
        if (cx < 0 || cy < 0 || cz < 0 || cx >= nx || cy >= ny || cz >= nz || etat(x, y, z) != 0) return false;
        int k = (cy * nz + cz) * nx + cx, i = (y & 15) << 8 | (z & 15) << 4 | (x & 15), n = numero(etat);
        Section v = sections[k], s = new Section();
        s.palette = v == null ? new int[] {0, n} : Arrays.copyOf(v.palette, v.palette.length + 1);
        s.palette[s.palette.length - 1] = n;
        s.grand = new short[4096];
        if (v != null) for (int j = 0; j < 4096; j++) s.grand[j] = (short) (v.petit != null ? v.petit[j] & 255 : v.grand[j]);
        s.grand[i] = (short) (s.palette.length - 1);
        s.occupe = (v == null ? 0 : v.occupe) | 1L << (((i >> 10) & 3) << 4 | ((i >> 6) & 3) << 2 | ((i >> 2) & 3));
        sections[k] = s;
        yMax = Math.max(yMax, (cy + sy0) * 16 + 16);
        poses.add(cle(x, y, z));
        return true;
    }

    int hauteur(int x, int z) {
        for (int y = yMax; y > -64; y--) if (etat(x, y, z) != 0) return y;
        return -64;
    }
}

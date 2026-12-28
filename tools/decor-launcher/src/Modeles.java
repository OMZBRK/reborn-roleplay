import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/**
 * Modèles de blocs lus dans le jar du client au moment du rendu (blockstates + models + textures).
 * Chaque état devient une liste de variantes ; une variante est une liste de faces planes texturées.
 */
final class Modeles {
    static final int VIDE = 0, CUBE = 1, FACES = 2, EAU = 3;

    /** Une face : parallélogramme p0 + s·a + t·b, avec sa texture. */
    static final class Face {
        float px, py, pz, ax, ay, az, bx, by, bz; // coin et côtés
        float nx, ny, nz, d;                      // plan
        float sx, sy, sz, s0, tx, ty, tz, t0;     // s = sx·x + sy·y + sz·z + s0
        float u0, v0, us, vs, ut, vt;             // uv = uv0 + s·(us,vs) + t·(ut,vt)
        Texture tex;
        int teinte = -1;  // tintindex
        int cote = -1;    // 0..5 si la face est collée au bord du cube (bas, haut, nord, sud, ouest, est)
        float emission;
    }

    /** Force visible de certains blocs lumineux (1 par défaut), réglée dans vues.json. */
    final Map<String, Double> eclats = new HashMap<>();

    static final class Etat {
        float eclat = 1;
        int genre;
        Face[][] variantes;   // FACES : toutes les faces ; CUBE : 6 côtés × calques via « cotes »
        Face[][][] cotes;     // CUBE : [variante][côté][calques, du dessus vers le dessous]
        float[] poids;
        int teinte;           // 0 aucune, 1 herbe, 2 feuillage, 3 eau, 4 couleur fixe
        float[] couleurFixe;
        boolean feuillage;    // laisse passer un peu de lumière
        boolean decale;       // petite plante posée avec un léger décalage
        float lumiere;        // 0..15
        float[] couleurLumiere;
        float hauteurEau;
        boolean opaque;
    }

    private final ZipFile jar;
    private final Path pack; // pack de ressources facultatif (dossier « assets »)
    private final Map<String, Texture> textures = new HashMap<>();
    private final Map<String, Map<String, Object>> modeles = new HashMap<>();
    final TreeSet<String> manquants = new TreeSet<>();
    /** Couleurs de lumière par bloc (nom sans « minecraft: »). */
    static final Map<String, float[]> LUMIERES = new LinkedHashMap<>();
    static {
        float[] chaud = {1f, 0.56f, 0.22f}, doux = {1f, 0.66f, 0.34f}, froid = {0.62f, 0.86f, 1f};
        for (String n : new String[] {"lantern", "torch", "wall_torch", "campfire", "jack_o_lantern", "fire"}) LUMIERES.put(n, chaud);
        for (String n : new String[] {"shroomlight", "glowstone", "redstone_lamp", "ochre_froglight", "candle", "white_candle"}) LUMIERES.put(n, doux);
        for (String n : new String[] {"sea_lantern", "end_rod", "soul_lantern", "beacon"}) LUMIERES.put(n, froid);
    }

    Modeles(Path jar, Path pack) throws IOException {
        this.jar = new ZipFile(jar.toFile());
        this.pack = pack;
    }

    private byte[] lire(String chemin) throws IOException {
        if (pack != null) {
            Path p = pack.resolve(chemin);
            if (Files.isRegularFile(p)) return Files.readAllBytes(p);
        }
        var e = jar.getEntry(chemin);
        if (e == null) return null;
        try (var in = jar.getInputStream(e)) { return in.readAllBytes(); }
    }

    private static String[] ident(String s) {
        int i = s.indexOf(':');
        return i < 0 ? new String[] {"minecraft", s} : new String[] {s.substring(0, i), s.substring(i + 1)};
    }

    Texture texture(String nom) throws IOException {
        String[] n = ident(nom);
        String cle = n[0] + ":" + n[1];
        Texture t = textures.get(cle);
        if (t == null) {
            byte[] o = lire("assets/" + n[0] + "/textures/" + n[1] + ".png");
            BufferedImage img = o == null ? null : ImageIO.read(new java.io.ByteArrayInputStream(o));
            if (img == null) {
                manquants.add("texture " + cle);
                img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) img.setRGB(x, y, 0xFF7A746C);
            }
            t = new Texture(cle, img);
            textures.put(cle, t);
        }
        return t;
    }

    BufferedImage image(String chemin) throws IOException {
        byte[] o = lire(chemin);
        return o == null ? null : ImageIO.read(new java.io.ByteArrayInputStream(o));
    }

    /** Modèle avec ses parents fusionnés. */
    private Map<String, Object> modele(String nom) throws IOException {
        String[] n = ident(nom);
        String cle = n[0] + ":" + n[1];
        Map<String, Object> m = modeles.get(cle);
        if (m != null) return m;
        byte[] o = lire("assets/" + n[0] + "/models/" + n[1] + ".json");
        m = new HashMap<>();
        if (o == null) manquants.add("modèle " + cle);
        else {
            Map<String, Object> j = Json.objet(Json.lire(new String(o, StandardCharsets.UTF_8)));
            Map<String, Object> tex = new HashMap<>();
            if (j.get("parent") instanceof String p && !p.startsWith("builtin/")) {
                Map<String, Object> pm = modele(p);
                if (pm.get("elements") != null) m.put("elements", pm.get("elements"));
                tex.putAll(Json.objet(pm.get("textures")));
            }
            if (j.get("textures") != null) for (var e : Json.objet(j.get("textures")).entrySet()) {
                Object v = e.getValue();
                if (v instanceof Map) v = Json.objet(v).get("sprite");
                tex.put(e.getKey(), v);
            }
            if (j.get("elements") != null) m.put("elements", j.get("elements"));
            m.put("textures", tex);
        }
        m.putIfAbsent("textures", new HashMap<String, Object>());
        modeles.put(cle, m);
        return m;
    }

    private static final String[] COTES = {"down", "up", "north", "south", "west", "east"};
    /** Coins de chaque face, dans l'ordre du jeu : indices {x,y,z} avec 0 = min et 1 = max. */
    private static final int[][][] COINS = {
        {{0, 0, 1}, {0, 0, 0}, {1, 0, 0}, {1, 0, 1}},
        {{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}},
        {{1, 1, 0}, {1, 0, 0}, {0, 0, 0}, {0, 1, 0}},
        {{0, 1, 1}, {0, 0, 1}, {1, 0, 1}, {1, 1, 1}},
        {{0, 1, 0}, {0, 0, 0}, {0, 0, 1}, {0, 1, 1}},
        {{1, 1, 1}, {1, 0, 1}, {1, 0, 0}, {1, 1, 0}},
    };

    private static double[] uvDefaut(int cote, double[] f, double[] t) {
        switch (cote) {
            case 0: return new double[] {f[0], 16 - t[2], t[0], 16 - f[2]};
            case 1: return new double[] {f[0], f[2], t[0], t[2]};
            case 2: return new double[] {16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]};
            case 3: return new double[] {f[0], 16 - t[1], t[0], 16 - f[1]};
            case 4: return new double[] {f[2], 16 - t[1], t[2], 16 - f[1]};
            default: return new double[] {16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]};
        }
    }

    private static double[] tourner(double[] p, char axe, double degres) {
        double r = Math.toRadians(degres), c = Math.cos(r), s = Math.sin(r);
        double x = p[0], y = p[1], z = p[2];
        return switch (axe) {
            case 'x' -> new double[] {x, y * c - z * s, y * s + z * c};
            case 'y' -> new double[] {x * c + z * s, y, -x * s + z * c};
            default -> new double[] {x * c - y * s, x * s + y * c, z};
        };
    }

    /** Ajoute les faces d'un modèle posé avec les rotations du blockstate. */
    private void cuire(Map<String, Object> pose, List<Face> sortie) throws IOException {
        Map<String, Object> m = modele((String) pose.get("model"));
        int rx = (int) Json.nombre(pose.get("x"), 0), ry = (int) Json.nombre(pose.get("y"), 0), rz = (int) Json.nombre(pose.get("z"), 0);
        boolean verrou = Boolean.TRUE.equals(pose.get("uvlock"));
        if (m.get("elements") == null) return;
        Map<String, Object> tex = Json.objet(m.get("textures"));
        for (Object oe : Json.liste(m.get("elements"))) {
            Map<String, Object> e = Json.objet(oe);
            double[] f = Json.nombres(e.get("from")), t = Json.nombres(e.get("to"));
            Map<String, Object> rot = e.get("rotation") == null ? null : Json.objet(e.get("rotation"));
            for (var fe : Json.objet(e.get("faces")).entrySet()) {
                int cote = -1;
                for (int k = 0; k < 6; k++) if (COTES[k].equals(fe.getKey())) cote = k;
                if (cote < 0) continue;
                Map<String, Object> fj = Json.objet(fe.getValue());
                String ref = (String) fj.get("texture");
                for (int k = 0; k < 20 && ref != null && ref.startsWith("#"); k++) ref = (String) tex.get(ref.substring(1));
                double[] uv = fj.get("uv") != null ? Json.nombres(fj.get("uv")) : uvDefaut(cote, f, t);
                int ur = ((int) Json.nombre(fj.get("rotation"), 0) / 90) & 3;
                double[][] p = new double[4][];
                double[][] c = new double[4][];
                for (int v = 0; v < 4; v++) {
                    int[] co = COINS[cote][v];
                    double[] q = {co[0] == 0 ? f[0] : t[0], co[1] == 0 ? f[1] : t[1], co[2] == 0 ? f[2] : t[2]};
                    if (rot != null) q = rotationElement(q, rot);
                    for (int a = 0; a < 3; a++) q[a] = q[a] / 16 - 0.5;
                    q = tourner(q, 'z', -rz);
                    q = tourner(q, 'x', -rx);
                    q = tourner(q, 'y', -ry);
                    for (int a = 0; a < 3; a++) q[a] += 0.5;
                    p[v] = q;
                    int k = (v + ur) & 3;
                    c[v] = new double[] {k == 0 || k == 1 ? uv[0] : uv[2], k == 0 || k == 3 ? uv[1] : uv[3]};
                }
                double[] A = {p[3][0] - p[0][0], p[3][1] - p[0][1], p[3][2] - p[0][2]};
                double[] B = {p[1][0] - p[0][0], p[1][1] - p[0][1], p[1][2] - p[0][2]};
                double[] N = {B[1] * A[2] - B[2] * A[1], B[2] * A[0] - B[0] * A[2], B[0] * A[1] - B[1] * A[0]};
                double l = Math.sqrt(N[0] * N[0] + N[1] * N[1] + N[2] * N[2]);
                if (l < 1e-9) continue;
                for (int a = 0; a < 3; a++) N[a] /= l;
                int bord = -1;
                boolean droit = true;
                for (int a = 0; a < 3; a++) if (Math.abs(N[a]) > 0.999) {
                    int s = N[a] > 0 ? 1 : 0;
                    bord = a == 0 ? 4 + s : a == 1 ? s : 2 + s;
                    if (verrou && rot == null) {
                        // textures alignées sur le monde : on refait les coordonnées d'après la position finale
                        for (int v = 0; v < 4; v++) c[v] = uvMonde(bord, p[v]);
                    }
                    if (Math.abs(p[0][a] - s) > 1e-4) bord = -1;
                    droit = true;
                }
                Face g = new Face();
                g.px = (float) p[0][0]; g.py = (float) p[0][1]; g.pz = (float) p[0][2];
                g.ax = (float) A[0]; g.ay = (float) A[1]; g.az = (float) A[2];
                g.bx = (float) B[0]; g.by = (float) B[1]; g.bz = (float) B[2];
                g.nx = (float) N[0]; g.ny = (float) N[1]; g.nz = (float) N[2];
                g.d = (float) (N[0] * p[0][0] + N[1] * p[0][1] + N[2] * p[0][2]);
                double a2 = A[0] * A[0] + A[1] * A[1] + A[2] * A[2], b2 = B[0] * B[0] + B[1] * B[1] + B[2] * B[2];
                g.sx = (float) (A[0] / a2); g.sy = (float) (A[1] / a2); g.sz = (float) (A[2] / a2);
                g.s0 = (float) (-(A[0] * p[0][0] + A[1] * p[0][1] + A[2] * p[0][2]) / a2);
                g.tx = (float) (B[0] / b2); g.ty = (float) (B[1] / b2); g.tz = (float) (B[2] / b2);
                g.t0 = (float) (-(B[0] * p[0][0] + B[1] * p[0][1] + B[2] * p[0][2]) / b2);
                g.u0 = (float) (c[0][0] / 16); g.v0 = (float) (c[0][1] / 16);
                g.us = (float) ((c[3][0] - c[0][0]) / 16); g.vs = (float) ((c[3][1] - c[0][1]) / 16);
                g.ut = (float) ((c[1][0] - c[0][0]) / 16); g.vt = (float) ((c[1][1] - c[0][1]) / 16);
                g.tex = texture(ref == null ? "block/stone" : ref);
                g.teinte = (int) Json.nombre(fj.get("tintindex"), -1);
                g.cote = droit ? bord : -1;
                g.emission = (float) Json.nombre(e.get("light_emission"), 0);
                sortie.add(g);
            }
        }
    }

    private static double[] uvMonde(int cote, double[] p) {
        double x = p[0] * 16, y = p[1] * 16, z = p[2] * 16;
        return switch (cote) {
            case 0 -> new double[] {x, 16 - z};
            case 1 -> new double[] {x, z};
            case 2 -> new double[] {16 - x, 16 - y};
            case 3 -> new double[] {x, 16 - y};
            case 4 -> new double[] {z, 16 - y};
            default -> new double[] {16 - z, 16 - y};
        };
    }

    private static double[] rotationElement(double[] q, Map<String, Object> rot) {
        double[] o = rot.get("origin") == null ? new double[] {8, 8, 8} : Json.nombres(rot.get("origin"));
        double[] r = {q[0] - o[0], q[1] - o[1], q[2] - o[2]};
        if (rot.get("axis") != null) {
            char axe = ((String) rot.get("axis")).charAt(0);
            double angle = Json.nombre(rot.get("angle"), 0);
            if (Boolean.TRUE.equals(rot.get("rescale"))) {
                double k = 1 / Math.cos(Math.toRadians(Math.abs(angle)));
                for (int a = 0; a < 3; a++) if (a != axe - 'x') r[a] *= k;
            }
            r = tourner(r, axe, angle);
        } else {
            for (char axe : new char[] {'x', 'y', 'z'}) r = tourner(r, axe, Json.nombre(rot.get(String.valueOf(axe)), 0));
        }
        return new double[] {r[0] + o[0], r[1] + o[1], r[2] + o[2]};
    }

    private static boolean convient(Map<String, Object> quand, Map<String, String> props) {
        if (quand.get("OR") != null) {
            for (Object o : Json.liste(quand.get("OR"))) if (convient(Json.objet(o), props)) return true;
            return false;
        }
        if (quand.get("AND") != null) {
            for (Object o : Json.liste(quand.get("AND"))) if (!convient(Json.objet(o), props)) return false;
            return true;
        }
        for (var e : quand.entrySet()) {
            String v = props.get(e.getKey());
            boolean ok = false;
            for (String c : String.valueOf(e.getValue()).split("\\|")) if (c.equals(v)) ok = true;
            if (!ok) return false;
        }
        return true;
    }

    private static List<Object> commeListe(Object o) { return o instanceof List ? Json.liste(o) : List.of(o); }

    /** Construit l'état « minecraft:nom[prop=valeur,…] ». */
    Etat etat(String cle) throws IOException {
        Etat r = new Etat();
        if (cle.equals("air")) return r;
        int c = cle.indexOf('[');
        String nom = c < 0 ? cle : cle.substring(0, c);
        Map<String, String> props = new HashMap<>();
        if (c >= 0) for (String kv : cle.substring(c + 1, cle.length() - 1).split(",")) {
            int k = kv.indexOf('=');
            props.put(kv.substring(0, k), kv.substring(k + 1));
        }
        String court = ident(nom)[1];
        if (court.equals("water") || court.equals("bubble_column") || court.equals("kelp") || court.equals("kelp_plant")
            || court.equals("seagrass") || court.equals("tall_seagrass")) {
            r.genre = EAU; r.teinte = 3;
            int niveau = court.equals("water") ? Integer.parseInt(props.getOrDefault("level", "0")) : 0;
            r.hauteurEau = niveau == 0 || niveau >= 8 ? 8f / 9 : (8 - niveau) / 9f;
            return r;
        }
        r.teinte = teinte(court, r);
        r.eclat = eclats.getOrDefault(court, 1.0).floatValue();
        r.feuillage = court.endsWith("leaves") || court.endsWith("grass") && !court.equals("grass_block") || court.endsWith("fern") || court.equals("vine") || court.endsWith("sapling");
        r.decale = court.endsWith("_grass") || court.endsWith("fern") || court.equals("poppy") || court.equals("dandelion") || court.endsWith("tulip") || court.equals("allium");
        r.couleurLumiere = LUMIERES.get(court);
        if (r.couleurLumiere != null && !"false".equals(props.get("lit"))) r.lumiere = court.equals("redstone_lamp") && !"true".equals(props.get("lit")) ? 0 : court.equals("torch") || court.equals("wall_torch") || court.equals("end_rod") ? 14 : 15;

        List<List<Map<String, Object>>> variantes = new ArrayList<>(); // chaque variante = plusieurs modèles
        List<Float> poids = new ArrayList<>();
        String[] id = ident(nom);
        byte[] o = lire("assets/" + id[0] + "/blockstates/" + id[1] + ".json");
        if (o == null) { manquants.add("bloc " + nom); return secours(r); }
        Map<String, Object> bs = Json.objet(Json.lire(new String(o, StandardCharsets.UTF_8)));
        if (bs.get("variants") != null) {
            Object choix = null;
            for (var e : Json.objet(bs.get("variants")).entrySet()) {
                boolean ok = true;
                if (!e.getKey().isEmpty()) for (String kv : e.getKey().split(",")) {
                    int k = kv.indexOf('=');
                    if (k > 0 && !kv.substring(k + 1).equals(props.get(kv.substring(0, k)))) { ok = false; break; }
                }
                if (ok) { choix = e.getValue(); break; }
            }
            if (choix == null) choix = Json.objet(bs.get("variants")).values().iterator().next();
            for (Object v : commeListe(choix)) {
                variantes.add(List.of(Json.objet(v)));
                poids.add((float) Json.nombre(Json.objet(v).get("weight"), 1));
            }
        } else if (bs.get("multipart") != null) {
            List<Map<String, Object>> tout = new ArrayList<>();
            for (Object p : Json.liste(bs.get("multipart"))) {
                Map<String, Object> part = Json.objet(p);
                if (part.get("when") == null || convient(Json.objet(part.get("when")), props)) tout.add(Json.objet(commeListe(part.get("apply")).get(0)));
            }
            variantes.add(tout);
            poids.add(1f);
        }
        r.variantes = new Face[variantes.size()][];
        r.poids = new float[variantes.size()];
        boolean cube = !variantes.isEmpty();
        for (int v = 0; v < r.variantes.length; v++) {
            List<Face> l = new ArrayList<>();
            for (Map<String, Object> pose : variantes.get(v)) cuire(pose, l);
            r.variantes[v] = l.toArray(new Face[0]);
            r.poids[v] = poids.get(v);
            if (l.isEmpty()) { manquants.add("forme " + court); return secours(r); }
            cube &= cubePlein(r.variantes[v]);
        }
        if (cube) {
            r.genre = CUBE; r.opaque = true;
            r.cotes = new Face[r.variantes.length][6][];
            for (int v = 0; v < r.variantes.length; v++) for (int k = 0; k < 6; k++) {
                List<Face> l = new ArrayList<>();
                for (Face f : r.variantes[v]) if (f.cote == k) l.add(0, f);
                r.cotes[v][k] = l.toArray(new Face[0]);
            }
        } else r.genre = FACES;
        return r;
    }

    /** Blocs sans modèle JSON (têtes, panneaux, lits, bannières…) : rien, ils sont petits et se liraient mal en cube. */
    private Etat secours(Etat r) { r.genre = VIDE; r.lumiere = 0; return r; }

    private static boolean cubePlein(Face[] faces) {
        int plein = 0;
        for (Face f : faces) {
            if (f.cote < 0) return false;
            double aire = Math.sqrt(f.ax * f.ax + f.ay * f.ay + f.az * f.az) * Math.sqrt(f.bx * f.bx + f.by * f.by + f.bz * f.bz);
            if (aire > 0.999 && f.tex.opaque) plein |= 1 << f.cote;
        }
        return plein == 63;
    }

    private static int teinte(String n, Etat r) {
        switch (n) {
            case "grass_block": case "short_grass": case "tall_grass": case "fern": case "large_fern": case "bush": case "sugar_cane": case "potted_fern": case "pink_petals": case "wildflowers": return 1;
            case "oak_leaves": case "jungle_leaves": case "acacia_leaves": case "dark_oak_leaves": case "mangrove_leaves": case "vine": return 2;
            case "birch_leaves": r.couleurFixe = hexa(0x80A755); return 4;
            case "spruce_leaves": r.couleurFixe = hexa(0x619961); return 4;
            case "lily_pad": r.couleurFixe = hexa(0x208030); return 4;
            case "leaf_litter": r.couleurFixe = hexa(0xA06A3A); return 4;
            default: return 0;
        }
    }

    static float[] hexa(int c) {
        return new float[] {Texture.lineaire(c >> 16 & 255), Texture.lineaire(c >> 8 & 255), Texture.lineaire(c & 255)};
    }

    /** Couleurs d'un biome : {herbe r,v,b, feuillage r,v,b, eau r,v,b}. */
    float[] biome(String nom) throws IOException {
        String[] id = ident(nom);
        byte[] o = lire("data/" + id[0] + "/worldgen/biome/" + id[1] + ".json");
        double t = 0.8, h = 0.4;
        Integer herbe = null, feuille = null, eau = 0x3F76E4;
        if (o != null) {
            Map<String, Object> j = Json.objet(Json.lire(new String(o, StandardCharsets.UTF_8)));
            t = Json.nombre(j.get("temperature"), 0.8); h = Json.nombre(j.get("downfall"), 0.4);
            Map<String, Object> e = Json.objet(j.get("effects"));
            if (e != null) {
                herbe = couleur(e.get("grass_color")); feuille = couleur(e.get("foliage_color"));
                Integer w = couleur(e.get("water_color"));
                if (w != null) eau = w;
            }
        } else manquants.add("biome " + nom);
        t = Math.max(0, Math.min(1, t)); h = Math.max(0, Math.min(1, h)) * t;
        int x = (int) ((1 - t) * 255), y = (int) ((1 - h) * 255);
        if (herbe == null) herbe = image("assets/minecraft/textures/colormap/grass.png").getRGB(x, y) & 0xFFFFFF;
        if (feuille == null) feuille = image("assets/minecraft/textures/colormap/foliage.png").getRGB(x, y) & 0xFFFFFF;
        float[] a = hexa(herbe), b = hexa(feuille), c = hexa(eau);
        return new float[] {a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2]};
    }

    private static Integer couleur(Object o) {
        if (o instanceof Double d) return d.intValue();
        if (o instanceof String s && s.startsWith("#")) return Integer.parseInt(s.substring(1), 16);
        return null;
    }
}

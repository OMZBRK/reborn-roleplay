import java.io.BufferedOutputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Point d'entrée : java Decor <vues.json> <vue> <sortie.brut> [--taille 640x400] [--essais 16] [--fils 8] [--lumiere nom] [--camera x,y,z,cx,cy,cz,champ].
 * Écrit l'image en lumière linéaire (« brut ») ; etalonner.py la développe ensuite en image finale.
 */
final class Decor {
    public static void main(String[] a) throws Exception {
        long debut = System.nanoTime();
        Map<String, Object> conf = Json.objet(Json.lire(Files.readString(Path.of(a[0]), StandardCharsets.UTF_8)));
        String nomVue = a[1];
        Path sortie = Path.of(a[2]);
        Map<String, String> opt = new HashMap<>();
        for (int i = 3; i + 1 < a.length; i += 2) opt.put(a[i].substring(2), a[i + 1]);
        Map<String, Object> vue = Json.objet(Json.objet(conf.get("vues")).get(nomVue));
        if (vue == null) throw new IllegalArgumentException("vue inconnue : " + nomVue);
        if (vue.get("comme") != null) { // même cadrage qu'une autre vue
            Map<String, Object> f = new LinkedHashMap<>(Json.objet(Json.objet(conf.get("vues")).get(vue.get("comme"))));
            f.putAll(vue);
            vue = f;
        }
        String lum = opt.getOrDefault("lumiere", (String) vue.get("lumiere"));
        Map<String, Object> lumiere = new LinkedHashMap<>(Json.objet(Json.objet(conf.get("lumieres")).get(lum)));
        if (vue.get("lumiere_plus") != null) lumiere.putAll(Json.objet(vue.get("lumiere_plus")));
        String[] t = opt.getOrDefault("taille", "640x400").split("x");
        int l = Integer.parseInt(t[0]), h = Integer.parseInt(t[1]), essais = Integer.parseInt(opt.getOrDefault("essais", "16")), fils = Integer.parseInt(opt.getOrDefault("fils", "8"));

        double[] pos = Json.nombres(vue.get("camera")), cible = Json.nombres(vue.get("cible"));
        double champ = Json.nombre(vue.get("champ"), 50);
        if (opt.get("camera") != null) {
            String[] c = opt.get("camera").split(",");
            for (int i = 0; i < 3; i++) { pos[i] = Double.parseDouble(c[i]); cible[i] = Double.parseDouble(c[i + 3]); }
            if (c.length > 6) champ = Double.parseDouble(c[6]);
        }
        double[] dec = vue.get("decentrement") == null ? new double[] {0, 0} : Json.nombres(vue.get("decentrement"));
        if (opt.get("decentrement") != null) { String[] c = opt.get("decentrement").split(","); dec = new double[] {Double.parseDouble(c[0]), Double.parseDouble(c[1])}; }
        Rendu.Camera cam = new Rendu.Camera(pos, cible, champ, l, h, dec[0], dec[1]);
        cam.ouverture = Json.nombre(vue.get("ouverture"), 0);
        cam.netteA = Json.nombre(vue.get("nettete"), 100);

        // Chunks utiles : le cône de vue élargi, plus un disque autour de la caméra (ou tout un rectangle en mode planche)
        double portee = Double.parseDouble(opt.getOrDefault("portee", String.valueOf(Json.nombre(vue.get("portee"), 3000))));
        double marge = Json.nombre(vue.get("marge"), 160), demi = Math.atan(cam.tanH * (1 + Math.abs(dec[0])) * 1.05), cap = Math.atan2(cam.avant[0], -cam.avant[2]);
        Monde m = new Monde();
        for (Object source : new Object[] {vue.get("remplacements"), conf.get("remplacements")}) {
            if (source == null) continue;
            for (Object o : Json.liste(source)) {
                Map<String, Object> q = Json.objet(o);
                m.regles.add(new Monde.Regle((String) q.get("bloc"), (String) q.get("par"), q.get("zone") == null ? null : Json.nombres(q.get("zone"))));
            }
        }
        double[] zone = opt.get("zone") == null ? null : java.util.Arrays.stream(opt.get("zone").split(",")).mapToDouble(Double::parseDouble).toArray();
        m.charger(chemin((String) conf.get("region")), (cx, cz) -> {
            if (zone != null) return cx * 16 + 15 >= zone[0] && cx * 16 <= zone[2] && cz * 16 + 15 >= zone[1] && cz * 16 <= zone[3];
            double x = cx * 16 + 8 - pos[0], z = cz * 16 + 8 - pos[2], d = Math.sqrt(x * x + z * z);
            if (d < marge) return true;
            if (d > portee) return false;
            double e = Math.abs(Math.IEEEremainder(Math.atan2(x, -z) - cap, 2 * Math.PI));
            return e < demi || e < Math.PI / 2 && Math.sin(Math.min(Math.PI / 2, e - demi)) * d < marge;
        }, fils);
        // Fenêtres et lanternes allumées de la vue de nuit
        if (vue.get("lampes") != null) for (Object o : Json.liste(vue.get("lampes"))) {
            Map<String, Object> q = Json.objet(o);
            String bloc = (String) q.get("bloc");
            if (bloc == null) continue;
            if (q.get("paroi") != null) { // {cx, cz, rayon mini, rayon maxi, angle mini, angle maxi, y0, y1}, angles depuis le nord, sens horaire
                double[] p = Json.nombres(q.get("paroi"));
                for (int y = (int) p[6]; y <= p[7]; y++) for (int z = (int) (p[1] - p[3]); z <= p[1] + p[3]; z++) for (int x = (int) (p[0] - p[3]); x <= p[0] + p[3]; x++) {
                    double ex = x + 0.5 - p[0], ez = z + 0.5 - p[1], d = Math.sqrt(ex * ex + ez * ez), an = (Math.toDegrees(Math.atan2(ex, -ez)) + 360) % 360;
                    if (d >= p[2] && d <= p[3] && an >= p[4] && an <= p[5]) m.poser(x, y, z, bloc);
                }
            } else for (double[] p : points(q)) m.poser((int) Math.floor(p[0]), (int) Math.floor(p[1]), (int) Math.floor(p[2]), bloc);
        }
        Object pack = conf.get("pack");
        Modeles mod = new Modeles(chemin((String) conf.get("jar")), pack == null ? null : Path.of((String) pack));
        if (conf.get("eclats") != null) for (var e : Json.objet(conf.get("eclats")).entrySet()) mod.eclats.put(e.getKey(), (Double) e.getValue());
        Scene sc = new Scene(m, mod, (int) Json.nombre(conf.get("sol_au_loin"), -30));
        m.etats.clear();
        System.gc();
        System.out.printf("monde chargé en %.1f s, mémoire %d Mo, %d états%n", (System.nanoTime() - debut) / 1e9,
            (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20, sc.etats.length);
        if (!mod.manquants.isEmpty()) System.out.println("sans modèle : " + mod.manquants);
        if (!m.remplaces.isEmpty()) System.out.println("remplacés : " + new java.util.TreeSet<>(m.remplaces));

        // Mode planche : plusieurs caméras d'un fichier « nom x y z cx cy cz champ [dx dy] », le monde n'est chargé qu'une fois
        if (opt.get("planche") != null) {
            for (String ligne : Files.readAllLines(Path.of(opt.get("planche")))) {
                String[] c = ligne.trim().split("\\s+");
                if (c.length < 8 || c[0].startsWith("#")) continue;
                double[] v = new double[c.length - 1];
                for (int i = 1; i < c.length; i++) v[i - 1] = Double.parseDouble(c[i]);
                Rendu.Camera k = new Rendu.Camera(new double[] {v[0], v[1], v[2]}, new double[] {v[3], v[4], v[5]}, v[6], l, h, v.length > 7 ? v[7] : 0, v.length > 8 ? v[8] : 0);
                System.out.println(c[0]);
                rendre(sc, lumiere, vue, k, essais, fils, sortie.resolveSibling(c[0] + ".brut"));
            }
            return;
        }
        rendre(sc, lumiere, vue, cam, essais, fils, sortie);
        if (vue.get("lieux") != null) lieux(Json.objet(vue.get("lieux")), sc, cam, cible, Path.of(sortie.toString().replaceAll("\\.brut$", "") + "_lieux.json"), l, h);
        System.out.printf("%s : %dx%d, %d rayons par pixel, %.0f s en tout%n", nomVue, l, h, essais, (System.nanoTime() - debut) / 1e9);
    }

    /** Points d'une lampe seule (« place ») ou d'une couronne (« cercle » : x, y, z, rayon). */
    /** Un chemin de vues.json : %NOM% vaut la variable d'environnement NOM. */
    private static Path chemin(String s) {
        return Path.of(java.util.regex.Pattern.compile("%(\\w+)%").matcher(s).replaceAll(m -> {
            String v = System.getenv(m.group(1));
            if (v == null) throw new IllegalArgumentException("variable d'environnement absente : " + m.group(1));
            return java.util.regex.Matcher.quoteReplacement(v);
        }));
    }

    private static java.util.List<double[]> points(Map<String, Object> q) {
        java.util.List<double[]> r = new java.util.ArrayList<>();
        if (q.get("place") != null) r.add(Json.nombres(q.get("place")));
        if (q.get("cercle") != null) {
            double[] p = Json.nombres(q.get("cercle"));
            int n = (int) Json.nombre(q.get("nombre"), 12);
            for (int i = 0; i < n; i++) {
                double an = 2 * Math.PI * (i + 0.5) / n;
                r.add(new double[] {Math.floor(p[0] + Math.cos(an) * p[3]) + 0.5, Math.floor(p[1]) + 0.5, Math.floor(p[2] + Math.sin(an) * p[3]) + 0.5});
            }
        }
        return r;
    }

    private static void rendre(Scene sc, Map<String, Object> lumiere, Map<String, Object> vue, Rendu.Camera cam, int essais, int fils, Path sortie) throws Exception {
        int l = cam.l, h = cam.h;
        Rendu r = new Rendu(sc, new Ciel(lumiere, cam.x, cam.z), cam, essais);
        r.exposition = Math.pow(2, Json.nombre(lumiere.get("exposition"), 0));
        r.brumeDensite = Json.nombre(lumiere.get("brume_densite"), 0) ;
        r.brumeHauteur = Json.nombre(lumiere.get("brume_hauteur"), 120);
        r.brumeBase = Json.nombre(lumiere.get("brume_base"), -20);
        r.brumeOmbre = Json.nombre(lumiere.get("brume_ombre"), 0);
        r.brumeOmbreBleu = Json.nombre(lumiere.get("brume_ombre_bleu"), 1);
        if (lumiere.get("brume_teinte") != null) { double[] q = Json.nombres(lumiere.get("brume_teinte")); for (int i = 0; i < 3; i++) r.brumeTeinte[i] = (float) q[i]; }
        r.puissanceLampes = (float) Json.nombre(lumiere.get("lampes"), 0);
        r.porteeLampes = (float) Json.nombre(lumiere.get("lampes_portee"), 60);
        r.eclatEmission = (float) Json.nombre(lumiere.get("lampes_eclat"), 1);
        r.clartePlancher = (float) Json.nombre(lumiere.get("plancher"), 0);
        if (r.puissanceLampes > 0) {
            sc.lampes.clear();
            sc.chercherLampes(cam.x, cam.z, Json.nombre(vue.get("lampes_rayon"), 700));
            int bati = sc.lampes.size();
            if (vue.get("lampes") != null) for (Object o : Json.liste(vue.get("lampes"))) {
                Map<String, Object> q = Json.objet(o);
                float[] c = Ciel.couleur(q.getOrDefault("couleur", "#ffb060"));
                float f = (float) Json.nombre(q.get("force"), 1), ray = (float) Json.nombre(q.get("rayon"), 0.4);
                for (int i = 0; i < 3; i++) c[i] *= f;
                if (q.get("place") != null || q.get("cercle") != null) {
                    for (double[] p : points(q)) if (sc.libre(p[0], p[1], p[2])) sc.ajouterLampe(p[0], p[1], p[2], c[0], c[1], c[2], ray);
                } else if (q.get("interieur") != null) { // l'intérieur d'un bâtiment : une lampe par pièce, là où il y a un plafond et un sol
                    double[] p = Json.nombres(q.get("interieur"));
                    double pas = Json.nombre(q.get("pas"), 9);
                    for (double y = p[1]; y <= p[4]; y += 5) for (double z = p[2]; z <= p[5]; z += pas) for (double x = p[0]; x <= p[3]; x += pas)
                        if (sc.dedans(x, y, z)) sc.ajouterLampe(x, y, z, c[0], c[1], c[2], ray);
                }
            }
            sc.rangerLampes(r.porteeLampes);
            System.out.println("lampes : " + bati + " de la map, " + (sc.lampes.size() - bati) + " de la vue");
        }
        r.calculer(fils);
        r.lisser(fils, 4);

        ByteBuffer b = ByteBuffer.allocate(l * 5 * 4).order(ByteOrder.LITTLE_ENDIAN);
        try (OutputStream o = new BufferedOutputStream(Files.newOutputStream(sortie), 1 << 20)) {
            o.write(ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).put("DCR1".getBytes(StandardCharsets.US_ASCII)).putInt(l).putInt(h).array());
            for (int y = 0; y < h; y++) {
                b.clear();
                for (int x = 0; x < l; x++) {
                    int i = y * l + x;
                    b.putFloat(r.couleur[i * 3]).putFloat(r.couleur[i * 3 + 1]).putFloat(r.couleur[i * 3 + 2]).putFloat(r.masque[i]).putFloat(r.profondeur[i]);
                }
                o.write(b.array());
            }
        }
    }

    /**
     * Projette les lieux nommés dans l'image : point, zone cliquable (si une boîte est donnée), et s'ils sont visibles.
     * Un lieu hors du cadre reçoit le point du bord par où l'on y va.
     */
    private static void lieux(Map<String, Object> l, Scene sc, Rendu.Camera cam, double[] cible, Path sortie, int w, int h) throws Exception {
        StringBuilder s = new StringBuilder("{\n  \"largeur\": " + w + ",\n  \"hauteur\": " + h + ",\n  \"lieux\": [\n");
        boolean un = true;
        for (var e : l.entrySet()) {
            Map<String, Object> o = Json.objet(e.getValue());
            double[] p = Json.nombres(o.get("point"));
            double[] q = cam.projeter(p[0], p[1], p[2]);
            boolean dans = dedans(q, w, h, 0);
            boolean visible = false;
            if (dans) {
                Scene.Rayon r = new Scene.Rayon();
                r.graine = 99; r.ox = cam.x; r.oy = cam.y; r.oz = cam.z;
                double dx = p[0] - cam.x, dy = p[1] - cam.y, dz = p[2] - cam.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                r.dx = dx / d; r.dy = dy / d; r.dz = dz / d;
                visible = !sc.tracer(r, d - 12, true);
            } else if (o.get("sortie") != null) {
                // endroit choisi à la main : là où la route quitte l'image
                double[] k = Json.nombres(o.get("sortie"));
                q = cam.projeter(k[0], k[1], k[2]);
            } else {
                // dernier point encore dans l'image en allant du centre de la vue vers le lieu
                for (int i = 0; i <= 2000; i++) {
                    double t = i / 2000.0;
                    double[] k = cam.projeter(cible[0] + (p[0] - cible[0]) * t, cible[1] + (p[1] - cible[1]) * t, cible[2] + (p[2] - cible[2]) * t);
                    if (!dedans(k, w, h, 0.02)) break;
                    q = k;
                }
            }
            if (q == null) continue;
            if (!un) s.append(",\n");
            un = false;
            s.append(String.format(java.util.Locale.ROOT, "    {\"nom\": \"%s\", \"x\": %d, \"y\": %d, \"part_x\": %.4f, \"part_y\": %.4f",
                e.getKey(), Math.round(q[0]), Math.round(q[1]), q[0] / w, q[1] / h));
            if (dans && o.get("boite") != null) {
                double[] b = Json.nombres(o.get("boite"));
                double x0 = 1e9, y0 = 1e9, x1 = -1e9, y1 = -1e9;
                for (int i = 0; i < 8; i++) {
                    double[] k = cam.projeter(b[(i & 1) * 3], b[1 + (i >> 1 & 1) * 3], b[2 + (i >> 2 & 1) * 3]);
                    if (k == null) continue;
                    x0 = Math.min(x0, k[0]); y0 = Math.min(y0, k[1]); x1 = Math.max(x1, k[0]); y1 = Math.max(y1, k[1]);
                }
                x0 = Math.max(0, x0); y0 = Math.max(0, y0); x1 = Math.min(w, x1); y1 = Math.min(h, y1);
                s.append(String.format(java.util.Locale.ROOT, ", \"zone\": {\"x\": %d, \"y\": %d, \"largeur\": %d, \"hauteur\": %d}", Math.round(x0), Math.round(y0), Math.round(x1 - x0), Math.round(y1 - y0)));
            }
            s.append(String.format(java.util.Locale.ROOT, ", \"monde\": [%d, %d, %d], \"visible\": %b, \"hors_cadre\": %b}", Math.round(p[0]), Math.round(p[1]), Math.round(p[2]), visible, !dans));
        }
        Files.writeString(sortie, s.append("\n  ]\n}\n").toString(), StandardCharsets.UTF_8);
    }

    private static boolean dedans(double[] q, int w, int h, double marge) {
        return q != null && q[0] >= w * marge && q[1] >= h * marge && q[0] < w * (1 - marge) && q[1] < h * (1 - marge);
    }
}

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Compte les blocs d'une zone et donne le profil des hauteurs : java Inventaire <region> x0 z0 x1 z1. */
final class Inventaire {
    public static void main(String[] a) throws Exception {
        int x0 = Integer.parseInt(a[1]), z0 = Integer.parseInt(a[2]), x1 = Integer.parseInt(a[3]), z1 = Integer.parseInt(a[4]);
        Monde m = new Monde();
        m.charger(Path.of(a[0]), (cx, cz) -> cx >= x0 >> 4 && cx <= x1 >> 4 && cz >= z0 >> 4 && cz <= z1 >> 4, 4);
        Map<String, int[]> n = new HashMap<>();
        for (int y = -64; y < m.yMax; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
            int e = m.etat(x, y, z);
            if (e == 0) continue;
            String nom = m.etats.get(e).replaceAll("\\[.*", "").replace("minecraft:", "");
            int[] c = n.computeIfAbsent(nom, k -> new int[] {0, 999, -999});
            c[0]++; c[1] = Math.min(c[1], y); c[2] = Math.max(c[2], y);
        }
        n.entrySet().stream().sorted((p, q) -> q.getValue()[0] - p.getValue()[0])
            .forEach(e -> System.out.print(e.getKey() + " " + e.getValue()[0] + " (" + e.getValue()[1] + ".." + e.getValue()[2] + "); "));
        System.out.println("\nbiomes " + m.biomes + " yMax " + m.yMax);
    }
}

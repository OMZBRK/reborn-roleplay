import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Lecteur NBT minimal : composés → HashMap, listes → ArrayList, tableaux de longs → long[]. */
final class Nbt {
    private final byte[] b;
    private int p;

    private Nbt(byte[] b) { this.b = b; }

    static Map<String, Object> racine(byte[] donnees) {
        Nbt n = new Nbt(donnees);
        if (n.b[n.p++] != 10) throw new IllegalStateException("racine NBT inattendue");
        n.p += 2 + n.u16(n.p);
        return n.compose();
    }

    private int u16(int o) { return ((b[o] & 255) << 8) | (b[o + 1] & 255); }

    private int i32() {
        int v = ((b[p] & 255) << 24) | ((b[p + 1] & 255) << 16) | ((b[p + 2] & 255) << 8) | (b[p + 3] & 255);
        p += 4;
        return v;
    }

    private long i64() {
        long h = i32();
        return (h << 32) | (i32() & 0xFFFFFFFFL);
    }

    private String chaine() {
        int n = u16(p);
        String s = new String(b, p + 2, n, StandardCharsets.UTF_8);
        p += 2 + n;
        return s;
    }

    private Map<String, Object> compose() {
        Map<String, Object> m = new HashMap<>();
        while (true) {
            int t = b[p++];
            if (t == 0) return m;
            String nom = chaine();
            m.put(nom, valeur(t));
        }
    }

    private Object valeur(int t) {
        switch (t) {
            case 1: return (int) b[p++];
            case 2: { int v = (short) u16(p); p += 2; return v; }
            case 3: return i32();
            case 4: return i64();
            case 5: return Float.intBitsToFloat(i32());
            case 6: return Double.longBitsToDouble(i64());
            case 7: { int n = i32(); p += n; return null; }
            case 8: return chaine();
            case 9: {
                int sous = b[p++];
                int n = i32();
                List<Object> l = new ArrayList<>(Math.max(0, n));
                for (int k = 0; k < n; k++) l.add(valeur(sous));
                return l;
            }
            case 10: return compose();
            case 11: { int n = i32(); p += 4 * n; return null; }
            case 12: {
                int n = i32();
                long[] r = new long[n];
                for (int k = 0; k < n; k++) r[k] = i64();
                return r;
            }
            default: throw new IllegalStateException("étiquette NBT " + t);
        }
    }
}

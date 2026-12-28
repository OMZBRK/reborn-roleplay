import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Lecteur JSON minimal (objets → LinkedHashMap, listes → ArrayList, nombres → Double). */
final class Json {
    private final String s;
    private int i;

    private Json(String s) { this.s = s; }

    static Object lire(String texte) {
        Json j = new Json(texte);
        j.blancs();
        return j.valeur();
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> objet(Object o) { return (Map<String, Object>) o; }

    @SuppressWarnings("unchecked")
    static List<Object> liste(Object o) { return (List<Object>) o; }

    static double nombre(Object o, double defaut) { return o instanceof Double d ? d : defaut; }

    static double[] nombres(Object o) {
        List<Object> l = liste(o);
        double[] r = new double[l.size()];
        for (int k = 0; k < r.length; k++) r[k] = (Double) l.get(k);
        return r;
    }

    private void blancs() {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\uFEFF') i++;
            else break;
        }
    }

    private Object valeur() {
        char c = s.charAt(i);
        switch (c) {
            case '{': {
                Map<String, Object> m = new LinkedHashMap<>();
                i++; blancs();
                if (s.charAt(i) == '}') { i++; return m; }
                while (true) {
                    blancs();
                    String k = chaine();
                    blancs(); attendre(':'); blancs();
                    m.put(k, valeur());
                    blancs();
                    if (s.charAt(i) == ',') { i++; continue; }
                    attendre('}');
                    return m;
                }
            }
            case '[': {
                List<Object> l = new ArrayList<>();
                i++; blancs();
                if (s.charAt(i) == ']') { i++; return l; }
                while (true) {
                    blancs();
                    l.add(valeur());
                    blancs();
                    if (s.charAt(i) == ',') { i++; continue; }
                    attendre(']');
                    return l;
                }
            }
            case '"': return chaine();
            case 't': i += 4; return Boolean.TRUE;
            case 'f': i += 5; return Boolean.FALSE;
            case 'n': i += 4; return null;
            default: {
                int d = i;
                while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
                if (d == i) throw new IllegalStateException("JSON illisible au caractère " + i);
                return Double.valueOf(s.substring(d, i));
            }
        }
    }

    private void attendre(char c) {
        if (s.charAt(i) != c) throw new IllegalStateException("JSON : '" + c + "' attendu au caractère " + i);
        i++;
    }

    private String chaine() {
        attendre('"');
        StringBuilder b = new StringBuilder();
        while (true) {
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c == '\\') {
                char e = s.charAt(i++);
                switch (e) {
                    case 'n': b.append('\n'); break;
                    case 't': b.append('\t'); break;
                    case 'r': b.append('\r'); break;
                    case 'b': case 'f': break;
                    case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                    default: b.append(e);
                }
            } else b.append(c);
        }
    }
}

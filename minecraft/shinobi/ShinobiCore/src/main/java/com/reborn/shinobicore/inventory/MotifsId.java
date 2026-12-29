package com.reborn.shinobicore.inventory;

import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Table d'identifiants d'objets (config) : un id exact ({@code katana}) ou un <b>début d'id</b> suivi d'une étoile
 * ({@code armure_*}). L'exact gagne toujours, puis le début le plus long. Sans dépendance à Bukkit (essais).
 */
public final class MotifsId<V> {

    private final Map<String, V> exacts = new HashMap<>();
    private final Map<String, V> debuts = new HashMap<>();

    /** Table où chaque motif de {@code ids} vaut vrai. */
    public static MotifsId<Boolean> de(Collection<String> ids) {
        MotifsId<Boolean> m = new MotifsId<>();
        for (String s : ids) m.mettre(s, Boolean.TRUE);
        return m;
    }

    /** Ajoute ou remplace un motif ; une étoile seule ou un texte vide sont ignorés (tout deviendrait une armure). */
    public MotifsId<V> mettre(String motif, V valeur) {
        if (motif == null || valeur == null) return this;
        String m = motif.trim().toLowerCase(Locale.ROOT);
        if (m.endsWith("*")) {
            String debut = m.substring(0, m.length() - 1);
            if (!debut.isEmpty()) debuts.put(debut, valeur);
        } else if (!m.isEmpty()) exacts.put(m, valeur);
        return this;
    }

    /** Valeur de cet id, ou null. */
    public V get(String id) {
        if (id == null) return null;
        V v = exacts.get(id);
        if (v != null) return v;
        int long_ = -1;
        for (Map.Entry<String, V> e : debuts.entrySet()) {
            if (e.getKey().length() > long_ && id.startsWith(e.getKey())) {
                long_ = e.getKey().length();
                v = e.getValue();
            }
        }
        return v;
    }

    public boolean vide() { return exacts.isEmpty() && debuts.isEmpty(); }

    public boolean contient(String id) { return get(id) != null; }
}

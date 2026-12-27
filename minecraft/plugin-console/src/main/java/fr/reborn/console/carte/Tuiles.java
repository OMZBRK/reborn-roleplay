package fr.reborn.console.carte;

import fr.reborn.console.carte.Tuile.Cle;

import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Les tuiles sur le disque, {@code <monde>/<tx>_<tz>.png}, et celles qui attendent d'être envoyées. À côté d'une tuile en
 * attente, un fichier vide {@code .envoi} : un redémarrage ne l'oublie pas.
 *
 * <p>Fil de la carte seulement, sauf {@link #place} et {@link #attente}.
 */
final class Tuiles {

    static final int MAX = 2_000;
    /** 256 Ko chacune en mémoire. */
    static final int OUVERTES_MAX = 8;
    static final int PNG_MAX = 400 * 1024;
    /** Une tuile part quand on ne la retouche plus : sinon elle partirait à moitié dessinée, plusieurs fois. */
    static final long REPOS_NS = TimeUnit.SECONDS.toNanos(3);
    private static final Pattern FICHIER = Pattern.compile("(-?\\d{1,6})_(-?\\d{1,6})\\.(png|envoi)");

    private final Path racine;
    private final Set<Cle> connues = ConcurrentHashMap.newKeySet();
    /** La moins récemment touchée d'abord, comme {@link #aEnvoyer}. */
    private final Map<Cle, Tuile> ouvertes = new LinkedHashMap<>(16, 0.75f, true);
    /** Tuile à envoyer → heure de sa dernière retouche. */
    private final Map<Cle, Long> aEnvoyer = new LinkedHashMap<>();
    private volatile int attente;

    Tuiles(Path racine) {
        this.racine = racine;
    }

    /** Retrouve les tuiles d'avant le redémarrage. */
    void charger(long maintenantNs) throws IOException {
        if (!Files.isDirectory(racine)) return;
        try (Stream<Path> fichiers = Files.walk(racine, 2)) {
            for (Path p : fichiers.toList()) {
                Matcher m = FICHIER.matcher(p.getFileName().toString());
                if (!m.matches()) continue;
                Cle cle = new Cle(URLDecoder.decode(p.getParent().getFileName().toString(), StandardCharsets.UTF_8),
                        Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
                if (m.group(3).equals("png")) connues.add(cle);
                else aEnvoyer.put(cle, maintenantNs);
            }
        }
        attente = aEnvoyer.size();
    }

    /** Vrai si ces tuiles existent déjà ou tiennent sous le plafond. Tout fil. */
    boolean place(Collection<Cle> cles) {
        return connues.size() + cles.stream().distinct().filter(c -> !connues.contains(c)).count() <= MAX;
    }

    /** Nombre de tuiles à envoyer. Tout fil. */
    int attente() {
        return attente;
    }

    void poser(Morceau m, int[] pixels, long maintenantNs) throws IOException {
        Cle cle = m.tuile();
        if (!place(Set.of(cle)) || !ouvrir(cle).poser(m, pixels)) return;
        connues.add(cle);
        enfiler(cle, maintenantNs);
    }

    /** En fin de file : elle partira après toutes les autres. */
    void enfiler(Cle cle, long maintenantNs) {
        aEnvoyer.remove(cle);
        aEnvoyer.put(cle, maintenantNs);
        attente = aEnvoyer.size();
    }

    /** Celles qui existent repartent, même inchangées : l'API a pu perdre ses images. */
    void renvoyer(Collection<Cle> cles, long maintenantNs) throws IOException {
        for (Cle cle : cles) {
            if (!connues.contains(cle)) continue;
            enfiler(cle, maintenantNs);
            marquer(cle);
        }
    }

    /** Pixels actuels de la première rangée de ce morceau. */
    int[] rangee(Morceau m) throws IOException {
        return ouvrir(m.tuile()).rangee(m);
    }

    private Tuile ouvrir(Cle cle) throws IOException {
        Tuile t = ouvertes.get(cle);
        if (t != null) return t;
        if (ouvertes.size() >= OUVERTES_MAX) {
            // Écrite avant d'être oubliée : si le disque est plein, elle reste ouverte et rien n'est perdu.
            Map.Entry<Cle, Tuile> ancienne = ouvertes.entrySet().iterator().next();
            ecrire(ancienne.getKey(), ancienne.getValue());
            ouvertes.remove(ancienne.getKey());
        }
        Path fichier = fichier(cle, ".png");
        t = Files.exists(fichier) ? Tuile.lire(Files.readAllBytes(fichier)) : new Tuile();
        ouvertes.put(cle, t);
        return t;
    }

    /** Met sur le disque ce qui n'y est pas encore. */
    void ecrire() throws IOException {
        for (Map.Entry<Cle, Tuile> e : ouvertes.entrySet()) ecrire(e.getKey(), e.getValue());
    }

    private void ecrire(Cle cle, Tuile t) throws IOException {
        if (!t.modifiee) return;
        // La marque d'abord : une coupure entre les deux renvoie une tuile de trop, jamais une de moins.
        marquer(cle);
        Path tmp = fichier(cle, ".tmp");
        Files.write(tmp, t.png(), StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.SYNC);
        Files.move(tmp, fichier(cle, ".png"), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        t.modifiee = false;
    }

    private void marquer(Cle cle) throws IOException {
        Path marque = fichier(cle, ".envoi");
        Files.createDirectories(marque.getParent());
        Files.write(marque, new byte[0]);
    }

    /** La prochaine tuile à envoyer, ou null. */
    Cle prete(long maintenantNs) {
        if (aEnvoyer.isEmpty()) return null;
        Map.Entry<Cle, Long> premiere = aEnvoyer.entrySet().iterator().next();
        return maintenantNs - premiere.getValue() >= REPOS_NS ? premiere.getKey() : null;
    }

    /** Le fichier de cette tuile, ou null s'il a disparu ou s'il est trop gros pour l'API. */
    byte[] png(Cle cle) throws IOException {
        Path fichier = fichier(cle, ".png");
        return Files.exists(fichier) && Files.size(fichier) <= PNG_MAX ? Files.readAllBytes(fichier) : null;
    }

    /** L'API l'a reçue, ou n'en voudra jamais. */
    void retirer(Cle cle) throws IOException {
        aEnvoyer.remove(cle);
        attente = aEnvoyer.size();
        Files.deleteIfExists(fichier(cle, ".envoi"));
    }

    /** Un nom de monde peut contenir une barre oblique : il s'écrit alors autrement, sans jamais sortir du dossier. */
    private Path fichier(Cle cle, String fin) {
        return racine.resolve(URLEncoder.encode(cle.monde(), StandardCharsets.UTF_8))
                .resolve(cle.tx() + "_" + cle.tz() + fin);
    }
}

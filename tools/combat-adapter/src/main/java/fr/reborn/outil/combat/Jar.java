package fr.reborn.outil.combat;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Un jar en mémoire : chaque étape lit et remplace des entrées. L'original n'est jamais modifié. */
public final class Jar {

    public final Map<String, byte[]> entrees = new LinkedHashMap<>();

    public static Jar lire(Path p) throws IOException {
        try (InputStream in = Files.newInputStream(p)) {
            return lire(in);
        }
    }

    static Jar lire(InputStream in) throws IOException {
        Jar j = new Jar();
        ZipInputStream z = new ZipInputStream(in);
        for (ZipEntry e; (e = z.getNextEntry()) != null; ) if (!e.isDirectory()) j.entrees.put(e.getName(), z.readAllBytes());
        return j;
    }

    void ecrire(Path p) throws IOException {
        Files.createDirectories(p.getParent());
        try (OutputStream out = Files.newOutputStream(p); ZipOutputStream z = new ZipOutputStream(out)) {
            for (var e : entrees.entrySet()) {
                ZipEntry ze = new ZipEntry(e.getKey());
                ze.setTime(315532800000L);   // date fixe : même entrée, même jar
                // Un jar dans un jar est déjà compressé : le ranger tel quel accélère le premier lancement.
                if (e.getKey().endsWith(".jar")) {
                    CRC32 crc = new CRC32();
                    crc.update(e.getValue());
                    ze.setMethod(ZipEntry.STORED);
                    ze.setSize(e.getValue().length);
                    ze.setCrc(crc.getValue());
                }
                z.putNextEntry(ze);
                z.write(e.getValue());
                z.closeEntry();
            }
        }
    }

    public boolean a(String nom) { return entrees.containsKey(nom); }

    public String texte(String nom) {
        byte[] b = entrees.get(nom);
        return b == null ? null : new String(b, StandardCharsets.UTF_8);
    }

    public void texte(String nom, String contenu) { entrees.put(nom, contenu.getBytes(StandardCharsets.UTF_8)); }

    public List<String> classes() {
        List<String> l = new ArrayList<>();
        for (String n : entrees.keySet()) if (n.endsWith(".class")) l.add(n.substring(0, n.length() - 6));
        return l;
    }

    /** Classe par nom interne ({@code fr/reborn/combat/Combat}), ou null. */
    public ClassNode classe(String nom) {
        byte[] b = entrees.get(nom + ".class");
        if (b == null) return null;
        ClassNode c = new ClassNode();
        new ClassReader(b).accept(c, 0);
        return c;
    }

    public void ranger(ClassNode c) {
        // Aucun nouveau branchement ne demande de recalcul : les rares images ajoutées le sont à la main (Code.siFauxRetour).
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        c.accept(w);
        entrees.put(c.name + ".class", w.toByteArray());
    }
}

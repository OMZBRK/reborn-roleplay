package fr.reborn.hud.modele;

import fr.reborn.hud.modele.Forme.Os;
import fr.reborn.hud.modele.Forme.Role;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Une armure rangée par os, calculée une fois au chargement. Les sommets sont en blocs dans le repère de l'os du joueur
 * (y vers le bas, comme dans le jeu), prêts à être multipliés par sa matrice.
 *
 * <p>Quatre façons de suivre le corps ({@link Genre}) : raide sur l'os, pliée avec lui, pan pendu à la ceinture, épaulière.
 * Pour les trois dernières, une version « fine » du maillage est découpée là où la pièce se courbe ; la version simple
 * suffit quand rien ne plie, ou de loin.
 */
final class ArmureForme {

    enum Genre { OS, PAN, EPAULE }

    /** Un pan suit la jambe la plus gênante des deux, ou la sienne s'il est d'un seul côté. */
    enum Pan {
        AVANT, AVANT_DROIT, AVANT_GAUCHE, ARRIERE, ARRIERE_DROIT, ARRIERE_GAUCHE, HANCHE_DROITE, HANCHE_GAUCHE;

        static final int NOMBRE = values().length;
    }

    /**
     * @param numero os ({@link Os#ordinal}), pan ({@link Pan#ordinal}) ou épaule (0 = droite)
     * @param haut   passerait devant les yeux à la première personne : col, casque, dessus des épaulières
     */
    record Piece(Genre genre, int numero, boolean haut, Maillage simple, Maillage fin) {}

    /** Ceinture et milieu des cuisses, en px sous le haut du corps. */
    static final float CEINTURE = 12, GENOU = 6;
    /** Hauteurs, sous la ceinture, où un pan change de courbure : il s'écarte sur 3 px, puis suit le genou. */
    private static final float[] PAN_COUPES = {1, 2, 3, 5, 6.5f, 8};
    static final int PAN_CRANS = 6;
    /** Hauteurs du modèle entre lesquelles l'épaulière passe de « posée sur l'épaule » à « tenue par le bras ». */
    private static final float EPAULE_HAUT = 15.5f, EPAULE_BAS = 12.5f;
    static final int EPAULE_CRANS = 5;
    private static final float HAUT_EPAULE = 13.5f;
    /** La tête est un peu agrandie : la seconde couche du skin (0,5 px) passe sinon à travers un bandeau. */
    private static final float TETE = 1.07f;

    final Piece[] large, mince;
    /** Os dont la seconde couche du skin est cachée par l'armure ({@link Os#ordinal}). */
    final boolean[] couvre;
    /** Ce que la cuirasse ajoute au dos et aux hanches, en blocs : le reste de l'équipement s'écarte d'autant. */
    final float dos, hanche;

    private ArmureForme(Piece[] large, Piece[] mince, boolean[] couvre, float dos, float hanche) {
        this.large = large;
        this.mince = mince;
        this.couvre = couvre;
        this.dos = dos;
        this.hanche = hanche;
    }

    /** @param dit ce que le fichier annonce cacher de la seconde couche du skin ; null = à calculer */
    static ArmureForme batir(List<Forme.Groupe> groupes, float uvL, float uvH, Set<String> dit) {
        boolean[] couvre = new boolean[Os.TOUS.length];
        for (Os os : Os.TOUS) {
            if (os == Os.TETE) continue;
            couvre[os.ordinal()] = dit != null ? dit.contains(Forme.COUCHES.get(os.ordinal())) : couverture(groupes, os) >= 0.5f;
        }
        float dos = 0, hanche = 0;
        for (Forme.Groupe g : groupes) {
            for (Cube c : g.cubes()) {
                Vector3f m = c.centre();
                if (g.role().pan()) {
                    couvre[Os.JAMBE_DROITE.ordinal()] = couvre[Os.JAMBE_GAUCHE.ordinal()] = true;   // un pan frôle les cuisses
                    if (m.y > -1) hanche = Math.max(hanche, Math.abs(m.x - 8) - 4.25f);
                } else if (g.os() == Os.BUSTE && m.y > 5 && m.y < 14.5f && Math.abs(m.x - 8) < 3) {
                    dos = Math.max(dos, 6 - c.de()[2] - 0.25f);
                }
            }
        }
        return new ArmureForme(pieces(groupes, uvL, uvH, false), pieces(groupes, uvL, uvH, true), couvre,
            Math.clamp(dos, 0, 3) / 16, Math.clamp(hanche, 0, 3) / 16);
    }

    /* ================================================================ ce que l'armure cache */

    /** Part des côtés du membre que ses pièces recouvrent. */
    private static float couverture(List<Forme.Groupe> groupes, Os os) {
        List<Cube> cubes = new ArrayList<>();
        List<Matrix4f> inverses = new ArrayList<>();
        for (Forme.Groupe g : groupes) {
            if (g.os() != os || g.role() != Role.RIGIDE && g.role() != Role.AVANT_BRAS && g.role() != Role.MOLLET) continue;
            for (Cube c : g.cubes()) {
                cubes.add(c);
                inverses.add(c.matrice().invert());
            }
        }
        if (cubes.isEmpty()) return 0;
        float bas = os.y - (os.bras() ? 10 : 12), cx = os == Os.BRAS_DROIT ? 2 : os == Os.BRAS_GAUCHE ? 14 : os.x, demi = os == Os.BUSTE ? 4 : 2;
        int touches = 0, total = 0;
        Vector3f p = new Vector3f();
        for (int cote = 0; cote < 4; cote++) {
            for (int i = 0; i < 12; i++) {
                for (int j = -1; j <= 1; j++) {
                    float large = cote < 2 ? demi : 2, plus = 0.2f;
                    if (cote < 2) p.set(cx + j * large * 0.7f, bas + i + 0.5f, cote == 0 ? 6 - plus : 10 + plus);
                    else p.set(cote == 2 ? cx - demi - plus : cx + demi + plus, bas + i + 0.5f, 8 + j * large * 0.7f);
                    total++;
                    for (int k = 0; k < cubes.size(); k++) {
                        if (cubes.get(k).contient(p, inverses.get(k), 0.35f)) {
                            touches++;
                            break;
                        }
                    }
                }
            }
        }
        return touches / (float) total;
    }

    /** La boîte de la peau de cet os (deux coins). Une face entièrement dedans ne se verra jamais. */
    private static boolean sousLaPeau(Os os, float[] p) {
        if (os == Os.TETE) return false;
        float cx = os == Os.BRAS_DROIT ? 2 : os == Os.BRAS_GAUCHE ? 14 : os.x, demi = os == Os.BUSTE ? 4 : 2, m = 0.02f;
        float haut = os.bras() || os == Os.BUSTE ? 16 : 4;
        for (int s = 0; s < 20; s += 5) {
            if (Math.abs(p[s] - cx) > demi - m || p[s + 1] > haut - m || p[s + 1] < haut - 12 + m || Math.abs(p[s + 2] - 8) > 2 - m) return false;
        }
        return true;
    }

    /* ================================================================ pièces */

    private record Cle(Genre genre, int numero, boolean haut) {}

    private static final class Deux {
        final Maillage.Atelier simple = new Maillage.Atelier(), fin = new Maillage.Atelier();
    }

    private static Piece[] pieces(List<Forme.Groupe> groupes, float uvL, float uvH, boolean mince) {
        Map<Genre, Map<Integer, Deux[]>> tout = new EnumMap<>(Genre.class);
        for (Forme.Groupe g : groupes) {
            int cote = cote(g.cubes());
            for (Cube brut : g.cubes()) {
                Cube c = fermer(brut, g.os());
                Vector3f centre = c.centre();
                Cle cle = cle(g, c, centre, cote);
                Deux deux = tout.computeIfAbsent(cle.genre, k -> new java.util.TreeMap<>()).computeIfAbsent(cle.numero, k -> new Deux[2])[cle.haut ? 1 : 0];
                if (deux == null) tout.get(cle.genre).get(cle.numero)[cle.haut ? 1 : 0] = deux = new Deux();
                Matrix4f m = c.matrice();
                for (int f = 0; f < 6; f++) {
                    if (c.faces()[f] == null) continue;
                    float[] p = c.coins(f, m);
                    if (cle.genre == Genre.OS && sousLaPeau(g.os(), p)) continue;
                    for (int s = 0; s < 20; s += 5) {
                        p[s + 3] /= uvL;
                        p[s + 4] /= uvH;
                    }
                    if (mince && g.os().bras()) amincir(p, g.os() == Os.BRAS_DROIT);
                    poser(deux, cle, g.role(), c.taille() / 16, p);
                }
            }
        }
        List<Piece> r = new ArrayList<>();
        tout.forEach((genre, parNumero) -> parNumero.forEach((numero, deux) -> {
            for (int h = 0; h < 2; h++) {
                if (deux[h] != null && !deux[h].simple.vide()) r.add(new Piece(genre, numero, h == 1, deux[h].simple.finir(), deux[h].fin.finir()));
            }
        }));
        return r.toArray(new Piece[0]);
    }

    private static Cle cle(Forme.Groupe g, Cube c, Vector3f centre, int cote) {
        Os os = g.os();
        return switch (g.role()) {
            case EPAULE -> new Cle(Genre.EPAULE, os == Os.BRAS_DROIT ? 0 : 1, g.devantLesYeux() || centre.y > HAUT_EPAULE);
            case TABLIER_AVANT -> new Cle(Genre.PAN, Pan.AVANT.ordinal() + (cote < 0 ? cote(c) : cote), false);
            case TABLIER_ARRIERE -> new Cle(Genre.PAN, Pan.ARRIERE.ordinal() + (cote < 0 ? cote(c) : cote), false);
            case HANCHE_DROITE -> new Cle(Genre.PAN, Pan.HANCHE_DROITE.ordinal(), false);
            case HANCHE_GAUCHE -> new Cle(Genre.PAN, Pan.HANCHE_GAUCHE.ordinal(), false);
            default -> new Cle(Genre.OS, os.ordinal(), g.devantLesYeux() || os == Os.TETE);
        };
    }

    /** 1 : devant la jambe droite seulement ; 2 : la gauche ; 0 : devant les deux. */
    private static int cote(Cube c) { return c.a()[0] <= 8.3f ? 1 : c.de()[0] >= 7.7f ? 2 : 0; }

    /** Une seule lame qui passe devant les deux jambes tient tout son pan, attaches comprises (0) ; sinon chaque moitié est libre (−1). */
    private static int cote(List<Cube> cubes) {
        for (Cube c : cubes) if (cote(c) == 0) return 0;
        return -1;
    }

    /**
     * Une manche ou une jambière qui fait le tour du membre, sauf du côté du corps (jamais dessiné : il ne se voit pas bras
     * baissés), est refermée de ce côté : la peau s'y verrait dès que le bras ou la jambe se lève. La face manquante reprend
     * l'image de celle d'en face.
     */
    private static Cube fermer(Cube c, Os os) {
        if (!os.bras() && !os.jambe() || c.tourne()) return c;
        float dedans = os == Os.BRAS_DROIT ? 4 : os == Os.BRAS_GAUCHE ? 12 : 8;
        boolean droite = os.droite();
        float[] de = c.de(), a = c.a();
        float bord = droite ? a[0] : de[0], dehors = droite ? de[0] : a[0], large = a[0] - de[0];
        if (large < 3.4f || de[2] > 6.05f || a[2] < 9.95f || Math.abs(bord - dedans) > 0.4f || Math.abs(dehors - dedans) < 3.8f) return c;
        float marge = droite ? 0.03f : -0.03f;
        float[] de2 = de.clone(), a2 = a.clone();
        if (droite && a[0] < dedans + marge) a2[0] = dedans + marge;
        if (!droite && de[0] > dedans + marge) de2[0] = dedans + marge;
        float[][] faces = c.faces().clone();
        int manque = droite ? Cube.EST : Cube.OUEST, face = droite ? Cube.OUEST : Cube.EST;
        if (faces[manque] == null && faces[face] != null) faces[manque] = faces[face].clone();
        return new Cube(de2, a2, c.pivot(), c.rotation(), c.lumiere(), faces);
    }

    /** Bras fin : 3 px au lieu de 4. La pièce se resserre du côté du dehors et garde sa marge autour de la peau. */
    static void amincir(float[] p, boolean droit) {
        for (int s = 0; s < 20; s += 5) {
            float d = droit ? 4 - p[s] : p[s] - 12;   // distance au corps
            if (d <= 0) continue;
            d = d < 4 ? d * 0.75f : d - 1;
            p[s] = droit ? 4 - d : 12 + d;
        }
    }

    /** Passe la face dans le repère de l'os et l'ajoute aux deux versions. */
    private static void poser(Deux deux, Cle cle, Role role, float taille, float[] p) {
        Os os = cle.genre == Genre.OS ? Os.TOUS[cle.numero] : Os.BUSTE;
        float[] q = new float[20];
        for (int s = 0; s < 20; s += 5) {
            // demi-tour autour de x : le modèle regarde vers +z, y en haut ; le jeu vers −z, y en bas
            float x = p[s] - os.x, y = os.y - p[s + 1], z = os.z - p[s + 2];
            if (os == Os.TETE) {
                x *= TETE;
                y = (y + 4) * TETE - 4;
                z *= TETE;
            }
            q[s] = x / 16;
            q[s + 1] = y / 16;
            q[s + 2] = z / 16;
            q[s + 3] = p[s + 3];
            q[s + 4] = p[s + 4];
        }
        Vector3f n = Maillage.normale(q, 5);
        if (n == null) return;
        switch (cle.genre) {
            case OS -> {
                deux.simple.ajouter(taille, face(q, 0, 1, 2, 3, n, 0, Genre.OS));
                if (os == Os.TETE) return;
                float milieu = (os.bras() ? 4 : 6) / 16f;
                // un gantelet qui dépasse à peine le coude reste d'un seul tenant ; plus haut, il plie avec lui
                float haut = Math.min(Math.min(q[1], q[6]), Math.min(q[11], q[16]));
                boolean toutTourne = (role == Role.AVANT_BRAS || role == Role.MOLLET) && haut > milieu - 0.6f / 16;
                float[] coupes = {milieu - Pliure.JOINT, milieu, milieu + Pliure.JOINT};
                for (float[] morceau : couper(q, Y, coupes)) {
                    float y = 0;
                    for (int s = Y; s < morceau.length; s += 5) y += morceau[s];
                    y /= morceau.length / 5;
                    float reglage = toutTourne || (os == Os.BUSTE) != y > milieu ? 1 : 0;
                    if (Math.abs(y - milieu) > Pliure.JOINT) ajouter(deux.fin, taille, morceau, n, reglage, Genre.OS);
                    else for (float[] colonne : couper(morceau, Z, Pliure.COLONNES)) ajouter(deux.fin, taille, colonne, n, reglage, Genre.OS);
                }
                if (!toutTourne && Math.abs(n.z) > 0.7f) {
                    float[] coude = coude(q, milieu, n, os == Os.BUSTE);
                    if (coude != null) deux.fin.ajouter(taille, coude);
                }
            }
            case PAN -> {
                deux.simple.ajouter(taille, face(q, 0, 1, 2, 3, n, 0, Genre.PAN));
                float[] coupes = new float[PAN_COUPES.length];
                for (int i = 0; i < coupes.length; i++) coupes[i] = (CEINTURE + PAN_COUPES[i]) / 16;
                for (float[] morceau : couper(q, Y, coupes)) ajouter(deux.fin, taille, morceau, n, 0, Genre.PAN);
            }
            case EPAULE -> {
                deux.simple.ajouter(taille, face(q, 0, 1, 2, 3, n, 0, Genre.EPAULE));
                float[] coupes = new float[EPAULE_CRANS];
                for (int i = 0; i < EPAULE_CRANS; i++) coupes[i] = (16 - EPAULE_HAUT + i * (EPAULE_HAUT - EPAULE_BAS) / (EPAULE_CRANS - 1)) / 16;
                for (float[] morceau : couper(q, Y, coupes)) ajouter(deux.fin, taille, morceau, n, 0, Genre.EPAULE);
            }
        }
    }

    /** Cran d'un sommet le long de sa pièce : 0 = tenu par le corps ; entre deux crans, la courbe est interpolée. */
    static float cran(Genre genre, float y) {
        float px = y * 16;
        if (genre == Genre.EPAULE) return Math.clamp((px - (16 - EPAULE_HAUT)) / (EPAULE_HAUT - EPAULE_BAS), 0, 1) * (EPAULE_CRANS - 1);
        float h = px - CEINTURE;
        if (h <= 3) return Math.max(0, h);
        return h <= 5 ? 3 : Math.min(PAN_CRANS - 1, 3 + (h - 5) / 1.5f);
    }

    private static void ajouter(Maillage.Atelier t, float taille, float[] poly, Vector3f n, float reglage, Genre genre) {
        int sommets = poly.length / 5;
        for (int i = 1; i + 1 < sommets; i += 2) {   // 4 sommets : une face ; 5 ou 6 : deux
            t.ajouter(taille, face(poly, 0, i, i + 1, Math.min(i + 2, sommets - 1), n, reglage, genre));
        }
    }

    private static float[] face(float[] q, int a, int b, int c, int d, Vector3f n, float reglage, Genre genre) {
        float[] face = new float[Maillage.FACE];
        face[0] = n.x;
        face[1] = n.y;
        face[2] = n.z;
        float milieu = 0;
        int i = 0;
        for (int s : new int[]{a, b, c, d}) {
            float cran = genre == Genre.OS ? reglage : cran(genre, q[s * 5 + 1]);
            Maillage.sommet(face, i++, q[s * 5], q[s * 5 + 1], q[s * 5 + 2], q[s * 5 + 3], q[s * 5 + 4], cran);
            milieu += cran / 4;
        }
        face[3] = genre == Genre.OS ? reglage : milieu;
        return face;
    }

    /** Réglage d'une face qui ferme le dessous d'un coude ou d'un genou plié au-delà de 90° ({@link Pliure#carre}). */
    static final float COUDE = 2;

    /**
     * Au-delà de 90°, les deux moitiés d'une pièce ne se touchent plus dehors : la peau y a une face de plus, l'armure aussi. Elle
     * relie le bord du haut à celui du bas, sans épaisseur tant que rien ne plie ; son image prolonge celle du haut.
     */
    private static float[] coude(float[] q, float milieu, Vector3f n, boolean buste) {
        float[] a = ligne(q, milieu), b = ligne(q, milieu + Pliure.JOINT);
        if (a == null) return null;
        if (b == null) b = a;
        boolean envers = a[5] < a[0] != n.z < 0;   // le bord du haut se parcourt comme dans la face d'origine
        float[] face = new float[Maillage.FACE];
        face[0] = n.x;
        face[1] = n.y;
        face[2] = n.z;
        face[3] = COUDE;
        for (int i = 0; i < 4; i++) {
            boolean bas = i > 1;
            int p = (i == 0 || i == 3) != envers ? 0 : 5;
            float[] image = bas ? b : a;
            Maillage.sommet(face, i, a[p], a[p + 1], a[p + 2], image[p + 3], image[p + 4], bas != buste ? 1 : 0);
        }
        return face;
    }

    /** Les deux points d'une face à cette hauteur, du plus petit x au plus grand ; null si elle ne la traverse pas. */
    private static float[] ligne(float[] q, float y) {
        float[] r = new float[10];
        int k = 0;
        for (int i = 0; i < 20; i += 5) {
            int j = (i + 5) % 20;
            float da = q[i + Y] - y, db = q[j + Y] - y;
            if (Math.abs(da) < 1e-6f || Math.abs(db) < 1e-6f || da > 0 == db > 0 || k == 10) continue;
            for (int c = 0; c < 5; c++) r[k + c] = q[i + c] + (q[j + c] - q[i + c]) * da / (da - db);
            k += 5;
        }
        if (k < 10) return null;
        if (r[0] > r[5]) for (int c = 0; c < 5; c++) {
            float t = r[c];
            r[c] = r[c + 5];
            r[c + 5] = t;
        }
        return r;
    }

    static final int Y = 1, Z = 2;

    /** Découpe un polygone ({@code x, y, z, u, v}) par des plans, dans l'ordre croissant sur cet axe ; les images suivent. */
    static List<float[]> couper(float[] poly, int axe, float[] plans) {
        List<float[]> r = new ArrayList<>();
        float[] reste = poly;
        for (float plan : plans) {
            float[] dessus = moitie(reste, axe, plan, true), dessous = moitie(reste, axe, plan, false);
            if (dessus != null) r.add(dessus);
            if (dessous == null) return r;
            reste = dessous;
        }
        r.add(reste);
        return r;
    }

    private static float[] moitie(float[] p, int axe, float y, boolean dessus) {
        int n = p.length / 5, k = 0;
        float[] r = new float[p.length + 10];
        boolean epais = false;
        for (int i = 0; i < n; i++) {
            int a = i * 5, b = (i + 1) % n * 5;
            float da = dessus ? y - p[a + axe] : p[a + axe] - y, db = dessus ? y - p[b + axe] : p[b + axe] - y;
            if (da >= -1e-6f) {
                System.arraycopy(p, a, r, k, 5);
                k += 5;
                epais |= da > 1e-5f;
            }
            if (da > 1e-6f && db < -1e-6f || da < -1e-6f && db > 1e-6f) {
                float t = da / (da - db);
                for (int j = 0; j < 5; j++) r[k + j] = p[a + j] + (p[b + j] - p[a + j]) * t;
                k += 5;
            }
        }
        // une face couchée exactement sur le plan n'est gardée que d'un côté
        if (k < 15 || !epais && !(dessus && Math.abs(p[axe] - y) < 1e-5f)) return null;
        return java.util.Arrays.copyOf(r, k);
    }
}

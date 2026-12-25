# -*- coding: utf-8 -*-
"""
La mascotte de Reborn : une grenouille ninja debout, campée, sûre d'elle. Pouce levé, main sur la hanche, feuille au bec,
bandeau à plaque-nuage dont un pan s'enroule en volute, cape courte à l'emblème, sabre court à la ceinture.

Repère de forge_mesh : regarde vers −z, pieds à y = 0, côté droit du personnage vers +x (à gauche de l'écran vu de face).
Suffixe _d = côté droit (+x), _g = côté gauche (−x).

    python -X utf8 mascotte.py                     tout, dans _sorties/final : bbmodel, planche, visage, dos, portrait, avatar, bilan
    python -X utf8 mascotte.py film idle           le GIF d'une animation (idle, salut, saut), dans _sorties/final
    python -X utf8 mascotte.py planche|visage|dos|portrait|gif|bilan   une sortie de travail, dans _sorties/essai
    python -X utf8 mascotte.py cles saut .2,.5,1.1 0,35              images clés d'une animation (instants, puis angles)
    python -X utf8 mascotte.py zoom "[dict(yaw=0, pitch=3, cadre=((0, 24, -4), 25))]"
"""
import os
import sys

from forge_mesh import *                                              # noqa: F403

M = Modele
D = 3.5                                                               # texels par unité
T1 = 1 / D                                                            # un texel, en unités
ICI = os.path.dirname(os.path.abspath(__file__))

# ───────────────────────────── couleurs ─────────────────────────────
PEAU = rampe("24524f 35756a 4f9c86 6fbd9f 8fd3b6 b0e8cd d4f8e6")
VENTRE = rampe("d0957f eebb9b fbdab8 fff0d4 fffaea")
TISSU = rampe("30070e 5a0e1b 861526 b31d33 d63c4c f08c88")
OURLET = rampe("8c6f62 b89c88 dcc8ae f3e6cf fffaf0")
BANDE = rampe("a38a78 cdb8a2 ece0cc fffaf0")
CORDE = rampe("8f6a48 c9a56e ecd6a2 fff0cc")
ROSE = rampe("d9958a eeb8a2 ffd2bd")
METAL = rampe("5a4a4c 867476 b3a5a4 d9cfcb f0eae4 ffffff")
OR = rampe("6e3b2a a8703c d9a657 f2cd7c fff0be")
IRIS = rampe("4a1c2c a04e24 d98a2e f2b645 fbd873 fff0ae")
FEUILLE = rampe("1f4a2a 2f6d31 4a9438 74ba45 a9dc62")
LAQUE = rampe("14070a 260d12 3b151b 5e2630")
PRUNE = rampe("3a0d16")[0]
NUIT = rampe("16070b")[0]
NOEUD = np.array([0, 24.75, 8.6])                                     # nœud du bandeau, pressé contre la tête


def unit(a):
    a = np.asarray(a, float)
    return a / (np.linalg.norm(a) or 1)


# ───────────────────────────── modèle : texture dans l'axe des pièces, ombres dessinées, rendu maison ─────────────────────────────
class Face:
    """Ce qu'un peintre reçoit : positions P des texels, normale N, axes u (droite) et v (haut) de la texture, numéros de
    colonne X et de rangée Y (grille entière, commune aux faces d'un même plan), sommets Q."""

    def dist(self, a, b):
        """Distance de chaque texel à la droite ab, dans le plan de la face."""
        e = unit(np.asarray(b, float) - a)
        return np.linalg.norm(np.cross(self.P - a, e), axis=-1)

    def ton(self, r, base, lum=.7):
        """Aplat de la rampe : un seul ton par face, plus clair vers le ciel. Tout le reste se dessine à la main."""
        k = int(np.clip(np.rint(base + lum * self.N[1]), 0, len(r) - 1))
        return np.broadcast_to(r[k], self.P.shape).copy()


class Mascotte(Modele):
    def maille(self, os_, nom, forme, peintre=None, haut=(0, 1, 0), rang=None, niveau=None):
        """forme = (sommets, faces) ; face = indices, ou (indices, peintre), ou (indices, peintre, {"haut"|"rang": vecteur}
        ou {"niveau": (vecteur w, base)} ou {"uv": {indice: (x, y)}}). haut : la texture monte dans cette direction ; rang : ses
        rangées suivent cette direction (ourlets nets) ; niveau : ses rangées sont les niveaux P·w comptés depuis base, donc
        les mêmes sur toutes les facettes ; uv : place exacte de chaque sommet, en texels (bandes dépliées)."""
        S, F, O = np.array(forme[0], float), [], []
        for f in forme[1]:
            f = f if isinstance(f[0], (list, tuple, np.ndarray)) else (f, peintre)
            idx, p, o = list(f[0]), f[1] or peintre, (f[2] if len(f) > 2 else {"rang": rang} if rang is not None else {"niveau": niveau} if niveau is not None else {"haut": haut})
            idx = [int(i) for k, i in enumerate(idx) if not np.allclose(S[i], S[idx[k - 1]], atol=1e-5)]
            if len(idx) < 3:
                continue
            L = [idx]
            if len(idx) == 4:                                         # quadrilatère gauche : deux triangles, pli vers l'extérieur
                Q = S[idx]
                if abs((Q - Q.mean(0)) @ normale(Q)).max() > .03:
                    a, b, c, d = idx
                    dehors = np.dot(np.cross(S[b] - S[a], S[c] - S[a]), S[d] - S[a]) < 0
                    L = [[a, b, c], [a, c, d]] if dehors else [[a, b, d], [b, c, d]]
            for q in L:
                if np.linalg.norm(np.cross(S[q[1]] - S[q[0]], S[q[2]] - S[q[0]])) > 1e-5:
                    F.append((q, p))
                    O.append(o)
        self.mailles.append({"os": os_, "nom": nom, "S": S, "F": F, "O": O, "coupe": False})
        assert os_ in self.oss, os_

    def cuire(self):
        """Comme la forge, mais la texture de chaque face suit l'axe demandé, et les peintres reçoivent une Face."""
        R = []
        for m in self.mailles:
            for (idx, p), o in zip(m["F"], m["O"]):
                f = Face()
                f.Q = Q = m["S"][idx]
                f.N = n = normale(Q)
                if "uv" in o:                                         # bande dépliée : la position s'obtient par la réciproque
                    a, b = np.array([o["uv"][i] for i in idx], float).T
                    K = np.linalg.lstsq(np.column_stack([a, b, np.ones(len(a))]), Q, rcond=None)[0]
                    u, v = unit(K[0]), unit(K[1])
                elif "niveau" in o:
                    w = unit(o["niveau"][0])
                    v = unit(w - n * (n @ w))
                    u = np.cross(v, n)
                    a, b = Q @ u * D, (Q @ w - o["niveau"][1]) * D
                    K = np.linalg.lstsq(np.column_stack([a, b, np.ones(len(a))]), Q, rcond=None)[0]
                else:
                    if "rang" in o:
                        u = np.asarray(o["rang"], float)
                        u = unit(u - n * (n @ u))
                        v = np.cross(n, u)
                        if v[1] < 0:
                            v = -v
                    else:
                        v = np.asarray(o["haut"], float)
                        v = v - n * (n @ v)
                        for r in ((0, 0, -1.0), (0, 1.0, 0)):
                            if np.linalg.norm(v) < .12:
                                v = np.array(r) - n * (n @ np.array(r))
                        v = unit(v)
                    u, c = np.cross(v, n), Q.mean(0)
                    a, b = Q @ u * D, Q @ v * D
                    K = np.array([u / D, v / D, c - (c @ u) * u - (c @ v) * v])
                x0, y1 = math.floor(a.min() + 1e-6), math.ceil(b.max() - 1e-6)
                l, h = max(1, math.ceil(a.max() - 1e-6) - x0), max(1, y1 - math.floor(b.min() + 1e-6))
                jj, ii = np.mgrid[0:h, 0:l] + .5
                f.u, f.v = u, v
                f.X, f.Y = np.floor(ii + x0).astype(int), np.floor(y1 - jj).astype(int)
                f.P = (x0 + ii)[..., None] * K[0] + (y1 - jj)[..., None] * K[1] + K[2]
                im = np.asarray(p(f), float)
                assert im.shape[:2] == (h, l), (m["nom"], im.shape)
                if im.shape[2] == 3:
                    im = np.dstack([im, np.full((h, l), 255.0)])
                R.append((im, np.column_stack([a - x0, y1 - b])))
        ordre = sorted(range(len(R)), key=lambda i: (-R[i][0].shape[0], -R[i][0].shape[1]))
        for C in (128, 256, 512, 1024):
            x = y = rang = 0
            place, ok = {}, True
            for i in ordre:
                h, l = R[i][0].shape[:2]
                if x + l + 2 > C:
                    x, y, rang = 0, y + rang, 0
                if y + h + 2 > C:
                    ok = False
                    break
                place[i] = (x + 1, y + 1)
                x, rang = x + l + 2, max(rang, h + 2)
            if ok:
                break
        assert ok, "atlas trop grand"
        T, self.uvs = np.zeros((C, C, 4)), []
        for i, (im, uv) in enumerate(R):
            (x, y), (h, l) = place[i], im.shape[:2]
            T[y - 1:y + h + 1, x - 1:x + l + 1] = np.pad(im, ((1, 1), (1, 1), (0, 0)), "edge")
            self.uvs.append(uv + [x, y])
        self.tex, self.C = np.clip(np.rint(T), 0, 255).astype("uint8"), C
        return self

    def rendu(self, yaw=30, pitch=12, taille=700, anim=None, t=0.0, cadre=None, fond=("5a1420", "170609"), ss=2, sol=True, silhouette=False):
        """Le rendu de la forge (mêmes arguments), avec un éclairage plus doux : l'ambiante laisse les blancs blancs, la lumière
        vient d'en haut à gauche de l'écran et suit la caméra (le dos n'est plus à l'ombre), le blanc pur ne s'assombrit pas.
        fond=None : image transparente (RGBA), l'ombre au sol comprise, à poser sur n'importe quel fond."""
        if not hasattr(self, "tex"):
            self.cuire()
        N, (lo, hi) = taille * ss, self._bornes()
        if cadre is None:
            cadre = ((lo + hi) / 2, max(np.linalg.norm((hi - lo)[[0, 2]]), hi[1] - lo[1]) * 1.12)
        c, H = np.array(cadre[0], float), cadre[1]
        V = matrice(pitch, 0, 0) @ matrice(0, 180 + yaw, 0)
        dist = H * 3.2
        f = dist * N / H
        proj = lambda P: (lambda q: np.stack([N / 2 + q[..., 0] * f / (dist - q[..., 2]), N / 2 - q[..., 1] * f / (dist - q[..., 2]), 1 / (dist - q[..., 2])], -1))((P - c) @ V.T)
        if fond is None:
            im, ombre = np.zeros((N, N, 3)), np.zeros((N, N))
        else:
            g1, g0 = rampe(fond[0])[0], rampe(fond[1])[0]
            yy, xx = np.mgrid[0:N, 0:N] / N - .5
            im = g0 + (g1 - g0) * np.clip(1.15 - np.hypot(xx, yy - .05) * 1.9, 0, 1)[..., None]
        zb, M_ = np.zeros((N, N)), self.pose(anim, t)
        L = matrice(0, -yaw * .85, 0) @ unit([.46, .74, -.49])
        monde = [(m["S"] @ M_[m["os"]][0].T + M_[m["os"]][1]) for m in self.mailles]
        if sol:                                                      # ombre douce au sol
            Pt = np.concatenate(monde)
            a, b = Pt.min(0), Pt.max(0)
            r = np.array([(b[0] - a[0]) * .46, (b[2] - a[2]) * .46])
            gx, gz = np.meshgrid(np.linspace(-1.5, 1.5, 420), np.linspace(-1.5, 1.5, 420))
            S0 = np.stack([gx * r[0] + (a[0] + b[0]) / 2, np.full_like(gx, lo[1] - .02), gz * r[1] + (a[2] + b[2]) / 2], -1)
            q = proj(S0)
            w = np.zeros((N // 4 + 1, N // 4 + 1))
            X, Y = np.clip(q[..., 0] // 4, 0, N // 4).astype(int), np.clip(q[..., 1] // 4, 0, N // 4).astype(int)
            np.maximum.at(w, (Y, X), np.clip(1.25 - np.hypot(gx, gz), 0, 1) * .75)
            w = np.asarray(Image.fromarray((w * 255).astype("uint8")).resize((N, N), Image.BICUBIC), float) / 255
            im = im * (1 - w[..., None] * .8)
            if fond is None:
                ombre = w * .8
        k = 0
        for m, S in zip(self.mailles, monde):
            q = proj(S)
            for idx, _ in m["F"]:
                uv, Q, W = self.uvs[k], q[idx], S[idx]
                k += 1
                n = normale(W)
                e = .79 + .27 * max(0, n @ L) + .03 * n[1]
                for j in range(1, len(idx) - 1):
                    A, U = Q[[0, j, j + 1]], uv[[0, j, j + 1]]
                    det = (A[1, 0] - A[0, 0]) * (A[2, 1] - A[0, 1]) - (A[1, 1] - A[0, 1]) * (A[2, 0] - A[0, 0])
                    if det >= -1e-9:
                        continue                                     # dos à la caméra
                    x0, x1 = max(0, int(A[:, 0].min())), min(N, int(A[:, 0].max()) + 2)
                    y0, y1 = max(0, int(A[:, 1].min())), min(N, int(A[:, 1].max()) + 2)
                    if x0 >= x1 or y0 >= y1:
                        continue
                    py, px = np.mgrid[y0:y1, x0:x1] + .5
                    b1 = ((px - A[0, 0]) * (A[2, 1] - A[0, 1]) - (py - A[0, 1]) * (A[2, 0] - A[0, 0])) / det
                    b2 = ((A[1, 0] - A[0, 0]) * (py - A[0, 1]) - (A[1, 1] - A[0, 1]) * (px - A[0, 0])) / det
                    b0 = 1 - b1 - b2
                    ok = (b0 >= -1e-6) & (b1 >= -1e-6) & (b2 >= -1e-6)
                    iz = b0 * A[0, 2] + b1 * A[1, 2] + b2 * A[2, 2]
                    ok &= iz > zb[y0:y1, x0:x1]
                    if not ok.any():
                        continue
                    z = np.where(iz == 0, 1, iz)
                    tu = (b0 * A[0, 2] * U[0, 0] + b1 * A[1, 2] * U[1, 0] + b2 * A[2, 2] * U[2, 0]) / z
                    tv = (b0 * A[0, 2] * U[0, 1] + b1 * A[1, 2] * U[1, 1] + b2 * A[2, 2] * U[2, 1]) / z
                    tx = self.tex[np.clip(tv, 0, self.C - 1).astype(int), np.clip(tu, 0, self.C - 1).astype(int)]
                    ok &= tx[..., 3] > 127
                    zb[y0:y1, x0:x1][ok] = iz[ok]
                    c_ = tx[..., :3][ok].astype(float)
                    im[y0:y1, x0:x1][ok] = [252, 246, 244.] if silhouette else np.where((c_ > 254).all(-1, keepdims=True), 255, np.minimum(255, c_ * e))
        if fond is None:                                             # réduction en couleurs prémultipliées : aucun liseré au bord
            a = np.where(zb > 0, 1.0, ombre)
            X = np.dstack([im * (zb > 0)[..., None], a * 255]).reshape(taille, ss, taille, ss, 4).mean((1, 3))
            X[..., :3] /= np.maximum(X[..., 3:] / 255, 1e-6)
            return Image.fromarray(np.clip(np.rint(X), 0, 255).astype("uint8"), "RGBA")
        return Image.fromarray(np.clip(im, 0, 255).astype("uint8")).resize((taille, taille), Image.LANCZOS)


def _vue(a):
    m, k = a
    return m.rendu(**k)


def _allege(m):
    """Copie sans les peintres (des fonctions ne passent pas d'un processus à l'autre)."""
    c = Mascotte(m.nom, m.D)
    c.oss, c.anims, c.tex, c.C, c.uvs = m.oss, m.anims, m.tex, m.C, m.uvs
    c.mailles = [{"os": q["os"], "nom": q["nom"], "S": q["S"], "F": [(f[0], None) for f in q["F"]]} for q in m.mailles]
    return c


def rendus(m, vues, processus=8):
    c = _allege(m)
    with ProcessPoolExecutor(min(processus, len(vues))) as ex:
        return list(ex.map(_vue, [(c, v) for v in vues]))


def planche(m, chemin, vues, colonnes=4, processus=8):
    """Plusieurs rendus côte à côte, avec l'éclairage de la mascotte."""
    I = rendus(m, vues, processus)
    n, t = min(colonnes, len(I)), I[0].width
    W = Image.new("RGB", (n * t, -(-len(I) // n) * t), (16, 6, 8))
    for i, a in enumerate(I):
        W.paste(a, ((i % n) * t, i // n * t))
    os.makedirs(os.path.dirname(os.path.abspath(chemin)), exist_ok=True)
    W.save(chemin)


# ───────────────────────────── formes ─────────────────────────────
def bague(c, w, e1, r1, r2=None, n=8, tour=.5, exposant=2.0):
    """Anneau de n points autour de l'axe w, premier rayon vers e1 ; à enchaîner dans le sens de w."""
    w, r2 = unit(w), r1 if r2 is None else r2
    e1 = unit(np.asarray(e1, float) - w * np.dot(e1, w))
    e2, P = np.cross(w, e1), []
    for i in range(n):
        a = 2 * math.pi * (i + tour) / n
        co, s = math.cos(a), math.sin(a)
        k = (abs(co) ** exposant + abs(s) ** exposant) ** (-1 / exposant)
        P.append(np.asarray(c, float) + r1 * co * k * e1 + r2 * s * k * e2)
    return np.array(P)


def bout(n, base=0, envers=False):
    """Bout plat d'une pièce à n pans, sans sommet central : n − 2 triangles au lieu de n."""
    P, F, k = [base + i for i in range(n)][::-1 if envers else 1], [], 1
    while k < n - 1:
        F.append([P[0]] + P[k:k + 3])
        k += 2
    return F


def peau_tendue(A, bouts=(False, False)):
    """Anneaux donnés de bas en haut, bouts plats sans sommet central."""
    n, r = len(A[0]), len(A)
    S, F = M.anneaux(A, False, False)
    return S, F + (bout(n, 0, True) if bouts[0] else []) + (bout(n, n * (r - 1)) if bouts[1] else [])


def manchon(chemin, rayons, n=6, haut=(0, 1, 0), plat=1.0, bouts=(False, True)):
    """Tube ; bouts : lesquels fermer (inutile s'ils sont cachés dans une autre pièce)."""
    S, F = M.tube(chemin, rayons, n, haut, False, plat)
    return S, F + (bout(n, 0, True) if bouts[0] else []) + (bout(n, n * (len(chemin) - 1)) if bouts[1] else [])


def membre(chemin, large, epais, n=4, haut=(0, 1, 0), bouts=(False, True)):
    """Tube à section réglée en chaque point : demi-côté « large » en travers de haut, « epais » le long de haut."""
    C, A = np.array(chemin, float), []
    for i, c in enumerate(C):
        t = unit(C[min(i + 1, len(C) - 1)] - C[max(i - 1, 0)])
        u = unit(np.cross(haut, t))
        v, k = np.cross(t, u), math.sqrt(2) if n == 4 else 1
        A.append([c + k * large[i] * math.cos(q) * u + k * epais[i] * math.sin(q) * v for q in (2 * math.pi * (j + .5) / n for j in range(n))])
    return peau_tendue(A, bouts)


def deplier(C, W, peintre, base=0, retourne=True):
    """Faces d'un membre carré, texture dépliée : f.X court le long de C (en texels), f.Y en travers, de 0 (bas) à W[i] − 1.
    peintre(i) : i = 0 dessus, 1 et 3 côtés, 2 dessous. Les traits filent donc d'un tronçon à l'autre sans marche."""
    s, F = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(np.array(C, float), axis=0), axis=1))]) * D, []
    for k in range(len(C) - 1):
        for i in range(4):
            q = [base + k * 4 + i, base + k * 4 + (i + 1) % 4, base + (k + 1) * 4 + (i + 1) % 4, base + (k + 1) * 4 + i]
            y0, y1 = (W[i], 0) if i == 1 and retourne else (0, W[i])
            F.append((q, peintre(i), {"uv": {q[0]: (s[k], y0), q[1]: (s[k], y1), q[2]: (s[k + 1], y1), q[3]: (s[k + 1], y0)}}))
    return F, s


def nappe(G, ep, dehors, dedans, bord):
    """Tissu épais : G[i][j] de haut en bas et de gauche à droite, vu de l'extérieur. dehors(i, j) → (peintre, options)."""
    G = np.array(G, float)
    h, l = G.shape[:2]
    N = np.zeros_like(G)
    for i in range(h - 1):
        for j in range(l - 1):
            n = normale([G[i, j], G[i + 1, j], G[i + 1, j + 1], G[i, j + 1]])
            for a, b in ((i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1)):
                N[a, b] += n
    N /= np.linalg.norm(N, axis=-1, keepdims=True)
    S = np.concatenate([G.reshape(-1, 3), (G - N * ep).reshape(-1, 3)])
    k, o, F = (lambda i, j: i * l + j), h * l, []
    for i in range(h - 1):
        for j in range(l - 1):
            q = [k(i, j), k(i + 1, j), k(i + 1, j + 1), k(i, j + 1)]
            F += [(q, *dehors(i, j)), ([a + o for a in q[::-1]], dedans, {"haut": (0, 1, 0)})]
    tour = [k(i, 0) for i in range(h)] + [k(h - 1, j) for j in range(1, l)] + [k(i, l - 1) for i in range(h - 2, -1, -1)] + [k(0, j) for j in range(l - 2, 0, -1)]
    for a, b in zip(tour, tour[1:] + tour[:1]):
        F.append(([b, a, a + o, b + o], bord, {"rang": S[b] - S[a]}))
    return S, F


def cote(forme, s):
    """La forme elle-même (côté droit) ou son reflet, peintres et axes de texture compris."""
    if s > 0:
        return forme
    F = []
    for f in forme[1]:
        if isinstance(f[0], (list, tuple, np.ndarray)):
            F.append((list(f[0])[::-1], f[1]) + tuple({k: (np.asarray(v[0], float) * [-1, 1, 1], v[1]) if k == "niveau" else np.asarray(v, float) * [-1, 1, 1] for k, v in o.items()} for o in f[2:]))
        else:
            F.append(list(f)[::-1])
    return np.array(forme[0], float) * [-1, 1, 1], F


def plein(c):
    return lambda f: np.broadcast_to(c, f.P.shape).copy()


def mat(r, base, lum=.7):
    return lambda f: f.ton(r, base, lum)


def tache(Q, L, dx=0.0, dy=0.0):
    """Tache dessinée dans le plan de la facette Q et posée ensuite sur toutes ses voisines ; L = ellipses (x, y, rx, ry)."""
    Q = np.array(Q, float)
    n = normale(Q)
    v = np.array([0, 1.0, 0]) - n * n[1]
    v = unit(v if np.linalg.norm(v) > .3 else np.array([0, 0, -1.0]) + n * n[2])
    u = np.cross(v, n)
    return Q.mean(0) + u * dx + v * dy, n, u, v, L


def dans_tache(P, t):
    c, _, u, v, L = t
    x, y = (P - c) @ u, (P - c) @ v
    k = np.zeros(x.shape, bool)
    for a, b, p, q in L:
        k |= (np.abs((x - a) / p) ** 2.4 + np.abs((y - b) / q) ** 2.4) < 1
    return k


def poser_taches(f, im, taches):
    """Grandes taches de peau : aplat un ton plus sombre, rangée basse marquée ; elles passent d'une facette à l'autre."""
    for t in taches:
        c, n = t[:2]
        if f.N @ n < .5:
            continue
        pres = np.abs((f.P - c) @ n) < 2.6
        k = dans_tache(f.P, t) & pres
        im[k] = PEAU[3]
        im[k & ~dans_tache(f.P - t[3] * T1, t)] = PEAU[2]
    return im


def peau(base=4.0, taches=(), lum=.8):
    """Peau menthe en aplats, avec ses grandes taches."""
    return lambda f: poser_taches(f, f.ton(PEAU, base, lum), taches)


def bandage(w, base=2.7, pas=4):
    """Bandes enroulées : tranches perpendiculaires à w (un peu penché sur l'axe du membre). Le filet d'ombre se calcule sur
    la position réelle : c'est le même d'une facette à l'autre, et il fait le tour du membre."""
    def p(f):
        im = f.ton(BANDE, base, .4)
        im[f.Y % pas == 0] = BANDE[1]
        return im
    return p, {"niveau": (unit(w), 0)}


# ───────────────────────────── tête ─────────────────────────────
#      y     rx    rz    cz
TETE = [(15.6, 7.4, 6.0, -.4), (17.1, 10.6, 8.7, -.6), (20.0, 11.2, 9.1, -.7), (22.7, 10.8, 8.4, -.5), (25.8, 9.2, 7.1, 0),
        (28.4, 6.6, 5.2, .4), (29.7, 3.2, 2.7, .6)]
ANG = [165, 126, 92, 71, 62, 48, 30, 10]
ANG = ANG + [-a for a in ANG[::-1]]                                   # degrés depuis l'avant, + vers le côté droit


def tour_tete(y, plus=0.0, ang=ANG):
    """Points de la tête à la hauteur y (nombre ou fonction de l'angle), écartés de « plus » (idem)."""
    P = []
    for a in ang:
        yy, e = (q(a) if callable(q) else q for q in (y, plus))
        rx, rz, cz = (np.interp(yy, [t[0] for t in TETE], [t[k] for t in TETE]) for k in (1, 2, 3))
        s, c = math.sin(math.radians(a)), math.cos(math.radians(a))
        k = (abs(s) ** 2.25 + abs(c) ** 2.25) ** (-1 / 2.25)
        P.append([(rx + e) * s * k, yy, cz - (rz + e) * c * k])
    return np.array(P)


def hors_tete(S, F, garde=.15):
    """Écarte les faces entièrement noyées dans la tête : elles tournent avec elle, on ne les verra jamais."""
    def dedans(p):
        if not 22.7 < p[1] < 29.0:
            return False
        a = math.degrees(math.atan2(p[0], -(p[2] - .1)))
        q = tour_tete(p[1], 0, [a])[0]
        return math.hypot(p[0], p[2] - .1) < math.hypot(q[0], q[2] - .1) - garde
    d = [dedans(np.asarray(p, float)) for p in S]
    return S, [f for f in F if not all(d[i] for i in (f[0] if isinstance(f[0], (list, tuple)) else f))]


def bouche(a):
    """Hauteur de la bouche selon l'angle ; au-delà des coins, la ligne redescend et sépare la peau de la gorge claire."""
    s = max(-1, min(1, a / 71))
    y = 18.95 + 1.75 * abs(s) ** 2.0 + .62 * math.sin(s * math.pi / 2) + .35 * max(0, s - .55) / .45
    if abs(a) > 71:
        y = np.interp(abs(a), [71, 92, 126, 165], [y, 19.3, 17.4, 16.7])
    return float(y)


FENTE = lambda a: float(np.interp(abs(a), [0, 48, 62, 71], [1, 1, .85, 0]))
Y_, Y_BANDEAU = np.array([0, 1.0, 0]), 23.55


def tete(m):
    n = len(ANG)
    A = [None, tour_tete(lambda a: bouche(a) - .30 * FENTE(a), lambda a: -.26 * FENTE(a)),
         tour_tete(lambda a: bouche(a) + .30 * FENTE(a), lambda a: .16 * FENTE(a)), tour_tete(22.7), tour_tete(25.8), tour_tete(28.4)]
    A[0] = tour_tete(lambda a: 15.6 + (bouche(a) - 15.6) * .38, lambda a: .30 + .85 * max(0, math.cos(math.radians(a))))
    S, F0 = M.anneaux(A, True, True)
    S[-2], S[-1] = np.array([0, 15.1, -.4]), np.array([0, 29.2, .5])
    i_ = lambda a: ANG.index(a)
    pan = lambda r, a: [A[r][i_(a)], A[r][(i_(a) + 1) % n], A[r + 1][(i_(a) + 1) % n], A[r + 1][i_(a)]]
    T = [tache(pan(2, 165), [(0, 0, 2.1, 1.35), (1.5, .75, 1.3, .95), (-1.5, -.7, 1.2, .8)], 1.2, .6),      # nuque
         tache(pan(2, -165), [(0, 0, 1.35, 1.1), (.8, -.6, .9, .7)], -.9, -.9),
         tache(pan(2, 126), [(0, 0, 1.5, 1.05), (.9, .6, .9, .7)], -1.6, .5),                                # tempes
         tache(pan(2, -92), [(0, 0, 1.7, 1.1), (-1.1, .65, 1.0, .75), (1.2, -.5, .8, .6)], .6, .9),
         tache(pan(4, 165), [(0, 0, 1.5, .8), (-1.0, .3, .8, .55)], -.4, .1),                                 # haut du crâne
         tache(pan(4, -126), [(0, 0, 1.3, .7), (.8, .2, .7, .5)], .2, 0),
         (np.array([-1.7, 29.0, 2.0]), Y_, np.array([1.0, 0, 0]), np.array([0, 0, -1.0]), [(0, 0, 1.35, .95), (.9, .6, .8, .6)]),
         (np.array([1.6, 29.0, -1.6]), Y_, np.array([1.0, 0, 0]), np.array([0, 0, -1.0]), [(0, 0, .95, 1.2), (-.5, .9, .6, .6)])]

    def p_crane(f):
        im = peau(4.0, T)(f)
        im[(f.Y < 0) & (f.Y >= -2)] = PEAU[3]                          # ombre du bandeau, deux texels
        return im

    def p_haut(i):
        """Rangée du museau : lèvre claire, narines."""
        a, b, a0, a1 = A[2][i], A[2][(i + 1) % n], ANG[i], ANG[(i + 1) % n]

        def p(f):
            im = peau(4.0, T)(f)
            if min(abs(a0), abs(a1)) < 62:
                im[f.dist(a, b) < 1.02 * T1] = PEAU[6]
            if a0 == 10:                                               # narines : deux fentes, un reflet dessus
                c = (a + b) / 2 + f.v * 2.05
                x, y = np.round((f.P - c) @ f.u * D - .5), np.floor((f.P - c) @ f.v * D)
                for sg in (0, 1):
                    k = (x >= (3 if sg else -6)) & (x < (6 if sg else -3))
                    im[k & (y == 0)] = PEAU[1]
                    im[k & (y == 1)] = PEAU[5]
            return im
        return p, {"rang": b - a}

    def p_bas(i):
        a, b, dedans = A[1][i], A[1][i + 1], abs(ANG[i]) <= 71 and abs(ANG[(i + 1) % n]) <= 71

        def p(f):
            im = f.ton(VENTRE, 3.0, .3)
            if dedans:
                im[f.dist(a, b) < 1.02 * T1] = VENTRE[4]
            return im
        return p, {"rang": b - a}
    F = []
    for q, f in enumerate(F0):
        r, i = q // n, q % n
        if r == 4 and i in (3, 4, 5, 9, 10, 11):                       # crâne sous les globes : jamais visible
            continue
        if r == 5:                                                     # dessous de la mâchoire
            F.append((f, mat(VENTRE, 2.4, .3)))
        elif r == 0:
            F.append((f, *(p_bas(i) if i < n - 1 else (mat(VENTRE, 3, .3), {"haut": (0, 1, 0)}))))
        elif r == 1:
            F.append((f, plein(PRUNE)))
        elif r == 2 and i < n - 1:
            F.append((f, *p_haut(i)))
        else:
            F.append((f, p_crane, {"niveau": (Y_, Y_BANDEAU)}) if r == 3 else (f, peau(4.0, T)))
    m.maille("tete", "tete", (S, F))

    # joues : deux petits ovales posés à la même hauteur, rangées horizontales quoi que fasse la bouche
    J = np.array([[int(c) for c in l] for l in "01111110 11111111 11111111 02222220".split()])[::-1]

    def p_joue(f):
        j = J[np.clip(f.Y, 0, J.shape[0] - 1), np.clip(f.X, 0, J.shape[1] - 1)]
        return np.dstack([np.where(j[..., None] == 2, ROSE[1] * .6 + ROSE[0] * .4, ROSE[1]), np.where(j > 0, 255.0, 0)])
    for s, k in ((1, "d"), (-1, "g")):
        i = i_(48) if s > 0 else i_(-30)
        Q = np.array([A[2][i], A[2][i + 1], A[3][i + 1], A[3][i]])
        no = normale(Q)
        v = unit(Y_ - no * no[1])
        u = np.cross(v, no)
        c = tour_tete(21.3, .0, [39 * s])[0]
        c = c + no * (max((Q - c) @ no) * .5 + .10)
        a, b = u * J.shape[1] * T1 / 2, v * J.shape[0] * T1 / 2
        m.maille("tete", "joue_" + k, ([c - a - b, c + a - b, c + a + b, c - a + b],
                 [([0, 1, 2, 3], p_joue, {"uv": {0: (0, 0), 1: (J.shape[1], 0), 2: J.shape[::-1], 3: (0, J.shape[0])}})]))

    # gorge : la poche claire sous le menton, dans une ombre pêche
    def p_gorge(f):
        im = plein(VENTRE[2])(f)
        im[f.Y >= 0] = (VENTRE[1] + VENTRE[2]) / 2
        return im
    m.maille("gorge", "gorge", peau_tendue([M.anneau(0, 14.9, -2.7, 4.9, 4.3, 8), M.anneau(0, 16.8, -2.6, 6.1, 5.5, 8)], (True, False)), p_gorge, niveau=(Y_, 15.5))


# ───────────────────────────── yeux ─────────────────────────────
OEIL = 4.0
OUVERTURE = {"d": (40, 13), "g": (29, 14)}                            # angle du bord de la paupière au repos, pente vers le nez
FERMETURE = 50                                                        # la paupière close descend à −50° : elle recouvre la paupière basse


def axe_oeil(s):
    return np.array([6.3 * s, 27.8, -3.6]), unit([.20 * s, .05, -1.0])


def oeil(m, s):
    k = "d" if s > 0 else "g"
    c, a = axe_oeil(s)
    h = unit(np.cross([0, 1, 0], a))                                   # vers −x : la droite de l'écran
    v = np.cross(a, h)
    cx, cy = (np.round(q * D) / D for q in (c @ h, c @ v))
    avant, incline = OUVERTURE[k]
    u = unit(np.cross(a, [0, 1, 0]))                                   # axe des tempes, vers +x, penché vers le nez
    w = np.cross(u, a)
    g = math.radians(incline * s)
    u, w = u * math.cos(g) + w * math.sin(g), w * math.cos(g) - u * math.sin(g)

    def p_blanc(f):
        """Le blanc de l'œil s'arrête à une paupière basse et à une paupière haute peintes sur le globe : œil clos, il n'en
        reste rien, de face comme de côté."""
        im = f.ton(VENTRE, 4.0, .4)
        t = np.degrees(np.arctan2((f.P - c) @ w, (f.P - c) @ a))
        im[(t < -44) | (t > 50)] = PEAU[4]
        return im

    def p_iris(f):
        x, y = f.P @ h - cx, f.P @ v - cy
        r = np.hypot(x, y)
        im = f.ton(VENTRE, 4.0, 0)
        im[r < 2.86] = IRIS[0]
        im[r < 2.60] = IRIS[2]
        im[(r < 2.60) & (y > .9)] = IRIS[1]
        im[r < 2.02] = IRIS[3]
        im[(r < 2.02) & (y > 1.1)] = IRIS[2]
        im[(r < 2.32) & (y < -.86)] = IRIS[4]
        im[(r < 2.02) & (y < -1.35)] = IRIS[5]
        x = x + s * T1                                                 # regard ramené d'un texel vers le nez
        i, j = np.abs(x) * D, np.abs(y) * D                            # pupille couchée, coins rabattus
        im[(i < 6) & (j < 3) & (i + j < 7.6)] = NUIT
        im[(x > -1.45) & (x < -.55) & (y > .28) & (y < 1.15)] = 255      # deux reflets inégaux, du côté de la lumière
        im[(x > .84) & (x < 1.44) & (y < -.55) & (y > -1.15)] = 255
        return im
    A = [bague(c + a * d, a, h, r, n=12) for d, r in ((.85, OEIL + .06), (2.05, OEIL * .915), (2.9, OEIL * .77))]
    S, F0 = peau_tendue(A, (False, True))
    m.maille("tete", "oeil_" + k, hors_tete(S, [(f, p_blanc if i < 24 else p_iris) for i, f in enumerate(F0)]), haut=v)

    # orbite : une vraie demi-sphère, tachée derrière ; la paupière glisse dessus sans marche
    A = [bague(c + a * d, a, h, r, n=12) for d, r in ((-2.75, OEIL * .74), (-1.0, OEIL * .975), (.85, OEIL + .06))]
    S, F0 = M.anneaux(A, True, False)
    S[-1] = c - a * 4.05
    T = [tache(np.array([S[i] for i in F0[4 if s > 0 else 1]]), [(0, 0, 1.25, .85), (.7 * s, .45, .7, .55)], 0, .2)]
    m.maille("tete", "orbite_" + k, hors_tete(S, F0), peau(3.9, T, .5))

    # paupière : coque qui tourne autour de l'axe des tempes ; l'arrière plonge dans l'orbite, si bien qu'il ne se soulève jamais
    lat, lon = [-90, -60, -30, 0, 30, 60, 90], [avant + 31 * i for i in range(5)]
    R1, R0 = OEIL + .66, OEIL + .12
    R = [R1, R1, R1, R1, OEIL - .04]
    pt = lambda r, t, q: c + u * r * math.sin(math.radians(q)) + (a * math.cos(math.radians(t)) + w * math.sin(math.radians(t))) * r * math.cos(math.radians(q))
    coin = lambda r, q: OEIL + .14 if abs(q) == 90 else r - .10 * (abs(q) == 60)      # tempes arrondies
    S = np.array([pt(coin(r, q), t, q) for r, t in zip(R, lon) for q in lat] + [pt(R0, avant, q) for q in lat])
    n, F = len(lat), []
    q = lambda i, j: S[[i * n + j + 1, i * n + j, (i + 1) * n + j, (i + 1) * n + j + 1]]
    T = [tache(q(2, 3 if s > 0 else 2), [(0, 0, 1.05, .75), (.6 * s, .4, .65, .5)], 0, .1),
         tache(q(0, 4 if s > 0 else 1), [(0, 0, .7, .45), (-.35 * s, .25, .45, .3)], 0, .28)]
    for i in range(len(lon) - 1):
        for j in range(n - 1):
            A0, B0 = S[i * n + j], S[i * n + j + 1]

            def pl(f, i=i, A0=A0, B0=B0):
                im = peau(4.0, T)(f)
                if i == 0:
                    im[f.dist(A0, B0) < 1.05 * T1] = PEAU[6]
                if i == 1:                                             # pli de la paupière ; œil clos, il devient le trait de l'œil
                    im[f.dist(A0, B0) < 2.05 * T1] = PEAU[0]
                return im
            F.append(([i * n + j + 1, i * n + j, (i + 1) * n + j, (i + 1) * n + j + 1], pl, {"rang": B0 - A0}))
    b = len(lon) * n
    F += [([j, j + 1, b + j + 1, b + j], plein(PRUNE)) for j in range(n - 1)]
    m.maille("paupiere_" + k, "paupiere_" + k, (S, F))
    m.axes = getattr(m, "axes", {}) | {"paupiere_" + k: u}


# ───────────────────────────── bandeau ─────────────────────────────
VOLUTE = """
.....#####....
....#######...
...###...###..
...##.....##..
...##.##..##..
...#####..##..
....###...##..
.........###..
############..
###########...
""".split()


def bandeau(m):
    y0, y1 = Y_BANDEAU, Y_BANDEAU + 9 * T1

    def p(f):
        im = f.ton(TISSU, 3.0, .4)
        if f.N[1] < -.8:
            return plein(TISSU[0])(f)
        im[f.Y == 8] = TISSU[4]                                        # ourlet haut éclairé, bas dans l'ombre
        im[f.Y == 0] = TISSU[2]
        a = np.abs(np.arctan2(f.P[..., 0], f.P[..., 2]))               # plis serrés vers le nœud, dans le dos
        im[(f.Y == 5) & (a < .95)] = TISSU[1]
        im[(f.Y == 3) & (a < .70)] = TISSU[1]
        return im
    A = [tour_tete(y0, -.2), tour_tete(y0, .50), tour_tete(y1, .26)]
    S, F = M.anneaux(A, False, False)
    m.maille("tete", "bandeau", (S, [f for q, f in enumerate(F) if q % len(ANG) != 7]), p, niveau=(Y_, y0))      # rien sous la plaque

    # plaque en nuage à trois lobes, couchée contre le front ; une seule volute gravée
    C = [(2.3, -7.6), (7.1, -6.5), (9.1, -3.9), (8.7, -.5), (6.3, 1.3), (6.8, 4.6), (4.0, 7.5)]   # contour, en texels
    C = [(x * T1 * 1.09, y * T1 * 1.09) for x, y in C + [(-x, y) for x, y in C[::-1]] + [(0, -6.4)]]
    r = matrice(20, 0, 0)
    cp = np.array([0, 25.05, -8.5])
    vy = r @ np.array([0, 1.0, 0])
    cp = cp + vy * ((round(cp @ vy * D - .5) + .5) / D - cp @ vy)       # au milieu d'une rangée de texels
    A = [np.array([(x * e, y * e, z) for x, y in C]) @ r.T + cp for e, z in ((1, 1.7), (1, .1), (.915, -.25))]
    S, F = M.anneaux(A, False, True)
    E = np.array([[q == "#" for q in l] for l in VOLUTE])
    nz = r @ np.array([0, 0, -1.0])

    def p_plaque(f):
        if f.N @ nz < .95:
            return f.ton(METAL, 2.6, 1.9)
        im = f.ton(METAL, 4, 0)
        q = (f.P - cp) @ r
        g = -q[..., 0] * .7 + q[..., 1]
        im[(g > 2.05) & (g < 2.6) & (q[..., 1] > .9)] = METAL[5]
        i, j = 5 - np.floor(q[..., 1] * D + .5).astype(int), np.floor(-q[..., 0] * D).astype(int) + 7
        ok = (i >= 0) & (i < E.shape[0]) & (j >= 0) & (j < E.shape[1])
        ok[ok] = E[i[ok], j[ok]]
        im[ok] = TISSU[1]
        return im
    m.maille("tete", "plaque", (S, [f[::-1] for f in F]), p_plaque, haut=vy)

    # nœud, pan droit et pan en volute
    m.maille("tete", "noeud_bandeau", manchon([NOEUD + (1.6, 0, -.2), NOEUD + (0, 0, .25), NOEUD + (-1.6, 0, -.2)], [.8, 1.45, .8], 5, bouts=(True, True)),
             mat(TISSU, 3.4, .7))

    def pan_bandeau(os_, C, L, pointe):
        """Bande de tissu le long de C, demi-largeurs L. La texture est dépliée d'un seul tenant : l'ourlet occupe les mêmes
        rangées du nœud jusqu'au bout. pointe : derniers tronçons sans ourlet, tout clairs."""
        C, L = np.array(C, float), np.array(L, float)
        k, T = len(C), np.array([unit(C[min(i + 1, len(C) - 1)] - C[max(i - 1, 0)]) for i in range(len(C))])
        W = np.array([unit(np.cross([.10, .05, 1.0], t)) for t in T])
        e = np.array([1 / max(.8, abs(np.dot(T[i], unit(C[min(i + 1, k - 1)] - C[min(i, k - 2)])))) for i in range(k)])      # onglets : largeur constante
        a, b = C + W * (L * e)[:, None], C - W * (L * e)[:, None]
        s = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(C, axis=0), axis=1))]) * D
        S, F0 = M.ruban(a, b, .34)
        F = []
        for q, f in enumerate(F0):
            i, sorte = min(q // 4, k - 2), q % 4

            def p(f, i=i):
                im = f.ton(TISSU, 3.2, .3)
                im[f.Y == 2] = TISSU[2]
                im[(f.Y < 2) | (f.Y > 5)] = OURLET[3]
                if i >= k - 1 - pointe:
                    im[:] = OURLET[3]
                    im[f.Y < 3] = OURLET[2]
                elif not pointe and i == k - 2:
                    im[f.X >= round(s[-1]) - 2] = OURLET[3]
                return im
            if q >= 4 * (k - 1) or sorte > 1:                          # tranches
                F.append((f, mat(OURLET, 2.0, .6), {"rang": C[i + 1] - C[i]}))
            else:
                F.append((f, p, {"uv": {j: (s[j % k], 4 + (1 if (j // k) % 2 else -1) * L[j % k] * D) for j in f}}))
        m.maille(os_, os_, (S, F))
    l0 = 4 / D
    pan_bandeau("pan_d", [NOEUD + (-.5, -.3, .3), (-2.7, 22.7, 10.1), (-4.9, 20.0, 11.1), (-5.9, 17.2, 11.7), (-7.7, 14.7, 12.6)], [l0] * 5, 0)
    c = np.array([-15.2, 29.0, 12.6])
    vol = []
    for i in range(10):
        a = math.radians(-80 - 39 * i)
        r_ = 3.6 - .23 * i
        vol.append(c + [r_ * math.cos(a), r_ * math.sin(a), -.05 * i])
    pan_bandeau("pan_g", [NOEUD + (-.6, .4, .3), (-4.0, 26.2, 10.4), (-7.6, 26.1, 11.5), (-11.2, 25.4, 12.3)] + vol, [l0] * 12 + [.74, .08], 2)


# ───────────────────────────── feuille ─────────────────────────────
def feuille(m):
    a = tour_tete(bouche(55), .1, [55])[0]
    dehors = np.array([math.sin(math.radians(55)), 0, -math.cos(math.radians(55))])
    t, vue = unit([.80, .56, -.26]), unit([.36, .12, -.92])
    nf = unit(vue - t * (vue @ t))
    la = np.cross(nf, t)                                               # largeur du limbe
    f0 = a + t * 2.0
    prof = [(0, .12), (1.1, 1.2), (2.6, 1.62), (4.4, 1.0), (5.9, .05)]
    mil = [f0 + t * l + nf * .28 * math.sin(l * .9) for l, _ in prof]

    def p(sg):
        def q(f):
            """Un aplat par moitié et la nervure centrale : rien d'autre à cette taille."""
            j = np.floor(np.abs((f.P - f0) @ la) * D).astype(int)
            im = plein(FEUILLE[3] if sg > 0 else FEUILLE[2])(f)
            im[j == 0] = FEUILLE[4] if sg > 0 else FEUILLE[1]
            return im
        return q
    for sg, nom in ((1, "limbe_haut"), (-1, "limbe_bas")):
        ext = [q + la * w * sg + nf * w * .30 for q, (_, w) in zip(mil, prof)]
        S, F = M.ruban(ext, mil, .16) if sg > 0 else M.ruban(mil, ext, .16)
        F = [f for i, f in enumerate(F) if i < 16 and i % 4 != (3 if sg > 0 else 2)]        # sans la tranche cachée de la nervure
        m.maille("feuille", nom, (S, F), p(sg), haut=t)
    # la tige sort d'entre les lèvres, puis se relève
    m.maille("feuille", "tige", manchon([a - dehors * 1.5, a + dehors * .55, f0 + t * .5], [.21, .25, .24], 4, bouts=(False, False)), mat(FEUILLE, 1.8, .8), haut=t)


# ───────────────────────────── tenue ─────────────────────────────
CORPS = [(8.3, 6.0, 5.1, -.1), (12.6, 6.2, 5.2, -.3), (17.5, 4.3, 3.6, .1)]


def devant_corps(x, y, plus=0.0):
    """Point de la surface du buste, côté ventre, à la verticale de (x, y)."""
    rx, rz, cz = (np.interp(y, [q[0] for q in CORPS], [q[k] for q in CORPS]) for k in (1, 2, 3))
    A = M.anneau(0, y, cz, rx, rz, 12, exposant=2.3)
    for p, q in zip(A, np.roll(A, -1, 0)):
        if min(p[2], q[2]) < cz + .1 and (p[0] - x) * (q[0] - x) <= 0 and p[0] != q[0]:
            z = p[2] + (q[2] - p[2]) * (x - p[0]) / (q[0] - p[0])
            if z < cz:
                return np.array([x, y, z - plus])
    return np.array([x, y, cz - plus])


def tenue(m):
    def p_buste(f):
        """Un aplat et l'ombre droite de la tête ; les faux plis verticaux faisaient bretelles."""
        im = f.ton(TISSU, 3.0, .3)
        x, y = f.P[..., 0], f.P[..., 1]
        im[f.Y >= 0] = TISSU[2]
        if f.N[2] < 0:
            v = (y > 12.0) & (np.abs(x - .3) < (y - 11.9) * .80)          # peau du col, bordée par les revers
            im[v] = VENTRE[3]
            im[v & (f.Y >= 0)] = VENTRE[2]
        return im
    m.maille("corps", "buste", M.anneaux([M.anneau(0, y, cz, rx, rz, 12, exposant=2.3) for y, rx, rz, cz in CORPS], False, False), p_buste, niveau=((0, 1, 0), 14.35))

    # revers : deux bandes de tissu, la gauche par-dessus
    for nom, X, plus in (("revers_d", (4.3, -1.35), .24), ("revers_g", (-3.9, 1.95), .46)):
        n = 5
        B = [[], []]
        for i in range(n):
            k = i / (n - 1)
            y = 16.6 + (10.6 - 16.6) * k
            x = X[0] + (X[1] - X[0]) * k
            for q, e in zip(B, (-.62, .62)):
                q.append(devant_corps(x + e, y, plus))
        A_, B_ = np.array(B[1]), np.array(B[0])
        S, F0 = M.ruban(A_, B_, .22)
        dedans = A_ if X[0] < 0 else B_

        def p(f, dedans=dedans):
            im = f.ton(OURLET, 2.8, .2)
            d = np.min([f.dist(dedans[i], dedans[i + 1]) for i in range(n - 1)], 0)
            im[d > 1.24 - 1.05 * T1] = OURLET[1]
            return im
        m.maille("corps", nom, (S, [f for i, f in enumerate(F0[:-2]) if i % 4 != (1 if normale(np.array(S)[F0[0]])[2] < 0 else 0)]), p, rang=A_[-1] - A_[0])

    # basque évasée à plis francs : ombre droite sous la corde, liseré, ourlet
    NJ = 14

    def jupe(y, rx, rz, creux):
        A = M.anneau(0, y, -.1, rx, rz, NJ, exposant=2.3)
        A[::2] = (A[::2] - [0, y, -.1]) * [1 - creux, 1, 1 - creux] + [0, y, -.1]
        return A
    bas, haut = jupe(6.1, 7.7, 6.7, .08), jupe(10.1, 6.2, 5.3, 0)
    ligne = bas + (haut - bas) / np.linalg.norm(haut - bas, axis=1)[:, None] * .85
    S, F0 = peau_tendue([bas, ligne, haut], (True, False))

    def p_basque(creux):
        def p(f):
            im = plein(TISSU[2] if creux else TISSU[3])(f)
            im[f.Y == 2] = TISSU[3] if creux else TISSU[4]
            im[f.Y >= 7] = TISSU[1]
            return im
        return p
    F = [(f, plein(OURLET[2 if q % 2 else 3]) if q < NJ else p_basque(q % 2) if q < 2 * NJ else plein(TISSU[0])) for q, f in enumerate(F0)]
    m.maille("corps", "basque", (S, F), niveau=((0, 1, 0), 6.95))


def torsade(f, rang, pas, sombre, clair=()):
    """Torsade sur une bande dépliée : même pente et même pas partout, le trait sombre file d'une face à l'autre."""
    k = (f.X - f.Y - rang) % pas
    im = plein(CORDE[2])(f)
    im[np.isin(k, clair)] = CORDE[3]
    im[np.isin(k, sombre)] = CORDE[1]
    return im


def ceinture(m):
    n, k, r = 12, 6, 4 * T1                                            # tore dont chaque facette fait quatre rangées de texels
    A = []
    for j in (4, 5, 0, 1):
        b = 2 * math.pi * (j + .5) / k
        e = r * math.cos(b) - (.42 if j == 1 else 0)                   # le bord du haut rentre dans le buste : pas de fente
        A.append(M.anneau(0, 10.4 + r * math.sin(b), -.2, 6.35 + e, 5.4 + e, n, exposant=2.3))
    S = np.concatenate(A)
    s = np.concatenate([[0], np.cumsum(np.linalg.norm(np.roll(A[1], -1, 0) - A[1], axis=1))])
    s *= round(s[-1] * D / 8) * 8 / s[-1]                              # en texels, un nombre entier de torons sur le tour
    F = []
    for j in range(3):
        for i in range(n):
            f = [j * n + i, j * n + (i + 1) % n, (j + 1) * n + (i + 1) % n, (j + 1) * n + i]
            F.append((f, lambda f, j=j: torsade(f, 4 * j, 8, (0, 1), (4, 5) if j == 1 else ()),
                      {"uv": {f[0]: (s[i], 0), f[1]: (s[i + 1], 0), f[2]: (s[i + 1], 4), f[3]: (s[i], 4)}}))
    m.maille("corps", "corde", (S, F))

    # nœud : une passe serrée autour de la corde, presque unie
    def p_noeud(f):
        im = f.ton(CORDE, 2.6, .5)
        im[np.abs(f.P[..., 0] - 2.6) < T1 * .55] = CORDE[1]
        return im
    m.maille("corps", "noeud", manchon([(1.35, 10.4, -6.7), (2.6, 10.4, -7.05), (3.85, 10.4, -6.5)], [.95, 1.5, .95], 6, bouts=(True, True)), p_noeud, haut=(1, 0, 0))
    for os_, C in (("corde_d", [(3.1, 9.8, -7.0), (3.9, 8.5, -7.8), (4.1, 7.2, -7.9)]), ("corde_g", [(2.1, 9.8, -7.1), (1.6, 8.2, -7.7), (1.55, 6.5, -7.8)])):
        C = np.array(C)
        S, _ = membre(C, [2 * T1] * 3, [2 * T1] * 3, haut=(0, 0, -1), bouts=(False, False))
        m.maille(os_, os_, (S, deplier(C, [4] * 4, lambda i: lambda f: torsade(f, 0, 4, (0,)), retourne=False)[0]))
        x, y, z = C[-1]
        A = [M.anneau(x, y + dy, z, r_, r_, 5) for dy, r_ in ((-2.0, 1.1), (-.3, .84), (-.3, 1.04), (.4, .96))]

        def p(f, y=y):
            if f.Q[:, 1].min() > y - .4:                               # bague d'or : fil clair en haut, ombre en bas
                im = f.ton(OR, 2.0, .8)
                im[f.Y >= 1] = OR[3]
                return im
            im = f.ton(CORDE, 2.6, 0)                                  # houppe : un fil d'ombre au milieu de chaque facette
            im[f.Y == -1] = CORDE[1]
            im[(np.abs((f.P - f.Q.mean(0)) @ f.u) < T1 * .55) & (f.Y < -2)] = CORDE[1]
            return im
        m.maille(os_, os_ + "_gland", peau_tendue(A, (True, True)), p, niveau=((0, 1, 0), y - .3))


# ───────────────────────────── cape ─────────────────────────────
# l'emblème Reborn en 28 texels, retouché à la main : quatre volutes ouvertes, aucun îlot
EMBLEME_28 = """
.............####...........
...........########.........
..........##########........
..........####...###........
..........###..#..##........
......#######..#####........
....#########...###.####....
...###########.....######...
..#####....##############...
..###.......##############..
.###..#####..######...#####.
.##..#######.....#..#..####.
.##.###########..####..####.
.#..############..##..#####.
...#####....####.....######.
...####..#..####.#########..
...####..##.#############...
...####..###############....
...#####..####.....#####....
....#####.....####..####....
.....########.####..####....
......#######.##....####....
.......#########...#####....
........###############.....
.........##############.....
..........############......
............########........
............................
""".split()


def cape(m):
    Y0, Z0, Y1, Z1 = 17.0, 4.3, 5.2, 9.4                               # panneau du dos parfaitement plan : il porte l'emblème
    zc = lambda y: Z0 + (Y0 - y) * (Z1 - Z0) / (Y0 - Y1)
    ligne = lambda y, x1, x2, y2, dz: [(-x2, y2, zc(y2) - dz), (-x1, y, zc(y)), (x1, y, zc(y)), (x2, y2, zc(y2) - dz)]
    yk = 6.95                                                          # sous l'emblème, le tissu se relève vers l'arrière
    bas = [(-8.5, 6.55, 7.9), (-5.35, 5.45, zc(yk) + 1.45), (5.35, 5.45, zc(yk) + 1.45), (8.5, 6.55, 7.9)]
    G = np.array([ligne(Y0, 3.9, 5.6, 16.4, 2.2), ligne(yk, 4.95, 7.5, 7.95, 2.0), bas], float)
    d = G[1] - G[2]
    G = np.concatenate([G[:2], [G[2] + d / np.linalg.norm(d, axis=-1, keepdims=True) * .95], G[2:]])
    nr = unit([0, Z1 - Z0, Y0 - Y1])
    vh = unit(np.array([0, 1, 0]) - nr * nr[1])
    E = np.array([[c == "#" for c in l] for l in EMBLEME_28])
    n = len(E)
    clos = lambda E: np.maximum.accumulate(E, 1) & np.maximum.accumulate(E[:, ::-1], 1)[:, ::-1]
    creux = clos(E) & clos(E.T).T & ~E                                 # le fond des volutes, assombri d'un bloc
    cb = round(np.array([0, 11.1, zc(11.1)]) @ vh * D)

    def p_dos(f):
        im = plein(TISSU[3])(f)
        im[f.P[..., 1] > 15.1] = TISSU[2]                              # ombre de la tête
        i, j = cb + n // 2 - 1 - f.Y, f.X + n // 2
        ok = (i >= 0) & (i < n) & (j >= 0) & (j < n)
        for q, c in ((creux, TISSU[0]), (E, OURLET[4])):
            k = ok.copy()
            k[ok] = q[i[ok], j[ok]]
            im[k] = c
        return im

    def p_cote(c, r):
        a, b = G[r, 1 if c == 0 else 2], G[r + 1, 1 if c == 0 else 2]    # la couture avec le panneau du dos

        def p(f):
            im = plein(TISSU[2])(f)
            im[f.dist(a, b) < 1.02 * T1] = TISSU[4]
            return im
        return p, {"haut": a - b}

    def dehors(i, j):
        if i == 2:
            return plein(OURLET[3]), {"rang": G[3, j + 1] - G[3, j]}
        if j != 1:
            return p_cote(j, 0) if i == 0 else (plein(TISSU[2]), {"haut": (0, 1, 0)})
        return (p_dos if i == 0 else plein(TISSU[3])), {"haut": (0, 1, 0)}
    m.maille("cape", "cape", nappe(G, .35, dehors, plein(TISSU[1]), mat(OURLET, 2.4, .4)))


# ───────────────────────────── sabre ─────────────────────────────
def sabre(m):
    a, b = np.array([-10.3, 7.5, 6.6]), np.array([-7.2, 13.1, -10.6])   # bouterolle derrière, pommeau devant
    ax, L = unit(b - a), np.linalg.norm(b - a)
    pt = lambda k: a + ax * k
    lac = (0 - a)[2] / ax[2]                                            # le lacet, sur la hanche
    c1 = L - 7.2                                                       # garde

    def p_fourreau(f):
        q = (f.P - a) @ ax
        im = f.ton(LAQUE, 1.6, 1.3)
        im[q < 1.6] = f.ton(OR, 2.4, .9)[q < 1.6]
        im[(q > 1.6) & (q < 1.6 + T1)] = LAQUE[0]
        k = q > c1 - 1.3
        im[k] = f.ton(OR, 2.4, .9)[k]
        im[(q > c1 - 1.3 - T1) & ~k] = LAQUE[0]
        return im
    m.maille("sabre", "fourreau", manchon([pt(0), pt(.45), pt(c1)], [.7, 1.1, 1.22], 6, plat=.76, bouts=(True, False)), p_fourreau, haut=ax)

    def poli(r, bord, coeur):
        """Bout plat : bord poli, plat, creux, en cernes octogonaux."""
        def p(f):
            im = f.ton(OR, 2.3, 1.1)
            if abs(f.N @ ax) > .9:
                q = f.P - a
                d = np.max([q @ (f.u * math.cos(k) + f.v * math.sin(k)) for k in (math.pi * i / 4 for i in range(8))], 0)
                im = plein(OR[2])(f)
                im[d > r - bord * T1] = OR[3]
                im[d < coeur * T1] = OR[1]
            return im
        return p
    m.maille("sabre", "garde", manchon([pt(c1 - .1), pt(c1 + .45)], [1.62, 1.62], 8, bouts=(True, True)), poli(1.5, 1.2, 3.6))

    def p_poignee(c):
        def p(f):
            """Tresse : un losange clair (1, 3, 5, 3, 1 texels) tous les six, cerné de sombre et centré ; dessous uni."""
            i, j = f.X % 6, np.abs(f.Y - 2)
            large = np.array([0, 1, 2, 1, 0, -1])[i]
            im = plein(TISSU[2])(f)
            im[j == large + 1] = TISSU[1]
            if c != 2:
                im[j <= large] = OURLET[2]
            return im
        return p
    C, g = [pt(c1 + .4), pt(L - .7)], [2.5 * T1] * 2
    m.maille("sabre", "poignee", (membre(C, g, g)[0], deplier(C, [5] * 4, p_poignee)[0]))
    m.maille("sabre", "pommeau", manchon([pt(L - 1.0), pt(L + .1)], [1.32, 1.15], 6, bouts=(True, True)), poli(1.0, 1.1, 0))
    # le lacet lilas qui tient le fourreau à la corde
    m.maille("sabre", "lacet", manchon([pt(lac - .6), pt(lac + .6)], [1.62, 1.62], 6, plat=.86, bouts=(True, True)), mat(OURLET, 2.4, .9), haut=ax)


# ───────────────────────────── jambes ─────────────────────────────
def jambe(m, s):
    k = "d" if s > 0 else "g"
    S, F0 = peau_tendue([M.anneau(4.35, 4.1, .1, 2.3, 2.4, 8), M.anneau(4.2, 4.95, .1, 2.48, 2.6, 8), M.anneau(3.0, 9.4, 0, 2.9, 3.2, 8)], (True, False))

    def p_culotte(f):
        im = plein(TISSU[2])(f)
        im[f.Y >= 2] = TISSU[1]                                        # ombre de la basque
        return im
    F = [(f, mat(OURLET, 2.4, .4) if q < 8 else p_culotte if q < 16 else plein(TISSU[0])) for q, f in enumerate(F0)]
    m.maille("cuisse_" + k, "culotte_" + k, cote((S, F), s), niveau=((0, 1, 0), 4.95))
    # bandage évasé en bas : il coiffe franchement le pied, d'un seul bord
    p, o = bandage([.16, 1, -.10])
    S, F0 = peau_tendue([M.anneau(4.45, 1.6, .55, 2.12, 2.12, 8), M.anneau(4.35, 4.6, .2, 1.9, 1.95, 8)])
    m.maille("cuisse_" + k, "jambe_" + k, cote((S, [(f, p, o) for f in F0] + [(f, plein(BANDE[0])) for f in bout(8, 0, True)]), s))
    # la cheville : elle bouche le jour entre bandage et pied quand le pied bascule
    m.maille("cuisse_" + k, "cheville_" + k, cote(peau_tendue([M.anneau(4.45, .95, .5, 1.1, 1.1, 6), M.anneau(4.45, 2.1, .55, 1.6, 1.6, 6)], (True, False)), s), plein(PEAU[2]))

    # pied palmé : trois doigts à bout rond, deux palmures nervurées
    c0 = np.array([0, .55])
    doigts = [(unit([3.75, -6.6]), 7.3), (np.array([0, -1.0]), 8.0), (unit([-3.7, -6.5]), 7.2)]
    trois = lambda d, l: [c0 + d * (l - .95) + np.array([-d[1], d[0]]) * 1.1, c0 + d * l, c0 + d * (l - .95) - np.array([-d[1], d[0]]) * 1.1]
    creux = [c0 + unit(doigts[i][0] + doigts[i + 1][0]) * 5.0 for i in (0, 1)]
    talon = [(-1.7, .95), (-.97, 2.53), (.97, 2.53), (1.7, .95)]
    C = np.array(trois(*doigts[0]) + [creux[0]] + trois(*doigts[1]) + [creux[1]] + trois(*doigts[2]) + talon)
    n = len(C)
    U = (C - c0) / np.linalg.norm(C - c0, axis=1)[:, None]
    etage = lambda y, Q: np.column_stack([Q[:, 0], np.full(len(Q), y), Q[:, 1]])
    E = [etage(0, C), etage(.95, c0 + (C - c0) * .955), etage(2.35, c0 + U * 1.35)]
    r, o0 = matrice(0, -16, 0), np.array([4.45, 0, 0])
    S, F0 = M.anneaux([e @ r.T + o0 for e in E], True, False)
    S = np.array(S)
    S[-1] = np.array([0, 0, -1.6]) @ r.T + o0                          # la semelle s'ouvre depuis un point d'où l'on voit tout le contour
    palme = {2, 3, 6, 7}

    def dessus(i):
        def p(f):
            q = ((f.P * [s, 1, 1] - o0) @ r)[..., [0, 2]] - c0
            im = plein(PEAU[3] if i in palme else PEAU[4])(f)
            if i in palme:                                             # une nervure droite au milieu de chaque pan de palmure
                im[(np.abs((f.P - f.Q.mean(0)) @ f.u) < T1 * .52) & (np.hypot(*np.moveaxis(q, -1, 0)) > 2.4)] = PEAU[2]
            elif i // 4 < 3 and i % 4 < 2:                             # pastille au bout du doigt : le bord droit, en travers du doigt
                d, l = doigts[i // 4]
                im[q @ d > l - 2.1 - T1] = PEAU[3]
                im[q @ d > l - 2.1] = PEAU[5]
            return im
        return p
    F = []
    for q, f in enumerate(F0):
        i, e = q % n, q // n
        if e == 2:
            F.append((f, plein(PEAU[1])))
        elif e == 0:
            F.append((f, plein(PEAU[2 if i in palme else 3]), {"rang": S[f[1]] - S[f[0]]}))
        else:
            axe = doigts[i // 4][0] if i // 4 < 3 and i % 4 < 2 else None
            F.append((f, dessus(i), {"haut": S[f[3]] + S[f[2]] - S[f[0]] - S[f[1]] if axe is None else -np.array([axe[0], 0, axe[1]]) @ r.T}))
    m.maille("pied_" + k, "pied_" + k, cote((S, F), s))


# ───────────────────────────── bras ─────────────────────────────
BRAS_D = [(5.0, 15.3, .3), (12.4, 13.1, 3.4), (9.35, 10.2, 1.7)]        # main sur la hanche
BRAS_G = [(-5.0, 15.3, .1), (-10.6, 13.3, -.9), (-14.2, 13.5, -3.6)]    # pouce levé


def bras(m, k, B):
    a, b, c = (np.array(q, float) for q in B)
    t, L = unit(b - a), np.linalg.norm(b - a)
    l = L * .66
    e1 = (0, 1, 0)
    A = [bague(a + t * d, t, e1, r, n=7) for d, r in ((-.9, 1.7), (l - .8, 2.02), (l, 2.12), (l, 1.76))]
    S, F0 = M.anneaux(A, False, True)
    S[-1] = a + t * (l - 1.6)                                          # l'intérieur de la manche s'enfonce

    def p_manche(f):
        im = f.ton(TISSU, 2.9, .9)
        im[f.Y == -3] = f.ton(TISSU, 3.9, .9)[0, 0]                    # liseré, comme sur la basque
        return im
    F = [(f, (p_manche, mat(OURLET, 2.7, .6), mat(OURLET, 2.6, .4), plein(TISSU[0]))[min(q // 7, 3)]) for q, f in enumerate(F0)]
    F = [g if i >= 21 else (*g, {"niveau": (t, (a + t * (l - .8)) @ t)}) if i < 14 else g for i, g in enumerate(F)]
    m.maille("bras_" + k, "manche_" + k, (S, F), haut=t)
    m.maille("bras_" + k, "coude_" + k, manchon([a + t * (l - 1.6), b - t * .3, b + t * .95], [1.15, 1.3, .95], 6), peau(4.0), haut=t)
    w = unit(c - b)
    L2 = np.linalg.norm(c - b)
    r_ = 1.15 if k == "g" else 0                                       # à gauche, le bandage s'arrête avant le poing
    S, F0 = manchon([b - w * .3, b + w * L2 * .32, c + w * (.1 - r_), c + w * (.3 - r_)], [.8, 1.2, 1.55, 1.38], 6, haut=t)
    if r_:
        m.maille("main_g", "poignet_g", manchon([c - w * 1.2, c], [1.05, 1.15], 6, haut=t, bouts=(False, False)), peau(4.0), haut=t)
    p, o = bandage(w + np.cross(w, [0, .16, .1]))
    m.maille("avant_bras_" + k, "avant_bras_" + k, (S, [(f, peau(4.0), {"haut": w}) if q < 6 else (f, p, o) for q, f in enumerate(F0)]))


def doigt(m, os_, nom, C, large, epais, haut):
    """Doigt à section carrée : dessus clair, trait sombre d'un texel en bas, pastille claire au bout, cernée d'un texel."""
    C = [np.array(q, float) for q in C]
    t, b, haut = unit(C[-1] - C[-2]), C[-1], np.asarray(haut, float)
    n = len(C) - 1
    C = C[:-1] + [b - t * .12, b + t * .5]
    S, F = membre(C, [large] * n + [large * 1.12, large * .72], [epais] * n + [epais * 1.2, epais * .72], haut=haut)

    def p(i):
        def q(f):
            im, x = f.ton(PEAU, 4.0, .8), f.X - round(s[-1])
            im[x >= -4] = PEAU[3]
            im[x >= -3] = f.ton(PEAU, 5.0, .6)[0, 0]
            if i in (1, 3):
                im[f.Y == 0] = PEAU[2]
            return im
        return q
    W = [round(2 * large * D), round(2 * epais * D)] * 2
    F, s = deplier(C, W, p)
    if nom.startswith("doigt_g"):                                     # doigts repliés : leur racine se voit de dos
        F += [(f, peau(4.0)) for f in bout(4, 0, True)]
    m.maille(os_, nom, (S, F + [(f, plein(PEAU[5])) for f in bout(4, 4 * (len(C) - 1))]))


RECUL = 15                                                            # la main droite, reculée autour de la taille pour dégager le nœud


def sur_taille(g, y, e):
    """Point autour de la taille : g = angle depuis +x vers l'avant, e = écart à la corde."""
    g = math.radians(g - RECUL)
    return np.array([(7.4 + e) * math.cos(g), y, -.2 - (6.45 + e) * math.sin(g)])


def main_hanche(m):
    c, sur = np.array(BRAS_D[2]), sur_taille
    m.maille("main_d", "paume_d", membre([c + (.1, 0, .1), sur(10, 9.95, .95), sur(25, 9.8, .66)], [.62, .8, .66], [.85, 1.55, 1.72]),
             peau(4.0))
    for i, (y0, y1, g) in enumerate(((10.95, 11.25, 47), (9.8, 9.7, 51), (8.68, 8.2, 46))):
        doigt(m, "main_d", "doigt_d%d" % (i + 1), [sur(20, y0 * .8 + 9.8 * .2, .72 + .08 * (i == 1)), sur(36, (y0 + y1) / 2, .70 + .08 * (i == 1)), sur(g, y1, .62)], .50, .56, (0, 1, 0))
    doigt(m, "pouce_d", "pouce_d", [sur(9, 10.35, 1.05), sur(-6, 10.75, 1.05), sur(-17, 10.9, .9)], .50, .56, (0, 1, 0))


def pouce_leve(m):
    """Le poing vu côté paume : trois doigts repliés, empilés, et un pouce court qui part du poignet et s'incline vers l'extérieur."""
    g, r = np.array(BRAS_G[2]) + (-1.0, .45, -.9), matrice(0, -30, 0) @ matrice(0, 0, 9)
    ici, haut = (lambda *q: g + r @ np.array(q, float)), r @ np.array([0, 1.0, 0])
    m.maille("main_g", "poing", membre([ici(0, -1.82, .35), ici(0, 1.75, .35)], [1.75, 1.6], [1.25, 1.2], haut=r @ np.array([0, 0, -1.0]), bouts=(True, True)),
             lambda f: f.ton(PEAU, 2.0 if f.N @ (r @ np.array([0, 0, -1.0])) > .7 else 4.0, .8))
    for i, (y, x) in enumerate(((1.12, 1.15), (-.14, 1.35), (-1.40, 1.0))):
        doigt(m, "main_g", "doigt_g%d" % (i + 1), [ici(-1.55, y, 1.0), ici(-1.75, y, -1.15), ici(x, y, -1.35)], .62, .56, haut)
    C = [ici(.95, .9, .2), ici(.72, 2.35, .05), ici(.22, 3.3, -.02), ici(-.25, 4.05, .05)]

    def p_pouce(f):
        im = f.ton(PEAU, 4.0, .8)
        return im
    m.maille("main_g", "pouce_g", membre(C, [1.15, .92, 1.12, .66], [1.0, .82, .70, .42], 6, haut=r @ np.array([0, 0, -1.0])), p_pouce, haut=C[2] - C[0])


# ───────────────────────────── animations ─────────────────────────────
def tourne(axe, deg):
    """Matrice d'une rotation autour d'un axe quelconque."""
    x, y, z = unit(axe)
    a, K = math.radians(deg), np.array([[0, -z, y], [z, 0, -x], [-y, x, 0]])
    return np.eye(3) + math.sin(a) * K + (1 - math.cos(a)) * K @ K


def axe_angle(R):
    a = math.degrees(math.acos(np.clip((np.trace(R) - 1) / 2, -1, 1)))
    v = np.array([R[2, 1] - R[1, 2], R[0, 2] - R[2, 0], R[1, 0] - R[0, 1]])
    return (unit(v), a) if np.linalg.norm(v) > 1e-9 else (np.array([1.0, 0, 0]), a)


def entre(a, b):
    """Plus petite rotation qui amène la direction a sur b."""
    a, b = unit(a), unit(b)
    return tourne(np.cross(a, b), math.degrees(math.acos(np.clip(a @ b, -1, 1))))


def part(R, k):
    """Fraction k d'une rotation."""
    v, a = axe_angle(R)
    return tourne(v, a * k)


def angles(L):
    """Suite de matrices → angles x, y, z de Blockbench, sans saut d'un tour entre deux clés."""
    S, avant = [], np.zeros(3)
    for R in L:
        y = math.asin(np.clip(-R[2, 0], -1, 1))
        q = np.degrees([math.atan2(R[2, 1], R[2, 2]), y, math.atan2(R[1, 0], R[0, 0])])
        C = [q, np.array([q[0] + 180, 180 - q[1], q[2] + 180])]
        C = [c - 360 * np.round((c - avant) / 360) for c in C]
        avant = min(C, key=lambda c: np.abs(c - avant).sum())
        S.append(avant)
    return S


def courbe(*K):
    """Valeur amortie entre des clés (instant, valeur) ; la valeur peut être un triplet."""
    T, V = [k[0] for k in K], [np.asarray(k[1], float) for k in K]

    def f(t):
        if t <= T[0]:
            return V[0]
        for i in range(len(T) - 1):
            if t <= T[i + 1]:
                k = (t - T[i]) / (T[i + 1] - T[i])
                return V[i] + (V[i + 1] - V[i]) * k * k * (3 - 2 * k)
        return V[-1]
    return f


def animations(m):
    grille = lambda d, pas, *plus: sorted({round(d * i / round(d / pas), 4) for i in range(round(d / pas) + 1)} | set(plus))
    piste = lambda T, f: [(t, tuple(np.broadcast_to(f(t), 3))) for t in T]

    def paupieres(T, d, g):
        """d, g : fermeture de chaque paupière (0 = repos, 1 = close, négatif = grand ouvert)."""
        P = {}
        for k, f, total in (("d", d, OUVERTURE["d"][0] + FERMETURE), ("g", g, OUVERTURE["g"][0] + FERMETURE)):
            P["paupiere_" + k] = {"rotation": list(zip(T, map(tuple, angles([tourne(m.axes["paupiere_" + k], -total * float(f(t))) for t in T]))))}
        return P

    # ── repos : respiration, gorge, clignement, tissus en retard ──
    d = 3.6
    o = lambda t, retard, n=1: math.sin(2 * math.pi * n * t / d - retard) + math.sin(retard)      # nul à t = 0
    T = grille(d, .15)
    P = {"corps": {"position": piste(T, lambda t: (0, .20 * o(t, 0), 0)), "rotation": piste(T, lambda t: (.7 * o(t, .3), 0, 0))},
         "tete": {"rotation": piste(T, lambda t: (-1.0 * o(t, .8), 1.4 * o(t, .5), .9 * o(t, 1.2)))},
         "bras_g": {"rotation": piste(T, lambda t: (0, 1.2 * o(t, .7), -1.6 * o(t, .5)))},
         "main_g": {"rotation": piste(T, lambda t: (2.0 * o(t, 1.0), 0, -1.5 * o(t, .9)))},
         "bras_d": {"rotation": piste(T, lambda t: (0, 0, .7 * o(t, .5)))},
         "cape": {"rotation": piste(T, lambda t: (-1.3 * (1 + math.sin(2 * math.pi * t / d - math.pi / 2)) - .5 * o(t, .9, 2), 0, .9 * o(t, .9)))},
         "sabre": {"rotation": piste(T, lambda t: (.8 * o(t, .7), 0, 0))},
         "corde_d": {"rotation": piste(T, lambda t: (1.3 * (math.sin(2 * math.pi * t / d - 1.6) - math.sin(-1.6)), 0, 2.4 * o(t, .9)))},
         "corde_g": {"rotation": piste(T, lambda t: (1.5 * (math.sin(2 * math.pi * t / d - 1.9) - math.sin(-1.9)), 0, 2.8 * o(t, 1.3)))},
         "pan_g": {"rotation": piste(T, lambda t: (0, 4.5 * o(t, .9) + 2.0 * o(t, .4, 2), 2.6 * o(t, 1.5) + 1.2 * o(t, .8, 2)))},
         "pan_d": {"rotation": piste(T, lambda t: (0, 5.5 * o(t, 1.4) + 2.4 * o(t, .9, 2), 3.2 * o(t, 1.9) + 1.6 * o(t, 1.2, 2)))},
         "feuille": {"rotation": piste(T, lambda t: (0, 2.5 * o(t, .6), 3.0 * o(t, 1.1) + 1.4 * o(t, .5, 2)))}}
    T3 = grille(d, .1)
    pouls = lambda t: ((1 - math.cos(2 * math.pi * 3 * t / d)) / 2) ** 1.6
    P["gorge"] = {"scale": piste(T3, lambda t: (1 + .05 * pouls(t), 1 + .10 * pouls(t), 1 + .17 * pouls(t)))}
    clin = courbe((0, 0), (1.62, 0), (1.70, 1), (1.76, 1), (1.90, 0), (d, 0))
    m.anim("idle", d, P | paupieres([0, 1.62, 1.66, 1.70, 1.76, 1.80, 1.85, 1.90, d], clin, clin))

    # ── salut : la main quitte la hanche, fait coucou, avec un clin d'œil ──
    d = 2.2
    A0, F0 = np.array(BRAS_D[1]) - BRAS_D[0], np.array(BRAS_D[2]) - BRAS_D[1]
    A1, F1 = np.array([8.0, .7, -1.2]), np.array([3.5, 3.5, -.7])
    R1 = entre(A0, A1)
    R2 = entre(F0, R1.T @ F1)
    base = lambda h, n: np.column_stack([unit(h), unit(np.cross(n, h)), np.cross(unit(h), unit(np.cross(n, h)))])
    h0 = unit(sur_taille(49, 9.7, .66) - sur_taille(20, 9.8, .72))      # la main au repos : doigts, paume, pouce
    n0, p0 = np.array([h0[2], 0, -h0[0]]), sur_taille(-17, 10.9, .9) - sur_taille(9, 10.35, 1.05)

    def pouce(R, h, n):
        """Rotation du pouce : 52 degrés d'écart avec les doigts, du côté de la tête."""
        cote_ = np.cross(n, h)
        cote_ = cote_ * -np.sign(cote_[0])
        return entre(p0, R.T @ (unit(h) * math.cos(math.radians(52)) + unit(cote_) * math.sin(math.radians(52))))
    h1, n1 = unit([.24, 1, -.12]), np.array([0, -.12, -1.0])
    R3 = (R1 @ R2).T @ base(h1, n1) @ base(h0, n0).T
    RP = pouce(R1 @ R2 @ R3, h1, n1)
    leve = courbe((0, 0), (.10, 0), (.50, 1.06), (.62, 1), (1.56, 1), (2.04, 0), (d, 0))
    coucou = courbe((0, 0), (.42, 0), (.62, -21), (.82, 6), (1.02, -21), (1.22, 6), (1.42, -15), (1.62, 0), (d, 0))
    T = grille(d, .05)
    r1 = [part(R1, float(leve(t))) for t in T]
    r2 = [a.T @ tourne((0, 0, 1), float(coucou(t))) @ a @ part(R2, float(leve(t))) for t, a in zip(T, r1)]
    r3 = [(a @ b).T @ tourne((0, 0, 1), .8 * float(coucou(max(0, t - .05)))) @ (a @ b) @ part(R3, float(leve(t))) for t, a, b in zip(T, r1, r2)]
    env = courbe((0, 0), (.14, -.35), (.52, 1.12), (.70, 1), (1.50, 1), (1.88, -.18), (2.06, .04), (d, 0))
    suit = courbe((0, 0), (.30, -.5), (.66, 1.3), (.90, .8), (1.50, .9), (1.74, 1.15), (2.02, -.25), (d, 0))
    T2 = grille(d, .1)
    P = {"bras_d": {"rotation": list(zip(T, map(tuple, angles(r1))))}, "avant_bras_d": {"rotation": list(zip(T, map(tuple, angles(r2))))},
         "main_d": {"rotation": list(zip(T, map(tuple, angles(r3))))},
         "pouce_d": {"rotation": list(zip(T, map(tuple, angles([part(RP, float(leve(t))) for t in T]))))},
         "corps": {"position": piste(T2, lambda t: (0, .45 * env(t), 0)), "rotation": piste(T2, lambda t: (-1.5 * env(t), -3.0 * env(t), -2.0 * env(t)))},
         "tete": {"rotation": piste(T2, lambda t: (-2.5 * suit(t), -4.0 * suit(t), 6.0 * suit(t) + .10 * coucou(t)))},
         "bras_g": {"rotation": piste(T2, lambda t: (0, -8 * env(t), -5.0 * suit(t)))},
         "main_g": {"rotation": piste(T2, lambda t: (-6 * suit(t), 0, 5 * suit(t)))},
         "cape": {"rotation": piste(T2, lambda t: (-3.0 * abs(suit(t)), 0, -3.0 * suit(t)))},
         "sabre": {"rotation": piste(T2, lambda t: (2.0 * suit(t), 0, 0))},
         "corde_d": {"rotation": piste(T2, lambda t: (4 * abs(suit(t)), 0, -5 * suit(t) + .25 * coucou(max(0, t - .1))))},
         "corde_g": {"rotation": piste(T2, lambda t: (5 * abs(suit(t)), 0, -6 * suit(t) + .30 * coucou(max(0, t - .15))))},
         "pan_g": {"rotation": piste(T2, lambda t: (0, -7 * suit(t), 9 * suit(t) + .22 * coucou(max(0, t - .1))))},
         "pan_d": {"rotation": piste(T2, lambda t: (0, -9 * suit(t), 5 * suit(t) + .30 * coucou(max(0, t - .15))))},
         "feuille": {"rotation": piste(T2, lambda t: (0, 0, 7 * suit(t) + .35 * coucou(max(0, t - .05))))},
         "gorge": {"scale": piste(T2, lambda t: (1, 1 + .06 * max(0, env(t)), 1 + .14 * max(0, env(t))))}}
    clin = courbe((0, 0), (.74, 0), (.84, 1.0), (1.24, 1.0), (1.38, 0), (d, 0))
    ouvre = courbe((0, 0), (.30, 0), (.52, -.11), (1.45, -.11), (1.70, 0), (d, 0))
    TP = grille(d, .1, .74, .79, .84, 1.24, 1.31, 1.38)
    m.anim("salut", d, P | paupieres(TP, lambda t: clin(t) + ouvre(t) * (1 - clin(t)), ouvre), boucle=False)

    # ── saut de joie : appel, étirement, envol bras levés, réception amortie ──
    d, t0, t1, h = 1.8, .36, 1.00, 10.0
    T = grille(d, .05)
    vol = lambda t: 0.0 if t <= t0 or t >= t1 else 4 * h * ((t - t0) / (t1 - t0)) * (1 - (t - t0) / (t1 - t0))
    ecrase = courbe((0, 0), (.24, -1), (.38, .75), (.68, .15), (.96, .55), (1.08, -1.05), (1.28, .28), (1.46, -.10), (1.62, .02), (d, 0))
    en_air = courbe((0, 0), (.22, 0), (.48, 1), (.92, 1), (1.12, .45), (1.46, 0), (d, 0))
    tissu = courbe((0, 0), (.26, .15), (.46, -.55), (.68, .15), (.96, 1), (1.14, .75), (1.30, -.22), (1.48, .10), (1.66, 0), (d, 0))
    lourd = courbe((0, 0), (.26, .12), (.46, 0), (.66, .12), (.96, 1), (1.14, .75), (1.28, .30), (1.42, .08), (1.54, .14), (1.70, 0), (d, 0))
    A1, F1 = np.array([7.6, .5, -1.0]), np.array([4.4, 3.9, -.3])          # coudes ouverts : rien n'entre dans la tête
    R1 = entre(A0, A1)
    R2 = entre(F0, R1.T @ F1)
    h1, n1 = unit([.42, 1, -.05]), np.array([.1, -.05, -1.0])
    R3 = (R1 @ R2).T @ base(h1, n1) @ base(h0, n0).T
    G0, H0 = np.array(BRAS_G[1]) - BRAS_G[0], np.array(BRAS_G[2]) - BRAS_G[1]
    G1, H1 = np.array([-6.6, .3, -1.0]), np.array([-3.6, 4.0, -1.2])
    S1 = entre(G0, G1)
    S2 = entre(H0, S1.T @ H1)
    S3 = part((S1 @ S2).T, .85)                                        # le pouce reste dressé
    b = [float(en_air(t)) for t in T]
    suite = lambda R: list(zip(T, map(tuple, angles([part(R, k) for k in b]))))
    P = {"racine": {"position": piste(T, lambda t: (0, vol(t), 0)), "scale": piste(T, lambda t: (1 - .055 * ecrase(t), 1 + .085 * ecrase(t), 1 - .055 * ecrase(t)))},
         "corps": {"position": piste(T, lambda t: (0, 1.5 * min(0, ecrase(t)) + .35 * max(0, ecrase(t)), 0)), "rotation": piste(T, lambda t: (6 * min(0, ecrase(t)) - 3 * en_air(t), 0, 0))},
         "tete": {"rotation": piste(T, lambda t: (6 * min(0, ecrase(t)) + 7 * en_air(t), 0, 0))},
         "bras_d": {"rotation": suite(R1)}, "avant_bras_d": {"rotation": suite(R2)}, "main_d": {"rotation": suite(R3)},
         "pouce_d": {"rotation": suite(pouce(R1 @ R2 @ R3, h1, n1))},
         "bras_g": {"rotation": suite(S1)}, "avant_bras_g": {"rotation": suite(S2)}, "main_g": {"rotation": suite(S3)},
         "gorge": {"scale": piste(T, lambda t: (1, 1 + .06 * max(0, en_air(t)), 1 + .18 * max(0, en_air(t))))},
         "cape": {"rotation": piste(T, lambda t: (-34 * lourd(t), 0, 0))},
         "corde_d": {"rotation": piste(T, lambda t: (62 * lourd(t), 0, 12 * lourd(t)))},
         "corde_g": {"rotation": piste(T, lambda t: (74 * lourd(t), 0, -12 * lourd(t)))},
         "pan_g": {"rotation": piste(T, lambda t: (0, 0, -26 * tissu(t)))}, "pan_d": {"rotation": piste(T, lambda t: (0, 0, -40 * tissu(t)))},
         "feuille": {"rotation": piste(T, lambda t: (0, 0, 16 * tissu(t)))}, "sabre": {"rotation": piste(T, lambda t: (5 * tissu(t), 0, 0))}}
    haut = courbe((0, 0), (.42, 0), (.56, 1), (.78, .2), (.90, -.5), (.99, 0), (d, 0))
    for s, k in ((1, "d"), (-1, "g")):
        P["cuisse_" + k] = {"rotation": piste(T, lambda t, s=s: (10 * haut(t) * s, 0, 9 * s * max(0, vol(t) / h)))}
        P["pied_" + k] = {"rotation": piste(T, lambda t, s=s: (-34 * haut(t), 0, -5 * s * max(0, vol(t) / h)))}
    yeux = courbe((0, 0), (.20, .25), (.42, -.11), (.90, -.11), (1.04, .92), (1.16, .92), (1.34, 0), (d, 0))
    m.anim("saut", d, P | paupieres(T, yeux, yeux), boucle=False)


# ───────────────────────────── assemblage ─────────────────────────────
def modele():
    m = Mascotte("mascotte_reborn", D)
    m.os("racine", (0, 0, 0))
    m.os("corps", (0, 9.0, 0), "racine")
    m.os("tete", (0, 16.2, 0), "corps")
    m.os("gorge", (0, 17.0, -3.0), "tete")
    for s, k in ((1, "d"), (-1, "g")):
        m.os("paupiere_" + k, axe_oeil(s)[0], "tete")
    m.os("feuille", tour_tete(bouche(55), .1, [55])[0], "tete")
    m.os("pan_d", NOEUD + (-.6, -.35, .3), "tete")
    m.os("pan_g", NOEUD + (-.6, .35, .3), "tete")
    m.os("cape", (0, 16.8, 4.3), "corps")
    m.os("sabre", (-7.9, 10.0, 0), "corps")
    m.os("corde_d", (3.1, 10.1, -6.9), "corps")
    m.os("corde_g", (2.1, 10.1, -7.0), "corps")
    for k, B in (("d", BRAS_D), ("g", BRAS_G)):
        m.os("bras_" + k, B[0], "corps")
        m.os("avant_bras_" + k, B[1], "bras_" + k)
        m.os("main_" + k, B[2], "avant_bras_" + k)
    m.os("pouce_d", sur_taille(9, 10.35, 1.05), "main_d")
    for s, k in ((1, "d"), (-1, "g")):
        m.os("cuisse_" + k, (3.4 * s, 8.4, 0), "racine")
        m.os("pied_" + k, (4.4 * s, 2.3, .5), "cuisse_" + k)
    tenue(m)
    ceinture(m)
    cape(m)
    sabre(m)
    tete(m)
    bandeau(m)
    feuille(m)
    for s in (1, -1):
        oeil(m, s)
        jambe(m, s)
    bras(m, "d", BRAS_D)
    bras(m, "g", BRAS_G)
    main_hanche(m)
    pouce_leve(m)
    animations(m)
    return m


def film(m, chemin, anim, images, cadre, yaw, pitch=7, taille=480):
    """GIF à la durée exacte ; la palette donne leur place aux petites surfaces (iris, joues, feuille) et non au seul fond."""
    d = m.anims[anim]["duree"]
    ms = 1000 * d / images
    assert abs(ms / 10 - round(ms / 10)) < 1e-6, "un GIF compte en centièmes de seconde"
    k = dict(yaw=yaw, pitch=pitch, taille=taille, anim=anim)
    I = rendus(m, [dict(k, cadre=cadre, t=d * i / images) for i in range(images)])
    fond = m.rendu(**dict(k, cadre=((0, 900, 0), cadre[1]), t=0, sol=False)).convert("RGB")
    G = np.asarray(fond, int)
    X = np.concatenate([(lambda a: a[np.abs(a - G).max(-1) > 14])(np.asarray(i.convert("RGB"), int)) for i in I[::max(1, images // 8)]])
    C, n = np.unique(X // 3 * 3 + 1, axis=0, return_counts=True)
    C = np.repeat(C, np.ceil(n ** .45).astype(int), axis=0).astype(np.uint8)
    L = 512
    C = np.concatenate([C, C[:(-len(C)) % L]]) if len(C) % L else C
    perso = Image.fromarray(C[:len(C) // L * L].reshape(-1, L, 3), "RGB").quantize(208, kmeans=2).getpalette()[:208 * 3]
    P = Image.new("P", (1, 1))
    P.putpalette((perso + fond.quantize(47).getpalette()[:47 * 3] + [0] * 768)[:768])
    I = [i.convert("RGB").quantize(palette=P, dither=0) for i in I]
    I[0].save(chemin, save_all=True, append_images=I[1:], duration=round(ms), loop=0, optimize=False)


VUES = [dict(yaw=0, pitch=6), dict(yaw=35, pitch=10), dict(yaw=-35, pitch=10), dict(yaw=90, pitch=5), dict(yaw=180, pitch=8), dict(yaw=25, pitch=48),
        dict(yaw=-25, pitch=-12), dict(yaw=0, pitch=4, silhouette=True)]
CADRE_TETE = ((0, 24.6, -4), 25)
PORTRAIT = dict(yaw=-20, pitch=7, taille=1000, cadre=((-1.9, 16.3, 0), 41.5))
AVATAR = dict(yaw=-14, pitch=5, taille=512, cadre=((-.1, 23.0, -3), 26), sol=False)
FILMS = (("idle", 45, -20, ((-1.8, 16.2, 0), 43)), ("salut", 44, 8, ((0, 16.8, 0), 47)), ("saut", 36, -18, ((-.5, 20.5, 0), 53)))

if __name__ == "__main__":
    import time
    t0 = time.time()
    quoi = sys.argv[1] if len(sys.argv) > 1 else "tout"
    sortie = os.path.join(ICI, "_sorties", "final" if quoi in ("tout", "film") else "essai")
    m = modele()
    m.bbmodel(os.path.join(sortie, "mascotte_reborn.bbmodel"))
    print("cuit", m.C, m.triangles(), "triangles", round(time.time() - t0, 1), "s", *np.round(m._bornes(), 1))
    print("\n".join(sorted(set(m.controle()))) or "contrôle vide")
    if quoi == "compte":
        print(*("%s:%d" % (q["nom"], sum(len(f[0]) - 2 for f in q["F"])) for q in m.mailles))
    if quoi in ("tout", "planche"):
        planche(m, os.path.join(sortie, "planche.png"), [dict(v, taille=600) for v in VUES])
    if quoi in ("tout", "visage"):
        planche(m, os.path.join(sortie, "visage.png"), [dict(yaw=y, pitch=p, taille=900, cadre=CADRE_TETE, sol=False) for y, p in ((0, 3), (28, 8))], colonnes=2)
    if quoi in ("tout", "dos"):
        planche(m, os.path.join(sortie, "detail_dos.png"), [dict(yaw=180, pitch=6, taille=900, cadre=((0, 14, 4), 30), sol=False), dict(yaw=145, pitch=14, taille=900, cadre=((0, 17, 2), 40), sol=False)], colonnes=2)
    if quoi in ("tout", "portrait"):
        for nom, k in (("portrait", PORTRAIT), ("avatar", AVATAR)):
            m.rendu(**k).save(os.path.join(sortie, nom + ".png"))
    if quoi in ("film", "gif"):
        for nom, n, y, c in FILMS:
            if nom in sys.argv[2:] or len(sys.argv) < 3:
                film(m, os.path.join(sortie, nom + ".gif"), nom, n, c, y)
    if quoi == "zoom":
        V = eval(sys.argv[2])
        planche(m, os.path.join(sortie, "zoom.png"), [dict(dict(taille=800, sol=False), **v) for v in V], colonnes=min(len(V), 3))
    if quoi == "cles":                                                # images clés d'une animation
        L = [float(x) for x in sys.argv[3].split(",")]
        Y = [float(x) for x in (sys.argv[4] if len(sys.argv) > 4 else "0,35").split(",")]
        planche(m, os.path.join(sortie, "cles.png"), [dict(yaw=y, pitch=6, anim=sys.argv[2], t=t, taille=480, cadre=((0, 18 if sys.argv[2] == "saut" else 16.5, 0), 50 if sys.argv[2] == "saut" else 42)) for y in Y for t in L], colonnes=len(L))
    if quoi in ("tout", "bilan"):                                      # bornes, sol, fermeture des boucles
        for nom, a in m.anims.items():
            bas = []
            for t in np.linspace(0, a["duree"], 73):
                Q = m.pose(nom, t)
                bas.append(min((q["S"] @ Q[q["os"]][0].T + Q[q["os"]][1])[:, 1].min() for q in m.mailles))
            ecart = max(np.abs(np.subtract(K[0][1], K[-1][1])).max() for c in a["pistes"].values() for K in c.values())
            repos = max(np.abs(np.array(K[0][1]) - (1 if ch == "scale" else 0)).max() for c in a["pistes"].values() for ch, K in c.items())
            print("%-6s %.2f s, point le plus bas %.2f, écart début-fin %.4f, écart au repos à t = 0 %.4f, %d os" % (nom, a["duree"], min(bas), ecart, repos, len(a["pistes"])))
    print(round(time.time() - t0, 1), "s")

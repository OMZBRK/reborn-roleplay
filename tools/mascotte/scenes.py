# -*- coding: utf-8 -*-
"""
Les poses de la mascotte dans le launcher : une par page (règlement, lore, boutique, documentation, pages vides, erreurs).
Le personnage vient tel quel de mascotte.py ; une scène ne change que ses bras, son regard et ce qu'il tient.

    python -X utf8 scenes.py                       toutes les images du launcher, les boucles et la planche de contrôle
    python -X utf8 scenes.py lore boutique         ces poses seulement (avec leur boucle, s'il y en a une)
    python -X utf8 scenes.py planche               la planche seule, à partir des images déjà écrites
    python -X utf8 scenes.py voir lore "[dict(), dict(yaw=30), dict(cadre=((0, 9, -9), 16))]"      vues de travail
"""
import io
import sys
from contextlib import contextmanager

import mascotte as mc
from mascotte import *                                                # noqa: F403

IMAGES = os.path.join(ICI, "..", "..", "apps", "launcher", "src", "assets", "mascotte")
SORTIE = os.path.join(ICI, "_sorties", "scenes")
# même angle, même échelle et mêmes pieds pour toutes les poses : l'interface peut passer de l'une à l'autre sans saut
VUE = dict(yaw=-20, pitch=8, taille=800, cadre=((-.5, 18.05, 0), 43), fond=None)

PAPIER = rampe("8a6844 b8935f dcbd86 f1dcae faecca fff6e2")
ENCRE = rampe("3a2320 6b4a3c 9a765a")
GOUTTE = rampe("4a93b8 86c8e2 c6ecf7 ffffff")
MINI_VOLUTE = np.array([[c == "#" for c in l] for l in """
..####...
.##..##..
.#....#..
.#.##.##.
.#.#..##.
.####.##.
......##.
########.
#######..
""".split()])
# l'emblème Reborn en 22 texels, pour la page que lit la mascotte
EMBLEME_22 = np.array([[c == "#" for c in l] for l in """
..........####........
........#######.......
........###..###......
........##..#.##......
....######..####......
..########...##.####..
..##...####....#####..
.##.....############..
###.####.#############
##.######.......#..###
#..######.####..##.###
#.###########.##..####
..####...####....#####
..###..#.############.
..###..#############..
..####..###....#####..
..#####....###..####..
...#######.###..####..
....######.##...####..
.....########..#####..
......#############...
........##########....
.........#######......
""".split()])


# ───────────────────────────── outils ─────────────────────────────
@contextmanager
def regle(**k):
    """Remplace un instant des réglages de mascotte.py (bras, mains, regard) : le modèle se construit alors déjà en position."""
    avant = {n: getattr(mc, n) for n in k}
    try:
        for n, v in k.items():
            setattr(mc, n, v)
        yield
    finally:
        for n, v in avant.items():
            setattr(mc, n, v)


def coude(a, c, l1, l2, vers):
    """Place du coude entre l'épaule a et le poignet c, plié du côté « vers »."""
    a, c = np.array(a, float), np.array(c, float)
    d, t = np.linalg.norm(c - a), unit(c - a)
    assert d < l1 + l2 - .05, "bras trop court : %.1f pour %.1f" % (d, l1 + l2)
    x = (d * d + l1 * l1 - l2 * l2) / (2 * d)
    v = np.asarray(vers, float)
    return a + t * x + unit(v - t * (v @ t)) * math.sqrt(max(0, l1 * l1 - x * x))


def bras_vers(k, c, vers, l1=6.8, l2=4.8):
    a = np.array(BRAS_D[0] if k == "d" else BRAS_G[0])
    return [tuple(a), tuple(coude(a, c, l1, l2, vers)), tuple(c)]


def aligne(axe, v):
    """v ramené à la perpendiculaire de l'axe."""
    axe = unit(axe)
    return unit(np.asarray(v, float) - axe * (axe @ np.asarray(v, float)))


# ───────────────────────────── regard ─────────────────────────────
def regard(m, k, bas=1, pupille=3, nez=3):
    """Regard baissé, en texels : l'iris descend sur le globe, la pupille et ses reflets descendent encore dans l'iris et vont vers le nez.
    À appeler dans regle(), où l'axe des yeux est déjà réglé."""
    s = 1 if k == "d" else -1
    c, a = mc.axe_oeil(s)
    h = unit(np.cross([0, 1, 0], a))
    v = np.cross(a, h)
    cx, cy = (np.round(q * D) / D for q in (c @ h, c @ v))

    def peintre(blanc):
        def p(f):
            im = blanc(f) if blanc.__name__ == "p_blanc" else f.ton(VENTRE, 4.0, 0)
            x, y = f.P @ h - cx, f.P @ v - cy + bas * T1
            r = np.hypot(x, y)
            for ok, ton in ((r < 2.86, 0), (r < 2.60, 2), ((r < 2.60) & (y > .9), 1), (r < 2.02, 3), ((r < 2.02) & (y > 1.1), 2)):
                im[ok] = IRIS[ton]
            x, y = x - s * nez * T1, y + pupille * T1
            i, j = np.abs(x) * D, np.abs(y) * D
            im[(i < 6) & (j < 3) & (i + j < 7.6)] = NUIT
            im[(x > -1.45) & (x < -.55) & (y > .28) & (y < 1.15)] = 255
            im[(x > .84) & (x < 1.44) & (y < -.25) & (y > -.85)] = 255
            return im
        return p
    q = next(q for q in m.mailles if q["nom"] == "oeil_" + k)
    q["F"] = [(f, peintre(p)) for f, p in q["F"]]


# ───────────────────────────── mains ─────────────────────────────
def repere(k, c, F, N):
    """Repère d'une main : F vers les doigts, N côté paume, P côté pouce. Rend pt(f, p, n) et P."""
    F = unit(F)
    N = aligne(F, N)
    P = np.cross(F, N) if k == "d" else np.cross(N, F)
    return (lambda f, p, n: np.asarray(c, float) + F * f + P * p + N * n), P


def poignet(m, k, F):
    """À gauche, la bande s'arrête avant la main : le poignet nu s'y coude vers F, au lieu du bout droit d'origine."""
    if k == "g":
        b, c = np.array(mc.BRAS_G[1]), np.array(mc.BRAS_G[2])
        w = unit(c - b)
        m.mailles = [q for q in m.mailles if q["nom"] != "poignet_g"]
        m.maille("main_g", "poignet_g", manchon([c - w * 1.3, c - w * .45, c + unit(F) * .5], [1.02, 1.08, .92], 6, haut=np.cross(w, F) + [0, 0, .01], bouts=(False, False)), peau(4.0), haut=w)


def main_ouverte(m, k, c, F, N, eventail=9, pli=.5, pouce=((.5, 1.1, .1), (1.7, 2.5, .3), (2.6, 3.4, .7))):
    """Main ouverte : trois doigts en éventail, à peine pliés vers la paume."""
    pt, P = repere(k, c, F, N)
    poignet(m, k, F)
    m.maille("main_" + k, "paume_" + k, membre([pt(-.3, 0, 0), pt(1.2, 0, 0), pt(2.8, 0, 0)], [.62, .82, .66], [.85, 1.65, 1.72], haut=P), peau(4.0))
    for i, (p, l) in enumerate(((1.16, 3.0), (0, 3.4), (-1.16, 2.9))):
        g = math.radians(eventail * (1 - i))
        q = lambda x, n: pt(2.3 + x * math.cos(g), p + x * math.sin(g), n)
        doigt(m, "main_" + k, "doigt_g%s%d" % (k, i + 1), [q(0, 0), q(l * .55, pli * .25), q(l, pli)], .50, .56, P)
    doigt(m, "main_" + k, "pouce_o" + k, [pt(*q) for q in pouce], .50, .56, P)


def main_index(m, k, c, F, N):
    """Poing fermé, index tendu vers F ; la paume regarde N."""
    pt, P = repere(k, c, F, N)
    poignet(m, k, F)
    m.maille("main_" + k, "paume_" + k, membre([pt(-.3, 0, 0), pt(.9, 0, 0), pt(3.3, 0, 0)], [.62, 1.0, 1.0], [.8, 1.75, 1.85], haut=P), peau(4.0))
    for i, p in enumerate((-.05, -1.27)):
        doigt(m, "main_" + k, "doigt_g%s%d" % (k, i + 2), [pt(3.0, p, -.3), pt(3.35 - .15 * i, p, 1.35), pt(1.75, p, 1.55)], .56, .58, P)
    doigt(m, "main_" + k, "doigt_g%s1" % k, [pt(2.6, 1.2, .1), pt(4.9, 1.3, .2), pt(7.1, 1.45, .05)], .64, .68, P)
    doigt(m, "main_" + k, "pouce_o" + k, [pt(.5, 1.35, .4), pt(.75, 1.05, 1.45), pt(1.0, -.75, 1.75)], .52, .56, unit(F))


def poigne(m, k, o, axe, paume, doigts, r, c, pouce=1.7, tours=(28, 80, 132, 172), tour_pouce=(-12, -62, -108)):
    """Main refermée sur un rouleau de rayon r centré en o : la paume est du côté « paume », les doigts tournent vers « doigts »
    et le pouce par l'autre bord. pouce : sa place le long de l'axe."""
    axe = unit(axe)
    e1 = aligne(axe, paume)
    e2 = np.cross(axe, e1)
    e2 = e2 * np.sign(e2 @ np.asarray(doigts, float))
    pt = lambda g, e, h=0: np.asarray(o, float) + (e1 * math.cos(math.radians(g)) + e2 * math.sin(math.radians(g))) * (r + e) + axe * h
    poignet(m, k, pt(-22, .85) - c)
    m.maille("main_" + k, "paume_" + k, membre([c, pt(-22, .85), pt(32, .72)], [.66, .85, .62], [1.0, 1.65, 1.78], haut=axe), peau(4.0))
    for i, h in enumerate((1.2, 0, -1.2)):
        doigt(m, "main_" + k, "doigt_g%s%d" % (k, i + 1), [pt(g, .50 + .08 * (i == 1), h) for g in tours], .50, .56, axe)
    doigt(m, "main_" + k, "pouce_o" + k, [pt(tour_pouce[0], .75, pouce * .55), pt(tour_pouce[1], .56, pouce), pt(tour_pouce[2], .52, pouce * 1.05)], .50, .56, axe)


# ───────────────────────────── accessoires ─────────────────────────────
def spirale(c, r):
    """Bout d'un rouleau : la feuille enroulée, un trait sombre tous les trois texels, en cernes octogonaux comme le rouleau."""
    def p(f):
        q = f.P - c
        d = np.max([q @ (f.u * math.cos(a) + f.v * math.sin(a)) for a in (math.pi * i / 4 for i in range(8))], 0) * D
        im = plein(PAPIER[4])(f)
        im[np.floor(d - r * math.cos(math.pi / 8) * D).astype(int) % 3 == 1] = PAPIER[1]
        return im
    return p


def rouleau(m, os_, nom, c, u, long, r, bagues=True, lien=False, boutons=True, base=3.2):
    """Rouleau de parchemin centré en c, d'axe u : bords de tissu rouge, tige de laque et boutons d'or ; lien : ruban noué."""
    c, u = np.asarray(c, float), unit(u)
    b = long / 2
    n = round(long * D / 2)                                           # demi-longueur en texels : les bagues sont symétriques

    def p(f):
        im = f.ton(PAPIER, base, 1.1)
        y = np.where(f.Y >= 0, f.Y, -1 - f.Y)
        if bagues:
            im[y >= n - 2] = f.ton(TISSU, 2.6, 1.0)[0, 0]
            im[y == n - 3] = f.ton(OR, 2.2, .8)[0, 0]
        return im
    S, F = manchon([c - u * b, c + u * b], [r, r], 8, bouts=(True, True))
    m.maille(os_, nom, (S, [(f, p, {"niveau": (u, c @ u)}) if q < 8 else (f, spirale(c + u * b * (1 if q >= 8 + len(bout(8)) else -1), r)) for q, f in enumerate(F)]))
    if boutons:
        for s, q in ((1, "h"), (-1, "b")):
            e = c + u * s * b
            m.maille(os_, nom + "_tige_" + q, manchon([e - u * s * .2, e + u * s * .55], [r * .46] * 2, 6, bouts=(False, False)), mat(LAQUE, 1.8, 1.0), haut=u)
            m.maille(os_, nom + "_bouton_" + q, manchon([e + u * s * .4, e + u * s * .8, e + u * s * 1.35], [r * .5, r * .5 + .22, r * .5 - .08], 6, bouts=(True, True)), mat(OR, 2.4, 1.1), haut=u)
    if lien:
        m.maille(os_, nom + "_lien", manchon([c - u * .43, c + u * .43], [r + .17] * 2, 8, bouts=(True, True)), mat(TISSU, 3.0, 1.0), haut=u)
        d = aligne(u, lien if isinstance(lien, tuple) else (0, 1, -.6))
        q = c + d * (r + .15)
        m.maille(os_, nom + "_noeud", manchon([q - u * .8, q + d * .1, q + u * .8], [.62, .38, .62], 4, haut=d, plat=.7, bouts=(True, True)), mat(TISSU, 3.6, .8), haut=u)


def etale(m, os_, nom, C, u, im, ep=.16):
    """Feuille tendue le long des points C (de haut en bas), u : vers la droite du lecteur ; im : son dessin, un texel par pixel."""
    C, u, (h, l) = np.array(C, float), unit(u), im.shape[:2]
    G = np.stack([C - u * l * T1 / 2, C + u * l * T1 / 2], 1)
    s = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(C, axis=0), axis=1))]) * D

    def p(f):
        return im[np.clip(h - 1 - f.Y, 0, h - 1), np.clip(f.X, 0, l - 1)].copy()

    def dehors(i, j):
        k = i * 2
        return p, {"uv": {k: (0, h - s[i]), k + 2: (0, h - s[i + 1]), k + 3: (l, h - s[i + 1]), k + 1: (l, h - s[i])}}
    m.maille(os_, nom, nappe(G, ep, dehors, plein(PAPIER[2]), plein(PAPIER[1])))


def feuille_vierge(h, l):
    """Parchemin nu : bords un ton plus sombre, quelques usures."""
    im = np.broadcast_to(PAPIER[4], (h, l, 3)).copy()
    im[:, [0, -1]] = PAPIER[3]
    return im


def ligne(im, y, x0, x1, mots, c=ENCRE[1]):
    """Une ligne d'écriture : des traits de la longueur des mots, séparés d'un texel."""
    x = x0
    for q in mots:
        if x >= x1:
            break
        im[y, x:min(x + q, x1)] = c
        x += q + 1


def sceau(m, os_, nom, c, u, v, r=2.0, ep=.38):
    """Cachet de cire rouge : bord irrégulier, volute du bandeau en creux clair."""
    n = np.cross(u, v)
    R = [1, .93, 1.02, .96, 1.03, .92, 1.0, .95, 1.03, .94]
    anneau = lambda k, h: np.array([c + (u * math.cos(a) + v * math.sin(a)) * r * k * q + n * h for q, a in ((q, 2 * math.pi * i / len(R)) for i, q in enumerate(R))])
    S, F = peau_tendue([anneau(1, -.05), anneau(1, ep * .6), anneau(.86, ep)], (False, True))
    S, (h, l) = np.array(S), MINI_VOLUTE.shape
    uv = lambda f: {"uv": {i: ((S[i] - c) @ u * D + 10 + (l % 2) / 2, (S[i] - c) @ v * D + 10 + (h % 2) / 2) for i in f}}

    def p(f):
        im = plein(TISSU[3])(f)
        i, j = h // 2 - (f.Y - 10), f.X - 10 + l // 2
        ok = (i >= 0) & (i < h) & (j >= 0) & (j < l)
        ok[ok] = MINI_VOLUTE[i[ok], j[ok]]
        im[ok] = OURLET[3]
        return im
    k = len(R)
    m.maille(os_, nom, (S, [(f, mat(TISSU, 2.6, .9)) if q < k else (f, plein(TISSU[4])) if q < 2 * k else (f, p, uv(f)) for q, f in enumerate(F)]))


def piece(m, os_, nom, c, n, r=1.45, ep=.5, tour=0):
    """Pièce d'or : tranche claire, listel, volute stylisée en creux."""
    n = unit(n)
    u = aligne(n, matrice(0, tour, 0) @ np.array([-1.0, 0, 0]) if abs(n[0]) < .9 else (0, 0, 1))
    v = np.cross(n, u)
    c = np.asarray(c, float)
    A = [np.array([c + (u * math.cos(a) + v * math.sin(a)) * r + n * h for a in (2 * math.pi * (i + .5) / 10 for i in range(10))]) for h in (-ep / 2, ep / 2)]
    S, F = peau_tendue(A, (True, True))
    S = np.array(S)
    uv = lambda f: {"uv": {i: ((S[i] - c) @ u * D + 10.5, (S[i] - c) @ v * D + 10.5) for i in f}}
    G = np.array([[q == "#" for q in l] for l in ".###. #...# #.#.# ..##. ###..".split()])[::-1]

    def p(f):
        x, y = f.X - 10, f.Y - 10
        im = plein(OR[3])(f)
        im[np.hypot(x, y) > r * D - 1.5] = OR[2]
        i, j = y + 2, x + 2
        ok = (i >= 0) & (i < 5) & (j >= 0) & (j < 5)
        ok[ok] = G[i[ok], j[ok]]
        im[ok] = OR[1]
        return im
    m.maille(os_, nom, (S, [(f, mat(OR, 2.6, .8)) if q < 10 else (f, p, uv(f)) for q, f in enumerate(F)]))


def bourse(m, os_, c, face=0.0):
    """Bourse de tissu rouge, col serré par une cordelette d'or ; la volute est brodée sur le pan de devant, tourné de « face »."""
    c = np.asarray(c, float)
    r_ = matrice(0, face, 0)
    A = lambda y, r, k=0.0, e=2.2: (M.anneau(0, y, 0, r, r, 8, exposant=e) * np.where(np.arange(8) % 2, 1 - k, 1 + k)[:, None] * [1, 0, 1] + [0, y, 0]) @ r_.T + c
    prof = [(0, 2.3, 0), (.75, 3.35, 0), (1.55, 3.75, 0), (4.35, 3.5, 0), (5.35, 2.2, 0), (5.95, 1.35, 0)]
    S, F = peau_tendue([A(*q) for q in prof], (True, False))
    S = np.array(S)
    av = r_ @ np.array([0, 0, -1.0])
    (h, l) = MINI_VOLUTE.shape

    def p(rg):
        def q(f):
            im = f.ton(TISSU, (2.2, 2.8, 3.0, 3.4, 3.2)[rg], .5)
            if rg == 4:                                               # fronces sous le lien
                im[f.X % 3 == 0] = TISSU[2]
            if rg == 2:
                im[f.Y == 0] = TISSU[2]
                if f.N @ av > .9:                                     # le pan de devant porte la volute
                    i, j = h - 1 - (f.Y - 1), f.X - 1
                    ok = (i >= 0) & (i < h) & (j >= 0) & (j < l)
                    ok[ok] = MINI_VOLUTE[i[ok], j[ok]]
                    im[ok] = OR[3]
            return im
        return q
    L = []
    for q, f in enumerate(F):
        rg = q // 8
        if q >= 40:
            L.append((f, plein(TISSU[1])))
            continue
        o = {"haut": (0, 1, 0)}
        if rg == 2:                                                   # pans du ventre : posés à plat, un texel par pixel de volute
            w = np.linalg.norm(S[f[1]] - S[f[0]]) * D
            t = np.linalg.norm((S[f[2]] + S[f[3]] - S[f[0]] - S[f[1]]) / 2) * D
            e = (w - np.linalg.norm(S[f[2]] - S[f[3]]) * D) / 2
            d = (l + 1 - w) / 2 + .5
            o = {"uv": {f[0]: (d, 0), f[1]: (d + w, 0), f[2]: (d + w - e, t), f[3]: (d + e, t)}}
        L.append((f, p(rg), o))
    m.maille(os_, "bourse", (S, L))
    # le col : tissu froncé qui s'ouvre au-dessus du lien
    S, F = peau_tendue([A(5.8, 1.3), A(6.5, 1.9, .10), A(7.6, 2.75, .20), A(7.72, 2.3, .20), A(6.7, .9)], (False, True))
    m.maille(os_, "bourse_col", (S, [(f, plein(TISSU[3 if q % 2 else 2])) if q < 16 else (f, plein(OURLET[3])) if q < 24 else (f, plein(TISSU[1])) for q, f in enumerate(F)]))

    def p_lien(f):
        im = f.ton(OR, 2.3, .8)
        im[(f.X + f.Y) % 3 == 0] = OR[1]
        return im
    m.maille(os_, "bourse_lien", peau_tendue([A(5.55, 1.55), A(5.65, 1.95), A(6.15, 1.95), A(6.25, 1.5)], (True, True)), p_lien)
    # nœud et deux brins qui pendent devant
    d = c + r_ @ np.array([0, 5.9, -2.0])
    ici = lambda x, y, z: d + r_ @ np.array([x, y, z], float)
    m.maille(os_, "bourse_noeud", manchon([ici(.55, 0, .1), ici(0, 0, -.15), ici(-.55, 0, .1)], [.45, .78, .45], 5, bouts=(True, True)), mat(OR, 2.8, .8))
    for s, y in ((1, -1.15), (-1, -1.6)):                              # courts et écartés : la volute reste lisible
        C = [ici(.3 * s, -.15, -.1), ici(1.25 * s, y * .45, -.75), ici(2.15 * s, y, -1.3)]
        m.maille(os_, "bourse_brin%d" % s, manchon(C, [.27, .27, .27], 4, haut=(0, 0, 1), bouts=(False, False)), mat(OR, 2.4, .8))
        m.maille(os_, "bourse_perle%d" % s, manchon([C[-1] + (0, .15, 0), C[-1] - (0, .35, 0), C[-1] - (0, 1.0, 0)], [.35, .55, .42], 5, bouts=(True, True)), mat(OR, 2.9, .8))


def goutte(m, c, u, h=2.6):
    """Goutte de sueur : pointe en haut, ventre rond, un seul reflet."""
    c, u = np.asarray(c, float), unit(u)
    e = aligne(u, (0, 0, -1))
    A = [bague(c + u * h * y, u, e, h * r, n=6) for y, r in ((0, .16), (.14, .31), (.36, .35), (.62, .22), (1, .02))]

    def p(f):
        im = f.ton(GOUTTE, 1.4, .9)
        im[(np.abs((f.P - c) @ u - h * .42) < .5) & (np.abs((f.P - f.Q.mean(0)) @ f.u) < .3)] = GOUTTE[3] if f.N[0] > .2 else im[0, 0]
        return im
    m.maille("tete", "goutte", peau_tendue(A, (True, True)), p, haut=u)


# ───────────────────────────── mouvement ─────────────────────────────
def animer(m, fixe=None, dose=None, plus=None, glisse=None, duree=3.0):
    """Animation « scene » : la respiration du repos, dosée os par os, autour de la pose fixe. À t = 0, la pose exacte.
    fixe : {os: rotation} ; glisse : {os: déplacement} ; dose : {os: part du mouvement de repos} ; plus : {os: {canal: fonction de t entre 0 et 1}}."""
    fixe, dose, plus, glisse = fixe or {}, dose or {}, plus or {}, glisse or {}
    repos, d0, n = m.anims["idle"]["pistes"], m.anims["idle"]["duree"], 72
    P = {}
    for o in set(repos) | set(fixe) | set(plus) | set(glisse):
        P[o] = {}
        for ch in {"rotation", "position"} | set(repos.get(o, {})) | set(plus.get(o, {})):
            nul, K, L = 1.0 if ch == "scale" else 0.0, repos.get(o, {}).get(ch), []
            for i in range(n + 1):
                v = np.full(3, nul)
                if K:
                    q = np.array([np.interp(d0 * i / n, [a[0] for a in K], [a[1][j] for a in K]) for j in range(3)])
                    v = nul + (q - nul) * (1 if o.startswith("paupiere") else dose.get(o, dose.get("*", 1)))
                if ch in plus.get(o, {}):
                    v = v + np.asarray(plus[o][ch](i / n), float)
                if ch != "scale":
                    v = v + np.asarray((fixe if ch == "rotation" else glisse).get(o, (0, 0, 0)), float)
                L.append((duree * i / n, tuple(v)))
            P[o][ch] = L
    m.anim("scene", duree, P)
    return m


onde = lambda t, retard=0.0, n=1: math.sin(2 * math.pi * n * t - retard) + math.sin(retard)       # périodique, nulle à t = 0


# ───────────────────────────── poses ─────────────────────────────
def reglement():
    """Il montre le règlement, index levé : « lis ça »."""
    n = unit([-.16, .02, -1])
    v = aligne(n, (0, 1, 0))
    u = np.cross(v, n)
    o, r = np.array([11.6, 16.3, -6.8]), 1.05
    cd = o - n * 1.75 - v * 1.75
    cg = np.array([-14.4, 16.0, -3.0])

    def md(m):
        poigne(m, "d", o, u, -n, v, r, cd)

    def mg(m):
        main_index(m, "g", cg, (-.28, 1, -.06), (-.34, 0, -1))
    with regle(BRAS_D=bras_vers("d", cd, (.7, -1, .5)), BRAS_G=bras_vers("g", cg, (-.3, -1, .1)), main_hanche=md, pouce_leve=mg):
        m = modele()
    m.os("texte", o, "main_d")
    rouleau(m, "main_d", "volumen_haut", o, u, 10.4, r)
    h, l = 44, 32
    im = feuille_vierge(h, l)
    im[:4] = PAPIER[2]                                                # ombre du rouleau et des doigts
    im[4] = PAPIER[3]
    im[6:8, 9:23] = TISSU[2]                                          # le titre
    for k, L in enumerate((((5, 3, 6, 4), (6, 5)), ((3, 7, 4, 3), (4, 6, 3)), ((7, 4, 6), (3, 5)))):
        y = 11 + 6 * k
        im[y:y + 2, 3:5] = TISSU[3]                                   # une puce par article
        ligne(im, y, 7, 28, L[0])
        ligne(im, y + 2, 7, 28, L[1], ENCRE[2])
    a = o + n * (r + .10)
    C = [a + v * .2, a - v * 3.2 + n * .05, a - v * 6.6 + n * .40, a - v * 9.6 + n * .35, a - v * 12.35 - n * .02]
    C = np.array(C)
    etale(m, "texte", "parchemin", C, u, im)
    b = C[-1] - n * .98 - v * .1
    rouleau(m, "texte", "volumen_bas", b, u, 10.4, .95)
    sceau(m, "texte", "cachet", C[3] - v * .35 + n * .12, u, v)
    return animer(m, {"tete": (0, 3, 2), "pan_g": (0, 0, -12)}, {"*": .8},
                  {"main_g": {"rotation": lambda t: (3.5 * onde(t, .4, 2), 0, 0)}, "texte": {"rotation": lambda t: (1.1 * onde(t, .9), 0, .6 * onde(t, 1.3))}})


def lore():
    """Il lit la mémoire du monde, un grand rouleau ouvert à deux mains."""
    n = unit([0, .62, -.78])
    v = aligne(n, (0, 1, 0))
    u = np.cross(v, n)
    o, r = np.array([0, 9.0, -11.2]), 1.1
    h, l = 30, 50
    demi = l * T1 / 2 + r * .75
    P = {}
    for k, s in (("d", 1), ("g", -1)):
        q = o - u * s * demi - v * .3
        P[k] = (q, q + np.array([s * 2.0, 0, 0]) - n * .5 + v * 1.0 + np.array([0, .3, 1.2]))

    def mains(k):
        s = 1 if k == "d" else -1
        return lambda m: poigne(m, k, P[k][0], v, np.array([s, 0, 0]) - n * .30, n, r, P[k][1], pouce=.9, tours=(28, 74, 116, 150))
    yeux = lambda s: (axe_oeil(s)[0], unit([.14 * s, -.12, -1]))
    with regle(BRAS_D=bras_vers("d", P["d"][1], (1, -.6, .3), 7.2, 5.2), BRAS_G=bras_vers("g", P["g"][1], (-1, -.6, .3), 7.2, 5.2), main_hanche=mains("d"), pouce_leve=mains("g"),
               axe_oeil=yeux, OUVERTURE={"d": (44, -6), "g": (43, -6)}, FERMETURE=58):
        m = modele()
        regard(m, "d")
        regard(m, "g")
    m.mailles = [q for q in m.mailles if q["os"] != "sabre"]          # il a posé son sabre pour lire : rien ne dépasse derrière la page
    for q in m.mailles:                                               # œil baissé, l'arrière de la paupière close se voit : bord net sur l'orbite
        if q["nom"].startswith("paupiere"):
            c = yeux(1 if q["nom"][-1] == "d" else -1)[0]
            q["S"][28:35] = [c + unit(x - c) * (OEIL + .36) for x in q["S"][28:35]]
    m.os("lecture", (0, 15.3, .2), "corps")
    for k in "dg":
        m.oss["bras_" + k]["parent"] = "lecture"
    # les os se calculent dans l'ordre : « lecture » passe avant les bras
    m.oss = {"racine": m.oss["racine"], "corps": m.oss["corps"], "lecture": m.oss["lecture"]} | m.oss
    im = feuille_vierge(h, l)
    im[[1, -2]] = OR[2]                                               # filets d'or, comme un livre précieux
    im[:, :4] = im[:, -4:] = PAPIER[3]                                # le papier plonge vers les rouleaux
    E = EMBLEME_22
    i, j = (h - E.shape[0]) // 2, (l - E.shape[1]) // 2
    im[i:i + E.shape[0], j:j + E.shape[1]][E] = TISSU[3]
    for k, (a_, b_) in enumerate((((4, 5), (5, 3)), ((6, 2), (3, 6)), ((3, 6), (7, 2)), ((5, 3), (4, 4)), ((2, 4), (6, 3)))):
        for x, q in ((3, a_), (38, b_)):
            ligne(im, 6 + 4 * k, x, x + 9, q, ENCRE[1 + k % 2])
    a = o + n * .1
    C = [a + v * h * T1 / 2 * k for k in (1, 0, -1)]
    etale(m, "lecture", "chronique", C, u, im)
    for k, s in (("d", 1), ("g", -1)):
        rouleau(m, "lecture", "volumen_" + k, o - u * s * demi, v, h * T1 + .8, r)
    rouleau(m, "racine", "ferme", (-13.8, 1.35, -1.5), (.55, 0, -1), 7.0, 1.35, lien=True)
    return animer(m, {"tete": (-10, 0, 3.5), "pan_g": (0, 0, -20)},
                  {"*": .7, "bras_d": 0, "bras_g": 0, "main_g": 0},     # les mains ne glissent pas sur les rouleaux : tout suit « lecture »
                  {"tete": {"rotation": lambda t: (0, 1.8 * onde(t, .5), 0)}, "lecture": {"rotation": lambda t: (.8 * onde(t, .7), 0, 0)}})


def boutique():
    """Il présente une bourse bien pleine."""
    c = np.array([-14.4, 13.5, -3.0])
    F = unit([-1, .04, -.62])

    def mg(m):
        main_ouverte(m, "g", c, F, (0, 1, 0), pli=.9)
    with regle(BRAS_G=bras_vers("g", c, (-.3, -1, .3)), pouce_leve=mg):
        m = modele()
    bourse(m, "main_g", c + F * 2.1 + (0, .78, 0), face=14)
    x, z = -15.2, -1.6                                                # deux petites piles, une pièce appuyée contre la grande
    for i, (dx, dz) in enumerate(((0, 0), (.2, -.12), (-.14, .1), (.12, .05), (-.1, -.08))):
        piece(m, "racine", "piece_%d" % i, (x + dx, .31 + .6 * i, z + dz), (0, 1, 0), 1.7, .6, 35 * i)
    for i, (dx, dz) in enumerate(((3.7, -.9), (3.5, -.75))):
        piece(m, "racine", "piece_b%d" % i, (x + dx, .31 + .6 * i, z + dz), (0, 1, 0), 1.7, .6, 50 * i)
    piece(m, "racine", "piece_c", (x + 1.0, 1.55, z - 2.55), (.18, .45, -1), 1.7, .6)
    return animer(m, {"pan_g": (0, 0, -12)}, {"*": .8},               # il soupèse la bourse
                  {"avant_bras_g": {"rotation": lambda t: (2.6 * onde(t, .3, 2), 0, 0)}, "main_g": {"rotation": lambda t: (2.4 * onde(t, .8, 2), 0, 0)}})


def documentation():
    """Pouce levé, à côté d'une pile de rouleaux."""
    c = np.array([12.9, 9.2, -.7])

    def md(m):
        main_ouverte(m, "d", c, (.25, -.25, -1), (0, -1, .1), pli=.5)
    with regle(BRAS_D=bras_vers("d", c, (1, .2, .8), 7.2, 4.8), main_hanche=md):
        m = modele()
    u, r = unit([.75, 0, -1]), 1.9
    w = np.cross((0, 1, 0), u)
    b = np.array([13.4, 0, -2.0])
    for i, (x, y) in enumerate(((-1, r), (1, r), (0, r * 2.73))):
        rouleau(m, "racine", "pile_%d" % i, b + w * x * r + (0, y, 0), u, 8.0, r, lien=True)
    return animer(m, {"pan_g": (0, 0, -12)}, {"*": .8},               # le pouce insiste, la tête approuve
                  {"main_d": {"rotation": lambda t: (3.6 * onde(t, .3, 2), 0, 0)}, "tete": {"rotation": lambda t: (1.4 * onde(t, .6, 2), 0, 0)}})


def salut():
    """Coucou de la main gauche, les deux yeux grands ouverts : du côté où ni la feuille ni le bord ne gênent."""
    c = np.array([-15.4, 18.0, -2.6])

    def mg(m):
        main_ouverte(m, "g", c, (-.30, 1, -.05), (-.25, 0, -1), eventail=14, pli=.25, pouce=((.4, 1.0, .1), (1.5, 2.6, .3), (2.7, 3.7, .4)))
    with regle(BRAS_G=bras_vers("g", c, (-.3, -1, 0), 6.8, 5.0), pouce_leve=mg, OUVERTURE={"d": (45, 9), "g": (40, 9)}):
        m = modele()
    return animer(m, {"tete": (-1, -3, 5), "corps": (0, 0, -1.5), "pan_g": (0, 0, -25), "corde_d": (3, 0, -4), "corde_g": (4, 0, -5)}, {"*": .8},
                  {"main_g": {"rotation": lambda t: (0, 0, 10 * onde(t, .2, 2))}, "avant_bras_g": {"rotation": lambda t: (0, 0, 4 * onde(t, .0, 2))},
                   "tete": {"rotation": lambda t: (0, 0, 1.2 * onde(t, .5))}})


def oups():
    """Gêné : une main derrière la tête, l'autre ouverte, une goutte de sueur."""
    cg = np.array([-11.3, 19.7, 5.4])
    cd = np.array([12.6, 11.6, -4.6])

    def mg(m):
        main_ouverte(m, "g", cg, (.50, 1, .30), (1, -.3, -.6), pli=.9)

    def md(m):
        main_ouverte(m, "d", cd, (.75, .1, -.7), (-.1, 1, -.25), pli=.7)
    # bouche en vague : le sourire qui ne sait plus où se mettre
    moue = lambda a: float(np.interp(a, [-165, -126, -92, -71, -62, -48, -30, -10, 10, 30, 48, 62, 71, 92, 126, 165],
                                     [16.7, 17.4, 19.3, 20.4, 20.5, 19.8, 19.3, 19.8, 19.6, 19.0, 19.4, 20.6, 21.0, 19.3, 17.4, 16.7]))
    with regle(bouche=moue, BRAS_G=bras_vers("g", cg, (-1, -.6, -.5), 7.4, 4.8), BRAS_D=bras_vers("d", cd, (.3, -1, .4)), main_hanche=md, pouce_leve=mg,
               OUVERTURE={"d": (34, -12), "g": (30, -12)}):
        m = modele()
    goutte(m, tour_tete(23.0, .7, [-63])[0], (0, 1, .05), 3.3)
    return animer(m, {"tete": (-2, 4, -5), "pan_g": (0, 0, -12)}, {"*": .8},       # il se balance, gêné
                  {"tete": {"rotation": lambda t: (0, 2.2 * onde(t, .4), 1.6 * onde(t, .9))}, "main_d": {"rotation": lambda t: (3 * onde(t, .3, 2), 0, 0)}})


POSES = {f.__name__: f for f in (reglement, lore, boutique, documentation, salut, oups)}
BOUCLES = ("reglement", "lore", "salut", "boutique", "documentation", "oups")
PROCESSUS = 4


# ───────────────────────────── sorties ─────────────────────────────
def ombre_seule(m):
    """L'ombre au sol de la première image, sans le personnage : même tache que mc.rendu, mais calculée pixel par pixel, donc sans marche."""
    n, (yaw, pitch, (c, H)) = VUE["taille"], (VUE[k] for k in ("yaw", "pitch", "cadre"))
    Q = m.pose("scene", 0)
    P = np.concatenate([q["S"] @ Q[q["os"]][0].T + Q[q["os"]][1] for q in m.mailles])
    a, b = P.min(0), P.max(0)
    V, d = matrice(pitch, 0, 0) @ matrice(0, 180 + yaw, 0), H * 3.2
    y, x = (np.mgrid[0:n, 0:n] + .5 - n / 2) * H / (d * n)
    R, oeil_ = np.stack([x, -y, np.full_like(x, -1)], -1) @ V, np.array(c) + np.array([0, 0, d]) @ V      # un rayon par pixel, jusqu'au sol
    k = (a[1] - .02 - oeil_[1]) / np.minimum(R[..., 1], -1e-6)
    S = oeil_ + R * k[..., None]
    cloche = lambda q: np.sin(math.pi / 2 * np.clip(q, 0, 1)) ** 2
    w = cloche(1 - np.hypot(*((S[..., i] - (a[i] + b[i]) / 2) / (.6 * (b[i] - a[i])) for i in (0, 2)))) * (R[..., 1] < 0)
    w *= cloche((n - 1 - np.arange(n)) / 60)[:, None]                 # éteinte avant le bas de l'image
    return Image.fromarray(np.dstack([np.zeros((n, n, 3)), np.rint(w * .6 * 255)]).astype("uint8"), "RGBA")


def images(m, n=1):
    """n images régulières de la scène, sans ombre (la première est la pose exacte)."""
    d = m.anims["scene"]["duree"]
    return mc.rendus(m, [dict(VUE, anim="scene", t=d * i / n, sol=False) for i in range(n)], PROCESSUS)


def palette(C, n):
    """n teintes pour représenter les couleurs C : graines prises au plus loin les unes des autres, puis moyennes par groupe."""
    C, w = np.unique(C, axis=0, return_counts=True)
    C, w, G = C.astype(float), w ** .35, []
    d = np.full(len(C), 1e9)
    for _ in range(n):
        G.append(C[(d * w).argmax()])
        d = np.minimum(d, ((C - G[-1]) ** 2).sum(1))
    G = np.array(G)
    for _ in range(12):
        k = np.concatenate([((c[:, None] - G) ** 2).sum(-1).argmin(1) for c in np.array_split(C, len(C) // 4000 + 1)])
        s = np.bincount(k, w, n)
        G = np.where(s[:, None] > 0, np.stack([np.bincount(k, w * C[:, i], n) for i in range(3)], 1) / np.maximum(s, 1e-9)[:, None], G)
    return np.rint(G)


def encode(a):
    """La boucle WebP SANS PERTE (traits et doigts intacts), ses couleurs ramenées à n teintes communes à toutes les images : rien ne scintille.
    Durées entières dont la somme tombe juste."""
    I, d, n = a
    A = [np.asarray(i) for i in I]
    zones = lambda q: (q[..., 3] == 255, (q[..., 3] > 0) & (q[..., 3] < 255))      # l'intérieur, puis le bord adouci
    P = [palette(np.concatenate([q[zones(q)[z]][:, :3] for q in A[::3]]), k) for z, k in ((0, n), (1, 24))]
    L = []
    for q in A:
        r = np.zeros_like(q)
        for z, G in zip(zones(q), P):
            u, k = np.unique(q[z][:, :3], axis=0, return_inverse=True)
            r[z, :3] = G[((u[:, None].astype(int) - G) ** 2).sum(-1).argmin(1)][k.ravel()]
        r[..., 3] = q[..., 3]
        L.append(Image.fromarray(r, "RGBA"))
    b, T = io.BytesIO(), [round(1000 * d * i / len(L)) for i in range(len(L) + 1)]
    L[0].save(b, "WEBP", save_all=True, append_images=L[1:], duration=[y - x for x, y in zip(T, T[1:])], loop=0, lossless=True, quality=60, method=4)
    return b.getvalue()


def ecrire(nom, poids=1500, teintes=(250, 300, 350, 450)):
    """L'image fixe (sans perte, ombre comprise). Pour les poses animées : image fixe sans ombre, ombre seule, et boucle sans ombre avec
    le plus de teintes qui tienne dans le poids voulu (Ko). L'interface superpose l'ombre, puis l'image fixe ou la boucle."""
    m = POSES[nom]().cuire()
    os.makedirs(IMAGES, exist_ok=True)
    chemin, boucle, o = os.path.join(IMAGES, nom), nom in BOUCLES, ombre_seule(m)
    I = images(m, round(m.anims["scene"]["duree"] * 15) if boucle else 1)
    sans_perte = lambda im, f: im.save(f, "WEBP", lossless=True, quality=100, method=6)
    sans_perte(I[0] if boucle else Image.alpha_composite(o, I[0]), chemin + ".webp")
    B = [i.getbbox() for i in I]
    boite = tuple(min(b[i] for b in B) for i in (0, 1)) + tuple(max(b[i] for b in B) for i in (2, 3))
    dit = lambda f, *q: print("%-22s %4d Ko" % (f, -(-os.path.getsize(os.path.join(IMAGES, f)) // 1024)), "personnage dans", boite, *q, flush=True)
    dit(nom + ".webp")
    if boucle:
        sans_perte(o, chemin + "-ombre.webp")
        dit(nom + "-ombre.webp")
        N = teintes
        with ProcessPoolExecutor(PROCESSUS) as ex:
            L = list(ex.map(encode, [(I, m.anims["scene"]["duree"], n) for n in N]))
        k = max([i for i, b in enumerate(L) if len(b) <= poids * 1024] or [0])
        with open(chemin + "-anime.webp", "wb") as f:
            f.write(L[k])
        dit(nom + "-anime.webp", N[k], "teintes sur", {n: len(b) // 1024 for n, b in zip(N, L)}, len(I), "images")


def sur_fond(im, fond):
    F = Image.new("RGBA", im.size, tuple(rampe(fond)[0].astype(int)) + (255,))
    F.alpha_composite(im)
    return F.convert("RGB")


def planche_poses():
    """Les six poses sur les fonds du launcher, puis en 320 et en 160 pixels."""
    ouvre = lambda f: Image.open(os.path.join(IMAGES, f + ".webp")).convert("RGBA")
    I = {n: Image.alpha_composite(ouvre(n + "-ombre"), ouvre(n)) if n in BOUCLES else ouvre(n) for n in POSES}
    T, petit = 480, Image.new("RGB", (480 * 6, 330), (10, 6, 8))
    W = Image.new("RGB", (T * 6, T * 3 + 330), (10, 6, 8))
    for i, im in enumerate(I.values()):
        for j, fond in enumerate(("0a0608", "0d1410", "0c0d18")):
            W.paste(sur_fond(im.resize((T, T), Image.LANCZOS), fond), (i * T, j * T))
        for t, x, y in ((320, 0, 5), (160, 320, 165)):
            petit.paste(sur_fond(im.resize((t, t), Image.LANCZOS), "0a0608"), (i * T + x, y))
    W.paste(petit, (0, T * 3))
    os.makedirs(SORTIE, exist_ok=True)
    W.save(os.path.join(SORTIE, "planche.png"))


if __name__ == "__main__":
    import time
    t0, args = time.time(), sys.argv[1:]
    if args[:1] == ["voir"]:
        m = POSES[args[1]]().cuire()
        print("atlas", m.C, m.triangles(), "triangles", sorted(set(m.controle())))
        V = [dict(VUE, fond=("3a1016", "0a0608"), taille=700, anim="scene") | v for v in eval(args[2] if len(args) > 2 else "[dict()]")]
        planche(m, os.path.join(SORTIE, "voir_%s.png" % args[1]), V, colonnes=min(len(V), 3), processus=PROCESSUS)
    else:
        for nom in [a for a in args if a != "planche"] or ([] if args else POSES):
            ecrire(nom)
        planche_poses()
    print(round(time.time() - t0, 1), "s")

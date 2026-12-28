# -*- coding: utf-8 -*-
"""
Le Veilleur : la mascotte de Reborn en gardienne de la porte. Accroupie sur un socle de pierre moussue, capuche relevée,
kunai en main. La tête, les yeux, les pieds, les bras et la façon de peindre sont ceux du Genin (mascotte.py) ; seuls la
capuche, la cape, le plastron, le socle, le kunai et la posture sont dessinés ici.

Même repère que mascotte.py : regarde vers −z, bas du socle à y = 0, côté droit du personnage vers +x (à gauche de l'écran).
La tête est à la même hauteur que celle du Genin debout : les deux formes se superposent dans l'interface.

    python -X utf8 veilleur.py                     tout : bbmodel, planche, portrait, avatar, repos.gif, images du launcher, copie
    python -X utf8 veilleur.py launcher            les trois images du launcher
    python -X utf8 veilleur.py modele|planche|portrait|gif|copie        une seule sortie
    python -X utf8 veilleur.py voir "[dict(), dict(yaw=30, cadre=((0, 9, -9), 16), t=1.0)]"     vues de travail
"""
import shutil
import sys

import mascotte as mc
import scenes as sc
from scenes import *                                                  # noqa: F403

SORTIE_V = os.path.join(ICI, "_sorties", "veilleur")
MAQUETTES = os.path.join(os.path.expanduser("~"), "Desktop", "Reborn - Gestion", "Maquettes", "communication", "mascotte", "veilleur")
PROC = 5                                                              # processus de rendu à la fois

PIERRE = rampe("2f2926 4a423d 6a605a 8a7f77 aa9f94 c9bfb1 e2d9ca")
DOUBLURE = rampe("6e1120")[0]                                          # l'intérieur de la cape, plus sombre que l'extérieur
MOUSSE = rampe("1f3a1f 33592a 4c7d36 6fa246 9cc75e")
H = 5.2                                                               # dessus du socle
V3 = lambda *q: np.array(q, float)


# ───────────────────────────── emprunts au Genin ─────────────────────────────
def emprunte(*fonctions, garde=None):
    """Pièces construites par mascotte.py, à part : {nom: maille}. garde : les seuls noms voulus."""
    t = Mascotte("emprunt", D)
    for o in ("racine", "corps", "tete", "gorge", "paupiere_d", "paupiere_g", "pan_d", "pan_g", "cuisse_d", "cuisse_g", "pied_d", "pied_g"):
        t.os(o, (0, 0, 0))
    for f in fonctions:
        f(t)
    return {q["nom"]: q for q in t.mailles if garde is None or q["nom"] in garde}


def deplace(q, R=np.eye(3), d=(0, 0, 0), k=1.0, centre=(0, 0, 0)):
    """Pièce empruntée, tournée par R et mise à l'échelle k autour de « centre », puis glissée de d. Son peintre voit toujours la
    pièce à sa place d'origine : le dessin suit sans changer."""
    c, d = np.array(centre, float), np.array(d, float)
    avant = lambda P: (P - c - d) @ R / k + c

    def peintre(p):
        def r(f):
            g = Face()
            g.P, g.Q, g.N, g.u, g.v, g.X, g.Y = avant(f.P), avant(f.Q), f.N @ R, f.u @ R, f.v @ R, f.X, f.Y
            return p(g)
        return r
    O = []
    for o in q["O"]:
        o = dict(o)
        for a in ("haut", "rang"):
            if a in o:
                o[a] = R @ np.asarray(o[a], float)
        if "niveau" in o:
            w = unit(o["niveau"][0])
            o["niveau"] = (R @ w, o["niveau"][1] * k + (c + d) @ (R @ w) - k * (c @ w))
        O.append(o)
    return dict(q, S=(q["S"] - c) * k @ R.T + c + d, F=[(f, peintre(p)) for f, p in q["F"]], O=O)


def assombrir(im):
    """Une facette de peau entière descend d'un cran dans sa rampe : ombre dessinée, sans dégradé."""
    avant = im.copy()
    for r in (PEAU, VENTRE):
        for i in range(1, len(r)):
            im[np.abs(avant - r[i]).max(-1) < 1] = r[i - 1]
    return im


# ───────────────────────────── capuche ─────────────────────────────
C0 = V3(0, 22.3, -.3)                                                 # centre d'où l'on mesure la tête
POINTE = V3(0, 24.4, 13.6)
# le bord de la capuche, de la gorge au front (angle depuis l'avant, hauteur, écart au visage), côté droit
BORD = [(0, 23.6, .62), (20, 23.6, .62), (40, 23.5, .66), (56, 23.2, .80), (68, 22.5, 1.05), (77, 21.2, 1.35), (82, 19.4, 1.55), (83, 17.6, 1.55), (81, 16.3, 1.3), (70, 14.6, 0)]
BOUT = V3(8.0, 14.0, -2.2)                                            # le bout de l'ourlet, enfoncé dans le rouleau du col


def dans_tete(p):
    y = p[1]
    if not 15.6 <= y <= 29.7:
        return False
    rx, rz, cz = (np.interp(y, [t[0] for t in TETE], [t[k] for t in TETE]) for k in (1, 2, 3))
    return (abs(p[0]) / rx) ** 2.25 + (abs(p[2] - cz) / rz) ** 2.25 < 1


def rayon_tete(d):
    """Distance de C0 à la peau dans la direction d."""
    a, b = 0.0, 20.0
    for _ in range(40):
        c = (a + b) / 2
        a, b = (c, b) if dans_tete(C0 + d * c) else (a, c)
    return a


def vers(a, b, k):
    """De la direction a à la direction b, sur la sphère."""
    g = math.acos(np.clip(a @ b, -1, 1))
    return (a * math.sin((1 - k) * g) + b * math.sin(k * g)) / math.sin(g)


def capuche(m):
    droite = [tour_tete(y, e, [a])[0] if e else BOUT for a, y, e in BORD]
    nuque = [V3(7.9, 14.4, .8), V3(5.8, 14.6, 4.6), V3(0, 14.6, 6.4)]
    miroir = lambda L: [p * [-1, 1, 1] for p in L]
    B = droite + nuque + miroir(nuque[1::-1]) + miroir(droite[:0:-1])    # du front vers le côté droit, puis tout le tour
    n, bord = len(B), len(BORD) - 1
    front = [i for i in range(n) if i < bord or i >= n - bord]        # panneaux bordés d'un ourlet
    dp = unit(POINTE - C0)

    def pli(d):
        """Écart du tissu à la tête : collé au front pour laisser les yeux libres, ample derrière, étiré vers la pointe."""
        k = np.clip((d[2] + .55) / 1.1, 0, 1)
        return .42 + .85 * k * k * (3 - 2 * k) + 5.6 * max(0, (d @ dp - .5) / .5) ** 2

    def point(j, t):
        d0 = unit(B[j] - C0)
        d = vers(d0, dp, t)
        w = min(1, t / .30)
        return C0 + d * (rayon_tete(d) + (1 - w) * (np.linalg.norm(B[j] - C0) - rayon_tete(d0)) + w * pli(d))
    T = []
    for j in range(n):
        d0 = unit(B[j] - C0)
        T.append(.92 / (math.acos(np.clip(d0 @ dp, -1, 1)) * np.linalg.norm(B[j] - C0)))
    A = [[B[j] for j in range(n)], [point(j, T[j]) for j in range(n)]] + [[point(j, t) for j in range(n)] for t in (.28, .52, .77)]
    r = len(A)
    S = [p for a in A for p in a] + [POINTE]
    i0 = len(S)
    dedans = [C0 + unit(p - C0) * (np.linalg.norm(p - C0) - (.5 if p[1] > 22 else .8)) for p in B]                       # épaisseur du bord
    fond = []
    for j in range(n):
        d = vers(unit(B[j] - C0), dp, .15)
        fond.append(C0 + d * (rayon_tete(d) - 1.0) if B[j][1] > 16.5 else B[j] * [.45, 0, .45] + [0, 16.4, .6])
    S = np.array(S + dedans + fond)
    k = lambda i, j: i * n + j % n

    def p_toile(i, j):
        a, b = S[k(i, j)], S[k(i, j + 1)]                             # bord avant de la facette
        c = S[k(i + 1, j) if i < r - 1 else r * n]                    # l'arête qui file vers la pointe
        plis = i >= 1 and j in (0, n - 1) or i >= 3 and j in (3, 6, n - 4, n - 7)
        if j == n - 1:                                                # la couture du faîte, vue de l'autre côté
            a, c = b, S[k(i + 1, j + 1) if i < r - 1 else r * n]

        def p(f):
            im = plein(TISSU[3 if i > 1 or j in front else 2])(f)     # le bas de la nuque, dans l'ombre
            if i == 1 and j in front:
                im[f.dist(a, b) < 1.05 * T1] = TISSU[4]              # filet clair le long de l'ourlet
            if plis:                                                  # couture du faîte et plis tirés vers la pointe
                im[f.dist(a, c) < 1.05 * T1] = TISSU[1]
            return im
        return p, {"rang": c - a if plis else S[k(i, j + 1)] - S[k(i, j)]}
    F = []
    for j in range(n):
        q = lambda i: [k(i, j), k(i + 1, j), k(i + 1, j + 1), k(i, j + 1)]
        h = S[k(0, j + 1)] - S[k(0, j)]
        F.append((q(0), plein(OURLET[3]), {"rang": h}) if j in front else (q(0), plein(TISSU[2])))
        for i in range(1, r - 1):
            F.append((q(i), *p_toile(i, j)))
        F.append(([k(r - 1, j), r * n, k(r - 1, j + 1)], *p_toile(r - 1, j)))
        if j in front:
            a, b = i0 + j, i0 + (j + 1) % n
            F.append(([k(0, j), k(0, j + 1), b, a], plein(OURLET[2]), {"rang": h}))
            F.append(([a, b, b + n, a + n], plein(TISSU[0]), {"rang": h}))
    m.maille("tete", "capuche", (S, F))


# ───────────────────────────── tête ─────────────────────────────
def visage(m):
    """La tête du Genin, sans les facettes que la capuche cache, avec l'ombre de la capuche sur les joues."""
    avant = len(m.mailles)
    mc.tete(m)
    q = next(q for q in m.mailles[avant:] if q["nom"] == "tete")
    F, O = [], []

    def ombre(p):
        return lambda f: assombrir(p(f))
    for (f, p), o in zip(q["F"], q["O"]):
        c = q["S"][f].mean(0)
        a = abs(math.degrees(math.atan2(c[0], -(c[2] + .6))))
        if c[1] > 26.5 or a > 118 and c[1] > 16:
            continue
        F.append((f, ombre(p) if a > 74 else p))                      # facettes entières : le bord de l'ombre reste net
        O.append(o)
    q["F"], q["O"] = F, O
    # la plaque au nuage du bandeau, cousue sur le front de la capuche
    L = emprunte(mc.bandeau, garde=("plaque",))
    m.mailles.append(deplace(L["plaque"], d=(0, .15, -.28)))
    mc.feuille(m)                                                     # la tige passe devant le bord de la capuche


def yeux(m):
    """Les yeux du Genin ; le globe a son os et se prolonge dans l'orbite : le regard peut balayer sans ouvrir de jour."""
    with regle(hors_tete=lambda S, F, garde=0: (S, F)):
        for s in (1, -1):
            mc.oeil(m, s)
    for s, k in ((1, "d"), (-1, "g")):
        c, a = mc.axe_oeil(s)
        q = next(q for q in m.mailles if q["nom"] == "oeil_" + k)
        q["os"] = "oeil_" + k
        n = 12
        S = np.array(q["S"])
        S = np.concatenate([S, c + (S[:n] - c - a * .85) * .90 - a * 1.1])
        q["S"] = c + (S - c) * .990                                   # un cheveu plus petit que l'orbite : il tourne dedans
        o = len(S) - n
        for i in range(n):
            q["F"].append(([o + i, o + (i + 1) % n, (i + 1) % n, i], q["F"][0][1]))      # même peinture que le blanc de l'œil
            q["O"].append(q["O"][0])


# ───────────────────────────── tenue ─────────────────────────────
#         y     cz    rx   rz
BUSTE = [(5.6, 3.6, 4.4, 4.2), (8.6, 2.9, 5.9, 5.1), (12.0, 1.0, 5.7, 4.7), (15.4, -.3, 4.4, 3.8)]


def tour_buste(y, plus=0.0, n=12):
    cz, rx, rz = (np.interp(y, [q[0] for q in BUSTE], [q[k] for q in BUSTE]) for k in (1, 2, 3))
    return M.anneau(0, y, cz, rx + plus, rz + plus, n, exposant=2.3)


def tenue(m):
    m.maille("corps", "buste", M.anneaux([tour_buste(q[0]) for q in BUSTE], True, False), mat(TISSU, 2.0, .3))

    # plastron : des lames de laque sombre qui se recouvrent, un reflet en haut de chacune
    A = [tour_buste(y, e) for y, e in ((8.0, .10), (8.0, .62), (13.6, .55), (14.6, .2))]
    S, F0 = M.anneaux(A, False, False)

    def p_lames(f):
        im = plein(LAQUE[2])(f)
        r = f.Y % 5
        im[r == 4] = LAQUE[3]
        im[r == 0] = LAQUE[0]
        return im
    m.maille("corps", "plastron", (S, [(f, plein(OR[1]) if q < 12 else p_lames) for q, f in enumerate(F0)]), niveau=(Y_, 8.0))

    # ceinture de toile claire et pan rouge entre les jambes
    A = [tour_buste(6.7, .30), tour_buste(7.0, .8), tour_buste(8.15, .8), tour_buste(8.3, .3)]

    def p_ceinture(f):
        if f.N[2] > .1:                                               # dans le dos, sous la cape, rien de clair ne doit luire entre les jambes
            return plein(TISSU[1])(f)
        im = f.ton(OURLET, 2.7, .5)
        im[f.Y == 2] = OURLET[1]
        return im
    m.maille("corps", "ceinture", M.anneaux(A, False, False), p_ceinture, niveau=(Y_, 7.0))
    G = [[(-2.3, 7.2, -2.7), (2.3, 7.2, -2.7)], [(-2.4, 6.1, -3.1), (2.4, 6.1, -3.1)], [(-2.5, 5.3, -3.9), (2.5, 5.3, -3.9)]]
    m.maille("corps", "pan", nappe(G, .3, lambda i, j: (plein(TISSU[3]) if i == 0 else plein(OURLET[3]), {"haut": Y_}), plein(TISSU[1]), mat(OURLET, 2.4, .4)))


def col(m):
    """Le tissu de la capuche roulé autour du cou, assez large et assez haut sur les côtés pour avaler les bouts de l'ourlet ; une attache d'or le ferme."""
    n, A = 14, []
    for g, r in ((-85, 1.5), (-35, 2.1), (20, 2.2), (70, 1.9), (135, 1.5)):
        e, h = r * math.cos(math.radians(g)), r * math.sin(math.radians(g))
        a = M.anneau(0, 0, -.1, 8.8 + e, 6.2 + e, n, tour=0, exposant=2.2)
        avant = np.clip(-a[:, 2] / 8, 0, 1)
        a[:, 1] = 14.7 + h * (1 - .15 * avant) - 1.7 * avant ** 2       # il plonge vers l'avant, sous le menton
        if g > 0:                                                     # et son bord monte sur les côtés
            a[:, 1] += 1.1 * (a[:, 0] / (8.8 + e)) ** 4
        A.append(a)
    S, F0 = M.anneaux(A, False, False)

    def p(rg):
        def q(f):
            im = plein(TISSU[(1, 3, 3, 3)[rg]])(f)
            if rg == 2:
                im[f.Y == 0] = TISSU[1]                               # un seul pli, tout autour
            if rg == 1:
                im[f.Y == -1] = TISSU[4]
            return im
        return q

    def uv(f, rg):
        """Facette posée à plat, rangées comptées depuis le pli (le bord commun aux rangs 1 et 2) : le trait fait le tour sans marche."""
        w, h_ = np.linalg.norm(S[f[1]] - S[f[0]]) * D, np.linalg.norm(S[f[2]] + S[f[3]] - S[f[0]] - S[f[1]]) / 2 * D
        d, bas, haut = (w - np.linalg.norm(S[f[2]] - S[f[3]]) * D) / 2, *((-h_, 0) if rg < 2 else (0, h_))
        return {"uv": {f[0]: (0, bas), f[1]: (w, bas), f[2]: (w - d, haut), f[3]: (d, haut)}}
    S = np.array(S)
    m.maille("corps", "col", (S, [(f, p(q // n), uv(f, q // n)) for q, f in enumerate(F0)]))
    # l'intérieur du col, sombre : rien ne se voit au travers entre le menton et le tissu
    S, F0 = M.anneaux([A[2] * [.93, 1, .93] - [0, .4, 0], A[2] * [.45, 1, .45] + [0, 1.0, 0]], False, True)
    m.maille("corps", "col_fond", (S, F0), plein(TISSU[0]))
    attache(m)


def attache(m):
    """L'attache d'or : la volute du bandeau en rouge sombre, au texel près, sur presque tout le disque."""
    c, u, (h, l) = V3(0, 12.75, -8.5), V3(-1, 0, 0), MINI_VOLUTE.shape
    w = unit([0, -.10, -1])
    v = np.cross(w, u)
    S, F = peau_tendue([np.array([c + (u * math.cos(a) + v * math.sin(a)) * r + w * e for a in (2 * math.pi * (i + .5) / 12 for i in range(12))])
                        for r, e in ((1.95, -.35), (1.95, .1), (1.76, .4))], (False, True))
    S = np.array(S)

    def p(f):
        im = plein(OR[3])(f)
        i, j = h // 2 - (f.Y - 10), f.X - 10 + l // 2
        ok = (i >= 0) & (i < h) & (j >= 0) & (j < l)
        ok[ok] = MINI_VOLUTE[i[ok], j[ok]]
        im[ok] = TISSU[1]
        return im
    m.maille("corps", "attache", (S, [(f, mat(OR, 2.4, 1.2)) if q < 24 else (f, p, {"uv": {i: ((S[i] - c) @ u * D + 10.5, (S[i] - c) @ v * D + 10.5) for i in f}})
                                      for q, f in enumerate(F)]))


def cape(m):
    """Cape courte : panneau du dos parfaitement plan, il porte l'emblème ; les côtés passent derrière les genoux."""
    Y0, Z0, Y1, Z1 = 14.3, 6.0, 4.3, 12.6
    zc = lambda y: Z0 + (Y0 - y) * (Z1 - Z0) / (Y0 - Y1)
    demi = [[(3.8, Y0, zc(Y0)), (6.8, 14.4, 3.4), (8.2, 14.0, -.4)],
            [(4.6, 9.6, zc(9.6)), (10.2, 10.0, 6.8), (13.2, 10.4, 3.8)],
            [(5.6, Y1, zc(Y1)), (11.8, 4.6, 9.6), (14.8, 5.3, 6.2)]]
    G = np.array([[(-x, y, z) for x, y, z in L[::-1]] + L for L in demi], float)
    G[2, 5] = 11.9, 7.8, 7.4                                          # du côté du kunai, le coin avant reste caché derrière l'avant-bras
    d = G[1] - G[2]
    G = np.concatenate([G[:2], [G[2] + d / np.linalg.norm(d, axis=-1, keepdims=True) * .95], G[2:]])
    nr = unit([0, Z1 - Z0, Y0 - Y1])
    vh = unit(Y_ - nr * nr[1])
    E = np.array([[c == "#" for c in l] for l in mc.EMBLEME_28])
    n = len(E)
    clos = lambda E: np.maximum.accumulate(E, 1) & np.maximum.accumulate(E[:, ::-1], 1)[:, ::-1]
    creux = clos(E) & clos(E.T).T & ~E
    cb = round(np.array([0, 9.75, zc(9.75)]) @ vh * D)

    def p_dos(f):
        im = plein(TISSU[3])(f)
        i, j = cb + n // 2 - 1 - f.Y, f.X + n // 2
        ok = (i >= 0) & (i < n) & (j >= 0) & (j < n)
        for q, c in ((creux, TISSU[0]), (E, OURLET[4])):
            k = ok.copy()
            k[ok] = q[i[ok], j[ok]]
            im[k] = c
        return im

    def dehors(i, j):
        if i == 2:
            return plein(OURLET[3]), {"rang": G[3, j + 1] - G[3, j]}
        if j == 2:
            return p_dos, {"haut": Y_}
        c = j + 1 if j < 2 else j                                     # la couture du côté du dos
        a, b = G[i, c], G[i + 1, c]

        def p(f):
            im = plein(TISSU[2])(f)
            if j in (1, 3):
                im[f.dist(a, b) < 1.02 * T1] = TISSU[4]
            return im
        return p, {"haut": a - b}
    S, F = nappe(G, .35, dehors, plein(DOUBLURE), mat(OURLET, 2.6, .4))
    for q in range(10):                                               # l'ourlet se voit aussi par-dessous, entre les jambes et le socle
        i = 2 * (2 * 5 + q // 2) + 1
        if q % 2 == 0:
            F[i] = (F[i][0], plein(OURLET[2]), {"rang": S[F[i][0][1]] - S[F[i][0][0]]})
    m.maille("cape", "cape", (S, F))


# ───────────────────────────── jambes ─────────────────────────────
def jambe(m, s):
    """La culotte rouge du Genin, tendue de la hanche au genou plié, son ourlet crème, puis le mollet bandé qui redescend vers le talon."""
    k = "d" if s > 0 else "g"
    hanche, mi, genou = V3(3.6, 8.6, 4.2), V3(8.0, 11.1, 2.4), V3(12.0, 12.6, -.9)
    t = unit(genou - mi)
    A = [bague((1.6, 8.0, 4.4), mi - hanche, Y_, 2.1, n=8), bague(hanche, mi - hanche, Y_, 2.7, n=8), bague(mi, genou - hanche, Y_, 3.0, 2.9, n=8),
         bague(genou, t, Y_, 2.75, 2.6, n=8), bague(genou + t * 1.35, t, Y_, 1.5, 1.4, n=8)]      # il part de l'intérieur du buste, au ton de la cape
    S, F0 = peau_tendue(A, (False, True))
    m.maille("cuisse_" + k, "cuisse_" + k, cote((S, [(f, plein(TISSU[2]) if q < 24 else mat(TISSU, 2.1, .75), {"haut": Y_}) for q, f in enumerate(F0)]), s))
    a, b = genou + V3(.1, -.9, .2), V3(6.35, H + 1.7, 1.2)
    w = unit(b - a)
    L = np.linalg.norm(b - a)
    # le bas de la culotte, sous le genou : même ourlet que les manches
    e1 = unit(Y_ - w * w[1])                                           # vers le pli, contre la cuisse
    A = [bague(a + w * d - e1 * e, w, e1, r1, r2, n=8) for d, r1, r2, e in ((-.4, 2, 2, 0), (2.4, 2.1, 2.2, .3), (2.4, 2.2, 2.42, .3), (3.4, 2.15, 2.36, .3), (3.4, 1.6, 1.7, .2))]
    S, F0 = M.anneaux(A, False, False)
    m.maille("cuisse_" + k, "ourlet_" + k, cote((S, [(f, (mat(TISSU, 2.1, .75), mat(OURLET, 2.7, .6), mat(OURLET, 2.7, .6), plein(OURLET[1]))[q // 8], {"haut": -w}) for q, f in enumerate(F0)]), s))
    p, o = bandage(w + np.cross(w, [.12, 0, .12]))
    m.maille("cuisse_" + k, "mollet_" + k, cote((lambda S, F: (S, [(f, p, o) for f in F]))(*manchon([a + w, a + w * L * .5, b], [1.9, 2.05, 1.45], 7, bouts=(False, False))), s))


def pieds(m):
    """Les pieds palmés du Genin, posés à plat sur la pierre."""
    L = emprunte(lambda t: (mc.jambe(t, 1), mc.jambe(t, -1)), garde=("pied_d", "pied_g"))
    for s, k in ((1, "d"), (-1, "g")):
        q = deplace(L["pied_" + k], tourne(Y_, -4 * s), (1.75 * s, H, .5), .92, (4.45 * s, 0, 0))
        m.mailles.append(dict(q, os="cuisse_" + k))


# ───────────────────────────── bras ─────────────────────────────
EP_D, EP_G = V3(4.9, 13.2, -1.0), V3(-4.9, 13.2, -1.0)
PRISE, AXE = V3(10.7, 11.4, -8.3), unit([.42, .90, -.12])               # le poing sur le kunai, et la direction de la lame
POIGNET_D = V3(9.9, 10.5, -6.0)
POIGNET_G = V3(-2.3, H + 2.7, -3.9)
BRAS = {"d": [EP_D, coude(EP_D, POIGNET_D, 5.6, 4.8, (.5, -1, .1)), POIGNET_D],
        "g": [EP_G, coude(EP_G, POIGNET_G, 4.3, 3.7, (-.3, -.2, -1)), POIGNET_G]}


def main_posee(m):
    """Main gauche posée sur la pierre : le dos bombé, trois doigts bien écartés et le pouce, bouts à plat."""
    c = POIGNET_G
    o = V3(-1.3, H, -4.9)                                             # d'où partent les doigts
    d = lambda g, l, y: o + V3(math.sin(math.radians(g)) * l, y, -math.cos(math.radians(g)) * l)
    m.maille("main_g", "paume_g", membre([c, o + (-.15, 1.55, .3), o + (0, .8, -1.1)], [.95, 1.5, 1.3], [.85, .82, .5], haut=Y_), peau(4.0))
    for i, (g, l) in enumerate(((-36, 4.0), (-1, 4.3), (34, 4.0))):
        doigt(m, "main_g", "doigt_g%d" % (i + 1), [d(g, .8, .95), d(g, l * .6, 1.0), d(g, l, .45)], .54, .5, Y_)
    doigt(m, "main_g", "doigt_g4", [d(82, .3, 1.0), d(84, 1.9, .9), d(80, 3.2, .45)], .52, .5, Y_)


def kunai(m, o, d, face):
    """Kunai : lame en losange à arête, collerette, manche bandé, anneau. o : milieu du manche ; d : vers la pointe ; face : vers l'œil."""
    n = aligne(d, face)
    t = np.cross(d, n)
    pt = lambda x, y, z: o + t * x + d * y + n * z
    A = [[pt(l, y, 0), pt(0, y, e), pt(-l, y, 0), pt(0, y, -e)] for y, l, e in ((2.6, .5, .42), (4.3, 1.75, .55), (9.7, .04, .04))]
    S, F = M.anneaux(A, True, False)
    if np.dot(normale(np.array(S)[F[0]]), np.array(S)[F[0]].mean(0) - pt(0, 3.5, 0)) < 0:
        F = [f[::-1] for f in F]

    def p_lame(f):
        im = plein(METAL[3 if f.N @ t < 0 else 2])(f)
        s = 1 if (f.Q.mean(0) - o) @ t > 0 else -1
        if max((f.Q - o) @ d) > 5:       # le fil, clair, sur les grands pans seulement
            im[f.dist(pt(1.75 * s, 4.3, 0), pt(.04 * s, 9.7, 0)) < 1.55 * T1] = METAL[5]
        return im
    L = []
    for f in F:
        c = (np.array(S)[f].mean(0) - o) @ t
        L.append((f, p_lame, {"rang": pt(.04 * np.sign(c), 9.7, 0) - pt(1.75 * np.sign(c), 4.3, 0)}))
    m.maille("main_d", "lame", (S, L))
    m.maille("main_d", "collerette", manchon([pt(0, 2.1, 0), pt(0, 2.8, 0)], [.82, .72], 6, haut=n, bouts=(True, True)), mat(OR, 2.6, 1.0), haut=d)

    def p_manche(f):
        im = f.ton(TISSU, 2.6, .9)
        im[(f.X + f.Y) % 4 < 2] = OURLET[3]
        return im
    m.maille("main_d", "manche", manchon([pt(0, -2.5, 0), pt(0, 2.2, 0)], [.5, .5], 6, haut=n, bouts=(True, False)), p_manche, haut=d)
    k, S, F = 8, [], []
    for i in range(k):
        a = 2 * math.pi * (i + .5) / k
        for r, e in ((1.3, .3), (1.3, -.3), (.68, -.3), (.68, .3)):
            S.append(pt(math.cos(a) * r, -3.5 + math.sin(a) * r, e))
        for j in range(4):
            F.append([i * 4 + j, i * 4 + (j + 1) % 4, ((i + 1) % k) * 4 + (j + 1) % 4, ((i + 1) % k) * 4 + j])
    S = np.array(S)
    if np.dot(normale(S[F[0]]), S[F[0]].mean(0) - pt(0, -3.5, 0)) < 0:
        F = [f[::-1] for f in F]
    m.maille("main_d", "anneau", (S, F), mat(OR, 2.7, 1.0), haut=d)


def bras_(m):
    for k in "dg":
        mc.bras(m, k, BRAS[k])
    # la manche gauche, plus étroite et plus longue : elle suit le bras tendu vers la pierre au lieu de bâiller
    a, b, c = BRAS["g"]
    m.mailles = [deplace(q, d=unit(b - a), k=.80, centre=a) if q["nom"] == "manche_g" else q for q in m.mailles if q["nom"] != "poignet_g"]
    w = unit(c - b)
    m.maille("main_g", "poignet_g", manchon([c - w * 1.3, c + w * .3], [1.02, 1.0], 6, bouts=(False, False)), peau(4.0), haut=w)
    q, w = next(q for q in m.mailles if q["nom"] == "avant_bras_d"), unit(BRAS["d"][2] - BRAS["d"][1])
    c = q["S"][12:18].mean(0)
    q["S"][12:] = c + (q["S"][12:] - c) * .9 - w * .4                 # la bande s'arrête avant la paume : aucun coin ne la perce
    with regle(BRAS_D=BRAS["d"], BRAS_G=BRAS["g"]):
        poigne(m, "d", PRISE, AXE, (1, 0, .45), (-.3, 0, -1), .55, POIGNET_D)
    kunai(m, PRISE, AXE, (-.34, .1, -.93))
    main_posee(m)


# ───────────────────────────── socle ─────────────────────────────
ZS = 1.2                                                              # centre du socle
# plaques de mousse : (angle du milieu depuis l'avant, demi-largeur, longueur des coulures en texels)
PLAQUES = [(-50, 27, 8), (34, 17, 6), (100, 22, 7), (-125, 20, 7), (165, 20, 6)]
FRANGE = [int(c) for c in "2221100033322211444330002222110033311"]      # coulures, colonne par colonne : ce qui manque à chacune


def angle_socle(P):
    return np.degrees(np.arctan2(P[..., 0] / 12.0, -(P[..., 2] - ZS) / 11.0))


def socle(m):
    q = lambda y, r: M.anneau(0, y, ZS, 12.0 * r, 11.0 * r, 8)
    A = [q(0, 1.06), q(1.5, 1.04), q(1.75, .93), q(2.4, .93), q(2.75, 1.03), q(H - .35, 1.03), q(H, .995)]
    S, F0 = peau_tendue(A, (True, True))
    joints = {1: ((-9, 0, 9), (11, 0, 9)), 4: ((5, 0, 9), (-14, 0, 9))}

    def p(rg, i):
        def r(f):
            c = round(f.Q.mean(0) @ f.u * D)
            x, y = f.X - c, f.Y
            im = plein(PIERRE[(3, 4, 1, 2, 4, 5)[rg]])(f)
            if rg in (0, 4):
                h = y.max()
                im[y == h] = PIERRE[5]
                im[y == 0] = PIERRE[2]
                g = ((7, -12)[i % 2] if rg == 0 else (-13, 9, 2, -6)[i % 4])            # un joint par pan, une lèvre claire à côté
                im[(x == g) & (y > 0)] = PIERRE[1]
                im[(x == g + 1) & (y > 0) & (y < h)] = PIERRE[4 if rg == 0 else 5]
            if rg >= 4:
                mousse(f, im)
            return im
        return r

    def mousse(f, im):
        a = angle_socle(f.P)
        k, ombre_ = np.zeros(a.shape, bool), np.zeros(a.shape, bool)
        for g, l, h in PLAQUES:
            e = np.abs((a - g + 180) % 360 - 180) / l
            n_ = np.floor(((a - g + 180) % 360) * 12 * math.pi / 180 * D).astype(int)
            bas = h * np.sqrt(np.clip(1 - e * e, 0, 1)) - np.array(FRANGE)[n_ % len(FRANGE)] * (e < 1)
            d = (H - f.P[..., 1]) * D
            ok = (e < 1) & (d < bas)
            k |= ok
            ombre_ |= ok & (d >= bas - 1)
        im[k] = MOUSSE[3 if f.N[1] > .3 else 2]
        im[ombre_] = MOUSSE[1]

    def p_dessus(f):
        im = plein(PIERRE[4])(f)
        P = (np.floor(f.P * D / 2) + .5) * 2 / D                       # marches franches de deux texels
        x, z = P[..., 0], P[..., 2]
        im[(x / 7.5) ** 2 + ((z - 2.5) / 6.5) ** 2 < 1] = PIERRE[2]   # à l'ombre du corps
        im[(np.abs(x) < 6) & (np.abs(z + 2) < 3.5)] = PIERRE[2]
        for s in (1, -1):
            u_, w_ = (x - 7.4 * s) * .96 + (z + 1.6) * .28 * s, (z + 1.6) * .96 - (x - 7.4 * s) * .28 * s
            im[(np.abs(u_ / 4.6) ** 2.4 + np.abs(w_ / 5.4) ** 2.4) < 1] = PIERRE[2]
        im[((x + .8) / 4.2) ** 2 + ((z + 6.2) / 2.9) ** 2 < 1] = PIERRE[2]
        a, r = angle_socle(P), np.maximum.reduce([np.abs(x) / 11.09, np.abs(z - ZS) / 10.16, (np.abs(x) / 12.0 + np.abs(z - ZS) / 11.0) / 1.307])
        for g, l, h in PLAQUES:
            e = np.abs((a - g + 180) % 360 - 180) / l
            fond_ = 1 - (.10 + .045 * h) * np.sqrt(np.clip(1 - e * e, 0, 1)) * .55
            im[(e < 1) & (r > fond_)] = MOUSSE[3]
            im[(e < 1) & (r > fond_) & (r < fond_ + .03)] = MOUSSE[1]
        return im
    F = []
    for j, f in enumerate(F0):
        rg, i = j // 8, j % 8
        if rg < 6:
            F.append((f, p(rg, i), {"niveau": (Y_, A[rg][0][1])}))
        else:
            F.append((f, p_dessus if S[f[0]][1] > 1 else plein(PIERRE[1]), {"haut": (0, 0, -1)}))
    m.maille("socle", "socle", (S, F))


# ───────────────────────────── assemblage et boucle ─────────────────────────────
DUREE = 3.0


def modele_veilleur():
    m = Mascotte("veilleur", D)
    for o, piv, par in (("racine", (0, 0, 0), None), ("socle", (0, 0, ZS), "racine"), ("corps", (0, 7.4, 3.4), "racine"), ("tete", (0, 15.2, -.3), "corps"),
                        ("feuille", tour_tete(bouche(55), .1, [55])[0], "tete"),
                        ("gorge", (0, 17.0, -3.0), "tete"), ("cape", (0, 14.2, 4.6), "corps")):
        m.os(o, piv, par)
    for s, k in ((1, "d"), (-1, "g")):
        m.os("paupiere_" + k, axe_oeil(s)[0], "tete")
        m.os("oeil_" + k, axe_oeil(s)[0], "tete")
        m.os("bras_" + k, BRAS[k][0], "corps")
        m.os("avant_bras_" + k, BRAS[k][1], "bras_" + k)
        m.os("main_" + k, BRAS[k][2] if k == "g" else PRISE, "avant_bras_" + k)
        m.os("cuisse_" + k, (3.6 * s, 8.6, 4.2), "racine")
    socle(m)
    with regle(OUVERTURE={"d": (45, 7), "g": (42, 7)}):
        visage(m)
        yeux(m)
        capuche(m)
        tenue(m)
        col(m)
        cape(m)
        for s in (1, -1):
            jambe(m, s)
        pieds(m)
        bras_(m)
        repos(m)
    return m


def repos(m):
    """La boucle : respiration, regard qui balaie, un clignement, la cape qui suit. La tête est un
    peu tournée vers celui qui arrive."""
    d, n = DUREE, 60
    T = [round(d * i / n, 4) for i in range(n + 1)]
    piste = lambda f: [(t, tuple(np.broadcast_to(f(t / d), 3))) for t in T]
    regard_ = courbe((0, 0), (.25, 0), (.75, 1), (1.12, 1), (1.72, -1), (2.10, -1), (2.52, 0), (d, 0))     # + : vers sa droite (gauche de l'écran)
    tete_ = courbe((0, 0), (.30, 0), (.95, 1), (1.20, 1), (1.95, -1), (2.20, -1), (2.80, 0), (d, 0))
    souffle = lambda t: (1 - math.cos(2 * math.pi * t)) / 2
    clin = courbe((0, 0), (2.36, 0), (2.46, 1), (2.54, 1), (2.70, 0), (d, 0))
    P = {"corps": {"position": piste(lambda t: (0, .26 * souffle(t), 0)), "rotation": piste(lambda t: (-.7 * souffle(t), 0, 0))},
         "tete": {"rotation": piste(lambda t: (.5 * souffle(t), 3 - 3.4 * float(tete_(t * d)), 1.5 - .8 * float(tete_(t * d))))},
         "gorge": {"scale": piste(lambda t: (1 + .04 * souffle(2 * t), 1 + .08 * souffle(2 * t), 1 + .14 * souffle(2 * t)))},
         "cape": {"rotation": piste(lambda t: (-2.2 * souffle(t - .12) + 2.2 * souffle(-.12), 0, 1.3 * onde(t, .6)))},
         "feuille": {"rotation": piste(lambda t: (0, 2.0 * onde(t, .6), 2.6 * onde(t, 1.1)))},
         "bras_d": {"rotation": piste(lambda t: (-1.0 * onde(t, .5), 0, 0))},
         "main_d": {"rotation": piste(lambda t: (0, 0, 1.6 * onde(t, .9)))}}
    for k in "dg":
        P["oeil_" + k] = {"rotation": piste(lambda t: (0, -(11 if regard_(t * d) > 0 else 16) * float(regard_(t * d)), 0))}
        total = mc.OUVERTURE[k][0] + FERMETURE
        P["paupiere_" + k] = {"rotation": list(zip(T, map(tuple, angles([tourne(m.axes["paupiere_" + k], -total * float(clin(t))) for t in T]))))}
    # la main gauche ne quitte pas la pierre : bras et avant-bras se replient pour elle
    m.anim("repos", d, P)
    a0, b0, c0 = BRAS["g"]
    l1, l2 = np.linalg.norm(b0 - a0), np.linalg.norm(c0 - b0)
    r1, r2, r3 = [], [], []
    for t in T:
        R, tr = m.pose("repos", t)["corps"]
        c = R.T @ (c0 - tr)                                           # la place du poignet, vue du corps
        b = coude(a0, c, l1, l2, b0 - (a0 + c0) / 2)
        q1 = entre(b0 - a0, b - a0)
        q2 = entre(c0 - b0, q1.T @ (c - b))
        r1.append(q1)
        r2.append(q2)
        r3.append((R @ q1 @ q2).T)
    for o, r in (("bras_g", r1), ("avant_bras_g", r2), ("main_g", r3)):
        P[o] = {"rotation": list(zip(T, map(tuple, angles(r))))}
    m.anim("repos", d, P)


# ───────────────────────────── sorties ─────────────────────────────
PLANCHE = [dict(yaw=0, pitch=6), dict(yaw=35, pitch=10), dict(yaw=-35, pitch=10), dict(yaw=90, pitch=5), dict(yaw=180, pitch=8), dict(yaw=25, pitch=48),
           dict(yaw=-25, pitch=-12), dict(yaw=0, pitch=4, silhouette=True)]
PORTRAIT_V = dict(yaw=-20, pitch=7, taille=1000, cadre=((-.2, 16.6, 0), 41.5))
AVATAR_V = dict(yaw=-14, pitch=5, taille=512, cadre=((1.9, 23.7, -3), 30), sol=False)           # la feuille et la lame du kunai tiennent entières



def scene():
    """Le modèle tel que scenes.py l'attend pour écrire les images du launcher : sa boucle s'appelle « scene »."""
    m = modele_veilleur()
    m.anims = {"scene": m.anims["repos"]}
    return m


def launcher():
    """Image fixe, boucle et ombre seule, par la même chaîne que les autres poses (même angle, même échelle, sans perte)."""
    sc.POSES["veilleur"] = scene
    with regle_scenes(BOUCLES=sc.BOUCLES + ("veilleur",), PROCESSUS=PROC):
        sc.ecrire("veilleur", 1365)                                   # 1365 Ko = 1,4 Mo


@contextmanager
def regle_scenes(**k):
    avant = {n: getattr(sc, n) for n in k}
    vars(sc).update(k)
    try:
        yield
    finally:
        vars(sc).update(avant)


LIVRAISON = ("veilleur.bbmodel", "planche.png", "portrait.png", "avatar.png", "repos.gif")

if __name__ == "__main__":
    import time
    t0, quoi = time.time(), sys.argv[1] if len(sys.argv) > 1 else "tout"
    os.makedirs(SORTIE_V, exist_ok=True)
    ici = lambda f: os.path.join(SORTIE_V, f)
    if quoi not in ("launcher", "copie"):
        m = modele_veilleur()
        if quoi in ("tout", "modele"):
            m.bbmodel(ici("veilleur.bbmodel"))
        else:
            m.cuire()
        print("atlas", m.C, m.triangles(), "triangles, bornes", *np.round(m._bornes(), 1))
        print("\n".join(sorted(set(m.controle()))) or "contrôle vide", flush=True)
    if quoi == "compte":
        print(*("%s:%d" % (q["nom"], sum(len(f[0]) - 2 for f in q["F"])) for q in m.mailles))
    if quoi in ("tout", "planche"):
        planche(m, ici("planche.png"), [dict(v, taille=600, anim="repos") for v in PLANCHE], processus=PROC)
    if quoi in ("tout", "portrait"):
        for nom, k in (("portrait", PORTRAIT_V), ("avatar", AVATAR_V)):
            m.rendu(**dict(k, anim="repos")).save(ici(nom + ".png"))
    if quoi in ("tout", "gif"):
        rendus_ = mc.rendus
        with regle(rendus=lambda m, vues, processus=0: rendus_(m, vues, PROC)):
            mc.film(m, ici("repos.gif"), "repos", 50, PORTRAIT_V["cadre"], -20)
    if quoi in ("tout", "launcher"):
        launcher()
    if quoi in ("tout", "copie"):
        os.makedirs(MAQUETTES, exist_ok=True)
        for f in LIVRAISON:
            shutil.copy2(ici(f), MAQUETTES)
    if quoi == "voir":
        V = [dict(VUE, fond=("3a1016", "0a0608"), taille=700, anim="repos") | v for v in eval(sys.argv[2] if len(sys.argv) > 2 else "[dict()]")]
        planche(m, os.path.join(SORTIE_V, "travail", (sys.argv[3] if len(sys.argv) > 3 else "voir") + ".png"), V, colonnes=min(len(V), 3), processus=PROC)
    print(round(time.time() - t0, 1), "s")

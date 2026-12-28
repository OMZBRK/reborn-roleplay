# -*- coding: utf-8 -*-
"""
« Le Cavalier du nuage » : la mascotte de Reborn assise en tailleur sur un petit nuage dont les bords s'enroulent en volutes.
Tête, yeux, bandeau, feuille, cape, mains et pieds viennent tels quels de mascotte.py et scenes.py : c'est la même grenouille.
Ici : le kimono à manches larges, les jambes croisées, le nuage et sa traîne, l'ombre qui reste au sol, la boucle.

    python -X utf8 nuage.py                 tout : _sorties/nuage (bbmodel, planche, portrait, avatar, repos.gif), images du launcher, copie
    python -X utf8 nuage.py launcher        les trois images du launcher seulement
    python -X utf8 nuage.py modele | images | gif | copie      une partie de _sorties/nuage, ou la copie dans Maquettes
    python -X utf8 nuage.py voir "[dict(), dict(yaw=30), dict(cadre=((0, 9, -9), 16))]"      vues de travail
    python -X utf8 nuage.py cles 0,.4,.8,1.2                                                images clés de la boucle
"""
import shutil

import scenes
from scenes import *                                                  # noqa: F403

SORTIE = os.path.join(ICI, "_sorties", "nuage")
COPIE = os.path.join(os.path.expanduser("~"), "Desktop", "Reborn - Gestion", "Maquettes", "communication", "mascotte")
PROCESSUS = 5
HAUSSE = 4.6                                                          # le cavalier se modèle à sa hauteur d'origine, puis tout monte d'autant
SOL = -HAUSSE                                                         # le sol, dans le repère où l'on modèle
NUEE = rampe("8a4a40 b98071 d8b0a0 ead4c6 f8e8da fff5e9 fffcf6")       # crème et blanc chaud, ombres rosées
BAS, HAUT = np.array([0, -1.0, 0]), np.array([0, 1.0, 0])


class Cavalier(Mascotte):
    """Le modèle fini est posé plus haut que là où il est peint : la peinture se cale toujours sur la position d'origine."""
    hausse = 0.0

    def cuire(self):
        for d in (-self.hausse, self.hausse):
            if d == self.hausse:
                super().cuire()
            for q in self.mailles:
                q["S"] = q["S"] + [0, d, 0]
        return self

    def monter(self, h):
        self.hausse = h
        for q in self.mailles:
            q["S"] = q["S"] + [0, h, 0]
        for o in self.oss.values():
            o["pivot"] = o["pivot"] + [0, h, 0]
        return self


# ───────────────────────────── nuage ─────────────────────────────
class Repere:
    """Plan bombé posé contre le nuage : a vers la droite de l'écran, b vers le haut, d vers l'extérieur.
    cap : direction regardée (0 = devant, 90 = son côté droit) ; rayon : bombé ; penche : le haut recule."""

    def __init__(self, c, cap, rayon=1e6, penche=0.0, dome=1e6):
        q, p = math.radians(cap), math.radians(penche)
        n = np.array([math.sin(q), 0, -math.cos(q)])
        self.c, self.r, self.dome = np.array(c, float), rayon, dome
        self.u, self.n, self.v = np.array([-math.cos(q), 0, -math.sin(q)]), n * math.cos(p) + HAUT * math.sin(p), HAUT * math.cos(p) - n * math.sin(p)

    def vers(self, a, b, d=0.0):
        k, d = a / self.r, d - b * b / (2 * self.dome)
        return self.c + self.u * (self.r + d) * math.sin(k) + self.n * ((self.r + d) * math.cos(k) - self.r) + self.v * b

    def depuis(self, P):
        q = P - self.c + self.n * self.r
        x, z, b = q @ self.u, q @ self.n, q @ self.v
        return np.arctan2(x, z) * self.r, b, np.hypot(x, z) - self.r + b * b / (2 * self.dome)


def enveloppe(rep, a, b):
    """De combien le nuage dépasse le plan bombé en (a, b) : les queues des volutes se couchent dessus."""
    k = a / rep.r
    e, o, d = rep.u * math.sin(k) + rep.n * math.cos(k), rep.c - rep.n * rep.r + rep.v * b, []
    for _, c, r in BOULES:
        x, y = (o - np.array(c)) / r, e / np.array(r)
        A, B, C = y @ y, x @ y, x @ x - 1
        if B * B - A * C > 0:
            d.append((-B + math.sqrt(B * B - A * C)) / A - rep.r)
    return max(d, default=-2.0) + b * b / (2 * rep.dome)


# la volute du logo : tours faits, rayon du milieu du trait, demi-largeur du trait (en parts du rayon)
SPIRALE = np.array([(0, .765, .235), (.25, .70, .235), (.5, .585, .215), (.75, .43, .18), (1.0, .245, .135), (1.12, .165, .105)])


BOUT, GOUTTE_ = (.115, 1.2), .185                                    # la boule finale : rayon et tour de son centre, son rayon


def trait(R, phase, sens, queue, base=None, pas=12, tension=.62):
    """Le trait d'une volute, vu de face : une queue en pointe (ou une base large) qui s'enfle, s'enroule et finit en boule.
    Rend les points, les demi-largeurs et la direction de l'extérieur."""
    T = np.append(np.arange(0, 1.1, 1 / pas), 1.12)
    r, h = (np.interp(T, SPIRALE[:, 0], SPIRALE[:, k]) * R for k in (1, 2))
    a = math.radians(phase) + sens * 2 * math.pi * T
    C = np.column_stack([r * np.cos(a), r * np.sin(a)])
    q, t = np.array(queue, float), unit(C[1] - C[0])
    t = unit(t + .35 * unit(np.array([C[0][0], C[0][1]])))             # la queue arrive un peu par l'extérieur
    m_ = C[0] - t * np.linalg.norm(q - C[0]) * tension
    U = np.array([0, .16, .34, .54, .77])
    Q = np.array([(1 - u) ** 2 * q + 2 * u * (1 - u) * m_ + u * u * C[0] for u in U])
    H = np.array([(.02 + .98 * u ** .75) * h[0] if base is None else base + (h[0] - base) * u for u in U])
    C, h = np.concatenate([Q, C]), np.concatenate([H, h])
    t = np.gradient(C, axis=0)
    t /= np.linalg.norm(t, axis=1)[:, None]
    return C, h, np.column_stack([t[:, 1], -t[:, 0]]) * sens


def teinte(Q, base, lum=1.1):
    """Un seul ton pour toute la facette, plus clair vers le ciel."""
    return plein(NUEE[int(np.clip(np.rint(base + lum * normale(Q)[1]), 0, len(NUEE) - 1))])


def volute(m, os_, nom, rep, R, phase, sens, queue, relief=1.45, creux=(TISSU[3], TISSU[2])):
    """Une volute en relief sur le bord du nuage : trait rond et clair, creux rouge."""
    C, h, E = trait(R, phase, sens, queue)
    n, S = len(C), []
    Z = [(enveloppe(rep, *C[i]) - (.15 if i else 1.1)) * (1 - i / 5) if i < 5 else 0 for i in range(n)]      # la queue épouse le nuage, sa pointe y plonge
    H = relief * np.clip(h / (.235 * R), .12, 1) ** .7
    for i in range(n):
        for o, d in ((1, -1.6), (1, .25 * H[i]), (.50, H[i]), (-.42, H[i]), (-1, .28 * H[i]), (-1, -.5)):
            S.append(rep.vers(*(C[i] + E[i] * h[i] * o), Z[i] + d))
    S, F = np.array(S), []
    ton = (4.0, 5.0, 5.6, 4.4, 2.6)
    for i in range(n - 1):
        for j in range(5):
            q = [i * 6 + j, (i + 1) * 6 + j, (i + 1) * 6 + j + 1, i * 6 + j + 1]
            q = q if sens > 0 else q[::-1]
            F.append((q, teinte(S[q], ton[j])))
    m.maille(os_, nom, (S, F))
    g = GOUTTE_ * R                                                   # la boule où finit le trait
    A = [[rep.vers(BOUT[0] * R * math.cos(k0) + g * e * math.cos(k), BOUT[0] * R * math.sin(k0) + g * e * math.sin(k), d * g) for k in (2 * math.pi * (i + .5) / 8 for i in range(8))]
         for k0 in (math.radians(phase) + sens * 2 * math.pi * BOUT[1],) for e, d in ((1, -.2), (1, .55), (.62, 1.12))]
    S, F = peau_tendue(A, (False, True))
    S = np.array(S)
    m.maille(os_, nom + "_goutte", (S, [(q, teinte(S[q], 5.2)) for q in F]))

    def p_creux(f):
        """Le fond de la volute : rouge, à l'ombre du trait en haut."""
        im = plein(creux[0])(f)
        a, b_, _ = rep.depuis(f.P)
        im[b_ > .12 * R] = creux[1]
        return im
    P = []                                                            # le fond s'arrête sous le trait : rien n'en dépasse là où la volute s'ouvre
    for i in range(10):
        k, l = math.radians(phase) + sens * 2 * math.pi * i / 10, np.interp(i / 10, [0, .6, .9], [.66, .56, .40]) * R
        P.append(rep.vers(l * math.cos(k), l * math.sin(k), -.02))
    m.maille(os_, nom + "_creux", (P, bout(10, 0, sens < 0)), p_creux)


# nom : repère (centre, cap, bombé, pente, dôme), rayon, phase, sens, queue, relief
VOLUTES = {"volute_d": (Repere((11.0, 3.2, -8.2), 16, 9, 6, 16), 4.4, -85, -1, (6.8, -3.2), 1.45),
           "volute_g": (Repere((-10.6, 2.6, -7.8), -40, 9, 6, 16), 5.3, -80, -1, (11.0, 1.8), 1.6),
           "volute_m": (Repere((1.6, .1, -11.3), 2, 9, 0, 14), 3.1, -80, -1, (8.8, 1.7), 1.2)}
BOULES = [  # nom, centre, rayons : le corps du nuage, plein de bosses, plus étroit et plat dessous
    ("assise", (0, 2.0, -1.2), (11.4, 4.0, 9.0)),
    ("flanc_d", (12.8, 2.7, -.2), (4.6, 4.0, 4.8)),
    ("flanc_g", (-13.4, 3.1, .8), (4.6, 4.2, 4.8)),
    ("arriere_d", (7.6, 2.0, 6.6), (5.8, 4.0, 4.6)),
    ("arriere_g", (-6.6, 2.4, 7.4), (6.0, 4.3, 4.8)),
    ("ventre", (.2, 1.5, -6.8), (8.8, 4.1, 4.6)),
    ("dessous", (-.5, -.2, -1.0), (9.6, 2.2, 7.6)),
    ("dos_volute_d", (9.55, 2.65, -3.13), (4.5, 3.96, 4.1)),          # derrière les deux grandes volutes, sans jour entre elles et leur queue
    ("dos_volute_g", (-8.11, 1.65, -3.76), (4.8, 4.77, 4.1)),
]


def dedans(P, c, r):
    """Distance relative au centre d'une bosse, 1 sur sa surface arrondie."""
    x, y, z = np.moveaxis(np.abs((P - np.asarray(c, float)) / r), -1, 0)
    return ((x ** 2.15 + z ** 2.15) ** (2 / .85 / 2.15) + y ** (2 / .95)) ** .45


def boule(m, os_, nom, c, r, n=10):
    """Bosse de nuage à facettes : un aplat par facette, un trait d'ombre là où elle rencontre une voisine."""
    c, r = np.array(c, float), np.array(r, float)
    A = []
    for g in (-62, -28, 4, 34, 62):
        g = math.radians(g)
        A.append(M.anneau(0, 0, 0, 1, 1, n, exposant=2.15) * math.cos(g) ** .85 * r + c + HAUT * r[1] * math.copysign(abs(math.sin(g)) ** .95, g))
    S, F = peau_tendue(A, (True, True))
    S = np.array(S)
    voisines = [(np.array(b), np.array(q)) for o, b, q in BOULES if o != nom]
    ombres = [(np.array(b), np.array(q)) for o, b, q in BOULES if o != nom and o[:4] in ("flan", "arri") and nom[:4] in ("flan", "arri")]

    def p(q):
        N = normale(S[q])
        k = int(np.clip(np.rint(4.5 + 1.4 * N[1]), 1, 6))

        def g(f):
            im = plein(NUEE[k])(f)
            for b, l in ombres:
                im[dedans(f.P, b, l) < .97 + .55 / l.min()] = NUEE[max(1, k - 1)]
            if N[1] > .7 and nom in ("assise", "ventre"):             # l'ombre du cavalier sur son siège
                e = np.hypot(f.P[..., 0] / 11.2, (f.P[..., 2] + 2.6) / 8.6)
                im[e < 1] = NUEE[3]
            return im
        return g
    noye = lambda x: any(dedans(x, b, l) < .92 for b, l in voisines)      # une facette tout entière dans une autre bosse ne sert à rien
    m.maille(os_, nom, (S, [(q, p(q)) for q in F if not all(noye(x) for x in [*S[q], S[q].mean(0)])]))


def traine(m, os_, bout_):
    """La traîne : un trait rond qui sort du nuage, s'effile et s'enroule. La boule de la volute a son os, elle suit en retard."""
    rep = Repere((18.8, 14.5, 4.0), 12)
    R = 4.2
    C, h, E = trait(R, -165, -1, (6.4, -11.0), base=2.3, tension=.62)
    A, n = [], 7
    for i in range(len(C)):
        d = np.interp(i, [0, 4], [.6, 0])
        A.append([rep.vers(*(C[i] + E[i] * h[i] * math.cos(g)), d + h[i] * .92 * math.sin(g)) for g in (2 * math.pi * (j + .5) / n for j in range(n))])
    S, F = peau_tendue(A, (False, True))
    S = np.array(S)
    V = sum(np.dot(S[q[0]], np.cross(S[q[k]], S[q[k + 1]])) for q in F for k in range(1, len(q) - 1))
    F = [q if V > 0 else q[::-1] for q in F]
    milieu = [np.mean([S[j] for j in range(i * n, i * n + n)], 0) for i in range(len(C))]

    def ton(q):
        i = min(q) // n
        dedans = -(S[q].mean(0) - (milieu[i] + milieu[min(i + 1, len(C) - 1)]) / 2) @ (rep.u * E[i][0] + rep.v * E[i][1]) > .3 * h[i]
        return teinte(S[q], 5.0 - 1.2 * dedans, 1.3)
    m.maille(os_, "traine", (S, [(q, ton(q)) for q in F]))
    k, g = math.radians(-165 - 360 * BOUT[1]), GOUTTE_ * R
    c = BOUT[0] * R * np.array([math.cos(k), math.sin(k)])
    A = [[rep.vers(c[0] + g * e * math.cos(q), c[1] + g * e * math.sin(q), d * g) for q in (2 * math.pi * (i + .5) / 8 for i in range(8))] for e, d in ((.6, -.95), (1, -.4), (1, .4), (.6, .95))]
    S, F = peau_tendue(A, (True, True))
    S = np.array(S)
    m.maille(os_, "traine_goutte", (S, [(q, teinte(S[q], 5.0, 1.3)) for q in F]))


def nuage(m):
    for nom, c, r in BOULES:
        boule(m, "nuage", nom, c, r)
    for nom, (rep, R, phase, sens, queue, relief) in VOLUTES.items():
        volute(m, nom, nom, rep, R, phase, sens, queue, relief)
    traine(m, "traine", None)


# ───────────────────────────── kimono ─────────────────────────────
def obi(m):
    """Large ceinture crème, cordon d'or, boucle ronde à volute."""
    A = [M.anneau(0, y, -.2, 6.15 + e, 5.25 + e, 12, exposant=2.3) for y, e in ((8.9, .55), (9.2, .85), (12.0, .55), (12.2, .15))]

    def p(f):
        im = f.ton(OURLET, 3.0, .3)
        im[(f.Y == 0) | (f.Y == -1)] = OR[2]
        im[f.Y == 1] = OR[3]
        im[f.Y <= -4] = OURLET[2]
        return im
    m.maille("corps", "obi", peau_tendue(A), p, niveau=((0, 1, 0), 10.6))
    # la boucle : plaque d'or ronde, la volute du bandeau gravée
    c, n, (h, l) = np.array([0, 10.6, -6.3]), 12, MINI_VOLUTE.shape
    S, F = peau_tendue([np.array([c + (-2.05 * e * math.cos(k), 2.05 * e * math.sin(k), -z) for k in (2 * math.pi * (i + .5) / n for i in range(n))]) for e, z in ((1, 0), (1, .35), (.88, .7))], (False, True))
    S = np.array(S)

    def p_boucle(f):
        im = plein(OR[3])(f)
        i, j = h // 2 - (f.Y - 10), f.X - 10 + l // 2
        ok = (i >= 0) & (i < h) & (j >= 0) & (j < l)
        ok[ok] = MINI_VOLUTE[i[ok], j[ok]]
        im[ok] = TISSU[1]
        return im
    m.maille("corps", "obi_boucle", (S, [(f, mat(OR, 2.4, 1.2)) if q < 2 * n else (f, p_boucle, {"uv": {i: (10.5 - (S[i] - c)[0] * D, 10.5 + (S[i] - c)[1] * D) for i in f}}) for q, f in enumerate(F)]))


def manche(m, k, A):
    """Manche large de kimono : A = anneaux (centre, direction, demi-hauteur, demi-largeur) de l'épaule à l'ouverture."""
    s = 1 if k == "d" else -1
    n = 8
    L = [bague(c, w, HAUT, rv, rl, n) for c, w, rv, rl in A]
    c, w, rv, rl = A[-1]
    c, w = np.asarray(c, float), unit(w)
    L += [bague(c + w * .75, w, HAUT, rv + .1, rl + .1, n), bague(c + w * .75, w, HAUT, rv - .35, rl - .35, n)]
    S, F0 = M.anneaux(L, False, True)
    S[-1] = np.asarray(A[-2][0], float)
    r = len(A) - 1

    def p_tissu(f):
        im = f.ton(TISSU, 2.9, .9)
        im[f.Y == -3] = f.ton(TISSU, 3.9, .9)[0, 0]
        return im
    F = []
    for q, f in enumerate(F0):
        i = q // n
        F.append((f, p_tissu, {"niveau": (w, c @ w)}) if i == r - 1 else (f, mat(TISSU, 2.9, .9)) if i < r else (f, mat(OURLET, 2.8, .7)) if i <= r + 1 else (f, plein(TISSU[1])))
    m.maille("bras_" + k, "manche_" + k, (S, F), haut=w)


def pied(m, k, c, cap, pente, roulis, ech=.78):
    """Le pied palmé du Genin, repris tel quel et posé ailleurs : cap = direction des doigts, pente > 0 = doigts vers le bas,
    roulis = le dessus se tourne vers nous."""
    s, t = (1 if k == "d" else -1), Mascotte("pied", D)
    for o in ("cuisse_", "pied_"):
        t.os(o + k, (0, 0, 0))
    jambe(t, s)
    q = next(q for q in t.mailles if q["nom"] == "pied_" + k)
    o, c = np.array([4.45 * s, 0, 0]), np.array(c, float)
    R = matrice(0, -cap, 0) @ matrice(-pente, 0, roulis * np.sign(cap)) @ matrice(0, 16 * s, 0)

    def repeint(p):
        def g(f):
            a = Face()
            a.__dict__.update(f.__dict__)
            a.P, a.Q, a.N, a.u, a.v = (f.P - c) @ R / ech + o, (f.Q - c) @ R / ech + o, f.N @ R, f.u @ R, f.v @ R
            return p(a)
        return g
    m.mailles.append(dict(q, os="pied_" + k, S=(q["S"] - o) * ech @ R.T + c, F=[(i, repeint(p)) for i, p in q["F"]], O=[{a: R @ np.asarray(v, float) for a, v in x.items()} for x in q["O"]]))


def tranche(m):
    """Les côtés de la cape perdent leur tranche crème : entre le bras et le corps, elle faisait un trait clair isolé. L'ourlet du bas reste crème, vu de dos."""
    q = next(q for q in m.mailles if q["nom"] == "cape")              # 4 rangées de 4 sommets, l'endroit puis l'envers
    q["F"] = [(i, plein(TISSU[1]) if {k % 4 for k in i} in ({0}, {3}) else p) for i, p in q["F"]]


# hanche, milieu de cuisse, genou, milieu de tibia, cheville ; puis sol sous la cheville, cap et pente du pied
JAMBE = {"d": ((3.2, 7.4, -.6), (7.2, 8.5, -2.4), (10.2, 8.2, -4.6), (5.6, 7.3, -7.8), (.3, 6.7, -9.2)),
         "g": ((-3.2, 7.4, -.6), (-7.2, 8.5, -2.4), (-10.2, 8.2, -4.4), (-5.4, 7.0, -6.8), (-.2, 6.3, -7.5))}
PIED = {"d": ((-2.1, 5.6, -9.4), -70, 4, 22), "g": ((2.3, 5.5, -8.0), 70, 4, 22)}


def assise(m):
    """Le pantalon large, jambes croisées, et les deux pieds devant."""
    for k in "dg":
        h, a, g, b, c = (np.array(q, float) for q in JAMBE[k])
        dehors = unit(g - a)
        S, F = manchon([h, a, g - dehors * .2, g + dehors * 1.6], [2.4, 2.9, 2.9, 1.5], 8)
        m.maille("cuisse_" + k, "cuisse_" + k, (S, [(f, plein(TISSU[int(np.rint(2.35 + .9 * normale(np.array(S)[f])[1]))])) for f in F]), haut=dehors)
        t = unit(c - b)
        L = [(g + (b - g) * .08, 2.6), (b, 2.15), (c - t * .9, 1.55)]

        def p(q):
            k = int(np.rint(2.9 + .9 * normale(q)[1]))

            def g(f):
                im = plein(TISSU[k])(f)
                im[f.Y == -3] = TISSU[k + 1]
                return im
            return g
        S, F = manchon([q for q, _ in L] + [c - t * .88, c, c + t * .02], [r for _, r in L] + [1.8, 1.75, 1.3], 8)
        m.maille("cuisse_" + k, "tibia_" + k, (S, [(f, p(np.array(S)[f]), {"niveau": (t, (c - t * .9) @ t)}) if i < 16 else (f, mat(OURLET, 2.8, .7)) for i, f in enumerate(F)]), haut=t)
        q, cap, *pose = PIED[k]
        m.maille("pied_" + k, "cheville_" + k, manchon([c - t * .5, (c + np.array(q) + (0, 1.6, 0)) / 2, np.array(q) + (0, 1.7, 0)], [1.15, 1.2, 1.15], 6), peau(3.9), haut=t)
        pied(m, k, q, cap, *pose)
    # le pan du kimono, sur les cuisses ; dessous, une doublure sombre : pas de jour entre le pan et les jambes quand le corps monte
    A = [M.anneau(0, y, -.3, rx, rz, 12, exposant=2.3) for y, rx, rz in ((6.9, 6.9, 6.1), (7.9, 7.5, 6.7), (8.3, 7.4, 6.6), (9.6, 6.4, 5.5))]
    m.maille("corps", "pan", peau_tendue(A, (False, False)), lambda f: plein(TISSU[1])(f) if f.Q[:, 1].max() < 8 else f.ton(OURLET, 2.9, .3) if f.Q[:, 1].max() < 8.4 else f.ton(TISSU, 2.6, .8))


# ───────────────────────────── mains ─────────────────────────────
def signe(m, k, c, F, N):
    """Deux doigts levés, un peu écartés pour qu'on en voie toujours deux, l'annulaire replié sous le pouce ; la paume regarde N."""
    pt, P = repere(k, c, F, N)
    poignet(m, k, F)
    m.maille("main_" + k, "paume_" + k, membre([pt(-.3, 0, 0), pt(.9, 0, 0), pt(3.2, 0, 0)], [.62, 1.0, 1.0], [.8, 1.75, 1.85], haut=P), peau(4.0))
    for i, (p, q, l, n) in enumerate(((1.20, 2.55, 6.9, .8), (-.12, -.55, 7.3, -.3))):      # l'index un peu devant : deux doigts, même de profil
        doigt(m, "main_" + k, "doigt_g%s%d" % (k, i + 1), [pt(2.6, p, .1), pt(4.9, (p + q) / 2, .1 + n / 2), pt(l, q, n)], .62, .64, P)
    doigt(m, "main_" + k, "doigt_g%s3" % k, [pt(3.0, -1.36, -.3), pt(3.3, -1.36, 1.3), pt(1.7, -1.36, 1.5)], .56, .56, P)
    doigt(m, "main_" + k, "pouce_o" + k, [pt(.4, 1.5, .5), pt(1.15, 1.15, 1.5), pt(2.35, -.75, 2.0)], .52, .56, unit(F))


# ───────────────────────────── assemblage ─────────────────────────────
POIGNET_D, POIGNET_G = np.array([10.8, 11.9, -3.2]), np.array([-16.6, 15.4, -3.6])


def cavalier():
    BD = bras_vers("d", POIGNET_D, (1, .15, .6), 6.0, 4.6)
    BG = bras_vers("g", POIGNET_G, (-.3, -1, .15), 7.4, 5.3)
    with regle(BRAS_D=BD, BRAS_G=BG):
        m = Cavalier("mascotte_nuage", D)
        m.os("racine", (0, SOL, 0))
        m.os("vol", (0, 2, 0), "racine")                              # tout ce qui flotte
        m.os("nuage", (0, 2, 0), "vol")
        m.os("volute_d", (6.0, 2.0, -7.0), "nuage")
        m.os("volute_g", (-6.0, 2.0, -7.0), "nuage")
        m.os("volute_m", (0, 1.0, -8.0), "nuage")
        m.os("traine", (9.4, 3.0, 5.0), "nuage")
        m.os("corps", (0, 8.0, 0), "vol")
        m.os("tete", (0, 16.2, 0), "corps")
        m.os("gorge", (0, 17.0, -3.0), "tete")
        for s, k in ((1, "d"), (-1, "g")):
            m.os("paupiere_" + k, axe_oeil(s)[0], "tete")
        m.os("feuille", tour_tete(bouche(55), .1, [55])[0], "tete")
        m.os("pan_d", NOEUD + (-.6, -.35, .3), "tete")
        m.os("pan_g", NOEUD + (-.6, .35, .3), "tete")
        m.os("cape", (0, 16.8, 4.3), "corps")
        for k, B in (("d", BD), ("g", BG)):
            m.os("bras_" + k, B[0], "corps")
            m.os("avant_bras_" + k, B[1], "bras_" + k)
            m.os("main_" + k, B[2], "avant_bras_" + k)
        for s, k in ((1, "d"), (-1, "g")):
            m.os("cuisse_" + k, JAMBE[k][0], "vol")
            m.os("pied_" + k, JAMBE[k][4], "cuisse_" + k)
        nuage(m)
        tenue(m)
        m.mailles = [q for q in m.mailles if q["nom"] != "basque"]
        obi(m)
        assise(m)
        cape(m)
        tranche(m)
        tete(m)
        bandeau(m)
        feuille(m)
        for s, k, B in ((1, "d", BD), (-1, "g", BG)):
            oeil(m, s)
            bras(m, k, B)
        m.mailles = [q for q in m.mailles if not q["nom"].startswith(("manche_", "coude_"))]      # le coude est dans la manche
        a, b, c = (np.array(q) for q in BD)
        t, w = unit(b - a), unit(c - b)
        manche(m, "d", [(a - t * .9, t, 1.7, 1.7), (a + t * 2.8, t, 2.2, 2.1), (b + (0, -.5, 0), t + w, 2.8, 2.3), (b + w * 1.7 + (0, -.3, 0), w, 2.3, 2.1)])
        a, b, c = (np.array(q) for q in BG)
        t, w = unit(b - a), unit(c - b)
        manche(m, "g", [(a - t * .9, t, 1.7, 1.7), (a + t * 2.8, t, 2.3, 2.1), (b + t * .2 + (0, -.5, 0), t + w, 3.0, 2.4), (b + w * 1.7, w, 2.1, 2.1)])
        main_ouverte(m, "d", POIGNET_D, (-.05, -.42, -1), (0, -1, .35), eventail=11, pli=1.0)
        signe(m, "g", POIGNET_G, (-.12, 1, -.06), (-.05, 0, -1))
    animer_vol(m)
    return m.monter(HAUSSE)


PAN = (18, -7)                                                        # le pan en volute, un peu ramené derrière la tête : il tient dans l'image


def animer_vol(m, d=3.0, n=60):
    """La boucle : le nuage monte et descend, volutes, traîne et pans suivent en retard, un clignement."""
    T = [i / n for i in range(n + 1)]
    piste = lambda f: [(d * t, tuple(np.broadcast_to(np.asarray(f(t), float), 3))) for t in T]
    clin = courbe((0, 0), (.50, 0), (.527, 1), (.547, 1), (.60, 0), (1, 0))
    P = {"vol": {"position": piste(lambda t: (0, .65 * onde(t), 0)), "rotation": piste(lambda t: (0, 0, .9 * onde(t, .6)))},
         "corps": {"position": piste(lambda t: (0, .16 * onde(t, .9), 0))},
         "tete": {"rotation": piste(lambda t: (-1 - 1.0 * onde(t, .8), 2 + 1.2 * onde(t, .5), 4 + .8 * onde(t, 1.2)))},
         "bras_g": {"rotation": piste(lambda t: (0, .9 * onde(t, .7), -1.2 * onde(t, .6)))},
         "main_g": {"rotation": piste(lambda t: (0, 0, -1.8 * onde(t, 1.0)))},
         "cape": {"rotation": piste(lambda t: (-.8 * onde(t, .9), 0, .5 * onde(t, .9)))},
         "volute_d": {"rotation": piste(lambda t: (0, 0, 1.6 * onde(t, 1.0)))},
         "volute_g": {"rotation": piste(lambda t: (0, 0, -1.6 * onde(t, 1.2)))},
         "volute_m": {"rotation": piste(lambda t: (0, 0, 1.6 * onde(t, 1.4)))},
         "traine": {"rotation": piste(lambda t: (0, 2.0 * onde(t, .9), 4.0 * onde(t, 1.1)))},
         "pan_g": {"rotation": piste(lambda t: (0, PAN[0] + 3.5 * onde(t, .9), PAN[1] + 4.0 * onde(t, 1.3)))},
         "pan_d": {"rotation": piste(lambda t: (0, 4.0 * onde(t, 1.4), 13 + 3.5 * onde(t, 1.8)))},
         "feuille": {"rotation": piste(lambda t: (0, 2.0 * onde(t, .6), 3.0 * onde(t, 1.1)))},
         "gorge": {"scale": piste(lambda t: 1 + np.array([.05, .10, .17]) * ((1 - math.cos(4 * math.pi * t)) / 2) ** 1.6)}}
    for k in "dg":
        total = OUVERTURE[k][0] + FERMETURE
        P["paupiere_" + k] = {"rotation": list(zip([d * t for t in T], map(tuple, angles([tourne(m.axes["paupiere_" + k], -total * float(clin(t))) for t in T]))))}
    m.anim("scene", d, P)


# ───────────────────────────── sorties ─────────────────────────────
def ombre(m, yaw, pitch, cadre, taille, force=.6, **_):
    """L'ombre du nuage, au sol : elle ne bouge pas quand il monte. Calculée pixel par pixel, donc sans marche (voir scenes.ombre_seule)."""
    n, (c, H) = taille, cadre
    P = np.concatenate([q["S"] for q in m.mailles if q["os"].startswith(("nuage", "volute"))])
    a, b = P.min(0), P.max(0)
    V, d = matrice(pitch, 0, 0) @ matrice(0, 180 + yaw, 0), H * 3.2
    y, x = (np.mgrid[0:n, 0:n] + .5 - n / 2) * H / (d * n)
    R, o = np.stack([x, -y, np.full_like(x, -1)], -1) @ V, np.array(c) + np.array([0, 0, d]) @ V
    S = o + R * ((0 - o[1]) / np.minimum(R[..., 1], -1e-6))[..., None]
    cloche = lambda q: np.sin(math.pi / 2 * np.clip(q, 0, 1)) ** 2
    w = cloche(1 - np.hypot(*((S[..., i] - (a[i] + b[i]) / 2) / (.56 * (b[i] - a[i])) for i in (0, 2)))) * (R[..., 1] < 0)
    w *= cloche((n - 1 - np.arange(n)) / (.075 * n))[:, None]
    return Image.fromarray(np.dstack([np.zeros((n, n, 3)), np.rint(w * force * 255)]).astype("uint8"), "RGBA")


def fond(n, c=("5a1420", "170609")):
    """Le fond rouge nuit de mascotte.rendu."""
    g1, g0 = rampe(c[0])[0], rampe(c[1])[0]
    yy, xx = np.mgrid[0:n, 0:n] / n - .5
    im = g0 + (g1 - g0) * np.clip(1.15 - np.hypot(xx, yy - .05) * 1.9, 0, 1)[..., None]
    return Image.fromarray(np.rint(im).astype("uint8")).convert("RGBA")


def vues(m, L, sol=True):
    """Rendus sur le fond rouge nuit, l'ombre posée au sol."""
    L = [dict(VUE, anim="scene", t=0) | v for v in L]
    I = mc.rendus(m, [dict(v, fond=None, sol=False) for v in L], PROCESSUS)
    R = []
    for v, i in zip(L, I):
        f = fond(v["taille"])
        if sol:
            f.alpha_composite(ombre(m, **v, force=.8))
        f.alpha_composite(i)
        R.append(f.convert("RGB"))
    return R


def range_(I, colonnes, chemin):
    n, t = min(colonnes, len(I)), I[0].width
    W = Image.new("RGB", (n * t, -(-len(I) // n) * t), (16, 6, 8))
    for i, a in enumerate(I):
        W.paste(a, ((i % n) * t, i // n * t))
    os.makedirs(os.path.dirname(chemin), exist_ok=True)
    W.save(chemin)


VUES = [dict(yaw=0, pitch=6), dict(yaw=35, pitch=10), dict(yaw=-35, pitch=10, cadre=((-1.6, 18.8, 0), 50)), dict(yaw=90, pitch=5), dict(yaw=180, pitch=8), dict(yaw=25, pitch=48, cadre=((0, 22.5, 0), 58)),
        dict(yaw=-25, pitch=-12), dict(yaw=0, pitch=4, silhouette=True)]
CADRE = ((1.2, 18.8, 0), 49)
PORTRAIT = dict(taille=1000, cadre=((-.7, 18.4, 0), 43.5), pitch=7)
AVATAR = dict(yaw=-14, pitch=5, taille=512, cadre=((-2.4, 21.0 + HAUSSE, -3), 37))


def modele_blockbench(m):
    """Le .bbmodel, contrôlé comme celui du Genin : la boucle s'y appelle « repos »."""
    m.anims["repos"] = m.anims.pop("scene")
    m.bbmodel(os.path.join(SORTIE, "nuage.bbmodel"))
    m.anims["scene"] = m.anims.pop("repos")
    print("nuage.bbmodel :", m.C, "texels,", m.triangles(), "triangles,", len(m.mailles), "mailles,", len(m.oss), "os")
    print("\n".join(sorted(set(m.controle()))) or "contrôle vide")
    bas = [min((q["S"] @ Q[q["os"]][0].T + Q[q["os"]][1])[:, 1].min() for q in m.mailles) for Q in (m.pose("scene", t) for t in np.linspace(0, m.anims["scene"]["duree"], 46))]
    ecart = max(np.abs(np.subtract(K[0][1], K[-1][1])).max() for c in m.anims["scene"]["pistes"].values() for K in c.values())
    print("point le plus bas entre %.2f et %.2f au-dessus du sol, écart début-fin %.4f" % (min(bas), max(bas), ecart))


def gif(m, images=50, taille=480):
    """La boucle sur fond rouge nuit : palette commune à toutes les images, l'ombre ne bouge pas."""
    d = m.anims["scene"]["duree"]
    I = [np.asarray(i) for i in vues(m, [dict(taille=taille, t=d * i / images, cadre=PORTRAIT["cadre"], pitch=PORTRAIT["pitch"]) for i in range(images)])]
    G = palette(np.concatenate([i.reshape(-1, 3) for i in I[::5]]) // 2 * 2 + 1, 255)
    P = Image.new("P", (1, 1))
    P.putpalette([int(c) for c in G.ravel()] + [0] * 3)
    I = [Image.fromarray(i).quantize(palette=P, dither=0) for i in I]
    I[0].save(os.path.join(SORTIE, "repos.gif"), save_all=True, append_images=I[1:], duration=round(1000 * d / images), loop=0, optimize=False)


def launcher(n=40, poids=1_400_000):
    """nuage.webp, nuage-ombre.webp et nuage-anime.webp : même vue et même écriture que les boucles de scenes.py. Ici tout bouge à chaque
    image : 40 images au lieu de 45, et le plus de teintes qui tienne dans le poids voulu (octets)."""
    m = cavalier().cuire()
    I, chemin = scenes.images(m, n), os.path.join(IMAGES, "nuage")
    I[0].save(chemin + ".webp", "WEBP", lossless=True, quality=100, method=6)
    ombre(m, **VUE).save(chemin + "-ombre.webp", "WEBP", lossless=True, quality=100, method=6)
    N = (150, 170, 185, 200)
    with ProcessPoolExecutor(PROCESSUS) as ex:
        L = list(ex.map(encode, [(I, m.anims["scene"]["duree"], k) for k in N]))
    k = max([i for i, b in enumerate(L) if len(b) <= poids] or [0])
    with open(chemin + "-anime.webp", "wb") as f:
        f.write(L[k])
    B = [i.getbbox() for i in I]
    print("launcher :", N[k], "teintes, poids", {q: len(b) for q, b in zip(N, L)}, "personnage dans", [min(b[i] for b in B) for i in (0, 1)], [max(b[i] for b in B) for i in (2, 3)])


if __name__ == "__main__":
    import time
    t0, quoi = time.time(), sys.argv[1] if len(sys.argv) > 1 else "tout"
    tout, enregistre = quoi == "tout", lambda im, nom: im.save(os.path.join(SORTIE, nom + ".png"))
    os.makedirs(SORTIE, exist_ok=True)
    m = cavalier().cuire()
    if tout or quoi == "modele":
        modele_blockbench(m)
    if tout or quoi == "images":
        range_(vues(m, [dict(taille=600, cadre=CADRE) | v for v in VUES]), 4, os.path.join(SORTIE, "planche.png"))
        enregistre(vues(m, [PORTRAIT])[0], "portrait")
        enregistre(vues(m, [AVATAR], sol=False)[0], "avatar")
    if tout or quoi == "gif":
        gif(m)
    if tout or quoi == "launcher":
        launcher()
    if quoi == "compte":
        print(*("%s:%d" % (q["nom"], sum(len(f[0]) - 2 for f in q["F"])) for q in m.mailles))
    if quoi == "voir":
        range_(vues(m, eval(sys.argv[2] if len(sys.argv) > 2 else "[dict()]")), 3, os.path.join(SORTIE, "essai", "voir.png"))
    if quoi == "cles":
        T = [float(x) for x in sys.argv[2].split(",")]
        range_(vues(m, [dict(t=t, taille=480) for t in T]), 4, os.path.join(SORTIE, "essai", "cles.png"))
    if (tout or quoi == "copie") and os.path.isdir(COPIE):
        os.makedirs(os.path.join(COPIE, "nuage"), exist_ok=True)
        for nom in ("nuage.bbmodel", "planche.png", "portrait.png", "avatar.png", "repos.gif"):
            shutil.copy2(os.path.join(SORTIE, nom), os.path.join(COPIE, "nuage", nom))
    print(round(time.time() - t0, 1), "s")

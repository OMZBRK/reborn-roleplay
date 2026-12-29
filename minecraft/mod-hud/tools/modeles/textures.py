"""Rangement serré des textures, sans perte : chaque morceau utilisé garde ses pixels, seule sa place change.

Un même rangement sert à toutes les couleurs d'une forme. Autour de chaque morceau, une bordure d'un pixel répète son
bord : aucun voisin ne peut « baver » sur une arête.
"""
import math

import numpy as np

BORD = 1


def rects_de(faces, taille):
    """Rectangles de pixels entiers couverts par des faces [u0, v0, u1, v1, rot] ; les inclus sont absorbés."""
    l, h = taille
    vus = set()
    for u0, v0, u1, v1, _ in faces:
        vus.add(rect(u0, v0, u1, v1, l, h))
    r = sorted(vus, key=lambda q: -(q[2] - q[0]) * (q[3] - q[1]))
    # Deux morceaux qui se chevauchent sont réunis quand cela ne coûte pas de place.
    change = True
    while change:
        change = False
        garde = []
        for q in r:
            for i, g in enumerate(garde):
                u = (min(q[0], g[0]), min(q[1], g[1]), max(q[2], g[2]), max(q[3], g[3]))
                if aire(u) <= aire(g) + aire(q) and touche(q, g):
                    if u != g:
                        change = True
                    garde[i] = u
                    break
            else:
                garde.append(q)
        r = sorted(set(garde), key=lambda q: -aire(q))
    return r


def rect(u0, v0, u1, v1, l, h):
    e = 1e-4
    x0, x1 = math.floor(min(u0, u1) + e), math.ceil(max(u0, u1) - e)
    y0, y1 = math.floor(min(v0, v1) + e), math.ceil(max(v0, v1) - e)
    x0, y0 = max(0, min(x0, l - 1)), max(0, min(y0, h - 1))
    return x0, y0, min(l, max(x1, x0 + 1)), min(h, max(y1, y0 + 1))


def aire(q):
    return (q[2] - q[0]) * (q[3] - q[1])


def touche(a, b):
    return a[0] <= b[2] and b[0] <= a[2] and a[1] <= b[3] and b[1] <= a[3]


def _horizon(boites, largeur):
    """Rangement par ligne d'horizon (bas-gauche) ; renvoie (positions, hauteur) ou None."""
    horizon = [(0, 0, largeur)]  # (x, y, largeur)
    places, haut = {}, 0
    for cle, w, h in boites:
        meilleur = None
        for i, (x, _, _) in enumerate(horizon):
            if x + w > largeur:
                break
            y, reste, j = 0, w, i
            while reste > 0:
                y = max(y, horizon[j][1])
                reste -= horizon[j][2]
                j += 1
            if meilleur is None or (y + h, x) < (meilleur[1] + h, meilleur[0]):
                meilleur = (x, y)
        if meilleur is None:
            return None
        x, y = meilleur
        places[cle] = (x, y)
        haut = max(haut, y + h)
        neuf = []
        for hx, hy, hw in horizon:
            if hx + hw <= x or hx >= x + w:
                neuf.append((hx, hy, hw))
                continue
            if hx < x:
                neuf.append((hx, hy, x - hx))
            if hx + hw > x + w:
                neuf.append((x + w, hy, hx + hw - x - w))
        neuf.append((x, y + h, w))
        neuf.sort()
        horizon = []
        for s in neuf:
            if horizon and horizon[-1][1] == s[1] and horizon[-1][0] + horizon[-1][2] == s[0]:
                horizon[-1] = (horizon[-1][0], s[1], horizon[-1][2] + s[2])
            else:
                horizon.append(s)
    return places, haut


def ranger(rects, taille, multiple=1):
    """Plan de rangement {rect: (x, y)} et taille de la nouvelle image, ou None si l'original est déjà le plus petit."""
    boites = [(q, q[2] - q[0] + 2 * BORD, q[3] - q[1] + 2 * BORD) for q in rects]
    wmin = max(b[1] for b in boites)
    total = sum(b[1] * b[2] for b in boites)
    meilleur = None
    for tri in (lambda b: (-b[2], -b[1]), lambda b: (-b[1], -b[2]), lambda b: -(b[1] * b[2]), lambda b: -max(b[1], b[2])):
        ordre = sorted(boites, key=tri)
        base = math.sqrt(total)
        largeurs = {max(wmin, arrondi(int(base * f), 16)) for f in (0.8, 0.9, 1.0, 1.05, 1.1, 1.2, 1.35, 1.5)}
        for w in sorted(largeurs):
            w = arrondi(w, max(4, multiple))
            r = _horizon(ordre, w)
            if r is None:
                continue
            h = arrondi(r[1], max(4, multiple))
            if max(w, h) <= 4096 and (meilleur is None or w * h < meilleur[0]):
                meilleur = (w * h, w, h, r[0])
    if meilleur is None or meilleur[0] >= taille[0] * taille[1]:
        return None
    return meilleur[3], (meilleur[1], meilleur[2])


def arrondi(v, m):
    return (v + m - 1) // m * m


def recopier(image, images, taille, plan, neuf):
    """Nouvelle image (numpy RGBA) d'après le plan, pour chaque image de l'animation."""
    src = np.asarray(image)
    l, h = taille
    nl, nh = neuf
    out = np.zeros((nh * images, nl, 4), np.uint8)
    for k in range(images):
        s = src[k * h:(k + 1) * h]
        d = out[k * nh:(k + 1) * nh]
        for (x0, y0, x1, y1), (px, py) in plan.items():
            bloc = np.pad(s[y0:y1, x0:x1], ((BORD, BORD), (BORD, BORD), (0, 0)), mode="edge")
            d[py:py + bloc.shape[0], px:px + bloc.shape[1]] = bloc
    return out


def deplacer(face, taille, plan):
    """UV d'une face dans la nouvelle image (mêmes pixels, décalage entier)."""
    u0, v0, u1, v1, rot = face
    q = rect(u0, v0, u1, v1, *taille)
    for r, (px, py) in plan.items():
        if r[0] <= q[0] and r[1] <= q[1] and r[2] >= q[2] and r[3] >= q[3]:
            dx, dy = px + BORD - r[0], py + BORD - r[1]
            return [u0 + dx, v0 + dy, u1 + dx, v1 + dy, rot]
    raise ValueError(f"face {face} hors du plan de texture")

# -*- coding: utf-8 -*-
"""
forge_mesh.py — petite forge de modèles « Generic Model » de Blockbench : maillages libres rangés dans des os, peinture
pixel art à densité constante, animations, contrôle et rendu.

Repère : y vers le haut, le personnage regarde vers −z (le nord de Blockbench), son côté droit est vers +x : à l'écran,
vu de face, +x est donc à GAUCHE. Unité = 1/16 de bloc. Faces de 3 ou 4 sommets, ordre direct vu de l'extérieur.

Peinture : un peintre est une fonction p(P, N) → (h, l, 3 ou 4). P : position (h, l, 3) du centre de chaque texel dans le
modèle au repos, N : normale de la face. Comme tout dépend de la position, les motifs passent d'une face à l'autre.
"""
from __future__ import annotations

import base64
import io
import json
import math
import os
import uuid
from concurrent.futures import ProcessPoolExecutor

import numpy as np
from PIL import Image


# ───────────────────────────── couleurs ─────────────────────────────

def rampe(s):
    """« 2e0a18 4a0f1e … » du plus sombre au plus clair."""
    return np.array([[int(c[i:i + 2], 16) for i in (0, 2, 4)] for c in s.split()], float)


def hasard(P, pas=1.0, graine=0):
    """Bruit −1..1 constant par petit cube de côté « pas » (unités du modèle) : continu d'une face à l'autre."""
    q = np.floor(np.asarray(P) / pas + 1e-4).astype(np.int64)
    n = (q[..., 0] * 374761393 + q[..., 1] * 668265263 + q[..., 2] * 2147483647 + graine * 1274126177) & 0xffffffff
    n = ((n ^ (n >> 13)) * 1274126177) & 0xffffffff
    return ((n ^ (n >> 16)) & 0xffff) / 32767.5 - 1.0


def tons(t, r):
    """Tons 0..1 → couleurs de la rampe, sans dégradé lisse."""
    return r[np.clip(np.rint(np.asarray(t) * (len(r) - 1)), 0, len(r) - 1).astype(int)]


def matiere(r, base=.55, lumiere=.22, grain=.10, pas=None, graine=0, extra=None):
    """Peintre courant : ton de base, plus clair vers le haut, taches carrées de tons voisins ; extra(P, N) s'ajoute au ton."""
    def p(P, N):
        t = base + lumiere * N[1] + grain * hasard(P, pas or .9, graine)
        if extra is not None:
            t = t + extra(P, N)
        return tons(np.broadcast_to(t, P.shape[:2]), r)
    return p


def decalque(fond, masque, centre, cote, trait, face="avant"):
    """Peintre : un motif (masque booléen carré) posé sur un autre peintre, projeté de face (« avant »), de dos ou du dessus.
    centre = milieu du motif dans le modèle, cote = sa largeur en unités ; mettre masque de côté cote × densité, soit un
    texel par case. Seules les faces tournées vers la projection le reçoivent."""
    axe = {"avant": (0, 0, -1), "dos": (0, 0, 1), "dessus": (0, 1, 0)}[face]
    n = masque.shape[0]

    def p(P, N):
        im = np.asarray(fond(P, N), float)[..., :3].copy()
        if np.dot(N, axe) < .35:
            return im
        x = (P[..., 0] - centre[0]) * (1 if face == "dos" else -1)
        y = (P[..., 2] - centre[2]) if face == "dessus" else (centre[1] - P[..., 1])
        j, i = np.floor((x / cote + .5) * n + 1e-6).astype(int), np.floor((y / cote + .5) * n + 1e-6).astype(int)
        ok = (i >= 0) & (i < n) & (j >= 0) & (j < n)
        ok[ok] = masque[i[ok], j[ok]]
        im[ok] = trait
        return im
    return p


# ───────────────────────────── modèle ─────────────────────────────

def matrice(x, y, z):
    """Rotation d'os ou d'élément dans Blockbench : x, puis y, puis z (degrés)."""
    (cx, sx), (cy, sy), (cz, sz) = ((math.cos(math.radians(v)), math.sin(math.radians(v))) for v in (x, y, z))
    return (np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]) @ np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
            @ np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]]))


def normale(Q):
    Q = np.asarray(Q, float)
    n = np.cross(Q[1] - Q[0], Q[2] - Q[0]) if len(Q) == 3 else np.cross(Q[2] - Q[0], Q[3] - Q[1])
    return n / (np.linalg.norm(n) or 1)


class Modele:
    def __init__(self, nom, densite=2.0):
        self.nom, self.D = nom, densite
        self.oss, self.mailles, self.anims = {}, [], {}

    def os(self, nom, pivot, parent=None):
        """Os (groupe) : pivot en coordonnées du modèle au repos."""
        assert nom not in self.oss and (parent is None or parent in self.oss), nom
        self.oss[nom] = {"pivot": np.array(pivot, float), "parent": parent}
        return nom

    def maille(self, os_, nom, sommets, faces, peintre, coupe=False):
        """sommets : liste de (x, y, z) dans le modèle au repos. faces : listes d'indices, ou (indices, peintre propre).
        coupe=True : les texels d'alpha nul découpent la face (franges, feuilles)."""
        assert os_ in self.oss, os_
        S = np.array(sommets, float)
        F = []
        for f in faces:
            idx, p = f if isinstance(f[0], (list, tuple, np.ndarray)) else (f, peintre)
            idx = [int(i) for i in idx]
            u = [i for k, i in enumerate(idx) if not np.allclose(S[i], S[idx[k - 1]], atol=1e-6)]
            if len(u) < 3 or np.linalg.norm(np.cross(S[u[1]] - S[u[0]], S[u[2]] - S[u[0]])) + (0 if len(u) == 3 else np.linalg.norm(np.cross(S[u[2]] - S[u[0]], S[u[3]] - S[u[0]]))) < 1e-6:
                continue                                             # face écrasée (sommet d'un cône, etc.)
            F.append((u, p))
        self.mailles.append({"os": os_, "nom": nom, "S": S, "F": F, "coupe": coupe})
        return len(self.mailles) - 1

    # ── formes : toutes renvoient (sommets, faces) à passer à maille() ──
    @staticmethod
    def anneaux(A, ferme_bas=True, ferme_haut=True):
        """Peau tendue entre des anneaux de n points chacun, donnés de bas en haut ; chaque anneau tourne de +x vers −z
        (sens direct vu de dessus). Voir anneau(). Les bouts se ferment par un sommet central."""
        A = [np.asarray(a, float) for a in A]
        n = len(A[0])
        S = [p for a in A for p in a]
        F = []
        for k in range(len(A) - 1):
            for i in range(n):
                j = (i + 1) % n
                F.append([k * n + i, k * n + j, (k + 1) * n + j, (k + 1) * n + i])
        if ferme_bas:
            S.append(A[0].mean(0))
            F += [[(i + 1) % n, i, len(S) - 1] for i in range(n)]
        if ferme_haut:
            S.append(A[-1].mean(0))
            b = (len(A) - 1) * n
            F += [[b + i, b + (i + 1) % n, len(S) - 1] for i in range(n)]
        return S, F

    @staticmethod
    def anneau(cx, y, cz, rx, rz, n=8, tour=.5, exposant=2.0, inclinaison=(0, 0, 0)):
        """Anneau de n points (superellipse : exposant 2 = ellipse, 4 = presque carré). tour décale d'une fraction de pas."""
        P = []
        for i in range(n):
            a = 2 * math.pi * (i + tour) / n
            c, s = math.cos(a), math.sin(a)
            k = (abs(c) ** exposant + abs(s) ** exposant) ** (-1 / exposant)
            P.append([rx * c * k, 0, -rz * s * k])
        return np.array(P) @ matrice(*inclinaison).T + [cx, y, cz]

    @staticmethod
    def tube(chemin, rayons, n=6, haut=(0, 0, 1), ferme=True, plat=1.0):
        """Tube le long d'un chemin de points ; rayons : un par point (0 = pointe) ; plat < 1 : section aplatie."""
        C = np.array(chemin, float)
        A, ref = [], np.array(haut, float)
        for i, c in enumerate(C):
            t = C[min(i + 1, len(C) - 1)] - C[max(i - 1, 0)]
            t /= np.linalg.norm(t)
            u = np.cross(ref, t)
            if np.linalg.norm(u) < 1e-3:
                u = np.cross([1, 0, 0], t)
            u /= np.linalg.norm(u)
            v = np.cross(t, u)
            A.append([c + rayons[i] * (math.cos(2 * math.pi * (k + .5) / n) * u + math.sin(2 * math.pi * (k + .5) / n) * plat * v) for k in range(n)])
        return Modele.anneaux(A, ferme, ferme)

    @staticmethod
    def boite(a, b, rot=(0, 0, 0), centre=None):
        """Boîte alignée, tournée au besoin autour de centre."""
        (x0, y0, z0), (x1, y1, z1) = a, b
        S = np.array([[x0, y0, z0], [x1, y0, z0], [x1, y1, z0], [x0, y1, z0], [x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1]], float)
        c = np.array(centre if centre is not None else S.mean(0), float)
        S = (S - c) @ matrice(*rot).T + c
        return S, [[1, 0, 3, 2], [4, 5, 6, 7], [0, 4, 7, 3], [5, 1, 2, 6], [3, 7, 6, 2], [0, 1, 5, 4]]   # nord, sud, ouest, est, haut, bas

    @staticmethod
    def lame(contour, z0, z1):
        """Forme plate épaisse : contour (x, y) dans le sens direct vu de +z ; deux faces en éventail (contour étoilé
        autour de son centre) et une tranche."""
        C = np.array(contour, float)
        n = len(C)
        S = [[x, y, z1] for x, y in C] + [[x, y, z0] for x, y in C] + [[*C.mean(0), z1], [*C.mean(0), z0]]
        F = []
        for i in range(n):
            j = (i + 1) % n
            F += [[i, j, 2 * n], [n + j, n + i, 2 * n + 1], [i, n + i, n + j, j]]
        return S, F

    @staticmethod
    def ruban(bord_a, bord_b, epaisseur=.0):
        """Bande de tissu entre deux bords (même nombre de points), visible des deux côtés."""
        A, B = np.array(bord_a, float), np.array(bord_b, float)
        n = len(A)
        F, e = [], max(epaisseur, .06) / 2
        N = np.array([normale([A[max(i - 1, 0)], B[max(i - 1, 0)], B[min(i + 1, n - 1)], A[min(i + 1, n - 1)]]) for i in range(n)])
        S = np.concatenate([A + N * e, B + N * e, A - N * e, B - N * e])
        for i in range(n - 1):
            F += [[i, n + i, n + i + 1, i + 1], [2 * n + i, 2 * n + i + 1, 3 * n + i + 1, 3 * n + i],
                  [i, i + 1, 2 * n + i + 1, 2 * n + i], [n + i, 3 * n + i, 3 * n + i + 1, n + i + 1]]
        F += [[0, 2 * n, 3 * n, n], [n - 1, 2 * n - 1, 4 * n - 1, 3 * n - 1]]
        return S, F

    @staticmethod
    def miroir(forme):
        """La même forme de l'autre côté du plan x = 0 (faces retournées pour rester vers l'extérieur)."""
        S, F = forme
        return np.array(S, float) * [-1, 1, 1], [((f[0][::-1], f[1]) if isinstance(f[0], (list, tuple)) else f[::-1]) for f in F]

    @staticmethod
    def tourner(forme, rot=(0, 0, 0), centre=(0, 0, 0), echelle=1.0, deplace=(0, 0, 0)):
        S, F = forme
        c = np.array(centre, float)
        return ((np.array(S, float) - c) * echelle) @ matrice(*rot).T + c + np.array(deplace, float), F

    # ── animations ──
    def anim(self, nom, duree, pistes, boucle=True, pas=None):
        """pistes : {os: {"rotation"|"position"|"scale": [(t, (x, y, z)), …] ou fonction t → (x, y, z)}}. Une fonction est
        échantillonnée tous les « pas » secondes. Rotations en degrés ajoutées au repos, positions en unités."""
        P = {}
        for o, c in pistes.items():
            assert o in self.oss, o
            P[o] = {}
            for k, v in c.items():
                if callable(v):
                    n = max(4, round(duree / (pas or .125)))
                    v = [(round(duree * i / n, 4), tuple(v(duree * i / n))) for i in range(n + 1)]
                P[o][k] = sorted((round(t, 4), tuple(float(q) for q in x)) for t, x in v)
        self.anims[nom] = {"duree": duree, "boucle": boucle, "pistes": P}

    def pose(self, nom=None, t=0.0):
        """Matrices des os : {os: (R 3×3 avec échelle, translation)} pour une animation à l'instant t (None : repos)."""
        a = self.anims[nom] if nom else None
        M = {}
        for o, d in self.oss.items():
            v = {"rotation": (0, 0, 0), "position": (0, 0, 0), "scale": (1, 1, 1)}
            for k, K in (a["pistes"].get(o, {}) if a else {}).items():
                v[k] = tuple(np.interp(t, [q[0] for q in K], [q[1][i] for q in K]) for i in range(3))
            R = matrice(*v["rotation"]) * np.array(v["scale"])
            T = d["pivot"] + np.array(v["position"]) - R @ d["pivot"]
            if d["parent"]:
                Rp, Tp = M[d["parent"]]
                R, T = Rp @ R, Rp @ T + Tp
            M[o] = (R, T)
        return M

    # ── texture ──
    def _faces(self):
        for m in self.mailles:
            for f in m["F"]:
                yield m, f

    def cuire(self):
        """Peint chaque face à plat et range le tout dans un atlas carré."""
        D, R = self.D, []
        for m, (idx, p) in self._faces():
            Q = m["S"][idx]
            n = normale(Q)
            v = np.array([0, 1, 0]) - n * n[1]                       # « haut » de la texture = haut du modèle
            if np.linalg.norm(v) < .12:
                v = np.array([0, 0, -1.0]) - n * -n[2]
            v /= np.linalg.norm(v)
            u = np.cross(v, n)
            c = Q.mean(0)
            a, b = Q @ u * D, Q @ v * D                              # en texels, grille commune à tout le modèle
            x0, y1 = math.floor(a.min() + 1e-6), math.ceil(b.max() - 1e-6)
            l, h = max(1, math.ceil(a.max() - 1e-6) - x0), max(1, y1 - math.floor(b.min() + 1e-6))
            jj, ii = np.mgrid[0:h, 0:l] + .5
            P = c + ((x0 + ii) / D - c @ u)[..., None] * u + ((y1 - jj) / D - c @ v)[..., None] * v
            im = np.asarray(p(P, n), float)
            assert im.shape[:2] == (h, l), (m["nom"], im.shape, (h, l))
            if im.shape[2] == 3:
                im = np.dstack([im, np.full((h, l), 255.0)])
            R.append((im, np.column_stack([a - x0, y1 - b])))
        ordre = sorted(range(len(R)), key=lambda i: (-R[i][0].shape[0], -R[i][0].shape[1]))
        for C in (64, 128, 256, 512, 1024, 2048):
            x = y = rang = 0
            place, ok = {}, True
            for i in ordre:
                h, l = R[i][0].shape[:2]
                if x + l + 2 > C:
                    x, y, rang = 0, y + rang, 0
                if l + 2 > C or y + h + 2 > C:
                    ok = False
                    break
                place[i] = (x + 1, y + 1)
                x, rang = x + l + 2, max(rang, h + 2)
            if ok:
                break
        assert ok, "atlas trop grand"
        T = np.zeros((C, C, 4))
        self.uvs = []
        for i, (im, uv) in enumerate(R):
            (x, y), (h, l) = place[i], im.shape[:2]
            T[y - 1:y + h + 1, x - 1:x + l + 1] = np.pad(im, ((1, 1), (1, 1), (0, 0)), "edge")   # un texel de garde autour
            self.uvs.append(uv + [x, y])
        self.tex, self.C = np.clip(np.rint(T), 0, 255).astype("uint8"), C
        return self

    # ── contrôle ──
    def controle(self):
        """Liste des défauts : faces gauches, faces vers l'intérieur, os vides. À lire, tout n'est pas fatal."""
        E = []
        for m in self.mailles:
            c, V = m["S"].mean(0), 0.0
            for idx, _ in m["F"]:
                Q = m["S"][idx]
                for k in range(1, len(Q) - 1):
                    V += np.dot(Q[0] - c, np.cross(Q[k] - c, Q[k + 1] - c)) / 6
                if len(Q) == 4:
                    n = normale(Q)
                    e = abs((Q - Q.mean(0)) @ n).max()
                    if e > .35:
                        E.append("face gauche (%.2f) dans %s" % (e, m["nom"]))
            if V < -1e-6:
                E.append("RETOURNÉE : %s (volume %.2f), faces vers l'intérieur" % (m["nom"], V))
        for o in self.oss:
            if not any(m["os"] == o for m in self.mailles) and not any(d["parent"] == o for d in self.oss.values()):
                E.append("os vide : " + o)
        return E

    def triangles(self):
        return sum(len(f[0]) - 2 for _, f in self._faces())

    # ── export Blockbench ──
    def bbmodel(self, chemin):
        self.cuire()
        uid = lambda s: str(uuid.uuid5(uuid.NAMESPACE_URL, "reborn/mascotte/%s/%s" % (self.nom, s)))
        b = io.BytesIO()
        Image.fromarray(self.tex, "RGBA").save(b, "PNG", optimize=True)
        els, k = [], 0
        for i, m in enumerate(self.mailles):
            o = self.oss[m["os"]]["pivot"]
            V = {"v%d" % j: [round(float(q), 4) for q in p - o] for j, p in enumerate(m["S"]) if any(j in f[0] for f in m["F"])}
            F = {}
            for j, (idx, _) in enumerate(m["F"]):
                F["f%d" % j] = {"uv": {"v%d" % q: [round(float(x), 4) for x in uv] for q, uv in zip(idx, self.uvs[k])},
                                "vertices": ["v%d" % q for q in idx], "texture": 0}
                k += 1
            els.append({"name": m["nom"], "color": i % 8, "origin": [round(float(q), 4) for q in o], "rotation": [0, 0, 0], "shading": "flat",
                        "export": True, "visibility": True, "locked": False, "render_order": "default", "allow_mirror_modeling": True,
                        "vertices": V, "faces": F, "type": "mesh", "uuid": uid("maille%d" % i)})
        groupe = lambda o: {"uuid": uid("os/" + o), "isOpen": True, "children": [groupe(q) for q, d in self.oss.items() if d["parent"] == o]
                            + [els[i]["uuid"] for i, m in enumerate(self.mailles) if m["os"] == o]}
        groupes = [{"name": o, "uuid": uid("os/" + o), "export": True, "locked": False, "origin": [round(float(q), 4) for q in d["pivot"]],
                    "rotation": [0, 0, 0], "color": i % 8, "children": [], "reset": False, "shade": True, "mirror_uv": False,
                    "visibility": True, "autouv": 0, "isOpen": True} for i, (o, d) in enumerate(self.oss.items())]
        anims = []
        for nom, a in self.anims.items():
            A = {}
            for o, c in a["pistes"].items():
                K = [{"channel": ch, "data_points": [dict(zip("xyz", ("%g" % round(q, 4) for q in x)))], "uuid": uid("cle/%s/%s/%s/%g" % (nom, o, ch, t)),
                      "time": t, "color": -1, "interpolation": "linear"} | ({"uniform": len(set(x)) == 1} if ch == "scale" else {})
                     for ch, L in c.items() for t, x in L]
                A[uid("os/" + o)] = {"name": o, "type": "bone", "keyframes": K}
            anims.append({"uuid": uid("anim/" + nom), "name": nom, "loop": "loop" if a["boucle"] else "once", "override": False, "length": a["duree"],
                          "snapping": 24, "selected": False, "anim_time_update": "", "blend_weight": "", "start_delay": "", "loop_delay": "", "animators": A})
        d = {"meta": {"format_version": "5.0", "model_format": "free", "box_uv": False}, "name": self.nom, "model_identifier": "",
             "visible_box": [8, 8, 0], "variable_placeholders": "", "variable_placeholder_buttons": [], "timeline_setups": [],
             "unhandled_root_fields": {}, "resolution": {"width": self.C, "height": self.C}, "elements": els, "groups": groupes,
             "outliner": [groupe(o) for o, q in self.oss.items() if q["parent"] is None],
             "textures": [{"path": "", "name": self.nom + ".png", "folder": "", "namespace": "", "id": "0", "width": self.C, "height": self.C,
                           "uv_width": self.C, "uv_height": self.C, "particle": False, "render_mode": "default", "render_sides": "front",
                           "visible": True, "internal": True, "saved": True, "uuid": uid("texture"),
                           "source": "data:image/png;base64," + base64.b64encode(b.getvalue()).decode()}],
             "animations": anims}
        os.makedirs(os.path.dirname(os.path.abspath(chemin)), exist_ok=True)
        with open(chemin, "w", encoding="utf-8", newline="\n") as f:
            json.dump(d, f, ensure_ascii=False)
        Image.fromarray(self.tex, "RGBA").save(os.path.splitext(chemin)[0] + ".png", optimize=True)

    # ── rendu ──
    def _bornes(self):
        S = np.concatenate([m["S"] for m in self.mailles])
        return S.min(0), S.max(0)

    def rendu(self, yaw=30, pitch=12, taille=700, anim=None, t=0.0, cadre=None, fond=("571b61", "260830"), ss=2, sol=True, silhouette=False):
        """Image PIL. yaw 0 = de face, > 0 = la caméra passe vers son côté droit (+x), 180 = de dos ; pitch > 0 = vu d'un peu plus haut. cadre = (centre xyz, hauteur visible)."""
        if not hasattr(self, "tex"):
            self.cuire()
        N, (lo, hi) = taille * ss, self._bornes()
        if cadre is None:
            cadre = ((lo + hi) / 2, max(np.linalg.norm((hi - lo)[[0, 2]]), hi[1] - lo[1]) * 1.12)
        c, H = np.array(cadre[0], float), cadre[1]
        V = matrice(pitch, 0, 0) @ matrice(0, 180 + yaw, 0)
        dist = H * 3.2                                               # perspective douce, façon portrait
        f = dist * N / H
        proj = lambda P: (lambda q: np.stack([N / 2 + q[..., 0] * f / (dist - q[..., 2]), N / 2 - q[..., 1] * f / (dist - q[..., 2]), 1 / (dist - q[..., 2])], -1))((P - c) @ V.T)
        g1, g0 = rampe(fond[0])[0], rampe(fond[1])[0]
        yy, xx = np.mgrid[0:N, 0:N] / N - .5
        im = g0 + (g1 - g0) * np.clip(1.15 - np.hypot(xx, yy - .05) * 1.9, 0, 1)[..., None]
        zb = np.zeros((N, N))
        M = self.pose(anim, t)
        L = np.array([-.42, .78, -.46]); L = L / np.linalg.norm(L)    # lumière principale : devant, en haut, de côté
        L = matrice(0, -yaw * .5, 0) @ L
        monde = [(m["S"] @ M[m["os"]][0].T + M[m["os"]][1]) for m in self.mailles]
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
        k = 0
        for m, S in zip(self.mailles, monde):
            q = proj(S)
            for idx, _ in m["F"]:
                uv, Q, W = self.uvs[k], q[idx], S[idx]
                k += 1
                n = normale(W)
                e = .60 + .46 * max(0, n @ L) + .10 * n[1]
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
                    tu = (b0 * A[0, 2] * U[0, 0] + b1 * A[1, 2] * U[1, 0] + b2 * A[2, 2] * U[2, 0]) / np.where(iz == 0, 1, iz)
                    tv = (b0 * A[0, 2] * U[0, 1] + b1 * A[1, 2] * U[1, 1] + b2 * A[2, 2] * U[2, 1]) / np.where(iz == 0, 1, iz)
                    tx = self.tex[np.clip(tv, 0, self.C - 1).astype(int), np.clip(tu, 0, self.C - 1).astype(int)]
                    ok &= tx[..., 3] > 127
                    zb[y0:y1, x0:x1][ok] = iz[ok]
                    im[y0:y1, x0:x1][ok] = (np.array([252, 246, 244.]) if silhouette else np.minimum(255, tx[..., :3][ok] * e))
        return Image.fromarray(np.clip(im, 0, 255).astype("uint8")).resize((taille, taille), Image.LANCZOS)


def _vue(a):
    m, k = a
    return m.rendu(**k)


def _allege(m):
    """Copie sans les peintres (des fonctions ne passent pas d'un processus à l'autre)."""
    c = Modele(m.nom, m.D)
    c.oss, c.anims, c.tex, c.C, c.uvs = m.oss, m.anims, m.tex, m.C, m.uvs
    c.mailles = [dict(q, F=[(f[0], None) for f in q["F"]]) for q in m.mailles]
    return c


def planche(m, chemin, vues, colonnes=4, processus=4):
    """Plusieurs rendus côte à côte : vues = liste de dictionnaires d'arguments de rendu()."""
    if not hasattr(m, "tex"):
        m.cuire()
    c = _allege(m)
    with ProcessPoolExecutor(min(processus, len(vues))) as ex:
        I = list(ex.map(_vue, [(c, v) for v in vues]))
    n = min(colonnes, len(I))
    t = I[0].width
    W = Image.new("RGB", (n * t, -(-len(I) // n) * t), (20, 8, 26))
    for i, a in enumerate(I):
        W.paste(a.resize((t, t)), ((i % n) * t, i // n * t))
    os.makedirs(os.path.dirname(os.path.abspath(chemin)), exist_ok=True)
    W.save(chemin)


def gif(m, chemin, anim, images=24, taille=480, yaw=28, pitch=10, processus=6, **k):
    """Une animation en boucle."""
    if not hasattr(m, "tex"):
        m.cuire()
    d, c = m.anims[anim]["duree"], _allege(m)
    with ProcessPoolExecutor(processus) as ex:
        I = list(ex.map(_vue, [(c, dict(yaw=yaw, pitch=pitch, taille=taille, anim=anim, t=d * i / images, **k)) for i in range(images)]))
    P = I[0].quantize(255)
    I = [i.quantize(palette=P, dither=0) for i in I]
    I[0].save(chemin, save_all=True, append_images=I[1:], duration=round(1000 * d / images), loop=0, optimize=True)


EMBLEME = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "..", "Maquettes", "communication", "identite_reborn", "_sources", "cache", "embleme.png")


def embleme(taille):
    """L'emblème Reborn (volutes) en masque booléen taille × taille."""
    im = Image.open(EMBLEME).convert("RGBA")
    a = im.getchannel("A")
    a = a.crop(a.getbbox())
    c = Image.new("L", (max(a.size),) * 2)
    c.paste(a, ((c.width - a.width) // 2, (c.height - a.height) // 2))
    return np.asarray(c.resize((taille, taille), Image.LANCZOS)) > 120

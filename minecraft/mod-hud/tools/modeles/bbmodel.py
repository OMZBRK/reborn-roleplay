"""Lecture d'un .bbmodel (format java_block) et géométrie commune à la conversion, aux contrôles et au rendu.

Repères : 1 unité = 1 pixel de Minecraft ; +x est, +y haut, +z sud. Les rotations libres suivent l'ordre d'Euler de
Blockbench, ZYX (R = Rz · Ry · Rx, le rotationZYX de JOML), autour du pivot « origin » du cube.
"""
import base64
import io
import json

import numpy as np
from PIL import Image

FACES = {"north": "nord", "south": "sud", "east": "est", "west": "ouest", "up": "haut", "down": "bas"}


class Modele:
    """Un .bbmodel lu : cubes dans l'ordre de l'arborescence, avec le nom et le pivot de leur groupe."""

    @property
    def nb_faces(self):
        return sum(len(c["faces"]) for c in self.cubes)

    def __init__(self, chemin):
        self.chemin = str(chemin)
        with open(chemin, encoding="utf-8") as f:
            self.brut = json.load(f)
        m = self.brut
        if m["meta"].get("model_format") != "java_block":
            raise ValueError(f"{chemin} : format {m['meta'].get('model_format')} non géré (java_block attendu)")
        if len(m["textures"]) != 1:
            raise ValueError(f"{chemin} : {len(m['textures'])} textures (une seule attendue)")
        t = m["textures"][0]
        self.texture = t
        self.image = Image.open(io.BytesIO(base64.b64decode(t["source"].split(",", 1)[1]))).convert("RGBA")
        l, h = self.image.size
        self.uv = (t.get("uv_width") or m["resolution"]["width"], t.get("uv_height") or m["resolution"]["height"])
        # Texture animée : les images sont empilées vers le bas, chacune au format des UV.
        self.images = round((h / l) / (self.uv[1] / self.uv[0]))
        if l * self.uv[1] * self.images != h * self.uv[0]:
            raise ValueError(f"{chemin} : texture {l}×{h} incompatible avec des UV {self.uv}")
        self.taille = (l, h // self.images)
        self.affichage = m.get("display") or {}
        self.eclairage_interface = "front" if m.get("front_gui_light") else "side"
        self.occlusion = m.get("ambientocclusion", True)
        self.cubes = self._cubes()

    def _cubes(self):
        m = self.brut
        elements = {e["uuid"]: e for e in m["elements"]}
        groupes = {g["uuid"]: g for g in m.get("groups", [])}
        sortie, vus = [], set()

        def descendre(noeuds, groupe):
            for n in noeuds:
                if isinstance(n, str):
                    if n in vus:
                        raise ValueError(f"{self.chemin} : cube {n} rangé deux fois")
                    vus.add(n)
                    sortie.append(self._cube(elements[n], groupe))
                else:
                    g = groupes.get(n["uuid"], n)
                    if any(g.get("rotation") or [0]):
                        raise ValueError(f"{self.chemin} : groupe {g.get('name')} tourné, non géré")
                    descendre(n.get("children", []), g)

        descendre(m["outliner"], None)
        if len(vus) != len(elements):
            raise ValueError(f"{self.chemin} : {len(elements) - len(vus)} cube(s) hors de l'arborescence")
        return sortie

    def _cube(self, e, groupe):
        if e.get("type", "cube") != "cube":
            raise ValueError(f"{self.chemin} : élément {e.get('type')} non géré")
        if e.get("rescale"):
            raise ValueError(f"{self.chemin} : cube {e.get('name')} en « rescale », non géré")
        ech_u, ech_v = self.taille[0] / self.uv[0], self.taille[1] / self.uv[1]
        faces = {}
        for nom, f in e["faces"].items():
            if f.get("texture") is None:
                continue
            u0, v0, u1, v1 = f["uv"]
            faces[FACES[nom]] = [u0 * ech_u, v0 * ech_v, u1 * ech_u, v1 * ech_v, int(f.get("rotation") or 0)]
        c = {
            "nom": e.get("name") or "",
            "groupe": (groupe or {}).get("name") or "",
            "pivot_groupe": (groupe or {}).get("origin") or [8, 8, 8],
            "de": [float(v) for v in e["from"]],
            "a": [float(v) for v in e["to"]],
            "gonfle": float(e.get("inflate") or 0),
            "pivot": [float(v) for v in (e.get("origin") or [0, 0, 0])],
            "rot": [float(v) for v in (e.get("rotation") or [0, 0, 0])],
            "ombre": e.get("shade", True),
            "lumiere": int(e.get("light_emission") or 0),
            "dir_ombre": FACES.get(e.get("shade_direction_override")),
            "faces": faces,  # UV en pixels de la texture d'origine
        }
        return c


def matrice(rot):
    x, y, z = np.radians(np.asarray(rot, float))
    cx, sx, cy, sy, cz, sz = np.cos(x), np.sin(x), np.cos(y), np.sin(y), np.cos(z), np.sin(z)
    rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return rz @ ry @ rx


def coins(cube):
    """Les 8 coins du cube, tournés : coin i = (x max si bit 0, y max si bit 1, z max si bit 2)."""
    g = cube.get("gonfle", 0)
    de, a = np.array(cube["de"], float) - g, np.array(cube["a"], float) + g
    p = np.array([[a[k] if i >> k & 1 else de[k] for k in range(3)] for i in range(8)])
    o = np.array(cube["pivot"], float)
    return (p - o) @ matrice(cube["rot"]).T + o


# Quatre coins de chaque face, vus de l'extérieur : haut-gauche, bas-gauche, bas-droite, haut-droite
# (l'UV [u0, v0, u1, v1] va du haut-gauche au bas-droite). Même convention que le jeu.
COINS_FACE = {
    "nord": (3, 1, 0, 2),
    "sud": (6, 4, 5, 7),
    "ouest": (2, 0, 4, 6),
    "est": (7, 5, 1, 3),
    "haut": (2, 6, 7, 3),
    "bas": (4, 0, 1, 5),
}
NORMALES = {"nord": (0, 0, -1), "sud": (0, 0, 1), "ouest": (-1, 0, 0), "est": (1, 0, 0), "haut": (0, 1, 0), "bas": (0, -1, 0)}


def uv_coins(face):
    """UV des quatre coins, dans l'ordre de COINS_FACE, rotation de face comprise (sens horaire, comme le jeu)."""
    u0, v0, u1, v1, rot = face
    tour = [(u0, v0), (u0, v1), (u1, v1), (u1, v0)]
    k = (rot // 90) % 4
    return [tour[(i + k) % 4] for i in range(4)]

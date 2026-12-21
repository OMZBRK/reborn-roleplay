# -*- coding: utf-8 -*-
"""
gen_feuille_nexo.py — la feuille du Test de la Feuille pour le PACK NEXO (règle « items 3D = pack Nexo »)  : une vraie
feuille d'arbre verte au style Reborn, sur la construction du modèle de l'utilisateur (choix du propriétaire le 21/12 :
« pixel art détaillé avec peu de cube mais vraiment propre »).

Écrit dans minecraft/server-config/nexo/pack/assets/reborn/ :
  textures/item/feuille_chakra.png (64×64, 2 texels par unité), models/item/feuille_chakra.json, items/feuille_chakra.json
  (item_model reborn:feuille_chakra, posé par ShinobiCore LeafTestItem).
Et le modèle ouvrable dans Blockbench : Maquettes/gameplan/23_feuille_chakra/feuille_chakra.bbmodel.
L'entrée Nexo est dans minecraft/server-config/nexo/items/reborn_personnage.yml.

Usage (depuis minecraft/mod-hud) :  python tools/gen_feuille_nexo.py
"""
from __future__ import annotations

import base64
import io
import json
import os
import uuid

from PIL import Image

ICI = os.path.dirname(os.path.abspath(__file__))
PACK = os.path.join(ICI, "..", "..", "server-config", "nexo", "pack", "assets", "reborn")
MAQ = os.path.join(ICI, "..", "..", "..", "..", "Maquettes", "gameplan", "23_feuille_chakra")
ID = "feuille_chakra"

# Construction reprise du modèle de l'utilisateur (Downloads/test.bbmodel, 21/12) : deux plans sans épaisseur pliés au
# milieu, 2 texels par unité, tout le détail dans la texture. Seule la peinture est la nôtre.
LIGNES_AVANT, LIGNES = 22, 50               # lignes du plan avant (pointe), lignes en tout (tige comprise)
# rampe de verts relevée sur sa texture, du plus sombre au plus clair
RAMPE = ["3a712b", "3e782f", "417e32", "448635", "478d38", "528f42", "5e994e", "6aa659", "74b163", "81c36f"]
BASE = 4
# (première, dernière colonne) de chaque ligne, de la pointe à la tige : bord irrégulier, une morsure à droite
BORDS = [(14, 14), (13, 14), (13, 15), (12, 16), (11, 17), (10, 17), (9, 18), (9, 19), (8, 19), (7, 20), (7, 21), (6, 21),
         (6, 22), (5, 22), (4, 23), (4, 23), (4, 24), (3, 24), (3, 25), (2, 25), (2, 25), (2, 26),
         (1, 26), (1, 26), (1, 25), (2, 23), (1, 22), (1, 22), (2, 24), (2, 25), (2, 25), (3, 24), (3, 24), (4, 23),
         (4, 23), (5, 22), (5, 22), (6, 21), (7, 20), (8, 20), (9, 19), (10, 18), (11, 17), (12, 16), (13, 15),
         (13, 14), (13, 14), (13, 14), (12, 13), (12, 13)]
# nervure centrale : colonne à chaque ligne (léger S)
AXE = [14] * 6 + [13] * 8 + [12] * 12 + [13] * 14 + [14] * 5 + [13] * 3 + [12] * 2
# la feuille se courbe : pointe et tige déportées à droite, le ventre à gauche
COURBE = [round(4.4 * ((y - 27) / 26) ** 2) - 1 for y in range(LIGNES)]
BORDS = [(a + c, b + c) for (a, b), c in zip(BORDS, COURBE)]
AXE = [a + c for a, c in zip(AXE, COURBE)]
for y in range(1, 43):                      # pas de dent isolée d'une seule ligne
    BORDS[y] = (max(BORDS[y][0], min(BORDS[y - 1][0], BORDS[y + 1][0])), min(BORDS[y][1], max(BORDS[y - 1][1], BORDS[y + 1][1])))
for y, x in enumerate((14, 14, 14, 15, 15, 15), 44):          # tige droite, deux texels
    AXE[y], BORDS[y] = x, (x, x + 1)
# nervures latérales : (ligne de départ, côté, longueur, pente en lignes par colonne)
LATERALES = [(11, -1, 4, 0.8), (13, 1, 6, 0.8), (18, -1, 7, 0.7), (21, 1, 10, 0.65), (26, -1, 9, 0.6), (29, 1, 9, 0.6),
             (34, -1, 8, 0.55), (36, 1, 7, 0.55), (40, -1, 4, 0.5)]


def hx(s):
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def texture():
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = im.load()
    dedans = {(x, y) for y, (a, b) in enumerate(BORDS) for x in range(a, b + 1)}
    # distance au bord (texels) : l'anneau extérieur reste au vert de base, l'intérieur s'assombrit
    dist, reste, d = {}, set(dedans), 0
    while reste:
        bord = {(x, y) for x, y in reste
                if any((x + i, y + j) not in reste for i, j in ((1, 0), (-1, 0), (0, 1), (0, -1)))}
        for c in bord:
            dist[c] = d
        reste -= bord
        d += 1
    limbe = LIGNES - 6

    veines = {}
    for y0, cote, longueur, pente in LATERALES:
        prec = y0
        for k in range(1, longueur + 1):
            x, y = AXE[y0] + cote * k, y0 - round(pente * k)
            if dist.get((x, y), 0) < 1:
                break
            f = k / longueur
            veines[(x, y)] = 8 if f <= 0.45 else 7 if f <= 0.75 else 6
            if y != prec:                                     # marche : un ton intermédiaire dans l'angle
                veines.setdefault((x - cote, y), 5)
            prec = y
            if k == longueur // 2 and longueur >= 7:          # petite nervure secondaire, vers la tige
                for q in (1, 2):
                    veines.setdefault((x + cote * q, y + q), 6 if q == 1 else 5)
    # chaque cellule entre deux nervures : creux sombre sous la nervure, qui remonte en fondu jusqu'au vert de base
    fondu = [0, 1, 1, 2, 3, 3, 4]
    ton = {}
    for c in dedans:
        x, y = c
        q = next((q for q in range(1, 12) if veines.get((x, y - q), 0) > 5), None)
        t = fondu[min(q - 1, 6)] if q else 2 + (abs(x - AXE[y]) > 4)
        if (x, y + 1) in veines and t >= 2:                   # dos de la nervure suivante : reflet doux
            t = 5
        # bord : un anneau de vert de base, doublé par endroits, puis un demi-ton avant l'intérieur
        if dist[c] == 0 or dist[c] == 1 and (x * 3 + y) % 11 < 4:
            t = BASE
        elif dist[c] == 1:
            t = max(t, 2)
        ton[c] = t
    for c, v in veines.items():
        if c in ton:
            ton[c] = v
    for y in range(LIGNES):                                   # nervure centrale : claire à gauche, ombrée à droite
        x = AXE[y]
        for c, t in (((x, y), 9 if y < 3 else 8), ((x + 1, y), 1 if 2 < y < limbe else BASE)):
            if c in ton and (t > 5 or c not in veines):
                ton[c] = t
        if y and AXE[y] != AXE[y - 1] and (AXE[y - 1], y) in ton:
            ton[(AXE[y - 1], y)] = 6
    for c, t in ton.items():
        px[c] = hx(RAMPE[t])
    return im


def elements():
    """Le plan avant (pointe) et le plan arrière (limbe et tige), charnière commune au pli : géométrie de l'utilisateur."""
    def plan(nom, y, z0, z1, angle, origine, l0, l1):
        u = 28 / 4                                            # 64 texels = 16 unités d'UV
        return {"name": nom, "from": [1, y, z0], "to": [15, y, z1],
                "rotation": {"angle": angle, "axis": "x", "origin": origine},
                "faces": {"up": {"uv": [0, l0 / 4, u, l1 / 4], "texture": "#0"},
                          "down": {"uv": [0, l1 / 4, u, l0 / 4], "texture": "#0"}}}
    arriere = (LIGNES - LIGNES_AVANT) / 2
    return [plan("pointe", 0.25, -3.22474, 7.77526, 7.5, [7, -0.75, 5.77526], 0, LIGNES_AVANT),
            plan("limbe", 2.27572, 7.32357, 7.32357 + arriere, -15, [7, 3.27572, 16.32357], LIGNES_AVANT, LIGNES)]


# poses de l'utilisateur, telles quelles
DISPLAY = {
    "thirdperson_righthand": {"rotation": [-105.25, 0, -180], "translation": [0, 2.75, 0.75], "scale": [0.22, 0.22, 0.22]},
    "thirdperson_lefthand": {"rotation": [-105.25, 0, -180], "translation": [0, 2.75, 0.75], "scale": [0.22, 0.22, 0.22]},
    "firstperson_righthand": {"rotation": [-133.29, -3.47, 159.09], "translation": [0.75, 1.75, 1.75], "scale": [0.33, 0.33, 0.33]},
    "firstperson_lefthand": {"rotation": [-133.29, -3.47, 159.09], "translation": [0.75, 1.75, 1.75], "scale": [0.33, 0.33, 0.33]},
    "ground": {"translation": [0, 4.25, 0], "scale": [0.65, 0.65, 0.65]},
    "gui": {"rotation": [-73.57, 40.05, 143.1], "translation": [-1.25, -0.25, 0], "scale": [0.56, 0.56, 0.56]},
    "head": {"rotation": [0, -62, 0], "translation": [0, 10.5, 0], "scale": [0.4, 0.4, 0.4]},
    "fixed": {"rotation": [-88.79, -34, 0.66], "translation": [0, 0, -7.25]},
    "on_shelf": {"rotation": [75.77, -3.91, 14.99], "translation": [0, 0, 5.5]},
}


def modele():
    return {
        "credit": "Reborn — feuille du Test de la Feuille (tools/gen_feuille_nexo.py, 2026-12-21)",
        "gui_light": "side",
        "textures": {"0": "reborn:item/" + ID, "particle": "reborn:item/" + ID},
        "elements": elements(),
        "display": DISPLAY,
    }


def bbmodel(png):
    """Même modèle au format Blockbench « Java Block/Item », texture embarquée."""
    uid = lambda s: str(uuid.uuid5(uuid.NAMESPACE_URL, "reborn/" + ID + "/" + s))
    els = []
    for e in elements():
        r = e.get("rotation", {"angle": 0, "origin": [8, 8, 8]})
        faces = {d: ({"uv": e["faces"][d]["uv"], "texture": 0} if d in e["faces"] else {"uv": [0, 0, 0, 0], "texture": None})
                 for d in ("north", "east", "south", "west", "up", "down")}
        els.append({"name": e["name"], "type": "cube", "uuid": uid(e["name"]), "box_uv": False, "rescale": False,
                    "locked": False, "from": e["from"], "to": e["to"], "autouv": 0, "color": 0,
                    "origin": r["origin"], "rotation": [r["angle"], 0, 0], "faces": faces})
    return {
        "meta": {"format_version": "4.10", "model_format": "java_block", "box_uv": False},
        "name": ID, "parent": "", "ambientocclusion": True, "front_gui_light": False,
        "visible_box": [1, 1, 0], "variable_placeholders": "", "variable_placeholder_buttons": [],
        "unhandled_root_fields": {}, "resolution": {"width": 16, "height": 16},
        "elements": els,
        "outliner": [{"name": "feuille", "origin": [8, 8, 8], "color": 0, "uuid": uid("groupe"), "export": True,
                      "isOpen": True, "visibility": True, "children": [e["uuid"] for e in els]}],
        "textures": [{"path": "", "name": ID + ".png", "folder": "item", "namespace": "reborn", "id": "0", "particle": True,
                      "width": 64, "height": 64, "uv_width": 16, "uv_height": 16, "visible": True, "mode": "bitmap",
                      "saved": True, "uuid": uid("texture"),
                      "source": "data:image/png;base64," + base64.b64encode(png).decode()}],
        "display": DISPLAY,
    }


def ecrire(chemin, contenu, indent):
    os.makedirs(os.path.dirname(chemin), exist_ok=True)
    with open(chemin, "w", encoding="utf-8", newline="\n") as f:
        json.dump(contenu, f, indent=indent, ensure_ascii=False)


def main():
    b = io.BytesIO()
    texture().save(b, "PNG", optimize=True)
    for d in (os.path.join(PACK, "textures", "item"), MAQ):
        os.makedirs(d, exist_ok=True)
        with open(os.path.join(d, ID + ".png"), "wb") as f:
            f.write(b.getvalue())
    ecrire(os.path.join(PACK, "models", "item", ID + ".json"), modele(), 1)
    ecrire(os.path.join(PACK, "items", ID + ".json"), {"model": {"type": "minecraft:model", "model": "reborn:item/" + ID}}, 2)
    ecrire(os.path.join(MAQ, ID + ".bbmodel"), bbmodel(b.getvalue()), None)
    print("Feuille écrite dans", os.path.normpath(PACK), "et", os.path.normpath(MAQ))


if __name__ == "__main__":
    main()

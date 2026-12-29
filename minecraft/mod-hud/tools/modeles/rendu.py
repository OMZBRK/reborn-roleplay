"""Rendu hors jeu (petit rasteriseur numpy) : une planche par famille, lue depuis le pack écrit, pas depuis la source.

Un modèle éclaté, une face retournée ou une texture décalée se voit tout de suite. Les armures sont posées sur un
corps gris ; leurs pièces peuvent être coloriées par rôle (« couleurs »).
"""
import json
import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from bbmodel import COINS_FACE, FACES, coins, matrice, uv_coins

ROLES = {"rigide": (90, 140, 220), "epaule": (240, 170, 60), "avant_bras": (90, 200, 120), "mollet": (60, 170, 160),
         "tablier_avant": (220, 80, 80), "tablier_arriere": (190, 80, 190), "hanche_droite": (230, 120, 150), "hanche_gauche": (150, 120, 230)}
CORPS = [("tete", [4, 16, 4], [12, 24, 12]), ("buste", [4, 4, 6], [12, 16, 10]), ("bras", [0, 4, 6], [4, 16, 10]),
         ("bras", [12, 4, 6], [16, 16, 10]), ("jambe", [4, -8, 6], [8, 4, 10]), ("jambe", [8, -8, 6], [12, 4, 10])]


def lire_texture(assets, nom):
    return np.asarray(Image.open(assets / "textures" / "modeles" / f"{nom.split('/')[-1]}.png").convert("RGBA"))


def quads_forme(assets, forme, texture, image=0, libre=None):
    """libre : (texture grise, (r, g, b)) = couleur libre, posée par-dessus l'origine comme le fait le mod."""
    d = json.loads((assets / "modeles" / f"{forme}.json").read_text(encoding="utf-8"))
    tex = lire_texture(assets, texture)
    if libre:
        gris, tex = lire_texture(assets, libre[0]), tex.copy()
        m = gris[..., 3] > 0
        tex[m, :3] = np.round(gris[m, :3] * np.array(libre[1]) / 255)
    h = d["uv"][1]
    tex = tex[image * h:(image + 1) * h]
    q = []
    for g in d["groupes"]:
        for c in g["cubes"]:
            p = coins(c)
            for nom, f in c["faces"].items():
                q.append((p[list(COINS_FACE[nom])], uv_coins(f), c.get("ombre", True), g.get("role"), bool(c.get("plie"))))
    return q, tex, d


def quads_modele(assets, id_):
    d = json.loads((assets / "models" / "item" / f"{id_}.json").read_text(encoding="utf-8"))
    tex = np.asarray(Image.open(assets / "textures" / (d["textures"]["0"].split(":")[1] + ".png")).convert("RGBA"))
    h, l = tex.shape[:2]
    q = []
    for e in d["elements"]:
        r = e.get("rotation", {})
        c = {"de": e["from"], "a": e["to"], "pivot": r.get("origin", [0, 0, 0]), "rot": [r.get(k, 0) for k in "xyz"]}
        p = coins(c)
        for a, f in e["faces"].items():
            u = f["uv"]
            q.append((p[list(COINS_FACE[FACES[a]])], uv_coins([u[0] * l / 16, u[1] * h / 16, u[2] * l / 16, u[3] * h / 16, f.get("rotation", 0)]),
                      e.get("shade", True), None, False))
    return q, tex, d


def quads_corps(gris=150):
    q = []
    for _, de, a in CORPS:
        p = coins({"de": de, "a": a, "pivot": [0, 0, 0], "rot": [0, 0, 0]})
        for nom in COINS_FACE:
            q.append((p[list(COINS_FACE[nom])], (gris, gris, gris), True, None, False))
    return q


def affichage_matrice(t):
    """(M, t) de l'affichage du jeu, en unités du modèle, autour du centre (8, 8, 8)."""
    m = matrice_xyz(t["rotation"]) @ np.diag(t["scale"])
    return m, np.array(t["translation"], float)


def matrice_xyz(rot):
    """Rotation d'un affichage : ordre XYZ du jeu (Quaternionf.rotationXYZ), pas celui des cubes."""
    rx, ry, rz = matrice([rot[0], 0, 0]), matrice([0, rot[1], 0]), matrice([0, 0, rot[2]])
    return rx @ ry @ rz


def dessiner(lots, vue, taille, cadre=None, fond=(38, 40, 48), roles=False):
    """lots : [(quads, texture ou None, M, t)] ; vue : (lacet, tangage) en degrés ; cadre : (centre, demi-hauteur)."""
    l, h = taille
    V = matrice([vue[1], 0, 0]) @ matrice([0, vue[0], 0])
    faces, pts = [], []
    for quads, tex, M, t in lots:
        for p, uv, ombre, role, plie in quads:
            w = (p - 8) @ M.T + t
            pts.append(w)
            faces.append((w, uv, tex, ombre, role, plie))
    P = np.concatenate(pts) @ V.T
    if cadre is None:
        c = (P.min(0) + P.max(0)) / 2
        demi = max((P[:, 1].max() - P[:, 1].min()) / 2, (P[:, 0].max() - P[:, 0].min()) / 2 * h / l) * 1.06
    else:
        c, demi = np.array(cadre[0], float) @ V.T, cadre[1]
    e = h / 2 / demi
    img = np.zeros((h, l, 3), np.float32) + np.array(fond, np.float32)
    prof = np.full((h, l), -1e9, np.float32)
    lum = np.array([0.35, 0.85, 0.55]) / np.linalg.norm([0.35, 0.85, 0.55])
    for w, uv, tex, ombre, role, plie in faces:
        s = (w @ V.T - c) * e
        x, y, z = l / 2 + s[:, 0], h / 2 - s[:, 1], s[:, 2]
        nrm = np.cross(w[1] - w[0], w[2] - w[0]) @ V.T
        if (x[1] - x[0]) * (y[2] - y[0]) - (y[1] - y[0]) * (x[2] - x[0]) >= 0:  # de dos (sens antihoraire vu de face)
            continue
        ln = np.linalg.norm(nrm)
        if ln < 1e-9:
            continue
        k = 1.0 if not ombre else 0.55 + 0.45 * max(0.0, float(nrm @ lum / ln))
        x0, x1 = max(0, math.floor(x.min())), min(l - 1, math.ceil(x.max()))
        y0, y1 = max(0, math.floor(y.min())), min(h - 1, math.ceil(y.max()))
        if x0 > x1 or y0 > y1:
            continue
        # parallélogramme : p = p0 + a (p3 - p0) + b (p1 - p0)
        A = np.array([[x[3] - x[0], x[1] - x[0]], [y[3] - y[0], y[1] - y[0]]])
        det = np.linalg.det(A)
        if abs(det) < 1e-9:
            continue
        inv = np.linalg.inv(A)
        X, Y = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
        a = inv[0, 0] * (X - x[0]) + inv[0, 1] * (Y - y[0])
        b = inv[1, 0] * (X - x[0]) + inv[1, 1] * (Y - y[0])
        dans = (a >= 0) & (a <= 1) & (b >= 0) & (b <= 1)
        Z = z[0] + a * (z[3] - z[0]) + b * (z[1] - z[0])
        dans &= Z > prof[y0:y1 + 1, x0:x1 + 1]
        if not dans.any():
            continue
        if isinstance(uv, tuple):
            coul = np.broadcast_to(np.array(uv, np.float32), X.shape + (3,))
        else:
            q = np.array(uv, float)
            U = q[0, 0] + a * (q[3, 0] - q[0, 0]) + b * (q[1, 0] - q[0, 0])
            W = q[0, 1] + a * (q[3, 1] - q[0, 1]) + b * (q[1, 1] - q[0, 1])
            tx = tex[np.clip(W.astype(int), 0, tex.shape[0] - 1), np.clip(U.astype(int), 0, tex.shape[1] - 1)]
            dans &= tx[..., 3] > 25
            coul = tx[..., :3].astype(np.float32)
            if roles and role:
                teinte = np.array(ROLES[role], np.float32)
                coul = coul * 0.35 + teinte * 0.65
                if plie:
                    coul = np.where((((X + Y) // 6) % 2 == 0)[..., None], coul, 250)
        img[y0:y1 + 1, x0:x1 + 1][dans] = (coul * k)[dans]
        prof[y0:y1 + 1, x0:x1 + 1][dans] = Z[dans]
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))


def police(t):
    for p in ("C:/Windows/Fonts/segoeui.ttf", "DejaVuSans.ttf"):
        try:
            return ImageFont.truetype(p, t)
        except OSError:
            pass
    return ImageFont.load_default()


ID = (np.eye(3), np.zeros(3))


def assembler(vignettes, colonnes, chemin, titre):
    """vignettes : [(nom, image)]."""
    l, h = vignettes[0][1].size
    lignes = math.ceil(len(vignettes) / colonnes)
    out = Image.new("RGB", (colonnes * (l + 8) + 8, lignes * (h + 26) + 44), (24, 25, 31))
    d = ImageDraw.Draw(out)
    d.text((12, 8), titre, font=police(20), fill=(230, 215, 180))
    for i, (nom, im) in enumerate(vignettes):
        x, y = 8 + i % colonnes * (l + 8), 40 + i // colonnes * (h + 26)
        out.paste(im, (x, y))
        d.text((x + 4, y + h + 2), nom, font=police(14), fill=(200, 200, 205))
    chemin.parent.mkdir(parents=True, exist_ok=True)
    out.save(chemin)


def lire_objet(assets, id_):
    p = assets / "modeles" / "objets" / f"{id_}.json"
    if not p.is_file():
        m = json.loads((assets / "items" / f"{id_}.json").read_text(encoding="utf-8"))["model"]
        q, t, d = quads_modele(assets, m["model"].split("/")[-1])
        return q, t, d["display"], None
    s = json.loads(p.read_text(encoding="utf-8"))
    q, t, d = quads_forme(assets, s["forme"].split(":")[1], s["texture"].split("/")[-1])
    dos = None
    if "dos" in s:
        dq, dt, dd = quads_forme(assets, s["dos"].split(":")[1], s["dos_texture"].split("/")[-1])
        dos = (dq, dt, dd["affichage"].get("head"))
    elif "affichage_dos" in d:
        dos = (q, t, d["affichage_dos"].get("head"))
    return q, t, d["affichage"], dos


def pose_tete(t):
    """Affichage « head » du jeu, ramené dans le repère du corps des armures (face au sud, tête 16→24)."""
    M, tr = affichage_matrice(t)
    # Le jeu : échelle 0,625, demi-tour ; notre corps regarde +z (sud) quand l'objet regarde -z : demi-tour aussi.
    R = np.diag([-1.0, 1.0, -1.0]) * 0.625
    return R @ M, R @ tr + np.array([0, 12.0, 0])


LIBRES = [("blanc", "FFFFFF"), ("noir", "202024"), ("rose", "FF7FB8"), ("vert vif", "35E03A"), ("rouge", "D01818"), ("jaune", "FFD21F"),
          ("bleu nuit", "1C2A78"), ("turquoise", "17C9C0")]


def planches_teinture(sortie, dossier):
    """Objets teintables : toutes les couleurs livrées (teinture_<objet>.png), puis huit couleurs libres (teinture_libre.png)."""
    assets = Path(sortie) / "pack" / "assets" / "reborn"
    corps = quads_corps()
    libre = []
    for p in sorted((assets / "modeles" / "objets").glob("*.json")):
        m = json.loads(p.read_text(encoding="utf-8"))
        if "teintes" not in m:
            continue
        forme = m["forme"].split(":")[1]
        rgb = [(nom, tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))) for nom, h in LIBRES]
        if "dos" in m:  # ouvert, puis plié dans le dos
            dos = m["dos"].split(":")[1]
            pose = pose_tete(quads_forme(assets, dos, m["dos_texture"])[2]["affichage"]["head"])
            vues = [(lambda x, l: [(*quads_forme(assets, forme, x["texture"], libre=l and (m["libre"]["texture"], l))[:2], *ID)], (-25, 15), None),
                    (lambda x, l: [(corps, None, *ID), (*quads_forme(assets, dos, x["dos_texture"], libre=l and (m["libre"]["dos_texture"], l))[:2], *pose)],
                     (200, 8), ((0, 0, 0), 22))]
        else:
            lots = lambda x, l: [(corps, None, *ID), (*quads_forme(assets, forme, x["texture"], libre=l and (m["libre"]["texture"], l))[:2], *ID)]
            vues = [(lots, (-30, 10), ((0, 2, 0), 17)), (lots, (150, 10), ((0, 2, 0), 17))]
        v = [(x["nom"] if i == 0 else "", dessiner(f(x, None), vue, (190, 260), cadre)) for x in m["teintes"] for i, (f, vue, cadre) in enumerate(vues)]
        assembler(v, 14, Path(dossier) / f"teinture_{p.stem}.png", f"{p.stem} : couleurs proposées")
        for f, vue, cadre in vues:
            libre.append((f"{p.stem}, origine", dessiner(f(m, None), vue, (230, 320), cadre)))
            libre += [(nom, dessiner(f(m, c), vue, (230, 320), cadre)) for nom, c in rgb]
    if libre:
        assembler(libre, 9, Path(dossier) / "teinture_libre.png", "Couleurs libres : origine, puis huit couleurs au choix")


def planches(sortie, dossier, bilan):
    planches_teinture(sortie, dossier)
    assets = Path(sortie) / "pack" / "assets" / "reborn"
    fam = {}
    for id_, f in bilan["objets"].items():
        fam.setdefault(f, []).append(id_)
    corps = quads_corps()
    for f, ids in fam.items():
        if f == "armures":
            vues = [("face", 0), ("trois quarts", -35), ("dos", 180), ("côté", 90)]
            for id_ in ids:
                q, t, aff, _ = lire_objet(assets, id_)
                v = [(f"{id_}, {nom}", dessiner([(corps, None, *ID), (q, t, *ID)], (a, 12), (360, 520), ((0, 0, 0), 18.5))) for nom, a in vues]
                v += [(f"rôles, {nom}", dessiner([(corps, None, *ID), (q, t, *ID)], (a, 12), (360, 520), ((0, 0, 0), 18.5), roles=True)) for nom, a in vues]
                assembler(v, 4, Path(dossier) / f"{id_}.png", id_)
            continue
        v = []
        for id_ in ids:
            q, t, aff, dos = lire_objet(assets, id_)
            v.append((id_, dessiner([(q, t, *ID)], (-25, 15), (260, 300))))
            if aff.get("gui"):
                v.append(("interface", dessiner([(q, t, *affichage_matrice(aff["gui"]))], (0, 0), (260, 300), ((0, 0, 0), 9.2))))
            if f in ("masques", "tenues", "sceaux", "existants") and aff.get("head"):
                for nom, a in (("porté, face", -20), ("porté, côté", 90 if f != "masques" else 70)):
                    v.append((nom, dessiner([(corps, None, *ID), (q, t, *pose_tete(aff["head"]))], (a, 8), (260, 300), ((0, 6, 0), 13))))
            elif f == "armes":
                dq, dt, da = dos if dos else (q, t, aff.get("head"))
                v.append(("au dos", dessiner([(corps, None, *ID), (dq, dt, *pose_tete(da))], (200, 8), (260, 300), ((0, 0, 0), 22))))
            else:
                v.append(("dessus", dessiner([(q, t, *ID)], (0, 60), (260, 300))))
        larg = 12 if f == "armes" else 8
        assembler(v, larg, Path(dossier) / f"{f}.png", f)

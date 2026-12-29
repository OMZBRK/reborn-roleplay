#!/usr/bin/env python3
"""Convertit les modèles Blockbench reçus en pack Nexo : formes, textures, définitions d'objet, fichiers .yml.

    python -X utf8 convertir.py --recu <dossier des .bbmodel> --sortie <dossier « nexo »> [--seul id,id] [--planches <dossier>]

Le format est décrit dans docs/design/MODELES_PORTES.md. L'outil contrôle tout ce qu'il écrit et s'arrête à la première
anomalie : cubes et faces comptés, pixels de chaque face comparés à la source, noms uniques, JSON et YAML relus.
"""
import argparse
import json
import re
import sys
from collections import OrderedDict, defaultdict
from pathlib import Path

import numpy as np
from PIL import Image

import armures
import catalogue
import nexo_yml
import teinture
import textures
from bbmodel import FACES, Modele, coins, matrice

CONTEXTES = ["thirdperson_righthand", "thirdperson_lefthand", "firstperson_righthand", "firstperson_lefthand",
             "gui", "head", "ground", "fixed"]
NEUTRE = {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]}
ANGLAIS = {v: k for k, v in FACES.items()}


def n(v, d=4):
    """Nombre court pour le JSON : 4 décimales au plus, entier si possible, jamais -0."""
    v = round(float(v), d)
    return int(v) if v == int(v) else v


def affichage(brut):
    out = OrderedDict()
    for c in CONTEXTES:
        if c in brut:
            d = brut[c]
            inconnu = set(d) - set(NEUTRE) - {"rotation_pivot", "scale_pivot"}
            if inconnu or any(any(d.get(k) or []) for k in ("rotation_pivot", "scale_pivot")):
                raise ValueError(f"affichage {c} : réglage non géré {d}")
            t = {k: [n(x) for x in d.get(k, NEUTRE[k])] for k in NEUTRE}
            if max(map(abs, t["translation"])) > 80:
                raise ValueError(f"affichage {c} : hors des bornes du jeu {t}")
            out[c] = t
    return out


def demi_tour(t):
    """La même pose, tournée d'un demi-tour autour de la tête (le modèle reçu regardait derrière)."""
    x, y, z = t["translation"]
    rx, ry, rz = t["rotation"]
    if rx or rz:
        raise ValueError("demi-tour prévu pour une pose sans rotation x ni z")
    return {"rotation": [0, n((ry + 180) % 360), 0], "translation": [n(-x), y, n(-z)], "scale": t["scale"]}


def pose_visage(cubes, milieu, yeux, largeur, recul):
    """Pose « head » d'un masque posé sur le visage. En unités du modèle : son milieu, la hauteur de ses yeux, sa largeur (ramenée à
    9,2 px pour une tête de 8). « recul » : où tombe l'arrière du masque, en px devant le centre de la tête (visage à 4)."""
    z0 = min(coins(c)[:, 2].min() for c in cubes)
    s = 9.2 / largeur / 0.625
    return {"rotation": [0, 180, 0], "scale": [n(s)] * 3,
            "translation": [n((milieu - 8) * s), n(-0.4 / 0.625 - (yeux - 8) * s), n(-recul / 0.625 + (z0 - 8) * s)]}


def pose_centree(cubes, rotation, largeur, haut=0.0):
    """Pose qui centre un morceau de modèle et le ramène à « largeur » pixels."""
    p = np.concatenate([coins(c) for c in cubes])
    c, s = (p.min(0) + p.max(0)) / 2 - 8, largeur / np.ptp(p, axis=0).max()
    return {"rotation": [n(r) for r in rotation], "translation": [n(v) for v in -(rotation_affichage(rotation) @ c) * s + [0, haut, 0]],
            "scale": [n(s)] * 3}


def rotation_affichage(rotation):
    """Rotation d'un affichage : le jeu tourne dans l'ordre X, Y, Z (les cubes, eux, dans l'ordre Z, Y, X)."""
    rx, ry, rz = (matrice([r if i == k else 0 for i in range(3)]) for k, r in enumerate(rotation))
    return rx @ ry @ rz


class Forme:
    def __init__(self, nom, regle, recu):
        self.nom, self.regle = nom, regle
        self.m = Modele(recu / regle["source"])
        self.affichage = affichage(self.m.affichage)
        self.affichage_dos = None
        if "groupes" in regle:
            self.m.cubes = [c for c in self.m.cubes if c["groupe"] in regle["groupes"]]
            if {c["groupe"] for c in self.m.cubes} != set(regle["groupes"]):
                raise ValueError(f"{nom} : groupe absent de la source")
            for contexte, pose in (("gui", ((15, -28, 0), 11.5)), ("fixed", ((0, 0, 0), 14)), ("ground", ((0, 0, 0), 8, 1)),
                                   ("thirdperson_righthand", ((70, 0, 0), 8, 1)), ("thirdperson_lefthand", ((70, 0, 0), 8, 1)),
                                   ("firstperson_righthand", ((10, -25, 0), 10, 2)), ("firstperson_lefthand", ((10, -25, 0), 10, 2))):
                self.affichage[contexte] = pose_centree(self.m.cubes, *pose)
        if "porte" in regle:
            self.affichage["head"] = affichage(Modele(recu / regle["porte"]).affichage)["head"]
        if "dos" in regle:
            d = affichage(Modele(recu / regle["dos"]).affichage)
            self.affichage_dos = OrderedDict((c, d[c]) for c in ("head", "fixed") if c in d)
        if regle.get("demi_tour"):
            self.affichage["head"] = demi_tour(self.affichage["head"])
        if "visage" in regle:
            self.affichage["head"] = pose_visage(self.m.cubes, *regle["visage"])
        self._borner()
        self.groupes = self._groupes()

    def _borner(self):
        """Le jeu limite l'échelle d'un affichage à 4. Un modèle construit trop petit est agrandi autour du centre (8, 8, 8),
        et toutes ses échelles réduites d'autant : l'image est exactement la même."""
        poses = [t for a in (self.affichage, self.affichage_dos or {}) for t in a.values()]
        k = max(max(map(abs, t["scale"])) for t in poses) / 4 if poses else 1
        if k <= 1:
            return
        if self.regle.get("atlas") or self.regle.get("corps"):
            raise ValueError(f"{self.nom} : échelle d'affichage au-dessus de 4")
        k = np.ceil(k * 100) / 100
        for c in self.m.cubes:
            for champ in ("de", "a", "pivot"):
                c[champ] = [8 + (v - 8) * k for v in c[champ]]
            c["gonfle"] *= k
        for t in poses:
            t["scale"] = [n(v / k, 5) for v in t["scale"]]
        self.agrandi = k

    def _groupes(self):
        g = OrderedDict()
        for c in self.m.cubes:
            if self.regle.get("corps"):
                nom, os_, role, options, plie = armures.ranger(c)
            else:
                nom, os_, role, options, plie = armures.slug(c["groupe"] or "modele"), None, None, {}, False
            c["plie"] = plie
            cle = (nom, os_, role)
            if cle not in g:
                g[cle] = {"nom": nom, "os": os_, "role": role, "options": options, "cubes": []}
            g[cle]["cubes"].append(c)
        noms = [k[0] for k in g]
        # Un même nom pour deux rôles (brassard : haut et bas du bras) : le rôle le distingue déjà, le nom aussi.
        for k, v in g.items():
            if noms.count(k[0]) > 1:
                v["nom"] = f"{k[0]}_{k[2]}"
        return list(g.values())


def ecrire(chemin, texte):
    chemin.parent.mkdir(parents=True, exist_ok=True)
    with open(chemin, "w", encoding="utf-8", newline="\n") as f:
        f.write(texte)


def j(o):
    return json.dumps(o, ensure_ascii=False, separators=(",", ":"))


def faces_json(c, taille, plan, ech=(1.0, 1.0)):
    out = OrderedDict()
    for nom in ("nord", "sud", "est", "ouest", "haut", "bas"):
        if nom in c["faces"]:
            f = c["faces"][nom]
            u = textures.deplacer(f, taille, plan) if plan else f
            out[nom] = [n(u[0] * ech[0]), n(u[1] * ech[1]), n(u[2] * ech[0]), n(u[3] * ech[1]), f[4]]
    return out


def texte_forme(f, neuf, plan):
    """Le fichier de forme, un cube par ligne (se relit et se compare facilement)."""
    m = f.m
    tete = OrderedDict(format=1, uv=list(neuf))
    if m.images > 1:
        tete["images"] = m.images
    if f.regle.get("couvre"):
        tete["couvre"] = f.regle["couvre"]
    lignes = ["{" + j(tete)[1:-1] + ","]
    lignes.append(' "affichage":{' + ",".join(f'\n  "{c}":{j(t)}' for c, t in f.affichage.items()) + "},")
    if f.affichage_dos:
        lignes.append(' "affichage_dos":{' + ",".join(f'\n  "{c}":{j(t)}' for c, t in f.affichage_dos.items()) + "},")
    lignes.append(' "groupes":[')
    blocs = []
    for g in f.groupes:
        t = OrderedDict(nom=g["nom"])
        if g["os"]:
            t["os"], t["role"] = g["os"], g["role"]
            t["pivot"] = [n(v) for v in armures.charniere(g["os"], g["role"], g["cubes"])]
            t.update(g["options"])
        cubes = []
        for c in g["cubes"]:
            o = OrderedDict(de=[n(v) for v in c["de"]], a=[n(v) for v in c["a"]], gonfle=n(c["gonfle"]),
                            pivot=[n(v) for v in c["pivot"]], rot=[n(v) for v in c["rot"]])
            if c["plie"]:
                o["plie"] = True
            if not c["ombre"]:
                o["ombre"] = False
            if c["dir_ombre"]:
                o["dir_ombre"] = c["dir_ombre"]
            if c["lumiere"]:
                o["lumiere"] = c["lumiere"]
            o["faces"] = faces_json(c, m.taille, plan)
            cubes.append("   " + j(o))
        blocs.append("  " + j(t)[:-1] + ',"cubes":[\n' + ",\n".join(cubes) + "]}")
    lignes.append(",\n".join(blocs) + "]}")
    return "\n".join(lignes) + "\n"


def texte_modele(f, nom_texture, neuf, plan):
    """Petit objet : modèle Minecraft ordinaire (rotations libres comprises, format 26.3)."""
    ech = (16 / neuf[0], 16 / neuf[1])
    o = OrderedDict(gui_light=f.m.eclairage_interface, ambientocclusion=bool(f.m.occlusion),
                    textures={"0": f"reborn:item/{nom_texture}", "particle": f"reborn:item/{nom_texture}"},
                    display=f.affichage)
    lignes = [j(o)[:-1] + ',"elements":[']
    cubes = []
    for g in f.groupes:
        for c in g["cubes"]:
            gonfle = c["gonfle"]
            e = OrderedDict([("from", [n(v - gonfle) for v in c["de"]]), ("to", [n(v + gonfle) for v in c["a"]])])
            if min(e["from"]) < -16 or max(e["to"]) > 32:
                raise ValueError(f"{f.nom} : cube hors des bornes de Minecraft (-16 à 32)")
            if any(c["rot"]):
                e["rotation"] = {"origin": [n(v) for v in c["pivot"]], "x": n(c["rot"][0]), "y": n(c["rot"][1]), "z": n(c["rot"][2])}
            if not c["ombre"]:
                e["shade"] = False
            if c["dir_ombre"]:
                e["shade_direction_override"] = ANGLAIS[c["dir_ombre"]]
            if c["lumiere"]:
                e["light_emission"] = c["lumiere"]
            e["faces"] = OrderedDict()
            for nom, u in faces_json(c, f.m.taille, plan, ech).items():
                e["faces"][ANGLAIS[nom]] = {"uv": u[:4], "texture": "#0", **({"rotation": u[4]} if u[4] else {})}
            cubes.append(" " + j(e))
    lignes.append(",\n".join(cubes) + "]}")
    return "\n".join(lignes) + "\n"


def modele_de_base(f):
    """Le modèle ordinaire de l'objet : ses poses (main, interface, sol…), que le mod garde, et une feuille de papier à la place
    de la forme. Voir du papier en jeu = le mod n'a pas remplacé le rendu."""
    # éclairée de côté, une armure sombre devient illisible dans une case de la sacoche
    lumiere = "front" if f.regle.get("corps") else f.m.eclairage_interface
    return j(OrderedDict(parent="minecraft:item/generated", gui_light=lumiere,
                         textures={"layer0": "minecraft:item/paper", "particle": "minecraft:item/paper"}, display=f.affichage)) + "\n"


def meme_geometrie(a, b):
    if len(a.cubes) != len(b.cubes) or a.uv != b.uv or a.taille != b.taille or a.images != b.images:
        return False
    for x, y in zip(a.cubes, b.cubes):
        if x["faces"] != y["faces"] or any(x[k] != y[k] for k in ("de", "a", "gonfle", "rot", "ombre", "lumiere")):
            return False
        if any(x["rot"]) and x["pivot"] != y["pivot"]:
            return False
    return True


def controler_pixels(src, taille, neuve, neuf, images, faces, plan):
    """Chaque face montre exactement les mêmes pixels qu'à la source."""
    s, d = np.asarray(src), neuve
    vues = set()
    for f in faces:
        cle = tuple(f[:4])
        if cle in vues:
            continue
        vues.add(cle)
        g = textures.deplacer(f, taille, plan) if plan else f
        x0, y0, x1, y1 = textures.rect(*f[:4], *taille)
        X0, Y0, X1, Y1 = textures.rect(*g[:4], *neuf)
        if (x1 - x0, y1 - y0) != (X1 - X0, Y1 - Y0):
            raise ValueError(f"face {f} : taille changée")
        if min(f[:4]) < -1e-3 or max(f[0], f[2]) > taille[0] + 1e-3 or max(f[1], f[3]) > taille[1] + 1e-3:
            raise ValueError(f"face {f} : UV hors de la texture {taille}")
        for k in range(images):
            a = s[k * taille[1] + y0:k * taille[1] + y1, x0:x1]
            b = d[k * neuf[1] + Y0:k * neuf[1] + Y1, X0:X1]
            if not np.array_equal(a, b):
                raise ValueError(f"face {f} : pixels différents de la source")


def convertir(recu, sortie, seul=None):
    """Écrit tout ; renvoie le bilan (dict) et la liste des formes utilisées."""
    objets = {k: dict(v) for k, v in catalogue.OBJETS.items() if not seul or k in seul}
    if seul and set(seul) - set(objets):
        raise SystemExit(f"inconnu au catalogue : {sorted(set(seul) - set(objets))}")
    assets = sortie / "pack" / "assets" / "reborn"
    # Textures attendues par forme : nom → source
    besoin = defaultdict(OrderedDict)
    for id_, o in objets.items():
        besoin[o["forme"]][o["texture"][0]] = o["texture"][1]
        if o.get("dos"):
            o.setdefault("dos_texture", (o["dos"], catalogue.FORMES[o["dos"]]["source"]))
            besoin[o["dos"]][o["dos_texture"][0]] = o["dos_texture"][1]
        for _, t, dos in o.get("teintes", ()):
            besoin[o["forme"]][t[0]] = t[1]
            if dos:
                besoin[o["dos"]][dos[0]] = dos[1]
    proprietaire = {}
    for f, ts in besoin.items():
        for t in ts:
            if proprietaire.setdefault(t, f) != f:
                raise ValueError(f"texture {t} partagée par deux formes ({f}, {proprietaire[t]})")

    bilan = {"formes": {}, "textures": {}, "objets": {}, "atlas_px": 0, "moteur_px": 0}
    formes = {}
    for nom, ts in besoin.items():
        f = formes[nom] = Forme(nom, catalogue.FORMES[nom], recu)
        faces = [x for c in f.m.cubes for x in c["faces"].values()]
        atlas = f.regle.get("atlas")
        r = textures.ranger(textures.rects_de(faces, f.m.taille), f.m.taille, 16 if atlas else 1)
        plan, neuf = r if r else (None, f.m.taille)
        f.plan, f.neuf = plan, neuf
        f.durees = {}
        f.teinture = None
        for t, src in ts.items():
            m = f.m if src == f.regle["source"] else Modele(recu / src)
            if m is not f.m and not meme_geometrie(f.m, m):
                raise ValueError(f"{t} : {src} n'a pas la même forme que {f.regle['source']}")
            img = textures.recopier(m.image, m.images, m.taille, plan, neuf) if plan else np.asarray(m.image)
            controler_pixels(m.image, m.taille, img, neuf, m.images, faces, plan)
            if f.regle.get("teinture") and len(ts) > 1:  # la première texture est l'origine
                f.teinture = f.teinture or teinture.Teinture(nom, f.regle["teinture"], img, masque_piece(f, plan, neuf))
                f.teinture.ajouter(t, img)
            dossier = assets / "textures" / ("item" if atlas else "modeles")
            dossier.mkdir(parents=True, exist_ok=True)
            im = Image.fromarray(img)
            if img[..., 3].min() == 255:
                im = im.convert("RGB")
            im.save(dossier / f"{t}.png", optimize=True)
            f.durees[t] = int(m.texture.get("frame_time") or 1)
            f.fondu = bool(m.texture.get("frame_interpolate"))
            px = neuf[0] * neuf[1] * m.images
            bilan["textures"][t] = {"taille": [neuf[0], neuf[1] * m.images], "source": list(m.image.size), "atlas": bool(atlas),
                                    "octets": (dossier / f"{t}.png").stat().st_size}
            bilan["atlas_px" if atlas else "moteur_px"] += px
        if f.teinture:
            img = f.teinture.libre()
            p = assets / "textures" / "modeles" / f"{nom_libre(nom)}.png"
            Image.fromarray(img).save(p, optimize=True)
            bilan["textures"][p.stem] = {"taille": list(neuf), "atlas": False, "octets": p.stat().st_size, "teints": f.teinture.pixels}
            bilan["moteur_px"] += neuf[0] * neuf[1]
        if atlas:
            t = next(iter(ts))
            ecrire(assets / "models" / "item" / f"{t}.json", texte_modele(f, t, neuf, plan))
        else:
            ecrire(assets / "modeles" / f"{nom}.json", texte_forme(f, neuf, plan))
            if any(o["forme"] == nom for o in objets.values()):  # une forme portée au dos n'est jamais un objet à elle seule
                ecrire(assets / "models" / "modeles" / f"{nom}.json", modele_de_base(f))
        bilan["formes"][nom] = {"cubes": len(f.m.cubes), "faces": f.m.nb_faces, "source": f.regle["source"]}
        f.m.image = None  # la mémoire d'abord : 2048 × 2048 × 26

    for id_, o in objets.items():
        f = formes[o["forme"]]
        ecrire(assets / "items" / f"{id_}.json", j(definition_nexo(o, f)) + "\n")
        if not f.regle.get("atlas"):
            ecrire(assets / "modeles" / "objets" / f"{id_}.json", j(objet_reborn(o, f, formes.get(o.get("dos")))) + "\n")
        if o.get("meuble"):  # boîte de clic : l'emprise du modèle, en blocs
            p = np.concatenate([coins(c) for c in f.m.cubes])
            cote, haut = max(np.ptp(p[:, 0]), np.ptp(p[:, 2])) / 16, (p[:, 1].max() if o["meuble"] == "sol" else 1) / 16
            o["boite"] = f"0,0,0 {n(cote, 2)},{n(max(haut, 0.1), 2)}"
        bilan["objets"][id_] = o["famille"]
    nexo_yml.ecrire(sortie / "items", objets)
    relire(sortie, objets, formes, bilan, not seul)
    return bilan, formes


def nom_libre(forme):
    """armure_madara_v2 → armure_madara_libre ; eventail_temari_plie → eventail_temari_libre_plie."""
    return f"{forme[:-5]}_libre_plie" if forme.endswith("_plie") else f"{forme.removesuffix('_v2')}_libre"


def masque_piece(f, plan, neuf):
    """Les pixels de la pièce témoin (« piece » : nom de groupe) dans la texture rangée."""
    piece = f.regle["teinture"].get("piece")
    if not piece:
        return None
    m = np.zeros((neuf[1], neuf[0]), bool)
    for c in next(g for g in f.groupes if g["nom"] == piece)["cubes"]:
        for u in c["faces"].values():
            x0, y0, x1, y1 = textures.rect(*(textures.deplacer(u, f.m.taille, plan) if plan else u)[:4], *neuf)
            m[y0:y1, x0:x1] = True
    return m


def definition_nexo(o, f):
    """La définition d'objet ordinaire. Nexo jette les types qu'il ne connaît pas (« reborn:modele ») et renomme les modèles :
    elle ne porte donc que le modèle de base, et le mod la complète avec modeles/objets/<id>.json."""
    m = f"reborn:item/{o['texture'][0]}" if f.regle.get("atlas") else f"reborn:modeles/{f.nom}"
    d = OrderedDict(model=OrderedDict(type="minecraft:model", model=m))
    if deborde(f):
        d["oversized_in_gui"] = True
    return d


def deborde(f):
    """Vrai si l'objet dépasse de sa case dans l'interface (le jeu couperait ce qui dépasse)."""
    t = f.affichage.get("gui")
    if not t:
        return False
    p = np.concatenate([coins(c) for c in f.m.cubes]) - 8
    p = (p * t["scale"]) @ rotation_affichage(t["rotation"]).T + t["translation"]
    return bool(np.abs(p[:, :2]).max() > 8.01)


def objet_reborn(o, f, dos):
    """Ce que le mod lit : la forme, la texture, la version portée dans le dos, l'animation."""
    m = OrderedDict(format=1, forme=f"reborn:{f.nom}", texture=f"reborn:modeles/{o['texture'][0]}")
    if dos:
        m["dos"] = f"reborn:{dos.nom}"
        m["dos_texture"] = f"reborn:modeles/{o['dos_texture'][0]}"
    if f.m.images > 1:
        m["anim"] = OrderedDict(images=f.m.images, ticks=f.durees[o["texture"][0]], fondu=f.fondu)
    if o.get("teintes"):
        m["teintes"] = []
        for fr, (t, _), t_dos in o["teintes"]:
            couleur, accent = f.teinture.couleurs[t]
            m["teintes"].append(OrderedDict(nom=fr, couleur=couleur, accent=accent, texture=f"reborn:modeles/{t}"))
            if t_dos:
                m["teintes"][-1]["dos_texture"] = f"reborn:modeles/{t_dos[0]}"
        m["libre"] = OrderedDict(texture=f"reborn:modeles/{nom_libre(f.nom)}")
        if dos:
            m["libre"]["dos_texture"] = f"reborn:modeles/{nom_libre(dos.nom)}"
    return m


CJC = re.compile(r"[\u3000-\u30ff\u3400-\u9fff\uf900-\ufaff\uff00-\uffef]")


def relire(sortie, objets, formes, bilan, tout=True):
    """Relit le résultat comme le ferait le jeu : JSON valides, renvois existants, comptes justes, noms uniques."""
    assets = sortie / "pack" / "assets" / "reborn"
    for p in sortie.rglob("*"):
        if p.is_file() and not re.fullmatch(r"[a-z0-9_./-]+", p.relative_to(sortie).as_posix()):
            raise ValueError(f"nom de fichier refusé par Minecraft : {p}")
    for nom, f in formes.items():
        if f.regle.get("atlas"):
            continue
        d = json.loads((assets / "modeles" / f"{nom}.json").read_text(encoding="utf-8"))
        cubes = [c for g in d["groupes"] for c in g["cubes"]]
        if len(cubes) != len(f.m.cubes) or sum(len(c["faces"]) for c in cubes) != f.m.nb_faces:
            raise ValueError(f"{nom} : cubes ou faces perdus")
        noms = [g["nom"] for g in d["groupes"]]
        if len(noms) != len(set(noms)):
            raise ValueError(f"{nom} : groupes en double {noms}")
        l, h = d["uv"]
        for c in cubes:
            for u in c["faces"].values():
                if min(u[:4]) < 0 or max(u[0], u[2]) > l or max(u[1], u[3]) > h:
                    raise ValueError(f"{nom} : UV {u} hors de {l}×{h}")
    cites = set()
    for id_, o in objets.items():
        d = json.loads((assets / "items" / f"{id_}.json").read_text(encoding="utf-8"))["model"]
        renvois = [assets / "models" / (d["model"].split(":")[1] + ".json")]
        f = formes[o["forme"]]
        if f.regle.get("atlas"):
            md = json.loads(renvois[0].read_text(encoding="utf-8"))
            renvois += [assets / "textures" / (t.split(":")[1] + ".png") for t in md["textures"].values()]
            if len(md["elements"]) != len(f.m.cubes) or sum(len(e["faces"]) for e in md["elements"]) != f.m.nb_faces:
                raise ValueError(f"{id_} : cubes ou faces perdus")
        else:
            m = json.loads((assets / "modeles" / "objets" / f"{id_}.json").read_text(encoding="utf-8"))
            for t, g in (("texture", "forme"), ("dos_texture", "dos")):
                if t in m:
                    renvois += [assets / "textures" / (m[t].split(":")[1] + ".png"), assets / "modeles" / (m[g].split(":")[1] + ".json")]
                    uv = json.loads(renvois[-1].read_text(encoding="utf-8"))
                    for x in [m, *m.get("teintes", ()), *([m["libre"]] if "libre" in m else ())]:
                        renvois.append(assets / "textures" / (x[t].split(":")[1] + ".png"))
                        if Image.open(renvois[-1]).size != (uv["uv"][0], uv["uv"][1] * uv.get("images", 1)):
                            raise ValueError(f"{id_} : {x[t]} n'a pas la taille attendue par la forme")
            if "teintes" in m:
                relire_teintes(id_, m)
        for r in renvois:
            if not r.is_file():
                raise ValueError(f"{id_} : fichier manquant {r}")
        cites.update(renvois)
    orphelins = [p.name for d in ("textures", "models", "modeles") for p in (assets / d).rglob("*") if p.is_file() and p not in cites
                 and p.parent.name != "objets"]
    if orphelins and tout:
        raise ValueError(f"fichiers que rien n'utilise : {orphelins}")
    nexo_yml.relire(sortie / "items", objets)
    for p in (sortie / "items").glob("*.yml"):
        if CJC.search(p.read_text(encoding="utf-8")):
            raise ValueError(f"{p.name} : caractère chinois ou japonais")
    fichiers = [p for p in sortie.rglob("*") if p.is_file()]
    bilan["octets"] = sum(p.stat().st_size for p in fichiers)
    bilan["fichiers"] = len(fichiers)


def relire_teintes(id_, m):
    """Couleurs proposées : la première est l'origine ; noms, couleurs et textures tous différents."""
    t = m["teintes"]
    if t[0]["texture"] != m["texture"]:
        raise ValueError(f"{id_} : la première teinte n'est pas l'origine")
    for champ in ("nom", "couleur", "texture", "dos_texture"):
        v = [x[champ] for x in t if champ in x]
        if len(v) != len(set(v)):
            raise ValueError(f"{id_} : « {champ} » en double dans les teintes")
    if any(not re.fullmatch("#[0-9A-F]{6}", x[c]) for x in t for c in ("couleur", "accent")) or any(" " in x["nom"] or CJC.search(x["nom"]) for x in t):
        raise ValueError(f"{id_} : teinte mal écrite")


def collisions(sortie, existant, objets):
    """Aucun identifiant ni fichier de pack déjà pris par un autre objet du serveur (dossier « nexo » du dépôt)."""
    nos = {f for f, _, _ in nexo_yml.FICHIERS.values()}
    pris = {}
    for p in sorted((existant / "items").glob("*.yml")):
        if p.name not in nos:
            pris.update({k: p.name for k in nexo_yml.lire(p)})
    doubles = {k: pris[k] for k, f in objets.items() if f in nexo_yml.FICHIERS and k in pris}
    manquants = [k for k, f in objets.items() if f not in nexo_yml.FICHIERS and k not in pris]
    fichiers = [p.relative_to(sortie).as_posix() for p in (sortie / "pack").rglob("*")
                if p.is_file() and (existant / p.relative_to(sortie)).exists()]
    if doubles or manquants or fichiers:
        raise ValueError(f"identifiants déjà pris {doubles} ; sans entrée {manquants} ; fichiers déjà pris {fichiers}")


def main():
    a = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    a.add_argument("--recu", required=True, type=Path)
    a.add_argument("--sortie", required=True, type=Path)
    a.add_argument("--seul", help="identifiants à convertir, séparés par des virgules (tout par défaut)")
    a.add_argument("--planches", type=Path, help="dossier des planches de contrôle (rendu hors jeu)")
    a.add_argument("--existant", type=Path, help="dossier nexo du dépôt : contrôle des identifiants, puis copie des .yml produits")
    a.add_argument("--bilan", type=Path, help="écrit le bilan en JSON")
    o = a.parse_args()
    bilan, _ = convertir(o.recu, o.sortie, set(o.seul.split(",")) if o.seul else None)
    if o.existant:
        collisions(o.sortie, o.existant, bilan["objets"])
        if not o.seul:
            nexo_yml.copier(o.sortie / "items", o.existant / "items")
    print(f"{len(bilan['objets'])} objets, {len(bilan['formes'])} formes, {len(bilan['textures'])} textures, "
          f"{bilan['fichiers']} fichiers, {bilan['octets'] / 1e6:.1f} Mo")
    print(f"atlas du jeu : {bilan['atlas_px'] / 1e6:.2f} Mpx ({bilan['atlas_px'] * 4 / 1e6:.1f} Mo) ; hors atlas, si tout était "
          f"chargé : {bilan['moteur_px'] / 1e6:.1f} Mpx ({bilan['moteur_px'] * 4 / 1e6:.0f} Mo)")
    if o.bilan:
        ecrire(o.bilan, json.dumps(bilan, ensure_ascii=False, indent=1))
    if o.planches:
        import rendu
        rendu.planches(o.sortie, o.planches, bilan)
    print("Contrôles réussis.")


if __name__ == "__main__":
    sys.exit(main())

"""Convertit un modèle Blockbench en créature du mod reborn-hud (JSON + PNG, forme du pack de ressources).

    python tools/creatures/convertir.py renard.bbmodel --id renard --recette renard.json --sortie <dossier hors dépôt>

Format écrit : §2 de docs/technique/CREATURES.md. Python 3.11 ou plus, et Pillow. Mode d'emploi : README.md.
"""
from __future__ import annotations

import argparse
import base64
import bisect
import io
import json
import math
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import verifier  # noqa: E402  (même dossier)
from verifier import Refus  # noqa: E402

try:
    from PIL import Image
except ImportError:  # pragma: no cover
    sys.exit("Il manque Pillow : pip install pillow")

ICI = Path(__file__).resolve().parent
PAS = 1 / 20                    # une courbe non linéaire est relevée 20 fois par seconde
SAUT = 0.001                    # écart, en secondes, entre les deux clés d'un changement brusque
ALPHA_VISIBLE = 26              # le jeu n'affiche pas un pixel dont l'opacité est sous 0,1
REGARD_LACET, REGARD_TANGAGE = 45, 30

# Face -> axe, sens, puis les coins (0 = petit côté, 1 = grand côté) dans l'ordre du §2.2 :
# (u1, v1), (u1, v2), (u2, v2), (u2, v1).
FACES = {
    "nord": (2, -1, ((1, 1, 0), (1, 0, 0), (0, 0, 0), (0, 1, 0))),
    "sud": (2, 1, ((0, 1, 1), (0, 0, 1), (1, 0, 1), (1, 1, 1))),
    "est": (0, 1, ((1, 1, 1), (1, 0, 1), (1, 0, 0), (1, 1, 0))),
    "ouest": (0, -1, ((0, 1, 0), (0, 0, 0), (0, 0, 1), (0, 1, 1))),
    "haut": (1, 1, ((0, 1, 0), (0, 1, 1), (1, 1, 1), (1, 1, 0))),
    "bas": (1, -1, ((0, 0, 1), (0, 0, 0), (1, 0, 0), (1, 0, 1))),
}
NOMS_FACES = {"north": "nord", "south": "sud", "east": "est", "west": "ouest", "up": "haut", "down": "bas"}
NOMBRE = re.compile(r"[+-]?(\d+(\.\d*)?|\.\d+)([eE][+-]?\d+)?")
ZERO = (0.0, 0.0, 0.0)


@dataclass
class Face:
    image: int                          # numéro dans Modele.images
    uv: tuple[float, float, float, float]   # en pixels de cette image ; u1 > u2 ou v1 > v2 : retournée
    tuile: int = -1                     # numéro de la tuile rangée dans la nouvelle texture
    uv_tuile: tuple[float, float, float, float] = (0, 0, 0, 0)


@dataclass
class Cube:
    nom: str
    de: tuple
    a: tuple
    origine: tuple
    rotation: tuple
    brillant: bool = False
    loin: bool = False
    faces: dict[str, Face] = field(default_factory=dict)


@dataclass
class Os:
    nom: str
    parent: int
    pivot: tuple
    rotation: tuple
    cubes: list[Cube] = field(default_factory=list)


@dataclass
class Cle:
    """Une clé d'animation ; avant et apres diffèrent quand la valeur saute à cet instant."""
    t: float
    avant: tuple
    apres: tuple
    courbe: str = "linear"
    gauche: tuple = (ZERO, ZERO)        # poignées de Bézier : (temps, valeurs) par axe
    droite: tuple = (ZERO, ZERO)


@dataclass
class Animation:
    duree: float
    mode: str
    pistes: dict[tuple[int, str], list[tuple]]    # (os, canal) -> [(t, x, y, z)], signes déjà remis à l'endroit


@dataclass
class Modele:
    images: list[Image.Image]
    os: list[Os]
    animations: dict[str, Animation]
    notes: list[str] = field(default_factory=list)


# ─── Calcul ──────────────────────────────────────────────────────────────────────────────────────────────────────────

def rotation_zyx(degres) -> tuple:
    """Matrice 3 × 3 (par lignes) de Rz·Ry·Rx : la même que Matrix4f.rotateZYX côté jeu."""
    (sx, cx), (sy, cy), (sz, cz) = ((math.sin(math.radians(d)), math.cos(math.radians(d))) for d in degres)
    return ((cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx),
            (sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx),
            (-sy, cy * sx, cy * cx))


def tourner(m, p) -> tuple:
    return tuple(m[i][0] * p[0] + m[i][1] * p[1] + m[i][2] * p[2] for i in range(3))


def tourner_inverse(m, p) -> tuple:
    return tuple(m[0][i] * p[0] + m[1][i] * p[1] + m[2][i] * p[2] for i in range(3))


def multiplier(m, n) -> tuple:
    return tuple(tuple(sum(m[i][k] * n[k][j] for k in range(3)) for j in range(3)) for i in range(3))


def plus(p, q) -> tuple:
    return tuple(a + b for a, b in zip(p, q))


def moins(p, q) -> tuple:
    return tuple(a - b for a, b in zip(p, q))


def coins_poses(cube: Cube) -> list[tuple]:
    """Les huit coins du cube, sa propre rotation comprise."""
    m = rotation_zyx(cube.rotation)
    points = []
    for x in (cube.de[0], cube.a[0]):
        for y in (cube.de[1], cube.a[1]):
            for z in (cube.de[2], cube.a[2]):
                points.append(plus(cube.origine, tourner(m, moins((x, y, z), cube.origine))))
    return points


# ─── Lecture ─────────────────────────────────────────────────────────────────────────────────────────────────────────

def valeur(brut, ou: str) -> float:
    if isinstance(brut, (int, float)) and not isinstance(brut, bool) and math.isfinite(brut):
        return float(brut)
    texte = str(brut if brut is not None else "").strip()
    if not texte:
        return 0.0
    if not NOMBRE.fullmatch(texte):
        raise Refus(f"{ou} : formule « {texte} » (MoLang) non gérée, mets un nombre à la place")
    return float(texte)


def trois(brut, ou: str, defaut=ZERO) -> tuple:
    if brut is None:
        return tuple(defaut)
    if not isinstance(brut, list) or len(brut) != 3:
        raise Refus(f"{ou} : trois nombres attendus")
    return tuple(valeur(v, ou) for v in brut)


def cle_de(brute: dict, ou: str) -> Cle:
    points = brute.get("data_points") or [brute]      # avant Blockbench 3.6, x, y et z étaient posés sur la clé
    lus = [tuple(valeur(p.get(axe), ou) for axe in "xyz") for p in points]
    courbe = brute.get("interpolation") or "linear"
    if courbe not in ("linear", "catmullrom", "bezier", "step"):
        raise Refus(f"{ou} : courbe « {courbe} » non gérée")
    return Cle(valeur(brute.get("time"), ou), lus[0], lus[-1], courbe,
               (trois(brute.get("bezier_left_time"), ou, (-0.1,) * 3), trois(brute.get("bezier_left_value"), ou)),
               (trois(brute.get("bezier_right_time"), ou, (0.1,) * 3), trois(brute.get("bezier_right_value"), ou)))


def lire_bbmodel(chemin: Path, recette: dict) -> Modele:
    """Lit un .bbmodel, formats 3.6 à 5.x. Ne garde que ce qui se dessine et s'anime."""
    try:
        source = json.loads(chemin.read_text(encoding="utf-8-sig"))
    except ValueError as erreur:
        raise Refus(f"{chemin.name} illisible ({erreur})") from None
    if not isinstance(source, dict) or "elements" not in source or "outliner" not in source:
        raise Refus(f"{chemin.name} n'est pas un projet Blockbench (.bbmodel)")
    notes: list[str] = []
    resolution = source.get("resolution") or {"width": 16, "height": 16}

    images, echelles, reperes = [], [], {}
    for i, texture in enumerate(source.get("textures") or []):
        donnees = texture.get("source") or ""
        if not donnees.startswith("data:image/"):
            raise Refus(f"texture « {texture.get('name', i)} » : l'image n'est pas dans le .bbmodel, enregistre-la dedans")
        image = Image.open(io.BytesIO(base64.b64decode(donnees.split(",", 1)[1]))).convert("RGBA")
        images.append(image)
        echelles.append((image.width / (texture.get("uv_width") or resolution["width"]),
                         image.height / (texture.get("uv_height") or resolution["height"])))
        # une face désigne sa texture par son rang ; les vieux fichiers, par son identifiant
        reperes[i] = i
        for cle in (texture.get("uuid"), texture.get("id")):
            if isinstance(cle, str) and cle:
                reperes.setdefault(cle, i)

    ignorer, brillants = set(recette.get("ignorer", [])), set(recette.get("brillants", []))
    elements = {e.get("uuid"): e for e in source["elements"]}
    groupes = {g.get("uuid"): g for g in source.get("groups") or []}    # 5.x : groupes décrits à part
    os_: list[Os] = []
    rang_groupe: dict[str, int] = {}

    def cube_de(e: dict, brillant: bool) -> Cube | None:
        nom = str(e.get("name", "cube"))
        genre = e.get("type", "cube")
        if genre in ("locator", "null_object", "camera") or nom in ignorer:
            return None
        if genre != "cube":
            raise Refus(f"« {nom} » est un élément « {genre} » : seuls les cubes sont gérés")
        if e.get("export") is False:
            notes.append(f"cube « {nom} » marqué « ne pas exporter » : laissé de côté")
            return None
        ou = f"cube « {nom} »"
        if e.get("rescale") or any(v != 1 for v in e.get("stretch") or ()):
            raise Refus(f"{ou} : étirement non géré, donne sa vraie taille au cube")
        gonfle = valeur(e.get("inflate"), ou)
        p, q = trois(e.get("from"), ou), trois(e.get("to"), ou)
        de = tuple(min(a, b) - gonfle for a, b in zip(p, q))
        a = tuple(max(a, b) + gonfle for a, b in zip(p, q))
        if any(x > y for x, y in zip(de, a)):
            raise Refus(f"{ou} : gonflage négatif (« inflate ») plus grand que le cube")
        cube = Cube(nom, de, a, trois(e.get("origin"), ou), trois(e.get("rotation"), ou),
                    brillant or nom in brillants)
        for cle, face in (e.get("faces") or {}).items():
            repere = face.get("texture") if face else None
            if cle not in NOMS_FACES or repere is None or repere is False:
                continue
            if repere not in reperes:
                raise Refus(f"{ou} : texture {repere} introuvable")
            image = reperes[repere]
            sx, sy = echelles[image]
            u1, v1, u2, v2 = (valeur(v, ou) for v in face["uv"])
            cube.faces[NOMS_FACES[cle]] = face_tournee(images, image, (u1 * sx, v1 * sy, u2 * sx, v2 * sy),
                                                       int(face.get("rotation") or 0), ou, notes)
        return cube

    def descendre(noeud: dict, parent: int, brillant: bool) -> None:
        groupe = {**groupes.get(noeud.get("uuid"), {}), **noeud}
        nom = str(groupe.get("name", "groupe"))
        if nom in ignorer:
            return
        if groupe.get("export") is False:
            notes.append(f"groupe « {nom} » marqué « ne pas exporter » : laissé de côté")
            return
        ou = f"os « {nom} »"
        rang = len(os_)
        rang_groupe[groupe.get("uuid")] = rang
        os_.append(Os(nom, parent, trois(groupe.get("origin"), ou), trois(groupe.get("rotation"), ou)))
        brillant = brillant or nom in brillants
        enfants = []
        for enfant in groupe.get("children") or []:
            if isinstance(enfant, str):
                if enfant in elements and (cube := cube_de(elements[enfant], brillant)):
                    os_[rang].cubes.append(cube)
            else:
                enfants.append(enfant)
        for enfant in enfants:
            descendre(enfant, rang, brillant)

    seuls = [n for n in source["outliner"] if isinstance(n, str)]
    if seuls:       # cubes posés hors de tout groupe
        racine = Os("racine", -1, ZERO, ZERO)
        os_.append(racine)
        racine.cubes = [c for n in seuls if n in elements and (c := cube_de(elements[n], False))]
    for noeud in source["outliner"]:
        if isinstance(noeud, dict):
            descendre(noeud, -1, False)

    choix = recette.get("animations")
    brutes = {str(a.get("name")): a for a in source.get("animations") or []}
    animations = {}
    for nom, brute in choisir_animations(choix, brutes, notes):
        animations[nom] = animation_bbmodel(nom, brute, rang_groupe)
    return Modele(images, os_, animations, notes)


def face_tournee(images: list, image: int, uv: tuple, quart: int, ou: str, notes: list) -> Face:
    """Une image de face tournée d'un quart de tour (formats « bloc Java ») est redessinée droite."""
    largeur, hauteur = images[image].size
    borne = (min(max(uv[0], 0), largeur), min(max(uv[1], 0), hauteur), min(max(uv[2], 0), largeur), min(max(uv[3], 0), hauteur))
    if any(abs(p - q) > 0.01 for p, q in zip(uv, borne)):
        notes.append(f"{ou} : une face déborde de la texture, elle est ramenée au bord")
    if quart % 360 == 0:
        return Face(image, borne)
    if quart % 90:
        raise Refus(f"{ou} : image de face tournée de {quart}°, seuls les quarts de tour sont gérés")
    u1, v1, u2, v2 = borne
    zone = (math.floor(min(u1, u2)), math.floor(min(v1, v2)), math.ceil(max(u1, u2)), math.ceil(max(v1, v2)))
    if zone[0] == zone[2] or zone[1] == zone[3]:
        return Face(image, borne)
    droite = images[image].crop(zone)
    if u1 > u2:
        droite = droite.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
    if v1 > v2:
        droite = droite.transpose(Image.Transpose.FLIP_TOP_BOTTOM)
    sens = {90: Image.Transpose.ROTATE_270, 180: Image.Transpose.ROTATE_180, 270: Image.Transpose.ROTATE_90}
    images.append(droite.transpose(sens[quart % 360]))
    return Face(len(images) - 1, (0, 0, *images[-1].size))


def choisir_animations(choix: dict | None, brutes: dict, notes: list):
    """Paires (nom reconnu par le mod, animation source)."""
    if choix is None:
        choix = {n: n for n in brutes if n in verifier.ANIMATIONS}
    for nom, origine in choix.items():
        if nom not in verifier.ANIMATIONS:
            raise Refus(f"recette : animation « {nom} » inconnue du mod ({', '.join(verifier.ANIMATIONS)})")
        if origine not in brutes:
            raise Refus(f"recette : animation « {origine} » absente du modèle ({', '.join(brutes) or 'aucune'})")
        yield nom, brutes[origine]
    oubliees = [n for n in brutes if n not in choix.values()]
    if oubliees:
        notes.append(f"animations laissées de côté : {', '.join(oubliees)}")


def animation_bbmodel(nom: str, brute: dict, rangs: dict[str, int]) -> Animation:
    ou = f"animation « {brute.get('name')} »"
    for champ in ("anim_time_update", "blend_weight", "start_delay", "loop_delay"):
        texte = str(brute.get(champ) or "").strip()
        if texte not in ("", "0"):
            raise Refus(f"{ou} : réglage « {champ} » non géré, vide-le dans Blockbench")
    duree = valeur(brute.get("length"), ou)
    genre = brute.get("loop")
    mode = {"loop": "boucle", True: "boucle", "hold": "fige"}.get(genre, "une_fois")
    pistes = {}
    for uuid, animateur in (brute.get("animators") or {}).items():
        if uuid not in rangs:       # effets sonores, groupes ignorés
            continue
        qui = f"os « {animateur.get('name')} », {ou}"
        if animateur.get("quaternion_interpolation") or animateur.get("rotation_global"):
            raise Refus(f"{qui} : rotation globale ou en quaternions non gérée")
        canaux: dict[str, list[Cle]] = {}
        for k in animateur.get("keyframes") or []:
            canaux.setdefault(str(k.get("channel")), []).append(cle_de(k, qui))
        for canal, cles in canaux.items():
            cles.sort(key=lambda c: c.t)
            if canal == "scale":
                if any(abs(v - 1) > 1e-6 for c in cles for v in c.avant + c.apres):
                    raise Refus(f"{qui} : changement de taille animé non géré")
                continue
            if canal not in ("rotation", "position"):
                raise Refus(f"{qui} : canal « {canal} » non géré")
            piste = relever(cles, duree, mode == "boucle", canal)
            if piste:
                pistes[rangs[uuid], canal] = piste
    return Animation(duree, mode, pistes)


def lire_recu(chemin: Path, recette: dict) -> Modele:
    """Lit le JSON et le PNG du mod reçu le 26/12 (une seule fois : l'entrée normale est le .bbmodel)."""
    source = json.loads(chemin.read_text(encoding="utf-8"))
    png = chemin.parent.parent / "textures" / "entity" / f"{chemin.stem}.png"
    if not png.is_file():
        raise Refus(f"{png} introuvable")
    with Image.open(png) as image:
        image = image.convert("RGBA")
    ignorer, brillants = set(recette.get("ignorer", [])), set(recette.get("brillants", []))
    notes, os_, rangs, nouveaux = [], [], {}, {}
    for i, o in enumerate(source["bones"]):
        if o["name"] in ignorer or (o["parent"] >= 0 and o["parent"] not in nouveaux):
            continue
        nouveaux[i] = rangs[o["name"]] = len(os_)
        os1 = Os(o["name"], nouveaux.get(o["parent"], -1), tuple(map(float, o["pivot"])), tuple(map(float, o["rotation"])))
        for c in o["cubes"]:
            cube = Cube(o["name"], tuple(map(float, c["from"])), tuple(map(float, c["to"])),
                        tuple(map(float, c["origin"])), tuple(map(float, c["rot"])), c["glow"] or o["name"] in brillants)
            for cle, (u1, v1, u2, v2) in c["faces"].items():
                cube.faces[NOMS_FACES[cle]] = Face(0, (u1 * image.width, v1 * image.height, u2 * image.width, v2 * image.height))
            os1.cubes.append(cube)
        os_.append(os1)
    animations = {}
    for nom, brute in choisir_animations(recette.get("animations"), source["animations"], notes):
        mode = "boucle" if brute["loop"] else "fige" if nom == "mort" else "une_fois"
        pistes = {}
        for os_nom, canaux in brute["bones"].items():
            for canal, cles in canaux.items():
                piste = relever([Cle(t, (x, y, z), (x, y, z)) for t, x, y, z in cles], brute["length"], brute["loop"], canal)
                if piste and os_nom in rangs:
                    pistes[rangs[os_nom], canal] = piste
        animations[nom] = Animation(float(brute["length"]), mode, pistes)
    return Modele([image], os_, animations, notes)


# ─── Animations ──────────────────────────────────────────────────────────────────────────────────────────────────────

def _spline(p0, p1, p2, p3, t):
    v0, v1 = (p2 - p0) / 2, (p3 - p1) / 2
    return (2 * p1 - 2 * p2 + v0 + v1) * t ** 3 + (-3 * p1 + 3 * p2 - 2 * v0 - v1) * t * t + v0 * t + p1


def _bezier(k: Cle, s: Cle, axe: int, t: float) -> float:
    ecart = s.t - k.t
    x1 = k.t + min(max(k.droite[0][axe], 0), ecart)
    x2 = s.t + max(min(s.gauche[0][axe], 0), -ecart)
    y0, y3 = k.apres[axe], s.avant[axe]
    y1, y2 = y0 + k.droite[1][axe], y3 + s.gauche[1][axe]

    def point(a, b, c, d, u):
        r = 1 - u
        return r ** 3 * a + 3 * r * r * u * b + 3 * r * u * u * c + u ** 3 * d

    bas, haut = 0.0, 1.0
    for _ in range(40):             # le temps augmente toujours le long de la courbe : on coupe en deux
        milieu = (bas + haut) / 2
        if point(k.t, x1, x2, s.t, milieu) < t:
            bas = milieu
        else:
            haut = milieu
    return point(y0, y1, y2, y3, (bas + haut) / 2)


def _entre(cles: list[Cle], i: int, t: float, boucle: bool) -> tuple:
    """Valeur entre la clé i et la suivante, avec les mêmes règles que Blockbench."""
    k, s = cles[i], cles[i + 1]
    part = (t - k.t) / (s.t - k.t)
    if k.courbe == "step":
        return k.apres
    if "catmullrom" in (k.courbe, s.courbe):
        avant = cles[i - 1] if i > 0 else cles[-2] if boucle and len(cles) >= 3 else None
        apres = cles[i + 2] if i + 2 < len(cles) else cles[1] if boucle and len(cles) >= 3 else None
        if k.avant != k.apres:
            avant = None
        if s.avant != s.apres:
            apres = None
        return tuple(_spline(avant.apres[n] if avant else k.apres[n], k.apres[n], s.avant[n],
                             apres.avant[n] if apres else s.avant[n], part) for n in range(3))
    if "bezier" in (k.courbe, s.courbe):
        return tuple(_bezier(k, s, n, t) for n in range(3))
    return tuple(a + (b - a) * part for a, b in zip(k.apres, s.avant))


def relever(cles: list[Cle], duree: float, boucle: bool, canal: str) -> list[tuple]:
    """Clés linéaires équivalentes, entre 0 et la durée, avec les signes du mod."""
    cles = [c for i, c in enumerate(cles) if i + 1 == len(cles) or cles[i + 1].t - c.t > 1e-4]   # deux clés au même instant : la dernière
    if not cles:
        return []
    points: list[tuple] = []        # (t, x, y, z, relevée sur une courbe)
    for i, k in enumerate(cles):
        if k.avant != k.apres and i:
            points.append((k.t - SAUT, *k.avant, False))
        points.append((k.t, *k.apres, False))
        if i + 1 == len(cles):
            break
        s = cles[i + 1]
        if k.courbe == "step":
            if s.t - SAUT > k.t:
                points.append((s.t - SAUT, *k.apres, False))
        elif {k.courbe, s.courbe} & {"catmullrom", "bezier"}:
            n = 1
            while k.t + n * PAS < s.t - SAUT * 2:
                t = k.t + n * PAS
                points.append((t, *_entre(cles, i, t, boucle), True))
                n += 1
    points = couper(points, duree)
    tolerance = 0.05 if canal == "rotation" else 0.01
    points = alleger(points, tolerance, seulement_relevees=True)
    points = alleger(points, 0.001)
    while len(points) > verifier.CLES_MAX:      # trop de clés pour le mod : on arrondit un peu plus
        tolerance *= 1.5
        points = alleger(points, tolerance)
    sens = (-1, -1, 1) if canal == "rotation" else (-1, 1, 1)
    piste = [(p[0], *(v * s for v, s in zip(p[1:4], sens))) for p in points]
    if all(abs(v) < 1e-4 for p in piste for v in p[1:]):
        return []
    return piste


def couper(points: list[tuple], duree: float) -> list[tuple]:
    """Ramène les clés entre 0 et la durée ; celles qui dépassent sont remplacées par la valeur au bord."""
    def en(t):
        rang = bisect.bisect_right([p[0] for p in points], t)
        if rang == 0:
            return points[0][1:4]
        if rang == len(points):
            return points[-1][1:4]
        a, b = points[rang - 1], points[rang]
        part = (t - a[0]) / (b[0] - a[0])
        return tuple(x + (y - x) * part for x, y in zip(a[1:4], b[1:4]))

    dedans = [p for p in points if -1e-6 <= p[0] <= duree + 1e-6]
    if not dedans:
        return [(0.0, *en(0.0), False)]
    if points[0][0] < -1e-6 and (not dedans or dedans[0][0] > 1e-6):
        dedans.insert(0, (0.0, *en(0.0), False))
    if points[-1][0] > duree + 1e-6 and dedans[-1][0] < duree - 1e-6:
        dedans.append((duree, *en(duree), False))
    return [(min(max(p[0], 0.0), duree), *p[1:]) for p in dedans]


def alleger(points: list[tuple], tolerance: float, seulement_relevees: bool = False) -> list[tuple]:
    """Retire les clés que la ligne droite entre leurs voisines redonne, à la tolérance près."""
    garde, i = [points[0]], 0
    while i < len(points) - 1:
        j = i + 1
        while j + 1 < len(points) and not (seulement_relevees and not points[j][4]) \
                and _sur_la_ligne(points, i, j + 1, tolerance):
            j += 1
        garde.append(points[j])
        i = j
    # avant la première clé et après la dernière, la valeur tient déjà toute seule
    while len(garde) > 1 and garde[-1][1:4] == garde[-2][1:4]:
        garde.pop()
    while len(garde) > 1 and garde[0][1:4] == garde[1][1:4]:
        garde.pop(0)
    return garde


def _sur_la_ligne(points, i, j, tolerance) -> bool:
    a, b = points[i], points[j]
    for p in points[i + 1:j]:
        part = (p[0] - a[0]) / (b[0] - a[0])
        if any(abs(p[n] - (a[n] + (b[n] - a[n]) * part)) > tolerance for n in (1, 2, 3)):
            return False
    return True


# ─── Allègement ──────────────────────────────────────────────────────────────────────────────────────────────────────

def zone_pixels(image: Image.Image, uv) -> tuple[int, int, int, int]:
    """Pixels touchés par une face ; au moins un, même pour une image d'épaisseur nulle."""
    zone = []
    for a, b, taille in ((uv[0], uv[2], image.width), (uv[1], uv[3], image.height)):
        petit = min(math.floor(min(a, b) + 1e-4), taille - 1)
        zone.append((petit, max(petit + 1, min(taille, math.ceil(max(a, b) - 1e-4)))))
    return zone[0][0], zone[1][0], zone[0][1], zone[1][1]


def nettoyer_images(modele: Modele) -> None:
    """Chaque pixel devient plein ou vide : c'est déjà ce que le jeu affiche, et aucun shader n'y lit autre chose."""
    for n, image in enumerate(modele.images):
        alpha = image.getchannel("A")
        if any(nombre and ALPHA_VISIBLE <= a < 255 for a, nombre in enumerate(alpha.histogram())):
            modele.notes.append("pixels à moitié transparents : le jeu les affiche pleins, comme ici")
        plein = alpha.point(lambda a: 255 if a >= ALPHA_VISIBLE else 0)
        propre = Image.new("RGBA", image.size)
        propre.paste(Image.merge("RGBA", (*image.convert("RGB").split(), plein)), (0, 0), plein)
        modele.images[n] = propre


def retirer_faces(modele: Modele, loin_max: int) -> dict[str, int]:
    """Retire les faces que personne ne peut voir et marque les cubes de la version simple."""
    retirees = {"vides": 0, "cachées": 0}
    opaques: set[int] = set()       # cubes pleins (id Python), sans aucun trou
    for os1 in modele.os:
        for cube in os1.cubes:
            taille = moins(cube.a, cube.de)
            pleines = 0
            for nom, face in list(cube.faces.items()):
                axe = FACES[nom][0]
                image = modele.images[face.image]
                bas, haut = image.crop(zone_pixels(image, face.uv)).getchannel("A").getextrema()
                if haut == 0 or min(taille[n] for n in range(3) if n != axe) < 1e-4:
                    del cube.faces[nom]
                    retirees["vides"] += 1
                pleines += bas == 255
            if pleines == 6 and min(taille) > 1e-3:
                opaques.add(id(cube))

    for cube in choisir_loin(modele, loin_max):
        cube.loin = True

    for os1 in modele.os:
        solides = [(c, None if not any(c.rotation) else rotation_zyx(c.rotation)) for c in os1.cubes if id(c) in opaques]
        a_retirer = []
        for cube in os1.cubes:
            # de loin, les petits cubes ne sont pas là : ils ne peuvent pas servir de cache à un gros
            caches = [s for s in solides if s[0] is not cube and (s[0].loin or not cube.loin)]
            a_retirer += [(cube, nom) for nom in cube.faces if cachee(cube, nom, caches)]
        for cube, nom in a_retirer:
            del cube.faces[nom]
            retirees["cachées"] += 1
        os1.cubes = [c for c in os1.cubes if c.faces]
    return retirees


def choisir_loin(modele: Modele, loin_max: int) -> list[Cube]:
    """Cubes de la version simple : ceux qui redonnent le mieux la silhouette, vue de côté, de face et de dessus.

    Prendre seulement les plus gros laisserait l'animal sans pattes. À chaque tour, on ajoute le cube qui remplit le plus
    de vide dans la silhouette de son os (pour que chaque patte compte) et dans celle de l'animal entier, et on s'arrête
    quand il n'apporte presque plus rien : la version simple reste la plus légère possible.
    """
    cubes = []
    for i, (o, (m, p)) in enumerate(zip(modele.os, poser(modele, None, 0.0, None, (0, 0)))):
        cubes += [(c, i, [plus(p, tourner(m, moins(coin, o.pivot))) for coin in coins_poses(c)]) for c in o.cubes if c.faces]
    if not cubes:
        return []
    bas = [min(p[n] for _, _, points in cubes for p in points) for n in range(3)]
    haut = [max(p[n] for _, _, points in cubes for p in points) for n in range(3)]
    pas = max(h - b for b, h in zip(bas, haut)) / 96 or 1.0
    vues = ((0, 1, 2), (2, 1, 2), (0, 2, 1))        # axes à plat, puis poids : la vue de dessus compte moins
    ombres = [[ombre([(p[u], p[v]) for p in points], bas[u], bas[v], pas) for u, v, _ in vues] for _, _, points in cubes]
    animal = len(modele.os)                         # dernière ligne des tableaux : l'animal entier
    couvert = [[0, 0, 0] for _ in range(animal + 1)]
    entier = [[0, 0, 0] for _ in range(animal + 1)]
    for (_, i, _), masques in zip(cubes, ombres):
        for ou in (i, animal):
            entier[ou] = [e | m for e, m in zip(entier[ou], masques)]

    def cases(masques) -> int:
        return sum(m.bit_count() * vue[2] for m, vue in zip(masques, vues))

    def apport(n: int) -> int:
        return sum(cases(m & ~c for m, c in zip(ombres[n], couvert[ou])) for ou in (cubes[n][1], animal))

    seuil = sum(map(cases, entier)) * 0.003
    choisis: list[int] = []
    while len(choisis) < min(loin_max, len(cubes)):
        n = max((n for n in range(len(cubes)) if n not in choisis), key=apport)     # à égalité, l'ordre du modèle
        if choisis and apport(n) < seuil:
            break
        choisis.append(n)
        for ou in (cubes[n][1], animal):
            couvert[ou] = [c | m for c, m in zip(couvert[ou], ombres[n])]
    return [cubes[n][0] for n in choisis]


def ombre(points: list[tuple], x0: float, y0: float, pas: float) -> int:
    """Cases d'une grille de 97 de côté couvertes par l'ombre d'un cube : un bit par case."""
    points = sorted(set(points))
    enveloppe: list[tuple] = []
    for sens in (points, points[::-1]):         # contour qui entoure les points
        bord: list[tuple] = []
        for p in sens:
            while len(bord) > 1 and (bord[-1][0] - bord[-2][0]) * (p[1] - bord[-2][1]) \
                    - (bord[-1][1] - bord[-2][1]) * (p[0] - bord[-2][0]) <= 0:
                bord.pop()
            bord.append(p)
        enveloppe += bord[:-1]
    bits = 0
    for ligne in range(97):
        y = y0 + (ligne + 0.5) * pas
        xs = [a[0] + (y - a[1]) * (b[0] - a[0]) / (b[1] - a[1])
              for a, b in zip(enveloppe, enveloppe[1:] + enveloppe[:1]) if (a[1] <= y) != (b[1] <= y)]
        if xs:
            debut, fin = math.ceil((min(xs) - x0) / pas - 0.5), math.floor((max(xs) - x0) / pas - 0.5)
            if fin >= debut:
                bits |= ((1 << (fin - debut + 1)) - 1) << (ligne * 97 + debut)
    return bits


def cachee(cube: Cube, nom: str, solides: list) -> bool:
    """Vrai si toute la face est dans un autre cube plein, ou dans plusieurs cubes droits collés."""
    axe, sens, coins = FACES[nom]
    m = rotation_zyx(cube.rotation)
    normale = tourner(m, tuple(sens * 2e-3 if n == axe else 0.0 for n in range(3)))
    points = []
    for coin in coins:
        p = tuple(cube.a[n] if coin[n] else cube.de[n] for n in range(3))
        p = plus(cube.origine, tourner(m, moins(p, cube.origine)))
        points += [p, plus(p, normale)]         # le deuxième point : juste devant la face

    droits = []
    for solide, tour in solides:
        dedans = points if tour is None else [plus(solide.origine, tourner_inverse(tour, moins(p, solide.origine))) for p in points]
        if all(solide.de[n] - 1e-4 <= p[n] <= solide.a[n] + 1e-4 for p in dedans for n in range(3)):
            return True
        if tour is None and not any(cube.rotation) \
                and all(solide.de[axe] - 1e-4 <= p[axe] <= solide.a[axe] + 1e-4 for p in points):
            droits.append(solide)
    if len(droits) < 2:
        return False
    # plusieurs cubes droits devant : la face est découpée le long de leurs bords, chaque morceau doit être couvert
    u, v = (n for n in range(3) if n != axe)

    def bords(n):
        return sorted({cube.de[n], cube.a[n], *(x for s in droits for x in (s.de[n], s.a[n]) if cube.de[n] < x < cube.a[n])})

    for u1, u2 in zip(bords(u), bords(u)[1:]):
        for v1, v2 in zip(bords(v), bords(v)[1:]):
            if not any(s.de[u] - 1e-4 <= u1 and u2 <= s.a[u] + 1e-4 and s.de[v] - 1e-4 <= v1 and v2 <= s.a[v] + 1e-4 for s in droits):
                return False
    return True


# ─── Texture ─────────────────────────────────────────────────────────────────────────────────────────────────────────

def refaire_texture(modele: Modele) -> Image.Image:
    """Ne garde que les pixels utilisés, une seule fois chacun, dans la plus petite texture qui suffit."""
    faces = [f for os1 in modele.os for c in os1.cubes for f in c.faces.values()]
    tuiles: list[Image.Image] = []
    rangs: dict[tuple, int] = {}

    def ranger_tuile(image: Image.Image) -> tuple[int, bool, bool]:
        """Rend le numéro de la tuile, et si elle est retournée par rapport à celle déjà rangée."""
        formes = []
        for h in (False, True):
            for v in (False, True):
                forme = image.transpose(Image.Transpose.FLIP_LEFT_RIGHT) if h else image
                forme = forme.transpose(Image.Transpose.FLIP_TOP_BOTTOM) if v else forme
                formes.append((forme.tobytes(), h, v, forme))
        octets, h, v, forme = min(formes, key=lambda f: f[:3])
        rang = rangs.setdefault((image.size, octets), len(tuiles))
        if rang == len(tuiles):
            tuiles.append(forme)
        return rang, h, v

    regions: dict[int, list[list]] = {}     # image -> [zone, faces], pour les faces qui ne sont pas unies
    for face in faces:
        image = modele.images[face.image]
        zone = zone_pixels(image, face.uv)
        morceau = image.crop(zone)
        if all(bas == haut for bas, haut in morceau.getextrema()):
            face.tuile, _, _ = ranger_tuile(morceau.crop((0, 0, 1, 1)))
            face.uv_tuile = (0, 0, 1, 1)
            continue
        for region in regions.setdefault(face.image, []):
            if region[0] == zone:
                region[1].append(face)
                break
        else:
            regions[face.image].append([zone, [face]])

    for n, liste in regions.items():
        reunir(liste)
        for zone, membres in liste:
            rang, h, v = ranger_tuile(modele.images[n].crop(zone))
            largeur, hauteur = zone[2] - zone[0], zone[3] - zone[1]
            for face in membres:
                u1, v1, u2, v2 = (face.uv[0] - zone[0], face.uv[1] - zone[1], face.uv[2] - zone[0], face.uv[3] - zone[1])
                if h:
                    u1, u2 = largeur - u1, largeur - u2
                if v:
                    v1, v2 = hauteur - v1, hauteur - v2
                face.tuile, face.uv_tuile = rang, (u1, v1, u2, v2)

    tailles = [t.size for t in tuiles]
    puissances = [2 ** n for n in range(4, 10)]
    for cotes in sorted(((x, y) for x in puissances for y in puissances), key=lambda c: (c[0] * c[1], max(c), -c[0])):
        places = ranger(tailles, *cotes, 1)     # un pixel de bord recopié autour de chaque image, si la place le permet
        marge = 1
        if places is None:
            places, marge = ranger(tailles, *cotes, 0), 0
        if places is not None:
            break
    else:
        raise Refus(f"textures trop grandes : elles ne tiennent pas dans {verifier.TEXTURE_MAX} × {verifier.TEXTURE_MAX}")

    texture = Image.new("RGBA", cotes)
    for tuile, (x, y) in zip(tuiles, places):
        if marge:
            for dx in (-1, 1, 0):
                for dy in (-1, 1, 0):
                    texture.paste(tuile, (x + dx, y + dy))
            # les bords d'abord décalés, puis l'image exacte par-dessus : seul le pourtour garde la copie
        texture.paste(tuile, (x, y))
    for face in faces:
        x, y = places[face.tuile]
        face.uv_tuile = tuple(p + (x, y)[n % 2] for n, p in enumerate(face.uv_tuile))
    return texture


def reunir(regions: list[list]) -> None:
    """Réunit les zones qui se recouvrent, tant que cela ne prend pas plus de place."""
    i = 0
    while i < len(regions):
        a = regions[i][0]
        for j in range(i + 1, len(regions)):
            b = regions[j][0]
            c = (min(a[0], b[0]), min(a[1], b[1]), max(a[2], b[2]), max(a[3], b[3]))
            if (c[2] - c[0]) * (c[3] - c[1]) <= (a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - 1:
                regions[i] = [c, regions[i][1] + regions[j][1]]
                del regions[j]
                i = -1      # la zone a grandi : tout reprendre
                break
        i += 1


def ranger(tailles: list[tuple[int, int]], largeur: int, hauteur: int, marge: int) -> list[tuple[int, int]] | None:
    """Place des rectangles sans les tourner (rectangles libres maximaux). None si la place manque."""
    if sum((w + 2 * marge) * (h + 2 * marge) for w, h in tailles) > largeur * hauteur:
        return None
    libres = [(0, 0, largeur, hauteur)]
    places: list = [None] * len(tailles)
    for n in sorted(range(len(tailles)), key=lambda k: (-max(tailles[k]), -min(tailles[k]), k)):
        w, h = tailles[n][0] + 2 * marge, tailles[n][1] + 2 * marge
        candidats = [(min(x2 - x1 - w, y2 - y1 - h), max(x2 - x1 - w, y2 - y1 - h), y1, x1)
                     for x1, y1, x2, y2 in libres if w <= x2 - x1 and h <= y2 - y1]
        if not candidats:
            return None
        _, _, y, x = min(candidats)
        places[n] = (x + marge, y + marge)
        suite = []
        for x1, y1, x2, y2 in libres:
            if x >= x2 or x + w <= x1 or y >= y2 or y + h <= y1:
                suite.append((x1, y1, x2, y2))
                continue
            if x > x1:
                suite.append((x1, y1, x, y2))
            if x + w < x2:
                suite.append((x + w, y1, x2, y2))
            if y > y1:
                suite.append((x1, y1, x2, y))
            if y + h < y2:
                suite.append((x1, y + h, x2, y2))
        suite = sorted(set(suite))
        libres = [r for r in suite
                  if not any(o != r and o[0] <= r[0] and o[1] <= r[1] and o[2] >= r[2] and o[3] >= r[3] for o in suite)]
    return places


# ─── Mesure et écriture ──────────────────────────────────────────────────────────────────────────────────────────────

def retirer_os_vides(modele: Modele) -> None:
    """Un os sans cube, et dont aucun enfant n'a de cube, ne sert à rien."""
    utiles = [bool(o.cubes) for o in modele.os]
    for i in range(len(modele.os) - 1, -1, -1):
        if utiles[i] and modele.os[i].parent >= 0:
            utiles[modele.os[i].parent] = True
    nouveaux, gardes = {-1: -1}, []
    for i, o in enumerate(modele.os):
        if utiles[i]:
            nouveaux[i] = len(gardes)
            o.parent = nouveaux[o.parent]
            gardes.append(o)
    modele.os = gardes
    for a in modele.animations.values():
        a.pistes = {(nouveaux[i], canal): p for (i, canal), p in a.pistes.items() if i in nouveaux}


def valeur_a(piste: list[tuple] | None, t: float) -> tuple:
    if not piste:
        return ZERO
    if t <= piste[0][0]:
        return piste[0][1:]
    for a, b in zip(piste, piste[1:]):
        if t < b[0]:
            part = (t - a[0]) / (b[0] - a[0])
            return tuple(x + (y - x) * part for x, y in zip(a[1:], b[1:]))
    return piste[-1][1:]


def poser(modele: Modele, animation: Animation | None, t: float, regard: int | None, regarde: tuple) -> list[tuple]:
    """Matrice et position de chaque os, avec les formules du §2.2 du contrat."""
    poses: list[tuple] = []
    for i, o in enumerate(modele.os):
        bouge = valeur_a(animation.pistes.get((i, "position")), t) if animation else ZERO
        tourne = valeur_a(animation.pistes.get((i, "rotation")), t) if animation else ZERO
        angles = plus(o.rotation, tourne)
        if i == regard:
            angles = plus(angles, (*regarde, 0))
        m, p = rotation_zyx(angles), plus(o.pivot, bouge)
        if o.parent >= 0:
            pm, pp = poses[o.parent]
            m, p = multiplier(pm, m), plus(pp, tourner(pm, moins(p, modele.os[o.parent].pivot)))
        poses.append((m, p))
    return poses


def mesurer(modele: Modele, echelle: float, regard: int | None) -> list[float]:
    """Boîte en blocs qui contient le modèle dans toutes ses animations, quel que soit le regard."""
    sommets = [[moins(p, o.pivot) for c in o.cubes for p in coins_poses(c)] for o in modele.os]
    extremes = [0.0, 0.0, 0.0]
    instants: list[tuple[Animation | None, float]] = [(None, 0.0)]
    for a in modele.animations.values():
        n = max(1, math.ceil(a.duree / PAS))
        instants += [(a, a.duree * i / n) for i in range(n + 1)]
    regards = [(0, 0)]
    if regard is not None:
        regards += [(x, y) for x in (-REGARD_TANGAGE, REGARD_TANGAGE) for y in (-REGARD_LACET, REGARD_LACET)]
    for animation, t in instants:
        for tangage, lacet in regards:
            for i, (m, p) in enumerate(poser(modele, animation, t, regard, (tangage, lacet))):
                for s in sommets[i]:
                    x, y, z = plus(p, tourner(m, s))
                    extremes[0] = max(extremes[0], abs(x))
                    extremes[1] = max(extremes[1], y)
                    extremes[2] = max(extremes[2], abs(z))
    x, y, z = (e * echelle / 16 for e in extremes)
    # arrondi au-dessus : la boîte ne coupe jamais le modèle
    return [min(max(math.ceil(v * 100) / 100, verifier.BOITE_MIN), verifier.BOITE_MAX) for v in (2 * x, y, 2 * z)]


def nombre(x: float, decimales: int = 4):
    r = round(x, decimales)
    return int(r) if r == int(r) else r


def en_json(modele: Modele, ident: str, texture: Image.Image, echelle: float, boite: list[float], regard: int | None) -> dict:
    def tuple_json(p):
        return [nombre(v) for v in p]

    os_ = []
    for o in modele.os:
        cubes = []
        for c in o.cubes:
            cube: dict = {"de": tuple_json(c.de), "a": tuple_json(c.a)}
            if any(nombre(v) for v in c.rotation):
                cube["origine"], cube["rotation"] = tuple_json(c.origine), tuple_json(c.rotation)
            if c.brillant:
                cube["brillant"] = True
            if c.loin:
                cube["loin"] = True
            cube["faces"] = {nom: tuple_json(c.faces[nom].uv_tuile) for nom in FACES if nom in c.faces}
            cubes.append(cube)
        os_.append({"nom": o.nom, "parent": o.parent, "pivot": tuple_json(o.pivot), "rotation": tuple_json(o.rotation),
                    "cubes": cubes})
    animations = {}
    for nom in verifier.ANIMATIONS:
        if nom not in modele.animations:
            continue
        a = modele.animations[nom]
        pistes = []
        for (i, canal), piste in sorted(a.pistes.items()):
            cles = []
            for cle in piste:
                cle = tuple_json(cle)
                if cles and cle[0] <= cles[-1][0]:
                    cles.pop()
                cles.append(cle)
            pistes.append({"os": i, "canal": canal, "cles": cles})
        animations[nom] = {"duree": nombre(a.duree), "mode": a.mode, "pistes": pistes}
    return {"format": "reborn-creature", "version": 1, "id": ident, "texture": list(texture.size),
            "echelle": nombre(echelle), "boite": boite, "regard": regard, "os": os_, "animations": animations}


# ─── Conversion complète ─────────────────────────────────────────────────────────────────────────────────────────────

CLES_RECETTE = {"centre", "echelle", "regard", "ignorer", "brillants", "loin_max", "animations"}


def lire_recette(chemin: Path | None) -> dict:
    if chemin is None:
        return {}
    recette = json.loads(chemin.read_text(encoding="utf-8-sig"))
    inconnues = set(recette) - CLES_RECETTE
    if inconnues:
        raise Refus(f"recette : réglage inconnu {', '.join(sorted(inconnues))} (connus : {', '.join(sorted(CLES_RECETTE))})")
    return recette


def convertir(entree: Path, ident: str, recette: dict, recu: bool = False) -> tuple[str, Image.Image, dict, list[str]]:
    """Rend le texte du JSON, la texture, le bilan et les remarques. N'écrit rien."""
    if not verifier.ID.fullmatch(ident):
        raise Refus(f"id « {ident} » : minuscules, chiffres et _ seulement, une lettre d'abord, 32 au plus")
    modele = lire_recu(entree, recette) if recu else lire_bbmodel(entree, recette)
    if not modele.os:
        raise Refus("aucun os : le modèle est vide")
    trouves = {o.nom for o in modele.os} | {c.nom for o in modele.os for c in o.cubes}
    for nom in recette.get("brillants", []):
        if nom not in trouves:
            raise Refus(f"recette : « {nom} » (brillants) n'existe pas dans le modèle")
    for o in modele.os:
        if o.nom == "hitbox":
            modele.notes.append("un groupe « hitbox » sera dessiné : ajoute-le à « ignorer » dans la recette")

    centre = trois(recette.get("centre"), "recette, centre")
    for o in modele.os:
        o.pivot = moins(o.pivot, centre)
        for c in o.cubes:
            c.de, c.a, c.origine = moins(c.de, centre), moins(c.a, centre), moins(c.origine, centre)
    avant = (sum(len(o.cubes) for o in modele.os), sum(len(c.faces) for o in modele.os for c in o.cubes),
             modele.images[0].size if modele.images else (0, 0))

    nettoyer_images(modele)
    loin_max = int(recette.get("loin_max", verifier.CONSEILS["loin"]))
    if not 0 <= loin_max <= verifier.LOIN_MAX:
        raise Refus(f"recette : loin_max {loin_max}, {verifier.LOIN_MAX} au plus")
    retirees = retirer_faces(modele, loin_max)
    retirer_os_vides(modele)
    if not modele.os:
        raise Refus("aucune face visible : le modèle est vide")

    regard = None
    if recette.get("regard") is not None:
        rangs = [i for i, o in enumerate(modele.os) if o.nom == recette["regard"]]
        if len(rangs) != 1:
            raise Refus(f"recette : regard « {recette['regard']} », {len(rangs)} os de ce nom avec des cubes, il en faut un")
        regard = rangs[0]
    echelle = valeur(recette.get("echelle", 1), "recette, echelle")
    texture = refaire_texture(modele)
    objet = en_json(modele, ident, texture, echelle, mesurer(modele, echelle, regard), regard)
    texte = json.dumps(objet, ensure_ascii=False, separators=(",", ":"), allow_nan=False) + "\n"
    bilan = verifier.controler(json.loads(texte), ident, texture.size, len(texte.encode("utf-8")))
    modele.notes.append(f"avant : {avant[0]} cubes, {avant[1]} faces, texture {avant[2][0]} × {avant[2][1]} ; retiré : "
                        f"{retirees['vides']} faces vides, {retirees['cachées']} faces cachées")
    return texte, texture, bilan, list(dict.fromkeys(modele.notes))


def dans_un_depot(dossier: Path) -> bool:
    dossier = dossier.resolve()
    return any((d / ".git").exists() for d in (dossier, *dossier.parents))


def main(arguments: list[str] | None = None) -> int:
    analyseur = argparse.ArgumentParser(description="Convertit un modèle Blockbench en créature du mod reborn-hud.")
    analyseur.add_argument("entree", type=Path, help="le .bbmodel (ou, avec --recu, le JSON du mod reçu)")
    analyseur.add_argument("--id", required=True, help="nom de l'espèce : minuscules, chiffres et _")
    analyseur.add_argument("--recette", type=Path, help="réglages que Blockbench ne connaît pas (voir README.md)")
    analyseur.add_argument("--sortie", type=Path, required=True, help="dossier du pack, hors du dépôt")
    analyseur.add_argument("--recu", action="store_true", help="l'entrée est le JSON du mod reçu le 26/12")
    analyseur.add_argument("--exemple", action="store_true", help="permet d'écrire dans le dépôt (notre exemple seulement)")
    options = analyseur.parse_args(arguments)
    if dans_un_depot(options.sortie) and not options.exemple:
        print("Refusé : la sortie est dans un dépôt Git. Le dépôt est public, les modèles n'y entrent pas.", file=sys.stderr)
        return 2
    try:
        texte, texture, bilan, notes = convertir(options.entree, options.id, lire_recette(options.recette), options.recu)
    except Refus as erreur:
        print(f"Conversion arrêtée : {erreur}", file=sys.stderr)
        return 1
    except OSError as erreur:
        print(f"Conversion arrêtée : fichier illisible ({erreur})", file=sys.stderr)
        return 1
    base = options.sortie / "assets" / "reborn"
    (base / "creatures").mkdir(parents=True, exist_ok=True)
    (base / "textures" / "creature").mkdir(parents=True, exist_ok=True)
    (base / "creatures" / f"{options.id}.json").write_text(texte, encoding="utf-8", newline="\n")
    texture.save(base / "textures" / "creature" / f"{options.id}.png", optimize=True)
    print(f"Créature {options.id} : {verifier.resume(bilan)}")
    for note in notes:
        print(f"  {note}")
    for ligne in verifier.avertissements(bilan):
        print(f"  à alléger : {ligne}")
    print(f"Écrit dans {base}")
    return 0


if __name__ == "__main__":
    for flux in (sys.stdout, sys.stderr):
        flux.reconfigure(encoding="utf-8")
    sys.exit(main())

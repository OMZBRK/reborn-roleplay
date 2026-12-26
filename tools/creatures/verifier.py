"""Contrôle une créature convertie (JSON + PNG) avec les mêmes bornes que le mod reborn-hud, et dit son poids.

    python tools/creatures/verifier.py <dossier>/assets/reborn/creatures/sanglier.json

Le PNG est cherché à sa place dans le pack : ../textures/creature/<id>.png. Les bornes sont celles du §2.3 de
docs/technique/CREATURES.md ; le mod les applique dans fr.reborn.hud.creature.CreatureLecteur. Si l'une change, les
trois changent ensemble.
"""
from __future__ import annotations

import argparse
import json
import math
import re
import sys
from pathlib import Path

try:
    from PIL import Image
except ImportError:  # pragma: no cover - message clair plutôt qu'une pile d'erreurs
    sys.exit("Il manque Pillow : pip install pillow")

OCTETS_MAX = 256 * 1024
TEXTURE_MIN, TEXTURE_MAX = 16, 512
OS_MAX, CUBES_MAX, FACES_MAX, LOIN_MAX = 48, 160, 900, 32
ANIMATIONS_MAX, CLES_MAX = 16, 64
DUREE_MIN, DUREE_MAX = 0.05, 20.0
COORD_MAX, ROTATION_MAX = 128.0, 1080.0
ECHELLE_MIN, ECHELLE_MAX = 0.1, 4.0
BOITE_MIN, BOITE_MAX = 0.1, 8.0

# Valeurs conseillées : au-delà, un avertissement, pas un refus.
CONSEILS = {"octets": 60 * 1024, "texture": 256, "os": 16, "cubes": 60, "faces": 250, "loin": 24}

ID = re.compile(r"[a-z][a-z0-9_]{0,31}")
FACES = ("nord", "sud", "est", "ouest", "haut", "bas")
MODES = ("boucle", "une_fois", "fige")
CANAUX = ("rotation", "position")
ANIMATIONS = ("repos", "marche", "course", "avertissement", "attaque", "preparation", "charge", "bond", "etourdi", "mort")


class Refus(Exception):
    """La créature sort des bornes : le mod la refuserait."""


def _nombre(valeur, ou: str, mini: float = -math.inf, maxi: float = math.inf) -> float:
    if isinstance(valeur, bool) or not isinstance(valeur, (int, float)) or not math.isfinite(valeur):
        raise Refus(f"{ou} : nombre attendu")
    if not mini <= valeur <= maxi:
        raise Refus(f"{ou} : {valeur:g}, il faut entre {mini:g} et {maxi:g}")
    return float(valeur)


def _entier(valeur, ou: str) -> int:
    nombre = _nombre(valeur, ou)
    if nombre != int(nombre):
        raise Refus(f"{ou} : nombre entier attendu")
    return int(nombre)


def _liste(valeur, ou: str, taille: int | None = None) -> list:
    if not isinstance(valeur, list) or (taille is not None and len(valeur) != taille):
        raise Refus(f"{ou} : liste{'' if taille is None else f' de {taille} valeurs'} attendue")
    return valeur


def _objet(valeur, ou: str) -> dict:
    if not isinstance(valeur, dict):
        raise Refus(f"{ou} : objet attendu")
    return valeur


def _trois(valeur, ou: str, borne: float) -> list[float]:
    return [_nombre(v, ou, -borne, borne) for v in _liste(valeur, ou, 3)]


def _booleen(objet: dict, champ: str, ou: str) -> bool:
    valeur = objet.get(champ, False)
    if not isinstance(valeur, bool):
        raise Refus(f"{ou}, {champ} : vrai ou faux attendu")
    return valeur


def controler(modele, nom: str, taille_png: tuple[int, int] | None, octets: int) -> dict:
    """Lève Refus au premier défaut ; sinon rend les compteurs du modèle."""
    if octets > OCTETS_MAX:
        raise Refus(f"fichier de {octets // 1024} Ko, {OCTETS_MAX // 1024} au plus")
    modele = _objet(modele, "fichier")
    if modele.get("format") != "reborn-creature":
        raise Refus("ce n'est pas un modèle « reborn-creature »")
    if _nombre(modele.get("version"), "version") != 1:
        raise Refus(f"version {modele.get('version')}, seule la 1 est connue")
    if not ID.fullmatch(nom):
        raise Refus(f"nom de fichier « {nom} » : minuscules, chiffres et _ seulement, 32 au plus")
    if modele.get("id") != nom:
        raise Refus(f"id « {modele.get('id')} », mais le fichier s'appelle « {nom} »")

    largeur, hauteur = (_entier(v, "texture") for v in _liste(modele.get("texture"), "texture", 2))
    for cote in (largeur, hauteur):
        if not TEXTURE_MIN <= cote <= TEXTURE_MAX or cote & (cote - 1):
            raise Refus(f"texture {largeur} × {hauteur} : puissances de deux, de {TEXTURE_MIN} à {TEXTURE_MAX}")
    if taille_png is None:
        raise Refus("texture PNG absente")
    if tuple(taille_png) != (largeur, hauteur):
        raise Refus(f"PNG de {taille_png[0]} × {taille_png[1]}, {largeur} × {hauteur} annoncés")

    _nombre(modele.get("echelle"), "echelle", ECHELLE_MIN, ECHELLE_MAX)
    for cote in _liste(modele.get("boite"), "boite", 3):
        _nombre(cote, "boite", BOITE_MIN, BOITE_MAX)

    os_ = _liste(modele.get("os"), "os")
    if not os_:
        raise Refus("aucun os")
    if len(os_) > OS_MAX:
        raise Refus(f"{len(os_)} os, {OS_MAX} au plus")
    cubes = faces = loin = faces_loin = 0
    for i, os1 in enumerate(os_):
        os1 = _objet(os1, f"os {i}")
        if not isinstance(os1.get("nom"), str):
            raise Refus(f"os {i} : nom manquant")
        ou = f"os « {os1['nom']} »"
        parent = _entier(os1.get("parent"), f"{ou}, parent")
        if not -1 <= parent < i:
            raise Refus(f"{ou} : parent {parent}, il doit venir avant lui")
        _trois(os1.get("pivot"), f"{ou}, pivot", COORD_MAX)
        _trois(os1.get("rotation"), f"{ou}, rotation", ROTATION_MAX)
        for cube in _liste(os1.get("cubes"), f"{ou}, cubes"):
            cube = _objet(cube, f"{ou}, cube")
            cubes += 1
            de = _trois(cube.get("de"), f"{ou}, cube", COORD_MAX)
            a = _trois(cube.get("a"), f"{ou}, cube", COORD_MAX)
            if any(p > q for p, q in zip(de, a)):
                raise Refus(f"{ou} : cube à l'envers (« de » plus grand que « a »)")
            if ("origine" in cube) != ("rotation" in cube):
                raise Refus(f"{ou} : « origine » et « rotation » vont ensemble")
            if "origine" in cube:
                _trois(cube["origine"], f"{ou}, origine", COORD_MAX)
                _trois(cube["rotation"], f"{ou}, rotation de cube", ROTATION_MAX)
            _booleen(cube, "brillant", ou)
            est_loin = _booleen(cube, "loin", ou)
            uvs = _objet(cube.get("faces"), f"{ou}, faces")
            for face, uv in uvs.items():
                if face not in FACES:
                    raise Refus(f"{ou} : face « {face} » inconnue")
                u1, v1, u2, v2 = (_nombre(v, f"{ou}, face {face}") for v in _liste(uv, f"{ou}, face {face}", 4))
                if min(u1, u2) < 0 or min(v1, v2) < 0 or max(u1, u2) > largeur or max(v1, v2) > hauteur:
                    raise Refus(f"{ou} : face {face} hors de la texture")
            faces += len(uvs)
            loin += est_loin
            faces_loin += len(uvs) if est_loin else 0
    if cubes > CUBES_MAX:
        raise Refus(f"{cubes} cubes, {CUBES_MAX} au plus")
    if faces > FACES_MAX:
        raise Refus(f"{faces} faces, {FACES_MAX} au plus")
    if not faces:
        raise Refus("aucune face")
    if loin > LOIN_MAX:
        raise Refus(f"{loin} cubes dans la version simple, {LOIN_MAX} au plus")

    if modele.get("regard") is not None and not 0 <= _entier(modele["regard"], "regard") < len(os_):
        raise Refus(f"regard : os {modele['regard']} inconnu")

    animations = _objet(modele.get("animations", {}), "animations")
    if len(animations) > ANIMATIONS_MAX:
        raise Refus(f"{len(animations)} animations, {ANIMATIONS_MAX} au plus")
    for nom_anim, anim in animations.items():
        if nom_anim not in ANIMATIONS:
            continue  # nom inconnu : ignorée par le mod, donc pas contrôlée
        ou = f"animation « {nom_anim} »"
        anim = _objet(anim, ou)
        duree = _nombre(anim.get("duree"), f"{ou}, duree", DUREE_MIN, DUREE_MAX)
        if anim.get("mode") not in MODES:
            raise Refus(f"{ou} : mode « {anim.get('mode')} » inconnu")
        for piste in _liste(anim.get("pistes"), f"{ou}, pistes"):
            piste = _objet(piste, f"{ou}, piste")
            if not 0 <= _entier(piste.get("os"), f"{ou}, os") < len(os_):
                raise Refus(f"{ou} : os {piste['os']} inconnu")
            if piste.get("canal") not in CANAUX:
                raise Refus(f"{ou} : canal « {piste.get('canal')} » inconnu")
            borne = ROTATION_MAX if piste["canal"] == "rotation" else COORD_MAX
            cles = _liste(piste.get("cles"), f"{ou}, clés")
            if not cles or len(cles) > CLES_MAX:
                raise Refus(f"{ou} : {len(cles)} clés dans une piste, de 1 à {CLES_MAX}")
            avant = -1.0
            for cle in cles:
                t, *valeurs = _liste(cle, f"{ou}, clé", 4)
                _nombre(t, f"{ou}, temps d'une clé", 0, duree)
                if t <= avant:
                    raise Refus(f"{ou} : les temps des clés doivent augmenter")
                avant = t
                for valeur in valeurs:
                    _nombre(valeur, f"{ou}, clé", -borne, borne)

    return {
        "octets": octets, "texture": [largeur, hauteur], "os": len(os_), "cubes": cubes, "faces": faces,
        "sommets": faces * 4, "loin": loin, "sommets_loin": (faces_loin or faces) * 4,
        "animations": [n for n in animations if n in ANIMATIONS],
    }


def avertissements(bilan: dict) -> list[str]:
    """Une ligne par valeur conseillée dépassée : la créature marche, mais pèse sur un petit PC."""
    lignes = []
    if bilan["octets"] > CONSEILS["octets"]:
        lignes.append(f"fichier de {bilan['octets'] / 1024:.0f} Ko, {CONSEILS['octets'] // 1024} conseillés")
    if max(bilan["texture"]) > CONSEILS["texture"]:
        lignes.append(f"texture de {bilan['texture'][0]} × {bilan['texture'][1]}, "
                      f"{CONSEILS['texture']} × {CONSEILS['texture']} conseillés au plus")
    for champ, mot in (("os", "os"), ("cubes", "cubes"), ("faces", "faces"), ("loin", "cubes dans la version simple")):
        if bilan[champ] > CONSEILS[champ]:
            lignes.append(f"{bilan[champ]} {mot}, {CONSEILS[champ]} conseillés")
    if not bilan["loin"]:
        lignes.append("aucun cube marqué « loin » : de loin, le mod dessinera le modèle entier")
    return lignes


def resume(bilan: dict) -> str:
    return (f"{bilan['os']} os, {bilan['cubes']} cubes, {bilan['faces']} faces, {bilan['sommets']} sommets ; "
            f"version simple : {bilan['loin']} cubes, {bilan['sommets_loin']} sommets ; "
            f"texture {bilan['texture'][0]} × {bilan['texture'][1]} ; {bilan['octets'] / 1024:.1f} Ko ; "
            f"animations : {', '.join(bilan['animations']) or 'aucune'}")


def verifier(chemin: Path) -> dict:
    """Contrôle un fichier à sa place dans un pack. Lève Refus, ou rend le bilan."""
    octets = chemin.stat().st_size
    if octets > OCTETS_MAX:
        raise Refus(f"fichier de {octets // 1024} Ko, {OCTETS_MAX // 1024} au plus")
    try:
        modele = json.loads(chemin.read_text(encoding="utf-8"))
    except (ValueError, UnicodeDecodeError) as erreur:
        raise Refus(f"JSON illisible ({erreur})") from None
    png = chemin.parent.parent / "textures" / "creature" / f"{chemin.stem}.png"
    taille = None
    if png.is_file():
        with Image.open(png) as image:
            taille = image.size
    return controler(modele, chemin.stem, taille, octets)


def main(arguments: list[str] | None = None) -> int:
    analyseur = argparse.ArgumentParser(description="Contrôle une créature avant de la mettre dans le pack.")
    analyseur.add_argument("json", nargs="+", type=Path, help="assets/reborn/creatures/<id>.json")
    code = 0
    for chemin in analyseur.parse_args(arguments).json:
        try:
            bilan = verifier(chemin)
        except (Refus, OSError) as erreur:
            print(f"Créature {chemin.stem} refusée : {erreur}")
            code = 1
            continue
        print(f"Créature {chemin.stem} acceptée : {resume(bilan)}")
        for ligne in avertissements(bilan):
            print(f"  à alléger : {ligne}")
    return code


if __name__ == "__main__":
    for flux in (sys.stdout, sys.stderr):
        flux.reconfigure(encoding="utf-8")
    sys.exit(main())

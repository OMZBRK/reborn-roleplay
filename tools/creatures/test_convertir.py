"""Essais de l'outil, sur notre petit modèle exemple/cube.bbmodel.

    python tools/creatures/test_convertir.py
"""
from __future__ import annotations

import contextlib
import copy
import io
import json
import math
import sys
import tempfile
import unittest
from pathlib import Path

ICI = Path(__file__).resolve().parent
sys.dont_write_bytecode = True
sys.path.insert(0, str(ICI))
import convertir  # noqa: E402
import verifier  # noqa: E402
from convertir import Cle  # noqa: E402
from verifier import Refus  # noqa: E402

from PIL import Image  # noqa: E402

EXEMPLE = ICI / "exemple" / "cube.bbmodel"
RECETTE = convertir.lire_recette(ICI / "exemple" / "recette.json")
SOURCE = json.loads(EXEMPLE.read_text(encoding="utf-8"))


def octets(image: Image.Image) -> bytes:
    sortie = io.BytesIO()
    image.save(sortie, "PNG", optimize=True)
    return sortie.getvalue()


class AvecModele(unittest.TestCase):
    """Convertit l'exemple après l'avoir modifié."""

    def convertir(self, source: dict | None = None, recette: dict | None = None):
        with tempfile.TemporaryDirectory() as dossier:
            chemin = Path(dossier) / "essai.bbmodel"
            chemin.write_text(json.dumps(SOURCE if source is None else source), encoding="utf-8")
            texte, texture, bilan, notes = convertir.convertir(chemin, "essai", RECETTE if recette is None else recette)
        return json.loads(texte), texture, bilan, notes

    def refuse(self, motif: str, source: dict | None = None, recette: dict | None = None):
        with self.assertRaisesRegex(Refus, motif):
            self.convertir(source, recette)

    @staticmethod
    def source() -> dict:
        return copy.deepcopy(SOURCE)


class Exemple(AvecModele):
    def test_deux_conversions_identiques(self):
        a = convertir.convertir(EXEMPLE, "cube", RECETTE)
        b = convertir.convertir(EXEMPLE, "cube", RECETTE)
        self.assertEqual(a[0], b[0])
        self.assertEqual(octets(a[1]), octets(b[1]))

    def test_identique_au_fichier_du_depot(self):
        texte, texture, _, _ = convertir.convertir(EXEMPLE, "cube", RECETTE)
        base = ICI / "exemple" / "assets" / "reborn"
        self.assertEqual(texte, (base / "creatures" / "cube.json").read_text(encoding="utf-8"))
        with Image.open(base / "textures" / "creature" / "cube.png") as image:
            self.assertEqual(texture.tobytes(), image.convert("RGBA").tobytes())
        verifier.verifier(base / "creatures" / "cube.json")

    def test_os_et_repere(self):
        modele, _, _, notes = self.convertir()
        self.assertEqual(["corps", "tete", "patte_gauche", "patte_droite"], [o["nom"] for o in modele["os"]])   # « repere » : vide
        self.assertEqual([-1, 0, 0, 0], [o["parent"] for o in modele["os"]])
        self.assertEqual([0, 6, 0], modele["os"][0]["pivot"])           # le centre de la recette est retiré
        self.assertEqual(1, modele["regard"])
        self.assertIn("animations laissées de côté : danse", notes)

    def test_faces_retirees(self):
        modele, _, bilan, _ = self.convertir()
        corps = modele["os"][0]["cubes"]
        self.assertEqual(2, len(corps))                                 # « coeur » est enfermé dans le corps
        self.assertEqual({"est", "ouest"}, set(corps[1]["faces"]))      # la crête n'a pas d'épaisseur
        self.assertEqual(44, bilan["faces"])
        self.assertEqual([16, 16], modele["texture"])                   # au lieu de 64 × 64
        self.assertEqual([True, True], [c.get("brillant", False) for c in modele["os"][1]["cubes"][2:]])
        self.assertEqual(5, bilan["loin"])

    def test_aspect_inchange(self):
        """Chaque face gardée montre les mêmes pixels qu'avant."""
        modele, texture, _, _ = self.convertir()
        source = convertir.lire_bbmodel(EXEMPLE, RECETTE)
        convertir.nettoyer_images(source)
        avant = {}
        for os1 in source.os:
            for cube in os1.cubes:
                cle = tuple(round(v - c, 4) for v, c in zip(cube.de, RECETTE["centre"]))
                avant[os1.nom, cle] = cube.faces
        compte = 0
        for os1 in modele["os"]:
            for cube in os1["cubes"]:
                for nom, uv in cube["faces"].items():
                    vieille = avant[os1["nom"], tuple(cube["de"])][nom]
                    for i in range(8):
                        for j in range(8):
                            s, t = (i + 0.5) / 8, (j + 0.5) / 8
                            u, v = (vieille.uv[k] + (vieille.uv[k + 2] - vieille.uv[k]) * p for k, p in ((0, s), (1, t)))
                            u2, v2 = (uv[k] + (uv[k + 2] - uv[k]) * p for k, p in ((0, s), (1, t)))
                            self.assertEqual(source.images[0].getpixel((int(u), int(v))), texture.getpixel((int(u2), int(v2))),
                                             (os1["nom"], nom, i, j))
                            compte += 1
        self.assertEqual(44 * 64, compte)

    def test_signes(self):
        modele, _, _, _ = self.convertir()
        marche = {(p["os"], p["canal"]): p["cles"] for p in modele["animations"]["marche"]["pistes"]}
        self.assertEqual([0.25, -0.5, 0.4, 0], marche[0, "position"][1])        # position : X inversé
        self.assertEqual([0, 25, 0, 0], marche[3, "rotation"][0])               # rotation : X et Y inversés
        attaque = {(p["os"], p["canal"]): p["cles"] for p in modele["animations"]["attaque"]["pistes"]}
        self.assertIn([0.3, 30, -10, 5], attaque[1, "rotation"])
        self.assertEqual(["boucle", "une_fois", "fige"], [a["mode"] for a in modele["animations"].values()])

    def test_boite_contient_tout(self):
        modele, _, _, _ = self.convertir()
        largeur, hauteur, longueur = modele["boite"]
        self.assertGreaterEqual(longueur, 2 * 9.2 / 16)     # museau
        self.assertGreaterEqual(hauteur, 13.4 / 16)         # crête, animation comprise
        self.assertLess(max(largeur, hauteur, longueur), 2)


class Formats(AvecModele):
    def test_groupes_a_part(self):
        """Blockbench 5 : l'arbre ne garde que les identifiants, les groupes sont décrits dans « groups »."""
        source = self.source()
        source["meta"]["format_version"] = "5.0"
        source["groups"] = []

        def detacher(noeud):
            source["groups"].append({k: v for k, v in noeud.items() if k != "children"})
            return {"uuid": noeud["uuid"], "isOpen": True,
                    "children": [detacher(e) if isinstance(e, dict) else e for e in noeud["children"]]}

        source["outliner"] = [detacher(n) for n in source["outliner"]]
        self.assertEqual(self.convertir()[0], self.convertir(source)[0])

    def test_vieux_format(self):
        """Blockbench 3 : boucle vraie ou fausse, x y z posés sur la clé, texture sans largeur."""
        source = self.source()
        for texture in source["textures"]:
            for champ in ("uv_width", "uv_height", "width", "height"):
                texture.pop(champ)
        for anim in source["animations"]:
            anim["loop"] = {"loop": True, "once": False}.get(anim["loop"], anim["loop"])
            for animateur in anim["animators"].values():
                for cle in animateur["keyframes"]:
                    cle.update(cle.pop("data_points")[0])
        self.assertEqual(self.convertir()[0], self.convertir(source)[0])

    def test_inflate(self):
        source = self.source()
        source["elements"][0]["inflate"] = 0.5
        self.assertEqual([-3.5, 3.5, -5.5], self.convertir(source)[0]["os"][0]["cubes"][0]["de"])
        source["elements"][0]["inflate"] = -4
        self.refuse("corps.*inflate", source)

    def test_image_de_face_tournee(self):
        image = Image.new("RGBA", (2, 2))
        for n, xy in enumerate(((0, 0), (1, 0), (1, 1), (0, 1))):
            image.putpixel(xy, (n, 0, 0, 255))
        images = [image]
        face = convertir.face_tournee(images, 0, (0, 0, 2, 2), 90, "cube", [])
        # un quart de tour à droite : le coin du bas à gauche passe en haut à gauche
        self.assertEqual([3, 0, 1, 2], [images[face.image].getpixel(xy)[0] for xy in ((0, 0), (1, 0), (1, 1), (0, 1))])

    def test_refus(self):
        def avec(change):
            source = self.source()
            change(source)
            return source

        def cle(source):
            return source["animations"][0]["animators"]["00000000-0000-4000-8000-000000000103"]["keyframes"][0]

        self.refuse("patte_gauche.*MoLang", avec(lambda s: cle(s)["data_points"][0].update(x="math.sin(query.anim_time)")))
        self.refuse("patte_gauche.*courbe « rebond »", avec(lambda s: cle(s).update(interpolation="rebond")))
        self.refuse("patte_gauche.*taille", avec(lambda s: cle(s).update(channel="scale")))
        self.refuse("mesh", avec(lambda s: s["elements"][0].update(type="mesh")))
        self.refuse("pas dans le .bbmodel", avec(lambda s: s["textures"][0].update(source="C:/images/cube.png")))
        self.refuse("réglage « blend_weight »", avec(lambda s: s["animations"][0].update(blend_weight="query.life_time")))
        self.refuse("centre", recette={**RECETTE, "centre": [1, 2]})
        self.refuse("animation « danse » inconnue", recette={**RECETTE, "animations": {"danse": "danse"}})
        self.refuse("« galop » absente", recette={**RECETTE, "animations": {"course": "galop"}})
        self.refuse("regard « nez », 0 os", recette={**RECETTE, "regard": "nez"})
        self.refuse("« yeux » .brillants.", recette={**RECETTE, "brillants": ["yeux"]})
        self.refuse("loin_max", recette={**RECETTE, "loin_max": 33})

    def test_animation_de_la_recette(self):
        modele, _, _, notes = self.convertir(recette={**RECETTE, "animations": {"repos": "danse"}})
        self.assertEqual(["repos"], list(modele["animations"]))
        self.assertIn("animations laissées de côté : marche, attaque, mort", notes)


class Courbes(unittest.TestCase):
    @staticmethod
    def x(piste, t):
        return -convertir.valeur_a(piste, t)[0]     # rotation X : signe remis comme dans Blockbench

    def cles(self, courbe, *points, **poignees):
        return [Cle(t, (v, 0, 0), (v, 0, 0), courbe, **poignees) for t, v in points]

    def test_lisse(self):
        """Catmull-Rom : passe par les clés, et entre elles suit la formule de Blockbench."""
        piste = convertir.relever(self.cles("catmullrom", (0, 0), (0.5, 40), (1, 0)), 1, False, "rotation")
        for t, attendu in ((0, 0), (0.5, 40), (1, 0), (0.25, 22.5)):
            self.assertAlmostEqual(attendu, self.x(piste, t), delta=0.06)

    def test_bezier_droite(self):
        """Des poignées au tiers, sur la ligne : la courbe est une droite, donc deux clés suffisent."""
        droite = self.cles("bezier", (0, 0), (0.6, 30), gauche=((-0.2,) * 3, (-10, 0, 0)), droite=((0.2,) * 3, (10, 0, 0)))
        piste = convertir.relever(droite, 0.6, False, "rotation")
        self.assertEqual(2, len(piste))
        self.assertAlmostEqual(15, self.x(piste, 0.3), delta=0.01)

    def test_palier(self):
        piste = convertir.relever(self.cles("step", (0, 0), (0.5, 40)), 1, False, "rotation")
        self.assertEqual(0, self.x(piste, 0.49))
        self.assertEqual(40, self.x(piste, 0.5))

    def test_saut(self):
        cles = [Cle(0, (0, 0, 0), (0, 0, 0)), Cle(0.5, (10, 0, 0), (-10, 0, 0)), Cle(1, (0, 0, 0), (0, 0, 0))]
        piste = convertir.relever(cles, 1, False, "rotation")
        self.assertAlmostEqual(9.96, self.x(piste, 0.498), delta=0.05)
        self.assertAlmostEqual(-10, self.x(piste, 0.5), delta=0.01)

    def test_coupee_a_la_duree(self):
        piste = convertir.relever(self.cles("linear", (0, 0), (2, 20)), 1, False, "rotation")
        self.assertEqual(1, piste[-1][0])
        self.assertAlmostEqual(10, self.x(piste, 1))
        self.assertEqual([(0.0, -5.0, 0.0, 0.0)], convertir.relever(self.cles("linear", (3, 5)), 1, False, "rotation"))

    def test_trop_de_cles(self):
        points = [(i / 10, 20 * math.sin(i / 3)) for i in range(200)]
        piste = convertir.relever(self.cles("linear", *points), 19.9, False, "rotation")
        self.assertLessEqual(len(piste), verifier.CLES_MAX)

    def test_piste_nulle(self):
        self.assertEqual([], convertir.relever(self.cles("linear", (0, 0), (1, 0)), 1, False, "position"))


class Caches(unittest.TestCase):
    @staticmethod
    def cube(de, a, rotation=(0, 0, 0)):
        return convertir.Cube("c", de, a, (0, 0, 0), rotation)

    def cachee(self, cube, nom, *autres):
        return convertir.cachee(cube, nom, [(c, convertir.rotation_zyx(c.rotation) if any(c.rotation) else None) for c in autres])

    def test_cubes_colles(self):
        a, b = self.cube((0, 0, 0), (2, 2, 2)), self.cube((2, 0, 0), (4, 2, 2))
        self.assertTrue(self.cachee(a, "est", b))
        self.assertTrue(self.cachee(b, "ouest", a))
        self.assertFalse(self.cachee(a, "haut", b))

    def test_deux_cubes_devant(self):
        a = self.cube((0, 0, 0), (2, 4, 2))
        bas, haut = self.cube((2, 0, 0), (4, 2, 2)), self.cube((2, 2, 0), (4, 4, 2))
        self.assertTrue(self.cachee(a, "est", bas, haut))
        self.assertFalse(self.cachee(a, "est", bas))

    def test_meme_plan(self):
        """Deux faces dans le même plan et du même côté : visibles toutes les deux."""
        a, b = self.cube((0, 0, 0), (2, 2, 2)), self.cube((-1, -1, -1), (2, 3, 3))
        self.assertFalse(self.cachee(a, "est", b))
        self.assertTrue(self.cachee(a, "ouest", b))

    def test_cube_tourne(self):
        petit = self.cube((-1, -1, -1), (1, 1, 1), (0, 0, 45))
        self.assertTrue(self.cachee(petit, "haut", self.cube((-2, -2, -2), (2, 2, 2))))
        self.assertFalse(self.cachee(self.cube((-1, -1, -1), (1, 1, 1)), "haut", self.cube((-1.3, -1.3, -1.3), (1.3, 1.3, 1.3), (0, 0, 45))))


class Rangement(unittest.TestCase):
    def test_sans_recouvrement(self):
        tailles = [(1 + n * 7 % 13, 1 + n * 5 % 11) for n in range(40)]
        places = convertir.ranger(tailles, 64, 64, 1)
        pris = set()
        for (x, y), (w, h) in zip(places, tailles):
            for i in range(x - 1, x + w + 1):
                for j in range(y - 1, y + h + 1):
                    self.assertTrue(0 <= i < 64 and 0 <= j < 64)
                    self.assertNotIn((i, j), pris)
                    pris.add((i, j))
        self.assertIsNone(convertir.ranger(tailles, 16, 16, 0))


class Verifier(unittest.TestCase):
    """Chaque borne du §2.3, une par une, sur l'exemple converti."""

    def setUp(self):
        texte, self.texture, _, _ = convertir.convertir(EXEMPLE, "cube", RECETTE)
        self.modele = json.loads(texte)

    def refuse(self, motif, change, nom="cube", taille=(16, 16), poids=1000):
        modele = copy.deepcopy(self.modele)
        change(modele)
        with self.assertRaisesRegex(Refus, motif):
            verifier.controler(modele, nom, taille, poids)

    def test_accepte(self):
        self.assertEqual(4, verifier.controler(self.modele, "cube", (16, 16), 1000)["os"])

    def test_bornes(self):
        def rien(m): pass

        def os0(m): return m["os"][0]

        def cube0(m): return m["os"][0]["cubes"][0]

        def marche(m): return m["animations"]["marche"]

        self.refuse("256 au plus", rien, poids=256 * 1024 + 1)
        self.refuse("reborn-creature", lambda m: m.update(format="autre"))
        self.refuse("version 2", lambda m: m.update(version=2))
        self.refuse("s'appelle « renard »", rien, nom="renard")
        self.refuse("nom de fichier", lambda m: m.update(id="Cube"), nom="Cube")
        self.refuse("puissances de deux", lambda m: m.update(texture=[24, 16]), taille=(24, 16))
        self.refuse("puissances de deux", lambda m: m.update(texture=[1024, 16]), taille=(1024, 16))
        self.refuse("puissances de deux", lambda m: m.update(texture=[8, 16]), taille=(8, 16))
        self.refuse("PNG absente", rien, taille=None)
        self.refuse("PNG de 32", rien, taille=(32, 16))
        self.refuse("echelle", lambda m: m.update(echelle=4.1))
        self.refuse("echelle", lambda m: m.update(echelle=float("nan")))
        self.refuse("boite", lambda m: m.update(boite=[1, 9, 1]))
        self.refuse("aucun os", lambda m: m.update(os=[]))
        self.refuse("49 os", lambda m: m.update(os=[copy.deepcopy(os0(m)) for _ in range(49)]))
        self.refuse("161 cubes", lambda m: os0(m).update(cubes=[{**cube0(m), "faces": {}} for _ in range(155)]))
        self.refuse("faces, 900 au plus", lambda m: os0(m).update(cubes=[{**cube0(m), "loin": False} for _ in range(151)]))
        self.refuse("cubes dans la version simple", lambda m: os0(m).update(cubes=[cube0(m)] * 33))
        self.refuse("aucune face", lambda m: [c.update(faces={}) for o in m["os"] for c in o["cubes"]])
        self.refuse("pivot", lambda m: os0(m).update(pivot=[0, 129, 0]))
        self.refuse("rotation", lambda m: os0(m).update(rotation=[0, 1081, 0]))
        self.refuse("parent", lambda m: os0(m).update(parent=0))
        self.refuse("à l'envers", lambda m: cube0(m).update(de=[4, 4, -5]))
        self.refuse("vont ensemble", lambda m: cube0(m).update(origine=[0, 0, 0]))
        self.refuse("hors de la texture", lambda m: cube0(m)["faces"].update(nord=[0, 0, 17, 4]))
        self.refuse("face « devant »", lambda m: cube0(m)["faces"].update(devant=[0, 0, 1, 1]))
        self.refuse("regard", lambda m: m.update(regard=4))
        self.refuse("17 animations", lambda m: m.update(animations={f"a{n}": {} for n in range(17)}))
        self.refuse("duree", lambda m: marche(m).update(duree=20.5))
        self.refuse("mode", lambda m: marche(m).update(mode="aller_retour"))
        self.refuse("os 9 inconnu", lambda m: marche(m)["pistes"][0].update(os=9))
        self.refuse("canal", lambda m: marche(m)["pistes"][0].update(canal="taille"))
        self.refuse("65 clés", lambda m: marche(m)["pistes"][0].update(cles=[[n / 100, 0, 0, 0] for n in range(65)]))
        self.refuse("doivent augmenter", lambda m: marche(m)["pistes"][0].update(cles=[[0.5, 0, 0, 0], [0.4, 0, 0, 0]]))
        self.refuse("temps", lambda m: marche(m)["pistes"][0].update(cles=[[1.5, 0, 0, 0]]))

    def test_nom_inconnu_ignore(self):
        self.modele["animations"]["danse"] = {"n'importe": "quoi"}
        self.assertNotIn("danse", verifier.controler(self.modele, "cube", (16, 16), 1000)["animations"])


class Commande(unittest.TestCase):
    def lancer(self, *arguments):
        ecrit = io.StringIO()
        with contextlib.redirect_stdout(ecrit), contextlib.redirect_stderr(ecrit):
            code = convertir.main([str(a) for a in arguments])
        return code, ecrit.getvalue()

    def test_refuse_le_depot(self):
        cible = ICI / "sortie"
        code, texte = self.lancer(EXEMPLE, "--id", "cube", "--sortie", cible)
        self.assertEqual(2, code)
        self.assertIn("dépôt est public", texte)
        self.assertFalse(cible.exists())

    def test_ecrit_un_pack(self):
        with tempfile.TemporaryDirectory() as dossier:
            code, texte = self.lancer(EXEMPLE, "--id", "cube", "--recette", ICI / "exemple" / "recette.json", "--sortie", dossier)
            self.assertEqual(0, code, texte)
            json_ = Path(dossier) / "assets" / "reborn" / "creatures" / "cube.json"
            self.assertEqual(8, verifier.verifier(json_)["cubes"])
            self.assertIn("8 cubes, 44 faces, 176 sommets", texte)

    def test_modele_illisible(self):
        code, texte = self.lancer(ICI / "README.md", "--id", "cube", "--sortie", tempfile.gettempdir())
        self.assertEqual(1, code)
        self.assertIn("Conversion arrêtée", texte)


if __name__ == "__main__":
    unittest.main()

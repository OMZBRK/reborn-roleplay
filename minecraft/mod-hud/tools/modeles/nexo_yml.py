"""Les fichiers .yml d'objets Nexo, écrits d'après le catalogue, puis relus par un vrai analyseur YAML."""
import json

import yaml

FICHIERS = {  # famille → (fichier, titre, étiquette)
    "armures": ("reborn_armures.yml", "Armures et tenues complètes, portées dans l'emplacement Armure", "Armure"),
    "armes": ("reborn_armes_reborn.yml", "Armes", "Arme"),
    "masques": ("reborn_masques.yml", "Masques", "Masque"),
    "tenues": ("reborn_tenues.yml", "Capes et bijoux", "Tenue"),
    "sceaux": ("reborn_sceaux.yml", "Sceaux", "Sceau"),
    "decoration": ("reborn_decoration.yml", "Décoration à poser", "Décoration"),
    "soins": ("reborn_soins.yml", "Soins", "Soin"),
}
RARETES = {  # mêmes couleurs que RpRarity
    "COMMUN": ("Commun", "CFC8B8"), "PEU_COMMUN": ("Peu commun", "6FBF8E"), "RARE": ("Rare", "5E95E0"),
    "EPIQUE": ("Épique", "A97BE0"), "LEGENDAIRE": ("Légendaire", "E9BC5C"),
}
# Poids en kg (clé reborn:rp_weight) des familles que le serveur ne pèse pas lui-même : armures, armes, capes et colliers ont
# leur poids dans config.yml › inventaire.poids.par-id, où il se règle sans toucher aux objets déjà donnés.
POIDS = {"masques": 0.3, "sceaux": 0.05, "decoration": 1.5, "soins": 0.05}
POIDS_OBJET = {"bambou_en_pot": 3.0}
PILE = {"sceaux": 16, "decoration": 16, "soins": 16}
ENTETE = """\
# Reborn — {titre}
#
# Écrit par minecraft/mod-hud/tools/modeles/convertir.py d'après catalogue.py : ne pas retoucher à la main.
# Recette (ajouter un modèle, une couleur) : docs/design/MODELES_PORTES.md.
# item_model reborn:<id> = pack/assets/reborn/items/<id>.json. Garder ces identifiants : ils sont dans les sacs.
"""


def q(s):
    return json.dumps(s, ensure_ascii=False)


def bloc(id_, o):
    label, hexa = RARETES[o["rarete"]]
    l = [f"{id_}:", f"  itemname: {q(f'<#{hexa}>' + o['nom'])}", "  material: PAPER", "  lore:",
         f"    - {q('<gray>' + o['desc'])}",
         f"    - {q('<dark_gray>' + FICHIERS[o['famille']][2] + ' · ' + label)}",
         "  Components:", f"    item_model: reborn:{id_}", f"    max_stack_size: {PILE.get(o['famille'], 1)}"]
    kg = POIDS_OBJET.get(id_, POIDS.get(o["famille"]))
    if kg:
        l += ["  PersistentData:", "    - key: reborn:rp_weight", "      type: DOUBLE", f"      value: {kg}"]
    m = o.get("meuble")
    if m:
        l += ["  Mechanics:", "    furniture:"]
        if m == "sol_plat":  # tracé au sol : le plan du modèle est à mi-hauteur, on le pose juste au-dessus du bloc
            l += ["      properties:", "        translation: 0,-0.48,0"]
        elif o.get("face_nord"):  # posé, un meuble montre sa face sud : celui-ci regarde l'autre côté
            l += ["      properties:", "        left_rotation: 180.0"]  # écrit « 180 », Nexo l'ignore
        l += ["      limited_placing:", "        roof: false", "        floor: true", "        wall: false",
              "      restricted_rotation: NONE" if m == "sol_plat" else "      restricted_rotation: STRICT",
              "      block_sounds:", "        place_sound: block.wood.place", "        break_sound: block.wood.break",
              "      hitbox:", "        interactions:", f"          - {o['boite']}"]
        if o.get("lumiere"):
            l += ["      lights:", f"        - 0,0,0 {o['lumiere']}"]
    return "\n".join(l) + "\n"


def ecrire(dossier, objets):
    dossier.mkdir(parents=True, exist_ok=True)
    for fam, (fichier, titre, _) in FICHIERS.items():
        lot = {k: o for k, o in objets.items() if o["famille"] == fam}
        if lot:
            with open(dossier / fichier, "w", encoding="utf-8", newline="\n") as f:
                f.write(ENTETE.format(titre=titre) + "\n" + "\n".join(bloc(k, o) for k, o in lot.items()))


class SansDouble(yaml.SafeLoader):
    pass


def _dict_unique(loader, noeud, deep=False):
    d = {}
    for k, v in noeud.value:
        c = loader.construct_object(k, deep=deep)
        if c in d:
            raise ValueError(f"clé en double dans le YAML : {c}")
        d[c] = loader.construct_object(v, deep=deep)
    return d


SansDouble.add_constructor(yaml.resolver.BaseResolver.DEFAULT_MAPPING_TAG, _dict_unique)


def lire(chemin):
    return yaml.load(chemin.read_text(encoding="utf-8"), Loader=SansDouble)


def copier(source, cible):
    for f, _, _ in FICHIERS.values():
        if (source / f).is_file():
            (cible / f).write_bytes((source / f).read_bytes())


def relire(dossier, objets):
    vus = {}
    for fam, (fichier, _, _) in FICHIERS.items():
        p = dossier / fichier
        if not p.is_file():
            continue
        d = lire(p)
        for k, v in d.items():
            if k in vus:
                raise ValueError(f"identifiant {k} en double ({vus[k]}, {fichier})")
            vus[k] = fichier
            if v["Components"]["item_model"] != f"reborn:{k}" or not v["itemname"] or v["material"] != "PAPER":
                raise ValueError(f"{fichier} : {k} incomplet")
    manquants = {k for k, o in objets.items() if o["famille"] in FICHIERS} - set(vus)
    if manquants:
        raise ValueError(f"objets sans entrée Nexo : {sorted(manquants)}")

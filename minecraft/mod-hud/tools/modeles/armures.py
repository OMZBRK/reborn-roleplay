"""Où va chaque pièce d'armure : l'os qu'elle suit et son rôle.

Le corps des modèles reçus : tête y 16→24, buste 4→16, bras x 0→4 (droit) et 12→16 (gauche), jambes y -8→4.
Coude à y = 10, genou à y = -2, taille (pli du buste) à y = 10. Une pièce entièrement sous le coude devient
« avant_bras », sous le genou « mollet » ; un cube à cheval sur l'articulation de son os reçoit « plie » : le moteur
le déforme sommet par sommet, avec le membre du joueur.
"""
import re
import unicodedata

from bbmodel import coins

ARTICULATION = {"bras_droit": 10.0, "bras_gauche": 10.0, "jambe_droite": -2.0, "jambe_gauche": -2.0, "buste": 10.0}
SOUS = {"bras_droit": "avant_bras", "bras_gauche": "avant_bras", "jambe_droite": "mollet", "jambe_gauche": "mollet"}
MARGE = 0.05

# (groupe, cube) → (nom de sortie, os, rôle, options). Première règle qui convient. « auto » : selon l'articulation.
D, G = "droit", "gauche"
REGLES = [
    # Tête (tenues complètes)
    (r"tête", r"", ("casque", "tete", "rigide", {"cache_1p": True})),
    # Cols, nuques et fourrures : sur le buste, cachés en première personne
    (r"col relevé", r"", ("col", "buste", "rigide", {"cache_1p": True})),
    (r"encolure", r"nuque laquée|col montant|^revers", ("col", "buste", "rigide", {"cache_1p": True})),
    (r"encolure", r"", ("encolure", "buste", "rigide", {})),
    (r"col montant", r"nuque haute|joue|revers relevé|retour sous", ("col", "buste", "rigide", {"cache_1p": True})),
    (r"col ouvert", r"nuque haute|col relevé|revers du col", ("col", "buste", "rigide", {"cache_1p": True})),
    (r"col (montant|ouvert)", r"", ("epaulettes", "buste", "rigide", {})),
    (r"fourrure|frange", r"", ("fourrure", "buste", "rigide", {"cache_1p": True})),
    (r"buste et col", r"col|gorge", ("col_tunique", "buste", "rigide", {"cache_1p": True})),
    (r"buste et col", r"", ("tunique", "buste", "rigide", {})),
    # Épaulières
    (r"épaule droite", r"", ("epauliere_droite", "bras_droit", "epaule", {})),
    (r"épaule gauche", r"", ("epauliere_gauche", "bras_gauche", "epaule", {})),
    # Bras : gantelets, brassards, manches
    (r"gantelet droit|brassard droit|manche droite|bras droit", r"", ("bras_droit", "bras_droit", "auto", {})),
    (r"gantelet gauche|brassard gauche|manche gauche|bras gauche", r"", ("bras_gauche", "bras_gauche", "auto", {})),
    # Jambes (tenues complètes)
    (r"cuisse droite", r"", ("etui_cuisse", "jambe_droite", "rigide", {})),
    (r"jambe droite", r"", ("jambe_droite", "jambe_droite", "auto", {})),
    (r"jambe gauche", r"", ("jambe_gauche", "jambe_gauche", "auto", {})),
    # Pans pendus à la ceinture
    (r"tablier dorsal|tablier arrière|pans arrière", r"", ("tablier_arriere", "buste", "tablier_arriere", {})),
    (r"tablier", r"", ("tablier_avant", "buste", "tablier_avant", {})),
    (r"hanche droite?$", r"", ("hanche_droite", "buste", "hanche_droite", {})),
    (r"hanche gauche$", r"", ("hanche_gauche", "buste", "hanche_gauche", {})),
    (r"ligature de hanche", r"tresse", ("ceinture", "buste", "rigide", {})),
    (r"ligature de hanche", r"", ("hanche_droite", "buste", "hanche_droite", {})),
    (r"pans de tunique|bas de tunique", r"doublure arrière|dorsal", ("tunique_arriere", "buste", "tablier_arriere", {})),
    (r"pans de tunique", r"-1$", ("hanche_droite", "buste", "hanche_droite", {})),
    (r"pans de tunique", r" 1$", ("hanche_gauche", "buste", "hanche_gauche", {})),
    (r"bas de tunique", r"flanc droite", ("hanche_droite", "buste", "hanche_droite", {})),
    (r"bas de tunique", r"flanc gauche", ("hanche_gauche", "buste", "hanche_gauche", {})),
    (r"bas de tunique", r"pan ", ("tunique_avant", "buste", "tablier_avant", {})),
    # Le reste tient au buste
    (r"plastron|dossière|cuirasse|dos et tunique|suspentes|liens|attaches|ceinture|bourrelet|porte-rouleaux|sous-tenue",
     r"", (None, "buste", "rigide", {})),
]
REGLES = [(re.compile(g, re.I), re.compile(c, re.I), r) for g, c, r in REGLES]

# Charnière des pièces mobiles, en unités du modèle : épaule du joueur, ceinture.
CHARNIERE = {
    ("bras_droit", "epaule"): [3, 14, 8], ("bras_gauche", "epaule"): [13, 14, 8],
    ("bras_droit", "rigide"): [3, 14, 8], ("bras_gauche", "rigide"): [13, 14, 8],
    ("bras_droit", "avant_bras"): [2, 10, 8], ("bras_gauche", "avant_bras"): [14, 10, 8],
    ("jambe_droite", "rigide"): [6, 4, 8], ("jambe_gauche", "rigide"): [10, 4, 8],
    ("jambe_droite", "mollet"): [6, -2, 8], ("jambe_gauche", "mollet"): [10, -2, 8],
    ("buste", "rigide"): [8, 16, 8], ("tete", "rigide"): [8, 16, 8],
}


def slug(texte):
    t = re.sub(r"^\s*\d+\w?\s*[·•]?\s*", "", texte)
    t = unicodedata.normalize("NFKD", t.replace("œ", "oe").replace("Œ", "oe")).encode("ascii", "ignore").decode()
    return re.sub(r"[^a-z0-9]+", "_", t.lower()).strip("_") or "groupe"


def ranger(cube):
    """(nom de groupe, os, rôle, options, plie) d'un cube d'armure ; erreur si aucune règle ne le connaît."""
    groupe = re.sub(r"\s+", " ", cube["groupe"]).strip()
    for rg, rc, (nom, os_, role, options) in REGLES:
        if rg.search(groupe) and rc.search(cube["nom"]):
            break
    else:
        raise ValueError(f"pièce d'armure sans règle : « {groupe} » / « {cube['nom']} » (voir REGLES dans armures.py)")
    plie = False
    art = ARTICULATION.get(os_)
    if art is not None and role in ("auto", "rigide"):
        y = coins(cube)[:, 1]
        plie = bool(y.min() < art - MARGE and y.max() > art + MARGE)
        if role == "auto":
            role = SOUS[os_] if not plie and y.max() <= art + MARGE else "rigide"
    if role in SOUS.values():
        nom = {"bras_droit": "avant_bras_droit", "bras_gauche": "avant_bras_gauche",
               "jambe_droite": "mollet_droit", "jambe_gauche": "mollet_gauche"}[os_]
    return nom or slug(cube["groupe"]), os_, role, options, plie


def charniere(os_, role, cubes):
    """Point autour duquel la pièce bouge. Pour un pan : le milieu de son bord haut, du côté du corps."""
    if (os_, role) in CHARNIERE:
        return CHARNIERE[os_, role]
    import numpy as np
    p = np.concatenate([coins(c) for c in cubes])
    y = min(4.0, float(p[:, 1].max()))
    haut = p[p[:, 1] > p[:, 1].max() - 1.5]
    x0, x1, z0, z1 = haut[:, 0].min(), haut[:, 0].max(), haut[:, 2].min(), haut[:, 2].max()
    if role == "tablier_avant":
        return [round(float((x0 + x1) / 2), 2), y, round(float(z0), 2)]
    if role == "tablier_arriere":
        return [round(float((x0 + x1) / 2), 2), y, round(float(z1), 2)]
    if role == "hanche_droite":
        return [round(float(x1), 2), y, round(float((z0 + z1) / 2), 2)]
    return [round(float(x0), 2), y, round(float((z0 + z1) / 2), 2)]

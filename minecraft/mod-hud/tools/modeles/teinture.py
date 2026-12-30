"""Objets teintables : couleur et accent de chaque couleur livrée, et texture « libre » (zone à teindre en gris clair).

Tout se lit en comparant pixel à pixel les couleurs livrées d'une même forme. Un pixel se teint s'il change d'une couleur à
l'autre et si son ton d'origine est dans la liste « teint » du catalogue (plaques, toile) ; un pixel qui change et dont le ton est
dans « reste » (attaches, métal, fourrure, lunes) garde sa couleur d'origine. Un ton absent des deux listes arrête l'outil.
"""
import numpy as np

GRIS_HAUT = 240  # gris du ton le plus clair ; le jeu multiplie ce gris par la couleur choisie
ADOUCI = 0.8  # < 1 : éclaircit les tons moyens, pour que la plaque soit proche de la couleur choisie
ECART_DEUX_TONS = 38  # au-delà (distance Lab), la seconde couleur de plaque sert d'accent plutôt que les attaches


def hexa(code):
    return f"#{int(code):06X}"


def tons(texte):
    return [int(t, 16) for t in texte.split()]


def codes(img):
    a = img.astype(np.uint32)
    return a[..., 0] << 16 | a[..., 1] << 8 | a[..., 2]


def moyenne(code):
    return ((code >> 16 & 255) + (code >> 8 & 255) + (code & 255)) / 3


def lab(code):
    c = np.array([code >> 16 & 255, code >> 8 & 255, code & 255]) / 255
    c = np.where(c > 0.04045, ((c + 0.055) / 1.055) ** 2.4, c / 12.92)
    x = np.array([[0.4124, 0.3576, 0.1805], [0.2126, 0.7152, 0.0722], [0.0193, 0.1192, 0.9505]]) @ c / [0.9505, 1, 1.089]
    f = np.where(x > 0.008856, np.cbrt(x), 7.787 * x + 16 / 116)
    return np.array([116 * f[1] - 16, 500 * (f[0] - f[1]), 200 * (f[1] - f[2])])


def ecart(a, b):
    return float(np.linalg.norm(lab(a) - lab(b)))


def majorite(valeurs):
    v, n = np.unique(valeurs, return_counts=True)
    return int(v[n.argmax()]), float(n.max() / n.sum())


class Teinture:
    def __init__(self, forme, regle, origine, piece):
        """origine : texture d'origine (RGBA) ; piece : masque des pixels de la pièce témoin (ou None = toute la texture)."""
        self.forme, self.regle, self.origine = forme, regle, origine
        self.plein = origine[..., 3] > 0
        self.code = codes(origine)
        self.change = np.zeros(self.plein.shape, bool)
        self.piece = piece
        self.couleurs = {}
        self.relief = {t: [] for t in tons(regle["teint"])}

    def ajouter(self, nom, img):
        """Une couleur livrée : note ce qui change, relève sa couleur dominante et son accent."""
        if not np.array_equal(img[..., 3], self.origine[..., 3]):
            raise ValueError(f"{self.forme} : {nom} n'a pas la même découpe que l'origine")
        c = codes(img)
        self.change |= self.plein & (c != self.code)
        if set(nom.split("_")) & set(self.regle["relief"].split()):
            for t, v in self.relief.items():
                v.append(moyenne(majorite(c[self.plein & (self.code == t)])[0]))
        if "ton" not in self.regle:
            return
        ici = self.plein & (self.code == int(self.regle["ton"], 16))
        couleur, _ = majorite(c[ici & self.piece] if self.piece is not None else c[ici])
        accent, _ = majorite(c[self.plein & (self.code == int(self.regle["accent"], 16))])
        autres = c[ici & (c != couleur)]
        if len(autres) > 0.15 * ici.sum():
            second, _ = majorite(autres)
            if ecart(couleur, second) > ECART_DEUX_TONS:
                accent = second
        self.couleurs[nom] = (hexa(couleur), hexa(accent))

    def grille(self):
        """Le gris de chaque ton teint : l'ombrage que le modeleur a donné aux versions claires (« relief »). Celui de l'origine,
        trop sombre, éteindrait les couleurs claires ; un gris resserré aplatirait les plaques."""
        v = {t: sum(x) / len(x) for t, x in self.relief.items()}
        haut = max(v.values())
        return {t: round((x / haut) ** ADOUCI * GRIS_HAUT) for t, x in v.items()}

    def libre(self):
        """La texture « libre » : gris à teindre, tout le reste transparent."""
        teint, reste = set(tons(self.regle["teint"])), set(tons(self.regle["reste"]))
        inconnus = {hexa(c) for c in np.unique(self.code[self.change])} - {hexa(c) for c in teint | reste}
        if inconnus or teint & reste:
            raise ValueError(f"{self.forme} : tons ni « teint » ni « reste » {sorted(inconnus)}, ou dans les deux listes")
        oublies = self.plein & ~self.change & np.isin(self.code, sorted(teint))
        if oublies.any():
            raise ValueError(f"{self.forme} : {oublies.sum()} pixels d'un ton teint qui ne changent dans aucune couleur")
        g = self.gris = self.grille()
        out = np.zeros(self.origine.shape, np.uint8)
        # Sous la transparence, un gris neutre : une texture réduite pour le lointain ne s'assombrit pas au bord.
        out[..., :3] = round(sum(g.values()) / len(g))
        for c, v in g.items():
            m = self.change & (self.code == c)
            out[m] = (v, v, v, 255)
        self.pixels = int((out[..., 3] > 0).sum())
        return out

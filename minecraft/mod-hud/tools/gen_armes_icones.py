"""Icônes de recharge du combat d'armes (combat/CooldownHud) : textures/gui/ability/{coup_lourd,black_flash}.png et _16.

Même cadre laqué et même fond que garde.png, dont ils sont repris ; le motif est dessiné ici, au pixel.
    python tools/gen_armes_icones.py
"""
import os
from PIL import Image, ImageDraw, ImageFilter

ABILITY = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "reborn",
                       "textures", "gui", "ability")


def fond(cote):
    """Le cadre de garde.png et son fond, motif effacé (chaque ligne reprend la couleur de son bord gauche)."""
    src = Image.open(os.path.join(ABILITY, "garde.png" if cote == 32 else "garde_16.png")).convert("RGBA")
    b = 2 if cote == 32 else 1
    im = src.copy()
    for y in range(b, cote - b):
        for x in range(b, cote - b):
            im.putpixel((x, y), src.getpixel((b, y)))
        im.putpixel((cote - 1, y), src.getpixel((0, y)))
        if b == 2:
            im.putpixel((cote - 2, y), src.getpixel((1, y)))
    for x in range(b, cote - b):
        im.putpixel((x, 0), src.getpixel((b, 0)))
        im.putpixel((x, b - 1), src.getpixel((b, b - 1)))
    return im


def pose(im, formes, k):
    """Polygones pleins, sans lissage : (couleur, points du gabarit 32 px)."""
    d = ImageDraw.Draw(im)
    for col, pts in formes:
        d.polygon([(round(x * k), round(y * k)) for x, y in pts], fill=col)


def halo(im, pts, k, col, rayon):
    m = Image.new("L", im.size, 0)
    ImageDraw.Draw(m).polygon([(x * k, y * k) for x, y in pts], fill=255)
    m = m.filter(ImageFilter.GaussianBlur(rayon * k)).point(lambda v: min(255, int(v * 1.5)))
    c = Image.new("RGBA", im.size, col)
    b = 2 if im.width == 32 else 1
    dedans = Image.new("L", im.size, 0)
    ImageDraw.Draw(dedans).rectangle((b, b, im.width - b - 1, im.height - b - 1), fill=255)
    im.paste(Image.composite(c, im, m), (0, 0), dedans)


# l'éclair : bord ivoire et rouge, coeur noir
ECLAIR = [(19, 3), (9, 17), (15, 17), (11, 28), (23, 13), (17, 13), (22, 3)]
ECLAIR_COEUR = [(19, 5), (11, 16), (17, 16), (14, 23), (21, 14), (15, 14), (20, 5)]
# le coup : une lame d'impact en diagonale et ses éclats
LAME = [(5, 26), (15, 13), (27, 4), (19, 17), (6, 28)]
LAME_CLAIRE = [(8, 24), (17, 14), (25, 6), (18, 15)]
ECLATS = [[(5, 8), (12, 12), (8, 13)], [(20, 21), (28, 25), (19, 24)], [(13, 5), (15, 10), (12, 9)], [(24, 14), (28, 14), (24, 17)]]


def black_flash(cote):
    k, im = cote / 32, fond(cote)
    halo(im, ECLAIR, k, (214, 34, 44, 255), 2.4)
    pose(im, [((246, 214, 196, 255), ECLAIR), ((16, 8, 10, 255), ECLAIR_COEUR)], k)
    return im


def coup_lourd(cote):
    k, im = cote / 32, fond(cote)
    halo(im, LAME, k, (196, 92, 24, 255), 2.2)
    pose(im, [((226, 140, 52, 255), e) for e in ECLATS] + [((236, 168, 78, 255), LAME), ((255, 244, 214, 255), LAME_CLAIRE)], k)
    return im


for nom, f in (("black_flash", black_flash), ("coup_lourd", coup_lourd)):
    f(32).save(os.path.join(ABILITY, nom + ".png"))
    f(16).save(os.path.join(ABILITY, nom + "_16.png"))

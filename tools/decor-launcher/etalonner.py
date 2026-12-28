"""Développe une image brute (lumière linéaire) en image finale : flou de lumière, tons doux, étalonnage, grain fin.

Usage : python etalonner.py <entree.brut> <sortie.png|webp> [--reglage nom] [--masque sortie.png] [--petite sortie.webp]
Les réglages (exposition, contraste, teintes…) sont dans vues.json, partie « etalonnages ».
"""
import json
import struct
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

ICI = Path(__file__).parent


def option(nom, defaut=None):
    return sys.argv[sys.argv.index(nom) + 1] if nom in sys.argv else defaut


def lire(chemin):
    with open(chemin, "rb") as f:
        assert f.read(4) == b"DCR1", "ce n'est pas une image brute de Decor"
        l, h = struct.unpack("<ii", f.read(8))
        return np.fromfile(f, "<f4", l * h * 5).reshape(h, l, 5)


def lineaire(c):
    c = np.asarray(c, np.float32)
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


def hexa(s):
    return lineaire([int(s[i:i + 2], 16) / 255 for i in (1, 3, 5)]).astype(np.float32)


def flou(a, r):
    """Flou large et rapide : réduction, trois passes de boîte, agrandissement."""
    h, l = a.shape[:2]
    f = max(1, int(r / 4))
    pl = [np.asarray(Image.fromarray(a[..., k]).resize((max(1, l // f), max(1, h // f)), Image.BOX)) for k in range(a.shape[2])]
    s = np.stack(pl, -1)
    n = max(1, int(round(r / f)))
    for _ in range(3):
        for axe in (0, 1):
            p = [(0, 0)] * 3
            p[axe] = (n + 1, n)
            c = np.cumsum(np.pad(s, p, mode="edge"), axis=axe, dtype=np.float64)
            w = 2 * n + 1
            s = ((c[w:] - c[:-w]) if axe == 0 else (c[:, w:] - c[:, :-w])).astype(np.float32) / w
    return np.stack([np.asarray(Image.fromarray(s[..., k]).resize((l, h), Image.BICUBIC)) for k in range(s.shape[2])], -1)


def tons(x):
    """Courbe filmique « AgX » : les hautes lumières se désaturent en douceur au lieu de brûler."""
    m = np.array([[0.842479062253094, 0.0784335999999992, 0.0792237451477643],
                  [0.0423282422610123, 0.878468636469772, 0.0791661274605434],
                  [0.0423756549057051, 0.0784336, 0.879142973793104]], np.float32)
    inv = np.array([[1.19687900512017, -0.0980208811401368, -0.0990297440797205],
                    [-0.0528968517574562, 1.15190312990417, -0.0989611768448433],
                    [-0.0529716355144438, -0.0980434501171241, 1.15107367264116]], np.float32)
    x = np.maximum(x @ m.T, 1e-10)
    x = np.clip((np.log2(x) + 12.47393) / (4.026069 + 12.47393), 0, 1)
    x2 = x * x
    x4 = x2 * x2
    y = 15.5 * x4 * x2 - 40.14 * x4 * x + 31.96 * x4 - 6.868 * x2 * x + 0.4298 * x2 + 0.1191 * x - 0.00232
    return y, inv


def developper(brut, g):
    img = brut[..., :3].copy()
    ciel = brut[..., 3:4]
    h, l = img.shape[:2]
    img *= 2.0 ** g.get("exposition", 0)
    if g.get("exposition_ciel"):
        img *= 1 + ciel * (2.0 ** g["exposition_ciel"] - 1)
    # lumière qui déborde un peu autour des zones très claires (objectif réel, pas un halo)
    if g.get("diffusion", 0) > 0:
        s = np.maximum(img - g.get("diffusion_seuil", 1.0), 0)
        s = np.minimum(s, 12)
        b = 0.6 * flou(s, l * 0.006) + 0.3 * flou(s, l * 0.02) + 0.1 * flou(s, l * 0.06)
        img += g["diffusion"] * b
    # assombrissements de composition : [x, y, rayon x, rayon y, force], en part de l'image
    yy, xx = np.mgrid[0:h, 0:l].astype(np.float32)
    xx = (xx + 0.5) / l
    yy = (yy + 0.5) / h
    for (cx, cy, rx, ry, f) in g.get("ombres", []):
        d = ((xx - cx) / rx) ** 2 + ((yy - cy) / ry) ** 2
        img *= (1 - f * np.exp(-d))[..., None]
    v = g.get("vignette", 0)
    if v:
        d = ((xx - 0.5) / 0.75) ** 2 + ((yy - 0.5) / 0.75) ** 2
        img *= (1 - v * np.clip(d, 0, 1) ** 1.5)[..., None]
    y, inv = tons(img)
    # étalonnage dans l'espace de la courbe : pente, puissance, saturation
    pente = np.array(g.get("pente", [1, 1, 1]), np.float32)
    puis = np.array(g.get("puissance", [1, 1, 1]), np.float32)
    deca = np.array(g.get("decalage", [0, 0, 0]), np.float32)
    y = np.maximum(y * pente + deca, 0) ** puis
    lum = (y @ np.array([0.2126, 0.7152, 0.0722], np.float32))[..., None]
    y = lum + (y - lum) * g.get("saturation", 1.0)
    y = np.clip(y @ inv.T, 0, 1)
    # rouges purs : un peu moins vifs et plus profonds (laque plutôt que plastique)
    if g.get("laque", 0) > 0:
        haut, bas = y.max(-1, keepdims=True), y.min(-1, keepdims=True)
        vif = np.clip(((haut - bas) / np.maximum(haut, 1e-4) - 0.55) / 0.35, 0, 1) * (y[..., :1] >= haut)
        lum = (y @ np.array([0.2126, 0.7152, 0.0722], np.float32))[..., None]
        y = (lum + (y - lum) * (1 - 0.15 * g["laque"] * vif)) * (1 - 0.38 * g["laque"] * vif)
    # teintes séparées ombres / lumières, légères
    if "ombres_teinte" in g or "lumieres_teinte" in g:
        lum = (y @ np.array([0.2126, 0.7152, 0.0722], np.float32))[..., None]
        o = np.array(g.get("ombres_teinte", [0, 0, 0]), np.float32)
        c = np.array(g.get("lumieres_teinte", [0, 0, 0]), np.float32)
        y = np.clip(y + o * (1 - lum) ** 2 * np.minimum(1, lum * 6) + c * lum ** 1.5, 0, 1)
    return y  # déjà en valeurs d'affichage (la courbe AgX sort en gamma 2,2)


def main():
    brut = lire(sys.argv[1])
    conf = json.loads((ICI / "vues.json").read_text(encoding="utf-8")).get("etalonnages", {})
    g = conf.get(option("--reglage", ""), {})
    y = developper(brut, g)
    h, l = y.shape[:2]
    if g.get("nettete", 0) and l > 1000:
        im = Image.fromarray((y * 255 + 0.5).astype(np.uint8))
        fl = np.asarray(im.filter(ImageFilter.GaussianBlur(1.2)), np.float32) / 255
        y = np.clip(y + g["nettete"] * (y - fl) * (1 - brut[..., 3:4]), 0, 1)
    # grain très fin : évite les bandes dans les dégradés du ciel
    alea = np.random.default_rng(4)
    y = y * 255 + alea.normal(0, g.get("grain", 0.9), (h, l, 1)).astype(np.float32) + (alea.random((h, l, 3), np.float32) - 0.5)
    im = Image.fromarray(np.clip(y + 0.5, 0, 255).astype(np.uint8))
    sortie = Path(sys.argv[2])
    qualite = dict(quality=int(option("--qualite", 90)), method=6) if sortie.suffix == ".webp" else {}
    im.save(sortie, **qualite)
    if option("--petite"):
        im.resize((640, round(640 * h / l)), Image.LANCZOS).save(option("--petite"), quality=88, method=6)
    if option("--masque"):
        Image.fromarray((np.clip(brut[..., 3], 0, 1) * 255 + 0.5).astype(np.uint8), "L").save(option("--masque"), optimize=True)
    a = np.asarray(im.convert("L"), np.float32)
    print(f"{sortie.name} {l}x{h}  luminosité moyenne {a.mean():.0f}, sombres {np.mean(a < 12) * 100:.0f} %, brûlés {np.mean(a > 250) * 100:.1f} %")


if __name__ == "__main__":
    main()

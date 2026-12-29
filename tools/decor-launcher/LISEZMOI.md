# decor-launcher

Calcule les grandes images de fond du launcher à partir de la vraie map de Konoha, hors du jeu :
lumière du soleil ou de la lune, ombres douces, lumière du ciel, lampes, brume, eau et nuages en blocs.
Java 25 pur, sans dépendance ; Python (numpy, Pillow) pour les couleurs finales.

Les fichiers de la map sont seulement **lus**. Les modèles et textures viennent du jar de Minecraft installé
sur le poste, au moment du calcul : rien de Mojang n'est copié ici.

## Lancer

```bash
# 1. compiler (une fois) dans un dossier temporaire
javac -d <tmp>/classes src/*.java

# 2. petite image de contrôle (une demi-minute)
java -Xmx1800m -cp <tmp>/classes Decor vues.json soir_hokage <tmp>/essai.brut --taille 960x600 --essais 16
python etalonner.py <tmp>/essai.brut <tmp>/essai.png --reglage soir

# 3. grande image (5 à 15 minutes)
java -Xmx1800m -cp <tmp>/classes Decor vues.json soir_hokage <tmp>/soir.brut --taille 2560x1600 --essais 64
python etalonner.py <tmp>/soir.brut soir_hokage.webp --reglage soir --masque soir_hokage_masque_ciel.png --petite soir_hokage_640.webp
```

Le fichier `.brut` garde la lumière calculée : on peut refaire les couleurs autant de fois qu'on veut sans recalculer.

Options utiles : `--fils 6` (cœurs utilisés), `--camera x,y,z,cx,cy,cz,champ` (essayer un cadrage sans toucher au
fichier), `--lumiere nuit`, `--planche liste.txt` (plusieurs cadrages d'un coup, une ligne `nom x y z cx cy cz champ`).

## Le fichier des vues

`vues.json` porte les coordonnées de la vraie map : il reste sur le poste, jamais dans ce dépôt public. Pour en refaire un,
copie `vues.exemple.json` sous le nom `vues.json`, puis règle les vues.

## Ajouter une vue

Dans `vues.json`, partie `vues` :

```json
"ma_vue": {"camera": [120, 90, 40], "cible": [60, 100, -20], "champ": 47, "lumiere": "soir", "portee": 2200}
```

- `camera` et `cible` : coordonnées du jeu. `champ` : ouverture en degrés. `portee` : distance chargée, en blocs.
- `comme` : reprend le cadrage d'une autre vue (même image à une autre heure).
- `lumiere_plus` : change quelques réglages de la lumière pour cette vue seulement.
- `lampes` : lumières ajoutées pour la nuit, en mémoire seulement, jamais dans la map.
- `lieux` : points à projeter ; un fichier `<sortie>_lieux.json` donne leur place dans l'image (`boite` = zone cliquable, `sortie` = où placer le repère si le lieu est hors du cadre).

Une image toute noire veut dire que la caméra est dans un mur ou sous le sol.

## Les autres parties de `vues.json`

- `region`, `jar` : où lire la map et le jar de Minecraft. `%NOM%` est remplacé par la variable d'environnement : mets le dossier de la map de Konoha dans `REBORN_MAP`.
- `remplacements` : blocs de chantier (laine, émeraude) remplacés à l'image. À vider quand la map sera finie.
- `lumieres` : jour, soir, nuit, aube. L'astre se place par `[cap, hauteur]` ; cap 0 = nord, 90 = est, 180 = sud, 270 = ouest.
- `eclats` : force d'un bloc lumineux vu de face, pour qu'il ne soit pas blanc brûlé.
- `etalonnages` : couleurs finales (exposition, contraste, coins assombris, zones assombries sous le texte).

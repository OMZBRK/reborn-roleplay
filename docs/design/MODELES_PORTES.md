# Modèles portés et tenus : armures, armes, masques

Livraison du 29/12 : 180 modèles Blockbench, sortis en pack Nexo par `minecraft/mod-hud/tools/modeles/convertir.py`. Depuis le 30/12, ils font
**66 objets** : les couleurs d'une même armure, et celles de l'éventail de Temari, sont un seul objet que le joueur teint.
Les `.bbmodel` et les textures **ne sont pas dans ce dépôt public** ; l'outil, le catalogue et les `.yml` y sont.

## Lancer l'outil

```bash
python -X utf8 minecraft/mod-hud/tools/modeles/convertir.py --recu <dossier des .bbmodel> --sortie <dossier « nexo »> \
  --existant minecraft/server-config/nexo --planches <dossier des images>
```

Python 3.12+, numpy, Pillow, PyYAML. `--seul id,id` pour quelques objets (n'écrit alors pas les `.yml` du dépôt). Environ une minute pour tout.
La sortie a la forme de `plugins/Nexo` : la copier par-dessus, ajouter `items/reborn_cosmetiques.yml`, puis `/nexo reload all`.
**Toujours regarder les planches** : une pièce mal rangée ou une texture décalée s'y voit tout de suite.

L'outil s'arrête à la première anomalie : cube ou face perdus, pixel différent de la source, UV hors texture, fichier manquant, nom ou
identifiant en double, fichier que rien n'utilise, YAML invalide, caractère chinois ou japonais dans un texte.

## Ajouter un modèle

Dans `catalogue.py` :

1. `forme("mon_id", "chemin/du/modele.bbmodel")` : la géométrie. Options utiles : `dos=` (fichier qui porte la pose dans le dos), `corps=True`
   (armure), `atlas=True` (petit objet, texture de moins de 0,1 Mpx), `demi_tour=True` (masque livré face vers l'arrière), `visage=(…)` (masque sans
   pose portée).
2. `objet("mon_id", "armes", "Nom affiché", "Description courte.", "RARE", "mon_id")` : l'objet du jeu.

Identifiants en minuscules sans accent, **définitifs** : ils sont dans les sacs des joueurs. Ils décident aussi du comportement côté serveur
(`ShinobiCore/config.yml`) : `armure_*` s'enfile, `katana_*`, `tanto_*`, `kusanagi_*`… vont à l'étui, `masque_*` sur le visage.

## Couleurs : un objet, une teinture

Comme le bandeau (`docs/gameplay/INVENTAIRE_ET_COSMETIQUES.md` §10 bis) : clic droit sur l'objet porté › « Teinture », couleurs proposées ou couleur
libre, rangée sur l'objet (`minecraft:dyed_color`). Teintables : `armure_madara`, `armure_hashirama`, `armure_tobirama` (35 couleurs) et
`eventail_temari` (13). Fiche `modeles/objets/<id>.json` :

```json
"teintes": [{"nom": "Garance", "couleur": "#A43643", "accent": "#CBA74E", "texture": "reborn:modeles/armure_madara_noire"}, …],
"libre": {"texture": "reborn:modeles/armure_madara_libre"}
```

- **Couleur proposée** = la texture livrée, au pixel près. `teintes[0]` est l'origine. `couleur` est écrite dans `dyed_color` et désigne la texture : elle est
  unique dans la liste. `accent` : l'autre moitié de la pastille. L'éventail ajoute `dos_texture` (plié).
- **Couleur libre** : la texture d'origine, puis `libre` par-dessus, multipliée par la couleur. `libre` est grise là où ça se teint (plaques, toile) et
  transparente ailleurs (tunique, attaches dorées ou de soie, métal, fourrure, lunes, armature). Une seule image pour toutes les couleurs libres.
- **Le gris suit l'ombrage que le modeleur a donné aux versions claires** (ivoire, porcelaine, glacier) : 65 à 240, les plaques au-dessus de 130, les joints en dessous.
  Resserré entre 165 et 240, il aplatissait les plaques (joints et fissures disparaissaient) ; tiré de l'origine, trop sombre, il éteignait le blanc.
- Tout est calculé par `teinture.py`, en comparant les couleurs livrées pixel à pixel. Le catalogue donne seulement les tons d'origine qui se teignent
  (`teint`) et ceux qui restent (`reste`) ; un ton inconnu, ou un pixel oublié, arrête l'outil.

**Ajouter une couleur** : une ligne dans `COULEURS` (les trois armures) ou `TEMARI`. L'outil vérifie que la géométrie est la même. Rien à changer dans le `.yml`,
le mod ni le serveur.

**Rendre un autre modèle teintable** : il faut au moins une deuxième couleur livrée (sinon rien ne dit ce qui se teint) ; ajouter `teinture=dict(…)` à sa
forme et `teintes=[…]` à son objet, puis regarder `teinture_libre.png` et `teinture_<objet>.png` dans les planches. Côté serveur, l'identifiant doit aussi
être reconnu comme teintable.

## Ajouter une armure

Le modèle est construit sur le corps : tête y 16 à 24, buste 4 à 16, bras droit x 0 à 4, bras gauche x 12 à 16, jambes y -8 à 4, devant = +z.
Chaque cube est rangé sur un os d'après le nom de son groupe Blockbench (`REGLES` dans `armures.py`) ; un groupe inconnu arrête l'outil.

| Rôle | Ce que fait la pièce |
|---|---|
| `rigide` | suit son os |
| `epaule` | suit le bras en partie : elle ne traverse pas la tête |
| `avant_bras`, `mollet` | plie avec le coude (y = 10), le genou (y = -2) |
| `tablier_avant`, `tablier_arriere`, `hanche_droite`, `hanche_gauche` | pend à la ceinture, poussée par les cuisses |

- Un cube **à cheval** sur le coude, le genou ou la taille reçoit `plie` : le mod le déforme sommet par sommet. Couper la manche au coude dans
  Blockbench reste plus propre.
- `cache_1p` : cols, fourrures et casques, cachés en première personne.
- `couvre` : parties de la seconde couche du skin que l'armure recouvre.

## Ce qui est écrit

| Fichier (sous `pack/assets/reborn/`) | Rôle |
|---|---|
| `modeles/<forme>.json` | géométrie, poses, groupes d'armure ; UV en pixels |
| `modeles/objets/<id>.json` | forme, texture, version portée dans le dos, animation, couleurs : **lu par reborn-hud** |
| `textures/modeles/<nom>.png` | texture, hors de l'atlas du jeu ; `*_libre*.png` : le gris des couleurs libres |
| `items/<id>.json`, `models/modeles/<forme>.json` | définition ordinaire : les poses, et une feuille de papier à la place de la forme |
| `models/item/<id>.json`, `textures/item/<id>.png` | petits objets : modèles Minecraft complets |

**Pourquoi deux fiches par objet.** Nexo 1.31 jette une définition dont il ne connaît pas le type et renomme les modèles ; il garde en revanche
`modeles/` et `textures/modeles/` tels quels. La définition ordinaire passe donc par Nexo, et le mod remplace la feuille de papier.

**Textures.** Jamais réduites ni retouchées : seuls les vides sont retirés, au pixel près, avec le même rangement pour toutes les couleurs d'une forme
(231 → 122 millions de pixels). Tailles quelconques hors atlas, multiples de 16 dans l'atlas (0,4 million de pixels ajoutés). Les plus lourdes une fois
chargées : Raijin (15 Mo, 16 images) et l'éventail de Temari (14 Mo par couleur) ; le mod ne charge que ce qui est à l'écran.

**Poids et rareté.** Armures, armes, capes et colliers : dans `config.yml` de ShinobiCore. Masques, sceaux, décoration, soins : dans le `.yml` Nexo.

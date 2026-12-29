# Modèles portés et tenus : armures, armes, masques

Livraison du 29/12 : 180 objets modélisés sous Blockbench, sortis en pack Nexo par `minecraft/mod-hud/tools/modeles/convertir.py`.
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
identifiant en double, YAML invalide, caractère chinois ou japonais dans un texte.

## Ajouter un modèle

Dans `catalogue.py` :

1. `forme("mon_id", "chemin/du/modele.bbmodel")` : la géométrie. Options utiles : `dos=` (fichier qui porte la pose dans le dos), `corps=True`
   (armure), `atlas=True` (petit objet, texture de moins de 0,1 Mpx), `demi_tour=True` (masque livré face vers l'arrière), `visage=(…)` (masque sans
   pose portée).
2. `objet("mon_id", "armes", "Nom affiché", "Description courte.", "RARE", "mon_id")` : l'objet du jeu.

Identifiants en minuscules sans accent, **définitifs** : ils sont dans les sacs des joueurs. Ils décident aussi du comportement côté serveur
(`ShinobiCore/config.yml`) : `armure_*` s'enfile, `katana_*`, `tanto_*`, `kusanagi_*`… vont à l'étui, `masque_*` sur le visage.

## Ajouter une couleur

Même forme, autre texture : `objet("armure_madara_nuit", …, "armure_madara_v2", ("armure_madara_nuit", "chemin/du/modele_nuit.bbmodel"))`. L'outil
vérifie que la géométrie est bien la même. Pour les armures V2 et l'éventail, une ligne dans la liste des couleurs suffit.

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
| `modeles/objets/<id>.json` | forme, texture, version portée dans le dos, animation : **lu par reborn-hud** |
| `textures/modeles/<nom>.png` | texture, hors de l'atlas du jeu |
| `items/<id>.json`, `models/modeles/<forme>.json` | définition ordinaire : les poses, et une feuille de papier à la place de la forme |
| `models/item/<id>.json`, `textures/item/<id>.png` | petits objets : modèles Minecraft complets |

**Pourquoi deux fiches par objet.** Nexo 1.31 jette une définition dont il ne connaît pas le type et renomme les modèles ; il garde en revanche
`modeles/` et `textures/modeles/` tels quels. La définition ordinaire passe donc par Nexo, et le mod remplace la feuille de papier.

**Textures.** Jamais réduites ni retouchées : seuls les vides sont retirés, au pixel près, avec le même rangement pour toutes les couleurs d'une forme
(231 → 122 millions de pixels). Tailles quelconques hors atlas, multiples de 16 dans l'atlas (0,4 million de pixels ajoutés). Les plus lourdes une fois
chargées : Raijin (15 Mo, 16 images) et l'éventail de Temari (14 Mo par couleur) ; le mod ne charge que ce qui est à l'écran.

**Poids et rareté.** Armures, armes, capes et colliers : dans `config.yml` de ShinobiCore. Masques, sceaux, décoration, soins : dans le `.yml` Nexo.

# Créatures : convertir un modèle

Transforme un modèle Blockbench en créature du mod `reborn-hud` : un JSON et un PNG, à la forme du pack de ressources. Le
format, les bornes et les règles sont dans [`docs/technique/CREATURES.md`](../../docs/technique/CREATURES.md) (§2 et §7).

> Le dépôt est **public** : aucun modèle ni texture reçu n'y entre. Travaille dans un dossier à part. L'outil refuse
> d'écrire dans un dépôt Git.

Il faut Python 3.11 ou plus, et Pillow (`pip install pillow`).

```text
python tools/creatures/convertir.py renard.bbmodel --id renard --recette renard.json --sortie <dossier hors dépôt>
python tools/creatures/verifier.py <dossier>/assets/reborn/creatures/renard.json
```

Le premier convertit et dit le poids. Le second contrôle un fichier déjà converti, avec les mêmes bornes que le mod.

## Avant de convertir

- L'animal regarde vers le **nord**, les pattes à la hauteur 0. S'il n'est pas au centre, donne `centre` dans la recette.
- Un groupe par partie qui bouge. Les cubes d'un même groupe bougent ensemble.
- La texture est **enregistrée dans** le `.bbmodel`.
- Animations nommées `repos`, `marche`, `course`, `avertissement`, `attaque`, `preparation`, `charge`, `bond`, `etourdi`,
  `mort`. Sinon, la recette fait le lien.
- Seuls les cubes sont gérés : pas de maillage, pas de changement de taille animé, pas de formule MoLang. L'outil s'arrête en
  disant où.

## Recette (facultative, hors dépôt)

| Réglage | Sens |
|---|---|
| `centre` | point du modèle qui devient le centre de l'animal, au sol |
| `echelle` | taille, 1 par défaut |
| `regard` | nom du groupe qui suit le regard (la tête) |
| `ignorer` | noms de cubes ou de groupes à laisser de côté (`hitbox`…) |
| `brillants` | noms de cubes ou de groupes qui brillent la nuit (les yeux) |
| `loin_max` | nombre de cubes de la version simple, dessinée au-delà de 16 blocs : 24 par défaut, 32 au plus |
| `animations` | nom du mod → nom dans Blockbench, par exemple `{"course": "sprint"}`. Les autres animations sont laissées |

`exemple/` contient un petit modèle fait par nous, sa recette et sa conversion.

## Ce que l'outil allège, sans changer l'aspect

- Il retire les faces sans image, transparentes, d'aire nulle, ou enfermées dans d'autres cubes pleins du même groupe.
- Il ne garde que les pixels utilisés, une seule fois chacun, même retournés, dans la plus petite texture qui suffit.
- Il relève les courbes 20 fois par seconde, puis retire les clés inutiles.
- Il choisit la version simple : les cubes qui redonnent le mieux la silhouette.

Si le résumé dit « à alléger », le modèle est trop lourd pour un petit PC : c'est dans Blockbench qu'il faut retirer des cubes.

## Le mod reçu le 26/12

`--recu` lit le JSON et le PNG de ce mod (`models/<nom>.json`, `textures/entity/<nom>.png`) au lieu d'un `.bbmodel` : la
crinière, le collier, les sabots et les yeux de ses deux animaux sont ajoutés par son script et ne sont pas dans ses
`.bbmodel`. Cette entrée ne sert que pour eux.

## Essais

```text
python tools/creatures/test_convertir.py
```

Après un changement voulu de l'outil, refais la conversion de l'exemple :

```text
python tools/creatures/convertir.py tools/creatures/exemple/cube.bbmodel --id cube --recette tools/creatures/exemple/recette.json --sortie tools/creatures/exemple --exemple
```

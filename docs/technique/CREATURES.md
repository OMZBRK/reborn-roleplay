# Créatures (faune) : contrat commun

> **Contrat de code, au 2026-12-26.** Quatre personnes codent en même temps d'après cette page, sans se parler :
> **api**, **panel**, **serveur** (plugins) et **hud** (mod client et outil de conversion). La page est écrite au
> présent, comme si tout existait. Ce qui est écrit ici fait foi : un champ, un nom ou une borne ne change qu'ici, et
> par la session principale. Les points pas encore vérifiés sont au §9.

**En une phrase.** Une créature est un **animal vanilla** (un cochon, par exemple) dont le plugin `ShinobiCreatures`
remplace le comportement, et dont le mod `reborn-hud` remplace le corps par un modèle à nous. Le **panel web** pilote
tout, par l'échange signé que `RebornConsole` a déjà avec l'API.

| Morceau | Où | Train de publication |
|---|---|---|
| Plugin des créatures | `minecraft/shinobi/ShinobiCreatures` | Jeu |
| Relais vers le panel (`RebornConsole` 1.1.0) | `minecraft/plugin-console` | Jeu |
| Affichage | `minecraft/mod-hud`, paquet `fr.reborn.hud.creature` | Jeu |
| Outil de conversion des modèles | `tools/creatures/` | aucun (outil) |
| Pont et routes | `apps/api/src/pont`, `apps/api/src/creatures` | Web |
| Page « Créatures » | `apps/admin` | Web |

**Règles communes**

- Objectif premier : **que ça marche sur un petit PC**.
- Le plugin ne touche **jamais** à un animal qui n'est pas à lui. Il n'a ni menu en jeu, ni canal staff, ni réglage
  jour et nuit, ni créature vanilla dans ses listes.
- Il est livré **éteint** : apparitions en pause, aucun monde autorisé.
- Ni expérience, ni or, ni andésite. Butin vide par défaut.
- MythicMobs reste pour les boss et les créatures à techniques. Ici, seulement la faune.
- Un id d'espèce s'écrit `[a-z][a-z0-9_]{0,31}`. Les deux premiers : `sanglier`, `loup_blanc`.
- Le dépôt est public : **aucun modèle ni texture reçu n'y entre**. Ils restent dans `dev-cache/reborn-creatures/`,
  hors dépôt.
- Textes montrés aux gens : français simple, sans code technique. Dates en **millisecondes Unix** partout.

---

## 1. Canal serveur vers client : `reborn:creatures`

Un seul sens (S → C), un seul message. Octets bruts, gros-boutiste (`DataOutputStream` côté serveur,
`FriendlyByteBuf` côté client). Le message dit toujours **tout** : le recevoir deux fois ne change rien.

| Ordre | Type | Champ | Valeurs |
|---|---|---|---|
| 1 | octet | `version` | `1` |
| 2 | entier, 4 octets | `entite` | numéro réseau de l'entité (`getEntityId()`) |
| 3 | octet | `action` | 0 à 6, tableau suivant |
| 4 | court, 2 octets | `age` | ticks écoulés depuis le début de l'action, 0 à 32 767 |
| 5 | octet | `n` | longueur de l'id d'espèce, 1 à 32 |
| 6 | `n` octets | `espece` | ASCII `[a-z0-9_]` |

Taille : 9 octets plus l'id, donc **41 octets au plus**. Des octets ajoutés plus tard à la fin sont ignorés.

| `action` | Sens | Animation jouée | Sinon |
|---|---|---|---|
| 0 | rien de spécial | `mort`, `course`, `marche` ou `repos`, choisie par le client | pose du modèle |
| 1 | avertit (grogne, reste sur place) | `avertissement` | `repos` |
| 2 | attaque | `attaque` | comme 0 |
| 3 | se prépare à charger | `preparation` | `repos` |
| 4 | charge | `charge` | `course`, puis `marche` |
| 5 | bondit (accroupi compris) | `bond` | `course`, puis `marche` |
| 6 | étourdie | `etourdi` | `repos` |

Une action inconnue (7 et plus) vaut 0.

### Quand il part

1. Un joueur commence à voir la créature : `PlayerTrackEntityEvent`.
2. Le client déclare le canal : `PlayerRegisterChannelEvent` pour `reborn:creatures`. Le serveur renvoie alors toutes
   les créatures que ce joueur voit déjà.
3. L'action change : envoi à `getTrackedBy()`. Un seul message par créature et par tick, le dernier état gagne. À la
   fin d'une action, le serveur envoie l'action 0.

Rien n'est envoyé à intervalle régulier. Le serveur n'écrit qu'aux joueurs dont `getListeningPluginChannels()`
contient le canal. Le client n'envoie **jamais** rien ; le plugin n'enregistre donc aucun canal entrant.

### Ce que fait le client

- **Table par numéro d'entité** (512 entrées au plus), attachée au monde affiché. Le message peut arriver avant
  l'entité : l'entrée attend, puis part au bout de 30 s si l'entité n'est pas venue. L'entité qui disparaît emporte son
  entrée.
- **Espèce inconnue** (pas de modèle dans le pack, ou modèle refusé) : l'animal vanilla s'affiche comme d'habitude.
  L'entrée est gardée : si le pack arrive ensuite, la créature prend son vrai corps toute seule. Une ligne au journal
  par espèce et par rechargement, pas plus.
- **Client sans ce code** : il ne déclare pas le canal, ne reçoit rien, voit l'animal vanilla.
- **Déconnexion ou changement de monde** : la table est vidée. Le serveur renvoie tout, puisque le suivi recommence.
- **Message mal formé, trop court, ou version différente de 1** : ignoré **sans exception**. Une exception dans le
  décodeur déconnecte le joueur. Le décodeur contrôle donc `readableBytes()` avant chaque champ, rend une valeur
  « vide », et finit par `skipBytes(readableBytes())`, comme `meteo/MeteoPayload.java`.

### Marche, course et mort : calculées par le client

- Vitesse lissée à chaque tick : `v = 0,6 × v + 0,4 × distance horizontale du tick`. `course` au-delà de 0,14 bloc par
  tick, `marche` au-delà de 0,01, sinon `repos`.
- Mort : dès que `deathTime > 0`, `mort` passe avant tout. Sa durée est **étalée sur les 20 ticks** vanilla
  (`temps = deathTime / 20 × durée`), puis la dernière image tient. Sans animation `mort`, la chute vanilla reste.
- Pas de fondu entre deux animations en version 1.

---

## 2. Modèle `<id>.json`

Deux fichiers par espèce, dans le **pack de ressources du serveur** :

```text
assets/reborn/creatures/<id>.json
assets/reborn/creatures/<id>.png
```

Le PNG est **à côté du JSON, pas dans `textures/`** : à la fabrication du pack, Nexo renomme les textures dont ses objets se
servent (réglage `Pack.obfuscation`, allumé par défaut). `creatures/` lui est inconnu : il le recopie octet pour octet (essayé
le 26/12 avec Nexo 1.31).

Le mod lit tout le dossier `creatures` de l'espace de noms `reborn` **au rechargement des ressources**, et nulle part
ailleurs. Ajouter une créature ne demande donc ni code ni publication du mod.

### 2.1 Repère et unités

- Unités Blockbench : **16 = un bloc**. Y vers le haut. Le modèle regarde vers **−Z** (nord). Le sol est à `y = 0`, le
  centre de l'animal à `x = 0, z = 0`.
- L'outil fait déjà tout ce qui prête à confusion : il recentre le modèle et **inverse les signes** propres à Blockbench
  (déplacement X ; rotations X et Y des animations). Le client **additionne sans rien inverser**.
- Rotations en degrés, appliquées dans l'ordre Z, Y, X (`Matrix4f.rotateZYX`).

### 2.2 Le fichier

Exemple complet et valable (un cube, une animation) :

```json
{
  "format": "reborn-creature",
  "version": 1,
  "id": "exemple",
  "texture": [128, 128],
  "echelle": 1.0,
  "boite": [1.0, 1.2, 2.0],
  "regard": 1,
  "os": [
    { "nom": "corps", "parent": -1, "pivot": [0, 10, 0], "rotation": [0, 0, 0], "cubes": [] },
    {
      "nom": "tete", "parent": 0, "pivot": [0, 12, -6], "rotation": [0, 0, 0],
      "cubes": [
        {
          "de": [-3, 9, -12], "a": [3, 15, -6],
          "origine": [0, 12, -6], "rotation": [0, 0, 0],
          "brillant": false, "loin": true,
          "faces": { "nord": [0, 0, 6, 6], "sud": [6, 0, 12, 6], "haut": [12, 0, 18, 6] }
        }
      ]
    }
  ],
  "animations": {
    "marche": {
      "duree": 1.0,
      "mode": "boucle",
      "pistes": [
        { "os": 1, "canal": "rotation", "cles": [[0, 0, 0, 0], [0.5, 8, 0, 0], [1.0, 0, 0, 0]] }
      ]
    }
  }
}
```

| Champ | Sens |
|---|---|
| `texture` | largeur et hauteur du PNG, en pixels |
| `echelle` | multiplie tout le modèle, en plus de la taille de l'entité (`taille` du §3.2, déjà appliquée par le jeu) |
| `boite` | largeur, hauteur, longueur **en blocs**, animations comprises, `echelle` comprise. Sert à la boîte de visibilité |
| `regard` | numéro de l'os qui suit le regard (lacet borné à 45°, tangage à 30°), ou `null` |
| `os[].parent` | numéro d'un os **plus petit que le sien**, ou `-1`. L'ordre du tableau est donc l'ordre de calcul |
| `os[].pivot`, `cubes[].de`, `a`, `origine` | position absolue dans le modèle, pas relative au parent |
| `cubes[].origine`, `cubes[].rotation` | facultatifs ensemble : sans eux, le cube n'est pas tourné |
| `cubes[].brillant` | vrai : le cube est dessiné en pleine lumière (yeux). Faux si absent |
| `cubes[].loin` | vrai : le cube fait partie de la version simple. Faux si absent |
| `cubes[].faces` | seulement les faces à dessiner : `nord` −Z, `sud` +Z, `est` +X, `ouest` −X, `haut` +Y, `bas` −Y |
| `faces.<face>` | `[u1, v1, u2, v2]` en pixels de la texture, décimales permises. `u1 > u2` ou `v1 > v2` : image retournée |
| `animations.<nom>.mode` | `boucle`, `une_fois` (puis retour à la marche ou au repos), `fige` (la dernière image tient) |
| `pistes[].canal` | `rotation` (degrés) ou `position` (unités Blockbench), **ajoutés** à la pose de repos |
| `pistes[].cles` | `[temps en secondes, x, y, z]`, temps croissants, entre 0 et `duree`. Interpolation **linéaire** |

Noms d'animation reconnus : `repos`, `marche`, `course`, `avertissement`, `attaque`, `preparation`, `charge`, `bond`,
`etourdi`, `mort`. Tous facultatifs. Un autre nom est ignoré.

**Coins d'une face.** `(x1, y1, z1)` est le plus petit coin, `(x2, y2, z2)` le plus grand. Le premier coin reçoit
`(u1, v1)`, le deuxième `(u1, v2)`, le troisième `(u2, v2)`, le quatrième `(u2, v1)`. Vus de dehors, ils tournent dans
le sens inverse des aiguilles d'une montre : les faces de dos peuvent être éliminées.

| Face | 1er | 2e | 3e | 4e |
|---|---|---|---|---|
| `nord` | x2 y2 z1 | x2 y1 z1 | x1 y1 z1 | x1 y2 z1 |
| `sud` | x1 y2 z2 | x1 y1 z2 | x2 y1 z2 | x2 y2 z2 |
| `est` | x2 y2 z2 | x2 y1 z2 | x2 y1 z1 | x2 y2 z1 |
| `ouest` | x1 y2 z1 | x1 y1 z1 | x1 y1 z2 | x1 y2 z2 |
| `haut` | x1 y2 z1 | x1 y2 z2 | x2 y2 z2 | x2 y2 z1 |
| `bas` | x1 y1 z2 | x1 y1 z1 | x2 y1 z1 | x2 y1 z2 |

**Matrice d'un os** : `M(os) = M(parent) × T(pivot − pivot du parent + position animée) × R_zyx(rotation + rotation
animée)`. Pour une racine, le pivot du parent est `(0, 0, 0)`.
**Sommet d'un cube**, préparé une fois : `p = origine + R_zyx(rotation du cube) × (coin − origine) − pivot de l'os`. Le
résultat se dessine avec `pose de l'entité × échelle(echelle / 16) × M(os) × p`.

### 2.3 Bornes, contrôlées au chargement

| Quoi | Refusé au-delà de | Conseillé |
|---|---|---|
| Fichier JSON | 256 Ko | 60 Ko |
| Texture | 512 × 512, côtés en puissance de deux, 16 au moins | 128 ou 256 |
| Os | 48 | 16 |
| Cubes | 160 | **60** |
| Faces | 900 | **250** (1 000 sommets) |
| Cubes marqués `loin` | 32 | 24 au plus |
| Animations | 16 | |
| Durée d'une animation | 0,05 à 20 s | |
| Clés par piste | 64 | |
| Coordonnées, positions | −128 à 128 | |
| Rotations | −1 080 à 1 080 | |
| `echelle` | 0,1 à 4 | 1 |
| `boite` | 0,1 à 8 par côté | |
| Espèces chargées | 32 | |

Le chargeur refuse aussi : `format` ou `version` différents, `id` différent du nom du fichier, nombre non fini, numéro
d'os hors du tableau, `parent` supérieur ou égal à son propre numéro, face hors de la texture, PNG absent ou d'une autre
taille que `texture`, aucun os, aucune face.

Un refus ne touche **que l'espèce** : une ligne au journal (« Créature sanglier refusée : 212 cubes, 160 au plus »),
l'animal vanilla s'affiche, les autres espèces marchent.

### 2.4 Outil `tools/creatures/` (codé par la personne du hud)

| Fichier | Rôle |
|---|---|
| `convertir.py` | la conversion. Python 3.11 ou plus ; Pillow pour les images, rien d'autre |
| `verifier.py` | contrôle un couple JSON et PNG avec **les mêmes bornes** que le mod, et dit le poids |
| `test_convertir.py` | essais sur un petit modèle fait par nous, `exemple/cube.bbmodel` |
| `README.md` | mode d'emploi |
| `.gitignore` | `*.bbmodel` (sauf `exemple/`), `sortie/`, `recettes/` |

```text
python tools/creatures/convertir.py <entree> --id sanglier --recette <recette.json> --sortie <dossier hors dépôt>
```

La sortie a la forme du pack : `assets/reborn/creatures/<id>.json` et `<id>.png`, côte à côte.
L'outil **refuse** d'écrire dans le dépôt, sauf avec `--exemple`.

**Entrées**

1. Un **`.bbmodel`** (formats 3.6 à 5.x, texture incluse dans le fichier). C'est l'entrée normale.
2. Avec `--recu`, le JSON et le PNG du mod reçu le 26/12. Cette entrée sert **une fois**, pour retrouver l'aspect montré
   par le développeur : la crinière, le collier et les yeux de ses créatures sont ajoutés par son propre script et ne
   sont pas dans ses `.bbmodel`.

**Recette** (facultative, hors dépôt) : ce que Blockbench ne dit pas.

```json
{
  "centre": [1.3, 0, -2],
  "echelle": 0.9,
  "regard": "h_neck",
  "ignorer": ["hitbox"],
  "brillants": ["oeil_gauche", "oeil_droit"],
  "loin_max": 24,
  "animations": {
    "marche": "walk",
    "course": "sprint",
    "attaque": "attack",
    "preparation": "windup",
    "etourdi": "stunned",
    "mort": "death"
  }
}
```

`centre` est soustrait de toutes les positions. `brillants` et `ignorer` prennent des noms de cubes ou de groupes. Sans
`animations`, l'outil garde les animations qui portent déjà un nom reconnu.

Attention au loup reçu : son animation `walk` est un galop (`course`) et `walk2` est la marche (`marche`).

**Ce que l'outil fait**, dans l'ordre : lire ; ignorer ; recentrer ; aplatir les groupes en os ordonnés ; inverser les
signes ; échantillonner à 20 images par seconde toute courbe qui n'est pas linéaire ; **retirer les faces** sans texture,
entièrement transparentes, d'aire nulle, ou entièrement cachées dans les autres cubes du même os ; regrouper les
images identiques et réduire la texture à la plus petite puissance de deux qui suffit ; marquer `loin` les cubes qui
gardent le mieux la silhouette (`loin_max` au plus ; prendre les plus gros laissait l'animal sans pattes) ; mesurer `boite` en jouant toutes les animations ; contrôler ; écrire.

Il finit par un résumé : os, cubes, faces, sommets, sommets de la version simple, taille de la texture, et un
avertissement pour chaque valeur conseillée dépassée. Une expression MoLang, une courbe inconnue ou un cube gonflé
(`inflate`) non géré arrête la conversion avec le nom de l'os en cause.

### 2.5 Dessin dans `reborn-hud` (règles à tenir)

Faits lus dans les sources de Minecraft 26.3 :

- `submitCustomGeometry` **ne sait pas dessiner les contours**. `submitModel(modèle, état, …, outlineColor)` le sait : le
  jeu redessine alors le même modèle dans la passe des contours. Le corps passe donc par `submitModel`.
- `Model.renderToBuffer` et `ModelPart` sont `final`. Notre modèle étend `Model<LivingEntityRenderState>` avec une racine
  vide, calcule ses matrices dans `setupAnim`, et un mixin détourne `renderToBuffer` quand le modèle est à nous.
- Au moment de `submitModel`, la pile contient `scale(-1, -1, 1)` puis `translate(0, -1.501, 0)`. Le dessin commence par
  les défaire : `translate(0, 1.501, 0)`, puis `scale(-1, -1, 1)`. On retrouve Y vers le haut, les pieds à 0.
- `LivingEntityRenderer.submit` finit par `super.submit`, qui dessine **le nom et la laisse**. On ne coupe donc jamais
  cette méthode : on remplace seulement le modèle et la texture passés à `submitModel`.

Obligations :

1. **Seul le corps change.** Nom, laisse, ombre, flammes, rougeur des coups, contours, invisibilité et silhouette du
   Byakugan (`getRenderType` déjà détourné par `LivingEntityRendererByakuganMixin`) restent. Les autres couches de
   l'animal de base (selle, collier) ne sont pas dessinées. Le nom est relevé si le modèle dépasse l'animal de base.
2. **Sommets préparés une fois par os** au rechargement ; **une matrice par os**, réutilisée ; **aucune allocation par
   image** dans notre code (`addVertex` à onze paramètres, tableaux de `float`).
3. **Yeux brillants sans seconde passe** : même texture, même envoi ; seuls les sommets `brillant` reçoivent
   `LightCoordsUtil.FULL_BRIGHT`.
4. Faces de dos éliminées (`RenderTypes.entityCutoutCull`), et même pas envoyées quand la caméra est connue.
5. **Distances** : version détaillée jusqu'à 16 blocs, version simple (cubes `loin`) de 16 à 40, **rien au-delà de 40**.
   Exception : une créature en silhouette Byakugan ou avec un contour reste dessinée en version simple au-delà.
6. **Nombre** : au plus **24** créatures détaillées, les plus proches ; **8** si l'option Particules n'est pas sur
   « Toutes » ou si le mode graphique est « Rapide ». Les autres passent en version simple. Le tri se fait **une fois par
   tick**, jamais par image.
7. **Boîte de visibilité** agrandie à `boite` (`getBoundingBoxForCulling`), taille de l'entité comprise.
8. Avec une animation `mort`, `state.deathTime` est mis à 0 après lecture, pour que le jeu ne couche pas le modèle.
9. Lecture des JSON hors du fil de rendu, échange d'un seul coup à la fin (`ResourceLoader.registerReloadListener`).
   Textures chargées à ce moment-là, pas à la première rencontre.
10. Banc de mesure : `REBORN_CREATURES=banc` affiche dans un monde local 30 cochons, puis 30 créatures, et écrit au
    journal : temps par image, images par seconde, mémoire jetée par image. Seuils au §8.

---

## 3. Fichiers du plugin

```text
plugins/ShinobiCreatures/
  config.yml              réglages techniques, écrits à la main, jamais réécrits par le plugin
  creatures/<id>.yml      une espèce par fichier, jamais réécrits par le plugin
  regles.json             tout ce que le panel règle
  regles.bonne.json       dernière bonne copie
```

### 3.1 `config.yml`

```yaml
version: 1

# Rythme. Les distances sont en blocs, les durées en ticks (20 = 1 s) sauf mention.
ia:
  distance-reveil: 48        # 16 à 96. Plus loin de tout joueur, la créature ne réfléchit plus.
  ticks-reflexion: 10        # 5 à 40. Recherche de cible et de chemin.

apparition:
  zones-par-tick: 3          # 1 à 10
  distance-min: 32           # 24 à 64. Jamais plus près d'un joueur.
  distance-sans-vue: 64      # 24 à 96. Entre les deux, seulement hors de vue.
  essais: 12                 # 1 à 32. Places essayées avant d'abandonner.
  nouvel-essai-secondes: 30  # 10 à 600. Après un abandon.

# Sols des apparitions automatiques à ciel ouvert. Ni planches, ni tuiles, ni pierre : pas de loup sur un toit ou une
# route pavée. Un toit d'herbe ou une cour en terre, eux, ressemblent à la nature : pour un village, tracer une zone
# interdite sur le panel.
sols:
  - GRASS_BLOCK
  - DIRT
  - COARSE_DIRT
  - ROOTED_DIRT
  - PODZOL
  - MYCELIUM
  - MOSS_BLOCK
  - MUD
  - SAND
  - RED_SAND
  - SNOW_BLOCK

# Sols des apparitions souterraines : là où n'arrive aucune lumière du ciel. Une cave en pierre brute ressemble à une
# grotte : là aussi, zone interdite.
sols-souterrains:
  - STONE
  - DEEPSLATE
  - TUFF
  - GRANITE
  - DIORITE
  - ANDESITE
  - GRAVEL
  - DIRT
  - MOSS_BLOCK
  - MUD
  - SAND

staff:
  duree-minutes: 30          # 5 à 120. Vie d'une créature posée par le staff, si l'ordre n'en dit rien.
```

Une valeur hors bornes est ramenée à la borne, avec une ligne au journal.

### 3.2 `creatures/<id>.yml`

`sanglier.yml` :

```yaml
version: 1
nom: Sanglier
pluriel: Sangliers
feminin: false               # pour écrire « 3 sangliers posés »

entite: PIG                  # animal vanilla de base : PIG, WOLF, COW ou POLAR_BEAR
vie: 40                      # 1 à 1000
degats: 8                    # 0 à 60. PV réellement perdus, sans armure ni parade.
vitesse: 0.25                # 0.05 à 0.6
taille: 1.25                 # 0.5 à 3
caractere: neutre            # passif, neutre (riposte) ou agressif

combat:
  detection: 0               # 0 à 32 blocs. Sert au caractère agressif.
  abandon-distance: 24       # 8 à 48 blocs
  abandon-ticks: 400         # 100 à 2400
  poursuite: 1.5             # 1 à 2.5. Multiplie la vitesse en chasse.
  recharge-ticks: 50         # 20 à 200, entre deux coups
  appel-rayon: 0             # 0 à 24 blocs. Les semblables à cette distance viennent aider.
  appel-nombre: 0            # 0 à 7

special:
  type: charge               # aucune, charge ou bond
  degats: 15                 # 0 à 80
  recharge-ticks: 160        # 60 à 1200
  portee-min: 6              # 2 à 24 blocs
  portee-max: 16

animations:                  # durées côté serveur, en ticks
  avertissement: 0
  attaque: 16
  preparation: 20
  charge: 30
  bond: 21
  etourdi: 40                # sonnée après une charge dans un mur

sons:
  ambiance:      { son: entity.pig.ambient, volume: 1.0, hauteur: 0.7 }
  blessure:      { son: entity.pig.hurt, volume: 1.0, hauteur: 0.7 }
  mort:          { son: entity.pig.death, volume: 1.0, hauteur: 0.7 }
  attaque:       { son: entity.pig.hurt, volume: 1.0, hauteur: 0.6 }
  avertissement: { son: "", volume: 1.0, hauteur: 1.0 }

butin: []                    # vide par défaut. Forme : { objet: "nexo:viande", min: 1, max: 2, chance: 0.5 }
```

`loup_blanc.yml` a les mêmes champs, avec ces valeurs : `Loup blanc`, `Loups blancs`, `PIG`, vie 45, dégâts 6, vitesse
0.30, taille 1.1, `agressif`, détection 16, recharge 40, appel 15 blocs et 7 loups, spécial `bond` (dégâts 10, recharge
100, portée 4 à 9), avertissement 48 ticks, sons `entity.wolf.*` à la hauteur 0.8 et `entity.wolf.growl` pour l'attaque et
l'avertissement. Tout le reste est comme le sanglier.

Règles :

- **`degats` est la vraie perte de PV**, quelle que soit la difficulté du serveur : le plugin réécrit le montant dans
  l'événement de dégâts, en priorité `LOWEST`. La garde et la parade de RebornCombat s'appliquent ensuite, inchangées.
- Repère d'équilibre, calculé et non essayé, au corps à corps sans compter le bond : un loup seul met environ 100 s à
  vider 300 PV, trois loups environ 33 s.
- **Pas de chèvre** (`GOAT`) : dans le jeu, son comportement ne passe pas par les objectifs que Paper sait retirer.
  Elle continuerait à foncer et à sauter toute seule.
- Un objet de butin inconnu, en or ou en andésite est refusé, avec une ligne au journal.
- Un fichier abîmé n'éteint **que son espèce**. Elle reste dans la liste du panel avec son `probleme`, et ne peut pas
  être posée.
- Les deux fichiers d'origine ne sont écrits que si le dossier `creatures/` n'existe pas.
- 32 espèces au plus. Relecture : `/shinobicreatures recharger` (permission `shinobicreatures.admin`, op). Les créatures
  déjà présentes gardent leurs anciennes valeurs. L'autre sous-commande est `etat`. Il n'y en a pas d'autre.

### 3.3 `regles.json`

Contenu d'origine :

```json
{
  "schema": 1,
  "version": 1,
  "modifieA": 0,
  "modifiePar": "",
  "pause": true,
  "plafonds": { "joueur": 6, "serveur": 60 },
  "mondes": [],
  "zonesInterdites": [],
  "groupes": [
    {
      "id": "forets",
      "apparitions": [
        { "espece": "sanglier", "quantite": 1, "habitat": "surface", "groupeMin": 1, "groupeMax": 3, "repeuplementMin": 10 }
      ]
    },
    {
      "id": "taigas",
      "apparitions": [
        { "espece": "loup_blanc", "quantite": 0.2, "habitat": "surface", "groupeMin": 2, "groupeMax": 4, "repeuplementMin": 20 }
      ]
    },
    {
      "id": "neige",
      "apparitions": [
        { "espece": "loup_blanc", "quantite": 0.2, "habitat": "surface", "groupeMin": 2, "groupeMax": 4, "repeuplementMin": 20 }
      ]
    }
  ]
}
```

| Champ | Bornes | Sens |
|---|---|---|
| `version` | entier, +1 à chaque changement | numéro des réglages. La **pause ne le change pas** |
| `modifieA`, `modifiePar` | ms Unix, 40 caractères | dernier changement |
| `pause` | booléen | vrai : aucune apparition automatique. Les créatures présentes restent |
| `plafonds.joueur` | 0 à 15 | créatures automatiques à moins de 64 blocs d'un joueur |
| `plafonds.serveur` | 0 à 120 | créatures automatiques sur tout le serveur |
| `mondes` | 20 noms au plus | mondes où la faune apparaît toute seule. Vide : nulle part |
| `zonesInterdites` | 50 au plus | `{ "nom", "monde", "x1", "z1", "x2", "z2" }`, toute la hauteur. `nom` : 1 à 40 caractères. Coordonnées entières, ± 30 000 000. La faune n'y apparaît pas et n'y chasse personne (§3.4) |
| `groupes[].id` | liste fermée ci-dessous | un groupe absent n'a aucune apparition |
| `apparitions` | 8 par groupe, une par espèce | |
| `quantite` | 0,05 à 10 | groupes d'animaux par zone de 64 × 64, en moyenne. Une décimale est une chance, tirée à chaque échéance. **Rare 0,2 ; Normal 1 ; Commun 3** |
| `habitat` | `surface`, `souterrain` | souterrain : aucune lumière du ciel |
| `groupeMin`, `groupeMax` | 1 à 8, min ≤ max | taille d'un groupe |
| `repeuplementMin` | 1 à 1 440 | minutes entre deux échéances d'une zone, et avant qu'une zone vidée se repeuple |

**Groupes de biomes** (le premier qui correspond gagne, dans cet ordre ; la liste est figée en version 1) :

| Id | Nom montré | Le nom du biome contient |
|---|---|---|
| `nether` | Nether | nether, crimson, warped, soul_sand, basalt |
| `end` | End | the_end, end_ |
| `grottes` | Grottes | cave, deep_dark |
| `oceans` | Océans | ocean |
| `rivieres` | Rivières et plages | river, beach, shore |
| `savanes` | Savanes | savanna |
| `jungles` | Jungles | jungle |
| `deserts` | Déserts et badlands | desert, badlands |
| `marais` | Marais | swamp |
| `montagnes` | Montagnes | peaks, slopes, hills, meadow, grove |
| `taigas` | Taïgas | taiga |
| `neige` | Neige | snowy, frozen, ice |
| `forets` | Forêts | forest, garden |
| `plaines` | Plaines | plains |
| `autres` | Autres | tout le reste |

**Sauvegarde sûre.** Écrire `regles.json.tmp`, forcer l'écriture sur le disque, copier l'ancien `regles.json` valable
vers `regles.bonne.json`, puis renommer d'un seul coup. L'écriture se fait hors du fil principal, une à la fois ; une
écriture en attente est finie à l'arrêt du serveur.

**Lecture au démarrage.** Fichier absent : contenu d'origine. Fichier abîmé ou hors bornes : il est renommé
`regles.abime-<date>.json`, puis `regles.bonne.json` est essayé. Si elle est abîmée aussi, le plugin démarre avec le
contenu d'origine, donc **sans créatures**. Dans les deux cas, `alerte` le dit au panel. Le plugin démarre toujours.

### 3.4 Règles de fonctionnement du plugin

- `plugin.yml` : `depend: [ShinobiCore]`, `softdepend: [RebornConsole]`, une commande `shinobicreatures`.
- **Marque.** Trois clés dans le `PersistentDataContainer` : `shinobicreatures:espece` (texte),
  `shinobicreatures:origine` (`auto` ou `staff`), `shinobicreatures:fin` (ms Unix, 0 sinon). Le plugin ne modifie, ne
  compte et ne retire **que** des entités qui portent `shinobicreatures:espece`.
- Apparition par `CreatureSpawnEvent.SpawnReason.CUSTOM`, entité non persistante. Un redémarrage ou un morceau de terrain
  déchargé l'enlève. Une laisse ou une étiquette marche, mais ne rend pas la créature permanente.
- Interdits sur nos créatures : reproduction, selle, nourrissage, apprivoisement, transformation (la foudre change un
  cochon). Expérience à 0.
- **Cible permise**, relue avant de viser, pendant la chasse, et au moment du coup. Il faut : même monde, joueur vivant,
  `EtatService.get()` présent, `peutCibler(creature, joueur, Set.of())` vrai, `!etat.ko()`, `cadre` hors de `DUEL` et
  `PRISON`, `controle` hors de `PORTE`, `ENTRAVE`, `CONTROLE` et `CORPS_VIDE`. **Service absent : aucune attaque.** Le KO
  se vérifie à part, car `peutCibler` accepte un joueur à terre. Dans un monde en difficulté « paisible », le jeu annule
  tout dégât d'animal : personne n'est visé.
- Quand la cible n'est plus permise : la créature arrête tout, charge et bond compris, s'éloigne, et ne vise plus
  personne pendant 8 s. Elle émet `EntityTargetLivingEntityEvent` avant de viser : une annulation est respectée. Une
  charge qui met le joueur à terre ne le projette pas.
- **Zones interdites**, pour une créature automatique : elle n'y apparaît pas, n'y entre pas d'elle-même et n'y vise
  personne. Joueur ou créature dedans : la chasse s'arrête aussitôt, charge et bond compris. Frappée depuis une zone, elle
  s'éloigne. Prise à l'intérieur (zone tracée autour d'elle, élan), elle marche vers le bord le plus proche ; toujours
  dedans après 60 s, elle est retirée dès que personne ne la voit. Une créature du staff ignore les zones.
- **Sols.** Une liste à ciel ouvert, une autre sous terre (§3.1). La pierre n'est que dans la seconde : à ciel ouvert, c'est
  souvent un toit ou une route, donc un sommet de roche nue reste vide. Un toit d'herbe, une cour en terre ou une cave en
  pierre brute ne se distinguent pas de la nature : seule une zone interdite les protège.
- **RebornCombat inchangé.** Étourdie (`isAware()` faux), la créature n'agit plus et le client reçoit l'action 6.
- **Chemins.** Chercher un chemin est ce qui coûte le plus cher au serveur. En chasse, une créature n'en cherche un que si
  le joueur a bougé de plus d'un bloc ; si aucun chemin ne finit à une case de lui (perché, porte fermée), pas avant 2 s. Les créatures
  réfléchissent chacune à leur tour, même quand toute une meute lâche sa cible au même instant.
- **Un coup ne traverse rien** : coup, charge et bond demandent que la créature voie le joueur au moment de toucher.
- **Comptage léger.** Un registre des créatures vivantes, rangé par case de 64 × 64. Le plafond par joueur se vérifie
  **seulement au moment d'une apparition** : on compte à moins de 64 blocs de la place, puis à moins de 64 blocs de chaque
  joueur proche de la place (ses animaux peuvent être de l'autre côté). Chaque compte ne lit que 9 cases. Aucune boucle régulière ne compare toutes les créatures à tous les joueurs.
- **Réveil.** Une fois par seconde, le plugin note les cases occupées par les joueurs. Une créature sans joueur à moins de
  48 blocs ne réfléchit plus. Une créature automatique sans joueur à moins de 128 blocs pendant 60 s est retirée.
- **Repeuplement.** Chaque zone a une échéance par espèce, tous les `repeuplementMin`. À chaque échéance, un tirage neuf dit
  combien de groupes elle doit avoir : il en manque, on en pose ; il y en a trop, les plus anciens s'en vont. Sans ces
  départs, une zone occupée garderait tout ce qu'elle a tiré, et « Rare » finirait en « un groupe partout » en deux heures.
  Un groupe ne part que si personne ne voit aucun de ses animaux, s'il est au calme, et si aucun n'est en laisse ou nommé.
  Impossible de poser ou de retirer : nouvel essai 30 s plus tard avec le **même** tirage, jusqu'à l'échéance suivante.
- Une zone vidée attend `repeuplementMin`, **quelle que soit la raison** : chasse, retrait par le staff, éloignement.
  Enregistrer un réglage ne réveille aucune zone : il s'applique à la prochaine échéance de chacune. Au démarrage et à la
  fin d'une pause, chaque zone reçoit une échéance au hasard entre 0 et `repeuplementMin`.
- **Créatures du staff.** Comptées à part : 8 par ordre, 16 présentes en tout. Vie limitée (30 min par défaut). Jamais
  retirées par un plafond. Leur mort ne compte pas pour une zone.
- Toute valeur reçue du panel est contrôlée **de nouveau** ici, avec les mêmes bornes que l'API.

---

## 4. Pont panel

Le pont s'ajoute à `POST /v1/game/console/echange`. Rien ne change pour la console : même boucle, même secret, même
signature, protocole `1`. Il est **général** (un « module » par plugin) ; `creatures` est le premier.

### 4.1 Réponse de l'API : objet `pont`, toujours présent

```json
{
  "commandes": [],
  "maintenant": 1798286400000,
  "ecoute": false,
  "depuis": 0,
  "prochainMs": 1000,
  "pont": {
    "version": 1,
    "suivis": [{ "module": "creatures", "empreinte": "12-1-my4daio0" }],
    "ordres": [
      {
        "id": "0f4a4f0e-0f7c-4a38-9a51-0c5b7a1f2d11",
        "module": "creatures",
        "action": "apparaitre",
        "donnees": { "espece": "loup_blanc", "nombre": 3, "dureeMin": 30, "lieu": { "type": "joueur", "uuid": "7c1f0a52-3d0b-4c8e-9f0e-6a1f2b3c4d5e", "distance": 12 } },
        "acteur": "Pseudo",
        "expireA": 1798286430000
      }
    ]
  }
}
```

- `suivis` : modules que quelqu'un regarde en ce moment. `empreinte` : celle du détail que l'API possède, ou `null`.
- `prochainMs` vaut 1 000 si la console est regardée, si un module est suivi, ou si un ordre attend ; sinon 5 000.
  `ecoute` ne parle toujours que des lignes de console.
- `ordres` : 20 au plus, et 128 Ko au plus en tout (un seul passe toujours) ; la suite attend l'échange suivant, car
  RebornConsole refuse une réponse de plus de 256 Ko. Un ordre est redonné à chaque échange jusqu'à son résultat.

### 4.2 Requête du plugin : objet `pont`, seulement s'il a été proposé

```json
{
  "protocole": 1,
  "session": "5b0c1f0e-6a55-4b5e-8a8e-2f6f2d0f7a10",
  "etat": {},
  "lignes": [],
  "resultats": [],
  "pont": {
    "version": 1,
    "ageMs": 400,
    "modules": [
      { "module": "creatures", "version": "1.0.0", "empreinte": "12-1-my4daio0", "etat": {}, "detail": {} }
    ],
    "resultats": [
      { "id": "0f4a4f0e-0f7c-4a38-9a51-0c5b7a1f2d11", "etat": "faite", "detail": "3 loups blancs posés près de Pseudo." }
    ]
  }
}
```

- RebornConsole 1.1.0 envoie `pont` **seulement si la dernière réponse en contenait un**. Il l'oublie à la première
  erreur, comme `ecoute`. Le premier échange n'en a donc jamais.
- **Au démarrage**, les échanges partent bien avant le premier tic du serveur : les mondes se chargent, les autres plugins
  ne sont pas là. Tant qu'aucun relevé n'a été fait, `pont` vaut `{ "version": 1, "pret": false, "resultats": [] }`, sans
  `modules`. L'API ne conclut alors ni « trop ancien » ni « pas installé ».
- `ageMs` : âge du relevé envoyé, une seconde au plus quand tout va bien. Les échanges partent d'un fil à part : si le fil
  principal se fige, ils continuent avec le même relevé, et c'est cet âge qui le dit. Absent ou illisible : 0.
- `modules` : tous les modules branchés, 8 au plus, même si personne ne regarde. `etat` n'est joint que si le module est
  suivi. `detail` n'est joint que si, en plus, son empreinte diffère de celle donnée par l'API.
- `etat` : 16 Ko au plus. `detail` : 48 Ko au plus. Au-delà, RebornConsole le retire et l'écrit **une fois** au journal.
- `resultats` : 50 au plus. Un résultat reste en file jusqu'à une réponse valable de l'API.
- Les lignes de console prennent la place qui reste sous `CORPS_MAX`.

**Résultats** (`etat`) : `faite`, `refusee` (règle ou plafond), `inconnue` (module ou action inconnus), `mal_ecrite`
(champ invalide), `erreur`. `detail` : une phrase en français, 200 caractères au plus, montrée telle quelle au staff.

### 4.3 Expiration et non-rejeu

- L'API donne **30 s** à un ordre. Le plugin ne se fie pas à son horloge : `reste = expireA − maintenant`, 30 s au plus,
  compté depuis l'envoi de la requête, comme pour les commandes.
- L'échéance est relue sur le fil principal, juste avant d'agir. Trop tard : `refusee`, « Ordre arrivé trop tard. »
- Un identifiant déjà vu n'est **jamais** rejoué (même mémoire de 500 que les commandes).
- Serveur redémarré (nouvelle `session`) : la file est vidée. Côté API, un ordre jamais remis finit `expiree` ; un ordre
  remis sans résultat finit `sans_reponse` 15 s après son échéance.
- `commandes: false` dans la configuration de RebornConsole coupe **aussi** les ordres : `refusee`, « Les ordres du panel
  sont coupés sur ce serveur. » L'état continue de partir.

### 4.4 État du module `creatures` (léger)

```json
{
  "pause": true,
  "versionRegles": 12,
  "presentes": { "auto": 14, "staff": 3 },
  "especes": [
    { "id": "sanglier", "auto": 10, "staff": 0 },
    { "id": "loup_blanc", "auto": 4, "staff": 3 }
  ],
  "joueurs": [
    { "uuid": "7c1f0a52-3d0b-4c8e-9f0e-6a1f2b3c4d5e", "pseudo": "Pseudo", "monde": "world", "autour": 2 }
  ],
  "alerte": null
}
```

`joueurs` : 200 au plus, sans coordonnées. La liste s'arrête avant, vers 110 joueurs, si l'état approchait les 16 Ko du
§4.8. `autour` : créatures à moins de 64 blocs. `alerte` : phrase ou `null`.
RebornConsole appelle cette lecture sur le fil principal, une fois par seconde au plus, et seulement si le module est
suivi.

### 4.5 Détail du module `creatures` (réglages et catalogue)

```json
{
  "regles": {
    "version": 12,
    "modifieA": 1798286000000,
    "modifiePar": "Pseudo",
    "plafonds": { "joueur": 6, "serveur": 60 },
    "mondes": ["world"],
    "zonesInterdites": [{ "nom": "Village", "monde": "world", "x1": -200, "z1": -200, "x2": 200, "z2": 200 }],
    "groupes": [
      { "id": "forets", "apparitions": [{ "espece": "sanglier", "quantite": 1, "habitat": "surface", "groupeMin": 1, "groupeMax": 3, "repeuplementMin": 10 }] }
    ]
  },
  "catalogue": {
    "especes": [
      { "id": "sanglier", "nom": "Sanglier", "pluriel": "Sangliers", "feminin": false, "caractere": "neutre", "vie": 40, "degats": 8, "probleme": null }
    ],
    "groupes": [{ "id": "forets", "nom": "Forêts" }],
    "mondes": ["world", "world_nether"]
  },
  "limites": { "parOrdre": 8, "staff": 16 }
}
```

`catalogue.groupes` contient les 15 groupes, dans l'ordre du §3.3. `regles.groupes` n'a que ceux qui ont une apparition.
L'**empreinte** est un texte de 64 caractères au plus qui change dès que le détail change : `<version des
réglages>-<numéro de lecture du catalogue>-<démarrage>`. Une espèce relue, ou un monde chargé ou déchargé, augmente le
deuxième nombre. `démarrage` est l'heure de démarrage du plugin, en base 36 : un fichier d'espèce changé serveur éteint
laisse les deux premiers nombres pareils, et une page restée ouverte garderait l'ancien détail.

### 4.6 Ordres du module `creatures`

| `action` | `donnees` | Résultat `faite` |
|---|---|---|
| `apparaitre` | `espece` ; `nombre` 1 à 8 ; `dureeMin` 5 à 120 (30 si absent) ; `lieu` | « 3 loups blancs posés près de Pseudo. » |
| `retirer` | `espece` : id ou `null` (toutes) ; `origine` : `toutes`, `auto` ou `staff` | « 14 créatures retirées. » |
| `pause` | `pause` : booléen | « Apparitions en pause. » ou « Apparitions relancées. » |
| `plafonds` | `versionBase` ; `joueur` 0 à 15 ; `serveur` 0 à 120 | « Plafonds enregistrés : 6 par joueur, 60 sur le serveur. » |
| `mondes` | `versionBase` ; `mondes` ; `zonesInterdites` (les deux listes entières) | « Mondes et zones enregistrés. » |
| `regles` | `versionBase` ; `groupes` (la liste entière) | « Réglages enregistrés (version 13). » |

`lieu` a deux formes :

- `{ "type": "joueur", "uuid": "…", "distance": 12 }`, distance 6 à 32, 12 si absente. Placées en rond autour du joueur.
- `{ "type": "endroit", "monde": "world", "x": 120, "y": 70, "z": -45 }`, entiers. `y` peut être `null` : le sol le plus
  haut à cet endroit.

Le staff pose où il veut, y compris dans un monde non autorisé ou une zone interdite : c'est un geste voulu, pour une
scène. Il faut seulement un sol plein, de la place, et un terrain **déjà chargé**. S'il n'y a de place que pour une
partie, l'ordre est `faite` et le dit : « 2 loups blancs posés sur 3 : pas assez de place. » Pareil si la limite du staff
est atteinte en route : « 2 loups blancs posés sur 8 : limite de 16 créatures posées par le staff. »

Un nom de monde fait 128 caractères au plus. L'API remet les coins d'une zone dans l'ordre (`x1` ≤ `x2`, `z1` ≤ `z2`).

`versionBase` est la version des réglages que la page affichait. Si elle ne correspond plus, rien ne change.
`plafonds`, `mondes` et `regles` augmentent chacun la version de 1. Baisser un plafond ne retire aucune créature.

**Refus du plugin**, mot pour mot :

| Cas | `etat` | `detail` |
|---|---|---|
| Joueur parti | `refusee` | Ce joueur n'est plus en ligne. |
| Joueur en sélection, à la Douane, en cinématique | `refusee` | Ce joueur n'est pas en jeu pour l'instant. |
| Plafond du staff | `refusee` | Limite atteinte : 16 créatures posées par le staff. |
| Espèce inconnue ou en panne | `refusee` | Cette créature n'est pas disponible sur ce serveur. |
| Monde inconnu | `refusee` | Ce monde n'existe pas sur ce serveur. |
| Terrain non chargé | `refusee` | Personne n'est près de cet endroit : le terrain n'est pas chargé. |
| Aucune place | `refusee` | Pas de place libre à cet endroit. |
| Réglages changés entre-temps | `refusee` | Quelqu'un a changé les réglages entre-temps. Recharge la page. |
| Disque plein, fichier bloqué | `erreur` | Réglages non enregistrés : le fichier n'a pas pu être écrit. |
| Champ manquant ou hors bornes | `mal_ecrite` | Le champ en cause et ses bornes. |

Pour `plafonds`, `mondes` et `regles`, le résultat est rendu après la mise en mémoire et **l'écriture sur le disque**
réussie. En cas d'échec, l'ancien réglage revient. Le résultat est donc rendu plus tard (voir `ResultatOrdre` au §4.8).

### 4.7 Compatibilité

| API | RebornConsole | Ce qui se passe |
|---|---|---|
| ancienne | 1.0.0 | comme aujourd'hui |
| **nouvelle** | **1.0.0** | le plugin ignore `pont` (Gson). La console marche. La page dit de mettre RebornConsole à jour |
| **ancienne** | **1.1.0** | aucune réponse n'a de `pont` : le plugin n'en envoie jamais. La console marche |
| nouvelle | 1.1.0 | tout marche |
| nouvelle, puis retour à l'ancienne | 1.1.0 | un seul échange refusé (400) ; `pont` est oublié ; l'essai suivant, 5 s après, passe |

Dans l'API, `pont` est un objet **facultatif** du DTO (`forbidNonWhitelisted` refuse tout champ non déclaré), lu champ
par champ avec la même tolérance que le reste : un module illisible est écarté seul, l'échange répond toujours 200. Dans
RebornConsole, un `pont` illisible est traité comme absent, sans perdre les commandes ni les lignes.

**Ordre de mise en ligne : l'API d'abord**, puis RebornConsole 1.1.0 et ShinobiCreatures, puis la page.

### 4.8 Interface Java exposée par RebornConsole

Paquet `fr.reborn.console.pont`. Il n'utilise que Bukkit et Gson, tous deux fournis par le serveur, et **aucune autre
classe** de RebornConsole.

```java
package fr.reborn.console.pont;

import org.bukkit.plugin.Plugin;

/** Relais vers le panel, trouvé par le ServicesManager de Bukkit. Toutes les méthodes : fil principal. */
public interface PontPanel {

    /** Branche un module. Un module du même nom est remplacé. Débranché tout seul si le plugin s'arrête. */
    void brancher(Plugin proprietaire, ModulePanel module);

    void debrancher(ModulePanel module);

    /** Vrai si la dernière réponse de l'API est valable et contenait un pont. */
    boolean relie();
}
```

```java
package fr.reborn.console.pont;

import com.google.gson.JsonObject;
import java.util.concurrent.CompletionStage;

/** Ce qu'un plugin montre au panel, et les ordres qu'il accepte. Toutes les méthodes : fil principal, sans attente. */
public interface ModulePanel {

    /** Nom du module dans l'échange : {@code [a-z][a-z0-9_]{1,31}}. Ne change jamais. */
    String nom();

    /** Version du plugin, 32 caractères au plus. */
    String version();

    /** État léger, 16 Ko au plus. Appelé une fois par seconde au plus, seulement si quelqu'un regarde. */
    JsonObject etat();

    /** Change dès que {@link #detail()} change. 64 caractères au plus. */
    String empreinte();

    /** Réglages et catalogue, 48 Ko au plus. Appelé seulement si l'API n'a pas cette empreinte. */
    JsonObject detail();

    /**
     * Exécute un ordre ni expiré ni déjà vu. Le résultat peut arriver plus tard, de n'importe quel fil. Une exception, ou
     * rien au bout de 10 s, devient {@code erreur}.
     */
    CompletionStage<ResultatOrdre> executer(OrdrePanel ordre);
}
```

```java
package fr.reborn.console.pont;

import com.google.gson.JsonObject;

/** Un ordre du panel. {@code donnees} n'est jamais null ; il vient du réseau et reste à contrôler. */
public record OrdrePanel(String id, String action, JsonObject donnees, String acteur) {}
```

```java
package fr.reborn.console.pont;

/** Issue d'un ordre. {@code detail} : phrase en français montrée au staff, coupée à 200 caractères. */
public record ResultatOrdre(Etat etat, String detail) {

    public enum Etat { FAITE, REFUSEE, INCONNUE, MAL_ECRITE, ERREUR }

    public static ResultatOrdre faite(String detail) { return new ResultatOrdre(Etat.FAITE, detail); }

    public static ResultatOrdre refusee(String raison) { return new ResultatOrdre(Etat.REFUSEE, raison); }

    public static ResultatOrdre inconnue(String action) {
        return new ResultatOrdre(Etat.INCONNUE, "Ordre inconnu de ce serveur : " + action + ".");
    }

    public static ResultatOrdre malEcrite(String detail) { return new ResultatOrdre(Etat.MAL_ECRITE, detail); }

    public static ResultatOrdre erreur(String detail) { return new ResultatOrdre(Etat.ERREUR, detail); }
}
```

- L'`etat` part en minuscules : `faite`, `refusee`, `inconnue`, `mal_ecrite`, `erreur`.
- RebornConsole enregistre `PontPanel` au **début** de `onEnable`, avant de lire ses réglages : un module se branche même
  si la liaison n'est pas configurée.
- Chaque ordre exécuté laisse une ligne dans la console : « [panel] Pseudo : creatures apparaitre ». Les détails passent
  par le même masquage que les lignes.
- RebornConsole reste indépendant de ShinobiCore et de ShinobiCreatures.

**Côté ShinobiCreatures**, tout ce qui cite `fr.reborn.console.pont` tient dans une seule classe (`PontCreatures`),
chargée seulement si le plugin `RebornConsole` est actif **et** si le service existe. Sans lui, ou avec la 1.0.0, le
plugin marche avec ses fichiers.

**Compilation.** Un petit module Maven, `minecraft/shinobi/PanelPont`, compile ces quatre fichiers **depuis la source de
RebornConsole** : `sourceDirectory` vaut `../../plugin-console/src/main/java`, limité par `<include>` à
`fr/reborn/console/pont/**`. ShinobiCreatures en dépend en `provided`. Ces classes ne doivent **jamais** finir dans le jar
de ShinobiCreatures : deux copies ne seraient pas le même type, et le service resterait introuvable. Ce montage a été
essayé hors ligne le 26/12 avec un exemple réduit : il compile, et les classes restent hors du jar.

---

## 5. API et page du panel

### 5.1 Capacités (`apps/api/src/auth/capacites.ts`)

| Capacité | Libellé exact | Grades |
|---|---|---|
| `creatures.voir` | Voir les créatures et les mettre en pause | Animateur, Game designer, Développeur, Modérateur, Responsable, Administrateur, Propriétaire |
| `creatures.poser` | Faire apparaître et retirer des créatures | Animateur, Modérateur, Responsable, Administrateur, Propriétaire |
| `creatures.regler` | Régler les apparitions des créatures | Game designer, Développeur, Responsable, Administrateur, Propriétaire |

- `LIBELLES_CAPACITES` (`auth/grades.ts`) et le tableau `ATTENDU` (`auth/capacites.spec.ts`) suivent.
- Phrase ajoutée aux descriptions de grade. Animateur et Modérateur : « Fait apparaître et retire des créatures. » ; Game
  designer et Développeur : « Règle les apparitions des créatures. » ; Responsable : « Fait apparaître les créatures et
  règle leurs apparitions. » Administrateur et Propriétaire : rien à ajouter.
- Ces capacités ne passent **pas** par `voitServeur` de la console, où Animateur et Game designer n'ont aucun serveur :
  qui a `creatures.voir` voit tous les serveurs connus.
- **Double authentification** pour tout changement, pause comprise (`manqueDoubleAuth`, `refusDoubleAuth`). Lire n'en
  demande pas.

### 5.2 Routes

Toutes sous **`/v1/admin/creatures`**, avec `JwtAuthGuard`, `RolesGuard` et `@ExigeCapacite`.

> La demande de départ disait `/v1/staff/…`. Dans ce dépôt, `/v1/staff/*` est réservé au **bot Discord** (signé, sans
> compte), et le panel passe par `/v1/admin/*`, où un essai automatique (`capacites.routes.spec.ts`) vérifie que chaque
> route a une capacité. Le contrat suit le dépôt.

| Méthode et chemin | Capacité | Corps |
|---|---|---|
| `GET /` | `creatures.voir` | |
| `GET /:serveur?empreinte=…` | `creatures.voir` | `Cache-Control: no-store` |
| `GET /:serveur/ordres?limite=20` | `creatures.voir` | limite 1 à 100 |
| `POST /:serveur/pause` | `creatures.voir` | `{ "pause": true }` |
| `POST /:serveur/apparaitre` | `creatures.poser` | `donnees` du §4.6 |
| `POST /:serveur/retirer` | `creatures.poser` | `donnees` du §4.6, plus `confirme` |
| `POST /:serveur/plafonds` | `creatures.regler` | `donnees` du §4.6 |
| `POST /:serveur/mondes` | `creatures.regler` | `donnees` du §4.6 |
| `POST /:serveur/regles` | `creatures.regler` | `donnees` du §4.6 |

**`GET /`**

```json
{
  "raison": null,
  "serveurs": [
    { "id": "dev", "enLigne": true, "derniereNouvelle": 1798286400000, "installation": "oui", "versionPlugin": "1.0.0" }
  ]
}
```

`raison` : `null`, `a_activer` ou `a_refaire` (double authentification). Les droits, eux, viennent des capacités du
compte, comme partout dans le panel.

| `installation` | Quand |
|---|---|
| `oui` | le module `creatures` est branché |
| `absent` | RebornConsole parle le pont, sans module `creatures` |
| `console_ancienne` | trois échanges de suite sans `pont` alors que l'API le propose |
| `inconnu` | serveur jamais vu depuis le démarrage de l'API, moins de trois échanges, ou serveur en plein démarrage (`pret: false`, §4.2) |

**`GET /:serveur`** — l'appeler, c'est regarder (pendant 10 s). La page le demande chaque seconde.

```json
{
  "enLigne": true,
  "derniereNouvelle": 1798286400000,
  "installation": "oui",
  "versionPlugin": "1.0.0",
  "retardMs": 400,
  "etatA": 1798286399600,
  "etat": null,
  "empreinte": "12-1-my4daio0",
  "detail": null,
  "ordres": []
}
```

- `retardMs` : `ageMs` du dernier échange. Au-delà de 5 000, le jeu est figé ou très ralenti, même si `enLigne` est vrai.
- `etat` : objet du §4.4, ou `null` s'il n'est pas encore arrivé. Hors ligne : dernier état connu, daté par `etatA`, l'heure
  où le serveur l'a relevé (arrivée moins `ageMs`).
- `etat.joueurs` est **vide** pour un grade sans `creatures.poser` (Game designer, Développeur) : la liste ne sert qu'à
  choisir près de qui poser une créature. Le pseudo visé reste lisible dans le résumé d'un ordre.
- `detail` : objet du §4.5. Il vaut `null` si `empreinte` est celle que la page a donnée (elle garde le sien) ; il vaut
  `null` avec `empreinte: null` tant que le serveur ne l'a pas envoyé : la page oublie alors le sien.
- `ordres` : les 10 derniers, plus récent d'abord, même forme que ci-dessous.

**`GET /:serveur/ordres`**

```json
{
  "ordres": [
    {
      "id": "0f4a4f0e-0f7c-4a38-9a51-0c5b7a1f2d11",
      "action": "apparaitre",
      "resume": "Faire apparaître 3 loups blancs près de Pseudo",
      "acteur": "Pseudo",
      "t": 1798286400000,
      "etat": "faite",
      "detail": "3 loups blancs posés près de Pseudo."
    }
  ]
}
```

`etat` : `attente`, `remise`, `faite`, `refusee`, `inconnue`, `mal_ecrite`, `erreur`, `expiree`, `sans_reponse`, avec le
même sens que pour la console.

**Tous les `POST`** répondent `201` avec `{ "id": "…", "action": "apparaitre", "expireA": 1798286430000 }`. La page suit
ensuite l'ordre dans `ordres`.

### 5.3 Contrôles, dans cet ordre

1. Capacité (403).
2. Forme et bornes (400), par le DTO, donc avant tout le reste.
3. Serveur connu (404).
4. Double authentification (403).
5. Débit (429).
6. Confirmation (409).
7. Serveur en ligne, module installé (409), place dans la file (429).
8. Espèce du catalogue, monde connu (400), version des réglages (409).
9. **Journal** (503).
10. Le serveur est encore là, même session (409), puis mise en file.

| Code | `code` | Message |
|---|---|---|
| 400 | | Phrase qui nomme le champ : « nombre : de 1 à 8. » |
| 403 | `DOUBLE_AUTH_REQUISE` (avec `raison`) | celui de `refusDoubleAuth` |
| 404 | | Serveur introuvable. |
| 409 | `CONFIRMATION_REQUISE` | Toutes les créatures vont être retirées : confirme pour continuer. |
| 409 | `HORS_LIGNE` | Ce serveur est hors ligne : rien n'est parti. |
| 409 | `REDEMARRE` | Ce serveur vient de redémarrer : rien n'est parti. |
| 409 | `NON_INSTALLE` | Créatures n'est pas installé sur ce serveur. |
| 409 | `ETAT_INCONNU` | Les réglages de ce serveur ne sont pas encore arrivés : réessaie dans quelques secondes. |
| 409 | `REGLAGES_CHANGES` | Quelqu'un a changé les réglages entre-temps. Recharge la page. |
| 429 | `TROP_DE_DEMANDES` | 20 ordres par minute au plus : réessaie dans 12 s. |
| 503 | `JOURNAL_INDISPONIBLE` | Journal indisponible : rien n'est parti. |

- `CONFIRMATION_REQUISE` : seulement pour `retirer` avec `espece: null`, sans `confirme: true`.
- `NON_INSTALLE` : `installation` vaut `absent` ou `console_ancienne`. `ETAT_INCONNU` : elle vaut `inconnu`, ou l'ordre a
  besoin du détail et il n'est pas arrivé. `pause` et « tout retirer » n'en ont pas besoin.
- **Débit** : 20 ordres par minute et par compte, tous serveurs confondus. La pause a son propre compteur, 10 par minute,
  pour rester possible en urgence. File : 20 ordres en attente au plus par serveur.
- Vérifier `ETAT_INCONNU` et `REGLAGES_CHANGES` ici évite un aller-retour ; le plugin vérifie quand même.

### 5.4 Journal

L'entrée est écrite **avant** l'envoi, par `audit.logStrict`. Si elle échoue, l'ordre ne part pas. Les écritures du pont
et celles de la console passent par **la même file** : chaque entrée porte le hachage de la précédente.

| `action` | Libellé dans le panel | `metadata` |
|---|---|---|
| `creatures.apparaitre` | Créatures posées | `id`, `resume`, `espece`, `nombre`, `dureeMin`, `lieu` |
| `creatures.retirer` | Créatures retirées | `id`, `resume`, `espece`, `origine` |
| `creatures.pause` | Apparitions en pause ou relancées | `id`, `resume`, `pause` |
| `creatures.plafonds` | Plafonds de créatures changés | `id`, `resume`, `versionBase`, `changements` |
| `creatures.mondes` | Mondes des créatures changés | `id`, `resume`, `versionBase`, `changements` |
| `creatures.regles` | Apparitions de créatures changées | `id`, `resume`, `versionBase`, `changements` |
| `creatures.issue` | Issue d'un ordre sur les créatures | `id`, `action`, `issue`, `detail` |

`targetEntity` vaut `creatures:<serveur>`. `source` vaut `panel`, et `system` pour `creatures.issue`. `changements` est
une liste de 60 lignes au plus, `{ "champ": "Forêts, Sanglier : quantité", "avant": "1", "apres": "3" }`, calculée par
l'API entre le détail connu et la demande. Un `lieu` près d'un joueur garde son pseudo, pas ses coordonnées.

### 5.5 Organisation côté API

- `apps/api/src/pont/` : `PontService` général (modules, états, file d'ordres, échéances, issues) et la lecture tolérante
  de `pont`. Il ne sait rien des créatures.
- `apps/api/src/creatures/` : contrôleur, DTO, règles (bornes, résumés, `changements`).
- `ConsoleService.echanger` appelle `PontService` pour lire `dto.pont` et remplir `reponse.pont`. Un nouveau `session`
  vide la file du pont et oublie état et détail. `ConsoleTachesService` solde aussi les ordres échus.
- Tout tient en mémoire, comme la console. Aucune migration de base de données.

### 5.6 Page « Créatures »

`/creatures`, groupe **Serveur**, entre Console et Fichiers, raccourci `r`, capacité `creatures.voir`, phrase « Voir la
faune, faire apparaître, mettre en pause. ». Même modèle que la page Console : choix du serveur en tête (`?serveur=dev`),
message de double authentification avec son bouton, règles de `docs/design/PANEL_V3.md` §4 et §8.

- **En tête** : créatures présentes, posées par le staff, plafonds, « En marche » ou « En pause », heure du dernier état,
  et le bouton « Mettre en pause » ou « Relancer ». `alerte`, s'il y en a une, en bandeau.
- **Onglet « En jeu »** : nombre par espèce, avec « Retirer » ; « Tout retirer » avec confirmation. Formulaire : espèce,
  nombre, lieu (près d'un joueur présent, ou monde et coordonnées), durée. Le bouton dit ce qu'il fait : « Faire
  apparaître 3 loups blancs ».
- **Onglet « Apparitions »** : une ligne par groupe de biomes ; au toucher, un tiroir avec ses créatures : Rare, Normal,
  Commun (valeur exacte dans « Plus de réglages »), habitat, taille de groupe, repeuplement. Un seul bouton
  « Enregistrer » pour tout l'onglet. Puis les plafonds, les mondes autorisés et les zones interdites. Au-dessus de 8 par
  joueur, la page prévient : « Au-delà de 8, les petits PC souffrent. »
- **Suivi d'un ordre** : « Envoi », puis la phrase du serveur. Sans issue après 45 s, ou si la réponse à l'envoi se perd :
  « Sans réponse », avec la consigne de vérifier avant de recommencer (l'ordre est peut-être parti).
- **Réseau faible** : une lecture dure 8 s au plus, un envoi 15 s. Un raté isolé ne ferme rien ; deux de suite, un délai
  dépassé ou un refus ferment les boutons.
- **Ouverture de la page** : l'état gardé par l'API peut dater de la veille. Tant que le neuf n'est pas là, il est grisé avec
  « Mise à jour en cours ». La pause est proposée même sans aucun état.
- **Réglages changés par quelqu'un d'autre** : la saisie n'est pas perdue. La page montre le nouveau réglage et propose de
  reprendre la sienne.
- **Autres états** : `absent`, « Créatures n'est pas installé sur ce serveur. » ; `console_ancienne`, « RebornConsole est
  à mettre à jour sur ce serveur. » ; hors ligne, dernier état grisé, boutons fermés ; jeu figé (`retardMs` de 5 s ou
  plus), dernier état grisé et « Le jeu ne répond plus depuis 40 s sur ce serveur », boutons ouverts ; grade sans droit,
  boutons absents.
- **Démo** : `dev/demo/creatures.ts` simule tout cela par l'adresse (`?creatures=vide`, `absent`, `ancienne`,
  `hors-ligne`, `fige`, `a_activer`, `conflit`, `refus`), sans l'API.

---

## 6. Qui fait quoi

Un fichier a **une seule** personne. Un fichier absent de ce tableau ne se touche pas : demander à la session principale.

| Personne | Crée | Change |
|---|---|---|
| **api** | `apps/api/src/pont/**`, `apps/api/src/creatures/**` (avec leurs essais) | `apps/api/src/app.module.ts` ; `apps/api/src/console/**` (surtout `console.echange.ts`, `console.service.ts`, `console.module.ts`, `console-taches.service.ts`, `dto/console.dto.ts`) ; `apps/api/src/auth/` : `capacites.ts`, `grades.ts` et les essais du dossier ; `docs/technique/CONSOLE_SERVEUR.md` |
| **panel** | `apps/admin/app/(panel)/creatures/page.tsx`, `apps/admin/components/creatures/**`, `apps/admin/dev/demo/creatures.ts` | `apps/admin/` : `lib/droits.ts`, `lib/navigation.ts`, `lib/libelles.ts`, `components/DetailJournal.tsx`, `components/equipe/acces.ts`, `components/shell/BarreBas.tsx`, `components/ui/Icone.tsx`, `app/(panel)/dashboard/page.tsx` si besoin, `dev/demo/index.ts`, `dev/demo/grades.json` ; `docs/design/PANEL_V3.md` |
| **serveur** | `minecraft/shinobi/ShinobiCreatures/**`, `minecraft/shinobi/PanelPont/pom.xml`, `minecraft/plugin-console/src/main/java/fr/reborn/console/pont/**` | `minecraft/shinobi/pom.xml` ; `minecraft/plugin-console/**` (surtout `build.gradle.kts` pour la version 1.1.0, `Protocole.java`, `Liaison.java`, `RebornConsole.java`, les essais, `README.md`) ; `docs/technique/PLUGINS_REFERENCE.md` (canal du §1, commande, permission) ; `docs/gameplay/KO_ET_MORT_RP.md` (§3, ligne « MythicMobs uniquement ») |
| **hud** | `minecraft/mod-hud/src/main/java/fr/reborn/hud/creature/**`, `minecraft/mod-hud/src/main/java/fr/reborn/hud/mixin/*Creature*.java`, `tools/creatures/**` | `minecraft/mod-hud/` : `src/main/java/fr/reborn/hud/RebornHudClient.java`, `src/main/resources/reborn-hud.mixins.json` ; `docs/technique/MOD_HUD.md` |
| **session principale** | | `CREATURES.md`, `pilotage/DECISIONS.md`, `docs/README.md`, `CHANTIERS.md`, `ETAT_DES_LIEUX.md`, versions publiées, commits |

- Si la partie **serveur** est partagée en deux, la coupure est `minecraft/plugin-console/**` d'un côté et
  `minecraft/shinobi/**` de l'autre. Les quatre fichiers de `pont/` se copient **tels quels** du §4.8 en premier.
- Personne ne change `ShinobiCore`, `RebornCombat`, la météo ni le Byakugan.
- La personne du hud ne publie pas et ne change pas `mod_version`.
- Web et Jeu ne sont **jamais** dans le même commit.

Pour travailler sans attendre les autres : **api** joue le plugin avec des corps JSON du §4 ; **panel** utilise sa démo ;
**serveur** teste avec une fausse API (comme `LiaisonTest`) ; **hud** marque des cochons d'un monde local, sans serveur.

---

## 7. Ajouter une créature (sans coder)

1. **Modèle.** Dans Blockbench, format libre, l'animal regarde vers le nord, les pattes à la hauteur 0. Vise 60 cubes au
   plus et une texture de 128. Groupe les cubes par partie du corps (corps, tête, pattes) : ce sont ces groupes qui
   bougent.
2. **Animations.** Nomme-les `repos`, `marche`, `course`, `attaque`, `mort`. Pour un animal qui charge : `preparation` et
   `charge`. Pour un animal qui bondit : `bond`. Ce qui manque est remplacé tout seul.
3. **Droits.** Vérifie que l'équipe a le droit de distribuer le modèle à tous les joueurs. Sans preuve, on ne l'utilise
   pas.
4. **Conversion.** Lance `python tools/creatures/convertir.py renard.bbmodel --id renard --sortie <un dossier>`. Lis le
   résumé : s'il prévient que c'est lourd, allège le modèle.
5. **Pack.** Copie le dossier `assets` obtenu dans `plugins/Nexo/pack/` du serveur, puis `/nexo reload all`.
6. **Réglages.** Copie `plugins/ShinobiCreatures/creatures/sanglier.yml` sous le nom `renard.yml`. Change le nom, la vie,
   les dégâts et le caractère. Ne mets pas de tabulation.
7. **Lecture.** Tape `/shinobicreatures recharger`. Un fichier mal écrit est signalé dans la console et sur le panel.
8. **Essai.** Sur le panel, page « Créatures », fais-en apparaître un près de toi.
9. **Faune.** Onglet « Apparitions » : ajoute-le à un groupe de biomes, en « Rare » pour commencer.

L'id (`renard`) est le même partout : nom du JSON, du PNG et du fichier de réglages.

---

## 8. Essais

### Automatiques

- **api** : ancien corps sans `pont` accepté ; `pont` illisible toléré ; ordre redonné jusqu'à son résultat ; échéance ;
  redémarrage ; journal en panne = rien ne part ; chaque borne du §3.3 et du §4.6 ; droits des trois capacités ; débit.
- **serveur** : `pont` absent tant que l'API ne l'a pas proposé, oublié après une erreur ; non-rejeu ; ordre trop tard ;
  module trop gros écarté ; `regles.json` abîmé, copie abîmée, coupure pendant l'écriture ; bornes ; groupes de biomes ;
  cible refusée pour chaque état du §3.4 ; charge arrêtée quand la cible part. `plugin.yml`, `config.yml` et
  `creatures/*.yml` lus par un vrai lecteur YAML ; aucune classe `fr/reborn/console` dans le jar de ShinobiCreatures.
- **hud** : message tronqué, trop long, de version 2 : aucune exception ; chaque borne du §2.3 ; animations en boucle, une
  fois, figées ; conversion de l'exemple identique d'une fois sur l'autre.
- **panel** : contrôle de types et construction ; captures de chaque état de la démo, ordinateur et téléphone.

### Banc de mesure : ces seuils bloquent la publication

| Mesure, 30 créatures contre 30 cochons | Au plus |
|---|---|
| Temps par image en plus | 2 ms |
| Images par seconde perdues | 15 % |
| Mémoire jetée par image en plus | 100 Ko |
| Temps de tick du serveur, 60 créatures (spark) | 1 ms |

À faire sur un petit PC (puce Intel, 4 Go), avec tous les mods du jeu, puis sur le Mac M1.

### En jeu, sur le serveur dev

1. Ancien RebornConsole avec la nouvelle API : la console marche ; la page demande la mise à jour.
2. Plugins installés, rien réglé : **aucune** créature n'apparaît ; les animaux de décor n'ont pas bougé.
3. Un Animateur pose 3 loups près d'un joueur, depuis le téléphone. Les loups grognent, puis attaquent.
4. Il en demande 8, puis 8, puis 1 : le refus dit pourquoi.
5. Frapper un loup à mains nues, à l'arme, avec une technique ; parer sa morsure ; l'étourdir.
6. Se laisser mettre KO : les loups s'éloignent. Pareil en duel, en prison, à la Douane et en sélection de personnage.
7. Passer en mode staff, puis invisible, à côté d'un loup : il ne regarde pas, ne grogne pas.
8. Se déconnecter et changer de monde pendant une charge : elle s'arrête.
9. Étiquette, laisse, Byakugan (devant et derrière un mur), survol en concentration, créature invisible.
10. Retirer le pack de ressources : on voit des cochons. Le remettre : les créatures reviennent sans se reconnecter.
11. Autoriser un monde, relancer les apparitions : elles arrivent peu à peu, sur l'herbe, jamais sur un toit de planches, de
    tuiles ou de pierre. Entrer dans une zone interdite avec un loup aux trousses : il s'arrête au bord.
12. Tout retirer : rien ne revient avant le délai. Mettre en pause, redémarrer : toujours en pause.
13. Deux personnes règlent en même temps : la deuxième est prévenue et ne perd pas sa saisie.
14. Changer les forêts en « Commun », redémarrer : le réglage est resté, rien n'a repeuplé d'un coup. Garder la page ouverte
    pendant le redémarrage : elle ne dit jamais « RebornConsole est à mettre à jour ».
15. Couper `regles.json` au milieu, redémarrer : le serveur démarre, la page le signale.
16. Page ouverte par un Helper (refusée), par un Game designer (réglages oui, apparition non), sans double
    authentification (lecture seule).
17. Retrouver chaque geste dans le journal, avec l'avant et l'après.

---

## 9. Vérifié, et pas encore

**Vérifié le 26/12**, sur un serveur local avec un vrai client et tous les mods du jeu :

- **Images par seconde**, puce Intel Iris Xe, 1920 × 1080, moteur OpenGL : 28,6 avec 30 créatures, 26,6 avec 30 cochons, 28 à 30
  sans rien. Mémoire jetée par image : moins qu'avec les cochons. Les trois seuils du §8 passent.
- **Serveur** : 16 loups en chasse ajoutent environ 0,7 ms par tick (3,9 ms contre 3,2), 0,2 ms quand le joueur est perché
  hors d'atteinte. 60 créatures à la fois : pas mesuré, un seul joueur ne peut pas en réunir autant.
- **En jeu** : sanglier frappé qui prévient, charge, blesse (8 PV par coup) et meurt ; loups qui grognent, chassent et mordent ;
  joueur à terre laissé tranquille ; interface de combat qui s'ouvre.

**Droit de distribuer** le sanglier et le loup reçus : confirmé par l'utilisateur le 26/12.

**Pas encore** :

- **Poids** des deux modèles : 1 472 et 3 232 sommets, plus que les 1 000 conseillés. Le banc passe quand même ; aller plus bas
  demande de retirer des cubes dans Blockbench.
- **Sur Mac**, et sur un PC de 4 Go.
- **Avec un pack de shaders Iris** allumé.
- **Équilibre** : toutes les valeurs de vie et de dégâts sont des estimations.
- **À deux joueurs ou plus** : meute partagée, garde et parade de RebornCombat sur une morsure.
- **Reprise après une pause** ouverte à tous ceux qui voient la page, duel et prison laissés tranquilles : choix de ce
  contrat, à confirmer.

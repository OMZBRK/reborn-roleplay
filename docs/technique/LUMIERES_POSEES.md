# Lumières et météo posées par le staff

Le staff pose des lumières et la météo **en jeu** (`/lumiere`, `/meteo`) ou **depuis le panel**. Tout est dans
ShinobiCore. Le panel passe par le pont de RebornConsole 1.1.0 ou plus ([`CONSOLE_SERVEUR.md`](./CONSOLE_SERVEUR.md) §6) ; sans
lui, les commandes marchent pareil.

| Quoi | Où, dans `com.reborn.shinobicore` |
|---|---|
| Lumières : règles, blocs du serveur, commande, module du panel | `lumieres/` |
| Météo : règles, envoi aux joueurs, commande, module du panel | `meteo/` |
| Lecture des ordres, fichiers, branchement | `panel/` (`PontStaff` seul cite `fr.reborn.console.pont`) |

---

## 1. Lumières

De vrais blocs `minecraft:light`, de niveau 1 à 15 : invisibles, sans mod ni paquet, 200 au plus sur le serveur.

- On pose seulement dans l'**air** : jamais dans l'eau ni à la place d'un bloc. On n'enlève que notre bloc `light` : si un autre
  bloc a pris sa place, il reste.
- **Éteindre** enlève le bloc et garde la lumière dans la liste, avec sa place. Un bloc `light` posé là ensuite par un bâtisseur
  n'est pas le nôtre : retirer la lumière n'y touche pas, et la rallumer est refusé.
- Un terrain déchargé est chargé pour l'occasion, quatre à la fois au plus. **Aucun terrain n'est généré.**
- **Vérifier** repose les lumières allumées dont le bloc a disparu (chantier, `//set`, retour à une sauvegarde), là où la place
  est libre.
- Une lumière allumée dont le monde n'est pas chargé ne se retire pas : son bloc y resterait, invisible et sans personne pour le trouver.

`/lumiere poser <niveau> [nom] | retirer | liste | montrer`, permission `shinobicore.staff.lumiere` (op). `poser` : à hauteur de
tête. `retirer` : la plus proche, à moins de 6 blocs. `montrer` : les 64 plus proches à moins de 96 blocs, pendant 30 s, pour
celui qui demande ; une lumière éteinte montre le niveau 0.

**À savoir** : si le serveur plante juste après un retrait, le terrain n'a pas encore été sauvegardé et le bloc peut revenir ; il se
casse avec l'objet `light` en main, en créatif. Un monde supprimé pour de bon : retirer ses lignes de `lumieres.json`, serveur éteint.

## 2. Météo

Priorité : joueur, puis zone (la dernière posée), puis monde, puis globale. La même règle vaut en jeu et depuis le panel. Une seule
chose les sépare : ce que pose le panel **revient au redémarrage**, ce que pose `/meteo` non.

- **Globale** et **monde** : la dernière posée remplace l'autre, d'où qu'elle vienne. Une météo posée en jeu à la place de celle du
  panel efface donc aussi celle du panel : au redémarrage, il ne reste rien.
- **Globale**, en jeu (`/meteo … tous`) ou depuis le panel : efface les météos de monde et de joueur, et les zones posées en jeu.
  Les zones du panel restent (`/meteo clair ici`, lui, les retire).
- **Monde** en `clair` : sans durée, retire la météo du monde, qui reprend la globale ; avec une durée, y force le beau temps.
- **Zones du panel** : 64 au plus. Le détail montre aussi les 64 dernières zones posées en jeu, que le panel peut modifier ou retirer.
- Une échéance passée pendant l'arrêt retire la météo. Un monde pas encore chargé garde les siennes en attente.

## 3. Modules du panel

Le pont n'écrit pas les `null` : un champ `null` ci-dessous **manque** dans ce que l'API reçoit. Les numéros (`id`) sont des
entiers et ne resservent jamais.

### `meteo`

État et détail :

```json
{ "total": 1, "globale": { "type": "pluie", "intensite": 55, "resteS": 90 } }
```

```json
{ "limites": { "zones": 64, "rayonMin": 8, "rayonMax": 2000 },
  "types": [{ "id": "sable", "nom": "Vent de sable", "visibilite": false }],
  "zones": [{ "id": 1, "nom": "Désert", "monde": "world", "x": 120, "z": -45, "rayon": 150, "type": "sable", "intensite": 80,
              "finA": 1798288200000, "source": "panel", "auteur": "Pseudo" }],
  "globale": { "type": "pluie", "intensite": 55, "finA": 1798288200000 },
  "mondes": [{ "nom": "world", "meteo": { "type": "brume", "intensite": 40, "finA": null } }, { "nom": "nether", "meteo": null }] }
```

Types : `pluie`, `sable`, `brume`, `blizzard`, `tempetesable`. Hors des zones, le type peut aussi valoir `clair`, d'intensité 0.
`resteS` et `finA` `null` : sans fin. `mondes` : tous les mondes chargés ; `meteo` `null` : le monde suit la globale.

| `action` | `donnees` |
|---|---|
| `poser` | `monde` ; `x`, `z` ; `rayon` 8 à 2000 ; `type` ; `intensite` 1 à 100 ; `dureeMin` 1 à 10 080 ou `null` ; `nom` ou `null` |
| `modifier` | `id`, et les champs à changer. Absent : inchangé. `dureeMin: null` : sans fin. `nom: null` : sans nom |
| `retirer` | `id` |
| `globale` | `type`, `clair` compris ; `intensite` 1 à 100, pas lue avec `clair` ; `dureeMin` 1 à 10 080 ou `null` |
| `monde` | `monde`, et les mêmes champs que `globale` |

### `lumieres`

État et détail :

```json
{ "total": 40, "allumees": 38 }
```

```json
{ "limites": { "total": 200, "niveauMax": 15, "hauteurMax": 32 },
  "lumieres": [{ "id": 12, "nom": "Porte nord", "monde": "world", "x": 120, "y": 68, "z": -45, "niveau": 12, "allumee": true,
                 "auteur": "Pseudo", "poseeA": 1798286400000 }] }
```

| `action` | `donnees` |
|---|---|
| `poser` | `lieu` ; `niveau` 1 à 15 ; `nom` ou `null` |
| `modifier` | `id` ; `niveau` et `nom`, chacun facultatif |
| `allumer` | `ids` (1 à 200) ; `allumee` |
| `retirer` | `ids` (1 à 200) |
| `verifier` | aucune |

`lieu` : `{ "type": "endroit", "monde", "x", "z", "y", "hauteur" }`, où `y` est la hauteur exacte ; sans `y`, `hauteur` blocs
au-dessus du sol le plus haut (1 à 32, 3 par défaut). Ou `{ "type": "joueur", "uuid" }` : à la hauteur de sa tête.

### Noms, coordonnées, réponses

- Nom : 32 caractères au plus, lettres latines, chiffres et ponctuation (les 200 lumières doivent tenir dans les 48 Ko du détail).
- Coordonnées : nombres entiers.
- `monde` : la casse n'est pas regardée, c'est le vrai nom du monde qui est gardé.
- La réponse est une phrase à afficher telle quelle. Un ordre sur plusieurs lumières est `faite` dès qu'une seule l'est, et sa
  phrase dit combien ne le sont pas.
- Chaque ordre, refusé ou non, est au journal du jeu : `STAFF`, `METEO` ou `LUMIERES`, acteur « Pseudo (panel) ».

## 4. Fichiers

`plugins/ShinobiCore/meteo-zones.json` et `lumieres.json`, écrits à chaque changement hors du fil principal (`.tmp` puis
renommage), relus au démarrage seulement. Un fichier illisible est copié sous `<fichier>.corrompu-<date>` et le serveur repart sans ;
une seule entrée illisible est laissée de côté, les autres restent. Si l'écriture échoue, la réponse le dit.

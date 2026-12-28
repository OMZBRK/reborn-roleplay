# Console des serveurs dans le panel

> **Référence technique, au 2026-12-25** (codée, pas encore déployée). La fiche de conception, qui fait foi pour les choix :
> [`../design/PANEL_V3.md`](../design/PANEL_V3.md) §6. Ici : le contrat tel qu'il est codé, l'installation et le dépannage.

Le serveur de jeu **appelle** l'API ; personne n'appelle le serveur. Ni port ouvert, ni RCON, ni accès à l'hébergeur.

| Morceau | Où |
|---|---|
| Plugin `RebornConsole` | `minecraft/plugin-console/` |
| Route du jeu et routes du panel | `apps/api/src/console/` |
| Qui voit quoi, qui envoie quoi | `apps/api/src/console/console.regles.ts` |
| Masquage des IP et des secrets | `apps/api/src/console/console.masque.ts` (et `Masquage.java` côté plugin) |
| Signature des requêtes et des réponses | `apps/api/src/game/game-signature.ts` |
| Pont : les autres plugins dans le même échange | `apps/api/src/pont/` et `fr.reborn.console.pont` côté plugin (§6) |
| Carte du monde vu du ciel | `fr.reborn.console.carte` côté plugin (§7) |

---

## 1. Échange serveur → API

`POST /v1/game/console/echange`, 90 par minute et par serveur, corps et réponse de PANEL_V3 §6.1.

- **Requête signée** comme toutes les routes du jeu (`REBORN-GAME-V1`). Le serveur est celui de `X-Reborn-Server`, prouvé par
  son secret, jamais celui d'un corps.
- **Réponse signée** : `X-Reborn-Response-Signature` = hex(HMAC-SHA256(secret, `REBORN-REPONSE-V1\n<nonce>\n<corps brut>`)). Le
  secret est celui qui a signé la requête, même pendant un changement de secret.
- **Enveloppe stricte, contenu tolérant** : un champ de trop, un mauvais protocole ou plus de 200 lignes donnent un 400 ; une
  ligne ou un chiffre illisible est écarté seul.
- **`ecoute`** est vrai si une page a demandé les lignes de ce serveur il y a moins de 10 s.
- **`maintenant`** : heure de l'API, dans chaque réponse. Le plugin compte `expireA - maintenant` depuis l'envoi de sa requête ;
  l'heure de la machine de jeu ne sert qu'à la signature (60 s d'écart au plus).
- **Commandes** : redonnées à chaque échange jusqu'à leur issue, au cas où une réponse se perdrait. Le plugin ne rejoue pas un
  `id` déjà vu. Un changement de `session` vide la file et le tampon : rien n'est exécuté après un redémarrage.
- **`proprietaire`**, dans chaque commande : vrai si elle vient du propriétaire. Absent, le plugin le tient pour faux.
- **`pont`** : la part des autres plugins (§6). L'API le joint à chaque réponse ; illisible dans une requête, il est ignoré.
- **`prochainMs`** : 1 000 si une page regarde la console ou un module du pont, ou si un ordre attend ; sinon 5 000.

Tout tient en mémoire (2 000 lignes et 50 commandes par serveur) : redémarrer l'API vide le tampon, et le plugin redonne ses
500 dernières lignes à la prochaine écoute. Une seule instance de l'API.

## 2. Routes du panel

Toutes sous `/v1/admin/console`, jeton et capacité `console.voir` (`console.executer` pour envoyer). Les dates sont en
millisecondes Unix. Un serveur inconnu ou hors du grade répond **404**.

```jsonc
// GET /v1/admin/console
{ "peutExecuter": false,           // false : lecture seule
  "raison": "a_refaire",           // null si peutExecuter ; "a_activer" : activer la double authentification dans Réglages ;
                                   // "a_refaire" : se déconnecter, puis se reconnecter au panel avec son code
  "serveurs": [ {
    "id": "dev", "enLigne": true,  // dernière nouvelle il y a moins de 15 s
    "derniereNouvelle": 1798200294084,   // null : jamais vu depuis le démarrage de l'API
    "etat": { "tps": 19.98, "mspt": 21.4, "joueurs": 12, "joueursMax": 60, "memoireMo": 5120, "memoireMaxMo": 10240,
              "version": "Purpur 26.3", "demarreA": 1798200000000 },   // dernier état connu ; chaque champ peut être null
    "commandes": [ { "commande": "kick", "aide": "Expulser un joueur", "argument": "<joueur> <motif>" } ] } ] }
//                  argument null : la commande part telle quelle

// GET /v1/admin/console/:serveur/lignes?apres=1842&session=<uuid>
{ "session": "uuid",               // différente de la précédente : le serveur a redémarré, vider l'affichage
  "enLigne": true, "derniereNouvelle": 1798200294084, "etat": { … },
  "lignes": [ { "n": 1843, "t": 1798200294084, "niveau": "INFO", "source": "ShinobiCore", "texte": "…" } ] }

// POST /v1/admin/console/:serveur/commandes   { "commande": "/say bonjour", "confirme": false }   → 201
{ "id": "uuid", "commande": "say bonjour", "expireA": 1798200324084 }

// GET /v1/admin/console/:serveur/commandes?limite=50        (100 au plus, la plus récente d'abord)
{ "commandes": [ { "id": "uuid", "commande": "say bonjour", "acteur": "Omar", "t": 1798200294084,
                   "etat": "faite", "detail": null } ] }
```

`etat` d'une commande : `attente` (en file), `remise` (donnée au serveur), puis la réponse du plugin : `faite`, `refusee`,
`inconnue`, `mal_ecrite` (faute de frappe ou commande incomplète ; `detail` dit où le serveur a buté) ou `erreur` (un plugin a
planté). Sinon `expiree` (jamais partie) ou `sans_reponse` (remise, sans retour ; ou API redémarrée entre-temps).

| Refus à l'envoi | Cas |
|---|---|
| 400 | commande vide, sur plusieurs lignes, avec un caractère invisible, ou de plus de 256 caractères |
| 403 | commande interdite au grade ; `code: "DOUBLE_AUTH_REQUISE"` avec `raison` : `a_activer` ou `a_refaire`, comme ci-dessus |
| 409 | serveur hors ligne ; `code: "CONFIRMATION_REQUISE"` : renvoyer la même commande avec `confirme: true` |
| 429 | plus de 20 commandes par minute pour ce compte, ou 50 commandes déjà en attente sur ce serveur |
| 503 | journal d'audit indisponible : la commande n'est pas partie |

## 3. Règles

La table des grades est dans PANEL_V3 §6.3. Ce que le code précise :

- La commande est **remise en forme avant d'être jugée**, et c'est ce texte-là qui part : barres obliques et espaces du début
  retirés, espaces insécables ramenés à des espaces, nom en minuscules. Le nom est comparé sans son préfixe (`minecraft:op` = `op`).
- Une liste d'autorisation **refuse tout ce qui n'y est pas**. Une entrée de deux mots (`sa reload`) n'ouvre pas le reste de `sa`.
- **Réservées en plus de la fiche** : `rl`, les alias de LuckPerms (`perm`, `perms`, `permission`, `permissions`) et d'EssentialsX
  (`esudo`, `banip`, `tempbanip`, `unbanip`, `pardonip` et leurs formes en `e`), `return` et `schedule`, qui font exécuter une autre
  commande comme `execute` et `function`, `essversion dump` et `paper heap`. Une réservée l'emporte toujours sur la liste d'un
  grade : `nexo` est au développeur, `nexo dumplog` non.
- **Une commande cachée dans une autre** est au propriétaire seul, quel que soit le reste de la règle du grade. Vus, n'importe où
  dans la commande : `command_block` (blocs, wagonnet, règle `command_blocks_work`), la clé `Command`, `run_command`, `click_event`,
  un caractère écrit par son code (`\x5f`, `\u005f`), et `data … Command`. Et ces commandes : `debug function`, `c`, `cast`, `ms cast`,
  `magicspells cast`, `mm cast`, `mm test`, `mythicmobs cast`, `mythicmobs test`. `say`, `tell`, `msg`, `w` et `me` n'affichent que du
  texte : ils passent. Mêmes motifs et mêmes essais des deux côtés, `console.regles.ts` et `ReglesCommande.java` : en changer un,
  c'est changer l'autre.
- **Un administrateur reste une personne de confiance** : il écrit dans tout `plugins/` et peut y poser un plugin. La liste
  d'interdits évite l'accident et le raccourci ; elle ne vaut pas une liste d'autorisation. Une commande d'un plugin qui n'est pas
  cité ici peut encore en lancer une autre.
- **Sensibles en plus de la fiche** : `rl`, `mv regen`, les formes collées `mvdelete`, `mvremove`, `mvregen`, et les alias
  d'EssentialsX qui bannissent, vident un inventaire ou tuent les entités (liste `SENSIBLES`). La confirmation vaut pour tous les
  grades, builder et modérateur compris (`kick @a`, `mv delete`).
- **`mv` du builder** : `list`, `info`, `tp`, `create`, `import`, `load`, `unload`, `modify`, `gamerule`, `setspawn`, `clone`, `regen`,
  `remove`, `delete`, `confirm`. Multiverse redemande un `mv confirm <code>` avant d'effacer.
- **Rechargements du développeur** : `sa`, `sc`, `tail`, `etats`, `carte`, `boutique`, `execution`, et ceux qu'il a déjà dans la
  page Fichiers (`files.scopes.ts`).
- Côté serveur, le plugin refuse toujours `op` et `deop` (réglage `toujours-refusees`), même au propriétaire. Il compare aussi le
  **vrai nom** de la commande, lu au moment de la lancer : avec `ban` dans la liste, `eban` est refusée.

**Double authentification** (`apps/api/src/auth/double-auth.ts`) : la preuve est dans la session (`Session.doubleAuthLe`, champ `mfa` du
jeton). Seul `POST /v1/auth/2fa/verify` la donne ; le rafraîchissement la recopie ; désactiver la double authentification la retire de
toutes les sessions du compte, et `POST /v1/auth/refresh` avec `nouvelleFamille` ne la donne pas. `twoFactorEnabled` est relu en base à
chaque envoi. **La preuve vaut 12 heures** (`DUREE_PREUVE_MS`) : au-delà, se déconnecter puis se reconnecter avec son code. Elle est
relue en base à chaque requête : une session fermée (déconnexion, session révoquée) **ne peut plus envoyer de commande tout de
suite** ; la lecture s'arrête avec son jeton, 15 minutes au plus. Pour l'exiger ailleurs : `manqueDoubleAuth(user, activee)`, puis
`refusDoubleAuth(raison)`. La page Fichiers le fait pour tout ce qui modifie ou recharge (`files-double-auth.guard.ts`).

**Journal** : `console.commande` (envoi), `console.issue` (fin), `console.refus` (essai interdit), cible `console:<serveur>`,
commande masquée. L'envoi est écrit **avant** que la commande entre en file ; si le serveur tombe pendant l'écriture, l'issue est
`expiree`. Les écritures se suivent une à une, car chaque entrée du journal porte le hachage de la précédente ; celles du pont
passent par la même file (`pont/pont.journal.ts`). Pour tout le journal, un verrou de la base garde l'ordre, même entre deux
écritures simultanées (`audit/audit.service.ts`).

## 4. Installer sur un serveur

Aucune variable nouvelle : la console réutilise `REBORN_GAME_SECRETS` (`.env.example`).

**Ordre** : l'API d'abord (migration `20261225130000_session_double_auth` comprise), puis le plugin. Avant l'API, le plugin reçoit un 404
et réessaie seul. Après la mise à jour, chacun se reconnecte une fois au panel avec son code pour pouvoir envoyer une commande.

**Serveur dev** (il a ShinobiCore, déjà relié à l'API) :

1. retirer l'ancien `reborn-console-*.jar` de `plugins/` (son nom porte la version : le nouveau ne l'écrase pas), poser
   `reborn-console-<version>.jar` et redémarrer ;
2. ne rien écrire dans `plugins/RebornConsole/config.yml` : adresse, identifiant et secret sont repris de ShinobiCore ;
3. `/rebornconsole etat` doit répondre « relié ».

**Serveur build** (sans ShinobiCore) :

1. sur le VPS, `sudo bash infra/ajouter-serveur-jeu.sh build` : il ajoute `build:<secret neuf>` à `REBORN_GAME_SECRETS`, reprend le
   secret unique du dev s'il n'y avait que lui (`REBORN_GAME_SECRETS` passe avant `REBORN_GAME_SECRET`) et affiche le secret une
   fois. Puis recréer le conteneur de l'API ;
2. poser le jar, puis remplir `api-url` (finit par `/v1`), `server-id: 'build'` et `game-secret` dans
   `plugins/RebornConsole/config.yml` ; redémarrer.

L'identifiant compte : les règles citent `dev`, `build` et `prod`. Sous un autre nom, seuls administrateur et propriétaire
voient le serveur.

## 5. Dépannage

| Ce qu'on voit | Cause |
|---|---|
| Le serveur n'est pas dans la liste | pas d'entrée à son nom dans `REBORN_GAME_SECRETS`, ou serveur hors du grade |
| « Hors ligne » alors qu'il tourne | plugin absent ou mal réglé : `/rebornconsole etat` sur le serveur |
| Le plugin dit « HTTP 401 » | secret ou `server-id` différent de l'API, ou heure du serveur décalée de plus de 60 s |
| Le plugin dit « HTTP 503 » | aucun secret du jeu valide côté API, ou base indisponible |
| « réponse mal signée » | un intermédiaire réécrit la réponse (la signature porte sur les octets exacts) |
| « réponse illisible » | l'API est plus ancienne que le plugin : elle n'envoie pas `maintenant` |
| « refusée : expirée avant d'être lancée » | le serveur était figé, ou l'échange a duré presque 30 s |
| Commandes refusées « à refaire » | code donné il y a plus de 12 heures, session fermée, ou ouverte sans code (launcher, ou avant l'activation) : se reconnecter au panel |
| « Mal écrite » | faute de frappe ou commande incomplète : `<--[HERE]` montre où le serveur a buté. Une commande bien écrite mais sans effet (« No entity was found ») reste « Faite » : lire la réponse dans la console |
| `stop` finit en « sans réponse » | possible : le serveur s'est arrêté avant de répondre |
| Le journal se vide sans cesse | deux serveurs ont le même `server-id` |
| Des numéros de ligne manquent | plus de 500 lignes sont passées pendant que personne ne regardait |
| « RebornConsole est à mettre à jour » (page Créatures) | version 1.0.0 : trois échanges de suite sans `pont`. Un serveur 1.1.0 qui démarre, lui, dit `pret: false` |
| « Le jeu ne répond plus depuis … » (page Créatures) | le fil principal est figé ou rame ; RebornConsole, sur son fil à part, répond toujours. La page Console n'a pas cet avertissement |
| « … n'est pas installé sur ce serveur » | le plugin du module est absent ou arrêté : `/rebornconsole etat` donne les modules branchés |
| « Les ordres du panel sont coupés sur ce serveur » | `commandes: false` dans `plugins/RebornConsole/config.yml` : il coupe aussi les ordres |
| « L'API ne connaît pas encore la carte » | API plus ancienne que la 1.2.0 : nouvel essai toutes les 10 minutes, rien n'est perdu |
| La carte ne se dessine plus, `attente` ne bouge pas | tic moyen au-dessus de 45 ms (rien n'est copié), API muette, ou disque plein (dit une fois au journal) |
| Des tuiles manquent au panel alors que le serveur les a | l'API a perdu ses images : redessiner la zone. L'ordre `dessiner` les renvoie toutes, même inchangées |

**Charge** : chaque échange écrit un nonce en base (`GameRequestNonce`). La purge des 5 min efface ceux de plus de 3 min : au
rythme d'un échange par seconde, environ 480 lignes par serveur au plus haut (720 à la limite de débit).

## 6. Pont : les autres plugins

Depuis RebornConsole **1.1.0**, un plugin peut montrer un état au panel et recevoir des ordres précis (jamais une commande en
texte) par ce même échange : même secret, même signature, toujours protocole `1`. Premier module : `creatures`. Le contrat
complet, avec l'interface Java et le tableau des versions, est dans [`CREATURES.md`](CREATURES.md) §4 et §5.

- **Côté serveur**, RebornConsole offre `PontPanel` par le ServicesManager de Bukkit ; le plugin y branche un `ModulePanel`.
  Tout ce qui touche au jeu passe par le fil principal, une fois par seconde au plus. L'âge de ce relevé part avec lui.
- **Côté API**, `PontService` garde états, ordres et issues en mémoire, sans rien savoir de leur contenu. Un module du panel a son
  dossier (`apps/api/src/creatures/`) : routes, bornes, résumé et avant / après du journal.
- **Un ordre** vit 30 s, est redonné jusqu'à son issue et n'est jamais exécuté deux fois. 20 en attente par serveur ; 128 Ko
  d'ordres par réponse, le reste attend l'échange suivant, car le plugin refuse une réponse de plus de 256 Ko.
- **Anciennes versions** : la 1.0.0 ignore `pont` ; la 1.1.0 n'en envoie que si la dernière réponse en contenait un. Si l'API
  revient en arrière, un seul échange est refusé (400), puis la console reprend. Donc l'API d'abord, puis le plugin.

**Ajouter un module** : un `ModulePanel` dans le plugin ; côté API, un dossier avec son `ModulePont` (nom, titre, actions) et son
contrôleur sous `/v1/admin/`, avec une capacité, la double authentification et `PontService.envoyer`.

## 7. Carte du monde

Depuis RebornConsole **1.2.0**, le module `carte` montre le monde vu du ciel : c'est là que le panel pose créatures, météo et
lumières. Il passe par le pont (§6), sauf les images, qui ont leur route. `carte.actif: false` dans `config.yml` le coupe.

- **Tuile** : PNG de 256 × 256 blocs, un pixel par bloc, le nord en haut ; `tx = floor(x / 256)`, `tz` pareil. Un pixel jamais
  dessiné, ou sans aucun bloc, est transparent. Couleurs et relief des cartes du jeu, eau plus sombre avec la profondeur.
- **Fil principal** : deux copies de terrain par tic au plus, aucune si le tic moyen dépasse 45 ms. Calcul, disque et envoi se
  font sur le fil `RebornConsole-carte`. **Aucun terrain n'est généré** : le serveur prête chaque terrain le temps d'une réponse,
  et il est copié à ce moment-là. Un `addPluginChunkTicket` le garderait plus longtemps, mais il ferait générer ses voisins.
- **Ce qui est dessiné** : les terrains déjà chargés, au plus toutes les 10 minutes et seulement si le panel a lu l'état il y a
  moins d'une minute ; et le carré demandé par l'ordre `dessiner`. Un monde à plafond ne se dessine pas. Mesuré sur un serveur
  vide : environ 33 terrains par seconde, soit 2 minutes pour un rayon de 512 et 8 pour 1024.
- **Sur le disque** : `plugins/RebornConsole/carte/<monde>/<tx>_<tz>.png`, 2 000 tuiles au plus, tous mondes compris. Un fichier
  vide `.envoi` à côté marque une tuile que l'API n'a pas encore : un redémarrage ne l'oublie pas.

**Envoi** : `POST /v1/game/carte/tuiles`, signé comme l'échange, réponse signée comme lui (§1).

```json
{ "protocole": 1, "monde": "world", "tx": 3, "tz": -2, "png": "<base64>" }
```

Une tuile à la fois, une par seconde au plus, 3 s après sa dernière retouche, et seulement si elle a changé ou si `dessiner` la
redemande. PNG de 400 Ko au plus, donc un corps de 550 Ko au plus. Échec : la tuile repasse derrière les autres, et l'essai
suivant part 5, 10, 30 puis 60 s après l'échec ; 404 : 10 minutes après ; 400 ou 413 : la tuile est laissée de côté jusqu'à son
prochain changement ou au prochain `dessiner`.

**État** (`travail` est absent quand rien n'est en cours : le plugin n'écrit pas les `null`) et **détail** :

```json
{ "mondes": [{ "nom": "world", "dessinable": true }],
  "joueurs": [{ "uuid": "7c1f0a52-3d0b-4c8e-9f0e-6a1f2b3c4d5e", "pseudo": "Pseudo", "monde": "world", "x": 120, "y": 70, "z": -45 }],
  "travail": { "monde": "world", "fait": 120, "total": 1089 },
  "attente": 4 }
```

```json
{ "limites": { "rayonMax": 1024 } }
```

`joueurs` : 100 au plus, sans les spectateurs. `fait` et `total` : en terrains de 16 × 16 blocs.

| `action` | `donnees` | Résultat `faite` |
|---|---|---|
| `dessiner` | `monde` ; `x` et `z` entiers ; `rayon` entier, 64 à 1024 : un carré, `rayon` blocs de chaque côté | « Dessin lancé : 256 blocs autour de 120, -45. » |
| `arreter` | aucune | « Dessin arrêté à 41 %. » |

`dessiner` répond dès le lancement ; la suite se lit dans `travail`. Les tuiles déjà connues de sa zone repartent aussitôt, même
inchangées ; celles que le dessin change ensuite partent une seconde fois. Refus : « Un dessin est déjà en cours. », « Ce monde
n'existe pas sur ce serveur. », « Ce monde a un plafond : il ne se voit pas du ciel. », « Limite atteinte : 2000 tuiles de carte
sur ce serveur. », et « Aucun dessin en cours. » pour `arreter`.

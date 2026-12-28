# Panel staff v3 — grand public, facile, avec grades et console

> **Demande du 25/12** : « revoir le design, l'ergonomie… quelque chose de main-stream et facile d'accès, d'utilisation,
> tout en faisant en sorte que ce soit dans le même format et garde tous les fonctionnements présents. On commence à être
> beaucoup dans le staff et faut le grade builder etc. (rajoute les grades en question avec les accès). Faut aussi la
> console sur le panel. […] vraiment propre, optimisé, sécurisé. »
>
> Cette fiche remplace [`PANEL_V2.md`](./PANEL_V2.md) pour la **navigation** (§3.1, §3.2), les **couleurs et la
> typographie** (§5.1 à §5.3) et la **table des grades** (§3.3). Le reste de la v2 tient : principes, écrans, flux, vie
> privée, adresses des pages.

---

## 1. Ce qui ne change pas

- **Aucune adresse ne change** : le bot et le jeu y renvoient. Six adresses s'ajoutent : `/console`, `/equipe`, `/creatures` (§6.5),
  `/carte` (§6.6), `/transferts` et `/avancees` (§2).
- **Aucune fonction ne disparaît** : chaque bouton, filtre, raccourci, fenêtre et export de la v2 existe encore.
- Même format : barre de navigation à gauche, contenu à droite, tableaux, fiches à onglets, thème sombre.
- Le panel ne montre que ce que le grade permet, et l'API refuse de toute façon le reste.

## 2. Navigation : tout est visible, rien n'est caché

La v2 rangeait quinze pages derrière six mots : il fallait deviner que « Fichiers » était dans « Contenu ». La v3 liste
chaque page, sous des titres simples. Un grade ne voit que ses lignes : un builder en voit dix, pas dix-neuf.

| Groupe | Lignes (adresse) |
|---|---|
| — | **Accueil** (`/dashboard`) |
| **Joueurs** | Joueurs (`/players`) · Candidatures (`/whitelist`) · Douane (`/douane`) · Anciens créneaux (`/oral-slots`) |
| **Modération** | Tickets (`/tickets`) · Sécurité (`/anomalies`) · Journal (`/audit`) |
| **Serveur** | **Console** (`/console`) · **Carte** (`/carte`) · **Créatures** (`/creatures`) · Fichiers (`/files`) |
| **Contenu** | Wiki (`/wiki`) · Idées (`/wiki/ideas`) · Annonces Discord (`/discord`) · **Transferts** (`/transferts`) |
| **Équipe** | **Avancées** (`/avancees`) · **Équipe et grades** (`/equipe`) · Statistiques (`/pilotage`) |
| pied de barre | Réglages (`/settings`) |

- Barre de **248 px**, repliable en icônes (choix retenu), repliée d'office sous 1 280 px. Repliée, le nom de la page sort
  aussitôt au survol ou au clavier. Tiroir sous 1 024 px, barre du bas sur téléphone.
- **Barre du haut** sur toutes les tailles : recherche (Ctrl K), état du serveur (en ligne, joueurs), menu du compte (mon grade,
  réglages, se déconnecter). Le titre de la page n'y est qu'au téléphone : ailleurs, la page le porte déjà.
- **Recherche** : les résultats sont classés par proximité ; une page dont le nom commence par la saisie passe devant les dossiers.
- Les onglets de section de la v2 (`SectionTabs`) disparaissent : la barre de gauche fait ce travail.
- Les raccourcis « G puis lettre » restent. « G puis O » ouvre la Carte ; Anciens créneaux passe à « G puis H ».

**Transferts (décision du 27/12), « G puis T ».** Envoyer des fichiers à des membres de l'équipe, ou à toute l'équipe. Ils ne restent
pas : effacés quand chaque destinataire encore dans l'équipe a tout téléchargé et confirmé, ou au bout de 7 jours. Le menu compte les
envois à récupérer, en rouge si l'un d'eux expire dans la journée.
30 envois par heure et par compte, et 3 messages privés du bot par heure entre deux mêmes personnes. Le journal, ouvert dès
Responsable, ne donne que des nombres : ni noms de fichiers ni destinataires (sauf le nom d'un .jar refusé).

- `transferts.utiliser`, tout le staff : envoyer, télécharger ce qu'on a reçu, retirer ses envois.
- `transferts.gerer`, la Direction : voir tous les envois et la place occupée, retirer celui d'un autre. Elle ne peut pas ouvrir un
  fichier qui ne lui est pas destiné.
- Une coupure ne perd rien : « Réessayer » reprend au même fichier. Annuler, fermer ou quitter la page efface ce qui était arrivé.
- Un `.jar` ne part que d'une session ouverte avec un code à six chiffres (§6.3), et celui qui le reçoit est averti.

**Avancées (décision du 27/12), « G puis V ».** Sur quoi chacun travaille, et ce qu'il vient de finir. Ouvert à tout le staff, sans
droit en plus.

- Chacun écrit une phrase (200 caractères). Au bout de 14 jours, elle passe « à mettre à jour ». Ceux qui n'ont rien indiqué tiennent
  sur une ligne, en bas.
- Une réalisation, c'est un titre et des fichiers. Les fichiers partent comme un transfert à toute l'équipe et s'effacent au bout de
  7 jours ; le titre et la miniature restent. Le navigateur tire la miniature de la première image.
- Les 30 dernières réalisations de chacun sont gardées. Chacun retire les siennes ; celle d'un autre demande `grades.changer` et
  s'inscrit au journal.
- « Joindre » et « Envoyer des fichiers » partagent la même fenêtre d'envoi (`components/depot`).

**Éditeur de techniques retiré (décision du 25/12).** Le combat vient de RebornCombat : la page Techniques, les routes `/v1/abilities`
et les droits `techniques.*` n'existent plus. La table `TechniqueGraph` reste en base, sans lecteur : aucune donnée n'est effacée.
Ne pas les remettre.

## 3. Accueil

Il répond à trois questions : *qu'est-ce qui m'attend ? où vais-je ? qui est là ?*

1. **Quatre tuiles** cliquables, selon le grade : candidatures à relire, tickets à traiter, joueurs en ligne, prochaine douane.
2. **La file « À traiter »** de la v2, entière : filtres, groupes, prise en charge, touches.
3. **Raccourcis** du grade : trois à six grandes cartes avec une phrase (« Ouvrir la console du serveur build »).
   Un grade sans file voit les raccourcis en premier, puis les dernières idées et les articles modifiés.

## 4. Visuel

Grand public = ce que tout le monde connaît déjà (Discord, un panneau d'hébergeur, un tableau de bord courant) : gris
neutres, vrais boutons, texte de taille normale, une couleur d'accent.

| Rôle | Valeur |
|---|---|
| Fond, barre | `#0f0f12`, `#141417` |
| Surfaces 1, 2, 3 | `#19191d`, `#212126`, `#2b2b31` |
| Bordures | `#2a2a30`, forte `#3d3d45` |
| Texte 1, 2, 3 | `#f4f2ee`, `#bdbac0`, `#95929b` (4,5:1 au moins sur chaque surface) |
| Accent (interaction) | or `#e0b06a`, survol `#f0c582`, fond doux `#2e2618`, texte dessus `#1a1206` |
| Marque | cramoisi `#b01c32` : logo et repère de la page active |
| États | vert, ambre, rouge, bleu de la v2, fonds doux recalculés sur gris neutre |

- **Inter partout.** Plus de titres en capitales étroites : titre de page 22 px demi-gras, en minuscules.
- Texte courant 14 px, lignes de tableau **48 px**, zones cliquables d'au moins 36 px (44 px au doigt).
- Une action est un **bouton** (plein pour la principale, contour pour les autres), plus un mot doré isolé.
- **Grades en pastille de couleur** (une teinte par famille : direction, modération, animation, création, technique, essai).
- Logo : la volute blanche du launcher, à la place de l'icône sombre.
- Pas de halo, de dégradé décoratif ni d'animation d'entrée. Aucun kanji, aucun emoji d'interface.
- États vides : une phrase, une action. Chargement : squelettes. Erreur : ce qui s'est passé et « Réessayer ».

## 5. Grades

Huit grades nouveaux, calqués sur les rôles du Discord staff ([`../operations/DISCORD_STAFF.md`](../operations/DISCORD_STAFF.md)
§4 bis). Un compte a **un** grade. Rang du plus bas au plus haut : PLAYER, WHITELISTED, TESTEUR, BUILDER, GRAPHISTE,
SCENARISTE, COMMUNITY_MANAGER, ANIMATEUR, GAME_DESIGNER, HELPER, MODELISATEUR, DEVELOPPEUR, WHITELIST_REVIEWER,
MODERATOR, RESPONSABLE, ADMIN, OWNER. Le rang ne sert qu'à « on ne touche ni à son niveau ni au-dessus » ; **les accès
viennent de la table**, jamais du rang.

| Code | Nom | Rôle Discord | Accès |
|---|---|---|---|
| `TESTEUR` | Testeur | Testeur | wiki et idées, tickets « Bug », statistiques de base |
| `BUILDER` | Builder | Builder | **console du serveur build** (lecture, commandes de construction), **carte** et **lumières**, annonces **build-updates** seulement, `pack`, `items`, `glyphs` et `recipes` de Nexo en **lecture**, wiki et idées, statistiques de base |
| `GRAPHISTE` | Graphiste | Graphiste, Animateur 3D | écriture : `plugins/Nexo/pack` et ressources du créateur (`plugins/ShinobiCore/creator-assets`) ; lecture : `items` et `glyphs` de Nexo ; rechargement Nexo ; wiki et idées, statistiques de base |
| `SCENARISTE` | Scénariste | Scénariste, Traducteur | wiki et idées, suppression comprise, statistiques de base |
| `COMMUNITY_MANAGER` | Community manager | Community Manager | annonces Discord (tous les salons), wiki et idées, statistiques détaillées |
| `ANIMATEUR` | Animateur | MJ, Animateur | fiches joueurs (sans IP), casier en lecture, **créatures** (voir, mettre en pause, faire apparaître, retirer), **carte**, **météo** et **lumières**, wiki et idées, statistiques de base |
| `GAME_DESIGNER` | Game designer | Game Designer | tickets « Bug », **créatures** (voir, mettre en pause, régler), **carte** en lecture, wiki et idées, statistiques détaillées |
| `RESPONSABLE` | Responsable | Responsables et Leads | tout ce qu'a un modérateur, plus : reprendre un dossier pris, annonces Discord, journal, console (lecture et commandes de modération), réglages des créatures, dessin de la carte |

Les grades existants gardent tout ce qu'ils ont. S'ajoutent la console (§6), les créatures (§6.5) et la carte (§6.6). Un grade nouveau n'a **rien** par défaut : chaque
accès est écrit dans la table de l'API (`apps/api/src/auth/capacites.ts`), et un test compare la table à cette fiche.

**Fichiers** (`apps/api/src/files/files.scopes.ts`) : le droit d'écrire se donne dossier par dossier. Un objet Nexo peut lancer
des commandes en console : écrire dans `plugins/Nexo/items` vaut un accès à la console, le graphiste ne l'a donc pas. Le modélisateur
et le développeur gardent tout Nexo, sauf `plugins/Nexo/settings.yml` : il contient des clés, seuls administrateur et propriétaire le
lisent et l'écrivent.

- **Double authentification** : écrire, envoyer, créer, déplacer, supprimer un fichier et recharger un plugin demandent une session
  ouverte avec le code à six chiffres, comme la console (§6.3). Sans elle, la page se lit, ne propose aucun geste, et dit quoi faire.
- **Tailles** (`files.envoi.ts`) : 8 Mo par fichier envoyé, 400 Ko de texte dans l'éditeur. La page prévient avant d'envoyer ; l'API
  refuse sur la taille annoncée, avant de recevoir le fichier. Deux écritures du même fichier se suivent, elles ne se mélangent pas.
- **Aucune commande ajoutée sous le grade administrateur** (`files.commandes.ts`) : dans un `.yml` de Nexo, MagicSpells ou MythicMobs,
  une ligne qui lance une commande ne s'ajoute ni ne se modifie. Vues : `[console]`, `commands.console`, `commands.opped_player` ;
  `ExternalCommandSpell`, `command-to-execute`, `command-to-execute-later`, `execute-on-console-instead`, `temporary-op`,
  `temporary-permissions` ; `command{…}` et `cmd{…}`. Le message donne la ligne. Ce qui était déjà dans le fichier ne bloque rien, et
  se retire. Vaut aussi pour un envoi et un déplacement. Un `.yml` illisible, de plus de 1 Mo ou de plus de 100 niveaux est refusé.
- **Secrets partagés avec l'API** : `config.yml` de RebornConsole et de RebornGuardian, et toute copie d'un `config` de ces deux
  plugins ou de ShinobiCore, sont au **propriétaire seul**. `plugins/ShinobiCore/config.yml`, qui sert aux réglages courants, reste
  ouvert à l'administrateur avec ses secrets **masqués** : `"(masqué)"` à la lecture, la vraie valeur remise à l'enregistrement
  (`files.secrets.ts`). Il ne peut ni les changer, ni les déplacer, ni supprimer ou renommer le fichier. Si le fichier du serveur n'a
  plus ses secrets (écriture coupée en route), l'enregistrement est refusé : le propriétaire le remet en état.
- **Requêtes du bot** (`/v1/staff/*`) : contrat `REBORN-GAME-V1`, émetteur `bot`, secret `REBORN_WEBHOOK_SECRET`. Méthode, chemin, date
  (± 60 s), numéro unique et corps sont signés : une requête captée ne se rejoue pas. API et bot se publient **ensemble**.

**Page `/equipe`** (capacité `equipe.voir` : modérateur et plus ; changer un grade : `grades.changer`, inchangé) :

- onglet **Membres** : toute l'équipe, par famille de grade, avec double authentification active ou non, dernière activité,
  recherche, « Ajouter un membre » (chercher un joueur, choisir son grade, motif) ;
- onglet **Grades et accès** : ce que chaque grade peut faire, en phrases, avec le nombre de membres. Lecture seule : la table
  vit dans le code, une erreur de clic ne peut pas ouvrir le serveur.

## 6. Console

Le serveur de jeu **appelle** l'API ; personne n'appelle le serveur : ni port ouvert, ni RCON, ni accès à l'hébergeur.

```
panel ──► API (/v1/admin/console/*, JWT + capacité + 2FA) ──► file d'attente en mémoire
                                                                  ▲  │
serveur de jeu, plugin RebornConsole ── POST /v1/game/console/echange (signé) ──┘
```

**Plugin `RebornConsole`** (`minecraft/plugin-console`) : petit plugin Paper autonome, sans dépendance à ShinobiCore, pour
marcher aussi sur le serveur build et rester debout si ShinobiCore ne démarre pas.

### 6.1 Échange serveur → API

`POST /v1/game/console/echange`, garde `GameSignatureGuard` (contrat `REBORN-GAME-V1`, `game-signature.ts`), 90 par minute.

```jsonc
// requête
{ "protocole": 1,
  "session": "uuid du démarrage",             // change à chaque démarrage du serveur
  "etat": { "tps": 19.98, "mspt": 21.4, "joueurs": 12, "joueursMax": 60, "memoireMo": 5120, "memoireMaxMo": 10240,
            "version": "Purpur 26.3", "demarreA": 1798200000000 },
  "lignes": [ { "n": 1842, "t": 1798200294084, "niveau": "INFO", "source": "ShinobiCore", "texte": "…" } ],
  "resultats": [ { "id": "uuid", "etat": "faite" | "refusee" | "inconnue" | "mal_ecrite" | "erreur", "detail": "…" } ] }
// réponse
{ "commandes": [ { "id": "uuid", "commande": "list", "acteur": "Omar", "proprietaire": false, "expireA": 1798200324084 } ],
  "maintenant": 1798200294084,   // heure de l'API : le serveur en tire le temps qui reste, jamais de son horloge
  "ecoute": true,          // quelqu'un regarde : envoyer les lignes
  "depuis": 1700,          // dernière ligne connue de l'API pour cette session (0 = tout ce qui est gardé)
  "prochainMs": 1000 }     // 1000 quand on regarde, 5000 sinon
```

- La **réponse est signée** : `X-Reborn-Response-Signature` = hex(HMAC-SHA256(secret du serveur,
  `REBORN-REPONSE-V1\n<nonce de la requête>\n<corps brut>`)). Le plugin n'exécute rien sans signature valide.
- Le plugin garde les **500 dernières lignes** en mémoire. Il n'envoie rien tant que personne ne regarde. 200 lignes par
  envoi, 2 000 caractères par ligne, corps sous 256 Ko.
- Une commande **expire en 30 s** : jamais exécutée en retard, après un redémarrage par exemple. Un `id` déjà vu n'est pas
  rejoué. Le temps qui reste est `expireA - maintenant`, compté depuis l'envoi de la requête : l'heure du serveur de jeu ne
  compte pas. La commande part sur le fil principal, au nom de la console, et une ligne « [panel] Omar : /list » l'écrit au journal.
- **Masqué avant de quitter le serveur** (et de nouveau par l'API) : adresses IP, jetons, mots de passe
  (`/login`, `/register`, `password=`, `token=`, `secret=`).
- Réglages : `api-url`, `server-id`, secret (variable `REBORN_GAME_SECRET`, sinon `game-secret`). Vides, ils sont repris du
  `config.yml` de ShinobiCore s'il est là : rien à écrire sur le serveur dev. `commandes: true|false` et une liste
  `toujours-refusees` (défaut `op`, `deop`) que même l'API ne peut pas contourner : ni sous un autre nom de la même commande, ni
  derrière `execute … run`, `return run` ou `sudo <joueur>`.

### 6.2 Panel → API

| Route | Capacité | Rôle |
|---|---|---|
| `GET /v1/admin/console` | `console.voir` | `peutExecuter` et `raison` (double authentification à activer, ou à refaire) ; serveurs que ce compte peut voir : état, dernière nouvelle, commandes proposées |
| `GET /v1/admin/console/:serveur/lignes?apres=<n>&session=<id>` | `console.voir` | lignes nouvelles (la page interroge chaque seconde, s'arrête onglet caché) ; garder la page ouverte = « quelqu'un regarde » |
| `POST /v1/admin/console/:serveur/commandes` `{ commande, confirme? }` | `console.executer` | met en file ; rend l'`id` |
| `GET /v1/admin/console/:serveur/commandes?limite=50` | `console.voir` | dernières commandes envoyées du panel (qui, quoi, quand, issue) |

Tampon en mémoire : 2 000 lignes par serveur, rien sur le disque. L'historique des commandes est dans le journal d'audit.

### 6.3 Qui peut quoi (`apps/api/src/console/console.regles.ts`)

| Grade | Serveurs | Commandes |
|---|---|---|
| Propriétaire | tous | toutes ; les **sensibles** demandent une confirmation |
| Administrateur | tous | toutes sauf les **réservées** ; les sensibles demandent une confirmation |
| Responsable, Modérateur | dev, prod | `list`, `say`, `kick`, `tell`, `tps`, `mspt`, `ping` |
| Développeur | dev | les commandes de modération, les rechargements de nos plugins, `spark`, `version`, `plugins`, `combat`, `nexo` |
| Builder | build | `list`, `say`, `tps`, `time`, `weather`, `gamerule`, `difficulty`, `chunky`, `tp`, `gamemode`, et `mv` pour créer, charger, régler, copier et effacer un monde |
| autres | aucun | — |

- **Réservées** au propriétaire : `op`, `deop`, `stop`, `restart`, `reload`, `execute`, `function`, `sudo`, `lp`, `luckperms`,
  `whitelist off`, `ban-ip`, `pardon-ip`, `plugman`, `save-off`, leurs autres noms (`esudo`, `banip`…) et leurs variantes à préfixe
  (`minecraft:op`) ; et ce qui publie le journal du serveur (`mv dumps`, `nexo dumplog`, `essentials dump`) ou écrit sa mémoire
  (`spark heapdump`).
- **Réservé aussi, ce qui en cache une autre** : blocs et wagonnets de commande, clé `Command`, `run_command`, `click_event`,
  `debug function`, `cast`, `ms cast`, `mm test`. Refusé par l'API, et par le plugin quand la commande ne vient pas du propriétaire.
- **Un administrateur reste une personne de confiance.** Ces refus évitent l'accident et le raccourci, ils ne l'enferment pas : il écrit
  dans tout `plugins/`, donc il peut poser un plugin. On ne donne ce grade qu'à quelqu'un à qui on confierait le serveur.
- **Sensibles** : `stop`, `restart`, `reload`, `kill`, `ban`, `kickall`, `clear`, `mv delete`, `mv remove`, leurs autres noms, et toute
  commande qui vise tout le monde : `@a`, `@e`, un sélecteur avec `limit`, ou `*` seul.
- Le premier mot est normalisé (barre oblique, espaces, casse, préfixe `plugin:`) avant toute règle. Une commande : une ligne,
  256 caractères, aucun caractère de contrôle.
- **Double authentification obligatoire** pour envoyer une commande, et prouvée par la **session** : seule une connexion au panel avec
  le code à six chiffres la donne. Un jeton du launcher, ou une session ouverte avant l'activation, lit la console sans rien envoyer.
  Elle vaut **12 heures** et s'éteint à la déconnexion (§6.4).
- Le code à six chiffres : cinq essais par connexion, dix par quart d'heure et par compte, et chaque code ne sert qu'une fois.
- 20 commandes par minute et par compte.
- Chaque commande est inscrite au journal **avant** de partir (auteur, serveur, commande masquée), puis son issue. Journal en panne :
  elle ne part pas.

### 6.4 Connexion et session (`apps/api/src/auth`, `apps/api/src/discord`)

La console vaut ce que vaut la connexion : un jeton volé, celui du launcher compris, ne doit pas y mener.

- **Activer la double authentification** : dans Réglages, dans les **10 minutes** après une connexion au panel par Discord. Un jeton
  du launcher ou une session prolongée reçoit « reconnecte-toi d'abord ». Seule la session qui a demandé le QR code le confirme. Le
  launcher n'a jamais appelé ces routes.
- **Preuve du code** : 12 heures (`DUREE_PREUVE_MS`), puis raison `a_refaire`. Relue en base à chaque requête d'un jeton qui
  l'annonce : session fermée, code trop vieux ou double authentification coupée la retirent tout de suite, console et fichiers compris.
- **Se déconnecter** du panel ferme **cette** session côté serveur (`POST /v1/auth/logout` avec le jeton de prolongation), et toute
  copie de son jeton. Sans ce jeton (launcher), la route ferme toutes les sessions du compte, comme avant. Le jeton d'accès déjà
  émis lit encore le panel jusqu'à son échéance (15 minutes), sans console.
- **Discord d'un membre de l'équipe** : il ouvre le panel. Le remplacer ou le délier demande le code (en-tête `X-Reborn-Code` ; aucun
  écran ne le demande encore). Sinon, un administrateur passe la personne en **Whitelisté** depuis la page Équipe (pas en Joueur, qui
  rouvre sa candidature), elle change son Discord dans le launcher **déjà ouvert** (la porte de la bêta refuserait une nouvelle
  connexion), puis on lui rend son grade. La première liaison et les joueurs restent libres.
- **Journal** : `player.2fa.enable`, `player.2fa.disable`, `player.discord.link`, `player.discord.unlink`, sans secret ni code.
- **Adresses** : l'API lit celle de la personne derrière Caddy (`trust proxy` = 1), pour la connexion par code aussi : la détection des
  connexions suspectes marche donc au panel. `/v1/auth/*` : 60 requêtes par minute et par adresse, `/auth/me` à part
  (`debit-connexion.ts`). Une adresse de réseau local n'est pas limitée : ce serait celle du proxy.
- 5 000 connexions Discord en attente au plus. La page de retour du launcher n'écrit rien de l'adresse et n'accepte aucun script.

### 6.5 Créatures (`/creatures`, `components/creatures/`)

Le contrat entier est dans [`../technique/CREATURES.md`](../technique/CREATURES.md) §5. Même modèle que la console : un serveur à la
fois (`?serveur=dev`), état relu chaque seconde tant que l'onglet est visible, double authentification pour tout geste.

| Capacité | Donne | Grades |
|---|---|---|
| `creatures.voir` | la page, et le bouton « Mettre en pause » ou « Relancer » | Animateur, Game designer, Développeur, Modérateur, Responsable, Administrateur, Propriétaire |
| `creatures.poser` | faire apparaître, retirer | Animateur, Modérateur, Responsable, Administrateur, Propriétaire |
| `creatures.regler` | apparitions, plafonds, mondes, zones interdites | Game designer, Développeur, Responsable, Administrateur, Propriétaire |

- **En jeu** : combien il y en a, par créature, et le formulaire. Le bouton dit ce qu'il fait : « Faire apparaître 3 loups blancs ».
  La phrase du serveur s'affiche à côté du geste ; sans réponse au bout de 45 s, la page le dit.
- **Apparitions** : une ligne par groupe de biomes, puis les plafonds et les mondes. Tout se prépare sur la page ; une seule barre
  « Enregistrer » (Ctrl S) liste ce qui change et l'envoie, un ordre par partie. Un refus au milieu garde le reste de la saisie.
- **Deux personnes à la fois** : la page montre les réglages de l'autre et garde la saisie de côté. « Reprendre ma saisie » repose
  dessus seulement ce que l'on avait changé, créature par créature (`reglages.ts`, `fusionner`).
- Un droit manquant enlève le geste ; un serveur hors ligne le grise et laisse son dernier état. Un jeu figé alors que
  RebornConsole répond encore : la page dit depuis quand, et grise l'état.
- La liste des joueurs présents n'est envoyée qu'aux grades qui ont `creatures.poser`.
- **Noms des biomes** : `components/creatures/biomes.ts`, tirés du français de Minecraft 26.3. À relire à chaque version du jeu.
- **Démo** : `/creatures?creatures=…`, liste en tête de `dev/demo/creatures.ts`.

### 6.6 Carte (`/carte`, `components/carte/`)

Le monde vu du ciel, avec les joueurs, les zones de météo et les lumières. Même modèle que les créatures ; les deux pages partagent
`components/pont/` (lecture chaque seconde, ordres, suivi, serveur absent, ancien ou hors ligne).

| Capacité | Donne | Grades |
|---|---|---|
| `carte.voir` | la page, tout ce qui est posé, « Choisir sur la carte » depuis Créatures | Builder, Animateur, Game designer, Développeur, Modérateur, Responsable, Administrateur, Propriétaire |
| `carte.dessiner` | dessiner, redessiner, arrêter | Développeur, Responsable, Administrateur, Propriétaire |
| `meteo.poser` | zones, météo d'un monde, météo du serveur | Animateur, Modérateur, Responsable, Administrateur, Propriétaire |
| `lumieres.poser` | poser, régler, éteindre, retirer | Builder, Animateur, Modérateur, Responsable, Administrateur, Propriétaire |

L'outil Créature suit `creatures.poser` (§6.5). Tout geste demande la double authentification.

- **Trois gestes** : l'outil, un clic sur la carte, « Poser ». Tout le reste a déjà une bonne valeur. Ce qui va être posé se voit
  d'abord, en pointillés, avec sa portée. Après un envoi, les réglages restent et l'endroit s'efface : on enchaîne.
- **Près d'un joueur** (créature, lumière) : la liste, ou un clic sur sa tête.
- **Fiche** : un clic sur une zone ou une lumière. Modifier, déplacer (zone), éteindre (lumière), retirer avec confirmation. Quitter une
  fiche changée pose la question. Une lumière ne se déplace pas : la retirer, puis la reposer.
  À deux sur la même fiche, seuls les champs que l'on a touchés partent ; les autres suivent ce que règle l'autre.
- **En place** : la liste du serveur, tous mondes. Lumières : tri, plusieurs à la fois, « Vérifier ».
- **Une partie jamais dessinée** le dit et propose « Dessiner autour d'ici ». Un monde à plafond (Nether) ne se dessine pas.
- **Clavier** : flèches, `+` et `-` sur la carte, X et Z au formulaire ; Échap ferme la fiche, puis l'outil. **Au doigt** : un doigt
  déplace, deux zooment, un appui pose.
- **Dessin** (`moteur.ts`) : un seul `<canvas>`, sans bibliothèque. Une image n'est dessinée que si la vue ou son contenu a changé.
- **Mesure du 27/12**, mode démo, 600 tuiles, 40 joueurs, 128 zones, 200 lumières, processeur ralenti 4 fois : une image toutes les
  16,7 ms en médiane pendant un déplacement (95 % sous 50 ms), dessin de 1 à 8 ms ; aucun dessin en 10 s quand rien ne bouge.
- **Démo** : `/carte?carte=…`, liste en tête de `dev/demo/carte.ts`. Le monde y est inventé : aucune vraie carte dans le dépôt.

## 7. Sécurité et vitesse, sur tout le panel

- En-têtes : `Content-Security-Policy`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, `X-Content-Type-Options`,
  `Permissions-Policy`.
- Page Équipe : avertissement si un membre au-dessus de Helper n'a pas la double authentification.
- Chaque route `/v1/admin/*` exige une capacité ; un test parcourt les contrôleurs et échoue s'il en manque une.
- Parties lourdes (Markdown) chargées à la demande ; listes interrogées seulement onglet visible.
- JavaScript du premier chargement (compression comprise, `next build` du 25/12) : 103 Ko communs ; 133 à 159 Ko selon la page,
  206 Ko pour la fiche d'une candidature (mise en forme de l'histoire). Le 27/12 : 169 Ko pour la carte.

## 8. Règles d'usage arrêtées à la relecture

Deux contrôleurs ont parcouru le panel le 25/12. Ce qui suit en vient et vaut pour toute page nouvelle.

**Compteurs.** Une seule règle, menu et accueil : ce qui est **à moi** plus ce qui n'est **pris par personne**. Rouge : en retard.

**Rien ne se perd.**
- Fichier, article ou annonce non enregistré : lien, recherche, « G puis lettre », menu du compte, « Précédent » et
  fermeture de l'onglet posent tous la même question (`components/contenu/garde-sortie.ts`). Depuis le code, changer de page par
  `useNaviguer()`, jamais par `router.push`.
- Fenêtre ou tiroir : Échap, croix et clic à côté demandent si une saisie est en cours ; « Annuler » ferme.
- Réponse d'un ticket ou d'une candidature : le brouillon reste tant que l'onglet du navigateur est ouvert (`lib/brouillons.ts`).

**Boutons.**
- Un bouton garde son nom : ce qui manque s'écrit sous le champ, pas à la place du libellé.
- Il nomme le geste : « Marquer résolu », « Marquer arrivé », « Donner le grade Builder », « Expulser ». Ce qui se défait propose
  « Annuler » dans le message de confirmation.
- Recharger un plugin demande une confirmation avec le nom du serveur.

**Tableaux.** Une ligne qui s'ouvre porte un chevron, posé par `DataTable` : pas de colonne « Ouvrir ». Le statut ne répète pas le grade.

**Mots.** Candidature (pas « écrit en attente »), décidé (pas « tranché »), secondes (pas « ticks » ni « ms »), Création de personnage.
Le détail d'une entrée du journal est en français (`components/DetailJournal.tsx`) ; une clé inconnue s'affiche telle quelle, et se
nomme là.

**Au doigt.** Les rappels de touches disparaissent, les petits liens ont une zone de 40 px (`.cible`).

**Annonces.** « Publier » attend que les lignes du modèle soient complétées. Aperçu à côté dès 1 024 px, sinon « Rédiger / Aperçu ».

**Introuvable.** Joueur, candidature, ticket ou article absent : même écran, avec « Retour à la liste ». Un compte sans
grade staff lit pourquoi, et peut se déconnecter.

### Ce qui reste

- Console, « Expulser » et « Message privé » proposent les comptes connus, derniers connectés d'abord : le plugin n'envoie que le
  **nombre** de joueurs présents, pas leurs noms.
- Accueil d'un grade de création : pas de « fichiers récents », l'API ne sait pas les lister.

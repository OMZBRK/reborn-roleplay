# Reborn Light — la lumière améliorée

> **Référence technique, 2026-12-27** (`reborn-light` 1.4.0-r2, `reborn-hud` 0.5.7). Un développeur de l'équipe a écrit un
> mod client de lumière : ombres du soleil, lumière des lampes qui rebondit. Cette page dit ce que nous en gardons, ce
> que nous avons coupé, comment `reborn-hud` lui parle, et comment prendre sa prochaine livraison.
>
> **État** : livré à tous depuis le 27/12, éteint d'origine. La r2 fait aussi briller les lumières invisibles posées par le staff
> ([`LUMIERES_POSEES.md`](./LUMIERES_POSEES.md)). Versions en ligne : [`../ETAT_DES_LIEUX.md`](../ETAT_DES_LIEUX.md).
>
> **Ce dépôt est public : ni le jar du mod, ni sa source n'y entrent.** Ici, seulement notre côté du pont
> (`minecraft/mod-hud`, package `lumiere/`) et cette page.

---

## 1. Ce que voit le joueur

Paramètres › Graphismes › **Lumière** (page présente seulement si le mod est installé) :

| Réglage | Valeurs | D'origine |
|---|---|---|
| Lumière | Normale, Améliorée | **Normale** |
| Ombres du soleil | oui, non | oui |
| Force des lampes | 0 à 150 % | 100 % |
| Lueur (éclat des blocs qui brillent) | 0 à 150 % | 100 % |
| Netteté | 0 à 100 % | 0 % |

- **Normale** : le mod dort. C'est le jeu d'avant.
- **Améliorée** : le niveau « Medium » du mod, le seul que nous proposons. Les quatre autres réglages n'apparaissent
  qu'à ce moment.
- Changer de lumière refait le terrain autour du joueur : une courte saccade, une fois.
- « Réinitialiser la section » remet Normale et les valeurs d'origine.
- Un réglage que le mod ne connaît pas (il répond -1) n'est pas montré.
- Si la lumière améliorée ne peut pas tourner, la ligne est grise et l'aide dit pourquoi. Si Améliorée était choisie, la ligne
  reste cliquable : le joueur peut toujours revenir sur Normale.
- Si un pack de shaders est allumé, la page le dit et le mod s'endort au bout de cinq secondes. Le choix est gardé : la lumière
  revient dans la seconde qui suit l'arrêt du pack.

Aucune touche et aucune commande pour les joueurs.

## 2. Ce que nous avons coupé, et pourquoi

| Coupé | Pourquoi |
|---|---|
| Niveaux Low, High, Ultra et Cinematic | À partir de High, le mod remplace tout le brouillard du jeu : le mur de nos tempêtes et le fond noir de la création de personnage disparaissent. Low garde surtout sa météo, que nous n'utilisons pas |
| **Toute sa météo** (pluie, neige, nuages, brume, foudre, saisons, vie, sons, canal `rebornlight:weather`) | **Notre météo est la seule** (`meteo/MeteoClient`). Dès que celle du mod s'allume, elle retire nos colonnes de pluie et de neige et nos sons, même par temps clair. Ni un fichier, ni une commande, ni un serveur ne peuvent la rallumer |
| Ses sons | À 0 et jamais démarrés : nos ambiances et l'OST passent avant |
| Ses touches F8 et F9 | Déjà prises par le combat ; le jeu lance toutes les actions d'une même touche |
| Ses commandes et ses programmes graphiques lus dans un dossier (`-Drebornlight.shaders`) | Seulement si `REBORN_LUMIERE_DEV=1`. Chez un joueur, un programme sans brouillard laisserait voir les décors à travers nos tempêtes |
| Mac Intel | Désactivé, avec la raison en clair |

**Gardé exprès : l'inclinaison du soleil (28°).** Chez nous il est toujours midi. Sans elle, les ombres tomberaient à la
verticale et ne se verraient pas. `reborn-hud` la relit pour que ses rayons du grand soleil partent du vrai soleil (§4).

**Gardée exprès : l'image de notre météo.** Le ciel, le brouillard et la clarté des tempêtes sont ceux du jeu (décision du
26/12). Deux ajouts dans le mod, repérés « Reborn : » :

- **Clarté** (`uVeil`, `light.fsh` et `Renderer.plainNumbers`). Quand notre météo cache le soleil, sa part de lumière ne
  disparaît pas : elle revient sur le décor telle que le jeu la pose (niveau de ciel, coins assombris, teinte de chaque face).
  Sans cela, le sol était 5 à 15 % plus sombre sous la pluie et le sable.
- **Nuages de Distant Horizons** (`plainlight.fsh`, `cloudFog` dans `plain.glsl`). Au-dessus de la hauteur du monde, il n'y a
  qu'eux. Ils ne reçoivent ni notre brouillard ni la lumière du mod, seulement leur fondu au loin, recopié de Distant Horizons
  avec ses nombres d'origine. Ils dérivent avec l'heure réelle : d'une capture à l'autre, leur forme n'est jamais la même.

**Repli.** Le mod ne doit jamais fermer le jeu :

| Ce qui arrive | Ce que fait le mod |
|---|---|
| Une erreur, même une méthode disparue | Il s'endort jusqu'au prochain lancement. Si l'erreur revient alors, le choix repasse sur Normale |
| La carte graphique refuse ses programmes | Il s'endort, et le choix repasse sur Normale |
| Le jeu s'arrête net dans les premières secondes | Le lancement suivant se fait en Normale |
| Un de ses crochets dans le jeu ne trouve plus sa place (version du jeu qui a bougé) | Le jeu se lance normalement ; la lumière refuse de s'allumer et dit pourquoi (classe `Crochets`) |

Endormi, il a tout rendu : textures, programmes et mesures de la carte graphique, réglages de Distant Horizons. Le plugin
serveur livré avec le mod (sa météo) n'est pas installé.

## 3. L'entente entre les deux mods

`reborn-hud` ne compile pas contre le mod. Il lit une seule classe par son nom, `com.reborn.light.LumiereReborn` (mod
`reborn-light`), comme `armes/ArmesLien` le fait pour le combat. Une méthode absente, un type différent ou un autre numéro
d'entente : une ligne au journal, la page « Lumière » disparaît, rien d'autre ne change.

| Membre | Sens |
|---|---|
| `int PROTOCOLE` | Numéro de l'entente : **1** |
| `boolean disponible()` | Faux : Mac Intel, programme graphique refusé, panne |
| `String raison()` | Vide si tout va bien, sinon une phrase courte pour le joueur |
| `int niveau()` · `void niveau(int)` | 0 Normale, 1 Améliorée ; appliqué tout de suite et enregistré |
| `boolean dessine()` | La lumière améliorée est vraiment à l'écran |
| `int reglage(String)` · `void reglage(String, int)` | `ombres` (0 ou 1), `lampes` (0 à 150), `lueur` (0 à 150), `nettete` (0 à 100) ; -1 si la clé est inconnue |
| `float inclinaisonSoleil()` | En degrés ; 0 quand la lumière améliorée ne dessine pas |
| `void voile(float)` | 0 à 1 : combien notre météo cache le soleil |
| `long tempsCarteNanos()` | Temps de carte graphique de la dernière image mesurée, passes du mod seulement ; 0 sans mesure et au premier appel, qui l'allume |

Changer cette liste demande de changer `PROTOCOLE` **des deux côtés**.

**Retour en arrière.** Le mod se réveille seul au démarrage si le joueur avait choisi « Améliorée », même sans `reborn-hud`
pour l'éteindre. Tant que `reborn-light` est dans le manifest, ne pas remettre en ligne un `reborn-hud` d'avant la 0.5.6. S'il
le faut, publier dans le même manifest un `reborn-light` neutralisé : version supérieure, ni entrée ni mixin.

## 4. Côté `reborn-hud`

- **`lumiere/LumiereLien`** : le pont. En Normale, il ne calcule rien et n'appelle pas le mod. En Améliorée, à chaque tick, il
  pose le voile et relit l'inclinaison ; rien par image. Un curseur tenu à la souris n'envoie pas plus d'une valeur tous les
  4 ticks (le mod écrit son fichier à chaque envoi) ; la dernière part toujours.
- **`lumiere/LumiereRegles`** : les calculs, sans rien du jeu (`LumiereReglesTest`). Voile selon la météo :

  | Météo | Voile au plus | Atteint à |
  |---|---|---|
  | Pluie | 0,85 | 80 % |
  | Vent de sable | 0,7 | 90 % |
  | Brume | 0,9 | 70 % |
  | Blizzard, tempête de sable | 1 (plus aucune ombre) | 50 % |

  L'intensité lue contient déjà les fondus de la météo : le soleil revient doucement.
- **`meteo/MeteoClient.soleil`** : le seul changement dans notre météo. Le mod fait tourner le ciel de `t` degrés autour de
  l'axe X avant de poser le soleil ; à midi celui-ci part vers le sud (+Z). Sa direction est donc
  `(-sin a, cos a · cos t, cos a · sin t)`, avec `a` l'angle du ciel (0 à midi). À 0 degré, aucun calcul n'est fait : le
  résultat est celui d'avant, au bit près.
- **`menu/settings/GraphismesTab`** : la page, en dernier pour ne pas décaler les autres. Ouverte, elle relit l'état du mod
  quatre fois par seconde.

## 5. Où vit la source du mod

Dans un dépôt git **local et privé** sur la machine principale, `C:\Users\omarb\dev-cache\reborn-light`. Il n'a pas de dépôt
distant et ne doit pas en recevoir un public. Son premier commit est la livraison telle que reçue ; nos corrections viennent
après. Dans le code, chacune porte un commentaire qui commence par « Reborn : ». Le package Java et les fichiers de licence
ne changent pas.

Identité de notre version : mod `reborn-light`, nom « Reborn Light », version `<version du dev>-r<n>`, jar
`reborn-light-<version>.jar`, réglages dans `config/reborn-light.json`. Ce fichier n'est **jamais** livré par le manifest :
un fichier du manifest dont le contenu a changé est retéléchargé, et le choix du joueur serait perdu.

## 6. Prendre une nouvelle livraison du développeur

1. La ranger d'abord telle quelle, dans un commit à part, sur une branche partie du **premier** commit (source reçue).
2. Reporter nos corrections dessus : fusionner cette branche, puis chercher « Reborn : » et vérifier que chaque correction
   est encore là.
3. Relire dans sa source ce dont nous dépendons :
   - la météo est toujours éteinte, y compris ce qui est **nouveau** (nuages, sons, messages du serveur) ;
   - le niveau « Medium » ne remplace pas le brouillard ;
   - l'inclinaison du soleil tourne toujours autour du même axe et dans le même sens (§4) ;
   - la lueur et la netteté agissent encore au niveau « Medium » : c'est une correction à nous (`plainlight.fsh`,
     `Renderer.present`). Dans la version reçue le 26/12, elles ne servaient qu'à partir de High (lueur) ou avec
     l'anti-crénelage du mod (netteté) ;
   - aucune touche ni commande n'est revenue ; toute erreur endort le mod.
4. Comparer `LumiereReborn` au tableau du §3. Si une valeur d'origine a changé, la reprendre dans `LumiereLien.ORIGINE` et dans
   les aides de la page « Lumière ».
5. **Version du jeu** : `fabric.mod.json` s'arrête avant la suivante (`>=26.3 <26.4`), comme nos trois mods. Ne monter cette
   borne qu'après `./gradlew verifierShaders verifierMixins verifierSommeil --offline` sur le nouveau jeu, tout « bon ». Garder
   `"required": false`, `"defaultRequire": 0` et `"plugin"` dans `rebornlight.mixins.json` : la version du dev ferme le jeu
   au lancement dès qu'un crochet manque. Un nouveau mixin qui a le droit de manquer s'ajoute à `Crochets.FACULTATIFS`.
6. Monter le `-r<n>`, construire, puis lancer les deux bancs (§7) **avec le combat et Sodium installés**. Trois mods
   touchent la même étape du dessin des objets transparents (Reborn Light, Reborn Combat, `reborn-hud`) : regarder l'eau, les
   vitres et les effets du combat.
7. Publier comme les autres mods : [`../operations/PUBLICATION.md`](../operations/PUBLICATION.md).

## 7. Bancs

Les deux se jouent seuls depuis le menu principal : ils ouvrent leur monde solo (ou le créent au grain fixe) et ferment le
jeu à la fin. Ils rendent les réglages vidéo du joueur. Chez les joueurs, rien ne tourne et la boucle d'images du jeu n'est pas
touchée (`audit/BancMixins`).

```bash
cd minecraft/mod-hud
JAVA_HOME=/c/Users/omarb/dev-cache/jdk-25.0.4.1+1 REBORN_PERF_BANC=1 \
  REBORN_PERF_CASES="rien,lumiere,rien:tempete,lumiere:tempete,cochons30,rien" \
  ./gradlew runClient --offline -q -PlumiereJar=<jar du mod>
```

`-PlumiereJar` et `-PcombatJar` se donnent seuls ou ensemble.

### 7.1 Mesure (`REBORN_PERF_BANC=1`, `audit/PerfBanc`)

| Variable | Sens | Sans elle |
|---|---|---|
| `REBORN_PERF_CASES` | Cases, séparées par des virgules | `rien,lumiere,rien` |
| `REBORN_PERF_MONDE` | Dossier d'un monde dans `run/saves/`. **Une copie** : le banc y change des règles et y permet les commandes | `reborn-banc`, créé |
| `REBORN_PERF_POS` | « x y z lacet tangage » (jamais noté dans le dépôt) | point d'apparition, ou dernière place dans un monde donné |
| `REBORN_PERF_RD` | Distance de rendu | 12 |
| `REBORN_PERF_TAILLE` | Fenêtre | `1920x1080` |
| `REBORN_PERF_DUREE` | Secondes par mesure | 15 |
| `REBORN_PERF_CHAUFFE` | Secondes jouées avant la première case. Sans elle, un portable ralentit de 25 % pendant la mesure et le banc la refuse | 240 |

**Garder la fenêtre du jeu au premier plan et ne pas toucher au PC jusqu'à la fin.** Derrière une autre fenêtre, Windows bride
le jeu (vers 135 images par seconde) et toutes les cases se valent. Le banc attend d'être devant avant de commencer.

- **Une case** : des choses jointes par « + » (`rien`, `lumiere`, `cochons30`, `creatures30`), puis une météo et sa force si
  besoin (`:pluie`, `:sable`, `:brume`, `:blizzard`, `:tempete`, `:clair` ; `:pluie40` pour 40 %, 75 % sans nombre). Exemple :
  `lumiere+cochons30:tempete`.
- `creatures30` appelle par son nom `fr.reborn.hud.creature.CreaturesDebug.poser(int)`, du chantier des créatures (`poser(0)`
  les retire). Tant que cette classe n'existe pas, la case est notée « absente ».
- **Chaque case est mesurée deux fois**, après l'attente du terrain (20 s au plus), puis une chauffe : 6 s de fondus, plus la
  vie des plus longues volutes de la météo d'avant ou de la case (16 s pour la brume et le blizzard, 7,5 s pour le sable et la
  tempête, 3 s pour la pluie).
- **La mesure est refusée**, et le rapport dit pourquoi, si :
  - une case n'a pas été mesurée au premier plan du début à la fin ;
  - le joueur n'était pas en créatif, à la place voulue (le monde a refusé les commandes) ;
  - la case « rien » de la fin s'écarte de plus de 5 % de celle du début : la machine n'a pas tenu le même rythme. Le banc
    ajoute ces deux cases si la liste ne les a pas.
- La place écrite dans le rapport est la **vraie** place du joueur pendant la mesure.
- Résultats : `run/perf/rapport.txt` (à lire), `run/perf/rapport.json` (à traiter) et une capture par case dans
  `run/screenshots/perf/`.

Ce que disent les colonnes :

| Colonne | Mesure |
|---|---|
| ms/image, i/s | Durée moyenne d'une image, ticks du jeu compris, et la vitesse qui en découle |
| 1 % bas | Vitesse moyenne pendant les 1 % d'images les plus lentes : les saccades |
| pire | L'image la plus longue des deux mesures |
| carte | Durée de l'image vue de la carte graphique, **ses attentes comprises** ; « ? » si le moteur ne la donne pas |
| fil | Temps de processeur du fil de rendu. Proche de ms/image : le processeur freine ; bien plus bas : la carte freine |
| octets/im. | Mémoire allouée par image sur le fil de rendu |
| Java Mo | Mémoire Java occupée après nettoyage |
| écart ms | Temps en plus par image, face à la moyenne des deux cases « rien » |

**Mesure du 26/12** (Intel Iris Xe, 1600 × 900, distance 12, sans Distant Horizons) : « Améliorée » coûte **+3,0 ms par image**,
soit 185 i/s au lieu de 408 dans un monde vide. Sous la limite de 4 ms que l'on s'était fixée pour une puce intégrée. « Normale »
ne coûte rien. Ne jamais mesurer avec Distant Horizons : il fait tomber le jeu à 25-33 i/s et noie tout le reste.

La fenêtre est restée derrière une autre pendant cette mesure, que le banc marque donc « refusée ». Une série faite devant donne
la même vitesse à vide (397 à 418 i/s) : elle n'était pas bridée.

### 7.2 Captures (`REBORN_LUMIERE_DEBUG=1`, `audit/LumiereDebug`)

Les mêmes cadrages en Normale, puis en Améliorée : rue et forêt à midi, intérieur à lanternes, bord d'eau, nos cinq météos à
75 % (deux vues chacune, la rue et l'horizon), Byakugan, à terre et KO, création de personnage, inventaire, menu Échap, page
« Lumière » des Paramètres. Les rafales sont figées (`MeteoClient.heureFigee`) pour comparer la même seconde. Captures
`run/screenshots/lumiere/<rang>_<scène>_normale.png` et `_amelioree.png`. Sans le mod, seulement la moitié Normale :
c'est la référence. À chaque changement du mod, comparer trois images : sans le mod, Normale (doit être identique), Améliorée
(sous la météo, même clarté au sol à 3 % près ; dans les menus, seul le monde derrière change).

Le décor est celui du banc du Byakugan, plus une maison et un bassin, dans un monde à part (`reborn-banc-lumiere`).
`REBORN_LUMIERE_MONDE` donne la copie d'un autre monde, et `REBORN_LUMIERE_VUES="nom:x,y,z,lacet,tangage;…"` ajoute des vues
d'un vrai lieu (jamais notées dans le dépôt).

Petites fenêtres : `REBORN_AUDIT=1 REBORN_AUDIT_ONLY=menu_config` capture aussi la page « Lumière », avec toutes ses lignes puis
avec une seule.

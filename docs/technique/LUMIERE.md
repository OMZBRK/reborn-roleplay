# Reborn Light — la lumière améliorée

> **Référence technique, 2026-12-28** (`reborn-light` 1.4.0-r3, `reborn-hud` 0.5.8). Un développeur de l'équipe a écrit un
> mod client de lumière : ombres du soleil, lampes qui rebondissent, nuages en relief, pluie et eau détaillées. Cette page dit
> ce que nous en gardons, ce que nous avons coupé, comment `reborn-hud` lui parle, et comment prendre sa prochaine livraison.
>
> **État** : livré à tous depuis le 27/12, éteint d'origine. La r3 ajoute « Complète » et « Cinéma » ; elle ne marche qu'avec
> `reborn-hud` 0.5.8, **les publier ensemble** (§3). Les lumières invisibles posées par le staff brillent dans les trois niveaux
> du mod ([`LUMIERES_POSEES.md`](./LUMIERES_POSEES.md)). Versions en ligne : [`../ETAT_DES_LIEUX.md`](../ETAT_DES_LIEUX.md).
>
> **Ce dépôt est public : ni le jar du mod, ni sa source n'y entrent.** Ici, seulement notre côté du pont
> (`minecraft/mod-hud`, package `lumiere/`) et cette page.

---

## 1. Ce que voit le joueur

Paramètres › Graphismes › **Lumière** (page présente seulement si le mod est installé) :

| Choix | Ce qu'on voit | Pour qui |
|---|---|---|
| **Normale** (d'origine) | Le jeu d'avant : le mod dort | Petits PC |
| **Améliorée** | Ombres du soleil, lampes qui rebondissent. Notre météo comme avant | PC moyens |
| **Complète** | En plus : ciel et nuages en relief, pluie et neige détaillées, sol mouillé et flaques, eau vivante, éclairs ramifiés, végétation au vent | Bonne carte graphique |
| **Cinéma** | Complète, avec plus de finesse partout | Carte graphique puissante |

| Réglage | Valeurs | D'origine | Montré en |
|---|---|---|---|
| Ombres du soleil | oui, non | oui | Améliorée et plus |
| Force des lampes | 0 à 150 % | 100 % | Améliorée et plus |
| Lueur (éclat des blocs qui brillent) | 0 à 150 % | 100 % | Améliorée et plus |
| Netteté | 0 à 100 % | 0 % | Améliorée et plus |
| Nuages en relief | oui, non | oui | Complète, Cinéma |
| Eau | oui, non | oui | Complète, Cinéma |
| Végétation au vent | oui, non | oui | Complète, Cinéma |
| Finesse de l'image | Automatique, Pleine, Qualité, Vitesse | Automatique | Complète, Cinéma |

- La finesse automatique calcule l'image un peu plus petite puis l'agrandit, selon la carte et la taille de la fenêtre. C'est
  le réglage à baisser quand Complète rame ; les textes et les menus gardent toujours leur pleine finesse. Pendant le Byakugan,
  l'image repasse en pleine taille : ses contours lisent la profondeur du monde. Le KO et la concentration gardent la finesse choisie.
- Changer de lumière refait le terrain autour du joueur : une courte saccade, une fois.
- « Réinitialiser la section » remet Normale et les valeurs d'origine.
- Un réglage que le mod ne connaît pas (il répond -1) n'est pas montré.
- Un niveau que la carte refuse est gris et la page dit pourquoi. Le joueur peut toujours revenir sur Normale.
- Si un pack de shaders est allumé, la page le dit et le mod s'endort au bout de cinq secondes. Le choix est gardé : la lumière
  revient dans la seconde qui suit l'arrêt du pack.

Aucune touche et aucune commande pour les joueurs.

## 2. Qui décide, qui dessine

**Notre serveur décide de la météo, toujours.** Le mod ne choisit ni la pluie, ni le brouillard, ni la neige, ni le sable. Par
temps clair il fait seulement varier ses nuages, de « dégagé » à « quelques beaux nuages », lentement, d'après l'heure du monde :
tous les joueurs voient à peu près le même ciel.

| | Normale | Améliorée | Complète et Cinéma |
|---|---|---|---|
| Type, force, fondus, vent, cadence des éclairs | `reborn-hud` | `reborn-hud` | `reborn-hud` |
| Sons, tonnerre, ambiances | `reborn-hud` | `reborn-hud` | `reborn-hud` |
| Distance et teinte du brouillard | `reborn-hud` | `reborn-hud` | `reborn-hud` |
| Ciel, nuages, gouttes, flocons, grains, éclaboussures, éclairs | le jeu et `reborn-hud` | le jeu et `reborn-hud` | **le mod** |
| Sol mouillé, flaques, neige au sol, eau, végétation au vent | rien de plus | rien de plus | **le mod** |

**Le brouillard est une règle du jeu, pas un décor.** Nos tempêtes cachent les joueurs : on ne doit voir ni plus loin ni moins
loin en Complète. Le mod reçoit donc le brouillard posé par le jeu et par `reborn-hud` (début, fin, forme, teinte) et l'applique
tel quel au terrain, aux décors lointains, à l'eau, aux nuages et à la pluie. En Normale, les rideaux de gouttes et notre filtre
effacent aussi une silhouette avant ce brouillard ; en Complète, un voile de même force le remplace (`Ciel.voile`). Cela vaut pour tout brouillard : cécité, obscurité,
sous l'eau, lave, neige poudreuse, Byakugan, vide noir de la création de personnage. Le banc le mesure (§7.2) : le 28/12, un
pilier disparaît entre 9 % plus près et 1 % plus près qu'en Normale (pluie 43 blocs contre 39, blizzard 15 et 15, brume 11 et 11,
sable 28 et 28, tempête 15 et 15).

**Normale et Améliorée ne changent pas.** Rien des niveaux Complète et Cinéma n'y est compilé, réservé ni dessiné : les petits PC
gardent exactement l'image et le coût d'avant.

### 2.1 Ce que nous avons coupé

| Coupé | Pourquoi |
|---|---|
| Niveaux Low et Ultra | Trop proches des autres : quatre choix suffisent |
| Météo choisie par le mod (biomes, tirage au sort, saisons, aurores), son canal `rebornlight:weather` | Notre serveur décide, pour tous les joueurs en même temps. Ni un fichier, ni une commande, ni un serveur ne peuvent la rallumer |
| Ses sons | À 0 et jamais démarrés : nos ambiances et l'OST passent avant |
| Ses touches F8 et F9 | Déjà prises par le combat ; le jeu lance toutes les actions d'une même touche |
| Ses commandes et ses programmes graphiques lus dans un dossier (`-Drebornlight.shaders`) | Seulement si `REBORN_LUMIERE_DEV=1`. Chez un joueur, un programme sans brouillard laisserait voir les décors à travers nos tempêtes |
| Mac Intel | Désactivé, avec la raison en clair |

**Gardé exprès : l'inclinaison du soleil (28°).** Chez nous il est toujours midi. Sans elle, les ombres tomberaient à la
verticale et ne se verraient pas. `reborn-hud` la relit pour que ses rayons du grand soleil partent du vrai soleil (§4).

### 2.2 Nos ajouts dans le mod, repérés « Reborn : »

- **Clarté en Améliorée.** Quand notre météo cache le soleil, sa part de lumière ne disparaît pas : elle revient sur le décor
  telle que le jeu la pose. Sans cela, le sol était 5 à 15 % plus sombre sous la pluie et le sable.
- **Nuages de Distant Horizons en Améliorée.** Au-dessus de la hauteur du monde, il n'y a qu'eux. Ils ne reçoivent ni notre
  brouillard ni la lumière du mod, seulement leur fondu au loin. Ils dérivent avec l'heure réelle : d'une capture à l'autre, leur
  forme n'est jamais la même.
- **Une table « type et force → ciel » pour nos cinq météos**, en Complète et en Cinéma : couverture, noirceur, vent, pluie, neige,
  sable. Le vent de sable et la tempête, que le mod n'avait pas, y ont leurs grains.
- **Gouttes, flocons, grains et embruns réglés sur la teinte du brouillard.** Dans un blizzard blanc, un flocon blanc ne se voit
  pas : ils sont toujours un peu plus clairs que le mur, le sable un peu plus clair ou plus sombre. Gouttes et flocons sont aussi
  plus nombreux et plus gros que chez le développeur, dont la pluie se perdait dans la nôtre.
- **Des nuages de pluie gris, pas un disque ni un trou noir.** Le brouillard reçu couvre l'horizon et s'efface peu à peu vers le
  haut, où l'on voit le dessous des nuages.
- **Le sol des tempêtes garde sa clarté** (`Ciel.clarte`, `exposure.fsh`) : nos murs sont de la brume claire, pas la nuit. Au banc
  (`equite`), le sol reste entre −17 et +8 % de la Normale dans les sept météos ; en rue, jusqu'à −30 % dans la brume.
- **Une personne à l'ombre reste lisible** : elle garde au moins les deux tiers de la clarté que le jeu lui donne à cet endroit.
- **L'herbe, la terre et le sable boivent** : presque pas de flaques, aucun reflet du soleil. Le vent de sable sèche le sol en
  vingt-cinq secondes, le reste du temps il en faut presque trois minutes.
- **La pluie s'arrête doucement.** Les nuages pâlissent, puis s'ouvrent en une vingtaine de secondes.
- **Textes du monde nets.** Hologrammes, pseudos et panneaux sont dessinés après la lumière, avec la couleur du jeu.
- **Effets du combat avec les couleurs du jeu** : flammes, chakra, éclats et fumée sont posés par-dessus l'image finie, sans halo
  ni courbe de film. Devant l'eau ou une vitre, ils passent encore par elles, donc un peu plus pâles.
- **Vent dans les feuilles avec Sodium Extra.** Les deux mods changent le même programme du terrain ; ils passent maintenant l'un
  après l'autre, quel que soit l'ordre de chargement.

### 2.3 Repli

Le mod ne doit jamais fermer le jeu :

| Ce qui arrive | Ce que fait le mod |
|---|---|
| Une erreur, même une méthode disparue | Il s'endort jusqu'au prochain lancement. Si l'erreur revient alors, le choix repasse sur Normale |
| La carte graphique refuse les programmes de base | Il s'endort, et le choix repasse sur Normale |
| La carte refuse ceux de Complète et Cinéma | Seuls ces deux niveaux sont retirés, avec la raison ; Améliorée reste |
| Le jeu s'arrête net pendant une préparation (programmes, terrain avec le vent) ou dans les dix secondes d'image qui suivent | Le lancement suivant se fait en Normale |
| Un de ses crochets dans le jeu ne trouve plus sa place (version du jeu qui a bougé) | Le jeu se lance normalement ; la lumière refuse de s'allumer et dit pourquoi (classe `Crochets`) |

Endormi, il a tout rendu : textures, programmes et mesures de la carte graphique, réglages de Distant Horizons. Les visuels de
météo de `reborn-hud` reviennent au tick suivant. Le plugin serveur livré avec le mod (sa météo) n'est pas installé.

## 3. L'entente entre les deux mods

`reborn-hud` ne compile pas contre le mod. Il lit une seule classe par son nom, `com.reborn.light.LumiereReborn` (mod
`reborn-light`), comme `armes/ArmesLien` le fait pour le combat. Une méthode absente, un type différent ou un autre numéro
d'entente : une ligne au journal, la page « Lumière » disparaît, rien d'autre ne change.

| Membre | Sens |
|---|---|
| `int PROTOCOLE` | Numéro de l'entente : **2** |
| `boolean disponible()` | Faux : Mac Intel, programme graphique refusé, panne |
| `String raison()` | Vide si tout va bien, sinon une phrase courte pour le joueur |
| `int niveau()` · `void niveau(int)` | 0 Normale, 1 Améliorée, 2 Complète, 3 Cinéma ; appliqué tout de suite et enregistré |
| `int niveauMax()` | Le plus haut niveau que cette machine accepte |
| `boolean dessine()` | Le mod dessine vraiment, quel que soit son niveau |
| `boolean prendMeteo()` | Vrai : le mod dessine lui-même ciel et précipitations, `reborn-hud` retire ses visuels |
| `int reglage(String)` · `void reglage(String, int)` | `ombres` (0 ou 1), `lampes` (0 à 150), `lueur` (0 à 150), `nettete` (0 à 100), `nuages`, `eau`, `vegetation` (0 ou 1), `finesse` (0 automatique, 1 pleine, 2 qualité, 3 vitesse) ; -1 si la clé est inconnue |
| `float inclinaisonSoleil()` | En degrés ; 0 quand le mod ne dessine pas |
| `void voile(float)` | Améliorée : 0 à 1, combien notre météo cache le soleil |
| `void meteo(int, float, float)` | Complète et Cinéma, à chaque tick : type (les numéros de `MeteoClient`), force 0 à 1, distance de vue en blocs (0 : la météo ne la réduit pas) |
| `void vent(float, float)` | Direction en radians, force 0 à 1 |
| `void eclair(float)` | Un éclair maintenant, avec sa force. Le tonnerre reste à nous |
| `void scene(boolean)` | Vrai : une scène remplace le monde (vide noir de la création de personnage), aucun ciel |
| `long tempsCarteNanos()` | Temps de carte graphique de la dernière image mesurée, passes du mod seulement ; 0 sans mesure et au premier appel, qui l'allume |

Changer cette liste demande de changer `PROTOCOLE` **des deux côtés**, et de publier les deux mods ensemble : avec des numéros
différents, le joueur perd la page « Lumière », et le mod garde seul le niveau qu'il avait.

**Retour en arrière.** Le mod se réveille seul au démarrage si le joueur avait choisi un autre niveau que Normale, même sans
`reborn-hud` pour l'éteindre. Tant que `reborn-light` r3 est dans le manifest, ne pas remettre en ligne un `reborn-hud` d'avant la
0.5.8. S'il le faut, remettre la r2 avec lui, ou publier dans le même manifest un `reborn-light` neutralisé : version supérieure, ni
entrée ni mixin.

## 4. Côté `reborn-hud`

- **`lumiere/LumiereLien`** : le pont. En Normale, il ne calcule rien et n'appelle pas le mod. En Améliorée, à chaque tick, il
  pose le voile et relit l'inclinaison ; rien par image. En Complète et en Cinéma, il dit à chaque tick la météo, le vent et les
  scènes, puis relit `prendMeteo`. Un curseur tenu à la souris n'envoie pas plus d'une valeur tous les 4 ticks (le mod écrit son
  fichier à chaque envoi) ; la dernière part toujours.
- **Serveur sans notre météo** (celui des constructeurs) : la pluie du monde est transmise, sinon on l'entendrait sans la voir.
- **`lumiere/LumiereRegles`** : les calculs, sans rien du jeu (`LumiereReglesTest`). Voile selon la météo :

  | Météo | Voile au plus | Atteint à |
  |---|---|---|
  | Pluie | 0,85 | 80 % |
  | Vent de sable | 0,7 | 90 % |
  | Brume | 0,9 | 70 % |
  | Blizzard, tempête de sable | 1 (plus aucune ombre) | 50 % |

  L'intensité lue contient déjà les fondus de la météo : le soleil revient doucement.
- **`meteo/MeteoCourbes`** : les distances du brouillard, sans rien du jeu. La même valeur va à l'écran et au mod.
- **`meteo/MeteoClient`** : quand `prendMeteo()` est vrai, il ne dessine plus ni colonnes, ni éclaboussures, ni flocons, ni
  grains, ni volutes, ni filtre. Il garde l'état, les fondus, le brouillard, la cadence des éclairs et tous les sons.
- **`meteo/MeteoClient.soleil`** : le mod fait tourner le ciel de `t` degrés autour de l'axe X avant de poser le soleil ; à midi
  celui-ci part vers le sud (+Z). Sa direction est donc `(-sin a, cos a · cos t, cos a · sin t)`, avec `a` l'angle du ciel (0 à
  midi). À 0 degré, aucun calcul n'est fait : le résultat est celui d'avant, au bit près.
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
   - le mod ne **choisit** toujours aucune météo, y compris par ce qui est **nouveau** (biomes, saisons, sons, messages du serveur) ;
   - au niveau « Medium » (Améliorée), rien ne remplace le brouillard, le ciel, les nuages ni la pluie du jeu ;
   - aux niveaux « High » et « Cinematic » (Complète, Cinéma), chaque passe nouvelle ou changée reçoit le brouillard du jeu au
     lieu du sien, et s'arrête pendant une scène ;
   - les programmes et textures des niveaux « High » et plus ne se créent qu'à partir de Complète ;
   - l'inclinaison du soleil tourne toujours autour du même axe et dans le même sens (§4) ;
   - la lueur et la netteté agissent encore au niveau « Medium » : c'est une correction à nous (`plainlight.fsh`,
     `Renderer.present`). Dans la version reçue le 26/12, elles ne servaient qu'à partir de High (lueur) ou avec
     l'anti-crénelage du mod (netteté) ;
   - un crochet qui change une valeur rendue par le jeu ne sort pas avant les autres mods (`@ModifyReturnValue`, pas `@Inject`
     avec retour) : en jeu de développement, Fabric mélange l'ordre des mods à chaque lancement, et un défaut de ce genre ne
     se voit qu'une fois sur deux ;
   - aucune touche ni commande n'est revenue ; toute erreur endort le mod.
4. Comparer `LumiereReborn` au tableau du §3. Si une valeur d'origine a changé, la reprendre dans `LumiereLien.ORIGINE` et dans
   les aides de la page « Lumière ».
5. **Version du jeu** : `fabric.mod.json` s'arrête avant la suivante (`>=26.3 <26.4`), comme nos trois mods. Ne monter cette
   borne qu'après `./gradlew verifierShaders verifierMixins verifierSommeil --offline` sur le nouveau jeu, tout « bon ». Garder
   `"required": false`, `"defaultRequire": 0` et `"plugin"` dans `rebornlight.mixins.json` : la version du dev ferme le jeu
   au lancement dès qu'un crochet manque. Un nouveau mixin qui a le droit de manquer s'ajoute à `Crochets.FACULTATIFS`.
6. Monter le `-r<n>`, construire, puis lancer les deux bancs (§7) **avec le combat et Sodium installés**. Trois mods
   touchent la même étape du dessin des objets transparents (Reborn Light, Reborn Combat, `reborn-hud`) : regarder l'eau, les
   vitres et les effets du combat. Comparer Normale et Améliorée avec la version d'avant (§7.2).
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

- **Une case** : des choses jointes par « + » (`rien`, `lumiere`, `complete`, `cinema`, `cochons30`, `creatures30`), puis une météo et sa force si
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

**Mesures du 28/12, jar 1.4.0-r3** (Intel Iris Xe, 1600 × 900, distance 12, finesse automatique, sans Distant Horizons, fenêtre
devant du début à la fin). La première date d'avant les derniers réglages de la pluie, la seconde est faite sur le jar final, le
soir, après des heures de banc et batterie en charge :

| Case | 18 h : i/s | 1 % bas | ms/image | 22 h 34 : i/s | 1 % bas | ms/image |
|---|---|---|---|---|---|---|
| Normale (moyenne des deux) | 354 | 140 | 2,83 | 284 | 110 | 3,52 |
| Améliorée | 171 | 118 | 5,85 | 123 | 64 | 8,16 |
| Complète, temps clair | 81 | 46 | 12,30 | 57 | 36 | 17,54 |
| Complète, pluie à 75 % | 73 | 49 | 13,66 | 60 | 38 | 16,82 |
| Cinéma, temps clair | 54 | 38 | 18,69 | 39 | 27 | 25,81 |

**Lire les rapports, pas les chiffres bruts.** Le soir, toute la machine était plus lente, Améliorée comprise, dont aucun
programme n'avait changé. Face à Améliorée, Complète coûte 2,1 fois plus par image dans les deux séries (2,1 à 2,3 sous la pluie)
et Cinéma 3,2 fois. Sur cette puce, Complète tourne donc entre 57 et 81 images par seconde selon l'état du portable (cause non
mesurée : chaleur ou charge de la batterie).

Le banc marque les deux séries « refusées » : entre le début et la fin, la case « rien » a bougé de 11,8 % puis de 19,7 %, pour 5 %
permis. À refaire au calme, batterie pleine. C'est la carte graphique qui freine : plus la fenêtre est grande,
plus c'est lent, et Distant Horizons vient en plus.

**Mesure du 26/12** (Intel Iris Xe, 1600 × 900, distance 12, sans Distant Horizons) : « Améliorée » coûte **+3,0 ms par image**,
soit 185 i/s au lieu de 408 dans un monde vide. Sous la limite de 4 ms que l'on s'était fixée pour une puce intégrée. « Normale »
ne coûte rien. Ne jamais mesurer avec Distant Horizons : il fait tomber le jeu à 25-33 i/s et noie tout le reste.

La fenêtre est restée derrière une autre pendant cette mesure, que le banc marque donc « refusée ». Une série faite devant donne
la même vitesse à vide (397 à 418 i/s) : elle n'était pas bridée.

### 7.2 Captures (`REBORN_LUMIERE_DEBUG=1`, `audit/LumiereDebug`)

Les mêmes cadrages dans chaque lumière. Captures `run/screenshots/lumiere/<rang>_<scène>_<lumière>.png` ; sans le mod, seulement
la moitié Normale : c'est la référence. Les rafales sont figées (`MeteoClient.heureFigee`) pour comparer la même seconde.

| Variable | Sens | Sans elle |
|---|---|---|
| `REBORN_LUMIERE_NIVEAUX` | Lumières à jouer, dans l'ordre : `0` Normale, `1` Améliorée, `2` Complète, `3` Cinéma | `0,1,2` |
| `REBORN_LUMIERE_SCENES` | Scènes, par leur nom (ci-dessous) | la première moitié du tableau |
| `REBORN_LUMIERE_FINESSE` | Finesse de l'image, 0 à 3 | automatique |
| `REBORN_LUMIERE_MONDE` | La copie d'un autre monde, dans `run/saves/` | `reborn-banc-lumiere`, créé |
| `REBORN_LUMIERE_DECOR` | `garde` : le monde donné a déjà son décor. Les arbres poussent au hasard : sans cela, deux séries n'ont pas les mêmes | posé à chaque fois |
| `REBORN_LUMIERE_VUES` | `"nom:x,y,z,lacet,tangage;…"` : des vues d'un vrai lieu, jamais notées dans le dépôt | aucune |

| Scène | Ce qu'elle montre |
|---|---|
| `lieux`, `ciel` | Rue, forêt, intérieur à lanternes, bord d'eau ; le ciel |
| `meteo` | Pluie à 30, 75 et 100 %, éclair, abri (rien ne tombe sous un toit), bord d'eau sous la pluie, puis les quatre autres météos à 75 % |
| `reperes` | **Distance de vue** : des piliers noirs tous les 4 blocs dans chaque météo. Le journal dit où ils disparaissent, et « ÉCHEC » si une lumière s'écarte de plus de 15 % de la Normale |
| `effets`, `ecrans` | Byakugan, à terre, KO, vide noir ; création de personnage, inventaire, menu Échap, page « Lumière » |
| `textes` (sur demande) | Hologramme, bulle /me, vitres, particules du combat, joueur de dos |
| `voiles` (sur demande) | Les brouillards du jeu : cécité, obscurité, sous l'eau, lave, neige poudreuse |
| `heures` (sur demande) | Lever, coucher, nuit claire, lumière invisible posée, nuit de pluie |
| `equite` (sur demande) | Quatorze mannequins de 8 à 44 blocs dans chaque météo. Le journal donne, sur une seule image, le contraste de chacun et la clarté du sol face à la Normale ; « ÉCHEC » si le sol s'en écarte de plus de 30 % |
| `fondu`, `dimensions` (sur demande) | La pluie qui commence puis s'arrête ; Nether et End, puis retour |
| `options` (sur demande) | Nuages en relief, eau et végétation coupés l'un après l'autre, puis les trois finesses de l'image |
| `bascule` (sur demande) | Douze changements de lumière à la suite, avec la mémoire au journal, puis sortie et retour dans le monde |
| `atelier` (sur demande) | Le jeu reste ouvert et joue des ordres, voir plus bas |

**Les piliers ne suffisent pas** : noirs et mesurés sur cinq images, ils ne disent rien d'une personne sous une pluie qui cache.
Avant de publier, jouer aussi `equite` en Normale puis en Complète et comparer les contrastes, distance par distance.

**L'atelier** (`audit/LumiereAtelier`) sert à régler une image sans relancer Minecraft. Déposer un fichier
`run/lumiere-atelier.txt`, un ordre par ligne ; il devient `.fait` quand tout est joué. Ordres : `niveau 2`, `meteo 1 0.75` (les
numéros de `MeteoClient`), `place dx dy dz lacet tangage`, `marche dx dz ticks`, `attendre 60`, `terrain`, `capture nom`, `eclair`,
`ko`, `byakugan`, `debout`, `vue yeux|dos|face`, `reglage clé valeur`, `cmd …`, `fin`.

**À chaque changement du mod, comparer** : Normale et Améliorée avec les captures de la version d'avant (rien ne doit bouger ; sous
la météo en Améliorée, même clarté au sol à 3 % près), et Complète avec Normale. Pour que la comparaison vaille au pixel près :

- sans Distant Horizons, nuages du jeu coupés, et le même nom de joueur (`--args="--username …"`) ;
- une première série pose le décor ; les suivantes repartent d'une copie de son monde, avec le dossier `players` du monde d'avant
  (la place de départ), et `REBORN_LUMIERE_DECOR=garde` ;
- deux séries de la **même** version pour connaître le bruit : gouttes, flocons, eau animée, bras des figurants.

**Après un changement de taille d'image**, regarder aussi le KO et les trois finesses, juste après une pluie, sous OpenGL **et**
sous Vulkan (`preferredGraphicsBackend` dans `run/options.txt`). Le 28/12, une passe du mod lisait là une texture jamais dessinée :
écran presque noir sous OpenGL, bruit coloré sous Vulkan. Les scènes à jouer : `meteo,effets,fondu,options`.

Le décor est celui du banc du Byakugan, plus une maison, un bassin et un abri ; `reperes` pose ses piliers et les retire.

Petites fenêtres : `REBORN_AUDIT=1 REBORN_AUDIT_ONLY=menu_config` capture aussi la page « Lumière », avec toutes ses lignes puis
avec une seule.

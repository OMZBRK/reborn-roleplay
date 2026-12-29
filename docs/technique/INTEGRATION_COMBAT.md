# Intégrer le système de combat (Reborn Combat)

> Pour le développeur du combat et pour qui prépare une version. Côté jeu :
> [`../gameplay/COMBAT_ARMES.md`](../gameplay/COMBAT_ARMES.md). Outil : [`tools/combat-adapter`](../../tools/combat-adapter/README.md).
> Pour ajouter une technique : [`AJOUTER_UNE_TECHNIQUE.md`](./AJOUTER_UNE_TECHNIQUE.md).
>
> **Reçu le 29/12 : plugin 1.209.0, mod client 2.248.0**, assemblé avec le travail du second développeur (§1.1). Ce qui
> change : §4.5. **Sur le serveur dev depuis le 29/12** : `1.209.0-r2` et `2.248.0-r1`. Joué le 29/12 sur un serveur local, un vrai client contre un joueur simulé (§9).
> **Avant, depuis le 25/12** : `1.74.0-r3` et `2.90.0+r3` (§4.4). Ce qui tourne sur le serveur est dans
> [`ETAT_DES_LIEUX.md`](../ETAT_DES_LIEUX.md).
> Publiés **en un seul bloc** : ShinobiCore, RebornCombat, `reborn-combat` et `reborn-hud` 0.5.9.

**En une phrase :** le moteur de combat garde ses coups, ses animations et ses effets ; tout ce qui touche au personnage
(chakra, stats, KO, droit d'agir) passe par une seule porte de ShinobiCore, `CombatService`.

---

## 1. Ce qui est en place

```
jars du développeur ──► tools/combat-adapter ──► reborn-combat-<v>-r<n>.jar          (mod client)
                        noms, textes, correctifs    reborn-combat-plugin-<v>-r<n>.jar  (plugin RebornCombat)
                        + pont CombatPont             reborn-combat-<v>-r<n>-sans-tiers.jar  (option --sans-tiers, §7)
                                                              │
                                                              ▼
                                            ShinobiCore : CombatService (chakra, stats, KO, états, clan)
```

- **`CombatService`** (`ShinobiCore/…/api/CombatService.java`) : l'API publique, stable et commentée.
- **`CombatPont`** (`minecraft/shinobi/CombatPont`) : les appels à cette API, que l'outil greffe dans le plugin. Ce
  n'est **pas** un plugin à déployer.
- **Le serveur dit au mod quels styles lui sont fermés** : message `60` du canal `reborn:armes` (serveur vers mod), un octet
  pour le nombre, puis un octet par style. La roue et les onglets de l'arbre les cachent. Envoyé à l'arrivée et à chaque
  changement (personnage, clan, droit du staff, réglage).
- Quand les sources du combat appelleront `CombatService` elles-mêmes, l'outil le verra et ne greffera plus rien.

Le mod client et le plugin se publient **toujours ensemble** : ils partagent un protocole sans numéro de version.

### 1.1 Deux développeurs, un seul combat

Le combat vient de **deux développeurs**, et nous assemblons leurs deux travaux (décision du 29/12) :

| Développeur | Son travail | Dernière livraison |
|---|---|---|
| **du moteur** | le moteur, les styles, les techniques de nature et de corps à corps | plugin 1.209.0, mod 2.248.0 |
| **des clans** | Jūken (Hyūga), techniques Uchiha, tomoe, adversaires d'entraînement | 1.74.0 et 2.90.0, partis d'un moteur plus ancien |

La livraison du moteur ne contient **pas** le travail des clans. L'outil le reprend dans la 1.74 / 2.90 et le remet dans le
nouveau moteur, à chaque passage : c'est la **greffe** (paquet `fusion` de `tools/combat-adapter`).

```
moteur 1.209 / 2.248 ─────────────────────┐
                                           ├─► greffe ─► noms, textes, correctifs, pont ─► les deux jars Reborn
clans, pris dans 1.74 / 2.90 ─────────────┘
   (--clans-plugin, --clans-client)
```

- **Un numéro était pris deux fois** : le style 9 est le Kenjutsu lourd chez l'un, le Jūken chez l'autre. **9 = Kenjutsu lourd,
  10 = Jūken.** Les styles 1 à 8 ne bougent pas. Aucun numéro de message ni format ne change.
- **Le Jūken d'un joueur le suit.** Le mod écrit chez lui (`config/reborn-combat_vue.json`) le numéro de son dernier style et une barre par
  numéro : à la première lecture, 9 devient 10, une seule fois (repère `jukenDeplace`). Le serveur, lui, n'enregistre aucun numéro
  de style : arbre et emplacements sont rangés par identifiant de technique.
- `reborn-hud` trouve le Jūken par son **nom** dans la liste des styles du mod, jamais par son numéro (`ArmesLien.juken`).
- Un appel de l'ancien moteur vers les clans qui n'a plus sa place dans le nouveau **arrête l'outil** : rien ne se perd en silence.
- **La greffe est une solution d'attente.** Le mieux : que les deux partent de la même base et livrent ensemble (§6).

---

## 2. Les noms à reprendre dans les sources

| Quoi | Dans les jars reçus | À écrire |
|---|---|---|
| Paquet Java | `fr.shinoda.murasama` | `fr.reborn.combat` |
| Classe du plugin | `ShinodaMurasama` | `RebornCombat` |
| Nom du plugin | `TestReborn` | `RebornCombat` |
| Id du mod, espace des ressources, dossiers du jeu | `shinoda_murasama` | `reborn-combat` |
| Canal réseau (deux sens) | `shinoda:murasama` | `reborn:armes` |
| Clés enregistrées sur le joueur | `shinodamurasama:…` | `reborncombat:…` |
| Permission | `shinodamurasama.admin` | `reborncombat.admin` |
| Commande | `/murasama`, `/testreborn` | `/combat` (alias `/murasama`) |
| Membres ajoutés par les mixins | `shinodaMurasama$…` | `rebornCombat$…` |
| Auteur affiché | — | `Reborn Team` |

- `reborn:combat` est déjà pris par `reborn-hud` : ne pas l'utiliser.
- **Figer les clés enregistrées avant l'ouverture.** Les changer ensuite ferait perdre la progression des joueurs.
- `fabric.mod.json` : `minecraft` en `>=26.3 <26.4`. `plugin.yml` : `depend: [ShinobiCore]`.
- Textes : français avec accents, tutoiement, aucune écriture japonaise décorative.

---

## 3. L'API à appeler

`CombatService.get()` renvoie `null` si ShinobiCore est absent : dans ce cas, pas de combat. Le pont ferme aussi le combat,
avec le même message au démarrage, si ShinobiCore est trop ancien pour avoir `regenerer`, `garde`, `geste`, `refusTechnique` et
`dojutsu`. Tout s'appelle depuis le thread principal.

| Moment | Appel |
|---|---|
| Prendre un style, frapper, garder, esquiver, sauter, lancer | `refus(joueur, Action.…)` : `null` = permis, sinon la phrase à afficher (vide = rien à dire) |
| À chaque tick d'un coup, d'une garde ou d'une charge | le même `refus` : l'action s'arrête si le joueur tombe, est ligoté, passe en scène… |
| Technique de nature | `refusNature(joueur, "katon")` |
| Au démarrage et après un rechargement | `catalogue(liste)` : la liste vivante des techniques (identifiant, nom, nature ou style, ligne, points, description), « débloquée ? » (payée dans l'arbre **et** permise) et « permise ? » (ni fermée, ni réservée à un autre clan) ; `null` à l'arrêt |
| Avant de lancer une technique | `refusTechnique(joueur, id)` : connue et posée ([emplacements](../gameplay/EMPLACEMENTS_TECHNIQUES.md)) ? `null` tant que ce système est éteint |
| Payer une technique | `payer(joueur, coûtDeBase)` : débite tout ou rien |
| La technique est partie | `lancee(joueur, id)` : sa maîtrise monte |
| Afficher la jauge | `chakra`, `chakraMax`, `cout` |
| À chaque tick, touche de recharge tenue | `regenerer(joueur, secondes)`. Le moteur n'ajoute **jamais** de chakra |
| Garde levée ou baissée | `garde(joueur, true/false)` |
| Style pris ou rangé, geste commencé ou fini | `geste(joueur, enStyle, enGeste)` : le reste de Reborn laisse alors ses touches et ses sauts |
| **Tout dégât** | `porter(Coup.mains / arme / technique, infliger)` |
| Recul, étourdi, attraction | seulement si `peutViser(attaquant, cible)`, et si le coup `porte()` pour la mêlée |
| Étourdir un joueur | `etourdir(joueur, ms)`, puis `finEtourdi(joueur)` si c'est levé avant |
| Accroché à un mur | `auMur(joueur)` : le style se range et revient en quittant le mur |
| Ranger l'arbre, les points, la couleur | par `personnage(joueur)`, jamais par compte Minecraft |
| Réserver un style ou une technique à un clan | `clan(joueur)` : le clan du personnage actif, `null` s'il n'en a pas |
| Ouvrir un Sharingan, compter ses tomoe | `dojutsu(joueur, "sharingan")` : le stade de la fiche (1 à 3) ; 0 = pas de droit, pas d'œil qui voit, ou pas encore éveillé |
| Pousser ou soulever | jamais si `estKo(cible)`, sauf le coup qui vient de mettre à terre |

```java
CombatService reborn = CombatService.get();

String refus = reborn.refus(joueur, Action.TECHNIQUE);
if (refus == null) refus = reborn.refusNature(joueur, "katon");
if (refus != null) { if (!refus.isEmpty()) afficher(joueur, refus); return; }
if (!reborn.payer(joueur, 5000)) { afficher(joueur, "Pas assez de chakra."); return; }

// plus tard, à l'impact
Issue issue = reborn.porter(Coup.technique(joueur, cible, base, "katon_boule", "katon"));
if (issue.porte()) reculer(cible);
```

**La recharge est refusée** (`Action.RECHARGE`) pendant ce qui se paie en chakra ou se tient : course de chakra, incantation
d'une technique de Reborn et 0,6 s après son départ (sans message), méditation, paume de soin, prise à la gorge, exécution,
portage, fouille, sceau de contention (une phrase courte). La règle est dans le code de ShinobiCore, pas dans `etats.yml` : elle
vaut aussi sur un serveur qui garde son ancien fichier.

**Quatre règles :**

1. Jamais `setHealth` sur un joueur, jamais de dégât hors de `porter` : ce serait une mort vanilla et un coup sans auteur.
2. La défense du plugin (garde, parade, esquive) écoute les dégâts en priorité **`NORMAL`**. Reborn décide du KO en
   `HIGH` : à égalité, un coup paré pouvait mettre KO.
3. Les PNJ du moteur (`/combat pnj`) gardent leur propre calcul de dégâts.
4. Un coup qui cherche ses cibles lui-même (comme les jets d'os) suit les mêmes règles qu'un coup de mêlée : même filtre de
   cibles, mêmes dégâts, poussée et étourdi seulement si le dégât est accepté.

---

## 4. Défauts à corriger dans les sources

### 4.1 Corrigés chez nous par l'outil

L'outil les refait à chaque livraison. Quand un défaut est corrigé dans les sources, il le contrôle et écrit « déjà corrigé
par le développeur ». Si le code a changé sans que le défaut soit clairement parti, il écrit `!!`, sans bloquer.

| Où | Défaut | Attendu |
|---|---|---|
| Client, `MurasamaClient.tick` → `ThirdPerson.tick` | reçoit toujours « vrai » : 3e personne, viseur et ciblage imposés partout, même hors combat | passer la condition « style actif », calculée juste au-dessus |
| Client, `Anim.libreOk` | les poses « libres » écrasent emotes, démarches et mudras de **tous** les joueurs | aucune pose hors style de combat |
| Client, `EfnAssets.buildPack` | copie toutes les images : l'atlas des particules passe de 0,5 à 128 Mo | ne copier que les images utilisées |
| Client, `Rapport.envoyer` | envoie liste des mods et lignes de journal sans accord | coupé par défaut (`-Dreborn.combat.rapport=true` pour l'autoriser), ou demander au joueur |
| Client, `EfSource` | télécharge des jars et fouille le dossier Téléchargements si les données manquent | à supprimer |
| Client, sol et icônes des 64 Poings | caractères chinois dessinés au sol et sur deux icônes | huit ronds de huit points, icônes redessinées |
| Client, `feu.png` | 2048 × 6144 (13,5 Mo), chargée au premier effet : l'image se fige (lu, pas mesuré en jeu) | moitié en largeur et en hauteur, chargée au démarrage |
| Client, style 9 | second Byakugan : éclat plein écran, yeux et son | un seul, celui de Reborn (touche O) |
| Client, `Techniques.lireArbre` → `ajouterABarre` | plusieurs techniques arrivent ensemble (connexion, changement de clan) : la barre est relue avant que `DEBLOQUEES` soit à jour, et n'en garde qu'une | mettre `DEBLOQUEES` à jour d'abord, ranger ensuite |
| Plugin, `Arbre.sync` | l'arbre part avant le choix du personnage : c'est celui du compte, vide, et le suivant passe pour des déblocages | attendre le personnage |
| Client, touche de recharge | envoyée dans un seul style | dans tous les styles. **Corrigé par le développeur en 2.45** |
| Client, touches | 8 sur 11 déjà prises par `reborn-hud` | C garde, G esquive, V recharge, R coup lourd, L mode combat, F8 techniques, F9 arbre, les autres sans touche |
| Client, phrases « touche L » (`MurasamaClient`, `EcranVue`) | la touche est écrite en dur | celle que le joueur a réglée (`Disponibles.touche`) |
| Plugin, `Combat.onDamage` | priorité `HIGH`, comme le KO | `NORMAL` |
| Plugin, `Combat.onDamage` | un style pris annule aussi les techniques de Reborn (même cause de dégâts qu'un clic) | n'annuler que le vrai clic (`CastAttribution.isGenuineMelee`) |
| Plugin, `Envol.saut` | retomber de son propre double saut blesse | sa hauteur (4 blocs) comptée en moins dans la chute |
| Plugin, `Combat.onDamage` | courir bloque gratuitement tout coup de face, techniques comprises | règle retirée. **Corrigé par le développeur en 1.74** |
| Plugin, `Combat.onDamage` | aucun joueur ne se blesse plus en tombant, même sans style | seulement les PNJ, et son propre double saut |
| Plugin, `Weapon.createTanto` | le Tantō porte le marqueur des Chaînes : ses coups sont injouables | son propre marqueur. **Corrigé par le développeur en 1.32** |
| Plugin, `Os.GEANTS` | la place de l'os géant reste en mémoire si le joueur part pendant le geste | l'oublier dans `Combat.cleanup` |
| Plugin, poussées | un corps inconscient glisse et s'envole | aucune poussée sur un KO |
| Plugin, refus de chakra | le mod et le serveur l'écrivent tous les deux | un seul message : celui du mod ; le serveur parle seulement si le mod croyait le sort payable |
| Plugin, `Combat.setStyle` | changer de style efface la récupération du coup | refusé pendant un coup |
| Plugin, `Combat.zandatsuReward` | la coupe finale rend toute la vie et la faim | jauge seulement (**à confirmer par le propriétaire**) |
| Plugin, `Arbre`, `Couleur` | rangés par compte Minecraft | par personnage |
| Plugin, `Arbre` | maîtrise gagnée à la mort du joueur, qui n'existe pas chez nous | au KO, rien en duel |
| Plugin, `Utilitaires` | `/heal`, `/keepinventory`, inventaire gardé à la mort | retirés : Reborn s'en charge |
| Plugin, poussées et attractions | agissent sur un KO, la douane, le staff, une scène | passer par `peutViser` |
| Plugin, lecture des messages | aucune limite de débit ni de taille | 60 messages par seconde et 256 octets au plus |
| Plugin, coûts | bornés à 100, à quatre endroits | jusqu'à 1 000 000 (points de chakra) |
| Plugin, réglages | une clé absente du `config.yml` prend une valeur écrite dans le code (45 de chakra au lieu de 12 000) | la valeur du `config.yml` livré |
| Plugin, `Uchiha` : Copie (prise, envoi), Royaume | payés à part, dans la jauge du mod : presque gratuits | un seul paiement, dans la réserve du personnage |
| Plugin, `Uchiha` | techniques ouvertes à tous | clan Uchiha (`techniques-reservees`, §5) |
| Plugin, `Tomoe` | nombre de tomoe rangé sur le compte | stade de la fiche du personnage |
| Plugin, `Uchiha.copiable` | copie aussi les techniques de lignée (Tourbillon Divin…) | jamais, ni celles d'un style réservé |
| Plugin, `Uchiha.observe` | la Copie se paie, puis l'envoi est refusé : la nature manque | refusée avant d'être payée (`MoteurReborn.observer`) |
| Plugin, `teleport(Location)` (Pas de l'ombre, corbeaux, cible du Jūken, zandatsu) | sans cause, c'est une téléportation de plugin : EssentialsX (`teleport-invulnerability`, 4 s) annule ensuite tout dégât donné ou reçu. Le Pas de l'ombre ne blessait personne | cause `UNKNOWN` (`MoteurReborn.replacer`) ; une autre forme de téléportation arrête l'outil |
| Plugin, Royaume Cauchemardesque | la cible n'est pas étourdie : elle garde ses techniques et ses objets Reborn | étourdie 5 s, libérée au premier dégât |
| Plugin, `Combat.stun` | l'étourdi se demande avant de savoir si la cible est intouchable | l'intouchable d'abord |
| Plugin, `Tomoe` | ranger son style ou tomber pendant un déplacement en corbeaux laisse invisible | visible et Sharingan fermé, dans tous les cas |
| Plugin, `Hakke` | tient et ramène à sa place une cible déjà à terre ; la ruée s'arrête sur un corps | jamais sur un KO ; la rafale s'arrête à la mise à terre |
| Plugin, techniques longues | souffle, cyclone, éruption : la même technique met à terre puis achève | jamais celui qu'elle vient de coucher |
| Plugin, PNJ | compare son énergie (0 à 100) à des prix en milliers : il ne lance plus rien | prix ramenés à son échelle |
| Plugin, boucle des combattants | l'erreur d'un seul arrête tous les suivants, à chaque tick | la sienne seulement : son style se range, une ligne au journal |
| Plugin, `Combat.cleanup` | se reconnecter vide les temps de recharge des techniques | gardés jusqu'à leur fin |
| Plugin, `Juken.ONDES`, `Hakke.RECENTS` | jamais vidés | oubliés au départ du joueur |
| Plugin, `Debug` | accepte les rapports de diagnostic qu'il n'a pas demandés | seulement après un `/combat debug` |

### 4.2 Pas corrigés : à faire dans les sources

| Priorité | Où | Demande |
|---|---|---|
| **Haute** | données embarquées | Refaire ou faire autoriser ce qui vient d'Epic Fight et de Nightfall : listes au §7. Confirmer l'origine des sons `clan/*` (cauchemar, corbeaux, réveil, Sharingan). |
| Moyenne | `Combat.cleanup` à la déconnexion | Se reconnecter remplit la garde et efface l'attente de l'esquive. Les temps de recharge des techniques, eux, sont gardés chez nous. |
| Moyenne | effets différés (projectiles, zones) | Le moteur ne dit pas de quelle technique vient un effet, sauf les feux Uchiha. On retient la dernière payée : approximatif si deux se croisent. Garder l'identifiant dans chaque effet. |
| Moyenne | `tickBlade`, `tickSheath`, `sendState`, `release`, `tickStuns` | Une erreur chez un joueur y arrête encore celui des autres. |
| Moyenne | techniques Kenjutsu et Jūken | Ce sont des coups : 12 000 de chakra pour moins de dégâts qu'un enchaînement gratuit. Compensé chez nous par `degats-techniques-style` (§4.4) ; à régler ensemble dans les forces d'origine. |
| Moyenne | garde brisée par une technique | Elle n'étourdit pas. À décider. |
| Moyenne | `Combat.start` | Les coups ne coûtent pas d'**endurance**, alors que nos M1 en coûtaient. À décider. |
| Moyenne | `Envol` (client) | Le double saut est décidé par le client ; le serveur ne peut que refuser la suite. En douleur, en ATA ou menotté, `reborn-hud` l'empêche (`SautArmesMixin`). |
| Moyenne | réception client (`MurasamaClient`) | Toute exception autre que `IOException` déconnecte le joueur. L'intercepter, la noter, et borner le style reçu. |
| Basse | `/combat stacks abc` | Erreur non gérée si ce n'est pas un nombre. |
| Basse | `Debug` | Journal toujours actif : le couper par défaut. |
| Basse | message `18` | Il sert deux fois : rapport de diagnostic, et technique tenue ou relâchée. En donner un autre. |
| Basse | jar client | 46 Mo d'archives embarquées sur 80. |
| Basse | étourdi des monstres (`setAware(false)`) | Un monstre peut rester inerte après un arrêt brutal (supposé, non observé). |
| Basse | `EfnAssets` | La conversion des animations est refaite à chaque lancement (environ 3 s en arrière-plan). |
| Basse | compilation | Le jar mélange deux façons de compiler et son `pom.xml` interne annonce 1.26.0. Livrer un build propre des sources. |

### 4.3 Ce que change la livraison 1.32 / 2.45

| Nouveauté | Chez nous |
|---|---|
| **7e style, Shikotsumyaku** : 18 coups, 20 animations `os_*`, 6 familles de sons `os.*`, 1 modèle, 3 effets (salve, phalanges, os géant) | coups d'**arme** (stat Kenjutsu), réservés au clan Kaguya (`styles-reserves`, §5) |
| `Os.cibles` cherche ses cibles, blesse, étourdit et pousse sans passer par `Combat.doHits` | greffé comme un coup de mêlée |
| Les 45 techniques de nature partent de **tous les styles** | un seul paiement, affinité toujours exigée |
| Recharge dans tous les styles, côté mod et côté plugin | V, avec ou sans style ; leur geste, la quantité vient de `CombatService.regenerer`. Le serveur vérifie l'immobilité : le chakra remonte une fois le joueur posé, plus de 0,4 bloc d'écart arrête tout, et deux départs sont espacés de 0,5 s (`pont/Place`). Touche encore tenue, elle repart seule |
| `Styles.NB` et `Weapon.NB` passent de 7 à 8 | roue et arbre suivent le nombre de styles, sans valeur écrite en dur |
| Marqueur du Tantō | contrôlé, plus rien à corriger |

Les animations `os_*` sont au **format direct** du mod (un nom d'os, des angles) : pas de squelette Epic Fight, pas de
conversion.

### 4.4 Ce que change la livraison 1.74 / 2.90

| Nouveauté | Chez nous |
|---|---|
| **8e style, Kenjutsu** : six coupes, trois techniques `ken_*` à 0 point d'arbre | coups d'**arme** (stat Kenjutsu) ; ouvert à tous ; son sabre vient de Nightfall, donc fermé sans contenu tiers |
| **9e style, Jūken** : paumes, onde de chakra, trois techniques `juken_*` à 2, 3 et 5 points | coups à **mains nues** (stat Taïjutsu), réservés au clan Hyūga (`styles-reserves`) |
| **Techniques Uchiha** `clan_uchiha_*`, lancées depuis **tous les styles** : Sharingan, Copie de Jutsu, Boule de Feu Suprême, Royaume Cauchemardesque | clan Uchiha (`techniques-reservees`) ; le Royaume est fermé aux joueurs (`techniques-fermees`) ; la Boule ne demande pas l'affinité Katon |
| **Tomoe** (1 à 3) : vitesse des coups et des esquives, corbeaux, double de soi | le stade du Sharingan écrit dans la fiche |
| « Poings » s'appelle **Taïjutsu** ; ses 13 techniques sont retirées (Tourbillon, Roue, Phénix, Tornade, Poing divergent…) | leurs réglages quittent `config.yml` ; un personnage qui en avait posé une retrouve une touche libre, et un jeton s'il avait payé |
| Les coups passent par `Combat.coup` et non plus par `doHits` | tissé à part : un coup reste un coup, même s'il touche pendant une technique |
| Une technique ne se pare plus : elle se **garde**, 30 % en moins, et use la garde | repris ; une technique gardée ne compte plus comme portée |
| Esquive : 2 s d'attente, contre environ 0,9 s | repris ; montrée dans la rangée de recharges, avec l'icône du dash (même touche) |
| Le mod joue le coup et l'esquive **avant** la réponse du serveur | refusé, le geste s'arrête ; menotté ou à terre, `reborn-hud` ne le lance pas |
| Combo en l'air de quatre coups, mobilité pendant les coups | rien à faire |
| `Styles.NB` et `Weapon.NB` passent de 8 à 10 | roue et arbre suivent |

**Dans `reborn-hud` 0.5.4** : la vue suit le joueur que le serveur retourne (Pas de l'ombre, corbeaux : sans cela la caméra d'épaule
le remettait aussitôt dos à sa cible, `RebornCamera.replace`), la teinte du Sharingan et du Royaume (dessinée dans le HUD du mod, que nous coupons), la Boule de Feu
relâchée quand un autre écran prend les touches, le recul de caméra des Lions Jumeaux, les effets du Jūken rangés avec le
style, et la zone de rendu d'un joueur Jūken élargie de 5 blocs : son dôme et ses lions disparaissaient quand son corps sortait
de l'écran. Sous la roue des styles, la barre de techniques et la barre d'objets se cachent (`ArmesRegles.roueOuverte`) : l'aide
« clic : valider » s'écrivait par-dessus.

**« Coup » ou « technique »** : le facteur 2 et la stat Chakra (§5) ne valent que pour les techniques de nature et les feux Uchiha.
Les `ken_*` et les `juken_*` sont des coups : ils suivent Kenjutsu ou Taïjutsu, et se paient quand même en chakra. Dégâts d'une
technique sur un joueur sans défense, **mesurés le 25/12** sur le serveur local avec `degats-techniques-style: 2.0` (personnage
d'essai un peu entraîné : +5 à 10 % sur un personnage neuf, et 3 % de chakra en moins) :

| Technique | Chakra (prix de base) | PV perdus |
|---|---|---|
| Six coups gratuits : Taïjutsu, Kenjutsu, Jūken | 0 | 29,3 ; 29,6 ; 30,4 |
| Kenjutsu : Croissant d'acier, Pas de l'ombre, Ruée des dix lames | 2 000, 5 000, 12 000 | 13,1 ; 19,0 ; 26,3 |
| Tourbillon Divin | 5 000 | 26,1 |
| Les 64 Poings | 12 000 | 32,0 |
| Lions Jumeaux, 20 s : un enchaînement de six coups | 15 000 | 145 quand ils étaient doublés ; force d'origine depuis, à mesurer |
| Katon : Boule de feu | 5 000 | 23,0 |
| Boule de Feu Suprême | 12 000 | 50,8 |

**`degats-techniques-style`** (décidé le 25/12) : sans lui, ces techniques faisaient deux fois moins mal que six coups gratuits.
`MoteurReborn.renforcer` multiplie la force livrée (`Move.mult`) des coups qui commencent par `ken_lune`, `ken_ombre`, `ken_ruee`,
`juken_kaiten` et `juken_64`, à chaque lecture de la configuration : tous leurs dégâts en partent, même le croissant
envoyé plus tard, et `/combat reload` ne les multiplie pas deux fois. Vaut aussi pour les PNJ. Une technique payante
ajoutée à ces deux styles s'inscrit dans `Regles.PAYANTES`. Les Lions Jumeaux n'y sont pas : ils durent 20 s.

---

### 4.5 Ce que change la livraison 1.209 / 2.248

Du développeur du moteur seul ; Jūken, Uchiha, tomoe et adversaires viennent de la greffe (§1.1) et ne changent pas.

| Nouveauté | Chez nous |
|---|---|
| **Kenjutsu lourd**, 9e style : une grande épée, cinq coups lents, sept techniques | coups d'**arme** (stat Kenjutsu) ; ouvert à tous, comme le Kenjutsu |
| **28 techniques** : 7 Taïjutsu, 4 Kenjutsu, 7 Kenjutsu lourd, 7 Suiton, 3 Kaminari | toutes au catalogue avec leur rang ([`EMPLACEMENTS_TECHNIQUES.md`](../gameplay/EMPLACEMENTS_TECHNIQUES.md) §2) ; leurs 56 icônes sont livrées |
| **5 Suiton supprimées** : Mille aiguilles, Balles d'eau, Cloche des abysses, Muraille d'eau, Maelstrom | leur case se vide seule, une phrase le dit, et un jeton est rendu à qui avait payé un changement (`EmplacementsRegles.RETIREES`) |
| **Kaminari**, une « nature » de plus, posée sur tous les styles | **c'est du Raiton** (décidé le 29/12) : affinité, dégâts, parchemins, séances, professeurs et Copie de Jutsu. Le pont donne la nature (`Regles.nature`), ShinobiCore la lit sans la recalculer |
| **Endurance** : M1 et coup lourd se paient, à zéro on est essoufflé | **une seule réserve, celle de Reborn**, déjà partagée avec le sprint ; le moteur garde sa règle d'essoufflement. Un seul anneau à l'écran |
| **Auras** (Lame de chakra, Poings de chakra) : +20 % sur les coups et les techniques de corps à corps, tant qu'elles brûlent | payées dans la réserve de chakra du personnage, une fois par seconde |
| Force des techniques fixée par grade (`degats-techniques`) | nos rangs ne changent pas la force : elle suit le grade du développeur (§8 de la fiche du jeu) |
| **Touche tenue** (message 20) pour la Prison aqueuse et la Sphère noire ; **point visé** (message 21) | relâchée quand un écran, une émote ou un KO prend la main (`ArmesLien.relacherTechnique`) ; le point visé est refusé au-delà de 64 blocs |
| **Arrêt du monde** plein écran (Poing qui arrête le monde) | coupé pendant une scène, une narration ou un écran qui cache le monde (`ArretArmesMixin`) |
| Techniques qui déplacent le joueur depuis son propre écran : saisie, bulle, déferlante, dôme, aspiration de la Sphère et de la Panthère | refusé à terre, porté, en selle, au mur ou en scène (`DeplacementsArmesMixin`, `AspirationArmesMixin`, `ArmesRegles.deplacementRefuse`) |
| Aura dessinée autour du corps | suit les mêmes règles que les os du Shikotsumyaku : ni invisible, ni en 1re personne, ni en émote (`AuraArmesMixin`) |
| Prises, prison d'eau, harpon, ancre | jamais sur qui `peutViser` refuse ; la cible est étourdie chez Reborn aussi, et relâchée dès que l'un des deux tombe ou part |
| « Mort » écrit `isDead` à 90 endroits | un joueur ne meurt pas chez nous : à terre, il quitte la technique (`MoteurReborn.horsCombat`). Viser et achever un corps restent possibles |
| Sabre au fourreau tant qu'on n'a pas frappé | visible : les poses libres du développeur reviennent quand il est rangé, et là seulement |
| Effets de l'eau et de la foudre noire, sans limite de nombre | 2 à 4 à la fois selon l'effet, le plus ancien s'arrête ; vague du Tsunami en 40 tranches au lieu de 72 ; arrêt du monde vu à 32 blocs au lieu de 48 ; texture de l'épée lourde réduite de moitié |
| `/cd` (remet les recharges à zéro) | retirée, avec `/heal` et `/keepinventory` |
| `Styles.NB` passe à 10, puis 11 avec la greffe | roue et arbre suivent |

**Dans `reborn-hud` 0.5.9** : une seule jauge autour du viseur (garde levée d'abord, puis endurance en or, vermillon quand on est
essoufflé), le filet de sprint se cache tant qu'un style est pris, et le mot « Essoufflé » s'écrit sous le viseur. Le mod marche aussi
avec le combat 2.90 en ligne : ce qui manque dans l'ancien jar est facultatif.

**Comptes du tissage**, à comparer à la prochaine livraison :

| | 1.74 | 1.209 |
|---|---|---|
| Coups au corps, frappes | 1, 2 | 1, 2 |
| Effets nommés, autres effets | 3, 53 | 3, 62 |
| Choix de cible | 63 | 95 |
| Poussées | 115 | 170 |
| Déplacements, autres téléportations | 1, 3 | 1, 6 |
| Recherches de cibles (dont avec tireur) | 57 (5) | 88 (8) |
| Fins de technique sur qui ne combat plus | — | 90 |

L'écart vient des 28 techniques nouvelles ; les trois téléportations de plus sont le Harpon, la percée de la foudre noire et la
flèche déviée. Une vitesse réglée sur un événement (`PlayerVelocityEvent`, la percée) n'est pas une poussée : elle reste au moteur.

**Encore à corriger dans les sources**, par ordre d'importance :

| Développeur | Où | Demande |
|---|---|---|
| Moteur | Prison, dragon, serpent, panthère, sphère, dôme | ils demandent « est-il mort ? » (`isDead`) : chez nous on tombe à terre sans mourir. Demander s'il combat encore |
| Moteur | Grande cataracte, Prison aqueuse | coupées en route, elles laissent leur lanceur cloué, sans saut |
| Moteur | auras, `degats-techniques`, coûts | paiement à part dans la jauge du mod ; prix de quatre techniques écrits dans le code ; plafonds à 100 à huit endroits |
| Moteur | saisie, bulle, déferlante, dôme, aspirations | le client se déplace seul, sans demander au serveur s'il en a le droit |
| Moteur | Tsunami, Panthère noire, sphère, dragon, cataracte | trop lourds pour une puce intégrée : environ 12 à 28 ms par image pour les deux premiers (calculé, pas mesuré en jeu) |
| Moteur | `ArretMonde`, `brise_ecume.png` | copie de l'écran jamais libérée ; image de 1024 × 1024 pour un seul objet, 512 suffit |
| Moteur | textes | sans accents ; treize descriptions de plus de 300 caractères, coupées dans la fiche à la fin d'une phrase |
| Clans | `Hakke.ruee` (64 Poings) | si l'image du joueur se fige 0,1 à 0,2 s au départ de la ruée, il reste sur place, la technique rate et le chakra est payé. Le compteur de blocage ne sert qu'après un bloc parcouru |
| Moteur | Météore | bond fixe d'environ 21 blocs, sans suivre le regard : une cible à 9 blocs n'est pas touchée |
| Moteur | barres du mod | rangées par ordinateur, pas par personnage : un Hyūga retrouve dans sa barre une technique Uchiha |
| Clans | tout | repartir du moteur 1.209 : Jūken au numéro 10, message 18 séparé du rapport de diagnostic |

---

## 5. Les chiffres

Une seule échelle : celle de Reborn. Un personnage neuf a 300 PV et environ 16 000 de chakra.

| Réglage (`plugins/RebornCombat/config.yml`) | Reçu | Reborn | Pourquoi |
|---|---|---|---|
| `degats-base` | 11 | **5.5** | même nombre de coups par KO que les anciens M1 (environ 53 contre un personnage neuf) |
| `degats-techniques-style` | — | **2.0** | techniques payantes de corps à corps : Taïjutsu, Kenjutsu, Kenjutsu lourd, Jūken (§4.4) |
| `degats-techniques.jutsus`, `.corps-a-corps` | par rang, D à S | gardés | sur un personnage neuf, d'après les forces du moteur : 22, 33, 46, 64, 88 PV et 17, 27, 39, 60, 81 PV |
| `endurance.*` | jauge à part | **celle de Reborn** | prix des coups gardés ; remontée et délais retirés, ils sont dans ShinobiCombat |
| `familles-fermees` | — | `[]` | rien de fermé ; la 1.209.0-r1 livrait `["kaminari"]` |
| `version-reglages` | — | 2 | repère du plugin, voir plus bas |
| `energie.cout-par-grade` genin / chunin / jonin | 15 / 30 / 55 | **2 000 / 5 000 / 12 000** | rangs C / B / A de Reborn |
| `energie.cout-corps-a-corps` genin / chunin / jonin | 5 / 10 / 18 | **700 / 1 700 / 4 000** | le tiers d'une technique de nature, comme chez le développeur |
| `energie.cout` : les quatre rangs A de corps à corps | — | **6 000** | Poing qui arrête le monde, cinq entailles, lame des montagnes, Rempart |
| `energie.cout` : Grande cataracte, Tsunami | — | **13 500** | rang A, ils portent leurs cibles |
| `energie.cout` : Dragon aqueux, Panthère noire | — | **15 000** | rang S |
| `energie.cout` : Tourbillon Divin, Copie de Jutsu | 30 et 15 | **5 000** | rang B ; l'envoi d'une copie coûte en plus la technique copiée |
| `energie.cout` : 64 Poings, Boule de Feu Suprême | 45 | **12 000** | rang A |
| `energie.cout` : Lions Jumeaux, Royaume Cauchemardesque | 75 et 60 | **15 000** | rang S |
| `garde.jutsu-reduction` | 0,3 | 0.3 | part des dégâts d'une technique annulée par la garde |
| `garde.jutsu-usure` | 36 | **18** | suit les dégâts |
| `esquive.cooldown-secondes` | 2 | 2.0 | choix du développeur |
| `jauge-par-stack` | 30 | **15** | suit les dégâts |
| `arbre.reset-libre` | oui | **non** | comme les stats |
| `styles-reserves` | — | **shikotsumyaku: ["Kaguya"]**, **juken: ["Hyūga"]** | styles de lignée ([`ETATS_JOUEUR.md`](./ETATS_JOUEUR.md)) |
| `techniques-reservees` | — | **clan_uchiha: ["Uchiha"]** | techniques de lignée, lancées depuis tous les styles |
| `techniques-fermees` | — | **["clan_uchiha_royaume"]** | genjutsu hors bêta |

**`styles-reserves`** : un style par ligne, avec la liste des clans qui y ont droit. **`techniques-reservees`** : pareil, avec le
début de l'identifiant. **`techniques-fermees`** : des identifiants que seul le staff lance.

```yaml
styles-reserves:
  shikotsumyaku: ["Kaguya"]      # majuscules et accents sans importance
  juken: ["Hyūga"]
  # griffes: ["Inuzuka"]         # un autre style de lignée s'ajoute pareil
techniques-reservees:
  clan_uchiha: ["Uchiha"]        # toutes les techniques clan_uchiha_…
techniques-fermees: ["clan_uchiha_royaume"]
```

**`version-reglages`, une seule fois par serveur.** Une clé déjà écrite dans `config.yml` ne reçoit jamais la valeur livrée. Au premier démarrage
sans ce repère, la 1.209.0-r2 retire donc `kaminari` de `familles-fermees`, garde le reste de la liste, écrit le repère et le dit dans le journal :
« Kaminari ouverte aux personnages Raiton ». Ensuite, si le staff la referme, son choix tient. Un fichier illisible n'est pas touché. Remettre un vieux
`config.yml` sans le repère rouvre Kaminari ; l'enregistrement perd un commentaire écrit au bout d'une ligne de liste, comme `/combat cooldown`.
Fait par le plugin et non par l'outil d'envoi : un `/combat cooldown` avant le redémarrage aurait réécrit l'ancienne valeur.

- Refus : « Style Shikotsumyaku réservé au clan Kaguya. », et le style disparaît de la roue. Pour une technique : « Technique
  réservée au clan Uchiha. » ou « Technique fermée sur ce serveur. »
- **Le Sharingan suit la fiche** : clan Uchiha ou œil greffé, au moins un œil qui voit, stade 1 à 3. Au stade 0 : « Ton Sharingan
  n'est pas encore éveillé. » Un œil greffé n'ouvre que lui, pas les autres techniques du clan.
- Liste vide (`[]`) : ouvert à tous. Le staff (`reborncombat.admin`) passe outre.
- Un clan écrit sans crochets (`griffes: Inuzuka`) compte aussi ; il ouvrait le style à tous avant la contre-vérification.
- Changer de clan ou de personnage range le style aussitôt.
- Un `config.yml` déjà présent sur un serveur n'a pas ces lignes : la valeur livrée s'applique quand même. Pour la changer,
  les ajouter à la main, puis `/combat reload`.
- Indépendant de `contenu-tiers` : la réserve tient aussi avec le jar complet.

Dans ShinobiCore (`config.yml`, bloc `combat:`) :

| Clé | Défaut | Effet |
|---|---|---|
| `nature-exige-affinite` | `true` | une technique de nature exige l'affinité du personnage |
| `technique-facteur` | `2.0` | les techniques gardent leur force d'origine malgré `degats-base` divisé par deux |
| `technique-lettre-chakra` | `A` | poids de la stat Chakra |
| `recharge-par-seconde` | `0.38` | part de la réserve rendue par seconde, touche de recharge tenue |
| `creatif` | `false` | frapper en créatif (essais) |

Bloc `dojutsu:` : `sharingan.clans: [Uchiha]`, les clans dont les yeux ouvrent le Sharingan. Et : `ko.a-terre-grace-ms: 1500` (ShinobiCore), `m1.mode: mur | partout | aucun` (ShinobiCombat).

Course de chakra coupée par un coup (ShinobiAbilities, `mobility.naruto-run`) : `interrupt-lockout-ms: 30000` avant de
repartir, `interrupt-lockout-style-ms: 5000` avec un style pris. C'est le style au moment de repartir qui compte. Clé absente du
fichier d'un serveur : 5 s.

**Dégâts d'un coup** = `degats-base` × force du coup × stat (Taïjutsu à mains nues, Kenjutsu armé : +8 % par point
effectif). **D'une technique** = la même base × 2 × (+10 % par point effectif de Chakra), puis critique et roue des natures.

Mesuré sur un serveur local en 1.32 (pas refait en 1.74), personnages neufs, 5 s de clics tenus sans défense : 40 à 42 PV selon le style, 61 PV avec
les Jambes. Le nombre de coups est celui d'avant, mais le KO vient plus vite : rien ne freine plus la cadence (endurance).

---

## 6. Livrer une nouvelle version

**Le développeur :**

1. **part de la dernière base commune** : avant de coder, il demande la dernière livraison de l'autre développeur (§1.1) ;
   il reprend les noms du §2 et coche ce qu'il a corrigé au §4 ;
2. monte les deux numéros de version, et livre **les deux jars ensemble**, plus les sources ;
3. liste en quelques lignes les nouveaux coups, techniques, messages réseau et réglages. **Un numéro de style ou de message déjà
   pris par l'autre ne se reprend pas** : styles 1 à 10 pris, messages 1 à 21 du mod vers le serveur, 60 réservé à Reborn.

**Celui qui intègre :**

1. range les jars **hors du dépôt**, qui est public : ni jar, ni ressource extraite, ni code décompilé dedans ;
2. lance l'outil ([mode d'emploi](../../tools/combat-adapter/README.md)) et lit les `!!` et les `XX` ;
3. **règle la révision** (`Noms.REVISION` de l'outil), ajoutée au numéro du développeur : `2.90.0+r3` dans le mod, `1.74.0-r3`
   dans le plugin, `-r3` dans les noms de fichiers. À monter dès que des jars déjà publiés changent sans nouvelle livraison ;
   mod et plugin gardent la même, sauf quand seul le pont a changé : le jar client sort alors identique et ne se republie pas.
   Rien ne compare ces numéros, ni le moteur, ni le launcher. Sur le serveur, l'ancien jar du
   plugin doit partir : deux noms de fichier différents, un seul plugin ;
4. met à jour `Touches.java`, `phrases.txt`, `accents.txt`, `reglages.txt` si des textes ou des réglages sont nouveaux, et
   `Tiers.java` (CombatPont) si un style, un coup ou un son a changé de nom ;
   **style nouveau** : l'outil le signale (`!!`) et le ferme dans le jar sans tiers. L'ajouter dans `Style.java`, vérifier
   d'où viennent ses fichiers, puis l'ouvrir ou non dans `styles.txt` (§7.1) ;
5. démarre un serveur local et vérifie dans le journal : `Relié à ShinobiCore`, `matrice chargée : 40 lignes` ;
6. rejoue la liste d'essais de [`COMBAT_ARMES.md`](../gameplay/COMBAT_ARMES.md) §7.

**Un point d'accroche a disparu, ou leur nombre a changé (`XX`)** : le code du moteur a changé de forme. Rien n'est écrit. Il faut
adapter `TissagePont.java`, ou mieux, faire appeler `CombatService` par les sources.

**Zéro `XX` ne suffit pas.** En 1.74, l'outil réussissait à relier un moteur qui avait changé de forme : tous les coups seraient
passés pour des techniques. Comparer au journal précédent les nombres de la ligne « coups, frappes, effets » : chaque écart doit
s'expliquer.

**L'outil suit la dernière livraison** (1.209.0 / 2.248.0). Il refuse les plugins d'avant ; les commits à reprendre pour ceux-là sont
dans le mode d'emploi de l'outil.

---

## 7. Licences et contenu tiers

Le jar client contient des animations, sons, modèles et textures d'**Epic Fight** et d'**Epic Fight Nightfall**, sous
« tous droits réservés » : pas de redistribution sans accord écrit. Nightfall exclut aussi les serveurs monétisés.

**Décision du 23/12** ([`DECISIONS.md`](../pilotage/DECISIONS.md)) : le propriétaire indique que le développeur a l'accord
pour ces ressources, et choisit de publier la **version complète**, avec `contenu-tiers: true`. Le jar sans tiers reste la
solution de repli. Les notes de travail sur ces ressources ne sont pas dans le dépôt.

### 7.1 Les deux jars client

| | `reborn-combat-<v>-r<n>.jar` | `reborn-combat-<v>-r<n>-sans-tiers.jar` |
|---|---|---|
| Sert à | la version à publier (décision du 23/12) | solution de repli |
| Archives Epic Fight et Nightfall | embarquées | absentes |
| Téléchargement de secours, fouille du disque | présents | code retiré |
| Styles | les 10 | **Taïjutsu, Jambes, Shikotsumyaku et Jūken** |
| Techniques | toutes | les 5 natures, Jambes, Jūken et clan Uchiha |
| Sons du clan Uchiha | tous | sept retirés, origine à confirmer |
| Réglage du plugin | `contenu-tiers: true` | `contenu-tiers: false` (défaut) |

- L'option `--sans-tiers` de l'outil sort les deux jars d'un coup. Le plugin est le même pour les deux.
- **Les styles ouverts sans tiers tiennent en une ligne** : `sans-tiers = poings jambes shikotsumyaku juken`
  (`tools/combat-adapter/src/main/resources/styles.txt`). Retirer un nom et relancer l'outil ferme le style dans le mod **et**
  dans le plugin ; ses fichiers quittent le jar.
- Le serveur décide : fermé, il refuse les styles Katana, Griffes, Tantō, Chaînes, Kenjutsu et Kenjutsu lourd, leurs techniques, leurs commandes
  et tous les PNJ sauf `jambes`. Il n'envoie plus ni animation ni son tiers. `/combat reload` applique le réglage.
- **Ne pas mélanger.** Jar sans tiers avec `true` : un coup tiers porterait sans se voir. Jar complet avec `false` : sans
  danger, la roue cache les styles que le serveur ferme.
- L'outil compare chaque fichier du jar sans tiers aux deux archives (empreintes SHA-256), cherche leurs noms et refuse
  d'écrire le jar au moindre point commun.

### 7.2 Provisoire : à refaire en premier

Ces animations servent à tous les styles. Le jar sans tiers en joue des versions provisoires, tirées des animations propres du
mod ou calculées. Le Jūken et les Uchiha ont les leurs : rien à refaire. Liste établie en 2.45 ; en 2.90 l'outil remplace 18
animations tierces par 13 provisoires.

| Moment | À refaire (nom dans le mod) | En attendant |
|---|---|---|
| Esquive avant, arrière, en l'air | `hf_murasama_dodge_f`, `_dodge_b`, `_dodge_f_air` | glissade des Jambes, salto à l'envers, vrille |
| Double saut avant et arrière | `phantom_ascent_forward`, `phantom_ascent_backward` | salto du Tantō |
| Saut, chute, en l'air, double saut neutre | `hf_murasama_jump_first`, `_jump_second`, `_fall_first`, `_idle_air` | une pose tenue et une vrille |
| Coup long reçu | `hit_long` | recul calculé |
| Taïjutsu : garde, garde touchée | `guard_dualsword`, `guard_dualsword_hit` | garde calculée |
| Taïjutsu et Jambes : marche, course | `nf_dual_walk`, `nf_dual_run` | foulée calculée |
| Signes de main, départ des sorts | sons `mudra/signe`, `mudra/jutsu` | signes et sceaux des natures |

Les sons d'impact, de souffle, de parade et d'esquive (27 noms) sont remplacés par ceux du mod ou de Minecraft
(`CombatPont/…/pont/Tiers.java`). À écouter ; à refaire si le rendu ne plaît pas.

### 7.3 Liste par style

Un fichier partagé compte dans chaque style qui l'emploie ; le Shikotsumyaku n'en ajoute aucun. **Compté en 2.45, pas refait en
2.90** : 196 fichiers distincts (122 animations, 45 sons, 23 images, 3 modèles, 2 réglages et 1 squelette). EF = Epic Fight,
NF = Nightfall. Kenjutsu et Jūken : deux lignes à la fin.

| Style | Animations | Sons | Modèles, images, réglages |
|---|---|---|---|
| Tronc commun | 10 | 15 | 15 images d'étincelle, 1 squelette |
| Hors combat | 6 | 0 | 0 |
| Taïjutsu (« Poings » en 2.45) | 8 | 3 | 0 |
| Poing divergent (retiré en 2.90) | 0 | 13 | 0 |
| Jambes | 2 | 14 | 0 |
| Katana | 58 | 12 | 2 modèles, 5 images, 1 réglage |
| Griffes | 22 | 8 | 1 modèle, 3 images, 1 réglage |
| Tantō | 20 | 18 | 0 |
| Chaînes | 24 | 3 | 0 |
| Shikotsumyaku | 0 | 3 | 0 |

**Tronc commun**
- Animations : les 10 des quatre premières lignes du §7.2.
- Sons EF : `blade_rush`, `blunt_hit_hard`, `clash`, `roll`, `technician`, `whoosh`, `whoosh_small`, `entity_move`,
  `neutralize_mobs`, `slam_heavy`. NF : `parry1` à `parry4`, `whoosh_heavy_3`.
- Étincelles d'impact NF : `murasama_cut_1` à `_15`. Retirées, sans remplacement.
- Squelette EF `biped.json` : ne servait qu'à convertir les animations. L'outil réécrit celles du mod sans lui.

**Hors combat** (EF) : `idle`, `walk`, `run`, `sneak`, `jump`, `fall`. **À supprimer, pas à refaire** : Reborn a ses démarches.

**Taïjutsu** (« Poings » en 2.45)
- Animations : garde, garde touchée, marche, course (§7.2). Celles de la Roue, du Phénix et de la Tornade ne servent plus.
- Sons de la recharge : EF `blunt_hit_hard` ; NF `circulate_qi`, `magic1`.

**Poing divergent** (retiré en 2.90)
- Sons EF : `blunt_hit1` à `3`, `blunt_hit_hard`, `whoosh_small`, `slam_heavy`. NF : `circulate_qi`, `dmc5_jc1`, `magic1`,
  `whoosh_heavy_1`, `whoosh_heavy_3`, `whoosh_light_1`, `whoosh_light_4`.

**Jambes**
- Animations NF : marche et course (§7.2).
- Sons EF : `blunt_hit1` à `3`, `blunt_hit_hard`, `whoosh_hard`, `whoosh_rod`, `big_entity_move`, `slam_heavy`, `slam_light`.
  NF : `whoosh_heavy_1`, `_2`, `_4`, `whoosh_light_2`, `_3`.

**Katana** (tout vient de NF, sauf mention)

| Usage | Fichiers `hf_murasama_…` |
|---|---|
| Coups légers, sprint, en l'air, contre | `x`, `xx`, `xxx`, `xxxx` ; `dash_x` ; `air_x`, `air_xx` ; `counter` |
| Coups lourds et chargés | `y`, `xy`, `xxy`, `xxxy`, `kick_y`, `dash_y`, `air_y` ; `y_charge`, `xxy_charge`, `xxxy_charge` |
| Zandatsu | `zandatsu`, `zandatsu_air` |
| Repos, marche, course, garde | `idle_combat`, `walk_combat`, `run_combat_1`, `guard`, `guard_dash`, `guard_hit` |
| Blade Mode, 16 directions, au sol et en l'air (32) | dossier `slash/` : `vertical` 6, `horizontal` 6, `diagonal` 4 |

- Sons EF : `blade_rush`, `blunt_hit_hard`, `eviscerate`, `sword_in`, `whoosh_hard`, `whoosh_sharp`. NF : `murasama_whoosh`,
  `whoosh_heavy_2`, `_4`, `whoosh_light_1`, `_2`, `_4`.
- Modèles `hf_murasama`, `hf_murasama_sheath` ; 5 images d'icône `hf_murasama*` ; réglage du ruban `hf_murasama.json`.
- **À refaire aussi** : 38 effets de lame (`vfxmesh/lame_*`, dont 17 du Tantō), calculés sur ces animations.

**Griffes**

| Usage | Fichiers |
|---|---|
| Repos, marche, course | `nf_claw_idle`, `_walk`, `_run` |
| Coups | `nf_claw_auto1` à `3`, `_dash`, `_airslash`, `_beastroar` ; `nf_dual_auto1`, `_auto4`, `_airslash`, `_dash` |
| Techniques | `nf_dual_dodgestorm` (Tourbillon), `_stormatk` (Tempête), `_skill`, `_skill_hit` (Prise) ; `biped_execute` (Exécution) |
| Contre, plongeon, garde | `biped_flashblock1` ; `biped_stomp` ; EF `guard_dualsword`, `guard_dualsword_hit` |

- Sons EF : `blade_hit1` à `3`, `eviscerate`, `forbidden_strength`, `whoosh`, `whoosh_hard`. NF : `mortalblade_charge1`.
- Modèle `nf_claw` ; images `nf_claw` (2) et `cy` (ruban) ; réglage `nf_claw.json`.

**Tantō** (modèle et texture propres)

| Usage | Fichiers |
|---|---|
| Repos, marche, course | `nf_dual_idle`, `_walk`, `_run` |
| Coups | `nf_shortsword_auto1` à `4`, `_auto6` ; `nf_sword_dash`, `nf_tachi_dash` ; `dmcyamato_upperslash`, `_flare_cut`, `_helmbreaker`, `_aerialrave_1`, `_aerialrave_3` ; EF `dancing_edge`, `sweeping_edge` |
| Contre, garde | `biped_flashblock2` ; EF `guard_sword`, `guard_sword_hit` |

- Sons EF : `blade_hit1` à `3`, `blade_rush`, `blunt_hit_hard`, `eviscerate`, `slam_heavy`. NF : `dmc5_jc0` à `2`,
  `judgementcut`, `mortalblade_swordout`, `murasama_whoosh`, `whoosh_heavy_1` à `3`, `whoosh_light_1`, `_4`.

**Chaînes** (modèle, sons d'impact et pose de garde propres)

| Usage | Fichiers |
|---|---|
| Repos, marche, course | `nf_dual_idle`, `_walk`, `_run` |
| Coups | `nf_shortsword_auto1`, `_auto2` ; `nf_dual_auto3`, `_auto4`, `_dash`, `_skill` ; `nf_sword_dash`, `nf_tachi_dash` ; `biped_execute` ; `dmcyamato_drive`, `_upperslash`, `_helmbreaker`, `_aerialrave_1` ; EF `dagger_airslash`, `sweeping_edge` |
| Techniques | `nf_dual_dodgestorm` (Prison), `_stormatk` (coup chargé), `dmcyamato_orbit` (Tempête) |
| Contre, garde | `biped_flashblock2` ; EF `guard_dualsword`, `guard_dualsword_hit` |

- Sons NF : `whoosh_heavy_2`, `whoosh_light_1`, `_4`.

**Shikotsumyaku** (animations, modèle, texture et sons d'os livrés avec le mod)

| Coup | Identifiant | Animation | Sons `os.*` |
|---|---|---|---|
| Valse à six temps | `os_x1` à `os_x6` | `os_x1` à `os_x6` | `impact_leger`, `impact_lourd` ; `salve` au 6e |
| Percée ; chargée : tous les os jaillissent | `os_y` ; `os_charge` | `os_y` ; `os_charge` | `impact_lourd` ; `salve` |
| Envolée, trois tours, révérence (os géant) | `os_xy`, `os_xxy`, `os_xxxy` | mêmes noms | `impact_*` ; `phalanges` ; `geant` |
| Course : léger, lourd | `os_dash`, `os_crit_dash` | `os_dash`, `os_ruee` | `impact_leger` |
| En l'air : léger 1 et 2, plongeon | `os_air`, `os_air2`, `os_crit_air` | `os_air1`, `os_air2`, `os_plongeon` | `impact_leger`, `impact_lourd` |
| Contre ; Éclair noir | `os_counter` ; `bf_os` | `os_contre` ; `os_bf` | `impact_lourd` ; `black_flash` |
| Repos, garde | — | `os_repos`, `os_garde` | — |

- `os.sortie` accompagne le départ de chaque coup.
- Sons NF : `whoosh_light_1`, `whoosh_light_4`, `whoosh_heavy_2`, remplacés par les souffles du Taïjutsu dans le jar sans tiers.

**Kenjutsu** : son sabre est celui de Nightfall. Le jar sans tiers retire 76 fichiers (objets et modèles `kenjutsu*`, icônes
`ken_*`…). Le détail de ce qui est tiers parmi eux reste à faire avec le développeur.

**Jūken et techniques Uchiha** : animations `jk_*` et `jk_u_*`, sons `juken/*`, objets et textures livrés avec le mod, au format
direct ; aucun en commun avec les deux archives. Sept sons `clan/*` (cauchemar, corbeaux, réveil, Sharingan) sont d'une famille
nouvelle : **origine à confirmer**, le jar sans tiers les laisse dehors.

**Rouvrir un style :** livrer ses animations sous un nom propre (`katana/…`), sans rien reprendre des fichiers ci-dessus ;
déclarer ce préfixe dans `Tiers.java` (plugin) et dans `Style.java` (outil) ; ajouter son nom dans `styles.txt` ; relancer
l'outil.

---

## 8. Trouvé en chemin dans ShinobiCore

- **La matrice des états ne marchait pas** (défaut antérieur, déjà vrai en 26.2). Les lignes de `etats.yml` ont un point
  dans leur nom (`vital.A_TERRE`) et Bukkit coupe les clés au point : 5 lignes vides chargées au lieu de 40, donc presque
  aucun refus. Corrigé dans `EtatServiceImpl.yaml()`, avec un test sur le vrai fichier. **Conséquence : des refus écrits
  depuis octobre s'appliquent pour la première fois** (portage, fouille, exécution, duel, mode staff, mobilité, Byakugan,
  méditation). À revoir en jeu, pas seulement en combat.
- **Dix règles de monde n'étaient jamais appliquées** : leurs noms ont changé avant la 26.2. Le `config.yml` du dépôt est
  corrigé. Un serveur existant garde l'ancien fichier : son journal indique au démarrage quoi écrire.

---

## 9. Vérifié, et pas vérifié

**Vérifié le 29/12, plugin 1.209.0-r2 (Kaminari ouverte)**, serveur Purpur 26.3 local, **joueur simulé, aucun client**
- Écart avec la r1, fichier par fichier : trois classes (`MoteurReborn`, `TechniquesReservees`, et trois descriptions dans `Techniques`),
  `config.yml`, le numéro. **Le mod client ne change que de numéro : la 2.248.0-r1 reste la bonne**, rien à republier.
- Avec la r1, le défaut : ShinobiCore tirait et apprenait déjà ces parchemins, mais le plugin livrait `familles-fermees: ["kaminari"]` : au lancer,
  « Technique fermée sur ce serveur. » La r2 livre la liste vide, et ShinobiCore ne ferme plus rien de son côté : les deux se posent ensemble.
- Personnage Raiton : parchemin, séance (l'épreuve ouverte est celle de la foudre), apprentissage, pose, puis les trois techniques lancées : le
  chakra baisse et la cible est touchée. Panthère : demande au staff, validation, place de rang S tenue.
- Personnage sans Raiton : « Ton personnage n'a pas l'affinité Raiton. », rien de payé.
- Ancien `config.yml` : ouverte, les autres réglages gardés, une seule fois. Refermée par le staff : tient au `/combat reload` et au redémarrage.
  Sans fichier : `[]`.
- Personnage qui avait posé deux anciennes Suiton : touches libres, une phrase, un jeton (il avait payé un changement), et la séance commencée
  sur une troisième n'apparaît plus dans sa fiche.
- Retour à la r1 et à son ShinobiCore : le serveur démarre, et Kaminari **reste ouverte**, car `config.yml` garde la liste vide. La refermer :
  `familles-fermees: ["kaminari"]`, puis `/combat reload`.
- Tests automatiques sans échec : 391 (ShinobiCore), 235 (ShinobiCreatures), 86 (ShinobiAbilities), 97 (pont), 99 (outil).
- **Pas vérifié** : l'épreuve jouée jusqu'au bout, l'écran du parchemin et la fiche avec un vrai client.

**Vérifié hors jeu le 29/12, plugin 1.209.0 et mod 2.248.0**, sur les jars sortis des quatre jars reçus
- Tests automatiques sans échec : 390 (ShinobiCore), 235 (ShinobiCreatures), 86 (ShinobiAbilities), 96 (pont), 99 (outil), 164 (`reborn-hud` 0.5.9), et les autres plugins.
- Outil, greffe comprise : aucun `XX`. Jar complet et plugin sans alerte ; jar sans tiers, quatre `!!` (les sons de clan).
- 54 277 références vérifiées dans le mod et 26 411 dans le plugin, aucune cassée. Jar sans tiers : aucun fichier en commun avec les
  1 542 empreintes des deux archives.
- Toutes les classes chargées avec contrôle strict (`-Xverify:all`), aucune refusée : 112 (plugin), 330 (mod), 313 (mod sans tiers).
- **Clans comparés méthode par méthode aux jars publiés le 25/12** : seuls les numéros changent (style, famille, modes du shader), plus
  l'épée lourde et Kaminari à reconnaître ; les 87 appels au pont sont tous là. Ce contrôle a trouvé une faute, corrigée :
  l'outil mettait des accents dans cinq identifiants, dont le rythme sous le Sharingan ne suivait plus.
- **Shaders compilés avec le compilateur de Minecraft, sans fenêtre** : 202 pipelines sur 202, jeu et mod. Ce contrôle a trouvé la même
  faute dans deux shaders nouveaux (`Ecran` et `Arret` accentués) : le jeu se serait arrêté au chargement. Corrigée, et `Verifications`
  refuse désormais un jar dont le code ne nomme pas une variable de shader à l'identique.
- Messages : mêmes numéros des deux côtés, 1 à 21, 40 à 43 et 60 (6, 7 et 8 : envoyés par le mod, ignorés par le moteur lui-même). Le
  message 18 passe par les clans avant le rapport de diagnostic.
- Les 30 accroches de `reborn-hud` sur le mod trouvent leur cible, et tous les noms qu'il y lit existent.
- Descriptions des techniques relues une par une ; aucune écriture asiatique dans les textes, icônes et effets nouveaux.
- Identifiants comparés entre 1.74 et 1.209 : 28 ajoutés, 5 retirés, aucun autre changement. Les 28 ont leurs deux icônes.
- `plugin.yml`, `config.yml` et `techniques.yml` relus par un vrai analyseur YAML, clés en double refusées : 51 rangs, tous dans le plugin fini.

**Joué le 29/12 sur un serveur local**, un vrai client contre un joueur simulé, contenu tiers ouvert comme sur le dev
- Les 28 techniques, les deux auras, le Jūken (style 10) et l'Uchiha : chacune part et se paie ; celles qui frappent touchent. Aucune erreur du combat,
  ni sur le serveur ni dans le jeu.
- Une technique tenue ou subie se défait sur KO, menottes, déconnexion de la victime ou du lanceur : la vitesse et le saut reviennent.
- Endurance à zéro : « Essoufflé », coups refusés, reprise vers 27 %.
- Un joueur sans permission staff : Kaminari (fermée dans la r1) et le Shikotsumyaku d'un autre clan sont refusés, et la roue ne montre pas ce
  style.
- Serveur : 1,2 à 2,2 ms par tick en moyenne pendant une technique, contre 1 ms au repos (serveur seul, deux joueurs).
- Client : 100 à 180 images par seconde en moyenne pendant les plus lourdes, avec des creux à 22 (Sphère), 27 (Panthère) et 33 (Dragon).
  Mesuré sur un PC chargé par d'autres travaux ; ce n'est pas la mesure d'un petit PC.
- Un défaut trouvé et corrigé : la barre d'un clan ne gardait qu'une technique après une connexion (§4.1). **Le même code est dans le mod en
  ligne depuis le 25/12.** Rejoué après la correction : les trois techniques Jūken restent, même après un arbre remis à zéro ou un changement de clan.

**Pas vérifié** : deux vrais joueurs, donc la latence et ce que chacun voit de l'autre ; un petit PC ; le jar sans tiers en jeu ; le son ;
une scène ou une narration pendant le Poing qui arrête le monde. Essais 37 à 53 de [`COMBAT_ARMES.md`](../gameplay/COMBAT_ARMES.md) §7.

**Vérifié le 25/12, plugin 1.74.0 et mod 2.90.0**

Hors jeu :
- Tests automatiques sans échec : 258 (ShinobiCore), 84 (pont), 59 (outil), 108 (`reborn-hud`).
- Outil sur les deux jars : aucun `XX`. Jar complet et plugin sans alerte ; jar sans tiers, quatre `!!` (les sons de clan).
- 35 269 références vérifiées dans le mod et 19 220 dans le plugin, aucune cassée (compté avant les trois corrections du jour).
- Jar sans tiers : 1 086 fichiers, aucun en commun avec les 1 542 empreintes des deux archives.
- `plugin.yml`, `config.yml` et `techniques.yml` relus par un vrai analyseur YAML.

En jeu, serveur Purpur 26.3 local et vrai client 26.3 (mods du pack, `reborn-hud` 0.5.4), l'adversaire étant **simulé** ; essais de
[`COMBAT_ARMES.md`](../gameplay/COMBAT_ARMES.md) §7 :
- Démarrage avec le `config.yml` de la 1.32, puis avec un neuf : aucune erreur, aucun mixin en erreur. Le neuf arrive avec
  `contenu-tiers: false` : la roue ne montre que Taïjutsu et Jambes (et les styles de clan) tant qu'il n'est pas à `true`.
- `REBORN_TECHNIQUES_DEBUG` : 57 contrôles, aucun raté.
- Dégâts et chakra des trois styles et de toutes les techniques nouvelles : tableau du §4.4. Payées une seule fois.
- Garde, parade, esquive (seconde refusée pendant 2 s), étourdissement, Royaume, Copie, trois stades du Sharingan (lus côté serveur).
- KO en pleine rafale, corps à terre entre deux joueurs, duel avec un tiers collé, menottes, reconnexion, changement de personnage.
- Dôme et lions visibles au bord de l'écran, l'auteur hors champ, et derrière un muret.
- Boule de Feu Suprême : le souffle s'arrête au relâchement et quand la concentration (Y) s'ouvre. La première après le démarrage
  coûte une image de 66 ms, pas plus.
- Sans style, rien n'a bougé : course X, recharge V, saut chargé, mur, émote, arc, pose et casse de blocs, sacoche, tchat.
- Emplacements allumés : huit touches, une technique non posée est refusée, une technique retirée libère sa touche et rend un jeton.
- Images par seconde (1600 × 900, distance 5), avant puis après la mise à jour : repos 230 puis 265, combat 175 puis 222, Boule de
  feu 160 à 187 puis 187 à 306.

Trois défauts trouvés en jeu et corrigés : les téléportations du moteur qui rendaient intouchable, la caméra qui défaisait le Pas de
l'ombre, la Copie payée pour rien (§4.1 et §4.4).

**Relecture du 25/12**, avec les jars finaux, le `config.yml` de la 1.32 et un compte sans droit staff quand l'essai le demande :
- Essais 20 à 25, 30 et 34 rejoués, 36 joué avant les dernières retouches d'affichage : conformes.
- Six minutes de jeu varié (coups, gardes, esquives, techniques, clans, adversaires, course, KO), 1005 lignes de scénario : aucune
  erreur du combat ni du mod, 210 images par seconde en médiane ; 19 secondes sur 518 ont eu une image de plus de 150 ms.
- Emplacements allumés, comme sur le serveur de dev : une technique posée part et se paie, une touche vide ne fait rien.
- Arbre : un autre clan voit les techniques Uchiha, un clic lui répond « Technique réservée au clan Uchiha. » sans prendre de point.
- Voisins : fiche (F8), arbre (F9), concentration (Y), menu du joueur visé, tchat, sacoche, première personne, méditation. Trois
  défauts d'affichage corrigés : la roue ci-dessus, dix cœurs de monture pendant la méditation, ses phrases en anglais.
- Le banc n'avait pas Nexo ni ModelEngine pour cette relecture (mémoire), ni MagicSpells, retiré du serveur depuis (28/12).

**Pas vérifié avec cette livraison** : la touche F10 (réglages de Plasmo Voice, qui n'écoutent qu'un vrai clavier) ; deux vrais joueurs, donc la latence et ce que chacun voit de l'autre ; le son ; la mémoire sur
un PC de 4 Go ; le mod 2.45 face au plugin 1.74 ; le scénario complet `mod-hud/tools/banc_armes.txt` ; le modpack et le launcher
réels, le serveur de dev.

**Vérifié le 23/12, plugin 1.32.0 et mod 2.45.0**
- 299 tests des plugins Shinobi et du pont, 24 tests de l'outil, sans échec. L'outil passe sans alerte sur les deux livraisons ;
  une livraison fabriquée avec un 8e style inconnu est signalée et ce style reste fermé.
- Toutes les classes des trois jars sont acceptées par la machine Java (194, 177 et 58) ; aucune référence cassée.
- Jar sans tiers : 821 fichiers, aucun en commun avec les 1 542 empreintes des deux archives.
- Serveur Purpur 26.3 local, joueurs **simulés**, trois séries de contrôles sans échec :

| Série | Contrôles | Ce qu'elle joue |
|---|---|---|
| Pont | 27 | chakra, affinité, KO, grâce, duel avec un tiers, garde contre un coup mortel, étourdi, mur, blessure, spectateur, messages abusifs |
| Contenu tiers fermé | 44 | styles, commandes, PNJ, techniques et enchaînements refusés ; 55 techniques ouvertes ; aucune animation ni son tiers envoyé |
| Shikotsumyaku et sorts partagés | 95 | tableau suivant |

| Shikotsumyaku | Résultat |
|---|---|
| Les 18 coups, un par un, sur un joueur debout | tous portent, comme coups d'arme de l'attaquant ; ni technique, ni autre auteur |
| Les 18 coups, dégât annulé (zone protégée) | ni dégât, ni étourdi, ni poussée |
| Les 18 coups sur un joueur en mode staff, puis sur un corps inconscient | rien |
| Salve, phalanges, os géant derrière un mur ; sur un spectateur ; sur un joueur sans personnage (même état qu'en douane) | rien |
| Les trois en duel, dix spectateurs plus près que l'adversaire | seul l'adversaire est touché |
| Les trois sur un corps porté | le corps ne prend rien, le porteur est touché |
| Os géant, Taïjutsu à 60 puis Kenjutsu à 60 | dégâts inchangés, puis 12,5 → 18,9 |
| Salve mortelle (3 impacts) | à terre, pas achevé |
| Étourdi pendant les trois gestes ; KO pendant l'os géant | le geste s'arrête, rien ne part ; mémoire vide après le départ du joueur |
| Clan : autre clan, sans clan, Kaguya, changement de clan, staff, liste vide, réglage absent, jar complet | conforme au §5 |
| 5 techniques, une par nature, en Poings, Jambes et os | refusées sans affinité ; payées une seule fois au prix de ShinobiCore |
| X en Poings, Jambes et os (avant le 24/12, la recharge est depuis sur V) | notre méditation s'ouvre, leur recharge jamais |
| Pas assez de chakra | un seul message |

| Contre-vérification du 23/12 (banc à part) | Résultat |
|---|---|
| Lanceur à terre, inconscient, en douane, en mode staff, en douleur, ligoté, étourdi, spectateur, qui envoie tous les messages du mod | aucun coup, aucune animation, aucun chakra perdu |
| Salve, phalanges, os géant et 4 techniques sur un candidat de la **vraie** douane ; les trois jets sur un staff invisible | rien |
| Lanceur mis à terre après le 1er impact de la salve | les impacts suivants ne partent pas |
| 5 techniques, une par nature, avec **chacun des 7 styles**, quatre appuis d'affilée | payées une seule fois |
| Styles n° 8 à 255, messages vides, coupés ou inconnus ; un 8e style livré sans prévenir | refusés |

**Vérifié avec le vrai client 26.3, livraison 1.32 / 2.45** (serveur local, un joueur et un joueur simulé ; jar complet puis jar
sans tiers, scénario `mod-hud/tools/banc_armes.txt`)
- Shikotsumyaku : repos, six temps, percée, charge et salve, phalanges, os géant, plongeon, garde, esquive, contre, Black Flash.
- Boule de feu en style Os et en style Jambes, payée une fois (18 000 → 13 150) ; X ouvre la méditation dans les deux styles.
- Roue : sept styles avec le jar complet, trois sans tiers, six pour un personnage d'un autre clan (et refus écrit).
- Os et chaînes : rien ne flotte après un rangement, un KO, une émote, un mur, un portage, une invisibilité, un départ ou un
  joueur parti au loin. Une image au plus au moment du changement ; avant la correction, 65 images.
- Tenue, chapeau, masque et sac Reborn visibles avec les os.
- Dos collé à un mur : le joueur ne voit plus ses propres os (moins de 1,2 bloc entre la caméra et sa tête). Ils passaient
  devant l'œil. Ils reviennent dès qu'il s'écarte.
- Double saut : le message part debout ; plus rien en douleur ni en ATA.
- Serveur sans le plugin RebornCombat : démarrage et arrêt propres, aucun style, aucun message du moteur, nos M1 touchent les
  mobs (`ShinobiCombat` écrit un avertissement : pas de corps à corps entre joueurs hors des murs).

**Vérifié avec la livraison précédente (1.29 / 2.42), pas rejoué avec celle-ci**
- **Vrai client 26.3 connecté au serveur local**, avec les jars construits de `reborn-hud`, `reborn-ost` et
  `reborn-integrity`, d'abord avec le jar complet, puis avec le jar sans tiers, puis sans mod de combat : un clic = un
  message = un coup ; Souffle de feu payé 1 940 une seule fois et refusé à 500 ; mise à terre puis inconscience sans mort
  Minecraft ; joueur à terre ou ligoté : aucun coup ; M1 de Reborn au mur et saut chargé, avec ou sans style. Les 97 + 8
  mixins de `reborn-hud` et les 13 du mod (12 sans tiers) sont appliqués et tous leurs points d'accroche appelés.

**Pas vérifié**
- Le son à l'oreille, la mémoire sur un PC de 4 Go, les 13 animations provisoires en mouvement (images fixes seulement).
- Deux vrais joueurs avec de la latence (la cible du client était simulée) ; la charge du serveur à plusieurs dizaines de joueurs.
- Le modpack réel : autres mods tiers, launcher construit, serveur de dev, plugin Guardian.

# Intégrer le système de combat (Reborn Combat)

> **En ligne depuis le 24/12** (manifest 3.2.0, plugin RebornCombat 1.32.0 sur le serveur dev). Pour le développeur du combat et pour qui prépare une
> version. Côté jeu : [`../gameplay/COMBAT_ARMES.md`](../gameplay/COMBAT_ARMES.md). Outil :
> [`tools/combat-adapter`](../../tools/combat-adapter/README.md).
>
> Versions reçues : plugin **1.32.0**, mod client **2.45.0** (avant : 1.29.0 et 2.42.0). Ce qui change : §4.3.
> Jars en ligne : révision 2. Prochain plugin : **révision 3** (`1.32.0-r3`, emplacements de techniques) ; le mod client, inchangé,
> reste en `2.45.0+r2` (§6). Pour ajouter une technique : [`AJOUTER_UNE_TECHNIQUE.md`](./AJOUTER_UNE_TECHNIQUE.md).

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
avec le même message au démarrage, si ShinobiCore est trop ancien pour avoir `regenerer`, `garde`, `geste` et `refusTechnique`. Tout s'appelle
depuis le thread principal.

| Moment | Appel |
|---|---|
| Prendre un style, frapper, garder, esquiver, sauter, lancer | `refus(joueur, Action.…)` : `null` = permis, sinon la phrase à afficher (vide = rien à dire) |
| À chaque tick d'un coup, d'une garde ou d'une charge | le même `refus` : l'action s'arrête si le joueur tombe, est ligoté, passe en scène… |
| Technique de nature | `refusNature(joueur, "katon")` |
| Au démarrage et après un rechargement | `catalogue(liste)` : la liste vivante des techniques (identifiant, nom, nature ou style, ligne, points, description) et « débloquée dans l'arbre ? » ; `null` à l'arrêt |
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
| Réserver un style à un clan | `clan(joueur)` : le clan du personnage actif, `null` s'il n'en a pas |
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
| Client, touche de recharge | envoyée dans un seul style | dans tous les styles. **Corrigé par le développeur en 2.45** |
| Client, touches | 8 sur 11 déjà prises par `reborn-hud` | C garde, G esquive, V recharge, R coup lourd, L mode combat, F8 techniques, F9 arbre, les autres sans touche |
| Client, phrases « touche L » (`MurasamaClient`, `EcranVue`) | la touche est écrite en dur | celle que le joueur a réglée (`Disponibles.touche`) |
| Plugin, `Combat.onDamage` | priorité `HIGH`, comme le KO | `NORMAL` |
| Plugin, `Combat.onDamage` | un style pris annule aussi les techniques de Reborn (même cause de dégâts qu'un clic) | n'annuler que le vrai clic (`CastAttribution.isGenuineMelee`) |
| Plugin, `Envol.saut` | retomber de son propre double saut blesse | sa hauteur (4 blocs) comptée en moins dans la chute |
| Plugin, `Combat.onDamage` | courir bloque gratuitement tout coup de face, techniques comprises | règle retirée |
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
| Plugin, coûts | bornés à 100 | jusqu'à 1 000 000 (points de chakra) |

### 4.2 Pas corrigés : à faire dans les sources

| Priorité | Où | Demande |
|---|---|---|
| **Haute** | `Techniques`, `Arbre.possede` | Rien ne passe par l'**apprentissage** Reborn : 6 styles sur 7 sont ouverts à tous, le Shikotsumyaku à son clan. Les 45 techniques de nature ne demandent aucun point d'arbre ; seule l'affinité est exigée. Il faut décider la règle, puis ajouter l'appel. |
| **Haute** | données embarquées | Refaire ou faire autoriser ce qui vient d'Epic Fight et de Nightfall : listes au §7. |
| Moyenne | `Combat.cleanup` à la déconnexion | Se reconnecter vide les temps de recharge et remplit la garde. Les garder quelques minutes par personnage. |
| Moyenne | effets différés (projectiles, zones) | Le moteur ne dit pas de quelle technique vient un effet. On retient la dernière payée : approximatif si deux se croisent. Garder l'identifiant dans chaque effet. |
| Moyenne | `Combat.start` | Les coups ne coûtent pas d'**endurance**, alors que nos M1 en coûtaient. À décider. |
| Moyenne | `Envol` (client) | Le double saut est décidé par le client ; le serveur ne peut que refuser la suite. En douleur, en ATA ou menotté, `reborn-hud` l'empêche (`SautArmesMixin`). |
| Moyenne | réception client (`MurasamaClient`) | Toute exception autre que `IOException` déconnecte le joueur. L'intercepter, la noter, et borner le style reçu. |
| Basse | `/combat stacks abc` | Erreur non gérée si ce n'est pas un nombre. |
| Basse | `Debug` | Journal toujours actif : le couper par défaut. |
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

---

## 5. Les chiffres

Une seule échelle : celle de Reborn. Un personnage neuf a 300 PV et environ 16 000 de chakra.

| Réglage (`plugins/RebornCombat/config.yml`) | Reçu | Reborn | Pourquoi |
|---|---|---|---|
| `degats-base` | 11 | **5.5** | même nombre de coups par KO que les anciens M1 (environ 53 contre un personnage neuf) |
| `energie.cout-par-grade` genin / chunin / jonin | 15 / 30 / 55 | **2 000 / 5 000 / 12 000** | rangs C / B / A de Reborn |
| `energie.cout` des techniques divergentes | 25 à 60 | **4 000 à 10 000** | même proportion |
| `jauge-par-stack` | 30 | **15** | suit les dégâts |
| `arbre.reset-libre` | oui | **non** | comme les stats |
| `styles-reserves` | — | **shikotsumyaku: ["Kaguya"]** | style de lignée ([`ETATS_JOUEUR.md`](./ETATS_JOUEUR.md)) |

**`styles-reserves`** : un style par ligne, avec la liste des clans qui y ont droit.

```yaml
styles-reserves:
  shikotsumyaku: ["Kaguya"]      # majuscules et accents sans importance
  # griffes: ["Inuzuka"]         # un autre style de lignée s'ajoute pareil
```

- Refus : « Style Shikotsumyaku réservé au clan Kaguya. », et le style disparaît de la roue.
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

Et : `ko.a-terre-grace-ms: 1500` (ShinobiCore), `m1.mode: mur | partout | aucun` (ShinobiCombat).

Course de chakra coupée par un coup (ShinobiAbilities, `mobility.naruto-run`) : `interrupt-lockout-ms: 30000` avant de
repartir, `interrupt-lockout-style-ms: 5000` avec un style pris. C'est le style au moment de repartir qui compte. Clé absente du
fichier d'un serveur : 5 s.

**Dégâts d'un coup** = `degats-base` × force du coup × stat (Taïjutsu à mains nues, Kenjutsu armé : +8 % par point
effectif). **D'une technique** = la même base × 2 × (+10 % par point effectif de Chakra), puis critique et roue des natures.

Mesuré sur un serveur local, personnages neufs, 5 s de clics tenus sans défense : 40 à 42 PV selon le style, 61 PV avec
les Jambes. Le nombre de coups est celui d'avant, mais le KO vient plus vite : rien ne freine plus la cadence (endurance).

---

## 6. Livrer une nouvelle version

**Le développeur :**

1. reprend les noms du §2 et coche ce qu'il a corrigé au §4 ;
2. monte les deux numéros de version, et livre **les deux jars ensemble**, plus les sources ;
3. liste en quelques lignes les nouveaux coups, techniques, messages réseau et réglages.

**Celui qui intègre :**

1. range les jars **hors du dépôt**, qui est public : ni jar, ni ressource extraite, ni code décompilé dedans ;
2. lance l'outil ([mode d'emploi](../../tools/combat-adapter/README.md)) et lit les `!!` et les `XX` ;
3. **règle la révision** (`Noms.REVISION` de l'outil), ajoutée au numéro du développeur : `2.45.0+r2` dans le mod, `1.32.0-r2`
   dans le plugin, `-r2` dans les noms de fichiers. À monter dès que des jars déjà publiés changent sans nouvelle livraison ;
   mod et plugin gardent la même, sauf quand seul le pont a changé : le jar client sort alors identique et ne se republie pas
   (révision 3). Rien ne compare ces numéros, ni le moteur, ni le launcher. Sur le serveur, l'ancien jar du
   plugin doit partir : deux noms de fichier différents, un seul plugin ;
4. met à jour `Touches.java`, `phrases.txt`, `accents.txt`, `reglages.txt` si des textes ou des réglages sont nouveaux, et
   `Tiers.java` (CombatPont) si un style, un coup ou un son a changé de nom ;
   **style nouveau** : l'outil le signale (`!!`) et le ferme dans le jar sans tiers. L'ajouter dans `Style.java`, vérifier
   d'où viennent ses fichiers, puis l'ouvrir ou non dans `styles.txt` (§7.1) ;
5. démarre un serveur local et vérifie dans le journal : `Relié à ShinobiCore`, `matrice chargée : 40 lignes` ;
6. rejoue la liste d'essais de [`COMBAT_ARMES.md`](../gameplay/COMBAT_ARMES.md) §7.

**Un point d'accroche a disparu (`XX`)** : le code du moteur a changé de forme. Rien n'est écrit. Il faut adapter
`TissagePont.java`, ou mieux, faire appeler `CombatService` par les sources.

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
| Styles | les 7 | **Poings, Jambes et Shikotsumyaku** |
| Techniques | toutes | les 5 natures, le Poing divergent, Jambes, Poings et os, **sauf** Roue, Phénix et Tornade |
| Réglage du plugin | `contenu-tiers: true` | `contenu-tiers: false` (défaut) |

- L'option `--sans-tiers` de l'outil sort les deux jars d'un coup. Le plugin est le même pour les deux.
- **Les styles ouverts sans tiers tiennent en une ligne** : `sans-tiers = poings jambes shikotsumyaku`
  (`tools/combat-adapter/src/main/resources/styles.txt`). Retirer un nom et relancer l'outil ferme le style dans le mod **et**
  dans le plugin ; ses fichiers quittent le jar.
- Le serveur décide : fermé, il refuse les styles Katana, Griffes, Tantō et Chaînes, les trois techniques, leurs commandes et
  les PNJ `griffes` et `katana`. Il n'envoie plus ni animation ni son tiers. `/combat reload` applique le réglage.
- **Ne pas mélanger.** Jar sans tiers avec `true` : un coup tiers porterait sans se voir. Jar complet avec `false` : sans
  danger, la roue cache les styles que le serveur ferme.
- « Trois temps » demandait la Roue dans l'arbre ; il demande maintenant le coup précédent (`poing_xy`).
- L'outil compare chaque fichier du jar sans tiers aux deux archives (empreintes SHA-256), cherche leurs noms et refuse
  d'écrire le jar au moindre point commun.

### 7.2 Provisoire : à refaire en premier

Ces animations servent à tous les styles. Le jar sans tiers en joue des versions provisoires, tirées des animations propres du
mod ou calculées. **17 animations et 2 sons** suffisent pour ouvrir Poings, Jambes, Divergent et natures sans perte.

| Moment | À refaire (nom dans le mod) | En attendant |
|---|---|---|
| Esquive avant, arrière, en l'air | `hf_murasama_dodge_f`, `_dodge_b`, `_dodge_f_air` | glissade des Jambes, salto à l'envers, vrille |
| Double saut avant et arrière | `phantom_ascent_forward`, `phantom_ascent_backward` | salto du Tantō |
| Saut, chute, en l'air, double saut neutre | `hf_murasama_jump_first`, `_jump_second`, `_fall_first`, `_idle_air` | une pose tenue et une vrille |
| Coup long reçu | `hit_long` | recul calculé |
| Poings : garde, garde touchée | `guard_dualsword`, `guard_dualsword_hit` | garde calculée |
| Poings et Jambes : marche, course | `nf_dual_walk`, `nf_dual_run` | foulée calculée |
| Poings : Roue, Phénix, Tornade | `dmcyamato_orbit_1` ; `dmcyamato_dodge_up` puis `phantom_ascent_backward` ; `dmcyamato_orbit` | techniques fermées |
| Signes de main, départ des sorts | sons `mudra/signe`, `mudra/jutsu` | signes et sceaux des natures |

Les sons d'impact, de souffle, de parade et d'esquive (27 noms) sont remplacés par ceux du mod ou de Minecraft
(`CombatPont/…/pont/Tiers.java`). À écouter ; à refaire si le rendu ne plaît pas.

### 7.3 Liste par style

Un fichier partagé compte dans chaque style qui l'emploie ; le Shikotsumyaku n'en ajoute aucun. En tout, **196 fichiers
distincts** : 122 animations, 45 sons, 23 images, 3 modèles, 2 réglages et 1 squelette. EF = Epic Fight, NF = Nightfall.

| Style | Animations | Sons | Modèles, images, réglages |
|---|---|---|---|
| Tronc commun | 10 | 15 | 15 images d'étincelle, 1 squelette |
| Hors combat | 6 | 0 | 0 |
| Poings | 8 | 3 | 0 |
| Poing divergent | 0 | 13 | 0 |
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

**Poings**
- Animations : garde, garde touchée, marche, course, Roue, Phénix (2), Tornade (§7.2).
- Sons de la recharge : EF `blunt_hit_hard` ; NF `circulate_qi`, `magic1`.

**Poing divergent**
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
| Contre ; Black Flash | `os_counter` ; `bf_os` | `os_contre` ; `os_bf` | `impact_lourd` ; `black_flash` |
| Repos, garde | — | `os_repos`, `os_garde` | — |

- `os.sortie` accompagne le départ de chaque coup.
- Sons NF : `whoosh_light_1`, `whoosh_light_4`, `whoosh_heavy_2`, remplacés par les souffles des Poings dans le jar sans tiers.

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

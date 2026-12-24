# Déplacements : marche, trot, sprint

> **Fiche système, à jour au 2026-10-15** (lot « allures », codé, **non publié** : ShinobiAbilities, `reborn-hud` ;
> **marche sur l'eau** ajoutée le 15/10, §10, non publiée).
> **Saut chargé** (lot 5, étape A, 09/11) : §11, codé, **non publié** (`reborn-hud` 0.4.202, ShinobiCombat, ShinobiAbilities) ;
> refait le 20/12 (jauge seule, directionnel, inflexion légère, recul de la caméra en vol), `reborn-hud` 0.4.210.
> **Byakugan** (lot 5, étape B, 09/11) : §12, codé, **non publié** (`reborn-hud` 0.4.202, ShinobiCore). Ce n'est pas un
> déplacement, mais il appartient au même lot « Mobilité ».
> **Marche sur les murs** (lot 5) : §13. Ouverte aux personnages qui ont débloqué `MARCHE_MUR` par l'étape C1b (livraison
> `reborn-hud` 0.4.210, ShinobiAbilities et ShinobiCore ensemble ; fluidité et bond depuis le mur le 20/12). C0 (0.4.207)
> et C1a (0.4.208) publiées et validées en jeu.
> Elle décrit **ce qui est codé**. Décision : GAMEPLAN §7 et [`../pilotage/DECISIONS.md`](../pilotage/DECISIONS.md)
> (14/10). Référence : RedLine *Player movements* (marche par défaut, jogging sur Shift maintenu, sprint sur double
> Shift avec une barre qui n'apparaît qu'en sprint, ~5 s). Captures (hors dépôt) : `Maquettes/gameplan/05_deplacements/`.
>
> Code : `ShinobiAbilities/…/mobility/Allure.java` (serveur, autorité), `mod-hud/…/allure/` (prédiction, barre,
> banc), `mixin/LocalPlayerAllureMixin` (trot relâché), `mixin/AbstractClientPlayerFovMixin` (vue stable),
> `animation/MovementAnimations` (cadence et traînée). Canal et config :
> [`../technique/PLUGINS_REFERENCE.md`](../technique/PLUGINS_REFERENCE.md).

---

## 1. Le principe en une phrase

**On marche par défaut, on trotte en tenant la touche de sprint, on sprint en la tapant deux fois, on lance la course
de chakra en la tapant trois fois** (« 4ᵉ rapport », 15/10) : la marche est l'allure RP (lente, discrète), le trot est
gratuit, le sprint est rapide mais court (endurance), la course de chakra se paie en chakra, et rien ne s'affiche tant
qu'on ne sprinte pas.

---

## 2. Les trois allures

| Allure | Touche | Vitesse (× la marche Minecraft, ~4,3 blocs/s) | Coût | Animation |
|---|---|---|---|---|
| **Marche** | rien (ZQSD) | **0,75** → ~3,2 blocs/s | — | la **démarche** choisie (menu « . »), cadence 0,85 |
| **Trot** | **touche de sprint maintenue** (Ctrl gauche par défaut) | **1,15** → ~5 blocs/s | gratuit (faim vanilla) | course, cadence 1 |
| **Sprint** | **double appui** sur la touche de sprint, le second maintenu | **1,55** → ~6,7 blocs/s | **20 d'endurance par seconde** (~5 s avec 100) | course, cadence 1,3 + **traînée de fumée blanche** |
| **Course de chakra** (15/10) | **touche X** seule (bascule : un appui la lance, un autre l'arrête) ; le triple appui sur le sprint est retiré le 16/10 (hud 0.4.186) | celle de la course ninja (ShinobiAbilities, `mobility.naruto-run`) | chakra (`chakra-cost-per-second`) | course ninja |

- La touche est **celle du sprint de Minecraft** (Options → Commandes → Déplacement → Sprint), donc **rebindable** et
  sans conflit avec les touches Reborn (R interaction, F ramasser, Z dégainer, E sacoche, X lâcher, G dash, C garde…). RedLine utilise Shift, qui est chez nous l'accroupi (et le saut de chakra Shift + Espace).
- **Relâcher** la touche ramène à la marche après 0,2 s (le temps d'un double appui) ; s'arrêter, heurter un mur ou
  reculer coupe trot et sprint (règles vanilla).
- Le **double appui sur Avancer** (sprint vanilla) donne le trot jusqu'à l'arrêt.
- Option « Sprint : basculer » de Minecraft : un appui = trot jusqu'au prochain appui ; double appui = sprint.
- Le passage d'une allure à l'autre est **lissé** (~0,25 s), sans à-coup ; la **vue ne zoome pas** quand l'allure change
  (le modificateur Reborn est retiré du calcul du champ de vision).

---

## 3. Endurance du sprint

- **Même réserve que le combat** (`EnduranceService`, ShinobiCombat) : courir avant un combat se paie. Son maximum suit
  la **Vigueur** : la durée du sprint progresse avec le personnage (RedLine : « augmentable par la progression »).
- Récupération : celle du combat (16/s après 1,2 s sans dépense).
- **Vidé = essoufflé** : retour au trot, plus de sprint avant d'avoir retrouvé **30 %**.
- Pour lancer un sprint : au moins **10** d'endurance.
- Sans ShinobiCombat : une réserve locale de 100 la remplace (mêmes règles).
- La dépense du sprint **n'allume pas** le HUD de combat (ensō, barre de combat) ; un coup porté, si.

## 4. Retour visuel (DA §6, règle 9)

- **Barre de sprint** : un filet de 2 pixels écran au-dessus de la barre d'action, centré, ~1/9 de l'écran, sur un
  voile nuit ; or, vermillon sous 20 % et quand le personnage est essoufflé (avec un repère à 30 %).
- Un **kanji minuscule** à gauche : 疾 en sprint, 息 pendant la récupération.
- Visible **seulement** pendant le sprint et la récupération qui suit, fondu d'entrée et de sortie. Marche et trot
  n'affichent rien.
- **Traînée** : petites bouffées blanches derrière les pieds, vues par tous (état relayé par `reborn:anim`, code 6).

## 5. Ce qui interdit quoi

| Situation | Marche | Trot | Sprint |
|---|---|---|---|
| **Chargé** (sacoche 100-115 %) | ralentie | ❌ (déjà : sprint vanilla coupé) | ❌ |
| **Surchargé**, **Immobile** | ralentie / 0 | ❌ | ❌ |
| **ATA** (blessé) | ✅ | ❌ (faim tenue à 6) | ❌ |
| **Étourdi** (ShinobiCombat) | immobile (14/10) | — | ❌ |
| **Porter quelqu'un** | ralentie (porteur) | selon l'état | ❌ |
| **Garde** (C maintenue) | immobile | — | ❌ |
| Faim ≤ 30 % (vanilla) | ✅ | ❌ | ❌ |
| **KO**, **porté**, véhicule, nage, vol, créatif | allure **neutre** (le modificateur est retiré, une autre mécanique gère la vitesse) |
| **Course ninja** (touche X) / Voie du Flux | allure **neutre** : la course possède la vitesse ; lancer la course coupe le sprint |
| **Marche sur les murs** (§13) | allure **neutre** : les vitesses du mur comptent |

> **Depuis la refonte des états (17/10, non publiée)** : ce tableau est lu dans la matrice `etats.yml` (capacités
> `TROTTER`, `SPRINTER`, `BOUGER`, `SAUTER`) — [`../technique/ETATS_JOUEUR.md`](../technique/ETATS_JOUEUR.md). Le sprint
> est aussi refusé aux menottés, entravés, occupés ; le mod reçoit l'état (`reborn:etat`) et coupe trot et sprint en
> avance. Les lenteurs d'état (douleur ×0,6, ATA ×0,85, porteur ×0,7, gorge ×0,55, surcharge, manteau du bijū…) sont
> **un seul** modificateur `reborn:etat_vitesse` (produit, plancher 0,25) qui se compose avec l'allure.

## 6. Autorité et prédiction

- Le **serveur** (ShinobiAbilities) pose le modificateur `reborn:allure` (MULTIPLY_SCALAR_1 sur MOVEMENT_SPEED) d'après
  le drapeau de sprint Minecraft (trot) et le sprint qu'il a **accordé** ; il débite l'endurance et coupe le sprint
  (vide, étourdi, chargé…).
- Le **mod** pose le même modificateur avant chaque déplacement (prédiction) : la touche répond tout de suite et
  l'attribut serveur, qui arrive avec la latence, ne fait pas sauter la vitesse. Chaque demande de sprint porte un
  numéro ; un refus n'est pris en compte que s'il répond à la dernière demande.
- Hors serveur Reborn (canal absent, ou `mobility.allure.enabled: false`), tout redevient vanilla.

## 7. Réglages (`ShinobiAbilities/config.yml`, `mobility.allure`, défauts dans le code)

| Clé | Défaut | Rôle |
|---|---|---|
| `enabled` | `true` | Interrupteur général |
| `marche` / `trot` / `sprint` | `0.75` / `1.15` / `1.55` | Vitesses (× la marche Minecraft), poussées au mod à la connexion |
| `sprint-endurance-par-seconde` | `20.0` | Coût du sprint |
| `sprint-endurance-min` | `10.0` | Endurance minimale pour partir |
| `sprint-relance-pourcent` | `30` | Seuil de fin d'essoufflement |

## 8. Banc de captures

`REBORN_ALLURE_DEBUG=1` (client de dev, solo, endurance simulée) : piste dans le ciel au-dessus du spawn, marche, trot,
sprint, fin de sprint, essoufflement, récupération → `run/screenshots/allure_0*.png` et les vitesses mesurées dans
`allure_vitesses.txt` ; la piste est effacée à la fin. Cf. [`../technique/MOD_HUD.md`](../technique/MOD_HUD.md) §5.
La touche X (course de chakra ; le banc vérifie aussi que le triple appui ne la lance plus) est éprouvée par le banc des touches (`REBORN_TOUCHES_DEBUG=1`, même section). Son de la course (15/10 au soir) : souffle discret (`ENTITY_BREEZE_IDLE_AIR`, volume 0,2, ton varié, toutes les 2 s et seulement en mouvement), clés `mobility.naruto-run.souffle-*` ; l'ancienne élytre relancée chaque seconde (`wind-*`) n'est plus lue.

## 9. En attente

- ✅ **Course de chakra sur la touche X seule** (16/10, hud 0.4.186 : le triple appui sur le sprint est retiré, « c'est chiant ») — historique : la touche L disparaît ; la course de
  chakra est le **4ᵉ rapport**, un **triple appui** sur la touche de sprint (le 3ᵉ maintenu, dans la fenêtre du double
  appui de Minecraft, `sprintWindow`). Le mod ne la demande que si le chakra connu suffit (≥ 5, défaut de
  `min-chakra-to-start` ; sans état de chakra reçu, il laisse le serveur trancher) ; le plugin vérifie le reste (apprise,
  KO, étourdi, surcharge, verrou après un coup) et refuse sinon (message d'action « Course Shinobi non débloquée. » si
  elle n'est pas apprise). Relâcher la touche l'arrête (option « Sprint : basculer » : un nouvel appui). La demande part
  toujours sur `reborn:run` (alias `reborn:naruto`), plugin inchangé. Code : `allure/Allure#courseDeChakra`,
  `animation/NarutoRun#demarrer` / `#arreter`.
- ❓ **Faim** : le vanilla coupe trot et sprint sous 30 % de faim ; RedLine ne coupe le sprint qu'à 0 %.
- ❓ **Dégâts de chute et roulade** (GAMEPLAN §7.3) : non traités ici.

---

## 10. Marche sur l'eau (15/10)

> Codé le 15/10, publié sur le dev le 15/10 (hud 0.4.181, v8 en 0.4.182 ; ShinobiAbilities `mobility/MarcheEau`, mod `eau/`),
> **validé en jeu le 17/10**. Demande : « fais la marche sur
> l'eau avec les mêmes visuels d'eau qui bouge en marchant ; il faut vraiment que ce soit aussi bien, si ce n'est
> mieux » (référence Shinoda, [`../etudes/CONCURRENCE_SHINODA.md`](../etudes/CONCURRENCE_SHINODA.md)). Captures, GIF
> et planche comparative (hors dépôt) : `Maquettes/gameplan/eau_v8/` (version actuelle, pli de la texture, films 60 i/s ; v7 : `eau_v7/`, v6 : `eau_v6/`, v5 : `eau_v5/`,
> v4 : `eau_v4/`, v3 : `eau_v3/`, v1 : `eau_meteo/`).

### 10.1 Pour le joueur

- **Capacité apprise** : `MARCHE_EAU` (« Marche sur l'eau »), une capacité de mobilité comme le dash ou l'escalade :
  débloquée par un **parcours d'entraînement** qui la récompense ou par le staff (`/sa unlock <perso>
  marche_eau`). La leçon d'académie « Marche sur l'eau » (ShinobiLearning) ne la débloque pas encore d'elle-même.
- **Automatique** : on marche sur l'eau comme sur le sol — marche, trot, sprint, saut, avec les allures habituelles.
- **Accroupi maintenu** (~0,35 s) : on **s'enfonce** volontairement. Un appui bref (dash, course ninja) ne fait pas
  couler.
- **Dans l'eau, Saut** près de la surface : on **remonte d'un bond** sur l'eau (si on en a le droit).
- **Chakra** : un peu, en continu, tant qu'on se tient sur l'eau — 0,3/s immobile, 0,5 en marche, 0,8 au trot, 1,5 au
  sprint (le chakra ne remonte pas tout seul : la méditation le rend). **Chakra vide = on tombe à l'eau**, sans KO.
  Le droit de marcher sur l'eau revient à **1 % de la réserve**, comme au mur (§13.2).
  Corrigé le 08/12 (ShinobiAbilities, livraison 0.4.210) : le plugin mettait la réserve à zéro, et une réserve à zéro met
  KO. L'eau et la course de chakra ne débitent plus jamais jusqu'à zéro, même ensemble. Vu dans le code et au calcul,
  **pas encore en jeu** (recette : §13.7, point 14).
- **On tombe aussi** : KO (à terre, inconscient), douleur ou ATA, étourdi, gelé, porté, mode staff, surchargé
  (tout ce que refuse `KoService.mobilityDenial`) — le serveur retire le permis, la surface redevient de l'eau.
- Se poser sur l'eau après un saut **n'inflige pas de dégâts de chute**. En créatif : gratuit.

### 10.2 Ce qu'on voit (tout le monde, pas seulement soi)

Refait le 15/10 (retours « c'est hideux, fais subtil », « toujours pas ça », puis « ça fait trop ajout ») sur la
référence Shinoda : **l'eau reste strictement celle du jeu**, aucune déformation, et les flaques doivent sembler en
faire partie ; v6 : chaque pas se lit comme un impact sur l'eau.

- À **chaque pas** (pied gauche puis droit), **la texture de l'eau se plie** autour du point d'impact (v8, 15/10 :
  « chez eux c'est une sorte de distorsion, pas des cercles ») : le long d'un contour irrégulier propre à chaque pas
  (~0,6 à 1 bloc), le motif de l'eau est déplacé comme par une réfraction, avec un liseré clair très léger sur la crête
  du pli. Le pli s'étale à peine (×0,9 → ×1,15), frémit lentement puis se résorbe (~1,6 s). Animation au temps réel
  de chaque image (fluide à toute fréquence d'images).
- **Gouttelettes** : à chaque pas, 3 à 4 gouttes d'eau du jeu jaillissent du pied et retombent (6 à 7 au sprint) ; à
  la **retombée d'un saut**, une onde plus grande et une petite gerbe (12 gouttes). Pas de nuage blanc (la bouffée du
  sprint des allures reste coupée sur l'eau).
- **Sons** : un bruit de pas dans l'eau à chaque pas (éclaboussure légère + clapotis, pitch et volume variés), plus
  marqué au sprint, une éclaboussure à la retombée. Pluie et orage : rien de plus.
- Les autres joueurs voient les ondes et gouttes et entendent les pas **sans réseau** : chaque client détecte lui-même les joueurs debout à la
  surface de l'eau (pieds à la surface, pas dans l'eau) et pose leurs effets.
- Réglages : constantes en tête de `eau/Ondes.java` (rayon, irrégularité, largeur de la bande pliée, déplacement du
  motif, liseré, opacité, étalement, frémissement, durées, retombée, écart des pieds, gouttelettes, volume des sons).

### 10.3 Technique

- **Physique** : Minecraft calcule le mouvement côté client. Quand le serveur le permet (`reborn:eau`), le mod donne au
  bloc d'eau de surface une **forme de collision** (hauteur de l'eau + 2 cm, seulement si les pieds sont au-dessus,
  seulement pour le joueur local — `mixin/BlockStateEauMixin`). Le serveur accepte ces positions (aucun contrôle de
  vol ne se déclenche au-dessus de l'eau) ; il détecte lui-même qui se tient sur l'eau pour débiter le chakra.
- **Rendu** (Sodium) : par-dessus l'eau du jeu (`LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN`), un petit patch
  redessiné avec **la même texture d'eau** (sprite animé de l'atlas, pipeline translucide des blocs, teinte du biome,
  lumière du bloc, brouillard) : grille de cellules de 1/16 de bloc alignées sur les texels de l'eau ; à chaque sommet,
  le point de lecture de la texture est décalé radialement dans une bande gaussienne autour du contour (le motif se
  resserre sur la crête : le pli), l'opacité suit la bande (nulle ailleurs), la crête est très légèrement éclaircie.
  L'eau des chunks n'est jamais touchée.
- **Coût** mesuré au banc (portable, iGPU Intel Iris Xe, avec Sodium) : ~0,30 ms CPU par image en moyenne pendant le
  banc (~1 000 petits quads), 0 quand il n'y a pas de pli ; gouttelettes = quelques particules du jeu par pas.
  Mémoire ajoutée : aucune texture, ~80 Ko de tableaux et grilles (128 plis au plus), tampons réutilisés de 128 Ko
  (CPU) et 3 × 128 à 256 Ko (GPU). Aucune allocation par image ; rien au-delà de 56 blocs ni caméra sous l'eau.
- **Shader Iris** : non vérifié (Iris n'est pas dans le modpack) ; le patch passe par le pipeline translucide des
  blocs du jeu.
- **Limites** : un joueur téléporté au-dessus de l'eau avant que ses chunks n'arrivent tombe dedans (Saut pour
  remonter) ; les plantes aquatiques qui affleurent portent aussi (eau dans le bloc) ; une chute d'eau ne porte pas.

### 10.4 Réglages

`ShinobiAbilities/config.yml`, `mobility.marche-eau` : `enabled` (true), `chakra-par-seconde.immobile` 0.3, `marche`
0.5, `trot` 0.8, `sprint` 1.5 (défauts identiques dans le code). Canal : [`../technique/PLUGINS_REFERENCE.md`](../technique/PLUGINS_REFERENCE.md)
(`reborn:eau`). Banc : `REBORN_EAU_DEBUG=1` ([`../technique/MOD_HUD.md`](../technique/MOD_HUD.md) §5).

---

## 11. Saut chargé (lot 5, étape A, 09/11)

> Codé le 09/11, **non publié**. Demande du 08/11 : « faut que ça aille plus loin qu'avant », puis du 09/11 : « faut aller
> loin », sommet gardé à 40, et une charge courte ne doit **jamais** aller moins loin qu'avant au même temps de maintien.
> Cadrage : `Maquettes/gameplan/17_lot5_mobilite/CADRAGE.md` §5.1, `_etude_murs_saut_v2.md` §6 (hors dépôt). Captures :
> `Maquettes/gameplan/17_lot5_mobilite/code_ab/saut_*.png`.
> **Refait le 20/12** (`reborn-hud` 0.4.210 et ShinobiCombat, **non publiés**) : « le trait en particule gêne, juste avoir le
> chargement c'est bien, et fais un truc saut directionnel et peu de possibilité de déplacement, regarde comment le fait
> Zenkai ». Plus de traînée, d'aperçu de trajectoire ni de cercle d'arrivée : la jauge seule. Décision :
> [`../pilotage/DECISIONS.md`](../pilotage/DECISIONS.md) (20/12).

### 11.1 Pour le joueur

- **Maj + Espace tenues au sol** : une **jauge violette fine** (3 × 24 px) se remplit à droite du réticule, la même en 1re et
  en 3e personne, **1,2 s** pour la pleine charge ; relâcher fait partir le bond. Sous le petit repère crème (135 ms, le seuil
  d'avant), rien ne part. **C'est tout ce qu'on voit** : ni trajectoire, ni cercle d'arrivée, ni texte de portée.
- **Chakra court** : si la réserve ne paie pas toute la charge, la jauge s'arrête à la part payable et sa crête passe au
  **vermillon**, sans texte : tenir plus ne sert à rien.
- **Saut directionnel** : le bond part **le long de la caméra** au moment de la relâche. Regarder le ciel donne un saut
  presque vertical (sommet 40 blocs), regarder l'horizon un bond long et tendu ; viser le sol revient à viser à plat.
- **Peu de contrôle en l'air** : une seule **inflexion légère** vers les touches de déplacement (Z Q S D, dans le repère de la
  caméra), au plus 0,8° par tick et **10° sur tout le bond** ; la vitesse garde sa norme, la touche arrière ne fait rien. À
  pleine charge, environ 6 à 7 blocs d'écart sur 60. Le chemin n'est jamais plus long que la loi pure.
- **Caméra** : en 3e personne (épaule), elle recule à mesure qu'on charge (jusqu'à +1,5 bloc) puis **en vol de 2,8 à 5 blocs
  selon la charge** (5 pour un bond plein), en douceur, et revient à la distance du joueur après la réception (demande du 20/12 : « c'est très proche du joueur »).
- **Retour sobre, vu de tous** (joué par le serveur) : au décollage, le son du bond, un anneau de poussière du bloc sous les
  pieds et quelques volutes ; à la réception, le son de chute du bloc et une petite bouffée de sa poussière. Rien ne suit le
  joueur dans l'air.
- **Réception nette**, sans glisser, et **sans dégât de chute**, pour tout le monde, quelle que soit la voie.
- **La réserve n'est jamais vidée** : le saut laisse toujours au moins 0,01 de chakra (même règle que les murs). Plus de KO en
  plein bond avec la dernière goutte.
- Ce qui refuse (texte fin au-dessus de la barre d'action, en vermillon) : à terre, étourdi, porté, douleur… (la raison du
  serveur) ; en garde ; sur l'eau ; recharge en cours (« Saut chargé dans N s ») ; pas assez de chakra ; trop chargé. **Rien
  ne charge, aucune recharge ne part** : la recharge ne démarre qu'à l'accord du serveur. Quitter le sol ou ouvrir un écran
  annule la charge. La charge ferme la concentration.

### 11.2 La loi

`c` = temps tenu / 1,2 s ; vitesse `1,5 + 1,65 × c` blocs par tick le long de la visée, élan vertical `0,6 + 0,35 × c`
ajouté même à plat, visée vers le bas comptée à plat, `vy ≤ 3,0` (sommet : **40 blocs**) ; en vol, frottement horizontal
× 0,98 (vanilla : × 0,91), gravité vanilla. Coût `0,3 + 2,7 × c²` % de la réserve, recharge `5 + 25 × c` s. Portée à plat
bornée à 96 blocs et par la distance de vue (§11.3). Loi inchangée le 20/12 (« faut aller loin » reste vrai) ; elle se règle
dans `ShinobiCombat/config.yml` sans toucher au code.

Depuis le 20/12 :
- **Inflexion en vol** : au plus `virage-deg-tick` (0,8°) par tick et `virage-max-deg` (10°) sur tout le bond, vers la
  direction des touches dans le repère de la caméra ; rien si cette direction est à plus de 135° de la course (touche
  arrière). La vitesse horizontale garde sa norme, la vitesse verticale n'est pas touchée. `0` et `0` : aucun contrôle en l'air.
- **Marge de chakra** : la charge est bridée à ce que la réserve paie moins 0,02, puis le serveur exige `courant − coût > 0,01`
  avant de débiter, au début comme à la relâche.

| Tenu | Charge | À plat | Au mieux (angle) | Avant (à plat / au mieux) | Chakra | Recharge |
|---|---|---|---|---|---|---|
| 135 ms | 11 % | 24,5 | 37,4 (29°) | 22,2 / 27,4 | 0,33 % | 7,8 s |
| 300 ms | 25 % | 29,2 | 45,2 (30°) | 25,5 / 32,0 | 0,47 % | 11,3 s |
| 600 ms | 50 % | 38,6 | 59,9 (29°) | 31,5 / 40,1 | 0,98 % | 17,5 s |
| 900 ms | 75 % | 49,1 | 75,9 (28°) | 37,5 / 48,2 | 1,82 % | 23,8 s |
| 1,2 s | 100 % | **60,5** | **92,4** (29°) | 37,5 / 48,2 | 3 % | 30 s |

En blocs, sol plat, arrivée à la hauteur du départ (le tick de la réception avance en entier, comme dans le jeu). « Avant » :
l'ancien saut (vitesse `2,4 + 2,2 × c` en 0,9 s, frottement vanilla) **sans** poussée en l'air. **À chaque temps de maintien
de 135 ms à 1,2 s, le nouveau saut va plus loin, à plat comme au mieux, d'au moins un bloc** (vérifié tous les 15 ms par les
tests). La charge compte : de 24,5 à 60,5 blocs à plat (× 2,5), contre 22 à 37 avant (× 1,7). Sommet à 90° : 39,7 blocs.

La loi m1b du second tour (`s = 0,62 + 2,48 × c`, `vy ≤ 2,7`) est remplacée : elle allait moins loin qu'avant sous 0,85 s
et plafonnait à 33 blocs de haut.

### 11.3 Ce qui est vérifié, ce qui ne l'est pas

- **Le serveur décide** : il calcule la charge avec ses propres heures, vérifie le sol (par collision sous les pieds, jamais
  sur la parole du client), l'état, la garde, l'eau, la recharge et le chakra, ramène la visée dans 25° de son regard et
  répond `GO` ou `NON` (protocole : [`../technique/PLUGINS_REFERENCE.md`](../technique/PLUGINS_REFERENCE.md) §5.1 bis). Le
  mod joue le vol ; le serveur surveille la distance parcourue. Au-delà (22/12), le bond perd seulement sa protection contre
  la chute : le serveur ne coupe plus la vitesse (test du 22/12 : un petit saut suivi d'une course de chakra était arrêté net).
- **Le bond doit être pris** (critique du 09/11) : sans décollage dans `10 ticks + 2 × ping`, il tombe et il est remboursé
  (chakra, recharge) ; un `GO` arrivé trop tard n'est pas joué par le mod, qui le dit au serveur (remboursé aussi, aucune
  recharge à l'écran). Huit ticks après le décollage, le corps doit avoir suivi l'arc : se laisser tomber d'une falaise à la
  place du bond, ou heurter un mur d'entrée, retire la protection de chute. Un téléport finit le bond proprement.
- **L'ancien saut** (kind 5) ne passe plus par-dessus : fermé dès que le client parle le nouveau protocole, jamais pendant un
  bond, recharge partagée (avant : une seconde poussée gratuite en l'air et deux grands bonds par cycle).
- **Voie du Flux** : se retire pendant le bond (ni pilotage ni plafond de vitesse en l'air, ni gravité allégée, ni bond au
  double appui), sinon l'arrivée tombait en deçà de la loi.
- **Le vol suit la loi** : banc `REBORN_LOT5_DEBUG=saut` (20/12), 14 sauts réels (135 ms à 1,2 s, visée de 0 à 85°, un mur,
  un toit), l'arc calculé par le banc au `GO` : **écart de 0,00 bloc** entre l'arc et l'arrivée réelle ; pleine charge à plat
  60,51 blocs. Inflexion, touche droite tenue : 10,0° pris, 6,27 blocs de côté, 58,41 blocs parcourus (sous la loi pure) ;
  touche arrière : 0°, arrivée identique. 59 contrôles OK, 0 échec, deux passes de suite.
- **Distance de vue** : la **vraie arrivée**, relief compris, est gardée dans un chunk chargé, `(distance − 1) × 16`, 96 au
  plus. À 5 chunks, 64 blocs (rien ne l'écrit plus depuis le 20/12 : le bond s'arrête simplement plus tôt). Depuis un point
  haut, la portée à plat mentait (pleine charge à 29° : 92 blocs à plat, 101 avec 20 blocs de chute, 111 avec 60) : serveur
  et mod simulent l'arc sur la carte des hauteurs et réduisent la vitesse jusqu'à tenir la borne.
  **Non vérifié sur le dev** (`view-distance`, `simulation-distance`, `prevent-moving-into-unloaded-chunks`) : la recette
  du §11.4 le mesure.
- **Abus restant** : prendre vraiment un petit bond au bord d'une falaise protège de la chute qui suit, tant que les dégâts
  de chute ne sont pas rétablis (§9) ; se laisser tomber sans prendre le bond ne protège plus.
- **Non vu à l'image** (20/12) : l'anneau de poussière du départ n'apparaît sur aucune capture du banc (la caméra suit le
  corps, qui file aussitôt). La réception, qui passe par la même voie, se voit bien. À regarder en jeu, par un second joueur.
- Pas encore : pose de charge vue des autres (état de `reborn:anim`), pose accroupie dédiée pendant la charge (tenir Maj
  accroupit déjà), son à nous (vanilla `ENTITY_BREEZE_JUMP` en attendant), double saut ou ruée au sommet (option Zenkai, à
  valider).

### 11.4 Recette en jeu

1. Maj + Espace au sol : seule la jauge violette se remplit en 1,2 s à droite du réticule ; rien dans le monde (ni trait, ni
   cercle). En 3e personne, la caméra recule un peu.
2. Relâcher à pleine charge en regardant le ciel : saut presque vertical (environ 40 blocs de haut). À l'horizon : bond long
   et tendu (environ 60 blocs à plat). Vers le sol : comme à plat. En vol, la caméra recule nettement (+5 blocs à pleine charge), puis
   revient en moins d'une seconde après la réception.
3. En vol, tenir D (ou Q) : le bond s'infléchit à peine (environ 6 blocs de côté sur 60). Tenir S : aucun effet.
4. Relâcher à 135 ms, 300 ms, 600 ms, 1,2 s, à plat : environ 25, 29, 39, 60 blocs ; à 30° et pleine charge, environ 92.
   Chakra en baisse de 0,3 %, 0,5 %, 1 %, 3 % ; icône de recharge à 8, 11, 17,5, 30 s.
5. Chakra presque vide : la jauge s'arrête avant le haut, crête vermillon ; le bond part quand même, plus court, et **aucun
   KO** à l'arrivée (réserve jamais à zéro).
6. Grand saut (90 blocs) : aucun dégât, aucun trou de chunk près de l'arrivée, FPS relevés (`REBORN_FPS_DEBUG=hud`).
   Distance de rendu à 5 : on arrive à 64 blocs au plus.
7. À terre, étourdi, surchargé, en garde, sur l'eau : rien ne charge, aucune recharge. Sans chakra : « Pas assez de chakra ».
8. En concentration : la charge ferme le mode. En vol : double saut et Maj (escalade, onde) sans effet. Voie du Flux, course
   allumée : pendant le bond, tourner la caméra ne pilote pas.
9. Deux comptes : l'autre voit le bond fluide, l'anneau de poussière au départ et la bouffée à la réception, et entend le
   départ et la chute ; aucune traînée dans l'air.

## 12. Byakugan (lot 5, étape B, 09/11)

> Codé le 09/11, **non publié**. Demande du 08/11 : « c'est comme la vidéo que je te montre » ; puis du 09/11 : « l'encre ne
> donne rien c'est pas beau […] fais un vrai truc », et `ByakuganVision.java` (ShinobiSense) ne sera pas commité ; puis,
> le même jour : « faut tout de même faire comme sur ketto avec les encre c'est bien » (l'encre blanche revient, propre) ;
> le 10/11 : « tu peux pas juste faire un truc où les blocs et joueurs sont contourés ? » (5e tour, ci-dessous). Un
> vrai Byakugan à nous : ShinobiCore décide, le mod dessine. Technique : [`../technique/MOD_HUD.md`](../technique/MOD_HUD.md)
> §1 quinquies, protocole et réglages : [`../technique/PLUGINS_REFERENCE.md`](../technique/PLUGINS_REFERENCE.md) §4 duodecies.
> Captures : `Maquettes/gameplan/17_lot5_mobilite/code_ab/byak_*.png` (hors dépôt).

### 12.1 Pour le joueur

- **Touche O**, en bascule : un appui ouvre la vision (fondu de 0,35 s, sans flash), un autre la ferme (0,27 s). Seulement
  pour les clans **Hyūga** et **Ōtsutsuki** (`dojutsu.byakugan.clans`), avec au moins un œil qui voit (un Hyūga qui a perdu
  ses deux yeux ne l'a plus). Pour les autres, la touche ne fait rien.
- **Ce qu'on voit** : le monde devient **pâle, clair, gris-blanc et froid**, presque sans couleur, avec une brume légère
  au loin ; les clairs s'arrêtent avant le blanc pur, les faces d'un bâtiment gardent leur écart (le village ne tourne plus
  au blanc sur blanc). **Depuis le 8e tour (14/11), seuls les volumes sont cernés** (voir plus bas ; la suite de ce paragraphe décrit le 7e tour, remplacé). Chaque bloc était contouré d'un trait blanc net (~2 px), l'encre de Ketto : silhouettes, arêtes
  entre les faces et limites entre deux blocs d'un même mur ou d'un même sol (deux pierres côte à côte sont cernées
  chacune), jamais sur les textures ni dans le ciel ; au loin le trait s'affine, et les limites s'effacent quand un bloc ne
  fait plus que quelques pixels (un toit lointain n'est pas un treillis) ; ce qui se découpe sur le ciel (toit, cime,
  façade) est toujours cerné ; un sol vu au ras ne porte pas de trait ; au bord du monde, le terrain et son trait se fondent
  ensemble dans l'horizon. Pendant la vision, **les feuilles sont pleines** (un houppier est une masse de blocs sombre,
  cernée bloc par bloc, sans dentelle) et **les plantes basses disparaissent** (herbes, fleurs, cultures : le Byakugan voit
  au travers) ; l'option « Feuilles découpées » du joueur n'est pas touchée et tout revient à la fermeture. Les masses
  sombres (toits, troncs, feuillages, roche à l'ombre) restent sombres, le trait blanc s'y lit. Les traits arrivent avant
  la couleur et partent avant elle.
  Les **personnes** à moins de 50 blocs ressortent en
  **cyan** : corps cyan pâle, réseau de chakra vif qui pulse depuis le cœur, tenketsu presque blancs ; de loin, une tache
  cyan franche ; elles sont **contourées de blanc** comme les blocs. **Derrière un mur**, on les devine par un liseré cyan
  pâle et doux (jamais de nom, jamais de chiffre). Soi-même : gris, sans réseau, contouré.
- **La nuit** reste la nuit, **sous terre** une grotte reste sombre : il ne reste presque que les traits blancs et le cyan,
  avec une faible lueur près de soi ; on suit un couloir à ses arêtes. Rien n'est lu à travers le décor sauf les personnes.
- **Coût** : 0,1 % de la réserve de chakra par seconde (réserve pleine : environ 16 min). Réserve vide : la vision se ferme.
- **Rappel** « Vision du Byakugan [O] » en bas à droite **pendant la vision seulement**. Aucune annonce au tchat.
- **Ce qui coupe** : KO (coupure nette, sans fondu), mort, cinématique, douane, porté ou toute entrave qui refuse les
  techniques, écran noir du staff, changement de personnage. Entravé ou sans mudra : la vision reste possible.
- **Concentration** : compatible. Le Byakugan prend l'effet d'écran ; la concentration reprend le sien à la fermeture.
- **Ce que voient les autres** : de près (12 blocs), les veines des tempes du porteur se gonflent. Rien d'autre.

### 12.2 Ce qui est vérifié, ce qui ne l'est pas

- **8e tour (14/11)** : le 7e est rejeté (« des fils de partout […] ne les mettre que sur la fin des volumes, pour les
  contours de bâtiment, d'arbres », « il manque l'effet d'encre »). **Plus de grille ni de trait d'arête** : un trait
  seulement là où un volume s'arrête devant quelque chose de nettement plus loin (plus d'un bloc environ) ou devant le
  ciel : contour d'un arbre, d'un bâtiment, d'un muret, d'une personne. **Papier et encre** : feuillages et troncs en
  masses sombres cernées de blanc, sol et murs éclairés en gris très pâle, ciel plus sombre que le sol ; le lointain
  pâlit et perd son trait (48 à 130 blocs) ; sur un fond pâle le trait passe à l'encre sombre (à confirmer). **Boucles
  d'encre** : quatre grands anneaux sombres qui dérivent lentement sur les bords de l'écran (à juger en jeu). **Sons à
  nous** : un tintement de cristal à l'ouverture, une retombée sourde à la fermeture (remplacent les sons vanilla).
  Coût : ~+1,2 ms par image (1080p, Intel Iris Xe). Captures `byak_v8_*.png`. Détail : `MOD_HUD.md` §1 quinquies.
- **7e tour (11/11)** : « les blocs contourés » partout : la grille des blocs cerne aussi deux blocs d'un même plan (murets,
  escaliers, places, toits), le pixel étant replacé dans le monde par la projection de l'image ; plis gardés sur une face vue
  en raccourci (le haut d'un muret lointain) ; bord du monde : terrain et encre fondus ensemble au ton de l'horizon (plus
  d'arbre fantôme cerné de gris) ; ciel de jour plus sombre (0,33 à 0,48) ; plus de pointillés aux pieds du porteur ni de
  grille sur lui. Captures `byak_v5_*.png` refaites. **Coût** (1080p, Intel Iris Xe) : **+1,2 à +1,8 ms** par image (~1,45 en
  moyenne) ; filtre compilé dès que le serveur donne le droit (première ouverture ~31 ms au lieu de 129) ; bascule des
  feuilles : image la plus longue ~14 à 16 ms à l'ouverture, 9 à 14 ms à la fermeture (recompilation étalée par anneaux).
- **6e tour (10/11 au soir)** : vues de Konoha et bêtes refaites → `byak_v5_*.png` (remplacées). Village d'en haut, au sol
  et de nuit : maison cernée en continu (faîte, avant-toit, piliers), plus de dentelle sous l'auvent ni de tirets aux murets ;
  arbre de près : plus de flammes blanches sur le sol vu au ras ; feuilles qui tombaient à l'ouverture retirées ; ciel et
  tons moyens plus sombres le jour (un village clair vu d'en haut n'est plus délavé). **Coût** (1080p, Intel Iris Xe) : **+2,15 à
  +2,3 ms** par image ; bascule des feuilles : image la plus longue ~17 ms à l'ouverture, ~22 ms à la fermeture (une à
  37 ms), 129 ms à la toute première ouverture, à froid.
- **5e tour (10/11)** : vues de la copie locale de Konoha (forêt de jour et de nuit, village d'en haut, au sol et de nuit,
  salle souterraine, pente, arbre de près) et vraies bêtes derrière un mur et à découvert (`byak_entites`) →
  `Maquettes/gameplan/17_lot5_mobilite/code_ab/byak_v5_*.png`. Houppiers cernés en continu bloc par bloc, ni dentelle ni
  tirets, aucun trait d'herbe. **Coût** (1080p, Intel Iris Xe, quatre alternances) : **+1,9 à +2,35 ms** par image ; bascule des
  feuilles : image la plus longue 14 ms à l'ouverture, 16,5 ms à la fermeture, aucune au-delà d'un 60e de seconde. Les
  mesures du 09/11 ci-dessous valent pour l'encre d'avant.
- Banc `REBORN_LOT5_DEBUG=byak` (09/11, `audit/Lot5ByakDebug`, monde de dev, serveur simulé au format exact du canal) :
  champ, rue façon Konoha (pierre, bois, enduit), forêt, deux personnes derrière un mur (détectées cachées : 2 sur 2), nuit,
  grotte fermée, fondu image par image (90 % à 0,35 s, sortie finie à 0,27 s), rappel, concentration puis Byakugan (un seul
  filtre), coupure au KO, 1366 × 768 : 0 échec (09/11 au soir, après la critique). **Encre mesurée** (part des pixels de
  traits) : rue du banc 1,4 %, champ et forêt du banc 0,6 à 0,8 %, vraie forêt de Konoha 0,6 à 0,7 % de jour comme de
  nuit, village de Konoha vu d'en haut 0,1 % de jour et 0,4 % de nuit, salle souterraine 0,4 % : **sous la cible de 2 à 6 %,
  par choix** (seuls les volumes portent l'encre ; les 2,2 % d'avant en forêt étaient des points isolés sur les feuilles).
  Fourmillement après un pas de 0,03 bloc : 1 à 17 % selon la vue, mesure peu fiable (un pas déplace de plus de 2 px les
  traits proches, les bêtes bougent) : la marche reste à juger en jeu. **Coût mesuré** (même vue de forêt, 1080p, fenêtre
  en arrière-plan, alterné deux fois) : **+1,5 à +2,5 ms par image** selon le passage (5,2 → 6,7 ms ; 5,3 → 7,7 ms), pour
  17 lectures par pixel.
- Serveur : `ByakuganReglesTest` (clans, yeux, coût, bornes, blocages, reprise de `/sense`). **Non joué sur le vrai Purpur**
  du dev : réponse du canal, débit réel du chakra, coupure au KO par `EtatChangedEvent`, signes vus par un second compte,
  reprise de `/sense dojutsu` à côté du jar ShinobiSense déployé.
- **Non vérifié** : EntityCulling et Sodium (le pack du launcher : Sodium compile les chunks à sa façon, la profondeur
  gardée, les feuilles pleines et les plantes cachées restent à voir avec lui) ; le portable iGPU ; le monde Konoha du serveur (le banc tourne sur des
  décors à nous et sur une copie locale de Konoha).

### 12.3 Recette en jeu

1. Un Hyūga : O, fondu doux, monde pâle et froid cerné de traits blancs fins, rappel « Vision du Byakugan [O] » ; O encore : retour en
   0,27 s. Un Uchiha : O ne fait rien, rien au tchat.
2. Un autre compte à 10, 30 et 45 blocs : silhouette cyan, réseau qui pulse ; derrière un mur et dans une maison : liseré
   cyan pâle ; à 55 blocs : rien. Aucun nom, aucun pourcentage nulle part.
3. Konoha de jour, la forêt, de nuit et dans une grotte : lisible, la nuit garde sa nuit, rien ne fourmille en marchant ;
   en forêt, chaque houppier est une masse pleine cernée bloc par bloc, sans dentelle ; l'herbe et les fleurs ont disparu ;
   à la fermeture, feuilles découpées (si l'option l'est) et herbe reviennent, et « Feuilles découpées » n'a pas bougé
   dans Options › Graphismes, même après avoir quitté le jeu en pleine vision.
4. Rester une minute : chakra en baisse d'environ 6 % ; à sec : la vision se ferme seule.
5. Passer KO pendant la vision : coupure nette ; se relever : O de nouveau possible.
6. Tenir Y (concentration) puis O : le Byakugan prend l'effet, la concentration revient quand on le ferme.
7. L'autre compte, à moins de 12 blocs du porteur : veines aux tempes ; plus loin : rien.
8. `/sense dojutsu` d'un Hyūga (et `/sense byakugan` du staff) : même bascule que O, plus d'ancienne lecture du chakra.
9. FPS relevés sans et avec, sur le portable (`REBORN_FPS_DEBUG=hud` n'en tient pas compte : comparer à la main).
---

## 13. Marche sur les murs (lot 5, étapes C0, C1a et C1b)

> **Ouverte aux joueurs par l'étape C1b** : livraison `reborn-hud` 0.4.210 (la 0.4.209 n'a jamais été publiée), ShinobiAbilities
> et ShinobiCore, qui partent **ensemble** (§13.6). Elle ne sert qu'aux personnages qui ont débloqué `MARCHE_MUR` : le jour du
> déploiement, personne. **20/12** : marche fluide, bond depuis le mur (Espace), raccroche en vol, descente tête la première
> et regard derrière soi (« murs : à rendre fluides ; Espace fait bondir depuis le mur au lieu de tomber »).
> Étapes d'avant : essai C0 publié et validé en jeu le 24/11 (0.4.207) ; C1a, caméra de paroi et passage de mur en mur,
> publiée le 26/11 (0.4.208) et **validée en jeu le 27/11** (« le test mur marche bien c'est bon on continue »).
> Demande du 08/11 : « la hitbox doit suivre le joueur sur le mur, il doit bien voir, et ça doit vraiment bien marcher ».
> Étude et cadrage (hors dépôt) : `Maquettes/gameplan/17_lot5_mobilite/_etude_murs_saut_v2.md`, `CADRAGE.md` §5.3.
> Protocole, réglages et commande : [`../technique/PLUGINS_REFERENCE.md`](../technique/PLUGINS_REFERENCE.md) §5.1 ter ; mod :
> [`../technique/MOD_HUD.md`](../technique/MOD_HUD.md) §1 septies. Décisions : [`../pilotage/DECISIONS.md`](../pilotage/DECISIONS.md)
> (24/11, 25/11 et 27/11).

### 13.1 Pour le joueur

- **Qui y a droit** : un personnage qui a débloqué « Marche sur les murs » (`MARCHE_MUR`), par un **parcours d'entraînement**
  qui la récompense ou par le staff (`/sa unlock <perso> marche_mur`, permission `shinobiabilities.admin`). Aucune voie
  n'est exigée. Il faut aussi savoir lancer la **course de chakra** (débloquée, ou Voie du Flux). Les personnages débloqués
  autrefois par `/sa unlock <perso> all` n'ont pas `MARCHE_MUR` : il faut la leur donner.
- **S'accrocher** : en course de chakra (X), pousser contre un mur plein. **La bascule part dès la poussée** (20/12) : un
  seul tick de poussée en course de chakra, trois sinon ; le corps bascule en 0,3 s : **pieds sur la paroi, corps à 90°,
  tête vers l'air**. Le serveur confirme ensuite ; un refus, ou aucune confirmation en 1 s, fait retomber. Sans la course,
  pousser contre un mur ne fait rien de plus qu'avant.
- **Ensuite, la course ne sert plus** : au mur on s'arrête, on marche ou on court librement. L'élan de la course de chakra est
  gardé à l'accroche, jusqu'au premier arrêt.
- **Marcher** : Z Q S D comme au sol, dans le repère de la paroi. Avant = la visée de la caméra projetée sur le mur.
  3,2 blocs/s, 5,6 avec la touche de sprint. Un personnage **chargé** (sacoche 100-115 %) n'a que la vitesse de marche. La
  vitesse suit une **rampe** (20/12) : environ 0,25 s pour partir, 0,15 s pour s'arrêter ; un bord ou un obstacle l'arrêtent
  net (on s'arrête pile au bord du mur et sous un obstacle). Au sortir d'un coin, la marche reprend à pleine allure.
- **Tête la première, regard derrière soi** (20/12) : en marche, le corps suit le sens de marche, vers le bas compris : on
  **descend tête la première**. À l'arrêt, il suit le regard dès que l'écart dépasse 50°, comme au sol (même règle chez les
  autres joueurs, d'après le regard que le serveur leur transmet). On peut regarder derrière soi et faire le tour complet de
  la caméra autour du mur ; pour soi, la tête suit la visée de la caméra, sans retournement en regardant droit vers le haut
  ou le bas du mur.
- **Passer de mur en mur** : on pousse 2 ticks contre une limite, dans la direction voulue ; la limite choisit le passage.
  Le cap est gardé : aller à droite reste aller à droite, monter reste monter.

  | Passage | Quand | Ce qu'on voit | Durée |
  |---|---|---|---|
  | **Coin rentrant** | un mur perpendiculaire barre la marche | le corps passe sur ce mur | 4 ticks |
  | **Coin sortant** | le mur s'arrête, l'autre face du bloc d'angle est pleine | le corps tourne l'angle sur un arc de 1,2 | 10 ticks à la marche, 7 en course |
  | **Sommet** | la montée bute sur la fin du mur, un corps debout tient sur le toit | on monte de 0,6 puis on avance de 1,2 : debout, face au toit, 0,3 derrière l'arête | 6 ticks |
  | **Pied** | le sol est à moins d'un bloc sous le corps en descendant | on se pose au sol à 0,9 du mur, dos au mur | 4 à 6 ticks |

  Le serveur valide chaque coin. Un coin refusé **ne fait pas tomber** : on reste au bord, au mur, et il faut repousser.
  Sans réponse en une seconde, ou touche relâchée avant le départ, le coin est abandonné. Sous un auvent, le sommet n'est
  pas tenté : on reste au bord.
- **Caméra** : **la paroi devient le sol**. Le haut de l'écran suit la normale du mur (roulis compris) ; la souris tourne et
  incline la vue comme au sol. Entrée, sortie et coins tournent la vue en douceur, à **250° par seconde** au plus (20/12 ;
  100 avant) : un quart de tour dure environ 0,5 s (0,48 mesuré). En quittant le mur, la vue garde la visée et redresse
  le roulis. Distance, épaule et hauteur sont celles de la caméra d'épaule du joueur. La 1re personne
  passe en épaule le temps du mur, puis revient. Réglage « Caméra sur les murs » (Paramètres › Interface › Caméra) : « Suit la
  paroi » (défaut) ou « Droite » (vue d'aplomb, touches fixes : Z monte, S descend, Q et D à gauche et à droite de l'écran).
- **Ce qu'on voit et entend** (tout le monde, sans réseau) : à chaque pas, un petit **cercle bleu** sous le pied, posé sur la
  paroi, qui s'efface en 0,6 s, et le **son de pas du bloc du mur**. À l'accroche, le même son, plus fort. Sous 5 % de chakra,
  son propre cercle passe au **vermillon** ; les autres marcheurs restent bleus. Cercles jusqu'à 56 blocs de la caméra, sons
  jusqu'à 16. À l'arrêt, une pose d'attente, genoux un peu fléchis (provisoire).
- **HUD** : avec le bond ouvert (20/12), deux rappels de touches, « Quitter le mur [X] » et « Sauter, tenir : bondir [Espace] » (22/12, 0.4.213) ; sans bond
  (serveur qui n'envoie pas `vb`), une seule ligne, « Quitter le mur [Espace] ». « Arrêter la course » s'y cache : au mur, X
  lâche la paroi. Le filet de chakra baisse sans ouvrir le bloc des vitals. La **concentration** se ferme et reste refusée
  au mur.
- **Boîte de collision** : couchée avec le corps (1,75 × 0,6 × 0,6) chez tous les joueurs qui ont le mod, un cube de 0,6
  pendant un virage. Le serveur tient un cube de 0,6 au milieu du corps. La tête suit le regard (80° de côté, 75° en
  hauteur) ; nom et bulle restent à la tête, même quand le corps n'est pas dessiné.

### 13.2 Chakra

| Au mur | Part de la réserve par seconde | Depuis une réserve pleine |
|---|---|---|
| Immobile (moins de 0,6 bloc/s) | 0,03 % | environ 55 min |
| Marche | 0,1 % | environ 16 min 40 |
| Course | 0,2 % | environ 8 min 20 |

- **Un seul coût** : au mur, le débit de la course de chakra est suspendu. Il reprend au sol si elle est toujours active.
- **L'accroche se paie** : un quart de seconde au tarif de la course (0,05 % de la réserve), d'avance. Lâcher et se raccrocher
  sans cesse ne rend pas le mur gratuit.
- **Chakra vide = on tombe, sans KO.** Le mur ne débite jamais la réserve jusqu'à zéro (une réserve à zéro met KO). Le
  serveur lâche, affiche « Plus de chakra. » et arrête la course. Le droit au mur revient à **1 % de la réserve**. Le chakra
  ne remonte pas tout seul : la méditation le rend.
- **Pas de faim en plus** : le chakra du mur ne creuse pas la satiété. Sans cette règle, une course au mur vidait la jauge en
  deux minutes environ avec la plus petite réserve.

### 13.3 Sorties

- **Voulues** : la touche de course de chakra (X), **Quitter le mur** sans élan ; le sommet (on continue sur le toit avec
  l'élan du dernier pas) et le pied du mur. Espace quitte le mur seulement si le serveur n'ouvre pas le bond (pas de `vb`
  dans le permis : plugin d'avant le 20/12, ou `bond-vitesse: 0`).
- **Sauter** (Espace **bref**, 22/12) : un petit saut sur la paroi (1,1 bloc, 0,6 s), la marche continue dessous ; de quoi
  esquiver un coup. On retombe sur le mur. Gratuit.
- **Mur à mur** (Espace **tenue** 0,2 s, 22/12) : le petit saut devient un bond **réglé pour finir collé au mur d'en face**.
  Les touches choisissent où : Z et une direction décalent l'arrivée de 3 blocs (5 en course), sans touche on arrive en face,
  un peu plus haut ; regarder franchement un mur le choisit. Un cercle bleu marque le point d'arrivée. Sans mur à 9 blocs,
  c'est le bond libre ci-dessous. À l'arrivée : bascule en 0,15 s, élan gardé, et **un simple appui repart** (même pressé un
  peu trop tôt, en vol) ; garder Espace enchaîne tout seul. Chaque bond de la série va 5 % plus vite (20 % au plus).
  **Caméra** : elle reste droite toute la série, avant = là où l'on regarde ; elle se recouche sur la paroi 1,5 s après le
  dernier bond.
- **Bond libre** (20/12) : le corps part **vers la direction regardée**, à **16 blocs/s**, avec toujours au moins 35 %
  de la direction vers l'extérieur du mur et une hauteur bornée. En vol : gravité et frottement du saut chargé, **aucune
  poussée des touches**. Le vol s'arrête au sol, dans l'eau, sur un coup reçu, sous une autre force ou après 2 s (40 ticks).
  Chaque bond coûte 0,3 % de la réserve ; un nouvel Espace est ignoré pendant la recharge d'une seconde (20 ticks) et l'on
  reste au mur. Le serveur juge le bond (au mur depuis 2 ticks, état valide, direction vers l'air, recharge, chakra) ; un
  refus arrête le vol, on tombe.
- **Raccroche** : si le corps heurte un mur plein pendant le bond, il s'y **raccroche aussitôt**, sans poussée ni course
  exigée (d'une ruelle, on rebondit de mur en mur). Pendant le bond (2 s au plus, fermé au sol), le double saut, le saut
  mural, l'escalade et le pilotage en l'air restent coupés. Un bond vers le vide finit en chute ordinaire.
- **Par le serveur**, raison en rouge dans la barre d'action : chakra vide, plus de mur plein derrière soi, état qui refuse
  la mobilité (étourdi, douleur, ATA, porteur, menotté, surchargé, faim à 0 %, mode staff…), capacité retirée ou
  désactivée, déplacement trop rapide. Si la même cause arrête aussi la course, seule la raison du mur s'affiche.
- **Combat au mur** (22/12) : on y frappe (M1, combo, arme) et on y **garde** (immobile, sans tomber). Un M1 reçu **ne fait
  plus tomber** et ne pousse plus ; le **coup final** du combo, une parade réussie ou une garde brisée étourdissent, et là on
  tombe (le coup final éjecte hors de la paroi). Le mod aide un peu la visée quand un corps couché est à portée et presque
  dans le viseur (30°). `coup-fait-tomber: true` rend l'ancienne règle. Tout dégât coupe déjà la course de chakra pour 30 s (5 s avec un style de combat pris, 24/12) : après un coup
  reçu en course, pas de retour au mur avant ce délai.
- **Sans message du mur** : KO, mort, téléportation, changement de monde, de personnage ou de mode de jeu.
- **Trop vite** : trois mesures de suite au-delà de la vitesse permise (marge de 30 %) font lâcher, refusent l'accroche
  pendant 5 s et laissent une ligne au journal du staff (`MUR_TROP_VITE`). C'est un garde-fou contre un client modifié : un
  joueur normal ne doit jamais le voir.
- Un refus **à l'accroche** s'affiche aussi en rouge. Perdre le droit au mur au sol n'affiche rien.
- La chute qui suit un lâcher est une chute ordinaire, comptée depuis l'endroit du lâcher.

### 13.4 Réglages

`ShinobiAbilities/config.yml`, `mobility.marche-mur` (défauts identiques dans le code, relus après `/sa reload`) :

| Clé | Défaut | Rôle |
|---|---|---|
| `enabled` | `true` | Interrupteur général (le permis forcé du staff reste possible) |
| `course-exigee` | `true` | Course de chakra active pour s'accrocher, pas pour rester au mur |
| `vitesse-marche` / `vitesse-course` | `3.2` / `5.6` | Blocs par seconde, envoyées au mod ; bornées de 0,5 à 20, la course jamais sous la marche |
| `chakra-pourcent-par-seconde.immobile` / `marche` / `course` | `0.03` / `0.1` / `0.2` | Part de la réserve par seconde, en % |
| `coup-fait-tomber` | `false` | `true` : tout coup reçu fait tomber (22/12 ; remplace `lache-au-coup`, qui n'est plus lu) |
| `tolerance-vitesse` | `1.3` | Marge du contrôle de vitesse (au moins 1) |
| `bond-vitesse` | `16.0` | Vitesse du bond depuis le mur, blocs par seconde, envoyée au mod ; `0` ferme le bond (Espace quitte alors le mur), sinon bornée de 4 à 40 (20/12) |
| `bond-chakra-pourcent` | `0.3` | Part de la réserve payée par bond, en % (le permis forcé du staff ne paie pas) |
| `bond-recharge-ticks` | `20` | Ticks entre deux bonds, envoyés au mod |
| `bond-enchaine-ticks` | `3` | Mur à mur : ticks entre une raccroche et le bond suivant, envoyés au mod (22/12) |

Dans le code, pas dans la config : la reprise à 1 % de la réserve (partagée avec la marche sur l'eau), le seuil d'immobilité,
les trois dépassements et la pause de 5 s ; pour le bond, la fenêtre de 40 ticks, les 2 ticks au mur exigés et la part de 0,2
au moins vers l'air.

### 13.5 Ce qui est vérifié, ce qui ne l'est pas

**22/12 (0.4.213)** : petit saut, mur à mur, garde et aide au M1 passés au banc solo, serveur simulé (`REBORN_MUR_SPIKE=1`, 231
contrôles sans échec ; `parcours` aussi à l'échelle 0,9). **Pas encore vérifié** : avec le vrai serveur, sa latence, et deux
comptes (dégâts des M1 au mur, éjection par le coup final). Connu : pas de guidage vers un mur dans le même plan de l'autre
côté d'un vide (bond libre) ; le banc n'est fiable qu'à une cadence normale (à 15 i/s, 8 contrôles de délai échouent).

- **En jeu, sur le vrai serveur** : C0 (24/11) et C1a (27/11), sous `/murtest on`. Rien de C1b.
- **Banc `REBORN_MUR_SPIKE=1`** (08/12, monde solo, serveur **simulé** au format du canal) : deux passes de suite à « FIN (0
  échec(s)) », 171 contrôles. En plus de C0 et C1a : aucune accroche tentée sans la course, accroche avec ; vitesses du
  permis ; cercles et sons de pas, vermillon, pas d'un autre marcheur et leur portée ; accroche depuis un tapis ; rappel de
  touche ; concentration refusée ; ancre de tête ; pose d'attente ; ligne de tchat réservée au staff.
- **Banc du 20/12** (même banc, deux passes de suite à « FIN (0 échec(s)) », 207 contrôles) : bascule partie avec la demande,
  lâcher sans confirmation en 1 s, confirmation tardive ignorée ; rampe (0,64 bloc/s au 1er tick, 3,2 au 6e, arrêt en moins
  de 4 ticks) ; élan de course gardé ; descente tête la première ; tour complet de la caméra à l'arrêt (au plus 12° par
  tick, haut sur la paroi) ; regard derrière soi ; bond (format, direction), raccroche au mur d'en face en 6 ticks de vol,
  touches sans effet en vol ; bond vers le vide ; bond refusé ; Espace pendant la recharge (on reste au mur) ; bond parti
  après un lâcher du serveur (refusé, le vol s'arrête) ; X quitte sans bond ; quart de tour de roulis en 0,47 à 0,49 s.
- **Tests des plugins** : `MurReglesTest` (64 : permis, réglages et config livrée, débit, réserve jamais vidée, budget de
  vitesse, coins, bond, portée de la raccroche) et `SatieteChakraTest` (3 : une minute de course au mur ne coûte pas de
  satiété, une technique si).
- **Pas testé** :
  - C1b sur un **vrai serveur** : plugin et mod n'ont jamais tourné ensemble. Le débit réel, la chute sans KO, les raisons
    dans la barre d'action, la satiété et le contrôle de vitesse ne sont vus qu'à la lecture et dans les tests ;
  - **deux comptes** : l'autre marcheur du banc est un mannequin. Ni les pas d'un voisin ni le coup reçu n'ont été joués ;
  - les **sons** : le banc les compte, personne ne les a écoutés. Les volumes sont à régler à l'oreille ;
  - les vitals au mur, et la fermeture d'une concentration déjà ouverte au moment de l'accroche ;
  - le bond et la raccroche avec de la latence réelle (un « Pas de mur plein derrière toi » au contact reste possible : à
    lire dans `/murtest bilan`), et l'accroche sans attente face à un refus du serveur (on bascule puis on retombe).
- **Limites connues** :
  - plafonds absents ; murs à face pleine seulement (ni dalle, ni barrière) ;
  - encore un peu saccadé (20/12) : arrêt d'au moins 2 ticks au bord d'un coin, plus l'aller-retour réseau (pas de demande
    anticipée) ; la caméra reste un peu en retard sur le corps (0,48 s contre 0,3 s pour la bascule), et pendant ce temps
    les touches suivent le repère visé ; la cadence de l'animation de marche ne suit pas la vitesse ;
  - bond entre deux murs parallèles : grand roulis de la vue en deux temps (redressement en vol, puis recouchage sur l'autre
    mur), lisse mais déroutant ; le réglage « Droite » l'évite. Dans les coins sortants, la caméra passe très près du corps ;
  - les autres joueurs voient le corps tourner un peu **avant** que le marcheur bouge ; un coin annulé après l'accord leur
    montre un aller-retour du corps ;
  - coins enchaînés avec beaucoup de latence : le serveur peut juger depuis une position en retard et refuser ; on reste au
    bord, il faut repousser ;
  - dans le creux d'un coin rentrant, la caméra est collée au corps le temps du virage ; au pied du mur en visant le haut,
    elle bute sur le sol jusqu'au premier bloc de montée ; au pied, la vue reste penchée environ une seconde ;
  - le cercle vermillon se lit mal sur un mur rouge ou en brique ;
  - un marcheur invisible (potion) laisse quand même des cercles et des sons de pas ;
  - une technique qui retire des PV sans passer par un dégât d'entité ne fait pas tomber ;
  - un client modifié qui se raccroche toutes les 4 ticks échappe à la mesure de vitesse, mais il paie son chakra ;
  - l'ombre au sol n'est pas retirée ; les modpacks qui cachent les entités d'après leur boîte (EntityCulling) n'ont pas été
    vus avec un corps couché.

### 13.6 Déploiement

- **ShinobiCore, ShinobiAbilities et `reborn-hud` 0.4.210 partent ensemble.** Les deux plugins dans le même redémarrage du
  serveur (par le propriétaire) : le nouveau ShinobiAbilities sur l'ancien ShinobiCore plante à la première accroche
  (`NoSuchMethodError`, `ChakraPool.consumeEntretien`).
- Un mod 0.4.208 face aux nouveaux plugins ignore la course exigée et les vitesses : il demande l'accroche sans courir (refus
  en rouge) et un personnage chargé y court trop vite, donc tombe. Un mod 0.4.210 face à l'ancien plugin ne connaît que
  `/murtest on`, sans bond (pas de `vb` : Espace quitte le mur).
- **Le `config.yml` du serveur n'est pas remplacé au déploiement.** Si le bloc `mobility.marche-mur` y manque, les défauts du
  code s'appliquent : la marche sur les murs est donc ouverte aux personnages débloqués dès le redémarrage. Pour changer une
  valeur ou la fermer (`enabled: false`), ajouter le bloc à la main sous `mobility:`, puis `/sa reload`.

### 13.7 Recette en jeu (C1b)

> **Diagnostic `/murdiag`** (22/12, `reborn-hud` 0.4.211, commande du mod, sans le serveur) : allumé, il écrit au tchat et
> au journal du jeu, à chaque changement, ce qui empêche l'accroche — autorisation non reçue, course absente, pas de
> contact, état du joueur, direction, canal fermé, paroi pas plate ou pas pleine sur la hauteur du corps couché, pas de place
> devant —, puis « Demande d'accroche envoyée ». Né du test du 22/12 : avec `/murtest on`, aucune demande ne partait, sans un
> mot (bilan du serveur : 0 accroche reçue).
>
> **Cause trouvée par `/murdiag`, corrigée en 0.4.212 (22/12)** : le mod voulait le corps à 0,3 bloc pile de la paroi (± 0,02),
> la demi-largeur d'un joueur à l'échelle 1. ShinobiCore donne à chaque personnage une échelle de taille : à toute autre
> échelle, l'accroche n'était jamais tentée. Le mod lit maintenant la demi-largeur réelle du corps (accroche et sortie).
> Banc `REBORN_MUR_ECHELLE=0.9` sans le correctif : aucune accroche ; avec : comme à l'échelle 1.

1. Personnage **sans** la capacité : en course de chakra contre un mur, rien ne se passe.
2. `/sa unlock <perso> marche_mur` (et `naruto_run` si la course n'est pas débloquée). Hors `/modestaff`, en survie, sans
   `/murtest`.
3. Pousser contre un mur **sans** courir : rien. Lancer la course (X), pousser : la bascule part **tout de suite**, sans
   à-coup, l'élan de la course gardé ; un son de pas, un cercle bleu.
4. S'arrêter, marcher, courir au mur : on y reste ; départ et arrêt en douceur (rampe), arrêt net au bord. Un cercle et un son
   à chaque pas. En bas à droite : « Quitter le mur [X] » et « Sauter, tenir : bondir [Espace] » ; « Arrêter la course » n'y est plus.
5. Descendre : on descend **tête la première**. À l'arrêt, tourner la caméra derrière soi : le corps suit au-delà de 50°, la
   tête ne se retourne pas en visant droit vers le haut ou le bas. Un quart de tour de vue aux coins dure environ 0,5 s.
6. **Saut et mur à mur** : Espace bref, petit saut, on retombe sur le mur. Dans une ruelle de 3 à 8 blocs, Espace tenue : on
   arrive collé au mur d'en face ; taper Espace à chaque arrivée, puis la garder tenue : la série continue. Bond vers le vide : chute ordinaire. Chakra en baisse
   d'environ 0,3 % par bond. Au sommet en marchant : on continue sur le toit sans s'arrêter.
7. Une minute de course au mur : chakra en baisse d'environ 12 %, bloc des vitals fermé, satiété presque inchangée.
8. Chakra presque vide : cercles vermillon sous 5 %. À sec : on tombe, « Plus de chakra. » en rouge, **pas de KO**. Nouvelle
   accroche impossible avant 1 % de la réserve (méditer).
9. Ruelle, angle de maison, pilier de 1 × 1, toit, retour au sol : on passe sans tomber. Aucun « Trop vite. ».
10. X : on lâche sans élan. Y (concentration) au mur : refusé.
11. Sacoche entre 100 et 115 % : au mur, la touche de sprint ne va pas plus vite que la marche.
12. **Deux comptes** : l'autre voit le corps couché et tourner aux angles, descendre tête la première, les bonds et les
    raccroches, les cercles bleus, et entend les pas de près. Il frappe le marcheur : trois M1 sans tomber, le coup
    final l'éjecte. Le marcheur garde (C) au mur, puis rend les coups.
13. **À l'oreille** : volume des pas en marche, en course et à l'accroche, sur pierre, bois et laine.
14. Marche sur l'eau jusqu'au chakra vide (§10) : on tombe à l'eau, pas de KO.
15. `/murtest bilan` après une série de bonds : « Bonds depuis le mur acceptés » monte, « refusés » reste à 0.

### 13.8 Diagnostic du staff (`/murtest`) et essais C0

`/murtest on` reste le **permis forcé** du staff, pour soi : sans déblocage, sans chakra, sans course, sans tomber au coup reçu.
Le contrôle de vitesse s'applique. Lui seul affiche au tchat la ligne de fin de marche. `/murtest off` rend aussitôt le droit
normal si le personnage l'a. `/murtest bilan` garde ses compteurs, plus trois : fenêtres au-delà du budget de vitesse, lâchers
pour vitesse, lâchers pour coup reçu ; et, depuis le 20/12, deux : bonds depuis le mur acceptés, refusés. Sous le permis forcé,
le bond ne paie pas de chakra.

Les 8 essais de l'étude §5 (C0, l'approche a été retenue le 24/11) restent la grille de lecture du bilan :

| N° | Essai | Réussi si |
|---|---|---|
| 1 | 60 s immobile puis 60 s de marche, sans filet | 0 expulsion, 0 paquet refusé, 0 correction |
| 2 | Le même avec 150 à 250 ms de latence | pas d'expulsion, corrections rares |
| 3 | Bords, pied du mur, obstacle au-dessus | arrêt net, aucun passage à travers un bloc |
| 4 | Second compte, F3 + B | la boîte blanche recouvre le corps couché |
| 5 | 30 clics par zone (crâne, torse, pieds) | au moins 27 comptés sur 30, aucun à 0,5 bloc à côté |
| 6 | Une flèche et trois techniques sur le marcheur | elles touchent le corps là où on le voit |
| 7 | Six cadrages (accroche, monter, descendre, de côté, le long, dos au mur) | on voit où l'on va |
| 8 | Nom et bulle, KO sur le mur, FPS | nom au-dessus de la tête, KO propre, pas de chute de FPS |

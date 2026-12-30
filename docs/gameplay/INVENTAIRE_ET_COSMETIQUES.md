# Inventaire (sacoche), ramassage, cosmétiques, arme et armure

> **Fiche système, à jour au 2026-10-13** (lot « inventaire et ramassage », codé, **non publié** : ShinobiCore,
> ShinobiAbilities, ShinobiCombat, `reborn-hud`). Elle décrit **ce qui est codé**. Décisions : GAMEPLAN §2-3 et
> [`../pilotage/DECISIONS.md`](../pilotage/DECISIONS.md) (13/10). Maquettes validées (hors dépôt) :
> `Maquettes/gameplan/02_inventaire/` (01 sacoche, 02 surpoids, 03 notifications, 04 ramassage).
> Ajouts du 29/12, sur le dev depuis le 30/12 : l'**armure** (§3 bis), les armes, masques, cape et colliers de la livraison,
> les **placements par défaut** réglés par le staff (§10 quater).
>
> Code : `ShinobiCore/…/inventory/` (serveur), `mod-hud/…/menu/inventory/` (sacoche), `mod-hud/…/sol/`
> (ramassage, lueur de rareté), `mod-hud/…/notif/` (notifications, indicateur de surcharge), `mod-hud/…/cosmetic/` (rendu porté).
> Canaux, messages, config et journaux : [`../technique/PLUGINS_REFERENCE.md`](../technique/PLUGINS_REFERENCE.md).

---

## 1. Le principe en une phrase

**Ce que porte le personnage est à lui, se voit, pèse, et se ramasse à la main** : une sacoche liée au personnage
(barre 1-9 + sac à paliers), une arme à l'étui visible à la ceinture, un poids qui ralentit au lieu d'interdire, et
des objets au sol qu'on vise et qu'on prend (plus de ramassage automatique).

---

## 2. La sacoche (touche E)

| Élément | Ce qui est codé |
|---|---|
| **Barre 1-9** | La vraie barre d'action du joueur (« sur soi »), affichée comme une obi |
| **Sac** | Espace en plus débloqué par le sac porté (emplacement Sac, onglet Équipement) |
| **Capacité de base** | 9 cases, **12 kg** (choix Reborn, pas les 12 + 6 cases / 20 kg de RedLine) |
| **Persistance** | Par personnage : `plugins/ShinobiCore/rpbags/<uuid du perso>.yml` |
| **Cases cachées 9-35** | Minecraft a 27 cases que la sacoche n'affiche pas : tout ce qui y tombe (give, plugin) est **rangé** dans la barre, puis le sac, sinon posé au sol, à chaque seconde et à chaque changement de personnage. Les dons des plugins passent par `InventoryService.give` (barre → sac → sol) |

### Sacs à paliers (`BagTier`, inchangés)

| Sac | Objet | Cases en plus | Poids max en plus | Total |
|---|---|---|---|---|
| Aucun (« à la ceinture ») | — | +0 | +0 | 9 cases, 12 kg |
| Sacoche | `sac_sacoche` | +9 | +8 kg | 18 cases, 20 kg |
| Bandoulière | `sac_bandouliere` | +18 | +16 kg | 27 cases, 28 kg |
| Sac ninja | `sac_dos` | +27 | +28 kg | 36 cases, 40 kg |
| Sac lourd | `sac_lourd` | +36 | +45 kg | 45 cases, 57 kg |

### Ce qu'on fait dans la sacoche

| Geste | Effet |
|---|---|
| Clic | prendre / poser (fusion des piles, échange) |
| Clic droit | panneau d'actions : utiliser, équiper, **à l'étui**, **enfiler l'armure**, **porter** (masque, cape, collier), jeter, détruire |
| **Glisser hors de la fenêtre** | lâcher au sol (le clic hors des cases avec un objet en main jette aussi) |
| Onglet Équipement | **Sac**, **Tête** (rappel), **Arme** (étui), **Armure** (§3 bis) |
| Onglet Cosmétique | les 10 emplacements de cosmétiques portés |

**Lecture seule** : en **KO**, **porté**, **étourdi** (combat : coup final, garde brisée, parade subie) ou pendant la
**scène de mort**, la sacoche s'ouvre mais rien ne bouge (« Lecture seule — KO » sous le nom) ; le serveur refuse
toute action, la touche « jeter » (Q) aussi. L'équipement reste en place.

---

## 3. Tête et Arme (onglet Équipement)

- **Tête** : **pas de nouvel emplacement**. La plaque « Tête » de l'onglet Équipement rappelle ce que portent les
  emplacements Chapeau / Masque / Bandeau de l'onglet Cosmétique (masque d'abord, puis chapeau, puis bandeau) ; un
  clic ouvre l'onglet Cosmétique.
- **Arme = l'étui** :
  - on y range une arme (clic ou glisser sur la plaque, ou « À l'étui » dans le panneau) ; seules les armes entrent
    (ids `inventaire.arme.ids` — katana, ninjato, tantō, kendo, gunbai… —, motifs `inventaire.arme.en-plus` pour les
    armes livrées le 29/12 — `kusanagi_*`, `raijin*`, `eventail_*`… — et épées, haches, trident, masse) ;
  - l'arme à l'étui **se voit à la ceinture**, hanche gauche, pour tous les joueurs (diffusée comme l'emplacement
    `ARME` de `reborn:cosmetics`, ancrée au bassin, repositionnable comme un cosmétique) ;
  - **dégainer / rengainer : touche Z** (rebindable) ou le panneau : l'arme passe dans la case tenue (ou la première
    case libre de la barre, qui devient la case tenue) ; Z à nouveau la remet à l'étui (une arme simplement tenue en
    main peut aussi être rengainée). « Mains pleines » si la barre est pleine ;
  - **techniques d'arme** : l'API `InventoryService.weapon(p)` rend l'arme (étui, dégainée, ou tenue en main). Le
    **Kenjutsu** l'exige (`jutsu.kenjutsu-exige-arme` de ShinobiAbilities, vrai par défaut).

## 3 bis. L'armure (sur le dev depuis le 30/12)

**Une armure = un seul objet**, quelle que soit la place qu'elle prend sur le corps. Elle a son emplacement (`ARMURE`),
sous le sac dans l'onglet Équipement, et se voit sur le personnage pour tout le monde.

| Geste | Effet |
|---|---|
| **Clic droit, armure en main** | l'enfiler ; si on en porte une, les deux s'échangent (une demi-seconde entre deux) |
| Glisser une armure sur la plaque, ou « Enfiler l'armure » | pareil, depuis le sac ou la barre |
| Clic droit sur la plaque › « Retirer » | elle revient dans la barre, sinon le sac |
| Glisser l'armure portée vers une case | elle va dans cette case (échange si une armure s'y trouve ; case déjà prise : ailleurs dans la barre ou le sac) |
| Glisser l'armure portée hors de la fenêtre | elle tombe au sol |

- **Ce qui est une armure** : les ids de `inventaire.armure.ids` (`armure_*` : clans, gilet et tenue). Une armure n'entre
  dans aucun autre emplacement, et rien d'autre n'entre dans celui-ci. Une porte ou un coffre visé s'ouvre d'abord
  (accroupi : on enfile).
- **Refusé** comme le reste de la sacoche en KO, porté, étourdi, gelé, scène de mort, mode staff, mode construction et pendant le choix
  d'un sort (la barre d'objets est prêtée). **Sac plein** : « Plus de
  place », elle reste portée ; l'échange, lui, marche toujours (il ne demande pas de case).
- **KO et mort** : elle reste portée, comme l'arme à l'étui. **Par personnage** : changer de personnage change d'armure. La
  **fouille** ne la montre pas (pas plus que l'étui ; elle ne couvre que la barre, le sac et la bourse).
- **Pas de repositionnement** : elle tient au corps, le rendu est le même pour tous.
- **Poids** : 5 kg pour une armure de clan, 2,5 kg pour un gilet ou une tenue (`inventaire.poids.par-id`), qu'elle soit
  portée ou rangée.
- **Son** : celui de Minecraft (métal, ou cuir pour les gilets : `inventaire.armure.sons`).
- **Aucune protection** pour l'instant : `inventaire.armure.protection-pourcent` est vide. Une valeur (0 à 80, par id ou
  motif) retire cette part aux coups et aux techniques ; la chute, la noyade, les dégâts internes et mentaux passent
  toujours.
- **Ni perte ni double** : l'armure et l'objet échangé changent de place d'un seul geste, puis la sacoche et le personnage
  sont écrits ensemble sur le disque ; une action reçue après le départ du joueur est ignorée.
- Journal : `ARMURE_ENFILEE` (avec « à la place de … »), `ARMURE_RETIREE`, `LACHE`.

---

## 4. Le poids et la surcharge

Poids d'un objet : poids propre posé par le plugin qui le crée (`reborn:rp_weight`, ex. parchemins), sinon barème par
famille de matériau (`RpWeights`). Le poids compte la barre, le sac, les cosmétiques et l'étui.

| Palier | Charge (poids / poids max) | Effet |
|---|---|---|
| Normal | ≤ 100 % | rien |
| **Chargé** | 100 – 115 % | vitesse 90 → 70 %, **plus de sprint** |
| **Surchargé** | 115 – 130 % | vitesse 70 → 35 %, **ni saut, ni dash, ni course aux murs** (mobilité ninja coupée : double saut, saut mural, escalade, onde au sol, course de chakra, Voie du Flux, dash et bonds de combat) |
| **Immobile** | > 130 % | vitesse 0 ; on peut encore lâcher, ranger, parler |

- Appliqué par **modificateurs d'attributs** (`movement_speed`, `jump_strength`), plus de potions (ni icône, ni
  particules, ni fatigue). Le bonus de vitesse du sprint est annulé côté serveur, et le mod empêche de sprinter.
- Recalcul à **chaque changement** (ramassage, don, action dans la sacoche, Q, changement de personnage) et **chaque
  seconde** (filet de sécurité).
- **Une notification au changement de palier** seulement (« Tu es surchargé — tu ralentis », « Tu peux de nouveau
  courir ») ; plus de message rouge en barre d'action.
- **Indicateur discret sous les vitals** dès « Chargé » : kanji, mot, pourcentage, jauge d'un pixel 0 → 130 % avec
  repères à 100 / 115 / 130 %. Les vitals eux-mêmes ne changent pas.
- **Jauge de la sacoche** graduée 0 → 130 % (mêmes repères), or jusqu'à la limite, laque rouge au-delà ; la valeur
  affiche « 45,2 / 38,0 kg · 119 % ».
- Seuils et vitesses : `inventaire.surcharge.*`. Les add-ons lisent le palier par `InventoryService.palier(p)`.

---

## 5. Ramasser

**Plus de ramassage automatique** : marcher sur un objet ne le ramasse plus (survie, aventure **et créatif** depuis le
15/10 ; flèches et tridents inchangés ; le spectateur ne ramasse rien). En créatif, F ramasse avec les mêmes règles,
**sans limite de poids** (pas de surcharge en créatif).

> Correctif du 15/10 (« lâcher ne marche qu'en aventure, pas en créatif ») : le créatif gardait le ramassage auto de
> Minecraft. Un objet lâché depuis la sacoche (glisser dehors, « Jeter ») tombe aux pieds du joueur avec un délai de
> ramassage de 0,5 s : il revenait aussitôt dans la barre, comme si rien n'avait été lâché ; F, elle, était coupée en
> créatif (mod et serveur). Le créatif suit maintenant les mêmes règles ; Q y donne aussi notification et journal.

1. On **vise** l'objet (rayon de la caméra, à 3 blocs au plus des yeux, non caché par un bloc).
2. Une **invite** discrète apparaît au-dessus : « [F] Ramasser Kunai ×3 », ou « … · trop lourd » / « … · plus de
   place » quand le mod le prévoit.
3. Touche **Ramasser = F** (rebindable). Elle n'est prise **que** quand un objet est visé : sinon F garde son rôle
   (techniques, tyrolienne, grappin, main gauche).
4. Le serveur vérifie tout : distance, vue, délai de ramassage, objet réservé, état (KO, porté, étourdi, scène de
   mort), cadence (4 par seconde au plus), **place** (fusion des piles comprise : barre puis sac), **poids**.

| Situation | Résultat |
|---|---|
| Place et poids ≤ 130 % | ramassé : « +3 Kunai » |
| Pile trop grosse pour la place ou le poids | **ramassée en partie** : « +2 Kunai — 1 reste au sol » |
| Plus aucune case | reste au sol : « Plus assez de place — libère une case » |
| Au-delà de 130 % même pour un seul | reste au sol : « Trop lourd — 2,4 kg de trop » |
| KO, porté, étourdi | « Impossible en KO » (…) |

On peut donc **dépasser la limite de poids jusqu'à 130 %** en ramassant (on ralentit), pas au-delà.

---

## 5 bis. Tendre (de la main à la main, 14/10)

Décision du 14/10 : **pas de fenêtre d'échange** ; on se passe les objets à la main. Codé avec la nourriture
([`NOURRITURE.md`](./NOURRITURE.md) §5, §13) :

- Objet en main, quelqu'un tout près (3 blocs) : une invite « **[R] Tendre** Ramen shōyu » au-dessus de lui (plats,
  rations, paniers) ; le menu R propose « **Tendre <objet en main>** » et « **Donner des ryo ▸** » (10 à 500, ou un
  montant tapé) — il remplace l'ancienne entrée « Échanger ».
- L'autre voit deux lignes au-dessus de sa barre : « X te tend un Ramen shōyu — chaud », « **F** prendre · **Retour**
  refuser » (10 s). F ne prend l'offre que si aucun objet au sol n'est visé (sinon F ramasse).
- À la prise, le serveur revérifie tout : distance, ligne de vue, objet toujours en main, **place et poids** (mêmes
  règles que le ramassage : jusqu'à 130 %), solde pour les ryo ; KO, sacoche en lecture seule et mode staff refusent.
- Notification chez les deux (« +1 Ramen shōyu — de Teuchi · chaud », « −1 … · tendu à Ren », « +120 ryo — de Ren ») ;
  **journal `DON`** (catégorie Objet ; Économie pour les ryo). Les noms suivent le système « rencontrer » : un inconnu
  reste « Quelqu'un ».
- **La bourse (15/10)** : le ryo porté est un objet de la sacoche (une case, sans poids, montant en or sur la case,
  ligne « Sur toi : 1 240 ryo » sous la barre) ; « Donner des ryo » et l'échoppe paient avec elle ; la glisser hors de la
  fenêtre (ou clic droit « Poser… ») demande « Combien veux-tu poser ? » ; une bourse au sol reste 30 min et rejoint la
  bourse de qui la ramasse (F). La sacoche n'a plus **aucun kanji décoratif** (onglets, étages, emplacements, Échap :
  icônes simples). Détail : [`MONNAIE_ET_BANQUE.md`](./MONNAIE_ET_BANQUE.md) §15.

## 6. Objets au sol

- **Rareté** (cinq niveaux, §7) posée sur l'objet quand il apparaît au sol ; le mod l'affiche en **lueur** (v3 du
  15/10, après deux retours : l'ancien halo lisse avec anneau faisait « cheap », le contour façon effet Lueur « fait
  trop ») : un **petit halo pixel art plaqué au sol** sous l'objet (11×11 texels de 1/16 de bloc, ~0,7 bloc, disque en
  escalier à 3 tons), à la couleur de la rareté, alpha faible qui **respire lentement** ; à partir de Rare, **1-2
  pixels scintillent** de temps en temps (plus souvent pour Épique et Légendaire). Commun : rien ; l'objet **visé** a
  un halo un peu plus vif (crème pour un Commun). Pas de particules, pas d'anneau. Seuls les objets **en vue** ont leur
  halo (rien à travers un mur). Au plus 48 objets à 16 blocs, un quad par objet en un seul lot ; coupable dans
  **Réglages → Interface → Lueur de rareté**.
- **Disparition** : **10 min** au sol, **15 min** pour un objet lâché par un joueur KO (ou apparu tout près d'un KO /
  d'une scène de mort), **jamais** pour un rouleau (identifiant unique), un objet marqué unique ou de quête
  (`reborn:unique`, `reborn:quete`, ou id listé) — ces derniers sont aussi protégés du feu, de la lave et des
  explosions. Horloge réelle : un objet d'un tronçon déchargé expire à son rechargement. Les objets de décor posés par
  un plugin (jamais ramassables) ne sont pas touchés.

---

## 7. Rareté

| Rareté | Couleur | Rang de parchemin | Lueur au sol |
|---|---|---|---|
| Commun | gris clair `CFC8B8` | D (et E) | aucune (halo crème quand on le vise) |
| Peu commun | vert `6FBF8E` | C | petit halo |
| Rare | bleu `5E95E0` | B | petit halo + 1-2 pixels qui scintillent toutes les ~4 s |
| Épique | violet `A97BE0` | A | idem, toutes les ~3 s |
| Légendaire | **or** `E9BC5C` | S | idem, toutes les ~2 s |

**Résolution** (serveur, `RareteItems`) : clé persistante `reborn:rarete` posée sur l'objet → table
`rarete.par-id` de la config (id Nexo ou id de modèle) → rang du parchemin (modèle `reborn:parchemin_<rang>`) →
composant vanilla `rarity` → Commun. La rareté colore aussi le liseré des cases de la sacoche et le nom dans les
notifications (à partir de Peu commun).

---

## 8. Notifications (en bas à droite)

Canal générique `reborn:notif`. Une ligne de texte petit, une petite icône (l'objet, ou un sceau kanji), un voile
très léger, un filet d'or d'un pixel ; **4 lignes au plus**, la plus récente en bas, **3 s** chacune avec fondu ;
**gains identiques cumulés** sur 1,5 s (+1, +1, +1 → +3).

| Cas | Exemple |
|---|---|
| Gain | « +3 Kunai » (nombre en or ; nom teinté à partir de Peu commun) |
| Gain partiel | « +2 Kunai — 1 reste au sol » |
| Perte | « −1 Ration · lâchée » |
| Refus de place / de poids | « 袋 Plus assez de place — libère une case », « 重 Trop lourd — 2,4 kg de trop » |
| Palier | « 重 Tu es surchargé — tu ralentis », « Tu peux de nouveau courir » |
| Sac | « 袋 Sac ninja équipé — +27 cases », « Vide ton sac — avant de le retirer » |
| État | « 止 Impossible en KO » |
| Rangement | « 袋 2 objets rangés — dans ta sacoche » (cases cachées) |

Les dons des plugins (bibliothèque, test de la Feuille, soins, carte…) s'annoncent aussi par une ligne « +1 … ».

---

## 9. Journal des objets

- **Fichier tournant** `plugins/ShinobiCore/logs/inventaire-AAAA-MM-JJ.log` (catégorie `INVENTAIRE` du journal universel
  depuis le 14/10, format commun ; objets obtenus → `logs/objet-…`, équipements et objets utilisés aussi tracés) : ramassé, lâché (sacoche ou Q), donné,
  détruit, rangé (case cachée), mis à l'étui, disparu (Rare et plus) — heure, `#N° pseudo (nom RP)`, quantité,
  objet, rareté, unique, lieu.
- **Poste de garde** (type `objet`) pour les objets **Rare et plus** et les **uniques**
  (`inventaire.journal.poste-de-garde-des`).

---

## 10. Cosmétiques portés

- 10 emplacements (`CosmeticSlot`) : chapeau, bandeau, masque, boucle d'oreille, manteau (colonne gauche) ; haut,
  tenue, ceinture, bas, dos (colonne droite) ; plus l'**étui** (`ARME`) et l'**armure** (`ARMURE`), onglet Équipement.
- **Bouton « Porter »** (29/12) : le serveur connaît l'emplacement des masques, bandeaux, cape et colliers
  (`inventaire.cosmetiques.emplacement-par-id`) ; un clic droit dans le sac suffit. Le collier va dans **Haut**.
- Chaque cosmétique est un objet de personnage (échangeable, volable, perdu à la mort RP) rendu **sur le corps** avec
  son vrai modèle Nexo (`item_model`), ancré sur un os, placement réglable (« Repositionner », §10 ter) et
  **diffusé à tous** (`reborn:cosmetics`), placement compris.
- **Boucle d'oreille** : l'emplacement de l'**oreillette** de la radio (objet Nexo `oreillette`, 14/10) — portée là, elle
  donne accès à son escouade ([`RADIO.md`](./RADIO.md) §3, §12).
- Modèles 3D : n'importe quel objet porte son propre modèle par le composant `item_model` (Nexo génère le pack) ;
  les objets 3D (parchemins, cosmétiques, sacs) vivent dans le pack Nexo (`minecraft/server-config/nexo/`), jamais
  dans les assets du mod.

### 10 bis. Teinture : bandeau (18/10), armures et éventail (30/12)

« Est-ce possible de modifier la couleur du bandeau ninja ? » → oui, **libre** (aucun coût, aucune teinture à posséder ;
à revoir si l'on veut en faire un service payant ou un objet « teinture »).

- **Où** : sacoche (E) › onglet Cosmétique › **clic droit sur le bandeau porté › « Teinture »**. Le personnage reste
  debout dans le monde, caméra en orbite de face (comme « Repositionner » : glisser pour tourner autour, molette pour le
  zoom) ; le tissu change **en direct** sur soi.
- **Quel bandeau** : **le bandeau de l'utilisateur**, modélisé par lui dans Blockbench et déjà sur le serveur dev :
  objet Nexo `bandeau_ninja` (« Bandeau de Ninja », `nexo/items/reborn_cosmetiques_ninja.yml`, modèle
  `reborn:item/bandeau`, texture `texturebandeau.png` : tissu presque noir + plaque de métal). Sa **forme ne change
  pas**. (Une première version du 18/10 visait par erreur `bandeau_konoha` avec un modèle provisoire fait par script :
  retirée, voir DECISIONS.)
- **Choix** : 8 couleurs proposées — **nuit (d'origine, `#302C32`)**, bleu marine, gris, blanc, rouge, vert, violet, sable — et une
  **couleur libre** au sélecteur de la création de personnage (carré teinte / saturation, code hexadécimal à 6
  chiffres). « Origine » remet la couleur de départ, « Annuler » / Échap ne change rien, « Appliquer » / Entrée valide.
- **Ce qui change** : seul le **tissu** (bande, nœud, pans) ; la **plaque de métal** garde sa couleur. Sans teinte
  choisie, le bandeau rend **exactement comme avant** (écart ≤ 1/255 par canal).
- **Où c'est stocké** : sur l'**objet** lui-même (composant `minecraft:dyed_color`) : la couleur suit le bandeau (rangé,
  donné, volé, perdu à la mort RP), persistée avec la sacoche du personnage. Rien sur la fiche du personnage.
- **Vu des autres** : la couleur part dans la diffusion `reborn:cosmetics` (`"dye"`) ; le rendu porté
  (`CosmeticFeatureRenderer`) passe par le rendu d'objet de Minecraft, qui applique la source de teinte du modèle.
- **Serveur** : `cos:dye:<EMPLACEMENT>:<RRGGBB|origine>` sur `reborn:inventory` ; refusé si l'objet porté n'est pas
  teintable (tout id `bandeau_*`, les armures et l'éventail ci-dessous, plus `inventaire.teinture.ids`) ou en lecture seule (KO,
  porté, étourdi…) ; journal `INVENTAIRE` / `TEINTURE` (« Bandeau de Ninja (bandeau) : #302C32 → #9E2A2E »).
- **Pack Nexo** (aucune forme modifiée) :
  - `color: "#302C32"` sur `bandeau_ninja` : Nexo pose cette couleur sur l'objet (`dyed_color`) et génère la définition
    `nexo:bandeau_ninja` avec une source de teinte `minecraft:dye` (défaut = cette couleur) — vérifié dans le jar Nexo
    (`ModelGenerator` : `color` présent → `TintSource.dye(color)` ; l'`ItemUpdater` recopie la couleur de l'ancien
    objet, une teinte choisie n'est donc pas écrasée par un `/nexo reload`).
  - `models/item/bandeau.json` (le modèle Blockbench) : `"tintindex": 0` ajouté aux 60 faces des 10 éléments du tissu ;
    rien sur les 5 éléments du groupe `metal` (la plaque).
  - `textures/item/texturebandeau.png` : les pixels du tissu passés en **gris clair** (165 → 240, ombrage relatif
    gardé ; le jeu multiplie ce gris par la couleur) ; la plaque et le reste de l'atlas inchangés. L'original est gardé
    dans `texturebandeau_origine.png`.
  - Outil : `mod-hud/tools/teinture_bandeau_nexo.py` (repart toujours de l'original, affiche la valeur de `color:`).
    **Après un nouvel export Blockbench** du bandeau : déposer le nouvel original, supprimer
    `texturebandeau_origine.png`, relancer l'outil. `--retirer` remet le bandeau non teintable.
- **Autres bandeaux** : `bandeau_konoha` (`reborn_cosmetiques.yml`, sans modèle à ce jour) est teintable d'office
  (préfixe `bandeau_`) dès qu'il aura un modèle qui suit la même règle et un `color:`. Le **bandeau peint sur le skin**
  (accessoire « Bandeau frontal de Konoha » de la création de personnage) reste en couleur fixe.
- **Placement par défaut des cosmétiques de tête (corrigé le 18/10, non publié)** : le bandeau (et le masque Hannya,
  le chapeau d'Akatsuki) est modélisé pour l'emplacement tête vanilla (`display.head`). Le rendu cosmétique applique
  bien `display.head` (contexte `HEAD`), mais son défaut « tête » (sans retournement, échelle 0,75, posé au pivot du
  cou) ignorait le retournement que le jeu fait pour un casque : le bandeau tombait sur la **poitrine, à l'envers**.
  Désormais le défaut des emplacements **Chapeau, Bandeau, Masque, Boucle d'oreille** = **placement du casque vanilla**
  (`CosmeticTransform.casque()` : 180° en X et en Y, échelle 0,625, 0,25 bloc au-dessus du cou) : tout modèle réglé
  pour `display.head` tombe pile sur la tête et suit ses mouvements, sans « Repositionner ». Exception par modèle :
  l'**oreillette** radio (centrée dans son bloc) est posée sur l'**oreille droite**. Un placement enregistré par le
  joueur (« Enregistrer » dans « Repositionner ») reste prioritaire, chez lui et chez les autres (transform diffusé) ;
  les autres joueurs sans placement enregistré prennent le même défaut. Aucun changement serveur ni pack.
- Banc : `REBORN_TEINTURE_DEBUG=1` (`cosmetic/TeintureDebug` v3 : aucun placement posé, bandeau sans teinte et teint,
  masque, chapeau, oreillette ; face, profil, dos, tête tournée, sur soi et sur un mannequin ; contrôle du transform
  diffusé prioritaire ; sacoche › clic droit › Teinture après rechargement des ressources), captures dans
  `Maquettes/gameplan/bandeau_teinture/v3/` (v2 : `…/v2/`, placement posé à la main par le banc).

#### Armures et éventail (sur le dev depuis le 30/12)

« Tout ce qui concerne les variantes de couleurs, fais comme le bandeau. » Il n'y a donc plus un objet par couleur, mais **une seule
armure** par modèle, que le joueur teint : `armure_madara`, `armure_hashirama`, `armure_tobirama`, et l'éventail `eventail_temari`. Les
versions `_v1`, Kakashi et Konoha gardent leur couleur.

- **Où** : sacoche › onglet Équipement › clic droit sur l'**armure portée** ou sur l'**éventail à l'étui** › « Teinture ». L'éventail
  dégainé n'est plus à l'étui : il faut le rengainer. Le bouton n'apparaît que si le pack du joueur connaît les couleurs de l'objet.
- **L'écran** est celui du bandeau, avec les couleurs peintes par l'auteur du modèle (35 par armure, 13 pour l'éventail) : pastilles à
  deux tons, la couleur puis sa seconde couleur, nom au survol. La première est celle d'origine. La caméra cadre tout le personnage,
  l'armure de trois quarts, l'éventail de dos ; comme il est replié dans le dos, le panneau le montre aussi ouvert.
- **Couleur libre** : même sélecteur. Les plaques prennent la couleur choisie, la tunique, les liserés et les attaches gardent la leur.
  Une couleur presque noire est un peu relevée à l'écran, pour que les plaques gardent leur relief ; l'objet garde la couleur choisie.
- **Serveur** : même message, `cos:dye:ARMURE:…` et `cos:dye:ARME:…`, mêmes refus, même journal, même sauvegarde ; la couleur est sur
  l'objet et le suit partout. Ce qui se teint est **dans le code** (`ObjetsReborn.TEINTABLES`) : un `config.yml` déjà écrit n'a rien à
  changer, `inventaire.teinture.ids` sert à en ajouter.
- **Ajouter une couleur** : une ligne de plus dans `teintes` de la fiche du pack (`modeles/objets/<id>.json`) et son image ; ni le mod ni
  le serveur ne changent. Format et rendu : [`../technique/MOD_HUD.md`](../technique/MOD_HUD.md) §1 terdecies.

### 10 ter. Placer un objet porté (refait, sur le dev depuis le 30/12)

Sacoche › clic droit sur un objet porté › **Repositionner**. Le personnage reste dans le monde, le panneau est à gauche.

- **Attraper l'objet** à la souris et le glisser : il suit le curseur. Les trois flèches le poussent dans un seul sens (rouge : vers sa
  droite, vert : vers le haut, bleu : vers l'avant).
- **Trois outils** (touches 1, 2, 3) : Déplacer, Tourner (trois anneaux), Taille. Les valeurs sont en pixels, en degrés et en %,
  avec − / +, la molette, ou en cliquant dessus pour écrire (Tab passe à la suivante).
- **Accroche douce** : demi-pixel, 5°, 5 %. **Maj** la coupe.
- **Emplacements tout prêts** : dos droit, dos en travers, reins, hanche gauche, hanche droite ; pour la tête : front, côté gauche,
  côté droit, derrière la tête, à la ceinture ; pour une oreillette : l'autre oreille. **Par défaut** revient au réglage d'origine.
- **Symétrie gauche-droite**, et **Suit** : la partie du corps que l'objet accompagne (l'objet ne bouge pas quand on en change).
- **Les miens** : garder un placement sous un nom, le reprendre, le supprimer. Ceux enregistrés avant y sont toujours.
- **Voir** : Face, Dos, Gauche, Droite ; Debout, Marche, Accroupi, Course ; glisser à côté de l'objet pour tourner autour,
  molette pour le zoom.
- **Tout ce qu'on porte** est en haut du panneau : passer d'un objet à l'autre (ou cliquer dessus dans le monde) sans sortir.
- **Ctrl+Z / Ctrl+Y** annulent et rétablissent. **Entrée** enregistre tout, **Échap** annule tout et le dit en bas à droite.
- **L'armure** ne se déplace pas : l'écran le dit.
- **Staff** : « Par défaut pour tous » (deux clics) donne ce placement à tous ceux qui n'ont pas réglé cet objet eux-mêmes ;
  « Oublier » le retire. Ordre : le réglage du joueur, puis celui du serveur, puis celui du modèle, puis celui de l'emplacement.
- Les placements déjà enregistrés s'ouvrent à l'identique (même fichier, même format). Sur un ordinateur qui n'a pas ce fichier
  (autre PC, jeu réinstallé), le jeu reprend celui que le serveur garde pour le personnage : on se voit comme les autres nous voient.
- Banc : `REBORN_PLACEMENT_DEBUG` ([`../technique/MOD_HUD.md`](../technique/MOD_HUD.md) §5, §1 quaterdecies).

### 10 quater. Placement par défaut pour tous (sur le dev depuis le 30/12)

Un objet porté dans le dos ou sur la tête se place d'après son modèle ; quand ce n'est pas joli, le staff règle **une fois**
la bonne position et tout le monde la voit.

- **Qui** : le staff (opérateur, `shinobicore.staff` ou Modérateur du Poste de garde), depuis l'écran « Repositionner ». Le
  serveur vérifie le droit, le nom du modèle et les bornes (4 blocs, taille 0,05 à 5) : le mod ne décide de rien.
- **Ordre** : placement du joueur s'il en a réglé un (« Appliquer ») → placement par défaut du serveur → défaut du mod.
- **Fichier** `plugins/ShinobiCore/placements.yml`, une entrée par modèle, avec l'auteur et la date (`<modèle>@tete` : ce même modèle quand
  il est porté sur la tête, un masque peut ainsi avoir une place au visage et une autre au dos) ; modifiable à la main
  puis `/placements recharger`. Une entrée illisible est laissée de côté et le fichier d'origine copié en
  `placements.yml.a-corriger`.
- **Commande** `/placements` (liste), `/placements oublier <modèle>`. Journal Staff : `PLACEMENT_DEFAUT`,
  `PLACEMENT_OUBLIE`.

---

## 11. Ce qui reste (propositions GAMEPLAN, non codées)

- Ramassage avec un court délai (~0,5 s) interrompu par un coup.
- « Combien veux-tu jeter ? » pour une pile.
- Objets uniques qui **retournent** à leur source au lieu de rester au sol.
- Préfixe de joueur dans les journaux : fait (Player ID) ; journal « utiliser » d'un objet : non.

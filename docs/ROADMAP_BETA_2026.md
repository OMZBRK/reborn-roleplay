# Roadmap — Beta Fin 2026

> **Ce document décrit le FUTUR engagé.** Il est le miroir texte du Trello
> `📅 Plan de vol Beta 2026` + `🎯 Beta Fin 2026` et des frames Miro
> *Roadmap*, *Sprint Timeline*, *Matrice Combat*, *Progression Timeline*.
>
> Les trois supports doivent dire **la même chose**. En cas de divergence, ce
> fichier fait foi et les boards sont corrigés — pas l'inverse.
>
> Le présent est dans [`ETAT_DES_LIEUX.md`](./ETAT_DES_LIEUX.md), l'avancement chantier par chantier dans
> [`CHANTIERS.md`](./CHANTIERS.md).
> Établi le **2026-09-08**, avancement réel ajouté le **2026-10-12** (§0).

---

## 0. Avancement réel au 2026-10-12

- **Sprint 1 prolongé.** Fin prévue le 8 octobre ; l'utilisateur a décidé de le **terminer avant d'ouvrir le
  Sprint 2** (« sinon on le finira jamais »). Le Sprint 2 n'est pas commencé.
- Fait : designs **Stats** (6 stats), **Progression** (grades RP + XP invisible), **Parchemins** (lots 1-4 codés),
  **KO / mort RP** (KO-1 à KO-7 codés, en avance sur le Sprint 3) ; `StatsService` en service.
- Reste pour clore le Sprint 1 : **design Faction** (pas commencé), icônes de recharge (3/8), assets wave 1 (tenues
  Uchiha seulement), terraforming (quasi fini, Konoha commencée).
- En plus du plan : Poste de garde + Infirmerie, refonte DA de toutes les interfaces, carte du monde, météo,
  sélection / création de personnage en scène, chat, HUD combat, Byakugan.
- ⚠️ Le §3.3 ci-dessous (rangs à l'XP) est **remplacé** : les grades se donnent en RP et l'XP donne des points de
  stats — [`gameplay/STATS_ET_PROGRESSION.md`](./gameplay/STATS_ET_PROGRESSION.md).
- ⚠️ Les dates des Sprints 2 à 4 n'ont pas été recalées. ~~Le ship reste visé au 31 décembre~~ : remplacé par le §0 bis.

---

## 0 bis. Nouveau calendrier (24/12/2026)

> Remplace la sortie du 31 décembre 2026 et les totaux de techniques des §3.1 et §3.2.
> Pour préparer le 15 janvier (état des systèmes, séances d'essai, décisions) : [`pilotage/BILAN_ALPHA_1.md`](./pilotage/BILAN_ALPHA_1.md).

| Quand | Quoi |
|---|---|
| **15 janvier 2027** | **Bilan.** Oui : Discord du serveur et début de la communication. Non : nouvelle date |
| **1er trimestre** | **Alpha 1**, 2 semaines : Konoha et le Pays du Feu, on teste les **systèmes**. Puis **Alpha 2**, 2 semaines : Kiri et le Pays de l'Eau, on teste le **RP** |
| **2e trimestre** | **Bêta** : guerre des clans, 3 semaines à 1 mois, personnages définitifs, un serveur par village et une frontière entre les deux |
| **Été** | **Version 1** : Konoha, Kiri, Amé et leurs frontières |

**Techniques visées** (planche « Pour l'alpha ») :

| Famille | D | C | B | A | S | Total |
|---|---|---|---|---|---|---|
| Une nature (× 5) | 3 | 3 | 2 | 2 | 1 | 11 (55 en tout) |
| Taï, ken (chacun) | 2 | 2 | 1 | 1 | 1 | 7 |
| Un clan | — | 1 (passif) | 1 | 1 | 1 | 4 |
| Une lignée | — | 1 (passif) | 1 | 1 | 1 | 4 |

**8 emplacements** par personnage, de **tous rangs**, fixes en combat. Changer une technique : un jeton, sans délai pour l'instant
(décidé le 24/12 ; une répartition par rang et un délai restent réglables).

**Déjà en jeu** : le nouveau combat a **9 techniques par nature, 45 en tout**, classées en trois paliers (genin, chūnin,
jōnin) et sans lien avec l'apprentissage. Rangs D à S, emplacements, jeton et apprentissage : codés le 24/12
([`gameplay/EMPLACEMENTS_TECHNIQUES.md`](./gameplay/EMPLACEMENTS_TECHNIQUES.md)). Reste une technique B et une A par nature.

---

## 1. Objectif

Livrer un **gameplay loop complet et jouable** :

> créer un perso → entrer dans Konoha → combattre → apprendre des techniques →
> mourir / renaître → jouer RP

Cohérent bout-en-bout. **Pas parfait, jouable.**

~~**Deadline : 31 décembre 2026.**~~ **Remplacée par le calendrier du §0 bis** : bilan le 15 janvier 2027, puis Alpha 1.

**Chemin critique** :
`Stats → Progression → Combat → Bibliothèque de parchemins → KO/Médical → Faction → Build → Playtest → Ship`

---

## 2. Les 4 sprints

Une semaine = du jeudi au mercredi, alignée sur le rythme des weekly meetings.

### Sprint 1 — Septembre · *Foundation & Design* (4 sept → 8 oct)

Verrouiller le design des systèmes non encore designés, poser les fondations code,
démarrer la production d'assets et le macro-terraforming.

| Semaine | Livrable |
|---|---|
| **S0 · 4-10 sept** | Consolidation : merge des branches en retard, remise à plat docs/Trello/Miro, décisions ouvertes tranchées (monnaies, comptage des techniques) |
| **S1 · 11-17 sept** | ⚠️ **Écart au plan.** Les 3 designs prévus n'ont pas été faits ; la semaine est partie sur le **Technique Creator** (compilateur de graphes, éditeur panel, gate `requires:`, preview en jeu) et la réunification du tronc Git. Ce n'est pas du temps perdu — c'est l'outil qui rend tenable la cadence des 57 techniques — mais les designs glissent en S2 |
| **S2 · 18-24 sept** | **Rattrapage + finalisation — semaine chargée (5 designs).** Reportés de S1 : **Stats** (✅ tranché le 23 sept : 6 stats, option B — cf. `SPEC_STATS_SERVICE.md` §1), **Progression** (table XP par rang + par activité + arbre 4 branches), **Parchemins** (item Nexo, jet caché %, loot tables, UI). Prévus : **Faction Konoha** (permissions Kage/sections, trésor commun, whitelist géo, examens Chunin) et **KO / mort RP** (flow ATA, règles de mort définitive, écran KO) |
| **S3 · 25 sept - 1 oct** | **Code** : `StatsService` dans ShinobiCore (persistance + hooks event) ; peupler `ProgressionLadder` (6 rangs + seuils XP + events) ; 8 icônes de cooldown (dash, dodge, jump, block, katon-D, suiton-D, doton-D, fûton-D) |
| **S4 · 2-8 oct** | **Assets wave 1** : 3 clans starter complets (Uchiha, Hyuga, Neutre — tenue + cheveux + iris). **Build** : macro-terraforming du Pays du Feu (WorldMachine → WorldPainter) |

**DoD** — tous les designs verrouillés, foundation code prête, macro-terrain généré,
3 clans starter jouables au wizard.

> **Re-séquencement acté le 2026-09-17.** La semaine S1 a dérivé ; le choix est
> d'**absorber** plutôt que de décaler le ship. La date du 31 décembre est tenue,
> S3 et S4 du Sprint 1 sont inchangés. Le pari : les 3 designs reportés sont déjà
> écrits à ~80 % sur leurs cartes Trello, leur coût réel est ~2 j de mise au propre
> plus 3-4 j de code — absorbables dans S2 et S3.
>
> Si S2 déborde, l'ordre de coupe reste celui du §6 : Nin rang B d'abord.
**Dépendances** — aucune. **Débloque** — Sprint 2.

---

### Sprint 2 — Octobre · *Combat & centre de Konoha* (9 oct → 5 nov)

| Semaine | Livrable |
|---|---|
| **S1 · 9-15 oct** | **12 sorts Taïjutsu** (Basique ×3, Inter ×3, Expert ×3, Maître ×3) via `TechniqueRegistry` + anim + VFX + coût d'endurance. **Parade raffinée** : fenêtre 200 ms, counter stagger 1 s, coût 30 % endurance, 500 ms de vulnérabilité si raté |
| **S2 · 16-22 oct** | **12 sorts Kenjutsu** (même structure, arme katana). **Combo** : M1 → sort dans une fenêtre de 500 ms → +20 % dégâts + effet spécial (guard-break Ken / chakra-drain Nin / stun Tai). **Lock-on** façon Elden Ring : 20 blocs, strafe latéral, switch à la molette |
| **S3 · 23-29 oct** | **5 sorts Ninjutsu rang D** (1 par nature). **Roue des natures** via `ChakraAffinity` (multiplicateur de dégâts dans le sens du cycle / contre, valeurs de départ ×1,25 / ×0,8 — `SPEC_STATS_SERVICE.md` §1.3). **Déplacement** : 3 styles de Naruto run (Vif / Shadowstep / Suzaku) via `MobilityService` |
| **S4 · 30 oct - 5 nov** | **Konoha centre** : tour de l'Hokage, académie, marché central, auberges, portes ANBU. **Quartier Uchiha** (bundle : dojo, temple, éventail rouge) + ses 2 sorts claniques |

**DoD** — combat complet jouable, **29 techniques** disponibles (12 Tai + 12 Ken +
5 Nin D), Konoha centre visitable, bundle Uchiha live.
**Dépendances** — Sprint 1 (`StatsService`, `TechniqueRegistry` étendu, macro-terrain).

---

### Sprint 3 — Novembre · *Systèmes RP & Faction* (6 nov → 3 déc)

| Semaine | Livrable |
|---|---|
| **S1 · 6-12 nov** | **Bibliothèque de parchemins** : item Nexo custom, drop tables (mob/zone/event/boss), jet % d'apprentissage, UI bibliothèque perso, set/consomme. **Quartier Hyuga** + Byakugan (vision 360°) + Jyuken (fermeture des points de chakra) + ses 2 sorts claniques |
| **S2 · 13-19 nov** | **KO / mort RP** : `KoService` étendu (ATA, revive, porter un allié inconscient, validation staff pour la mort définitive). **Médical basique** : bandages (+20 HP, cast 3 s), chakra médical Iryo (+100 HP, cast 5 s), antidotes, interaction avec le KO |
| **S3 · 20-26 nov** | **Faction Konoha** : Kage (staff-managed) + 4 sections (ANBU, Corps médical, Académie, Patrouille) + trésor commun + whitelist géo. **Communication RP** : volière (courrier asynchrone) + annonce publique de village. **Nin rangs C + B** : 10 techniques (5 par rang, 1 par nature) |
| **S4 · 27 nov - 3 déc** | **14 sorts claniques restants** (7 clans × 2 — cf. §3.2). **Assets wave 2** : 5 tenues, 10 coupes de cheveux, 5 iris (dojutsu Sharingan / Byakugan / Rinnegan) |

**DoD** — un Genin peut apprendre une technique, combattre, mourir, être soigné,
s'organiser en section et communiquer en asynchrone.
**Dépendances** — Sprint 2 (combat), Sprint 1 (stats pour l'équilibrage).

---

### Sprint 4 — Décembre · *Build & SHIP* 🚀 (4 déc → 31 déc)

| Semaine | Livrable |
|---|---|
| **S1 · 4-10 déc** | **Domaines claniques restants** (Nara, Yamanaka, Akimichi, Aburame, Inuzuka, Senju) — ouverture RP progressive, le staff débloque les bundles au fil des semaines |
| **S2 · 11-17 déc** | **Capitale du Pays du Feu** (résidence du Daimyo). **Temple de l'Ardeur**. **3 villages secondaires**. **2 grottes/donjons** (loot de parchemins rares). **HUD icônes complètes** : 20 icônes de sorts (5 natures × 4 rangs) + status (buff / debuff / silence) |
| **S3 · 18-24 déc** | **Playtest fermé staff 48 h** (5-10 staff, tous rangs). Dashboard d'équilibrage live. **Rush fix bugs P0** (5 jours dédiés). Polish anims P0 : idle combat, landing après chute, roulade d'esquive |
| **S4 · 25-31 déc** | **SHIP** : annonce Discord (+ trailer optionnel), ouverture des inscriptions whitelist beta (form + DM Discord automatisé), release du manifest final + launcher stable signé, monitoring post-launch (2 jours intensifs + astreinte) |

**DoD** — beta jouable end-to-end, whitelist ouverte, communication faite, monitoring
actif, kick-off v1.1 démarré.

---

## 3. Chiffres consolidés — la référence unique

Ces chiffres remplacent tous ceux qui traînaient sur le Trello et le Miro.

### 3.1 Techniques de combat

| | Beta (déc. 2026) | Cible complète (post-beta) |
|---|---|---|
| Taïjutsu | 12 (4 rangs × 3) | 12 |
| Kenjutsu | 12 (4 rangs × 3) | 12 |
| Ninjutsu | **15** (rangs D, C, B — 5 natures × 3 rangs) | 25 (+ rangs A et S) |
| **Total** | **39** | **49** |

> La **matrice Miro** décrit la cible **49**. Le **périmètre beta est 39** : les rangs
> A et S sont explicitement dans la *cut list*. L'ancienne mention « cap à ~35 » du
> Master Plan est remplacée par ce chiffre exact.

### 3.2 Sorts claniques — ✅ tranché le 2026-09-17 : **18**

11 entrées de clan existent au wizard, mais toutes n'ont pas de sorts signature :

| Clan | 2 sorts signature ? | Livré en |
|---|---|---|
| Uchiha | ✅ | Sprint 2 S4 |
| Hyuga | ✅ | Sprint 3 S1 |
| Senju, Nara, Yamanaka, Akimichi, Aburame, Inuzuka, Rock | ✅ (7 clans) | Sprint 3 S4 |
| **Neutre** | ❌ — polyvalent, *pas de bonus clanique* par définition | — |
| **Autre** | ❌ — personnalisable par le staff au cas par cas | — |

**⇒ 9 clans × 2 = 18 sorts claniques**, dont **14 restants** au Sprint 3 S4.

*Chiffres antérieurs, désormais caducs* : « 2 × 11 = 22 » (Miro) et
« 20 restants, 10 clans × 2 » (Trello). Les deux comptaient Neutre et/ou Autre.
**Décision du 2026-09-17** : on reste à **18**. « Neutre » est polyvalent sans bonus
par définition, « Autre » reste du sur-mesure staff au cas par cas — ni l'un ni
l'autre ne reçoit de kit signature. La question est close, ne pas la rouvrir sans
raison neuve.

### 3.3 Rangs de progression — ⚠️ REMPLACÉ le 2026-10-08 / 10

> Ce paragraphe décrit le plan de septembre. **Aujourd'hui** : 9 grades (Académicien → Kage) donnés **en RP**,
> l'XP fait monter un niveau invisible qui donne des points de stats, chaque grade donne des points de Mérite.
> Voir [`gameplay/STATS_ET_PROGRESSION.md`](./gameplay/STATS_ET_PROGRESSION.md). Plan d'origine, pour mémoire :

Académie → Genin (5 000 XP) → Chunin (20 000) → Jonin (60 000) → Special Jonin
(150 000) → **ANBU** (recruté par le Kage) **ou Kage** (staff-managed).

Sources d'XP : combat (10-100/action), RP actif (30/10 min avec un autre joueur),
quêtes staff (D 200 → S 15 000), entraînement au dojo (20/10 min, cap quotidien),
mentorat (50 % de l'XP de l'élève, Jonin+).

Arbre : 4 branches (Tai / Ken / Nin / Médical). Genin ouvre 1 branche, Chunin 2,
Jonin 3, Special Jonin maîtrise 1 branche. 1 reset personnel possible (retour Genin
avec bonus de prestige).

---

## 4. Les 16 chantiers

Chaque chantier a une carte Trello dans `🎯 Beta Fin 2026`. Le **sprint** remplace
l'ancienne indication « T3/T4 2026 », qui était contradictoire avec le plan de vol.

| Axe | Chantier | Prio | Sprint |
|---|---|---|---|
| 🎨 Visuel | HUD & icônes (spells, actions, status) | P0 | 1 → 4 |
| 🎨 Visuel | Assets character design (tenues, cheveux, yeux, corps) | P0 | 1 (wave 1) · 3 (wave 2) |
| 🎨 Visuel | Modélisation 3D (VFX, spells, entités) | P1 | 2 → 4 |
| 🎨 Visuel | Animations combat & mouvement | P0 | 2 → 4 |
| ⚔️ Combat | Système de combat complet (Tai / Ken / Nin / Parry) | P0 | 2 → 3 |
| ⚔️ Combat | Spécificités par clan | P0 | 2 → 3 |
| ⚔️ Combat | Système de déplacement | P1 | 2 |
| ⚔️ Combat | Statistiques joueur & équilibrage | P0 | 1 |
| 📖 RP | Système de progression | P0 | 1 (design) · 2-3 (impl) |
| 📖 RP | Bibliothèque de parchemins & apprentissage | P0 | 3 |
| 📖 RP | Système KO / mort RP | P0 | 1 (design) · 3 (impl) |
| 📖 RP | Système de faction | P0 | 1 (design) · 3 (impl) |
| 📖 RP | Système médical | P1 | 3 |
| 📖 RP | Communication RP (volière, annonce) | P1 | 3 |
| 📖 RP | Système de méditation | **P2 — cut list** | post-beta |
| 🏗️ Monde | Build (Pays du Feu, Konoha, bundles) | P0 | 1 → 4 |

---

## 5. Cut list — explicitement reporté après la beta

- Modèles 3D avancés : Susanoo, Kurama, Gamabunta
- Ninjutsu rangs **A** et **S** (10 techniques)
- Radio moderne (volière + annonce suffisent pour la beta)
- Système de méditation
- Médical avancé (Iryo master, résurrection)
- Autres villages : Suna, Kiri, Kumo, Iwa
- Animations P1/P2 : finishers, backstep, strafe lock-on
- Achievements + leaderboards
- Guerre inter-villages
- Sorts signature pour « Neutre » et « Autre »

**Post-beta = v1.1**, aligné sur `PLAN_CONCEPTION_LAUNCHER.md` §11 (module social,
Steam, boutique RBCoins/Stripe, Twitch, lore interactif, profil joueur, achievements).
Ces items vivent dans la liste Trello `👑 Post-beta (v1.0.5 → v1.3)`.

---

## 6. Risques

| # | Risque | Mitigation |
|---|---|---|
| 1 | **Charge assets art** — la plus lourde du projet | 3 clans starter complets, 8 autres au minimum viable. Outils Blockbench maison (compositeur + hand-paint) pour réduire le temps manuel |
| 2 | **39 techniques reste ambitieux** | Ordre de cut défini d'avance : Nin B → Nin C → sorts claniques des clans les moins joués |
| 3 | **Konoha trop grande pour être finie** | Ouverture RP progressive par bundles ; un quartier non fini reste fermé, il ne bloque pas le ship |
| 4 | **Le playtest révèle des bugs bloquants** | 2 semaines dédiées (S3 + marge S4). En dernier recours : couper Nin C/B ou reporter les alentours |
| 5 | ~~**Dette Git** — la prod n'est pas sur `main`~~ | ✅ **Levé le 2026-09-17** : les branches portant du code publié ont été fusionnées puis supprimées. `main` est le tronc unique (cf `ETAT_DES_LIEUX.md` §2) |

---

## 7. Ancrages techniques

Chaque chantier se branche sur une API existante de **ShinobiCore**
(`com.reborn.shinobicore.api.*`) — cf. le frame Miro *ShinobiCore — API existante*.

| Chantier | Ancrage |
|---|---|
| Progression | ✅ grades (`Rank`, `GradeRules`, `/grade`) + XP (`Progression`, `XpService`) |
| Combat | `TechniqueRegistry` + `SkillService` + `Affinity` |
| Parchemins | ✅ `LibraryService`, `SeanceService`, `SlotRegistry` (ShinobiAbilities) |
| KO / mort RP | ✅ `KoManager`, `AtaManager`, `VolonteQte`, `CorpsService`, `KillRequestManager`, `DeathScene` |
| Déplacement | étendre `MobilityService` (3 presets de Naruto run) |
| HUD | `HudService` pousse au client ; le rendu est dans `mod-hud` |
| Médical | **nouveau `MedicalService`** (`CharacterDamageEvent` + `ResourceDepletedEvent`) |
| Faction | **nouveau `FactionService`** (permissions, trésor, whitelist géo) |
| Stats | ✅ `StatsService` (en service depuis le 28/09) |

Annotations : `@Stable` = point d'extension sûr, `@Internal` = ne pas utiliser hors
de ShinobiCore.

# Documentation Reborn Roleplay

> **Point d'entrée de toute la documentation.** Restructurée le 2026-10-12 : une fiche par sujet, des noms
> explicites, et des documents de pilotage tenus à jour à chaque chantier.
>
> **Vous reprenez le projet (ou vous êtes Claude en début de session) ?** Commencez par
> [`REPRISE_DE_SESSION.md`](./REPRISE_DE_SESSION.md).

---

## Pilotage — où on en est, où on va

| Document | Répond à |
|---|---|
| [`GAMEPLAN.md`](./GAMEPLAN.md) | **Le Game Plan de Reborn** (modèle RedLine) : spécification, feuille de route en 4 phases (système, priorité, dépendance, état), une section par système avec la cible ; on avance point par point dans l'ordre RedLine |
| [`REPRISE_DE_SESSION.md`](./REPRISE_DE_SESSION.md) | Comment reprendre : quoi lire, règles de travail, outils, prompts |
| [`CHANTIERS.md`](./CHANTIERS.md) | **Où on en est**, chantier par chantier ; décisions en attente ; tests à faire |
| [`ETAT_DES_LIEUX.md`](./ETAT_DES_LIEUX.md) | Ce qui tourne **maintenant** : versions en ligne, serveurs, modpack, périmètre |
| [`ROADMAP_BETA_2026.md`](./ROADMAP_BETA_2026.md) | Ce qu'on livre et quand : calendrier 2027 (§0 bis), puis le plan d'origine (4 sprints, 16 chantiers, chiffres, cut list) |
| [`pilotage/BILAN_ALPHA_1.md`](./pilotage/BILAN_ALPHA_1.md) | **Bilan du 15 janvier 2027** : où en est chaque système, ce qui bloque l'Alpha 1, quatre séances d'essai à deux, décisions à prendre |
| [`pilotage/DECISIONS.md`](./pilotage/DECISIONS.md) | Toutes les décisions de l'utilisateur, datées, et ce qu'elles remplacent |
| [`pilotage/JOURNAL_DES_LIVRAISONS.md`](./pilotage/JOURNAL_DES_LIVRAISONS.md) | Chaque version publiée (mod, launcher, plugins) et son contenu |
| [`pilotage/BOARDS.md`](./pilotage/BOARDS.md) | Trello public et Miro : organisation, synchronisation, mise à jour en attente |
| [`adr/`](./adr/) | Les décisions techniques structurantes, une par fichier |

## Gameplay — les règles du jeu et leur implémentation

| Fiche | Système |
|---|---|
| [`gameplay/KO_ET_MORT_RP.md`](./gameplay/KO_ET_MORT_RP.md) | KO, ATA, soins, zones d'entraînement, menu des corps, mise à mort RP, exécutions, scène de mort |
| [`gameplay/COMBAT_ARMES.md`](./gameplay/COMBAT_ARMES.md) | **en ligne depuis le 24/12** : le nouveau combat (7 styles ; 3 seulement ouverts dans la version de secours « sans-tiers » ; garde, parade, esquive, techniques de nature, arbre), commandes du staff, essais, points à trancher |
| [`gameplay/EMPLACEMENTS_TECHNIQUES.md`](./gameplay/EMPLACEMENTS_TECHNIQUES.md) | Huit techniques par personnage, de tous rangs (D à S), jeton pour en changer — en ligne et allumé sur le dev depuis le 24/12 |
| [`gameplay/APPRENTISSAGE.md`](./gameplay/APPRENTISSAGE.md) | Parchemins, bibliothèques à tirage, séances, concentration du chakra, slots du rang S |
| [`gameplay/MUDRAS.md`](./gameplay/MUDRAS.md) | Mudras au clavier (barre des douze signes), portes scellées, apprentissage guidé — codé le 14/11, livré éteint |
| [`gameplay/STATS_ET_PROGRESSION.md`](./gameplay/STATS_ET_PROGRESSION.md) | 6 stats (passage à 4 décidé le 20/12, pas codé), XP invisible, grades, points de Mérite |
| [`gameplay/PERSONNAGES.md`](./gameplay/PERSONNAGES.md) | Sélection et création en scène, apparence |
| [`gameplay/CANDIDATURE_ET_DOUANE.md`](./gameplay/CANDIDATURE_ET_DOUANE.md) | **En ligne, validé en jeu le 26/10** : candidature du launcher en onglets façon Ketto (nouveau format seul), oral en jeu dans une douane façon Elderwood (séances avec capacité, hall, bureaux, examinateur), création pré-remplie et verrouillée, « Mes personnages » ; Q1 à Q13 tranchées |
| [`gameplay/FACTION.md`](./gameplay/FACTION.md) | **En ligne, validé en jeu le 17/10** : volet à droite sur J, visibilité par profil et seulement les gens connus, ANBU = « ? », sections créées par le chef, grades de section, places, tenue, caisse par section et taxe, invitation menu R ou panneau ; Q1 à Q5 |
| [`gameplay/CLOCHE_ET_MISSIVES.md`](./gameplay/CLOCHE_ET_MISSIVES.md) | **En ligne, validé en jeu le 17/10** : cloche d'annonces du village (texte, type, sections, grades, signée) ; missives par corbeau vers des volières (délai, coût, palais du Kage, prise par n'importe qui, scellée / descellée) ; objets Nexo à modéliser ; Q6 à Q8 |
| [`gameplay/SERRURES_ET_COFFRES.md`](./gameplay/SERRURES_ET_COFFRES.md) | **Proposition** (17/10, maquettée) : serrures à clé posées par le staff, clés tenues par la section (tailler, révoquer), crocheter (mini-jeu) ou forcer (bruit, porte enfoncée) — aucune zone inaccessible ; coffres de section (droits par grade, quota, journal, vol plafonné) ; lots S1 à S6 ; 8 questions |
| [`gameplay/FACTION_PROPOSITION.md`](./gameplay/FACTION_PROPOSITION.md) | Proposition du 13/10, **remplacée** par `FACTION.md` (gardée pour l'après-beta : réputation, diplomatie, Bingo Book) |
| [`gameplay/RADIO.md`](./gameplay/RADIO.md) | Radio = **escouades** (en ligne, validée en jeu le 17/10) : oreillette, ajout à côté, persistance, à terre, vol, écoute staff, faisabilité PlasmoVoice 2.x, 8 questions |
| [`gameplay/MISSIONS.md`](./gameplay/MISSIONS.md) | Idées de missions et d'entraînements, formats de rapports (pas encore de système en jeu) |
| [`gameplay/INVENTAIRE_ET_COSMETIQUES.md`](./gameplay/INVENTAIRE_ET_COSMETIQUES.md) | Sacoche RP, poids, cosmétiques |
| [`gameplay/NOURRITURE.md`](./gameplay/NOURRITURE.md) | Nourriture v3 (sur le dev depuis le 15/10) : satiété, régénération, FAIM, cuisinier joueur, repas, tendre, ration, pilule du soldat, modificateurs |
| [`gameplay/BOUTIQUES.md`](./gameplay/BOUTIQUES.md) | **En ligne, tailleur et bazar validés en jeu le 17/10** : le tailleur du village en ryo (lieu, essayage en caméra, conditions), le bazar, la boutique de compte en RBCoins depuis l'Échap, l'abonnement ; 12 questions |
| [`gameplay/ENTREPRISES.md`](./gameplay/ENTREPRISES.md) | Entreprises (restaurant, forge, échoppe) créées par le staff : membres, rôles, postes ; futur onglet du menu Faction |
| [`gameplay/MONNAIE_ET_BANQUE.md`](./gameplay/MONNAIE_ET_BANQUE.md) | **En ligne, bourse validée le 17/10, banque le 05/11** : bourse-objet, compte et guichet, échange garanti, coffre à paliers, sources / puits chiffrés, vol, staff, RBCoins ; 12 questions |
| [`gameplay/DEPLACEMENTS.md`](./gameplay/DEPLACEMENTS.md) | Allures marche / trot / sprint, endurance, emboîtement avec la surcharge et la course ninja |
| [`gameplay/EMOTES.md`](./gameplay/EMOTES.md) | Emotes RP (EmoteCraft) et leur distribution |
| [`gameplay/ANIMATIONS_BASE.md`](./gameplay/ANIMATIONS_BASE.md) | Catalogue d'animations à produire |

## Joueurs

| Document | Pour |
|---|---|
| [`guides/INSTALLER_SUR_MAC.md`](./guides/INSTALLER_SUR_MAC.md) | Installer le launcher sur Mac : quel fichier prendre, première ouverture, micro |

## Staff

| Document | Pour |
|---|---|
| [`staff/GUIDE_STAFF_EN_JEU.md`](./staff/GUIDE_STAFF_EN_JEU.md) | Poste de garde, grades staff, commandes par situation |
| [`staff/NEXO_STAFF_GUIDE.md`](./staff/NEXO_STAFF_GUIDE.md) | Ajouter un modèle 3D ou une texture animée depuis le panel |

## Technique

| Document | Contenu |
|---|---|
| [`technique/PLUGINS_REFERENCE.md`](./technique/PLUGINS_REFERENCE.md) | **Annuaire** : commandes, permissions, canaux réseau, config, fichiers de données |
| [`technique/CONSOLE_SERVEUR.md`](./technique/CONSOLE_SERVEUR.md) | Console des serveurs dans le panel : contrat API ⇄ plugin `RebornConsole`, qui envoie quoi, installation, dépannage |
| [`technique/CREATURES.md`](./technique/CREATURES.md) | **Contrat (26/12, en cours de code)** des créatures : canal vers le mod, format des modèles, fichiers du plugin, pont avec le panel, routes, qui fait quoi, recette d'ajout, essais |
| [`technique/LUMIERES_POSEES.md`](./technique/LUMIERES_POSEES.md) | Lumières et météo posées par le staff, en jeu ou depuis le panel : règles, modules du panel, fichiers |
| [`technique/LAUNCHER_INTERFACE.md`](./technique/LAUNCHER_INTERFACE.md) | Ce que consomme l'interface du launcher : mesures, règles d'animation, veille |
| [`technique/MOD_AFFINITES.md`](./technique/MOD_AFFINITES.md) | L'épreuve des éléments (Katon, Suiton, Raiton, Doton, Fūton) : qui fait quoi, canal, fins, coût mesuré, robot d'essai, prendre une nouvelle livraison |
| [`technique/MOD_HUD.md`](./technique/MOD_HUD.md) | Le mod client : packages, touches, taille des menus, **banc de captures**, pièges 26.2 |
| [`technique/MIGRATION_26.2.md`](./technique/MIGRATION_26.2.md) | Version précédente : versions, API 26.2, recette de build |
| [`technique/MIGRATION_26.3.md`](./technique/MIGRATION_26.3.md) | **en ligne depuis le 24/12** : passage en 26.3 (SDL3, renderpearl, shaders), versions, ordre de bascule |
| [`technique/INTEGRATION_COMBAT.md`](./technique/INTEGRATION_COMBAT.md) | **en ligne depuis le 24/12** : brancher le système de combat sur ShinobiCore (`CombatService`), noms, défauts à corriger, livrer une version |
| [`technique/AJOUTER_UNE_TECHNIQUE.md`](./technique/AJOUTER_UNE_TECHNIQUE.md) | Une page pour ceux qui font les techniques du combat : où elles vont, rang, essai libre |
| [`technique/LUMIERE.md`](./technique/LUMIERE.md) | Reborn Light, la lumière améliorée : ce qu'on garde du mod, ce qu'on a coupé, son entente avec `reborn-hud`, prendre une nouvelle livraison, **banc de mesure** |
| [`technique/SPEC_STATS_SERVICE.md`](./technique/SPEC_STATS_SERVICE.md) | Spécification du `StatsService` |
| [`technique/ETATS_JOUEUR.md`](./technique/ETATS_JOUEUR.md) | États du joueur, **codés et sur le dev depuis le 18/10** : inventaire du code et des clans, couches, modificateurs, matrice, « contourne X », migration |
| [`technique/AUDIT_TECHNIQUES_ET_CREATOR.md`](./technique/AUDIT_TECHNIQUES_ET_CREATOR.md) | Étude du 08/09, gardée pour mémoire : ancien système de techniques, MagicSpells et Technique Creator (retirés) |
| [`technique/CREATEUR_PERSONNAGE_ASSETS.md`](./technique/CREATEUR_PERSONNAGE_ASSETS.md) | Pipeline des skins (catalogue, masques de couleur) |
| [`technique/MCP_OUTILLAGE.md`](./technique/MCP_OUTILLAGE.md) | Faisabilité MCP : Blockbench, Discord, Blender |
| [`technique/STATISTIQUES.md`](./technique/STATISTIQUES.md) | **Conception (non codée)** des statistiques du serveur : schéma d'événements, 12 KPI, cohortes, intervalles de Wilson, Kaplan-Meier |
| [`../CLAUDE.md`](../CLAUDE.md) | Architecture du launcher, de l'API et du bot (anglais) |
| [`../PLAN_CONCEPTION_LAUNCHER.md`](../PLAN_CONCEPTION_LAUNCHER.md) | Conception d'origine (le *pourquoi*) ; §11 et §18 historiques |

## Opérations

| Document | Pour |
|---|---|
| [`operations/PUBLICATION.md`](./operations/PUBLICATION.md) | **Publier le mod et déployer les plugins** (checklist, script, SFTP, prompt) |
| [`operations/BASCULE_26.3.md`](./operations/BASCULE_26.3.md) | Passage unique en Minecraft 26.3 : fichiers, réglages, ordre, retour en arrière |
| [`operations/RECETTE_GAMEPLAY.md`](./operations/RECETTE_GAMEPLAY.md) | **Tout tester de A à Z en jeu** (checklist numérotée, 0.4.178 ; combat : [`COMBAT_ARMES.md`](./gameplay/COMBAT_ARMES.md) §7) |
| [`operations/DISCORD_STAFF.md`](./operations/DISCORD_STAFF.md) | Discord staff et joueurs : invitation du bot, audit et lecture des salons (lecture seule), style visé, plan cible, bannières à produire |
| [`operations/COMMUNICATION.md`](./operations/COMMUNICATION.md) | **Proposition** (19/10) : plan de communication et d'ouverture — positionnement, calendrier en phases, plateformes et 20 premiers contenus, Discord joueurs, kit et droits, organisation ; 8 questions |
| [`operations/DISCORD_JOUEURS.md`](./operations/DISCORD_JOUEURS.md) | **Proposition v3** (19/10) du Discord joueurs « façon Ketto » : 2 catégories publiques, rôle `\| Whitelisté` seul, parcours launcher → oral → whitelist, délais de recandidature, messages fixes en cadre, audit + plan simulé, liste de ce qu'il faut coder |
| [`operations/MAINTENANCE.md`](./operations/MAINTENANCE.md) | Opérations courantes du VPS : mods du manifest, rôles, env, logs, backups |
| [`operations/RELEASING.md`](./operations/RELEASING.md) | Publier le launcher, Windows et Mac (auto-update Ed25519) |
| [`operations/AUTO_UPDATE_TEST_PROTOCOL.md`](./operations/AUTO_UPDATE_TEST_PROTOCOL.md) | Tester l'auto-update |
| [`operations/DEPLOY.md`](./operations/DEPLOY.md) | Infra VPS (Docker + Caddy), premier déploiement |
| [`operations/INSTALLATION_FROM_SCRATCH.md`](./operations/INSTALLATION_FROM_SCRATCH.md) | Monter une instance neuve (exemples génériques) |
| [`operations/MULTI_POSTES.md`](./operations/MULTI_POSTES.md), [`operations/BRANCHING.md`](./operations/BRANCHING.md) | Travailler depuis plusieurs machines, branches |

## Design

| Document | Contenu |
|---|---|
| [`design/DIRECTION_ARTISTIQUE.md`](./design/DIRECTION_ARTISTIQUE.md) | **Les règles de DA** et tout ce qui a été rejeté |
| [`design/MODELES_3D.md`](./design/MODELES_3D.md) | bbforge, modèles produits, règles de texture, plugins Blockbench |
| [`design/PANEL_V2.md`](./design/PANEL_V2.md) | Panel staff v2 (validé le 25/10) : écrans, capacités par grade, accès des devs et modélisateurs |
| [`design/REBORN_ASEPRITE_PALETTE.md`](./design/REBORN_ASEPRITE_PALETTE.md), [`design/reborn-akatsuki.gpl`](./design/reborn-akatsuki.gpl) | Palette Akatsuki |
| [`design/refs/`](./design/refs/) | Images de référence |

## Études

| Document | Contenu |
|---|---|
| [`etudes/BENCHMARK_MODS_ET_SERVEURS.md`](./etudes/BENCHMARK_MODS_ET_SERVEURS.md) | **NydoMod 5.5, Ninshu Origins 2.1.8, Solve / FSC / Ketto / Zenkai comparés à Reborn** : ce qui est pratique en RP, ce qu'on écarte, ce qu'on récupère par lots (12/10) |
| [`etudes/REDLINE_REFERENCES.md`](./etudes/REDLINE_REFERENCES.md) | Cahier des charges RedLine (RP One Piece) lu en entier : 51 systèmes comparés à Reborn, reprises priorisées, éclairage des questions Faction |
| [`etudes/KO_MEDICAL_STATS_COMPARATIF.md`](./etudes/KO_MEDICAL_STATS_COMPARATIF.md) | KO, RP médical et stats (gameplay et visuel) chez Nydo et Ninshu, ce qu'on intègre et dans quel ordre |
| [`etudes/benchmark-2026-10/`](./etudes/benchmark-2026-10/) | Les annexes détaillées : combat, progression et monde, yeux, bijū, moteur client de Nydo ; Ninshu 2.1.8 ; serveurs RP ; inventaire Reborn |

## Archives

Études, audits, propositions de design d'origine, passations et migrations terminées :
[`archives/README.md`](./archives/README.md). **Ne décrivent plus l'état actuel.**

---

## Conventions de cette documentation

- **En français**, phrases courtes, tableaux pour tout ce qui se compare. Les termes de code restent tels quels.
- Chaque fiche commence par un bandeau : ce qu'elle couvre, **sa date de mise à jour**, où est le code.
- **Ce qui est codé** (fiches `gameplay/`, `technique/`) est séparé de **ce qui a été réfléchi** (`archives/`).
- Aucun secret (mot de passe, token, IP) : le dépôt est **public**.
- Les fiches se mettent à jour **à chaque fin de chantier** (cf. [`REPRISE_DE_SESSION.md`](./REPRISE_DE_SESSION.md) §7).

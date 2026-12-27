# État des lieux — Reborn Roleplay

> **Ce document décrit le PRÉSENT** : ce qui tourne, dans quelle version, où. Il fait foi quand une autre doc et
> la réalité divergent (le code et le manifest live restant l'arbitre final).
>
> L'avancement par chantier est dans [`CHANTIERS.md`](./CHANTIERS.md), le futur dans
> [`ROADMAP_BETA_2026.md`](./ROADMAP_BETA_2026.md), l'historique des versions dans
> [`pilotage/JOURNAL_DES_LIVRAISONS.md`](./pilotage/JOURNAL_DES_LIVRAISONS.md).
>
> **Dernière mise à jour : 2026-12-27** (reborn-hud 0.5.6, reborn-light 1.4.0-r1, reborn-integrity 0.4.0, reborn-ost 0.3.0, reborn-combat 2.90.0-r3, RebornCombat 1.74.0-r3, manifest 3.2.6 ; launcher 0.4.3, Windows et Mac ; **Minecraft 26.3**). À mettre à jour à **chaque
> publication** (commit `docs(etat)` séparé).

---

## 1. Plateforme cible

| Élément | Version | Où c'est figé |
|---|---|---|
| **Minecraft** | **26.3** | `apps/launcher/src-tauri/src/launcher/game.rs` (défaut), env `REBORN_MC_VERSION` |
| **Java** | **25** | mods + plugins + serveur. JDK portable de ce poste : `C:\Users\omarb\dev-cache\jdk-25.0.4.1+1` |
| **Fabric Loader** | 0.20.1 | `minecraft/*/gradle.properties` |
| **Fabric API** | 0.169.0+26.3 (compilation) ; 0.170.0+26.3 dans le modpack | idem ; `scripts/modpack-26.3.json` |
| **Mappings** | **aucune** — le client 26.x est livré déobfusqué | pas de ligne `mappings(...)` |
| **Serveur** | Purpur 26.3 build 2662 | Minestrator (dev, build ; prod non vérifié le 24/12) |

> ⚠️ Depuis 26.x, Yarn n'existe plus et le rendu GUI passe par `GuiGraphicsExtractor`. Depuis 26.3, GLFW est remplacé par
> SDL3 et le rendu passe par `com.mojang.renderpearl` : toute recette antérieure est à relire —
> [`technique/MIGRATION_26.3.md`](./technique/MIGRATION_26.3.md).

---

## 2. Artefacts — ce qui est en ligne

| Artefact | **En ligne** | Sur `origin/main` | Notes |
|---|---|---|---|
| Launcher | **0.4.3** (27/12) | 0.4.3 | ✅ 0.4.3 : bien plus léger (accueil de 4,7 % à 0,7 % du processeur, mascotte toujours animée, page endormie quand la fenêtre est réduite ou cachée ; [`technique/LAUNCHER_INTERFACE.md`](./technique/LAUNCHER_INTERFACE.md)). 0.4.2 (26/12) : même version que sur Mac ; « Oublier ce compte » ne reconnecte plus tout seul. 0.4.1 (25/12) : la mascotte sur Règlement, Lore, Boutique, Documentation, pages vides et erreurs. 0.4.0 (24/12) : Minecraft 26.3, arguments Java de Mojang (sans eux la 26.3 plante au chargement) ; exigé par le manifest 3.2.0. 0.3.50 (01/11) : le sélecteur BUILD du staff vise de nouveau le serveur build (adresse intégrée au launcher) ; les joueurs restent aiguillés par l'API. 0.3.49 : le launcher rejoint le serveur indiqué par l'API (REBORN_SERVER_ADDRESSES, aiguillage dev / prod depuis le VPS ; vide = adresse inscrite). 0.3.48 : candidature v2 (formulaire, relecture, suivi, bouton de douane), « Mes personnages », carte Discord sur l'accueil, calendrier et textes longs corrigés. 0.3.47 : vrais messages d'erreur (cause + quoi faire), journal du jeu en direct, bouton Arrêter le jeu, instance unique, réduit dans la zone de notification à la fermeture, fichiers du jeu non rehachés à chaque lancement + bouton Réparer, manifeste anti-retour, play-token demandé juste avant le lancement. 0.3.46 : accueil Microsoft puis Discord obligatoire |
| Launcher **Mac** | **0.4.3** (27/12), un fichier M1 et plus récent, un fichier Intel | 0.4.3 | ✅ 0.4.2 (26/12) : Essayé par l'utilisateur sur un Mac M1 (26/12). Mac Intel : seulement sur les machines de GitHub. Connexion gardée sans le trousseau. Avant : 0.3.40, M1 seulement, bloquée depuis la 26.3 ([`operations/RELEASING.md`](./operations/RELEASING.md) « Version Mac ») |
| `reborn-light` (lumière, mod client) | **1.4.0-r1** — manifest **3.2.6** (27/12) | hors du dépôt | ✅ Première version, **éteinte** chez tout le monde : « Améliorée » se choisit dans Paramètres › Graphismes. Ne jamais remettre un `reborn-hud` d’avant 0.5.6 tant que ce mod est dans le manifest ([`technique/LUMIERE.md`](./technique/LUMIERE.md) §3) |
| `reborn-affinites` (épreuve des éléments, mod client) | **0.4.0** — manifest **3.2.6** (27/12) | 0.4.0 | ✅ Première version. Va avec le ShinobiAbilities du 27/12 : toujours publiés ensemble. Demande la barre de mudras (`/porte systeme on`) ([`technique/MOD_AFFINITES.md`](./technique/MOD_AFFINITES.md)) |
| `reborn-hud` | **0.5.6** — manifest **3.2.6** (27/12) | 0.5.6 | ✅ 0.5.6 : affichage des créatures, réglage de la lumière, météo deux fois plus légère, qualité « Petit PC », jar de 13 Mo. 0.5.5 (manifest 3.2.5, 26/12) : raccourcis avec Cmd et souris Retina sur Mac, raccourcis à lettre justes en AZERTY partout. 0.5.4 (manifest 3.2.4, 25/12) : Kenjutsu, Jūken et techniques Uchiha dans la roue, la barre et les emplacements. 0.5.3 (manifest 3.2.3, 25/12) : emplacements de techniques de tous rangs, sans délai. 0.5.2 (manifest 3.2.2, 24/12) : huit emplacements de techniques dans la fiche et en combat, éteints tant que le staff ne les allume pas. 0.5.1 (manifest 3.2.1, 24/12) : une action par touche (recharge sur V, voix sur F10, garde et parade réunies, esquive et dash réunis), course de chakra, saut chakraïque et recharge avec un style. 0.5.0 (manifest 3.2.0, 24/12) : première version 26.3 (SDL3, nouveau rendu) ; cohabitation avec Reborn Combat (barre de techniques, garde, touches C, G, X et R partagées). 0.4.213 (manifest 3.1.170, 22/12) : parcours de mur à mur (Espace bref = petit saut, Espace tenue = bond réglé vers le mur d'en face, enchaînements), garde et M1 au mur, plantage corrigé (`MurClient.boite` sur un joueur en cours de création). **Va avec ShinobiAbilities et ShinobiCombat du 22/12** ; un serveur ancien garde le comportement d'avant. 0.4.212 (manifest 3.1.169, 22/12) : marche sur les murs, accroche à toutes les tailles de personnage (le mod exigeait la demi-largeur 0,3 de l'échelle 1 : avec l'échelle de taille de ShinobiCore, aucune accroche n'était tentée) ; grands personnages (échelle > 1) : place au mur et coin rentrant encore à reprendre. 0.4.211 (manifest 3.1.168, 22/12) : diagnostic `/murdiag` (commande du mod : la raison qui empêche l'accroche au mur, au tchat et au journal), aucun changement de comportement ; né du test du 22/12 où, même avec `/murtest on`, aucune demande d'accroche ne partait. 0.4.210 (manifest 3.1.167, 21/12) : saut chargé directionnel (jauge seule, départ le long de la caméra, inflexion légère en vol, recul de la caméra en vue épaule), marche sur les murs fluide (bascule dès la poussée, élan gardé, caméra de paroi à 250°/s, bond depuis le mur sur Espace, X pour quitter, raccroche, rappels de touches), corde lue sur le canal `reborn:corde` v1 (`/ligoter`). Inclut 0.4.209, jamais publiée : marche sur les murs pour les personnages qui ont débloqué MARCHE_MUR (accroche en course de chakra, vitesses du serveur, bruits de pas du bloc, pose d'attente), corde v4 dessinée par le mod. **Va avec ShinobiCore, ShinobiAbilities et ShinobiCombat du 21/12** ; un serveur ancien laisse le saut sans inflexion et sans bond. 0.4.208 (manifest 3.1.166, 26/11) : marche sur les murs, étape C1a (toujours réservée au staff par `/murtest on`) — caméra « suit la paroi » (réglage Paramètres › Interface › Caméra : Suit la paroi / Droite), passages de mur en mur (coins rentrants et sortants, sommet vers le toit, pied vers le sol) ; prototype de corde dessinée par le mod, inerte hors banc. **Va avec ShinobiAbilities du 26/11** : face à l'ancien, le joueur lâche à chaque angle. Build : substitution `org.lwjgl` `-mojang-*` → version publique dans `build.gradle` (fiche 26.2 republiée par Mojang le 25/11, Loom 1.15 ne résout pas le build patché). 0.4.207 (manifest 3.1.165, 24/11) : essai technique de la marche sur les murs (lot 5, étape C0), **éteint par défaut** — canal `reborn:mur`, paquet `mur/`, six mixins (boîte couchée, pose, déplacement, rendu du corps tourné, corrections de position) ; inerte tant qu'un staff n'a pas tapé `/murtest on` pour lui-même. **Va avec ShinobiAbilities du 24/11** : sans lui, rien ne se passe. 0.4.206 (manifest 3.1.164, 23/11) : outil « Portes scellées » du Poste de garde (F7 › Outils › Monde) — liste avec interrupteur du système et recherche, portes proches cernées dans le monde, dalle choisie à la souris, nouvelle porte en cliquant les dessins des signes, fiche (suite pour un modérateur seulement, blocages avec « Lever », essai, retouches, retrait confirmé ; un Helper voit le nombre de signes, jamais la suite). **Va avec ShinobiCore du 23/11** : sans lui l'outil reste sur « vérification… ». 0.4.205 (manifest 3.1.163, 16/11) : séance d'apprentissage sans signe mis en avant (la barre guidée n'affiche que le nom de la technique et l'avancement ; le serveur n'envoie plus que « total » ; un ancien serveur qui envoie « suite » garde l'ancien affichage), fiche d'une technique apprise avec sa suite entière (deux lignes au besoin). **Va avec ShinobiCore / ShinobiAbilities du 16/11 (second dépôt)** : un mod 0.4.204 ne peut plus finir une séance avec eux. 0.4.204 (manifest 3.1.162, 16/11) : barre de mudras à la DA des menus Reborn (maquette R2 : douze cases du kit, laque en creux et liseré d'or, vrai dessin du signe, nom en ArcadePix, jauge du kit, touches dans les cases des rappels ; signe composé / attendu en laque rouge), `medaillons.png` remplacée par `cases.png`, `mains.png`, `mains_petit.png`, crédits en `credits.txt` minuscules, sons de la barre adoucis, fiche d'une technique avec sa suite entière (6 signes). Va avec ShinobiCore / ShinobiAbilities du 16/11. 0.4.203 (manifest 3.1.161, 15/11) : barre de mudras au clavier, **livrée éteinte** (touche U, douze médaillons, signes sur la rangée des chiffres, Échap referme ; canal `reborn:mudra`, le serveur décide de tout ; mode guidé pour l'apprentissage ; sans règles du serveur la touche ne fait rien), médaillons d'après Schlum (CC BY-SA 4.0, crédit dans le jar), pose des mains jointes et six sons, migration des touches v7 (Mudras sur U), répétition du clavier prise sur les touches en bascule (Mudras, Byakugan). Exige ShinobiCore / ShinobiAbilities du 15/11. 0.4.202 (manifest 3.1.160, 14/11) : Game Plan n° 17 lot 5 « Mobilité » — saut chargé (Maj + Espace, jauge verticale fine à droite du réticule, trajectoire en particules, loi du saut partagée avec le serveur qui pousse ses réglages à la connexion), Byakugan sur O par le canal `reborn:dojutsu` (personnes vues à travers les murs, yeux pâles visibles des proches, filtre « papier et encre », feuilles pleines et plantes basses cachées, sons d'ouverture et de fermeture ; ~1,2 ms par image en 1080p sur Iris Xe ; ancien canal retiré), panneau au survol des traces de pas avec un temps approximatif. Exige ShinobiCore / ShinobiCombat / ShinobiAbilities du 14/11. 0.4.201 (manifest 3.1.159, 09/11) : concentration maintenue sur Y (on relâche pour sortir, nouvel appui exigé après une sortie imposée, plus de répétition de touche dans un écran ouvert), effet d'écran K+ (désaturation 40 %, nuance froide légère, coins assombris −60 %). Mod seul, aucun plugin. 0.4.200 (manifest 3.1.158, 08/11) : lot 4 suite — couleur du halo des plaques (8 préréglages, « aucun halo », couleur personnalisée), traces de pas des autres joueurs en concentration (sans nom, blanches ou sombres selon le sol, temps écoulé au survol, couleur au choix de chaque joueur), retrait de la touche R (migration des touches v5, Concentration sur Y, `/duel abandonner`). 0.4.199 (manifest 3.1.157, 07/11) : Game Plan n° 17 lot 4 « Concentration », étapes A et B — mode concentration sur Y (marche et accroupi libres, sprint / course de chakra / dash le ferment, caméra figée avec clic droit pour tourner ; coins sombres, image désaturée et assombrie, son d'entrée et de sortie), plaques du staff lues en concentration face à l'objet (canal `reborn:concentration`, halo ivoire-or, moins de 25° du regard), outil Plaques au Poste de garde (sélecteur de bloc / boîte / meuble / objet en main, aperçu en direct, fiche). 0.4.198 (manifest 3.1.156, 05/11) : vitals compacts hors combat (tête, filet de vie au-dessus, filet de chakra en dessous, sans chiffres ; bloc complet en combat, replié après 8 s ; soin, chute et chakra de déplacement l'ouvrent 2,5 s ; filet rouge battant sous 25 % de vie ; préférence « Vitals toujours détaillés ») et retours du test du lot 3 (carte Stream qui fait défiler les streamers en direct, vraie identité dans l'Échap et la sacoche au lieu de la fiche de démo, « Serveur x.y.z » en bas à droite, lien direct vers les options de Minecraft). 0.4.196 (manifest 3.1.155, 05/11) : Game Plan n° 17 lot 3 « Échap et touches » — Échap e5 (colonne de Ketto, cartes à la Zenkai : Boutique en vitrine avec solde de RBCoins, Récompenses en bande, Stream / Dev blog / Discord, jeu flouté), Paramètres au format de Ketto (5 onglets, sous-liste, « Réinitialiser la section », Taille des menus Reborn, options Minecraft redirigées), Concentration sur Y (branchée au lot 4), Couper le micro sur I, touches de Plasmo fusionnées, migration 4 des touches, écran des touches par catégories avec conflits, rappels en bas à droite déplaçables, macrons dans ArcadePix (nametags). 0.4.195 (manifest 3.1.153, 03/11) : Game Plan n° 17 lot 2 « Reprises Ketto » — narration du staff au centre de l'écran (canal `reborn:narration`, plein écran, blanc pur, Philosopher Bold, 3 lignes par page, fondus 0,6 s / 0,7 s, vignette douce sous le HUD ; outil « Narration » du Poste de garde), allure « stèle » prête pour la concentration (lot 4, non branchée), moteur de texte `TexteRaster` (polices OFL, crénage `.kern`), lecteur OST en haut à droite (variante B), colonne bas-droite (qui parle, notifications sans voile, rappels de touches), « nametag » pour le nom au-dessus de la tête. 0.4.194 : Game Plan n° 17 lot 1 — nom au regard, bulle et /me sans fond ancrés sur la tête, portées de la voix sur H, outils staff voix. 0.4.193 : écrans de douane en jeu, onglet Douane du Poste de garde, création de personnage alignée sur les verrous du serveur. 0.4.192 : menu R avec accord (porter, fouiller une personne consciente, Entrée / Retour, 15 s ; fouille consentie en lecture seule), masque = inconnu (plaque, liste, tchat, /me), volume vocal par joueur, sous-menu Staff réservé au staff ; HUD n°4 (boussole facultative, zone d'effets, faim punitive à 15 % puis 0 %) ; FPS débridés une seule fois (120 i/s, VSync, 30 i/s d'inactivité), banc REBORN_FPS_DEBUG. 0.4.191 : couleur d'aura retirée des Réglages (attribuée par le staff en attendant la boutique RBCoins). 0.4.190 : méditation fidèle à la vidéo (halo v2, pose Blender, couleur d'aura), bandeau teintable, coupes live du serveur, sourcils, carrure fine pour tous, emblèmes de clans, kanji décoratifs retirés. 0.4.189 : états du joueur refondus (paquet reborn:etat), halo de méditation, garde tenue et coup de garde à la parade, fouille dans la sacoche RP. 0.4.188 : Test de la Feuille v3, vraie main Minecraft au skin du joueur à la place des doigts dessinés. 0.4.187 : Test de la Feuille v2 (caméra fixe de ¾ face sans boucle, canalisation à la jauge, 5 réactions animées par nature). 0.4.186 : course de chakra sur X seule (triple appui sur le sprint retiré), « Lire » à la volière laisse la missive sur place. 0.4.185 : fenêtre du jeu « 26.2* Reborn » avec l'icône Reborn, réglage « Sonner sans délai » dans J › Gestion. 0.4.184 : volet Faction sur J (sections, grades de section, caisse et taxe, invitations, annonces, tag dans la tablist, outil Factions au F7), cloche d'annonces (bande en haut) et volières / missives. 0.4.183 : icônes (recharges, effets, natures) à la bonne taille à toutes les échelles de l'éditeur de HUD, touche X pour la course de chakra. 0.4.182 : 15 touches Reborn au lieu de 26, sans conflit, défauts AZERTY / QWERTZ et migration unique ; marche sur l'eau v8 ; personnages gérés au Poste de garde (F7). 0.4.181 : boutiques en jeu (tailleur, bazar, /boutique), météo blizzard / tempête de sable, marche sur l'eau, scène de chargement « nuit de pleine lune » avec pack Nexo accepté sans écran. Inclut 0.4.180 (crash au clic « Reprendre » de l'Échap avec Sodium ; manifest 3.1.136 signé, jamais envoyé). Le 3.1.135 livrait d'un coup 0.4.176 (journal universel, commandes staff, allures, KO v2), 0.4.178 (Poste de garde v3, états du joueur, nourriture et entreprises, natures canoniques) et 0.4.179 (radio en escouades, monnaie et banque, halo pixel art) : les manifests 3.1.132 à 3.1.134 ont été signés mais jamais envoyés (401 du launcher). Le 3.1.135 passe aussi PlasmoVoice client en 2.1.17. ⚠️ Touches radio par défaut B / N en conflit avec Emotecraft / OST. Détail de chaque version : [journal](./pilotage/JOURNAL_DES_LIVRAISONS.md) |
| `reborn-integrity` | **0.4.0** — manifest **3.2.0** (24/12) | 0.4.0 | ✅ 0.4.0 : première version 26.3, aucun autre changement. 0.3.2 (manifest 3.1.151, 26/10) : jeton de jeu par serveur (douane / jeu). 0.3.1 avant |
| `reborn-ost` | **0.3.0** — manifest **3.2.0** (24/12) | 0.3.0 | ✅ 0.3.0 : première version 26.3. 0.2.6 (manifest 3.1.154, 03/11) : état de la lecture publié pour le lecteur OST de `reborn-hud` (bandeau d'origine seulement sans `reborn-hud` ≥ 0.4.195), seed de 43 pistes retiré du jar (73,5 Mo → 0,12 Mo : les pistes arrivent par le manifest). 0.2.5 : touche N par défaut (carte des touches réduite) |
| `reborn-combat` (mod client) | **2.90.0-r3** — manifest **3.2.4** (25/12) | hors du dépôt | Jar du développeur de l'équipe passé par `tools/combat-adapter`, version complète. **Toujours avec le plugin RebornCombat 1.74.0-r3** : protocole commun sans numéro de version |
| `RebornCombat` (plugin) — serveur **dev** | **1.74.0-r3** (25/12) | hors du dépôt | `contenu-tiers: true` |
| `ShinobiCreatures` (plugin) — serveur **dev** | déposé le 27/12 | `minecraft/shinobi/ShinobiCreatures` | ✅ Apparitions en pause, aucun monde autorisé au départ : tout se règle dans le panel. Modèles envoyés dans le pack Nexo |
| `RebornConsole` (plugin) — serveur **dev** | **1.1.0** (27/12) | 1.1.0 | ✅ 1.1.0 : porte aussi la page « Créatures ». 1.0.0 : « Panel relié » au démarrage du 25/12 à 22 h 19. Pas encore sur le serveur build : il lui faut son secret (`infra/ajouter-serveur-jeu.sh`) |
| `RebornBuild` (plugin) — serveur **build** seulement | ⏳ à poser à la main dans le panneau Minestrator | 1.0.0 (27/12) | Créatif permanent dans tous les mondes du build ([`README`](../minecraft/plugin-build/README.md)). Essayé sur une copie locale du build : cinq mondes, reconnexion, mort, `/gamemode survival` |
| Plugins **Shinobi** — serveur **dev** | Core redéposé le 25/12 au soir : combat 1.74 (clans, stade de Sharingan, rangs) ; avant : Core redéposé le 25/12 : emplacements de tous rangs, sans délai ; avant : Core et Abilities redéposés le 24/12 à 23 h : emplacements de techniques (`plugins/ShinobiCore/techniques.yml`, `/emplacements`), livrés éteints ; avant : Core, Abilities, Combat et Radio redéposés le 24/12 au soir : recharge du combat (`combat.recharge-par-seconde` 0,38), course avec un style (5 s après un coup), oreillette au clic droit ; avant : **Les sept plugins du 24/12, en 26.3** (`24dee9b` : Core, Abilities, Combat, Learning, Radio, Sense, Tail, déposés ensemble) ; `CombatService`, 1,5 s de grâce après une mise à terre, `m1.mode: mur` (nos M1 seulement au mur) ; matrice des états enfin chargée (des refus écrits depuis octobre s'appliquent) ; `optimization.gamerules` du serveur réécrit aux noms 26.x ; avant : **ShinobiAbilities et ShinobiCombat du 22/12, second dépôt** (`2074777` : combat et enchaînements sur les murs — message saut, `bond-enchaine-ticks` 3, la garde ne fait plus lâcher, `coup-fait-tomber` (false) remplace `lache-au-coup` ; au mur les M1 ne poussent plus, coup final et parade projettent hors de la paroi ; nouvelles clés à leur valeur par défaut, `config.yml` du serveur **inchangés** ; ShinobiCore inchangé, ShinobiSense **non redéployé**) ; avant : **ShinobiCombat du 22/12** (`ef12c6f` : saut chargé, plus d'arrêt net au-delà de la distance surveillée — le bond perd seulement sa protection, journal détaillé ; aucune nouvelle clé, `config.yml` du serveur **inchangé** ; ShinobiCore et ShinobiAbilities inchangés, ShinobiSense **non redéployé**) ; avant : **ShinobiCore, ShinobiAbilities et ShinobiCombat du 21/12** (`bede713` : MARCHE_MUR débloquable (`mobility/MarcheMur`, course exigée, entretien 0,03 / 0,1 / 0,2 % de la réserve par seconde par `ChakraPool.consumeEntretien`), plus de KO par déplacement à court de chakra ; bond depuis le mur (`mobility.marche-mur.bond-*`) ; saut chargé type 8 v2 avec inflexion (`virage-deg-tick`, `virage-max-deg`) ; faim plus longue (perte de base 0,0040 %/s, `technique-par-pct-reserve`), `/rassasier`, `/ligoter` et canal `reborn:corde` v1 ; feuille du Test de la Feuille en `item_model reborn:feuille_chakra`, test à volonté et `/testfeuille reset` pour le staff ; `/testfeuille give` et `/sacoche bag|give|reset` réservés au staff ; nouvelles clés à leur valeur par défaut, `config.yml` du serveur **inchangés** ; ShinobiSense **non redéployé** ; pack Nexo : `items/reborn_personnage.yml` et `feuille_chakra` (items, models/item, textures/item), `/nexo reload all`) ; avant : **ShinobiAbilities du 26/11** (`ee67b96` : changements de face de la marche sur les murs — action `face` acceptée ou refusée sans lâcher, coins rentrants et sortants, fenêtre de virage de 30 ticks, tri de la cadence ; aucune nouvelle clé, `config.yml` du serveur **inchangé** ; ShinobiCore inchangé, ShinobiSense **non redéployé**) ; avant : **ShinobiAbilities du 24/11** (`d69930d` : `/murtest on|off|filet on|off|bilan|raz` (`shinobiabilities.staff`, pour soi) et canal `reborn:mur`, essai technique de la marche sur les murs, éteint par défaut — ni écouteur ni tâche tant qu'aucun permis n'est allumé ; aucune nouvelle clé, `config.yml` du serveur **inchangé** ; ShinobiCore inchangé, ShinobiSense **non redéployé**) ; avant : **ShinobiCore du 23/11** (`0cf8a02` : panneau de l'outil Portes scellées — actions `porte*` de `reborn:staff` (`PortesPanel`), suite sérialisée pour un modérateur ou plus seulement, 10 messages par seconde et par joueur ; création depuis une boîte choisie à la souris, pré-validation sans effet ; levée du blocage d'un joueur (journal `STAFF` / `PORTE_DEBLOCAGE`) ; aucune nouvelle clé, `config.yml` et `mudras.yml` du serveur **inchangés** ; ShinobiAbilities inchangé, ShinobiSense **non redéployé**) ; avant : **ShinobiCore et ShinobiAbilities du 16/11, second dépôt** (`e614128` : signes composés de mémoire à l'apprentissage — `MudraService.guider` n'envoie plus la suite, seulement « total » ; parchemin des techniques apprises par les signes sans signes propres avec la suite attendue ; portes scellées : au 5e essai manqué en 1 min devant une porte, elle ne répond plus à ce joueur pendant 2 min, sans indice, journal `MUDRA_BLOCAGE`, `/sc reload` lève les blocages ; nouvelles clés `mudras.portes.essais-max|essais-fenetre-s|blocage-s` à leur valeur par défaut, `config.yml` et `mudras.yml` du serveur **inchangés** ; ShinobiSense **non redéployé**) ; avant : **ShinobiCore et ShinobiAbilities du 16/11, premier dépôt** (`9f53dcd` : suite de signes fixe par technique pour l'apprentissage — `Mudra.suiteStable`, posée par `AbilityRegistry` sur 133 techniques d'arts à signes sans mudras déclarés, « mudras: » d'abilities.yml prioritaire ; ShinobiAbilities : séance des autres techniques à mudras sur la suite fixe ; aucune nouvelle clé, `config.yml` et `mudras.yml` du serveur **inchangés** ; ShinobiSense **non redéployé**) ; avant : **ShinobiCore et ShinobiAbilities du 15/11** (`e3fe307` : module `mudra/` de ShinobiCore — canal `reborn:mudra`, portes scellées (dalle posée par le staff, suite de 2 à 12 signes, coulisse 3 s à moins de 6 blocs, état dans `plugins/ShinobiCore/mudras.yml`), `/porte` (permission `reborn.staff.portes`), suite masquée au journal des commandes ; **système livré éteint** (`/porte systeme on|off`, Admin, gardé au redémarrage) ; nouvelles clés `mudras.*` à leur valeur par défaut, `config.yml` du serveur **inchangé** ; ShinobiAbilities : le mini-jeu MUDRA ouvre la barre guidée si elle est disponible, sinon l'ancien ; ShinobiSense **non redéployé**) ; avant : **ShinobiCore, ShinobiCombat et ShinobiAbilities du 14/11** (`effbcea` : lot 5 — module `dojutsu/` de ShinobiCore (Byakugan décidé, payé 0,1 % de la réserve par seconde et coupé par le serveur, portée 50 blocs, signe des yeux à 12 blocs, `/sense dojutsu|byakugan` passent par lui ; nouvelles clés `dojutsu.byakugan.*` à leur valeur par défaut) ; saut chargé de ShinobiCombat (premier `config.yml` du plugin, `mobility.saut-charge.*`, créé au premier démarrage) ; ShinobiAbilities retire Voie du Flux, double saut et saut mural pendant le bond ; `config.yml` du serveur **inchangés** ; ShinobiSense **non redéployé**) ; avant : **ShinobiCore du 08/11** (`bd82491` : traces de pas en concentration, en mémoire seulement, perdues au redémarrage ; `/plaque halo` et couleur du halo des plaques ; nouvelles clés `concentration.traces.*` à leur valeur par défaut, `config.yml` et `etats.yml` du serveur **inchangés**) ; avant : **ShinobiCore du 07/11** (`92e4f55` : plaques lues en concentration — canal `reborn:concentration`, `/plaque` (alias `/stele`, permission `reborn.staff.plaques`), outil Plaques du Poste de garde, `plaques.yml`, capacité `CONCENTRER` ; `c758bc0` : suppression de personnage durable (écritures numérotées et atomiques, `suppression: true` dans `player-ids.yml`, journal `PERSO_FANTOME_PURGE`) et staff avec réservation de douane aiguillé comme candidat ; nouvelles clés `concentration.plaques.*` à leur valeur par défaut, `config.yml` et `etats.yml` du serveur **inchangés** — `etats.yml` du disque sans `CONCENTRER`, les cas critiques sont revérifiés en dur par le code) ; avant : **ShinobiCore du 03/11** (merge de `feature/lot2-ketto` : Game Plan n° 17 lot 2, `/narration` (alias `/narrer`, permission `reborn.staff.narration` donnée au Helper et au mode animation ; droits réels vérifiés à l'envoi), canal `reborn:narration` protocole v1 avec repli en tchat italique sans le mod, rattrapage à la connexion, outil « Narration » du Poste de garde, « nametag » dans les textes ; aucune nouvelle clé de config, `config.yml` du serveur inchangé) ; avant : **ShinobiCore et ShinobiRadio du 01/11** (`2fd727a` : Game Plan n° 17 lot 1, VoixService, /me par paquet dédié, portées Plasmo Voice, voix à terre, outils staff voix ; nouvelles clés à leur valeur par défaut ; Plasmo Voice `config.toml` : portées 8 / 24 / 64, défaut 24, icônes masquées en parlant et en sourdine, ancien en `config.toml.bak`) ; avant : ShinobiCore du 26/10 (`ae36935` : douane en jeu, verrous de création côté serveur, synchro des personnages vers l'API par route signée ; config.yml du serveur **remplacé le 26/10** par celui du jar : l'ancien avait été écrasé à l'arrêt après une édition illisible, réglages manuels depuis août perdus ; `reborn.server-id: dev`, secret du jeu posé, synchro des personnages active, 35 envoyés) ; avant : ShinobiCore du 24/10 (`b159cd4` : demandes porter / fouiller avec accord, masques et identité inconnue, faim punitive du Game Plan n°4, nouvelles clés à leur valeur par défaut, `etats.yml` complété depuis le jar) ; avant : ShinobiCore du 19/10 (`820287f` : couleur d'aura réservée au staff, futur article RBCoins ; `7eaec5c` : couleur d'aura par personnage, teinture du bandeau, coupes live et sourcils) ; **ShinobiAbilities, ShinobiCombat, ShinobiTail, ShinobiLearning et ShinobiRadio du 18/10** (`f068b4f` : EtatService en 3 couches avec `etats.yml` créé au premier démarrage, prison / menottes / entrave, /etats, halo de méditation `meditation.halo`, coup de garde à la parade, fouille en sacoche RP). Avant : ShinobiCore du 16/10 (`fe83df7` : effet de nature du Test de la Feuille visible des autres ; `aed88df` : lire une missive à la volière sans la prendre ; `7c4ef05` : cloche sans délai ni anti-spam à partir d'un grade, défaut Commandant Jōnin ; `a0c79ed` : factions et sections, cloche d'annonces, volières et missives, journaux FACTION et MISSIVE ; avant : `b5bf568` personnages gérés depuis le Poste de garde) ; ShinobiAbilities du **15/10 soir** (`099ac90` : souffle discret de la course de chakra, clés `mobility.naruto-run.souffle-*` ; avant : `7b4f214` boutiques, /meteo blizzard|tempetesable, MARCHE_EAU) ; ShinobiCombat, ShinobiTail, ShinobiLearning et le nouveau **ShinobiRadio** du **15/10** (`17397e3` : journal universel, commandes staff, allures, KO v2, états du joueur, nourriture, entreprises, monnaie et banque, radio en escouades) ; plugin serveur **PlasmoVoice 2.1.17** (2.1.14 en `.bak`) ; pack Nexo nourriture (14/10) puis monnaie + testament + oreillette (15/10), bandeau teintable (18/10 : `reborn_cosmetiques_ninja.yml`, `bandeau.json`, `texturebandeau.png`) ; communication (16/10 : `reborn_communication.yml`, cloche_village, perchoir_voliere, missive_scellee / descellee — provisoires, `/nexo reload all` à faire après redémarrage), parchemins + fiole d'œil du 13/10 ; ShinobiSense du 04/10 (**`ByakuganVision.java` non commité**) | `minecraft/shinobi/` | Déploiement SFTP manuel, redémarrage par l'utilisateur |
| Plugins **Shinobi** — serveur **prod** | ⚠️ non tracé précisément ; au 10/10 son ShinobiCore n'envoyait pas âge / taille / sexe | — | Inventaire à faire avant la mise en prod |
| `reborn-guardian` | **0.2.0-dev reconstruit pour la 26.3 (24/12)** ; **0.2.0-dev sur le serveur de dev depuis le 25/10** (secret dans `plugins/RebornGuardian/config.yml`, mode fermé par défaut, attestation vérifiée en jeu le 25/10 ; `server-id: dev` depuis le 26/10, jetons « serveur visé dev » vérifiés en jeu) ; **absent du dev avant cette date** (dev ouvert à tout compte Minecraft) ; prod : **à vérifier** | `minecraft/plugin-guardian` | Déploiement SFTP manuel |
| `reborn-ost-plugin` | **0.1.3-dev, reconstruit pour la 26.3 (24/12)** | `minecraft/plugin-ost` | Déploiement SFTP manuel |
| Plugins **tiers** — serveur **dev** | Nexo **1.31**, EssentialsX **2.22.1**, MagicSpells **4.0-Beta-20** (construit depuis la source officielle), EmoteCraft Paper **3.6.0-b.build.182**, ModelEngine **4.1.1**, MSModelEngine **1.1.2** ; inchangés : Plasmo Voice 2.1.17, Chunky 1.5.3, PlaceholderAPI 2.12.3 | — | Monde converti en 26.3 le 24/12 : il ne peut plus redescendre en 26.2. Sauvegarde d'avant faite par l'utilisateur le 24/12 |

> ⚠️ **Les tags `mods-v*` ne sont pas des marqueurs fiables** (certains pointent sur une version antérieure à
> celle publiée). Pour connaître la version livrée : le **manifest live** (`manifest-uploader get-manifest` ou
> `/v1/manifest/current`, authentifié).

---

## 3. Infrastructure

| Service | Adresse | Hébergeur |
|---|---|---|
| API | `https://api.reborn-rp.com/v1` (`/health` → `ok`) — `main` du 27/12 (`b4d80167` : créatures), déployé par l'utilisateur le 27/12. Avant : `39299ee7` (26/12 : voix de candidature en MP4 pour les Mac), `62efcec7` (25/12 : panel v3, 17 grades, console, double authentification) | VPS OVH (Gravelines), Docker + Caddy |
| Panel staff | `https://panel.reborn-rp.com` — **v3**, `main` du 27/12 (`b4d80167` : page « Créatures ») | même VPS |
| Serveur MC **build** (adresse principale du launcher) | `play.reborn-rp.com:27106` : les builders y construisent la carte ; cible « BUILD » du sélecteur staff du menu (hôte : `REBORN_SERVER_HOST` du `.env`, intégré au launcher à la publication — launcher 0.3.50 pour que le staff y retourne) ; la prod sera le dev une fois prêt (décision du 26/10) | Minestrator |
| Serveur MC **dev** | port de jeu 25606 (hôte dans le `.env` : `REBORN_SERVER_DEV_HOST`) ; **pré-prod** (devient la prod une fois prêt, décision du 26/10) ; API : `REBORN_SERVER_IDS=prod,dev`, « Mes personnages » lit `dev` | Minestrator |
| Postgres + Redis | internes au VPS, jamais exposés | Docker |
| Bot Discord | conteneur `bot`, webhooks sur `:3001` | même VPS |
| Dépôt | `github.com/OMZBRK/reborn-roleplay` (**public**) | GitHub |

- Secrets de prod : `/opt/reborn/.env.prod` (VPS) + `secrets/` (machine locale, jamais commité). Liste :
  [`operations/MAINTENANCE.md`](./operations/MAINTENANCE.md) §12.
- **Plugins Paper** : déploiement **SFTP** (dev : mot de passe dans le gestionnaire d'identification Windows,
  entrée `reborn-sftp-dev`) ou panel Minestrator ; **redémarrage manuel** par l'utilisateur (pas de rechargement
  à chaud). Recette : [`operations/PUBLICATION.md`](./operations/PUBLICATION.md) §3.
- Le dépôt étant public, l'adresse IP des serveurs ne figure plus ici.

---

## 4. Modpack — deux manifests

| Manifest | Pour qui | Contenu |
|---|---|---|
| **Joueur** (`/v1/manifest/current`) | tous les joueurs | ~19 mods + les pistes OST (`reborn/ost/<catégorie>/*.ogg`) |
| ~~**Builder**~~ (`secrets/builder-manifest-signed.json`) | plus utilisé par le launcher depuis 0.3.41-0.3.42 : pack unifié, le staff rejoint le serveur build par le sélecteur BUILD / DEV du menu | Axiom (staff seulement) est dans le pack de base |

Modpack joueur (26.3) : **requis** `fabric-api`, `fabric-language-kotlin`, `sodium`, `sodium-extra`, `lithium`,
`entityculling`, `yet_another_config_lib_v3`, `entity_texture_features`, `plasmovoice` 2.2.1, `emotecraft` 3.6.0,
`PlayerAnimationLibMerged` 1.3.1, `BendableCuboidsMerged` 2.2.0, `reborn-hud`, `reborn-integrity`, `reborn-ost`,
`reborn-combat` ; **optionnels** `firstperson`, `iris`, `zoomify`, `NoChatReports`, `entity_model_features`,
`DistantHorizons`, `skinlayers3d`, `ferritecore`, `Axiom` (staff). Liste exacte : `scripts/modpack-26.3.json`.

- Les pistes OST sont livrées **par le manifest**, pas dans un jar. `reborn-hud` pèse ~30 Mo.
- `secrets/manifest-signed.json` peut être périmé : partir du **dernier** `manifest-signed-v*.json` ou du live.
- ❓ À vérifier : l'existence réelle de deux manifests distincts (un modpack unifié a été évoqué en septembre).

---

## 5. Périmètre du monorepo

```
reborn-roleplay/
├── apps/
│   ├── launcher/   Tauri 2 + React 19 + TS — client desktop
│   ├── api/        NestJS 11 + Prisma + Postgres + Redis (préfixe /v1)
│   ├── admin/      Next.js — panel staff (dashboard, whitelist, tickets, joueurs, audit, anomalies,
│   │               inbox, oral-slots, wiki, fichiers scopés par grade, 2FA, abilities)
│   └── bot/        discord.js v14 (ESM) — slash commands + serveur HTTP :3001
├── packages/       manifest-signer (TS), manifest-uploader (Rust), shared-types, ability-compiler,
│                   modrinth-sync
├── minecraft/
│   ├── mod-hud/            Fabric client — TOUTE l'interface Reborn
│   ├── mod-integrity/      Fabric client — attestation play-token au JOIN
│   ├── mod-ost/            Fabric client — lecture Ogg Vorbis + OpenAL
│   ├── plugin-guardian/    Paper — vérifie le play-token
│   ├── plugin-ost/         Paper — diffusion OST + zones + late-join
│   ├── shinobi/            7 plugins Paper (Maven) : Core, Abilities, Combat, Learning, Radio, Sense, Tail ;
│   │                       + CombatPont (classes fusionnées dans RebornCombat, pas un plugin)
│   └── server-config/      modèles server.properties, MagicSpells, Nexo
├── tools/          bbforge (modèles 3D par code), blockbench-handpaint, blockbench-reborn-compositor,
│                   claude-hooks, combat-adapter, map-render, ui-art
├── scripts/        publish-launcher.ps1, publish-launcher-mac.ps1, regler-secrets-github.ps1,
│                   publish-mod-manifest.ps1, publier-jars-manifest.ps1, basculer-manifest-26.3.ps1 (usage unique)
├── infra/          docker-compose (dev + prod), Caddy
└── docs/           cf. docs/README.md
```

Les plugins Shinobi ont eu un dépôt séparé (`ShinobiReborn`) ; **la copie de ce dépôt fait autorité**
([ADR 0003](./adr/0003-shinobi-dans-le-monorepo-deux-trains-de-release.md)).

---

## 6. Deux trains de release

| Train | Contenu | Chemin |
|---|---|---|
| **Jeu** | mods clients + plugins Paper | manifest signé (auto-update du launcher) + SFTP / panel Minestrator |
| **Web** | `apps/api`, `apps/admin`, `apps/bot` | `git pull` + `docker compose up -d --build` sur le VPS, depuis `main` |

Jamais dans le même commit. Détails : [`operations/PUBLICATION.md`](./operations/PUBLICATION.md).

---

## 7. Ce qui est livré et jouable

**Launcher et web** — auth Microsoft (App ID approuvé, [ADR 0001](./adr/0001-microsoft-app-approval-required.md)),
liaison Discord, auto-update Ed25519, manifest signé + purge stricte des mods, whitelist et tickets avec pont
Discord bidirectionnel, Rich Presence, panel staff (dont gestionnaire de fichiers par grade et éditeur de
techniques), bot Discord, détection automatique des mises à jour de mods (modrinth-sync).

**En jeu** (mod + plugins) :
- **Interface** entièrement dans la DA Reborn : menu principal, Échap « Tokonoma », réglages, fiche shinobi
  « lanternes célestes » (K), sacoche « inrō », échoppe, carte du monde (M), chat en panneau, éditeur de HUD,
  viseur, caméra, mode photo et galerie, noms au-dessus des têtes (4 styles), tab list RP.
- **Personnages** : sélection et création en scène, apparence composée, âge et taille.
- **Progression** : 6 stats, XP invisible (1 niveau = 1 point), 9 grades RP (`/grade`), Mérite.
- **Combat et mouvement** : Reborn Combat (7 styles sur L, garde et parade, esquive, coups lourds, techniques de nature
  payées en chakra, arbre par personnage — [`gameplay/COMBAT_ARMES.md`](./gameplay/COMBAT_ARMES.md)) ; M1 et garde Reborn au
  mur ; Naruto run, dash, double saut, saut chargé, voies de mobilité ; Byakugan.
- **Apprentissage** : parchemins par rang, bibliothèques à tirage, séances (+ concentration du chakra sur le dev).
- **KO et mort RP** : PV persistants hors terrain d'entraînement, à terre / inconscient / hôpital, ATA, soins
  (paume, bandages, `/soigner`), menu d'interaction sur les corps, RPK validée par le staff puis exécutée, scène de
  mort.
- **Staff** : Poste de garde (F7) avec Infirmerie ; narration au centre de l'écran (`/narration`, outil « Narration »).
- **Ambiance** : météo visuelle, OST contextuelle, emotes RP (EmoteCraft) distribuées par le serveur.
- **Sécurité** : attestation play-token.

**En cours** : voir [`CHANTIERS.md`](./CHANTIERS.md).

---

## 8. Rôles

**Web (panel / API)** : `PLAYER` < `WHITELISTED` < `HELPER` < `MODERATOR` / `WHITELIST_REVIEWER` <
`MODELISATEUR` / `DEVELOPPEUR` < `ADMIN` < `OWNER`. `LAUNCHER_BETA_GATE=HELPER` réserve la connexion au staff
(beta fermée). Modélisateur et Développeur ouvrent des périmètres du gestionnaire de fichiers
([`staff/NEXO_STAFF_GUIDE.md`](./staff/NEXO_STAFF_GUIDE.md)).

**En jeu (Poste de garde)** : `reborn.staff.helper` < `.modo` < `.admin` < `.owner` (permissions, pas encore
synchronisées avec le web) — [`staff/GUIDE_STAFF_EN_JEU.md`](./staff/GUIDE_STAFF_EN_JEU.md).

---

## 9. Monnaies

| Monnaie | Obtention | Usage |
|---|---|---|
| **Ryo** | gagnée en jeu | échoppe (tenues, cartes), consommables |
| **RBCoins** | achetée (Stripe, v1.1) ou Bug Bounty, récompenses d'activation | cosmétiques premium |

Colonne `rbCoinBalance` en base (ex-`zkCoinBalance`, renommée le 01/10 — migration appliquée au prochain
déploiement web). Le solde RBCoins affiché dans l'Échap est encore celui des ryo. [ADR 0006](./adr/0006-monnaies-ryo-et-rbcoins.md).

---

## 10. Boards

Trello public et Miro staff : [`pilotage/BOARDS.md`](./pilotage/BOARDS.md).

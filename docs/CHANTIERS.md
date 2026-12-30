# Tableau de bord des chantiers

> **Le document à lire en premier pour savoir où on en est.** Un chantier par section : son état, ce qui est
> fait (avec le lien vers la fiche détaillée), ce qui reste, ce qui attend une décision. **Mis à jour le
> 2026-10-13** après la consolidation de toutes les sessions de travail (8 septembre → 12 octobre).
>
> Légende : ✅ fait et en service · 🟢 fait, à tester en jeu · 🟡 en cours / partiel · ⏳ pas commencé ·
> ❓ décision attendue de l'utilisateur · ⏸️ mis de côté · ⚠️ point de vigilance
>
> Le **présent technique** (versions, adresses) est dans [`ETAT_DES_LIEUX.md`](./ETAT_DES_LIEUX.md), le **plan**
> dans [`ROADMAP_BETA_2026.md`](./ROADMAP_BETA_2026.md), le **pourquoi** des décisions dans
> [`pilotage/DECISIONS.md`](./pilotage/DECISIONS.md).

---

## 0. Où en est-on — en une minute

- **Cap : bilan du 15 janvier 2027, puis Alpha 1 à Konoha** (nouveau calendrier, [`ROADMAP_BETA_2026.md`](./ROADMAP_BETA_2026.md) §0 bis).
  Où en est chaque système, quatre séances d'essai et les décisions à prendre : [`pilotage/BILAN_ALPHA_1.md`](./pilotage/BILAN_ALPHA_1.md).
- 🟢 **Modèles, armures, teinture et outil de placement (30/12)** — `reborn-hud` 0.6.0, ShinobiCore et le pack Nexo, **posés ensemble
  sur le dev le 30/12** (manifest 3.2.10). 68 objets : 10 armures (Madara, Hashirama, Tobirama, gilets et tenues de Konoha), 29 armes, 13 masques, sceaux,
  décoration, cape, colliers. L'armure se met au clic droit, suit le corps, plie aux coudes et aux genoux, et se voit sur les autres
  joueurs ([`gameplay/INVENTAIRE_ET_COSMETIQUES.md`](./gameplay/INVENTAIRE_ET_COSMETIQUES.md) §3 bis). **Les couleurs se choisissent comme
  celle du bandeau** : trois armures et l'éventail se teignent dans la sacoche, 35 couleurs proposées (13 pour l’éventail) et une couleur libre (§10 bis).
  « Repositionner » est refait : poignées sur l'objet, Annuler, emplacements tout prêts, « Par défaut pour tous » pour le staff
  (§10 ter et quater). Au passage, le jeu ne plante plus en quittant depuis un serveur, et l'arrêt net pendant le chargement du pack,
  déjà là avant, est plus rare sans avoir disparu ([`technique/MIGRATION_26.3.md`](./technique/MIGRATION_26.3.md) §3). **Reste** : deux
  vrais joueurs, un petit PC, un pack de shaders, cet arrêt net, et la protection des armures à décider.
- 🟢 **Ménage du code et petits défauts (28/12)** — **en ligne depuis le 29/12** (serveur dev et panel). MagicSpells sort des plugins et du
  panel. Le mode de jeu du serveur est rendu après un KO, `/staff build`, le mode examinateur et la douane (avant : survie ou créatif).
  Plus de vol gardé après un mode staff pris en construction. Moins de travail sur le fil principal : `ko-state.yml` et `ata-state.yml`
  s'écrivent à part, un seul enregistrement du personnage par mise à terre. Un KO sans personnage ne bloque plus l'enregistrement.
  Panel : fichiers jusqu'à 8 Mo, écritures l'une après l'autre, journal en une seule chaîne. **Reste** : l'essai à plusieurs.
- 🟢 **Discord communautaire en rouge (28/12)** — posé : icône, avatar du bot (commun avec le Discord staff), douze couleurs de rôles, six
  messages fixes ([`operations/DISCORD_JOUEURS.md`](./operations/DISCORD_JOUEURS.md)). L'image d'arrivée est partie avec le
  déploiement du bot du 29/12.
- 🟢 **Demandes du staff, lot 1 (27/12)** — **serveur build toujours en créatif** : plugin `RebornBuild` 1.0.0, posé à la main sur le
  build seulement ([`README`](../minecraft/plugin-build/README.md)). **Jetons dans le Poste de garde** : F7 › Outils › Jetons, dès
  Modérateur, chaque don au journal ([`gameplay/EMPLACEMENTS_TECHNIQUES.md`](./gameplay/EMPLACEMENTS_TECHNIQUES.md),
  [`staff/GUIDE_STAFF_EN_JEU.md`](./staff/GUIDE_STAFF_EN_JEU.md)). **Cosmétiques** : aucun nouveau fichier reçu ; il manque un modèle
  à `masque_anbu` et `bandeau_konoha`, vendus en boutique sans rien à porter.
- 🟢 **Demandes du staff, lot 2 : le panel (27/12)** — **Transferts** : s'envoyer des fichiers entre membres du staff, effacés quand
  chacun les a récupérés ou au bout de 7 jours. **Avancées** : sur quoi chacun travaille, avec ses réalisations en miniature
  ([`design/PANEL_V3.md`](./design/PANEL_V3.md) §2). Essayés avec une vraie base et plusieurs grades dans un vrai navigateur.
  En ligne depuis le 28/12 ([`operations/MAINTENANCE.md`](./operations/MAINTENANCE.md) §11 ter). **Reste** : le premier vrai message
  privé du bot.
- 🟢 **Carte du panel (27/12)** — le monde vu du ciel dans le panel, pour poser météo, lumières invisibles et créatures en cliquant :
  c'est le panneau de gestion de Reborn Light et de notre météo. Page essayée avec la vraie API, partie jeu avec un vrai serveur
  (`RebornConsole` 1.2.0, ShinobiCore), lampes et zone de pluie vues de nuit dans le vrai jeu, en lumière Normale et Améliorée
  (`reborn-light` 1.4.0-r2) ([`design/PANEL_V3.md`](./design/PANEL_V3.md) §6.6,
  [`technique/CONSOLE_SERVEUR.md`](./technique/CONSOLE_SERVEUR.md) §7, [`technique/LUMIERES_POSEES.md`](./technique/LUMIERES_POSEES.md)).
  En ligne depuis le 28/12 (`reborn-hud` 0.5.7, manifest 3.2.7). **Reste** : dessiner la vraie map, et l'essai avec des joueurs connectés.
- ⏸️ **Rôles et permissions en jeu (27/12)** — planche de conception livrée, rien de codé : **mis de côté** par l'utilisateur le 28/12.
- ⏳ **Sons et effets sonores trop agressifs** (retour du staff, 27/12) — à reprendre, hors du lot en cours.
- 🟢 **Apprentissage des affinités (27/12)** — Katon, Suiton, Raiton, Doton et Fūton s'apprennent par une vraie épreuve : canaliser,
  composer, maîtriser l'élément. Livrée par le développeur de l'apprentissage, relue, allégée et jouée de bout en bout dans le vrai
  jeu. Demande la barre de mudras (`/porte systeme on`) ; essai sans enjeu : `/parchemin epreuve katon D`. **Reste** : l'essai avec
  des joueurs, la difficulté des rangs A et S ([`gameplay/APPRENTISSAGE.md`](./gameplay/APPRENTISSAGE.md) §4.2).
- 🟢 **Fluidité du jeu (26/12)** — `reborn-hud` 0.5.6 : météo jusqu'à deux fois plus rapide sans changer d'aspect, qualité « Petit PC »,
  30 images par seconde quand le jeu est derrière une autre fenêtre, jar de 13 Mo au lieu de 31. Distant Horizons reste le premier
  coupable des lenteurs ([`technique/MOD_HUD.md`](./technique/MOD_HUD.md) §1 duodecies). **Reste** : mesurer en ville, avec des joueurs.
- 🟡 **Lumière à quatre niveaux (28/12)** — le mod Reborn Light, livré à tous et **éteint** : « Normale » ou « Améliorée » dans
  Paramètres › Graphismes. **En ligne depuis le 29/12** (`reborn-light` 1.4.0-r3 et `reborn-hud` 0.5.8, manifest 3.2.8) : « Complète » et « Cinéma »,
  avec nuages en relief, pluie et neige détaillées, sol mouillé, eau vivante et éclairs ramifiés. Le serveur décide toujours de la
  météo, et on voit aussi loin dans toutes les lumières. Sur une puce Intel en 1600 × 900, sans Distant Horizons : 57 à 81 images
  par seconde en Complète selon le moment, 39 à 54 en Cinéma. Rien sur Mac Intel
  ([`technique/LUMIERE.md`](./technique/LUMIERE.md)). **Reste** : carte Nvidia ou AMD, et deux joueurs sur le vrai serveur.
- 🟢 **Créatures dans le panel (26/12)** — sanglier et loup blanc, posés et réglés depuis la page « Créatures » : placer, retirer,
  apparitions automatiques par habitat, zones interdites, plafonds. Livrées **en pause, aucun monde autorisé**. 30 créatures
  coûtent moins que 30 cochons sur une puce Intel. **Reste** : l'essai à deux joueurs et
  les dégâts à régler ([`technique/CREATURES.md`](./technique/CREATURES.md) §9).
- 🟢 **Panel staff v3 (25/12)** — nouvelle navigation, huit grades de plus, console des serveurs, page « Équipe et grades », téléphone.
  Deux relectures de sécurité, essai avec une vraie base et un vrai serveur. **En ligne** depuis le 25/12
  ([`operations/MAINTENANCE.md`](./operations/MAINTENANCE.md) §11 bis).
- 🟢 **Launcher, style « Affiches » (28/12)** — 0.5.0 **publiée le 29/12** (Windows ; Mac encore en 0.4.3) : toutes les pages
  refaites, aucune fonction en moins ([`technique/LAUNCHER_INTERFACE.md`](./technique/LAUNCHER_INTERFACE.md) « Le style Affiches »),
  barre latérale du launcher d'origine, rétractable. **0.5.1 prête, à publier** : Mods, Règlement, Lore, Patch Notes, Documentation
  et Boutique reprennent l'agencement d'origine, la Boutique ne vend que des RBCoins, les tickets se lisent d'un coup d'œil
  (demandes du 29/12). 6 501 contrôles réussis avec des données de démonstration, dans un navigateur. **Reste** : l'essai du vrai
  launcher, la publication Windows et Mac, puis les corrections de fluidité (0.5.2).
- ✅ **Launcher plus léger (27/12)** — 0.4.3 publiée, Windows et Mac. Accueil de 4,7 % à 0,7 % du processeur, de 6,9 % à 0,4 % une fois
  réduit ; la page dort quand la fenêtre est cachée ; Distant Horizons et les shaders sont signalés comme lourds
  ([`technique/LAUNCHER_INTERFACE.md`](./technique/LAUNCHER_INTERFACE.md)). Reste : le retour d'un joueur sur puce intégrée AMD.
- ✅ **Launcher sur Mac (26/12)** — 0.4.2 publiée en même temps que Windows, deux fichiers : Mac M1 et plus récent, Mac Intel.
  Essayée par l'utilisateur sur un Mac M1 : connexion, partie, vocal. **Pas encore vu par un joueur** : un Mac Intel, et la
  mise à jour depuis la 0.3.40. Pas de compte Apple : « Ouvrir quand même » à la première ouverture
  ([`operations/RELEASING.md`](./operations/RELEASING.md) « La suite de commandes », [guide joueur](./guides/INSTALLER_SUR_MAC.md)).
- 🟢 **Emplacements de techniques (24/12)** — huit techniques par personnage, posées dans la fiche hors combat ; les techniques de
  nature du combat s'apprennent par parchemin ou professeur. Publié sur le dev le 24/12 (`reborn-hud` 0.5.2, manifest 3.2.2) et
  **allumé sur le dev** le soir même (`/emplacements systeme on`). **Suite (25/12)** : emplacements de **tous rangs**, **aucun
  délai**, un jeton pour remplacer ; rangs D à S confirmés ; publié sur le dev (`reborn-hud` 0.5.3, manifest 3.2.3). Reste
  l'essai à deux joueurs ([`gameplay/EMPLACEMENTS_TECHNIQUES.md`](./gameplay/EMPLACEMENTS_TECHNIQUES.md) §7-§8).
- 🟢 **Mascotte (25/12)** — la grenouille en tenue rouge Reborn, dans le launcher **0.4.1** : Règlement et Lore en grand et animée,
  Boutique, Documentation, Feed, Shaders, carte, tickets, pages vides et erreurs. Images faites par code (`tools/mascotte`,
  « `python -X utf8 scenes.py` »). Publié dans le launcher 0.4.1. Reste à lui choisir un **nom** (Volute, Brume ou Nuë).
  Côté développeurs du combat : une page, [`technique/AJOUTER_UNE_TECHNIQUE.md`](./technique/AJOUTER_UNE_TECHNIQUE.md).
- ✅ **Combat : conflits nettoyés (24/12)** — une action par touche (recharge sur V, voix sur F10, garde et parade réunies,
  esquive et dash réunis) ; course de chakra et saut chakraïque avec un style ; la recharge du combat remplace la méditation,
  qui reste à part dans son menu. `reborn-hud` 0.5.1, `reborn-combat` 2.45.0-r2, RebornCombat 1.32.0-r2, ShinobiCore,
  ShinobiAbilities, ShinobiCombat : **ensemble**, publié sur le dev le 24/12 (manifest 3.2.1), « ça marche bien » le soir même ([`gameplay/COMBAT_ARMES.md`](./gameplay/COMBAT_ARMES.md) §3).
- 🟢 **Combat 1.209 / 2.248 (29/12)** — grosse livraison du développeur du moteur : style **Kenjutsu lourd**, 28 techniques, endurance qui
  se paie en frappant, 5 Suiton remplacées. Elle ne contient pas le travail du second développeur (Jūken, Uchiha, tomoe) : l'outil
  **assemble les deux** ([`technique/INTEGRATION_COMBAT.md`](./technique/INTEGRATION_COMBAT.md) §1.1 et §4.5). Côté Reborn : catalogue, rangs,
  touches rendues et HUD prêts (`reborn-hud` 0.5.9, ShinobiCore). **Publié sur le dev** : mods le 29/12 (manifest 3.2.9),
  plugins le 29/12 (RebornCombat 1.209.0-r2), après des essais sur un serveur local. **Reste** : l'essai à deux
  ([`gameplay/COMBAT_ARMES.md`](./gameplay/COMBAT_ARMES.md) §7) et à trancher (§8) : les prix, l'endurance.
- 🟢 **Combat 1.74 / 2.90 (25/12)** — la livraison du développeur, tissée avec Reborn : nouveau style **Kenjutsu**, trois
  techniques **Jūken** (Hyūga), **Sharingan**, Copie et Boule de Feu Suprême (Uchiha), adversaires d'entraînement (staff). Le tout
  paie notre chakra, suit notre KO, nos états, le duel et les emplacements. **Joué sur un serveur local, un vrai client contre des
  adversaires simulés ; publié sur le dev le 25/12.** Part **en un seul bloc** : `reborn-hud` 0.5.4, `reborn-combat` 2.90.0-r3, RebornCombat
  1.74.0-r3, ShinobiCore. L'ancien `config.yml` du serveur convient : une clé absente prend la valeur du jar.
  **Reste** : les essais à deux vrais joueurs ([`gameplay/COMBAT_ARMES.md`](./gameplay/COMBAT_ARMES.md) §7, 18 à 36), et à trancher (§8) :
  Boule de Feu Suprême (51 PV), rang S à 15 000 de chakra, Royaume
  Cauchemardesque fermé, comment gagner un stade de Sharingan. Points à corriger chez le développeur :
  [`technique/INTEGRATION_COMBAT.md`](./technique/INTEGRATION_COMBAT.md).
- 🟢 **Kaminari ouverte aux joueurs (29/12)** — tranché : la foudre noire du combat 1.209 est du **Raiton**, même affinité et même
  apprentissage. Les cinq anciennes Suiton ne reviennent pas, le corps à corps ne s'apprend pas pour le moment. RebornCombat **1.209.0-r2** et
  ShinobiCore, à poser ensemble ; mod inchangé (2.248.0-r1). **Publié sur le dev le 29/12**, après des essais sur un serveur local, joueur simulé. **Reste** : l'essai 50 de
  [`gameplay/COMBAT_ARMES.md`](./gameplay/COMBAT_ARMES.md) §7. Du 1.209, il ne reste à trancher que les prix et l'endurance (§8).
- 🟢 **Radio, trois défauts corrigés (24/12)** — clic droit pour mettre l'oreillette ; exclure un membre ne coupe plus un
  autre porteur du même numéro ; un exclu voit « aucune escouade » au lieu de « oreillette exclue ». ShinobiRadio seul, publié sur le dev le 24/12 (manifest 3.2.1), à
  essayer à deux ([`gameplay/RADIO.md`](./gameplay/RADIO.md) §3-§4).
- 🟡 **Reborn Combat et passage en 26.3 (23/12/2026)** — publié le 24/12 (manifest 3.2.0). Le nouveau combat
  (styles, garde, parade, techniques) remplace nos M1 et utilise notre chakra et notre KO
  ([`gameplay/COMBAT_ARMES.md`](./gameplay/COMBAT_ARMES.md), [`technique/INTEGRATION_COMBAT.md`](./technique/INTEGRATION_COMBAT.md)) ; mods, launcher et
  plugins portés ([`technique/MIGRATION_26.3.md`](./technique/MIGRATION_26.3.md)). **Attend** : essais à deux joueurs ([`gameplay/COMBAT_ARMES.md`](./gameplay/COMBAT_ARMES.md) §7), points à trancher (§8). L'essai en un double-clic du 23/12 a fait trouver et corriger deux défauts : ShinobiCore ne démarrait plus avec l'heure fixe, et un joueur attaqué à mains nues ne pouvait plus sortir son arme.
- **Date de référence : 17 octobre 2026.** Sprint 1 prolongé (décision : le finir avant le Sprint 2).
- **Game Plan Reborn : [`GAMEPLAN.md`](./GAMEPLAN.md), on avance point par point dans l'ordre RedLine** (§54 du Game
  Plan).
  - **n° 17, lot 1 — publié sur le dev et validé en jeu le 01/11** (`reborn-hud` 0.4.194, manifest 3.1.152, ShinobiCore + ShinobiRadio) : ancre de tête
    (tout ce qui flotte suit la tête rendue, à terre et pendant les émotes), nom au regard au lieu du pseudo permanent,
    bulle voix / frappe et `/me` **sans fond** posés sur la tête (masqués derrière un mur ou un joueur plus proche),
    portées de Plasmo sur la touche H avec micro coloré, chuchoté imposé à terre, couper / rétablir la voix au Poste de
    garde ([`technique/MOD_HUD.md`](./technique/MOD_HUD.md) §9-§10, [`technique/PLUGINS_REFERENCE.md`](./technique/PLUGINS_REFERENCE.md)
    §4 quater.1). ✅ Validé en jeu par l'utilisateur le 01/11. ❓ Douane :
    `douane.voix.couper` passe-t-il par `vmute` ? Ensuite lots 2 à 5 (HUD bas-droite et OST, Échap et touches,
    concentration, saut / Byakugan / arbres et murs).
  - **n° 17, lot 2 « reprises Ketto » — validé par l'utilisateur le 02/11, publié sur le dev le 03/11, validé en jeu le 05/11** (`reborn-hud` 0.4.195 manifest 3.1.153, `reborn-ost` 0.2.6 manifest 3.1.154, ShinobiCore ; branches `feature/lot2-ketto` et `feature/lot2-narration` fusionnées) : **narration du staff** au centre de l'écran (`/narration`, alias `/narrer`, outil « Narration » du Poste de garde ; plein écran, blanc pur, **Philosopher Bold**, variante V2 « Titre droit », vignette douce sous le HUD, 3 lignes par page, fondus d'opacité seuls 0,6 s / 0,7 s mesurés sur les vidéos de référence ; repli en tchat italique sans le mod), allure **stèle** distincte (Alegreya Sans Bold Italic, 340 px en 1080p) prête pour la concentration du lot 4, masquée pendant une narration, moteur de texte maison « TexteRaster » (FreeType, polices OFL, crénage `.kern`), lecteur OST en haut à droite (variante B, titre = catégorie de la piste ; `reborn-ost` 0.2.6 publie l'état de la lecture et n'embarque plus le seed de 71 Mo), colonne bas-droite (qui parle, notifications sans voile, rappels de touches), renommage « nametag » du nom au-dessus de la tête (« plaque » = plaques du monde, lot 4). Fiches : [`technique/MOD_HUD.md`](./technique/MOD_HUD.md) (`recit/`, `ui/TexteRaster`), [`technique/PLUGINS_REFERENCE.md`](./technique/PLUGINS_REFERENCE.md) §4 bis.3 bis ; décisions des 01 et 02/11. 🟢 À tester en jeu après le redémarrage du dev (narration à deux comptes, OST, bas-droite). Ensuite lots 3 à 5 (Échap et touches, concentration, saut / Byakugan / arbres et murs).
  - **n° 17, lot 3 « Échap et touches » — maquettes e5 / o2 validées le 05/11, codé et validé en captures le 05/11, publication sur le dev préparée** (`reborn-hud` 0.4.196) : **Échap** = colonne de Ketto (PAUSE, Continuer, Personnage, Paramètres, Signaler, Poste de garde, Quitter, pied « Échap Retour ») + cartes à la Zenkai dans notre kit : **Boutique en vitrine** (illustration, enseigne, solde de RBCoins seulement ; le clic ouvre la boutique ; « Bientôt » fermée), **Récompenses en bande** (5 charmes, versement), **Stream / Dev blog / Discord** en petites cartes qui redirigent (Discord = membres) ; jeu flouté derrière. **Paramètres** au format de Ketto avec notre look : 5 onglets (Commandes, Interface, Audio, Graphismes, Compte), sous-liste, « Réinitialiser la section », **Taille des menus Reborn** (Automatique / Petite) ; les options de Minecraft renvoient ici. **Touches** : Concentration **Y** (sans effet avant le lot 4), Couper le micro **I**, touches de **Plasmo fusionnées** avec les nôtres (`keybind/TouchesPlasmo`, `voice/PlasmoTouches`), **migration 4** (touches vanilla inutiles masquées, micro Plasmo AZERTY corrigé, échange Dégainer / Concentration en QWERTZ), écran des touches par catégories avec conflits. **Rappels** en bas à droite, déplaçables (panneau de l'éditeur replié côté opposé). **Macrons** dans ArcadePix (nametags). Maquettes et captures : `Maquettes/gameplan/17_lot3_echap_touches/` (`code/planche_lot3.png`). Reste côté web : `shop.open` et `rewards` dans `/menu/panel` (charmes « À faire » et minuteur approché en attendant).
  - **Oral à repasser (panel staff) — codé, déployé et testé le 01/11 (train web : API + panel, migration `20261101150000_oral_a_repasser`)** : « Faire repasser l'oral » sur la fiche du joueur ou de la candidature (motif visible du joueur, modèles clan / absence / test), « Lever », case « refaire aussi l'oral » à la remise à zéro ; launcher et jeu inchangés ([`gameplay/CANDIDATURE_ET_DOUANE.md`](./gameplay/CANDIDATURE_ET_DOUANE.md) §3.10). Captures : `Maquettes/panel/oral_a_repasser/`. ✅ Testé par l'utilisateur le 01/11 ; exigible par tout le staff qui relit les candidatures (tranché le 01/11).
  - **Recette du 17/10** (en jeu) : radio, boutiques, factions, cloche, volière et missives, marche sur l'eau, Test de
    la Feuille **validés** ; monnaie : bourse OK, **banque validée en jeu le 05/11**
    ([`operations/RECETTE_GAMEPLAY.md`](./operations/RECETTE_GAMEPLAY.md) §0).
  - **Prochains chantiers (validés à coder le 17/10)** : 1. **refonte des états du joueur**, étapes 1 à 9
    ([`technique/ETATS_JOUEUR.md`](./technique/ETATS_JOUEUR.md)) — **en cours** ; 2. ~~**coffres de section** puis
    **portes à clé** : verrou + clé seulement, une porte verrouillée se crochète ou se casse, **aucune zone
    inaccessible**, pas d'autres « zones de faction » ([`gameplay/FACTION.md`](./gameplay/FACTION.md) §11-§13)~~ — **mis de côté le 18/10** ([`gameplay/SERRURES_ET_COFFRES.md`](./gameplay/SERRURES_ET_COFFRES.md), proposition en réserve) ; effet visuel de méditation en cours (18/10).
    **Plus tard** : mécaniques propres à chaque section (FACTION §12). Modèles 3D : l'utilisateur les fait en parallèle.
  - **Publié le 16/10** (`reborn-hud` 0.4.185 → **0.4.188**, manifest **3.1.145**, ShinobiCore du 16/10) : fenêtre du
    jeu « 26.2* Reborn » + logo, cloche sans délai à partir d'un grade (0.4.185) ; course de chakra sur X seule, lecture
    sur place à la volière (0.4.186) ; Test de la Feuille v2 (0.4.187) puis v3, vraie main Minecraft au skin du joueur
    (0.4.188).
  - **Publié le 14/10** (`reborn-hud` 0.4.175, launcher 0.3.46) : Player ID (N° par personnage, `/pid`), accueil
    Microsoft + Discord, inventaire / ramassage F / aura de rareté / surcharge, duel consenti, derniers écrans en jeu.
  - **Publié le 14/10** (`reborn-hud` 0.4.176 → **0.4.178**, plugins Shinobi, pack Nexo nourriture) : journal universel
    (tout est tracé quel que soit le grade) + commandes staff RedLine ; Poste de garde v3 (volet + recherche) ; mode
    staff sans mécanique RP et mode animation ; allures marche / trot / sprint
    ([`gameplay/DEPLACEMENTS.md`](./gameplay/DEPLACEMENTS.md)) ; chaîne KO v2 (douleur, exécution par F, portage,
    agonie) ; correctifs urgents des états (étape 0 de [`technique/ETATS_JOUEUR.md`](./technique/ETATS_JOUEUR.md)) ;
    nourriture v3 et entreprises ([`gameplay/NOURRITURE.md`](./gameplay/NOURRITURE.md),
    [`gameplay/ENTREPRISES.md`](./gameplay/ENTREPRISES.md)) ; natures canoniques et Test de la Feuille refait.
    **En recette** : [`operations/RECETTE_GAMEPLAY.md`](./operations/RECETTE_GAMEPLAY.md).
  - **Publié sur le dev le 16/10** (`reborn-hud` 0.4.184) : **factions et sections** (volet J, socle F1-F4,
    [`gameplay/FACTION.md`](./gameplay/FACTION.md) §15), cloche du village et volières / missives par corbeau (ShinobiCore `communication/`,
    mod `communication/`, objets Nexo provisoires) — [`gameplay/CLOCHE_ET_MISSIVES.md`](./gameplay/CLOCHE_ET_MISSIVES.md) §10.
  - **Publié le 15/10** (`reborn-hud` **0.4.182**, `reborn-ost` 0.2.5, ShinobiCore) : carte des touches réduite (26 → 15,
    sans conflit, migration une fois, défauts selon le clavier AZERTY/QWERTZ) ([`technique/MOD_HUD.md`](./technique/MOD_HUD.md)
    §2) ; marche sur l'eau v8 (pli de la texture d'eau, fluide) ; gestion des personnages au Poste de garde (F7 › fiche ›
    Personnages, ancien `/character edit`, `/persoreset`, `/persosuppr` retirés) ([`gameplay/PERSONNAGES.md`](./gameplay/PERSONNAGES.md) §1 bis).
  - **Publié le 15/10** (`reborn-hud` **0.4.181**, ShinobiCore / ShinobiAbilities) : boutiques en jeu (tailleur à
    comptoirs par catégorie configurés par le staff, bazar ; carte BOUTIQUE de l'Échap vide en attendant les visuels)
    ([`gameplay/BOUTIQUES.md`](./gameplay/BOUTIQUES.md)) ; météo blizzard et tempête de sable (`/meteo`, zones,
    durée) + correctif du brouillard sous Sodium ; marche sur l'eau (capacité `marche_eau`, eau vanilla + ondes de pas,
    gouttes et sons) ([`gameplay/DEPLACEMENTS.md`](./gameplay/DEPLACEMENTS.md) §10) ; scène de chargement « nuit de
    pleine lune » sur tout le trajet vers le serveur, rien de Mojang, pack Nexo accepté sans confirmation
    ([`technique/MOD_HUD.md`](./technique/MOD_HUD.md) §8). Étude concurrente :
    [`etudes/CONCURRENCE_SHINODA.md`](./etudes/CONCURRENCE_SHINODA.md).
  - **Publié le 15/10** (`reborn-hud` 0.4.179 et correctif 0.4.180, nouveau plugin **ShinobiRadio**) : radio en escouades
    ([`gameplay/RADIO.md`](./gameplay/RADIO.md) §12) ; monnaie et banque — bourse-objet, guichet, virement, échange
    garanti, coffre à paliers, solde hebdomadaire, fouille à 30 %, testament
    ([`gameplay/MONNAIE_ET_BANQUE.md`](./gameplay/MONNAIE_ET_BANQUE.md)) ; lâcher / ramasser en créatif ; halo de
    rareté pixel art ; sacoche sans kanji. La voix radio se teste à 3 comptes sur le dev.
  - Objets 3D (bourse, oreillette, plats, cloche, corbeau…) modélisés par l'utilisateur dans Blockbench, en
    parallèle (provisoires dans le pack Nexo).
  - **Discord staff « RBN - STAFF »** : rework appliqué le 14/10 (rôles réseau, salons, permissions, bannières,
    messages en cadre) ; page « Discord » du panel staff et salon `build-updates` **déployés** (train web, 17/10)
    ([`operations/DISCORD_STAFF.md`](./operations/DISCORD_STAFF.md)). Boards Trello / Miro synchronisés le 17/10.
  - **Plus tard** : système de combat (décision du 14/10).
- **Livré les 12-13/10 (serveur dev)** — `reborn-hud` 0.4.170 → **0.4.174** + ShinobiCore / ShinobiAbilities + pack Nexo :
  - **Tous les menus au niveau de la « fiche shinobi »** (référence de rendu, DA §4.1-4.2) : fiche shinobi « portrait en
    scène » (remplace l'écran de stats), sélection / création de personnage (lac, lucioles, vrais blasons de clan,
    taille au cm, apparence en vignettes, pipette de couleur, 35 coiffures, accessoire bandeau de Konoha, ambiances),
    chirurgie des yeux, scène de mort, menu d'interaction, concentration (ensō A), bibliothèque, Poste de garde,
    Infirmerie, sacoche, chat, Échap (plein écran), échoppe, réglages, carte, tablist.
  - **Performance** : causes trouvées et corrigées (éléments GUI regroupés `LotGui`/`LotBlit`, monde non rendu derrière
    les écrans opaques, flou supprimé) — DA §6 règles 7-8.
  - **Chirurgie des yeux** complète côté serveur (`medic/yeux`, fiole d'œil Nexo, cécité, bandage).
  - **Bibliothèques v2** : 7 types, fonds + dépôt, journal, lecture sur place, **vol**, **secrets** paramétrables.
  - Scène de mort à 10 s, corps du mort portable, correctif du portage (corps en l'air).
  - Parchemins = rouleaux SNR servis par Nexo ; boîte à outils de style `minecraft/mod-hud/tools/style/`.
  - Études : benchmark NydoMod / Ninshu / serveurs RP (`etudes/`).
- **À tester en jeu** (deux comptes) : toute la recette [`operations/RECETTE_GAMEPLAY.md`](./operations/RECETTE_GAMEPLAY.md).
- **Dette ouverte** : `tools/bbforge/`, `tools/blockbench-handpaint/`, `ShinobiSense/ByakuganVision.java` et
  `scripts/publish-mod-manifest.ps1` (chantiers d'autres sessions) toujours non commités.

---

## 1. Sprint 1 — ce qu'il reste pour le clore

| Livrable du Sprint 1 | État | Détail |
|---|---|---|
| Design **Stats** | ✅ | 6 stats, option B (23/09) — [`gameplay/STATS_ET_PROGRESSION.md`](./gameplay/STATS_ET_PROGRESSION.md). **Passage à 4 stats décidé le 20/12, pas codé** |
| Design **Progression** | ✅ | Grades RP (9 grades, 08/10) + XP invisible → points de stats (10/10) |
| Design **Parchemins** | ✅ | Règles validées le 08/10 — [`gameplay/APPRENTISSAGE.md`](./gameplay/APPRENTISSAGE.md) |
| Design **KO / mort RP** | ✅ | Implémenté KO-1 à KO-7 — [`gameplay/KO_ET_MORT_RP.md`](./gameplay/KO_ET_MORT_RP.md) |
| Design **Faction Konoha** | ✅ | v3 validée le 16/10, socle publié (hud 0.4.184), **validé en jeu le 17/10** ; coffres de section et portes à clé mis de côté le 18/10 ; mécaniques par section plus tard — [`gameplay/FACTION.md`](./gameplay/FACTION.md) |
| Code `StatsService` | ✅ | En service depuis le 28/09 |
| `ProgressionLadder` (rangs + seuils XP) | ✅ remplacé | Les grades ne montent plus à l'XP ; l'XP donne des points de stats |
| **8 icônes de recharge** | 🟡 3/8 | Existent : dash, double saut, saut de chakra. **Demandées à l'utilisateur** (il les dessine) : `combat.png`, `course_chakra.png` (32×32, frames empilées verticalement, `mod-hud/src/main/resources/assets/reborn/textures/gui/ability/`). Restent du plan : dodge, block, katon-D, suiton-D, doton-D, fūton-D |
| **Assets wave 1** : 3 clans starter complets (Uchiha, Hyuga, Neutre) | 🟡 | 5 tenues Uchiha seulement |
| **Build** : macro-terraforming du Pays du Feu | 🟡 | Terrain quasi fini (World Machine → World Painter), début de Konoha (état au 10/10, rapporté par l'utilisateur) |

---

## 2. Les 16 chantiers de la beta

### 🎨 Visuel

**HUD & icônes** — 🟡
- ✅ HUD combat (endurance en ensō, dégâts, combo), HUD KO / ATA, chat en panneau, éditeur de HUD, viseur, styles de
  noms, mode photo, galerie. Toutes les interfaces ont été refaites dans la DA Reborn (octobre).
- 🟡 Icônes : cf. §1. ⏳ 20 icônes de sorts + statuts (Sprint 4).
- Fiches : [`technique/MOD_HUD.md`](./technique/MOD_HUD.md), [`design/DIRECTION_ARTISTIQUE.md`](./design/DIRECTION_ARTISTIQUE.md).

**Assets character design** — 🟡 wave 1 partielle (cf. §1) ; ❓ **palettes de couleurs par clan** demandées pour la
création de personnage.

**Modélisation 3D** — 🟡 pipeline `bbforge` opérationnel (Kirin, Son Gokū, accessoires, parchemins en prod) ;
aucune intégration Model Engine côté serveur ; plugin Handpainted interrompu. [`design/MODELES_3D.md`](./design/MODELES_3D.md).

**Animations combat & mouvement** — ⏳ pour l'essentiel. Catalogue : [`gameplay/ANIMATIONS_BASE.md`](./gameplay/ANIMATIONS_BASE.md).
Animations des **exécutions** à créer (§2 RP).

### ⚔️ Combat

**Système de combat complet** (Tai / Ken / Nin / parade) — 🟡 Reborn Combat en service (§0), 1.74 / 2.90 publié sur le dev le
25/12, 1.209 / 2.248 le 29/12 ; ⏳ le reste des techniques de l'alpha. L'éditeur de techniques du panel est retiré (25/12) : les techniques se font
dans Reborn Combat.

**Spécificités par clan** — 🟡 Uchiha et Hyūga prêts avec le combat 1.74 (§0) ; ⏳ les autres. Byakugan « comme dans l'anime » ✅ (ShinobiSense,
0.4.152).

**Déplacement** — ✅ Naruto run, dash, double saut, saut de chakra, voies de mobilité ; ⏳ 3 styles de course
(Sprint 2).

**Statistiques & équilibrage** — ✅ en service avec 6 stats ; ⏳ passage à **4 stats** (Force, Vitesse, Vitalité, Chakra) décidé le 20/12, pas codé ; ⚠️ dégâts pas à l'échelle des PV (playtest) ; ❓ points / plafond
(5/15 ou 6/20 évoqués) à discuter avec le staff.

### 📖 RP

**Progression** — ✅ grades (`/grade`), XP invisible, Mérite. ❓ **Usage des points de Mérite** à définir ; ❓ garder ou
non les **bonus passifs de grade** ; ⚠️ paliers de niveau (tests de la Feuille) pensés pour 1-17.

**Bibliothèque de parchemins & apprentissage** — ✅ lots 1-3 en prod, 🟢 lot 4 (mort RP) sur le dev.
❓ **Rendu de la concentration du chakra** à choisir (ensō A recommandé, ou trait B) — la mécanique tourne déjà sur le
dev avec un rendu jugé moche. ⏳ apprentissage des techniques de clan. [`gameplay/APPRENTISSAGE.md`](./gameplay/APPRENTISSAGE.md)

**KO / mort RP** — 🟢 KO-1 à KO-7 codés, 0.4.169 sur le dev, **à tester à deux comptes**. Reste : technique
`volonte` à créer (aujourd'hui personne n'a la Volonté), animations d'exécution, vente des exécutions, coma,
saignement. [`gameplay/KO_ET_MORT_RP.md`](./gameplay/KO_ET_MORT_RP.md)

**Faction** — ✅ socle (volet J, sections, grades de section, invitations) publié le 16/10, validé en jeu le 17/10 ;
⏸️ coffres de section et portes à clé mis de côté le 18/10 ; mécaniques par section plus tard.
[`gameplay/FACTION.md`](./gameplay/FACTION.md)

**Médical** — 🟡 paume de soin, bandages, `/soigner`, armoires, hôpitaux et lits ✅ ; ⏳ antidotes, coma,
`MedicalService` (Sprint 3). Lien avec le KO volontairement léger.

**Communication RP** (volière, annonces) — ✅ cloche et volières publiées le 16/10 (hud 0.4.184).

**Méditation** — en cut list (post-beta), mais la méditation de base existe (régénération du chakra, repos ATA).

### 🏗️ Monde

**Build** — 🟡 cf. §1. Carte du monde (touche M) générée depuis le vrai monde `PaysDuFeu06`, Konoha seulement ;
lieux placés « à l'œil », à corriger en jeu (`/carte set`).

---

## 3. Chantiers transverses

| Chantier | État | Où |
|---|---|---|
| **Poste de garde** (panel staff en jeu) + Infirmerie | ✅ en prod (0.4.157 → 0.4.160) ; ⏳ casier dans l'API, synchro des grades staff panel → jeu | [`staff/GUIDE_STAFF_EN_JEU.md`](./staff/GUIDE_STAFF_EN_JEU.md) |
| **Sélection / création de personnage en scène** | ✅ 0.4.167-0.4.168 ; ❓ palettes par clan ; vignettes de coiffures à agrandir | [`gameplay/PERSONNAGES.md`](./gameplay/PERSONNAGES.md) |
| **Candidature v2, douane en jeu, « Mes personnages »** | ✅ en ligne et validée en jeu le 26/10 : launcher 0.3.48-0.3.49 (candidature v2, Mes personnages, serveur donné par l'API), API, panel v2, ShinobiCore + Guardian 0.2.0 sur le dev (douane active, `REBORN_SERVER_ID=dev`) ; ⏳ retirer les salons d'oral du Discord (lot L), douane à reporter sur la prod à la bascule | [`gameplay/CANDIDATURE_ET_DOUANE.md`](./gameplay/CANDIDATURE_ET_DOUANE.md) |
| **Panel staff v3** (navigation par métier, 8 grades de plus, console des serveurs, page Équipe, téléphone) | ✅ en ligne depuis le 25/12 ; Transferts, Avancées et Carte depuis le 28/12 ; ⏳ essai par le staff ; ❓ liste des joueurs présents dans la console, fichiers récents à l'accueil | [`design/PANEL_V3.md`](./design/PANEL_V3.md), [`technique/CONSOLE_SERVEUR.md`](./technique/CONSOLE_SERVEUR.md) |
| Panel staff v2, remplacé par le v3 (épuré, capacités par grade, devs et modélisateurs gardent fichiers, modèles et techniques) | ✅ en ligne depuis le 26/10 ; onglet Personnages de la fiche joueur ; ❓ statistiques | [`design/PANEL_V2.md`](./design/PANEL_V2.md), [`technique/STATISTIQUES.md`](./technique/STATISTIQUES.md) |
| **Missions / entraînements** | 💡 idées consolidées, pas de système en jeu (hors roadmap beta) | [`gameplay/MISSIONS.md`](./gameplay/MISSIONS.md) |
| **Benchmark mods et serveurs RP** | ✅ étude du 12/10 (Nydo, Ninshu, Solve/FSC/Ketto/Zenkai) ; lots A→E proposés, ❓ décisions 11-16 ci-dessous | [`etudes/BENCHMARK_MODS_ET_SERVEURS.md`](./etudes/BENCHMARK_MODS_ET_SERVEURS.md) |
| **Carte du monde, échoppe, Échap, sacoche** | ✅ ; ⏳ solde RBCoins réel et activations (boost Discord, stream…) ; liens X / YouTube à confirmer | [`technique/MOD_HUD.md`](./technique/MOD_HUD.md) |
| **Météo client** (pluie, sable, brume) | ✅ 0.4.161-0.4.162 | `/meteo` |
| **Launcher** | ✅ 0.3.49 (26/10 : candidature v2, « Mes personnages », serveur de connexion donné par l'API) ; ❓ bouton « Copier le lien » OAuth et/ou signature de code (Norton bloque le launcher non signé) | [`operations/RELEASING.md`](./operations/RELEASING.md) |
| **Technique Creator** | ⛔ retiré du panel et de l'API le 25/12 (décision) : les techniques viennent de Reborn Combat ; les graphes restent en base | [`design/PANEL_V3.md`](./design/PANEL_V3.md) |
| **Outillage 3D** (bbforge, plugins Blockbench) | 🟡 non commité | [`design/MODELES_3D.md`](./design/MODELES_3D.md) |
| **Documentation** | ✅ restructurée le 12/10 | [`README.md`](./README.md) |
| **Boards Trello / Miro** | ✅ synchronisés le 12/10 (cartes Done, descriptions réécrites, frames bilan et mort RP) | [`pilotage/BOARDS.md`](./pilotage/BOARDS.md) |
| **Serveur prod** | ⚠️ les plugins des sprints d'octobre ont été déployés sur le **dev** ; l'état exact de la prod n'est pas tracé (au 10/10, son ShinobiCore n'envoyait pas âge / taille / sexe). Avant la mise en prod : faire l'inventaire des jars, puis `spigot.yml` (plafond de vie) | [`ETAT_DES_LIEUX.md`](./ETAT_DES_LIEUX.md) |

---

## 4. Décisions qui attendent l'utilisateur

| # | Question | Contexte |
|---|---|---|
| 1 | ~~**Design Faction Konoha**~~ — tranché (v3 du 16/10, portes et coffres le 17/10) | [`gameplay/FACTION.md`](./gameplay/FACTION.md) |
| 2 | **Rendu de la concentration du chakra** : ensō A ou trait B | Mécanique active sur le dev avec un rendu rejeté |
| 3 | **Technique `volonte`** : la créer au catalogue (et comment l'apprendre) ou activer `ko.volonte.pour-tous` | Aujourd'hui personne n'a la Volonté |
| 4 | **Usage des points de Mérite** | Gagnés au grade, ne servent à rien pour l'instant |
| 5 | **Bonus passifs de grade** (PV, chakra, endurance, +1 à +3 aux stats) : garder ou retirer | Restés en place après la séparation XP / Mérite |
| 6 | **Palettes de couleurs par clan** pour la création | Demandé le 10/10, à concevoir |
| 7 | Points de stats / plafond (5/15, 6/20) | À discuter avec le staff |
| 8 | Vente des **exécutions** et des **jetons de réinitialisation** : dans la boutique en jeu, le launcher ne vend que des RBCoins (29/12) ; monnaie à choisir | Aucune boutique ne les vend |
| 9 | Launcher : bouton « Copier le lien » et/ou signature de code | Problème Norton chez des joueurs |
| 10 | Afficher ou non les chiffres sur les tuiles de la fiche shinobi | Infobulles déjà sans chiffres |
| 11 | Faction : reprendre **réputation par village, diplomatie, quotas de grades** (6 Jōnin, Sannin) ? | Benchmark §5 lot A3 |
| 12 | ~~**Règles de combat** faciles (parade, garde, loadout)~~ : réglé par Reborn Combat et les emplacements de techniques (24/12) ; restent les tenketsu | Benchmark §5 lot B |
| 13 | **Bureau des missions** tenu par les joueurs (modèle Solve), par le staff, ou les deux ? | Benchmark §5 lot C |
| 14 | **Vol d'yeux** (extraction sur corps KO / cadavre validée par le staff, cécité, bandage, greffe) dans la beta ? | Benchmark §5 lot E1 |
| 15 | **Greffe d'ADN** (marchand type Kabuto) : compatible avec les clans sur candidature ? | Benchmark §2.6 |
| 16 | **Porte de sortie** dans la demande de RPK (modèle Solve) | Benchmark §5 lot A4 |
| 17 | ~~**Oral à repasser** : ouvert à tout le staff qui relit les candidatures ou réservé à la Direction ?~~ — tranché le 01/11 : tout le staff qui relit (`candidatures.relire`) | Relecture du 01/11 (ES1) : un recruteur peut aujourd'hui retirer une whitelist en deux gestes ; la décision du 01/11 dit « le staff » |

---

## 5. Dette et ménage

| Élément | État | Action |
|---|---|---|
| `tools/bbforge/` (seuls 9 fichiers sur `main`), `tools/blockbench-handpaint/` (réécriture en cours) | non commités | Avec l'accord de l'utilisateur |
| `minecraft/shinobi/ShinobiSense/…/ByakuganVision.java` | tourne sur le dev, non commité | Le commiter (session Byakugan) |
| `scripts/publish-mod-manifest.ps1` (réécrit pour la 26.2) | non commité | `chore(scripts)` séparé ; mettre à jour sa référence à `PUBLISH_PREFLIGHT.md` ; **ajouter `--latest=false` à son `gh release create`** (il prend l'étiquette Latest du launcher) |
| `ShinobiCore/plugin.yml` : description de `/staffchat` tronquée (un `#` lu comme commentaire) | corrigée le 12/10 dans le dépôt | Part avec le prochain déploiement de ShinobiCore |
| Pack Nexo et datapack `reborn_effets` du dev | seulement dans `Downloads` | Les versionner dans `minecraft/server-config/` |
| `tools/map-render`, `tools/ui-art` | outils de génération utilisés en octobre | Vérifier qu'ils sont commités |
| Mot de passe SFTP du dev | passé en clair dans plusieurs conversations | **Le changer** sur Minestrator, puis mettre à jour le keyring |
| `ShinobiCore/dependency-reduced-pom.xml` | réécrit à chaque construction | Ne plus le suivre dans Git |
| `volonte.yml` (`VolonteQte`) | encore écrit sur le fil principal | Reprendre `util/FichierDiffere`, comme `ko-state.yml` |
| IP des serveurs dans la doc d'un dépôt **public** | retirées d'`ETAT_DES_LIEUX.md` le 12/10 ; elles restent dans `operations/` (nécessaires pour se connecter au VPS), dans `archives/` et dans l'historique Git | ❓ les sortir aussi d'`operations/` (vers `secrets/`) ? |

---

## 6. Tester la 0.4.169 (à faire avec deux comptes, serveur dev)

1. Clic droit sur un corps KO : rien ne s'ouvre, un rappel dit la touche. Concentration (Y) maintenue + clic : menu complet.
2. « Attraper à la gorge » : la prise tient plus de 30 s ; s'accroupir lâche le corps.
3. « Demander une RPK » : message au tchat staff. Valider : la victime reste en vie, le demandeur voit « Achever »
   et « Exécution ».
4. Achever : écran noir pour la victime, question au bout de 60 s. **Non** → sélection, corps au sol à l'apparence
   Reborn. **Oui** → vue grisée sans HUD, Échap pour partir.
5. Inconscient : 5 min sans `/hopital`, puis il reste au sol et `/hopital` apparaît.
6. Sous ATA : course, course de chakra, dash, techniques et coups d'arme refusés ; coup à mains nues accepté.
7. Défaite sur un terrain d'entraînement : PV pleins, sans KO.
8. `/xp niveau <joueur> 5` puis `/stats` : 4 points à répartir, aucun niveau affiché.
9. Logs de démarrage : `Enabling ShinobiCore`, `executions.yml` créé, « Stats : … remboursé » pour les persos concernés.

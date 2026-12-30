# Référence des plugins serveur

> **Ce document est un annuaire**, généré à partir du code le 2026-10-12 : `plugin.yml`, `config.yml`,
> canaux réseau et fichiers de données de chaque plugin. Il répond à « où est la commande X », « quel canal
> transporte Y », « quel fichier stocke Z ».
>
> Les règles de jeu de chaque système sont dans [`gameplay/`](../gameplay/). Les commandes du staff, rangées
> par usage, sont dans [`staff/GUIDE_STAFF_EN_JEU.md`](../staff/GUIDE_STAFF_EN_JEU.md).
>
> **À tenir à jour** quand on ajoute une commande, un canal ou une section de config. Les commandes
> utilisées pour régénérer les tableaux sont en annexe (§7).

---

## 1. Les plugins et leurs dépendances

| Plugin | Dossier | Build | Dépendances (`softdepend`) | Rôle |
|---|---|---|---|---|
| **ShinobiCore** | `minecraft/shinobi/ShinobiCore` | Maven | PlaceholderAPI, RebornConsole (tous deux facultatifs) | Moteur : personnages, chakra, stats, XP, grades, KO, médical, mort RP, inventaire RP, emotes, Poste de garde, carte, météo, lumières posées, boutique |
| **ShinobiAbilities** | `minecraft/shinobi/ShinobiAbilities` | Maven | ShinobiCore, ShinobiTail | Contenu Naruto : catalogue de techniques (`abilities.yml`), lancer, mobilité (Naruto run, dash, sauts), parchemins, bibliothèques, apprentissage |
| **ShinobiCombat** | `minecraft/shinobi/ShinobiCombat` | Maven | ShinobiCore | Combat M1 kenjutsu / taïjutsu, parade, endurance, HUD combat |
| **ShinobiLearning** | `minecraft/shinobi/ShinobiLearning` | Maven | ShinobiCore, ShinobiAbilities | Académie, équipes Genin, transmission de maîtrise par un sensei |
| **ShinobiSense** | `minecraft/shinobi/ShinobiSense` | Maven | ShinobiCore, ShinobiAbilities, ShinobiTail | Perception : radar de chakra, genjutsu, dōjutsu ; le **Byakugan** est repris par ShinobiCore depuis le lot 5 (§4 duodecies) |
| **ShinobiTail** | `minecraft/shinobi/ShinobiTail` | Maven | ShinobiCore | Démons à queues : rage, corruption, monde intérieur, transformation |
| **ShinobiRadio** | `minecraft/shinobi/ShinobiRadio` | Maven | **`depend`** : ShinobiCore, **PlasmoVoice** (plugin serveur `spigot-2.1.17`) | Radio en escouades (14/10) : oreillette, escouades persistantes, addon serveur Plasmo Voice (activation et ligne « radio »), écoute staff — [`../gameplay/RADIO.md`](../gameplay/RADIO.md) |
| **ShinobiCreatures** | `minecraft/shinobi/ShinobiCreatures` | Maven | **`depend`** : ShinobiCore ; `softdepend` : RebornConsole | Faune (sanglier, loup blanc) : apparitions par biome, comportement et combat, réglés depuis le panel. Livré éteint — [`CREATURES.md`](./CREATURES.md) |
| **RebornGuardian** | `minecraft/plugin-guardian` | Gradle | — | Vérifie le play-token au JOIN (signature, UUID, portée `play` / `douane`, serveur visé `aud`), kick sinon ; pose la marque `reborn.scope` ; mode fermé sans secret — §5.4 |
| **RebornOst** | `minecraft/plugin-ost` | Gradle | — | Diffusion des musiques (OST), zones, late-join |
| **RebornConsole** | `minecraft/plugin-console` | Gradle | — | Relie la console du serveur au panel staff (lignes masquées, commandes signées) ; `/rebornconsole etat` (`rebornconsole.etat`, op) dit si la liaison marche — [`CONSOLE_SERVEUR.md`](./CONSOLE_SERVEUR.md) |
| **RebornBuild** | `minecraft/plugin-build` | Gradle | — | **Serveur build seulement** : créatif permanent (connexion, changement de monde, réapparition), survie et aventure refusées, spectateur permis ; inactif si ShinobiCore est là. Ni commande ni réglage |

> ⚠️ **Si ShinobiCore ne se charge pas, tous les autres plugins Shinobi tombent** en
> `NoClassDefFoundError: com/reborn/shinobicore/...`. Première chose à vérifier au démarrage : la ligne
> `Enabling ShinobiCore`. Cause déjà rencontrée : un `plugin.yml` invalide (cf.
> [`operations/PUBLICATION.md`](../operations/PUBLICATION.md) §4).

Les addons ne parlent pas à la classe `ShinobiCore` : ils passent par les **services** publiés dans le
`ServicesManager` de Bukkit (`com.reborn.shinobicore.api.*`, regroupés côté Abilities dans
`CoreServices`). Services publiés : `CharacterService`, `ResourceService`, `KoService`, `SkillService`,
`HudService`, `ItemGiveService`, `MobilityService`, `ProgressionLadder`, `StatsService`, `CastAttribution`,
`TechniqueRegistry`, `XpService`, `JournalService` (journal universel, 14/10 : `entree(cat, action).acteur(…).cible(…).detail(…).lieu(…).ecrire()`), `InventoryService` (sacoche : palier de surcharge, `weapon(p)`, `give`, verrou —
13/10 ; `cosmetique(p, slot)` / `poserCosmetique(p, slot, objet)`, 14/10, pour la radio) ; `KoService#isDowned` (à terre,
14/10 : `isKo && !isDowned` = inconscient) ; ShinobiCombat publie `EnduranceService` et `StunService` (étourdi) ;
ShinobiRadio publie `VoixService` (31/10 : couper / rétablir la voix par le mute de Plasmo Voice, lu en différé par le
Poste de garde — §4 quater). Annotation `@Stable` = point d'extension sûr, `@Internal` = réservé au
Core.

---

## 2. Commandes

Le descriptif complet (usage, alias) est dans le `plugin.yml` de chaque plugin. Colonne « Perm. » =
permission déclarée ; « — » = aucune (la commande vérifie elle-même ce qu'il faut).

### 2.1 ShinobiCore

| Commande | Alias | Pour | Perm. | Ce qu'elle fait |
|---|---|---|---|---|
| `/shinobi` | `sc`, `shinobicore` | tous / staff | `shinobicore.use` | Commande racine (`/sc help`, `/sc reload`) |
| `/character` | `char`, `characters` | tous | `shinobicore.use` | `select` (ses personnages, repli de la sélection du mod), `list [joueur]` (texte ; `[joueur]` et `cinematic <nom\|none>` : `shinobicore.character.admin`). `create` / `edit` retirés le 15/10 : gestion au Poste de garde (§4 bis.2, `persos`) |
| `/stats` | `fiche`, `statistiques` | tous / staff | `shinobicore.use` | Fiche shinobi : répartir ses points, réinitialiser, jeton ; staff `give`, `set`, `reset` |
| `/xp` | — | staff | `shinobicore.staff` | `voir`, `donner`, `retirer`, `niveau <joueur> <n>` — l'XP est invisible pour le joueur |
| `/emplacements` | — | staff | `shinobicore.emplacements.staff` | Les huit techniques d'un personnage : `systeme on\|off`, `voir`, `apprendre`, `oublier`, `poser`, `jeton`, `delai`, `rang`, `liste`, `libre` ; canal `reborn:techniques`, réglages `techniques.yml` ([`EMPLACEMENTS_TECHNIQUES.md`](../gameplay/EMPLACEMENTS_TECHNIQUES.md)) |
| `/grade` | — | tous / gradés / staff | `shinobicore.use` | Voir son grade ; promouvoir ou rétrograder selon son propre grade |
| `/meditation` | `meditate`, `med` | tous ; `aura <joueur> …` : `shinobicore.staff` | `shinobicore.use` | S'asseoir, régénérer du chakra, avancer le repos ATA ; `aura` : affiche la couleur de l'aura du personnage ; staff seulement (19/10, futur article RBCoins) : `aura [joueur] <#RRGGBB\|defaut>` |
| `/testfeuille` | `feuille`, `leaftest` | tous | `shinobicore.use` | Test de la feuille : révèle la nature de chakra. Staff (`shinobicore.staff`, op, Modérateur) : `give [joueur]`, `reset [joueur]` (retire les natures, journalisé), test à volonté |
| `/me` | `action`, `act` | tous | `shinobicore.use` | Action RP avec le nom du personnage : ligne de tchat pour tous, bulle au-dessus de la tête pour les proches (`reborn:me`, §4) |
| `/rencontrer` | `meet`, `introduce` | tous | `shinobicore.use` | Se présenter à la personne regardée |
| `/amitier` | `friend`, `amis` | tous | `shinobicore.use` | Demande d'amitié |
| `/etat` | `état` | tous | `shinobicore.use` | État ressenti de son propre personnage |
| `/etats` | `états` | staff | `shinobicore.staff` | **États du joueur** (17/10, [`ETATS_JOUEUR.md`](./ETATS_JOUEUR.md) §8) : `<joueur>` (état principal, couches, lien, modificateurs, lignes de la matrice, refus, vitesse) · `poser <joueur> <id> [s] [n]` (type du registre — `menottes`, `hydratation`… — ou `etourdi` / `entrave` / `controle` / `corps_vide`) · `lever <joueur> <id\|controle\|prison\|occupe>` · `prison <joueur> <minutes> [zone] [motif]` · `recharger` (relit `etats.yml`) ; journal `STAFF` |
| `/osculter` | `ausculter`, `auscult`, `examine` | tous | `shinobicore.osculter` | Ausculter la personne en face |
| `/soigner` | `heal`, `treat` | tous | `shinobicore.use` | Traiter les blessures (silhouette + recette) |
| `/paume` | `shosen`, `soin` | médics / patient | `shinobicore.use` | Paume de soin maintenue ; `accepter`, `stop` |
| `/aide` | `help-rp` | à terre / KO | `shinobicore.use` | Appeler à l'aide (alerte médics + staff) |
| `/hopital` | `hospital` | KO / staff | `shinobicore.use` | KO : se laisser emmener (proposé après 5 min) ; staff : `set`, `suppr`, `liste` |
| `/ata` | — | tous / staff | `shinobicore.use` | Son ATA ; staff `voir`, `lever`, `appliquer <joueur> [pleine\|allegee]` |
| `/corps` | — | tous | — | Actions du menu d'interaction du mod sur un corps (KO, mort) ou une personne **en douleur** : `porter` (sans accord en douleur), `gorge`, `fouiller`, `rpk`, `executer <joueur> [id\|sobre]` (douleur → K.O. ; KO + RPK → mort RP ; canalisation), `achever` (= exécuter sans animation), `annuler` (touche F relâchée : renoncer à l'exécution en cours), `quitter` (fin de la scène de mort) ; **24/10** : `demander porter\|fouiller <joueur>` (personne consciente, avec son accord), `accepter`, `refuser` (Entrée / Retour côté mod) — GAMEPLAN §14.4 — [`KO_ET_MORT_RP.md`](../gameplay/KO_ET_MORT_RP.md) §6, §8 |
| `/execution` | — | tous / staff | — | Ses exécutions ; staff `donner`, `retirer`, `liste`, `recharger`, `forcer <joueur>` (K.O. inconscient), `douleur <joueur>` (PV au seuil de douleur), `annuler <joueur>` (arrête une exécution en cours) |
| `/sckillvote` | — | staff | `shinobicore.staff` | Boutons du tchat RPK : `approve`, `refuse`, `goto <id>` |
| `/zonerp` | `entrainement`, `zonesrp` | staff | `shinobicore.zonerp` | Zones d'entraînement, de repos et de **prison** (17/10) : `pos1`, `pos2`, `creer <entrainement\|repos\|prison> <id>`, `suppr`, `liste`, `ici` |
| `/duel` | `defi` | tous | `shinobicore.use` | Duel consenti n'importe où, sans séquelles : `proposer <joueur>`, `accepter [joueur]`, `refuser [joueur]`, `abandonner` (menu d'interaction et boutons du mod) — [`KO_ET_MORT_RP.md`](../gameplay/KO_ET_MORT_RP.md) §4.1 |
| `/pid` | `playerid`, `numero` | staff | `reborn.staff.helper` | **Player ID** : `/pid <joueur\|nom RP\|#N°>` affiche le N°, le nom RP, le compte propriétaire, l'état (vivant, mort RP, supprimé ; KO / ATA si en ligne), en ligne ou non et les autres N° du même compte. Hors ligne avec `#N°` (lu dans l'index). Sans argument : son propre personnage |
| `/garde` | `postedegarde`, `panelstaff` | staff | `shinobicore.use` | Ouvre le Poste de garde (mod requis, touche F7) |
| `/infirmerie` | `ko`, `kogestion` | staff | `shinobicore.use` | Ouvre le Poste de garde sur l'onglet Infirmerie |
| `/staffchat` | `schat` | staff | `shinobicore.use` | Écrire dans le canal staff |
| `/signaler` | `report` | tous | `shinobicore.use` | Signaler un joueur au staff |
| `/staff` | `panel`, `staffpanel`, `adminpanel` | staff | `shinobicore.staff` | Ancien panneau staff en inventaire (`build` = mode construction) |
| `/vanish` | `v`, `invisible` | staff | `shinobicore.vanish` | Invisibilité staff |
| `/cinematic` | `cine`, `cinematique` | staff | `shinobicore.cinematic` | Cinématiques |
| `/dummy` | `trainingdummy`, `sandbag` | staff | `shinobicore.dummy` | Mannequins d'entraînement |
| `/assoir`, `/allonger`, `/ramper` | `sit`, `lay`, `crawl` | tous | `shinobicore.use` | Postures RP |
| `/sacoche` | `sac`, `inv` | tous / staff | `shinobicore.use` | Sacoche RP ; staff `give`, `reset` |
| `/playemote`, `/stopemote` | `emote`, `pe`, `se` | tous | `shinobicore.emote` | Jouer / arrêter une emote |
| `/creator` | — | staff | `shinobicore.creator.admin` | `reload` des assets du créateur de personnage |
| `/ryo` | — | tous / Admin (ou `shinobicore.ryo.admin`) | — | **Monnaie (15/10)** : joueur « Sur toi : 1 240 ryo » (la bourse) ; staff `donner\|retirer\|fixer <cible> <montant> [bourse\|compte] "<motif>"` (compte par défaut, même hors ligne ; **motif obligatoire** ; `give\|take\|set` en alias) — [`../gameplay/MONNAIE_ET_BANQUE.md`](../gameplay/MONNAIE_ET_BANQUE.md) §15.5 |
| `/banque` | — | guichetier : `sceller`, `refuser`, `client <joueur>` ; Modérateur : `voir` ; Admin (ou `shinobicore.banque.admin`) : le reste | `shinobicore.use` | **Banque (15/10)** : `voir <cible>`, `coffre <cible>`, `palier <cible> <1-4> "<motif>"`, `geler\|degeler <cible> "<motif>"`, `guichet ajouter <village> ["libellé"] [entreprise]` / `retirer` / `liste` (en visant le bloc, le meuble ou le PNJ), `contrepasser <n° d'op> "<raison>"`, `masse [village]`, `solde [bareme\|payer [village]]`, `tresor <village> [ajouter\|retirer\|fixer <n> "<motif>"]` ; tout journalisé (`ECONOMIE`) — idem §15.5 |
| `/testament` | — | joueur : `deposer` (au guichet), `voir` ; Admin : `enregistrer`, `valider`, `revoquer` ; Modérateur : `voir <cible>` | `shinobicore.use` | **Testament (15/10)** : `deposer <héritier>[:part] … ["texte"]` (héritier = `#N°` ou nom d'un contact), `enregistrer <cible> <héritier>[:part] … ["texte"]` (validé d'office) ; à la mort RP, après 7 jours de gel, compte et coffre vont aux héritiers d'un testament validé — idem §15.6 |
| `/carte` | `map`, `worldmap` | tous / staff | `shinobicore.use` | Carte (touche M) ; staff `liste`, `tp`, `set`, `del`, `reload` |
| `/meteo` | `weatherfx`, `blizzard`, `tempetedeneige`, `tempetedesable` | staff | `shinobicore.meteo` | Météo visuelle (15/10) : `/meteo <type> [intensité] [durée] [cible]` — types `pluie`, `sable` (vent de sable), `brume`, **`blizzard`**, **`tempetesable`**, `clair` ; intensité 0-100, `leger` / `moyen` / `fort` / `max`, ou **visibilité** `v8` (blizzard et tempête : 100 % = 6 blocs, 90 % ≈ 8, 75 % = 12) ; durée `30s` / `10m` / `2h` (la météo posée s'efface ensuite) ; cible `tous` (défaut, efface le reste sauf les zones du panel), `monde`, `ici [rayon]` (zone ronde autour de soi, fondue sur le dernier quart du rayon), ou un joueur ; priorité joueur > zone > monde > globale ; `clair ici` retire les zones où l'on est, celles du panel comprises ; `/meteo liste`. Les alias `/blizzard …` et `/tempetedesable …` posent directement le type. Journalisé (`STAFF` / `METEO`) ; rien n'est gardé au redémarrage, **sauf la météo posée depuis le panel** ([`LUMIERES_POSEES.md`](./LUMIERES_POSEES.md) §2) |
| `/lumiere` | — | staff | `shinobicore.staff.lumiere` | Lumières invisibles posées dans l'air, vues sans mod : `poser <niveau 1-15> [nom]` (à hauteur de tête), `retirer` (la plus proche, à moins de 6 blocs), `liste`, `montrer` (repères pendant 30 s, pour soi seul). Journalisé (`STAFF` / `LUMIERES`) — [`LUMIERES_POSEES.md`](./LUMIERES_POSEES.md) |
| `/journal` | `logs` | Helper | `reborn.staff.helper` | **Journal universel** (14/10) : `/journal [#N°] [catégorie…] [j:<pseudo\|nom RP>] [h:<heures>\|d:<jours>] [p:<page>] [texte]`, 12 lignes par page, lieu au survol ; au-delà de l'index mémoire, relit les fichiers |
| `/note` | `notes`, `tag` | Helper | `reborn.staff.helper` | Notes staff par N° : `/note <cible> [ajouter [etiquette:<mot>] <texte> \| suppr <id>]` ; sans sous-commande = liste (✕ cliquable si on peut supprimer : auteur ou Admin) |
| `/annonce` | `broadcast`, `bc` | Modérateur | `reborn.staff.helper` | Annonce à tous (bandeau du mod, sinon titre) ; `/annonce joueur <cible> <message>` = une seule personne |
| `/annoncejoueur` | `broadcastplayer`, `bcp` | Helper | `reborn.staff.helper` | Message à un seul joueur (scène, convocation) |
| `/narration` | `narrer` | Helper : un joueur ; Modérateur : ici, monde, tous ; animateur en mode animation : un joueur (64 blocs au plus), ici | `reborn.staff.narration` | **Narration au centre de l'écran** (lot 2, 01/11) : `/narration <joueur <cible>\|ici [rayon]\|monde\|tous> [+auto\|+tenir\|30s\|2m] [+remplace] [+tchat] <texte…>` ; couleurs `<rouge>…</>`, `<or>`, `<ombre>`, `<gris>` (alias `&c`, `&6`, `&9`, `&7`, `&r` = blanc ; `&&` = « & »), `\n` = à la ligne ; options **avant le texte**, marquées d'un `+` sauf la durée à suffixe (`30s`, `2m`, 2 à 180 s) : un mot ou un nombre seul fait partie du texte ; `+tenir` (jusqu'à l'arrêt, 10 min au plus) : Modérateur ; `ici` = 30 blocs par défaut, 64 au plus ; `tous` en jeu : résumé puis [Confirmer] (60 s) ; sous Modérateur : 3 s entre deux, 5 joueurs différents par minute, `+remplace` ne coupe que les siennes ; `/narration fin [id]` (les siennes ; Modérateur : toutes) ; journal `STAFF` `NARRATION` / `NARRATION_FIN`. La ligne de tchat de Minecraft s'arrête à 256 caractères : au-delà, le Poste de garde (1 000) ou plusieurs narrations à la suite — §4 bis.3 bis |
| `/plaque` | `stele` | Helper : `liste`, `info`, `voir`, `corbeille`, `tp` ; Modérateur : `poser`, `objet`, `texte`, `portee`, `halo`, `deplacer`, `retirer` ; Admin : `restaurer` ; animateur en mode animation : ses plaques temporaires (24 h) seulement | `reborn.staff.plaques` | **Plaques lues en concentration** (lot 4, étape B, 07/11) : `poser [p:6] [+24h] <texte…>` sur le bloc (8 blocs) ou le meuble (6) visé, `objet` sur l'objet en main ; portée **explicite** (`p:6`) : un nombre seul reste du texte. Balises de la narration. `halo <id> <ivoire\|aucun\|RRGGBB>` : couleur du halo (planche c6, 08/11). Journal `STAFF` (§4 undecies) |
| `/aller` | `goto`, `stp` | Helper | `reborn.staff.helper` | Se téléporter à la cible (position de départ mémorisée) |
| `/ramener` | `bring` | Modérateur | `reborn.staff.helper` | Ramener la cible à soi (sa position est mémorisée) |
| `/retour` | `back` | Helper / Modérateur | `reborn.staff.helper` | Sans argument : revenir où l'on était ; `/retour <cible>` (Modérateur) : la renvoyer où elle était |
| `/geler`, `/degeler` | `freeze`, `unfreeze` | Modérateur | `reborn.staff.helper` | Gel **persistant** (`gels.yml`) : ni déplacement (la chute reste), ni coup, ni interaction, ni lâcher, ni bloc ; tchat et commandes ouverts ; titre rappelé à la reconnexion. `/degeler` marche hors ligne (`#N°`) |
| `/voirsac` | `invsee`, `voirinv` | Modérateur | `reborn.staff.helper` | Coffre en lecture : barre, sac porté, équipement, fiche (bourse et compte, poids). **Admin** : clic = prendre l'objet (il arrive dans sa sacoche, journalisé). L'armure et l'arme sont en tête (29/12) |
| `/placements` | — | opérateur, `shinobicore.staff` ou Modérateur ; console | `shinobicore.use` | **Placements par défaut** des objets portés (29/12) : sans argument ou `liste`, `oublier <modèle>`, `recharger` (relit `placements.yml` et renvoie la table à tous). Ils se règlent dans l'écran « Repositionner » ([`INVENTAIRE_ET_COSMETIQUES`](../gameplay/INVENTAIRE_ET_COSMETIQUES.md) §10 quater) |
| `/noir` | `blind`, `ecrannoir` | Modérateur | `reborn.staff.helper` | Écran noir : `/noir <cible> [secondes] [message]`, `/noir <cible> off` (ou retaper sans argument) ; `tous` = Admin (joueurs non staff). Persiste à la reconnexion |
| `/seisme` | `earthquake` | Admin | `reborn.staff.helper` | `/seisme [rayon\|tous] [force 1-10] [secondes] [message]` : secousse + grondement ; `tous` = tout le serveur + annonce « La terre tremble… » |
| `/tenue` | `forceclothes` | Modérateur | `reborn.staff.helper` | `/tenue <cible> <id Nexo\|main\|retirer>` : impose l'emplacement cosmétique `TENUE` (verrouillé), rend l'ancienne pièce à la levée. **TODO** : l'apparence de skin de l'échoppe ne peut pas être imposée |
| `/emoteforcee` | `forceemote` | Modérateur | `reborn.staff.helper` | Fait jouer une emote à la cible (`stop` pour arrêter) ; même catalogue que `/playemote` |
| `/modestaff` | `staffmode`, `sm` | Helper | `reborn.staff.helper` | Mode staff : invisible aux joueurs et au staff hors mode staff, vol, invulnérable, **aucune mécanique RP** et personne ne peut le cibler (§4 bis.7), tchat redirigé vers le chat staff, nametags au-dessus des têtes (`reborn:plaques`) ; tombe à la déconnexion. `/modestaff anim` = `/modeanim` |
| `/entreprise` | `entreprises` | Modérateur (ou `shinobicore.entreprise`) ; joueur : les siennes | `shinobicore.use` | **Entreprises** (14/10) : `creer <restaurant\|forge\|echoppe> "<nom>" [responsable]`, `supprimer <e> confirmer`, `renommer <e> "<nom>"`, `membre ajouter\|retirer\|role <e> <cible> [gerant\|employe]`, `poste ajouter <e> [libellé]` / `poste retirer` (en visant le bloc ou le meuble), `info`, `liste` ; journal Staff `ENTREPRISE_*` — [`../gameplay/ENTREPRISES.md`](../gameplay/ENTREPRISES.md) |
| `/boutique` | `boutiques` | Modérateur (ou `shinobicore.boutique`) | `shinobicore.use` | **Boutiques-lieux** (15/10) : `creer <tailleur\|bazar> "<nom>" [village] [entreprise]`, `supprimer <b> confirmer`, `comptoir ajouter <b> [catégories…]` (en visant un bloc, un meuble Nexo ou un PNJ) / `comptoir retirer` / `comptoir categories <cat…>` / `comptoir articles <id…\|tous>` / `comptoir nom "<libellé>"` (en visant le comptoir), `estrade ajouter\|retirer <b>` (là où se tient le staff, regard vers la caméra), `camera <b> <distance> <hauteur>`, `article prix <b> <id> <prix\|catalogue>` / `article retirer\|remettre <b> <id>`, `ouvrir\|fermer <b>`, `info <b>`, `liste [village]`, `voir <b> [n°]` (écran à distance, test), `donner\|reprendre <cible> <tenue> "<motif>"` (garde-robe), `recharger` (catalogue) ; catégories `tenues, hauts, bas, manteaux, coiffes, masques, accessoires, vivres, cartes` ; journal Staff `BOUTIQUE_*` — [`../gameplay/BOUTIQUES.md`](../gameplay/BOUTIQUES.md) §13 |
| `/tendre` | `donner` | Joueur | `shinobicore.use` | **Tendre** (14/10) : `/tendre <joueur>` (objet en main), `/tendre <joueur> ryo <montant>`, `/tendre prendre\|refuser` (touches F / Retour du mod) ; journal `DON` — [`../gameplay/NOURRITURE.md`](../gameplay/NOURRITURE.md) §5 |
| `/nourriture` | `satiete` | Joueur : son état ; Modérateur (ou `shinobicore.nourriture.staff`) | `shinobicore.use` | `etat [cible]`, `satiete <cible> <0-100>`, `donner <cible> <plat:id\|panier:id\|ration\|bol> [n] [froid]`, `effet <cible> <type> <intensité> <secondes>`, `retirer <cible> <type>` ; journal Staff |
| `/rassasier` |  | Staff | `shinobicore.use` + `NourritureCommand.staff` (opérateur ou Modérateur du Poste de garde) | Met la satiété du personnage actif à un % (100 par défaut, borné 0..100, accepte `75`, `75%` ou `62,5`), soi par défaut ; avec un seul argument, un joueur s'il en est un en ligne de ce nom, sinon un pourcentage ; journal Staff `RASSASIER` (avant → après) (20/12) |
| `/ligoter` |  | Staff | `shinobicore.ligoter` (aussi modérateurs du Poste de garde) | `<joueur> <haut\|complet\|off>` (alias `tout` ; `aucun`/`libre`/`retirer`), sans argument : la liste ; essai visuel sans effet de jeu, en mémoire, perdu au redémarrage et à la déconnexion ; journal Staff `LIGOTER` (20/12) |
| `/modeanim` | `modeanimation` | Animateur / MJ | `reborn.staff.animation` | **Mode animation** (14/10) : incarner un personnage pour un event — visible, mécaniques RP permises, **tout journalisé** (entrée / sortie, commandes, tchat, coups) ; exclusif avec le mode staff ; tombe à la déconnexion (§4 bis.7) |
| `/douane` | — | candidat ; examinateur, staff Helper+ | `shinobicore.use` | **Douane** (25/10) : candidat, son statut ; examinateur : `aller`, `quitter`, `file`, `appeler`, `renvoyer`, `retirer`, `dossier`, `question`, `notes`, `decision` — §4 decies.1 |
| `/modeexaminateur` | `modeexam` | Helper+ | `reborn.douane.examinateur` | Mode examinateur de la douane : visible, nametag « Examinateur », aucune mécanique RP, tout journalisé — §4 decies.1 |
| `/faction` | `factions` | Joueur ; staff : `admin` | `shinobicore.use` | **Faction et sections** (16/10) : sans argument = le volet J ; `info`, `inviter <joueur>` (face à face, 3 blocs — ce qu'envoie le menu R), `accepter`, `refuser`, `quitter`, `annoncer [section] <texte>`, au guichet (6 blocs) `verser <montant> [motif]`, `prime <#N°\|nom> <montant> <motif>`, `doter <section> <montant> [motif]` ; staff `admin liste`, `info <tag>`, `creer <tag> <village\|organisation> <motif…> nom=<nom>` (Admin), `chef <tag> <#N°\|aucun> <motif…>` (Modo), `section <tag> <modèle\|libre> <#N° chef> <motif…> [nom=<nom>]` (Modo), `cacher <section> <oui\|non> <motif…>` (Modo), `dissoudre <section> <motif…>` (Admin), `caisse <section> <ajouter\|retirer\|fixer> <n> <motif…>` (Admin) ; journal `FACTION` — [`../gameplay/FACTION.md`](../gameplay/FACTION.md) §15 |
| `/cloche` · `/voliere` (`volieres`) · `/missive` | — | Staff | `shinobicore.use` (grade staff vérifié dans le code) | **Cloche du village et volières** (16/10, staff, journal `STAFF`) : `/cloche poser <village> [rayon] ["lieu"]` (Modo, vise le meuble à 6 blocs), `liste` (Helper), `retirer <id>`, `taire <village> [minutes]` (Modo, 0 = rendre la parole, retire la ligne en cours) ; `/voliere poser "<nom>" <petite\|grande\|tour\|palais> <village>` (Modo, vise le perchoir), `liste` (Helper), `vider <id> "<motif>"`, `retirer <id> "<motif>"` (Admin) ; `/missive lire <id> "<motif>"` (Admin, motif obligatoire). Les joueurs n'ont pas de commande : menu R ou clic droit sur le meuble — [`../gameplay/CLOCHE_ET_MISSIVES.md`](../gameplay/CLOCHE_ET_MISSIVES.md) §10 |

### 2.1 bis Syntaxe `#N°` (Player ID) dans les commandes staff

Partout où une commande staff attend un joueur, on peut écrire le **N° du personnage** précédé d'un dièse :
`#00042` ou `#42` (zéros facultatifs, dièse obligatoire pour ne pas confondre avec un pseudo numérique).
Résolution commune : `character/PlayerIds` (`online(sender, arg)` = le joueur qui joue **ce** personnage ;
`character(sender, arg)` = le personnage, même hors ligne ; `ownerByRef` = le compte).

- **ShinobiCore** : `/pid`, `/grade` (`voir` et promotion), `/stats` (`give|set|reset|jeton` — hors ligne pour
  le personnage), `/fiche edit|service|json`, `/xp`, `/ata voir|lever|appliquer`, `/execution liste|donner|retirer`,
  `/character list <joueur>`, `/ryo give|take|set`, `/carte donner`, `/meteo … <joueur>`,
  `/cinematic … <joueur>`, `/playemote <emote> <joueur>`, `/testfeuille give|reset`, `/vanish <cible>`.
- **ShinobiAbilities** : `/sa` (cibles joueur), `/sa mobility path <#N°> …`, `/parchemin donner|seance|epreuve <élément> [rang] [maitre] [joueur]` (essai sans enjeu).
- **Commandes vanilla** `/tp`, `/teleport`, `/spectate`, `/kick`, `/gamemode`, `/clear`, `/give`, `/effect`, `/kill` :
  le `#N°` est remplacé par le pseudo avant exécution (`character/PlayerIdCommandAlias`, joueur en ligne seulement).
- **Réservé au staff** : la console, `reborn.staff.*`, `shinobicore.staff` ou op. Pour un joueur, `#N°` ne
  résout rien (sinon il pourrait sonder les N° pour retrouver des noms — le système « rencontrer » garde les
  noms secrets). Le N° n'est montré qu'au joueur lui-même (fiche) et au staff.

### 2.2 ShinobiAbilities

| Commande | Alias | Pour | Perm. | Ce qu'elle fait |
|---|---|---|---|---|
| `/menu` | `hub`, `shinobimenu` | tous | `shinobiabilities.use` | Menu Shinobi (techniques, liaisons, mobilité) |
| `/techniques` | `technique`, `jutsus` | tous | `shinobiabilities.use` | Techniques connues |
| `/shinobiabilities` | `sa`, `sja` | staff | `shinobiabilities.use` | Racine : `reload`, `preview`… |
| `/bibliotheque` | `biblio` | staff | `shinobiabilities.staff` | `creer <nom>`, `regler`, `tirage`, `suppr`, `liste` |
| `/parchemin` | `parchemins` | staff | `shinobiabilities.staff` | `donner`, `slots`, `seance`, `attente`, `valider`, `refuser`, `concentration` |
| `/trainingground` | `parkour`, `entrainement` | tous / staff | `shinobiabilities.use` | Parcours qui débloquent la mobilité |
| `/mobility` | `mob`, `voie` | staff | `shinobiabilities.staff` | `path <perso> <none\|one\|two>` |
| `/trail` | `piste` | staff | `shinobiabilities.staff` | Pistes de déplacement |
| `/murtest` | — | staff | `shinobiabilities.staff` | Permis forcé de la marche sur les murs, pour soi, et diagnostic (§5.1 ter) : `on`, `off`, `filet on\|off`, `bilan`, `raz` |

### 2.3 Autres plugins

| Plugin | Commande | Alias | Perm. | Ce qu'elle fait |
|---|---|---|---|---|
| ShinobiCombat | `/resetcd [joueur]` | — | `shinobicombat.resetcd` | Remet les recharges à zéro (test) |
| ShinobiCombat | `/lookdown` | — | `shinobicombat.lookdown` | Force la caméra vers le sol |
| ShinobiLearning | `/academy` | `academie`, `ecole` | `shinobilearning.use` | Cursus de l'académie, outils d'instructeur |
| ShinobiLearning | `/squad` | `equipe`, `team` | `shinobilearning.use` | Équipe Genin, transmission sensei |
| ShinobiSense | `/sense [suppress]` | `sentir`, `perception` | `shinobisense.use` | Percevoir le chakra alentour |
| ShinobiTail | `/tail` | `biju`, `bijuu` | `shinobitail.use` | Démons à queues : statut + outils MJ |
| ShinobiCreatures | `/shinobicreatures recharger\|etat` | — | `shinobicreatures.admin` | Relit `config.yml` et `creatures/*.yml`, ou montre l'état. Tout le reste se règle sur le panel |
| RebornOst | `/ost play\|playat\|playglobal\|stop` | — | `reborn.ost.broadcast` | Diffusion musicale |

### 2.4 ShinobiRadio (`/radio`, 14/10)

Permission de la commande : `shinobiradio.use` (tous). `<joueur>` : pseudo, nom RP du personnage actif, ou `#N°` pour
le staff. Tout est revérifié côté serveur (distance 3 blocs, oreillettes, états, grade).

| Sous-commande | Pour | Ce qu'elle fait |
|---|---|---|
| `creer <joueur>` | joueur (menu R) | Invite un joueur **à côté** (3 blocs) à créer une escouade avec soi (10 s pour accepter). Les deux portent une oreillette en état, sans escouade ; nom par défaut : le prénom du créateur |
| `ajouter <joueur>` | membre (menu R) | Invite un joueur à côté dans son escouade (8 au plus ; tout membre peut ajouter ; re-lie l'oreillette d'un membre qui en a une neuve) |
| `accepter` / `refuser` | invité (touches Entrée / Retour du mod) | Répond à l'invitation |
| `quitter` | membre (écran N) | Quitte l'escouade (l'oreillette est déliée ; le plus ancien devient créateur ; vide = dissoute) |
| `renommer <nom>` | créateur | Renomme (2 à 24 caractères) |
| `exclure <membre>` | créateur | Exclut un membre (UUID du compte ou du personnage, ou nom) ; son oreillette ne capte plus rien |
| `exclure-oreillette <membre>` | créateur | Exclut l'oreillette liée à ce membre (parade au vol), le membre reste |
| `dissoudre confirmer` | créateur | Dissout l'escouade |
| `oreillette couper\|prendre <joueur>` | joueur (menu R sur un joueur à terre / inconscient, à côté) | Coupe son oreillette (fil arraché) ou la prend (elle va dans la sacoche) |
| `info <joueur>` | Helper | Oreillette (n°, état, propriétaire), escouade, membres, oreillettes exclues |
| `ecouter <joueur> [minutes] <motif>` | Helper (Poste de garde : fiche › Plus › « Écouter la radio… ») | Écoute l'escouade du joueur (défaut 10 min, max 60), **sans pouvoir parler**, motif obligatoire, journalisé ; le joueur n'est pas prévenu |
| `stop` | Helper | Arrête l'écoute |
| `couper <joueur> [minutes] [motif]` | Modérateur | Interdit d'émettre (défaut 30 min ; en mémoire, perdu au redémarrage) |
| `retirer <joueur> [motif]` | Modérateur | Retire le joueur de son escouade |
| `donner <joueur>` | Admin | Donne une oreillette neuve (objet Nexo `oreillette`) |
| `reparer [joueur]` | Modérateur ou `shinobiradio.artisan` | Répare l'oreillette coupée portée (ou en main) |

En mode staff, `/radio` n'accepte que `ecouter`, `stop`, `couper`, `retirer`, `info`, `donner`, `reparer`
(`ModeStaff`, §4 bis.7).

---

## 3. Permissions

### 3.1 Grades du staff (Poste de garde)

`StaffGrades` lit des permissions, pas des groupes :

| Niveau | Permission | Nom affiché |
|---|---|---|
| 4 | OP ou `reborn.staff.owner` | Owner |
| 3 | `reborn.staff.admin` | Admin |
| 2 | `reborn.staff.modo` | Modérateur |
| 1 | `reborn.staff.helper` | Helper |
| 0 | — | (pas staff) |

Chaque action du Poste de garde exige un niveau minimum (ex. téléportation = Helper, valider un RPK =
Modérateur).
**Factions (16/10)** : voir l'outil F7 › Outils › Factions = Helper ; créer / corriger une section, nommer un chef de
faction = Modérateur ; créer, renommer ou dissoudre une faction, dissoudre une section, corriger une caisse, régler la
taxe d'office = Admin. Côté joueurs, les droits viennent du jeu (chef de faction, charges, grades de section, seuils du
village), jamais d'une permission.
**Cloche et volières (16/10)** : `/cloche liste`, `/voliere liste` = Helper ; poser une cloche ou une volière, retirer une
cloche, faire taire les cloches = Modérateur ; vider ou retirer une volière, lire une missive (`/missive lire`, motif) =
Admin. Qui sonne, qui écrit au palais, qui prend à une volière : seuils et droits de la Faction, jamais une permission.

### 3.2 Permissions de gameplay

| Permission | Effet |
|---|---|
| `shinobicore.staff` | Statut staff général (commandes staff, messages RPK) |
| `reborn.staff.animation` | Mode animation `/modeanim` (animateur, MJ ; OP par défaut ; pas besoin d'un grade staff) |
| `reborn.staff.narration` (op) | Commande `/narration` (01/11) : **donnée d'office** par `reborn.staff.helper` et `reborn.staff.animation` (enfants dans le `plugin.yml`) ; les droits réels — grade staff, mode animation — sont vérifiés à l'envoi (§4 bis.3 bis) |
| `reborn.staff.plaques` (op) | Commande `/plaque` (lot 4, 07/11) : **donnée d'office** par `reborn.staff.helper` et `reborn.staff.animation` ; droits réels relus dans le code (Helper voit, Modérateur crée et modifie, Admin restaure, animateur en mode animation : ses plaques temporaires) — §4 undecies |
| `reborn.douane.examinateur` (op) | Examinateur de la douane : mode examinateur, appels, questions, décisions, onglet Douane ; exige **aussi** un grade `reborn.staff.*` Helper au minimum (§4 decies.1) |
| `shinobicore.admin`, `shinobiabilities.admin` | Contourne les vérifications (techniques non apprises, prérequis) |
| `shinobicore.medic` | Médic rang 1 : paume jusqu'à 60 % des PV, reçoit les `/aide` |
| `shinobicore.medic.expert` | Médic rang 2 : paume jusqu'à 100 %, lève toute ATA |
| `shinobicore.grade.staff` | Donne n'importe quel grade |
| `shinobicore.execution.<id>` | Possède l'exécution `<id>` (alternative à `/execution donner`) |
| `shinobicore.hopital`, `shinobicore.ata`, `shinobicore.zonerp` | Outils staff du KO |
| `shinobicore.stats.admin`, `shinobicore.character.admin`, `shinobicore.ryo.admin` | Outils staff des persos (`character.admin` : `/character list <joueur>`, `/character cinematic` ; la gestion des personnages se fait au Poste de garde, selon le grade staff, §4 bis.2) |
| `shinobicore.staff.lumiere` (op) | `/lumiere` : poser, retirer, lister et montrer les lumières |
| `shinobicore.nourriture.staff` (op) | `/nourriture` côté staff et `/rassasier` (20/12) ; aussi accordé au grade Modérateur du Poste de garde |
| `shinobicore.ligoter` (op) | `/ligoter` (20/12, essai visuel de la corde, sans effet de jeu) ; aussi accordé au grade Modérateur du Poste de garde |
| `shinobicore.boutique` (op) | Outils staff des boutiques-lieux (`/boutique`) ; aussi accordé au grade Modérateur du Poste de garde |
| `reborn.fonction.<fonction>` | Remplit la condition `fonction=<fonction>` d'un article de boutique (ex. `reborn.fonction.anbu` pour le masque ANBU) — en attendant le menu Faction |
| `shinobicore.banque.admin` (op) | Outils staff de la banque (`/banque` sauf `voir`, `/testament enregistrer\|valider\|revoquer`) ; aussi accordé au grade Admin du Poste de garde |
| `shinobicore.map.tp`, `shinobicore.map.admin` | Carte : téléportation, édition |
| `shinobicore.emote.others`, `shinobicore.emote.admin` | Emotes sur autrui, catalogue |
| `shinobicore.mobility.zipline`, `shinobicore.mobility.grapple` | Accès à la tyrolienne et au grappin |
| `shinobiabilities.staff`, `shinobiabilities.fuinjutsu` | Outils staff Abilities, sceaux |
| `shinobilearning.instructor` | Instructeur de l'académie |
| `shinobisense.dojutsu.any` | Tous les dōjutsu, quel que soit le clan |
| `shinobitail.gm`, `shinobitail.admin` | Maître du jeu des démons à queues |
| `shinobicreatures.admin` (op) | `/shinobicreatures` : relire les fichiers des créatures, voir leur état |
| `shinobiradio.use` | Radio (escouades, oreillette) — tous par défaut |
| `shinobiradio.artisan` | Réparer une oreillette coupée (`/radio reparer`) — OP par défaut, à donner aux artisans |
| `pv.activation.radio` | Activation « radio » de Plasmo Voice (déclarée par ShinobiRadio, **tous** par défaut ; les conditions RP sont vérifiées à chaque paquet) |

> ⚠️ **Les OP ont toutes les permissions non déclarées** (défaut Bukkit). C'est pratique en test mais
> trompeur : un OP « a » toujours toutes les exécutions et le rang médic expert.

---

## 4. Canaux réseau mod ⇄ plugins

Tous les échanges entre le mod `reborn-hud` et les plugins passent par des **custom payloads** Minecraft.
Convention : charge utile = **JSON UTF-8 brut** (sans préfixe de longueur), sauf mention contraire.

| Canal | Sens | Côté serveur | Côté mod | Transporte |
|---|---|---|---|---|
| `reborn:auth` | C → S | `guardian…AuthChannelListener` | `integrity/AuthPayload` | Play-token au JOIN (octets bruts) |
| `reborn:character` | ⇄ | `character.select.CharacterSelectManager` | `menu/character/CharacterPayload` | Liste des persos (âge, taille, sexe, apparence), sélection, création |
| `reborn:skins` | S → C | `CharacterSelectManager` | `skin/SkinPayload` | Apparence RP de chaque joueur (`<uuid>\n<SkinSpec>`) |
| `reborn:creatorpack` | S → C | `creator.CreatorAssetManager` | `skin/CreatorPackPayload` | Assets du créateur de perso |
| `reborn:vitals` | S → C | `character.VitalsPush` | `runtime/VitalsPayload` | 4 entiers bruts (PV, PV max, chakra, chakra max) ; **+ 4 entiers** pour un mod qui déclare `reborn:nourriture` (14/10) : satiété ‰, satiété à venir ‰ (repas en cours), pause de la régénération (s), drapeaux (1 régénère, 2 affamé, 4 FAIM, 8 ATA, 16 satiété figée) — un ancien mod lit 4 entiers exactement, il ne reçoit donc jamais les champs ajoutés |
| `reborn:nourriture` | S → C | `nourriture.NourritureCanal` | `nourriture/NourritureClient` | Préparer, manger, tendre, plat en main (§4 ter) |
| `reborn:modifs` | S → C | `modificateur.ModificateurRegistry` | `nourriture/NourritureClient` | Effets actifs visibles (modificateurs) : `{"mods":[{"id","nom","ic","b","val","reste","duree","pause"}]}` (§4 ter) |
| `reborn:monnaie` | S ⇄ C | `monnaie.MonnaieCanal` | `monnaie/MonnaieClient` | Bourse, « Combien ? », fouille d'un corps (§4 quinquies) |
| `reborn:faction` | S ⇄ C | `faction.FactionCanal` | `faction/FactionClient` | Volet J (vue filtrée par profil et par contacts), invitations, état du menu R, outil staff Factions (§4 septies) |
| `reborn:communication` | S ⇄ C | `communication.CommCanal` | `communication/CommClient` | Cloche du village et volières : points proches pour le menu R, écrans (cloche, volière, lettre), bande du haut (annonce, missive, palais) (§4 octies) |
| `reborn:banque` | S ⇄ C | `banque.GuichetCanal` | `monnaie/MonnaieClient` | Écran du guichet, échange garanti, guichetier (§4 quinquies) |
| `reborn:stats` | ⇄ | `stats.StatsChannel` | `menu/stats/StatsPayload` | Fiche shinobi (points, stats, Mérite, techniques ; `pid` = N° du personnage, envoyé au seul joueur) |
| `reborn:tablist` | S → C | `lore.TabListManager` | `menu/tablist/TablistPayload` | Tab list RP |
| `reborn:tirage` | ⇄ | `character.LeafTestManager` | `menu/tirage/TiragePayload` | Test de la feuille : S2C `confirm\|<clan>`, `<NATURE>\|<clan>\|<AUTRES>` (AUTRES = natures déjà éveillées, virgules ; 14/10) ou `deny` ; C2S `go` |
| `reborn:ko` | S → C | `ko.KoHudSync` | `ko/KoPayload` | État KO / ATA (binaire) |
| `reborn:ko_event` | S → C | `ko.KoHudSync` | `ko/KoEventPayload` | Cartes d'événement (À terre, K.O., Second souffle…) |
| `reborn:volonte` | ⇄ | `ko.VolonteQte` | `ko/VolontePayload` | QTE Volonté : `avail`, `start`, `result`, `ok`, `fail`, `deny` |
| `reborn:duel` | S → C | `duel.DuelService` | `duel/DuelClient` | Duel consenti : `invit` / `invit_fin`, `attente` / `attente_fin`, `debut` (`adv`, `advId`, `cr`, `duree`, `tech`), `etat` (`d`, `max`, `reste`, chaque seconde), `fin` (`issue` victoire / defaite / nul / annule, `adv`, `raison`) ; réponses par commandes `/duel` ; sans mod : tchat cliquable et titres |
| `reborn:corps` | S → C | `ko.action.CorpsService`, `DeathScene` | `ko/CorpsClient` | Corps proches + statut RPK (`b`), personnes en douleur (`dl`, 14/10), exécutions possédées (`ex`), corps au sol (`cp`), son propre état (`me` : douleur, porté, porté de plein gré `v`, jauge de lutte, exécution en cours), scène de mort (`mort`, `fin`), demande d'accord (`demande` `{de, nom, quoi: porter\|fouiller, s}`, `demande_fin`, 24/10) |
| `reborn:staff` | ⇄ | `staff.panel.StaffPanel` | `staff/StaffPayload` | Poste de garde (alertes, joueurs, chat, journal, Infirmerie ; `pid` dans chaque joueur / alerte / fiche) |
| `reborn:inventory` | ⇄ | `inventory.InventoryManager` | `menu/inventory/InventoryPayload` | Sacoche RP. C2S : `open`, `swap:<A>:<B>`, `bag:equip:<ref>` / `bag:unequip`, `cos:equip:<ref>:<SLOT>` / `cos:unequip:<SLOT>`, `cos:dye:<SLOT>:<RRGGBB|origine>` (teinture : bandeau 18/10, `ARMURE` et `ARME` 30/12), `arme:equip:<ref>` / `arme:unequip` / `arme:basculer` (dégainer / rengainer), `armure:equip:<ref>` / `armure:unequip[:<ref>]` / `armure:jeter` (29/12), `placement:defaut:<modèle>:<json>` / `placement:oublier:<modèle>` (staff, 29/12), `cos:tf\n<modèle>\n<transform>` (placement du joueur ; transform vide = l'oublier), `drop:<ref>`, `del:<ref>`, `use:<ref>`, `pick:<uuid de l'objet au sol>` (ramassage). S2C : JSON (`ouvrir`, capacité, poids, `palier`, `poidsMax`, `lecture`, `armeDegainee`, `hotbar`, `bag`, `equipped` dont `ARME` ; chaque objet porte `rarity`, `arme`, `armure:true`, `slot` (emplacement conseillé, bouton « Porter »), `unique`, et `dye` (`RRGGBB` du composant `dyed_color`) / `teinte:true` (teintable)) — `ouvrir:false` = rafraîchir sans ouvrir |
| `reborn:cosmetics` | S → C | `InventoryManager` | `cosmetic/CosmeticsPayload` | Cosmétiques portés, dont l'arme à l'étui (`ARME`, ancrée au bassin) et l'armure (`ARMURE`, 29/12, jamais de placement `t`) ; `dye` = couleur du tissu (18/10) |
| `reborn:placements` | S → C | `inventory.PlacementsServeur` | `cosmetic/PlacementsServeur` | Table entière des placements par défaut (29/12), à la connexion et à chaque changement : `{"<modèle>":{"anchor","posX","posY","posZ","rotX","rotY","rotZ","scale"}}`, plus `"@staff":true` pour qui peut les régler |
| `reborn:notif` | S → C | `inventory.Notifs` | `notif/NotifClient` | Canal générique (13/10) : `gain` / `perte` (`q`, `nom`, `rar`, `mat`, `model`, `suite`), `msg` (`ton` refus / info / palier / etat, `kj`, `gras`, `texte`, `ic` = picto d'effet au lieu d'un kanji, 14/10) → pile en bas à droite ; `poids` (`cur`, `max`, `palier` 0-3, `libres`, `verrou` ; poussé aussi en créatif avec `palier` 0 — 15/10) → indicateur de surcharge, sprint coupé, invite de ramassage ; `arme` (`degainee`) |
| `reborn:boutique` | ⇄ | `boutique.BoutiqueService` | `boutique/BoutiqueClient` | Boutiques-lieux (15/10) : tailleur (caméra d'essayage), bazar (§4 sexies) |
| `reborn:shop` | ⇄ | `shop.ShopManager` | `menu/shop/ShopPayload` | **Ancienne échoppe** (plus ouverte par l'Échap depuis le 15/10) : `open` et `equip:` restent ; les achats `buy*` sont refusés quand les boutiques-lieux tournent (« L'échoppe a déménagé ») |
| `reborn:map` | ⇄ | `map.MapChannel` | `map/MapPayload` | Carte du monde |
| `reborn:meteo` | S → C | `meteo.MeteoService` | `meteo/MeteoPayload` | Météo visuelle : `byte type` (0 clair, 1 pluie, 2 sable, 3 brume, **4 blizzard, 5 tempête de sable** — 15/10) + `float intensité` 0..1 ; renvoyé à chaque changement de la météo **effective** du joueur (zones). Un mod antérieur ignore 4 et 5 (clair) ; le mod récent ignore d'éventuels octets en plus |
| `reborn:creatures` | S → C | `shinobicreatures.reseau.Diffusion` | paquet `creature` | Espèce et action d'une créature, 41 octets au plus, **binaire** ([`CREATURES.md`](./CREATURES.md) §1) |
| `reborn:typing` | ⇄ | `chat.TypingManager` | `chat/TypingPayload` | Indicateur « en train d'écrire » |
| `reborn:me` | S → C | `character.command.MeCommand` | `chat/MePayload` (31/10) | Bulle du `/me` au-dessus de la tête : un message par destinataire (proches qui voient l'auteur), détail ci-dessous |
| `reborn:emote` | ⇄ | `emote.EmoteManager` | `emote/EmotePayload` | Jouer une emote (visible par les proches) |
| `reborn:emotepack` | S → C | `EmoteManager` | `emote/EmotePackPayload` | Distribution des fichiers d'emotes au JOIN |
| `reborn:parchemin` | ⇄ | `shinobiabilities.parchemin.LibraryService`, `techniques.ConcentrationGame` | `parchemin/ParcheminPayload` | Bibliothèques, lecture, séances, concentration (`conc`) |
| `reborn:affinite` | ⇄ | `shinobiabilities.affinite.Affinites` | mod `reborn-affinites`, `AffiniteClient` | Épreuve des éléments : étapes, gestes, fin, spectateurs ([`MOD_AFFINITES.md`](./MOD_AFFINITES.md) §2) |
| `reborn:run` | ⇄ | `shinobiabilities.mobility.RunChannelListener` | `animation/NarutoRunPayload` | Course de chakra (1 octet : 1 démarrer, 0 arrêter) |
| `reborn:naruto` | C → S | `RunChannelListener` | (ancien nom) | Alias accepté pour les vieux mods |
| `reborn:allure` | ⇄ | `shinobiabilities.mobility.Allure` | `allure/AllurePayload` | Trois allures (14/10, octets bruts). C2S : `2` sprint / `0` arrêt + n° de demande. S2C `0` réglages (actif, marche, trot, sprint) ; S2C `1` état (allure accordée, endurance 0-1, drapeaux neutre / essoufflé, n° de demande) — [`../gameplay/DEPLACEMENTS.md`](../gameplay/DEPLACEMENTS.md) |
| `reborn:anim` | ⇄ | `shinobiabilities.mobility.AnimRelayListener` | `animation/AnimSyncPayload` | Synchronisation d'animations |
| `reborn:eau` | S → C | `shinobiabilities.mobility.MarcheEau` | `eau/EauPayload` | **Marche sur l'eau** (15/10, octets bruts) : `0` réglages (actif, chakra/s immobile, marche, trot, sprint) ; `1` permis (0/1 + raison : 0 aucune, 1 pas appris, 2 chakra, 3 état, 4 hors jeu, 5 surcharge, 6 désactivé). Envoyé seulement aux clients qui écoutent le canal ; les ondes vues des autres ne passent pas par le réseau — [`../gameplay/DEPLACEMENTS.md`](../gameplay/DEPLACEMENTS.md) §10 |
| `reborn:mur` | ⇄ | `shinobiabilities.mobility.MurTest` (permis : `MarcheMur`) | `mur/MurCanal` → `MurClient` | **Marche sur les murs** (lot 5, JSON, `v` = 1). S → C : `permis` (`on`, `vm`, `vc`, `ce`, `d`, `r`), `etat`, `refus` ; C → S : `accroche`, `face`, `lache`, `bond`. Le permis porte aussi `vb` (vitesse du bond, blocs/s) et `br` (sa recharge en ticks, respectée par le mod avant de renvoyer un bond ; le serveur garde 2 ticks de marge), 20/12. Détail au §5.1 ter ; fiche : [`../gameplay/DEPLACEMENTS.md`](../gameplay/DEPLACEMENTS.md) §13 |
| `reborn:corde` | S → C | `corde.LigoterService` (`CordeProtocole`, ShinobiCore) | `corde/CordeCanal` → `CordeLigotes` | **Corde de ligotage** (20/12, JSON `v` = 1) : `{"v":1,"t":"liens","l":[{"e":<entityId>,"m":"haut"\|"complet"}]}`, liste complète des ligotés du monde à moins de 96 blocs (soi compris), renvoyée chaque seconde seulement si elle a changé, et tout de suite après un `/ligoter` ; liste vide = tout libérer (envoyée aussi à chaque joueur au démarrage du plugin, pour un rechargement à chaud) |
| `reborn:meditation` | S ↔ C | `character.MeditationManager` | `meditation/MeditationPayload` | **Halo de méditation** (18/10, octets bruts). S → C : `0`, nombre (int), puis pour chaque méditant à moins de `meditation.halo.portee` (48) blocs, destinataire compris : identifiant réseau de l'entité (int) et **couleur d'aura** RGB (int) — envoyé au début / à la fin d'une méditation, à un changement de couleur et toutes les 10 ticks **seulement si la liste change** ; liste vide une fois quand il n'y a plus personne ; `1`, couleur d'aura du personnage actif (int RGB) + octet « choisie » (réponse). C → S (v2) : `1` demander sa couleur, `2` + int RGB l'enregistrer sur le personnage (au plus une fois par 0,5 s), `3` revenir au défaut |
| `reborn:combat`, `reborn:combatin` | ⇄ | `shinobicombat.net.CombatChannel` | `combat/CombatPayload`, `CombatInputPayload` | HUD combat, entrées M1 / parade. **Saut chargé** (lot 5, 09/11, octets bruts, §5.1 bis) : C → S kind `8` début de charge, `9` relâche (`float lacet`, `float tangage`), `10` annulation ; S → C type `7` réponse, type `8` réglages (version 2 le 20/12 : inflexion en vol). L'ancien kind `5` (vitesse calculée par le client) reste accepté une version |
| `reborn:dojutsu` | ⇄ | `dojutsu.ByakuganService` (ShinobiCore) | `byakugan/DojutsuCanal` → `ByakuganClient` | **Byakugan** (lot 5, étape B, 09/11) : C → S `{"a":"byakugan","on":bool}` (touche O) ; S → C `regles` (droit du personnage, portée), `byakugan` (accepté / refusé / fin imposée, `raison`), `signes` (porteurs proches dont le mod peint les veines) ; aucun nom, aucune lecture de chakra (§4 duodecies) |
| `reborn:byakugan` | S → C | `shinobisense.ByakuganVision` (jar non commité du dev) | `byakugan/ByakuganPayload` | **Ancienne** vision (`/sense dojutsu`) : toujours écoutée par le mod pour que ShinobiSense se taise (ni armure de chakra ni barre de boss) ; suivie seulement si ShinobiCore ne parle pas `reborn:dojutsu` (§4 duodecies.3) |
| `reborn:ost`, `reborn:ost_request` | ⇄ | `ost.plugin.network.OstChannel` | `ost/network/*` (mod-ost) | Musiques |
| `reborn:controls` | client | — | `keybind/*` | Interne au mod |
| `reborn:annonce` | S → C | `staff.outils.EffetsStaff` | `staff/EffetsStaff` | Annonce globale ou personnelle (§4 bis.3) |
| `reborn:narration` | S → C | `staff.outils.Narrations` | `recit/NarrationClient` (+ `recit/Recit`, `recit/RecitHud`, allure `recit/Gabarit.NARRATION`) | Narration au centre de l'écran (01/11 ; en plein écran, blanc pur, plus grande, 02/11) : `narration` (segments colorés, durée, file / remplace, `ecoule` au rattrapage), `narration_fin` ; repli tchat, rattrapage à la connexion (§4 bis.3 bis) |
| `reborn:ecran` | S → C | `staff.outils.EffetsStaff` | `staff/EffetsStaff` (+ `mixin/CameraSeismeMixin`) | Écran noir forcé, séisme (§4 bis.4) |
| `reborn:plaques` | S → C | `staff.outils.ModeStaff` | `staff/NametagsStaff` | Nametags staff au-dessus des têtes, en mode staff (§4 bis.5) |
| `reborn:concentration` | ⇄ | `concentration.ConcentrationCanal` | `concentration/ConcentrationCanal` (+ `Plaques`, `HaloPlaque`) | Concentration : `on` / `off`, ancres des plaques à 32 blocs sans le texte, texte au seul joueur concentré face à la plaque (§4 undecies) |
| `reborn:douane` | ⇄ | `douane.DouaneCanal` | lot E (à venir) | Douane : ligne d'attente, écran neutre, appel, question, Bienvenue, résultat, nametags (message `plaques`, candidat) ; onglet Douane du Poste de garde (examinateur) (§4 decies.4 à .6) |
| `reborn:radio` | S → C | `shinobiradio.Canal` (ShinobiRadio) | `radio/RadioClient` | Radio en escouades : état, qui parle, invitation, écoute staff (§4 quater) |

**`reborn:me`** (S → C, 31/10) — la bulle du `/me`, dessinée par le mod calée sur la tête. JSON UTF-8 brut, **un message
par destinataire** (le nom est résolu pour chacun) :

```json
{"v":1,"t":"me","id":4182,"u":"<uuid auteur>","nom":"Kazuki Uchiha","inconnu":false,"ton":"C0392B",
 "texte":"serre le poing et fixe l'horizon.","ms":6500,"r":16,"n":17}
```

| Champ | Contenu |
|---|---|
| `id` / `u` | Identifiant réseau de l'entité de l'auteur (`getEntityId`) / UUID du compte, en repli |
| `nom`, `inconnu`, `ton` | Comme la ligne de tchat de **ce** spectateur : nom connu, surnom, ou `????` ; `inconnu` = vrai pour `????` ; `ton` = couleur `RRGGBB` de la ligne (couleur du clan si le vrai nom est connu, **gris** si surnom, inconnu ou **masqué** — un masque ne trahit plus le clan, ni ici ni au tchat, y compris pour un spectateur **sans personnage actif** (staff, sélection) : le masque est testé avant cette branche, dans `MeCommand`, `AutoMe` et `CharacterDisplay.styledNameFor`, comme dans la liste des joueurs) |
| `texte` | L'action, 256 caractères au plus, codes `§` et caractères de contrôle retirés |
| `ms` | Durée d'affichage : `min(12000, 2000 + 150 × longueur)` |
| `r` | Portée en blocs (`me.bulle.portee`, 16) : le mod l'estompe dès `r − 4` |
| `n` | Numéro croissant : un nouveau `/me` remplace ou empile le précédent |

Destinataires : l'auteur et les joueurs qui le suivent (`getTrackedBy`), qui le voient (`canSee`), à `r` blocs au plus,
et dont le mod écoute `reborn:me`. Les clients **sans** ce canal (pas de mod, mod trop ancien) gardent l'ancienne bulle
flottante (`TextDisplay` de `CharacterEmote`) ; les clients du mod n'en reçoivent jamais, sinon la bulle s'afficherait deux
fois. La ligne de tchat du `/me` part toujours à tous, sans portée. Les gestes automatiques (`AutoMe`) n'ont pas de bulle.

---

## 4 quater. Radio en escouades — protocole (14/10)

> ShinobiRadio (`com.reborn.shinobiradio`) ⇄ mod `fr.reborn.hud.radio` + `fr.reborn.hud.voice.RadioVoix`. JSON UTF-8
> brut, champs optionnels, inconnus ignorés. Fiche : [`../gameplay/RADIO.md`](../gameplay/RADIO.md). **La voix ne
> passe pas par ce canal** : elle passe par Plasmo Voice (UDP) ; ce canal ne porte que de quoi afficher.

**`reborn:radio`** (S → C) :

| `t` | Champs | Quand / affichage |
|---|---|---|
| `etat` | `ore` (`aucune` · `neuve` = pas liée · `ok` · `coupee` · `exclue`), `num` (n° de l'oreillette), `volee` + `proprio` + `proprioId` (je porte l'oreillette d'un autre), `canal` (escouade entendue si ce n'est pas la mienne), `h` (je suis à terre ou porté : haché), `muet` (inconscient / mort), `staff` (mode staff), `coupe` (coupé par le staff), `esc` : `id`, `nom`, `n`, `max`, `createur` (suis-je le créateur), `membres` : `id` (compte), `perso`, `nom`, `court` (« Aki U. »), `etat` (`en_ligne`, `a_terre`, `inconscient`, `mort`, `hors_ligne`), `ore` (`ok`, `coupee`, `sans`, `prise`, vide hors ligne), `createur`, `moi` | À la connexion et à chaque changement (recalculé toutes les 5 ticks, envoyé seulement s'il change) → écran N, menu R, élément « Escouade » |
| `parle` / `tait` | `src` (UUID de la source Plasmo Voice), `id` (UUID du compte dont on montre la tête : le **propriétaire** de l'oreillette), `nom` (court), `h` (haché : l'émetteur ou moi à terre) / `src`, `compte` | Quelqu'un parle sur mon escouade / se tait → une ligne [tête] Nom, effacée 1,5 s après ; clic de squelch |
| `invit` / `invit_fin` | `de` (court), `esc`, `creation` (bool), `s` (10) | « Aki U. t'ajoute à l'escouade Kagerō — Entrée accepter · Retour refuser · 10 s » |
| `ecoute` / `ecoute_fin` | `esc`, `reste` (s) | Staff seulement : « écoute · Kagerō · 9:41 » au-dessus de l'élément Escouade |

Réponses : commandes `/radio …` (§2.4). Sans le mod : invitation au tchat (`/radio accepter|refuser`), messages au tchat.

**Plasmo Voice, serveur (`VoixRadio`)** : activation `radio` (« Radio (escouade) », icône
`plasmovoice:textures/icons/microphone_radio.png`, permission `pv.activation.radio` pour tous, poids
`voix.activation-poids`), `setProximity(false)`, `setTransitive(false)`, **conditions à chaque paquet** (personnage,
oreillette portée en état et liée à une escouade existante, numéro non exclu, ni inconscient, ni mort RP, ni mode staff,
ni coupé). Une **source de diffusion** par émetteur sur la **ligne `radio`** (volume à part dans le menu de Plasmo Voice,
icône masquée), destinataires = porteurs connectés d'une oreillette de l'escouade, non inconscients, + staff à l'écoute ;
à terre ou porté, des trames de 20 ms sautent en rafales de 80 ms (`voix.hache-trames-perdues`). En plus, **chuchoté** :
la trame part sur une source joueur de la ligne `proximity`, distance `voix.chuchote-blocs` (4), sauf vers ceux qui
l'entendent déjà à la radio ; icône de Plasmo masquée sur cette source (31/10 : la seule bulle au-dessus de la tête est
celle du mod). Début / fin de chaque prise de parole → `parle` / `tait` et journal.

**Plasmo Voice, client (`voice/RadioVoix`)** : l'activation `radio` reçue du serveur est forcée en push-to-talk et prend
la touche Reborn « Radio : parler » (B) ; son icône d'activation est masquée (`HudActivationRenderEvent`) ; les
échantillons de la ligne `radio` passent par un passe-bande 300-3000 Hz, une saturation douce et un léger souffle
(`AudioSourceWriteEvent`) ; haché : trous de 60 ms en rafales, bitcrush 6 bits, échantillonnage tenu, souffle plus fort.

**Journal** (catégorie `RADIO`, **jamais de contenu vocal**) : `INVITATION`, `INVITATION_REFUSEE`, `INVITATION_EXPIREE`,
`CREATION`, `AJOUT`, `DEPART`, `EXCLUSION`, `OREILLETTE_EXCLUE`, `RENOMMAGE`, `DISSOLUTION` (créateur, vide, 30 jours),
`OREILLETTE_COUPEE`, `OREILLETTE_PRISE`, `OREILLETTE_REPAREE`, `EMISSION` (qui, escouade, durée, « haché »,
« oreillette d'autrui » — `journal.emissions`). Staff (catégorie `STAFF`) : `RADIO_ECOUTE` (escouade, motif, durée),
`RADIO_ECOUTE_FIN`, `RADIO_COUPURE`, `RADIO_RETRAIT`, `RADIO_DONNER`.

**L'oreillette** : objet dont l'id Nexo ou la clé de modèle est dans `oreillette.ids` (`oreillette`), portée dans
l'emplacement cosmétique `BOUCLE`. Données (PDC `shinobiradio:*`) : `numero` (jamais réutilisé), `escouade`, `proprio`
(personnage), `proprio_compte`, `proprio_nom`, `coupee`. Lore : « Oreillette radio · N° 12 · Coupée — à réparer chez un
artisan » (jamais le nom de l'escouade). Visuel : pack Nexo `reborn:item/oreillette` (`minecraft/mod-hud/tools/gen_oreillette_nexo.py`).

### 4 quater.1 Voix de proximité — coupure staff, chuchoté à terre, réglages de Plasmo (31/10)

> Décisions du 31/10 : les portées chuchoter / parler / crier sont **celles de Plasmo Voice** (sa config, aucun code
> Reborn) ; à terre = chuchoté seulement ; le staff coupe et rétablit la voix (durée, motif, journal, **jamais le
> contenu**) ; une seule bulle au-dessus de la tête, celle du mod. ShinobiRadio porte ces règles : c'est le seul plugin
> Reborn qui dépend de Plasmo. **ShinobiCore et ShinobiRadio se déploient ensemble.** Un ShinobiRadio neuf sur un Core
> antérieur au 31/10 (sans `VoixService`) se charge quand même (correctifs du 31/10 au soir) : `VoixPlasmo` n'est créée
> qu'après vérification, la coupure staff est seulement désactivée (avertissement au démarrage), la radio et le chuchoté
> à terre restent.

**Service `api/VoixService`** (ShinobiCore, `@Stable`), implémenté par `shinobiradio.VoixPlasmo` sur le
`MuteManager` de Plasmo et publié dans le `ServicesManager` ; le Poste de garde le lit en différé (absent : nouvel essai
toutes les 10 s) :

| Méthode | Rôle |
|---|---|
| `disponible()` | Plasmo prêt (addon initialisé) ; faux : refus « Voix indisponible (Plasmo absent) » |
| `couper(cible, staff, minutes, motif)` | `mute(…, MINUTE, motif, silent = true)` : proximité **et** radio coupées, rangé par Plasmo (`voice_mutes.json`), fin automatique (vérifiée toutes les 5 s). **Cible en ligne** (Plasmo l'exige). **Refus si la voix est déjà coupée** : `MuteManager.mute` écrase la coupure en cours sans la lire (un `/vmute` sans fin, la coupure d'un jour d'un autre staff ou celle de la douane seraient raccourcis en silence). Renvoie la fin (epoch ms) ou `-1` (refus) |
| `retablir(cible)` | `unmute(cible, silent = true)`, hors ligne compris ; faux si la voix n'était pas coupée |
| `etat(cible)` | `Coupure(finEpochMs, motif, par)` ou `null` si libre ; une coupure **permanente** (`/vmute` sans durée) a `finEpochMs = VoixService.PERMANENTE` (`Long.MAX_VALUE`) : elle n'est jamais lue « libre » |

Opérations du Poste de garde : `act` `voix_couper` / `voix_retablir` (§4 bis.2). Comme Plasmo est en `silent`, le joueur
est prévenu par une notification Reborn (« Voix coupée · 15 min · par le staff », « Voix rétablie »). Les
`/vmute` / `/vunmute` tapés dans Plasmo et les fins automatiques sont journalisés par `VoixPlasmo` (événements
`PlayerVoiceMutedEvent` / `PlayerVoiceUnmutedEvent`, repassés sur le thread principal), sans doublon pour les coupures
lancées par le Poste de garde : `STAFF` `VOIX_COUPEE` (« 30 min — motif · /vmute (Plasmo) ») et `VOIX_RETABLIE`
(« fin automatique (…) » ou « /vunmute (Plasmo) », acteur `CONSOLE`). À la fin automatique d'une coupure silencieuse, le
joueur reçoit « Voix rétablie ». Les coupures et levées de la **douane** (commandes console `douane.voix.couper` /
`rendre` si elles passent par `vmute` / `vunmute` : muteur nul, cible tenue par la douane, `DouaneManager.restreint`)
vont au journal `SYSTEME` (« sans fin — douane (commande console) »), pas `STAFF` : ce ne sont pas des décisions du staff.
Le Poste de garde refuse de couper ou de rétablir la voix d'un joueur tenu par la douane (« En douane : sa voix est gérée
par la douane. ») : la rétablir le laisserait parler au hall fermé, la couper écraserait la coupure sans fin de la douane.
À faire plus tard si on le souhaite : faire couper la douane par `VoixService` (motif « douane ») plutôt que par commande
console.

**Chuchoté forcé à terre** (`shinobiradio.VoixATerre`) : abonné Plasmo `ServerSourceAudioPacketEvent` en priorité
`HIGHEST`, filtré sur l'activation de **proximité** (`PlayerActivationInfo` dont le paquet porte
`VoiceActivation.PROXIMITY_ID` : le chuchoté de la radio et les autres activations ne sont pas touchés). Selon la capacité
`VOCAL` d'`etats.yml` (instantané thread-safe tenu sur le thread principal à chaque `EtatChangedEvent`, à la déconnexion
et chaque seconde) :
- `VOCAL = 1` (à terre, inconscient) : la distance de l'événement (choix des auditeurs) **et** celle du paquet
  (atténuation côté client) sont ramenées à `voix.a-terre-blocs` — `0` (défaut) = la **plus petite portée** de
  `[voice.proximity] distances` de Plasmo (8 avec les réglages ci-dessous ; 8 si introuvable, et 8 — N au plus — en
  mode plage `[-1, N]`), relue à chaque `/vreload` ;
- `VOCAL = 0` (mort RP, corps contrôlé ou vide, cinématique) : la trame ne part pas (événement annulé) ;
- les paquets de fin de parole ne sont pas touchés (sans distance ; les brider laisserait des sources ouvertes chez ceux qui
  entendaient avant la chute).

Le mod dispose du même signal (`reborn:etat` `cap.voc = 1`) pour l'indicateur de portée de l'icône micro (vert =
chuchoté).

**Réglages de Plasmo recommandés** — à appliquer par l'utilisateur dans le `config.toml` du plugin Plasmo Voice du
serveur (sous Paper, `plugins/PlasmoVoice/config.toml` : **chemin à vérifier sur le serveur** ; sous Fabric c'est
`config/plasmovoice/server/config.toml`), puis `/vreload` (pas besoin de redémarrer ni de se reconnecter) :

```toml
[voice.proximity]
distances = [8, 24, 64]          # chuchoter (vert), parler (jaune), crier (rouge)
default_distance = 24

[voice.player_icon]
visibility = ["HIDE_SOURCE_ICON", "HIDE_SERVER_MUTED", "HIDE_CLIENT_MUTED"]
```

- **Portées** : le volume côté client suit un gain **cubique** (`(1 − d / portée)³`, `exponential_distance_gain` par
  défaut) — on entend bien jusqu'à environ 40 % de la portée (≈ 22 % du volume à 40 %, 12,5 % à mi-portée). D'où des
  portées nominales larges : chuchoté bien audible jusqu'à ~3 blocs, voix ~10, cri ~25. La portée par défaut doit
  figurer dans la liste (sinon Plasmo prend celle du milieu), et le serveur ramène toute portée hors liste à la valeur
  par défaut.
- **Icônes** : `HIDE_SOURCE_ICON` retire la bulle « parle » de Plasmo (le mod dessine la sienne, calée sur la tête) ;
  `HIDE_SERVER_MUTED` retire l'icône « muet » qu'une coupure du staff mettrait au-dessus du joueur, visible de tous ;
  `HIDE_CLIENT_MUTED` retire celle d'un joueur qu'on a rendu muet chez soi (menu de Plasmo).

---

## 4 quinquies. Monnaie et banque — protocole (15/10)

> ShinobiCore `monnaie/`, `banque/` ⇄ mod `fr.reborn.hud.monnaie`. JSON UTF-8 brut S → C, texte C → S, sans préfixe.
> Fiche : [`../gameplay/MONNAIE_ET_BANQUE.md`](../gameplay/MONNAIE_ET_BANQUE.md) §15-§17.

**La bourse** est un objet (`PAPER`, item_model `reborn:bourse_plate|bourse_garnie|bourse_lourde`, PDC `reborn:ryo`
LONG, `reborn:bourse_id`, `reborn:rp_weight` 0, une pile) : le mod lit `custom_data.PublicBukkitValues."reborn:ryo"` et
peint le montant abrégé en or (`mixin/ItemCountBourseMixin`). Le JSON d'objet de `reborn:inventory` porte `"ryo":N`
pour une bourse.

**`reborn:monnaie` S → C** :

| `t` | Champs | Effet |
|---|---|---|
| `bourse` | `n` | Ce que le joueur porte (ligne « Sur toi » de la sacoche ; la carte de l'Échap, devenue BOUTIQUE le 15/10, ne l'affiche plus) |
| `combien` | `mode` (`ranger`), `titre`, `question`, `max`, `action` | Ouvre « Combien ? » par-dessus l'écran courant ; la réponse part en `<mode>:<n>` |
| `fouille_prog` / `fouille_prog_fin` | `nom`, `s` | Filet « Fouille de Kenta · 2 s · ne bouge pas » au-dessus de la barre |
| `fouille` | `cible`, `etat`, `uuid`, `bourse`, `reste`, `plafond`, `pourcent`, `extraSlots`, `hotbar[9]`, `bag[]` (objets au format sacoche) | Ouvre (ou rafraîchit) la sacoche du corps en mode fouille |
| `fouille_ferme` | — | Ferme la fouille (cible relevée, partie, trop loin) |

**`reborn:monnaie` C → S** : `poser:<n>` (bourse au sol), `ranger:<n>` (coffre posé ouvert), `vol:<n>` (bourse du
corps fouillé), `fouille:prendre:<H0..H8|B0..>`, `fouille:fermer`.

**`reborn:banque` S → C** : `{"t":"guichet","ouvrir","onglet","banque","titulaire","numero","guichetier"?,"allie",
"fraisAllie","compte","bourse","plafond","palier","paliers":[{n,nom,cout,cases,plafond}],"coffre":[objet|null],
"sacoche":[{"ref","item","refus"?}],"historique":[{"le","d","t"}],"solde"?:{"montant","semaine"},
"contacts":[{"ref","nom"}],"virement":{"pourcent","min","autre","plafondJour","deja"},"proches":[{"uuid","nom"}],
"echange"?:{"id","autre","moi":{"ryo","source","confirme","objets"},"lui":{…},"attenteSceau","guichetier"?,"frais",
"pourcent","recevoir"},"gele"?,"toast"?,"refus"?:{"ref","texte"}}` ; `{"t":"ferme"}` (guichet trop loin) ;
`{"t":"guichetier","actif"}` (menu R « Ouvrir son compte ») ; `{"t":"sceau","a","b","id"}` (au guichetier).

**`reborn:banque` C → S** : `ouvrir`, `fermer`, `onglet:<n>`, `deposer:<n>`, `retirer:<n>`,
`virer:<#N°|c:uuid>\n<n>\n<motif>`, `palier:<k>`, `coffre:depot:<ref>`, `coffre:retrait:<i>`, `echange:ouvrir:<uuid>`,
`echange:ryo:<n>:<bourse|compte>`, `echange:objet:<ref>`, `echange:retirer:<i>`, `echange:recevoir:<bourse|compte>`,
`echange:confirmer`, `echange:annuler`, `echange:sceller`, `echange:refuser`.

Autres entrées : clic droit sur un guichet (`PlayerInteractEvent` / `PlayerInteractEntityEvent`) ; `/corps fouiller
<joueur>` et `/corps fouiller corps:<uuid du mannequin>` (menu R) ; coffres posés (`InventoryClickEvent` : clic sur la
bourse du coffre = la reprendre, clic sur la sienne = « Combien veux-tu ranger ? ») ; `Ramassage` (touche F) ; `/tendre`.
Canal de la fiche staff : `reborn:staff` `profile` porte `eco` (`bourse`, `compte`, `palier`, `palierNom`, `plafond`,
`cases`, `occupees`, `coffre`, `solde`, `grade`, `soldeRecue`, `dernier`, `dernierTexte`, `gele`?, `testament`?) à la
place de `ryo` ; alertes de type `economie`.

**RBCoins** (Échap) : propriété système `-Dreborn.rbcoins=<n>` ou `-Dreborn.rbcoinsPath=<fichier>` posée par le launcher
au lancement (**pas encore envoyée** par le launcher : « — »).

## 4 sexies. Boutiques-lieux — protocole (15/10)

> ShinobiCore `boutique/` ⇄ mod `fr.reborn.hud.boutique`. JSON UTF-8 brut S → C, texte C → S, sans préfixe.
> Fiche : [`../gameplay/BOUTIQUES.md`](../gameplay/BOUTIQUES.md) §13.

**Entrée** : clic droit sur un **comptoir** (bloc exact, meuble Nexo à 1 bloc près, ou PNJ précis) → refus si la
boutique est fermée (« Fermé — revenez plus tard »), en KO / porté / étourdi / gelé / tenu, en mode staff ou moins de
5 s après un coup (donné ou reçu) ; tailleur : téléportation sur l'**estrade** libre la plus proche du comptoir
(≤ 12 blocs ; « Quelqu'un essaie déjà » si toutes sont prises) ; sans mod : message dans le tchat.

**`reborn:boutique` S → C** :

| `t` | Champs | Effet |
|---|---|---|
| `ouvrir` | `boutique` (`id`, `nom`, `genre` tailleur / bazar, `sous` « Konoha · Au comptoir : Hōsen »), `comptoir` (libellé), `bourse`, `appearance` (SkinSpec du personnage), `cam`? (`x`, `y`, `z` pieds sur l'estrade, `yaw` regard du client vers la caméra, `dist`, `haut`), `categories` [`{id, nom}`] (celles du comptoir, dans l'ordre), `articles` [`{id, nom, cat, genre` tenue / objet / vivre / carte`, prix, possede?, verrou?, raison?, item?` (format sacoche + `slot` = emplacement cosmétique)`}`], `toast`? | Ouvre l'écran (sans `cam` : point de vue calculé là où se tient le joueur, sinon repli sur voile) |
| `etat` | mêmes champs sans `cam` | Rafraîchit (après un achat : `toast` « §a… » / « §c… ») |
| `ferme` | — | Ferme l'écran (coup reçu, plus de 8 blocs de l'estrade ou du comptoir, boutique fermée / supprimée) |

Articles **cachés** au client (clan, village, sexe, pièce unique d'un autre) ; **grisés** avec `verrou` (« Réservé aux
Chūnin et au-dessus », « Réservé à la fonction ANBU », « Réservé à « X » ») et `raison` (« Ton grade : Genin »…).

**`reborn:boutique` C → S** : `fermer`, `etat`, `acheter:<id>`, `acheter_porter:<id>[\n<apparence>]` (tenue :
l'apparence complète avec la tenue ; objet : posé dans son emplacement cosmétique s'il est libre), `porter:<id>\n<apparence>`
(tenue de la garde-robe), `ranger\n<apparence>` (retirer la tenue portée). Ids : catalogue (`tenueh12`, `masque_hannya`…),
`vivre:<id>`, `carte:<id>`. Le serveur revérifie tout ; paiement **bourse** (`BourseService.debiter`, action `ACHAT`) ;
tenue → `ownedOutfits` (garde-robe) ; objet → sacoche (`refusReception` : « Libère une case ») ; vivres → `NourritureModule.acheterVivre` ;
cartes → `MapItem.give`.

## 4 septies. Faction et sections — protocole (16/10)

> ShinobiCore `faction/` ⇄ mod `fr.reborn.hud.faction` (et `staff/GardeFactions`). Canal `reborn:faction`, JSON UTF-8
> brut dans les deux sens, sans préfixe. Le client demande `{"a": …}`, le serveur répond `{"t": …}`. **Tout est
> revérifié et filtré côté serveur** : un inconnu n'est jamais nommé (ni nom, ni UUID, ni N°), une section cachée vue
> d'un non-membre est `{"q":true}` et rien d'autre. Fiche : [`../gameplay/FACTION.md`](../gameplay/FACTION.md).

**S → C**

| `t` | Contenu |
|---|---|
| `vue` | `ok` (sinon `raison`), `ouvrir`? (touche J), `faction{tag,nom,type,embleme,n,kage}`, `moi{nom,rang,rangNom,profil,chefFaction,chefSection,charge?,titre}`, `onglets[section?,village,sections?,annonces,gestion?]`, `section?{id,nom,insigne,cachee,places,n,chef,monGrade,monRang,chefNom,chefFem?,droits[],membres[personne+grade,gradeId,rang,chef?,rangVillage?],tenue{id,nom,accessoire},lieux[{nom,type,acces}],caisse?{solde,taux,lignes[{t,le,n}]},grades?[{id,nom,droits,n}],journal?[{t,le}]}`, `village{total,groupes[{rang,nom,total,connus[personne],inconnus}]}`, `sections?[{q:true} \| {id,nom,insigne,cachee,n,chef:personne,connus[personne+grade],caisse?}]`, `annonces[{le,texte,titre,auteur?,section?}]`, `gestion?{droits[],chef,taux,plafond,tresor?,taxeSemaine?,seuils[{id,nom,rang}],rangs[],sections[{id,nom,insigne,cachee,n,places,chefNom,caisse?}],charges[{id,nom,publique,droits,titulaires[{id,nom}]}],journal?,modeles[],candidats?[{id,nom,rang,section?}]}`, `peut{annoncerVillage,annoncerSection}`. Une **personne** = `{nom,connu}` ; si connue : `+ id` (personnage), `online`, `u` (UUID Minecraft, en ligne seulement), `moi?`, `publique?` |
| `proches` | `{pres[{id,u,nom,rang,dist,refus?}],loin[…],distance,n,places}` : personnes **connues** à 30 blocs (et en ligne plus loin si « inviter à distance ») |
| `etat` | `{section?,insigne?,inviter,refus?,organisation?}` : pour « Inviter dans … » du menu R (à la connexion et à chaque changement) |
| `invit` / `invit_fin` | `{de,section,insigne,faction,s,panneau}` : invitation chez l'invité (Entrée / Retour), 10 s face à face, 30 s panneau |
| `toast` | `{m,refus?}` |
| `staff` | `{grade,factions[{tag,nom,type,embleme,serveur,n,taux,chef?{id,nom,pid},sections[{id,nom,insigne,cachee,n,places,caisse,chefNom,grades[]}],charges[],journal[]}]}` |

**C → S** (`a`) : `open`, `close`, `refresh`, `etat`, `proches`, `inviter{p}`, `repondre{oui}`, `quitter`, `places{n}`,
`tenue{id,nom,acc}`, `grade_creer{nom}`, `grade_renommer{id,nom}`, `grade_suppr{id}`, `grade_ordre{id,sens}`,
`grade_droits{id,droits[]}`, `monter{p}`, `descendre{p}`, `exclure{p,motif}`, `section_creer{modele,nom,insigne,chef,places,cachee}`,
`section_cacher{id,v}`, `section_chef{id,p}`, `section_renommer{id,nom,insigne}`, `section_dissoudre{id,motif}`,
`taux{n}`, `seuil{id,rang}`, `charge_creer{nom}`, `charge_droits{id,droits[],publique}`, `charge_titulaire{id,p,oui}`,
`charge_suppr{id}`, `annoncer{section,texte}` ; staff : `staff`, `staff_close`, `staff_faction{tag,nom,type,embleme,chef,motif}`,
`staff_chef{tag,chef,motif}`, `staff_renommer{tag,nom,motif}`, `staff_dissoudre_faction{tag,motif}`, `staff_taux{tag,n,motif}`,
`staff_section{tag,modele,nom,chef,cachee,motif}`, `staff_section_maj{id,nom?,cachee?,places?,chef?,motif}`,
`staff_section_dissoudre{id,motif}`, `staff_caisse{id,op,n,motif}`. Refus → `toast` avec `refus`.

**Droits** — seuils du village : `voir_sections` (Chūnin), `cloche_village` (Jōnin), `cloche_sans_delai` (Commandant
Jōnin, défaut de la config `communication.cloche.sans-delai-des` tant que le village ne l'a pas réglé), `voliere_palais` (Chūnin),
`alertes_palais` (Jōnin), `prendre_voliere` (Genin) ; grade de section : `inviter`, `inviter_distance`, `exclure`,
`monter`, `voir_caisse`, `depenser`, `coffre_voir`, `coffre_retirer`, `cloche_section`, `journal` ; charge : `sections`,
`taxe`, `caisses`, `doter`, `journal`, `annonces`, `alertes_palais`, `inviter_org`. Le chef de section a tous les droits
de sa section ; le chef de faction tous ceux de sa faction.

## 4 octies. Cloche du village et volières — protocole (16/10)

> ShinobiCore `communication/` ⇄ mod `fr.reborn.hud.communication`. Canal `reborn:communication`, JSON UTF-8 brut dans
> les deux sens, sans préfixe. Le client demande `{"a": …}`, le serveur répond `{"t": …}`. **Tout est revérifié côté
> serveur** (droits de la Faction, distance 6,5 blocs, coût, anti-spam). Texte riche = segments `[["texte","" | "g" |
> "i" | "gi"], …]` (gras, italique seulement). Fiche : [`../gameplay/CLOCHE_ET_MISSIVES.md`](../gameplay/CLOCHE_ET_MISSIVES.md).

**S → C**

| `t` | Contenu |
|---|---|
| `points` | `l[{k:"cloche"\|"voliere",id,x,y,z,nom}]` : cloches que ce joueur peut sonner et volières à 48 blocs (envoyé toutes les 2 s s'il a changé) — menu R |
| `cloche` | `ouvrir`, `id`, `lieu`, `nom`, `titre` (signature imposée), `village` (sinon : chef de section), `max`, `sections[{id,nom,insigne,nouvelle?}]` (jamais une section cachée), `fixe?` (sa section), `grades[9]`, `libreDepuis`, `attenteCloche`, `attenteMoi`, `delaiMoi`, `sansDelai?` (`"grade"` \| `"animation"` : attentes à 0), `tue?`, `dangers`, `zone`, `concernes` |
| `compte` | `{zone,concernes}` (réponse à `compter`) |
| `annonce` | `{type,titre,texte,signe,s,village}` : la bande du haut chez les concernés présents |
| `annonce_fin` | le staff a tu la cloche : la ligne en cours se retire |
| `voliere` | `ouvrir?`, `onglet` (0 Écrire, 1 Missives ici), `id`, `nom`, `type`, `moi`, `now`, `bourse`, `max`, `adresseMax`, `destMax`, `garde`, `capacite`, `contacts[{ref:"c:<perso>",nom,sous,mc?}]`, `destinations[{id,nom,lieu,delai,cout,cond?,refus?}]`, `missives[{id,pour,autres[],toi?,signe?,de,le,scellee}]`, `peutPrendre`, `seuilPrendre`, `enMain?{id,pour,scellee}` |
| `envoye` | `{transfert}` : le brouillon s'efface |
| `lettre` | `{id,a[],lieu,heure,texte,signe?,dejaBrise,vientDeBriser}` : la missive ouverte |
| `alerte` | `{k:"missive",lieu,s}` (« un corbeau a déposé une missive pour toi à … ») ou `{k:"palais",s}` (sans auteur, sans contenu, sans destinataire) |
| `toast` · `ferme` | `{m,refus?}` · ferme l'écran ouvert |

**C → S** (`a`) : `ouvrir{id,missives?}`, `compter{id,tout,sections[],grades[]}`, `sonner{id,type,texte,tout,sections[],grades[]}`,
`envoyer{voliere,vers,dests[{ref}|{adresse}],texte,signee}`, `transferer{voliere,vers,dests[1]}` (la missive en main),
`prendre{id,lire?}`, `bruler{id}`. Clic droit sur le meuble (bloc de barrière ou entité) : ouvre l'écran ; clic droit avec
une missive en main : la lit (la première lecture brise le cachet).

**Règles** — sonner : seuil `cloche_village` du village (Jōnin) ou charge `annonces` → tout le village (visiteurs
compris) ou des sections ; droit de grade `cloche_section` → sa section seulement ; anti-spam 2 min par cloche, 10 min
par personne, 3 « danger » par heure et par village, levé en entier (seule `/cloche taire` refuse encore) pour le seuil
`cloche_sans_delai`, le chef de faction et le staff en mode animation (`sans-delai-animation`) — `cloche.sansDelai` =
`"grade"` ou `"animation"`, journal « sans délai (…) ». Volières : dans le pays toute volière ; hors du pays de tour à tour ;
le palais exige `voliere_palais` (Chūnin) ; prendre exige `prendre_voliere` (Genin) ; délai 1 min (même volière, palais),
1 min + 1 min par 250 blocs (pays, 8 min au plus), 1 min par 250 blocs (autre village, 20 min au plus) ; coût par copie
10 / 40 ryo, pris dans la bourse. Pleine, une volière brûle la plus ancienne ; non prise en 7 jours, brûlée.

## 4 nonies. États du joueur — API, matrice, protocole (17/10)

> ShinobiCore `etat/` + `api/EtatService` + `api/etat/*` ⇄ mod `fr.reborn.hud.etat`. Conception et statut par étape :
> [`ETATS_JOUEUR.md`](./ETATS_JOUEUR.md) (§8 API, §9 migration). JSON UTF-8 brut, champs inconnus ignorés.

**Service** `api/EtatService` (ServicesManager, `@Stable`, `EtatService.get()` = null si absent → repli de l'add-on) :

| Méthode | Rôle |
|---|---|
| `etat(compte)` | Instantané `Etat` : `principal()` (14 valeurs, §4.3), `vital()` / `controle()` / `cadre()`, `lien()`, `modificateurs()` (posés + dérivés : `ata`, `surcharge`, `en_combat`, `gel_staff`, `invisible`, `porteur`, `occupe`), `capacites()` |
| `peut(compte, Capacite)`, `verifier(compte, Capacite[, param])`, `refus(compte, Capacite)` | « Peut-il X ? » — `Verdict(niveau 0/1/2, raison, ligne)` ; `verifier(…, TECHNIQUE, Boolean mudras)` : une technique sans mudra passe une entrave |
| `peutCibler(source, cible, étiquettes)` | Effets de zone, soins, onde au sol : faux pour mode staff, invisible, mort en scène, cinématique, sélection, monde intérieur, support d'armure, créatif / spectateur |
| `transition(joueur, Couche, valeur, Source, Lien[, duréeMs])` | Contrôle **tenu par le service** : `ETOURDI`, `GARDE`, `ENTRAVE`, `CONTROLE`, `CORPS_VIDE[.MONDE_INTERIEUR]` (lien + durée ; `LIBRE` lève tout, `"-GARDE"` lève seulement la garde) ; Vital et Cadre : **annonce** (veto) — renvoie `APPLIQUEE`, `INCHANGEE`, `REFUSEE` (une valeur plus faible n'écrase pas une plus forte ; un seul détenteur, §5.2), `VETO` |
| `poser` / `retirer` / `dissiper(famille, puissance)` | Registre des modificateurs (`ModificateurSpec(id, intensité, duréeMs)`) |
| `facteur(joueur, clé, vitesse, saut)` | Multiplicateurs physiques d'un add-on (manteau du bijū : clé `biju`) ; `1, 1` retire |
| `appliqueEffetsPhysiques()` | Vrai = l'applicateur unique pose vitesse, saut, faim, invulnérabilité : l'add-on ne fige plus lui-même |
| `occuper(joueur, action, cible, tolérance, Set<FinSi>, surInterruption)` / `occupation(compte)` | Action longue `OCCUPE(action)` : interrompue (`BOUGE`, `FRAPPE`, `KO`, `DOULEUR`, `CONTROLE`, `CADRE`, `CIBLE`, + déconnexion, changement de personnage) ; `terminer()` = fin normale |
| `emprisonner(joueur, duréeMs, zone, motif, Source)` / `liberer` / `peine` | Cadre `PRISON` (peine par personnage, temps réel) |

**Événements** (`api/event`) : `EtatChangeEvent` (avant, **annulable** — la chaîne KO l'annonce à l'entrée en KO, source
`coup mortel` / `exécution` / `chakra à 0` ; ShinobiTail l'annule pour le sauvetage du bijū), `EtatChangedEvent` (après,
au plus un par tick et par joueur), `ModificateurPoseEvent` (avant, annulable, intensité / durée modifiables),
`ModificateurRetireEvent` (`fin`, `retire`, `dissipe`, `ko`). `CharacterDamageEvent#contexte()` : `DegatContexte`
(étiquettes, technique, attaquant, défense, `contourneePar`, multiplicateur).

**`etats.yml`** (ShinobiCore, relu par `/sc reload` et `/etats recharger`) : `vitesse-plancher` (0,25), `sync`
(`reborn:etat`), `journal` (catégorie `ETAT`), `applicateur` (`false` = repli sur les anciens écrivains de vitesse, saut,
faim, `Invulnerable`) ; `lignes` = la matrice (§4.6) — une ligne par valeur de couche (`vital.*`, `controle.*`,
`cadre.*`, variantes `controle.PORTE.GORGE`, `controle.ENTRAVE.EXECUTION`, `controle.CORPS_VIDE.MONDE_INTERIEUR`,
`cadre.HORS_JEU.CINEMATIQUE`), par modificateur dérivé (`mod.*`) et par contexte (`ctx.volonte`, `ctx.hopital`,
`ctx.se_debattre`, `ctx.duel_technique`) ; clés `raison`, `refuse` / `sauf`, `limite`, `raisons`, `accorde`, `force`,
`si-vital`, `vitesse`, `saut`, `faim-tenue` ; groupes `TOUT`, `FRAPPER`, `DEPLACEMENT`, `SACOCHE`. L'**ordre du fichier**
est la priorité (la raison affichée est celle de la première ligne qui refuse). `modificateurs` = types du registre
propres aux états (`menottes`, `hydratation`, `deshydrate`, `jutsu_*`, `epuisement_1..4`, `defaite`, `defaite_cecite`),
clés en plus de §4 ter : `etat-ligne` (ligne de la matrice activée), `potions` (`"BLINDNESS:0"` — effets courts
rafraîchis par l'applicateur, joueur seulement), `defense` (`type` `INTANGIBLE` / `REDUCTION` / `ABSORPTION` / `RENVOI` /
`ESQUIVE` / `IMMUNITE`, `contre`, `sauf`, `faiblesse`, `conditions` `CHAKRA_POSITIF` / `PAS_MENOTTE` / `PAS_DESHYDRATE`,
`valeur`), `immunise` (familles ou types refusés) ; `config.yml` garde la priorité sur un même id.

**Capacités** (`api/etat/Capacite`) : `BOUGER` `TROTTER` `SPRINTER` `SAUTER` `MOBILITE` · `FRAPPER_MAINS` `FRAPPER_ARME`
`FRAPPER_PROJECTILE` `GARDER` `TECHNIQUE` `CANALISER` · `UTILISER_OBJET` `OUVRIR_SACOCHE` `MODIFIER_SACOCHE` `LACHER`
`RAMASSER` `DEGAINER` `CONSOMMER` · `INTERAGIR` `PORTER` `EXECUTER` `SOIGNER` `FOUILLER` · `ETRE_PORTE` `ETRE_FOUILLE`
`ETRE_EXECUTE` · `PARLER` `VOCAL` `RADIO` `EMOTE` `COMMANDES` · `VISIBLE` `CIBLABLE` `NOM_VISIBLE` · `TOMBE_KO`
`BLESSURES` `XP_COMBAT` · `CHANGER_PERSO` `SE_DECONNECTER_SANS_SUITE` `TELEPORTE_PAR_COMMANDE` `MODE_STAFF` `DUEL` ·
spéciales `SE_DEBATTRE` `VOLONTE` `HOPITAL` `DISSIPER` `ROMPRE_LIEN` `VOLER`.

**`reborn:etat`** (S → C) : à chaque changement (regroupé par tick), au JOIN (+2 s) et au changement de personnage —
`{"v":1,"seq":12,"p":"A_TERRE","c":{"vital":"A_TERRE","ctrl":"LIBRE","cadre":"MONDE"},"cap":{"bou":1,"tro":0,"spr":0,
"sau":0,"mob":0,"fra":0,"gar":0,"tec":0,"ram":0,"int":0,"exe":0,"par":1,"voc":1,"debattre":0,"sac":"L"},"vit":0.7,
"saut":0,"lien":{"type":"PORTE","nom":"…"},"mods":[{"id":"ata","n":2,"fin":0}],"raison":{"int":"Tu es à terre."}}` —
capacités `2` permis, `1` limité, `0` refusé ; `sac` `M` / `L` / `0` ; `mods` = modificateurs **dérivés** (le
registre garde `reborn:modifs` et ses icônes), plus les types du registre vécus par le joueur malgré `visible: STAFF`
(`EtatSuivi.ETAT_ICONES` : `menottes`) ; `fin` = ms restantes (0 = sans fin connue). Dérivés utiles au HUD (19/10, zone
d'effets) : `ata` (`n` 1 allégée / 2 pleine), `affame` (satiété sous `nourriture.faim.affame-seuil`), `faim` (0 % :
ligne `mod.faim` d'`etats.yml`, `spr` et `mob` refusés, raison « Tu as trop faim. »), `prison` (`fin` = reste de la
peine), `gel_staff`, `surcharge`, `en_combat`, `porteur`, `occupe`, `invisible`. Le mod (`EtatClient`) bloque en avance : déplacement
(`bou`), saut (`sau`), coup sur une entité visée (`fra`), sprint / trot (`spr` / `tro`), garde (`gar`), menu R (`int`),
ramassage (`ram`), dash (`mob`, 19/10), invite d'exécution (`exe`), mode photo et F1 sous un voile imposé (KO, mort, écran noir) — seulement
dans un cadre de jeu (monde, entraînement, duel, prison). Remis à zéro à la déconnexion. Les anciens canaux
(`reborn:ko`, `reborn:corps` `me`, `reborn:notif` `poids` / `verrou`, drapeaux de `reborn:allure`) restent émis.

**Journal** : catégorie `ETAT` (« États », `logs/etat-AAAA-MM-JJ.log`) — `ETAT_CONTROLE` (entrave, contrôle, corps vide ;
pas la garde ni l'étourdi), `ETAT_CADRE` (sauf connexion), `VETO`, `LIEN_ROMPU`, `OCCUPE_INTERROMPU`, `DEFENSE` (une par
combat et par défense), `PRISON`, `PRISON_FIN`, `EVASION`, et les simples passages de la chaîne KO (`DOULEUR`,
`FIN_DE_DOULEUR`, `AGONIE_…`, `INCONSCIENT…`, `REVEIL`, `SECOND_SOUFFLE`, `PORTE`, `DEPOSE`, `SE_DEGAGE`) ; `STAFF`
`ETATS_POSER`, `ETATS_LEVER`, `ETATS_PRISON`. Poste de garde : alerte « Évasion ».

---

## 4 decies. Douane — aiguillage, routes signées, protocole `reborn:douane` (25/10)

> ShinobiCore `douane/` (lot D) ⇄ API `apps/api/src/game/` (lot B, contrat dans `game-signature.ts`) ⇄ mod (lot E).
> Conception : [`../gameplay/CANDIDATURE_ET_DOUANE.md`](../gameplay/CANDIDATURE_ET_DOUANE.md) §3. **Coupée par défaut**
> (`douane.enabled: false`) : la connexion mène alors à la sélection comme avant. JSON UTF-8 brut, champs inconnus
> ignorés des deux côtés. Tout est revérifié côté serveur (grade, permission, mode, bureau) ; le client ne fait
> qu'afficher et demander.

### 4 decies.1 Réglages, commandes, fichiers

**`config.yml`**

| Clé | Défaut | Rôle |
|---|---|---|
| `reborn.server-id` | `''` | Identifiant de ce serveur (`prod`, `dev`, `build`…), **même valeur** que `server-id` de Guardian et que l'API. Vide : variable d'environnement `REBORN_SERVER_ID` |
| `reborn.game-secret` | `''` | Secret propre au jeu, 32 caractères au moins, un par serveur. La variable d'environnement `REBORN_GAME_SECRET` passe avant. Jamais écrit au journal |
| `douane.enabled` | `false` | Aiguillage à la connexion et douane. Lu au démarrage seulement |
| `douane.monde`, `creer-monde` | `douane`, `true` | Monde dédié, créé vide s'il manque (générateur vide, sans mobs, paisible, temps et météo figés). Lu au démarrage |
| `douane.heure-fixe`, `fuseau` | `6000`, `Europe/Paris` | Heure figée du monde ; fuseau des heures de convocation affichées |
| `douane.hall-provisoire` | `false` | Pose une fois un hall en blocs simples et les bureaux, aux positions de la config (rien si le sol du hall existe) |
| `douane.hall.point`, `rayon` / `zone` | `0.5 65 0.5`, `16` | Point d'arrivée ; zone autorisée : cylindre de ce rayon, ou pavé `zone: {min: {x,y,z}, max: {x,y,z}}` |
| `douane.bureaux.<id>` | `b1` (x 150), `b2` (x −150) | `candidat` et `examinateur` (x, y, z, yaw, pitch), `rayon` (zone du candidat autour du milieu) ou `zone`. Écart conseillé : deux fois la portée vocale de Plasmo |
| `douane.delais.*` | 10 s, 2 500 ms, 10 min, 20 min, 5 min, 30 s, 48 h, 8 s, 3 s | `preuve-secondes` (sans preuve : expulsion ; **10 à 30** : Guardian peut attester jusqu'à 8 s après l'arrivée), `http-ms` (1 000 à 3 000), `reprise-minutes` (place gardée après une coupure), `report-minutes` (convocation + ce délai : séance reportée…), `report-grace-minutes` (… seulement si le hall est fermé **sans interruption** depuis ce délai, 1 à 30), `renvoi-secondes`, `abandon-heures` (file d'envoi), `expulsion-secondes`, `bienvenue-secondes` |
| `douane.voix.couper`, `rendre` | `''` | Commandes console pour couper puis rendre la voix (`{joueur}` = pseudo) : candidat au hall fermé, joueur en attente neutre. **Les deux sont obligatoires** pour ouvrir la douane. Vides avec `enabled: true`, la douane reste **fermée** : erreur au journal (« Douane FERMÉE »), monde de la douane non chargé, mais l'aiguillage reste actif (refus par défaut, `play` → sélection) et toute preuve `douane` est expulsée (« La douane est fermée pour le moment. Réessaie plus tard. »). Jamais de retour à la sélection directe. Remplir puis **redémarrer** (`/sc reload` ne l'ouvre pas, et refuse de vider les commandes d'une douane ouverte). À vérifier sur le serveur (Plasmo) |
| `douane.voix.non-coupee-acceptee` | `false` | Active la douane **sans** coupure de la voix (le §3.4 de la fiche la demande) ; avertissement à chaque démarrage. À n'utiliser qu'en connaissance de cause |
| `douane.questions` | 30 mises en situation | Banque tirée au hasard |

`/sc reload` relit tout sauf `enabled` et `monde`. Les questions déjà tirées sont gardées par leur **texte** :
modifier `douane.questions` en pleine séance ne change ni la question affichée à l'examinateur, ni l'exclusion des
questions déjà posées à un candidat. `etats.yml` gagne la ligne `cadre.HORS_JEU.DOUANE` (avant `cadre.HORS_JEU`) :
les refus de `HORS_JEU`, sauf déplacement, visibilité, voix et tchat.

**Commandes** (`plugin.yml`)

| Commande | Pour | Perm. | Ce qu'elle fait |
|---|---|---|---|
| `/douane` | candidat / staff | `shinobicore.use` | Candidat : sa ligne (« DOUANE · En attente · 3ᵉ ») et sa convocation, rien d'autre. Staff : hall ouvert ou fermé, file, bureaux, décisions en attente d'envoi |
| `/douane aller` · `quitter` | examinateur, staff Helper+ | — | Au hall sans passer par la file (point de retour mémorisé) / retour. `aller` est refusé dans un état bloquant (KO, mort, porté, tenu, prison, exécution, gel), comme le mode staff : la téléportation sortirait de la scène |
| `/douane file` | idem | — | La file dans l'ordre de passage (attente, convocation, village, 2ᵉ passage) |
| `/douane appeler [suivant\|joueur]` | examinateur en mode | — | Prend le bureau où il se trouve (libre, ou déjà le sien), sinon le sien, sinon le premier libre ; candidat et examinateur y sont téléportés ; dossier chargé. Une décision au premier essai d'envoi (3 s au plus) fait patienter ; une décision en attente d'envoi ne bloque plus le bureau (le candidat est déjà sorti, voir `decision`) |
| `/douane renvoyer` | idem | — | Le candidat du bureau retourne au hall, **en tête** de file |
| `/douane retirer <joueur> <motif…>` | examinateur | — | Expulsion de la douane, sans décision, motif montré au joueur. **Refus local** pour cette place jusqu'à la fin de sa fenêtre d'entrée (au moins `reprise-minutes` ; 2 h si la place est inconnue) : il ne revient pas au hall ; une autre réservation passe. Remonté à l'API par la présence `depart`, puis `retrait` (motif, examinateur) : la place passe `CANCELLED` avec le motif, sans pénalité, et le candidat est prévenu (fil du launcher, MP Discord s'il est lié). L'API exige un examinateur reconnu (rôle web Relecteur whitelist ou plus, ce compte Minecraft lié), sinon 403 : la place reste alors `BOOKED` (à gérer au panel) et le refus local, en mémoire, tombe au redémarrage de ShinobiCore. Même repli face à une API d'avant le 25/10, qui refuse `retrait` (400) |
| `/douane dossier [joueur]` | examinateur | — | Fiche résumée (`GET /game/douane/dossier`, lecture inscrite à l'audit de l'API) |
| `/douane question [montrer\|masquer]` | examinateur en mode | — | Tirage au hasard (montré à l'examinateur seul) / affichage chez le candidat |
| `/douane notes <texte…>` · `-` | idem | — | Notes privées jointes à la décision (4 000 caractères au plus) |
| `/douane decision accepter\|revoir\|refuser [motif…]` | idem | — | Motif obligatoire hors acceptation (2 000 au plus), visible du joueur. API muette : la décision reste dans la file d'envoi, et **dès le premier échec réseau** le candidat sort (écran puis expulsion « La douane est terminée. Résultat sous peu dans ton launcher. ») et le bureau se libère ; s'il revient avant l'envoi, l'aiguillage le refuse avec le même texte |
| `/modeexaminateur` (`modeexam`) | Helper+ | `reborn.douane.examinateur` (op) | Mode examinateur : visible, nametag « Examinateur », mode Aventure, aucune mécanique RP (cadre `HORS_JEU.DOUANE`), aucune commande RP. Mène au hall et ramène au point de départ. Refusé dans les mêmes états que le mode staff (KO, mort, porté, tenu, prison, exécution) et gelé. Exclusif avec le mode staff et le mode animation ; tombe à la déconnexion (retour **avant** la sauvegarde du personnage), à la sortie du monde, et dès que le joueur perd ses droits d'examinateur (grade ou permission retirés, vérifié chaque seconde) |

Droits d'examinateur : grade `reborn.staff.*` **Helper au minimum** ET `reborn.douane.examinateur`. Côté API, la
décision exige en plus le rôle web `WHITELIST_REVIEWER` ou plus avec le même compte Minecraft.

**Fichiers** : `douane-envois.yml` (décisions en attente d'envoi, reprises au démarrage). Il contient les **notes privées de l'examinateur** : à ne jamais partager.

**Journal** : `JOUEUR` — `DOUANE_ARRIVEE`, `DOUANE_DEPART`, `DOUANE_ACCEPTE`, `DOUANE_A_REVOIR`, `DOUANE_REFUSE`,
`DOUANE_RESULTAT_DIFFERE` (sorti, décision en attente d'envoi), `DOUANE_REPORT`, `ACCES_REFUSE` (expulsion à l'aiguillage, avec la raison), `ACCES_GUARDIAN` (jeu normal sur la seule
attestation, API muette) ; `STAFF` — `MODE_EXAMINATEUR` (entrée, sortie et durée), `DOUANE_ALLER`, `DOUANE_APPEL`,
`DOUANE_RENVOI`, `DOUANE_RETRAIT`, `DOUANE_DOSSIER`, `DOUANE_QUESTION`, `DOUANE_QUESTION_MONTREE`, `DOUANE_DECISION`
(envoyée), `DOUANE_DECISION_OK`, `DOUANE_DECISION_REFUSEE` ; `SYSTEME` — `DOUANE_OUVERTE`, `DOUANE_FERMEE`. Poste de
garde : alerte `douane` « Candidat arrivé à la douane · pseudo », retirée à l'appel, au départ ou à la décision.

### 4 decies.2 Aiguillage à la connexion (`douane.enabled: true`, douane ouverte ou fermée)

1. **Pré-login** (asynchrone) : `GET /v1/game/acces/:mcUuid`, délai `http-ms`. `portee: "aucune"` → connexion refusée
   tout de suite avec le `message` de l'API (sauf un op, qui passe à l'étape 2). `portee: "douane"` pour une place dont
   le candidat a été retiré ou reporté (refus local) → refusée aussi, avec le même texte.
2. **Arrivée** (un tick après le JOIN, avant toute sélection ; du JOIN à ce tick, le joueur est figé : ni tchat, ni
   commande, ni téléportation, ni interaction) :
   - membre du staff en jeu (op, `reborn.staff.*`, `shinobicore.staff`) → **sélection**, jamais le hall ;
   - preuve `play` (API, ou marque `reborn.scope` posée par l'**instance chargée et active** de RebornGuardian,
     comparée par identité : tout autre propriétaire, même nommé « RebornGuardian », est ignoré) → **sélection** ;
   - preuve `douane` → **hall** ; si les deux sources divergent, la plus restrictive gagne. Douane **fermée** (voix
     du hall fermé non réglée, §4 decies.1) : expulsion « La douane est fermée pour le moment. Réessaie plus tard. » ;
     décision de l'oral encore en attente d'envoi : expulsion « La douane est terminée. Résultat sous peu dans ton
     launcher. » ;
   - aucune preuve → **attente neutre** : écran opaque « Vérification de l'accès… », immobile, caché des autres (et
     de ceux qui se connectent ensuite), voix coupée (`douane.voix.*`), sans tchat ni commande ni interaction ; la
     marque de Guardian aiguille dès qu'elle arrive ; au bout de `preuve-secondes` : expulsion « Accès non vérifié.
     Réessaie dans un instant. » ;
   - retiré ou reporté de cette place (refus local, même sans réponse de l'API) → expulsion, avant toute admission.
3. **Refus par défaut** : la sélection ne s'ouvre (ni à la connexion, ni par la touche du mod, ni par l'ancienne GUI)
   qu'après une preuve positive de `play` ou l'acceptation à la douane. API muette **et** Guardian absent = expulsion.
4. **Contrôle tardif** : aiguillé sur la seule réponse `play` de l'API, un joueur dont la marque Guardian arrive en
   `douane` est expulsé (« Accès à revérifier »). Surveillance de `preuve-secondes` ; jamais pour le staff. Pendant
   la surveillance, la sélection s'ouvre mais le **choix** d'un personnage (sélection, création, ancienne GUI) ne
   s'applique pas : il est retenu et rejoué dès la marque `play` (moins d'une seconde avec Guardian 0.2.0) ou à la
   fin du délai ; une marque `douane` l'annule et expulse.
5. **Rechargement à chaud** : seuls le staff et les porteurs de la marque `play` de Guardian restent en jeu ; les
   autres (candidats, joueurs en attente : la file est perdue) sont expulsés (« Accès à revérifier »). À l'arrêt du
   plugin, candidats et joueurs figés sont expulsés (« La douane redémarre. Reconnecte-toi dans un instant. »).

Douane coupée (`douane.enabled: false`) : sélection directe, mais une marque `douane` de Guardian expulse (« La
douane n'est pas ouverte sur ce serveur. ») : tout de suite si elle est déjà là à l'arrivée, sinon dès qu'elle arrive
dans les `preuve-secondes`. Pendant ce délai, le choix d'un personnage attend la fin du contrôle, comme au point 4 :
un candidat n'arrive jamais en jeu normal, même si `accept-douane-tokens` est activé par erreur. Le staff n'est
jamais surveillé. Voix du hall fermé non réglée avec `enabled: true` : ce n'est **pas** la douane coupée, mais la
douane fermée (aiguillage ci-dessus, aucune admission au hall).

**Au hall** : Aventure, aucun dégât, faim figée, inventaire vanilla vide, skin Minecraft, **pseudo** sur le nametag et
au tchat. Le hall n'est **ouvert** qu'avec un encadrant dans le monde (examinateur en mode qui a encore ses droits,
ou staff Helper+) ;
fermé : écran opaque « DOUANE · Ouverture dès l'arrivée d'un examinateur », immobile, tchat coupé, voix coupée (sauf
`douane.voix.non-coupee-acceptee`). Confinement : hors zone → retour au point ; aucune téléportation qui ne vienne pas de la
douane ; seule `/douane` répond ; sacoche, fiche, techniques n'ont rien à ouvrir (aucun personnage). Tchat de la douane
**par salle** : le hall, et chaque bureau (son candidat et son examinateur) ; rien ne passe du hall au bureau ni du
bureau au hall ; le staff en mode staff lit tout. Le tchat du monde n'y entre pas : ni candidats, ni examinateurs
en mode, ni staff venu par `/douane aller` hors mode staff ne le lisent. Tout autre occupant du monde hors
mode staff (staff venu par `/douane aller`) est aussi dans le cadre `HORS_JEU.DOUANE` : aucune mécanique RP, sauf en
mode construction. File : en tête (renvoyés, examinateur parti), puis heure de convocation, puis arrivée ; présence
`arrivee` / `appel` / `depart` remontée à l'API (plus `retrait` et `report`, §4 decies.3). Coupure : côté
ShinobiCore, place gardée `reprise-minutes` (retour au bureau si l'examinateur y est encore ; rang en tête et
questions déjà tirées repris). Le retour exige que l'API accorde encore la portée `douane` (jeton du launcher et
`GET /v1/game/acces`) : après H + 30, il dépend de la reprise après coupure côté API (fiche §3.3) ; sans elle, seule
la fenêtre d'entrée compte. Hall fermé **sans interruption** depuis
`report-grace-minutes`, et `report-minutes` passées depuis la convocation : expulsion « Séance reportée… » et refus
local pour cette place (comme un retrait) ; jamais pour un candidat déjà appelé ou remis en tête. À toute sortie
(décision, retrait, report, déconnexion, y compris pendant l'écran Bienvenue ou de résultat), le mode de jeu par
défaut du serveur est rendu : l'Aventure de la douane ne reste pas sur le compte.

### 4 decies.3 Routes signées (ShinobiCore → API)

En-têtes `X-Reborn-Server` (= `reborn.server-id`), `X-Reborn-Timestamp` (secondes Unix), `X-Reborn-Nonce` (UUID neuf),
`X-Reborn-Signature` = hex minuscule de HMAC-SHA256(secret, chaîne). Chaîne (UTF-8, `\n`, pas de `\n` final) :
`REBORN-GAME-V1`, méthode, chemin brut (`/v1/…`, requête comprise), serveur, horodatage, nonce, corps brut (vide pour
un GET). Corps POST en `application/json; charset=utf-8`, mêmes octets que ceux signés. Implémentation :
`douane/SignatureJeu` (vérifiée octet pour octet contre `chaineASigner` / `signer` de l'API) et `douane/DouaneClient`.

| Route | Quand | Si l'API ne répond pas |
|---|---|---|
| `GET /v1/game/acces/:mcUuid` | Pré-login ; relue après l'arrivée si la place est inconnue ; relue après l'acceptation (bloc `candidature` → création) | Pas de preuve API : attente de Guardian |
| `GET /v1/game/douane/dossier/:mcUuid?examinateur=` | Appel, `/douane dossier` | Message à l'examinateur |
| `POST /v1/game/douane/decision` | Décision | **File locale** (`douane-envois.yml`) : renvoi toutes les `renvoi-secondes` (ou `Retry-After`) sur délai, 429 ou 5xx ; un autre 4xx est définitif (message à l'examinateur). Le joueur n'est **jamais** promu sans un 200 ; `dejaTraitee: true` vaut succès |
| `POST /v1/game/douane/presence` | `arrivee`, `appel` (avec `mcUuidExaminateur`), `depart`. Au retrait et au report : `depart`, puis `retrait` (`motif` ≤ 2 000 obligatoire, `mcUuidExaminateur` d'un examinateur reconnu, sinon 400 / 403) ou `report` (sans motif) : l'API passe la place `CANCELLED` avec son motif (« Séance reportée : aucun examinateur présent » pour un report), sans pénalité, et prévient le candidat. Une API d'avant le 25/10 refuse ces deux événements (400, sans suite) | Ignoré |
| `POST /v1/game/characters/sync` | Personnages du serveur (§4 decies.8) | File de reprise (`synchro-personnages.json`) |

**Côté API** (`.env` en local ; en prod, `.env.prod` lu à travers `infra/docker-compose.prod.yml`, où ces variables
sont câblées)

| Variable | Défaut | Rôle |
|---|---|---|
| `REBORN_GAME_SECRETS` | vide | **Prioritaire.** Un secret par serveur, `id:secret` séparés par des virgules ; l'identifiant est le même que `server-id` de Guardian et `reborn.server-id` de ShinobiCore. 32 caractères au moins, jamais égal au secret du bot ni à celui du jeton de jeu |
| `REBORN_GAME_SECRET` | vide | Repli : un seul secret pour tous les serveurs (signalé au démarrage de l'API). Les deux vides : `/v1/game/acces`, `/v1/game/douane/*` et `/v1/game/characters/sync` répondent 503, aucune décision ne part et seul Guardian aiguille les joueurs |
| `ADMIN_BASE_URL` | vide | Adresse du panel. Vide : `lienPanel` vaut null dans le dossier et « Ouvrir dans le panel » disparaît |
| `REBORN_CHARACTERS_SERVER_IDS` | `prod` | Serveurs montrés dans « Mes personnages » du launcher (§4 decies.8), séparés par des virgules. Jamais l'identifiant du dev : ses personnages de test arrivent dans la même base |

**Mise en service, avant `REBORN_DOUANE_ENABLED=true`** (§5.4, transition, étape 4)
1. Secret du jeu posé **des deux côtés** : `REBORN_GAME_SECRETS` (ou `REBORN_GAME_SECRET`) sur l'API, et
   `REBORN_GAME_SECRET` (ou `reborn.game-secret`) pour ShinobiCore.
2. `reborn.server-id` renseigné (ou `REBORN_SERVER_ID`), même valeur que `server-id` de Guardian.
3. `douane.voix.couper` et `douane.voix.rendre` remplies.
4. Au démarrage, relever la ligne « [douane] active … routes du jeu : prêtes (serveur …) ». « FERMÉE » ou un motif à
   la place de « prêtes » : corriger avant d'activer le drapeau.

### 4 decies.4 Canal `reborn:douane` — vers le candidat (S → C)

Chaque message S → C porte `"v":1`.

| `t` | Champs | Affichage attendu (DA : subtil, aucun kanji, style du Poste de garde v3) |
|---|---|---|
| `ligne` | `etat` (`attente` \| `ferme` \| `bureau`), `texte`, `rang` et `total` (en attente seulement) | Une seule ligne fine en haut, Inter 7 sur un voile léger, filet d'or d'1 px : « DOUANE · En attente · 3ᵉ », « DOUANE · Ouverture dès l'arrivée d'un examinateur », « DOUANE · Entretien en cours ». Envoyée à chaque changement et toutes les 10 s |
| `attente` | `on`, `texte` | Écran **opaque** neutre (jamais le monde derrière), texte centré : « Vérification de l'accès… » ou hall fermé. `on:false` = l'effacer |
| `appel` | `texte` (« Un examinateur t'appelle »), `fondu` (ticks, 10) | Ligne d'appel puis fondu de 0,5 s ; la téléportation au bureau suit côté serveur (≈ 10 ticks) |
| `question` | `texte` (vide = effacer) | Une ligne en haut : « Question · … » |
| `bienvenue` | `titre` (« Bienvenue sur Reborn »), `s` (3) | Écran opaque, nuit, titre or et filet ; la sélection s'ouvre ensuite (roster sur `reborn:character`) |
| `resultat` | `resultat` (`NEEDS_REVISION` \| `REJECTED` \| `PENDING`), `texte`, `s` (8) | Écran court avec `texte`, puis expulsion avec le même texte : « La douane n'est pas validée aujourd'hui. Le commentaire de l'examinateur est dans ton launcher. », ou, pour `PENDING` (décision en attente d'envoi, API muette), « La douane est terminée. Résultat sous peu dans ton launcher. » |
| `plaques` | `examinateurs` (UUID des examinateurs en mode dans le monde) | Nametag « Examinateur » au-dessus de ces joueurs ; au-dessus des autres occupants du monde de la douane, le **pseudo** du profil à la place d'« Inconnu » (`reborn:tablist` ne change pas). Envoyé à tous les occupants qui écoutent le canal, à chaque changement et toutes les 10 s. Vaut jusqu'à `fin` ou jusqu'au changement de monde |
| `fin` | — | Sortie de la douane : tout effacer (ligne, question, écran) et cesser d'appliquer les `plaques`. Envoyé aussi à tout joueur qui quitte le monde de la douane (staff, examinateur) |
| `toast` | `m`, `erreur` | Notification courte (aussi pour l'examinateur) |

Le serveur n'envoie **aucun roster** à un candidat : l'écran de sélection ne s'ouvre pas (`RebornHudClient`).

### 4 decies.5 Canal `reborn:douane` — onglet Douane du Poste de garde (S → C)

Envoyé aux seuls joueurs qui ont les droits d'examinateur (grade Helper+ et `reborn.douane.examinateur`) et qui
écoutent le canal.

| `t` | Champs |
|---|---|
| `etat` | `actif`, `ouvert`, `mode` (le spectateur est en mode examinateur), `peut` ; `file` : `[{u, pseudo, rang, attenteMin, convocation ("21:00"), convocationAt (ms), village, deuxiemePassage, enTete}]` ; `bureaux` : `[{id, libre, examinateur, examinateurPseudo, candidat, candidatPseudo, absent, envoi ("aucun" \| "attente")}]` ; `monBureau` (id ou null) ; `question` `{texte, montree}` si le spectateur a un bureau et une question tirée ; `enAttente` (compteur de l'onglet) ; `envoisEnAttente`. Envoyé dans la seconde qui suit un changement, toutes les 5 s, et tout de suite sur demande (`a: "etat"`) |
| `dossier` | `u` (candidat) et `dossier` = la réponse de `GET /game/douane/dossier` **telle quelle** (`candidat`, `personnage`, `extraits`, `noteEcrit`, `voix`, `passage`, `lienPanel`), ou `erreur`. Volet élargi ; « Ouvrir dans le panel » ouvre `lienPanel` côté client |
| `tirage` | `texte`, `montree`, `reste` (questions jamais tirées pour ce candidat) |
| `envoi` | `etat` (`en_cours` \| `attente` \| `ok` \| `erreur`), `resultat`, `texte` (« Décision en attente d'envoi… », message de l'API…) |
| `mode` | `examinateur` (booléen) : ligne fine en haut à droite, comme le mode animation |

### 4 decies.6 Canal `reborn:douane` — demandes du Poste de garde (C → S)

32 Kio au plus ; ignorées sans les droits d'examinateur. Mêmes contrôles que les commandes.

| `a` | Champs | Équivalent |
|---|---|---|
| `etat` | — | instantané `etat` |
| `mode` | — | `/modeexaminateur` |
| `aller` · `quitter` | — | `/douane aller` · `quitter` |
| `appeler` | `u` facultatif (UUID ou pseudo ; absent = le suivant) | `/douane appeler` |
| `renvoyer` | — | `/douane renvoyer` |
| `retirer` | `u`, `motif` | `/douane retirer` |
| `dossier` | `u` facultatif (absent = le candidat du bureau) | `/douane dossier` |
| `question` · `montrer` · `masquer` | — | `/douane question [montrer\|masquer]` |
| `notes` | `texte` | `/douane notes` |
| `decision` | `resultat` (`APPROVED` \| `NEEDS_REVISION` \| `REJECTED`), `motif` (≤ 2 000, obligatoire hors `APPROVED`), `notes` facultatif (≤ 4 000 ; absent = celles de `/douane notes`) | `/douane decision` |

### 4 decies.7 Sans le mod (client qui n'écoute pas `reborn:douane`)

Ligne → barre d'action toutes les 2 s ; écran d'attente → écran noir de `reborn:ecran` (§4 bis.4) s'il est écouté,
sinon titre ; Cécité et Obscurité infinies dans tous les cas pendant l'attente et hall fermé ; appel, Bienvenue,
résultat → titres ; question → ligne de tchat ; dossier → résumé au tchat avec un lien cliquable vers le panel ; envois
et refus → tchat.

### 4 decies.8 Synchronisation des personnages (lot J, 25/10)

> ShinobiCore `character/sync/` (`SynchroPersonnages`, `PhotoPersonnage`) → API `POST /v1/game/characters/sync`
> (contrat complet en tête de `apps/api/src/game/game-personnages.service.ts`), lu par `GET /v1/me/characters`
> (« Mes personnages » du launcher). Conception : [`../gameplay/CANDIDATURE_ET_DOUANE.md`](../gameplay/CANDIDATURE_ET_DOUANE.md) §4.5.

- **Signature** : la même que les routes de la douane (§4 decies.3), avec `reborn.server-id` et le secret du jeu ;
  le serveur est celui de `X-Reborn-Server`, jamais lu dans le corps. 120 envois par minute et par serveur au plus.
- **Corps** : `{ "characters": [ … ] }`, 1 à 200 **photos complètes** (tout le personnage, temps de jeu compris) ;
  chaque photo porte `snapshotAt`, et l'API n'écrase jamais une photo plus récente.
- **Déclencheurs** : création, changement de personnage, déconnexion, suppression (photo `deleted`), et chaque
  minute tout personnage chargé dont le contenu a changé (mort RP, actions du staff, grade…) ; le temps de jeu seul
  part au plus toutes les 5 min. **Rattrapage complet** de `characters/*.yml` au démarrage.
- **Réponse** : un résultat par photo (`cree`, `maj`, `perime`, `refuse`, `conflit` de N°) ; aucun n'est renvoyé.
  Renvoi seulement sur erreur réseau, 404, 429, 5xx, ou 401 / 403 (espacé de 10 min) ; 400 / 413 : lot abandonné.
- **Réglage** : `reborn.sync-personnages` (vrai par défaut ; le temps de jeu par personnage est compté même à
  `false`). **Fichier** : `synchro-personnages.json`, file de reprise gardée entre deux démarrages.
- **Temps de jeu** : `play-minutes` et `last-seen-at` dans le YAML du personnage, comptés depuis cette version ; le
  passé ne se reconstitue pas (« compté depuis le JJ/MM » dans le launcher).

---

## 4 undecies. Concentration — plaques (lot 4, étape B, 07/11) et traces de pas (étape C, 08/11, §4 undecies.5)

Plaques posées par le staff, lues **seulement en concentration, face à l'objet** (décisions du 01/11 et du 07/11). Code :
`ShinobiCore concentration/` (`ConcentrationModule`, `ConcentrationCanal`, `plaque/*`), mod `concentration/Plaques`,
`HaloPlaque`, outil `staff/GardePlaques`. **Le texte n'atteint jamais un client qui n'est pas concentré devant la
plaque.**

### 4 undecies.1 Règles (serveur)

- **Concentré** = le serveur l'a accepté à `on` et le revérifie à **chaque** demande de texte et toutes les 2 s : mort,
  spectateur, écran noir du staff, et la capacité **`CONCENTRER`** de la matrice d'états (`etats.yml` : `vital.MORT`,
  `vital.INCONSCIENT`, `vital.A_TERRE`, `cadre.HORS_JEU` (sélection, hors jeu), `cadre.HORS_JEU.CINEMATIQUE`,
  `cadre.HORS_JEU.DOUANE`) → refus ou fin imposée (`etat on:false`). Changement de personnage, mort, déconnexion : fin.
- **Lecture** (`PlaqueService.verifierLecture`) : plaque lisible (active, hors corbeille, non expirée), même monde, yeux
  à **portée + 1,5** bloc de la boîte (portée 6 par défaut, 2 à 16), dans un cône de 60° autour du regard (garde-fou ;
  le mod choisit à 25°), **ligne de vue réelle** (`PlaqueRegles.enVue`) : le rayon doit atteindre la boîte sans bloc
  plein avant — un mur bloque aussi un meuble ou un cadre ; seules les **barrières** collées au meuble (hitbox Nexo, à un
  bloc de sa boîte au plus) se traversent. Entité disparue (meuble cassé) : plus lue ni signalée, marquée « Absente »
  au staff. Plaque d'objet à plusieurs exemplaires : il suffit que l'un d'eux soit devant le joueur.
- **Débit** : `on` 4 par seconde (au-delà : `etat on:false`, « Trop vite. ») ; `off` jamais limité ; `lire` 10 par
  seconde. Une lecture n'est comptée (« lue N fois », journal `INTERACTION PLAQUE_LUE` si `journal-lectures`) qu'une fois
  par joueur, plaque et révision pendant sa connexion.

### 4 undecies.2 Canal `reborn:concentration` (JSON UTF-8 brut, `v` = 1, champs inconnus ignorés)

| Sens | Message | Effet |
|---|---|---|
| C → S | `{"v":1,"a":"on"}` / `{"v":1,"a":"off"}` | Entrée (revérifiée) / sortie |
| S → C | `{"v":1,"t":"etat","on":true}` | Accepté : les ancres suivent |
| S → C | `{"v":1,"t":"etat","on":false,"raison":"…"}` | Refus ou fin imposée : le mod ferme le mode |
| S → C | `{"v":1,"t":"ancres","l":[…]}` — bloc : `{"id","rev","k":"bloc","x","y","z","b":[dx,dy,dz],"p"}` ; entité : `{"id","rev","k":"entite","x","y","z","w","h","p"}` | Plaques lisibles à 32 blocs (`ancres-portee`), **sans le texte** ; à l'entrée puis toutes les 2 s si la liste change ; un objet porteur part comme une entité |
| C → S | `{"v":1,"a":"lire","id":"P1A"}` | Demande du texte de la plaque en face |
| S → C | `{"v":1,"t":"texte","id","rev","segs":[[texte, couleur]…],"halo"}` | Seulement si toutes les règles passent ; `halo` (planche c6, 08/11) : **absent = ivoire-or**, `"aucun"`, ou la lueur `"RRGGBB"` — un mod plus ancien l'ignore (ivoire-or) |
| S → C | `{"v":1,"t":"texte_refus","id"}` | Silencieux côté mod (pas de nouvelle demande pendant 1,5 s) |
| S → C | `{"v":1,"t":"traces","plein"?,"o":[ox,oy,oz],"a":[…],"r":[…]}` | Traces de pas des autres joueurs (étape C, §4 undecies.5), aux seuls concentrés |

Côté mod : sélection **automatique** de la plaque en face (portée, ligne de vue, 25° autour de la caméra ; la plus
centrée, la plus proche à 3° près ; hystérésis 5° ; grâce 150 ms), cache du texte par `(id, rev)`, texte
`Gabarit.STELE` **ancré devant l'objet** (capitales 84 / profondeur, 10 à 16 px), halo de la couleur reçue (ivoire-or
par défaut ; `HaloPlaque.Palette.depuis` dérive cœur, voile et étincelles de la seule lueur), pages au clic gauche.

### 4 undecies.3 Outil « Plaques » du Poste de garde (`reborn:staff`, C → S, champ `a`)

| `a` | Droits | Champs | Réponse |
|---|---|---|---|
| `plaques` | Helper ; animateur en mode animation (les siennes) | `r` (64, 256 au plus), `q` | `plaques` |
| `plaque_creer` | Modérateur ; animateur (temporaire, 24 h au plus, expiration obligatoire) | `ancre` (`{"k":"bloc","x","y","z","b":[dx,dy,dz]}`, `{"k":"entite","e":uuid}` ou `{"k":"objet"}` = objet en main), `segs` ou `texte` (balises), `titre`, `p` (2-16), `expire` (min, 0 = jamais), `halo` (absent ou vide = ivoire-or, `"aucun"`, `"RRGGBB"`) | `toast` puis `plaques` (`dernier` = id) |
| `plaque_modifier` | Modérateur ; l'animateur, ses temporaires | `id` + champs à changer, `actif`, `halo` (seulement s'il change ; vide = retour à l'ivoire-or) | idem |
| `plaque_deplacer` | idem (pas une plaque d'objet) | `id`, `ancre` | idem |
| `plaque_suppr` | idem | `id`, `motif` (≥ 3) → corbeille 30 jours | idem |
| `plaque_restaurer` | Admin | `id` | idem |
| `plaque_tp` | Helper | `id` → place sûre devant l'ancre, journal `PLAQUE_TP` | idem |

Réponse `plaques` : `grade`, `anim`, `peutCreer`, `temporaire`, `peutRestaurer`, `voirTout`, `rayon`, `texteMax`,
`dernier` ; `l` = 60 plaques au plus, chacune `{id, titre, texte (160), segs, k, monde, x, y, z, b ou w, h, e, dist, p,
actif, expire (min restantes), temporaire, rev, halo?, par, le, modifPar, modifLe, lectures, moi, peutModifier, absente?}` ;
`corbeille` (Helper et plus) = `[{id, titre, texte, k, monde, par, le, motif, reste (jours)}]`. Ancre vérifiée au
serveur : même monde, 8 blocs des yeux (+ 1), boîte de 32 blocs par côté au plus, entité chargée, jamais un joueur.
`StaffPanel` laisse passer les actions `plaque*` sans grade : `PlaquesPanel` relit les droits (animateur en mode
animation).

### 4 undecies.4 Fichier, réglages, journal

- `plugins/ShinobiCore/plaques.yml` : écriture **atomique** différée (`.tmp` puis renommage, la plus récente gagne).
  **Fichier illisible ou YAML invalide** : jamais écrasé — copie `plaques.yml.corrompu-<date>`, log **SEVERE**,
  créations et écritures **bloquées** jusqu'à `/sc reload` après correction (les identifiants ne sont jamais réutilisés :
  le compteur repart au-dessus du plus grand id lu).
- `config.yml` › `concentration.plaques` : `ancres-portee` (32), `portee-defaut` (6), `journal-lectures` (false).
- **Halo** (planche c6, décision du 07/11, 08/11) : `Plaque.halo` — clé `halo` **absente = ivoire-or** (aucune migration :
  les plaques déjà posées gardent leur halo) ; `halo: aucun` = le texte seul ; sinon la lueur `halo: "6FB4FF"`. Saisie
  normalisée par `PlaqueRegles.lireHalo` (`^(aucun|[0-9A-Fa-f]{6})$`, `#` facultatif, mis en majuscules ; `ivoire`,
  vide ou `FFCC7A` = absent). À la main, **mettre la couleur entre guillemets** : YAML lit `012345` en octal — une
  valeur incomprise rejette la plaque et bloque les écritures, comme toute erreur du fichier. Changer le halo fait monter
  `rev` (le cache `(id, rev)` des clients tombe) et s'inscrit au journal : `PLAQUE_MODIFIEE · halo #FFCC7A (ivoire-or)
  → #6FB4FF`.
- Journal `STAFF` : `PLAQUE_CREEE`, `PLAQUE_MODIFIEE`, `PLAQUE_TEXTE` (texte entier en morceaux de 550),
  `PLAQUE_DEPLACEE`, `PLAQUE_SUPPRIMEE`, `PLAQUE_RESTAUREE`, `PLAQUE_EXPIREE`, `PLAQUE_PURGEE`, `PLAQUE_TP`,
  `PLAQUE_REFUS`.

### 4 undecies.5 Traces de pas (étape C, planche c7, décision du 08/11)

Code : `ShinobiCore concentration/trace/` (`TraceService` pour le serveur ; `TraceRegles`, `TraceMarche`, `TraceStore`,
`TraceProtocole`, sans dépendance au serveur, testés par `TraceReglesTest` et `TraceStoreTest`), mod `concentration/Traces`.

- **Relevé** : toutes les 4 ticks, pour chaque joueur qui marque, un pas tous les **1,2 bloc** (sprint 2, accroupi 0,8,
  chargé 1, × racine de l'échelle du personnage), posé le long du segment parcouru, à plat sur le dessus de la **forme de
  collision** (neige en couches, boue, sable des âmes : sur la surface visible, sinon le pas y serait caché). Gauche et
  droite alternent, écart latéral 0,12 × échelle, pointe tournée de 6° vers l'extérieur. Plus de 6 blocs en un relevé au sol
  (téléportation) : rien.
- **Saut** : il ne coupe pas la marche. Rien en l'air, **un pas à l'atterrissage**, guetté à chaque tick pour les seuls joueurs
  en l'air (courir en sautant ne touche le sol que 1 à 2 ticks sur 13, le relevé le raterait). Sauter sur place ne pose rien.
- **Sprint** : lu à la **vitesse réelle** (`vitesse-sprint`, 5,8 blocs/s, mesurée sur 8 ticks ; × 1,27 sur un saut), pas au
  drapeau de sprint Minecraft, qui veut dire trot ou sprint. Le trot laisse des pas de marche.
- **Pas de trace** : mode staff, vanish, spectateur, en vol ou planeur, sur ou dans l'eau (nénuphar compris), monture, porté
  ou tenu (c'est le porteur qui marque, drapeau **chargé**), cinématique, sélection du personnage, douane, sans personnage,
  mort.
- **Durée de vie**, fixée à la pose : `vie-base-secondes` (**7200, 2 h**, décision du 08/11 : « une trace de pas reste », elle sert à savoir si quelqu'un est passé) × sol (× 2 sable, neige, boue ; × 0,4 pierre, bois, chemin,
  dalles, escaliers ; × 1 le reste) × météo (× 0,5 pluie et vent de sable, × 0,3 blizzard, tempête de sable, orage ; météo
  RP du lieu `MeteoService.typeLieu`, zones comprises, **sans les météos individuelles** ; pluie et orage du monde sauf dans
  les biomes où il ne pleut pas, `TraceRegles.biomeSec` : désert, savanes, badlands, Nether, End ; rien sous un toit) × 0,5
  accroupi. Une pluie qui arrive après la pose ne raccourcit pas les pas déjà là.
- **Mémoire seule**, perdues au redémarrage : anneau de **1024** pas par tronçon (`max-troncon`, 96 ne tenait que 27 s de va-et-vient), **500 000** au plus sur le serveur (`max-global`, le
  plus vieux part). Mesuré au tas d'une JVM 25 (`Trace`, anneaux, tables des tronçons ; pistes denses ou tronçons peu remplis) :
  **93 à 109 octets par pas, environ 50 Mo au plus**. Rien ne parcourt tout : ordre d'arrivée chaîné dans les pas (ôter un pas : O(1), plafond :
  O(1), anneau : 1024 au plus), balayage borné à **5 000 pas par seconde** qui reprend où il s'était arrêté (`TraceStore.balayer`,
  un tour de 500 000 pas en 100 s ; 0,1 ms sans expiré, 10 ms au pire, un pas sur deux expiré ; envoi à un concentré dans une zone pleine, 25 tronçons de 1024 pas : 3 ms en moyenne, 6 ms au pire, une fois par seconde). Fin de l'anneau ou du plafond : le plus vieux part, même avant sa durée de vie. Un pas expiré pas encore balayé
  n'est jamais envoyé. Le code a les mêmes valeurs par défaut que `config.yml` : un serveur sans section `traces` les prend.
- **Qui voit** : tout joueur concentré voit les traces des **autres**, jamais les siennes. Pleines à 16 blocs, rien à 24, côté
  mod ; le serveur envoie les 320 plus proches à 28 blocs. Aucun coût. Personne ne sait qu'on regarde. Avant chaque envoi, le
  droit est relu comme pour une demande de texte (`ConcentrationCanal.maintenir`) : à terre, cinématique, douane… rien ne part,
  `etat on:false`.
- **Anonymat** : jamais de nom ni d'UUID. Clé de piste 16 bits = SHA-256(marcheur, spectateur, jour de naissance du pas en UTC,
  sel tiré au démarrage) : relie les pas d'une piste pour ce spectateur ; un pas garde sa clé toute sa vie, le renvoyer après
  minuit ne relie pas deux jours. Clés différentes d'un spectateur à l'autre, mais `id` commun : deux clients qui comparent ce
  qu'ils reçoivent peuvent se dire « même piste », jamais à qui elle est. Le mod la reçoit mais ne s'en sert pas encore (même
  semelle pour tous) ; réservée au suivi d'une piste (flair Inuzuka, plus tard).
- **Message** : `plein` = la liste remplace tout (à l'entrée, au changement de monde) ; sinon différentiel chaque seconde, rien
  s'il n'y a rien de neuf. `a` = 10 entiers à plat par pas : `id, clé, dx, dy, dz (1/32 de bloc depuis o), angle (degrés),
  drapeaux, échelle %, âge (s), vie (s)` ; drapeaux : 1 droit, 2 sprint, 4 accroupi, 8 chargé, 16 sang. `r` = id à oublier.
  De 30 à 53 octets par pas (âges et vies à 5 chiffres), environ 17 Ko au pire à l'entrée, plus environ 3 Ko de retraits, sous la limite de 32 766 octets de `sendPluginMessage`. Un mod plus ancien ignore le message.
- **Sang** des blessés (moins de la moitié de leur vie, deux texels éteints au talon) : option `sang`, coupée au départ.
- **Réglages** `config.yml › concentration.traces` : `actif`, `vie-base-secondes`, `vitesse-sprint`, `sang`, `max-troncon`,
  `max-global` (absents d'un `config.yml` du disque : ces défauts). `actif: false` (`/sc reload`) arrête tout dans la seconde :
  plus de relevé ni d'envoi, mémoire vidée, et un message `plein` vide efface les traces de l'écran des concentrés.

## 4 duodecies. Byakugan — ShinobiCore `reborn:dojutsu` (lot 5, étape B, 09/11)

Décision du 09/11 : « l'encre ne donne rien, c'est pas beau » (celle de la maquette ; l'encre blanche de Ketto est rétablie
le même jour, côté mod seulement) et `ByakuganVision.java` (ShinobiSense, non commité) **ne sera pas commité** : un vrai
Byakugan à nous, côté ShinobiCore (`dojutsu/ByakuganService`, règles pures
`dojutsu/ByakuganRegles`, tests `ByakuganReglesTest`). Le rendu est entièrement côté mod (§ MOD_HUD, `byakugan/`) :
le serveur décide, paie et coupe, il ne dessine rien et ne dit rien au tchat.

### 4 duodecies.1 Règles (serveur)

| | |
|---|---|
| **Qui** | Personnage actif d'un clan de `dojutsu.byakugan.clans` (Hyūga, Ōtsutsuki ; accents et casse ignorés) **et**, si `yeux: true`, au moins un œil qui voit, Byakugan ou œil natif du clan (chirurgie des yeux : un Hyūga sans ses deux yeux ne l'a plus). Staff : `/sense byakugan` (permission `shinobisense.dojutsu.any`), sans clan ni coût |
| **Coût** | `cout-pct-seconde` (0,1) % de la réserve par seconde, débité toutes les 0,5 s (`ChakraPool.consume`) ; réserve vide : fin « Ton chakra est épuisé. ». Depuis le 08/12, jamais débité jusqu'à zéro (`ByakuganRegles.peutPayer`, il reste toujours plus de 0,01) : une réserve à zéro met KO |
| **Refus et fins** | Relus à l'activation, toutes les 0,5 s **et à chaque `EtatChangedEvent`** (le KO coupe au tick même) : mort RP, à terre, inconscient, spectateur, cinématique, douane, hors jeu (sélection, sans personnage, **mode staff** : aucune mécanique RP, comme ShinobiCombat ; la vision de test `/sense byakugan` du staff reste permise — `ByakuganRegles.horsJeu`), capacité `TECHNIQUE` à 0 de la matrice d'états (niveau 1, entravé ou sans mudra : permis), écran noir du staff ; mort, changement de personnage, déconnexion. 4 activations par seconde au plus (« Trop vite. »), arrêt jamais limité |
| **Ce que voient les autres** | Rien, sauf de près (`signe-rayon`, 12 blocs) : les veines des tempes du porteur (quelques pixels peints par le mod). Ni nom, ni pourcentage, ni annonce |

### 4 duodecies.2 Canal `reborn:dojutsu` (JSON UTF-8 brut, `v` = 1, champs inconnus ignorés)

| Sens | Message | Effet |
|---|---|---|
| C → S | `{"v":1,"a":"byakugan","on":true}` | Activer (touche O). `"on":false` : arrêter |
| S → C | `{"v":1,"t":"regles","byakugan":true,"portee":50.0}` | À la connexion (après 2 s), au changement de personnage, au rechargement : sans droit, la touche ne fait rien côté mod |
| S → C | `{"v":1,"t":"byakugan","on":true,"portee":50.0}` | Accepté : le mod lance le fondu (0,35 s) |
| S → C | `{"v":1,"t":"byakugan","on":false,"raison":"Tu es inconscient."}` | Refus ou fin imposée ; sans `raison` : arrêt voulu par le joueur |
| S → C | `{"v":1,"t":"signes","ids":[4182]}` | Identifiants d'entités des porteurs proches (envoyé seulement quand la liste change ; vide une fois quand il n'y a plus personne) |

### 4 duodecies.3 Coexistence avec ShinobiSense (jar du serveur de dev)

Le jar ShinobiSense déployé sur le dev garde `/sense dojutsu`, `/sense byakugan` et son canal `reborn:byakugan` (code non
commité, que personne ne touche ; ce dépôt ne le modifie pas). Rien de destructif n'est demandé au staff :

- **`reprendre-sense: true`** (défaut) : ShinobiCore intercepte, avant ShinobiSense (`PlayerCommandPreprocessEvent`,
  priorité la plus basse), `/sense|/sentir|/perception dojutsu|doujutsu|yeux` pour un personnage d'un clan du Byakugan et
  `/sense byakugan` pour qui a `shinobisense.dojutsu.any`. La commande devient la même bascule que la touche O. Le dōjutsu de
  ShinobiSense ne s'allume donc plus pour eux : ni coût de 8 par seconde, ni lecture du chakra avec le vrai nom dans la barre
  d'action, ni annonce au tchat, ni double rendu. Les autres clans (Uchiha…) gardent ShinobiSense tel quel.
- Le mod **écoute toujours** `reborn:byakugan` : ShinobiSense voit le canal et ne pose ni armure de chakra ni barre de boss.
  Dès que ShinobiCore lui a parlé `reborn:dojutsu`, le mod ignore les messages de `reborn:byakugan` ; sur un serveur sans ce
  ShinobiCore (avant le lot 5), il les suit encore et dessine la nouvelle vision.
- `reprendre-sense: false` n'est utile que pour revenir à l'ancien Byakugan : le mod ne le dessinerait plus (il suit
  `reborn:dojutsu`), garder `true`.
- Limite : seule la commande **tapée** est reprise. Un `performCommand("sense dojutsu")` lancé par un autre plugin ne passe
  pas par `PlayerCommandPreprocessEvent` (aucun ne le fait dans ce dépôt ; ShinobiSense n'a pas d'autre chemin d'activation).

À faire par le staff : déposer `ShinobiCore` (et `reborn-hud` 0.4.202 par le manifeste), redémarrer. La section
`dojutsu.byakugan` prend ses défauts du code tant qu'elle n'est pas dans le `config.yml` du serveur.

### 4 duodecies.4 Réglages (`ShinobiCore/config.yml`, `dojutsu.byakugan`, défauts dans le code)

| Clé | Défaut | |
|---|---|---|
| `actif` | `true` | Sans lui : aucun droit, la touche O ne fait rien |
| `clans` | `[Hyuga, Hyūga, Otsutsuki, Ōtsutsuki]` | |
| `portee` | `50.0` | Blocs : personnes vues, à travers les murs compris (4 à 128) |
| `cout-pct-seconde` | `0.1` | Part de la réserve par seconde (0 = gratuit) |
| `yeux` | `true` | Il faut un œil qui voit (chirurgie des yeux) |
| `reprendre-sense` | `true` | Voir §4 duodecies.3 |
| `signe-rayon` | `12.0` | Blocs (0 = personne ne voit les veines) |

## 4 terdecies. Mudras au clavier et portes scellées — ShinobiCore `reborn:mudra` (14/11)

Demande du 14/11 : une barre de 12 mudras composés sur la rangée des chiffres, en temps compté ; des portes scellées dont
la dalle coulisse vers le haut quand la bonne suite est composée devant elles ; la même barre pour apprendre une
technique. Côté serveur : `ShinobiCore mudra/` (`MudraModule`, `MudraService`, `PorteService`, `PorteStore`,
`PorteScellee`, `PorteCommand`, règles pures `MudraRegles`, tests `MudraReglesTest` et `PorteStoreTest`), branché dans
`ShinobiAbilities techniques/LearningMinigame`. Le rendu (barre, ligne de temps, signes des autres) est entièrement côté
mod. **Le serveur ne dit jamais au client s'il y a une porte devant lui ni si un signe est juste.**

**Livré éteint.** L'interrupteur n'est pas dans `config.yml` : c'est la clé `actif` à la racine de
`plugins/ShinobiCore/mudras.yml` (absente ou fichier absent = `false`), basculée en jeu par `/porte systeme on|off`
(Admin), journalisée et renvoyée aussitôt à tous (message `regles`). Éteint : la barre ne s'ouvre pour personne, les
portes restent fermées (`/porte ouvrir` compris ; à la bascule sur `off`, celles qui montent ou sont levées sont refermées
tout de suite, sans animation, comme à l'arrêt), `guider(…)` rend `false` et l'ancien mini-jeu d'apprentissage sert.

### 4 terdecies.1 Règles (serveur)

| | |
|---|---|
| **Droit de composer** | Relu à l'ouverture, à chaque signe, toutes les 10 ticks pendant la session **et à chaque `EtatChangedEvent`** : système allumé ; joueur vivant, ni à terre ni inconscient, pas spectateur, pas en cinématique, pas en douane ni en sélection, pas en mode staff, un personnage choisi (relus en dur chez leurs détenteurs, comme le Byakugan) ; puis `EtatService.verifier(uuid, TECHNIQUE, true).ok()` (**avec mudras** : un entravé ne signe pas). Le refus porte la raison courte de l'état |
| **Cadence** | `ouvrir` : 2 par seconde et par joueur (« Trop vite. ») ; après une fin, pas de nouvelle session libre avant `recharge-ms`. **Signes** : un par `signe-min-ms` en moyenne, avec 500 ms de marge (`MudraRegles.GIGUE_MS`, `signeRecevable` / `signeSuivant`) ; seul un signe en avance de plus de 500 ms sur ce plafond est ignoré. Ce n'est pas un écart mesuré entre deux arrivées : un tick long, une retransmission ou le battement de 50 ms tassent des signes posés à bonne distance, et un signe juste jeté en silence décalait toute la suite (séance d'apprentissage perdue). Un mod qui garde au moins `signe-min-ms` entre deux signes n'en perd donc jamais ; une rafale reste bornée (5 signes d'un coup au plus avec les défauts). La minuterie et la cadence se jugent sur l'instant d'arrivée du paquet, pas sur celui de son traitement |
| **Mode libre** | Ligne de temps de `temps-ms`, qui part à l'envoi de `ouvre` ; chaque signe accepté rend `gain-ms` sans dépasser `temps-ms` ; 500 ms de tolérance en faveur du joueur ; à l'échéance `fin` `temps`. Après chaque signe : si la suite composée est **exactement** celle d'une porte fermée et immobile du même monde, à `portes.portee` blocs au plus des pieds du joueur (distance à la boîte de la dalle ; la plus proche s'il y en a plusieurs), la porte s'ouvre et la session finit `ok`. À `max-signes` signes sans porte : `fin` `rate`. Hors de portée de toute porte, la barre s'ouvre et se joue pareil |
| **Mode guide** | Ouvert par un autre plugin (§4 terdecies.5) : le mod ne reçoit que le **nombre de signes** (`total`), jamais la suite (16/11 : elle se compose de mémoire, un client modifié ne peut pas la lire) ; chaque signe doit arriver en moins de `temps` ms (la ligne repart pleine à chaque bon signe, `gain` = `temps`). Mauvais signe : `rate` ; dernier bon signe : `ok` ; échéance : `temps` |
| **Ce que voient les autres** | À chaque signe accepté, les joueurs du même monde à `geste-rayon` blocs qui écoutent le canal reçoivent `geste` et entendent `reborn:mudra.signe` (son du mod, `PLAYERS`, volume 0,9) à la place du signataire. Rien si le signataire leur est invisible (vanish, mode staff, spectateur, `canSee` faux). Jamais envoyé au signataire |
| **Coupures** | Déconnexion, mort, KO, changement de monde, changement de personnage, perte du droit, système éteint, arrêt du plugin : `fin` `coupe` (avec la raison quand il y en a une). Reprendre dans la liste le personnage qu'on joue déjà n'est pas un changement (`CharacterSwitchEvent` part quand même) : la session continue, `regles` est renvoyé |

Ordinaux : 0 à 11 = ordre de l'enum `technique.Mudra` (`RAT, OX, TIGER, HARE, DRAGON, SNAKE, HORSE, RAM, MONKEY, BIRD, DOG,
BOAR`) = ordre de la barre.

### 4 terdecies.2 Canal `reborn:mudra` (JSON UTF-8 brut, `v` = 1, champs inconnus ignorés)

Patron de `reborn:dojutsu` : message reçu de 256 octets au plus, traité sur le fil principal, `v` exigé, envoi seulement si
le joueur écoute le canal.

| Sens | Message | Effet |
|---|---|---|
| S → C | `{"v":1,"t":"regles","actif":true,"max":12}` | 40 ticks après la connexion, au changement de personnage (1 tick après), à `/sc reload`, à `/porte systeme`. `actif` = interrupteur du système seulement (les états du joueur sont relus à l'ouverture) ; `max` = `max-signes` |
| S → C | `{"v":1,"t":"ouvre","n":3,"mode":"libre","temps":5000,"gain":700,"max":12}` | Session ouverte : réponse à `ouvrir`. `n` = numéro de session, croissant par joueur jusqu'à sa déconnexion |
| S → C | `{"v":1,"t":"ouvre","n":4,"mode":"guide","temps":3500,"gain":3500,"max":12,"total":3,"titre":"Boule de feu"}` | Session guidée, ouverte par le serveur de lui-même (apprentissage). `total` : nombre de signes de la suite (jusqu'au 16/11 le serveur envoyait `suite`, les ordinaux attendus : le mod les met encore en avant s'il les reçoit) ; `titre` : 48 caractères au plus ; `max` : `max-signes`, ou la longueur de la suite si elle est plus longue |
| S → C | `{"v":1,"t":"fin","n":3,"res":"ok","m":"…"}` | La session `n` est finie. `res` : `ok` (suite reconnue : porte qui s'ouvre, apprentissage réussi), `rate` (mauvais signe en guide, `max-signes` signes sans rien en libre), `temps` (ligne écoulée), `coupe` (état du joueur, déconnexion, arrêt du module), `ferme` (le joueur a refermé). `m` : phrase courte, facultative |
| S → C | `{"v":1,"t":"refus","m":"Tu es à terre."}` | `ouvrir` refusé (système éteint, état, cadence). Toujours une réponse ; `m` absent quand le refus suit une session déjà ouverte |
| S → C | `{"v":1,"t":"geste","e":4182,"s":2}` | Un proche a posé le signe `s` ; `e` = identifiant d'entité du signataire. Jamais au signataire |
| C → S | `{"v":1,"a":"ouvrir"}` | Demande une session libre. Réponse : `ouvre` ou `refus`. Une session déjà ouverte est refermée (`fin` `ferme`), puis `refus` sans message |
| C → S | `{"v":1,"a":"signe","n":3,"s":2}` | Un signe (0 à 11). Ignoré en silence si `n` n'est pas la session en cours, si `s` est hors bornes ou s'il dépasse la cadence (un signe par `signe-min-ms`, 500 ms de marge : §4 terdecies.1). Le mod doit donc garder au moins `signe-min-ms` entre deux signes : le seuil ne lui est pas envoyé |
| C → S | `{"v":1,"a":"fermer","n":3}` | Referme la session (`fin` `ferme`) |

### 4 terdecies.3 Portes scellées

- **Donnée** (`mudras.yml`) : `id` (« D » + base 36, compteur qui ne redescend jamais), `nom` (32 au plus), `monde`, boîte de
  la dalle (`x`, `y`, `z` du coin bas + `boite: [dx, dy, dz]`), `signes` (2 à 12 mudras, par leur nom d'enum), `leve`
  (blocs de levée, 1 à `dy`, défaut `dy`), `cree` / `modifie` (`le`, `par`, `pseudo`), `ouverte`, `blocs` (les
  `BlockData#getAsString()` de la dalle, rangée par rangée du bas vers le haut, puis x, puis z ; présents seulement porte
  ouverte).
- **Boîte valide** (`MudraRegles.validerBoite`, `validerContenu`) : chaque côté de 1 à 9, épaisseur (le plus petit côté
  horizontal) de 3 au plus, 162 blocs au plus ; pas d'air seulement ; aucun bloc à état propre (`TileState` : coffre,
  panneau, bannière…) ; aucune entité accrochée à l'un de ses blocs (cadre, tableau, nœud de laisse : elle tomberait en
  objet une fois son support parti) ; ne recoupe aucune autre porte. Le contenu est revérifié à chaque ouverture (la dalle
  a pu changer par un éditeur de monde) : une dalle qui ne passe plus ne se lève pas, dit à la console pour un joueur, au
  staff pour `/porte ouvrir`.
- **Ouverture** (`portes.duree-ticks`, 60) : 1. `ouverte: true` et `blocs` écrits **tout de suite**, avant de toucher au
  monde (si l'écriture échoue, la porte reste fermée) ; 2. chaque bloc non vide devient un `BlockDisplay` non persistant à
  sa place, le bloc réel une `BARRIER` (sans physique) ; 3. un tick plus tard, interpolation vers une translation
  `(0, leve, 0)` ; 4. la rangée `r` (comptée du bas, à partir de 0) se libère au tick `ceil((r + 1) × duree / leve)`, quand
  le bas de la dalle l'a dépassée ; les rangées au-dessus de `leve` restent en barrière ; 5. à la fin, les affichages
  arrivés dans un bloc occultant (`Material#isOccluding`) sont retirés, les autres restent en haut ; 6. sons du mod par clé :
  `reborn:mudra.dalle` au départ, `reborn:mudra.choc` à l'arrêt (`BLOCKS`, au centre de la dalle).
- **Fermeture** : `portes.ouverte-s` secondes (8) après la fin de l'ouverture, puis nouvel essai chaque seconde tant qu'un
  joueur ou une entité vivante recoupe la boîte de la dalle (spectateurs et supports d'armure ignorés). Mouvement inverse :
  affichages recréés en haut, barrières reposées de haut en bas (rangée `r` au tick `duree − ceil((r + 1) × duree / leve)`),
  blocs d'origine remis à la fin, affichages retirés, `ouverte: false` écrit ; mêmes sons.
- **Sûreté** : au démarrage, toute porte `ouverte: true` est remise tout de suite depuis `blocs` (puis `ouverte: false`) ;
  monde absent ou bloc illisible : dit à la console, `ouverte: true` gardé, nouvel essai au chargement du monde et au
  démarrage suivant. À l'arrêt et à `/sc reload`, toute porte en mouvement ou levée est refermée sans animation. Jamais
  deux animations sur la même porte. Sur un bloc d'une dalle (porte fermée ou levée) sont annulés : casse, pose,
  accrochage d'un cadre, d'un tableau ou d'un nœud de laisse (`HangingPlaceEvent`), explosions, pistons, feu, changement
  par une entité, coulée d'eau ou de lave. Registre indexé par monde puis tronçon : une
  recherche par événement, aucune tâche au repos.

### 4 terdecies.4 Commande `/porte` (alias `/portescellee`, permission `reborn.staff.portes`)

Permission déclarée dans `plugin.yml` (`default: op`) et donnée d'office par `reborn.staff.helper`. Droits relus dans le
code par grade (`StaffGrades`, `MudraRegles.peutLister|peutGerer|peutSysteme`) ; la console vaut Owner.

| Sous-commande | Grade | Effet |
|---|---|---|
| `liste` | Helper | Toutes les portes (état, distance, nombre de signes), jamais la suite ; rappelle l'état du système |
| `info [id]` | Helper | Boîte, levée, auteur ; sans id : la plus proche à 16 blocs. **La suite n'est montrée qu'à un Modérateur**, dans sa réponse privée |
| `tp <id>` | Helper | Place sûre devant la dalle, journal `PORTE_TP` |
| `coin 1\|2` | Modérateur | Le bloc visé (8 blocs) devient un coin de la dalle ; gardé en mémoire par staff |
| `creer <nom> <signes…>` | Modérateur | Crée la porte entre les deux coins. Nom en un mot (`_` = espace) ; signes en noms français ou anglais (`Mudra.from`) ou en nombres de 1 à 12 = place sur la barre |
| `signes <id> <signes…>` · `nom <id> <nom…>` · `leve <id> <n>` | Modérateur | Retouches (`leve` : porte fermée seulement) |
| `ouvrir <id>` · `fermer <id>` | Modérateur | Essai du staff, sans suite (journal `PORTE_ESSAI`) ; refusé système éteint ; `fermer` attend que le passage soit libre |
| `retirer <id>` | Modérateur | Porte fermée seulement ; les blocs restent en place |
| `systeme on\|off` | Admin | Allume ou éteint les mudras pour tout le serveur ; sans argument : l'état. `off` coupe les sessions et referme tout de suite, sans animation, les portes en mouvement ou levées (nombre noté au journal) |

Complétion par tabulation (sous-commandes selon le grade, identifiants, noms des mudras).

`creer`, `signes`, `nom`, `leve`, `retirer` et `systeme` n'annoncent un succès que si `mudras.yml` s'est écrit : sinon le
changement est défait en mémoire, rien n'est journalisé et le staff lit « mudras.yml ne s'écrit pas : rien n'est changé »
(la porte « créée » aurait disparu au redémarrage, la porte « retirée » serait revenue avec sa suite).

### 4 terdecies.5 API pour les autres plugins (`ShinobiCore.get().mudras()`, `MudraModule`)

```java
/** false si le système est éteint, si le joueur n'écoute pas reborn:mudra, n'a pas le droit, ou a déjà une session.
 *  fin.accept(true) = suite complète ; false = mauvais signe, temps écoulé ou coupure. Une seule fois, fil principal. */
boolean guider(Player p, List<Mudra> suite, String titre, long tempsParSigneMs, Consumer<Boolean> fin);
/** Le même, avec la raison de la fin : OK, RATE, TEMPS, COUPE, FERME (MudraService.Fin). */
boolean guiderAvecRaison(Player p, List<Mudra> suite, String titre, long tempsParSigneMs, Consumer<MudraService.Fin> fin);
/** Finit sans appeler `fin` la session guidée du joueur (abandon par l'appelant) ; le mod reçoit `fin` `coupe`. */
void annuler(Player p);
boolean enCours(Player p);
```

**Apprentissage** (`LearningMinigame.startMudra`, ShinobiAbilities) : quand la technique a de vrais mudras, ou une suite
tirée au sort (`Mudra.randomSequence`), la séance essaie d'abord `guiderAvecRaison(p, suite, nom de la technique,
difficulty.mudraTimeoutMillis() + mudras.guide-marge-ms, …)`. Acceptée : la session du mini-jeu est tenue par la barre
(`isActive` reste vrai, `abort` appelle `annuler`) ; `OK` → même `Result` de réussite ; `RATE` → « Mauvais signe ! » ;
`TEMPS` → « Trop lent — le signe t'a échappé. » ; `FERME` → « Signes interrompus. » ; `COUPE` → abandon silencieux, comme
un KO. Refusée (système éteint, joueur sans le mod, état, ShinobiCore plus ancien) : ancien mini-jeu inchangé (titres +
clic gauche). Les techniques à `steps` sans mudra gardent l'ancien chemin.

**Suites des techniques (15/11).** `technique/Mudra.suiteStable(identifiant, n)` rend une suite fixe (FNV-1a 64 de
l'identifiant, puis SplitMix64 ; jamais deux signes de suite ; valeurs de référence dans `MudraTest`, à ne jamais
changer). `AbilityRegistry` la pose au chargement sur toute technique sans `mudras:` ni `steps:` dont la catégorie est
un art à signes (`Mudra.aSignes` : `ninjutsu/*`, `kekkei/*` hors `kekkei/dojutsu`, `senjutsu/*`, `autres/genjutsu`,
`autres/kinjutsu`, `autres/juinjutsu`), longueur = `rank.defaultMudraCount()` : la fiche (`mudras`), le parchemin
(`signs`) et l'incantation (titre de la barre de boss) montrent la même ; la séance l'attend sans la montrer (16/11).
`LearningMinigame.startMudra` s'en sert aussi, à la place du tirage au hasard, pour les autres techniques dont la
séance passe par les mudras ; pour celles-là `ScrollCatalog.json` l'écrit dans `signs` (le parchemin est le seul
endroit où elle se lit). Barre refusée alors que le système est allumé et que le joueur écoute le canal (état :
ATA, douleur, garde, prison…) : `startMudra` arrête la séance sans la compter (`barreAttendue`), l'ancien mini-jeu
à titres ne sert plus que système éteint ou sans le mod.

### 4 terdecies.6 Fichier, réglages, journal

- `plugins/ShinobiCore/mudras.yml` : `actif`, `prochain`, `portes: { <id>: {…} }`. Écriture **atomique** (`.tmp` puis
  renommage) et **immédiate** à chaque changement. **Fichier illisible, YAML invalide, porte rejetée ou clé inconnue à la
  racine** : jamais écrasé, copie `mudras.yml.corrompu-<date>`, log **SEVERE**, créations, retouches et ouvertures
  bloquées jusqu'à un `/sc reload` réussi après correction à la main. `actif` doit être un vrai booléen. Une retouche à
  la main gagne sur la mémoire au rechargement. Les coordonnées restent dans ce fichier, jamais dans le dépôt.
- `config.yml` › `mudras` (défauts dans le code, `MudraRegles.Reglages`) :

| Clé | Défaut | |
|---|---|---|
| `temps-ms` | `5000` | Composition libre : durée de la ligne de temps (1 000 à 60 000) |
| `gain-ms` | `700` | Temps rendu par signe (sans dépasser `temps-ms`) |
| `max-signes` | `12` | Signes au plus dans une composition libre (2 à 12) |
| `signe-min-ms` | `120` | Écart minimal entre deux signes : plafond moyen, 500 ms de marge (§4 terdecies.1) ; 0 à 2 000 |
| `recharge-ms` | `1500` | Délai avant de rouvrir la barre |
| `geste-rayon` | `24.0` | Blocs : les proches voient et entendent les signes (0 = jamais) |
| `guide-marge-ms` | `1500` | Apprentissage : temps ajouté au délai par signe de la difficulté |
| `portes.portee` | `6.0` | Blocs entre les pieds du joueur et la dalle (1 à 16) |
| `portes.duree-ticks` | `60` | Durée de la levée et de la descente (10 à 400) |
| `portes.ouverte-s` | `8` | La dalle redescend après ce délai, dès que le passage est libre |
| `portes.essais-max` | `5` | Essais manqués devant une même porte, sur la fenêtre, avant qu'elle ne réponde plus au joueur ; 0 = jamais (0 à 50) |
| `portes.essais-fenetre-s` | `60` | Fenêtre de ce compte, en secondes (5 à 3 600) |
| `portes.blocage-s` | `120` | Durée du blocage, en secondes (5 à 86 400) |

- **Essais en série** (16/11, `MudraRegles.essaiDeTrop` et `MudraRegles.Essais`, `MudraService.compterEssai` /
  `bloquee`) : une composition libre manquée compte pour **chaque porte fermée vue à portée** d'un de ses signes
  (`Session.vues` : deux portes proches ne se couvrent pas) ; au `portes.essais-max`ᵉ essai en
  `portes.essais-fenetre-s` secondes, la porte ne s'ouvre plus pour ce joueur pendant `portes.blocage-s` secondes,
  même sur la bonne suite (la session continue comme si de rien n'était : aucun message, aucun indice). Les essais
  faits pendant le blocage ne le prolongent pas. Une composition qui **commence par la bonne suite** d'une porte
  (`MudraRegles.commencePar` : blocage, dernier signe hors de portée, dalle en mouvement) ne compte pas pour elle et
  s'écrit masquée dans `MUDRA_ESSAI` (« bonne suite, porte restée fermée »). Le compte survit à la déconnexion, pas
  au redémarrage ni à `/sc reload` (qui lève comptes et blocages). Journal : `INTERACTION` / `MUDRA_BLOCAGE`, une
  fois par porte, au déclenchement.
- Journal : `INTERACTION` / `PORTE_OUVERTE` (une porte ouverte par un joueur) ; `INTERACTION` / `MUDRA_ESSAI` (une
  composition libre d'au moins un signe finie sans succès à portée d'une porte fermée : porte la plus proche, suite
  composée, résultat ; rien loin de toute porte). La porte et le lieu sont relevés **à chaque signe** (la dernière porte
  fermée à portée au moment d'un signe) : reculer, changer de monde ou se déconnecter avant la fin de la session ne retire
  pas la trace ; à défaut, la porte à portée à la fin de la session. `STAFF` / `PORTE_POSEE`, `PORTE_MODIFIEE`,
  `PORTE_RETIREE`, `PORTE_ESSAI`, `PORTE_TP`, `PORTE_REFUS`, `MUDRAS_SYSTEME`. La suite d'une porte n'est écrite ni dans
  le tchat public ni au journal (seulement son nombre de signes). Elle voyage pourtant dans les arguments de `/porte creer`
  et `/porte signes`, et toute commande du staff, de la console ou du RCON est journalisée en `STAFF` / `COMMANDE`, lu dès
  le grade Helper : `JournalEcouteur` y écrit ces deux lignes avec la suite remplacée par `[suite masquée]`
  (`MudraRegles.masquerCommande` : alias, `shinobicore:porte`, casse, identifiant oublié compris). Reste hors de portée du
  plugin : la ligne « issued server command » du journal de la console du serveur (`logs/latest.log`), qui garde la
  commande entière ; elle n'est lue que par ceux qui ont accès aux fichiers du serveur.

### 4 terdecies.7 Outil « Portes » du Poste de garde (16/11, hud 0.4.206)

Actions `porte*` du canal `reborn:staff` (JSON UTF-8 brut, C → S champ `a`, S → C champ `t`, comme l'outil Plaques).
`StaffPanel.handle` envoie toute action dont `a` commence par `porte` à `MudraModule.panel` → `mudra/PortesPanel.handle`,
**avant** le filtre de grade : le panneau refait le contrôle Helper (« Réservé au staff. »). Le grade est relu à chaque
message ; les droits fins sont revérifiés par `PorteService` / `MudraService`, qui journalisent les refus
(`STAFF` / `PORTE_REFUS`). Chaque action de modification répond par un `toast` puis par la liste `portes`.

| `a` | Grade | Champs | Effet |
|---|---|---|---|
| `portes` | Helper | `r` (rayon des proches, 4 à 256, défaut 64 ; gardé par staff jusqu'à sa déconnexion) | renvoie `portes` |
| `porte_verifier` | Modo | `n` (numéro de demande), `boite` | renvoie `porte_verif` seul : taille, distance, contenu, recoupe ; sans effet ni journal |
| `porte_creer` | Modo | `boite`, `nom`, `signes`, `leve` (0 = toute la hauteur ; hors bornes = refus) | crée la porte |
| `porte_signes` · `porte_nom` · `porte_leve` | Modo | `id` + `signes` / `nom` / `leve` | retouche |
| `porte_ouvrir` · `porte_fermer` | Modo | `id` | essai sans composer |
| `porte_retirer` | Modo | `id` | retire le sceau (définitif) |
| `porte_tp` | Helper | `id` | téléporte devant |
| `porte_systeme` | Admin | `on` (booléen JSON, sinon ignoré) | allume / éteint le système |
| `porte_debloquer` | Modo | `id`, `joueur` (UUID du compte) | lève le blocage de ce joueur devant cette porte |

`boite` = `{"x","y","z","dx","dy","dz"}` (six entiers, coin bas + taille, monde du staff). `signes` = ordinaux 0 à 11,
2 à 12 cases. Les nombres doivent être des nombres JSON entiers. Une action `porte*` inconnue est ignorée.

Réponses :

- `{"t":"portes","actif":bool,"peutGerer":bool,"peutSysteme":bool,"bloque":bool,"r":64,"dernier":"D3","l":[…]}` : toutes
  les portes (200 au plus), monde du staff d'abord, de la plus proche à la plus lointaine. `bloque` : `mudras.yml`
  illisible. `dernier` : la porte touchée par l'action (absent pour `portes`, pour un échec et pour `porte_systeme`).
- Une porte : `id`, `nom`, `monde`, `x`, `y`, `z`, `dx`, `dy`, `dz`, `leve`, `n` (nombre de signes), `signes`
  (**Modo et plus seulement : la clé n'existe pas pour un Helper**, `PortesPanel.porteJson`, testé), `etat`
  (`fermee`, `leve`, `levee`, `redescend`, `remettre`), `reste` (secondes avant la redescente pendant le maintien ;
  −1 sinon, passage occupé et échéance dépassée compris), `dist` (blocs, −1 dans un autre monde), `cree` et `modif`
  `{par, le}` (`modif` toujours présent : `par` vide et `le` 0 si jamais retouchée), `blocages` `[{u, nom, reste}]`
  (visibles des Helpers ; `nom` = personnage actif si le joueur est en ligne, sinon dernier pseudo connu).
- `{"t":"porte_verif","n":7,"ok":bool,"m":"…"}`.

Règles :

- **Distance** : la boîte doit être dans le monde du staff et à 8 + 1 blocs au plus de ses yeux (`MudraRegles.tropLoin`,
  « Trop loin : approche-toi à 8 blocs. ») ; `/porte creer` (coins visés) garde son comportement.
- Mêmes validations que `/porte creer`, dans le même ordre (`PorteService.dalleRefusee` et `sceller`, partagés avec la
  commande) ; mêmes lignes de journal (`PORTE_POSEE`, `PORTE_MODIFIEE`, `PORTE_RETIREE`, `PORTE_ESSAI`, `PORTE_TP`,
  `MUDRAS_SYSTEME`). **Aucune ne porte la suite**, pas plus que les toasts (nombre de signes seulement).
- Nouveau : `STAFF` / `PORTE_DEBLOCAGE` (acteur = le staff, cible = le compte du joueur, détail = porte et secondes qui
  restaient). `MudraService.blocages()` liste les blocages par porte et purge les comptes éteints ;
  `MudraService.debloquer` ne lève que celui de ce joueur devant cette porte, sans rien lui dire.
- **Débit** : 10 messages `porte*` par seconde et par joueur (`PlaqueRegles.Limiteur`), au-delà ignorés sans réponse ; le
  rafraîchissement de 2 s du mod et ses `porte_verifier` comptent dedans. Un message traité après la déconnexion de son
  auteur est ignoré.
- Les erreurs du service sont redites sans renvoi à une commande (`MudraRegles.pourOutil`). « Le passage est occupé : la
  dalle redescendra dès qu'il sera libre. » est une information, envoyée avec `dernier`.
- Chaque retouche écrit `mudras.yml` tout de suite, comme la commande. La liste n'est poussée à personne d'autre : un
  second staff voit le changement à son prochain rafraîchissement.

Tests : `MudraReglesTest` (blocages, distance, levée demandée, états, secondes restantes, rayon, textes reformulés) et
`PortesPanelTest` (suite absente du JSON d'un Helper, drapeaux par grade, lecture stricte de `boite`, `signes`, `id`).
`PortesPanel.handle`, `PorteService.creer(Boite)` / `verifier` et `MudraService.debloquer` demandent un serveur : ils ne
sont couverts que par la relecture et l'essai en jeu. Côté mod : MOD_HUD §1 sexies.

## 4 ter. Nourriture et modificateurs — protocole (14/10)

> ShinobiCore `nourriture/` et `modificateur/` ⇄ mod `fr.reborn.hud.nourriture`. JSON UTF-8 brut, champs optionnels,
> inconnus ignorés des deux côtés. Fiches : [`../gameplay/NOURRITURE.md`](../gameplay/NOURRITURE.md) §13,
> [`ETATS_JOUEUR.md`](./ETATS_JOUEUR.md) §4.4.

**`reborn:nourriture`** (S → C) :

| `t` | Champs | Affichage |
|---|---|---|
| `prep` / `prep_fin` | `nom`, `ic`, `dur` (s), `fait` (s) / `ok` | Ligne + filet au-dessus de la barre d'action (« Ramen shōyu — au fourneau · 9 s ») |
| `repas` / `repas_fin` | `nom`, `ic`, `dur`, `fait` (s mangées), `vit` (0 = trot : pas de progrès, 1, 2 = assis), `pause` (s figées), `froid` / `ok` | Idem ; gris pendant une pause (« Repas en pause — reprend dans 28 s ») ; le mod extrapole entre deux paquets |
| `offre` / `offre_fin` | `de` (nom tel que je le connais), `quoi`, `etat` (chaud / froid), `mat`, `model` (icône de l'objet) ou `ic` (`ryo`), `s` | « Teuchi te tend un Ramen shōyu — chaud » / « F prendre · Retour refuser · 10 s » |
| `attente` / `attente_fin` | `a`, `quoi`, `s` | « Tu tends … à … — 8 s » (gris) |
| `main` | `nom`, `ic`, `chaud` (s restantes, 0 = froid) ; sans `nom` = plus de plat en main | « chaud · 7 min » ou « Froid — effet réduit de moitié » sous les vitals |

Déclarer `reborn:nourriture` (le mod enregistre un récepteur) vaut « je lis les vitals étendus ». Réponses : commandes
`/tendre prendre|refuser` ; préparer et manger passent par le clic droit (`PlayerInteractEvent`, `PlayerInteractEntityEvent`
pour les meubles Nexo).

**`reborn:modifs`** (S → C) : à chaque changement et toutes les `modificateurs.sync-secondes` (10) :
`{"mods":[{"id":"regeneration","nom":"Régénération","ic":"regeneration","b":1,"val":"×2","reste":287,"duree":300,"pause":0}]}`
— types `visible: SOI` seulement ; `ic` = fichier `textures/gui/effets/<ic>.png` du mod ; `pause` = régénération
figée par un coup (icône grise). Le mod décompte seul.

**Service** `api/ModificateurService` (ServicesManager, `@Stable`) : `multiplicateur(compte, effet)`,
`raison(compte, capacité)` / `refuse`, `poser(joueur, type, intensité, duréeMs, source)`, `retirer`, `actifs` ;
raccourci statique `ModificateurService.refusDe(joueur, "SPRINTER")`. Effets lus aujourd'hui : `regen` (satiété),
`satiete_perte` (satiété), `endurance_regen` (ShinobiCombat), `meditation` (méditation) ; capacités : `SPRINTER`
(allure), `COURSE_NINJA` (course de chakra), `MARCHE_EAU` et `MARCHE_MUR` (marches sur l'eau et sur les murs). Contributeurs
dérivés : FAIM (satiété 0 %), repas en cours (pas de sprint).

**Chakra et satiété** (08/12) : `SatieteService` retire chaque seconde `nourriture.satiete.technique-par-pct-reserve` (0,01) %
par % de la réserve dépensé depuis le passage précédent (20/12 ; avant, `technique-par-10-chakra` (0,2) % par tranche de
10 chakra, clé désormais ignorée : vider toute sa réserve coûte 1 %, quelle que soit sa taille). Un débit continu compté **en part de la réserve** passe par
`ChakraPool.consumeEntretien(montant)` : même débit que `consume`, plus un cumul (`entretien()`, jamais enregistré) que la
satiété soustrait (`SatieteService.perteChakra`, calcul pur, `SatieteChakraTest`). Seule la marche sur les murs s'en sert :
à 0,2 % d'une réserve de 16 000, elle aurait coûté 0,64 % de satiété par seconde. Les techniques, le saut chargé, le
Byakugan, la course de chakra et la marche sur l'eau comptent comme avant. Changer de personnage ne crée plus de fausse
perte : le suivi repart de la nouvelle réserve.

**Journal** : `OBJET` `PREPARATION`, `REPAS`, `ACHAT`, `PILULE`, `DON` (objet) ; `ECONOMIE` `DON` (ryo, plus les lignes
`GAIN` / `DEPENSE` du journal des ryo avec le motif « don à … ») ; `STAFF` `ENTREPRISE_*`, `SATIETE`, `DONNER`,
`MODIF_POSE`, `MODIF_RETRAIT` ; `JOUEUR` `MODIF_POSE` / `MODIF_RETRAIT` / `MODIF_FIN` pour les types `journal: true`.

---

## 4 bis. Journal universel, outils staff et effets — protocole (14/10)

> Contrat entre ShinobiCore (`journal/`, `staff/outils/`, `staff/panel/StaffPanel`) et le Poste de garde du mod
> (`staff/*Screen`). Décision du 14/10 : **tout est journalisé, quel que soit le grade** (du joueur à l'Owner).
> Toutes les charges utiles sont du **JSON UTF-8 brut**. Les champs inconnus sont ignorés des deux côtés : on peut
> ajouter un champ sans casser l'autre. **Tout est revérifié côté serveur** (grade, cible) ; le client ne fait
> qu'afficher et demander.

### 4 bis.1 Notions communes

**Personne** (objet `acteur` / `cible` d'une entrée de journal, et des réponses) :

```json
{"uuid":"<UUID du compte>","pseudo":"Omar","pid":"00042","perso":"Itachi Uchiha","grade":3,"gradeName":"Admin"}
```

`pid` = N° du personnage **au moment de l'action** (vide si aucun personnage), `grade` = grade staff 0-4 (0 joueur,
1 Helper, 2 Modérateur, 3 Admin, 4 Owner). La console est `{"pseudo":"CONSOLE","grade":4,"gradeName":"Console"}`.

**Cible** dans les requêtes : `"t":"<UUID du compte>"` (comme avant) **ou** `"pid":"00042"` (avec ou sans `#`, zéros
facultatifs). Si les deux sont présents, `t` gagne.

**Catégories** du journal (`cat`), avec leur libellé (renvoyé dans `cats` à chaque réponse `journal`) :

| `cat` | Libellé | Ce qu'on y trouve |
|---|---|---|
| `JOUEUR` | Joueur | connexion, déconnexion (durée), choix / création / suppression / changement de personnage, changement de nom RP |
| `INVENTAIRE` | Inventaire | ramassé, lâché, rangé, équipé / retiré (sac, cosmétique, arme), utilisé, détruit, disparu au sol |
| `OBJET` | Objet | obtenu (toute source), donné ou retiré par le staff (`/sacoche give`, `/give`, prise via `/voirsac`) |
| `COMBAT` | Combat | dégâts donnés / reçus entre joueurs, agression hors zone, kill (mort vanilla), garde brisée |
| `KO` | KO / mort | à terre, inconscient, réveil, relevé, hôpital, ATA, demande / validation / refus de RPK, exécution, mort RP |
| `DUEL` | Duel | proposition, début, fin (issue, raison) |
| `ECONOMIE` | Économie | ryo gagnés, dépensés, donnés / retirés / fixés par le staff, achats à l'échoppe |
| `INTERACTION` | Interaction | menu d'interaction (porter, gorge, fouiller, achever…), soins, rencontrer, échange, ouverture de l'inventaire d'autrui |
| `RADIO` | Radio | escouades (création, ajout, départ, exclusion, renommage, dissolution), oreillettes (coupée, prise, exclue, réparée), émissions (qui, escouade, durée) — jamais la voix (§4 quater) |
| `BIBLIOTHEQUE` | Bibliothèque | dépôts, prises, vols de parchemins, séances |
| `STAFF` | Staff | toute action du Poste de garde et des commandes staff (tp, gel, noir, séisme, annonce, notes, reset…) |
| `COMMANDE` | Commande | **chaque commande tapée par n'importe qui** (joueur ou staff, vanilla comprise) et par la console |
| `CHAT` | Tchat | messages du tchat (`journal.chat`), chat staff |
| `SYSTEME` | Système | démarrage / arrêt, rechargements, suppression / remise à zéro de personnage, sauvegardes, rotation des journaux |

**Actions émises** (champ `action`, majuscules ; liste indicative, de nouvelles actions peuvent apparaître — l'UI
affiche l'action telle quelle si elle ne la connaît pas) :

- `JOUEUR` : `CONNEXION`, `DECONNEXION` (durée, « déconnecté en KO / en duel »), `EXPULSE`, `CHOIX_PERSO`,
  `CREATION_PERSO`, `SUPPRESSION_PERSO`, `MODE_DE_JEU`, `TELEPORTATION` (par commande), `NIVEAU` (et `XP` si
  `journal.xp`).
- `INVENTAIRE` : `RAMASSE`, `LACHE`, `DETRUIT`, `RANGE`, `ARME_ETUI`, `ARMURE_ENFILEE`, `ARMURE_RETIREE` (29/12), `DISPARU`, `EQUIPEMENT` (détail = message de la
  sacoche, ex. `cos:equip:B3:TENUE`), `UTILISE`, `TEINTURE` (18/10 : « Bandeau de Ninja (bandeau) : #302C32 → #9E2A2E »). `OBJET` : `OBTENU` (toute source), `PRISE_STAFF` (`/voirsac`).
- `COMBAT` : `DEGATS` (détail : PV, PV restants, arme ou projectile, cause, « duel » / « entraînement »),
  `AGRESSION` (premier coup hors terrain d'entraînement), `MORT` (mort vanilla).
- `KO` : une action par transition de `KoJournal` (`DOULEUR`, `AGONIE_…`, `INCONSCIENT`, `REVEIL`, `SECOND_SOUFFLE`,
  `PORTE`, `DEPOSE`, `FOUILLE`, `PRISE_A_LA_GORGE`, `EXECUTION…` — le libellé du KO en majuscules), `RPK_DEMANDE`,
  `RPK_VALIDE`, `RPK_REFUSE`, `RPK_EXPIRE`, `RPK_MORT`. Les actions staff sur le KO (réveil forcé, ATA levée) vont en
  `STAFF`.
- `DUEL` : `DEBUT`, `FIN` (et les autres étapes de `DuelService`). `ECONOMIE` : `GAIN`, `DEPENSE` (détail : montant,
  solde avant → après, motif : achat tenue / carte, `staff /ryo give|take|set`, remise à zéro, « autre »).
- `BIBLIOTHEQUE` : `PRISE`, `DEPOT`, `VOL` (cible = nom de la bibliothèque), `PARCHEMINS_…` (alertes staff).
- `STAFF` : `COMMANDE` (toute commande d'un staff, de la console `CONSOLE`, du RCON), `PANEL_WEB`, `TP_VERS`,
  `RAMENE`, `RETOUR`, `RENVOYE`, `GEL`, `DEGEL`, `GEL_RECONNEXION`, `VOIR_SAC`, `ECRAN_NOIR`, `ECRAN_NOIR_FIN`,
  `SEISME`, `ANNONCE_GLOBALE`, `ANNONCE_PERSO`, `NARRATION`, `NARRATION_TEXTE`, `NARRATION_FIN`, `NARRATION_REFUS`
  (01/11, §4 bis.3 bis), `TENUE_IMPOSEE`, `TENUE_LEVEE`, `EMOTE_FORCEE`, `NOTE_AJOUT`,
  `NOTE_SUPPRESSION`, `PERSO_RESET(_DEMANDE)`, `PERSO_SUPPRIME` / `PERSO_SUPPR_DEMANDE`, `MODE_STAFF`,
  `JOURNAL_CONSULTE`, `INVENTAIRE_AUTRUI`, `METEO` et `LUMIERES` (commande ou ordre du panel ; l'acteur du panel s'écrit
  « Pseudo (panel) »), `VOIX_COUPEE` / `VOIX_RETABLIE` (31/10 : « 15 min — motif », « restait
  12 min », ou depuis Plasmo « /vmute », « /vunmute », « fin automatique » ; celles de la douane vont en `SYSTEME` ;
  jamais le contenu vocal — §4 quater.1), et
  les entrées du Poste de garde (`<KIND>_<TYPE>`, ex. `SANCTION_BAN_1J`,
  `KO_REVEIL_FORCE`, `GRADE_PROMOTION`, `MONDE_ZONE_CREEE`).
- `COMMANDE` / `INTERACTION` / `CHAT` : `COMMANDE` (commande d'un joueur ; les commandes RP — `/corps`, `/soigner`,
  `/duel`, `/rencontrer`… — vont en `INTERACTION`, `/me`, `/msg`… en `CHAT`), `MESSAGE` (tchat), `CHAT_STAFF`,
  `COFFRE`, `INVENTAIRE_AUTRUI`. `SYSTEME` : `DEMARRAGE`, `ARRET`, `ALERTE_STAFF`, `PERSO_RESET`, `PERSO_SUPPRIME`.

### 4 bis.2 Canal `reborn:staff` — ajouts (C → S, champ `a`)

| `a` | Grade min | Champs | Réponse |
|---|---|---|---|
| `journal` | Helper | `req` (entier, renvoyé tel quel), `cat` (tableau de catégories, vide = toutes), `pid`, `joueur` (pseudo ou nom RP, sous-chaîne, acteur **ou** cible), `du` / `au` (epoch ms), `q` (texte libre dans action + détail), `page` (0…), `par` (taille de page, défaut 50, max 200) | `journal` |
| `notes` | Helper | `pid` (ou `t`) | `notes` |
| `note_add` | Helper | `pid` (ou `t`), `texte` (≤ 500 car.), `etiquette` (facultatif, ≤ 24 car. : « surveillé », « event », « avertissement »…) | `notes` + `toast` |
| `note_del` | auteur, ou Admin | `pid` (ou `t`), `id` | `notes` + `toast` |
| `act` | selon `op` | `t` **ou** `pid`, `op`, et selon `op` : `m` (message), `s` (secondes), `v` (valeur), `r` (rayon), `d` (durée en minutes, `voix_couper`) | `toast` + `profile` |
| `annonce` | Modérateur | `m` (message), `titre` (facultatif), `s` (durée d'affichage, défaut 8) | `toast` |
| `narration` | selon `portee` : Helper `joueur` ; Modérateur `ici`, `monde`, `tous` ; en mode animation, `ici` aussi | `portee`, `t` **ou** `pid` (le N° vise le **personnage** : le joueur qui le joue en ce moment, sinon « Personnage #N° hors ligne » — comme `/narration joueur #N°`), `r`, `s` (entier strict), `mode`, `segs` (ou `texte`), `tchat`, `confirme` (obligatoire pour `tous`), `pos` ; garde-fou sous Modérateur — §4 bis.3 bis | `toast` (+ `narrations` si elle est partie) |
| `narration_fin` | Helper (les siennes) ; Modérateur (toutes) | `id` (absent ou vide : toutes, ou les siennes) | `toast` + `narrations` |
| `narrations` | Helper | — | `narrations` (narrations en cours, pour l'outil « Narration » du volet : client `staff/GardeNarration`, qui la demande à l'ouverture et toutes les 5 s) |
| `seisme` | Admin | `r` (rayon en blocs autour du staff ; 0 = tout le serveur), `f` (force 1-10, défaut 5), `s` (durée, défaut 4), `m` (message facultatif) | `toast` |
| `modestaff` | Helper | — (bascule) | `toast` + `snap` (`modeStaff`) + `mode` |
| `modeanim` | `reborn.staff.animation` | — (bascule, 14/10) | `toast` + `snap` (`modeAnim`) + `mode` |
| `jetons` | Modérateur | `t` (UUID du compte) | `jetons` — soldes et personnages du compte, **hors ligne compris** (27/12, `staff/panel/JetonsPanel`) |
| `jetons_donner` | Modérateur | `t`, `type` (`technique` \| `stats`), `c` (id du personnage, pour `technique`), `n` (entier de 1 à 10), `motif` (facultatif, ≤ 160 car.), `req` (identifiant du clic, renvoyé tel quel) | `jetons` avec `dernier` ; un même `req` ne donne qu'une fois |
| `cherche` | Helper | `q` (≥ 2 caractères : N° avec ou sans `#`, nom RP, pseudo ; mots séparés = tous requis), `req` | `cherche` (recherche universelle du Poste de garde v3, **hors ligne compris**) |
| `persos` | Helper | `t` (ou `pid`) | `persos` — personnages du compte, **hors ligne compris** (15/10, `staff/panel/PersonnagesPanel`) |
| `perso_act` | selon `op` | `t`, `c` (UUID du personnage) **ou** `pid`, `op`, champs, `motif` (≤ 160 car.) | `toast` + `persos` + `profile` |
| `perso_slots` | Admin | `t`, `delta` (+1 / −1), `motif` **obligatoire** | idem |
| `perso_creer` | Admin | `t`, `nom` (2-32 car., unique sur le compte), `motif` **obligatoire** | idem |

Champ facultatif de `act` (14/10) : `alerte` = id de l'alerte d'où vient l'action (« Y aller », « Observer », « Répondre ») ;
le serveur la range dans les **alertes traitées** (et la retire des alertes en attente). `kill` accepte `note` (raison de la
validation, déjà lue par le serveur).

**`op` de `act`** (les anciens restent : `tp`, `bring`, `freeze`, `watch`, `revive`, `lift_ata`) :

| `op` | Grade min | Effet |
|---|---|---|
| `tp` | Helper | aller au joueur (la position de départ du staff est mémorisée pour `back`) |
| `back` | Helper | le staff revient où il était avant son dernier tp / ramener / observer |
| `bring` | Modérateur | ramener la cible au staff (sa position de départ est mémorisée pour `return`) |
| `return` | Modérateur | renvoyer la cible où elle était avant d'être ramenée |
| `freeze` / `unfreeze` | Modérateur | `freeze` **bascule** (comme avant) : gèle, ou dégèle un joueur déjà gelé ; `unfreeze` dégèle (hors ligne compris). Gel **persistant** (survit à la déconnexion et au redémarrage) ; `m` = motif |
| `invsee` | Modérateur (lecture) | ouvre côté serveur un coffre en lecture : barre, sacoche, sac porté, équipement. Prendre un objet = Admin |
| `blind` | Modérateur | écran noir : bascule ; `s` = durée (0 = jusqu'à `blind` de nouveau), `m` = texte affiché sur le noir |
| `shake` | Admin | séisme sur la cible seule ; `s`, `v` = force 1-10 |
| `announce` | Helper | annonce personnelle à la cible ; `m`, `s` |
| `emote` | Modérateur | forcer une emote ; `v` = id de l'emote, `stop` pour arrêter |
| `outfit` | Modérateur | forcer une tenue (emplacement cosmétique `TENUE`) ; `v` = id Nexo de la tenue, `main` = l'objet que le staff a en main, `retirer` pour rendre la sienne |
| `voix_couper` | Modérateur | 31/10 : couper la voix (proximité **et** radio, mute de Plasmo Voice via `VoixService`) ; `d` = minutes, **5, 15, 30, 60 ou 1440** ; `m` = motif **obligatoire** (3 caractères au moins, 160 au plus) ; cible **en ligne**. Journal `STAFF` `VOIX_COUPEE` (« 15 min — motif ») + journal du Poste de garde ; le joueur reçoit « Voix coupée · 15 min · par le staff ». Refus « Voix indisponible (Plasmo absent) » sans ShinobiRadio / Plasmo ; refus « La voix de X est déjà coupée (sans fin / encore N min) : rétablis-la d'abord. » si une coupure est en cours (Plasmo l'écraserait sans rien dire ; la fiche est renvoyée, le mod bascule sur « Rétablir ») ; refus « En douane : sa voix est gérée par la douane. » pour un candidat ou un joueur tenu par la douane — §4 quater.1 |
| `voix_retablir` | Modérateur | 31/10 : rétablir la voix, **hors ligne compris** ; `m` facultatif. Journal `STAFF` `VOIX_RETABLIE` (« restait 12 min — motif ») ; le joueur en ligne reçoit « Voix rétablie ». Refus en douane (comme `voix_couper`) |

**`op` de `perso_act`** (15/10 ; le serveur revérifie le grade et les valeurs ; champ vide = inchangé ; tout est journalisé
`STAFF` avec « avant → après » et le motif) :

| `op` | Grade min | Champs | Effet |
|---|---|---|---|
| `identite` | Modérateur | `nom`, `age` (0-1000), `taille` (cm, 45-720 → `size = cm / 180`), `sexe` (`Homme` / `Femme`) | affichage et skin rafraîchis si joué |
| `origine` | Modérateur | `village` (`Konohagakure`… `Amegakure`, `Déserteur`, `""` = aucun), `clan` (libre, ≤ 24 ; clan connu normalisé ; `aucun` → `None`) | |
| `art` | Modérateur | `art` (`TAIJUTSU` / `KENJUTSU`), `affinite` (`STRENGTH` / `INTELLIGENCE` / `AGILITY`) | |
| `actif` | Modérateur | `motif` **obligatoire** | `setActive` sur le joueur **en ligne** (refusé : KO, combat, gel…, sélection en cours, mort RP) |
| `progression` | Admin | `rang` (nom de `Rank`), `bonus` (points de stats bonus, total 0-500) | états de service + `onRankChanged` |
| `mort` / `ressusciter` | Admin | `motif` **obligatoire** | `dead` ; s'il est joué : KO effacé et retour à la sélection |
| `reset` / `suppr` | Admin | `motif` **obligatoire** (le client exige aussi le N° retapé) | `GestionPerso.executer` : sauvegarde `sauvegardes/perso/` puis remise à zéro / suppression |

`persos` (S → C) :

```json
{"t":"persos","uuid":"<compte>","pseudo":"Raiden_FR","online":true,"selection":false,"playtime":2472,"grade":3,
 "slots":{"used":3,"bonus":2,"base":2,"total":4},
 "droits":{"voir":1,"modifier":2,"actif":2,"progression":3,"mort":3,"emplacements":3,"creer":3,"reset":3,"suppr":3},
 "rangs":[{"id":"GENIN","label":"Genin"}],"villages":[{"id":"Konohagakure","label":"Konoha"}],
 "persos":[{"id":"<uuid perso>","pid":"00042","nom":"Kazuki Uchiha","clan":"Uchiha","village":"Konohagakure",
   "villageCourt":"Konoha","rang":"Genin","rangId":"GENIN","age":14,"taille":168,"sexe":"Homme","art":"TAIJUTSU",
   "affinite":"STRENGTH","mort":false,"actif":true,"cree":"02/10/2026","niveau":4,"pvMax":1380,"chakraMax":16000,
   "points":3,"bonus":2,"techniques":6,"blessures":1,"ryo":12450,"natures":["Katon"],
   "stats":[{"n":"Taïjutsu","v":14}]}]}
```

`base` / `total` = −1 et pas de `playtime` quand le compte est hors ligne (la base dépend de ses permissions). `cree` =
date de l'enregistrement aux états de service, vide pour un personnage antérieur. Un roster hors ligne est relu du
disque puis relâché après chaque réponse.

**Réponses S → C** (champ `t`) :

`journal` :

```json
{"t":"journal","req":7,"total":312,"page":0,"pages":7,"source":"memoire",
 "cats":[{"id":"COMBAT","label":"Combat"}],
 "entries":[{"id":"lq3k9a-12","at":1760468592000,"date":"14/10 21:03:12","cat":"COMBAT","action":"DEGATS",
   "acteur":{"uuid":"…","pseudo":"Omar","pid":"00042","perso":"Itachi Uchiha","grade":0,"gradeName":"Joueur"},
   "cible":{"uuid":"…","pseudo":"Bob","pid":"00017","perso":"Kakashi","grade":0,"gradeName":"Joueur"},
   "detail":"6,5 PV · kunai","lieu":"world 12 64 -30"}]}
```

Ordre : **du plus récent au plus ancien**. `source` = `memoire` (index des N dernières entrées, réponse
immédiate) ou `disque` (la période demandée remonte avant l'index : le serveur relit les fichiers journaliers en
tâche de fond, puis répond ; dans ce cas `acteur` / `cible` peuvent n'avoir que `pseudo`, `pid` et `perso`).
`cible` peut être `null`. `lieu` peut être vide.

`notes` :

```json
{"t":"notes","pid":"00042","perso":"Itachi Uchiha","pseudo":"Omar",
 "entries":[{"id":"n1a2b","at":1760468592000,"date":"14/10 21:03","auteur":"Patoche","auteurPid":"","auteurGrade":2,
   "etiquette":"avertissement","texte":"Averti pour HRP le 14/10.","suppr":true}]}
```

`suppr` = le spectateur a le droit de supprimer cette note (auteur ou Admin+). Les notes sont rattachées au **N°**
(elles survivent à un changement de nom RP ou de pseudo).

**Champs ajoutés aux réponses existantes** :
- `snap` : `modeStaff` (bool, le spectateur est en mode staff), `journalCats` (liste `{id,label}`) ; 14/10 : `modeAnim`
  (bool), `animPossible` (bool, permission `reborn.staff.animation`), `traitees` (20 dernières alertes traitées :
  `{kind, pid, perso, par, quoi, time, moi}` — `par` = « Toi » pour le spectateur, `quoi` = « y est allé », « l'a
  ignorée », « a validé / refusé la mise à mort », « l'a observé », « a répondu »).
- `person` (chaque joueur de `players`, `alerts`) : `notes` (nombre), `etiquettes` (tableau des étiquettes des notes),
  `gele` (bool), `noir` (bool), `modeStaff` (bool), `modeAnim` (bool, 14/10) ; 31/10 : `voixCoupee` (bool),
  `voixFin` (epoch ms ; **-1 = sans fin**, `/vmute` permanent ; 0 = libre), `voixMotif`, `voixPar` (pseudo du staff,
  vide si console). L'état du joueur (`state`, fiche et nametags du mode staff) ajoute « Voix coupée » (fiche :
  « Voix coupée · 12 min » ou « · sans fin »).

`cherche` (S → C, 14/10) :

```json
{"t":"cherche","req":3,"q":"uchi","joueurs":[{"uuid":"<compte>","pid":"00009","perso":"Sora Uchiha","name":"sorasan",
  "online":false,"vu":"il y a 2 j"}]}
```

Lu dans l'index des N° (`PlayerIdRegistry`, personnages supprimés exclus), 20 résultats au plus ; `online` = ce
personnage est joué en ce moment ; `vu` = dernière connexion du compte (« en ligne (autre perso) » si le compte joue un
autre personnage). Le mod fusionne avec les joueurs en ligne de `snap`.

`jetons` (S → C, 27/12) :

```json
{"t":"jetons","uuid":"<compte>","pseudo":"sorasan","online":false,"systeme":true,"respec":"TOKEN","stats":1,
  "persos":[{"id":"<perso>","pid":"00009","nom":"Sora Uchiha","actif":true,"mort":false,"technique":2}],
  "dernier":{"req":"<clic>","ok":true,"m":"3 jetons de technique donnés à…"}}
```

`systeme` = emplacements allumés sur ce serveur ; `respec` = mode `stats.respec`. `snap` porte `jetons:{min,max}` (grade
minimal, quantité maximale) : sans cette clé, le mod cache l'outil. Chaque don écrit **une** ligne au journal, catégorie
STAFF : `JETONS_DONNES` ou `JETONS_REPRIS` (acteur, cible, type, solde avant → après, motif) ; un refus écrit
`JETONS_REFUS`. Les commandes `/emplacements jeton` et `/stats jeton` passent par le même service.

`mode` (S → C, 14/10) : `{"t":"mode","staff":false,"anim":true}` — envoyé au staff concerné à chaque entrée / sortie du
mode staff ou du mode animation ; le mod affiche un indicateur discret en haut à droite.
- `profile` : idem, plus `geleMotif`, `gelePar`, `retour` (bool : `return` possible), `back` (bool : `back` possible
  pour le spectateur).

### 4 bis.3 Canal `reborn:annonce` (S → C)

```json
{"t":"annonce","portee":"global","titre":"Annonce","texte":"La terre tremble sous vos pieds.","s":8,"son":true}
```

`portee` = `global` (tous les joueurs) ou `perso` (un seul joueur : scène, convocation). Affichage attendu : **bandeau
discret en haut au centre**, DA Reborn, fondu, `s` secondes. L'auteur n'est **jamais** envoyé aux joueurs (il est au
journal). **Sans le mod** : titre + sous-titre vanilla (global) ; sous-titre + ligne de tchat (perso).

### 4 bis.3 bis Canal `reborn:narration` (S → C) — narration au centre de l'écran (lot 2, 01/11)

> Décision du 01/11 (« oui pour /narration, en plus des plaques ») : un texte RP au centre de l'écran pendant un event,
> au style des annonces narratives du lot 2. Serveur : `staff/outils/Narrations` (commande, Poste de garde, API) ; mod :
> `recit/NarrationClient` (receveur), `recit/Recit` (file, minuteurs, pages) et `recit/RecitHud` (dessin, place,
> visibilité). Décision du 02/11 : la narration est **en plein écran, blanc pur, plus grande** — variante V2 de la
> planche d1 en Philosopher Bold, 3 lignes par page, fondus d'opacité 600 / 700 ms, réglée en un seul endroit
> (`recit/Gabarit.NARRATION`) ; le texte de 340 px des
> maquettes a1 à a8 est celui des **stèles et plaques** lues en concentration (lot 4, `Gabarit.STELE`), jamais celui de
> la narration. L'annonce (§4 bis.3) reste l'outil hors RP du haut de l'écran.

**Messages** (JSON UTF-8 brut, sans préfixe de longueur, même codec que `reborn:annonce`). Le mod enregistre un receveur
S2C pour `reborn:narration` : c'est ce qui le fait apparaître dans `getListeningPluginChannels()` côté serveur ; sinon le
serveur passe au repli tchat.

```json
{"v":1,"t":"narration","id":"n42","segs":[["Les ",""],["ombres","ombre"],[" s'étirent.",""]],"s":0,"mode":"file"}
{"v":1,"t":"narration","id":"n43","segs":[["Ça commence ici.",""]],"s":-1,"mode":"remplace","pos":40}
{"v":1,"t":"narration","id":"n41","segs":[["Le portail s'ouvre.",""]],"s":90,"mode":"file","ecoule":23417}
{"v":1,"t":"narration_fin","id":"n42"}
{"v":1,"t":"narration_fin","id":""}
```

| Champ | Contenu |
|---|---|
| `v` | `1`. Ne change que pour une rupture : un message d'une autre version est ignoré, comme un `t` inconnu ; les champs inconnus sont ignorés |
| `t` | `narration` ou `narration_fin` |
| `id` | Chaîne opaque (`n` suivi d'un nombre), unique pendant la vie du serveur |
| `segs` | Tableau **non vide** de `[texte, couleur]`. `texte` jamais vide ; `\n` = retour à la ligne, `\n\n` = paragraphe (jamais plus de deux à la suite) ; espaces réduites, aucune en début ou fin de ligne ; ni `§`, ni caractère de contrôle ou de format (le liant U+200D des émojis reste), ni U+2028 / U+2029 (déjà changés en `\n`) ; deux segments voisins n'ont jamais la même couleur. **1 000 caractères au plus** (points de code, `\n` compris). `couleur` : `""` blanc `#FFFFFF`, `rouge` `#E5483C`, `or` `#F2D08A`, `ombre` gris neutre `#8F8B8E` (maquettes v2 du 01/11), `gris` `#C2B59A` ; clé inconnue = blanc. La typographie française (apostrophes, guillemets, espaces fines) reste au mod |
| `s` | Durée **D**. `0` = automatique : `D = clamp(1 300 + n × 1 000 / 30 ; 4 000 ; 60 000)` ms (règle du 02/11, vidéos de Ketto : 3 lignes pleines ≈ 210 caractères tenues ≈ 7 s, plus les fondus), avec `n` = nombre de points de code de tous les `segs` **tels que reçus** (`\n` compris, avant la typographie du mod), **plus 1 200 ms par page au-delà de la première** (deux fondus de page de 600 ms : chaque page garde sa tenue). Le mod compte les vraies pages ; le serveur les **estime** (`Narrations.pagesEstimees` : texte de 3 lignes au plus = 1 page, sinon chaque paragraphe en pages de 3 lignes de ≈ 70 caractères) pour sa file et son rattrapage — écart possible d'une à deux secondes sur un long texte. `2` à `180` = `s` secondes. `-1` = **tenue** jusqu'à `narration_fin`, effacée d'elle-même 10 min après son début. D court du début du fondu d'entrée (600 ms) à la fin du fondu de sortie (700 ms). Le serveur n'envoie que 0, -1 ou 2-180 (toute autre valeur : le mod prend 0) |
| `mode` | `file` : passe quand l'écran est libre, 400 ms après la fin de la précédente ; 8 en attente au plus (une 9e fait sortir la plus ancienne en attente). `remplace` : celle à l'écran s'efface en 150 ms, **la file est vidée**, la nouvelle s'affiche aussitôt (sans la pause de 400 ms). Valeur inconnue = `file` |
| `pos` | **Facultatif**, entier 0-100 : centre du bloc en % de la hauteur de l'écran. **Absent** = position par défaut du mod (centre de l'allure de la narration, 50 % pour l'instant, et ses règles à terre / inconscient). La commande ne l'envoie jamais ; le Poste de garde et l'API peuvent |
| `ecoule` | **Facultatif**, entier > 0 (ms), seulement au **rattrapage** d'une narration déjà commencée. `s` reste la durée d'origine ; le mod l'affiche comme si elle avait commencé `ecoule` ms plus tôt : temps restant `D − ecoule` (tenue : `600 000 − ecoule`), page de départ = celle dont la tranche (fondus de la page + part du reste au prorata des caractères) contient l'instant `ecoule`, fondu d'entrée normal sur cette page. Le serveur garantit `D − ecoule ≥ 5 000` ; si `ecoule ≥ D`, le message est ignoré. Un mod qui ignorerait ce champ la rejouerait depuis le début pour toute sa durée : lisible, d'où `v` qui reste à 1 |

**`narration_fin`** : `id` **à l'écran** → fondu de sortie de 700 ms, puis la file reprend (400 ms après) ; **en file** →
retirée ; inconnu ou déjà finie → ignoré. **`id` vide = tout effacer**, écran et file. Le serveur n'envoie rien à la fin
normale d'une durée : le mod tient son minuteur, qui continue quand la narration est masquée (écran opaque, F1). Le mod
efface tout à la déconnexion ; le rattrapage refait l'état à la reconnexion. Pages (règle du mod, revue du 02/11) :
**3 lignes par page** au plus, un paragraphe commence toujours une page (sa ligne vide ne compte pas), coupées de
préférence après une fin de phrase ; chaque page a ses fondus (entrée 600 ms ou fondu de page 600 ms, sortie 700 ms ou
fondu de page 600 ms) plus une part du reste de D au prorata de ses caractères. Le serveur modélise la file du mod :
une narration arrêtée reste 700 ms (fondu de sortie) avant la pause de 400 ms, et une 9e en attente fait sortir la plus
ancienne en attente.

**Destinataires** — à l'envoi, les joueurs en ligne dans la portée, l'émetteur compris s'il y est. La portée n'est
évaluée qu'à l'envoi et au rattrapage : un joueur qui sort de la zone ou change de monde garde la narration, un joueur qui
y entre ne la reçoit pas.

| Portée | Qui la reçoit |
|---|---|
| `joueur <cible>` | la cible seule (staff : pseudo, nom RP, `#N°` ; animateur sans grade : pseudo exact d'un joueur qu'il voit) |
| `ici [rayon]` | même monde, à `rayon` blocs au plus du staff (distance 3D, comme `/seisme`) ; 30 par défaut, 64 au plus |
| `monde` | le monde du staff |
| `tous` | tout le serveur, douane comprise |
| API | la liste fournie |

**Sans le mod** (client qui n'écoute pas `reborn:narration`, dont un mod trop ancien) : le texte part en lignes de tchat
italiques, aux mêmes couleurs, une ligne par `\n`, une ligne vide par paragraphe ; ni durée ni arrêt, aucun son. Option
`tchat` (Poste de garde, `+tchat`, API) : les joueurs du mod reçoivent **aussi** ces lignes. Ces lignes ne partent
**qu'une fois par joueur** : une reconnexion (rattrapage) refait l'écran, pas le tchat.

**Rattrapage** (joueur qui se connecte) : pendant ses 40 premiers ticks (le temps que le mod déclare ses canaux), rien ne
lui part en direct. Au 40e tick, il reçoit les narrations envoyées avant son arrivée dont il est dans la portée (`tous` ;
`monde` s'il y est ; `ici` s'il est dans le rayon ; `joueur` si c'est lui ; API : s'il était sur la liste), celles qu'il
avait déjà reçues et celles parties pendant ses 40 ticks. Le serveur refait sa file comme le mod la tient (file,
remplace, arrêts, 10 min d'une tenue) : celle qui passe encore part avec son `s` d'origine et `ecoule` (s'il reste au
moins 5 s), les suivantes telles qu'envoyées, sans `ecoule` ; toutes en `mode:"file"`, dans l'ordre d'envoi. Une
narration finie, arrêtée ou coupée par un `remplace` n'est jamais renvoyée. Côté mod, ce sont des messages ordinaires.

**Droits** (commande et Poste de garde : `Narrations.refus`, puis le garde-fou `refusEnvoi` ; console = Owner) :

| | Helper | Modérateur et plus, console | Animateur en mode animation (`reborn.staff.animation`, sans grade staff) |
|---|---|---|---|
| `joueur` | oui | oui | oui, dans son monde, à 64 blocs au plus |
| `ici` (64 blocs au plus) | non | oui | oui |
| `monde` | non | oui | non |
| `tous` | non | oui, **avec confirmation** | non |
| `-1` (tenir) | non | oui | non |
| `remplace` | ses narrations seulement (*) | oui | ses narrations seulement (*) |
| arrêter | les siennes | toutes | les siennes (même sorti du mode) |

Un staff en mode animation garde les droits de son grade, plus `ici`. **Garde-fou sous Modérateur** (Helper,
animateur) : 3 s au moins entre deux narrations, 5 joueurs différents par minute au plus en `joueur`, refus avec le délai
à attendre ; le Modérateur, la console et l'API n'en ont pas. (*) Sous Modérateur, `remplace` arrête seulement les
narrations de l'émetteur encore en cours chez l'un des destinataires (`narration_fin` pour chacune), puis envoie la
nouvelle en `file` : elle passe derrière celles des autres. Grades : `OutilsStaff.G_NARRATION_JOUEUR` (Helper),
`G_NARRATION` (Modérateur).

**Confirmation de `tous`** : en jeu, la commande montre un résumé avec **[Confirmer]** / **[Annuler]** (`/narration
confirmer <jeton>`, `/narration annuler <jeton>`, 60 s ; un second `tous` remplace l'attente et le dit, un ancien bouton
est refusé) ; le Poste de garde exige `confirme:true` (le volet montre le résumé et demande la confirmation avant
d'envoyer, comme l'annonce globale) ; la console envoie directement.

**Poste de garde** (canal `reborn:staff`, C → S, champ `a`) :

```json
{"a":"narration","portee":"ici","r":30,"s":0,"mode":"file","tchat":false,
 "segs":[["Le vent tourne. Quelque chose approche de la ",""],["porte Est","rouge"],[".",""]]}
{"a":"narration","portee":"joueur","pid":"00042","s":30,"texte":"Tu entends <ombre>des pas</> derrière toi."}
{"a":"narration","portee":"tous","confirme":true,"s":-1,"mode":"remplace","segs":[["Ça commence ici.",""]]}
{"a":"narration_fin","id":"n42"}
{"a":"narration_fin"}
{"a":"narrations"}
```

| Champ | Contenu |
|---|---|
| `portee` | `joueur`, `ici`, `monde` ou `tous` (autre → refus) |
| `t` / `pid` | Cible de `joueur` (§4 bis.1), en ligne |
| `r` | Rayon de `ici` : entier 1-64, défaut 30, autour du staff |
| `s` | Entier JSON : `0` auto (défaut), `-1` tenir, `2` à `180` ; une chaîne, un booléen, un nombre non entier ou une autre valeur → refus |
| `mode` | `file` (défaut) ou `remplace` |
| `segs` | Tableau de `[texte, couleur]` (ou une simple chaîne = un segment blanc). Texte **littéral** : aucune balise lue ; un vrai retour à la ligne (`\n` en JSON) = à la ligne, la suite `\` + `n` reste du texte. Même nettoyage que pour le canal ; `§` **et le caractère qui le suit** retirés ; clé inconnue → blanc. Refus : plus de 1 000 segments, plus de 4 000 caractères bruts, plus de 1 000 caractères une fois nettoyé, texte vide. `"segs":null` = absent |
| `texte` | Seulement sans `segs` : le texte avec balises, lu comme la commande (balise inconnue → refus avec le motif) |
| `tchat` | Booléen : aussi en lignes de tchat pour les joueurs du mod (défaut `false`) |
| `confirme` | Booléen, **obligatoire à `true` pour `tous`** |
| `pos` | Facultatif : entier 0-100 (absent ou `null` = défaut du mod ; autre valeur → refus) |

Ordre des contrôles (le premier refus part en `toast`) : portée, rayon, droits, `confirme`, `s`, `pos`, texte, cible,
garde-fou. Un refus de **droits** ou du **garde-fou** est journalisé (`STAFF NARRATION_REFUS`).

Réponses (S → C) : toujours un `toast`, « Narration envoyée à 12 joueur(s) · auto (14 s) [· 1 sans le mod (tchat)]
[· 1 des tiennes remplacée(s)] [· en file derrière n41 : à l'écran dans ~25 s | · en file derrière n40 (tenue) : elle
passera à son arrêt, 10 min au plus]. », ou le motif du refus ; puis, après un envoi réussi, après `narration_fin` (même
refusé) et sur `narrations`, l'état :

```json
{"t":"narrations","dernier":"n42","actives":[{"id":"n42","portee":"ici · 30 blocs","joueurs":12,"s":0,"reste":9,
  "mode":"file","texte":"Le vent tourne. Quelque chose approche de la porte Est.","par":"Omar","moi":true,"arreter":true}]}
```

`dernier` = la narration que la requête vient de créer (vide sinon) ; `actives` = narrations encore à l'écran ou en file
chez quelqu'un (estimation du serveur), la plus récente d'abord, 10 au plus ; `portee` = libellé (« joueur Pseudo »,
« ici · 30 blocs », « monde world », « tout le serveur », ou l'origine de l'API) ; `joueurs` = destinataires (rattrapages
compris) ; `s` tel qu'envoyé ; `reste` = secondes avant sa fin estimée chez le dernier destinataire (attente en file
comprise), `-1` = tenue ; `mode` tel qu'envoyé (un `remplace` sous Modérateur part en `file`) ; `texte` à plat, 80
caractères au plus ; `par` = émetteur (pseudo, `CONSOLE` ou origine de l'API, staff seulement) ; `moi` = le spectateur en
est l'auteur ; `arreter` = il peut l'arrêter. `narration_fin` sans `id` : un Modérateur arrête tout et envoie
`narration_fin` à `id` vide à **tous** les joueurs du mod (narrations de l'API comprises) ; un Helper arrête les siennes.
Avec `id` : la sienne, ou n'importe laquelle à partir de Modérateur, tant que le serveur s'en souvient (40 min au plus)
et qu'elle n'est pas déjà arrêtée. Un ancien mod ignore `narrations` (type inconnu). Un grade 0 n'ouvre pas le Poste de
garde : l'animateur sans grade passe par la commande.

**API Java** (autres émetteurs : cinématiques, douane, quêtes ; thread principal) — `plugin.outilsStaff().narrations()` :

```java
Narrations.Envoi e = narrations.envoyer(joueurs, List.of(new Narrations.Segment("Les ", ""),
        new Narrations.Segment("ombres", "ombre")), Narrations.AUTO, Narrations.Mode.FILE);
narrations.envoyer(joueurs, segments, 30, Narrations.Mode.REMPLACE, 40, false, acteur, "cinématique intro");
narrations.fin(e.id());   // arrête la sienne
narrations.toutFinir();   // efface tout, narrations du staff comprises
```

Le texte est nettoyé comme celui du staff mais **coupé** à 1 000 caractères (« … ») au lieu d'être refusé ; `secondes`
est ramené dans le protocole ; `null` si le texte est vide. Pas de garde-fou ; `REMPLACE` coupe l'écran et vide la file
de ses destinataires. Les joueurs de la liste qui se reconnectent la rattrapent. À l'arrêt du serveur, rien n'est envoyé
(le plugin est déjà désactivé ; le mod efface tout à la déconnexion).

**Journal** (`STAFF`, tout est tracé quel que soit le grade) :
- `NARRATION` : acteur, cible (`joueur`), lieu (centre de `ici`, sinon le staff), détail « ici · 30 blocs · 12 joueur(s) ·
  auto (14 s) [· remplace | · remplace (les siennes)] [· + tchat] · « texte à plat, 300 caractères au plus » · n42 »
  (API : l'origine en tête) ;
- `NARRATION_TEXTE` : au-delà de 300 caractères, le texte entier en morceaux de 550 caractères au plus (« n42 · 1/2 ·
  « … » ») ;
- `NARRATION_FIN` : « n42 (ici · 30 blocs, posée par Omar) », « tout · 2 narration(s) · n41, n42 », « tout · aucune en
  cours (écrans nettoyés) », « n41, n42 (les siennes) », « n41 (remplacée(s) par n43) » ; API : « n44 (…, par son
  émetteur) », « tout · 2 narration(s) (API) » ;
- `NARRATION_REFUS` : refus de droits ou du garde-fou au Poste de garde, « ici · 30 blocs · Helper · Poste de garde ·
  motif » (une commande refusée est déjà au journal des commandes).

L'auteur n'est **jamais** envoyé aux joueurs.

**Limites** : 1 000 caractères une fois nettoyé (points de code) ; à l'entrée du Poste de garde, 4 000 caractères bruts et
1 000 segments ; la ligne de tchat de Minecraft coupe une commande à 256 caractères (au-delà : le Poste de garde, ou
plusieurs narrations à la suite, qui s'enchaînent).

### 4 bis.3 ter Entre deux mods client : `ObjectShare` de reborn-ost ↔ reborn-hud (lot 2, 01/11)

Pas un canal réseau : un contrat **local au client** entre `reborn-ost` (≥ 0.2.6) et `reborn-hud` (≥ lot 2), sans
dépendance de compilation, par l'`ObjectShare` de Fabric Loader. Le lecteur en haut à droite est dessiné par
`reborn-hud` (`ost/OstHud`, élément « Musique ») ; `reborn-ost` ne fait que publier.

| Clé | Posée par | Valeur | Lue par |
|---|---|---|---|
| `reborn-ost:lecture` | `reborn-ost` (`OstLecture.publier`, une fois à l'initialisation) | `Object[]{String[] textes, long[] etat}`, deux tableaux **partagés par référence**, mis à jour en place à chaque fin de tick client : `textes[0]` = trackId (`mystere/aube`), `textes[1]` = titre du HUD (la catégorie tant que les pistes n'ont pas de titre), `""` sans piste ; `etat[0]` = 0 rien, 1 lecture, 2 pause ; `etat[1]` = 1 si la piste s'entend (gain effectif non nul : hors de la zone d'une diffusion positionnelle, la source tourne à gain 0) ; `etat[2]` = `Util.getMillis()` du dernier changement | `reborn-hud` (`ost/OstLien`, à chaque image, sans allocation) |
| `reborn-hud:ost-rendu` | `reborn-hud` (pendant son initialisation) | présence seule | `reborn-ost` au `CLIENT_STARTED` : sans cette clé (reborn-hud trop ancien), il dessine son bandeau de secours (`ui/OstHudOverlay`) ; jamais les deux à la fois |

Écrivain et lecteur sont sur le fil principal (tick et rendu). Ajouter un champ = l'ajouter **en fin** de tableau ;
ne jamais changer le sens d'un indice existant. Depuis la revue du 02/11, `reborn-ost` 0.2.6 lit les pistes **en flux**
(fil `Reborn-OST`, tranches de ≈ 0,19 s, ≈ 2,2 s d'avance) : l'état publié ne change pas de forme ; une source arrêtée
faute de son (gel du jeu de plus de 2 s) reste « lecture » et repart, seule la fin du fichier est une fin de piste.

### 4 bis.4 Canal `reborn:ecran` (S → C)

```json
{"t":"noir","on":true,"texte":"Vous perdez connaissance…","fondu":20,"s":0}
{"t":"noir","on":false,"fondu":20}
{"t":"seisme","f":5,"s":4,"son":true}
```

- `noir` : écran noir plein (au-dessus du HUD, sous le tchat), `texte` centré facultatif, `fondu` en ticks, `s` =
  durée prévue (0 = jusqu'à `on:false` ; le serveur envoie toujours `on:false` à la fin). Renvoyé à la reconnexion si
  toujours actif. **Sans le mod** : Cécité + Obscurité infinies et un titre.
- `seisme` : secousse de la caméra (amplitude ∝ `f`/10, décroissante sur `s` secondes) ; le **son** est joué par le
  serveur (grondement), le client n'en joue pas. **Sans le mod** : son + message de barre d'action seulement.

### 4 bis.5 Canal `reborn:plaques` (S → C, staff en mode staff seulement)

```json
{"t":"plaques","on":true,"joueurs":[{"uuid":"…","pid":"00042","perso":"Itachi Uchiha","pseudo":"Omar",
  "etat":"À terre · ATA","pv":7,"pvMax":20,"staff":false,"gele":false,"modeStaff":false}]}
{"t":"plaques","on":false}
```

Envoyé **chaque seconde** au staff en mode staff, pour les joueurs du même monde à ≤ 64 blocs. Affichage attendu :
petit nametag au-dessus de la tête (N°, nom RP, pseudo, état, PV), visible du seul staff ; `on:false` = tout
effacer. Les staffs en mode staff se voient entre eux (ils sont invisibles aux joueurs). Le nom du canal et la valeur
`t` restent `plaques` (protocole) ; côté code, ce sont les nametags staff (`ModeStaff.CANAL_NAMETAGS`, mod :
`staff/NametagsStaff`).

### 4 bis.6 Commandes en jeu (équivalents tapés, mêmes droits)

Détail dans §2.1 : `/journal`, `/note`, `/annonce`, `/annoncejoueur`, `/narration` (01/11), `/aller`, `/ramener`,
`/retour`, `/geler`, `/degeler`, `/voirsac`, `/noir`, `/seisme`, `/tenue`, `/emoteforcee`, `/modestaff`,
`/modeanim`.

### 4 bis.7 Mode staff et mode animation (14/10)

**Mode staff = aucune mécanique RP** (`staff/outils/ModeStaff`, décision du 14/10). Point d'entrée commun pour les
addons : `KoService#isOutOfPlay(UUID)` (méthode par défaut ajoutée à l'API `@Stable`, vraie en mode staff) ;
`KoService#techniqueDenial` renvoie « Mode staff : aucune technique. ». Ce qui est bloqué, et où :

| Mécanique | Garde |
|---|---|
| Frapper / être frappé (mêlée, projectiles, techniques) | `ModeStaff` `EntityDamageByEntityEvent` / `EntityDamageEvent` (LOWEST) ; ShinobiCombat `onMelee` (`isOutOfPlay` de l'attaquant ou de la victime) |
| Techniques | ShinobiAbilities `JutsuExecutionManager.gateOrWarn` via `techniqueDenial` |
| Garde, dash, bond de chakra, esquive | ShinobiCombat `CombatListener` (canal `reborn:combatin`) |
| Menu R et commandes RP : `/corps` (porter, fouiller, exécuter, gorge, RPK), `/yeux`, `/bandage`, `/rencontrer`, `/amitier`, `/osculter`, `/soigner`, `/paume`, `/aide`, `/me`, `/duel`, `/meditation`, `/assoir`, `/allonger`, `/ramper`, `/playemote` (sur soi), `/testfeuille` (hors `give`), `/hopital` (hors `set` / `suppr` / `liste`), `/radio` (hors outils staff), `/trade`, `/lookdown` | `ModeStaff` `PlayerCommandPreprocessEvent` (LOWEST) |
| Ramassage (touche F, `pick:` ; ramassage auto annulé en survie, aventure **et créatif** depuis le 15/10, sans limite de poids en créatif), lâcher (Q journalisé aussi en créatif), utiliser (manger, pilule), détruire | `InventoryManager` (canal `reborn:inventory`) ; `EntityPickupItemEvent`, `PlayerDropItemEvent`, `PlayerItemConsumeEvent` |
| Blocs et meubles RP (coffres, portes, bibliothèques, chaises), objet en main | `PlayerInteractEvent` (clic droit refusé, clic gauche libre), `PlayerInteractEntityEvent` ; ShinobiAbilities `LibraryService` |
| Monture | `EntityMountEvent` ; on descend en entrant dans le mode |
| Tchat RP | `AsyncChatEvent` (LOWEST) : le message part au **chat staff** (le `#` du chat staff marche toujours) |
| Radio | `/radio` refusé hors sous-commandes staff (`ecouter`, `stop`, `couper`, `retirer`, `info`, `donner`, `reparer`) ; ShinobiRadio : ni émission ni écoute par l'oreillette en mode staff (seule l'écoute staff journalisée) |

**Réciproque — personne ne cible un staff en mode staff** : coups (annulés), regard des commandes RP (les rayons de
`/rencontrer`, `/osculter`, `/soigner`, `/amitier`, `/paume` l'ignorent), commandes RP qui le **nomment** (pseudo ou nom
RP : « Personne de ce nom ici. »), clic droit sur lui, monter sur lui, cible des mobs. Restent permis : Poste de garde,
commandes staff, `/voirsac`, `/emoteforcee`, `/playemote <emote> <joueur>`, choix des lits de l'Infirmerie.
*Non couvert* : la perception de ShinobiSense (Byakugan, détection du chakra), hors du périmètre de ce chantier.

**Mode animation** (`staff/outils/ModeAnimation`, `/modeanim`, permission `reborn.staff.animation`) : l'animateur ou le
MJ incarne un personnage pour un event — visible, mécaniques RP permises. **Journal** : `STAFF / MODE_ANIMATION`
(entrée, sortie et durée), et `STAFF / ANIMATION` pour **chaque commande, chaque message et chaque coup porté** pendant
le mode (en plus des catégories habituelles). Indicateurs : `modeAnim` dans `person` et `snap`, « Animation » dans
l'état des nametags staff (`reborn:plaques`) et du Poste de garde, message `mode` → ligne fine en haut à droite de l'écran de
l'animateur, ligne « X passe en mode animation » au chat staff. Exclusif avec le mode staff ; tombe à la déconnexion.

---

## 5. Configuration

### 5.1 `ShinobiCore/config.yml` — sections

| Section | Contient | Doc |
|---|---|---|
| `mode` | `dev` / `prod` | — |
| `chakra` | régénération, affichage en barre d'XP, dépassement | [`gameplay/STATS_ET_PROGRESSION.md`](../gameplay/STATS_ET_PROGRESSION.md) |
| `stats` | `points-per-rank` (= points de **Mérite**), respec, plafond doux, PV, chakra, endurance, régén, coûts, critique, roue des natures | idem + [`SPEC_STATS_SERVICE.md`](./SPEC_STATS_SERVICE.md) |
| `progression` | `niveau-max`, `xp-base`, `xp-par-niveau`, `points-par-niveau`, `gains.*` | [`gameplay/STATS_ET_PROGRESSION.md`](../gameplay/STATS_ET_PROGRESSION.md) |
| `grades` | bonus passifs par grade, règles de promotion / rétrogradation | idem |
| `faction` | `taxe.defaut` (10), `taxe.plafond` (30, le Kage règle son taux dessous), `sections.places-defaut` (8) | [`gameplay/FACTION.md`](../gameplay/FACTION.md) |
| `communication` | `cloche.rayon-defaut` (250), `cloche.delai-cloche-secondes` (120), `cloche.delai-personne-secondes` (600), `cloche.danger-par-heure` (3), `cloche.sans-delai-des` (`COMMANDANT_JONIN` : défaut du seuil du village « Sonner sans délai », nom de `/grade`), `cloche.sans-delai-animation` (true : le staff en mode animation sonne sans délai), `cloche.texte-max` (200), `cloche.duree.{normale,importante,danger}` (10 / 12 / 15 s) ; `voliere.cout-village` (10 ryo), `voliere.cout-autre-village` (40), `voliere.delai-base-secondes` (60), `voliere.blocs-par-minute` (250), `voliere.delai-max-pays-secondes` (480), `voliere.delai-max-autre-village-secondes` (1200), `voliere.garde-jours` (7), `voliere.texte-max` (600), `voliere.adresse-max` (40), `voliere.destinataires-max` (10 par missive, aucune limite d'envois), `voliere.duree-alerte` (8 s) | [`gameplay/CLOCHE_ET_MISSIVES.md`](../gameplay/CLOCHE_ET_MISSIVES.md) |
| `ko` | PV persistants, défaite à l'entraînement, à terre, inconscient, `volonte`, plancher, lits, ATA, `douleur` (seuil, vitesse, lutte), `execution.canalisation-secondes` | [`gameplay/KO_ET_MORT_RP.md`](../gameplay/KO_ET_MORT_RP.md) |
| `mort-rp` | `scene-min-secondes`, `corps-minutes` | idem |
| `inventaire` | `ramassage.distance` (3), `ramassage.cadence-ms` (250), `ramassage.poids-max-pourcent` (130) ; `surcharge.charge` (`de` 100, `vitesse-de` 0,90, `vitesse-a` 0,70, `saut`, `sprint`), `surcharge.surcharge` (`de` 115, 0,70 → 0,35, `saut` 0), `surcharge.immobile` (`de` 130, `vitesse` 0, `saut` 0) ; `sol.disparition-minutes` (10), `sol.disparition-ko-minutes` (15), `sol.balayage-secondes`, `sol.jamais-detruits.parchemins` / `.ids` ; `journal.fichier`, `journal.poste-de-garde-des` (RARE) ; `arme.ids`, `arme.en-plus` (motifs, 29/12), `arme.vanilla` ; `armure.ids` (`armure_*`), `armure.sons`, `armure.protection-pourcent` (vide = aucune protection, 0 à 80) ; `poids.par-id` ; `cosmetiques.emplacement-par-id` ; `cases-cachees.balayage` ; `teinture.ids` (en plus des teintables du code : `bandeau_*`, `armure_madara` / `hashirama` / `tobirama`, `eventail_temari`) | [`gameplay/INVENTAIRE_ET_COSMETIQUES.md`](../gameplay/INVENTAIRE_ET_COSMETIQUES.md) |
| `journal` | `actif`, `dossier` (`logs`), `retention-jours` (90, 0 = jamais), `memoire` (20 000 entrées), `disque-max-jours` (31), `chat`, `coffres`, `xp` (faux), `commandes.tous` (vrai), `commandes.ignorer` (préfixes), `combat.degats`, `combat.seuil-pv` | §4 bis |
| `rarete` | `par-id` : id Nexo / de modèle, ou motif `debut_*` (29/12 : l'id exact gagne, puis le motif le plus long) → COMMUN, PEU_COMMUN, RARE, EPIQUE, LEGENDAIRE | idem §7 |
| `duel` | `actif`, `distance-proposition`, `distance-max`, `duree-max-secondes`, `expiration-secondes`, `cooldown-secondes`, `cooldown-couple-secondes`, `compte-a-rebours`, `techniques`, `teleport-max-blocs`, `grace-secondes`, `annonce.actif`, `annonce.rayon` | idem §4.1 |
| `medic` | `paume.*`, `bandage.*` | idem |
| `me` | `bulle.portee` (16, blocs) : portée de la bulle du `/me` au-dessus de la tête (canal `reborn:me`, 31/10) ; la ligne de tchat n'a pas de portée | §4 |
| `meditation` | régénération, rayon d'annulation (× modificateur `meditation`) ; `halo` (18/10, v2) : `enabled`, `portee`, `couleur-defaut` (`#8CFFC2`, si le joueur n'a rien choisi ; l'ancienne clé `couleur` est ignorée), `par-nature` + `natures.<nature>`, `particules-vanilla` (anciennes particules, défaut `false`) | — |
| `modificateurs` | `sync-secondes` ; `types.<id>` : `nom`, `famille`, `bonus`, `icone`, `empilement`, `plafond`, `persistance`, `au-ko`, `visible`, `journal`, `duree-secondes`, `valeur`, `effets`, `refuse`, `ensuite` (types livrés : `regeneration`, `satiete_prolongee`, `endurance`, `meditation`, `pilule_soldat`, `fatigue`, `poison`, `pilule_recharge`) | [`ETATS_JOUEUR.md`](./ETATS_JOUEUR.md) §4.4 |
| `nourriture` | `actif` ; `satiete.*` (départ 80, perte 0,0040 %/s (20/12, avant 0,0125 : un repas ≈ 3 h de jeu actif), `activite.*`, technique 0,01 % par % de la réserve dépensé (`technique-par-pct-reserve`), vitesse du sprint, combat, AFK) ; `regeneration.*` (seuil 90, 0,25 %/s, pause 30 s, plafond ATA 30) ; `faim.affame-seuil` (15, 19/10 :
remplace `satiete.affame` = 20, désormais ignorée ; alerte seule, **aucun malus de dégâts**), `faim.endurance-recuperation`
(0,5) — ni sprint ni dash à 0 % par la ligne `mod.faim` d'`etats.yml` ; `cuisine.*` (15 s, 2 plats, 4 blocs, chaud 10 min, poste de son entreprise) ; `repas.*` (assis ×2, pause 30 s, effets froids ×0,5) ; `tendre.*` (3 blocs, 10 s) ; `pilule.*` ; `ration` ; `plats.<id>` (`nom`, `satiete`, `duree-secondes`, `icone`, `reste`, `effets`) ; `vivres.<id>` (`prix`, `quantite`, `recette`, `cuisinier-seulement`) | [`gameplay/NOURRITURE.md`](../gameplay/NOURRITURE.md) §11, §13 |
| `monnaie` | `etats.garnie` (100), `etats.lourde` (5 000), `sol-minutes` (30), `alerte-ramasse` (5 000), `vol.pourcent` (30), `vol.sans-plafond-mort-rp` (vrai), `vol.fouille-secondes` (3), `vol.alerte` (1 000), `vol.corps-minutes` (15) — **facultatif, défauts dans le code** | [`gameplay/MONNAIE_ET_BANQUE.md`](../gameplay/MONNAIE_ET_BANQUE.md) §17 |
| `banque` | `guichet.*` (portée 5, guichetier 6, frais allié 5 %), `allies`, `villages-refuses`, `virement.*` (1 %, min 5, 5 %, 20 000 / jour, alerte 10 000), `echange.*` (2 %, min 10, distance 4, alerte 10 000), `paliers` (nom, coût, cases, plafond), `refuses.*` (parchemins, uniques, volés, `ids`, `armes-ids`, `armes-rarete-min`, `tag`), `solde.*` (jour, heure, fuseau, présence 3 h, fonction banque +300, `bareme.<GRADE>`), `tresor-initial`, `mort-rp.gel-jours` (7) — **facultatif** | idem |
| `display` | échelle des cœurs, saturation auto, HUD de recharge | — |
| `mobility` | Naruto run, sauts, dash, grappin, tyrolienne, escalade | — |
| `character-select` | point de sélection des persos | [`gameplay/PERSONNAGES.md`](../gameplay/PERSONNAGES.md) |
| `tablist`, `lore`, `cinematic`, `optimization`, `no-character-lockdown`, `character`, `shop` | divers | — |
| `douane` | aiguillage à la connexion, monde, hall, bureaux, délais, voix, banque de questions | §4 decies.1 |
| `dojutsu` | `byakugan.*` : `actif`, `clans`, `portee`, `cout-pct-seconde`, `yeux`, `reprendre-sense`, `signe-rayon` (lot 5, 09/11) | §4 duodecies.4 |
| `reborn`, `panel-bridge` | URL de l'API, secrets HMAC du pont panel ; `reborn.server-id` et `reborn.game-secret` (routes signées de la douane, §4 decies.1) ; `reborn.sync-personnages` (§4 decies.8) | **ne jamais commiter de vraie valeur** |

> **Une config existante sur le serveur n'est jamais réécrite** par une nouvelle version du plugin. Une clé
> ajoutée dans le code prend sa **valeur par défaut du code** tant qu'elle n'est pas dans le fichier du
> serveur. Pour changer une valeur déjà présente, il faut éditer `plugins/ShinobiCore/config.yml` sur le
> serveur, **serveur arrêté** (sinon il est réécrit à l'arrêt).

### 5.1 bis Saut chargé : `reborn:combat` / `reborn:combatin` et `ShinobiCombat/config.yml` (lot 5, étape A, 09/11 ; refait le 20/12)

Code : `ShinobiCombat/…/combat/SautCharge` (serveur), `…/saut/SautChargeLoi` (loi pure, testée, **copie exacte** de
`mod-hud/…/combat/SautChargeLoi`). Fiche : [`../gameplay/DEPLACEMENTS.md`](../gameplay/DEPLACEMENTS.md) §11.

**Refait le 20/12** (ShinobiCombat et `reborn-hud` 0.4.210, **liés** : la marge de chakra et les effets vivent dans le plugin,
la jauge et l'inflexion dans le mod). Le mod ne montre plus que la jauge (ni trajectoire ni cercle) ; le bond part le long de
la caméra ; en vol, une **inflexion** au plus (`SautChargeLoi.virer`, réglages `virage-deg-tick` et `virage-max-deg`, norme de
la vitesse gardée, rien au-delà de 135°) : le chemin n'est jamais plus long que la loi pure, la surveillance du vol reste donc
valable sans nouvelle marge. Le cône de 25° côté serveur est gardé.
- **Marge de chakra** : `SautChargeLoi.dispoPct(courant, max) = 100 × (courant − 0,02) / max` (la charge est bridée à cette
  part) et `peutDebiter(courant, coût) = courant − coût > 0,01`, au début (refus) comme à la relâche (bridage, puis
  vérification avant le débit). Même règle que `MurRegles.peutDebiter` : une réserve à zéro mettait KO en plein bond.
- **Effets, vus de tous** : `SautCharge.effetDepart`, joué quand le serveur voit le **décollage**, au point de départ (avant
  le 20/12 : au `GO`) : son `ENTITY_BREEZE_JUMP`, et au sol seulement un anneau de `Particle.BLOCK` du bloc sous les pieds
  (10 à 18 grains, rayon `0,8 + 0,2 × charge`, `count` 1 sans vitesse) plus 3 à 6 `DUST_PLUME`. `effetReception` : son de chute
  du bloc touché (`getFallSound`) et `Particle.BLOCK` × 10. Aucune traînée.
- Compatibilité : un mod d'avant le 20/12 (0.4.208, le dernier publié) face à ce plugin n'a pas d'inflexion (il ignore la fin du type 8) ; ce mod
  face à un plugin d'avant (type 8 en version 1) non plus.

| Sens | Message | Corps (octets bruts, `DataOutputStream`) | Le serveur |
|---|---|---|---|
| C → S | kind `8` | aucun | Personnage, KO, garde, étourdi, `MOBILITE` + `SAUTER` (`EtatService`), surcharge, eau, recharge, chakra pour le seuil, aucun bond en cours, **au sol** (collision 0,25 sous les pieds ; jamais le `onGround` déclaré par le client). Note **son** heure ; refus immédiat par `NON`. Marque le client « nouveau protocole » (l'ancien kind 5 lui est fermé) |
| C → S | kind `9` | `float lacet, float tangage` (visée caméra) | Charge calculée avec **ses deux heures** (60 ms au plus sous le seuil : arrondie au seuil) ; gardes relues, au sol ou vu au sol dans les 200 ms ; charge ramenée à ce que la réserve paie ; visée ramenée dans **25°** de son regard ; vitesse par la loi, **vraie arrivée** (relief compris) bornée par la distance de vue ; débit du chakra (marge : il reste toujours plus de 0,01) ; recharge ; `GO` ; protection de chute. Le son et la poussière du départ partent au décollage (`effetDepart`) |
| C → S | kind `10` | aucun | Oublie la charge |
| C → S | kind `11` | aucun | Le mod n'a pas joué un `GO` arrivé hors de sa fenêtre (plus de 3 s après la relâche, ou pendant une nouvelle charge) : bond pas encore décollé = **remboursé** (chakra rendu, recharge d'avant remise), aucune protection |
| S → C | type `7`, `1` = GO | `float vx, vy, vz, float charge, int rechargeMs, byte drapeaux (1 portée bornée par la vue, 2 charge bornée par le chakra), float porteeBorne` | Le mod joue le vol, sans poussée |
| S → C | type `7`, `0` = NON | `byte raison, int resteMs` : 1 état, 2 recharge (avec le reste), 3 chakra, 4 sol, 5 seuil, 6 eau, 7 surcharge, 8 KO, 9 aucun personnage, 10 relâche sans début, 11 garde | Rien ne part, aucune recharge |
| S → C | type `8` | `byte version (2), int chargeMs, float seuil, vitesseMin, vitessePente, elanMin, elanPente, vyMax, trainee, coutMinPct, coutMaxPct, int rechargeMinMs, int rechargeMaxMs, float porteeMax, viseeMaxDeg`, puis en version 2 (20/12) `float virageDegTick, virageMaxDeg` | 2 s après la connexion, et à l'activation du plugin pour les joueurs en ligne. Un mod de version 1 ignore la fin (pas d'inflexion) |

**En vol** (de `GO` à la première réception, 10 s au plus) : le serveur ne pose pas la vitesse, il **surveille** (toutes les
5 ticks, distance au départ au plus celle permise à `tick + 12`, plus 3 blocs ; au-delà, depuis le 22/12, le bond perd sa
protection et sa surveillance et une ligne part au journal avec `vh`, les ticks depuis le décollage et l'état au sol — **la
vitesse du joueur n'est plus touchée** : l'ancien arrêt net coupait un joueur qui avait fini son vol et repartait en course),
remet la distance de chute à zéro à chaque tick, et **annule les dégâts de chute pour tous** (priorité `LOWEST`) jusqu'à une
seconde après la réception. Métadonnée `reborn_bond` pendant le bond : ShinobiAbilities se retire, `MobilityListener`
(ni double saut, ni saut mural, ni escalade, ni onde au sol) **et la Voie du Flux** (`MobilityPathTwoModule` : ni pilotage
ni plafond de vitesse en l'air, ni gravité allégée, ni bond au double appui ; la course et l'élan restent). Le KO fait tomber
une charge ; un bond en cours garde sa protection jusqu'au sol. `/resetcd` efface aussi cette recharge ; elle survit à une
reconnexion.

**Le bond doit être pris** (critique du 09/11). Sans décollage vu par le serveur (collision sous les pieds perdue, ou 0,4 bloc
de montée) dans `10 ticks + 2 × ping` (3 s au plus), le bond tombe et il est **remboursé** : rien n'a eu lieu, pas de
protection, pas de retrait de ShinobiAbilities. **Huit ticks après le décollage**, le corps doit avoir suivi l'arc : au moins
30 % de l'avance horizontale attendue et 40 % de la montée attendue (`SautChargeLoi.decollageConforme`, marges pour les
paquets de mouvement groupés). Sinon (se laisser tomber d'une falaise à la place du bond, faire un saut vanilla, heurter un mur
dans les premiers blocs) la protection de chute tombe, **sans** remboursement. Un téléport (staff, cinématique, douane,
hôpital) ou un changement de monde finit le bond proprement (seconde de grâce), sans faux « bond arrêté ».

**Ancien saut** (kind `5`, mod d'avant le lot 5, gardé une version) : accepté seulement d'un client qui n'a jamais montré le
nouveau protocole (aucun kind 8, canal `reborn:dojutsu` non écouté : le mod 0.4.202 l'écoute toujours), au sol vu par le
serveur, sans bond ni charge en cours ; **recharge partagée** avec le saut chargé (35 s posées des deux côtés) ; vitesse du
client bornée comme avant (5,0 à l'horizontale, −0,2 à 3,0 en vertical) ; vol surveillé et chute couverte comme un bond,
**jamais** un bond existant écrasé. Le mod 0.4.202 n'essaie l'ancien saut qu'après 5 s de jeu sans réglages reçus.

**`ShinobiCombat/config.yml`** (nouveau, `saveDefaultConfig`, lu au démarrage) : `mobility.saut-charge` : `charge-ms` (1200),
`seuil` (0,1125, soit 135 ms), `vitesse-min` (1,5), `vitesse-pente` (1,65), `elan-min` (0,6), `elan-pente` (0,35), `vy-max`
(3,0), `trainee` (0,98), `cout-min` (0,3), `cout-max` (3,0, en % de la réserve), `recharge-min-s` (5), `recharge-max-s` (30),
`portee-max` (96), `visee-max` (25), `virage-deg-tick` (0,8, borné de 0 à 10 ; 20/12), `virage-max-deg` (10, borné de 0 à 90 ;
20/12 ; `0` et `0` : aucun contrôle en l'air), `tolerance-sol-ms` (200), `protection-chute-max-s` (10). Les valeurs partent au
mod : la jauge et le vol suivent le fichier. Redémarrage du serveur après une retouche. Si « peu de déplacement » doit aussi
toucher la portée : baisser `vitesse-pente` ou `portee-max`, sans toucher au code.

**Distance de vue.** La **vraie arrivée** est bornée à `min(portee-max, (distance − 1) × 16)`, avec la plus petite des
distances du serveur (`Player#getViewDistance`) et du client (`getClientViewDistance`) : 96 blocs à 7 chunks et plus, 80 à
6, 64 à 5. « Vraie arrivée » : l'arc simulé sur le relief (carte des hauteurs `MOTION_BLOCKING`, la plus haute surface
solide, feuilles et eau comprises ; chunk non chargé = sol inconnu, le vol continue donc la borne joue), puis la vitesse
horizontale réduite par dichotomie jusqu'à tenir la borne (`SautChargeLoi.bornerArrivee`). Critique du 09/11 : la portée à
plat mentait depuis un point haut (pleine charge à 29° : 92 blocs à plat, 101 avec 20 de chute, 111 avec 60 ; à 6 chunks
l'arrivée tombait vers 96 blocs, hors des chunks chargés). Le mod fait le même calcul sur sa carte des hauteurs et sa
distance de rendu effective (depuis le 20/12, rien ne l'écrit plus à l'écran). Un toit ou une branche sous l'arc
arrête le corps plus tôt, jamais plus loin. À 96 blocs on reste sous la distance de suivi des entités (meubles Nexo, 96 sur
le banc local). **Non vérifié sur le dev** :
`view-distance`, `simulation-distance`, `prevent-moving-into-unloaded-chunks`, plafond de chargement de chunks.

### 5.1 ter Marche sur les murs : `MarcheMur`, `/murtest` et canal `reborn:mur` (lot 5, C0 24/11, C1a 26/11, C1b et bond 0.4.210)

Code, dans `ShinobiAbilities/…/mobility/` : `MarcheMur` (C1b, la mobilité : permis automatique, course exigée, chakra, budget de
vitesse), `MurTest` (le moteur : canal, tenue au mur, coins, retraits, mesures, commande) et `MurRegles` (règles pures, testées :
`MurReglesTest`, 64 tests au 20/12). Réglages : `mobility.marche-mur` (§5.2).
Fiche : [`../gameplay/DEPLACEMENTS.md`](../gameplay/DEPLACEMENTS.md) §13. Mod : [`MOD_HUD.md`](./MOD_HUD.md) §1 septies.

**Déploiement** : ShinobiCore, ShinobiAbilities et `reborn-hud` 0.4.210 **ensemble** (la 0.4.209 n'a jamais été publiée). Le
nouveau ShinobiAbilities sur l'ancien ShinobiCore lève `NoSuchMethodError` à la première accroche
(`ChakraPool.consumeEntretien`). Un mod 0.4.208 ignore `ce`, `vm`, `vc`, `vb` et `br` : accroches demandées sans course (refusées), personnage chargé lâché pour vitesse. Le `config.yml` du serveur **n'est pas
remplacé** : sans le bloc `mobility.marche-mur`, les défauts du code s'appliquent, donc la capacité est ouverte aux personnages
débloqués dès le redémarrage.

**Déblocage** : emplacement `MobilityActionSlot.MARCHE_MUR`, par personnage, sans voie exigée. `/sa unlock <perso> marche_mur`
(`/sa lock` pour retirer ; permission `shinobiabilities.admin`) ou récompense d'un parcours. `/sa unlock <perso> all` la donne
désormais, mais un ancien `all` ne l'a pas ajoutée.

**Deux permis** :

| | Automatique (`MarcheMur`) | Forcé (`/murtest on`) |
|---|---|---|
| Pour qui | Personnage éligible (ci-dessous) | Staff, pour soi ; prime sur l'automatique |
| Course de chakra pour s'accrocher | Oui (`course-exigee`) | Non |
| Chakra débité | Oui | Non |
| Lâcher au coup reçu | Non (`coup-fait-tomber`, 22/12) | Non |
| Budget de vitesse | Oui | Oui |
| Ligne de fin de marche au tchat | Non | Oui (`d` = 1) |

**Permis automatique** : toutes les 5 ticks, chaque joueur qui écoute le canal est jugé (`MarcheMur.raison`), dans cet ordre :
`enabled` ; personnage actif ; `MARCHE_MUR` débloquée ; survie ou aventure ; ni hors jeu ni KO ; `MOBILITE` accordée par
`EtatService` ; pas surchargé ; modificateur `MARCHE_MUR` non refusé ; chakra non vide. Le permis n'est envoyé **qu'à un
changement** ; un joueur qui ne l'a jamais eu ne reçoit rien. Chargé (palier 1 de la sacoche) : `vc` = `vm`. Vitesses changées
par `/sa reload` : les permis automatiques et forcés sont renvoyés.

**Sans permis** : ni écouteur ni tâche de tenue, seuls la commande, le canal et la boucle des permis existent ; un message d'un
joueur sans permis est jeté à la première ligne. Les écouteurs sont posés au premier permis et retirés au dernier ; la tâche de
tenue (1 tick) et l'écouteur des voisins ne vivent que tant qu'un joueur est au mur. `MobilityListener.coreSessionActive`,
`MobilityPathTwoModule.enBond`, `Allure` (allure neutre au mur) et `NarutoRun` (débit suspendu au mur) lisent `MurTest.auMur(p)` :
un entier statique tant que personne n'est au mur.

**Commande `/murtest`** (permission `shinobiabilities.staff`, défaut op ; joueur en jeu seulement, pour soi) :

| Sous-commande | Effet |
|---|---|
| `on` / `off` | Permis forcé pour soi (refusé si le client n'écoute pas `reborn:mur`). `off` : lâcher immédiat, le filet tombe avec ; le permis automatique est rendu aussitôt si le personnage y a droit |
| `filet on\|off` | Au mur, un refus `MOVED_WRONGLY` est accepté ; jamais `CLIPPED_INTO_BLOCK`. Éteint par défaut, demande le permis forcé |
| `bilan` | Les compteurs du testeur, une phrase et un chiffre par ligne |
| `raz` | Remise à zéro (au mur : le compte du mod court depuis l'accroche, le message le dit) |

Journal `STAFF` : `MURTEST_ON`, `MURTEST_OFF`, `MURTEST_FILET_ON`, `MURTEST_FILET_OFF`, et `MUR_TROP_VITE` (tout marcheur,
plus bas). Console : « [murtest] <pseudo> lâché par le serveur : <raison> ». Permis et filet tombent à la déconnexion ; les
compteurs restent en mémoire jusqu'à `raz` ou au redémarrage (une expulsion se lit après s'être reconnecté).

**Canal `reborn:mur`** (JSON UTF-8 brut, toujours `v` = 1, champs inconnus ignorés des deux côtés ; 256 octets au plus ;
cadence plus bas) :

| Sens | Message | Effet |
|---|---|---|
| S → C | `{"v":1,"t":"permis","on":true,"vm":3.2,"vc":5.6,"ce":1,"vb":16.0,"br":20}` | Le joueur peut s'accrocher (champs de C1b). `vm`, `vc` : vitesses de marche et de course au mur, en blocs/s (le mod accepte de 0,5 à 20, sinon 3,2 et 5,6). `ce` : 1 si la course de chakra est exigée pour s'accrocher, 0 sinon. `"d":1` en plus sous le permis forcé du staff. `vb` (20/12) : vitesse du bond depuis le mur, blocs/s (le mod accepte de 4 à 40) ; `br` : sa recharge en ticks, respectée par le mod avant de renvoyer un bond. Les deux sont omis quand le bond est fermé (`bond-vitesse: 0`) : Espace quitte alors le mur |
| S → C | `{"v":1,"t":"permis","on":false,"r":"Plus de chakra."}` | Interdit, et il lâche tout de suite. `r` : raison courte, absente après `/murtest off` |
| S → C | `{"v":1,"t":"etat","e":<entityId>,"f":"N\|S\|E\|W\|-","n":13}` | L'entité marche sur un mur de face `f` (sens de la normale ; `E` : le mur est à l'ouest). `-` : elle n'y est plus. Au joueur (sa confirmation), à `getTrackedBy()`, à qui se met à le voir (1 tick après `PlayerTrackEntityEvent`) et à qui annonce le canal après coup (`PlayerRegisterChannelEvent`, connexion en pleine marche). `n` (C1a) : recopié de la demande qui a produit cet état, **dans l'exemplaire du joueur seulement** ; absent chez les voisins, au lâcher décidé par le serveur et à l'envoi aux nouveaux suiveurs |
| S → C | `{"v":1,"t":"refus","m":"…","a":"face","n":13}` | Demande refusée. `a` (C1a) : l'action refusée, `accroche`, `face` ou (20/12) `bond` ; `n` recopié. Bond refusé : le mod arrête son vol. Accroche refusée : le mod reste ou revient debout. Face refusée : le joueur **reste au mur**, sur sa face |
| C → S | `{"v":1,"a":"accroche","f":"E","n":12}` | Demande d'accroche. Déjà au mur : jugée comme en C0 (un refus fait lâcher). `n` : numéro de demande, entier croissant par session, facultatif. `"b":1` (20/12) : raccroche en plein bond, indicatif (le serveur se fie à sa propre fenêtre du bond) |
| C → S | `{"v":1,"a":"bond","f":"S","d":[x,y,z],"c":0,"n":14}` | Bond depuis le mur (20/12) : `d`, la direction unitaire (longueur de 0,5 à 1,5 acceptée à la lecture) ; tient lieu de `lache` (`c` additionné aux corrections). Jugé plus bas |
| C → S | `{"v":1,"a":"face","f":"N","n":13}` | Changement de face à un coin, **émis depuis C1a**. Redemander la face courante ou la face quittée annule un virage |
| C → S | `{"v":1,"a":"lache","c":3}` | Le joueur lâche ; `c` = corrections de position vues par le mod pendant la marche (additionné, borné à 100 000). Un `n` serait lu, le mod n'en met pas |

Ordre d'une accroche : le mod envoie `accroche` et, **depuis le 20/12, lance sa bascule sans attendre** (avant : il attendait
l'`etat`, et la course mourait contre le mur) ; le serveur vérifie, pose la pose et la gravité, **puis** envoie `etat`. Un refus,
ou aucun `etat` en 1 s, fait lâcher le mod ; une confirmation tardive est ignorée. Un plugin d'avant le 20/12 reste compatible
(il répond par `etat` avec `n`). Un `etat` que le mod n'attend plus est rendu par un `lache`
`c` = 0. À tout retrait le serveur envoie `etat` `-` au joueur et aux voisins, y compris en écho du `lache` du mod.

Ordre d'un coin (C1a) : au 1er tick de poussée contre une limite, le mod envoie `face` ; le virage part quand la poussée a
tenu 2 ticks **et** que l'`etat` portant le même `n` est arrivé. Touche relâchée, autre limite ou 1 s sans accord : le mod
renvoie `face` avec l'ancienne face et `n` + 1 ; un accord arrivé ensuite est ignoré. Côté mod, un `etat` de soi dont le
`n` n'est pas celui de la dernière demande est un accusé en retard ; un `etat` **sans** `n` est le serveur qui parle de
lui-même. Sortie par le sommet : `lache` au **début** de la sortie animée (le serveur rend pose et gravité), écho `-`
ignoré ; par le pied : `lache` à la fin, comme en C0.

**Accroche validée si** (`refus` sinon, et la raison en rouge dans la barre d'action) : permis ; survie ou aventure ;
vivant, pas KO ; ni monture, ni planeur, ni sommeil ; aucune autre pose fixée (`/ramper`, corps tenu) ; aucun autre
déplacement sur le corps (`reborn_bond`, parcours, piste, grappin, tyrolienne) ; `MOBILITE` accordée par `EtatService` (le
mode staff la refuse) ; un bloc à **face pleine** à 1,3 au plus derrière le joueur, à `y + 0,3` ou `y + 0,9`. Sous le permis
automatique, en plus (`MarcheMur.refusAccroche`) : l'éligibilité est relue ; pas de lâcher « Trop vite. » dans les 100 ticks
d'avant (sinon « Trop vite. ») ; `NarutoRun.isActive` si `course-exigee` (« Il faut courir (course de chakra). »), ce qui
couvre la Voie du Flux.

**Chakra au mur** (C1b, `MarcheMur.controler`, toutes les 5 ticks) : `réserve max × % / 100 × 0,25 s`, par
`ChakraPool.consumeEntretien` (§4 ter : sans effet sur la satiété). Allure d'après le déplacement réel en 3D : immobile sous
0,6 bloc/s ; course avec la touche de sprint ou au-delà du milieu entre `vm` et `vc` ; marche sinon. Une fenêtre au tarif de la
course est payée **d'avance** à chaque accroche. La réserve n'est **jamais débitée jusqu'à zéro** (`MurRegles.peutDebiter` : il
reste plus de 0,01), car `KoManager` met KO toute réserve vide. Si elle ne paie plus : lâcher « Plus de chakra. », course arrêtée,
permis retiré jusqu'à 1 % de la réserve (`REPRISE_CHAKRA_POURCENT`), et assez pour payer la fenêtre la plus chère. `MarcheEau`
suit la même règle (débit et reprise à 1 %) ; `NarutoRun` s'arrête avant de vider la réserve.

**Budget de vitesse** (C1b, deux permis) : toutes les 5 ticks, la distance réelle en 3D est comparée à `vitesse × durée ×
tolerance-vitesse`, plus un trajet en cours : bascule d'accroche 1,5 (40 premiers ticks), coin sortant 1,70 ou rentrant 0,85
(fenêtre de virage). Vitesse : `vitesse-course`, ou `vitesse-marche` pour un personnage chargé. Durée : le temps réel écoulé, de
0,25 à 2 s (un serveur qui rame ne pénalise pas). En course, hors coin : 1,82 bloc par fenêtre. **Trois dépassements de suite** :
lâcher « Trop vite. », accroche refusée 5 s, une ligne `MUR_TROP_VITE` au journal `STAFF` (distance, durée, budget) et une à la
console ; une fenêtre dans le budget remet la suite à zéro.

**Bond depuis le mur** (20/12, `MurTest.bondir`, `MarcheMur.payerBond`). Le mod est déjà parti : le serveur **lâche le joueur
dans tous les cas** (pose et gravité rendues, `-` aux voisins), puis juge le bond, dans cet ordre : état valide (`refusEtat`) ;
au mur depuis `BOND_TICKS_MUR` = 2 ticks ; direction unitaire à 1 % près avec au moins `BOND_AIR_MIN` = 0,2 vers l'air
(`MurRegles.bondValide`, « Pas dans le mur. ») ; bond ouvert (« Le bond n'est pas ouvert. ») ; recharge `bond-recharge-ticks`
passée, avec 2 ticks de marge pour la gigue du réseau (« Pas encore. ») ; `bond-chakra-pourcent` de la réserve payé, jamais
jusqu'à zéro (le permis forcé du staff ne paie pas). Refus : `refus` avec `a` = `bond` et `n`, le mod arrête son vol. Un bond
arrivé **après un lâcher du serveur** (le joueur n'est plus au mur) reçoit aussi ce refus, avec la raison du lâcher, et tient
lieu du `lache` attendu. Accepté : **fenêtre du bond** de `BOND_FENETRE` = 40 ticks (métadonnée `reborn_mur_bond`, fermée dès
que le joueur touche le sol, au plus tôt 4 ticks après, ou au changement de monde). Pendant la fenêtre, `MurTest.auMur` est
vrai : `MobilityListener` (double saut, saut mural, escalade, onde), `MobilityPathTwoModule`, `Allure` et `NarutoRun` se
retirent comme au mur. Ce n'est pas `reborn_bond` (le saut chargé), que l'accroche refuse toujours.

**Raccroche dans la fenêtre** : une `accroche` y est acceptée **sans course exigée** (`MarcheMur.refusAccroche`), si la distance
au départ du bond reste sous `MurRegles.porteeBond(vb, ticks, tolerance-vitesse, 2)` = `(vb / 20 × ticks + chute) × tolérance
+ 2`, la chute suivant la gravité du mod (0,08 par tick, frottement 0,98) ; `ticks` = `MurRegles.ticksBond` : le plus grand
entre les ticks serveur et le temps réel écoulés depuis le bond, plus `BOND_LATENCE` = 10 ticks, plafonné à 40 (une baisse de
TPS ou un à-coup réseau ne réduisent pas la portée). Sinon « Trop loin du départ du bond. ». La portée de la paroi derrière le
joueur est augmentée d'un tick de vol (`vb / 20`), et le budget de vitesse de deux ticks de vol pendant la bascule qui suit
(`MurRegles.longueurBond`). Exemple : `porteeBond(16, 10, 1.3, 2)` ≈ 17,68 blocs.

**Coup reçu** (C1b) : un `EntityDamageByEntityEvent` non annulé, d'une autre entité ou d'un projectile qu'elle a lancé, fait lâcher
si `coup-fait-tomber` (faux par défaut depuis le 22/12, l'ancienne clé `lache-au-coup` n'est plus lue). Jamais sous le permis
forcé. **Combat au mur** (22/12) : la métadonnée `reborn_mur` porte la **lettre de la face** ; `CombatListener.applyKnockback`
(ShinobiCombat) y annule les petits reculs et projette le coup final le long de la normale. L'étourdi fait lâcher (il refuse
`MOBILITE`) ; la garde non (`MurTest.refusEtat` et `MarcheMur.raison` l'exceptent).

**Mur à mur et petit saut** (22/12). Le permis porte `bc` (ticks entre une raccroche `b` = 1 acceptée et le bond suivant,
`bond-enchaine-ticks`, 3) et `sa` = 1 (gestes ouverts : sans lui, le mod garde Espace = bond immédiat). C → S
`{"v":1,"a":"saut","n":15}` : pendant `SAUT_TICKS` = 18 ticks, la paroi est cherchée `SAUT_ECART` = 1,5 bloc plus loin
(`MurRegles.murEnSaut`) et le budget de vitesse gagne `SAUT_CHEMIN` = 1,6. Aucune réponse. Le bond réglé reste un `bond`
ordinaire : même contrôle de direction, de recharge, de chakra et de portée.

**Changement de face jugé** (`MurRegles.jugerFace`, dans cet ordre) :
1. Face demandée = face courante : simple accusé (`etat` avec `n` au joueur seul), rien n'est compté.
2. Joueur pas au mur : refus « Tu n'es pas au mur. ». État qui refuse le mur (KO, monture, mobilité…) : refus avec sa
   raison, sans lâcher (la tenue du tick suivant lâche, avec sa raison).
3. Face non voisine (l'opposée) : refus « Cette face n'est pas voisine. ».
4. **Coin sortant** (`coinSortant`) : le mur de la face courante A s'arrête à 1,5 au plus devant `P` dans le sens de
   marche `d` (`areteSortante` : première colonne à face A pleine derrière `P`, portée 1,5, puis colonne par colonne le
   long de `d` tant que la face A est pleine ; arête = bord du dernier bloc plein, le bloc d'angle). La face B de ce bloc
   doit être pleine vue depuis l'arrivée prédite `arête + 0,9 d − 0,3 nA` (même hauteur que l'arête). Arc : quart de
   cercle de rayon 1,2 centré en `arête − 0,3 nA − 0,3 d`. Un coin à la fois sortant et rentrant est classé sortant.
5. **Coin rentrant** : la règle de C0, le mur de la face demandée est déjà derrière le joueur, à 1,5 au plus (à hauteur
   du torse aussi pendant les 40 ticks de bascule).
6. Sinon : refus « Pas de mur plein derrière cet angle. ».

Hauteurs lues : le cube (`P.y + 0,3`), puis le torse (`P.y + 0,9`) s'il est sur un autre rang de blocs. Un refus de face
**ne fait plus tomber** : `refus` avec `a` = `face` et `n`, aucun appel au lâcher. Une annulation après un accord déjà
parti (retour à la face quittée) est un changement comme un autre : jugée (en pratique un coin rentrant), comptée et
diffusée aux voisins.

**Au mur** : `setPose(SWIMMING, true)`, modificateur transitoire `GRAVITY` −1 (`shinobiabilities:mur_gravite`),
`setFallDistance(0)`, `resetFlyingTicks()`, vol coupé, à chaque tick ; métadonnée `reborn_mur`. Toutes les 5 ticks : face
pleine à 1,5 derrière le joueur à `y + 0,3` (pendant les 40 premiers ticks, `y + 0,9` vaut aussi : la bascule du mod n'est
vue qu'un aller-retour plus tard), `MOBILITE`, corps libre ; sinon le serveur lâche. **Fenêtre de virage** (C1a, classe
`Tenue`) : pendant 30 ticks après un changement de face accepté, ce contrôle accepte le mur de l'ancienne face ou celui de
la nouvelle (cube ou torse, portée 1,5), ou le bloc d'angle s'il est à 1,5 au plus de `P` (à l'horizontale) et garde une de
ces deux faces pleine. Ensuite, la nouvelle face seule. Une accroche redemandée referme la fenêtre. **Retraits** :
déconnexion, mort, KO (à `KoEnterEvent`, avant la pose du KO), monde, téléportation (sauf cause `UNKNOWN`, celle des
replacements internes), personnage, mode de jeu, état, `/murtest off`, arrêt du plugin ; depuis C1b, permis automatique
retiré, coup reçu, chakra vide et budget de vitesse. La raison s'affiche en rouge dans la barre d'action pour un contrôle
qui échoue au mur, un état qui refuse la mobilité ou un permis retiré au mur ; la course de chakra que la même cause arrête
est alors coupée sans son propre message.

**Cadence** (C1a) : 20 messages par seconde glissante et par joueur, comptés sur les seules demandes qui peuvent créer un
état, une accroche ou une face nouvelle (`MurRegles.soumisACadence`). Un `lache` et une annulation (retour à la face
courante ou à la face quittée, `Tenue.faceAvant()`) passent toujours : les jeter laisserait serveur et mod en désaccord.
Une face nouvelle hors budget reçoit `refus` « Trop de demandes. » avec `a` = `face` et `n` (le mod reste au bord au lieu
d'attendre une seconde), sans être comptée dans le bilan ; une accroche hors budget est jetée sans réponse.

**Bilan** (lecture des essais) : essai 1 = « Expulsions », « Paquets de déplacement refusés au mur » et « Corrections de
position vues par le mod » à 0 ; essai 2 = « Corrections par minute de mur » ; essai 5 = `raz`, 30 clics sur une zone, lire
« Coups au corps à corps comptés » et « part sur 30 clics » (27 = 90 %), avec « Clics reçus hors du mur » à 0 ; essai 6 =
« Projectiles qui ont touché » et « Dégâts subis ». C1a : « Changements de face acceptés », « Changements de face refusés »
et « Dernier refus de face » (seulement après un refus). C1b : « Fenêtres au-delà du budget de vitesse », « Lâchers pour
vitesse » et « Lâchers pour coup reçu » ; chez un joueur honnête, les deux premiers doivent rester bas et à 0. 20/12 :
« Bonds depuis le mur acceptés » et « Bonds depuis le mur refusés ». Un paquet
refusé compte une fois même avec deux raisons (Paper tire `CLIPPED_INTO_BLOCK` après un `MOVED_WRONGLY` refusé, même tick,
même position). Les corrections n'arrivent qu'au lâcher : le bilan lu au mur le dit (« marche en cours non comptée »).
« Pose de nage reposée » et « Ticks avec le vol autorisé » doivent rester à 0.

**Limites** : le marcheur doit être hors `/modestaff`, en survie ou aventure ; murs de blocs à face pleine seulement (ni
dalle, ni barrière, ni meuble sans collision) ; arrêt du plugin sans arrêt du serveur : le mod n'est pas prévenu ; les coups
comptés sont les clics d'attaque acceptés par le serveur (`PrePlayerAttackEntityEvent`), pas les dégâts ; le combo de
ShinobiCombat étourdit au 4e coup, ce qui fait lâcher le mur (essai 5 : frapper avec un objet neutre en main). C1a : les
voisins reçoivent la nouvelle face dès l'accord, avant que le marcheur bouge (un virage annulé leur montre un aller-retour
du corps) ; avec beaucoup de latence, des coins enchaînés peuvent être jugés depuis une position en retard et refusés (le
joueur reste au bord) ; au sommet, le serveur rend la gravité pendant que le mod finit sa sortie sur 6 ticks : des paquets
refusés pour écart de position sont à surveiller dans le bilan ; plafonds absents. C1b : des PV retirés sans dégât d'entité
(`setHealth`) ne font pas lâcher ; avec `course-exigee: false`, le verrou de la course après un coup (30 s, 5 s avec un style pris) n'empêche plus de se
raccrocher ; un client modifié qui se raccroche toutes les 4 ticks échappe à la mesure de vitesse, mais paie son chakra.

**Vérifié** : C0 et C1a en jeu sur le dev (24/11 et 27/11). C1b et bond : tests unitaires et lecture du code côté plugin,
serveur **simulé** côté mod (banc `REBORN_MUR_SPIKE=1`, 207 contrôles OK le 20/12, deux passes). **Jamais essayé** sur un vrai
serveur, avec le vrai mod, ni à deux comptes : `ticksBond`, `BOND_LATENCE` et le refus d'un bond après un lâcher ne sont
couverts que par les tests et le serveur simulé.

### 5.2 `ShinobiAbilities/config.yml` — sections

| Section | Contient |
|---|---|
| `jutsu` | apprentissage requis, `kenjutsu-exige-arme` (vrai : une arme à l'étui, dégainée ou en main), dépassement, coûts par stats, maîtrise, lancer rapide, incantation |
| `mobility` | jetons aériens, ressenti, Naruto run, **`allure`** (marche, trot, sprint, coût d'endurance du sprint, relance ; 14/10), **`marche-eau`** (`enabled`, `chakra-par-seconde.immobile` 0.3 / `marche` 0.5 / `trot` 0.8 / `sprint` 1.5 ; 15/10), **`marche-mur`** (C1b, tableau ci-dessous), contrôle aérien, double saut, saut mural, onde au sol, dash, escalade, pistes, entraînement |
| `techniques` | répétitions des pompes, `concentration` (épreuve d'équilibre) |
| `fuinjutsu` | sceaux |
| `parchemins` | catégories, exclusions, `slots-s`, `slots-par-technique`, `seance-heures`, `perte-rare`, `maitre` |

**`mobility.marche-mur`** (marche sur les murs, §5.1 ter ; défauts identiques dans le code, `MurRegles.Reglages.DEFAUT`, un test le
vérifie) :

| Clé | Défaut | Rôle et bornes |
|---|---|---|
| `enabled` | `true` | Permis automatique ouvert aux personnages débloqués |
| `course-exigee` | `true` | Course de chakra active pour s'accrocher (`ce`) |
| `vitesse-marche` | `3.2` | Blocs par seconde (`vm`), de 0,5 à 20 |
| `vitesse-course` | `5.6` | Blocs par seconde (`vc`), de 0,5 à 20, jamais sous la marche |
| `chakra-pourcent-par-seconde.immobile` | `0.03` | % de la réserve par seconde, 0 ou plus |
| `chakra-pourcent-par-seconde.marche` | `0.1` | Idem |
| `chakra-pourcent-par-seconde.course` | `0.2` | Idem ; sert aussi à la fenêtre payée à l'accroche |
| `coup-fait-tomber` | `false` | `true` : tout coup reçu fait lâcher (22/12, remplace `lache-au-coup`) |
| `tolerance-vitesse` | `1.3` | Facteur du budget de vitesse, 1 ou plus ; sert aussi à la portée de la raccroche |
| `bond-vitesse` | `16.0` | Vitesse du bond depuis le mur, blocs par seconde (`vb`) ; `0` ferme le bond, sinon de 4 à 40 (20/12) |
| `bond-chakra-pourcent` | `0.3` | % de la réserve payé par bond, 0 ou plus (20/12) |
| `bond-recharge-ticks` | `20` | Ticks entre deux bonds (`br`), 0 ou plus (20/12) |
| `bond-enchaine-ticks` | `3` | Ticks entre une raccroche et le bond suivant (`bc`), au plus la recharge (22/12) |

Le `config.yml` déjà présent sur le serveur n'est pas remplacé au déploiement : un bloc absent prend ces défauts. Pour régler, ajouter
le bloc sous `mobility:`, puis `/sa reload` (pris en compte en 5 ticks, permis renvoyés).

### 5.3 Autres

- **ShinobiLearning** : `academy`, `squad`, `storage`.
- **ShinobiSense** : `sense`, `genjutsu`, `dojutsu` (dont `byakugan`). Le Byakugan se règle désormais dans `ShinobiCore/config.yml`, `dojutsu.byakugan` (§4 duodecies.4) ; la section `dojutsu.byakugan` de ShinobiSense ne sert plus aux clans repris.
- **ShinobiTail** : `triggers`, `rage`, `corruption`, `control-window`, `inner-world`, `fake-body`,
  `final-stage`, `aura`, `union`, `stage-power`, `messages`.
- **ShinobiCreatures** : `ia`, `apparition`, `sols`, `sols-souterrains`, `staff`, et une espèce par fichier dans `creatures/` — tout est au
  [`CREATURES.md`](./CREATURES.md) §3.
- **ShinobiRadio** : `escouade` (`taille-max` 8, `distance` 3, `invitation-secondes` 10, `dissolution-jours` 30,
  `nom-max` 24), `oreillette` (`ids` [oreillette], `emplacement` BOUCLE, `id-nexo` oreillette), `voix`
  (`chuchote-blocs` 4 — chuchoté autour de qui parle **à la radio** ; `a-terre-blocs` 0 — 31/10, rayon du chuchoté
  forcé **à terre** sur la voix de proximité, 0 = plus petite portée de Plasmo, §4 quater.1 ; `activation-poids` 20,
  `ligne-poids` 20, `volume-defaut` 1,0, `hache-trames-perdues` 0,35, `porte-hache` vrai), `staff`
  (`ecoute-minutes-defaut` 10, `ecoute-minutes-max` 60, `coupure-minutes-defaut` 30), `journal` (`emissions` vrai,
  `emission-min-secondes` 1).

### 5.4 RebornGuardian — `config.yml`, jeton de jeu, mode fermé (25/10, version 0.2.0)

Guardian vérifie le **jeton de jeu** que le mod `reborn-integrity` envoie sur `reborn:auth` au JOIN. Sans
attestation valide dans les 8 s, le joueur est expulsé. Conception :
[`gameplay/CANDIDATURE_ET_DOUANE.md`](../gameplay/CANDIDATURE_ET_DOUANE.md) §3.3 et §3.12.

**Clés de `plugins/RebornGuardian/config.yml`.** Le fichier est créé au premier démarrage. Un ancien fichier est
complété des clés manquantes, sans toucher aux valeurs déjà posées. Un fichier **illisible** (YAML invalide, par
exemple un « : » non quoté) n'est jamais réécrit ni remplacé par les valeurs par défaut : mode fermé, bannière ERROR
« config.yml ILLISIBLE » avec la ligne et la colonne (jamais l'extrait du fichier). Clés `true` / `false` : une
valeur présente mais qui n'est pas un booléen (`'false'` entre guillemets, faute de frappe) est signalée en ERROR au
démarrage et remplacée par la plus prudente : `false` pour `accept-tokens-without-aud` et `accept-douane-tokens`,
`true` pour `closed-mode`.

| Clé | Défaut | Rôle |
|---|---|---|
| `play-token-secret` | `''` | Secret HMAC, même valeur que `REBORN_PLAY_TOKEN_SECRET` de l'API, 32 caractères minimum. Pour les hébergeurs sans variable d'environnement. Si la variable `REBORN_PLAY_TOKEN_SECRET` est posée sur le serveur, elle passe avant, même invalide : pas de repli silencieux sur la config |
| `server-id` | `''` | Identifiant de ce serveur (`prod`, `dev`, `build`…), comparé à la claim `aud`. Même valeur que côté API, casse comprise. Vide : `aud` n'est pas contrôlée, la douane est refusée, avertissement au démarrage |
| `accept-tokens-without-aud` | `true` | Transition : accepte un jeton `play` sans `aud`. Ne joue que si `server-id` est renseigné |
| `accept-douane-tokens` | `false` | Accepte la portée `douane`. À activer **seulement** quand ShinobiCore (lot D) aiguille les candidats vers le hall sur ce serveur : sinon un candidat arriverait en jeu normal |
| `closed-mode` | `true` | Sans secret valide, refuse tout joueur qui n'est ni op ni staff. `false` : le plugin se désactive et **plus rien n'est vérifié** |
| `closed-mode-staff-permissions` | `reborn.staff.helper`, `.modo`, `.admin`, `.owner` | Ce qui désigne le staff pendant le mode fermé, en plus des op |

**Mode fermé** (secret absent ou de moins de 32 caractères, ou `config.yml` illisible) : bannière ERROR au
démarrage, rappel ERROR toutes les 10 min, chaque refus au journal. Le joueur refusé lit « le serveur est fermé pour
le moment ». Le staff entre, sans vérification de jeton, et reçoit un message rouge qui dit quoi corriger. Aucune
marque `reborn.scope` n'est posée. Avec un `config.yml` illisible, le mode fermé s'impose (`closed-mode` ne peut pas
être lu) et le staff est reconnu par les permissions par défaut du jar. Pour en sortir : poser le secret, ou corriger
le fichier, puis redémarrer le serveur. Si la variable `REBORN_PLAY_TOKEN_SECRET` du serveur est posée mais trop
courte, c'est elle qu'il faut corriger ou retirer : elle passe avant `config.yml` (la bannière le dit).

**Jeton** (`apps/api/src/play/play.service.ts`) : `base64url(JSON).base64url(HMAC-SHA256(clé, partie 1))`. Clé :
le secret brut pour `play` (ou sans `scope`) ; pour `douane`, la clé dérivée `HMAC-SHA256(secret, "reborn-douane-v1")`.
La clé qui signe fixe la portée : un payload `douane` signé avec le secret brut, ou l'inverse, est refusé (signature
invalide). Un Guardian 0.1.0, qui ignore `scope`, refuse donc tout jeton douane au lieu de l'admettre en jeu normal.

| Claim | Valeurs | Si absente |
|---|---|---|
| `sub`, `mcUuid`, `mcUsername`, `iat`, `exp` | Inchangées ; `exp` = `iat` + 300 s | Sans `exp` : refusé |
| `scope` | `play` : whitelisté ou staff. `douane` : compte `PLAYER`, écrit accepté, réservation dans sa fenêtre d'entrée (H − 15 min à H + `DOUANE_RETARD_MAX_MIN`, 30 min par défaut), `REBORN_DOUANE_ENABLED` actif | Vaut `play` (jetons d'avant le 25/10). Toute autre valeur est refusée |
| `aud` | Identifiant du serveur visé | En `play` : accepté seulement si `accept-tokens-without-aud` (ou `server-id` vide). En `douane` : toujours refusé |

**Contrôles, dans l'ordre** : signature (comparaison en temps constant, clé accordée à la portée) → expiration → UUID du jeton = UUID du joueur
→ portée connue → douane acceptée par ce serveur et `server-id` renseigné → `aud` = `server-id`. Une seule
attestation par connexion : une seconde est ignorée et la portée ne change plus. Le kick, l'annulation du kick
différé et la marque passent par le fil principal.

**Marque `reborn.scope`** (contrat pour ShinobiCore, lot D)
- Métadonnée Bukkit transitoire, valeur `play` ou `douane`, posée **après** une attestation valide, effacée au JOIN
  (priorité LOWEST) et au QUIT : les métadonnées de joueur survivent sinon à la déconnexion.
- Lecture : `player.getMetadata("reborn.scope")`, en ne gardant que la valeur dont `getOwningPlugin()` est
  l'**instance chargée et active** de RebornGuardian (`getPluginManager().getPlugin("RebornGuardian")`, comparée par
  identité, pas par nom). Guardian absent ou désactivé : aucune marque ne compte.
- Absente = aucune preuve (attestation pas encore reçue, jusqu'à 8 s après le JOIN, ou mode fermé). Jamais
  l'équivalent de `play`.
- Pas une permission : un op ou le joker `*` de LuckPerms l'auraient.

**Côté API** (`.env` en local ; en prod, `.env.prod` lu à travers `infra/docker-compose.prod.yml`, où ces
variables sont câblées : une variable absente de ce fichier n'atteint pas le conteneur)

| Variable | Défaut | Rôle |
|---|---|---|
| `REBORN_SERVER_ID` | vide | `aud` des jetons quand le launcher ne précise rien. Vide : pas de `aud` (ancien comportement). C'est aussi le serveur dont le launcher affiche l'état (en ligne, joueurs), si son adresse est dans `REBORN_SERVER_ADDRESSES` ; sinon `REBORN_SERVER_HOST` |
| `REBORN_SERVER_IDS` | vide | Serveurs qu'un launcher peut demander, séparés par des virgules : `POST /v1/play/session` avec le corps `{ "serveur": "dev" }`. Serveur inconnu : 400. Les launchers actuels n'envoient pas de corps |
| `REBORN_DOUANE_ENABLED` | `false` | Émet la portée `douane`. Vaut pour **tous** les serveurs : une seule API les sert |
| `DOUANE_RETARD_MAX_MIN` | 30 | Retard maximal après l'heure de convocation H, en minutes, de 5 à 120 (hors bornes : 30). Une seule règle (`douane/douane.regles.ts`) pour le bouton du launcher, le passage en « manquée » et le jeton. L'entrée ouvre toujours à H − 15 min (fixe). Les anciens noms `REBORN_DOUANE_RETARD_MAX_MIN` et `REBORN_DOUANE_AVANCE_MIN` ne sont plus lus |

La réponse de `POST /v1/play/session` porte aussi `scope` et `aud`, pour le launcher ; le jeton fait foi.

**Transition, dans l'ordre**
1. Publier Guardian 0.2.0 sur chaque serveur, avec le secret (variable ou `play-token-secret`) et `server-id`. Au
   démarrage, lire « Secret play-token chargé » et la ligne `server-id`. Sans secret : mode fermé, bannière ERROR.
2. Poser `REBORN_SERVER_ID` sur l'API **seulement si un seul serveur reçoit des joueurs**, ou une fois que le
   launcher envoie `serveur` (lot F2) avec `REBORN_SERVER_IDS`. Sinon, un jeton émis pour la prod serait refusé par
   le dev, et inversement.
3. Quand tous les jetons portent `aud` : passer `accept-tokens-without-aud: false` sur chaque serveur.
4. Douane : `accept-douane-tokens: true` sur un serveur seulement quand ShinobiCore (lot D) y est publié et mis en
   service (§4 decies.3, « Mise en service » : secret du jeu des deux côtés, `reborn.server-id`, `douane.voix.*`,
   ligne « routes du jeu : prêtes » au démarrage), puis `REBORN_DOUANE_ENABLED=true` sur l'API. Avant d'activer le drapeau, relever « Reborn Guardian 0.2.0 démarre » sur
   chaque serveur, build compris : un Guardian 0.1.0 oublié refuse les candidats (signature invalide), il ne les
   laisse plus entrer en jeu normal. Tester d'abord sur le dev exige le lot F2 (jetons « douane » pour le dev).

---

## 6. Fichiers de données (dossier du plugin sur le serveur)

| Fichier | Plugin | Contenu |
|---|---|---|
| `characters/` | Core | Un YAML par joueur : ses personnages (stats, niveau, XP, apparence, techniques, blessures) |
| `rpbags/` | Core | Sacoches RP (barre exclue : sac, sac porté, cosmétiques, étui `ARME`, `ARMURE`). Objet illisible au chargement : une copie unique `<id>.yml.a-corriger` est faite avant toute écriture |
| `placements.yml` | Core | Placements par défaut des objets portés (29/12), par modèle, ou `<modèle>@tete` quand il est porté sur la tête : `modele`, `ancre`, `position`, `rotation`, `taille`, `par`, `le`. Réécrit à chaque réglage ; retouche à la main puis `/placements recharger` |
| `logs/inventaire-AAAA-MM-JJ.log` | Core | (Catégorie `INVENTAIRE` du journal universel, format commun depuis le 14/10 ; les objets obtenus vont dans `logs/objet-…`.) Journal des objets, un fichier par jour : `RAMASSE`, `LACHE`, `DONNE`, `DETRUIT`, `RANGE` (case cachée), `ARME_ETUI`, `DISPARU` (Rare et plus) — heure, `#N° pseudo (nom RP)`, quantité, objet, rareté, lieu ; Rare et plus + uniques aussi au Poste de garde (type `objet`) |
| `creator-assets/` | Core | Catalogue du créateur de personnage |
| `emotes/` (+ `emotes.yml`) | Core | Fichiers EmoteCraft distribués + catalogue |
| `ko-state.yml`, `ko-reglages.yml` | Core | États KO en cours, réglages de l'Infirmerie |
| `ata-state.yml` | Core | ATA en cours |
| `etats.yml` | Core | Matrice des états et types de modificateurs des états (§4 nonies) — complétée depuis le jar à chaque démarrage, jamais écrasée |
| `prison.yml` | Core | Peines de prison par personnage (17/10) : `fin` (epoch, temps réel), `zone`, `motif`, `par` |
| `volonte.yml` | Core | Volonté (QTE de relève) par personnage : `releves`, `second-souffle` — survivent au redémarrage depuis le 17/10 |
| `training-zones.yml` | Core | Zones d'entraînement et de repos |
| `hospitals.yml`, `hospital-beds.yml` | Core | Points de réveil par village, lits |
| `factions/factions.yml`, `factions/membres.yml` | Core | Factions (seuils, taxe, charges, annonces, journal court) et sections (grades, places, tenue, caisse et mouvements) ; registre des personnages (nom, grade du village, village, faction, section, grade de section). Journal complet : `logs/faction-…` (catégorie `FACTION`) |
| `communication/points.yml`, `communication/missives.yml` | Core | Cloches (village, coordonnées ou entité du meuble, rayon, dernière annonce, cloche tue) et volières (nom, type, village) ; chaque copie de missive (auteur, signée, destinataires, texte à balises `<g>` `<i>`, départ, arrivée, état `VOL` / `ATTENTE` / `PRISE` / `BRULEE`, cachet, preneur). L'objet missive ne porte que son identifiant (`reborn:missive`). Journal : catégories `FACTION` (action `CLOCHE`), `MISSIVE`, `STAFF` |
| `player-ids.yml` | Core | **Player ID** : `next` (prochain N°) + `index` `'00042'` → `n`, `character` (UUID perso), `owner` (UUID compte), `name`, `deleted`. Un N° n'est **jamais réutilisé** (supprimé = `deleted: true`). Écriture atomique (`.tmp` + renommage), compteur écrit avant d'attribuer. Chaque personnage porte aussi `playerId: 42` dans `characters/<compte>.yml`. Migration idempotente au démarrage (ordre : UUID du compte puis UUID du perso) |
| `logs/<categorie>-AAAA-MM-JJ.log` | Core | **Journal universel** (14/10) : un fichier par catégorie (`joueur`, `inventaire`, `objet`, `combat`, `ko`, `duel`, `economie`, `interaction`, `bibliotheque`, `staff`, `commande`, `chat`, `systeme`) et par jour, une ligne par entrée : `AAAA-MM-JJ HH:mm:ss \| CAT \| ACTION \| #00042 Pseudo (Nom RP) [Grade] \| cible \| détail \| monde x y z` (`—` = vide). Rétention `journal.retention-jours`. Remplace `aggression-log.txt` (→ `combat`), `kill-log.txt` et `ko-log.txt` (→ `ko`), `duel-log.txt` (→ `duel`) ; les anciens fichiers restent sur le disque, plus alimentés |
| `gels.yml` | Core | Gels staff persistants, par compte : `par`, `motif`, `le`, `nom` |
| `douane-envois.yml` | Core | Décisions de la douane en attente d'envoi à l'API (§4 decies.3), reprises au démarrage. Contient les **notes privées de l'examinateur** : à ne jamais partager |
| `boutiques.yml` | Core | Boutiques-lieux (15/10) : `nom`, `genre` (tailleur / bazar), `village`, `entreprise`, `ouverte`, `camera.distance` / `camera.hauteur`, `cree-le`, `cree-par`, `comptoirs` (`type` bloc / entite, `monde`, `x`, `y`, `z`, `entite`? UUID du PNJ, `libelle`, `categories`, `articles`), `estrades` (`monde`, `x`, `y`, `z`, `yaw`), `prix` (id → ryo), `exclus` |
| `boutique-catalogue.yml` | Core | Catalogue des boutiques (copié du jar au premier démarrage, relu par `/boutique recharger`) : `articles.<id>` → `nom`, `categorie`, `genre` (tenue / objet), `nexo`, `emplacement`, `prix`, `conditions` |
| `entreprises.yml` | Core | Entreprises (14/10) : `nom`, `type`, `responsable` (UUID perso), `cree-le`, `cree-par`, `membres` (`perso`, `compte`, `nom`, `numero`, `role`), `postes` (`monde`, `x`, `y`, `z`, `libelle`) |
| `satiete.yml` | Core | Satiété par personnage (UUID → %) |
| `banque/comptes.yml` | Core | **Comptes** (15/10), par UUID de personnage : `owner`, `nom`, `numero`, `village`, `solde`, `palier`, `coffre` (objets base64), `gel.*`, `mort-le`, `regle`, `migre`, `bourse` (dernier montant connu), `virements.*`, `presence.*`, `solde-semaine.*`, `historique` (10) |
| `banque/banque.yml` | Core | `tresors.<village>`, `saisies.<village>` (objets), `guichets` (id, type bloc / entité, monde, x, y, z, entité, village, libellé, entreprise), `testaments.<perso>` (texte, héritiers `perso\|compte\|nom\|part`, statut DEPOSE / VALIDE, le, par, validé par), `operations.<n>` (500 dernières), `prochaine-operation`, `semaine-payee` |
| `modificateurs.yml` | Core | Modificateurs actifs par personnage : `type`, `n` (intensité), `duree`, `reste` (gelé), `fin` (continu, epoch), `source` ; les types `PERDU` ne sont pas écrits |
| `notes-staff.yml` | Core | Notes staff par N° : `id`, `le`, `auteur`, `auteur-uuid`, `auteur-pid`, `auteur-grade`, `etiquette`, `texte` |
| `tenues-forcees.yml` | Core | Tenues imposées, par personnage : id, staff, date, pièce d'origine (sérialisée) |
| `sauvegardes/perso/<date>-<N°>-<reset\|suppr>/` | Core | Copie de `characters/<compte>.yml` et de la sacoche avant une remise à zéro ou une suppression (Poste de garde › Personnages) |
| `emplacements.yml` | Core | Emplacements de personnage débloqués (+) ou retirés (−) par le staff, par compte : `<uuid du compte>: <bonus>` ; s'ajoute à la base 2 / premium 4 / staff 7 (15/10) |
| `logs/ko-AAAA-MM-JJ.log` (catégorie KO, via `ko/KoJournal`) | Core | Transitions du KO (douleur, agonie, inconscient, réveil, hôpital), portages, prises à la gorge, fouilles, exécutions (début, interruption, coup), commandes staff `/execution forcer\|douleur\|annuler` — `#00042 Nom RP (pseudo)` ; aussi au journal du Poste de garde (`ko`) |
| `executions.yml` | Core | Catalogue des exécutions (créé avec 3 exemples au premier démarrage) |
| `executions-joueurs.yml` | Core | Exécutions possédées, par compte |
| `respec-tokens.yml` | Core | Jetons de réinitialisation des stats (par compte) |
| `staff-journal.yml`, `sanctions.yml`, `staff-ips.yml` | Core | Journal, sanctions, IP du staff |
| `medic-armoirs.yml` | Core | Armoires à médicaments |
| `meteo-zones.json`, `lumieres.json` | Core | Météo posée depuis le panel (globale, mondes, zones) ; lumières posées. Relus au démarrage seulement ; un fichier abîmé est copié sous `<fichier>.corrompu-<date>` ([`LUMIERES_POSEES.md`](./LUMIERES_POSEES.md)) |
| `places.yml`, `cinematics.yml`, `dummies.yml` | Core | Lieux de la carte, cinématiques, mannequins |
| `abilities.yml` | Abilities | Catalogue des techniques (données Naruto) |
| `bibliotheques.yml` | Abilities | Bibliothèques à tirage et tirage en cours |
| `parchemins-s.yml` | Abilities | Slots du rang S (`rouleau:<uuid>`, `perso:<uuid>`) |
| `parchemins-progression.yml` | Abilities | Séances faites, dates d'apprentissage, demandes S en attente |
| `shelves.yml`, `bindings.yml` | Abilities | Étagères d'apprentissage, liaisons de touches |
| `mobility-paths.yml`, `mobility-unlocks.yml`, `parkours.yml`, `trails.yml` | Abilities | Voies et déblocages de mobilité, parcours, pistes |
| `beasts.yml` | Tail | Démons à queues |
| `creatures/<id>.yml` | Creatures | Une espèce par fichier, écrit à la main, jamais réécrit par le plugin |
| `regles.json`, `regles.bonne.json` | Creatures | Réglages du panel (pause, plafonds, mondes, zones interdites, apparitions) et leur dernière bonne copie. Un fichier abîmé est gardé sous `regles.abime-<date>.json` |
| `escouades.yml` | Radio | `prochain-numero` (oreillettes, jamais réutilisé) ; `escouades.<uuid>` : `nom`, `createur` (perso), `cree-le`, `derniere-connexion`, `oreillettes-exclues`, `membres.<perso>` : `compte`, `nom`, `ajoute-par`, `depuis`, `oreillette` (n°), `prise`. Écriture atomique, toutes les ~20 s et à l'arrêt |

---

## 7. Annexe — régénérer ces tableaux

```bash
# Commandes et permissions déclarées
python -c "import yaml,io,sys;d=yaml.safe_load(io.open(sys.argv[1],encoding='utf-8'));[print(k,v) for k,v in d['commands'].items()]" \
  minecraft/shinobi/ShinobiCore/src/main/resources/plugin.yml
# Canaux côté serveur
grep -rhoE "\"reborn:[a-z_]+\"" --include=*.java minecraft/shinobi/*/src minecraft/plugin-*/src | sort -u
# Fichiers de données
grep -rhoE "getDataFolder\(\), \"[a-z0-9_.-]+\"" --include=*.java minecraft/shinobi | sort -u
```

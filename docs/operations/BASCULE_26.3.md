# Bascule en Minecraft 26.3 — marche à suivre

> **Faite le 24/12.** **À faire une seule fois**, serveurs fermés. Le launcher, le modpack, les plugins et les serveurs changent
> **ensemble** : un joueur en 26.3 ne peut pas rejoindre un serveur en 26.2, ni l'inverse.
> Détails techniques : [`../technique/MIGRATION_26.3.md`](../technique/MIGRATION_26.3.md).
> Combat : [`../technique/INTEGRATION_COMBAT.md`](../technique/INTEGRATION_COMBAT.md).

## Qui fait quoi

| Étape | Qui |
|---|---|
| Préparer et tester les fichiers | Claude |
| Commit, publication du launcher et du modpack, envoi des plugins, push | session terminal de l'utilisateur, avec le prompt |
| Sauvegarde, version du serveur, redémarrage, tests en jeu | l'utilisateur, sur Minestrator |

**Le retour en arrière passe par la sauvegarde.** Un monde ouvert en 26.3 ne peut plus redescendre en 26.2.

## Serveurs concernés

Le launcher n'a qu'une version du jeu : **le serveur dev et le serveur build basculent le même jour**. Un serveur
oublié en 26.2 devient injoignable par le launcher jusqu'à sa mise à jour.

## 1. Fichiers du serveur dev

| Plugin | Aujourd'hui | En 26.3 | D'où il vient |
|---|---|---|---|
| Purpur | 26.2 build 2620 | **26.3 build 2662** | prêt |
| Nexo | 1.27 | **1.31** | compte acheteur ; démarrage et pack des 37 objets Reborn vérifiés |
| ModelEngine | R4.1.0 | **R4.1.1** ou plus | compte acheteur ; démarre, modèles animés vus en jeu |
| MagicSpells | 4.0-Beta-19 | **4.0-Beta-20** | construit depuis la source officielle (aucune version 26.3 publiée) |
| EssentialsX | 2.22.1-dev+17 | **2.22.1** | Modrinth ; téléchargé, démarre |
| EmoteCraft (Paper) | 3.4.0-b.162 | **3.6.0-b.build.182** | Modrinth ; téléchargé, démarre ; même numéro que le mod client |
| Plasmo Voice | 2.1.17 | 2.1.17 | inchangé ; démarre, radio et chuchoté branchés |
| Chunky | 1.5.3 | 1.5.3 | inchangé, démarre |
| PlaceholderAPI | 2.12.3 | 2.12.3 | inchangé, démarre ; extensions `nexo`, `plasmovoice` et `shinobi` actives |
| MSModelEngine | 1.1.2 | 1.1.2 | inchangé ; démarre avec ModelEngine R4.1.1 |
| Pack Nexo | shaders 26.2 | **shaders 26.3** | `minecraft/server-config/nexo/pack/assets/minecraft/shaders/` (§2) |
| Shinobi (7 plugins) | 26.2 | **26.3** | dépôt, **les sept ensemble** |
| Guardian, OST | 26.2 | **26.3** | dépôt |
| **RebornCombat** | — | **1.32.0** | sortie de `tools/combat-adapter` ; jar hors du dépôt |

**Répétition du 23/12** (copie du serveur dev, ses vrais plugins, réglages et une partie de sa carte) : bascule faite par
l'outil, premier démarrage en 29 s, second en 24 s, 19 plugins activés. Un vrai client 26.3 s'est connecté : objets Nexo,
modèles animés, effets d'écran et combat vus en jeu. Fiches de personnages comparées avant et après : seul le numéro de
version des objets change. **Pas essayé : la conversion de la carte entière** (7,9 Go), qui sera plus longue.

### Serveur build (liste relevée le 24/12)

Pas d'accès SFTP : les fichiers se posent à la main dans le panneau Minestrator, serveur arrêté.

| Plugin | Aujourd'hui | En 26.3 |
|---|---|---|
| Purpur | à lire sur le panneau | **26.3 build 2662**, à la racine |
| Axiom | 6.0.1 pour 26.2 | **6.0.1 pour 26.3** ; retirer l'ancien jar, le nom du fichier change |
| EssentialsX | 2.22.0 | **2.22.1** |
| Multiverse-Core | 5.7.3 | **5.8.3** |
| AntiPhysics, Chunky | 1.4, 1.5.3 | inchangés |
| **RebornBuild** (nouveau, 27/12) | absent | **1.0.0** : créatif permanent ([`README`](../../minecraft/plugin-build/README.md)) |
| Distant Horizons Support | 0.14.0 | **à retirer** |

**Distant Horizons Support** parle le protocole 15, le mod 3.4.1 du pack parle le 17 : le serveur refuse le partage et le tchat
répète « Server is outdated ». Le mod marche seul, chaque builder ne voit au loin que ce qu'il a déjà parcouru. Remettre le
plugin quand une version au protocole 17 sort (l'étiquette 0.15.0 du 05/12 est au 16).

**Répétition du 24/12** : mondes créés en 26.2 avec Multiverse 5.7.3, puis ouverts en 26.3 deux fois de suite. Mondes, blocs,
panneau et coffre retrouvés ; sable et eau toujours figés par AntiPhysics. Un vrai client avec le mod de combat casse et pose
des blocs normalement, le combat reste inactif sans son plugin. **Pas essayé : Axiom avec son mod client.**

## 2. Réglages à changer

`plugins/ShinobiCore/config.yml`, section `optimization.gamerules` : les noms ont changé. **Sans cette étape,
l'inventaire se perd à la mort et les monstres apparaissent.** Serveur arrêté, remplacer par :

```yaml
    advance_time:                       false
    advance_weather:                    false
    fire_spread_radius_around_player:   0
    spawn_phantoms:                     false
    spawn_patrols:                      false
    spawn_wandering_traders:            false
    spawn_mobs:                         false
    random_tick_speed:                  1
    mob_griefing:                       true
    keep_inventory:                     true
```

> **ShinobiCore d'abord, réglages ensuite.** Avec un ShinobiCore construit avant le 23/12 au soir, `advance_time: false`
> empêche tout le serveur Reborn de démarrer (« Cannot set time in world without world clock ») : en 26.3 le Nether n'a
> plus d'horloge. Corrigé dans `OptimizationModule`, trouvé en répétant la bascule avec ces réglages.

**Shaders du pack Nexo.** Ceux de la 26.2 font échouer le chargement de **tout** le pack chez les joueurs en 26.3 : plus aucune
texture d'objet. Remplacer `text.vsh`, `text.fsh`, `entity.fsh` et `reborn_effets.glsl` par ceux du dépôt, et **supprimer
`entity.vsh`**. Retirer aussi `plugins/ModelEngine/resource pack.zip` (mêmes shaders 26.2) : ModelEngine le refait au démarrage
et Nexo l'attend avant de fabriquer le sien.

`plugins/RebornCombat/config.yml` (créé au premier démarrage) : `contenu-tiers: true` pour ouvrir tous les styles
(décision du 23/12/2026), puis `/combat reload`. Contrôler que `styles-reserves` contient `shikotsumyaku: ["Kaguya"]`.

`config/paper-global.yml`, section `block-updates` : passer `disable-noteblock-updates`, `disable-tripwire-updates`,
`disable-chorus-plant-updates` et `disable-mushroom-block-updates` à `true` (Nexo le demande au démarrage). À ne faire que si
la carte n'utilise pas ces blocs en vrai mécanisme.

## 3. L'ordre

1. **Prévenir**, puis fermer les serveurs dev et build.
2. **Sauvegarde complète** de chaque serveur (monde, `plugins/`, fichiers de réglage), téléchargée ou conservée hors du
   serveur. Vérifier qu'elle n'est pas vide avant de continuer.
3. **Launcher 0.4.0** publié (`scripts/publish-launcher.ps1 -Version 0.4.0`). Depuis une copie de travail, faire
   `pnpm install` à sa racine d'abord ; `.env` et `secrets/` sont lus dans le dossier principal. Entre cette étape et la
   suivante, un joueur déjà en 0.4.0 lit « le pack de mods en ligne est encore prévu pour Minecraft 26.2 » : normal.
4. **Modpack 3.2.0** publié : `scripts/basculer-manifest-26.3.ps1 -Combat <jar>`, d'abord avec `-Apercu`. Ce manifest
   exige le launcher 0.4.0 : un joueur pas à jour voit « mets à jour le launcher », il ne lance pas un jeu cassé.
5. **Plugins** envoyés sur le serveur arrêté, anciens jars retirés de `plugins/` (un ancien et un nouveau du même plugin
   ne démarrent pas ensemble), réglages du §2.
6. **Version du serveur** passée à Purpur 26.3 build 2662 sur Minestrator, **Java 25.0.5.1 ou plus** : les versions
   d'avant ont une faille dans le décodage Base64 (CVE-2026-114938, corrigée le 17/11/2026). Si Minestrator n'offre que
   plus ancien, ajouter aux options de démarrage, dans cet ordre :
   `-XX:+UnlockDiagnosticVMOptions -XX:-UseBASE64Intrinsics`.
7. **Premier démarrage** : il convertit le monde et peut être long. Ne pas le couper.
8. Lire le journal : chaque plugin « Enabling », aucune ligne `gamerule` inconnue, aucun `Could not load`.
9. Un joueur se connecte **par le launcher**, puis la recette de
   [`../gameplay/COMBAT_ARMES.md`](../gameplay/COMBAT_ARMES.md).
10. Dire aux joueurs et au staff de **recocher leurs mods optionnels** (Iris, Axiom, Distant Horizons, Zoomify…) : le
    launcher retient le nom exact du fichier, qui change avec la version. Le premier lancement retélécharge aussi Java
    (environ 100 Mo).
11. Réouverture, puis `docs/ETAT_DES_LIEUX.md` et `CLAUDE.md` (plateforme) mis à jour.

## 4. Si ça tourne mal

- **Avant l'étape 6**, le monde est intact. Remettre les anciens plugins, republier l'ancien modpack sous un numéro
  **supérieur** (jamais deux fois le même).
- **Après l'étape 7**, restaurer la sauvegarde complète : ne jamais rouvrir en 26.2 un monde passé en 26.3.
- Le launcher ne redescend pas tout seul : pour revenir en 26.2, publier un 0.4.1 qui vise 26.2.

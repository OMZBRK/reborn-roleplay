# Migration 26.2 → 26.3 — mods clients et launcher

> **Version en production depuis le 24/12** : serveur dev, manifest 3.2.0 et launcher 0.4.0 ont basculé ensemble
> (version précédente : [`MIGRATION_26.2.md`](./MIGRATION_26.2.md)).
>
> Remplace la recette de septembre 2026 (`feature/migrate-26.3`, `docs/MIGRATION_26.3.md`), écrite 231 commits plus
> tôt : ses bibliothèques sont reprises, mais **son conseil sur GLFW est faux** (voir §2).

## En une phrase

**26.2 → 26.3 est une petite version pour le code Java et une grosse pour le moteur** : GLFW est remplacé par SDL3
(les codes de touches changent), le rendu bas niveau déménage dans `com.mojang.renderpearl`, les shaders passent par
shaderc, et le monde se dessine dans une seule passe ouverte.

---

## 1. Versions figées

| Élément | 26.2 | **26.3** |
|---|---|---|
| Minecraft | 26.2 | **26.3** |
| Java | 25 (`java-runtime-epsilon`) | 25 (inchangé) |
| Fabric Loader | 0.19.3 | **0.20.1** (PlayerAnimationLib et EmoteCraft exigent `>=0.19.5`) |
| Fabric API | 0.156.0+26.2 | **0.169.0+26.3** |
| `fabric.mod.json` → `depends.minecraft` | `>=26.2 <26.3` | **`>=26.3 <26.4`** |
| LWJGL | 3.4.1 (GLFW, tinyfd) | **3.4.3 (SDL3 ; plus de GLFW ni de tinyfd)** |
| PlayerAnimationLibMerged | 1.2.6+mc.26.2 | **1.3.1+mc.26.x** |
| EmoteCraft | 3.4.0-b.build.165 | **3.6.0-b.build.182** (bêta) |
| Bendable Cuboids | absent | **2.2.0+mc.26.x** (exigé par Reborn Combat) |
| PlasmoVoice | 26.2-2.1.17 | **26.3-2.2.1** |
| Launcher (défaut `REBORN_MC_VERSION`) | 26.2 | **26.3** |
| `reborn-hud` | 0.4.213 | **0.5.0** (première version 26.3) |
| `reborn-ost` | 0.2.6 | **0.3.0** (première version 26.3) |
| `reborn-integrity` | 0.3.2 | **0.4.0** (première version 26.3) |

Mappings : toujours **aucune**.

---

## 2. SDL3 remplace GLFW — le piège n° 1

**Ne pas ajouter `compileOnly lwjgl-glfw`** (recette de septembre). Le code compile, mais GLFW n'existe plus au
lancement : tout appel à `GLFW.*` plante, et les constantes `GLFW_KEY_*` recopiées par le compilateur désignent
d'autres touches.

| Sujet | 26.2 (GLFW) | **26.3 (SDL3)** |
|---|---|---|
| Code d'une touche | code GLFW (A = 65) | **scancode SDL (A = 4)** : toujours `InputConstants.KEY_*` |
| Suites de codes | A à Z, F1 à F25, pavé 0 à 9 | **chiffres `1…9` puis `0`**, F1-F12 et F13-F24 en **deux** plages, pavé `1…9` puis `0` |
| Boutons de souris | gauche 0, droit 1, milieu 2 | **gauche 1, milieu 2, droit 3, puis 4 et 5** : `InputConstants.MOUSE_BUTTON_*` |
| « Aucune touche » | −1 | **0** (`InputConstants.UNKNOWN`) ; une `KeyMapping` sur −1 plante à la prise de la souris |
| Type d'une touche | `KEYSYM`, `SCANCODE`, `MOUSE` | **`KEYBOARD`**, `MOUSE` |
| État physique | `glfwGetKey(fenêtre, code)` | `InputConstants.isKeyDown(code)` |
| `KeyEvent` | `(key, scancode, modifiers)` | `(scancode, keycode, modifiers)` |
| `MouseHandler.onMove` | `(fenêtre, x, y)` | `(fenêtre, x, y, dx, dy)` : souris prise, **seul `dx, dy` bouge** |

- Tout passe par **`keybind/Entrees.java`** (touche, bouton, nom affiché, curseur). Aucun appel direct à SDL ailleurs.
- `options.txt` et la configuration de Plasmo Voice gardent des **noms** de touches : les réglages des joueurs
  survivent. `TouchesMigration` et `NomTouche` ont été réécrits en scancodes.
- **Saisie de texte** : les caractères n'arrivent plus à un écran que si la saisie est ouverte (`TextInputManager`).
  Un `EditBox` l'ouvre en prenant le focus. Un écran Reborn qui lit `charTyped` **sans** `EditBox` doit implémenter
  **`keybind/SaisieLibre`** (huit écrans : cloche, volière, sélection et création de personnage, scène, teinture,
  bibliothèque du staff, Poste de garde), sinon il reste muet au clavier.

---

## 3. Rendu

### `com.mojang.renderpearl`

`RenderPipeline`, `RenderPass`, `GpuBuffer`, `GpuTexture`, `TextureFormat`… quittent `com.mojang.blaze3d` pour
`com.mojang.renderpearl.api.*`. **Les descripteurs écrits dans les mixins et les `@At(target = …)` changent aussi** :
le compilateur ne les voit pas.

### Shaders : shaderc, donc GLSL strict

Le jeu compile en SPIR-V, y compris pour OpenGL. Pour chaque `.vsh` / `.fsh` du mod :

- `#extension GL_ARB_separate_shader_objects : require` après `#version` ;
- `layout(location = N)` sur **chaque** `in` et `out`, mêmes numéros des deux côtés ;
- `gl_VertexIndex` au lieu de `gl_VertexID` ;
- `#include <…>` au lieu de `#moj_import` ; fichier inclus **sans** `#version`, protégé par `#ifndef`.

**Un shader refusé dans un pack de serveur fait retirer tout le pack** (« Caught error loading resourcepacks, removing all
selected resourcepacks »). Ceux du pack Nexo ont été portés le 23/12 : `minecraft/server-config/nexo/pack/assets/minecraft/shaders/`.
ModelEngine R4.1.1 apporte son propre `entity.vsh` 26.3 ; Nexo garde notre `entity.fsh`. Les deux s'accordent, sauf pour les
modèles qui reprennent le skin du joueur (aucun chez nous) : leur seconde couche de skin ne serait plus mélangée.

### Arrêts nets au rechargement et en quittant (29/12)

Deux défauts différents, déjà là avec l'ancien mod et l'ancien pack. Mesurés sur un seul PC (Intel Iris Xe), vrai serveur local et
modpack complet, joueur en jeu.

**En quittant le jeu depuis un serveur : défaut de Minecraft 26.3, corrigé.** Quitter retire le pack du serveur, donc relance un chargement complet, pendant que
`Minecraft.close()` détruit les atlas puis la bibliothèque des polices. Les fils du chargement lisent de la mémoire rendue : arrêt
net dans `freetype.dll` (`hs_err_pid….log`, pile `TrueTypeGlyphProvider.getGlyph`), et le launcher annonce un plantage. 3 fermetures
sur 9. `QuitterSansRechargerMixin` saute ce chargement quand le jeu se ferme (`isRunning()` faux) ; quitter seulement le serveur ne
change pas. Depuis, plus aucun chargement après « Stopping! » dans le journal, et 5 fermetures sur 5 avec le code 0.

**Pendant un chargement (pack du serveur, F3+T) : plus rare, pas disparu.** Minecraft lit et traduit ses shaders de SPIR-V en GLSL sur
tous ses fils à la fois, et le client s'arrête parfois sans aucun rapport : `0xC0000409` dans `spirv-cross.dll`, ou `0xC0000374` (mémoire
abîmée). Windows nomme le module (journal « Application », événement 1000).

| Client | Chargements | Arrêts |
|---|---|---|
| `reborn-hud` 0.5.9, ancien pack Nexo | 20 | 1 |
| 0.6.0 sans verrou, nouveau pack | 28 | 6 |
| 0.6.0, verrou sur la traduction seule | 54 | 1 |
| 0.6.0, verrou sur toute la bibliothèque (livré) | 48 | 3 |
| 0.6.0, verrou étendu à la compilation (`shaderc`), non retenu | 46 | 1 |

Le verrou (`rendu/TraductionShaders`) ne laisse passer qu'un fil à la fois : traduction (`TraductionShadersMixin`), lecture et libération
d'un shader (`LectureShadersMixin`). Avec un verrou, 5 arrêts sur 148 chargements ; sans, 7 sur 48. **Ce n'est pas le remède** : même
quand toute la compilation passe sur un seul fil, la même bibliothèque s'arrête encore. La vraie cause n'est pas trouvée. Prochaine
piste : le même essai sans `reborn-hud`, puis sans Sodium ni les mods d'entités, pour savoir qui abîme la mémoire. Une pile de 4 Mo par
fil (`-Xss4M`) n'y change rien. Un débogueur attaché cache le défaut (51 chargements sans arrêt).

Ne pas « sauter » la traduction à la fermeture : le jeu dessine encore son écran d'attente et s'arrête en erreur (code -6, essayé). Le
tout est à retirer le jour où Mojang ou LWJGL le corrige.

### Une seule passe pour le monde

Le monde se dessine dans **une** `RenderPass` ouverte : pendant qu'elle est ouverte, ni écriture de tampon, ni autre
passe. Les maillages dessinés par le mod (cercles sur l'eau, halo de méditation) passent par
**`rendu/DessinsDirects`** : envoi dans `LevelRenderEvents.BEFORE_RENDER_PASS`, dessin dans la passe
(`LevelRendererDessinsMixin`, qui couvre aussi la transparence « améliorée »).

### Filtres d'écran

`GameRenderer.currentPostEffect / setPostEffect / clearPostEffect` →
**`spectatedEntityPostEffect() / setSpectatedEntityPostEffect() / clearSpectatedEntityPostEffect()`**. Plusieurs
effets peuvent se cumuler. Le jeu garde lui-même la profondeur du monde quand un filtre est posé (la main est dessinée
à part) : l'ancien détour du Byakugan a été retiré. Le format JSON des filtres n'a pas changé.

### Découpe d'écran (scissor)

Une découpe vide ou hors du rendu **arrête le jeu** (« Scissor size must be >0 »), alors que 26.2 l'ignorait. Cas
rencontré : `Window.setWindowed` change la taille du rendu aussitôt, l'échelle d'interface seulement à l'événement
suivant. Seuls les bancs l'appellent : ils passent par **`audit/FenetreBanc.taille`**. Contrôlé le 23/12 avec `REBORN_AUDIT=1` :
75 écrans et états du HUD en 854 × 480, 45 en 640 × 480, sans arrêt. Tout nouvel écran avec découpe se teste à ces tailles.

### Captures d'écran noires avec Distant Horizons

Relire une texture de **profondeur** (`copyTextureToBuffer`) coupe la lecture des couleurs du cadre partagé, et le jeu ne la
rallume pas. Distant Horizons lit la profondeur à chaque image : F2 et le Mode Photo échouent alors (« Couldn't perform
copyTobuffer… GL error 1282 ») et l'image est noire. **`LectureCouleurMixin`** (reborn-hud 0.5.6) rallume la lecture. Une
capture se teste donc **avec le pack complet**, pas seulement avec nos mods.

---

## 4. Autres changements d'API

| 26.2 | 26.3 |
|---|---|
| `Util.getPlatform().openUri(uri)` | **`Blaze3D.openUri(uri)`** |
| `PoseStack.mulPose(q)` | **`PoseStack.rotate(q)`** |
| `new OptionsScreen(p, opts, bool)` | **`new OptionsScreen(p, opts)`** |
| `Window.toggleFullScreen()` | **`options.fullscreen()`** pilote la fenêtre |
| `LivingEntity.swinging` | **`isSwinging()`** |
| `ArmedEntityRenderState.attackTime` | **`currentSwing` / `swingAnimation`** |
| `NativeImage.read(Format, flux)` | **`NativeImage.read(flux)`** |
| `BindGroupLayouts.MATRICES_PROJECTION` | **`PROJECTION` + `DYNAMIC_TRANSFORMS`** |
| `GameRenderer.render(DeltaTracker, boolean)` | **`render()`** ; la décision « dessiner le monde » se lit dans l'état extrait |
| `GameRenderer.spinningEffectTime / Speed` | **`PlayerRenderState.spinningEffectAngle`** |
| `LeavesBlock.makeFallingLeavesParticles` | **`FallingParticlesLeavesBlock`** |
| `FallingLeavesParticle.tick` | **`FallingParticle.tick`** (classe mère partagée) |
| `IconSet.getStandardIcons(PackResources)` | **`getStandardIcons(PackMetadataResources)`** |
| `SkyRenderer.renderSkyDisc(int)` | **`renderSkyDisc(RenderPass, Vector3fc)`** |
| `WeatherEffectRenderer` : texture lue dans `render` | texture lue dans **`prepare`** |
| Serveur : `World.setTime` marche dans tous les mondes | **lève `IllegalArgumentException` dans un monde sans horloge (Nether)** : passer par `OptimizationModule.fixerHeure` |

Un mixin non résolu ne se voit **jamais** au build : dix l'étaient encore après une compilation propre. Le contrôle
est au §7.

---

## 5. Launcher

- **Arguments Java obligatoires** (`jvm.rs`, `MOJANG_JVM_FLAGS`), recopiés de la fiche officielle de 26.3 :
  `-XX:StackShadowPages=32`, `--enable-native-access=ALL-UNNAMED`,
  `--add-exports java.base/jdk.internal.misc=ALL-UNNAMED`. **`StackShadowPages=32` est vital** : sans lui, le client
  meurt pendant le chargement des ressources (`0xC0000005`, aucun rapport de plantage, aucun `hs_err`), et **pas à
  chaque fois**. Mesuré le 23/12 avec le client de dev, sur une seule machine : 3 plantages sur 5 lancements sans
  l'argument, 0 sur 5 avec lui seul. Cause probable, non prouvée : la pile native que demande shaderc.
- **La version lancée est écrite dans le launcher**, pas lue dans le manifest (`game.rs`, `minecraft_version()`).
  Launcher 0.4.0 avec un manifest 26.2 : il refuse avant toute purge (« le pack de mods en ligne est encore prévu pour
  Minecraft 26.2 »). Ancien launcher avec le manifest 3.2.0 : bloqué par `minLauncherVersion` 0.4.0, bouton « Jouer »
  inaccessible, mise à jour proposée au démarrage ou dans les 30 minutes. **Ordre : launcher, puis manifest, pendant la
  même coupure.**
- Défaut 26.3 : `game.rs`, `use-mc-version.ts`, `modrinth.service.ts`, `docker-compose.prod.yml`,
  `packages/modrinth-sync/mods.config.json`.
- Purge des mods : `>=26.3 <26.4`, `>=26.3`, `>26.2` et `~26.3` sont gardés, les contraintes 26.2 sont purgées.
  Correction au passage : `26.3.x` refusait `26.3` tout court et aurait purgé un mod valide.
- Java : 26.3 demande toujours `java-runtime-epsilon` (25), accepté par `check_java`.

---

## 6. Recette de build

1. `gradle.properties` ×3 : `minecraft_version=26.3`, `loader_version=0.20.1`, `fabric_version=0.169.0+26.3`. Loom et
   le wrapper Gradle ne changent pas.
2. `fabric.mod.json` ×3 : `"minecraft": ">=26.3 <26.4"`.
3. `mod-hud/libs/` : les quatre jars du §1.
4. Build :
   ```bash
   JAVA_HOME=/c/Users/omarb/dev-cache/jdk-25.0.4.1+1 ./gradlew build -x test --no-daemon
   ```
5. `runClient` : Loom ne reprend pas les arguments Java de Mojang, ils sont posés dans les trois `build.gradle`
   (`loom { runs { configureEach { … } } }`).

---

## 7. Vérifier les mixins

Seul `mod-hud` en a. Deux contrôles, tous deux nécessaires :

1. **Lancer vraiment le client** avec les bancs de [`MOD_HUD.md`](./MOD_HUD.md) §5.
2. **Forcer tous les mixins** : `MixinEnvironment.getCurrentEnvironment().audit()` charge toutes les classes visées, y
   compris celles qu'aucun banc n'ouvre. Aucun outil du dépôt ne le fait : au portage, un petit mod de test posé dans
   `run/mods` appelait cette ligne.

Passé le 23/12 en 26.3 : audit complet sans erreur, et les bancs HUD, menus (75 écrans), Échap, créateur, chat, mur,
eau, méditation, Byakugan, KO, météo, touches, Poste de garde, teinture, cloche, corde.

---

## 8. Avant de publier

Tout bascule en même temps : serveur, plugins, manifest, launcher.

1. Versions des trois mods montées le 23/12 (§1) : `gradle.properties` seul fait foi. Vérifier celle du launcher.
2. Serveur fermé : launcher, manifest (`minecraftVersion` signé = `26.3`) et plugins, puis réouverture (§5). Ne pas
   se servir de `REBORN_MC_VERSION` sur l'ancien launcher pour gagner du temps : il n'a pas les arguments Java.
3. Modpack : un build 26.3 de **chaque** mod tiers. En septembre, il manquait First-person Model et
   NoChatReports, et Sodium n'était qu'en alpha (Bendable Cuboids existe depuis, §1). **À revérifier.**
4. Script de publication du manifest (`scripts/publish-mod-manifest.ps1`) : lui donner `26.3`, son défaut est périmé.
5. Vérifier une fois le parcours réel : launcher construit, connexion au serveur de dev en 26.3 (non fait ici).
6. Suivre [`PUBLICATION.md`](../operations/PUBLICATION.md).

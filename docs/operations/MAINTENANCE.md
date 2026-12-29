# Maintenance & mises à jour — Reborn Roleplay

Doc opérationnel pour les opérations courantes du déploiement actuel.
`STAFF_BETA.md` et `DEPLOY.md` parlent de **setup from scratch** ; ce
fichier-ci parle de **mise à jour d'un setup qui tourne déjà**.

Lis-le en premier quand tu veux changer quelque chose en prod.

> À lire avec : [`ETAT_DES_LIEUX.md`](../ETAT_DES_LIEUX.md) — les versions et adresses
> qui font foi — et, **avant tout build ou publish game-side**,
> [`PUBLICATION.md`](./PUBLICATION.md), la checklist anti-régression.

---

## 0. Variables d'environnement de référence

| Domaine | Valeur |
|---|---|
| VPS | `ubuntu@<IP_VPS>` (OVH VPS-1 Gravelines) |
| Repo SSH path | `/opt/reborn` |
| Domaine | `reborn-rp.com` |
| API publique | `https://api.reborn-rp.com/v1` |
| Panel | `https://panel.reborn-rp.com` |
| Serveur MC **prod** | `play.reborn-rp.com:27106` (`<IP_PROD>:27106`, Minestrator) |
| Serveur MC **dev** | `<IP_DEV>:25606` (Purpur 26.3) |
| Repo GitHub | `OMZBRK/reborn-roleplay` |
| Versions en ligne | [`ETAT_DES_LIEUX.md`](../ETAT_DES_LIEUX.md) §2 (tags GitHub : `mods-vX.Y.Z` pour le manifest, `vX.Y.Z` pour le launcher) |
| Minecraft / Java | **26.3 / Java 25** |

Tous les secrets vivent dans `/opt/reborn/.env.prod` (VPS) + `secrets/`
(machine locale, **jamais commit**).

---

## 1. Connexion SSH au VPS

```pwsh
ssh ubuntu@<IP_VPS>
# password : généré par OVH, dans tes mails
```

Pour copier un fichier local vers le VPS :

```pwsh
scp .\fichier.txt ubuntu@<IP_VPS>:/opt/reborn/
```

---

## 2. Ajouter, changer ou mettre à jour un mod du manifest

Les étapes sont dans [`PUBLICATION.md`](./PUBLICATION.md) §1 (avant de publier) et §2 (les scripts). Lequel lancer :

| Cas | Script |
|---|---|
| Un mod de `minecraft/` | `scripts/publish-mod-manifest.ps1` |
| Plusieurs mods ensemble, ou `reborn-combat` | `scripts/publier-jars-manifest.ps1` |
| Un mod tiers, nouveau ou à mettre à jour | `scripts/publier-jars-manifest.ps1`, avec le jar déjà téléchargé ; `-Ajouter <id>` s'il n'est pas encore dans le manifest |

`publier-jars-manifest.ps1` garde les autres entrées du manifest telles quelles. Un mod ajouté par `-Ajouter` est
**obligatoire** pour tout le monde. HTTP 201 à la fin : le nouveau manifest est en ligne.

### Côté joueurs

Au prochain `launcher_check_update` (boot du launcher), le diff est
calculé contre le nouveau manifest :
- Nouveaux REQUIRED → DL auto.
- Optionnels nouveaux → apparaissent décochés dans la page **Mods**
  → onglet "Mods optionnels disponibles".
- Anciens REQUIRED retirés du manifest → purgés du dossier `mods/`.
- Mods optionnels que l'utilisateur a cochés et qui sont toujours dans
  le manifest → préservés.

> La purge est **stricte** : tout jar de `mods/` qui n'est pas dans le manifest est supprimé, même posé à la main
> (`purge_orphan_mods` dans `apps/launcher/src-tauri/src/manifest/download.rs`). Les configs, packs de ressources et
> shaders ne sont pas touchés.

---

## 3. Promote / Demote un utilisateur (rôle staff)

**Au quotidien** : page **Équipe** du panel, ou `/role` sur Discord. Les 17 grades et leurs droits sont dans
`apps/api/src/auth/capacites.ts`.

En secours, si le panel est inaccessible (ce changement n'apparaît pas dans le journal) :

```bash
ssh ubuntu@<IP_VPS>
cd /opt/reborn

# Voir les users
sudo docker compose -f infra/docker-compose.prod.yml exec postgres \
  psql -U reborn -d reborn -c "SELECT \"minecraftUsername\", role FROM \"User\";"

# Promote (remplace pseudo + role)
sudo docker compose -f infra/docker-compose.prod.yml exec postgres \
  psql -U reborn -d reborn \
  -c "UPDATE \"User\" SET role='ADMIN' WHERE \"minecraftUsername\"='PseudoMC';"
```

**Attention** : l'utilisateur doit s'être déjà connecté une fois pour
exister en DB.

---

## 4. Ouvrir / fermer la beta staff

Le gate `LAUNCHER_BETA_GATE=HELPER` empêche les non-staffs de login.

### Ouvrir temporairement (pour qu'un nouveau staff puisse créer son compte)

```bash
ssh ubuntu@<IP_VPS>
cd /opt/reborn

# Désactive le gate
sudo sed -i 's/^LAUNCHER_BETA_GATE=.*/LAUNCHER_BETA_GATE=/' .env.prod
sudo docker compose -f infra/docker-compose.prod.yml up -d --force-recreate api

# → le staff se connecte une fois pour créer son user en DB
# → tu le promote (cf §3)
# → tu réactives le gate :

sudo sed -i 's/^LAUNCHER_BETA_GATE=$/LAUNCHER_BETA_GATE=HELPER/' .env.prod
sudo docker compose -f infra/docker-compose.prod.yml up -d --force-recreate api
```

---

## 5. Changer une variable d'environnement de l'API

Exemple : changer le serveur MC pointé par la sidebar du launcher.

```bash
ssh ubuntu@<IP_VPS>
cd /opt/reborn
sudo nano .env.prod
# Edite la valeur (ex: REBORN_SERVER_PORT=27106 → 27999)
# Ctrl+O, Entrée, Ctrl+X

sudo docker compose -f infra/docker-compose.prod.yml up -d --force-recreate api
```

**Si tu ajoutes une NOUVELLE variable** qui n'est pas encore dans
`infra/docker-compose.prod.yml` → ajoute-la d'abord dans la section
`environment:` du service `api`, puis fais `force-recreate`. Sinon
docker-compose ne la propage pas au container.

---

## 6. Update le plugin Guardian (côté serveur Minecraft)

Le plugin `reborn-guardian.jar` valide les play-tokens HMAC.

### Si tu modifies le code

```pwsh
# Sur ta machine locale (JDK 25 requis)
$env:JAVA_HOME = "$env:USERPROFILE\dev-cache\jdk-25.0.4.1+1"
cd "$env:USERPROFILE\Desktop\Reborn - Gestion\RBLAUNCHER\minecraft\plugin-guardian"
.\gradlew build
# → build\libs\reborn-guardian-<version>.jar
```

### Upload + restart

1. Sur Minestrator → **Fichiers** → `plugins/`
2. Supprime l'ancien `reborn-guardian-*.jar`
3. Upload le nouveau (drag-drop)
4. **Redémarre le serveur** (Stop puis Start)

### Vérifier dans la console serveur

Au boot, tu dois voir :
```
[RebornGuardian] Enabling RebornGuardian v<version>
[RebornGuardian] Secret play-token chargé (source : …).
[RebornGuardian] [guardian] canal reborn:auth enregistré, attestation active.
```

---

## 6bis. Update le plugin OST (côté serveur Minecraft)

Le plugin `reborn-ost-plugin.jar` broadcast les pistes OST aux clients
équipés du mod `reborn-ost` via le canal custom `reborn:ost`.

Compatible serveur Paper vanilla, aucune dépendance à d'autres plugins.
Les clients sans le mod ignorent silencieusement les broadcasts.

### Si tu modifies le code

```pwsh
cd "$env:USERPROFILE\Desktop\Reborn - Gestion\RBLAUNCHER\minecraft\plugin-ost"
.\gradlew build
# → build\libs\reborn-ost-plugin-<version>.jar
```

### Upload + restart

1. Sur Minestrator → **Fichiers** → `plugins/`
2. Supprime l'ancien `reborn-ost-plugin-*.jar` (si présent)
3. Upload le nouveau (drag-drop)
4. **Redémarre le serveur** (Stop puis Start)

### Vérifier dans la console serveur

Au boot :
```
[RebornOst] Enabling RebornOst v<version>
[RebornOst] Canal reborn:ost enregistre (outgoing).
```

### Commandes (perm `reborn.ost.broadcast`, op par défaut)

| Commande | Effet |
|---|---|
| `/ost play <trackId> <radius> [volume]` | Broadcast positionnel depuis sender |
| `/ost playat <world> <x> <y> <z> <trackId> <radius> [volume]` | Coords explicites |
| `/ost playglobal <trackId> [volume]` | Tous joueurs en ligne |
| `/ost stop [radius]` | Stop (radius ou tous) |

`trackId` format `categorie/nom` (sans extension `.ogg`), ex.
`combat/track-12`. Le client résout vers
`~/.minecraft/reborn/ost/<categorie>/<nom>.ogg`. Fichier absent
côté client → warning log uniquement, pas de crash.

---

## 6ter. Update les plugins Shinobi (le gameplay)

Les 8 plugins `minecraft/shinobi/` (Core, Abilities, Combat, Learning, Radio, Sense, Tail, Creatures)
portent le gameplay : personnages, chakra, techniques, KO, progression, mobilite,
inventaire RP, emotes. Ils se compilent **ensemble**, en un seul passage Maven.

```pwsh
$env:JAVA_HOME = "$env:USERPROFILE\dev-cache\jdk-25.0.4.1+1"
cd "$env:USERPROFILE\Desktop\Reborn - Gestion\RBLAUNCHER\minecraft\shinobi"
mvn clean package
# -> ShinobiCore/target/ShinobiCore-*.jar, ShinobiAbilities/target/..., etc.
```

L'agregateur compile `ShinobiCore` en premier puis les autres contre lui : ne pas
builder un module isolement sans avoir installe Core au prealable.

### Upload + restart

La recette (garder l'ancien jar en `.bak`, même nom, comparer les tailles, lire les logs) est dans
[`PUBLICATION.md`](./PUBLICATION.md) §3. Un plugin Paper ne se recharge pas à chaud : **redemarrer le serveur**.

> Ne deployer que les modules reellement modifies. Si `ShinobiCore` change et qu'un
> autre module depend d'une signature modifiee, redeployer les deux ensemble.

### Contenu sans redeploiement

Beaucoup de choses n'exigent **pas** de rebuild : les items/modeles Nexo, les textures
animees, les emotes `.emotecraft` et les assets du createur de perso se deposent depuis
le **panel staff** (onglet Fichiers, perimetre selon le grade, 8 Mo par fichier) puis s'activent par `/nexo reload` ou `/playemote reload`. Cf.
[`NEXO_STAFF_GUIDE.md`](../staff/NEXO_STAFF_GUIDE.md), [`EMOTES.md`](../gameplay/EMOTES.md) et
[ADR 0005](../adr/0005-pipeline-assets-3d-nexo-panel.md).

---

## 7. Update le launcher (code Rust ou React)

Suivre [`RELEASING.md`](./RELEASING.md), « La suite de commandes » : version à monter, publication Windows et Mac par les
scripts, vérification. Les launchers installés se mettent à jour tout seuls.

### Distribution manuelle (premier install, ou auto-update cassé)

1. Upload le `.exe` sur Discord (MP staff, ou canal staff privé)
2. Le staff désinstalle l'ancien (Panneau de config Windows → Apps)
3. Installe le nouveau setup
4. Login Microsoft

---

## 8. Voir les logs

### API NestJS (le plus utile)

```bash
ssh ubuntu@<IP_VPS>
sudo docker compose -f /opt/reborn/infra/docker-compose.prod.yml logs -f --tail=50 api
```

### Tout d'un coup (api + bot + caddy)

```bash
sudo docker compose -f /opt/reborn/infra/docker-compose.prod.yml logs -f --tail=30
```

### Caddy (TLS / reverse proxy)

```bash
sudo docker compose -f /opt/reborn/infra/docker-compose.prod.yml logs --tail=30 caddy
```

### Postgres

```bash
sudo docker compose -f /opt/reborn/infra/docker-compose.prod.yml logs --tail=30 postgres
```

### Serveur Minecraft

Sur le panel Minestrator, dans la console (écran principal).

### Launcher (côté staff ou joueur)

Dans `%APPDATA%\RebornRoleplay\logs\` (Mac : `~/Library/Application Support/RebornRoleplay/logs/`) :

| Fichier | Quand le demander |
|---|---|
| `launcher.log` (et `launcher.1.log`, le précédent) | Launcher lent, connexion ou téléchargement qui échoue. Sur Windows depuis la 0.5.2. Ni jeton, ni adresse, ni pseudo : le joueur peut l'envoyer tel quel |
| `last-crash.log`, `last-stderr.txt` | Le jeu a planté. Pas filtrés : à demander en ticket, pas sur un salon public |

**Launcher lent** : chercher les lignes `duree` de `launcher.log`. `ouverture.fenetre` est le temps entre le double clic et la
fenêtre, `pack_verification` le contrôle des mods, `jouer_total` la préparation du jeu. Le sens de chaque étape est dans
[`LAUNCHER_INTERFACE.md`](../technique/LAUNCHER_INTERFACE.md), « Le journal du launcher ».

---

## 9. Restart un service

```bash
# API seule
sudo docker compose -f /opt/reborn/infra/docker-compose.prod.yml restart api

# Force recreate (rebuild env vars depuis .env.prod, indispensable après modif)
sudo docker compose -f /opt/reborn/infra/docker-compose.prod.yml up -d --force-recreate api

# Tout
sudo docker compose -f /opt/reborn/infra/docker-compose.prod.yml restart
```

---

## 10. Backup de la base de données

```bash
ssh ubuntu@<IP_VPS>
sudo docker compose -f /opt/reborn/infra/docker-compose.prod.yml exec postgres \
  pg_dump -U reborn -d reborn > /tmp/reborn-backup-$(date +%F).sql

# Récupère sur ta machine locale :
exit  # quitte SSH
scp ubuntu@<IP_VPS>:/tmp/reborn-backup-*.sql .
```

À automatiser plus tard via cron (cf `docs/operations/DEPLOY.md`).

---

## 11. Pull le code mis à jour côté VPS

Quand tu push une modif côté API/bot/admin :

```bash
ssh ubuntu@<IP_VPS>
cd /opt/reborn
sudo git pull --ff-only https://github.com/OMZBRK/reborn-roleplay.git main   # dépôt public ; « git@github.com » demande une clé que root n'a pas
sudo docker compose -f infra/docker-compose.prod.yml up -d --build api
# ou --build bot / --build admin selon ce qui a changé
```

Le `--build` force la reconstruction de l'image Docker. Sans ça,
docker réutilise l'image cachée et ton code ne sera pas pris en compte.

---

## 11 bis. Panel v3 : mise en ligne et retour en arrière

**Avant** : sauvegarde de la base (§10). L'API et le bot se reconstruisent **ensemble** : la signature des requêtes du bot a changé,
un ancien bot face à la nouvelle API reçoit un 401.

```bash
cd /opt/reborn
sudo git pull --ff-only https://github.com/OMZBRK/reborn-roleplay.git main   # dépôt public ; « git@github.com » demande une clé que root n'a pas
sudo docker compose -f infra/docker-compose.prod.yml build api bot admin
sudo docker compose -f infra/docker-compose.prod.yml up -d api bot admin
sudo docker compose -f infra/docker-compose.prod.yml run --rm --no-deps caddy caddy validate --config /etc/caddy/Caddyfile
sudo docker compose -f infra/docker-compose.prod.yml up -d --no-deps --force-recreate caddy   # le Caddyfile monté ne se relit pas seul
```

Les migrations `20261225120000_grades_equipe` et `20261225130000_session_double_auth` s'appliquent au démarrage de l'API. Elles
n'effacent rien. Ensuite `pnpm bot:register` depuis un poste de développement, pour les nouveaux choix de `/role`.

**Console des serveurs** : le plugin se pose après l'API ([`CONSOLE_SERVEUR.md`](../technique/CONSOLE_SERVEUR.md) §4). Le serveur dev
marche sans réglage. Le serveur build demande son propre
secret : `sudo bash infra/ajouter-serveur-jeu.sh build`, puis recréer l'API.

**Pays des connexions** : `REBORN_GEO_IP` vaut 0 (éteint). À 1, l'API envoie l'adresse IP de chaque connexion à ip-api.com, un site
extérieur, sans chiffrement.

**Retour en arrière.** Tant que personne n'a reçu un des huit nouveaux grades, l'ancienne version marche sur la base migrée. Sinon,
elle ne sait plus lire ces comptes. **Avant** de relancer l'ancienne version, dans `psql` :

```sql
CREATE TABLE "_grades_avant_retour" AS
  SELECT id, role::text AS role FROM "User"
  WHERE role::text IN ('TESTEUR','BUILDER','GRAPHISTE','SCENARISTE','COMMUNITY_MANAGER','ANIMATEUR','GAME_DESIGNER','RESPONSABLE');
UPDATE "User" SET role = 'MODERATOR' WHERE role::text = 'RESPONSABLE';
UPDATE "User" SET role = 'WHITELISTED' WHERE id IN (SELECT id FROM "_grades_avant_retour" WHERE role <> 'RESPONSABLE');
```

Au retour de la nouvelle version, rendre les grades :

```sql
UPDATE "User" u SET role = g.role::"Role" FROM "_grades_avant_retour" g WHERE u.id = g.id;
DROP TABLE "_grades_avant_retour";
```

Ne jamais retirer les valeurs de l'enum `Role` ni la colonne `Session.doubleAuthLe` : l'ancienne version les ignore.

## 11 ter. Transferts, avancées et carte du panel

Même mise en ligne qu'au §11 bis : sauvegarde de la base, puis `api`, `bot` et `admin` reconstruits **ensemble** (le bot envoie les
messages privés des transferts). Le Caddyfile ne change pas. Les migrations `20261227180000_transferts` et
`20261228120000_avancees_equipe` s'appliquent au démarrage de l'API et ne font qu'ajouter des tables : l'ancienne version marche
sur la base migrée. La carte demande en plus RebornConsole 1.2.0 sur le serveur de jeu, posé **après** l'API.

**Où sont les fichiers** : dans le volume `reborn_uploads`, dossiers à point jamais servis en direct.

| Dossier | Contenu | Durée |
|---|---|---|
| `.transferts/` | fichiers envoyés | 7 jours au plus ; 5 Go en tout, et 5 Go du disque toujours laissés libres pour Postgres |
| `.avancees/` | miniatures des réalisations | jusqu'au retrait ; 30 par membre |
| `.cartes/` | images de la carte | redessinées par le jeu : effaçables sans perte (« Dessiner autour d'ici ») |

Rien de tout cela n'est à sauvegarder. Ne pas vider `.transferts/` à la main : les envois resteraient affichés sans leurs fichiers.
« Retirer » dans le panel efface les deux.

**Essayer en local sans toucher à la vraie base** : un Postgres et un Redis jetables (`docker run --rm`, sur d'autres ports que 5432 et
6379), les variables `DATABASE_URL`, `REDIS_URL` et `REBORN_UPLOAD_DIR` vers un dossier vide, `pnpm exec prisma migrate deploy`, puis
`node dist/src/main.js`. Pour le panel, `NEXT_PUBLIC_PANEL_DEMO=0` : à 1, il montre des données inventées et n'appelle pas l'API.

---

## 12. Secrets à backup ailleurs (pertes = catastrophe)

| Fichier | Localisation | Si perdu = |
|---|---|---|
| `secrets/manifest_ed25519_private.pem` | Machine locale | Impossible de re-signer les manifests → tous les launchers staff cassés tant qu'on n'a pas re-build et redistribué une nouvelle version avec une nouvelle pubkey |
| `secrets/tauri-updater.key` | Machine locale | Impossible de signer les nouveaux releases auto-update → les staffs ne peuvent plus update sans réinstall manuel |
| `/opt/reborn/.env.prod` | VPS | Tous les secrets HMAC + DB password perdus, faut tout régénérer + restart tous les services |
| Postgres data volume | VPS (Docker volume) | Tous les comptes, sessions, manifestes en DB perdus |

Backup recommandé : copie chiffrée sur un drive privé ET dans un
password manager (1Password, Bitwarden, KeePass).

---

## 12bis. Regle non negociable : publier == commiter

Un artefact publie (launcher signe, jar de mod dans un manifest, plugin uploade) doit
**revenir sur une branche distante dans la foulee**. Sinon `main` ne reproduit plus la
production, et un incident devient indebogable.

C'est arrive : au 2026-09-08, le launcher **0.3.42** et **`reborn-hud` 0.4.134** etaient
en prod sans etre sur `main`. Cf. [`AUDIT_COHERENCE.md` section 3](../archives/audits/AUDIT_COHERENCE.md).

---

## 13. Pieges frequents

### Une autre pile Docker sur le reseau `reborn-edge` (incident du 2026-12-12)

La pile Cursed Floors (`/opt/cursed`) rejoint `reborn-prod_reborn-edge` pour etre publiee par notre Caddy sous
`/cursed/*`. Son service s'appelait `api` : sur un reseau Docker, un nom de service est un alias DNS de **tous** les
conteneurs qui le portent. Le Caddy de Reborn visait `api:3000` et envoyait donc une requete sur deux a l'API de Cursed :
connexion au launcher impossible par moments (routes `whitelist`, `play/session`, `launcher/update` en 404, messages
d'erreur en anglais). Depuis : le Caddyfile vise les **noms de conteneur** (`reborn-api`, `reborn-admin`), et le service
de Cursed s'appelle `cursed-api`. Regle : jamais `api`, `admin`, `postgres`, `redis` comme nom de service d'une pile
qui rejoint `reborn-edge`. Verifier les alias : `docker inspect -f '{{.Name}} {{range $k,$v := .NetworkSettings.Networks}}{{$k}}={{$v.Aliases}} {{end}}' $(docker ps -q)`.


### Docker compose ne lit pas `.env.prod`

Compose v2 cherche `.env` à côté du fichier compose. Le symlink doit
être dans `infra/` :

```bash
ls -la /opt/reborn/infra/.env
# doit montrer : infra/.env -> /opt/reborn/.env.prod
```

Si pas le cas :
```bash
sudo ln -sf /opt/reborn/.env.prod /opt/reborn/infra/.env
```

### `nest start --watch` ne reload pas après modif `.env`

C'est seulement pour `.ts`. Restart à la main : `restart api`.

### Launcher distribué sans `MS_CLIENT_ID` (erreur "Client ID Microsoft manquant")

Tu as builé sans `MS_CLIENT_ID_BUILD` dans l'env. Refais le build avec
`scripts/publish-launcher.ps1`, qui pose toutes les variables `_BUILD` (§7).

### Mod purgé à tort par le launcher au démarrage

Le parser de contraintes Fabric peut être trop strict. Le fix du
2026-05-19 (commit `b7a8f5c`) gère les contraintes "1.21" (prefixe) et
les contraintes composées (espaces) en mode conservateur. Si tu vois
encore des purges injustifiées : ouvre le `fabric.mod.json` du mod
incriminé (7-Zip) et regarde la valeur de `depends.minecraft`.

### Manifest fetch retourne 404

Soit aucun manifest n'a été publié, soit celui en cours est expiré
(`expiresAt < now`). Republie via §2.

### Port serveur MC custom Minestrator

Le serveur MC écoute sur un port custom (ex: 27106), pas 25565. Faut le
baker dans le launcher (`REBORN_SERVER_PORT_BUILD`) ET dans l'API
(`REBORN_SERVER_PORT` du `.env.prod`).

---

## 14. Outils maison

| Outil | Usage |
|---|---|
| `packages/manifest-signer/src/build-from-folder.ts` | Génère un manifest unsigned depuis un dossier de jars (calcule sha256 + size) |
| `packages/manifest-signer/src/cli.ts` | Sign / verify / gen-keys du manifest |
| `packages/manifest-uploader` (Rust) | Lit le JWT du Credential Manager, refresh auto, POST le manifest signé (appelé par les scripts du §2) |

---

## 15. Le plan d'origine

`PLAN_CONCEPTION_LAUNCHER.md` à la racine — ~2500 lignes, source de
vérité pour les décisions produit + technique. Quand tu doutes du
*pourquoi* d'un choix, c'est là.

`CLAUDE.md` à la racine — guide architectural pour la prochaine session
de dev assistée (contexte cross-fichier, pièges connus).

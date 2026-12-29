# Publier une nouvelle version du launcher

Ce document décrit le workflow complet pour cut une nouvelle release du
launcher Reborn et la pousser via l'auto-updater Tauri.

> **Au quotidien, suivre [la suite de commandes](#la-suite-de-commandes)** : les scripts font tout, Windows et Mac. Les
> étapes à la main, plus bas, restent pour comprendre et dépanner.

## La suite de commandes

Exemple avec la 0.4.2, à lancer dans la copie de travail où est le code. La version est déjà montée dans
[les 4 fichiers](#1-bump-version) et tout est commité. Une seule fois, vérifier dans le `.env` que les serveurs sont donnés par
leur nom (`REBORN_SERVER_HOST=play.reborn-rp.com`), jamais par une adresse IP : la valeur finit dans le launcher, et
`publish-launcher.ps1` s'arrête sinon.

**1. Le code sur `main`** (les scripts refusent un launcher différent de `origin/main`) :

```pwsh
cd C:\wtr\mac
$v = '0.4.2'; $r = 'OMZBRK/reborn-roleplay'; $n = 'Le launcher arrive sur Mac.'
git status --short          # doit être vide
git push origin HEAD:main
git -C 'C:\Users\omarb\Desktop\Reborn - Gestion\RBLAUNCHER' pull --ff-only
```

**2. L'API et le panel**, seulement s'ils ont changé (oui pour la 0.4.2, sans migration). Sur le VPS :

```bash
cd /opt/reborn
sudo git pull --ff-only https://github.com/OMZBRK/reborn-roleplay.git main
sudo docker compose -f infra/docker-compose.prod.yml up -d --build api admin
```

**3. Un mod**, seulement s'il a changé (pour la 0.4.2 : `reborn-hud` 0.5.5, raccourcis Mac) :

```pwsh
$env:JAVA_HOME = 'C:\Users\omarb\dev-cache\jdk-25.0.4.1+1'
Push-Location minecraft\mod-hud; .\gradlew.bat clean build -x test --no-daemon; Pop-Location
$jar = 'minecraft\mod-hud\build\libs\reborn-hud-0.5.5.jar'
.\scripts\publier-jars-manifest.ps1 -Jars $jar -Notes 'HUD 0.5.5 : raccourcis Mac' -Apercu
.\scripts\publier-jars-manifest.ps1 -Jars $jar -Notes 'HUD 0.5.5 : raccourcis Mac'
```

**4. Fabriquer la version Mac** chez GitHub, puis attendre le vert :

```pwsh
.\scripts\regler-secrets-github.ps1     # une seule fois, puis si une valeur du .env change
gh workflow run launcher-mac.yml --repo $r --ref main
Start-Sleep 10
$id = gh run list --repo $r --workflow launcher-mac.yml --event workflow_dispatch --branch main --limit 1 --json databaseId --jq '.[0].databaseId'
gh run watch $id --repo $r --exit-status
```

**5. Contrôler sans rien publier**, puis essayer le `.dmg` **sur un vrai Mac** (le script affiche le dossier) : première
ouverture, connexion, micro, partie. L'étape 6 propose aussitôt la mise à jour à tous les launchers installés.

```pwsh
.\scripts\publish-launcher-mac.ps1 -Version $v -Apercu
```

**6. Publier**, dans l'ordre qu'on veut :

```pwsh
.\scripts\publish-launcher.ps1 -Version $v -Notes $n
.\scripts\publish-launcher-mac.ps1 -Version $v -Notes $n
```

**7. Vérifier** : trois fois la nouvelle version, puis `v0.4.2`.

```pwsh
'windows-x86_64', 'darwin-aarch64', 'darwin-x86_64' | ForEach-Object { (Invoke-RestMethod "https://api.reborn-rp.com/v1/launcher/update?current=0.0.0&target=$_").version }
gh api repos/$r/releases/latest --jq .tag_name
```

Ensuite seulement : le message Discord depuis le panel, et [`../ETAT_DES_LIEUX.md`](../ETAT_DES_LIEUX.md).

### Si ça s'arrête

| Ce qui se passe | Quoi faire |
|---|---|
| Fabrication rouge, et **seules les ouvertures sur M1** (`macos-15`, `macos-26`) sont annulées : GitHub n'avait pas de Mac M1 | Rien à relancer. Étape 5, essayer le `.dmg` M1 sur un vrai Mac M1, puis étape 6 avec `-M1Essaye` |
| Autre tâche annulée au bout de 15 minutes, « The job was not acquired by Runner » : GitHub n'avait pas de Mac à prêter | Dans les 3 jours, `gh run rerun $id --repo $r --failed` : seul ce qui manque est refait. Plus tard, ou si GitHub refuse, recommencer l'étape 4. `publish-launcher-mac.ps1` redonne la commande avec le bon numéro |
| Fabrication rouge pour une autre raison | Corriger, pousser sur `main`, recommencer l'étape 4 |
| Une publication s'arrête (réseau, erreur 401) | Pour une 401, se reconnecter avec Microsoft dans le launcher. Puis **relancer la même commande** : ce qui est en ligne est relu, vérifié et gardé. Windows ne reconstruit pas un `.exe` déjà en ligne |
| « Un envoi a été coupé » | Coller la commande `gh release delete-asset` affichée, puis relancer |
| « Monte la version » | Ce numéro est déjà pris par un autre contenu : passer à la version suivante, pour Windows et Mac |
| « Télécharger le launcher » ouvre une page de mods | `gh release edit v0.4.2 --repo $r --latest` |

---

## Vue d'ensemble

```
[1] bump version       (Cargo.toml + Cargo.lock + tauri.conf.json + package.json)
[2] build NSIS         (pnpm launcher:build)
[3] sign le binaire    (pnpm tauri signer sign …)
[4] upload le .exe     (où tu veux : self-hosted, GitHub Release, R2)
[5] POST /admin/releases  (panel staff → publie la release pour le polling)
```

Le launcher des joueurs détectera l'update dans les 30 minutes (ou au
prochain démarrage), telechargera le binaire, **vérifiera la signature
Ed25519** contre le `pubkey` figé dans `tauri.conf.json`, et redémarrera.

---

## Setup initial (une seule fois)

### Générer la paire de clés Ed25519

Un keypair unique sert pour toutes les releases. **La clé privée ne doit
jamais être commit** — elle reste dans `secrets/` (ignoré par `.gitignore`).

```pwsh
cd apps/launcher
pnpm exec tauri signer generate -w ../../secrets/tauri-updater.key
```

La commande va te demander une passphrase. Mets-en une ou laisse vide pour
le MVP (mais documente-la dans un password manager).

La sortie affiche aussi le **public key (base64)**. Copie-le dans
`apps/launcher/src-tauri/tauri.conf.json` :

```json
"plugins": {
  "updater": {
    "pubkey": "COLLE_ICI_LE_PUBLIC_KEY"
  }
}
```

Commit le `tauri.conf.json` modifié, **pas** la `secrets/tauri-updater.key`.

---

## Workflow par release

### 1. Bump version

Aligne ces 4 fichiers sur la même version :

- `apps/launcher/package.json` — `version`
- `apps/launcher/src-tauri/Cargo.toml` — `version`
- `apps/launcher/src-tauri/Cargo.lock` — `version` du paquet `launcher` (`cargo check` la met à jour)
- `apps/launcher/src-tauri/tauri.conf.json` — `version`

### 2. Build NSIS

Depuis la racine du monorepo :

```pwsh
pnpm launcher:build
```

Le `.exe` sort dans `apps/launcher/src-tauri/target/release/bundle/nsis/`.
Nom typique : `RebornLauncher_0.2.0_x64-setup.exe`.

### 3. Signer le binaire

```pwsh
cd apps/launcher
pnpm exec tauri signer sign `
  -f ../../secrets/tauri-updater.key `
  -p <mot de passe de la clé> `
  src-tauri/target/release/bundle/nsis/RebornLauncher_0.3.0_x64-setup.exe
```

> **Piège CLI Tauri 2** — `-k` = `--private-key` (clé en **string base64**),
> `-f` = `--private-key-path` (**fichier**). Si tu passes un chemin avec `-k`,
> tauri-signer essaie de le décoder en base64 et plante avec
> `failed to decode base64 key: Invalid symbol 46, offset 0` (le `.` du
> chemin relatif). Utiliser `-f` est l'usage normal.

> **Autre piège env** — si `.env` contient `TAURI_SIGNING_PRIVATE_KEY=./secrets/tauri-updater.key`
> (un chemin au lieu de la clé), tauri-signer est confus et override les flags
> CLI. Soit retire l'entree du `.env` et utilise `-f`, soit y mets la valeur
> base64 du contenu du fichier. La meme remarque vaut pour
> `TAURI_SIGNING_PRIVATE_KEY_PASSWORD` qui passe en `-p`.

Tu obtiens un fichier `.sig` à côté du `.exe`. Ouvre-le, c'est la signature
base64 à envoyer à l'API. Tu peux aussi pipe vers le clipboard avec
`| Set-Clipboard`.

### 4. Upload le binaire

Choisis ton hébergement :

- **Local / staging** : copie le `.exe` dans `secrets/releases/` et expose
  via nginx ou directement l'API (à câbler).
- **GitHub Release** : `gh release create v0.2.0 RebornLauncher_*.exe`.
  URL = `https://github.com/<org>/<repo>/releases/download/v0.2.0/RebornLauncher_0.2.0_x64-setup.exe`.
- **Cloudflare R2 / S3** : `wrangler r2 object put reborn-releases/v0.2.0/...`.

Note l'URL absolue — elle sera dans le payload POST.

### 5. Publier dans l'API

Depuis le panel staff (à venir : UI dédiée) ou directement curl :

```pwsh
$body = @{
  version = "0.2.0"
  target = "windows-x86_64"
  url = "https://example.com/RebornLauncher_0.2.0_x64-setup.exe"
  signature = "BASE64_SIG_DU_FICHIER_.SIG"
  notes = "Fix : sticky chat panel. Feature : DM relay messages."
} | ConvertTo-Json

# Token JWT staff (role ADMIN+) recupere via le login Discord du panel
$headers = @{ Authorization = "Bearer $TOKEN" }

Invoke-RestMethod `
  -Method POST `
  -Uri http://localhost:3000/v1/admin/releases `
  -Headers $headers `
  -ContentType "application/json" `
  -Body $body
```

Réponse : `201 Created` avec l'objet release.

À partir de ce moment, tous les launchers qui poll `GET /v1/launcher/update`
verront cette nouvelle release et la téléchargeront.

---

## Version Mac

Windows et Mac ont **le même numéro et la même release GitHub** (`vX.Y.Z`). Il y a deux fichiers Mac, un par processeur, parce
qu'un fichier unique fait redemander le micro sans cesse
([tauri#8041](https://github.com/tauri-apps/tauri/issues/8041)).

| Mac | À télécharger | Mise à jour automatique | Cible déclarée à l'API |
|---|---|---|---|
| M1 et plus récent | `RebornLauncher_X.Y.Z_mac-m1-et-plus.dmg` | `RebornLauncher_X.Y.Z_aarch64.app.tar.gz` + `.sig` | `darwin-aarch64` |
| Intel, au mieux | `RebornLauncher_X.Y.Z_mac-intel.dmg` | `RebornLauncher_X.Y.Z_x86_64.app.tar.gz` + `.sig` | `darwin-x86_64` |

**Pas de compte Apple** : la signature est « ad hoc » (elle ne nomme personne), d'où le passage par les Réglages à la première
ouverture. Le guide à donner aux joueurs : [`../guides/INSTALLER_SUR_MAC.md`](../guides/INSTALLER_SUR_MAC.md).
**La clé de mise à jour reste sur le PC** : GitHub construit les fichiers, le PC les contrôle et les signe.

### Une seule fois : les réglages GitHub

```pwsh
.\scripts\regler-secrets-github.ps1 -Apercu   # vérifie que les valeurs sont là, n'envoie rien
.\scripts\regler-secrets-github.ps1
```

Trois variables (clé publique du manifest, identifiants publics Microsoft et Discord) et quatre secrets (noms et ports des
serveurs), lus dans `.env` et `secrets/`. À relancer si l'une de ces valeurs change.

**Un serveur est posé par son nom, jamais par son adresse IP** : les secrets sont masqués dans les journaux, mais ils finissent
dans le launcher, que tout le monde peut télécharger. Si `REBORN_SERVER_HOST` est une adresse IP dans le `.env`, le script pose
`play.reborn-rp.com` à la place quand ce nom mène au même serveur, et s'arrête sinon. `publish-launcher.ps1`, lui, prend la valeur du
`.env` et refuse une adresse IP : y mettre `REBORN_SERVER_HOST=play.reborn-rp.com`.

### La fabrication

Étapes 4 à 6 de [la suite de commandes](#la-suite-de-commandes), moins de vingt minutes visées. Les deux versions se construisent sur des
Mac Intel (`macos-15-intel`), qui savent aussi construire pour M1 : GitHub manque souvent de Mac M1 (six tentatives sans machine
pour la 0.5.1, le 29/12/2026). Chacune s'ouvre ensuite pour de vrai sur sa famille de Mac : `macos-15-intel`, `macos-15` et
`macos-26`. Si les deux ouvertures M1 n'ont pas eu de machine, le script de publication accepte la fabrication mais exige
`-M1Essaye`, donc un essai sur un vrai Mac M1. Les morceaux déjà construits sont gardés 3 jours, le temps de relancer le reste.

Si deux fabrications du même code existent, `publish-launcher-mac.ps1` prend la verte la plus récente, sauf si des fichiers sont déjà
en ligne : il reprend alors celle dont ils viennent. Après un réglage changé, attendre donc le vert de la nouvelle (il prévient si
la dernière n'est pas verte).

### À savoir

- La fabrication part aussi à chaque push qui touche `apps/launcher` sur une branche **`feature/launcher-*` ou `fix/launcher-*`**
  (donner ce nom à la branche de la prochaine version) : c'est un **essai**, gardé 3 jours, jamais publiable. Seule celle lancée à la
  main sur `main` l'est, pendant 7 jours. Un commit de docs arrivé après ne la périme pas.
- **Ne jamais remplacer un fichier déjà en ligne** : la signature déclarée ne correspondrait plus. On monte la version.
- **Le même numéro veut dire le même code** : les deux scripts refusent si `apps/launcher` diffère entre le tag et `main`. Celui de
  Windows refuse aussi un `apps/launcher` non commité ou pas encore poussé.
- La release du launcher doit garder l'étiquette **Latest** : le bouton « Télécharger le launcher » de Discord ouvre
  `releases/latest`. Les deux scripts du launcher la posent, et `publier-jars-manifest.ps1` ne la prend pas.
  **`publish-mod-manifest.ps1` la prend encore** (il lui manque `--latest=false`) : après chaque mod publié avec lui, la rendre au
  launcher en ligne avec `gh release edit vX.Y.Z --repo OMZBRK/reborn-roleplay --latest`.
- **`minLauncherVersion`** : ne la monter dans le manifest qu'une fois la version déclarée pour `windows-x86_64`, `darwin-aarch64` et
  `darwin-x86_64`. Sinon les Mac sont bloqués sans mise à jour à prendre.
- Ne pas activer `createUpdaterArtifacts`, ni ajouter `--no-sign` ou un suffixe à la version (`-beta`).

---

## Anatomie du polling

Le plugin `tauri-plugin-updater` hit l'endpoint :

```
GET /v1/launcher/update?current=0.1.0&target=windows-x86_64&arch=x86_64
```

L'API répond :

```json
{
  "version": "0.2.0",
  "pub_date": "2026-05-18T14:30:00.000Z",
  "url": "https://example.com/...",
  "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IH...",
  "notes": "Fix : sticky chat panel..."
}
```

Ou `204 No Content` si pas d'update — le plugin considère ça comme "déjà
à jour".

Le plugin :
1. Télécharge `url`
2. Vérifie `signature` avec le `pubkey` figé en config
3. Si OK → installe + propose `relaunch()` (cf `UpdateChecker.tsx`)
4. Si signature invalide → erreur propagée à l'UI

Sécurité : la clé privée ne sortant jamais de ta machine, **un attaquant
qui hijack notre API ne peut pas pousser un binaire malveillant** — la
signature ne matchera pas, le plugin refusera l'install.

---

## Channels (stable / beta)

Le champ `channel` est libre — par défaut `stable`. Pour un canal beta :

- Le binaire est upload pareil
- Le POST `/admin/releases` met `channel: "beta"`
- Le launcher peut être configuré pour suivre un autre canal en passant
  `&channel=beta` dans l'URL d'endpoint (cf `tauri.conf.json`)

MVP : on reste sur `stable` pour tout le monde. Le multi-canal arrivera
quand on aura une UI Settings → "Canal de mise à jour".

---

## Dépannage

**`signature invalide` au check-and-install** :
- Le `.exe` uploadé n'est pas celui qui a été signé (re-uploadé après modif ?).
- La signature dans la DB ne correspond pas à celle générée localement.
- Le `pubkey` dans `tauri.conf.json` ne match pas la clé privée utilisée
  pour signer. Régénère-les ensemble.

**`204 No Content` alors qu'on attend une update** :
- `current` envoyé par le launcher est déjà >= version DB. Vérifie le
  bump version.
- Le `target` query ne matche aucune release (typo `windows-x64` vs
  `windows-x86_64`).

**Le launcher ne propose jamais l'update même si endpoint OK** :
- Le `pubkey` dans `tauri.conf.json` est encore le placeholder.
- Le DevTools console (clic-droit dans la fenêtre) montre une erreur
  `tauri-plugin-updater`.

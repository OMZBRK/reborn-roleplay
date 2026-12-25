# publish-launcher.ps1
#
# Workflow tout-en-un pour publier une nouvelle version du launcher Reborn.
# Pendant : build NSIS avec env vars _BUILD bakees, signature Ed25519,
# upload GitHub Release, POST /v1/admin/releases via manifest-uploader.
#
# Pre-requis :
#   - JAVA_HOME pas necessaire (build Tauri pas Java)
#   - secrets/tauri-updater.key present + password connu (cf .env)
#   - .env racine avec MS_CLIENT_ID, DISCORD_CLIENT_ID, REBORN_SERVER_HOST,
#     REBORN_SERVER_PORT
#   - secrets/manifest_ed25519_public.hex present
#   - gh CLI authentifie (gh auth status)
#   - manifest-uploader compile (cargo build --release dans
#     packages/manifest-uploader)
#   - Version dans 4 fichiers (package.json, tauri.conf.json, Cargo.toml,
#     Cargo.lock) deja bumpee a la version cible AVANT lancement du script
#   - apps/launcher commite et pousse : le script refuse tout ecart avec
#     origin/main (le tag vX.Y.Z et la version Mac reposent sur ce code)
#
# Usage :
#   ./scripts/publish-launcher.ps1 -Version 0.3.2 -Notes "Hotfix XYZ"
#
# Sans -ApiUrl, pointe sur prod (api.reborn-rp.com/v1).
#
# Relancable : si l'exe de cette version est deja en ligne, il n'est ni
# reconstruit ni remplace. Le script reprend a la suite (signature, API).
#
# Version Mac, meme numero et meme release GitHub : publish-launcher-mac.ps1,
# avant ou apres celui-ci.

param(
    [Parameter(Mandatory=$true)]
    [ValidatePattern('^\d+\.\d+\.\d+$')]
    [string]$Version,

    [string]$Target = "windows-x86_64",

    [string]$Channel = "stable",

    [string]$ApiUrl = "https://api.reborn-rp.com/v1",

    [string]$Notes = "",

    # Skip le build si on a deja build manuellement (debug).
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
# PowerShell 5.1 : la barre de progression ralentit enormement Invoke-WebRequest.
$ProgressPreference = "SilentlyContinue"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$Repo = "OMZBRK/reborn-roleplay"
$Tag = "v$Version"
$ExeNom = "RebornLauncher_${Version}_x64-setup.exe"
$SigNom = "$ExeNom.sig"
$Url = "https://github.com/$Repo/releases/download/$Tag/$ExeNom"
$RepoRoot = Split-Path -Parent $PSScriptRoot
# Copie de travail (git worktree) : .env, secrets/ et l'uploader compile vivent dans le dossier principal.
$Principal = $RepoRoot
if (-not (Test-Path (Join-Path $RepoRoot "secrets"))) {
    $commun = & git -C $RepoRoot rev-parse --path-format=absolute --git-common-dir
    if ($commun) { $Principal = Split-Path -Parent $commun }
}

# Memes fonctions que publish-launcher-mac.ps1.
function Invoke-Native([scriptblock]$cmd) {
    $prev = $ErrorActionPreference; $ErrorActionPreference = "Continue"
    try { $out = & $cmd 2>&1 | ForEach-Object { "$_" } | Out-String } finally { $ErrorActionPreference = $prev }
    return $out
}
# Lecture de l'API GitHub. $null = 404 ; toute autre panne arrete le script.
function Get-GitHub([string]$chemin) {
    $prev = $ErrorActionPreference; $ErrorActionPreference = "Continue"
    try { $out = (& gh api $chemin 2>$null) -join "`n" } finally { $ErrorActionPreference = $prev }
    if ($LASTEXITCODE -eq 0) { return ($out | ConvertFrom-Json) }
    if ($out -match '"status":\s*"404"') { return $null }
    throw "GitHub ne repond pas (gh auth status ?) : $chemin`n$out"
}
# Ce que l'API propose vraiment (route publique, sans jeton). $null = rien.
function Get-Proposee {
    $r = Invoke-WebRequest -UseBasicParsing -Uri "$ApiUrl/launcher/update?current=0.0.0&target=$Target&channel=$Channel"
    if ([int]$r.StatusCode -eq 204) { return $null }
    return ($r.Content | ConvertFrom-Json)
}
# Le meme controle que le launcher avant d'installer : signature minisign du fichier par la cle publique.
# Apostrophes seulement : PowerShell 5.1 casse les guillemets passes a un programme.
$VerifJs = @'
const c = require('crypto'), fs = require('fs');
const ligne = (b64) => Buffer.from(Buffer.from(b64, 'base64').toString().split('\n')[1], 'base64');
const pub = ligne(process.argv[1]), sig = ligne(process.argv[2]);
const cle = { key: Buffer.concat([Buffer.from('302a300506032b6570032100', 'hex'), pub.subarray(10)]), format: 'der', type: 'spki' };
const somme = c.createHash('blake2b512').update(fs.readFileSync(process.argv[3])).digest();
const ok = sig.subarray(0, 2).toString() === 'ED' && sig.subarray(2, 10).equals(pub.subarray(2, 10)) && c.verify(null, somme, cle, sig.subarray(10));
process.exit(ok ? 0 : 1);
'@
function Test-Signature([string]$fichier, [string]$signature, [string]$pubkey) {
    $null = Invoke-Native { node -e $VerifJs $pubkey $signature $fichier }
    return ($LASTEXITCODE -eq 0)
}

Push-Location $RepoRoot
try {
    # ---------------------------------------------------------------
    # 0. Charge .env pour recuperer les valeurs a baker
    # ---------------------------------------------------------------
    $envFile = Join-Path $Principal ".env"
    if (-not (Test-Path $envFile)) {
        throw ".env introuvable a $envFile -- impossible de baker les env vars."
    }

    $envMap = @{}
    Get-Content $envFile | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
            $idx = $line.IndexOf("=")
            $k = $line.Substring(0, $idx).Trim()
            $v = $line.Substring($idx + 1).Trim()
            # Strip quotes optionnels
            if ($v.StartsWith('"') -and $v.EndsWith('"')) {
                $v = $v.Substring(1, $v.Length - 2)
            }
            $envMap[$k] = $v
        }
    }

    $required = @("MS_CLIENT_ID", "DISCORD_CLIENT_ID", "REBORN_SERVER_HOST", "REBORN_SERVER_PORT")
    foreach ($k in $required) {
        if (-not $envMap.ContainsKey($k) -or -not $envMap[$k]) {
            throw ".env missing $k -- requis pour bake."
        }
    }
    # Meme regle que regler-secrets-github.ps1 : l'exe est public, un serveur y est inscrit par son NOM.
    foreach ($k in @("REBORN_SERVER_HOST", "REBORN_SERVER_DEV_HOST")) {
        if ($envMap[$k] -match '^[\d.]+$|:') {
            throw "$k est une adresse IP dans le .env, et l'exe est public. Mets le nom du serveur (play.reborn-rp.com pour le principal), puis recommence."
        }
    }

    $pubkeyFile = Join-Path $Principal "secrets\manifest_ed25519_public.hex"
    if (-not (Test-Path $pubkeyFile)) {
        throw "secrets/manifest_ed25519_public.hex introuvable."
    }
    $manifestPubkeyHex = (Get-Content $pubkeyFile -Raw).Trim()

    $uploader = Join-Path $Principal "packages\manifest-uploader\target\release\manifest-uploader.exe"
    if (-not (Test-Path $uploader)) {
        throw "manifest-uploader pas compile -- run cargo build --release dans packages/manifest-uploader."
    }

    # Le launcher compare CETTE version (Cargo.toml) au minimum du manifest :
    # un fichier oublie donnerait un launcher qui se croit toujours perime.
    $launcherDir = Join-Path $RepoRoot "apps\launcher"
    $conf = Get-Content (Join-Path $launcherDir "src-tauri\tauri.conf.json") -Raw | ConvertFrom-Json
    $versions = [ordered]@{
        "package.json" = (Get-Content (Join-Path $launcherDir "package.json") -Raw | ConvertFrom-Json).version
        "tauri.conf.json" = $conf.version
        "Cargo.toml" = [regex]::Match((Get-Content (Join-Path $launcherDir "src-tauri\Cargo.toml") -Raw), '(?m)^version\s*=\s*"([^"]+)"').Groups[1].Value
        # La fabrication Mac construit avec --locked : elle refuse un Cargo.lock en retard.
        "Cargo.lock" = [regex]::Match((Get-Content (Join-Path $launcherDir "src-tauri\Cargo.lock") -Raw), 'name = "launcher"\r?\nversion = "([^"]+)"').Groups[1].Value
    }
    foreach ($f in $versions.Keys) {
        if ($versions[$f] -ne $Version) { throw "$f est en $($versions[$f]), attendu $Version : aligne les 4 fichiers avant de publier." }
    }

    if (-not (Test-Path (Join-Path $launcherDir "node_modules"))) {
        throw "Dependances absentes dans $launcherDir : lance 'pnpm install' a la racine de $RepoRoot d'abord."
    }

    # Meme numero = meme code : l'exe, le tag et la version Mac partent du launcher de origin/main.
    Write-Host "==> Code de origin/main" -ForegroundColor Cyan
    $out = Invoke-Native { git fetch origin main }
    if ($LASTEXITCODE -ne 0) { throw "git fetch en echec (reseau ?) :`n$out" }
    $enCours = @(& git status --porcelain -- apps/launcher)
    if ($LASTEXITCODE -ne 0) { throw "git status en echec dans $RepoRoot." }
    if ($enCours.Count) {
        throw "apps/launcher a des changements non commites, ils partiraient dans l'exe :`n$($enCours -join "`n")`nCommite et pousse sur main, ou retire-les, puis recommence."
    }
    $main = & git rev-parse origin/main
    $empreinte = & git rev-parse "HEAD:apps/launcher"
    if ($empreinte -ne (& git rev-parse "origin/main:apps/launcher")) {
        throw "apps/launcher n'est pas le meme ici et sur origin/main : pousse sur main (ou recupere main), puis recommence."
    }

    # Ce qui est deja en ligne : la version Mac partage ce tag, et un envoi Windows a pu s'arreter en route.
    # Empreinte git de apps/launcher sous le tag : $null = pas encore de tag.
    $duTag = (Get-GitHub "repos/$Repo/contents/apps?ref=$Tag" | Where-Object { $_.name -eq "launcher" }).sha
    if ($duTag -and $duTag -ne $empreinte) { throw "apps/launcher differe entre $Tag et origin/main : monte la version des deux systemes." }
    $rel = Get-GitHub "repos/$Repo/releases/tags/$Tag"
    $enLigne = @{}
    foreach ($a in @($rel.assets)) { if ($a -and @($ExeNom, $SigNom) -contains $a.name) { $enLigne[$a.name] = $a.state } }
    # Reste d'un envoi coupe : fichier incomplet, ou signature d'un exe qui n'est jamais arrive.
    $restes = @($enLigne.Keys | Where-Object { $enLigne[$_] -ne "uploaded" -or $enLigne[$ExeNom] -ne "uploaded" })
    if ($restes.Count) {
        throw "Un envoi a ete coupe, il reste un fichier inutilisable en ligne. Retire-le, puis recommence :`n$(($restes | ForEach-Object { "  gh release delete-asset $Tag $_ --repo $Repo --yes" }) -join "`n")"
    }
    $la = Get-Proposee
    if ($la -and [version]$la.version -gt [version]$Version) { throw "$Target propose deja $($la.version), plus recent que $Version." }

    # ---------------------------------------------------------------
    # 1. Build NSIS avec env vars _BUILD bakees
    # ---------------------------------------------------------------
    $exeEnLigne = $enLigne.ContainsKey($ExeNom)
    # Fichiers relus depuis GitHub. Jamais ceux du build : ils peuvent venir d'un autre essai.
    $dossier = Join-Path $env:TEMP "reborn-launcher-windows-$Version"
    if (Test-Path $dossier) { Remove-Item $dossier -Recurse -Force }
    New-Item -ItemType Directory $dossier | Out-Null
    $exeRelu = Join-Path $dossier $ExeNom
    $sigRelue = Join-Path $dossier $SigNom
    if ($exeEnLigne) {
        # Une construction n'est jamais identique a la precedente : la signature ne serait plus celle de l'exe en ligne.
        Write-Host "==> $ExeNom est deja en ligne : pas de reconstruction, on reprend a la suite" -ForegroundColor Yellow
        Invoke-WebRequest -Uri $Url -OutFile $exeRelu -UseBasicParsing
    } elseif ($SkipBuild) {
        Write-Host "==> -SkipBuild active, reuse le .exe deja present" -ForegroundColor Yellow
    } else {
        Write-Host "==> Build launcher v$Version (Tauri NSIS)" -ForegroundColor Cyan
        Write-Host "    MS_CLIENT_ID_BUILD     = $($envMap['MS_CLIENT_ID'])" -ForegroundColor Gray
        Write-Host "    DISCORD_CLIENT_ID_BUILD= $($envMap['DISCORD_CLIENT_ID'])" -ForegroundColor Gray
        Write-Host "    REBORN_SERVER_HOST_BUILD= $($envMap['REBORN_SERVER_HOST'])" -ForegroundColor Gray
        Write-Host "    REBORN_SERVER_PORT_BUILD= $($envMap['REBORN_SERVER_PORT'])" -ForegroundColor Gray
        Write-Host "    REBORN_API_URL_BUILD   = $ApiUrl" -ForegroundColor Gray
        Write-Host "    MANIFEST_PUBLIC_KEY_HEX_BUILD = $($manifestPubkeyHex.Substring(0, 32))..." -ForegroundColor Gray

        $env:MS_CLIENT_ID_BUILD = $envMap['MS_CLIENT_ID']
        $env:DISCORD_CLIENT_ID_BUILD = $envMap['DISCORD_CLIENT_ID']
        $env:REBORN_SERVER_HOST_BUILD = $envMap['REBORN_SERVER_HOST']
        $env:REBORN_SERVER_PORT_BUILD = $envMap['REBORN_SERVER_PORT']
        $env:REBORN_API_URL_BUILD = $ApiUrl
        $env:MANIFEST_PUBLIC_KEY_HEX_BUILD = $manifestPubkeyHex
        # Serveur DEV (toggle Build/Dev staff-only). Optionnel : si absent du
        # .env, le build sort sans serveur dev (aucun toggle cote mod).
        if ($envMap.ContainsKey('REBORN_SERVER_DEV_HOST') -and $envMap['REBORN_SERVER_DEV_HOST']) {
            $env:REBORN_SERVER_DEV_HOST_BUILD = $envMap['REBORN_SERVER_DEV_HOST']
            $env:REBORN_SERVER_DEV_PORT_BUILD = $envMap['REBORN_SERVER_DEV_PORT']
            Write-Host "    REBORN_SERVER_DEV_HOST_BUILD= $($envMap['REBORN_SERVER_DEV_HOST']):$($envMap['REBORN_SERVER_DEV_PORT'])" -ForegroundColor Gray
        }

        # NB : on NE positionne PAS TAURI_SIGNING_PRIVATE_KEY ici, parce
        # que la valeur dans .env est un chemin (et tauri attend la cle
        # base64). Le signage se fait au step 2 via le flag -f explicite.

        # PS 5.1 traite la stderr des native commands comme NativeCommandError
        # avec $ErrorActionPreference=Stop -> n'importe quel "Info" Tauri sur
        # stderr fait planter le script. On baisse temporairement le niveau
        # le temps du build, et on s'appuie sur $LASTEXITCODE pour la verite.
        $oldEAP = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        try {
            & pnpm launcher:build
        } finally {
            $ErrorActionPreference = $oldEAP
        }
        if ($LASTEXITCODE -ne 0) {
            throw "Build launcher failed (exit $LASTEXITCODE)."
        }
        # Plusieurs sessions partagent ce dossier : ce qui a bouge entre-temps est peut-etre dans l'exe.
        if ((& git status --porcelain -- apps/launcher) -or (& git rev-parse "HEAD:apps/launcher") -ne $empreinte) {
            throw "apps/launcher a change pendant la construction, l'exe n'est plus sur. Rien n'est envoye : remets le code de origin/main, puis recommence."
        }
    }

    # ---------------------------------------------------------------
    # 2. Signe le .exe (sauf si sa signature est deja en ligne avec lui)
    # ---------------------------------------------------------------
    $exeConstruit = Join-Path $launcherDir "src-tauri\target\release\bundle\nsis\$ExeNom"
    $exePath = if ($exeEnLigne) { $exeRelu } else { $exeConstruit }
    if (-not (Test-Path $exePath)) {
        throw "EXE introuvable a $exePath -- le build a-t-il bien produit la bonne version ?"
    }
    $sigPath = "$exePath.sig"

    if (-not $enLigne.ContainsKey($SigNom)) {
        # Notre signature dit "construit sur ce PC" : jamais sur un fichier venu d'ailleurs.
        if ($exeEnLigne -and (-not (Test-Path $exeConstruit) -or (Get-FileHash $exeConstruit).Hash -ne (Get-FileHash $exeRelu).Hash)) {
            throw "Un envoi a ete coupe : l'exe en ligne n'a pas de signature, et ce n'est pas celui construit sur ce PC. Retire-le, puis recommence :`n  gh release delete-asset $Tag $ExeNom --repo $Repo --yes"
        }
        $keyPath = Join-Path $Principal "secrets\tauri-updater.key"
        if (-not (Test-Path $keyPath)) {
            throw "Cle privee Tauri introuvable : $keyPath"
        }

        $signPwd = if ($envMap.ContainsKey("TAURI_SIGNING_PRIVATE_KEY_PASSWORD")) {
            $envMap["TAURI_SIGNING_PRIVATE_KEY_PASSWORD"]
        } else {
            ""
        }

        Write-Host "==> Signature Ed25519 du binaire" -ForegroundColor Cyan
        # On unset l'env TAURI_SIGNING_PRIVATE_KEY (s'il pointe sur un chemin
        # dans .env) pour ne pas override le flag -f.
        $oldKeyEnv = $env:TAURI_SIGNING_PRIVATE_KEY
        Remove-Item Env:\TAURI_SIGNING_PRIVATE_KEY -ErrorAction SilentlyContinue
        try {
            Push-Location $launcherDir
            try {
                $signArgs = @("signer", "sign", "-f", $keyPath)
                if ($signPwd) { $signArgs += @("-p", $signPwd) }
                $signArgs += $exePath
                & pnpm exec tauri @signArgs
                if ($LASTEXITCODE -ne 0) {
                    throw "tauri signer sign failed (code $LASTEXITCODE)."
                }
            } finally {
                Pop-Location
            }
        } finally {
            if ($oldKeyEnv) { $env:TAURI_SIGNING_PRIVATE_KEY = $oldKeyEnv }
        }
        if (-not (Test-Path $sigPath)) {
            throw "Signature pas generee : $sigPath introuvable."
        }
    }

    # ---------------------------------------------------------------
    # 3. GitHub Release (upload .exe + .sig)
    # ---------------------------------------------------------------
    # PowerShell 5.1 casse les guillemets passes a un programme.
    $Notes = $Notes.Trim() -replace '"', "'"
    $title = "Launcher $Tag"
    if ($Notes) {
        $title = "Launcher $Tag - $($Notes.Substring(0, [Math]::Min(40, $Notes.Length)))..."
    }

    Write-Host "==> GitHub Release $Tag" -ForegroundColor Cyan
    # Notes JAMAIS vides : un `--notes ""` fait echouer gh avec
    # "flag needs an argument" (PowerShell n'envoie pas la string vide comme
    # argument distinct au binaire natif). On retombe sur le titre par defaut.
    $notesText = if ($Notes) { $Notes } else { "Launcher $Tag" }
    $envoi = @()
    if (-not $exeEnLigne) { $envoi += $exePath }
    if (-not $enLigne.ContainsKey($SigNom)) { $envoi += $sigPath }
    # La version Mac partage ce tag : si elle est passee avant, la release existe
    # et on y ajoute l'exe. --latest : le bouton "Telecharger le launcher" de
    # Discord ouvre releases/latest.
    if ($rel) {
        if ($envoi.Count) {
            & gh release upload $Tag @envoi --repo $Repo
            if ($LASTEXITCODE -ne 0) { throw "gh release upload en echec : relance la meme commande, elle reprendra." }
        }
        & gh release edit $Tag --repo $Repo --latest
        if ($LASTEXITCODE -ne 0) { Write-Host "    Etiquette Latest non posee : gh release edit $Tag --repo $Repo --latest" -ForegroundColor Yellow }
    } else {
        & gh release create $Tag @envoi --repo $Repo --target $main --title $title "--notes=$notesText" --latest
        if ($LASTEXITCODE -ne 0) { throw "gh release create en echec : relance la meme commande." }
    }

    # Ce que les joueurs telechargeront, controle comme leur launcher le fera.
    if (-not $exeEnLigne) { Invoke-WebRequest -Uri $Url -OutFile $exeRelu -UseBasicParsing }
    Invoke-WebRequest -Uri "$Url.sig" -OutFile $sigRelue -UseBasicParsing
    $sigContent = [IO.File]::ReadAllText($sigRelue).Trim()
    if (-not (Test-Signature $exeRelu $sigContent $conf.plugins.updater.pubkey)) {
        throw "L'exe en ligne et sa signature ne vont pas ensemble : les launchers refuseraient la mise a jour. Rien n'est declare a l'API, monte la version."
    }
    Write-Host "    ok, l'exe en ligne et sa signature vont ensemble"

    # ---------------------------------------------------------------
    # 4. POST /v1/admin/releases via manifest-uploader
    # ---------------------------------------------------------------
    # Seul compte ce que l'API propose ensuite (201, ou 409 si deja faite).
    $out = ""
    if (-not $la -or $la.version -ne $Version) {
        Write-Host "==> POST $ApiUrl/admin/releases" -ForegroundColor Cyan
        $out = Invoke-Native { & $uploader --api $ApiUrl release --version $Version --target $Target --channel $Channel --url $Url --signature $sigContent "--notes=$notesText" }
        $la = Get-Proposee
    }
    if (-not $la -or $la.version -ne $Version) {
        throw "Declaration refusee (401 : reconnexion Microsoft dans le launcher). L'exe est en ligne : relance la meme commande, elle reprendra ici.`n$out"
    }
    if ($la.url -ne $Url -or $la.signature -ne $sigContent) {
        throw "$Target $Version est deja declare avec un autre fichier : supprime cette ligne (DELETE /v1/admin/releases/:id) ou monte la version."
    }
    Remove-Item $dossier -Recurse -Force

    Write-Host ""
    Write-Host "============================================================" -ForegroundColor Green
    Write-Host "  Launcher $Tag publie -- isCurrent pour $Target" -ForegroundColor Green
    Write-Host "  URL : $Url" -ForegroundColor Green
    Write-Host "============================================================" -ForegroundColor Green
} finally {
    Pop-Location
}

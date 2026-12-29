# publish-launcher-mac.ps1
#
# Publie la version Mac du launcher, construite par GitHub Actions (.github/workflows/launcher-mac.yml) :
# un .dmg pour les Mac M1 et plus recents, un pour les Mac Intel. La cle de mise a jour ne quitte pas ce
# PC : la machine GitHub construit ; ce script telecharge, controle, signe les deux archives, ajoute les
# fichiers a la release vX.Y.Z (la MEME que Windows) puis declare darwin-aarch64 et darwin-x86_64 a l'API.
#
# Avant : le code est sur origin/main en version X.Y.Z, et la fabrication est verte :
#   gh workflow run launcher-mac.yml --repo OMZBRK/reborn-roleplay --ref main
# Rouge parce que GitHub n'avait pas de Mac a preter : si seule l'ouverture sur M1 manque, la fabrication est reprise quand
# meme, et -M1Essaye est exige pour publier. Sinon : gh run rerun <id> --repo ... --failed (3 jours au plus).
# Pre-requis : gh connecte, secrets/ et .env, manifest-uploader compile, session staff Microsoft dans le
# launcher.
#
# Usage :
#   .\scripts\publish-launcher-mac.ps1 -Version 0.4.2 -Apercu        # telecharge et controle, c'est tout
#   .\scripts\publish-launcher-mac.ps1 -Version 0.4.2 -Notes "..."
#
# -Apercu : ni signature, ni envoi, ni declaration.
# -M1Essaye : le .dmg "M1 et plus recent" de CETTE fabrication s'est ouvert sur un vrai Mac M1 (demande seulement si GitHub
#   n'a pas pu l'ouvrir).
# Relancable : ce qui est deja en ligne et identique est saute ; un fichier different arrete tout. S'il y a eu
# plusieurs fabrications, celle dont les fichiers sont deja en ligne est reprise.

param(
    [Parameter(Mandatory=$true)][ValidatePattern('^\d+\.\d+\.\d+$')][string]$Version,
    [string]$Notes = "",
    [switch]$Apercu,
    [switch]$M1Essaye
)

$ErrorActionPreference = "Stop"
# PowerShell 5.1 : la barre de progression ralentit enormement Invoke-WebRequest.
$ProgressPreference = "SilentlyContinue"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$Repo = "OMZBRK/reborn-roleplay"
$ApiUrl = "https://api.reborn-rp.com/v1"
$Tag = "v$Version"
$EnLigne = "https://github.com/$Repo/releases/download/$Tag"
$RepoRoot = Split-Path -Parent $PSScriptRoot
# Copie de travail (git worktree) : .env, secrets/ et l'uploader compile vivent dans le dossier principal.
$Principal = $RepoRoot
if (-not (Test-Path (Join-Path $RepoRoot "secrets"))) {
    $commun = & git -C $RepoRoot rev-parse --path-format=absolute --git-common-dir
    if ($commun) { $Principal = Split-Path -Parent $commun }
}
$Uploader = Join-Path $Principal "packages\manifest-uploader\target\release\manifest-uploader.exe"
$Cle = Join-Path $Principal "secrets\tauri-updater.key"
$CleManifest = Join-Path $Principal "secrets\manifest_ed25519_public.hex"
$EnvFile = Join-Path $Principal ".env"
$Tar = "$env:SystemRoot\System32\tar.exe"   # pas le tar de Git, qui lit "C:" comme un nom de machine

function Step($msg) { Write-Host "==> $msg" -ForegroundColor Cyan }
function Invoke-Native([scriptblock]$cmd) {
    $prev = $ErrorActionPreference; $ErrorActionPreference = "Continue"
    try { $out = & $cmd 2>&1 | ForEach-Object { "$_" } | Out-String } finally { $ErrorActionPreference = $prev }
    return $out
}
# Notre cle publique est-elle dans le programme ? D'un seul bloc (Mac M1), ou en huit morceaux de 8 caracteres
# cote a cote dans le code (Mac Intel : le compilateur la decoupe).
function Test-CleInscrite([byte[]]$octets, [string]$cle) {
    $b = [Text.Encoding]::GetEncoding(28591).GetString($octets)
    $o = [StringComparison]::Ordinal
    if ($b.IndexOf($cle, $o) -ge 0) { return $true }
    $morceaux = @(0..7 | ForEach-Object { $cle.Substring($_ * 8, 8) })
    $i = $b.IndexOf($morceaux[0], $o)
    while ($i -ge 0) {
        $d = [Math]::Max(0, $i - 256)
        $zone = $b.Substring($d, [Math]::Min(520, $b.Length - $d))
        if (-not @($morceaux | Where-Object { $zone.IndexOf($_, $o) -lt 0 }).Count) { return $true }
        $i = $b.IndexOf($morceaux[0], $i + 1, $o)
    }
    return $false
}
function Get-Sha($f) { (Get-FileHash $f -Algorithm SHA256).Hash.ToLower() }
# Lecture de l'API GitHub. $null = 404 ; toute autre panne arrete le script.
function Get-GitHub([string]$chemin) {
    $prev = $ErrorActionPreference; $ErrorActionPreference = "Continue"
    try { $out = (& gh api $chemin 2>$null) -join "`n" } finally { $ErrorActionPreference = $prev }
    if ($LASTEXITCODE -eq 0) { return ($out | ConvertFrom-Json) }
    if ($out -match '"status":\s*"404"') { return $null }
    throw "GitHub ne repond pas (gh auth status ?) : $chemin`n$out"
}
function Get-Fichier([string]$chemin, [string]$ref) {
    $f = Get-GitHub "repos/$Repo/contents/${chemin}?ref=$ref"
    if (-not $f) { throw "Absent de $ref : $chemin" }
    return [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($f.content))
}
# Empreinte git du dossier apps/launcher : la meme = exactement le meme code.
function Get-Empreinte([string]$ref) {
    $apps = Get-GitHub "repos/$Repo/contents/apps?ref=$ref"
    return ($apps | Where-Object { $_.name -eq "launcher" }).sha
}
# "verte" ; "m1" = tout est construit, teste et rassemble, seule l'ouverture sur M1 n'a jamais eu de machine ; $null = non.
function Get-EtatFabrication($r) {
    if ($r.status -ne "completed") { return $null }
    if ($r.conclusion -eq "success") { return "verte" }
    $jobs = @((Get-GitHub "repos/$Repo/actions/runs/$($r.id)/jobs?filter=latest&per_page=50").jobs)
    $ratees = @($jobs | Where-Object { $_.conclusion -ne "success" })
    # Jamais commencee : annulee, sans aucune etape. Une ouverture ratee pour de vrai a des etapes et reste bloquante.
    $autres = @($ratees | Where-Object {
        -not ($_.name -like "ouvrir (macos-*" -and $_.name -notlike "*intel*" -and $_.conclusion -eq "cancelled" -and -not @($_.steps | Where-Object { $_ }).Count)
    })
    $faites = @($jobs | Where-Object { $_.conclusion -eq "success" } | ForEach-Object { $_.name })
    $exigees = "tests", "construire (mac-m1-et-plus)", "construire (mac-intel)", "rassembler", "ouvrir (macos-15-intel)"
    if (-not $ratees.Count -or $autres.Count -or @($exigees | Where-Object { $faites -notcontains $_ }).Count) { return $null }
    # Une des deux ouvertures M1 (macos-15, macos-26) suffit.
    if (@($faites | Where-Object { $_ -like "ouvrir (macos-*" -and $_ -notlike "*intel*" }).Count) { return "verte" }
    return "m1"
}
# Ce que l'API propose vraiment a un Mac (route publique, sans jeton). $null = rien.
function Get-Proposee([string]$arch, [string]$depuis) {
    $r = Invoke-WebRequest -UseBasicParsing -Uri "$ApiUrl/launcher/update?current=$depuis&target=darwin&arch=$arch"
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

foreach ($f in @($Cle, $CleManifest, $Uploader, $EnvFile)) { if (-not (Test-Path $f)) { throw "Absent : $f" } }

# ---- 1. Le code de origin/main, puis sa fabrication de publication
Step "Code de origin/main"
$main = (Get-GitHub "repos/$Repo/commits/main").sha
$conf = Get-Fichier "apps/launcher/src-tauri/tauri.conf.json" $main | ConvertFrom-Json
$versions = [ordered]@{
    "package.json"    = (Get-Fichier "apps/launcher/package.json" $main | ConvertFrom-Json).version
    "tauri.conf.json" = $conf.version
    "Cargo.toml"      = [regex]::Match((Get-Fichier "apps/launcher/src-tauri/Cargo.toml" $main), '(?m)^version\s*=\s*"([^"]+)"').Groups[1].Value
    "Cargo.lock"      = [regex]::Match((Get-Fichier "apps/launcher/src-tauri/Cargo.lock" $main), 'name = "launcher"\r?\nversion = "([^"]+)"').Groups[1].Value
}
foreach ($f in $versions.Keys) {
    if ($versions[$f] -ne $Version) { throw "Sur origin/main, $f est en $($versions[$f]), attendu $Version : monte la version et pousse d'abord." }
}
$empreinte = Get-Empreinte $main
Write-Host "    $($main.Substring(0,8)), version $Version"

$relance = "gh workflow run launcher-mac.yml --repo $Repo --ref main"
$runs = Get-GitHub "repos/$Repo/actions/workflows/launcher-mac.yml/runs?branch=main&event=workflow_dispatch&per_page=10"
# Un commit de docs arrive depuis ne change pas le launcher : la fabrication reste bonne.
$fabrications = @($runs.workflow_runs | Where-Object {
    $_ -and $_.event -eq "workflow_dispatch" -and $_.head_branch -eq "main" -and
    ($_.head_sha -eq $main -or (Get-Empreinte $_.head_sha) -eq $empreinte)
})
$etats = @{}
foreach ($f in $fabrications) { $etats["$($f.id)"] = Get-EtatFabrication $f }
$vertes = @($fabrications | Where-Object { $etats["$($_.id)"] })
if (-not $vertes.Count) {
    $r = $fabrications | Select-Object -First 1
    if (-not $r) { throw "Aucune fabrication de publication pour ce code. Lance-la, attends le vert, puis recommence :`n  $relance" }
    if ($r.status -ne "completed") { throw "La fabrication $($r.id) n'est pas finie. Attends le vert, puis recommence :`n  gh run watch $($r.id) --repo $Repo --exit-status" }
    throw @"
La fabrication $($r.id) n'est pas verte : $($r.html_url)
Si GitHub n'avait pas de Mac a preter, refais seulement ce qui manque (3 jours au plus), attends le vert, puis recommence :
  gh run rerun $($r.id) --repo $Repo --failed
Sinon, corrige, pousse sur main, puis :
  $relance
"@
}
# Relancee depuis, par exemple apres un reglage change : ne pas reprendre l'ancienne sans le dire.
$derniere = $fabrications[0]
if ($derniere.id -ne $vertes[0].id) {
    Write-Host "    Attention : la fabrication $($derniere.id), plus recente, n'est pas verte. Celle d'avant est reprise." -ForegroundColor Yellow
}

# Processeur = octet 4 de l'en-tete Mach-O : 12 = Apple Silicon, 7 = Intel.
$Macs = @(
    [pscustomobject]@{ Arch = "aarch64"; Octet = 12; Dmg = "RebornLauncher_${Version}_mac-m1-et-plus.dmg"; Signature = "" },
    [pscustomobject]@{ Arch = "x86_64";  Octet = 7;  Dmg = "RebornLauncher_${Version}_mac-intel.dmg"; Signature = "" }
)
foreach ($m in $Macs) { $m | Add-Member Tgz "RebornLauncher_${Version}_$($m.Arch).app.tar.gz" }

# ---- 2. La release deja en ligne (lecture seule)
Step "Release $Tag"
$rel = Get-GitHub "repos/$Repo/releases/tags/$Tag"
$assets = @{}
if ($rel) {
    # Meme numero = meme code : ce que Windows a publie sous ce tag doit etre le meme launcher.
    if ((Get-Empreinte $Tag) -ne $empreinte) { throw "apps/launcher differe entre $Tag et origin/main : monte la version des deux systemes." }
    $noms = @($Macs | ForEach-Object { $_.Dmg; $_.Tgz; "$($_.Tgz).sig" })
    # Envoi coupe : GitHub garde un fichier incomplet, sans empreinte, qui bloque son nom.
    $coupes = @($rel.assets | Where-Object { $_ -and $_.state -ne "uploaded" -and $noms -contains $_.name })
    if ($coupes.Count) {
        throw "Un envoi a ete coupe, il reste un fichier incomplet en ligne. Retire-le, puis recommence :`n$(($coupes | ForEach-Object { "  gh release delete-asset $Tag $($_.name) --repo $Repo --yes" }) -join "`n")"
    }
    foreach ($a in $rel.assets) { $assets[$a.name] = $a.digest }
    Write-Host "    $($assets.Count) fichier(s) en ligne"
} else { Write-Host "    a creer" }

# ---- 3. Telechargement : la fabrication la plus recente, ou celle dont des fichiers sont deja en ligne
$run = $null
foreach ($r in $vertes) {
    Step "Fabrication $($r.id) (commit $($r.head_sha.Substring(0,8)))"
    $Dossier = Join-Path $env:TEMP "reborn-launcher-mac-$Version-$($r.id)"
    $Sommes = Join-Path $Dossier "SHA256.txt"
    if (-not (Test-Path $Sommes)) {
        if (Test-Path $Dossier) { Remove-Item $Dossier -Recurse -Force }
        $out = Invoke-Native { gh run download $r.id --repo $Repo --name publication --dir $Dossier }
        if ($LASTEXITCODE -ne 0) { throw "Telechargement en echec. Reseau : recommence. Plus de 7 jours : GitHub a efface les fichiers, refabrique ($relance), ou monte la version si des fichiers Mac sont deja en ligne.`n$out" }
    }
    $attendues = @{}
    Get-Content $Sommes | ForEach-Object { if ($_ -match '^([0-9a-f]{64})\s+\*?(.+)$') { $attendues[$Matches[2].Trim()] = $Matches[1] } }
    $autres = @($attendues.Keys | Where-Object { $assets.ContainsKey($_) -and $assets[$_] -ne "sha256:$($attendues[$_])" })
    if (-not $autres.Count) { $run = $r; break }
    Write-Host "    pas la bonne : $($autres -join ', ') en ligne vient d'une autre fabrication"
    Remove-Item $Dossier -Recurse -Force
}
if (-not $run) {
    throw "Les fichiers Mac deja en ligne ne viennent d'aucune fabrication de ce code. Ne pas les ecraser (la signature declaree ne correspondrait plus) : monte la version."
}

$sansM1 = $etats["$($run.id)"] -eq "m1"
if ($sansM1 -and -not $Apercu -and -not $M1Essaye) {
    throw "GitHub n'avait pas de Mac M1 pour ouvrir cette version. Essaie d'abord le fichier M1 sur un vrai Mac ($Dossier), puis relance la meme commande avec -M1Essaye."
}

$hex = [IO.File]::ReadAllText($CleManifest).Trim()
foreach ($m in $Macs) {
    foreach ($nom in @($m.Dmg, $m.Tgz)) {
        $f = Join-Path $Dossier $nom
        if (-not (Test-Path $f)) { throw "Absent de la fabrication : $nom" }
        if ($attendues[$nom] -ne (Get-Sha $f)) { throw "$nom : somme SHA-256 differente, telechargement abime. Supprime $Dossier et recommence." }
    }
    # Format exige par la mise a jour sur Mac : tout sous RebornLauncher.app/, aucun fichier ._* d'Apple.
    $tgz = Join-Path $Dossier $m.Tgz
    $liste = @(& $Tar -tzf $tgz)
    if ($LASTEXITCODE -ne 0 -or $liste[0] -ne "RebornLauncher.app/") { throw "$($m.Tgz) : archive illisible ou mal rangee." }
    if (@($liste | Where-Object { $_ -notlike "RebornLauncher.app/*" -or $_ -match '(^|/)\._' }).Count) { throw "$($m.Tgz) : entree interdite." }
    # Les valeurs inscrites viennent des reglages GitHub : la cle du manifest doit etre la NOTRE.
    $x = Join-Path $Dossier "extrait"
    New-Item -ItemType Directory -Force $x | Out-Null
    & $Tar -xzf $tgz -C $x "RebornLauncher.app/Contents/MacOS/launcher"
    if ($LASTEXITCODE -ne 0) { throw "$($m.Tgz) : programme introuvable." }
    $octets = [IO.File]::ReadAllBytes((Join-Path $x "RebornLauncher.app\Contents\MacOS\launcher"))
    Remove-Item $x -Recurse -Force
    if ($octets[4] -ne $m.Octet) { throw "$($m.Tgz) : ce n'est pas le bon processeur." }
    if (-not (Test-CleInscrite $octets $hex)) {
        throw "$($m.Tgz) n'a pas notre cle publique de manifest : relance scripts/regler-secrets-github.ps1, puis la fabrication."
    }
    Write-Host ("    ok {0} ({1:N1} Mo) et sa mise a jour ({2:N1} Mo)" -f $m.Dmg, ((Get-Item (Join-Path $Dossier $m.Dmg)).Length / 1MB), ((Get-Item $tgz).Length / 1MB))
}

Step "Mise a jour proposee aujourd'hui par l'API"
foreach ($m in $Macs) {
    $la = Get-Proposee $m.Arch "0.0.0"
    Write-Host "    darwin-$($m.Arch) : $(if ($la) { $la.version } else { 'rien' })"
    if ($la -and [version]$la.version -gt [version]$Version) { throw "darwin-$($m.Arch) propose deja $($la.version), plus recent que $Version." }
}
if ($Apercu) {
    Write-Host "-Apercu : rien n'est signe, envoye ni declare. Fichiers a essayer : $Dossier" -ForegroundColor Yellow
    if ($sansM1) { Write-Host "GitHub n'a pas pu ouvrir la version M1 : essai obligatoire sur un vrai Mac M1, puis -M1Essaye pour publier." -ForegroundColor Yellow }
    return
}

# ---- 4. Signature locale. Elle contient l'heure : celle deja en ligne est reprise, jamais refaite.
Step "Signature des mises a jour (cle locale)"
$mdp = ""
Get-Content $EnvFile | ForEach-Object {
    if ($_ -match '^\s*TAURI_SIGNING_PRIVATE_KEY_PASSWORD\s*=\s*(.*?)\s*$') { $mdp = $Matches[1].Trim('"') }
}
if (-not $mdp) { throw "TAURI_SIGNING_PRIVATE_KEY_PASSWORD absent du .env." }
$cli = Join-Path $RepoRoot "apps\launcher"
if (-not (Test-Path (Join-Path $cli "node_modules"))) { $cli = Join-Path $Principal "apps\launcher" }
foreach ($m in $Macs) {
    $tgz = Join-Path $Dossier $m.Tgz
    $sig = "$tgz.sig"
    if ($assets.ContainsKey("$($m.Tgz).sig")) {
        Invoke-WebRequest -Uri "$EnLigne/$($m.Tgz).sig" -OutFile $sig -UseBasicParsing
    } elseif (-not (Test-Path $sig)) {
        $avant = @{ cle = $env:TAURI_SIGNING_PRIVATE_KEY; mdp = $env:TAURI_SIGNING_PRIVATE_KEY_PASSWORD }
        # -f est refuse si TAURI_SIGNING_PRIVATE_KEY existe ; le mot de passe passe par l'environnement,
        # pas par la ligne de commande.
        Remove-Item Env:\TAURI_SIGNING_PRIVATE_KEY -ErrorAction SilentlyContinue
        $env:TAURI_SIGNING_PRIVATE_KEY_PASSWORD = $mdp
        Push-Location $cli
        try { $out = Invoke-Native { pnpm exec tauri signer sign -f $Cle $tgz }; $code = $LASTEXITCODE }
        finally {
            Pop-Location
            $env:TAURI_SIGNING_PRIVATE_KEY = $avant.cle
            $env:TAURI_SIGNING_PRIVATE_KEY_PASSWORD = $avant.mdp
        }
        if ($code -ne 0 -or -not (Test-Path $sig)) { throw "Signature en echec :`n$out" }
    }
    $m.Signature = [IO.File]::ReadAllText($sig).Trim()
    if (-not (Test-Signature $tgz $m.Signature $conf.plugins.updater.pubkey)) {
        Remove-Item $sig -Force   # sinon le prochain essai la reprendrait
        $suite = ""
        # Signature arrivee seule avant une coupure : elle peut venir d'une autre fabrication.
        if ($assets.ContainsKey("$($m.Tgz).sig") -and -not $assets.ContainsKey($m.Tgz)) {
            $suite = " Celle en ligne est restee d'un envoi coupe : retire-la, puis recommence :`n  gh release delete-asset $Tag $($m.Tgz).sig --repo $Repo --yes"
        }
        throw "$($m.Tgz) : signature refusee par la cle publique du launcher, les Mac refuseraient la mise a jour.$suite"
    }
    Write-Host "    ok $($m.Tgz).sig"
}

# ---- 5. Release GitHub : la meme que Windows, jamais d'ecrasement
Step "Release GitHub $Tag"
$texte = $Notes.Trim() -replace '"', "'"     # PowerShell 5.1 casse les guillemets passes a un programme
if (-not $texte) { $texte = "Launcher $Tag" }
$envoi = @()
foreach ($m in $Macs) {
    foreach ($nom in @($m.Dmg, $m.Tgz, "$($m.Tgz).sig")) {
        if ($assets.ContainsKey($nom)) { Write-Host "    deja en ligne : $nom" } else { $envoi += (Join-Path $Dossier $nom) }
    }
}
if (-not $rel) {
    $out = Invoke-Native { gh release create $Tag @envoi --repo $Repo --target $run.head_sha --title "Launcher $Tag" "--notes=$texte" --latest }
    if ($LASTEXITCODE -ne 0) { throw "gh release create en echec :`n$out" }
} else {
    if ($envoi.Count) {
        $out = Invoke-Native { gh release upload $Tag @envoi --repo $Repo }
        if ($LASTEXITCODE -ne 0) { throw "gh release upload en echec (relance ce script, il reprendra) :`n$out" }
    }
    # Le bouton Discord ouvre releases/latest : la release du launcher garde l'etiquette.
    $out = Invoke-Native { gh release edit $Tag --repo $Repo --latest }
    if ($LASTEXITCODE -ne 0) { Write-Host "    Etiquette Latest non posee : gh release edit $Tag --repo $Repo --latest" -ForegroundColor Yellow }
}
foreach ($m in $Macs) {
    $tmp = Join-Path $Dossier "retour.tgz"
    Invoke-WebRequest -Uri "$EnLigne/$($m.Tgz)" -OutFile $tmp -UseBasicParsing
    $retour = Get-Sha $tmp; Remove-Item $tmp -Force
    if ($retour -ne $attendues[$m.Tgz]) { throw "$($m.Tgz) : le fichier en ligne differe du fichier signe. Rien n'est declare a l'API." }
}

# ---- 6. API : une declaration par processeur. Seul compte ce qu'elle propose ensuite (201, ou 409 si deja faite).
foreach ($m in $Macs) {
    $cible = "darwin-$($m.Arch)"
    $url = "$EnLigne/$($m.Tgz)"
    $la = Get-Proposee $m.Arch "0.0.0"
    if ($la -and $la.version -eq $Version) { $out = "" }
    else {
        Step "Declaration $cible"
        $out = Invoke-Native { & $Uploader --api $ApiUrl release --version $Version --target $cible --channel stable --url $url --signature $m.Signature "--notes=$texte" }
        $la = Get-Proposee $m.Arch "0.0.0"
    }
    if (-not $la -or $la.version -ne $Version) {
        throw "Declaration $cible refusee (401 : reconnexion Microsoft dans le launcher ; puis relance ce script, il reprendra ici) :`n$out"
    }
    if ($la.url -ne $url -or $la.signature -ne $m.Signature) {
        throw "$cible $Version est deja declare avec un autre fichier : supprime cette ligne (DELETE /v1/admin/releases/:id) ou monte la version."
    }
    if (Get-Proposee $m.Arch $Version) { throw "$cible : l'API propose une mise a jour a un launcher deja en $Version." }
    Write-Host "    ok $cible"
}
Remove-Item $Dossier -Recurse -Force

Write-Host ""
Write-Host "Launcher Mac $Tag publie. A donner aux joueurs :" -ForegroundColor Green
Write-Host "  Mac M1 et plus recent : $EnLigne/$($Macs[0].Dmg)" -ForegroundColor Green
Write-Host "  Mac Intel             : $EnLigne/$($Macs[1].Dmg)" -ForegroundColor Green

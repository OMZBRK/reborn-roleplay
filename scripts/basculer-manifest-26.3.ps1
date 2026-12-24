# basculer-manifest-26.3.ps1
#
# Bascule UNIQUE du modpack de 26.2 a 26.3 (docs/operations/BASCULE_26.3.md).
# publish-mod-manifest.ps1 ne remplace qu'un mod a la fois ; ici tout change
# ensemble : 21 mods tiers, les 3 mods Reborn, et l'arrivee de reborn-combat.
#
#   1. Base = dernier secrets/manifest-signed-v*.json (doit etre en 26.2)
#   2. Remplace chaque entree mods/, ajoute reborn-combat, garde les pistes OST
#   3. minecraftVersion = 26.3, minLauncherVersion = -LauncherVersion : un
#      launcher pas a jour affiche "mets a jour" au lieu de lancer 26.2
#   4. Signature + verification, release GitHub des 4 jars Reborn, controle des
#      telechargements, puis POST (HTTP 201 exige)
#
# Usage :
#   .\scripts\basculer-manifest-26.3.ps1 -Combat <reborn-combat-x.y.z.jar> -Apercu
#   .\scripts\basculer-manifest-26.3.ps1 -Combat <reborn-combat-x.y.z.jar>
#
# -Apercu : ni signature, ni reseau, ni ecriture dans secrets/.
# A lancer APRES la publication du launcher -LauncherVersion, serveur ferme.
# Les mods Reborn doivent etre deja construits (build/libs).

param(
    [Parameter(Mandatory=$true)][string]$Combat,
    [string]$ManifestVersion = "3.2.0",
    [string]$LauncherVersion = "0.4.0",
    [string]$Secrets,
    [switch]$Apercu
)

$ErrorActionPreference = "Stop"
# PowerShell 5.1 : la barre de progression ralentit enormement Invoke-WebRequest.
$ProgressPreference = "SilentlyContinue"
$RepoRoot = Split-Path -Parent $PSScriptRoot
# Copie de travail (git worktree) : secrets/ et l'uploader compile vivent dans le dossier principal.
$Principal = $RepoRoot
if (-not (Test-Path (Join-Path $RepoRoot "secrets"))) {
    $commun = & git -C $RepoRoot rev-parse --path-format=absolute --git-common-dir
    if ($commun) { $Principal = Split-Path -Parent $commun }
}
if (-not $Secrets) { $Secrets = Join-Path $Principal "secrets" }
$Uploader = Join-Path $Principal "packages\manifest-uploader\target\release\manifest-uploader.exe"
$SignerDir = Join-Path $RepoRoot "packages\manifest-signer"
if (-not (Test-Path (Join-Path $SignerDir "node_modules"))) { $SignerDir = Join-Path $Principal "packages\manifest-signer" }
$Repo = "OMZBRK/reborn-roleplay"
$Tag = "mods-v$ManifestVersion"
$Utf8NoBom = New-Object System.Text.UTF8Encoding($false)
function Step($msg) { Write-Host "==> $msg" -ForegroundColor Cyan }
function Invoke-Native([scriptblock]$cmd) {
    $prev = $ErrorActionPreference; $ErrorActionPreference = "Continue"
    try { $out = & $cmd 2>&1 | ForEach-Object { "$_" } | Out-String } finally { $ErrorActionPreference = $prev }
    return $out
}
function Get-Sha($f) { (Get-FileHash $f -Algorithm SHA256).Hash.ToLower() }

# 1. Base
$Base = Get-ChildItem $Secrets -Filter "manifest-signed-v*.json" | ForEach-Object {
    if ($_.Name -match '^manifest-signed-v(\d+\.\d+\.\d+)\.json$') { [pscustomobject]@{ File = $_; Version = [version]$Matches[1] } }
} | Sort-Object Version | Select-Object -Last 1
if (-not $Base) { throw "Aucun manifest signe dans $Secrets." }
$m = [IO.File]::ReadAllText($Base.File.FullName) | ConvertFrom-Json
if ($m.minecraftVersion -ne "26.2") { throw "Le manifest $($Base.Version) est en $($m.minecraftVersion) : la bascule est deja faite." }
if ([version]$ManifestVersion -le $Base.Version) { throw "Manifest $ManifestVersion <= base $($Base.Version)." }
$m.PSObject.Properties.Remove("signature")
Step "Base : $($Base.File.Name) ($(@($m.files).Count) fichiers)"

# 2. Jars Reborn
$Jars = @()
foreach ($mod in "mod-hud", "mod-ost", "mod-integrity") {
    $dir = Join-Path $RepoRoot "minecraft\$mod"
    $v = ((Get-Content (Join-Path $dir "gradle.properties") | Where-Object { $_ -match '^\s*mod_version\s*=' }) -replace '^\s*mod_version\s*=\s*', '').Trim()
    $name = "reborn-" + $mod.Substring(4)
    $jar = Join-Path $dir "build\libs\$name-$v.jar"
    if (-not (Test-Path $jar)) { throw "Jar absent : $jar (construis $mod d'abord)." }
    $Jars += [pscustomobject]@{ Prefix = "$name-"; Path = $jar }
}
if (-not (Test-Path $Combat)) { throw "Jar du combat absent : $Combat" }
if ((Split-Path $Combat -Leaf) -notmatch '^reborn-combat-\d+\.\d+\.\d+\.jar$') { throw "Nom inattendu : $Combat (attendu reborn-combat-x.y.z.jar)." }
$Jars += [pscustomobject]@{ Prefix = "reborn-combat-"; Path = (Resolve-Path $Combat).Path }

Add-Type -AssemblyName System.IO.Compression.FileSystem
foreach ($j in $Jars) {
    $zip = [IO.Compression.ZipFile]::OpenRead($j.Path)
    try {
        $e = $zip.GetEntry("fabric.mod.json"); if (-not $e) { throw "Pas un mod Fabric : $($j.Path)" }
        $r = New-Object IO.StreamReader($e.Open()); $meta = $r.ReadToEnd() | ConvertFrom-Json; $r.Close()
    } finally { $zip.Dispose() }
    if ("$($meta.depends.minecraft)" -notmatch '26\.3') { throw "$(Split-Path $j.Path -Leaf) ne cible pas 26.3 ($($meta.depends.minecraft))." }
}

# 3. Remplacement
$tiers = [IO.File]::ReadAllText((Join-Path $PSScriptRoot "modpack-26.3.json")) | ConvertFrom-Json
$new = @()
foreach ($t in $tiers) { $new += [pscustomobject]@{ Prefix = $t.prefix; Entry = [pscustomobject]@{ url = $t.url; path = "mods/$($t.file)"; size = $t.size; sha256 = $t.sha256; required = $t.required } } }
foreach ($j in $Jars) {
    $leaf = Split-Path $j.Path -Leaf
    $new += [pscustomobject]@{ Prefix = $j.Prefix; Entry = [pscustomobject]@{ url = "https://github.com/$Repo/releases/download/$Tag/$leaf"; path = "mods/$leaf"; size = (Get-Item $j.Path).Length; sha256 = (Get-Sha $j.Path); required = $true } }
}
$rest = @($m.files | Where-Object { $_.path -notlike "mods/*" })
$old = @($m.files | Where-Object { $_.path -like "mods/*" })
foreach ($o in $old) {
    $hit = @($new | Where-Object { $o.path.StartsWith("mods/" + $_.Prefix) })
    if ($hit.Count -ne 1) { throw "Mod en ligne sans remplacant 26.3 : $($o.path)" }
    if ($o.path -like "mods/reborn-*" -and $o.path -eq $hit[0].Entry.path) { throw "$($o.path) porte le meme numero que la version 26.2 : monte mod_version." }
    Write-Host ("    {0}  ->  {1}" -f $o.path.Substring(5), $hit[0].Entry.path.Substring(5))
}
$added = @($new | Where-Object { $p = $_.Prefix; -not ($old | Where-Object { $_.path.StartsWith("mods/$p") }) })
if ($added.Count -ne 1 -or $added[0].Prefix -ne "reborn-combat-") { throw "Ajouts inattendus : $($added.Prefix -join ', ')" }
Write-Host "    (nouveau)  ->  $($added[0].Entry.path.Substring(5))"
$m.files = @($new.Entry) + $rest
if (@($m.files).Count -ne $old.Count + 1 + $rest.Count) { throw "Nombre de fichiers incoherent." }

$now = [DateTime]::UtcNow
$now = New-Object DateTime($now.Year, $now.Month, $now.Day, $now.Hour, $now.Minute, 0, [DateTimeKind]::Utc)
$m.version = $ManifestVersion
$m.minecraftVersion = "26.3"
$m.minLauncherVersion = $LauncherVersion
$m.issuedAt = $now.ToString("yyyy-MM-ddTHH:mm:ss.000Z")
$m.expiresAt = $now.AddYears(1).ToString("yyyy-MM-ddTHH:mm:ss.000Z")
$json = $m | ConvertTo-Json -Depth 20
Step "Manifest $ManifestVersion : 26.3, launcher $LauncherVersion minimum, $(@($m.files).Count) fichiers"
if ($Apercu) {
    $f = Join-Path $env:TEMP "manifest-apercu-v$ManifestVersion.json"
    [IO.File]::WriteAllText($f, $json, $Utf8NoBom)
    Write-Host "-Apercu : rien n'est signe ni envoye. Fichier : $f" -ForegroundColor Yellow
    return
}

# 4. Signature
$Unsigned = Join-Path $Secrets "manifest-unsigned-v$ManifestVersion.json"
$Signed = Join-Path $Secrets "manifest-signed-v$ManifestVersion.json"
$tmpSigned = "$Signed.tmp"
[IO.File]::WriteAllText($Unsigned, $json, $Utf8NoBom)
Push-Location $SignerDir
try {
    & pnpm exec tsx src/cli.ts sign $Unsigned --key (Join-Path $Secrets "manifest_ed25519_private.pem") --out $tmpSigned
    if ($LASTEXITCODE -ne 0) { throw "Signature en echec" }
    & pnpm exec tsx src/cli.ts verify $tmpSigned --pub (Join-Path $Secrets "manifest_ed25519_public.pem")
    if ($LASTEXITCODE -ne 0) { throw "Verification de la signature en echec" }
} finally { Pop-Location }

# 5. Release et controle de TOUS les telechargements avant le POST
if (-not (Test-Path $Uploader)) { throw "manifest-uploader absent : $Uploader (cargo build --release)." }
Step "Release GitHub $Tag"
$paths = $Jars.Path
$out = Invoke-Native { gh release create $Tag @paths --repo $Repo --title "Mods $ManifestVersion (Minecraft 26.3)" --notes "Passage en Minecraft 26.3 et Reborn Combat" }
if ($LASTEXITCODE -ne 0) { throw "gh release create en echec :`n$out" }
foreach ($e in $new.Entry) {
    $tmp = Join-Path $env:TEMP "reborn-bascule.jar"
    Invoke-WebRequest -Uri $e.url -OutFile $tmp -UseBasicParsing
    $sha = Get-Sha $tmp; Remove-Item $tmp -Force
    if ($sha -ne $e.sha256) { throw "$($e.path) : sha256 $sha, attendu $($e.sha256). Manifest NON poste." }
    Write-Host "    ok $($e.path)"
}
# Le nom definitif n'existe qu'ici : un echec plus haut laisse le manifest 26.2 comme base.
Move-Item $tmpSigned $Signed -Force

Step "POST du manifest $ManifestVersion"
$out = Invoke-Native { & $Uploader manifest --file $Signed }
$status = ($out -split "`n" | Where-Object { $_ -match '^HTTP \d+' } | Select-Object -First 1)
if ($status -notmatch '^HTTP 201') {
    throw "POST du manifest : $status`n$out`nLa release est en ligne et le manifest signe pret : une fois la cause corrigee, relancer seulement :`n  & '$Uploader' manifest --file '$Signed'"
}
Write-Host "Modpack 26.3 en production (manifest $ManifestVersion)." -ForegroundColor Green

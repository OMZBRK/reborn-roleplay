# publier-jars-manifest.ps1
#
# Publie UN OU PLUSIEURS jars deja construits dans le manifest signe des joueurs,
# en une seule version. A utiliser quand des mods doivent partir ENSEMBLE, ou
# pour reborn-combat, qui n'a pas de dossier minecraft/<mod> (il sort de
# tools/combat-adapter). Pour un seul mod du depot : publish-mod-manifest.ps1.
#
#   1. Base = dernier secrets/manifest-signed-v*.json, version +1
#   2. Chaque jar remplace L'UNIQUE entree mods/<nom>-* du meme mod ; tout le
#      reste du manifest est garde tel quel, dans le meme ordre. Un mod qui
#      n'est pas encore dans le manifest doit etre nomme par -Ajouter <id>
#   3. Signature + verification, release GitHub, controle des telechargements,
#      puis POST (HTTP 201 exige)
#
# Usage :
#   .\scripts\publier-jars-manifest.ps1 -Jars a.jar,b.jar -Notes "..." -Apercu
#   .\scripts\publier-jars-manifest.ps1 -Jars a.jar,b.jar -Notes "..."
#   .\scripts\publier-jars-manifest.ps1 -Jars a.jar,neuf.jar -Ajouter neuf -Notes "..."
#
# -Apercu : ni signature, ni reseau, ni ecriture dans secrets/.

param(
    [Parameter(Mandatory=$true)][string[]]$Jars,
    [Parameter(Mandatory=$true)][string]$Notes,
    [string]$ManifestVersion,
    # Accepte un jar plus de 1,5 fois plus lourd que celui en ligne.
    [switch]$AllowSizeJump,
    # Identifiants (fabric.mod.json) des mods a livrer pour la premiere fois.
    [string[]]$Ajouter = @(),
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
$Secrets = Join-Path $Principal "secrets"
$Uploader = Join-Path $Principal "packages\manifest-uploader\target\release\manifest-uploader.exe"
$SignerDir = Join-Path $RepoRoot "packages\manifest-signer"
if (-not (Test-Path (Join-Path $SignerDir "node_modules"))) { $SignerDir = Join-Path $Principal "packages\manifest-signer" }
$Repo = "OMZBRK/reborn-roleplay"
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
if (-not $ManifestVersion) { $ManifestVersion = "{0}.{1}.{2}" -f $Base.Version.Major, $Base.Version.Minor, ($Base.Version.Build + 1) }
if ([version]$ManifestVersion -le $Base.Version) { throw "Manifest $ManifestVersion <= base $($Base.Version) : jamais re-POSTer une version existante." }
$m = [IO.File]::ReadAllText($Base.File.FullName) | ConvertFrom-Json
$m.PSObject.Properties.Remove("signature")
$Tag = "mods-v$ManifestVersion"
Step "Base : $($Base.File.Name) ($(@($m.files).Count) fichiers, Minecraft $($m.minecraftVersion))"

# 2. Jars : le nom et la cible sont lus dans fabric.mod.json, pas devines
Add-Type -AssemblyName System.IO.Compression.FileSystem
$avant = @($m.files | ForEach-Object { $_ | ConvertTo-Json -Compress })
$envoi = @()
$neufs = @()
foreach ($jar in $Jars) {
    if (-not (Test-Path $jar)) { throw "Jar absent : $jar" }
    $f = Get-Item $jar
    $zip = [IO.Compression.ZipFile]::OpenRead($f.FullName)
    try {
        $e = $zip.GetEntry("fabric.mod.json"); if (-not $e) { throw "Pas un mod Fabric : $($f.Name)" }
        $r = New-Object IO.StreamReader($e.Open()); $meta = $r.ReadToEnd() | ConvertFrom-Json; $r.Close()
    } finally { $zip.Dispose() }
    $mc = $m.minecraftVersion
    if ("$($meta.depends.minecraft)" -notmatch [regex]::Escape($mc)) { throw "$($f.Name) ne cible pas $mc ($($meta.depends.minecraft))." }
    if (-not $f.Name.StartsWith("$($meta.id)-")) { throw "$($f.Name) : le nom devrait commencer par $($meta.id)-" }

    $entrees = @($m.files | Where-Object { $_.path -like "mods/$($meta.id)-*" })
    if ($Ajouter -contains $meta.id) {
        if ($entrees.Count -ne 0) { throw "$($meta.id) est deja dans le manifest : retire -Ajouter $($meta.id)." }
        $e = [pscustomobject]@{
            url = "https://github.com/$Repo/releases/download/$Tag/$([uri]::EscapeDataString($f.Name))"
            path = "mods/$($f.Name)"; size = $f.Length; sha256 = Get-Sha $f.FullName; required = $true
        }
        $neufs += $e
        $envoi += [pscustomobject]@{ Path = $f.FullName; Entry = $e }
        Write-Host ("    nouveau  ->  {0}  ({1:N1} Mo)" -f $f.Name, ($f.Length / 1MB))
        continue
    }
    if ($entrees.Count -ne 1) { throw "Attendu 1 entree mods/$($meta.id)-* dans le manifest, trouve $($entrees.Count)." }
    $e = $entrees[0]
    # Meme nom = meme fichier pour le launcher et pour les caches : une version par contenu.
    if ($e.path -eq "mods/$($f.Name)") { throw "$($f.Name) est deja en ligne : monte sa version." }
    $ratio = $f.Length / [double]$e.size
    Write-Host ("    {0}  ->  {1}  ({2:N1} Mo, {3:+0.0;-0.0}%)" -f $e.path.Substring(5), $f.Name, ($f.Length / 1MB), (($ratio - 1) * 100))
    if ($ratio -gt 1.5 -and -not $AllowSizeJump) { throw "$($f.Name) pese $([math]::Round($ratio, 1)) fois la version en ligne : cherche l'intrus, ou -AllowSizeJump." }
    $e.path = "mods/$($f.Name)"
    $e.url = "https://github.com/$Repo/releases/download/$Tag/$([uri]::EscapeDataString($f.Name))"
    $e.size = $f.Length
    $e.sha256 = Get-Sha $f.FullName
    $envoi += [pscustomobject]@{ Path = $f.FullName; Entry = $e }
}
$apres = @($m.files | ForEach-Object { $_ | ConvertTo-Json -Compress })
$changes = 0
for ($i = 0; $i -lt $avant.Count; $i++) { if ($avant[$i] -ne $apres[$i]) { $changes++ } }
$remplaces = $Jars.Count - $neufs.Count
if ($changes -ne $remplaces -or $avant.Count -ne $apres.Count) { throw "Assert : $changes entrees changees (attendu $remplaces)." }
if ($neufs.Count -ne @($Ajouter).Count) { throw "Assert : $($neufs.Count) mod(s) neuf(s) pour -Ajouter $($Ajouter -join ', ')." }
if ($neufs.Count) { $m.files = @($m.files) + $neufs }

# Format identique a ce que Postgres renvoie (.000Z), cf. CLAUDE.md "Manifest signing".
$now = [DateTime]::UtcNow
$now = New-Object DateTime($now.Year, $now.Month, $now.Day, $now.Hour, $now.Minute, 0, [DateTimeKind]::Utc)
$m.version = $ManifestVersion
$m.issuedAt = $now.ToString("yyyy-MM-ddTHH:mm:ss.000Z")
$m.expiresAt = $now.AddYears(1).ToString("yyyy-MM-ddTHH:mm:ss.000Z")
$json = $m | ConvertTo-Json -Depth 20
Step "Manifest $ManifestVersion : $changes jar(s) remplace(s), $($neufs.Count) ajoute(s), $(@($m.files).Count) fichiers"
if ($Apercu) {
    $f = Join-Path $env:TEMP "manifest-apercu-v$ManifestVersion.json"
    [IO.File]::WriteAllText($f, $json, $Utf8NoBom)
    Write-Host "-Apercu : rien n'est signe ni envoye. Fichier : $f" -ForegroundColor Yellow
    return
}
if (-not (Test-Path $Uploader)) { throw "manifest-uploader absent : $Uploader (cargo build --release)." }

# 3. Signature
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

# 4. Release et controle de TOUS les telechargements avant le POST
Step "Release GitHub $Tag"
$chemins = @($envoi | ForEach-Object { $_.Path })   # toujours une liste : avec un seul jar, @chemins decoupait la chaine
# --latest=false : le bouton "Telecharger le launcher" de Discord ouvre releases/latest, pas une page de mods.
$out = Invoke-Native { gh release create $Tag @chemins --repo $Repo --title "Mods $ManifestVersion" --notes $Notes --latest=false }
if ($LASTEXITCODE -ne 0) { throw "gh release create en echec :`n$out" }
foreach ($j in $envoi) {
    $tmp = Join-Path $env:TEMP "reborn-publier.jar"
    Invoke-WebRequest -Uri $j.Entry.url -OutFile $tmp -UseBasicParsing
    $sha = Get-Sha $tmp; Remove-Item $tmp -Force
    if ($sha -ne $j.Entry.sha256) { throw "$($j.Entry.path) : sha256 $sha, attendu $($j.Entry.sha256). Manifest NON poste." }
    Write-Host "    ok $($j.Entry.path)"
}
# Le nom definitif n'existe qu'ici : un echec plus haut laisse l'ancien manifest comme base.
Move-Item $tmpSigned $Signed -Force

Step "POST du manifest $ManifestVersion"
$out = Invoke-Native { & $Uploader manifest --file $Signed }
$status = ($out -split "`n" | Where-Object { $_ -match '^HTTP \d+' } | Select-Object -First 1)
if ($status -notmatch '^HTTP 201') {
    throw "POST du manifest : $status`n$out`nLa release est en ligne et le manifest signe pret : une fois la cause corrigee (401 -> reconnexion Microsoft dans le launcher, launcher ferme), relancer seulement :`n  & '$Uploader' manifest --file '$Signed'"
}
Write-Host "Manifest $ManifestVersion en production." -ForegroundColor Green

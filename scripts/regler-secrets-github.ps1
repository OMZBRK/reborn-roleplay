# regler-secrets-github.ps1
#
# Pose sur GitHub les valeurs inscrites dans le launcher Mac a sa construction
# (.github/workflows/launcher-mac.yml). A lancer une fois, puis a chaque changement
# d'adresse de serveur, d'identifiant ou de cle publique. N'affiche aucune valeur.
#
#   variables (publiques par nature) : MANIFEST_PUBLIC_KEY_HEX, MS_CLIENT_ID, DISCORD_CLIENT_ID
#   secrets   (masques dans les journaux) : adresses et ports des deux serveurs
#
# La cle privee de mise a jour et les jetons ne partent JAMAIS d'ici.
#
# Usage :
#   .\scripts\regler-secrets-github.ps1 -Apercu    # verifie que tout est la, n'envoie rien
#   .\scripts\regler-secrets-github.ps1

param([switch]$Apercu)

$ErrorActionPreference = "Stop"
$Repo = "OMZBRK/reborn-roleplay"
$RepoRoot = Split-Path -Parent $PSScriptRoot
# Copie de travail (git worktree) : .env et secrets/ vivent dans le dossier principal.
$Principal = $RepoRoot
if (-not (Test-Path (Join-Path $RepoRoot "secrets"))) {
    $commun = & git -C $RepoRoot rev-parse --path-format=absolute --git-common-dir
    if ($commun) { $Principal = Split-Path -Parent $commun }
}
$Variables = @("MANIFEST_PUBLIC_KEY_HEX", "MS_CLIENT_ID", "DISCORD_CLIENT_ID")
$Secrets = @("REBORN_SERVER_HOST", "REBORN_SERVER_PORT", "REBORN_SERVER_DEV_HOST", "REBORN_SERVER_DEV_PORT")

$valeurs = @{}
Get-Content (Join-Path $Principal ".env") | ForEach-Object {
    if ($_ -match '^\s*([A-Z_]+)\s*=\s*(.*?)\s*$') { $valeurs[$Matches[1]] = $Matches[2].Trim('"') }
}
# La cle qui signe vraiment le manifest, pas celle du .env (qui peut etre celle de dev).
$valeurs["MANIFEST_PUBLIC_KEY_HEX"] = [IO.File]::ReadAllText((Join-Path $Principal "secrets\manifest_ed25519_public.hex")).Trim()

# Tout verifier avant le premier envoi, sans jamais montrer une valeur.
$souci = @()
foreach ($n in $Variables + $Secrets) {
    $v = $valeurs[$n]
    if (-not $v) { $souci += "$n : absent du .env" }
    elseif ($v -match '[\s"#]') { $souci += "$n : espace, guillemet ou # dans la valeur" }
    elseif ($n -like "*_PORT" -and $v -notmatch '^\d{1,5}$') { $souci += "$n : un nombre est attendu" }
    elseif ($n -eq "MANIFEST_PUBLIC_KEY_HEX" -and $v -notmatch '^[0-9a-fA-F]{64}$') { $souci += "$n : 64 caracteres hexadecimaux attendus" }
}
if ($souci.Count) { throw "Rien n'a ete envoye :`n  $($souci -join "`n  ")" }

if ($Apercu) {
    Write-Host "-Apercu : les $($Variables.Count + $Secrets.Count) valeurs sont la et bien formees. Rien n'est envoye." -ForegroundColor Yellow
    return
}
foreach ($n in $Variables) {
    & gh variable set $n --repo $Repo --body $valeurs[$n]
    if ($LASTEXITCODE -ne 0) { throw "Variable $n non posee (gh auth status ?)." }
}
foreach ($n in $Secrets) {
    & gh secret set $n --repo $Repo --body $valeurs[$n]
    if ($LASTEXITCODE -ne 0) { throw "Secret $n non pose (gh auth status ?)." }
}
Write-Host "Reglages GitHub en place : la fabrication Mac peut etre lancee." -ForegroundColor Green

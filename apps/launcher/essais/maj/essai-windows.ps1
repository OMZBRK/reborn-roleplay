# Essai réel de la mise à jour automatique, sur un Windows de GitHub.
#
#   1. l'ancien launcher, posé par son installateur silencieux, se met à jour par son bouton « Installer » ;
#   2. installateur abîmé en route : l'ancien doit rester intact, se rouvrir, et réussir ensuite.
#
# Windows PowerShell 5.1 : garder ce fichier en UTF-8 AVEC BOM, sinon les accents sont mal lus.
# Usage : essai-windows.ps1 -Fichiers <dossier de fabriquer.sh> -Sortie <dossier rendu>
# Un contrôle raté est noté et la suite continue ; code 1 à la fin s'il y en a au moins un.
param(
    [Parameter(Mandatory = $true)][string]$Fichiers,
    [Parameter(Mandatory = $true)][string]$Sortie
)
$ErrorActionPreference = 'Stop'
if ($env:GITHUB_ACTIONS -ne 'true') { throw 'Réservé aux machines de GitHub : ce script remplace le launcher installé.' }
. (Join-Path $PSScriptRoot 'fenetre.ps1')

New-Item -ItemType Directory -Force $Sortie | Out-Null
$Fichiers = (Resolve-Path $Fichiers).Path
$Sortie = (Resolve-Path $Sortie).Path
$Travail = Join-Path $env:RUNNER_TEMP 'essai-maj'
New-Item -ItemType Directory -Force $Travail | Out-Null
$FichierMode = Join-Path $Travail 'mode.txt'
$Demandes = Join-Path $Sortie 'serveur.txt'
$Versions = Get-Content (Join-Path $Fichiers 'versions.json') -Raw | ConvertFrom-Json
$Ancienne = $Versions.ancienne
$Neuve = $Versions.neuve
$Dossier = Join-Path $env:LOCALAPPDATA 'RebornLauncher'
$Programme = Join-Path $Dossier 'launcher.exe'
$Registre = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\RebornLauncher'
$Utf8 = New-Object System.Text.UTF8Encoding($false)
$script:Rates = 0
$script:Images = 0
$script:Repere = 0
$script:Numero = 0

# ---- Outils

function Add-Ligne([string]$Texte) {
    Write-Host $Texte
    [IO.File]::AppendAllText((Join-Path $Sortie 'resume.md'), "$Texte`n", $Utf8)
}
function Add-Titre([string]$Texte) { Add-Ligne ''; Add-Ligne "**$Texte**"; Add-Ligne '' }
function Add-Info([string]$Texte) { Add-Ligne "- info : $Texte" }
function Add-Rate([string]$Texte) { Add-Ligne "- **RATÉ** : $Texte"; Write-Host "::error::$Texte"; $script:Rates++ }
function Test-Egal([string]$Phrase, [string]$Obtenu, [string]$Attendu) {
    if ($Obtenu -eq $Attendu) { Add-Ligne "- ok : $Phrase" }
    else { Add-Rate "$Phrase (obtenu : $Obtenu ; attendu : $Attendu)" }
}
function Wait-Que([int]$Secondes, [scriptblock]$Condition) {
    $fin = (Get-Date).AddSeconds($Secondes)
    while (-not (& $Condition)) {
        if ((Get-Date) -ge $fin) { return $false }
        Start-Sleep -Seconds 1
    }
    return $true
}
function Save-Etape([string]$Nom) {
    $script:Images++
    Save-Ecran (Join-Path $Sortie ('{0:d2}-{1}.jpg' -f $script:Images, $Nom))
}
function Set-Mode([string]$Mode) { [IO.File]::WriteAllText($FichierMode, $Mode, $Utf8) }
# Ce que le serveur a vu depuis le repère posé au début du passage.
function Set-Repere { $script:Repere = @(Get-Content $Demandes).Count }
function Get-Vues([string]$Motif) { @(Get-Content $Demandes | Select-Object -Skip $script:Repere | Where-Object { $_ -like "*$Motif*" }).Count }

function Get-Launcher { @(Get-Process launcher -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq $Programme }) }
function Get-Fenetre {
    $p = Get-Process -Id $script:Numero -ErrorAction SilentlyContinue
    if ($p) { $p.MainWindowHandle } else { [IntPtr]::Zero }
}
function Test-Affiche([string]$Motif) { @(Get-Texte (Get-Fenetre) | Where-Object { $_ -like "*$Motif*" }).Count -gt 0 }
function Get-Empreinte {
    (Get-ChildItem $Dossier -Recurse -File | Sort-Object FullName | ForEach-Object { "$($_.Name) $((Get-FileHash $_.FullName).Hash)" }) -join "`n"
}

function Get-Pages { @(Get-CimInstance Win32_Process -Filter "Name='msedgewebview2.exe'" | Where-Object { $_.CommandLine -like '*reborn*' }) }
function Stop-Launcher {
    Get-Launcher | Stop-Process -Force -ErrorAction SilentlyContinue
    # Ses pages web se ferment juste après lui ; rouvert trop tôt, il retomberait sur elles avec d'autres réglages.
    if (-not (Wait-Que 15 { @(Get-Launcher).Count -eq 0 -and @(Get-Pages).Count -eq 0 })) { Add-Info 'le launcher tarde à se fermer' }
}
function Install-Ancien {
    Stop-Launcher
    $p = Start-Process (Join-Path $Fichiers 'ancienne.exe') -ArgumentList '/S' -Wait -PassThru
    Test-Egal "installateur $Ancienne silencieux terminé" $p.ExitCode 0
    Test-Egal "launcher $Ancienne installé" (Get-ItemProperty $Registre).DisplayVersion $Ancienne
}
function Open-Launcher {
    # Décrit la page aux outils de lecture dès l'ouverture ; ne change rien d'autre dans le launcher.
    $env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = '--force-renderer-accessibility'
    try { $script:Numero = (Start-Process $Programme -WorkingDirectory $Dossier -PassThru).Id }
    finally { Remove-Item Env:\WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS }
    if (-not (Wait-Que 40 { (Get-Fenetre) -ne [IntPtr]::Zero })) { throw 'la fenêtre du launcher ne s''ouvre pas' }
}
# La souris d'abord. Réussi quand le serveur voit partir le téléchargement.
function Push-Bouton([string]$Libelle) {
    $avant = Get-Vues 'telechargement'
    foreach ($geste in 'souris', 'accessibilite', 'clavier') {
        try { Invoke-Bouton (Get-Fenetre) $Libelle $geste } catch { Write-Host "$geste : $_" }
        if (Wait-Que 8 { (Get-Vues 'telechargement') -gt $avant }) {
            Add-Info "bouton « $Libelle » actionné ($geste)"
            return
        }
    }
    Save-Etape 'bouton-sans-effet'
    throw "le bouton « $Libelle » n'a rien déclenché"
}

# ---- Les contrôles

function Test-Relance([int]$Vieux) {
    @(Get-Launcher | Where-Object { $_.Id -ne $Vieux }).Count -gt 0 -and (Get-Vues "version=$Neuve ") -gt 0
}
function Test-MiseAJour([string]$Passage) {
    $vieux = $script:Numero
    Save-Etape "$Passage-proposee"
    Push-Bouton 'Installer'
    $fin = (Get-Date).AddSeconds(120)
    $precedente = ''
    # Une image par seconde, sans les doublons : le téléchargement, puis la fenêtre de l'installateur.
    while (-not (Test-Relance $vieux) -and (Get-Date) -lt $fin) {
        $image = Join-Path $Travail 'film.jpg'
        Save-Ecran $image
        $somme = (Get-FileHash $image).Hash
        if ($somme -ne $precedente -and $script:Images -lt 40) {
            $script:Images++
            Copy-Item $image (Join-Path $Sortie ('{0:d2}-{1}-en-cours.jpg' -f $script:Images, $Passage))
        }
        $precedente = $somme
        Start-Sleep -Seconds 1
    }
    Start-Sleep -Seconds 4
    Save-Etape "$Passage-apres"
    $fenetres = @(Get-Process | Where-Object { $_.MainWindowTitle -and $_.ProcessName -ne 'launcher' } | ForEach-Object { "$($_.ProcessName) « $($_.MainWindowTitle) »" })
    Add-Info "autres fenêtres ouvertes : $(if ($fenetres) { $fenetres -join ', ' } else { 'aucune' })"

    if (Test-Relance $vieux) { Add-Ligne "- ok : le launcher relancé demande les mises à jour en tant que $Neuve" }
    else {
        Add-Rate "pas de launcher $Neuve relancé en 120 s"
        Get-Texte (Get-Fenetre) | Where-Object { $_ -like '*mise à jour*' } | ForEach-Object { Write-Host "    $_" }
    }
    Test-Egal "version $Neuve dans la liste des applications de Windows" (Get-ItemProperty $Registre).DisplayVersion $Neuve
    Test-Egal "version $Neuve dans launcher.exe" ((Get-Item $Programme).VersionInfo.ProductVersion -replace '^(\d+\.\d+\.\d+).*', '$1') $Neuve
    Test-Egal 'un seul launcher ouvert, lancé depuis le dossier installé' (@(Get-Launcher).Count) 1
}

function Invoke-Passage([string]$Titre, [scriptblock]$Contenu) {
    Add-Titre $Titre
    Set-Repere
    try { & $Contenu } catch { Add-Rate "$_"; Save-Etape 'arret' }
}

# ---- L'essai

$systeme = Get-CimInstance Win32_OperatingSystem
Add-Ligne "### $($systeme.Caption) $($systeme.Version) : $Ancienne → $Neuve"
# L'installateur relance le launcher par le bureau de l'utilisateur : il faut l'explorateur, comme sur un vrai PC.
if (-not (Get-Process explorer -ErrorAction SilentlyContinue)) {
    Start-Process explorer
    Start-Sleep -Seconds 5
    Add-Info 'explorateur Windows absent sur cette machine : ouvert pour l''essai'
}

[IO.File]::WriteAllText($Demandes, '', $Utf8)
Set-Mode 'bonne'
$arguments = @((Join-Path $PSScriptRoot 'serveur.mjs'), $env:PORT_ESSAI, $Fichiers, $FichierMode, $Demandes) | ForEach-Object { "`"$_`"" }
$serveur = Start-Process node -ArgumentList $arguments -WindowStyle Hidden -PassThru
try {
    if (-not (Wait-Que 15 { (Get-Content $Demandes) -like '*serveur pret*' })) { throw 'le serveur d''essai ne démarre pas' }

    Invoke-Passage '1. Mise à jour normale' {
        Install-Ancien
        Open-Launcher
        if (-not (Wait-Que 40 { Test-Affiche 'Mise à jour disponible' })) { Add-Info 'fenêtre de mise à jour non lue à l''écran (voir la capture)' }
        Test-MiseAJour '1-normale'
    }

    Invoke-Passage '2. Mise à jour ratée' {
        Set-Mode 'abimee'
        Install-Ancien
        $avant = Get-Empreinte
        Open-Launcher
        [void](Wait-Que 40 { Test-Affiche 'Mise à jour disponible' })
        Push-Bouton 'Installer'
        Start-Sleep -Seconds 4
        Test-Egal 'installateur abîmé : le launcher l''annonce' (Wait-Que 30 { Test-Affiche 'Échec de la mise à jour' }) $true
        Save-Etape '2-abimee'
        Get-Texte (Get-Fenetre) | Where-Object { $_ -like '*impossible*' } | ForEach-Object { Add-Ligne "    $_" }
        Test-Egal 'installateur abîmé : l''ancien est identique, au fichier près' ((Get-Empreinte) -eq $avant) $true
        Test-Egal 'installateur abîmé : il est resté ouvert' ((Get-Launcher).Id -join ' ') $script:Numero

        # Utilisable : il se ferme, se rouvre, et la bonne mise à jour passe.
        Stop-Launcher
        Set-Repere
        Set-Mode 'bonne'
        Open-Launcher
        Test-Egal "l'ancien se rouvre en version $Ancienne" (Wait-Que 30 { (Get-Vues "version=$Ancienne ") -gt 0 }) $true
        [void](Wait-Que 40 { Test-Affiche 'Mise à jour disponible' })
        Test-MiseAJour '2-apres-echec'
    }
} finally {
    $serveur | Stop-Process -Force -ErrorAction SilentlyContinue
    Get-Launcher | Stop-Process -Force -ErrorAction SilentlyContinue
}

# Journal rendu sans adresse (dépôt public)
$journal = Join-Path $env:APPDATA 'RebornRoleplay\logs\launcher.log'
if (Test-Path $journal) {
    $texte = [IO.File]::ReadAllText($journal) -replace '(?<![\d.])(?!127\.0\.0\.1)\d{1,3}(?:\.\d{1,3}){3}(?![\d.])', '[adresse]'
    [IO.File]::WriteAllText((Join-Path $Sortie 'launcher.txt'), $texte, $Utf8)
}
Add-Ligne ''
Add-Ligne "Contrôles ratés : $script:Rates"
if ($script:Rates -gt 0) { exit 1 }
exit 0

# Lit et commande l'interface du launcher sous Windows (UI Automation), comme un joueur. Chargé par essai-windows.ps1.
# Windows PowerShell 5.1 : garder ce fichier en UTF-8 AVEC BOM, sinon les accents sont mal lus.

Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes, System.Windows.Forms, System.Drawing
Add-Type -Namespace Essai -Name Ecran -MemberDefinition @'
[DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
[DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr fenetre);
[DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
[DllImport("user32.dll")] public static extern void mouse_event(uint geste, uint x, uint y, uint molette, UIntPtr extra);
'@
[void][Essai.Ecran]::SetProcessDPIAware()

# Tous les éléments d'un type (« Button », « Text ») dans une fenêtre, page web comprise.
function Get-Element([IntPtr]$Fenetre, [string]$Type) {
    if ($Fenetre -eq [IntPtr]::Zero) { return }
    $condition = New-Object System.Windows.Automation.PropertyCondition(
        [System.Windows.Automation.AutomationElement]::ControlTypeProperty,
        [System.Windows.Automation.ControlType]::$Type)
    $racine = [System.Windows.Automation.AutomationElement]::FromHandle($Fenetre)
    foreach ($element in $racine.FindAll([System.Windows.Automation.TreeScope]::Descendants, $condition)) { $element }
}

function Get-Texte([IntPtr]$Fenetre) {
    try { Get-Element $Fenetre 'Text' | ForEach-Object { $_.Current.Name } | Where-Object { $_ } }
    catch { Write-Host "fenêtre illisible : $_" }
}

# Gestes : « souris » (vrai clic au milieu du bouton), puis les replis « accessibilite » et « clavier ».
function Invoke-Bouton([IntPtr]$Fenetre, [string]$Libelle, [string]$Geste) {
    [void][Essai.Ecran]::SetForegroundWindow($Fenetre)
    Start-Sleep -Milliseconds 400
    if ($Geste -eq 'clavier') {
        # « Installer » et « Réessayer » sont l'avant-dernier bouton de la page.
        [System.Windows.Forms.SendKeys]::SendWait('+{TAB}+{TAB}{ENTER}')
        return
    }
    $bouton = Get-Element $Fenetre 'Button' | Where-Object { $_.Current.Name -eq $Libelle } | Select-Object -First 1
    if (-not $bouton) { throw "bouton « $Libelle » introuvable" }
    if ($Geste -eq 'accessibilite') {
        $bouton.GetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern).Invoke()
        return
    }
    $cadre = $bouton.Current.BoundingRectangle
    [void][Essai.Ecran]::SetCursorPos([int]($cadre.X + $cadre.Width / 2), [int]($cadre.Y + $cadre.Height / 2))
    Start-Sleep -Milliseconds 200
    [Essai.Ecran]::mouse_event(2, 0, 0, 0, [UIntPtr]::Zero)   # appuyer
    Start-Sleep -Milliseconds 100
    [Essai.Ecran]::mouse_event(4, 0, 0, 0, [UIntPtr]::Zero)   # relâcher
}

function Save-Ecran([string]$Fichier) {
    $zone = [System.Windows.Forms.SystemInformation]::VirtualScreen
    $image = New-Object System.Drawing.Bitmap($zone.Width, $zone.Height)
    $dessin = [System.Drawing.Graphics]::FromImage($image)
    try {
        $dessin.CopyFromScreen($zone.Location, [System.Drawing.Point]::Empty, $zone.Size)
        $image.Save($Fichier, [System.Drawing.Imaging.ImageFormat]::Jpeg)
    } catch { Write-Host "capture refusée : $_" }
    finally { $dessin.Dispose(); $image.Dispose() }
}

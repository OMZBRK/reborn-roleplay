#!/bin/bash
# Essai réel de la mise à jour automatique, sur un Mac de GitHub. Écrit pour le bash 3.2 de macOS.
#
#   1. l'ancien launcher, installé depuis le .dmg dans /Applications, se met à jour par son bouton « Installer » ;
#   2. archive abîmée, puis archive coupée : l'ancien doit rester intact, se rouvrir, et réussir ensuite ;
#   3. le .dmg marqué comme un vrai téléchargement (quarantaine) : ce que fait Gatekeeper, puis la mise à jour ;
#   4. la connexion : aucun mot de passe demandé, ni en venant d'un ancien launcher, ni après la mise à jour ;
#   5. pour information : la protection « Gestion des apps » de cette machine.
#
# Usage : essai-mac.sh <dossier de fabriquer.sh> <dossier rendu>
# Un contrôle raté est noté et la suite continue ; code 1 à la fin s'il y en a au moins un.
set -u
[[ "${GITHUB_ACTIONS:-}" == true ]] || { echo "Réservé aux machines de GitHub : ce script remplace le launcher installé."; exit 1; }
PORT=${PORT_ESSAI:?}
ICI=$(cd "$(dirname "$0")" && pwd)
F=$(cd "$1" && pwd)
mkdir -p "$2"
S=$(cd "$2" && pwd)
T=$(mktemp -d)
ID=fr.reborn-rp.launcher
APP=/Applications/RebornLauncher.app
MOTIF='^/[^ ]*RebornLauncher\.app/Contents/MacOS/launcher' # jamais une commande qui le cite en argument
ANCIENNE=$(node -p 'require(process.argv[1]).ancienne' "$F/versions.json")
NEUVE=$(node -p 'require(process.argv[1]).neuve' "$F/versions.json")
DEMANDES="$S/serveur.txt"
RATES=0
POUR_INFORMATION=non # oui : un contrôle raté est signalé sans faire échouer l'essai
IMAGE=0
PID=""

# ---- Outils

ligne() { echo "$1"; echo "$1" >> "$S/resume.md"; }
titre() { echo; ligne ""; ligne "**$1**"; ligne ""; }
ok() { ligne "- ok : $1"; }
info() { ligne "- info : $1"; }
rate() {
  if [[ $POUR_INFORMATION == oui ]]; then ligne "- info, raté : $1"; return; fi
  ligne "- **RATÉ** : $1"
  echo "::error::$1"
  RATES=$((RATES + 1))
}
# controle <phrase> <commande…> : la commande doit réussir ; sinon on montre ce qu'elle a dit.
controle() {
  local phrase=$1
  shift
  if "$@" > "$T/controle.txt" 2>&1; then ok "$phrase"; else rate "$phrase"; head -8 "$T/controle.txt"; fi
}
egal() { [[ "$1" == "$2" ]] || { echo "obtenu : $1"; echo "attendu : $2"; return 1; }; }
# borne <secondes> <programme…> : macOS n'a pas « timeout », et une question à l'écran bloquerait tout.
borne() { perl -e 'alarm shift; exec @ARGV or exit 127' "$@"; }
# attendre <secondes> <commande…>
attendre() {
  local fin=$((SECONDS + $1))
  shift
  until "$@" > /dev/null 2>&1; do
    [[ $SECONDS -lt $fin ]] || return 1
    sleep 1
  done
}
capture() {
  IMAGE=$((IMAGE + 1))
  borne 15 screencapture -x -t jpg "$S/$(printf '%02d' $IMAGE)-$1.jpg" || echo "capture refusée : $1"
}
fenetre() { borne 25 osascript -l JavaScript "$ICI/fenetre.js" "$@"; }

pids() { pgrep -f "$MOTIF"; }
en_vie() { [[ -n "$(pids)" ]]; }
parti() { ! en_vie; }
programme_de() { lsof -a -p "$1" -d txt -Fn 2> /dev/null | sed -n 's/^n\(.*\/Contents\/MacOS\/launcher\)$/\1/p' | sed -n 1p; }
lire() { plutil -extract "$1" raw -o - "$APP/Contents/Info.plist"; }
affiche() { fenetre textes "$PID" 2> /dev/null | grep -q "$1"; }
# Ce que le serveur a vu depuis le repère posé au début du passage.
repere() { REPERE=$(wc -l < "$DEMANDES"); }
vues() { tail -n +$((REPERE + 1)) "$DEMANDES" | grep -c "$1"; }
a_vu() { [[ $(vues "$1") -gt ${2:-0} ]]; }
mode() { echo "$1" > "$T/mode"; }

installer_depuis_dmg() {
  local m
  quitter
  rm -rf "$APP"
  m=$(mktemp -d)
  hdiutil attach "$F/ancienne.dmg" -readonly -nobrowse -mountpoint "$m" > /dev/null || { rate "ouverture du .dmg"; return 1; }
  ditto "$m/RebornLauncher.app" "$APP"
  hdiutil detach "$m" > /dev/null || { sleep 5; hdiutil detach -force "$m" > /dev/null; }
  controle "launcher $ANCIENNE installé dans /Applications depuis le .dmg" egal "$(lire CFBundleShortVersionString)" "$ANCIENNE"
}

# « open » = double-clic dans le Finder : l'application a ses propres droits, pas ceux de ce script.
ouvrir() {
  borne 60 open --env RUST_LOG=info,tauri_plugin_updater=debug "$APP" > "$T/open.txt" 2>&1 &
  attendre 25 en_vie || { cat "$T/open.txt"; PID=""; return 1; }
  PID=$(pids | sed -n 1p)
}

quitter() {
  en_vie || return 0
  fenetre quitter "$(pids | sed -n 1p)" > /dev/null 2>&1
  attendre 10 parti || { pkill -f "$MOTIF"; attendre 5 parti; }
}

# cliquer <bouton> : la souris d'abord. Réussi quand le serveur voit partir le téléchargement.
cliquer() {
  local avant geste
  avant=$(vues telechargement)
  for geste in souris accessibilite clavier; do
    fenetre "$geste" "$PID" "$1" 2>&1 | sed "s/^/$geste : /"
    if attendre 8 a_vu telechargement "$avant"; then
      info "bouton « $1 » actionné ($geste)"
      return 0
    fi
  done
  capture "bouton-sans-effet"
  rate "le bouton « $1 » n'a rien déclenché"
  return 1
}

dialogues() { # <quand> : ce que macOS affiche par-dessus le launcher
  local vu
  if ! vu=$(fenetre dialogues 2>&1); then
    info "$1 : fenêtres de macOS illisibles, voir la capture ($(echo "$vu" | tail -1 | cut -c1-160))"
  elif [[ -n "$vu" ]]; then
    while IFS= read -r un; do info "$1, macOS affiche : $un"; done <<< "$vu"
  else
    info "$1 : aucune fenêtre de macOS"
  fi
}

# Ce que macOS a noté sur « Gestion des apps » (kTCCServiceSystemPolicyAppBundles) et sur le launcher.
journal_macos() { # <heure de début> <nom>
  local f="$S/$2-macos.txt" n
  borne 90 log show --style compact --info --start "$1" --predicate \
    '(subsystem == "com.apple.TCC" AND eventMessage CONTAINS "SystemPolicyAppBundles") OR (process IN {"kernel", "syspolicyd", "amfid"} AND (eventMessage CONTAINS "RebornLauncher" OR eventMessage CONTAINS "System Policy: launcher"))' \
    > "$f" 2>&1
  n=$(grep -c SystemPolicyAppBundles "$f")
  info "journal de macOS : « Gestion des apps » consultée $n fois, $(grep -c 'deny' "$f") refus ($2-macos.txt)"
}

# ---- Les contrôles

empreinte() { (cd "$APP" && find . -type f -exec shasum -a 256 {} \; | sort && find . -exec stat -f '%Sp %N' {} \; | sort) | shasum -a 256; }
relance() { pids | grep -vqx "$1" && a_vu "version=$NEUVE "; }
lisible_par_tous() { sudo -u nobody /bin/test -x "$APP/Contents/MacOS/launcher" && [[ -z "$(find "$APP" ! -perm -004)" ]]; }
sans_quarantaine() { ! xattr -r "$APP" | grep -q com.apple.quarantine; }
# L'updater travaille dans des dossiers « tauri_… » : sans gravité s'il en reste, mais à savoir.
restes() {
  local reste
  reste=$(find "$(getconf DARWIN_USER_TEMP_DIR)" /Applications -maxdepth 1 -name 'tauri_*' 2> /dev/null)
  if [[ -z "$reste" ]]; then ok "$1 : aucun dossier temporaire oublié"; else info "$1 : dossier temporaire oublié : $reste"; fi
}

# mettre_a_jour <nom du passage> : appuie sur « Installer », attend la relance, contrôle tout.
mettre_a_jour() {
  local vieux=$PID debut fin nouveau precedente="" image somme
  debut=$(date '+%Y-%m-%d %H:%M:%S')
  capture "$1-proposee"
  cliquer "Installer" || return 1
  fin=$((SECONDS + 60))
  # Une image par seconde, sans les doublons : c'est là que macOS poserait une question.
  until relance "$vieux" || [[ $SECONDS -ge $fin ]]; do
    image="$T/film.jpg"
    borne 15 screencapture -x -t jpg "$image"
    somme=$(cksum < "$image")
    if [[ "$somme" != "$precedente" && $IMAGE -lt 40 ]]; then
      IMAGE=$((IMAGE + 1))
      cp "$image" "$S/$(printf '%02d' $IMAGE)-$1-en-cours.jpg"
    fi
    precedente=$somme
    sleep 1
  done
  sleep 4
  capture "$1-apres"
  dialogues "après « Installer »"
  journal_macos "$debut" "$1"
  if ! relance "$vieux"; then
    rate "pas de launcher $NEUVE relancé en 60 s"
    fenetre textes "$PID" 2> /dev/null | grep "impossible" | sed 's/^/    /' | tee -a "$S/resume.md"
    if [[ -d "$APP" ]]; then info "l'application est toujours là, version $(lire CFBundleShortVersionString)"; else rate "l'application a disparu"; fi
    fenetre fermer
    return 1
  fi

  nouveau=$(pids | grep -vx "$vieux" | sed -n 1p)
  ok "le launcher relancé demande les mises à jour en tant que $NEUVE"
  controle "version $NEUVE dans le paquet installé" egal "$(lire CFBundleShortVersionString)" "$NEUVE"
  controle "signature du paquet valide" codesign --verify --deep --strict --verbose=2 "$APP"
  controle "même application que dans l'archive signée" diff -r "$T/attendue/RebornLauncher.app" "$APP"
  controle "un seul launcher ouvert, lancé depuis /Applications" egal "$(pids | wc -l | tr -d ' ') $(programme_de "$nouveau")" "1 $APP/Contents/MacOS/launcher"
  controle "une seule application Reborn dans /Applications" egal "$(ls -d /Applications/RebornLauncher*)" "$APP"
  controle "dossier en $(stat -f '%Sp %Su:%Sg' "$APP") : ouvrable par tous les comptes du Mac" lisible_par_tous
  controle "pas de quarantaine : Gatekeeper ne redemande rien" sans_quarantaine
  restes "mise à jour faite"
  PID=$nouveau
}

ancien_intact() { # <quand> <empreinte d'avant>
  controle "$1 : l'ancien est identique, au fichier et aux droits près" egal "$(empreinte)" "$2"
  controle "$1 : signature toujours valide" codesign --verify --deep --strict "$APP"
  controle "$1 : il est resté ouvert" egal "$(pids)" "$PID"
  restes "$1"
}

# ---- Les passages

passage_normal() {
  titre "1. Mise à jour normale"
  repere
  mode bonne
  installer_depuis_dmg || return
  ouvrir || { rate "le launcher ne s'ouvre pas"; return; }
  attendre 40 affiche "Mise à jour disponible" || info "fenêtre de mise à jour non lue à l'écran (voir la capture)"
  mettre_a_jour 1-normale
}

passage_echecs() {
  local avant
  titre "2. Mise à jour ratée"
  repere
  mode abimee
  installer_depuis_dmg || return
  avant=$(empreinte)
  ouvrir || { rate "le launcher ne s'ouvre pas"; return; }
  attendre 40 affiche "Mise à jour disponible"
  cliquer "Installer" || return
  sleep 4
  controle "archive abîmée : le launcher l'annonce" attendre 30 affiche "chec de la mise"
  capture 2-abimee
  fenetre textes "$PID" 2> /dev/null | grep "impossible" | sed 's/^/    /' | tee -a "$S/resume.md"
  ancien_intact "archive abîmée" "$avant"

  mode tronquee
  if cliquer "Réessayer"; then
    sleep 4
    controle "archive coupée mais bien signée : le launcher l'annonce" attendre 30 affiche "chec de la mise"
    capture 2-coupee
    fenetre textes "$PID" 2> /dev/null | grep "impossible" | sed 's/^/    /' | tee -a "$S/resume.md"
    ancien_intact "archive coupée" "$avant"
  fi

  # Utilisable : il se ferme, se rouvre, et la bonne mise à jour passe.
  quitter
  repere
  mode bonne
  ouvrir || { rate "l'ancien ne se rouvre pas après l'échec"; return; }
  controle "l'ancien se rouvre en version $ANCIENNE" attendre 30 a_vu "version=$ANCIENNE "
  attendre 40 affiche "Mise à jour disponible"
  mettre_a_jour 2-apres-echec
}

passage_quarantaine() {
  local dmg="$T/RebornLauncher.dmg" volume=/Volumes/RebornLauncher etat marque drapeaux
  titre "3. Comme un vrai téléchargement"
  quitter
  rm -rf "$APP"
  repere
  mode bonne
  etat=$(spctl --status 2>&1)
  info "Gatekeeper sur cette machine : $etat"
  case "$etat" in
    *disabled*) sudo spctl --global-enable; info "Gatekeeper rallumé pour l'essai : $(spctl --status 2>&1)" ;;
  esac
  cp "$F/ancienne.dmg" "$dmg"
  xattr -w com.apple.quarantine "0083;$(printf '%x' "$(date +%s)");Safari;$(uuidgen)" "$dmg"
  borne 60 open "$dmg" &
  if ! attendre 30 test -d "$volume/RebornLauncher.app"; then
    capture 3-dmg-refuse
    dialogues "à l'ouverture du .dmg"
    fenetre fermer
    info "le .dmg en quarantaine ne s'ouvre pas : suite non essayée"
    return
  fi
  sleep 3
  capture 3-dmg
  # Copie par le Finder, comme en glissant l'icône : c'est lui qui garde ou change la marque de quarantaine.
  if ! borne 90 osascript -e "tell application \"Finder\" to duplicate (POSIX file \"$volume/RebornLauncher.app\" as alias) to (POSIX file \"/Applications\" as alias) with replacing" > "$T/finder.txt" 2>&1; then
    info "copie faite par ditto, le Finder n'a pas répondu : $(tail -1 "$T/finder.txt" | cut -c1-160)"
    ditto "$volume/RebornLauncher.app" "$APP"
  fi
  hdiutil detach "$volume" > /dev/null 2>&1 || hdiutil detach -force "$volume" > /dev/null 2>&1
  marque=$(xattr -p com.apple.quarantine "$APP" 2>&1)
  info "marque de quarantaine de l'application copiée : ${marque%%;*}"
  info "avis de Gatekeeper : $(spctl -a -t exec -vv "$APP" 2>&1 | tr '\n' ' ')"

  borne 60 open "$APP" > "$T/open.txt" 2>&1 &
  sleep 12
  capture 3-premiere-ouverture
  dialogues "à la première ouverture"
  if en_vie; then
    info "première ouverture NON bloquée sur cette machine"
    quitter
  else
    info "première ouverture bloquée : le joueur doit passer par « Ouvrir quand même »"
    fenetre fermer
    controle "le refus laisse l'application en place" test -d "$APP"
    open "x-apple.systempreferences:com.apple.preference.security?Security"
    sleep 8
    capture 3-reglages
    pkill -x "System Settings"
  fi

  # « Ouvrir quand même » demande le mot de passe du Mac : personne ne l'a ici. On pose la marque que macOS écrit
  # après cet accord (0040 : accepté par le joueur ; 0100 : rangé par le Finder, pas de copie temporaire).
  case "$marque" in
    [0-9a-f][0-9a-f][0-9a-f][0-9a-f]\;*)
      drapeaux=${marque%%;*}
      drapeaux=$((0x$drapeaux | 0x0140))
      drapeaux=$(printf '%04x' "$drapeaux")
      xattr -w -r com.apple.quarantine "$drapeaux;${marque#*;}" "$APP"
      info "accord du joueur SIMULÉ : marque passée à $drapeaux"
      ;;
    *) info "pas de marque de quarantaine à changer" ;;
  esac
  if ! ouvrir; then
    capture 3-toujours-bloque
    dialogues "après l'accord simulé"
    fenetre fermer
    info "l'accord simulé ne suffit pas sur ce macOS : mise à jour non essayée dans ce passage"
    return
  fi
  sleep 3
  info "le launcher tourne depuis $(programme_de "$PID")"
  case "$(programme_de "$PID")" in
    */AppTranslocation/*)
      capture 3-copie-temporaire
      info "macOS l'exécute depuis une copie temporaire : mise à jour non essayée dans ce passage"
      return
      ;;
  esac
  attendre 40 affiche "Mise à jour disponible"
  mettre_a_jour 3-quarantaine
}

# Une petite application étrangère essaie d'écrire dans Chrome. Si macOS la laisse faire, sa protection
# « Gestion des apps » ne joue pas sur cette machine, et l'essai ci-dessus ne prouve rien à son sujet.
temoin_gestion_des_apps() {
  local cible="/Applications/Google Chrome.app/Contents/essai-reborn" debut
  titre "5. Pour information : témoin « Gestion des apps »"
  debut=$(date '+%Y-%m-%d %H:%M:%S')
  osacompile -o "$T/Temoin.app" \
    -e 'try' \
    -e "do shell script \"touch '$cible'\"" \
    -e 'set r to "autorisée"' \
    -e 'on error m' \
    -e 'set r to "refusée : " & m' \
    -e 'end try' \
    -e "do shell script \"echo \" & quoted form of r & \" > '$T/temoin.txt'\"" || { info "témoin non fabriqué"; return; }
  borne 30 open "$T/Temoin.app"
  attendre 15 test -s "$T/temoin.txt"
  capture 5-temoin
  if [[ -s "$T/temoin.txt" ]]; then
    info "une autre application qui écrit dans Chrome est $(cat "$T/temoin.txt")"
  else
    info "une autre application qui écrit dans Chrome est arrêtée par une question de macOS"
  fi
  dialogues "pendant ce témoin"
  fenetre fermer
  pkill -f "$T/Temoin.app"
  sudo rm -f "$cible"
  journal_macos "$debut" 5-temoin
}

# La connexion est dans un fichier privé (storage/session_mac.rs), pas dans le trousseau : ni l'arrivée depuis un
# ancien launcher, ni une mise à jour ne doivent faire demander le mot de passe du Mac.
pas_de_demande() {
  local vu
  vu=$(fenetre dialogues 2>&1) || { echo "fenêtres de macOS illisibles : $vu"; return 1; }
  ! grep SecurityAgent <<< "$vu"
}
trousseau_vide() { ! security find-generic-password -s "$ID" "$T/essai.keychain"; }
session_privee() { egal "$(stat -f '%Lp %Su' "$HOME/Library/Application Support/$ID/session")" "600 $(id -un)"; }
passage_connexion() {
  local coffre="$T/essai.keychain" nom
  titre "4. Connexion gardée sans mot de passe"
  repere
  mode bonne
  installer_depuis_dmg || return
  rm -f "$HOME/Library/Application Support/$ID/session"
  security create-keychain -p essai "$coffre"
  security set-keychain-settings "$coffre"
  security unlock-keychain -p essai "$coffre"
  security list-keychains -d user -s "$coffre" login.keychain
  security default-keychain -d user -s "$coffre"
  # Un Mac resté en 0.3.40 : une entrée par jeton, créée par une autre application que celle-ci.
  for nom in ms_refresh_token reborn_access_token reborn_refresh_token; do
    security add-generic-password -s "$ID" -a "$nom" -w essai -T /usr/bin/true "$coffre"
  done
  if trousseau_vide > /dev/null 2>&1; then rate "faux jetons non posés dans le trousseau, l'essai ne prouve rien"; fi

  ouvrir || { rate "le launcher ne s'ouvre pas"; return; }
  controle "venu d'un ancien launcher : ses jetons sont effacés du trousseau" attendre 20 trousseau_vide
  sleep 4
  capture 4-connexion-avant
  controle "venu d'un ancien launcher : aucun mot de passe demandé" pas_de_demande
  controle "fichier de session réservé au compte du joueur" session_privee
  # Un joueur connecté : la version neuve doit retrouver ce jeton et s'en servir. L'ancienne, ouverte sans jeton, n'écrit
  # plus rien. Le format est écrit ici en dur exprès : le changer déconnecterait les joueurs.
  printf '[["reborn_refresh_token","essai"]]' > "$HOME/Library/Application Support/$ID/session"
  attendre 30 affiche "Mise à jour disponible"
  mettre_a_jour 4-connexion || return
  sleep 5
  capture 4-connexion-apres
  controle "après la mise à jour : la connexion est retrouvée" attendre 20 a_vu "/v1/auth/refresh"
  controle "après la mise à jour : aucun mot de passe demandé" pas_de_demande
  controle "après la mise à jour : fichier de session toujours réservé au joueur" session_privee
  controle "après la mise à jour : rien de nouveau dans le trousseau" trousseau_vide
}

# ---- L'essai

ligne "### $(sw_vers -productName) $(sw_vers -productVersion), $(uname -m) : $ANCIENNE → $NEUVE"
ligne ""
info "protection du système (SIP) : $(csrutil status 2>&1 | sed 's/.*status: //')"
info "compte $(id -un), administrateur : $(id -Gn | grep -qw admin && echo oui || echo non) ; /Applications en $(stat -f '%Sp %Su:%Sg' /Applications)"
# Les messages tels que les verra un joueur français, et les bannières (coupées par défaut sur ces machines).
defaults write -g AppleLanguages -array fr-FR en-US
defaults write -g AppleLocale fr_FR
launchctl load -w /System/Library/LaunchAgents/com.apple.notificationcenterui.plist 2> /dev/null
killall CoreServicesUIAgent UserNotificationCenter 2> /dev/null

mkdir -p "$T/attendue"
tar -xzf "$F/bonne" -C "$T/attendue"
: > "$DEMANDES"
mode bonne
node "$ICI/serveur.mjs" "$PORT" "$F" "$T/mode" "$DEMANDES" &
SERVEUR=$!
trap 'kill $SERVEUR 2> /dev/null; quitter; rm -rf "$T"' EXIT
attendre 15 grep -q "serveur pret" "$DEMANDES" || { rate "le serveur d'essai ne démarre pas"; exit 1; }

passage_normal
passage_echecs
passage_quarantaine
passage_connexion
POUR_INFORMATION=oui
temoin_gestion_des_apps

# ---- Journaux rendus, sans adresse (dépôt public)
cp "$HOME/Library/Application Support/RebornRoleplay/logs/launcher.log" "$S/launcher.txt" 2> /dev/null
cp "$HOME"/Library/Logs/DiagnosticReports/launcher*.ips "$S/" 2> /dev/null
for f in "$S"/*.txt "$S"/*.md "$S"/*.ips; do
  [[ -f "$f" ]] || continue
  perl -pi -e 's/(?<![\d.])(?!127\.0\.0\.1)\d{1,3}(?:\.\d{1,3}){3}(?![\d.])/[adresse]/g' "$f"
done
ligne ""
ligne "Contrôles ratés : $RATES"
[[ $RATES -eq 0 ]]

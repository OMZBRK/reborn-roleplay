#!/bin/bash
# Fabrique, sur une machine de GitHub (Mac ou Windows), les deux launchers de l'essai de mise à jour :
#   l'ancien : le launcher tel quel ;
#   le neuf  : le même code, version montée d'un cran dans les 4 fichiers, comme pour une vraie publication.
# Trois réglages seulement changent, par un fichier fusionné (tauri build --config) et une variable : l'adresse
# de mise à jour (serveur.mjs, sur la machine), la clé publique (JETABLE, créée ici) et l'adresse de l'API (le
# même serveur : la vraie n'est jamais appelée). Aucune adresse de serveur de jeu, aucun identifiant.
#
# Usage : fabriquer.sh <dossier rendu> [<apps/launcher d'une version plus vieille>]
# Rendu : ancienne.dmg ou ancienne.exe, bonne + .sig, tronquee + .sig (Mac), versions.json. Jamais la clé privée.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true ]] || { echo "Réservé aux machines de GitHub : ce script change la version du dépôt."; exit 1; }
: "${PORT_ESSAI:?}" "${REBORN_API_URL_BUILD:?}"

NEUF=$(cd "$(dirname "$0")/../.." && pwd)
DEPART=$(cd "${2:-$NEUF}" && pwd)
mkdir -p "$1"
RENDU=$(cd "$1" && pwd)
PRIVE=$(mktemp -d)
trap 'rm -rf "$PRIVE"' EXIT
CIBLES="${CARGO_TARGET_DIR:-$NEUF/src-tauri/target}"
MAC=non
if [[ "$(uname -s)" == Darwin ]]; then
  MAC=oui
  CIBLES="$CIBLES/aarch64-apple-darwin"
else
  # Les programmes Windows (node, cargo) veulent D:/… et non /d/….
  PRIVE=$(cygpath -m "$PRIVE"); RENDU=$(cygpath -m "$RENDU"); CIBLES=$(cygpath -m "$CIBLES")
fi
stop() { echo "::error::$1"; exit 1; }
version() { node -p 'JSON.parse(require("fs").readFileSync(process.argv[1], "utf8")).version' "$1/src-tauri/tauri.conf.json"; }

construire() { # <apps/launcher> <paquets>
  cd "$1"
  if [[ $MAC == oui ]]; then
    # Comme launcher-mac.yml, second essai compris (« Resource busy » de hdiutil).
    pnpm exec tauri build --target aarch64-apple-darwin --bundles "$2" --config "$PRIVE/essai.json" -- --locked || {
      echo "::warning::premier essai en échec, nouvel emballage"
      sleep 15
      pnpm exec tauri bundle --target aarch64-apple-darwin --bundles "$2" --config "$PRIVE/essai.json"
    }
  else
    pnpm exec tauri build --bundles "$2" --config "$PRIVE/essai.json" -- --locked
  fi
}

# ---- La clé jetable, puis la configuration fusionnée
cd "$NEUF"
export TAURI_SIGNING_PRIVATE_KEY_PASSWORD=""
pnpm exec tauri signer generate --ci -w "$PRIVE/essai.key" > /dev/null 2>&1 || stop "clé jetable non créée"
node -e '
  const [port, pubkey, sortie] = process.argv.slice(1);
  const adresse = `http://127.0.0.1:${port}/v1/launcher/update`;
  const updater = {
    dangerousInsecureTransportProtocol: true, // http au lieu de https : le serveur est sur la machine
    endpoints: [`${adresse}?current={{current_version}}&target={{target}}&arch={{arch}}`],
    pubkey,
  };
  require("fs").writeFileSync(sortie, JSON.stringify({ plugins: { updater } }, null, 2));
' "$PORT_ESSAI" "$(cat "$PRIVE/essai.key.pub")" "$PRIVE/essai.json"
cat "$PRIVE/essai.json"; echo

# ---- L'ancien
ANCIENNE=$(version "$DEPART")
echo "::group::Launcher $ANCIENNE (l'ancien)"
if [[ $MAC == oui ]]; then
  construire "$DEPART" app,dmg
  cp "$CIBLES"/release/bundle/dmg/*.dmg "$RENDU/ancienne.dmg"
else
  construire "$DEPART" nsis
  cp "$CIBLES/release/bundle/nsis/RebornLauncher_${ANCIENNE}_x64-setup.exe" "$RENDU/ancienne.exe"
fi
echo "::endgroup::"

# ---- Le neuf : version montée dans la copie de travail de cette machine
cd "$NEUF"
node - "$(version "$NEUF")" > "$PRIVE/neuve.txt" <<'JS'
const fs = require("fs");
const avant = process.argv[2];
const [x, y, z] = avant.split(".").map(Number);
const apres = `${x}.${y}.${z + 1}`;
const changer = (fichier, motif) => {
  const texte = fs.readFileSync(fichier, "utf8");
  const neuf = texte.replace(motif, (ligne) => ligne.replace(avant, apres));
  if (neuf === texte) throw new Error(`version ${avant} introuvable dans ${fichier}`);
  fs.writeFileSync(fichier, neuf);
};
changer("package.json", /"version": "[^"]+"/);
changer("src-tauri/tauri.conf.json", /"version": "[^"]+"/);
changer("src-tauri/Cargo.toml", /^version = "[^"]+"/m);
changer("src-tauri/Cargo.lock", /name = "launcher"\r?\nversion = "[^"]+"/);
console.log(apres);
JS
NEUVE=$(cat "$PRIVE/neuve.txt")
echo "::group::Launcher $NEUVE (le neuf)"
if [[ $MAC == oui ]]; then
  construire "$NEUF" app
  # La même commande que launcher-mac.yml : c'est elle qu'on essaie.
  COPYFILE_DISABLE=1 tar --no-xattrs --no-mac-metadata -czf "$RENDU/bonne" -C "$CIBLES/release/bundle/macos" RebornLauncher.app
  tar -tzf "$RENDU/bonne" > "$PRIVE/liste.txt"
  [[ "$(sed -n 1p "$PRIVE/liste.txt")" == "RebornLauncher.app/" ]] || stop "archive : première entrée inattendue"
  # Pour le cas d'échec : coupée aux deux tiers, mais signée comme une vraie.
  head -c $(($(wc -c < "$RENDU/bonne") * 2 / 3)) "$RENDU/bonne" > "$RENDU/tronquee"
else
  construire "$NEUF" nsis
  cp "$CIBLES/release/bundle/nsis/RebornLauncher_${NEUVE}_x64-setup.exe" "$RENDU/bonne"
fi
echo "::endgroup::"

cd "$NEUF"
for f in bonne tronquee; do
  [[ -f "$RENDU/$f" ]] || continue
  pnpm exec tauri signer sign -f "$PRIVE/essai.key" "$RENDU/$f" > /dev/null || stop "signature de $f en échec"
done
echo "{ \"ancienne\": \"$ANCIENNE\", \"neuve\": \"$NEUVE\" }" > "$RENDU/versions.json"
cat "$RENDU/versions.json"
ls -l "$RENDU"

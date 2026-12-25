#!/usr/bin/env bash
# Donne à un serveur de jeu son propre secret dans .env.prod (REBORN_GAME_SECRETS), sans toucher à ceux des autres.
#
#   sudo bash infra/ajouter-serveur-jeu.sh build
#
# Affiche UNE fois le secret créé, à coller dans plugins/RebornConsole/config.yml de ce serveur (game-secret).
# Si l'API n'a encore qu'un REBORN_GAME_SECRET, il est d'abord repris sous le nom de son serveur (REBORN_SERVER_ID),
# car REBORN_GAME_SECRETS passe avant lui. Une copie de .env.prod est gardée à côté. Rien n'est redémarré.
set -euo pipefail
id="${1:-}"; f="${2:-/opt/reborn/.env.prod}"
[[ "$id" =~ ^[a-z0-9-]{1,32}$ ]] || { echo "Usage : $0 <nom du serveur, par exemple build>"; exit 1; }
[[ -w "$f" ]] || { echo "Fichier introuvable ou non modifiable : $f (lancer avec sudo)"; exit 1; }
lire() { { grep -E "^$1=" "$f" || true; } | tail -1 | cut -d= -f2- | tr -d "\"'\r" | sed 's/[[:space:]]*$//'; }

liste="$(lire REBORN_GAME_SECRETS)"
if [[ ",$liste" == *",$id:"* ]]; then echo "Le serveur « $id » a déjà un secret : rien n'est changé."; exit 0; fi
if [[ -z "$liste" ]]; then
  unique="$(lire REBORN_GAME_SECRET)"
  if [[ -n "$unique" ]]; then
    serveurs="$(printf '%s,%s' "$(lire REBORN_SERVER_ID)" "$(lire REBORN_SERVER_IDS)" | tr ',' '\n' | tr -d ' ' | grep -v '^$' | sort -u || true)"
    if [[ "$(printf '%s\n' "$serveurs" | grep -c .)" != 1 ]]; then
      echo "Arrêt : un seul secret sert à plusieurs serveurs ($(echo $serveurs)). Rien n'est changé."; exit 1
    fi
    [[ "$serveurs" != "$id" ]] || { echo "« $id » a déjà le secret unique : rien n'est changé."; exit 0; }
    liste="$serveurs:$unique"
  fi
fi
secret="$(openssl rand -hex 32)"
cp -p "$f" "$f.avant-$id"
nouvelle="REBORN_GAME_SECRETS=\"${liste:+$liste,}$id:$secret\""
if grep -qE '^REBORN_GAME_SECRETS=' "$f"; then
  temp="$(mktemp)"; { grep -vE '^REBORN_GAME_SECRETS=' "$f"; echo "$nouvelle"; } > "$temp"; cat "$temp" > "$f"; rm -f "$temp"
else
  [[ -z "$(tail -c1 "$f")" ]] || echo >> "$f"
  echo "$nouvelle" >> "$f"
fi
echo "Serveur « $id » ajouté. Serveurs connus : $(lire REBORN_GAME_SECRETS | tr ',' '\n' | cut -d: -f1 | tr '\n' ' ')"
echo "Secret à coller dans plugins/RebornConsole/config.yml de ce serveur, ligne game-secret :"
echo "$secret"
echo "Puis : sudo docker compose -f infra/docker-compose.prod.yml up -d --force-recreate api"

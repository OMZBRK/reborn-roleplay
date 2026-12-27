# RebornBuild

Petit plugin Paper pour le **serveur build** : tout le monde y reste en créatif.

- Créatif à la connexion, à la reconnexion, à chaque changement de monde et à la réapparition.
- Survie et aventure sont refusés, d'où qu'ils viennent : Multiverse (qui impose le mode de chaque monde un instant après
  l'arrivée, c'était la panne), `/gamemode`, un autre plugin. Le joueur lit « Le serveur build reste en créatif. »
- Le spectateur reste permis pour traverser un mur. À la reconnexion, le joueur repart en créatif.
- Aucun réglage, aucune commande, aucune permission.
- **Il s'éteint tout seul si ShinobiCore est installé** (ou si son dossier est là, même quand il n'a pas pu démarrer) :
  posé par erreur sur un serveur roleplay, il ne fait rien.

## Installer

Le plugin donne le créatif à **toute personne qui entre**. Avant de le poser, vérifier dans `server.properties` du serveur
build : `online-mode=true`, `white-list=true`, `enforce-whitelist=true`.

1. Serveur arrêté, déposer `build/libs/reborn-build-1.0.0.jar` dans `plugins/`.
2. Démarrer. La console doit dire « Créatif permanent actif sur ce serveur. »

## Construire

```pwsh
$env:JAVA_HOME = "C:\Users\omarb\dev-cache\jdk-25.0.4.1+1"
./gradlew build
```

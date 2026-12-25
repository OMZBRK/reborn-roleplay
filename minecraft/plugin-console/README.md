# RebornConsole

Petit plugin Paper qui relie la console du serveur au panel staff : le staff lit la console et envoie des commandes depuis
la page **Console**, selon son grade. Contrat : [`docs/design/PANEL_V3.md`](../../docs/design/PANEL_V3.md) §6.

Le serveur **appelle** l'API toutes les 1 à 5 secondes ; personne n'appelle le serveur. Ni port ouvert, ni RCON. Aucune
dépendance : il marche aussi sur le serveur build, et si ShinobiCore ne démarre pas.

## Installer

1. Déposer `reborn-console-<version>.jar` dans `plugins/`, redémarrer.
2. Serveur avec ShinobiCore déjà relié à l'API : rien à régler. Sinon, remplir `plugins/RebornConsole/config.yml`
   (`api-url`, `server-id`, et le secret, de préférence par la variable `REBORN_GAME_SECRET`).
3. `/rebornconsole etat` (op) dit si la liaison marche, sans montrer de secret.

## Ce qu'il garantit

- **Rien ne ralentit le jeu** : le fil principal range une référence par ligne ; le reste se fait sur un fil à part, un
  échange à la fois. API muette : nouvel essai après 5, 10, 30 puis 60 s, un seul message au journal.
- **Rien ne sort sans raison** : les lignes ne partent que si quelqu'un regarde ; adresses IP, jetons et mots de passe sont
  masqués avant l'envoi. 500 lignes gardées en mémoire, rien sur le disque.
- **Rien ne se lance sans preuve** : réponse signée par l'API et liée à la requête, commande de moins de 30 s (comptées sur
  l'heure de l'API, pas celle du serveur), jamais deux fois la même, jamais une commande de `toujours-refusees`, sous aucun de
  ses noms. Chaque commande lancée est écrite au journal : `[panel] Omar : /list`.

`toujours-refusees` est un garde-fou, pas une cloison : les droits de chaque grade sont décidés par l'API. Pour un serveur en
lecture seule, `commandes: false`.

## Construire

```bash
export JAVA_HOME="C:/Users/<compte>/dev-cache/jdk-25.0.4.1+1"   # JDK 25
./gradlew build                                                 # tests compris → build/libs/
```

| Classe | Rôle |
|---|---|
| `RebornConsole` | branchement au serveur, `/rebornconsole` |
| `Lanceur` | lance une commande et dit si elle est faite, mal écrite, inconnue ou en panne |
| `Reglages` | réglages, repris de ShinobiCore s'ils sont vides |
| `Capture`, `Tampon`, `Masquage` | lire le journal Log4j2, garder et numéroter les lignes, masquer |
| `Liaison`, `Protocole`, `Signature` | échanges avec l'API, JSON, signatures dans les deux sens |
| `ReglesCommande` | ce que le serveur refuse toujours |

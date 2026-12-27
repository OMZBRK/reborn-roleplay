# RebornConsole

Petit plugin Paper qui relie la console du serveur au panel staff : le staff lit la console et envoie des commandes depuis
la page **Console**, selon son grade. Contrat : [`docs/design/PANEL_V3.md`](../../docs/design/PANEL_V3.md) §6.

Depuis la 1.1.0, il sert aussi de **pont** : un autre plugin (ShinobiCreatures) montre son état au panel et reçoit des ordres
par le même échange. Contrat : [`docs/technique/CREATURES.md`](../../docs/technique/CREATURES.md) §4.

Depuis la 1.2.0, il dessine la **carte** du monde vu du ciel, pour le panel, sans générer de terrain ni ralentir le jeu.
Contrat : [`docs/technique/CONSOLE_SERVEUR.md`](../../docs/technique/CONSOLE_SERVEUR.md) §7.

Le serveur **appelle** l'API toutes les 1 à 5 secondes ; personne n'appelle le serveur. Ni port ouvert, ni RCON. Aucune
dépendance : il marche aussi sur le serveur build, et si ShinobiCore ne démarre pas.

## Installer

1. Retirer l'ancien `reborn-console-*.jar` de `plugins/`, déposer `reborn-console-<version>.jar`, redémarrer.
2. Serveur avec ShinobiCore déjà relié à l'API : rien à régler. Sinon, remplir `plugins/RebornConsole/config.yml`
   (`api-url`, `server-id`, et le secret, de préférence par la variable `REBORN_GAME_SECRET`).
3. `/rebornconsole etat` (op) dit si la liaison marche et quels modules sont branchés, sans montrer de secret.

L'API doit être à jour avant de poser la 1.1.0 pour que le pont serve ; avec une API plus ancienne, la console marche pareil.

## Ce qu'il garantit

- **Rien ne ralentit le jeu** : le fil principal range une référence par ligne ; le reste se fait sur un fil à part, un
  échange à la fois. API muette : nouvel essai après 5, 10, 30 puis 60 s, un seul message au journal.
- **Rien ne sort sans raison** : les lignes ne partent que si quelqu'un regarde ; adresses IP, jetons et mots de passe sont
  masqués avant l'envoi. 500 lignes gardées en mémoire, rien sur le disque.
- **Rien ne se lance sans preuve** : réponse signée par l'API et liée à la requête, commande de moins de 30 s (comptées sur
  l'heure de l'API, pas celle du serveur), jamais deux fois la même, jamais une commande de `toujours-refusees`, sous aucun de
  ses noms. Chaque commande lancée est écrite au journal : `[panel] Omar : /list`.

`toujours-refusees` est un garde-fou, pas une cloison : les droits de chaque grade sont décidés par l'API. Pour un serveur en
lecture seule, `commandes: false` : il coupe les commandes et les ordres du pont.

## Brancher un plugin

```java
PontPanel pont = getServer().getServicesManager().load(PontPanel.class);   // null avec la 1.0.0
if (pont != null) pont.brancher(this, monModule);                          // un ModulePanel
```

Avec `softdepend: [RebornConsole]`, et ces classes en `provided`, jamais copiées dans son jar. RebornConsole appelle le module
sur le fil principal : `empreinte()` chaque seconde, `etat()` seulement si une page regarde, `detail()` seulement si l'API n'a
pas cette empreinte ; mettre l'heure de démarrage dans l'empreinte, sinon le panel garde l'ancien détail après un
redémarrage. État : 16 Ko au plus ; détail : 48 Ko. Un ordre expiré ou déjà vu n'arrive jamais jusqu'au module ; une
exception, ou 10 s sans réponse, devient `erreur`.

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
| `Liaison`, `Protocole` | échanges avec l'API, JSON |
| `ApiJeu`, `Signature` | un envoi signé et sa réponse vérifiée, pour l'échange et pour la carte |
| `ReglesCommande` | ce que le serveur refuse toujours |
| `pont/*` | l'interface offerte aux autres plugins : elle ne cite aucune autre classe d'ici |
| `Modules`, `Pont`, `Ordre` | plugins branchés, relevé de leur état, ordres et issues |
| `carte/ModuleCarte` | la carte côté fil principal : ordres, état, copies de terrain |
| `carte/Atelier`, `carte/Tuiles`, `carte/Envoi` | sur un fil à part : calcul, images sur le disque, envoi à l'API |
| `carte/Dessin`, `carte/Tuile`, `carte/Zone` | règles pures : couleur et relief, image, découpage |

# combat-adapter

Prend les deux jars du système de combat (mod client et plugin Paper) tels que leur développeur les livre, et sort
deux jars aux noms Reborn, corrigés et reliés à ShinobiCore. Les jars d'origine ne sont pas modifiés. Ni eux, ni ceux
de sortie, ni du code décompilé ne vont dans ce dépôt, qui est public : travailler dans un dossier hors du projet.

> `reborn-combat-<v>-r<n>.jar` contient des animations, sons et modèles d'Epic Fight et de Nightfall. Il ne se publie qu'avec
> l'accord de leurs auteurs. `reborn-combat-<v>-r<n>-sans-tiers.jar` n'en contient plus : c'est la solution de repli
> (`INTEGRATION_COMBAT.md` §7).

## Lancer

```pwsh
$env:JAVA_HOME = "<JDK 25>"
mvn -f minecraft/shinobi/pom.xml -q package -pl CombatPont -am     # ShinobiCore et le pont
mvn -f tools/combat-adapter/pom.xml -q package                     # l'outil

& "$env:JAVA_HOME\bin\java" -jar tools/combat-adapter/target/combat-adapter.jar `
  --sortie <dossier> --sans-tiers `
  --client <mod.jar>    --monde-client "<client Minecraft 26.3 fusionné>.jar" `
  --plugin <plugin.jar> --pont minecraft/shinobi/CombatPont/target/CombatPont-1.0.0-SNAPSHOT.jar `
  --monde-plugin "<purpur-api>.jar;minecraft/shinobi/ShinobiCore/target/ShinobiCore-1.0.0-SNAPSHOT.jar"
```

**`r<n>` est la révision Reborn** (`Noms.REVISION`) : à monter d'un cran, puis reconstruire l'outil, dès que des jars déjà publiés
changent sans nouvelle livraison du développeur.

`--sans-tiers` ajoute un second jar client, `reborn-combat-<v>-r<n>-sans-tiers.jar` : seulement les styles de `styles.txt` et les
sorts. Il lui faut le jar du développeur, pas un jar déjà adapté. Côté serveur, le réglage `contenu-tiers` du plugin (`config.yml`,
`false` par défaut) refuse ce que ce jar n'a pas ; le mettre à `true` pour essayer le jar complet.

`--clans-client <mod.jar>` et `--clans-plugin <plugin.jar>` donnent la livraison du second développeur : Jūken, techniques Uchiha,
tomoe, adversaires d'essai. L'outil greffe ses classes et ses ressources dans le jar du moteur avant toute autre étape (paquet
`fusion`), et pose les accroches que ce moteur n'a pas. Le Jūken y prend le premier numéro de style libre : les deux jars doivent
venir de la même paire de livraisons. À refaire à chaque nouveau jar de l'un ou de l'autre ; une accroche perdue est un `XX`.

`--client` et `--plugin` marchent aussi séparément. `--monde-*` sert à vérifier que chaque classe, champ et méthode
appelés existent : facultatif, mais à donner avant de poser un jar sur un serveur.

## Ouvrir ou fermer un style

Une seule ligne, dans `src/main/resources/styles.txt` :

```
sans-tiers = poings jambes shikotsumyaku juken
```

Elle vaut pour le jar sans tiers et pour le plugin quand `contenu-tiers` est à `false`. Retirer un nom, reconstruire l'outil,
le relancer sur les deux jars : le style est fermé et ses fichiers quittent le jar sans tiers.

**Le développeur ajoute un style** : la roue, les touches et l'arbre suivent son nombre de styles (`Styles.NB`), rien à
changer. Mais un style absent de `Style.java` est signalé (`!!`) et reste fermé dans le jar sans tiers, comme tout fichier
d'animation ou de son inconnu. Pour l'ouvrir : vérifier d'où viennent ses fichiers, l'ajouter dans `Style.java` et dans
`Tiers.java` (CombatPont), puis dans la ligne ci-dessus.

**Réserver un style à un clan** n'est pas l'affaire de l'outil : c'est `styles-reserves` dans le `config.yml` du plugin.

## Lire le résultat

| Marque | Sens |
|---|---|
| `ok` | fait, ou « déjà corrigé par le développeur » après contrôle (repris dans `META-INF/reborn-combat-adaptateur.txt` du jar) |
| `!!` | code changé, style ou fichier inconnu. À lire, n'empêche pas la sortie |
| `XX` | le jar serait cassé ou à moitié relié : rien n'est écrit, code de sortie 1 |

Un jar déjà passé par l'outil est seulement revérifié. Un jar qui porte déjà les noms Reborn garde ses noms ; s'il
appelle lui-même `CombatService`, le branchement est sauté.

## Étapes

Une classe par étape (`Etape`), dans l'ordre de `Adapter.main` :

| Étape | Rôle | Données |
|---|---|---|
| `Renommage` | paquet, classes, espaces, canal, clés enregistrées | `Noms.java` |
| `TextesFr` | accents, tournures, commande, touches citées, pas de kanji | `accents.txt`, `phrases.txt` |
| `DescripteursClient` | `fabric.mod.json`, langues | `Touches.java` |
| `CorrectifsClient` | défauts du mod, images allégées ou retirées, effets lourds limités en nombre ; dessins refaits sans caractères (`Dessins`) | table `EFFETS` |
| `RoueDesStyles` | roue, touches et onglets de l'arbre : seulement les styles livrés et permis par le serveur | `Disponibles.java` |
| `CorrectifsPlugin` | défauts du plugin | |
| `TissagePont` | remplace les accès du moteur par `fr.reborn.combat.MoteurReborn` | module `minecraft/shinobi/CombatPont` |
| `RefusTiers` | fait passer styles, coups, sons, commandes et PNJ par `ContenuTiers` | `Tiers.java` (CombatPont) |
| `DescripteursPlugin` | `plugin.yml`, `config.yml` | `reglages.txt` |
| `SansTiers` (option) | retire archives, téléchargement et styles fermés ; réécrit les animations du mod sans squelette | `styles.txt`, `Style.java`, `ClipsDeSecours.java` |
| `ControleTiers` (option) | verrou : empreintes, mots interdits, archives, classes et animations absentes | |
| `Verifications`, `Liens` | anciens noms, ressources, variables des shaders, références | |

Ajouter une étape : une classe qui implémente `Etape`, une ligne dans `Adapter.main` avant les vérifications.

**`TissagePont` compte ses accroches.** Une accroche absente, en trop, ou une méthode du pont qui n'existe pas donne `XX`. Il écrit
aussi combien de coups, d'effets, de poussées et de cibles il a reliés : comparer à la livraison d'avant, un nombre qui change doit
s'expliquer. Les classes factices de `src/test/resources/moteur-factice.txt` ont la forme du moteur : c'est là qu'on essaie une
accroche nouvelle.

**Animations** : le mod en lit deux formes. Format direct (`os_*`) : des angles par os du joueur, gardé tel quel. Squelette Epic
Fight (`auth/…`, `poing/…`, `jambes/…`) : l'outil les réécrit, car le squelette vient d'un mod tiers. Il reconnaît la forme en
lisant le fichier, pas à son nom.

Quand une vraie animation remplace une provisoire : ajouter le fichier, retirer sa ligne de `ClipsDeSecours.NOMS`.

## Quelle livraison

**L'outil suit la dernière livraison, et elle seule** : 1.209.0 / 2.248.0, reçue le 29/12/2026. Jar complet sans alerte ; jar sans
tiers avec quatre `!!`, les sons de clan, retirés tant que leur origine n'est pas confirmée.

Cette livraison n'a ni Juken ni techniques Uchiha, que le pont appelle : seule, elle ne passe pas (`XX`, rien d'écrit). Il faut
la greffe, avec les deux jars d'avant.

Les plugins plus anciens n'y passent plus. Pour refaire leurs jars, construire l'outil **et** `minecraft/shinobi` au commit
`4badbf64` (1.74.0 / 2.90.0) ou `272955e1` (1.32.0 / 2.45.0).

Contexte, défauts corrigés et marche à suivre avec le développeur : `docs/technique/INTEGRATION_COMBAT.md`.

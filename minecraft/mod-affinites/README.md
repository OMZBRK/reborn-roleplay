# Reborn Affinités (`reborn-affinites`)

Mod Fabric client de l'épreuve d'apprentissage des ninjutsu élémentaires (Katon, Suiton, Raiton, Doton, Fūton). ShinobiAbilities
(paquet `affinite/`) tire l'épreuve, rejoue les gestes et **juge seul** ; ce mod filme, anime, dessine et envoie les gestes, canal
`reborn:affinite` (JSON). La règle du jeu, vue du joueur, est dans `docs/gameplay/APPRENTISSAGE.md` §4.3 ; la fiche technique dans
`docs/technique/MOD_AFFINITES.md`.

- `Regles.java` et `Epreuves.java` sont **identiques** dans le mod et dans le plugin (`JumeauxTest` le vérifie) : une règle se change
  des deux côtés, dans le même commit, et les deux jars se publient ensemble.
- Rien n'est obligatoire autour : sans reborn-hud, pas de barre de mudras ; sans PlayerAnimationLib, des poses simples ; sans Reborn
  Combat, pas de manteau de chakra. Sans ce mod, le joueur garde l'ancienne épreuve (concentration, puis mudras).
- Un pack de shaders (Iris) cache les éléments : le mod le dit au serveur, qui referme sans rien compter.

Construire : `./gradlew build -x test` (JDK 25), jar dans `build/libs/`.

Le robot d'essai (`src/banc`, `./gradlew jarBanc`) joue l'épreuve avec le clavier et la souris du jeu, mesure et capture. Il n'est
jamais livré ; les ordres sont en tête de `Robot.java`.

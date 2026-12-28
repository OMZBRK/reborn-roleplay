# Bilan de l'Alpha 1

> État lu le 28/12/2026 dans les fiches et le code, pour le bilan du 15 janvier 2027 ([calendrier](../ROADMAP_BETA_2026.md)
> §0 bis). Rien n'a été essayé en jeu pour l'écrire. « À vérifier » : aucun document ne le prouve. L'Alpha 1 dure deux semaines,
> à Konoha et au Pays du Feu, et teste les **systèmes**.

## 1. En une minute

**Pas prêt aujourd'hui.** Presque tous les systèmes tournent sur le serveur d'essai. Il manque trois choses :

- **La preuve à plusieurs.** Le nouveau combat n'a jamais été joué entre deux vrais joueurs. Aucun essai du KO, des soins et de
  la mort n'est coché.
- **Le lieu.** Konoha est en construction. Aucune nouvelle date de fin n'est écrite.
- **L'entrée.** Un joueur ne peut pas obtenir de clan sans le staff, et le launcher n'accepte que l'équipe.

**Proposition pour le 15 janvier** : dire oui si les séances 1 et 2 passent, si Konoha a une date et si les décisions 1 à 3 sont
prises.

## 2. Où en est chaque système

| Système | État | Ce qui bloque l'Alpha 1 | Reste |
|---|---|---|---|
| Combat, chakra, garde, esquive | à essayer à deux joueurs | jamais joué à deux ; dégâts à régler | moyen |
| Douleur, KO, hôpital, mort RP, duel | à essayer à deux joueurs | essais pas faits | petit |
| Huit emplacements de techniques | allumés, à essayer à deux joueurs | le verrou en plein combat | petit |
| Clans de Konoha | incomplet : Hyūga complet, Uchiha 3 techniques sur 4, Senju et Aburame à zéro | aucun chemin pour obtenir un clan | gros |
| Konoha et Pays du Feu | manque | sans lieu, pas d'alpha | gros (à vérifier) |
| Serveur avec des dizaines de joueurs | jamais mesuré | s'il rame, les tests sont faussés | à vérifier |
| Candidature, douane, personnages | en service, validés en jeu le 26/10 | launcher fermé aux joueurs | petit |
| Apprentissage et épreuve des éléments | à essayer à deux joueurs | rythme trop lent (§5) | petit |
| Techniques de nature | en service, 45 sur 55 | rien | moyen |
| Techniques de taï et de ken | manque : taï 0 sur 7, ken 3 sur 7 | à décider (§5) | moyen |
| Stats | en service, avec 6 stats | la version à 4, décidée le 20/12, n'est pas codée | moyen |
| Bibliothèques, nourriture, corrections de la radio (24/12) | à essayer à deux joueurs | rien | petit |
| Déplacements, voix, radio, monnaie, banque, boutiques, factions, missives | en service | rien | petit |
| Créatures (sanglier, loup) | livrées, en pause | rien | petit |

## 3. Ce qui bloque, dans l'ordre

1. **Le combat et le KO à deux.** Tout le reste repose dessus.
2. **Konoha**, finie et posée sur le serveur d'essai. Aucun document ne décrit ce transfert.
3. **Les clans** : lesquels ouvrir, et comment les donner.
4. **Un essai à plusieurs** : fluidité en ville, serveur, petits PC.
5. **L'ouverture** : launcher, candidatures, Discord du serveur.

**Peut attendre l'Alpha 2 ou la bêta** : Kiri et les Kaguya, les 10 techniques de nature manquantes, les coffres de section, les
missions en jeu, le coma et les antidotes, la Volonté, les animations d'exécution, le Mérite, les rôles en jeu, les créatures.

## 4. Quatre séances d'une heure

A et B sont deux joueurs **sans droits staff** : dans les commandes, mettre leur pseudo. **[S]** = tapé par un troisième compte,
staff.

**Séance 1 : le combat**

1. [S] `/emplacements apprendre A tout`, pareil pour B. F8, poser huit techniques **de sa nature** → elles partent avec 1 à 8.
2. L maintenu, choisir un style, trois clics, puis R tenu → B prend le combo et le coup lourd.
3. B garde avec C, puis esquive avec G → aucun coup arrêté ne blesse.
4. Essayer une technique d'une autre nature que la sienne → refusée.
5. Vider son chakra, maintenir V → plein en moins de 3 secondes.
6. Ranger son style et, moins de 15 secondes après un coup, changer une technique (F8) → refusé. Se déconnecter et revenir dans ce
   délai → encore refusé.
7. Mettre B à terre par une rafale → 1,5 seconde de répit, puis un coup le rend inconscient. À terre, L, C et les techniques ne
   font rien.
8. Noter le nombre de coups pour un KO, et chaque coup vu à l'écran mais non compté.

**Séance 2 : KO, soins, mort, duel** (avant : poser un hôpital avec un lit, donner à A la permission `shinobicore.medic`)

1. [S] `/execution douleur B` → B marche lentement, sans course ni technique.
2. A tient Y, clique sur B, « Porter (sans accord) » → B appuie 8 fois, vite, sur Espace et se libère.
3. A vise B et maintient F 3 secondes → B tombe inconscient.
4. B se déconnecte 2 minutes → au retour, le compte à rebours reprend où il était.
5. Après 5 minutes, B tape `/hopital` → un lit, 30 % de vie, ni course ni technique.
6. A tape `/paume B`, B accepte dans le tchat, les deux restent côte à côte 30 secondes → B peut de nouveau courir, sauf blessure
   grave.
7. B tombe à 0 PV → il rampe 45 secondes ; un bandage (clic droit sur lui) le relève, encore blessé.
8. [S] `/ata lever B`, puis attendre 15 secondes sans coup. Y sur B, « Proposer un duel », B appuie sur Entrée. À 0 PV → pas de KO,
   vie rendue. À plus de 30 blocs → annulé.
9. Avec un personnage à perdre : B inconscient, A tient Y, « Demander un RPK », le staff valide. F, puis F maintenu → scène de mort.

**Séance 3 : apprendre, clans**

1. [S] `/porte systeme on`, puis `/parchemin epreuve katon D A` → trois étapes, sans enjeu. Refaire avec suiton, raiton, doton et
   futon.
2. [S] `/emplacements oublier A tout`, puis `/parchemin donner A <technique C de sa nature>`. A, rouleau en main, clic droit,
   « S'entraîner », réussit → 1 séance sur 3. Recommencer aussitôt → refusé.
3. [S] `/parchemin seance A <technique> 2` → 3 sur 3. A clique encore « S'entraîner » → apprise. Il la pose et la lance.
4. B vole un rouleau dans une bibliothèque dont il n'est pas membre → bouger arrête tout ; réussir alerte le staff.
5. [S] F7, fiche de B, Personnages, « Clan et village… », Uchiha, puis `/combat arbre B tout` et un jeton (F7, Outils).
   `/fiche edit B dojutsu 0` → le Sharingan ne s'ouvre pas. Avec `2`, le poser et le lancer → deux tomoe.
6. [S] Passer A en Hyūga, `/combat arbre A tout`. A pose et lance les 64 Poings jusqu'au KO → B est à terre, pas inconscient.

**Séance 4 : la vie au village** (trois comptes ou plus, dans Konoha si elle est posée)

1. [S] `/sa unlock <nom du personnage de A> naruto_run`. X pour courir, Maj + Espace pour le grand saut → B voit un mouvement fluide.
2. Un objet en main, Y sur B, « Tendre », puis « Donner des ryo » → B prend avec F.
3. Radio à trois : clic droit pour mettre l'oreillette, B maintenue pour parler. Exclure un membre → les autres s'entendent encore.
4. [S] `/nourriture satiete B 0` → B ne sprinte plus, mais ne perd pas de vie.
5. [S] `/entreprise creer restaurant "Essai" A`, puis viser un feu de camp : `/entreprise poste ajouter essai`. A achète un panier à
   l'échoppe (onglet Vivres) et cuisine 15 secondes → B mange le plat.
6. Tous au même endroit 10 minutes, puis combat général → noter les images par seconde (F3) de chaque PC.

Listes complètes : [combat](../gameplay/COMBAT_ARMES.md) §7, [recette](../operations/RECETTE_GAMEPLAY.md).

## 5. Les décisions qui bloquent

1. **Quels clans ouvrir ?** Uchiha et Hyūga seulement, ou attendre Senju et Aburame ?
2. **Comment obtenir un clan ?** Les sessions de clan, décidées le 24/10, ne sont pas codées. Le staff peut le donner à la main,
   comme les stades du Sharingan.
3. **Quel rythme d'apprentissage ?** Une séance par technique toutes les 20 heures : sans professeur, 12 jours pour un rang A, 20
   pour un rang S. En deux semaines, les hauts rangs ne seront presque pas testés.
4. **Ouvrir avec les techniques actuelles**, ou attendre le taï et le ken ?
5. **Garder les 6 stats pendant l'alpha**, ou passer à 4 avant ?
6. **Combien de joueurs**, et quand ouvrir le launcher ?

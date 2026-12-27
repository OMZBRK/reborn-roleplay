# Reborn Affinités — l'épreuve des éléments

> **Fiche technique, 2026-12-27.** Mod client `reborn-affinites` (`minecraft/mod-affinites`) et paquet `affinite/` de ShinobiAbilities.
> La règle du jeu, vue du joueur : [`../gameplay/APPRENTISSAGE.md`](../gameplay/APPRENTISSAGE.md) §4.2.
> Conçu et codé par le développeur de l'apprentissage ; relu, corrigé et essayé dans le vrai jeu avant livraison.

## 1. Qui fait quoi

| Côté | Classes | Rôle |
|---|---|---|
| Plugin | `affinite/Affinites` | ouvre les étapes, tire la graine, rejoue les gestes, **juge seul**, prévient les spectateurs (64 blocs) |
| Plugin | `affinite/Mudras` | le seul lien avec la barre de ShinobiCore |
| Plugin | `techniques/LearningMinigame`, `parchemin/SeanceService` | choisit l'épreuve, compte la séance |
| Les deux | `Regles`, `Epreuves` | **fichiers jumeaux**, identiques des deux côtés (`JumeauxTest`). Pas fixe de 20 ms : même graine, même partie |
| Mod | `Eleve`, `scene/*` | rejoue la partie, filme, anime, dessine ; `EcranAffinite` prend les gestes |

Une règle se change dans les deux copies, et **le plugin et le mod se publient ensemble**.

## 2. Le canal `reborn:affinite` (JSON)

- Serveur → mod : `debut` (élément, rang, place, titre, aide), `phase` (étape, graine ; `suite` si le parchemin se montre), `appui` (gestes
  d'un autre élève), `fin` (`ok`, `pourquoi`), `ferme`, `rien` (spectateur sorti de portée).
- Mod → serveur : `appui` (`phase`, `t`, `g`, `x`, `y` en millimètres), `ici` (`phase`, `t`, quatre fois par seconde), `ferme`, `rejoue`, `shaders`.
- **Le joueur est jugé à son heure** : le calcul ne dépasse jamais le `t` qu'il a annoncé, et ce `t` ne peut pas traîner de plus de 3 s.
  Avant, 0,6 s de retard suffisaient à faire rater un joueur juste. Muet plus de 3 s puis de retour, ou muet 10 s, il est tenu pour coupé
  (`COUPE`, ou `RATE` s'il perdait déjà pied) : rejouer d'un coup le temps perdu le ferait rater. Pendant les signes, un temps écoulé est
  excusé de même s'il se taisait depuis 1 s ; un signe faux, jamais.
- `shaders` n'est écouté que dans les 5 premières secondes, avant tout geste : plus tard, il effacerait un échec.

## 3. Les fins d'une séance

| Fin | Quand | Séance |
|---|---|---|
| `REUSSI` | carte « Réussi » | comptée, double avec un maître |
| `RATE` | manquée, abandonnée, ou interrompue alors que la moitié des fautes permises était dépensée (dès 1 aux rangs S, A et B, dès 2 en C et D) | perdue, 20 h |
| `COUPE` | coup, KO, menottes, gel, téléportation, départ | rien ; nouvel essai après `parchemins.coupure-minutes` (10) |
| `ANNULE` | mudras éteints, pack de shaders, arrêt du serveur | rien, tout de suite |

Le verdict est acquis dès qu'il tombe : un KO pendant la carte de fin ne l'efface pas. Le résultat reste au personnage qui s'entraînait.
Pendant toute l'épreuve, les touches ne changent pas l'objet en main, ne le jettent pas, et l'élève ne frappe personne. La sacoche, elle,
s'ouvre pendant les signes : une réussite sans le rouleau en main ne compte pas, un échec est écrit dans tous les cas.

## 4. Ce que ça coûte, et ce qui s'allège

Mesuré le 27/12 par le robot (§6), en 1920 × 1080 sur la puce Intel Iris Xe d'un PC portable, une seconde avec le dessin et une
seconde sans, temps médian d'une image :

| Étape | Avec | Sans |
|---|---|---|
| Canaliser, manteau complet du combat | 27,1 ms | 11,5 ms |
| Canaliser, aura légère | 9,3 ms | 9,4 ms |
| L'élément (Katon, le plus lourd) | 11,1 ms | 8,9 ms |
| L'élément (Raiton) | 9,3 ms | 9,0 ms |
| L'élément (Suiton, « Petit PC ») | 8,1 ms | 7,7 ms |

- **Le manteau de chakra se pèse tout seul** (`scene/Qualite.image`) : sous 45 images par seconde pendant 0,7 s, l'aura légère le
  remplace en fondu, jusqu'à la prochaine connexion.

- Personne ne s'entraîne : le mod sort à la première ligne, il ne coûte rien.
- « Petit PC » ou « Rapide » (particules réduites, ou préréglage Rapide) : pas de filtre de chaleur, l'aura légère d'office,
  moitié moins de particules. **L'épreuve se joue pareil.**
- Les autres élèves : rien hors de l'image, version simple au-delà de 24 blocs, lumière et particules limitées.
- Les shaders se compilent au chargement du jeu, pas à la première flamme.
- La lumière de la flamme reste sur un même bloc tant qu'elle bouge peu : elle refaisait le terrain deux à trois fois par seconde.

## 5. À savoir

- Le manteau de chakra est celui de Reborn Combat, appelé par réflexion : s'il change de forme, l'épreuve se joue sans lui (une ligne au journal).
- Un pack de shaders (Iris) ne dessine pas nos formes pendant la passe du monde. Tant que ce n'est pas repris, l'épreuve se referme.
- Images : mains de Schlum (CC BY-SA 4.0), symboles de ShounenSuki (CC BY-SA 3.0), crédits dans `textures/gui/credits.txt`.

## 6. L'essayer

- En jeu, sans enjeu : `/parchemin epreuve <élément> [rang] [maitre] [joueur]`, barre de mudras allumée (`/porte systeme on`).
- **Le robot** (`src/banc`, jamais livré) joue avec le clavier et la souris du jeu, capture, et mesure une seconde avec le dessin, une
  seconde sans. `./gradlew build jarBanc -x test`, puis lancer le client de `mod-hud` avec
  `-Dfabric.addMods=<reborn-affinites>;<banc>` et `-Dreborn.affinite.banc=<fichier d'ordres>`. Côté serveur, `-Dreborn.affinite.journal=true`
  écrit les étapes et les signes à composer dans la console.

## 7. Prendre une nouvelle livraison

1. Renommer : `fr.reborn.essai.affinite` → `fr.reborn.affinite`, `reborn:essai_affinite` → `reborn:affinite`, `reborn-essai-affinite` → `reborn-affinites`.
2. Comparer avec notre copie : nos corrections (retard, repos après interruption, qualité, lumière, place devant l'élève) ne sont pas dans la sienne.
3. `JumeauxTest`, puis le robot sur les cinq éléments, puis la publication des deux jars ensemble.

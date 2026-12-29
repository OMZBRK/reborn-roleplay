# Ajouter une technique au combat

> **Pour ceux qui font les techniques** (natures, taï, ken, clans, lignées). Une page : ce qu'il faut respecter pour que ta
> technique marche avec le reste de Reborn sans rien demander à personne. Au 29/12/2026 (combat 1.209 / 2.248, pas encore en ligne).
> Le détail du moteur : [`INTEGRATION_COMBAT.md`](./INTEGRATION_COMBAT.md). Les huit emplacements :
> [`EMPLACEMENTS_TECHNIQUES.md`](../gameplay/EMPLACEMENTS_TECHNIQUES.md).

---

## 1. Ce qui se fait tout seul

Une technique ajoutée au catalogue du combat (`Techniques`) apparaît d'elle-même :

- dans les **emplacements** du personnage, avec un rang déduit de sa ligne dans l'arbre ;
- dans les **parchemins et les séances**, si c'est une technique de nature ;
- sur la **barre** en combat, avec son icône et sa recharge.

---

## 2. Les six règles

1. **L'identifiant ne change plus jamais** une fois publié : il est rangé dans les personnages. Minuscules, chiffres et `_`,
   48 caractères au plus.
2. **Technique de nature : le préfixe compte.** `katon_`, `raiton_`, `futon_`, `suiton_` ou `doton_`. C'est lui qui l'ouvre à
   tous les styles, exige l'affinité et fixe son prix en chakra. `kaminari_` vaut `raiton_`. Un autre préfixe ne crée **pas** de nature : la
   technique serait prise pour celle d'un style, sans affinité ni parchemin. Une nature de plus se décide d'abord avec nous.
3. **Technique de clan ou de lignée** : `clan_<clan>_<nom>` (`clan_uchiha_boule`). Elle part de tous les styles. Le début de
   l'identifiant suffit à la réserver : une ligne dans `techniques-reservees` (`clan_uchiha: ["Uchiha"]`). La Copie de Jutsu ne
   la prend jamais.
4. **Les autres** (`ken_`, `tai_`, `juken_`…) appartiennent au style où elles sont rangées. Elles se débloquent dans l'arbre (F9) et ne
   coûtent du chakra que si on le règle (`energie.cout.<identifiant>`). Seules les `ken_` suivent le prix de leur grade.
5. **Tout dégât passe par `CombatService.porter`**, tout recul ou étourdi par `peutViser`. Jamais `setHealth`.
6. **Deux icônes**, au nom de l'identifiant : `<id>.png` (128 × 128) et `<id>_p.png` (64 × 64), dans
   `textures/gui/technique/`. Sans elles, le jeu montre deux initiales.

Un nom, une phrase de description sans jargon, en français avec ses accents, **300 caractères au plus** (la fiche coupe au-delà), sans
écriture japonaise, sur l'icône et dans les effets non plus.

### Quelle stat la fait frapper fort

| Début de l'identifiant | Dégâts | Stat |
|---|---|---|
| une nature | technique : force doublée | Chakra |
| `kaminari_` | technique de Raiton : force doublée | Chakra |
| `clan_uchiha_boule`, et le feu des corbeaux | technique de Katon : force doublée | Chakra |
| `ken_` | coup d'arme, doublé si la technique se paie (`Regles.PAYANTES`) | Kenjutsu |
| `tai_` | coup à mains nues, doublé de la même façon | Taïjutsu |
| `juken_` | coup à mains nues | Taïjutsu |
| un nouveau `clan_…` | coup, selon le style pris | à déclarer dans `Regles.natureDuCoup` (CombatPont) pour en faire une technique |

### Fermer une technique

`techniques-fermees: ["identifiant"]` dans la configuration du plugin : elle disparaît pour les joueurs, le staff la garde pour
l'essayer. C'est le cas du Royaume Cauchemardesque. `familles-fermees: ["kaminari"]` fermerait de même toute une famille, d'après
le début de l'identifiant ; livrée vide. Fermer empêche de lancer, pas de tirer le parchemin : à éviter pour une technique de nature déjà apprise.

---

## 3. Le rang

| Ligne dans l'arbre | Nature | Points d'arbre | Style |
|---|---|---|---|
| 1re | D | 0 | D |
| 2e | C | 1 | C |
| 3e | B | 2 | B |
| 4e | A | 3 | A |
| 5e | S | 4 et plus | S |

Un autre rang se règle : `/emplacements rang <identifiant> A`, ou dans le `techniques.yml` livré avec ShinobiCore. Les techniques de style
et de clan y ont déjà le rang voulu par leur auteur : **donne le tien en livrant**, une technique à 0 point serait sinon de rang D.

---

## 4. Ce qu'il manque pour l'alpha

| Famille | Objectif | Aujourd'hui | À faire |
|---|---|---|---|
| Suiton | 3 D, 3 C, 2 B, 2 A, 1 S | complet | — |
| Katon, Fūton, Doton | pareil | 3 D, 3 C, 1 B, 1 A, 1 S | **1 B et 1 A par nature**, six en tout |
| Raiton, Kaminari comprise | pareil | 3 D, 3 C, 1 B, 3 A, 2 S | **1 B** |
| Ken | 2 D, 2 C, 1 B, 1 A, 1 S | Kenjutsu : tout sauf le S (et une aura en D) ; Kenjutsu lourd : pareil, avec deux A | **1 S** |
| Taï | pareil | Taïjutsu : tout sauf le S (et une aura en D) | **1 S** |
| Uchiha | un passif de rang C, puis B, A, S | Sharingan (C), Copie de Jutsu (B), Boule de Feu Suprême (A), Royaume Cauchemardesque (S, fermé) | décider du rang S |
| Hyūga | pareil | Tourbillon Divin (B), Les 64 Poings (A), Lions Jumeaux (S) ; le passif est le Byakugan de Reborn (O) | — |
| Kaguya | pareil | le style Shikotsumyaku, sans technique propre | tout |
| Autres clans | pareil | rien | tout |

---

## 5. Essayer sans être gêné

Sur le serveur de développement, un membre du staff tape `/emplacements libre <joueur>` : ni emplacement, ni apprentissage pour
ce joueur jusqu'à sa déconnexion. L'affinité reste exigée.

---

## 6. Livrer

**Pars toujours de la dernière livraison de l'autre développeur** : le combat est fait à deux
([`INTEGRATION_COMBAT.md`](./INTEGRATION_COMBAT.md) §1.1).

**Les deux jars ensemble** (mod et plugin), numéros montés, plus quelques lignes :

- les techniques ajoutées : identifiant, nom, rang voulu ;
- les identifiants supprimés, s'il y en a ;
- les nouveaux réglages et messages réseau ;
- d'où viennent les animations, sons et images.

Le reste est dans [`INTEGRATION_COMBAT.md`](./INTEGRATION_COMBAT.md) §6.

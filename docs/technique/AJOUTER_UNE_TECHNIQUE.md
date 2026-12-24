# Ajouter une technique au combat

> **Pour ceux qui font les techniques** (natures, taï, ken, clans, lignées). Une page : ce qu'il faut respecter pour que ta
> technique marche avec le reste de Reborn sans rien demander à personne. Au 24/12/2026.
> Le détail du moteur : [`INTEGRATION_COMBAT.md`](./INTEGRATION_COMBAT.md). Les huit emplacements :
> [`EMPLACEMENTS_TECHNIQUES.md`](../gameplay/EMPLACEMENTS_TECHNIQUES.md).

---

## 1. Ce qui se fait tout seul

Une technique ajoutée au catalogue du combat (`Techniques`) apparaît d'elle-même :

- dans les **emplacements** du personnage, avec un rang déduit de sa ligne dans l'arbre ;
- dans les **parchemins et les séances**, si c'est une technique de nature ;
- sur la **barre** en combat, avec son icône et sa recharge.

---

## 2. Les cinq règles

1. **L'identifiant ne change plus jamais** une fois publié : il est rangé dans les personnages. Minuscules, chiffres et `_`,
   48 caractères au plus.
2. **Technique de nature : le préfixe compte.** `katon_`, `raiton_`, `futon_`, `suiton_` ou `doton_`. C'est lui qui l'ouvre à
   tous les styles, exige l'affinité et fixe son prix en chakra.
3. **Sans ce préfixe**, elle appartient au style où elle est rangée. Elle se débloque dans l'arbre (F9) et ne coûte du chakra que
   si on le règle (`energie.cout.<identifiant>` dans la configuration du plugin).
4. **Tout dégât passe par `CombatService.porter`**, tout recul ou étourdi par `peutViser`. Jamais `setHealth`.
5. **Deux icônes**, au nom de l'identifiant : `<id>.png` (128 × 128) et `<id>_p.png` (64 × 64), dans
   `textures/gui/technique/`. Sans elles, le jeu montre deux initiales.

Un nom, une phrase de description sans jargon, en français, sans écriture japonaise.

---

## 3. Le rang

| Ligne dans l'arbre | Nature | Points d'arbre | Style |
|---|---|---|---|
| 1re | D | 0 | D |
| 2e | C | 1 | C |
| 3e | B | 2 | B |
| | | 3 | A |
| | | 4 et plus | S |

Une technique de nature de rang **A ou S** se règle : `/emplacements rang <identifiant> A`, ou dans le `techniques.yml` livré
avec ShinobiCore.

---

## 4. Ce qu'il manque pour l'alpha

| Famille | Objectif | Aujourd'hui | À faire |
|---|---|---|---|
| Chaque nature | 3 D, 3 C, 2 B, 2 A, 1 S | 3 D, 3 C, 1 B, 1 A, 1 S | **1 B et 1 A par nature**, dix en tout |
| Taï, ken | 2 D, 2 C, 1 B, 1 A, 1 S chacun | les coups des styles, plus nombreux, rangés par l'arbre | choisir les sept de chaque voie |
| Clans et lignées | un passif de rang C, puis B, A, S | le style Shikotsumyaku (Kaguya), sans technique propre | tout |

---

## 5. Essayer sans être gêné

Sur le serveur de développement, un membre du staff tape `/emplacements libre <joueur>` : ni emplacement, ni apprentissage pour
ce joueur jusqu'à sa déconnexion. L'affinité reste exigée.

---

## 6. Livrer

**Les deux jars ensemble** (mod et plugin), numéros montés, plus quelques lignes :

- les techniques ajoutées : identifiant, nom, rang voulu ;
- les identifiants supprimés, s'il y en a ;
- les nouveaux réglages et messages réseau ;
- d'où viennent les animations, sons et images.

Le reste est dans [`INTEGRATION_COMBAT.md`](./INTEGRATION_COMBAT.md) §6.

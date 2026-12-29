# Emplacements de techniques

> **Fiche système, 28/12/2026.** Codé et essayé sur un serveur local avec le vrai client (§7). **Allumé sur le serveur dev depuis le
> 24/12** (`/emplacements systeme on`) ; reste l'essai à deux joueurs. Un serveur neuf démarre éteint. Première version : `reborn-hud` 0.5.2, ShinobiCore, ShinobiAbilities et RebornCombat r3.
> **Emplacements de tous rangs, sans délai** : `reborn-hud` 0.5.3 et ShinobiCore, **le mod d'abord** (§5).
> **Avec le combat 1.74** (publié sur le dev le 25/12) : techniques de clan, du Kenjutsu et du Jūken, rangs ci-dessous.
> **Avec le combat 1.209** (assemblé le 29/12, **pas en ligne**) : 28 techniques de plus et 5 Suiton de moins, marquées « 1.209 ».
> Décisions : [`DECISIONS.md`](../pilotage/DECISIONS.md), 24/12, planche « Pour l'alpha », puis « tous rangs, sans délai ».
> Voir aussi [`COMBAT_ARMES.md`](./COMBAT_ARMES.md) (le combat) et [`APPRENTISSAGE.md`](./APPRENTISSAGE.md) (les parchemins).

---

## 1. En une phrase

**Un personnage se bat avec huit techniques, choisies à l'avance parmi celles qu'il connaît.** Il les pose hors combat ; en
changer une demande un jeton.

---

## 2. Les règles

| Règle | Valeur de départ | Réglage (`techniques.yml`) |
|---|---|---|
| Emplacements par personnage | **8, de tous rangs** | `emplacements` |
| Ce qu'on y pose | n'importe quelle technique **connue**, du rang D au rang S | — |
| Poser dans un emplacement vide | gratuit | — |
| Changer une technique posée | **1 jeton**, contre n'importe quelle autre | — |
| Délai entre deux changements | **aucun** pour l'instant | `changement.delai-jours` |
| Jetons d'un personnage au départ | 1 | `changement.jetons-depart` |
| Échanger deux touches | gratuit | — |
| Vider un emplacement | impossible pour le joueur : vider puis reposer contournerait le jeton | — |

- **Tout se règle hors combat** : ni combat en cours, ni style pris, ni duel, ni à terre. Une phrase dit pourquoi.
- **Une technique ne prend qu'un emplacement.**
- **Oubliée ou retirée du serveur** : elle reste affichée, éteinte, et se remplace sans jeton. Changer de rang ne lui fait rien.
- **Technique de style refermée dans l'arbre** (points remis à zéro) : elle garde sa case, éteinte, et repart dès qu'on la
  rouvre. La remplacer coûte le jeton : sinon remettre l'arbre à zéro offrirait un changement.
- **Technique de clan quand le personnage change de clan**, ou technique que le serveur ferme : elle reste affichée, éteinte, et se
  remplace sans jeton. Le joueur n'y est pour rien.
- **Les treize techniques des Poings supprimées par le combat 1.74** : leur case se vide seule, une phrase le dit, et un jeton est
  rendu à celui qui avait déjà payé un changement. **Pareil avec le 1.209** pour cinq Suiton : Mille aiguilles, Balles d'eau, Cloche des
  abysses, Muraille d'eau, Maelstrom. Elles ne reviennent pas et rien ne les remplace (décidé le 29/12) : leurs séances et leurs parchemins sont perdus, et une séance commencée
  quitte la fiche.
- **Technique d'un autre style** : elle garde sa place, pâle, et ne part pas tant que le bon style n'est pas pris.
- Les jetons appartiennent au **personnage**, pas au compte.
- **Se déconnecter ne met pas fin au combat** : au retour, le verrou court toujours.
- **Huit au plus.** Un serveur peut en régler moins ; les touches en trop ne font rien.

### Remettre une limite plus tard

Deux réglages de `plugins/ShinobiCore/techniques.yml`, puis `/sc reload`, sans mise à jour du mod :

```yaml
emplacements: {D: 2, C: 2, B: 2, A: 1, S: 1}   # tant par rang, à écrire en entier : un rang absent n'a aucun emplacement
changement:
  delai-jours: 7                               # 0 = aucun délai
```

- `emplacements: 8` (un nombre) revient aux emplacements de tous rangs. Passer de l'un à l'autre ne coûte aucun jeton et les
  techniques gardent leur touche tant que leur rang a une place. Celles en trop sortent de la barre et reviennent avec les
  emplacements de tous rangs, sauf si le joueur a changé une case entre-temps.
- Avec une répartition par rang, on ne remplace une technique que par une autre du même rang, et une technique dont le rang change
  devient « perdue » : remplacement gratuit.
- La date du dernier changement payé est toujours gardée : remettre un délai s'applique aussi aux changements récents.

### Connaître une technique

| Technique | Comment |
|---|---|
| **De nature** (Katon, Suiton…) | parchemin, séances, professeur ([`APPRENTISSAGE.md`](./APPRENTISSAGE.md)) ou don du staff ; l'affinité reste exigée |
| **Kaminari** (1.209) | c'est du **Raiton** : même affinité, mêmes parchemins, séances et professeurs |
| **D'un style** (Katana, Jambes…) | arbre de compétences (F9) ; celles qui coûtent 0 point sont connues d'office, si le style est ouvert au personnage. Pas d'apprentissage pour le moment (décidé le 29/12) |
| **D'un clan** (Uchiha) | être du clan, puis l'arbre. Le Sharingan coûte 1 point et demande un œil éveillé (stade 1 dans la fiche) |

Les enchaînements au clic et à R ne demandent aucun emplacement : ce sont les coups du style, pas des techniques posées.

### Les rangs

Le rang d'une technique vient, dans l'ordre : du réglage `rangs`, sinon de sa place dans l'arbre du combat.

| Place | Nature | Style |
|---|---|---|
| 1re ligne, ou 0 point | D | D |
| 2e ligne, ou 1 point | C | C |
| 3e ligne, ou 2 points | B | B |
| 4e ligne, ou 3 points | A | A |
| 5e ligne, ou 4 points et plus | S | S |

Les 4e et 5e lignes d'une nature comptent depuis le combat 1.209. Les techniques fortes d'avant sont restées en 3e ligne : leur rang est
réglé à la main.

| Nature | D | C | B | A | S |
|---|---|---|---|---|---|
| Katon | Souffle de feu, Fleurs du phénix, Traînée ardente | Boule de feu, Couronne ardente, Cendres ardentes | Éruption | Pluie de météores | Astre ardent |
| Raiton | Chaîne d'éclairs, Dards de foudre, Onde foudroyante | Percée foudroyante, Orbe foudroyant, Rayon foudroyant | Cage de foudre | Foudre céleste ; 1.209 : Percée de la foudre noire, La Sphère noire | Jugement du tonnerre ; 1.209 : La Panthère noire |
| Fūton | Lame de vent, Paume de vent, Lames croisées | Bourrasque, Souffle du vide, Danse des faux | Trombe | Shuriken du vide | Œil du cyclone |
| Suiton (en ligne) | Mille aiguilles, Balles d'eau, Fouet d'eau | Ressac, Cloche des abysses, Canon d'eau | Muraille d'eau | Maelstrom | Grande cataracte |
| **Suiton (1.209)** | Senbon d'eau, Paume aqueuse, Fouet d'eau | Ressac, Serpent aqueux, Canon d'eau | Dôme aqueux, Prison aqueuse | Grande cataracte, Tsunami | Morsure du dragon aqueux |
| Doton | Mâchoire de pierre, Éclats de roche, Rempart | Poing du colosse, Chute des stèles, Forêt de pics | Étau de la montagne | Fracture du monde | Astre de pierre |

| Style ou clan | D | C | B | A | S |
|---|---|---|---|---|---|
| Kenjutsu | Croissant d'acier ; 1.209 : Triple estoc, Lame de chakra (aussi au Kenjutsu lourd) | Pas de l'ombre ; 1.209 : Lune montante | Ruée des dix lames | 1.209 : Les cinq entailles du ciel | — |
| Kenjutsu lourd (1.209) | Fendeur de terre, Le Revers | Le Tourbillon, Le Harpon | La Meule | La lame qui fend les montagnes, Le Rempart | — |
| Taïjutsu (1.209) | Ouragan de la feuille, L'Escalier du singe, Poings de chakra | Vent ascendant, Renversement de la montagne | Météore | Le Poing qui arrête le monde | — |
| Jūken (Hyūga) | — | — | Tourbillon Divin | Les 64 Poings | Lions Jumeaux |
| Uchiha | — | Sharingan | Copie de Jutsu | Boule de Feu Suprême | Royaume Cauchemardesque (fermé) |

Le Suiton du 1.209 atteint le barème de l'alpha (3 D, 3 C, 2 B, 2 A, 1 S). Il manque **une technique B** aux quatre autres natures,
et **une A** au Katon, au Fūton et au Doton. Le Raiton, avec Kaminari, a une A et une S de plus que prévu.

**Au tirage**, chaque technique a sa propre chance, celle de son rang : Kaminari n'est ni avantagée ni écartée. Le Raiton passe seulement de
1 à 3 rouleaux possibles en A et de 1 à 2 en S (réserves seulement), donc un rouleau A du Raiton sort trois fois plus souvent qu'un du Katon.

---

## 3. En jeu

- **Fiche (K), onglet Techniques**, ou **F8** (qui la referme aussi) : les huit emplacements sous le personnage, avec leur
  touche et le rang de leur technique. Sur un petit écran, la rangée passe sous les panneaux.
- Clic sur un emplacement : la liste de droite montre toutes les techniques connues, du rang S au rang D. Clic sur l'une
  d'elles : posée. Si elle est déjà sur une autre touche, les deux s'échangent, sans jeton.
- Emplacement déjà pris : une confirmation annonce le jeton (et la date du prochain changement s'il y a un délai).
- Glisser un emplacement sur un autre échange leurs touches.
- **En combat**, les touches **1 à 8** lancent les huit techniques, avec n'importe quel style. La 9e case disparaît.

---

## 4. Pour le staff

**Donner un jeton : F7 › Outils › Jetons**, ou « Donner des jetons… » dans le menu « Plus » d'une fiche (27/12, Modérateur et
plus). Joueur en ligne ou non, type, quantité de 1 à 10, motif facultatif ; chaque don est au journal. F7 donne seulement :
reprendre un jeton se fait par la commande.

Commande `/emplacements`, permission `shinobicore.emplacements.staff` ; `voir` et `jeton` sont ouverts dès le grade Modérateur.

| Commande | Effet |
|---|---|
| `/emplacements systeme <on\|off>` | allumer ou éteindre pour tout le serveur ; éteint, la barre libre du combat revient |
| `/emplacements voir <joueur>` | ses huit techniques, ses jetons, son délai |
| `/emplacements apprendre <joueur> <technique\|nature\|tout>` | lui faire connaître une technique, une nature entière, ou tout |
| `/emplacements oublier <joueur> <technique\|nature\|tout>` | l'inverse |
| `/emplacements poser <joueur> <1-8> <technique\|vide>` | poser ou vider sans jeton ni délai |
| `/emplacements jeton <joueur> <+n\|-n>` | donner ou reprendre des jetons (pseudo, `#N°` ou nom RP) |
| `/emplacements delai <joueur>` | effacer son délai (rien à faire tant qu'aucun délai n'est réglé) |
| `/emplacements rang <technique> <D\|C\|B\|A\|S\|auto>` | changer le rang d'une technique (affiché au joueur, suivi par les parchemins) |
| `/emplacements liste [rang\|nature]` | les techniques du serveur et leur rang |
| `/emplacements libre [joueur]` | **essais des développeurs** : ni emplacement ni apprentissage pour ce joueur, jusqu'à sa déconnexion |

---

## 5. Technique

**Le serveur décide, le mod affiche.** Un mod modifié qui envoie une technique non posée est refusé.

```
RebornCombat ──catalogue()──► ShinobiCore : EmplacementsService ◄──► personnage (fichier du personnage)
     │                               ▲        │
     └──refusTechnique() avant ──────┘        └──► canal reborn:techniques ──► reborn-hud (barre, fiche)
        chaque lancement
```

- **`CombatService`** : `catalogue` (le combat donne la liste vivante de ses techniques), `refusTechnique` (connue et posée ?),
  `lancee` (la maîtrise monte).
- **Le mod du combat n'est pas modifié** : `reborn-hud` impose la barre par ses mixins (`Techniques.barre`,
  `Techniques.placer`). Si un nom change dans une livraison, la barre libre revient et le serveur refuse toujours.
- **Une technique ajoutée par un développeur apparaît seule**, avec un rang déduit de sa place. Rien à déclarer ici.
- **Parchemins** : toute technique de nature du combat entre d'elle-même au catalogue d'apprentissage.
- **Ordre de mise en ligne** : `reborn-hud` 0.5.3 avant ShinobiCore. Avec le 0.5.2, la liste d'un emplacement libre et vide reste
  vide. Le 0.5.3 marche avec l'ancien serveur : sans le champ `libre`, il affiche la répartition par rang.

### Données du personnage

| Clé | Contenu |
|---|---|
| `techniques-posees` | huit lignes `RANG:identifiant`, `VIDE` (emplacement de tous rangs) ou `RANG` (vide, par rang), dans l'ordre des touches |
| `technique-changee-le` | date du dernier changement payé (ms) |
| `jetons-technique` | nombre de jetons ; absent = `jetons-depart` |

### Canal `reborn:techniques` (JSON UTF-8, `v` = 1, champs inconnus ignorés)

| Sens | Message | Effet |
|---|---|---|
| S → C | `{"v":1,"t":"barre","actif":true,"libre":true,"cases":[{"r":"D","id":"katon_souffle"},{},…]}` | ce que lancent les touches ; à l'arrivée, au changement de personnage, après chaque changement |
| S → C | `{"v":1,"t":"barre","actif":false}` | système éteint, joueur en essai libre, ou aucun moteur de combat : barre du combat d'origine |
| S → C | `{"v":1,"t":"etat","libre":true,"cases":[…],"jetons":1,"prochain":0,"delai":0,"verrou":"…","techniques":[…]}` | l'écran ; `prochain` = ms avant le prochain changement permis ; `verrou` absent = on peut changer |
| S → C | `{"v":1,"t":"avis","ok":true,"texte":"…"}` | réponse à une demande |
| C → S | `{"v":1,"a":"ouvrir"}` | demande l'`etat` |
| C → S | `{"v":1,"a":"poser","c":2,"id":"katon_boule","jeton":false}` | `c` de 0 à 7 ; `jeton` = le joueur a confirmé la dépense |
| C → S | `{"v":1,"a":"echanger","c":0,"d":4}` | échange deux touches |

`libre` = emplacements de tous rangs ; absent = répartition par rang. Une entrée de `cases` : `r` (rang de la technique ; par rang,
celui de l'emplacement), `id` (absent = vide ; `{}` = vide et de tous rangs), `nom`, `perdu` (`true` = oubliée, retirée, ou d'un
autre rang que son emplacement : remplacement gratuit). Une entrée de `techniques` (seulement celles que le personnage connaît) : `id`, `nom`, `r`, `nature`, `style`, `desc`.

---

## 6. Avec les parchemins

| Système | Ce qui sort des bibliothèques et des rouleaux au hasard |
|---|---|
| **Éteint** | rien ne change : les techniques d'avant ; celles du combat se lancent sans être apprises |
| **Allumé** | les techniques de **nature** du combat ; celles d'avant seulement si `parchemins.anciennes-techniques: true` |

- Le staff donne toujours le rouleau qu'il veut : `/parchemin donner <joueur> <technique>`.
- Une technique du combat demande ses séances : l'épreuve rapide de l'étagère la refuse.
- Allumer ou éteindre refait le tirage des étagères.

---

## 7. Vérifié

**Le 24/12, serveur Purpur 26.3 local et vrai client, un joueur.** Poser les huit, remplacer avec jeton puis refus sous délai,
échanger, lancer (chakra et recharge), technique d'un autre style, technique oubliée puis remplacement gratuit, essai libre,
rang changé en direct, `/combat reload`, `/sa reload`, parchemin lu et séance commencée, redémarrage du serveur, système éteint
puis rallumé, pose par le staff, étagères avec et sans le plugin du combat, rouleau de rang S indestructible et place rendue.

**Le 25/12, mêmes conditions, tous rangs et sans délai** (`reborn-hud` 0.5.3, ShinobiCore) : un personnage de la 0.5.2 retrouve ses
techniques sur les mêmes touches ; rang S posé dans l'ancienne case C vide, sans jeton ; rang D remplacé par un rang A avec un
jeton ; refus sans jeton ; second changement aussitôt après ; échange entre un D et un S ; redémarrage du serveur ; rang S lancé en
combat depuis une ancienne case D ; fiche verrouillée tant qu'un style est pris.

**Pas encore essayé : à deux joueurs.** Verrou en plein combat, à terre, et déconnexion pendant un affrontement.

---

## 8. À trancher

| Sujet | Aujourd'hui | Question |
|---|---|---|
| Répartition par rang et délai | aucune limite (décidé le 24/12, « pour le moment ») | à revoir après l'alpha : rien n'empêche huit rangs S |
| Jetons | 1 au départ, puis donnés par le staff | en vendre, en gagner ? |
| Passifs de clan (rang C) | prévus hors des huit emplacements ; le Sharingan du combat, lui, en prend un | l'en sortir quand il sera sur la touche O ? |
| Style de départ de chaque voie | pas commencé | à voir avec ceux qui font les styles |

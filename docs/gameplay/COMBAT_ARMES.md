# Combat d'armes et techniques

> **Fiche système, à jour au 28/12/2026.** Décrit le combat **1.74 / 2.90, publié sur le serveur dev le 25/12**. Joué avec le vrai
> client sur un serveur local, contre des adversaires simulés ; **jamais à deux vrais joueurs** (essais : §7). La version d'avant
> (1.32 / 2.45, en ligne le 24/12) n'avait ni Kenjutsu, ni Jūken, ni techniques Uchiha.
>
> Remplace les coups à mains nues (M1) et la garde de ShinobiCombat, sauf accroché à un mur.
> Côté technique : [`../technique/INTEGRATION_COMBAT.md`](../technique/INTEGRATION_COMBAT.md).

---

## 1. En une phrase

**On choisit un style de combat, on enchaîne des coups, et on se défend au bon moment.** Les dégâts viennent des stats du
personnage, les techniques se paient avec son chakra, et perdre mène au KO de Reborn, jamais à une mort Minecraft.

---

## 2. Entrer en combat

- **L** : prendre ou ranger son dernier style. **Maintenir L** : choisir le style.
- Pas besoin d'objet en main : l'arme apparaît avec le style.
- La caméra passe à l'épaule en style de combat, et revient ensuite.
- Hors style, le clic gauche ne blesse aucun joueur.
- **La roue ne montre que les styles permis** : ceux du serveur, et ceux du clan du personnage.
- **Le Shikotsumyaku est réservé au clan Kaguya, le Jūken au clan Hyūga.** Un autre personnage voit « Style Jūken réservé au clan
  Hyūga. »
- **Version prévue pour l'ouverture : tous les styles** (décision du 23/12), avec `contenu-tiers: true` sur le serveur. À `false`, le réglage
  de départ, seuls Taïjutsu, Jambes, Shikotsumyaku et Jūken sont ouverts : c'est la version de repli
  ([détail](../technique/INTEGRATION_COMBAT.md#73-liste-par-style)).

| Style | Stat | En bref |
|---|---|---|
| Katana | Kenjutsu | combos de lame, fourreau, coupe finale |
| Griffes | Kenjutsu | lacère, bondit, saisit |
| Taïjutsu (avant : « Poings ») | Taïjutsu | poings, coudes, genoux et pieds ; coups rapides |
| Jambes | Taïjutsu | peu de coups, mais lourds |
| Tantō | Kenjutsu | lame courte, on frappe en entrant |
| Chaînes | Kenjutsu | tient à distance, attire |
| Shikotsumyaku (clan Kaguya) | Kenjutsu | les os sortent du corps : valse à six temps, frappes tout autour |
| Kenjutsu | Kenjutsu | un sabre : six coupes, une grande taille, trois techniques |
| Jūken (clan Hyūga) | Taïjutsu | paumes ouvertes, onde de chakra à distance, trois techniques |

**Les coups du Shikotsumyaku** (ce sont des lames : la stat Kenjutsu compte, et un personnage blessé ne peut pas s'en servir)

| Geste | Coup |
|---|---|
| Clic gauche, 6 fois | valse à six temps ; le dernier fait jaillir une salve d'os autour de soi |
| R | percée ; **maintenir** : tous les os jaillissent, 3 impacts, 6,5 blocs autour |
| 1 ou 2 clics puis R | envolée |
| 3 ou 4 clics puis R | trois tours de valse, avec des phalanges tirées jusqu'à 11 blocs |
| 5 ou 6 clics puis R | révérence : un os géant sort du sol et projette en l'air |
| En courant | vrille ; avec R, ruée |
| En l'air | deux coups légers, ou R pour plonger |
| Esquive (G) puis clic gauche | contre |

**Les coups du Taïjutsu, du Kenjutsu et du Jūken**

| Geste | Taïjutsu | Kenjutsu | Jūken |
|---|---|---|---|
| Clic gauche, 6 fois | combo de poings et de pieds | six coupes | deux séries de six paumes |
| R | coup de pied tournant | grande taille | onde de chakra, jusqu'à 16 blocs |
| En courant | coup direct | coup direct | paume glissée |
| En l'air, 4 clics | combo qui monte, puis écrase | pareil | pareil |
| En l'air, R | talon marteau | plongeon | paume plongeante |
| Esquive (G) puis clic gauche | contre | contre | contre |

---

## 3. Les touches

| Touche | Avec un style | Sans style |
|---|---|---|
| **L** | ranger le style ; maintenir : en choisir un | reprendre le dernier ; maintenir : choisir |
| Clic gauche | enchaîner les coups | rien sur un joueur, une phrase rappelle L |
| **R** | coup lourd ; maintenir pour le charger | rien |
| **C** | garde ; juste avant l'impact : parade | rien, sauf au mur (parade de Reborn) |
| Clic droit | garde aussi | utiliser ; au mur, parade si Garde n'a pas de touche |
| **G** + direction | esquive ; clic gauche aussitôt après : contre | dash de Reborn |
| **V** | maintenir : recharger son chakra, pleine en moins de 3 s | pareil |
| **X** | course de chakra | pareil |
| **Maj + Espace** | saut chakraïque : maintenir, viser, relâcher | pareil |
| Espace en l'air | double saut du style | double saut de Reborn, s'il est appris |
| **1 à 9** | lancer la technique de la barre | objet de la barre |
| **F8** | placer les techniques sur la barre ; [emplacements](./EMPLACEMENTS_TECHNIQUES.md) allumés : ouvre la fiche | rien, une phrase le dit ; emplacements allumés : ouvre la fiche |
| **F9** | arbre de compétences | pareil |

- **Tout se règle** dans Paramètres → Commandes → Combat. Une touche choisie par le joueur n'est jamais changée.
- **Une touche, une action.** Garde et parade n'ont qu'une ligne dans les réglages, esquive et dash aussi.
- **C ou G sert déjà à autre chose** (s'accroupir sur C, par exemple) : l'autre action la garde, Garde ou Esquive reste sans
  touche. Une touche que le joueur a lui-même donnée à Garde ou Esquive reste, même en double : une phrase le lui dit. Le clic droit garde toujours, au mur aussi. Une phrase le dit une fois : « C te sert à t'accroupir — garde au clic droit ».
- **Une touche du combat sans rien, ou en double**, est signalée une fois en jeu : « Recharger n'a pas de touche — choisis-la
  dans Paramètres, Commandes ».
- **La course de chakra continue** quand on prend un style. Frapper, garder, lancer une technique, recharger ou charger un
  saut l'arrête ; l'esquive, le double saut et relâcher une touche, non. Un coup reçu l'arrête aussi : 5 s avant de repartir
  avec un style, 30 s sans.
- **Recharger** se fait immobile ; le coup d'un adversaire coupe la recharge 0,6 s, puis elle repart si V est encore tenue. Charger
  un saut l'arrête. La méditation (`/meditation`, menu) reste à part, lente.
- **Style pris** : lâcher un objet, dégainer, échanger les mains, la molette et le choix d'un sort sont coupés.
- **Fourreau ou rugissement** (Katana et Griffes) n'a pas de touche au départ : à choisir dans les réglages.
- **Cachées**, car elles doublent Reborn : réglages de vue, changement d'épaule, coupe libre à la souris.

**Toutes les autres touches** (clavier AZERTY, valeurs de départ) :

| Touche | Action | Touche | Action |
|---|---|---|---|
| Z Q S D | se déplacer | Espace | sauter |
| Maj gauche | s'accroupir | Ctrl gauche | trot, sprint |
| E | sacoche | A | lâcher un objet |
| F | ramasser, contextuel | W | dégainer |
| Y | concentration | U | mudras |
| O | Byakugan | K | fiche |
| J | faction | M | carte |
| T | tchat | ! | commande |
| B | radio | H | portée de la voix |
| I | couper le micro | F10 | réglages de la voix |
| ; | animations | P | mode photo |
| Alt gauche | regard libre | F5 | vue |
| F1 | cinéma | F2 | capture |
| F7 | poste de garde (staff) | F11 | plein écran |
| Entrée, Retour | accepter, refuser | Tab | liste des joueurs |

### Ce qu'on voit à l'écran

- **La barre de techniques** prend la place de la barre d'objets : neuf petites icônes sans fond, grisées si le chakra
  manque, avec le temps restant quand elles rechargent.
- **La garde** est un trait fin autour du viseur : doré pendant la parade, bleu ensuite, et il se vide à chaque coup.
- **Des mots courts** sous le viseur : Parade, Paré, Bloqué, Garde percée, Garde brisée, Étourdi.
- **Une ligne au-dessus de la barre** : le style pris, la technique lancée, « Pas assez de chakra ».
- **Une seule jauge de chakra**, celle du personnage en haut à gauche.
- **Tout disparaît** quand on range le style.

---

## 4. Se défendre

- **Sortir son style** reste possible quand on est étourdi à mains nues : sinon, attaqué désarmé, on ne pourrait ni garder
  ni esquiver. En changer une arme en main attend la fin de l'étourdissement, du geste ou de l'esquive.
- **La garde** arrête les coups de face. Chaque coup vide sa barre ; à zéro, elle casse et tu es étourdi environ 2 s.
- **La parade** : garde levée dans les 0,4 s avant l'impact. Elle ouvre une riposte et rend de la garde.
- **Contre une technique, la garde n'arrête que 30 % des dégâts**, et sa barre baisse d'autant plus que la technique est forte. Une
  technique ne se pare jamais : le mieux est d'esquiver. Une garde cassée par une technique n'étourdit pas.
- **Le Tourbillon Divin et les 64 Poings ne se gardent pas** : ils font tomber la garde et blessent à plein.
- **Le coup lourd** casse la garde. Il ne passe pas la parade.
- **L'esquive** rend intouchable un court instant, puis attend **2 s**. Le temps restant se voit dans la rangée de recharges.
- **Un coup paré, gardé ou esquivé ne met jamais KO**, même s'il était mortel.
- Courir ne protège plus de rien.
- Se faire toucher pendant les signes annule la technique.
- **Éclair noir** : R à l'instant exact où un coup touche. Très fort, une fois toutes les 15 s.

---

## 5. Les techniques

> **Huit techniques choisies à l'avance** : allumé sur le dev depuis le 24/12 ([`EMPLACEMENTS_TECHNIQUES.md`](./EMPLACEMENTS_TECHNIQUES.md)).
> Seules les techniques connues et posées partent, sur les touches 1 à 8.

Cinq natures, neuf techniques chacune, plus celles de certains styles et de certains clans. **Celles des natures et du clan Uchiha
partent de tous les styles** ; le Taïjutsu et le Shikotsumyaku n'en ont pas d'autres.

| Rang | Coût en chakra | Exemples |
|---|---|---|
| Genin | 2 000 | Souffle de feu, Chaîne d'éclairs, Lame de vent, Mille aiguilles, Mâchoire de pierre |
| Chūnin | 5 000 | Boule de feu, Orbe foudroyant, Bourrasque, Ressac, Chute des stèles |
| Jōnin | 12 000 | Astre ardent, Jugement du tonnerre, Œil du cyclone, Grande cataracte, Astre de pierre |

- **Une seule réserve de chakra**, celle du personnage. La stat Contrôle réduit le coût. Une technique se paie une seule
  fois, quel que soit le style.
- **Pas assez de chakra** : une seule phrase, courte, au-dessus de la barre.
- **Il faut l'affinité** de la nature : pas de Katon sans affinité Katon.
- La stat Chakra augmente les dégâts. La roue des natures et les critiques s'appliquent.
- Les techniques propres aux autres styles (Jambes, Tantō, Katana…) sont gratuites : seule leur recharge les limite.
- Les anciennes techniques des Poings (Poing, Flux, Rafale, Divergence absolue, Roue, Phénix, Tornade…) n'existent plus.
- **Le grade n'est pas vérifié** : « genin » ou « jōnin » fixe seulement le prix (§8).
- **Mettre quelqu'un à terre avec un souffle, un cyclone ou une rafale ne l'achève pas** : la même technique s'arrête sur lui.
- **Se reconnecter ne rend pas les techniques** : leurs temps de recharge continuent.

### Kenjutsu

Ouvertes à qui prend le style, sans point d'arbre. Ce sont des coups de sabre : la stat Kenjutsu compte, pas la stat Chakra.

| Technique | Rang | Chakra | Recharge | Effet |
|---|---|---|---|---|
| Croissant d'acier | D | 2 000 | 8 s | une lame d'énergie file sur 11 blocs et tranche tout ce qu'elle traverse |
| Pas de l'ombre | C | 5 000 | 14 s | traverse la cible visée, à 13 blocs au plus, l'immobilise et la fend dans le dos |
| Ruée des dix lames | B | 12 000 | 24 s | 13 blocs de course, dix coupes, puis projette ceux qu'elle a emportés |

### Jūken, clan Hyūga

Dans l'ordre de l'arbre : chacune demande la précédente. Ce sont des coups à mains nues : la stat Taïjutsu compte.

| Technique | Rang | Points | Chakra | Recharge | Effet |
|---|---|---|---|---|---|
| Tourbillon Divin | B | 2 | 5 000 | 16 s | tourne 3 s : dissipe les techniques, frappe et expulse ceux qui sont pris dedans. La relancer l'arrête |
| Les 64 Poings | A | 3 | 12 000 | 26 s | 0,75 s de pose, puis une ruée de 18 blocs : la première cible debout est paralysée, frappée soixante-quatre fois, projetée. Te toucher pendant la pose l'annule |
| Lions Jumeaux | S | 5 | 15 000 | 70 s | deux lions de chakra pendant 20 s : le coup lourd devient une charge, un souffle ou un lion lancé, selon le geste |

Le Byakugan reste celui de Reborn, sur **O**.

### Clan Uchiha

Lancées depuis tous les styles. **Le clan suffit** : la Boule de Feu Suprême ne demande pas l'affinité Katon.

| Technique | Rang | Points | Chakra | Recharge | Effet |
|---|---|---|---|---|---|
| Sharingan | C | 1 | gratuit | — | s'ouvre et se ferme ; vue teintée de rouge |
| Copie de Jutsu | B | 2 | 5 000, plus le prix de la technique copiée | 25 s | Sharingan ouvert, regarde quelqu'un à 20 blocs : tu prends sa dernière technique, à renvoyer une fois |
| Boule de Feu Suprême | A | 3 | 12 000 | 20 s | une boule énorme ; touche tenue, un souffle de 3 s |
| Royaume Cauchemardesque | S | 5 | 15 000 | 60 s | enferme une cible du regard 5 s : ni geste, ni technique, ni objet. Le premier dégât la libère. **Fermé aux joueurs** |

- **Les tomoe sont le stade écrit dans la fiche du personnage**, de 1 à 3. À 0 : « Ton Sharingan n'est pas encore éveillé. » Il faut au
  moins un œil qui voit. Un Sharingan greffé s'ouvre aussi, sans donner les trois autres techniques.
- **Sharingan ouvert** : coups plus rapides de 12, 20 ou 30 % selon les tomoe, et esquives plus vives, dans tous les styles. En
  Taïjutsu et en Kenjutsu, deux tomoe ajoutent des flammes à certains coups ; trois, des doubles et un passage dans le dos de
  l'adversaire, changé en corbeaux.
- Dans l'arbre, la Copie demande le Sharingan, et le Royaume demande la Copie. La Boule de Feu Suprême ne demande rien.
- **La Copie ne prend jamais** une technique de clan, celle d'un style réservé, ni un Katon si tu n'as pas l'affinité.
- Ranger son style, tomber KO ou changer de personnage ferme le Sharingan.

**L'arbre de compétences** débloque les techniques propres aux styles. Il appartient au **personnage** : 3 points au
départ, puis 1 point toutes les 100 de maîtrise. Mettre un joueur à terre en donne 25, un monstre 2, un duel aucune.

---

## 6. Avec le reste de Reborn

- **KO** : à 0 PV on tombe à terre. Pendant **1,5 s**, un nouveau coup n'achève pas : la fin d'un combo ne fait pas
  perdre connaissance. Ensuite, un coup de plus rend inconscient ([`KO_ET_MORT_RP.md`](./KO_ET_MORT_RP.md)).
- **À terre, inconscient, porté, ligoté, menotté, en scène, à la douane, en création ou en mode staff** : aucun coup,
  aucune garde, aucune technique. Une phrase dit pourquoi, et le geste en cours s'arrête.
- **Un corps inconscient ne bouge plus** : ni coup, ni technique ne le pousse ou ne le soulève.
- **Blessé après un KO** : coups à mains nues seulement (Jūken compris), ni arme, ni os, ni technique, ni esquive.
- **Duel** : on ne touche que son adversaire. Les autres ne peuvent ni frapper ni être frappés.
- **Sur un mur** : le style se range et les coups de mur Reborn prennent la suite. Il revient en quittant le mur.
- **Un geste à la fois** : écran ouvert, tchat, narration, concentration, mudras, saut chargé et mode photo bloquent les
  coups. Une narration tenue par le staff (`+tenir`) laisse combattre.
- **Émote en style de combat** : elle se voit. Le premier clic l'arrête, le suivant frappe.
- **Vue** : à l'épaule tant qu'un style est pris. La vue d'avant revient en le rangeant.
- **Les os du Shikotsumyaku et les Chaînes** rentrent dès que le style se range : KO, émote, méditation, mur, quelqu'un sur
  le dos, invisibilité. En première personne, ou dos collé à un mur, on ne voit pas les siens. Tenue et cosmétiques restent visibles.
- **En portant quelqu'un** : ni esquive ni course, mais coups et techniques restent permis (§8).
- **Terrain d'entraînement** : règles habituelles, ni KO ni blessure.

---

## 7. Pour le staff

Commande `/combat` (aussi `/murasama`), permission `reborncombat.admin`.

| Commande | Effet |
|---|---|
| `/combat style <style\|aucun> [joueur]` | donner ou retirer un style (`taijutsu`, `kenjutsu`, `juken`, `shikotsumyaku` ou `os`…) |
| `/combat points <joueur> [n]` | voir ou changer les points d'arbre |
| `/combat arbre <joueur> <reset\|tout>` | remettre à zéro, ou tout débloquer |
| `/combat couleur <couleur> [joueur]` | couleur de l'énergie de combat |
| `/combat tomoe [joueur]` | voir ses tomoe ; ils se règlent dans la fiche : `/fiche edit <joueur> dojutsu <0 à 3>` |
| `/combat cauchemar [joueur]` | essayer le Royaume Cauchemardesque sur quelqu'un |
| `/combat pnj [katana\|griffes\|taijutsu\|kenjutsu\|jambes]`, `pnj retirer` | adversaire d'entraînement |
| `/combat cooldown <esquive\|garde\|double-saut\|jutsu-interrompu> <s>` | régler une attente en direct |
| `/combat info [joueur]` | état de combat d'un joueur |
| `/combat reload` | relire la configuration |

**Régler l'équilibre** : `plugins/RebornCombat/config.yml`, une explication par ligne. Le premier réglage à toucher est
`degats-base` : 5.5 donne le même nombre de coups par KO qu'avant, 11 deux fois moins. `degats-techniques-style` (2.0) multiplie les
techniques du Kenjutsu et du Jūken qui se paient en chakra, sauf les Lions Jumeaux ; les coups gratuits ne changent pas.

**Réserver à un clan**, dans le même fichier, puis `/combat reload` :

| Réglage | Au départ | Effet |
|---|---|---|
| `styles-reserves` | `shikotsumyaku: ["Kaguya"]`, `juken: ["Hyūga"]` | un style, et ses techniques |
| `techniques-reservees` | `clan_uchiha: ["Uchiha"]` | toutes les techniques dont l'identifiant commence ainsi |
| `techniques-fermees` | `["clan_uchiha_royaume"]` | fermées à tous les joueurs ; `[]` pour les ouvrir |

Une liste vide (`[]`) ouvre à tous. Le staff (`reborncombat.admin`) passe outre : **essayer ces règles avec un compte sans cette
permission**. Si les lignes manquent dans le fichier du serveur, les valeurs de départ s'appliquent quand même.

**Revenir aux anciens coups** : `m1.mode: partout` dans la configuration de ShinobiCombat, et retirer RebornCombat.

### À essayer en jeu, à deux

1. Prendre chaque style avec L, faire un combo complet, puis un coup lourd chargé.
2. Se protéger avec C : garder, parer, esquiver avec G. Aucun coup arrêté ne doit blesser.
3. Lancer une technique de sa nature, puis d'une autre : la seconde est refusée.
4. Vider son chakra, puis maintenir V, avec puis sans style : la jauge remonte en moins de 3 s ; relâcher arrête.
5. Mettre l'autre KO avec une rafale : il reste à terre 1,5 s, puis un coup le rend inconscient.
6. À terre, essayer L, C et une technique : rien ne part, seul l'écran « À terre » reste affiché.
7. Faire un duel avec un troisième joueur collé à l'adversaire : il ne prend rien.
8. S'accrocher à un mur en style de combat, frapper, puis redescendre.
9. Hors combat, jouer une emote et une démarche : rien ne doit les couper.
10. Changer de personnage : l'arbre et les points sont ceux du nouveau.
11. Passer en première personne, prendre un style, le ranger : la première personne revient.
12. En style, ouvrir le tchat puis la sacoche et cliquer : aucun coup ne part, même à la fermeture.
13. Changer une touche dans Paramètres → Commandes → Combat, relancer le jeu : elle est gardée.
14. Avec un personnage Kaguya **sans** la permission staff : maintenir L, prendre Shikotsumyaku, faire les six temps, puis R
    après 2, 4 et 6 clics, puis R maintenu.
15. Avec un personnage d'un autre clan : le Shikotsumyaku n'est pas dans la roue.
16. En Shikotsumyaku, lancer une technique de sa nature : le chakra baisse une fois. Maintenir V : il remonte.
17. Frapper un corps inconscient avec un os géant et une technique : il ne bouge pas.
18. En Shikotsumyaku : ranger le style, faire une émote, s'accrocher à un mur, porter quelqu'un, passer en première personne.
    Les os disparaissent aussitôt, sans rester en l'air. Pareil vu par l'autre joueur, et quand il se déconnecte.

**Nouveautés 1.74 / 2.90**, d'abord avec le `config.yml` déjà sur le serveur, puis avec un neuf. Personnages **sans** permission
staff, sauf mention.

19. Taïjutsu, trois clics sur un joueur à 300 PV : mêmes dégâts qu'avant. Pareil en Kenjutsu et en Jūken.
20. Sauter de 15 blocs, avec puis sans style : aucune blessure, le serveur garde les dégâts de chute fermés (`fall_damage`). S'ils
    rouvrent un jour : une chute blesse, le double saut du style non, ni un personnage qui a appris la mobilité.
21. `/combat pnj katana`, puis `kenjutsu`, puis `jambes` (staff) : il se bat, lance une technique, aucune erreur dans la console.
22. Tourbillon Divin, 64 Poings, Boule de Feu Suprême, Copie : le chakra baisse une fois, du bon montant. Réserve vide : rien ne part,
    une seule phrase.
23. 64 Poings jusqu'au KO : la rafale s'arrête, le corps ne bouge plus, il est à terre et pas inconscient. Recommencer avec un
    corps à terre entre les deux joueurs : la ruée passe au-dessus et touche celui qui est debout.
24. Personnage d'un autre clan : aucune technique Uchiha, ni au lancer, ni dans l'arbre, ni style Jūken dans la roue. Uchiha au stade
    0 : refus et une phrase. Stade 2 : deux tomoe.
25. Sharingan à trois tomoe : pendant un passage en corbeaux, ranger le style, puis tomber KO, puis changer de personnage. Toujours
    visible, Sharingan fermé.
26. `/combat cauchemar` (staff) : la cible ne bouge pas, ne lance rien, n'utilise aucun objet ; le premier dégât la libère.
27. Duel avec un troisième joueur collé : ni coup, ni Tourbillon, ni Boule, ni regard ne l'atteint.
28. Garder face à une Boule de feu : 30 % de dégâts en moins, pas d'annulation. Face au Tourbillon Divin, la garde tombe. Parer un
    coup simple : aucun dégât.
29. Copier un Katon sans avoir l'affinité : refusé, sans rien payer. Un Tourbillon Divin ne se copie pas.
30. Menotté : ni coup, ni esquive, ni technique, et L ne sort aucun style. Sans style, le bras bouge au clic comme dans le jeu de base.
31. Tenir la Boule de Feu Suprême, relâcher : le souffle s'arrête. Recommencer en ouvrant la concentration (Y).
32. Regarder un Tourbillon Divin et des Lions Jumeaux du coin de l'écran, puis quand leur auteur est derrière un muret : le dôme et les
    lions restent visibles.
33. Lancer une technique longue à recharger, se déconnecter, revenir : elle recharge toujours.
34. Deux esquives de suite : la seconde attend 2 s, le temps restant se voit.
35. Première Boule de Feu Suprême après le démarrage : l'image ne se fige pas.
36. Personnage qui avait posé une technique des Poings retirée (emplacements allumés) : sa touche est libre, une phrase le dit.

---

## 8. Points à trancher

| Sujet | Aujourd'hui | Question |
|---|---|---|
| Apprentissage | 7 styles sont ouverts à tous, le Shikotsumyaku au clan Kaguya, le Jūken au clan Hyūga ; les 45 techniques de nature à qui a l'affinité | codé : les [emplacements](./EMPLACEMENTS_TECHNIQUES.md) les font apprendre par parchemin ou professeur, allumés sur le dev depuis le 24/12. Quel rythme pour l'alpha ? |
| Techniques Kenjutsu et Jūken | décidé le 25/12 : dégâts doublés (`degats-techniques-style`), la Ruée des dix lames et les 64 Poings valent un enchaînement gratuit de six coups | 2.0 est-il le bon chiffre ? Les **Lions Jumeaux** ne sont pas doublés : ils durent 20 s, et doublés ils enlevaient 145 PV en un seul enchaînement. Leur force d'origine est à mesurer en jeu |
| Boule de Feu Suprême | 51 PV mesurés à elle seule, contre 23 pour la Boule de feu | trop forte ? |
| Rang S | 15 000 de chakra : presque toute la réserve d'un personnage neuf (16 000) | garder ainsi ? |
| Royaume Cauchemardesque | livré, fermé aux joueurs : le genjutsu est hors bêta (23/09) | l'ouvrir pour la technique S des Uchiha ? |
| Sharingan | gratuit, se lance comme une technique ; le stade se donne à la main dans la fiche | un coût, et la touche O comme le Byakugan (seconde livraison) ? Comment gagner un stade ? |
| Copie de Jutsu | il faut l'affinité de la technique copiée | permettre de copier sans affinité ? |
| Jūken | Hyūga seuls | l'ouvrir aussi aux Ōtsutsuki, qui ont notre Byakugan ? |
| Garde cassée par une technique | n'étourdit pas | étourdir, comme avec un coup ? |
| Endurance | les coups n'en coûtent pas ; KO plus rapide qu'avant à nombre de coups égal | freiner la cadence ? |
| Coupe finale du katana | elle rendait toute la vie ; retiré | garder ainsi, ou rendre un peu de vie ? |
| Grâce à terre | 1,5 s | assez long ? |
| Porter quelqu'un | on peut encore frapper et lancer une technique | l'interdire tant qu'on porte ? |
| Course coupée par un coup | on repart après 5 s avec un style, 30 s sans (réglé le 24/12) ; c'est le style au moment de repartir qui compte | garder ces deux durées ? |
| Zoom (Zoomify) | sans touche : C est la garde | quelle touche lui donner ? |
| Éclat plein écran de l'Éclair noir | image inversée environ une demi-seconde, aussi pour les proches | l'adoucir pour les joueurs sensibles ? |
| Combat sur les murs | anciens coups Reborn | attendre que le nouveau combat sache le faire ? |
| Styles de lignée | Shikotsumyaku aux Kaguya, Jūken aux Hyūga | en réserver d'autres (Griffes…) ? demander aussi un niveau ou un professeur ? |

# Combat d'armes et techniques

> **Fiche système, à jour au 23/12/2026. En ligne depuis le 24/12** (Minecraft 26.3, manifest 3.2.0). Décrit ce
> qui est codé. Joué avec le vrai client 26.3 sur un serveur local, seul face à un joueur simulé ; pas encore à deux
> vrais joueurs.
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
- **Le Shikotsumyaku est réservé au clan Kaguya.** Un autre personnage voit « Style Shikotsumyaku réservé au clan Kaguya. »
- **Version prévue pour l'ouverture : tous les styles** (décision du 23/12), avec `contenu-tiers: true` sur le serveur. À `false`, le réglage
  de départ, seuls Poings, Jambes et Shikotsumyaku sont ouverts, sans Roue, Phénix ni Tornade : c'est la version de repli
  ([détail](../technique/INTEGRATION_COMBAT.md#73-liste-par-style)).

| Style | Stat | En bref |
|---|---|---|
| Katana | Kenjutsu | combos de lame, fourreau, coupe finale |
| Griffes | Kenjutsu | lacère, bondit, saisit |
| Poings | Taïjutsu | coups rapides, frappes divergentes |
| Jambes | Taïjutsu | peu de coups, mais lourds |
| Tantō | Kenjutsu | lame courte, on frappe en entrant |
| Chaînes | Kenjutsu | tient à distance, attire |
| Shikotsumyaku (clan Kaguya) | Kenjutsu | les os sortent du corps : valse à six temps, frappes tout autour |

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
- **Le coup lourd** casse la garde. Il ne passe pas la parade.
- **L'esquive** rend intouchable un court instant.
- **Un coup paré, gardé ou esquivé ne met jamais KO**, même s'il était mortel.
- Courir ne protège plus de rien.
- Se faire toucher pendant les signes annule la technique.
- **Black Flash** : R à l'instant exact où un coup touche. Très fort, une fois toutes les 15 s.

---

## 5. Les techniques

> **Huit techniques choisies à l'avance** : codé, livré éteint ([`EMPLACEMENTS_TECHNIQUES.md`](./EMPLACEMENTS_TECHNIQUES.md)).
> Allumé, seules les techniques connues et posées partent, sur les touches 1 à 8.

Cinq natures, neuf techniques chacune, plus les techniques propres à certains styles. **Celles des natures partent de tous
les styles** ; le Shikotsumyaku n'en a pas d'autres.

| Rang | Coût en chakra | Exemples |
|---|---|---|
| Genin | 2 000 | Souffle de feu, Chaîne d'éclairs, Lame de vent, Mille aiguilles, Mâchoire de pierre |
| Chūnin | 5 000 | Boule de feu suprême, Orbe foudroyant, Bourrasque, Ressac, Chute des stèles |
| Jōnin | 12 000 | Astre ardent, Jugement du tonnerre, Œil du cyclone, Grande cataracte, Astre de pierre |

- **Une seule réserve de chakra**, celle du personnage. La stat Contrôle réduit le coût. Une technique se paie une seule
  fois, quel que soit le style.
- **Pas assez de chakra** : une seule phrase, courte, au-dessus de la barre.
- **Il faut l'affinité** de la nature : pas de Katon sans affinité Katon.
- La stat Chakra augmente les dégâts. La roue des natures et les critiques s'appliquent.
- Poing, Flux, Rafale et Divergence absolue (style Poings) coûtent 4 000 à 10 000. Les autres techniques propres aux Poings et aux Jambes sont
  gratuites : seule leur recharge les limite.
- **Le grade n'est pas vérifié** : « genin » ou « jōnin » fixe seulement le prix (§8).

**L'arbre de compétences** débloque les techniques propres aux styles. Il appartient au **personnage** : 3 points au
départ, puis 1 point toutes les 100 de maîtrise. Mettre un joueur à terre en donne 25, un monstre 2, un duel aucune.

---

## 6. Avec le reste de Reborn

- **KO** : à 0 PV on tombe à terre. Pendant **1,5 s**, un nouveau coup n'achève pas : la fin d'un combo ne fait pas
  perdre connaissance. Ensuite, un coup de plus rend inconscient ([`KO_ET_MORT_RP.md`](./KO_ET_MORT_RP.md)).
- **À terre, inconscient, porté, ligoté, menotté, en scène, à la douane, en création ou en mode staff** : aucun coup,
  aucune garde, aucune technique. Une phrase dit pourquoi, et le geste en cours s'arrête.
- **Un corps inconscient ne bouge plus** : ni coup, ni technique ne le pousse ou ne le soulève.
- **Blessé après un KO** : coups à mains nues seulement, ni arme, ni os, ni technique, ni esquive.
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
| `/combat style <style\|aucun> [joueur]` | donner ou retirer un style (`shikotsumyaku` ou `os` pour les os) |
| `/combat points <joueur> [n]` | voir ou changer les points d'arbre |
| `/combat arbre <joueur> <reset\|tout>` | remettre à zéro, ou tout débloquer |
| `/combat couleur <couleur> [joueur]` | couleur des poings divergents |
| `/combat pnj [katana\|griffes\|jambes]`, `pnj retirer` | adversaire d'entraînement |
| `/combat cooldown <garde\|double-saut\|jutsu-interrompu> <s>` | régler une attente en direct |
| `/combat info [joueur]` | état de combat d'un joueur |
| `/combat reload` | relire la configuration |

**Régler l'équilibre** : `plugins/RebornCombat/config.yml`, une explication par ligne. Le premier réglage à toucher est
`degats-base` : 5.5 donne le même nombre de coups par KO qu'avant, 11 deux fois moins.

**Réserver un style à un clan** : `styles-reserves` dans le même fichier. Au départ `shikotsumyaku: ["Kaguya"]` ; une liste
vide (`[]`) ouvre à tous. Un membre du staff (`reborncombat.admin`) peut prendre tous les styles. Si les lignes manquent dans
le fichier du serveur, la règle Kaguya s'applique quand même.

**Revenir aux anciens coups** : `m1.mode: partout` dans la configuration de ShinobiCombat, et retirer RebornCombat.

### À essayer en jeu, à deux

1. Prendre chaque style avec L, faire un combo complet, puis un coup lourd chargé.
2. Se protéger avec C : garder, parer, esquiver avec G. Aucun coup arrêté ne doit blesser.
3. Lancer une technique de sa nature, puis d'une autre : la seconde est refusée.
4. Vider son chakra, puis maintenir V, avec puis sans style : la jauge remonte en moins de 3 s ; relâcher arrête.
5. Mettre l'autre KO avec une rafale : il reste à terre 1,5 s, puis un coup le rend inconscient.
6. À terre, essayer L, C et une technique : rien ne part, une phrase s'affiche.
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

---

## 8. Points à trancher

| Sujet | Aujourd'hui | Question |
|---|---|---|
| Apprentissage | 6 styles sont ouverts à tous, le Shikotsumyaku au clan Kaguya ; les 45 techniques de nature à qui a l'affinité | codé : les [emplacements](./EMPLACEMENTS_TECHNIQUES.md) les font apprendre par parchemin ou professeur. Quand les allumer ? |
| Endurance | les coups n'en coûtent pas ; KO plus rapide qu'avant à nombre de coups égal | freiner la cadence ? |
| Coupe finale du katana | elle rendait toute la vie ; retiré | garder ainsi, ou rendre un peu de vie ? |
| Grâce à terre | 1,5 s | assez long ? |
| Porter quelqu'un | on peut encore frapper et lancer une technique | l'interdire tant qu'on porte ? |
| Course coupée par un coup | on repart après 5 s avec un style, 30 s sans (réglé le 24/12) ; c'est le style au moment de repartir qui compte | garder ces deux durées ? |
| Zoom (Zoomify) | sans touche : C est la garde | quelle touche lui donner ? |
| Éclair plein écran du Black Flash | image inversée environ une demi-seconde, aussi pour les proches | l'adoucir pour les joueurs sensibles ? |
| Combat sur les murs | anciens coups Reborn | attendre que le nouveau combat sache le faire ? |
| Styles de lignée | seul le Shikotsumyaku est réservé, aux Kaguya | en réserver d'autres (Griffes…) ? demander aussi un niveau ou un professeur ? |

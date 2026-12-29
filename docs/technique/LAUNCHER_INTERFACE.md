# Launcher : l'interface et ce qu'elle consomme

> Code : `apps/launcher/src/lib/repos.ts`, `src/styles/globals.css`, `src/components/Mascotte.tsx`,
> `src-tauri/src/veille.rs`. Rédigé le **2026-12-26**, après le retour d'un joueur (Ryzen 5 8640HS, puce Radeon 760M :
> launcher ouvert à 7,5 % du processeur et 512 Mo, dont l'essentiel dans « WebView2 GPU Process »).
> Complété le **2026-12-28** avec le style « Affiches » (0.5.0), puis le **2026-12-29** avec la fluidité (0.5.2) : ouverture,
> musiques, vignettes, journal.

## Le style « Affiches »

Une page = une affiche : un décor de Konoha, un très grand titre, peu de mots. Nuit `#140C10`, laque `#A0182B`, crème
`#F3E6CF` ; l'or `#D9A95E` seulement pour l'argent et le filet du bouton. Angles droits, titres en Big Shoulders, texte en
Archivo. Pas de verre dépoli, pas d'écriture chinoise ou japonaise.

| Quoi | Où (`apps/launcher/`) |
|---|---|
| Pièces communes : boutons, onglets, champs, fenêtres, décors | `src/components/affiches/`, tout passe par `index.ts` |
| Barre latérale, cloche, compte | `src/components/coque/` ; les rubriques et l'ordre des pages sont dans `navigation.ts` |
| Styles : une feuille par zone | `src/styles/affiches/` : `socle` (couleurs, pièces), `livres`, `coque`, `accueil`, `candidat`, `lecture`, `outils` |
| Images, deux tailles chacune | `src/assets/affiches/`, adresses dans `src/components/affiches/images.ts` |
| Mascotte animée | `src/components/Mascotte.tsx` ; dessinée par `tools/mascotte/` |
| Photos de la map de Konoha | `tools/decor-launcher/` (`LISEZMOI.md`) : à refaire quand la map change |

- **Quatre cadres de page** : `Scene` (photo plein écran sous la barre : accueil, connexion), `Ouverture` (affiche dans la page : titre
  géant, phrase, grande mascotte), `Bande` (photo en haut : Patch Notes), `PageTravail` (titre simple, décor sombre en bas).
  Boutique, Carte et Personnages posent elles-mêmes leur photo, avec `Plan`.
- **Barre latérale** (29/12) : celle du launcher d'origine, avec toutes les pages rangées en trois rubriques. Le bouton
  « Réduire le menu » (ou Ctrl+B) ne laisse que les icônes, le nom apparaît au survol ; le choix est gardé sur le PC. Journal,
  Paramètres, « Deuxième jeu » (équipe) et déconnexion sont dans le menu du compte, en bas.
- **La largeur d'une page change** avec la barre : 1048 px dépliée, 1204 px réduite. Ne jamais écrire ces nombres : prendre
  `--af-menu`, `--af-page` et `--af-echelle` (`socle.css`), et regarder chaque page dans les deux états.
- **On ne montre que du vrai** : sans donnée, la page le dit. Sans l'apparence d'un personnage, l'emblème de son clan. Les
  exemples restent dans `src/dev/demo.ts`, absent du launcher livré.
- **Voir une page sans le vrai launcher** : `pnpm --filter @reborn/launcher dev`, puis `http://localhost:1420/home?demo=accueil` (`&os=mac`
  pour le Mac). La liste des scénarios est en haut de `src/dev/demo.ts`.
- **Réglages retirés** parce qu'aucun code ne les lisait : l'onglet Notifications, « Connexion automatique » et « Langue ».

### L'agencement des pages de contenu

Demande du 29/12 : la structure du launcher d'origine (0.4.3), habillée par le style « Affiches ». Ne pas en inventer une autre.

| Page | Format |
|---|---|
| Règlement, Lore, Documentation | Trois vues, chacune à son adresse : l'**affiche** (`/rules`), les **cartes** numérotées (`/rules?vue=themes`, `/lore?vue=dossiers`, `/docs?vue=guides`), la **fiche** (`/rules/<thème>`, `/lore/<dossier>`, `/docs?guide=<id>`) avec son bouton Retour |
| ↳ passer de l'une à l'autre | Flèche, molette ou clavier entre l'affiche et les cartes ; clic sur une carte. Le bouton « précédent » marche |
| ↳ dans la fiche | Règlement : règles numérotées qui s'ouvrent une à une, et recherche dans tous les thèmes (Ctrl+F). Lore et Documentation : un texte continu |
| Patch Notes | Bande photo, puis une grille de cartes de même taille ; un clic ouvre la note dans une fenêtre (`/patchnotes?note=<id>`) |
| Mods et Shaders | Catégories à gauche, une carte par mod à droite, état du dossier et bouton de nettoyage en bas |
| Boutique | Une seule affiche : solde de RBCoins à gauche, grande mascotte et sa bourse à droite. Que des RBCoins : le reste s'achète en jeu ([`BOUTIQUES.md`](../gameplay/BOUTIQUES.md) §6) |
| Tickets | Deux grandes cartes à l'entrée (`/tickets`) : ouvrir un ticket (`?vue=nouveau`) ou voir les siens (`?vue=liste`, `?ticket=<id>`). Liste à gauche (« En cours », « Terminés »), conversation à droite. **Chaque information a sa case, son nom écrit au-dessus** : sujet seul en grand, puis Statut, Pris en charge par, Catégorie, Ouvert le (`components/chat/Cases.tsx`, repris par le suivi de candidature). Laque pleine pour « Nouveau ticket » et « Envoyer » seulement |

- Les trois vues sont dans `components/affiches/` (`Volets`, `Ouverture`, `Cartes`, `Fiche`, `Accordeon`) et `livres.css` ; la Boutique
  dans `routes/Shop.tsx` et `lecture.css`.
- **Une même famille** : une carte qui s'ouvre a un fond nuit, un bord fin, passe en laque au survol, à 22 px de sa voisine (les cartes
  de mods, plus serrées, n'ont que le bord qui s'éclaire) ; un décor sombre en bas ; des sous-titres au tiret rouge (`af-sous-titre`).
- **Un seul pas par vue** (`useVues`) : la vue qui s'efface reste cliquable un instant ; sans cette garde, un double clic sur la
  flèche ou sur Retour sort de la page. Un double clic n'ouvre une carte qu'une fois (`Cartes`). Pendant une recherche, la molette ne ramène pas à l'affiche.
- **Boutique** : ni lot, ni prix, ni bouton tant que l'API n'en a pas. Solde pas encore reçu : la page le dit, elle n'écrit pas 0.

## Ce que fait le launcher à l'ouverture (0.5.2)

But : le bouton « Jouer » n'attend que ce dont le jeu a besoin. Le détail des contrôles est dans
[`LAUNCHER_JVM.md`](./LAUNCHER_JVM.md) §3.

| Moment | Ce qui est vérifié | Ce que voit le joueur |
|---|---|---|
| Écran d'ouverture | La session, auprès de notre API. Seul un refus (400, 401, 403) mène à la connexion Microsoft ; une panne garde le compte | Une phrase au bout de 4 s. En cas de panne : la cause, « Réessayer » et « Choisir un autre compte ». Au retour du réseau, la reprise repart seule |
| Première arrivée sur l'accueil | Le pack en entier : manifest signé, chaque mod relu | « Jouer » grisé le temps du contrôle, « Vérification » s'il dépasse 0,4 s |
| Retour sur l'accueil, fin d'une partie | Moins de 10 min après un contrôle réussi : taille et date des fichiers seulement. Sinon, le pack en entier | « Jouer » disponible tout de suite |
| Clic sur « Jouer » | Le pack en entier, **toujours**, sauf si ce bouton vient de le faire (60 s) | « Préparation », dans la barre |
| Clic sur « Mettre à jour » | Le pack, puis Java, Minecraft et Fabric à la suite | « Mise à jour » puis « Préparation », puis « Jouer » |

- **Un patch publié dans ces 10 min** ne se voit pas en revenant sur l'accueil : c'est le clic sur « Jouer » qui l'annonce, et le
  bouton devient « Mettre à jour ».
- **Les musiques** (`reborn/ost/**/*.ogg`, environ 800 Mo) arrivent après les mods, en arrière-plan, sans retenir « Jouer ». Elles
  s'annoncent au bout de la ligne sous le bouton (« Musiques 34 % »), sauf chez un candidat, et se mettent en pause dès qu'une
  partie se prépare ou tourne. Une piste reçue pendant une partie ne joue qu'à la suivante ; une piste absente ne montre rien au joueur.
- **La barre de « Préparation »** compte des octets : chaque étape y prend la place de ce qu'elle télécharge (`POIDS`,
  `components/home/avancement.ts`). À revoir si une version de Minecraft change beaucoup de taille.
- **Essayer sans le vrai launcher** : `?demo=musiques`, `?demo=mise-a-jour`, `?demo=ouverture-panne`.

### Vignettes de « Mes captures »

Une carte montre une copie de 640 px (960 px sur un écran réglé au-dessus de 175 %), jamais la capture entière : la grande vue
et le partage gardent l'original. Le Rust les fabrique (`src-tauri/src/content/vignettes.rs`) une à la fois, seulement pour les
cartes proches de l'écran, et les range dans le cache du système (Windows :
`%LOCALAPPDATA%\fr.reborn-rp.launcher\vignettes`). Ce dossier peut être effacé sans risque. Sans vignette (photo JPEG, petite
image, échec), la carte montre l'original.

### Le journal du launcher

À ne pas confondre avec le journal **du jeu** (page Journal). `logs/launcher.log`, dans le dossier de données
(`%APPDATA%\RebornRoleplay` sur Windows, `~/Library/Application Support/RebornRoleplay` sur Mac), existe sur les deux systèmes depuis la
0.5.2. À 512 Ko il devient `launcher.1.log`, un seul ancien est gardé. Ni jeton, ni adresse de serveur, ni pseudo, ni dossier
personnel : chaque ligne passe par un filtre (`src-tauri/src/journal.rs`). Le joueur peut donc l'envoyer tel quel.

Il porte les **durées**, à comparer d'un PC à l'autre (cible `duree`, champs `etape` et `ms`) :

| Étapes | Ce qu'elles mesurent |
|---|---|
| `ouverture.programme`, `.page_creee`, `.fenetre`, `.page` | Depuis le double clic. `ouverture.fenetre` : le temps sans rien à l'écran |
| `session`, `connexion.microsoft`, `.xbox`, `.xsts`, `.minecraft`, `.profil`, `.reborn` | La reprise de session, et chaque échange d'une connexion complète |
| `pack_lecture`, `pack_verification`, `pack_mise_a_jour` | Relecture des mods, contrôle complet, mise à jour (nombre de fichiers et Mo compris) |
| `musiques_verification`, `musiques_reception` | Les musiques en arrière-plan |
| `jouer_acces`, `_jeton_minecraft`, `_mods`, `_java`, `_version`, `_bibliotheques`, `_ressources`, `_fabric`, `_demarrage`, `_total` | Chaque étape de « Jouer ». `jouer_total` part après le contrôle du pack, qui a sa propre ligne |
| `captures_liste`, `vignette_lente` | « Mes captures » : lecture du dossier, et vignettes de plus de 0,4 s |

Une nouvelle durée : `crate::journal::duree("etape", depuis)`. **Jamais de pseudo, de jeton ni d'adresse dans un message** : le
filtre est un filet, pas une excuse.

## Mesures

Même PC (puce Intel Iris Xe), même fenêtre, page d'accueil, part de **tout** le processeur :

| État de la fenêtre | 0.4.2 | 0.4.3 |
|---|---|---|
| Ouverte, au premier plan | 4,7 % · 357 Mo | **0,7 %** · 260 Mo |
| Visible derrière une autre | — | **moins de 0,1 %** · 260 Mo |
| Réduite | 6,9 % · 369 Mo | **0,4 %** · 264 Mo |
| Croix (zone de notification) | 6,9 % · 356 Mo | **0,2 %** · 253 Mo |

La page Règlement et la page Lore montaient à 820 Mo de textures à cause de la mascotte : 210 à 230 Mo maintenant. La
mascotte y bouge tant qu'on peut la voir, fenêtre derrière comprise : 1,2 à 2,1 % du processeur sur ces deux pages.
Rouvrir la fenêtre prend 0,2 à 0,3 s, comme avant.

### Style « Affiches » contre 0.4.3

Mesuré dans Edge en fenêtre d'application visible (pas dans le vrai launcher), données de démonstration, même PC, 14 s
après l'ouverture de la page, part de tout le processeur :

| Page | 0.4.3 | Affiches |
|---|---|---|
| Accueil | 0,5 à 1,0 % · 215 à 290 Mo | 0,3 à 0,8 % · 300 à 420 Mo |
| Règlement | 1,8 à 1,9 % · 290 à 370 Mo | **0,6 %** · 210 à 280 Mo |

- Toute la dépense de l'accueil vient de la mascotte : sans elle, moins de 0,1 %. Pendant ses premières secondes elle
  décode ses images (jusqu'à 3,6 % mesurés 9 s après l'ouverture), ensuite elle ne fait que les poser.
- Premier chargement (page, styles, polices, premier code) : 826 Ko avant, 418 Ko maintenant. En échange, les décors et les
  boucles de mascotte pèsent 13,9 Mo dans l'installeur, contre 3 Mo.

## D'où venait la dépense

1. **Une ombre animée repeint sa zone à chaque image de l'écran.** Le halo de « Jouer », le point « en ligne » et le logo
   le faisaient en permanence, soit 60 à 165 fois par seconde selon l'écran.
2. **La mascotte gardait toutes ses images en mémoire vidéo**, décodées par le navigateur.
3. **WebView2 ne sait pas que sa fenêtre est réduite ou cachée** : la page continuait de dessiner pendant toute la partie.

## Les règles à garder

- **Jamais d'animation sans fin sur `box-shadow`, `filter`, `background-position` ou une taille.** Seulement `opacity` et
  `transform`, avec `steps()` : un halo se fait avec deux ombres déjà peintes dont on croise l'opacité.
- **Pas de `backdrop-filter`** au-dessus ou à côté de quelque chose qui bouge : le flou est refait à chaque image.
- **Une boucle décorative s'arrête au repos** : sélecteur `:root:is([data-game="running"], [data-repos])`. `data-repos` est
  posé par `suivreRepos()` quand la fenêtre n'a plus le focus ou est cachée. Jamais sur l'inactivité : tant que le joueur a
  le launcher devant lui, tout vit.
- **La mascotte ne se fige pas** (demande de l'utilisateur, 27/12) : sa boucle ne s'arrête que fenêtre cachée ou pendant une
  partie. Si Windows demande moins d'animations, c'est l'image fixe, comme avant.
- **La mascotte ne se décode qu'une fois** (`lib/boucle-mascotte.ts`) : au premier tour, ses images sont rangées sur une planche, à
  la taille affichée. Ensuite plus rien n'est repeint : la planche passe derrière une ouverture (12 Mo pour 45 images de 252 px).
  La planche de l'accueil et celle de la dernière page restent prêtes ; avec 6 Go de mémoire ou moins, l'accueil seul. Pendant une partie,
  tout est rendu, sauf l'image affichée.
- **Elle reste la dépense principale de l'accueil au repos.** Sur un PC occupé, la planche coûte moitié moins ; au calme, autant
  qu'avant : c'est le prix d'une fenêtre qui change 15 fois par seconde. Aller plus loin demande moins d'images ou une pause.
- **Une image du launcher se retient par son adresse** (`lib/images-gardees.ts` : `Plan` et les pieds de page le font déjà).
  Sinon le navigateur en refait une copie à chaque visite, et la mémoire monte de page en page. Jamais pour les captures du joueur.
- **Un évènement du Rust ne s'écoute que s'il se voit** : le journal du jeu n'est écouté que lorsqu'une vue du journal est
  ouverte, qui se recale d'abord sur le tampon du Rust (`stores/logs-store.ts`).
- **Animations de Windows coupées, une taille calculée arrive une image trop tard** : `globals.css` met alors une transition de 1 ms
  sur tout. Une liste qu'on fait défiler par le code porte `transitionProperty: "none"` (voir le journal). À vérifier avec
  `prefers-reduced-motion`, réglage courant sur les petits PC.
- **Rien de lent dans une commande** : lecture de disque et de dossier dans `spawn_blocking`, sinon la fenêtre ou les autres
  commandes attendent.
- **Une animation dessinée à la main** (`requestAnimationFrame`) se plafonne à 60 images par seconde, 12 quand la fenêtre
  n'est pas devant (`document.hasFocus()`).
- **Ce qui doit continuer fenêtre cachée** (niveau du micro, attente d'une réponse) passe par une minuterie, pas par
  `requestAnimationFrame` : page endormie, il ne se déclenche plus.

## La veille (Windows)

`veille.rs` cache la page (`Webview::hide`), jamais la fenêtre : `WebviewWindow::hide` cacherait tout. Elle part 400 ms après
la réduction ou la croix, et se réveille avant que la fenêtre ne soit montrée. Sans bordure, une fenêtre réduite
**n'annonce pas une taille nulle** : il faut demander `is_minimized()`. Le Mac n'en a pas besoin.
`REBORN_SANS_VEILLE=1` la coupe, pour comparer.

Depuis la 0.5.2, la page endormie passe aussi au niveau de mémoire bas de WebView2 : Windows reprend sa mémoire vive pour le
jeu. Mesuré avec la page d'accueil dans un programme d'essai : 26 à 34 Mo de mémoire vive au lieu de 57 à 198, réouverture aussi
rapide. La mémoire **réservée**, celle du tableau plus haut, ne bouge pas. À remesurer dans le vrai launcher.

## Chez un joueur

- Beaucoup de mémoire dans « WebView2 GPU Process » sur une puce intégrée est en partie normal : ses textures sont
  comptées dans la mémoire du PC, alors qu'une carte dédiée les garde dans la sienne.
- Consommation qui reste haute en 0.4.3 : regarder la colonne « GPU » du gestionnaire des tâches. Vide, l'affichage est
  calculé par le processeur : pilote graphique à mettre à jour.

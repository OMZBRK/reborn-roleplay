# Launcher : ce que consomme l'interface

> Code : `apps/launcher/src/lib/repos.ts`, `src/styles/globals.css`, `src/components/Mascotte.tsx`,
> `src-tauri/src/veille.rs`. Rédigé le **2026-12-26**, après le retour d'un joueur (Ryzen 5 8640HS, puce Radeon 760M :
> launcher ouvert à 7,5 % du processeur et 512 Mo, dont l'essentiel dans « WebView2 GPU Process »).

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
- **Une animation dessinée à la main** (`requestAnimationFrame`) se plafonne à 60 images par seconde, 12 quand la fenêtre
  n'est pas devant (`document.hasFocus()`).
- **Ce qui doit continuer fenêtre cachée** (niveau du micro, attente d'une réponse) passe par une minuterie, pas par
  `requestAnimationFrame` : page endormie, il ne se déclenche plus.

## La veille (Windows)

`veille.rs` cache la page (`Webview::hide`), jamais la fenêtre : `WebviewWindow::hide` cacherait tout. Elle part 400 ms après
la réduction ou la croix, et se réveille avant que la fenêtre ne soit montrée. Sans bordure, une fenêtre réduite
**n'annonce pas une taille nulle** : il faut demander `is_minimized()`. Le Mac n'en a pas besoin.
`REBORN_SANS_VEILLE=1` la coupe, pour comparer.

## Chez un joueur

- Beaucoup de mémoire dans « WebView2 GPU Process » sur une puce intégrée est en partie normal : ses textures sont
  comptées dans la mémoire du PC, alors qu'une carte dédiée les garde dans la sienne.
- Consommation qui reste haute en 0.4.3 : regarder la colonne « GPU » du gestionnaire des tâches. Vide, l'affichage est
  calculé par le processeur : pilote graphique à mettre à jour.

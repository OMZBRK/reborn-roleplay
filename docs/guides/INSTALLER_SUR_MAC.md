# Installer Reborn sur Mac

> Guide pour les joueurs, à copier sur Discord ou à envoyer en lien. Launcher 0.4.2 et plus. Mis à jour le 2026-12-26.
> Version Windows : le modèle « Installation du launcher » du panel.

Il te faut **macOS 13.3 ou plus récent** (macOS 14 ou plus, c'est mieux), un compte Microsoft avec **Minecraft Java** et un
compte Discord.

## 1. Choisis ton fichier

Clique sur le menu **Pomme** (en haut à gauche), puis **À propos de ce Mac**.

| Tu lis | Prends le fichier qui finit par |
|---|---|
| **Puce** : Apple M1, M2, M3, M4 ou plus récent | `mac-m1-et-plus.dmg` |
| **Processeur** : Intel | `mac-intel.dmg` |

Les deux sont sur [la page de téléchargement](https://github.com/OMZBRK/reborn-roleplay/releases/latest).
Si « Ouvrir quand même » ne suffit pas à lancer le launcher, vérifie d'abord que tu as pris le bon.

**Mac Intel** : on fait au mieux. Minecraft ne garantit plus ces Mac, et le jeu peut y être lent.

## 2. Installe

1. Ouvre le fichier téléchargé.
2. Glisse **RebornLauncher** dans le dossier **Applications**. C'est important : ailleurs, il ne pourra pas se mettre à jour.

## 3. Ouvre-le la première fois

macOS bloque les applications qui ne viennent pas de l'App Store. C'est normal, et ça n'arrive qu'à l'installation.

1. Ouvre **RebornLauncher** depuis le dossier Applications. macOS dit qu'il ne peut pas le vérifier : clique sur **OK** (ou
   **Terminé**). **Ne le mets pas à la corbeille.**
2. Menu Pomme › **Réglages Système** › **Confidentialité et sécurité**. Descends tout en bas.
3. À côté de RebornLauncher, clique sur **Ouvrir quand même**, puis confirme avec le mot de passe de ton Mac ou Touch ID.

Le bouton « Ouvrir quand même » reste là environ une heure. S'il a disparu, rouvre RebornLauncher et recommence.
Un Mac prêté par une école ou une entreprise peut interdire cette étape.

**Tu n'as aucune commande à taper dans le Terminal.** Si quelqu'un t'en demande une, refuse.

## 4. Réponds aux questions de macOS

| macOS demande | Réponds |
|---|---|
| L'accès au **micro** | **Autoriser**, pour la voix de ta candidature et le vocal en jeu. |
| Les **notifications** | Comme tu veux : elles annoncent surtout les mises à jour. |
| L'accès au **réseau local** | Comme tu veux, ça ne change rien pour jouer sur Reborn. |

Tu as refusé le micro ? Réglages Système › Confidentialité et sécurité › **Micro**, active RebornLauncher, puis rouvre-le.

Ensuite, connecte ton compte Microsoft, lie ton Discord et clique sur **Jouer**. Le reste s'installe tout seul.

## Après une mise à jour

Le launcher se met à jour tout seul, tu n'as pas à refaire l'installation. macOS peut te reposer ses questions (micro :
**Autoriser** ; notifications et réseau local : comme tu veux), car pour lui c'est une nouvelle application. Il ne demande un mot de
passe que si Reborn a été installé depuis un autre compte du Mac, ou si le tien n'est pas administrateur.

**Tu avais l'ancien launcher Mac ?** Reconnecte ton compte Microsoft une fois. Ensuite, le launcher s'en souvient.

## En jeu

Les touches **F8**, **F9** et **F10** servent au jeu. Sur un clavier de Mac, tiens **Fn** en même temps : **Fn + F8**.

## Un souci ?

Envoie à l'équipe, en privé, une capture et si tu peux le journal du launcher : dans le Finder, menu **Aller** › **Aller au dossier…**, colle
`~/Library/Application Support/RebornRoleplay/logs` et prends **launcher.log**.

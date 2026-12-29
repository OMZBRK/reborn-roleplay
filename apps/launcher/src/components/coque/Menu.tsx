import { useEffect, useRef, useState, type CSSProperties } from "react";
import { Link, useLocation, useNavigate } from "react-router";
import {
  ChevronRight,
  ChevronsUpDown,
  ExternalLink,
  LogOut,
  MessagesSquare,
  PanelLeftClose,
  PanelLeftOpen,
  Settings,
} from "lucide-react";
import { logout } from "../../lib/auth";
import { DISCORD_INVITE_URL } from "../../lib/content";
import { estMac } from "../../lib/plateforme";
import { useAuthStore } from "../../stores/auth-store";
import { useBadgesStore, useSolde } from "../../stores/badges-store";
import { useSettingsStore } from "../../stores/settings-store";
import { useUpdateStore } from "../../stores/update-store";
import { useWhitelistStore } from "../../stores/whitelist-store";
import { Avis, EMBLEME, LignePanneau, Panneau, RBCOIN } from "../affiches";
import { openDiscordInvite, useDiscord } from "../home/discord";
import { largeurNom, useProfil } from "./compte";
import { useCoque } from "./coque-store";
import { DeuxiemeJeuMenu } from "./DeuxiemeJeuMenu";
import { PAGES, RUBRIQUES, pageDe, type PageId } from "./navigation";

// La barre latérale : toutes les pages, rangées par rubrique, avec leur pictogramme ; le
// compte en bas. Réduite (bouton du bas ou Ctrl+B), il ne reste que les pictogrammes, à la
// même place : le nom de la page devient une bulle au survol. Le choix est gardé sur ce PC.

/** L'adresse publique du serveur, celle que le launcher rejoint tout seul. */
const ADRESSE_SERVEUR = "play.reborn-rp.com:27106";
const AVIS_MS = 6_000;

const pluriel = (n: number) => (n > 1 ? "s" : "");

/** Ce qui attend le joueur sur chaque page : un nombre, ou un simple point. */
function useSignaux(): Partial<Record<PageId, { compte?: number; lu: string }>> {
  // `?? 0` : un backend absent (vite dans un navigateur) ou une réponse vide ne doit
  // pas faire tomber le menu.
  const tickets = useBadgesStore((s) => s.badges?.unreadTickets ?? 0);
  const notes = useBadgesStore((s) => s.badges?.unreadPatchnotes ?? 0);
  const enAttente = useWhitelistStore((s) => s.status === "pending");
  return {
    ...(tickets > 0 && {
      tickets: { compte: tickets, lu: `${tickets} réponse${pluriel(tickets)} non lue${pluriel(tickets)}` },
    }),
    ...(notes > 0 && { patchnotes: { lu: "nouveautés non lues" } }),
    ...(enAttente && { whitelist: { lu: "candidature en attente" } }),
  };
}

export function Menu() {
  const { pathname } = useLocation();
  const navigate = useNavigate();
  const signaux = useSignaux();
  const pieces = useSolde();
  const fermer = useCoque((s) => s.fermer);
  const majPrete = useUpdateStore((s) => s.available);
  const ouvrirMaj = useUpdateStore((s) => s.requestOpen);

  // Une page s'ouvre : ce qui flottait se ferme.
  useEffect(() => fermer(), [pathname, fermer]);

  const ici = pageDe(pathname);

  return (
    <nav
      className="af-menu"
      aria-label="Navigation principale"
      onClick={(e) => {
        // Un clic de souris ne garde pas le focus : barre réduite, la bulle de cette page
        // reviendrait à la première touche du clavier. `detail` vaut 0 avec Entrée.
        if (e.detail > 0) (e.target as HTMLElement).closest<HTMLElement>(".af-entree")?.blur();
      }}
    >
      <button
        type="button"
        className="af-marque"
        onClick={() => {
          navigate("/home");
          if (majPrete) ouvrirMaj();
        }}
        title={majPrete ? "Mise à jour prête : clique pour l’installer" : "Accueil"}
        aria-label={majPrete ? "Accueil, mise à jour du launcher disponible" : "Accueil"}
      >
        <span className="af-marque-embleme">
          <img src={EMBLEME.src} srcSet={`${EMBLEME.src} 1x, ${EMBLEME.net} 2.5x`} alt="" width={46} height={46} draggable={false} />
          {majPrete && <span className="af-marque-maj" />}
        </span>
        <span className="af-marque-nom">
          Reborn
          <small>Roleplay</small>
        </span>
      </button>

      <div className="af-menu-pages">
        {RUBRIQUES.map(({ titre, pages }) => (
          <section key={titre} role="group" aria-label={titre}>
            <p className="af-menu-titre" aria-hidden>
              <span>{titre}</span>
            </p>
            <ul>
              {pages.map((id) => {
                const { nom, adresse, icone: Icone } = PAGES[id];
                const signal = signaux[id];
                return (
                  <li key={id}>
                    <Link to={adresse} draggable={false} className="af-entree" aria-current={id === ici ? "page" : undefined}>
                      <Icone aria-hidden />
                      <span className="af-entree-nom">{nom}</span>
                      {/* À droite, une seule chose : ce qui attend, le solde, ou « tu es ici ». */}
                      {signal ? (
                        <>
                          {signal.compte ? (
                            <span className="af-compte" aria-hidden>
                              {signal.compte > 9 ? "9+" : signal.compte}
                            </span>
                          ) : (
                            <span className="af-point" aria-hidden />
                          )}
                          <span className="reborn-sr-only">, {signal.lu}</span>
                        </>
                      ) : id === "boutique" && pieces ? (
                        <Solde pieces={pieces} />
                      ) : (
                        id === ici && <ChevronRight aria-hidden className="af-entree-suite" />
                      )}
                    </Link>
                  </li>
                );
              })}
              {titre === "Support" && <Discord />}
            </ul>
          </section>
        ))}
      </div>

      <Repli />
      <Profil ici={ici} />
    </nav>
  );
}

/** Le solde, à droite de « Boutique » ; absent tant qu'il est vide ou pas encore arrivé. */
function Solde({ pieces }: { pieces: number }) {
  return (
    <span className="af-entree-droite">
      <span className="af-entree-solde">
        <img src={RBCOIN} alt="" width={14} height={14} draggable={false} />
        {pieces.toLocaleString("fr-FR")}
        <span className="reborn-sr-only"> RBCoins</span>
      </span>
    </span>
  );
}

function Discord() {
  const [erreur, setErreur] = useState(false);
  const discord = useDiscord();
  const lien = discord?.inviteUrl || DISCORD_INVITE_URL;

  useEffect(() => {
    if (!erreur) return;
    const id = window.setTimeout(() => setErreur(false), AVIS_MS);
    return () => window.clearTimeout(id);
  }, [erreur]);

  return (
    <li>
      <button
        type="button"
        className="af-entree"
        onClick={() => {
          setErreur(false);
          openDiscordInvite(lien).catch(() => setErreur(true));
        }}
      >
        <MessagesSquare aria-hidden />
        <span className="af-entree-nom">Discord</span>
        {discord ? (
          <span className="af-entree-droite" title={`${discord.members.toLocaleString("fr-FR")} membres`}>
            <small>{discord.online.toLocaleString("fr-FR")} en ligne</small>
          </span>
        ) : (
          <ExternalLink aria-hidden className="af-entree-suite" />
        )}
        <span className="reborn-sr-only"> (s’ouvre dans ton navigateur)</span>
      </button>
      {erreur && <Avis>Navigateur introuvable : ouvre {lien.replace(/^https?:\/\//, "")} à la main.</Avis>}
    </li>
  );
}

/** Là où l'on écrit. Un curseur ou une case à cocher n'a que faire de Ctrl+B : le raccourci y marche. */
const CHAMP_DE_TEXTE =
  'textarea, [contenteditable], input:not([type="range"], [type="checkbox"], [type="radio"])';

/** Réduire la barre à ses pictogrammes, ou la déplier. */
function Repli() {
  const reduit = useSettingsStore((s) => s.ui.menuReduit);
  const setUi = useSettingsStore((s) => s.setUi);

  useEffect(() => {
    const touche = (e: KeyboardEvent) => {
      // Chaque système a sa touche : Windows+B, lui, appartient à Windows.
      if (!(estMac ? e.metaKey : e.ctrlKey) || e.shiftKey || e.altKey || e.repeat || e.key.toLowerCase() !== "b") return;
      // Dans un texte, Ctrl+B met en gras (Histoire.tsx) ou ne fait rien.
      if (e.defaultPrevented || (e.target as HTMLElement).closest?.(CHAMP_DE_TEXTE)) return;
      // Une fenêtre ouverte garde la main : la barre ne bouge pas derrière elle.
      if (document.querySelector('[aria-modal="true"]')) return;
      e.preventDefault();
      setUi("menuReduit", !useSettingsStore.getState().ui.menuReduit);
    };
    window.addEventListener("keydown", touche);
    return () => window.removeEventListener("keydown", touche);
  }, [setUi]);

  const Icone = reduit ? PanelLeftOpen : PanelLeftClose;
  return (
    <button
      type="button"
      className="af-entree af-repli"
      aria-expanded={!reduit}
      aria-keyshortcuts={estMac ? "Meta+B" : "Control+B"}
      onClick={() => setUi("menuReduit", !reduit)}
    >
      <Icone aria-hidden />
      <span className="af-entree-nom">{reduit ? "Déplier le menu" : "Réduire le menu"}</span>
      <span className="af-entree-droite" aria-hidden>
        <small>{estMac ? "⌘ B" : "Ctrl B"}</small>
      </span>
    </button>
  );
}

/** Le compte. Les Paramètres et le Journal s'ouvrent d'ici : le tiret rouge y vient avec eux. */
function Profil({ ici }: { ici: PageId | null }) {
  const { nom, initiale, grade } = useProfil();
  const { volet, basculer, fermer } = useCoque();
  const bouton = useRef<HTMLButtonElement>(null);
  const setSession = useAuthStore((s) => s.setSession);
  const navigate = useNavigate();

  async function deconnecter() {
    fermer("profil");
    try {
      await logout();
    } finally {
      setSession(null);
      navigate("/login", { replace: true });
    }
  }

  return (
    <div className="af-menu-pied" data-ici={ici === "parametres" || ici === "journal" ? "" : undefined}>
      <button
        ref={bouton}
        type="button"
        className="af-profil"
        aria-label={`Ton compte : ${nom}, ${grade}`}
        title={`Ton compte : ${nom}, ${grade}`}
        aria-expanded={volet === "profil"}
        aria-controls="af-compte-menu"
        onClick={() => basculer("profil")}
      >
        <span className="af-initiale" aria-hidden>
          {initiale}
        </span>
        <span className="af-profil-nom">
          <b style={{ "--lettres": largeurNom(nom) } as CSSProperties}>{nom}</b>
          <i>
            {grade}
            <ChevronsUpDown aria-hidden />
          </i>
        </span>
      </button>
      <Link
        to={PAGES.parametres.adresse}
        draggable={false}
        className="af-roue"
        aria-label="Paramètres"
        title="Paramètres"
        aria-current={ici === "parametres" ? "page" : undefined}
      >
        <Settings aria-hidden />
      </Link>
      <Panneau
        id="af-compte-menu"
        etiquette="Ton compte"
        ouvert={volet === "profil"}
        onFermer={() => fermer("profil")}
        declencheur={bouton}
        className="af-compte-menu"
      >
        {/* `onClick` : la page est peut-être déjà ouverte, rien d'autre ne fermerait le menu. */}
        <LignePanneau icone={PAGES.parametres.icone} to={PAGES.parametres.adresse} onClick={() => fermer("profil")}>
          Paramètres
        </LignePanneau>
        <LignePanneau icone={PAGES.journal.icone} to={PAGES.journal.adresse} onClick={() => fermer("profil")}>
          Journal du jeu
        </LignePanneau>
        <DeuxiemeJeuMenu />
        <LignePanneau icone={LogOut} onClick={() => void deconnecter()}>
          Se déconnecter
        </LignePanneau>
        <p className="af-petit af-compte-serveur">Serveur {ADRESSE_SERVEUR}</p>
      </Panneau>
    </div>
  );
}

import { useEffect, useRef } from "react";
import { Link, useLocation, useNavigate } from "react-router";
import { ChevronsUpDown, LogOut, ScrollText, Settings } from "lucide-react";
import { cn } from "../../lib/cn";
import { logout } from "../../lib/auth";
import { useAuthStore } from "../../stores/auth-store";
import { useBadgesStore, useSolde } from "../../stores/badges-store";
import { useUpdateStore } from "../../stores/update-store";
import { useWhitelistStore } from "../../stores/whitelist-store";
import { EMBLEME, LignePanneau, Panneau, RBCOIN } from "../affiches";
import { useCandidat, useProfil } from "./compte";
import { useCoque } from "./coque-store";
import { MENU, PAGES, PLUS, pageDe, type PageId } from "./navigation";
import { TiroirPlus } from "./TiroirPlus";

// Le menu de gauche : des mots, un tiret rouge devant la page ouverte. Le reste est
// dans le tiroir « Plus » ; une page ouverte depuis ce tiroir s'ajoute au menu tant
// qu'on y est, pour toujours voir où l'on se trouve.

const pluriel = (n: number) => (n > 1 ? "s" : "");

/** Ce qui attend le joueur sur chaque page : un nombre, ou un simple point. */
export function useSignaux(): Partial<Record<PageId, { compte?: number; lu: string }>> {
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
  const candidat = useCandidat();
  const signaux = useSignaux();
  const { volet, basculer, fermer } = useCoque();
  const majPrete = useUpdateStore((s) => s.available);
  const ouvrirMaj = useUpdateStore((s) => s.requestOpen);
  const plus = useRef<HTMLButtonElement>(null);

  // Une page s'ouvre : ce qui flottait se ferme.
  useEffect(() => fermer(), [pathname, fermer]);

  const ici = pageDe(pathname);
  const mots = MENU[candidat ? "candidat" : "joueur"];
  const affiches = ici && !mots.includes(ici) ? [...mots, ici] : mots;
  const caches = PLUS.flatMap((g) => g.pages).filter((p) => !affiches.includes(p) && signaux[p]);

  return (
    <nav className="af-menu" aria-label="Navigation principale">
      <button
        type="button"
        className="af-marque"
        // Sur l'accueil du joueur, REBORN est déjà écrit en géant.
        data-seule={(ici === "accueil" && !candidat) || undefined}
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
        <span className="af-marque-nom">Reborn</span>
      </button>

      <ul className="af-menu-mots">
        {affiches.map((id) => {
          const signal = signaux[id];
          return (
            <li key={id}>
              <Link to={PAGES[id].adresse} draggable={false} className="af-mot" aria-current={id === ici ? "page" : undefined}>
                {PAGES[id].nom}
                {signal && (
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
                )}
              </Link>
            </li>
          );
        })}
      </ul>
      <button
        ref={plus}
        type="button"
        className="af-mot af-mot-plus"
        aria-expanded={volet === "plus"}
        aria-controls="af-plus"
        onClick={() => basculer("plus")}
      >
        Plus
        {caches.length > 0 && (
          <>
            <span className="af-point" aria-hidden />
            <span className="reborn-sr-only">, {caches.map((p) => signaux[p]?.lu).join(", ")}</span>
          </>
        )}
      </button>
      <TiroirPlus declencheur={plus} deja={affiches} />

      <Profil />
    </nav>
  );
}

function Profil() {
  const { nom, initiale, grade } = useProfil();
  const candidat = useCandidat();
  const pieces = useSolde();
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
    <div className="af-menu-pied">
      <button
        ref={bouton}
        type="button"
        className="af-profil"
        aria-label={`Ton compte : ${nom}, ${grade}`}
        aria-expanded={volet === "profil"}
        aria-controls="af-compte-menu"
        onClick={() => basculer("profil")}
      >
        <span className="af-initiale" aria-hidden>
          {initiale}
        </span>
        <span className="af-profil-nom">
          <b className={cn(nom.length > 11 && "af-profil-long")}>{nom}</b>
          <i>
            {grade}
            <ChevronsUpDown aria-hidden />
          </i>
        </span>
      </button>
      {/* Un candidat n'a pas encore de bourse : on ne la montre que si elle n'est pas vide. */}
      {(!candidat || !!pieces) && (
        <Link to="/shop" draggable={false} className="af-pieces">
          <img src={RBCOIN} alt="" width={18} height={18} draggable={false} />
          {pieces !== null && <b>{pieces.toLocaleString("fr-FR")}</b>} RBCoins
        </Link>
      )}
      <Panneau
        id="af-compte-menu"
        etiquette="Ton compte"
        ouvert={volet === "profil"}
        onFermer={() => fermer("profil")}
        declencheur={bouton}
        className="af-compte-menu"
      >
        <LignePanneau icone={ScrollText} to="/journal">
          Journal du jeu
        </LignePanneau>
        <LignePanneau icone={Settings} to="/settings">
          Paramètres
        </LignePanneau>
        <LignePanneau icone={LogOut} onClick={() => void deconnecter()}>
          Se déconnecter
        </LignePanneau>
      </Panneau>
    </div>
  );
}

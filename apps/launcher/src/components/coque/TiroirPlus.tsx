import { useEffect, useState, type RefObject } from "react";
import { Link } from "react-router";
import { ChevronDown, ExternalLink, Loader2 } from "lucide-react";
import { useDeuxiemeJeu } from "../../hooks/use-deuxieme-jeu";
import { DISCORD_INVITE_URL } from "../../lib/content";
import { useWhitelistStore, type WhitelistStatus } from "../../stores/whitelist-store";
import { Etat, Tiroir } from "../affiches";
import { openDiscordInvite, useDiscord } from "../home/discord";
import pkg from "../../../package.json";
import { useCandidat } from "./compte";
import { useCoque } from "./coque-store";
import { useSignaux } from "./Menu";
import { PAGES, PLUS, type PageId } from "./navigation";

const WHITELIST: Partial<Record<WhitelistStatus, string>> = {
  accepted: "acceptée",
  pending: "en cours",
  rejected: "refusée",
};

/** L'adresse publique du serveur, celle que le launcher rejoint tout seul. */
const ADRESSE_SERVEUR = "play.reborn-rp.com:27106";

/** Le tiroir « Plus » : toutes les pages qui ne sont pas des mots du menu. */
export function TiroirPlus({ declencheur, deja }: { declencheur: RefObject<HTMLElement | null>; deja: readonly PageId[] }) {
  const ouvert = useCoque((s) => s.volet === "plus");
  const fermer = useCoque((s) => s.fermer);
  return (
    <Tiroir id="af-plus" etiquette="Autres pages" ouvert={ouvert} onFermer={() => fermer("plus")} declencheur={declencheur}>
      <Contenu deja={deja} />
    </Tiroir>
  );
}

function Contenu({ deja }: { deja: readonly PageId[] }) {
  const fermer = useCoque((s) => s.fermer);
  const signaux = useSignaux();
  const candidat = useCandidat();
  const statut = useWhitelistStore((s) => s.status);
  // Un joueur est forcément accepté : pas besoin d'avoir ouvert la page pour le savoir.
  const whitelist = candidat ? statut : "accepted";

  const detail = (id: PageId) => {
    const n = signaux[id]?.compte;
    if (id === "tickets" && n) return `${n} réponse${n > 1 ? "s" : ""}`;
    if (id === "patchnotes" && signaux.patchnotes) return "nouveau";
    if (id === "whitelist") return WHITELIST[whitelist];
    return undefined;
  };

  return (
    <>
      {PLUS.map(({ titre, pages }) => (
        <section key={titre} aria-label={titre}>
          <p className="af-tiroir-titre">{titre}</p>
          <ul>
            {pages
              .filter((id) => !deja.includes(id))
              .map((id) => (
                <li key={id}>
                  <Link to={PAGES[id].adresse} draggable={false} className="af-tiroir-mot" onClick={() => fermer("plus")}>
                    {PAGES[id].nom}
                    {detail(id) && <small>{detail(id)}</small>}
                  </Link>
                </li>
              ))}
            {titre === "L’équipe" && <Discord />}
            {titre === "Ton jeu" && <DeuxiemeJeu />}
          </ul>
        </section>
      ))}
      <p className="af-petit">
        Launcher {pkg.version}
        <br />
        Serveur {ADRESSE_SERVEUR}
      </p>
    </>
  );
}

function Discord() {
  const [erreur, setErreur] = useState(false);
  const discord = useDiscord();
  const lien = discord?.inviteUrl || DISCORD_INVITE_URL;
  return (
    <li>
      <button
        type="button"
        className="af-tiroir-mot"
        onClick={() => {
          setErreur(false);
          openDiscordInvite(lien).catch(() => setErreur(true));
        }}
      >
        Discord
        {discord && <small className="af-tiroir-pousse" title={`${discord.members.toLocaleString("fr-FR")} membres`}>{discord.online.toLocaleString("fr-FR")} en ligne</small>}
        <ExternalLink aria-hidden />
        <span className="reborn-sr-only"> (s’ouvre dans ton navigateur)</span>
      </button>
      {erreur && (
        <Etat ton="erreur" className="af-tiroir-etat">
          Navigateur introuvable : ouvre {lien.replace(/^https?:\/\//, "")} à la main.
        </Etat>
      )}
    </li>
  );
}

/** Équipe seulement : une seconde fenêtre de jeu avec un autre compte enregistré. */
function DeuxiemeJeu() {
  const { permis, comptes, enCours, fait, erreur, lancer } = useDeuxiemeJeu();
  const [deplie, setDeplie] = useState(false);
  useEffect(() => {
    if (fait) setDeplie(false);
  }, [fait]);
  if (!permis) return null;
  return (
    <li>
      <button type="button" className="af-tiroir-mot" aria-expanded={deplie} onClick={() => setDeplie((v) => !v)}>
        Deuxième jeu
        <ChevronDown aria-hidden className={deplie ? "af-retourne" : undefined} />
      </button>
      {deplie &&
        (comptes.length === 0 ? (
          <p className="af-petit af-tiroir-etat">
            Aucun autre compte enregistré : ajoutes-en un depuis l’écran de connexion.
          </p>
        ) : (
          <ul className="af-tiroir-comptes">
            {comptes.map((c) => (
              <li key={c.minecraftUuid}>
                <button type="button" className="af-tiroir-mot" disabled={enCours !== null} onClick={() => void lancer(c)}>
                  {c.pseudo}
                  {enCours === c.minecraftUuid && <Loader2 aria-hidden className="animate-spin" />}
                </button>
              </li>
            ))}
          </ul>
        ))}
      {fait && (
        <Etat ton="fait" className="af-tiroir-etat">
          {fait}
        </Etat>
      )}
      {erreur && (
        <Etat ton="erreur" className="af-tiroir-etat">
          {erreur}
        </Etat>
      )}
    </li>
  );
}

import { useState, type ReactNode } from "react";
import { useNavigate } from "react-router";
import { Bouton, Etat, ListeMots, Mascotte, Message, Plan, Voile } from "../components/affiches";
import { AffichePersonnage } from "../components/personnages/Affiche";
import { EMPLACEMENTS_DE_BASE, nomComplet } from "../components/personnages/identite";
import { usePolling } from "../hooks/use-polling";
import { formatIpcError, isIpcErrorKind } from "../lib/errors";
import { fetchMesPersonnages, type EtatPersonnage, type PersonnageCompte } from "../lib/personnages";
import { useAuthStore } from "../stores/auth-store";
import { useGameRunning } from "../stores/game-store";
import { useLaunchStore } from "../stores/launch-store";

/**
 * « Personnages » (CANDIDATURE_ET_DOUANE.md §4.6, lot J) : les personnages du
 * compte sur le serveur de prod, synchronisés par ShinobiCore
 * (GET /v1/me/characters). Lecture seule : on crée et on joue en jeu. Un
 * personnage à la fois, en affiche ; les autres et l'emplacement libre en
 * dessous. Le N° n'apparaît que dans cette vue du propriétaire (GAMEPLAN §1.4).
 */

/** La sauvegarde automatique de ShinobiCore pousse toutes les 60 s. */
const POLL_MS = 60_000;

type Lecture =
  | { kind: "chargement" }
  | { kind: "ok"; personnages: PersonnageCompte[]; alerte: string | null }
  | { kind: "erreur"; message: string };

const MENTION: Record<EtatPersonnage, string | undefined> = { ALIVE: undefined, DEAD: "Mort RP", DELETED: "Supprimé" };

export function Personnages() {
  const [etat, setEtat] = useState<Lecture>({ kind: "chargement" });
  const [choisi, setChoisi] = useState<string | null>(null);

  const relire = usePolling(async (signal) => {
    try {
      const { characters } = await fetchMesPersonnages();
      if (signal.aborted) return;
      setEtat({ kind: "ok", personnages: characters, alerte: null });
    } catch (e) {
      if (signal.aborted) return;
      // API pas encore à jour (route absente) : le launcher peut sortir avant elle.
      const message = isIpcErrorKind(e, "not_found")
        ? "Cette page n’est pas encore disponible côté Reborn, réessaie après la prochaine mise à jour du serveur."
        : formatIpcError(e, "Chargement de tes personnages impossible");
      // Liste déjà affichée : on la garde et on signale seulement l'échec.
      setEtat((prev) => (prev.kind === "ok" ? { ...prev, alerte: message } : { kind: "erreur", message }));
    }
  }, POLL_MS);

  const personnages = etat.kind === "ok" ? etat.personnages : [];
  const selection = personnages.find((p) => p.characterId === choisi) ?? personnages[0];
  const actifs = personnages.filter((p) => p.state !== "DELETED").length;
  const libres = Math.max(0, EMPLACEMENTS_DE_BASE - actifs);

  return (
    <Decor>
      {etat.kind === "ok" && selection ? (
        <>
          <AffichePersonnage key={selection.characterId} perso={selection} />
          <div className="cnd-perso-places af-pose">
            {personnages.length > 1 && (
              <ListeMots
                etiquette="Tes personnages"
                mots={personnages.map((p) => ({ id: p.characterId, label: nomComplet(p), detail: MENTION[p.state] }))}
                actif={selection.characterId}
                onChoisir={setChoisi}
                grande
                className="af-defile"
              />
            )}
            {libres > 0 && (
              <div>
                <strong>{personnages.length === 1 && actifs === 1 ? "Deuxième emplacement libre" : "Un emplacement libre"}</strong>
                <span>Crée ton prochain personnage en jeu, sans candidature ni douane.</span>
              </div>
            )}
          </div>
          {etat.alerte && (
            <Etat ton="erreur" className="cnd-perso-alerte">
              Mise à jour impossible, nouvel essai dans une minute.
            </Etat>
          )}
        </>
      ) : (
        <>
          <h1 className="af-grand af-monte cnd-perso-nom" data-titre-page>
            Personnages
          </h1>
          <div className="cnd-perso-corps af-pose">
            {etat.kind === "chargement" && <Etat ton="attente">Chargement de tes personnages…</Etat>}
            {etat.kind === "erreur" && (
              <Message
                titre="Personnages indisponibles"
                erreur
                actions={
                  <Bouton
                    onClick={() => {
                      setEtat({ kind: "chargement" });
                      relire();
                    }}
                  >
                    Réessayer
                  </Bouton>
                }
              >
                {etat.message}
              </Message>
            )}
            {etat.kind === "ok" && <SansPersonnage />}
          </div>
          {etat.kind === "ok" && <Mascotte pose="salut" vedette />}
        </>
      )}
    </Decor>
  );
}

function Decor({ children }: { children: ReactNode }) {
  return (
    <div className="cnd-perso">
      <Plan photo="scenePersonnages" />
      <Voile />
      {children}
    </div>
  );
}

function SansPersonnage() {
  const navigate = useNavigate();
  // Compte PLAYER : candidature ou douane pas encore validées.
  const candidat = useAuthStore((s) => s.user?.role === "PLAYER");
  const enJeu = useGameRunning();

  // Le bouton Jouer ne vit que sur l'accueil et garde seul le parcours de
  // lancement (mise à jour, accès par phase) : on y ramène le joueur et on
  // lui demande un lancement, comme « Relancer » après un crash.
  function lancer() {
    navigate("/home");
    useLaunchStore.getState().requestRelaunch();
  }

  return (
    <>
      <p className="cnd-perso-recit">
        {candidat
          ? "Ton premier personnage se crée en jeu, une fois ta candidature et ta douane validées."
          : "Ton premier personnage se crée en jeu, à ta première connexion."}
      </p>
      <ol className="cnd-perso-etapes">
        <li>
          <strong>Lance le jeu</strong>
          <span>La sélection s’ouvre sur « Nouveau shinobi ».</span>
        </li>
        <li>
          <strong>Complète-le</strong>
          <span>Il est repris de ta candidature, sans clan : prénom et sexe se changent encore, village et âge non.</span>
        </li>
        <li>
          <strong>Il arrive ici</strong>
          <span>En moins d’une minute, avec son N°.</span>
        </li>
      </ol>
      {candidat ? (
        <Bouton variante="petit" to="/whitelist">
          Voir ma candidature
        </Bouton>
      ) : (
        <Bouton variante="petit" onClick={lancer} disabled={enJeu}>
          {enJeu ? "Partie en cours" : "Lancer le jeu"}
        </Bouton>
      )}
    </>
  );
}

import { useState } from "react";
import { Link2, Unlink } from "lucide-react";
import { Bouton, Etat, Rang } from "../../components/affiches";
import { InlineError } from "../../components/chat/ChatThread";
import { useDiscordLink } from "../../hooks/use-discord-link";
import { refreshMe, unlinkDiscord } from "../../lib/auth";
import { formatIpcError } from "../../lib/errors";
import { jour } from "../../lib/moment";
import { useAuthStore } from "../../stores/auth-store";

export function ConnectionsTab() {
  const user = useAuthStore((s) => s.user);
  const setUser = useAuthStore((s) => s.setUser);
  const [unlinking, setUnlinking] = useState(false);
  // Liaison et attente partagées avec l'écran d'accueil (hooks/use-discord-link).
  const { linking, waiting, error, setError, link, reopen, cancel, refreshNow } = useDiscordLink();
  const linked = user?.discord ?? null;

  async function handleUnlink() {
    setError(null);
    setUnlinking(true);
    try {
      await unlinkDiscord();
      setUser(await refreshMe());
    } catch (err) {
      setError(formatIpcError(err, "Impossible de délier ton compte Discord"));
    } finally {
      setUnlinking(false);
    }
  }

  const suite = (waiting || error) && (
    <div className="out-attente">
      {waiting && (
        <>
          <Etat ton="attente">Autorise Reborn dans ton navigateur, puis reviens ici.</Etat>
          <div className="af-actions">
            <Bouton variante="lien" onClick={() => void refreshNow()}>
              Vérifier maintenant
            </Bouton>
            <Bouton variante="lien" onClick={() => void reopen()}>
              Rouvrir la page Discord
            </Bouton>
            <Bouton variante="lien" onClick={cancel}>
              Annuler
            </Bouton>
          </div>
        </>
      )}
      {error && <InlineError message={error} onDismiss={() => setError(null)} />}
    </div>
  );

  return (
    <>
      <Rang
        nom="Discord"
        suite={suite}
        explication={
          linked ? (
            <>
              Compte relié{"\u00a0"}: {linked.username}
              <small>
                Depuis {jourAvecArticle(linked.linkedAt)}, identifiant {linked.userId}
              </small>
            </>
          ) : (
            "À relier avant ta candidature."
          )
        }
      >
        {linked ? (
          <Bouton icone={Unlink} occupe={unlinking} disabled={linking} onClick={() => void handleUnlink()}>
            Délier
          </Bouton>
        ) : (
          <Bouton icone={Link2} occupe={linking} disabled={unlinking || waiting} onClick={() => void link()}>
            Relier Discord
          </Bouton>
        )}
      </Rang>
      <Rang nom="Microsoft" explication="C’est ton compte de connexion.">
        <small>Relié</small>
      </Rang>
    </>
  );
}

/** « hier », « le 12 octobre ». */
function jourAvecArticle(iso: string): string {
  const j = jour(iso);
  return /^\d/.test(j) ? `le ${j}` : j;
}

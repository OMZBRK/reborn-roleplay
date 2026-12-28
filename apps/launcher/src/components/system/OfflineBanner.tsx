import { useEffect, useRef, useState } from "react";
import { Server, ShieldAlert, Wifi, WifiOff, X } from "lucide-react";
import { cn } from "../../lib/cn";
import { pingHealth } from "../../lib/network-status";
import { useNetworkStore } from "../../stores/network-store";
import { Bouton, LignePanneau, Panneau } from "../affiches";

// Bandeau sous la barre de fenêtre, par-dessus la page (elle ne bouge pas) :
//   - hors ligne : status === "offline" et pas masqué ;
//   - connexion rétablie : justRecovered, remis à faux après 4 s.
//
// Le sondage /health tourne tout seul (lib/network-status.ts, 12 s) ; « Réessayer » en
// lance un tout de suite. « Que faire ? » liste les causes possibles.

const PING_INTERVAL_S = 12;
const SUCCESS_BANNER_TTL_MS = 4_000;

export function OfflineBanner() {
  const status = useNetworkStore((s) => s.status);
  const justRecovered = useNetworkStore((s) => s.justRecovered);
  const dismissed = useNetworkStore((s) => s.dismissed);
  const cause = useNetworkStore((s) => s.cause);
  const setDismissed = useNetworkStore((s) => s.setDismissed);
  const [popoverOpen, setPopoverOpen] = useState(false);
  const [retrying, setRetrying] = useState(false);
  const [retryFailedAt, setRetryFailedAt] = useState<number | null>(null);
  const successTimer = useRef<number | null>(null);
  const solutions = useRef<HTMLButtonElement>(null);

  useEffect(
    () => () => {
      if (successTimer.current !== null) window.clearTimeout(successTimer.current);
    },
    [],
  );

  // Connexion revenue : le prochain bandeau repart du message de base.
  useEffect(() => {
    if (status === "online") setRetryFailedAt(null);
  }, [status]);

  const visible =
    (status === "offline" && !dismissed) || (status === "online" && justRecovered);
  const isSuccess = status === "online" && justRecovered;

  async function retryNow() {
    if (retrying) return;
    setRetrying(true);
    setRetryFailedAt(null);
    const { ok, cause: failure } = await pingHealth();
    const store = useNetworkStore.getState();
    if (ok) {
      store.setStatus("online", { justRecovered: store.status === "offline" });
      if (successTimer.current !== null) window.clearTimeout(successTimer.current);
      successTimer.current = window.setTimeout(() => {
        const cur = useNetworkStore.getState();
        if (cur.status === "online" && cur.justRecovered) {
          cur.setStatus("online", { justRecovered: false });
        }
        successTimer.current = null;
      }, SUCCESS_BANNER_TTL_MS);
      setPopoverOpen(false);
    } else {
      store.setStatus("offline", { cause: failure });
      setRetryFailedAt(Date.now());
    }
    setRetrying(false);
  }

  if (!visible) return null;
  return (
    <div className={cn("af-bandeau", isSuccess && "af-bandeau--fait")} role="status">
      {isSuccess ? <Wifi aria-hidden /> : <WifiOff aria-hidden />}
      <p>
        {isSuccess ? (
          <>
            <b>Connexion rétablie.</b> Tout Reborn est de nouveau disponible.
          </>
        ) : (
          <>
            <b>Serveur Reborn injoignable.</b> {cause && <>Cause : {cause}. </>}
            {retryFailedAt
              ? "Toujours aucune réponse : vérifie ta connexion, ou le serveur est en maintenance."
              : `Nouvel essai toutes les ${PING_INTERVAL_S} s.`}
          </>
        )}
      </p>
      {!isSuccess && (
        <>
          <Bouton variante="lien" occupe={retrying} onClick={() => void retryNow()}>
            {retrying ? "Essai…" : "Réessayer"}
          </Bouton>
          <Bouton ref={solutions} variante="lien" aria-expanded={popoverOpen} onClick={() => setPopoverOpen((v) => !v)}>
            Que faire ?
          </Bouton>
          <button type="button" onClick={() => setDismissed(true)} aria-label="Masquer le bandeau" className="af-bandeau-fermer">
            <X aria-hidden />
          </button>
          <Panneau etiquette="Causes possibles" ouvert={popoverOpen} onFermer={() => setPopoverOpen(false)} declencheur={solutions}>
            <LignePanneau icone={Wifi} detail="Wi-Fi coupé, câble débranché, partage de connexion saturé.">
              Ta connexion Internet
            </LignePanneau>
            <LignePanneau icone={ShieldAlert} detail="Désactive-les un instant, ou autorise le launcher Reborn.">
              Un VPN, un proxy ou un pare-feu
            </LignePanneau>
            <LignePanneau icone={Server} detail="Maintenance ou panne : les annonces sont sur le Discord Reborn.">
              Le serveur Reborn
            </LignePanneau>
          </Panneau>
        </>
      )}
    </div>
  );
}

import type { ReactNode } from "react";
import { AlertTriangle, Check, Info, Loader2 } from "lucide-react";
import { cn } from "../../lib/cn";
import { Mascotte, type PoseMascotte } from "../Mascotte";

type Props = {
  titre: ReactNode;
  /** Une phrase : quoi faire, ou la vraie cause de l'erreur. */
  children?: ReactNode;
  /** `salut` pour une page vide, `oups` pour une erreur ; `null` pour s'en passer. */
  pose?: PoseMascotte | null;
  /** C'est une erreur : annoncée tout de suite, mascotte « oups ». */
  erreur?: boolean;
  /** Boutons sous le texte. */
  actions?: ReactNode;
  className?: string;
};

/** Page vide ou erreur : la mascotte animée, une phrase, et quoi faire. */
export function Message({ titre, children, pose, erreur = false, actions, className }: Props) {
  const quelle = pose === undefined ? (erreur ? "oups" : "salut") : pose;
  return (
    <div role={erreur ? "alert" : undefined} className={cn("af-message", className)}>
      {quelle && <Mascotte pose={quelle} />}
      <div>
        <p className="af-message-titre">{titre}</p>
        {children && <div>{children}</div>}
        {actions && <div className="af-actions">{actions}</div>}
      </div>
    </div>
  );
}

const PICTO = { fait: Check, erreur: AlertTriangle, info: Info, attente: Loader2 };

/** Ligne d'état sous une commande : fait, erreur, info ou attente. */
export function Etat({ ton = "info", children, className }: { ton?: keyof typeof PICTO; children: ReactNode; className?: string }) {
  const Icone = PICTO[ton];
  return (
    <div role={ton === "erreur" ? "alert" : "status"} className={cn("af-etat", `af-etat--${ton}`, className)}>
      <Icone aria-hidden className={ton === "attente" ? "animate-spin" : undefined} />
      <span>{children}</span>
    </div>
  );
}

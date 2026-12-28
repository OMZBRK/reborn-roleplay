import { useEffect, useRef, useState } from "react";
import { Check, Copy } from "lucide-react";
import { Bouton } from "../affiches";

/** N° 00042, à copier pour un ticket. Il n'existe que dans cette vue du propriétaire. */
export function Numero({ numero }: { numero: string | null }) {
  const [copie, setCopie] = useState(false);
  const minuteur = useRef<number | null>(null);
  useEffect(
    () => () => {
      if (minuteur.current !== null) window.clearTimeout(minuteur.current);
    },
    [],
  );
  if (!numero) return <>En attente</>;

  async function copier(valeur: string) {
    try {
      await navigator.clipboard.writeText(valeur);
      setCopie(true);
      if (minuteur.current !== null) window.clearTimeout(minuteur.current);
      minuteur.current = window.setTimeout(() => setCopie(false), 1500);
    } catch (e) {
      // Presse-papiers refusé par la WebView : le N° reste lisible à l'écran.
      console.warn("[personnages] copie du N° impossible :", e);
    }
  }

  return (
    <span className="cnd-numero">
      <Bouton
        variante="lien"
        icone={copie ? Check : Copy}
        onClick={() => void copier(numero)}
        title="À donner dans un ticket"
        aria-label={copie ? "N° copié" : `Copier le N° ${numero}`}
      >
        {copie ? "Copié" : "Copier"}
      </Bouton>
      {numero}
    </span>
  );
}

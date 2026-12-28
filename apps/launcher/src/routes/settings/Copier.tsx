import { useEffect, useRef, useState } from "react";
import { Check, Copy } from "lucide-react";
import { Bouton } from "../../components/affiches";
import { TOUCHE } from "../../lib/plateforme";

type Props = { texte: string; label?: string; variante?: "second" | "lien"; onErreur: (message: string) => void };

/** Copie `texte` ; « Copié » pendant une seconde et demie. */
export function Copier({ texte, label = "Copier", variante, onErreur }: Props) {
  const [copie, setCopie] = useState(false);
  const minuteur = useRef<number | undefined>(undefined);
  useEffect(() => () => window.clearTimeout(minuteur.current), []);

  async function copier() {
    try {
      await navigator.clipboard.writeText(texte);
      setCopie(true);
      window.clearTimeout(minuteur.current);
      minuteur.current = window.setTimeout(() => setCopie(false), 1500);
    } catch {
      onErreur(`Copie impossible\u00a0: sélectionne le texte et copie-le avec ${TOUCHE}+C.`);
    }
  }

  return (
    <Bouton variante={variante} icone={copie ? Check : Copy} onClick={() => void copier()}>
      {copie ? "Copié" : label}
    </Bouton>
  );
}

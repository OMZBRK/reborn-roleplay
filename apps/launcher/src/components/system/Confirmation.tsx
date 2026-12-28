import { useEffect, useRef, type ReactNode } from "react";
import { Bouton, Modale } from "../affiches";

type Props = {
  open: boolean;
  title: string;
  /** Ce qui va être supprimé. */
  children: ReactNode;
  onCancel: () => void;
  onConfirm: () => void;
  /** Mot du bouton qui confirme (défaut : « Supprimer »). */
  bouton?: string;
};

// Question posée avant une suppression. Remplace window.confirm, que le Mac
// n'affiche jamais (WebKit y répond « Annuler » tout seul) : la même fenêtre
// sur les deux systèmes. Elle se ferme à la première réponse, comme lui ;
// l'attente et l'erreur éventuelle restent affichées par la page.
//
// Le focus part sur « Annuler », le premier bouton : Entrée ne supprime pas par accident.
export function Confirmation({ open, title, children, onCancel, onConfirm, bouton = "Supprimer" }: Props) {
  const answered = useRef(false);
  useEffect(() => {
    if (open) answered.current = false;
  }, [open]);

  // Une seule réponse par ouverture : un double clic ne compte pas deux fois.
  function answer(action: () => void) {
    if (answered.current) return;
    answered.current = true;
    action();
  }

  return (
    <Modale
      ouverte={open}
      onFermer={() => answer(onCancel)}
      titre={title}
      alerte
      devant
      actions={
        <>
          <Bouton onClick={() => answer(onCancel)}>Annuler</Bouton>
          <Bouton variante="petit" onClick={() => answer(onConfirm)}>
            {bouton}
          </Bouton>
        </>
      }
    >
      <div className="[overflow-wrap:anywhere]">{children}</div>
    </Modale>
  );
}

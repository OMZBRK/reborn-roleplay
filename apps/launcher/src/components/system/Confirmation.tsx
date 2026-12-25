import { useEffect, useRef, type ReactNode } from "react";
import { Modal } from "./Modal";

type Props = {
  open: boolean;
  title: string;
  /** Ce qui va être supprimé. */
  children: ReactNode;
  onCancel: () => void;
  onConfirm: () => void;
};

const FOCUS_RING =
  "focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--color-focus-ring)]";

// Question posée avant une suppression. Remplace window.confirm, que le Mac
// n'affiche jamais (WebKit y répond « Annuler » tout seul) : la même fenêtre
// sur les deux systèmes. Elle se ferme à la première réponse, comme lui ;
// l'attente et l'erreur éventuelle restent affichées par la page.
export function Confirmation({ open, title, children, onCancel, onConfirm }: Props) {
  const cancelRef = useRef<HTMLButtonElement>(null);
  const confirmRef = useRef<HTMLButtonElement>(null);
  const answered = useRef(false);

  // Le focus part sur « Annuler » : Entrée ne supprime pas par accident. Il
  // revient d'où il venait à la fermeture.
  useEffect(() => {
    if (!open) return;
    answered.current = false;
    const previous = document.activeElement as HTMLElement | null;
    cancelRef.current?.focus();
    // Tab passe d'un bouton à l'autre, jamais à la page derrière. Écouté sur
    // tout le document : un clic sur le texte retire le focus aux boutons.
    const onTab = (e: KeyboardEvent) => {
      if (e.key !== "Tab") return;
      e.preventDefault();
      const next = document.activeElement === cancelRef.current ? confirmRef : cancelRef;
      next.current?.focus();
    };
    document.addEventListener("keydown", onTab);
    return () => {
      document.removeEventListener("keydown", onTab);
      previous?.focus({ preventScroll: true });
    };
  }, [open]);

  // Une seule réponse par ouverture : la carte reste cliquable pendant son
  // animation de sortie, un double clic compterait deux fois.
  function answer(action: () => void) {
    if (answered.current) return;
    answered.current = true;
    action();
  }

  return (
    <Modal open={open} onClose={() => answer(onCancel)} variant="danger" size="sm" onTop>
      <div
        role="alertdialog"
        aria-modal="true"
        aria-labelledby="confirmation-title"
        aria-describedby="confirmation-text"
      >
        <h2
          id="confirmation-title"
          className="pr-7 pt-1 font-display text-[17px] font-semibold leading-tight tracking-wide"
        >
          {title}
        </h2>
        <div
          id="confirmation-text"
          className="mt-3 text-[12.5px] leading-relaxed text-[var(--color-foreground-subtle)] [overflow-wrap:anywhere]"
        >
          {children}
        </div>
        <div className="mt-5 flex gap-2">
          <button
            ref={cancelRef}
            type="button"
            onClick={() => answer(onCancel)}
            className={`flex h-9 flex-1 items-center justify-center rounded-md border border-[var(--color-border-strong)] bg-[var(--color-surface)] text-xs text-[var(--color-foreground)] transition-colors hover:bg-[var(--color-surface-overlay)] ${FOCUS_RING}`}
          >
            Annuler
          </button>
          <button
            ref={confirmRef}
            type="button"
            onClick={() => answer(onConfirm)}
            className={`flex h-9 flex-1 items-center justify-center rounded-md bg-[var(--color-danger)] text-xs font-semibold text-white transition-opacity hover:opacity-90 ${FOCUS_RING}`}
          >
            Supprimer
          </button>
        </div>
      </div>
    </Modal>
  );
}

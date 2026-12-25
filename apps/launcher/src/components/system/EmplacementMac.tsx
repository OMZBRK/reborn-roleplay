import { useEffect } from "react";
import { ArrowRight, Folder } from "lucide-react";
import { Modal } from "./Modal";
import { mauvaisEmplacement, useEmplacementStore } from "../../stores/emplacement-store";

// Mac seulement (monté par App.tsx) : au démarrage, si Reborn n'est pas rangé
// dans le dossier Applications, on le dit tout de suite avec les deux gestes à
// faire. Rien n'est bloqué : la fenêtre se ferme et le joueur se connecte
// comme d'habitude. Elle revient s'il lance une mise à jour (use-updater.ts),
// qui échouerait à coup sûr depuis cet endroit.

const FOCUS_RING =
  "focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--color-focus-ring)]";

const GESTES = [
  <>
    Dans le Finder, glisse <strong>RebornLauncher</strong> dans le dossier <strong>Applications</strong>.
  </>,
  <>
    Quitte Reborn avec <strong>Cmd+Q</strong>, puis ouvre-le depuis le dossier Applications.
  </>,
];

export function EmplacementMac() {
  const ouvert = useEmplacementStore((s) => s.ouvert);
  const raison = useEmplacementStore((s) => s.raison);
  const montrer = useEmplacementStore((s) => s.montrer);
  const fermer = useEmplacementStore((s) => s.fermer);

  useEffect(() => {
    let annule = false;
    void mauvaisEmplacement().then((e) => {
      if (e && !annule) montrer(e.raison);
    });
    return () => {
      annule = true;
    };
  }, [montrer]);

  return (
    <Modal open={ouvert} onClose={fermer} variant="info">
      {/* Le geste en image : le logo part vers le dossier. */}
      <div className="flex items-center justify-center gap-5 pt-2" aria-hidden>
        <span className="rb-welcome-mark" style={{ margin: 0 }}>
          R
        </span>
        <ArrowRight className="h-5 w-5 text-[var(--color-foreground-muted)]" />
        <Folder
          className="h-14 w-14 text-[var(--color-gold)]"
          strokeWidth={1.4}
          fill="currentColor"
          fillOpacity={0.14}
        />
      </div>

      <h2 className="mt-5 text-center font-display text-2xl leading-tight tracking-wide">
        Déplace Reborn dans le dossier Applications
      </h2>
      <p className="mt-2 text-center text-[13px] leading-relaxed text-[var(--color-foreground-subtle)]">
        {raison === "dmg"
          ? "Tu l'as ouvert depuis son fichier d'installation."
          : "Pour l'instant, il est rangé ailleurs."}{" "}
        Tu peux te connecter et jouer, mais il ne pourra pas se mettre à jour.
      </p>

      <ol className="mt-5 flex list-none flex-col gap-3 p-0">
        {GESTES.map((geste, i) => (
          <li
            key={i}
            className="flex items-center gap-3 rounded-md border border-[var(--color-border)] bg-[var(--color-surface-overlay)] px-3.5 py-3"
          >
            <span className="flex h-6 w-6 flex-shrink-0 items-center justify-center rounded-md border border-[var(--color-accent)] bg-[var(--color-accent-soft)] font-display text-sm">
              {i + 1}
            </span>
            <span className="text-[12.5px] leading-snug text-[var(--color-foreground-subtle)] [&_strong]:font-semibold [&_strong]:text-[var(--color-foreground)]">
              {geste}
            </span>
          </li>
        ))}
      </ol>

      <button
        type="button"
        onClick={fermer}
        className={`mt-5 flex h-10 w-full items-center justify-center rounded-md bg-[var(--color-accent)] text-[13px] font-semibold tracking-wide text-white transition-colors hover:bg-[var(--color-accent-hover)] ${FOCUS_RING}`}
      >
        J'ai compris
      </button>
    </Modal>
  );
}

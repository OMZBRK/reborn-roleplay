import { useEffect } from "react";
import { ArrowRight, Folder } from "lucide-react";
import { Bouton, EMBLEME, Modale } from "../affiches";
import { mauvaisEmplacement, useEmplacementStore } from "../../stores/emplacement-store";

// Mac seulement (monté par App.tsx) : au démarrage, si Reborn n'est pas rangé
// dans le dossier Applications, on le dit tout de suite avec les deux gestes à
// faire. Rien n'est bloqué : la fenêtre se ferme et le joueur se connecte
// comme d'habitude. Elle revient s'il lance une mise à jour (use-updater.ts),
// qui échouerait à coup sûr depuis cet endroit.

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
    <Modale
      ouverte={ouvert}
      onFermer={fermer}
      titre="Déplace Reborn dans le dossier Applications"
      actions={
        <Bouton variante="petit" onClick={fermer}>
          J’ai compris
        </Bouton>
      }
    >
      {/* Le geste en image : l'emblème part vers le dossier. */}
      <div className="af-geste-image" aria-hidden>
        <img src={EMBLEME.net} alt="" width={60} height={60} />
        <ArrowRight />
        <Folder />
      </div>
      <p>
        {raison === "dmg"
          ? "Tu l’as ouvert depuis son fichier d’installation."
          : "Pour l’instant, il est rangé ailleurs."}{" "}
        Tu peux te connecter et jouer, mais il ne pourra pas se mettre à jour.
      </p>
      <ol className="af-gestes">
        {GESTES.map((geste, i) => (
          <li key={i}>
            <b>{i + 1}</b>
            <span>{geste}</span>
          </li>
        ))}
      </ol>
    </Modale>
  );
}

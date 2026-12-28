import { EMBLEME } from "./affiches/images";

// Affiché pendant que App.tsx attend resumeSession() au démarrage. Même image, à la même
// place, que l'ouverture d'index.html (#reborn-preload) : quand React prend le relais,
// rien ne bouge.
export function ResumeSplash() {
  return (
    <div className="reborn-ouverture" role="status" aria-label="Reprise de ta session">
      <img src={EMBLEME.net} alt="" width={132} height={132} />
      <i />
    </div>
  );
}

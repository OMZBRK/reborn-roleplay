import { useAvancement } from "./avancement";

/**
 * Le grand REBORN de l'accueil. Pendant une mise à jour ou une préparation, il se remplit de
 * gauche à droite avec l'avancement réel : le cadre avance, le mot recule d'autant à
 * l'intérieur (deux transform, rien d'autre ne bouge).
 */
export function Geant() {
  const part = useAvancement();
  return (
    <h1 className="acc-geant af-monte" data-avance={part !== null || undefined}>
      Reborn
      {part !== null && (
        <span aria-hidden className="acc-geant-plein" style={{ transform: `translateX(${(part - 1) * 100}%)` }}>
          <span style={{ transform: `translateX(${(1 - part) * 100}%)` }}>Reborn</span>
        </span>
      )}
    </h1>
  );
}

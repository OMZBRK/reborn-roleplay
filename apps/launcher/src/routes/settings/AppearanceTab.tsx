import { cn } from "../../lib/cn";
import { useSettingsStore, type FontChoice } from "../../stores/settings-store";

// L'aperçu rétro passe par --font-sans-arcade (ArcadePix, puis Archivo pour
// les accents) : il montre vraiment ce que donnera le launcher.
const POLICES: { valeur: FontChoice; label: string; mot: string; famille: string }[] = [
  { valeur: "default", label: "Par défaut", mot: "Archivo, la police du launcher.", famille: "Archivo, sans-serif" },
  { valeur: "arcade", label: "Rétro", mot: "ArcadePix, la police du menu en jeu.", famille: "var(--font-sans-arcade)" },
];

export function AppearanceTab() {
  const font = useSettingsStore((s) => s.ui.font);
  const setUi = useSettingsStore((s) => s.setUi);

  return (
    <fieldset className="out-polices">
      <legend>Police du launcher</legend>
      {POLICES.map((p) => (
        <label key={p.valeur} className={cn(font === p.valeur && "out-police--choisie")}>
          <input
            type="radio"
            name="police"
            className="reborn-sr-only"
            checked={font === p.valeur}
            onChange={() => setUi("font", p.valeur)}
          />
          <span className="out-police-apercu" style={{ fontFamily: p.famille }} aria-hidden>
            Reborn Roleplay
          </span>
          <span className="out-police-nom">{p.label}</span>
          <small>{p.mot}</small>
        </label>
      ))}
    </fieldset>
  );
}

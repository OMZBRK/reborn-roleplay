import type { CSSProperties } from "react";
import { Mascotte, Plan, RBCOIN, Voile } from "../components/affiches";
import { useSolde } from "../stores/badges-store";
import tenueFete from "../assets/affiches/tenue_fete.webp";
import tenueHiver from "../assets/affiches/tenue_hiver.webp";
import tenueLanternes from "../assets/affiches/tenue_lanternes.webp";
import tenueLune from "../assets/affiches/tenue_lune.webp";

// Boutique : rien n'est en vente. Un étal montre l'esprit des tenues ; ni prix, ni bouton
// tant que l'API n'a pas de catalogue. Le solde est celui du compte (GET /v1/me/badges).

/** Les quatre tenues de l'étal ; x : leur milieu, y : leur haut, en px dans le décor de
 *  1080 × 800 (lecture.css les met à l'échelle de la page). Elles n'ont pas de nom à
 *  l'écran : ce ne sont pas des articles. */
const TENUES = [
  { image: tenueFete, x: 240, y: 206 },
  { image: tenueLanternes, x: 422, y: 208 },
  { image: tenueHiver, x: 604, y: 216 },
  { image: tenueLune, x: 784, y: 230 },
];

const NOMBRE = new Intl.NumberFormat("fr-FR");

export function Shop() {
  const solde = useSolde();
  return (
    <div className="lec-boutique">
      <Plan photo="sceneBoutique" />
      <h1 className="af-grand af-monte" data-titre-page>
        Boutique
      </h1>
      <Plan photo="sceneBoutiqueDevant" />
      <Voile />
      <Mascotte pose="boutique" lumiere="couchant" />
      <div aria-hidden className="lec-etal">
        {TENUES.map((t, i) => (
          <div key={t.x} style={{ "--lec-x": `${t.x}px`, "--lec-y": `${t.y}px`, "--lec-rang": i } as CSSProperties}>
            <i />
            <img src={t.image} alt="" decoding="async" draggable={false} />
          </div>
        ))}
      </div>
      <div className="lec-comptoir af-pose">
        <p className="lec-accroche">
          <b>Ouvre bientôt</b>
          <span>Du style, jamais d’avantage en jeu.</span>
        </p>
        <div className="lec-solde">
          <img src={RBCOIN} alt="" />
          {solde !== null && <strong>{NOMBRE.format(solde)}</strong>}
          <p>
            <b>RBCoins</b>
            <span>
              {solde === null
                ? "Ton solde n’est pas encore arrivé."
                : solde
                  ? "Tu les gardes\u00a0: ils serviront à l’ouverture."
                  : "Tu n’en as pas encore."}
            </span>
          </p>
        </div>
      </div>
    </div>
  );
}

import type { CSSProperties } from "react";
import { Mascotte, Plan, RBCOIN, Voile } from "../components/affiches";
import { useSolde } from "../stores/badges-store";
import tenueFete from "../assets/affiches/tenue_fete.webp";
import tenueHiver from "../assets/affiches/tenue_hiver.webp";
import tenueLanternes from "../assets/affiches/tenue_lanternes.webp";
import tenueLune from "../assets/affiches/tenue_lune.webp";

// Boutique : rien n'est en vente. Un étal montre l'esprit des tenues ; ni prix, ni bouton
// tant que l'API n'a pas de catalogue. Le solde est celui du compte (GET /v1/me/badges).

/** Les quatre tenues de l'étal ; x : leur milieu, y : leur haut, en px dans la page. */
const TENUES = [
  { nom: "Kimono de fête", image: tenueFete, x: 240, y: 190 },
  { nom: "Haori des lanternes", image: tenueLanternes, x: 422, y: 192 },
  { nom: "Haori d’hiver", image: tenueHiver, x: 604, y: 200 },
  { nom: "Yukata de lune", image: tenueLune, x: 784, y: 214 },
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
      <ul className="lec-etal" aria-label="Les tenues à venir">
        {TENUES.map((t, i) => (
          <li key={t.nom} style={{ left: t.x, top: t.y, "--lec-rang": i } as CSSProperties}>
            <i aria-hidden />
            <img src={t.image} alt="" decoding="async" draggable={false} />
            <span>{t.nom}</span>
          </li>
        ))}
      </ul>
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
        <dl className="lec-rayons">
          <div>
            <dt>Aura</dt>
            <dd>La couleur de ta méditation</dd>
          </div>
        </dl>
      </div>
    </div>
  );
}

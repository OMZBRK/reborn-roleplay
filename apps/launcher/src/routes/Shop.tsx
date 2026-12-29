import { Mascotte, Plan, RBCOIN, Voile } from "../components/affiches";
import { useSolde } from "../stores/badges-store";

// Boutique : le launcher ne vend que des RBCoins, tout le reste s'achète en jeu. L'achat
// n'est pas ouvert : ni lot, ni prix, ni bouton. Les lots de RBCoins, quand l'API en aura,
// prennent la place de « Ouvre bientôt », sous le solde.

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
      <Mascotte pose="boutique" lumiere="couchant" vedette />
      <div className="lec-comptoir af-pose">
        <p className="lec-solde">
          <img src={RBCOIN} alt="" draggable={false} />
          {solde === null ? (
            "Ton solde n’est pas encore arrivé."
          ) : (
            <>
              <strong>{NOMBRE.format(solde)}</strong> RBCoins
            </>
          )}
        </p>
        <h2>Ouvre bientôt</h2>
        <p>Tu achèteras tes RBCoins ici, et tout le reste en jeu, dans la Boutique.</p>
      </div>
    </div>
  );
}

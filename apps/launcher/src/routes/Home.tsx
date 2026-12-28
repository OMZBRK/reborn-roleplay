import { Mascotte, Plan, Scene, Voile } from "../components/affiches";
import { Geant } from "../components/home/Geant";
import { useNuit } from "../components/home/nuit";
import { Nouvelle } from "../components/home/Nouvelle";
import { PlayButton } from "../components/home/PlayButton";
import { useStatutServeur } from "../components/home/statut-serveur";
import { useGameRunning } from "../stores/game-store";

// L'accueil du joueur accepté : l'arène de Konoha, REBORN en géant entre le ciel et le
// village, un seul bouton et une seule nouvelle. Celui d'un candidat est à part (App.tsx).

export function Home() {
  const enPartie = useGameRunning();
  const { ferme } = useStatutServeur();
  const serveurFerme = ferme && !enPartie;
  // Le décor suit l'heure du PC ; quand le serveur est fermé, le village dort aussi.
  const nuit = useNuit() || serveurFerme;
  const decor = nuit ? "nuit" : "couchant";

  return (
    <Scene className="acc-page">
      <Plan key={`ciel-${decor}`} photo={nuit ? "fermeCiel" : "accueilCiel"} className="acc-plan" />
      <Geant />
      {/* Sans fondu : le géant se verrait à travers le village. */}
      <Plan photo={nuit ? "fermeDevant" : "accueilDevant"} />
      <Voile />
      <div className="acc-mascotte">
        <Mascotte pose={serveurFerme ? "oups" : "salut"} lumiere={nuit ? "nuit" : "soir"} vedette />
      </div>
      <p className="af-lieu">{nuit ? "Konoha, l’arène la nuit" : "Konoha, l’arène au couchant"}</p>
      <div className="acc-action af-pose">
        <PlayButton />
      </div>
      <Nouvelle />
    </Scene>
  );
}

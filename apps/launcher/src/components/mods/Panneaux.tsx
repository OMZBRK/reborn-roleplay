import type { ReactNode } from "react";
import { FolderOpen } from "lucide-react";
import type { OptionalMod } from "../../lib/launcher";
import { Bascule, Bouton, Mascotte, Plan, Voile } from "../affiches";

/** Onglet Shaders : comment ajouter les siens, Iris et le dossier à portée de main. */
export function TesShaders({
  iris,
  onIris,
  onDossier,
}: {
  /** Le mod qui les affiche ; absent si le serveur ne le propose pas ou n'a pas répondu. */
  iris?: OptionalMod;
  onIris: (active: boolean) => void;
  onDossier: () => void;
}) {
  return (
    <section className="out-affiche" aria-labelledby="out-shaders">
      <div className="out-affiche-photo">
        <Plan photo="accueilCiel" />
        <h2 id="out-shaders" className="af-grand">
          Shaders
        </h2>
        <Plan photo="accueilDevant" />
        <Mascotte pose="documentation" lumiere="couchant" />
      </div>
      <ol className="out-etapes">
        <Etape
          numero={1}
          bout={iris && <Bascule etiquette="Iris" active={iris.enabled} onChange={onIris} />}
        >
          <b>Active Iris{iris ? "." : ", dans les mods au choix."}</b>{" "}
          {iris && iris.enabled !== iris.installed ? quandIris(iris) : "C’est le mod qui les affiche, pour les gros\u00a0PC."}
        </Etape>
        <Etape
          numero={2}
          bout={
            <Bouton icone={FolderOpen} onClick={onDossier}>
              Ouvrir le dossier
            </Bouton>
          }
        >
          <b>Pose tes fichiers .zip</b> dans «{"\u00a0"}shaderpacks{"\u00a0"}».
        </Etape>
        <Etape numero={3}>
          <b>Choisis-les en jeu{"\u00a0"}:</b> Paramètres, Compte, Avancé, «{"\u00a0"}Réglages avancés de Minecraft{"\u00a0"}», puis les options
          graphiques.
        </Etape>
      </ol>
    </section>
  );
}

const quandIris = (iris: OptionalMod) =>
  iris.enabled ? "Il sera installé au prochain lancement." : "Il sera retiré au prochain lancement.";

function Etape({ numero, bout, children }: { numero: number; bout?: ReactNode; children: ReactNode }) {
  return (
    <li>
      <span className="out-etape-numero" aria-hidden>
        {numero}
      </span>
      <p>{children}</p>
      {bout}
    </li>
  );
}

/** Onglet Pack de textures : un seul, celui du serveur. La mascotte monte la garde. */
export function PackTextures() {
  return (
    <section className="out-affiche" aria-labelledby="out-textures">
      <div className="out-affiche-photo">
        <Plan photo="scenePersonnages" className="out-affiche-toits" />
        <Voile />
        <h2 id="out-textures" className="af-grand">
          Textures
        </h2>
        <Mascotte pose="veilleur" lumiere="couchant" />
      </div>
      <div className="out-affiche-texte">
        <div className="out-mod-tete">
          <h3>Pack de Reborn</h3>
          <span className="out-mod-etiquette">Obligatoire</span>
        </div>
        <p>Posé par le serveur. Tu n’as rien à installer, et aucun autre ne peut le remplacer.</p>
      </div>
    </section>
  );
}

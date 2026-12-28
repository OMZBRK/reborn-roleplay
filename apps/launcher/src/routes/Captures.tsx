import { useState } from "react";
import { useSearchParams } from "react-router";
import { Lock } from "lucide-react";
import { Bouton, Message, Onglets, PageTravail, PanneauOnglet, Recherche, type Onglet } from "../components/affiches";
import { useCandidat } from "../components/coque/compte";
import { Feed } from "./Feed";
import { Screenshots } from "./Screenshots";

type Vue = "miennes" | "communaute";

/**
 * Captures d'écran : les siennes, et celles que la communauté partage (l'ancien « feed »).
 * Réservé aux joueurs acceptés, comme avant. L'onglet est dans l'adresse
 * (`?tab=communaute`), pour qu'un lien ou un retour en arrière retombe dessus.
 * Chaque onglet pose ses boutons à droite du titre (`zoneBoutons`).
 */
export function Captures() {
  const candidat = useCandidat();
  const [params, setParams] = useSearchParams();
  const [zoneBoutons, setZoneBoutons] = useState<HTMLElement | null>(null);
  const [recherche, setRecherche] = useState("");
  // Rien à chercher tant qu'aucune capture n'est lue.
  const [remplie, setRemplie] = useState(false);
  const vue: Vue = params.get("tab") === "communaute" ? "communaute" : "miennes";

  const verrou = candidat ? { icone: Lock, precision: "réservé aux joueurs acceptés" } : undefined;
  const onglets: Onglet<Vue>[] = [
    { id: "miennes", label: "Mes captures", ...verrou },
    { id: "communaute", label: "Communauté", ...verrou },
  ];

  return (
    <PageTravail titre="Captures d’écran" pied="arene" droite={<div ref={setZoneBoutons} className="af-actions out-boutons" />}>
      <Onglets
        base="captures"
        etiquette="Captures d’écran"
        onglets={onglets}
        actif={vue}
        onChange={(v) => setParams(v === "communaute" ? { tab: v } : {}, { replace: true })}
        droite={
          vue === "miennes" &&
          !candidat &&
          remplie && <Recherche valeur={recherche} onChange={setRecherche} etiquette="Chercher une capture par son nom" />
        }
      />
      <PanneauOnglet base="captures" actif={vue}>
        {candidat ? (
          <Message
            titre="Réservé aux joueurs acceptés"
            actions={
              <Bouton variante="petit" to="/whitelist">
                Voir ma candidature
              </Bouton>
            }
          >
            Passe la whitelist pour partager tes captures et voir celles des autres.
          </Message>
        ) : vue === "miennes" ? (
          <Screenshots recherche={recherche} onRecherche={setRecherche} onRemplie={setRemplie} zoneBoutons={zoneBoutons} />
        ) : (
          <Feed zoneBoutons={zoneBoutons} />
        )}
      </PanneauOnglet>
    </PageTravail>
  );
}

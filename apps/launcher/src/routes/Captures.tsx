import { useSearchParams } from "react-router";
import { Lock } from "lucide-react";
import { Bouton, Message, Onglets, PanneauOnglet, type Onglet } from "../components/affiches";
import { useCandidat } from "../components/coque/compte";
import { Feed } from "./Feed";
import { Screenshots } from "./Screenshots";

type Vue = "miennes" | "communaute";

/**
 * Captures d'écran : les siennes, et celles que la communauté partage (l'ancien « feed »).
 * Réservé aux joueurs acceptés, comme avant. L'onglet est dans l'adresse
 * (`?tab=communaute`), pour qu'un lien ou un retour en arrière retombe dessus.
 */
export function Captures() {
  const candidat = useCandidat();
  const [params, setParams] = useSearchParams();
  const vue: Vue = params.get("tab") === "communaute" ? "communaute" : "miennes";

  const precision = candidat ? "réservé aux joueurs acceptés" : undefined;
  const onglets: Onglet<Vue>[] = [
    { id: "miennes", label: "Mes captures", icone: candidat ? Lock : undefined, precision },
    { id: "communaute", label: "Communauté", icone: candidat ? Lock : undefined, precision },
  ];

  return (
    <div className="flex h-full flex-col pt-[44px]">
      <h1 className="reborn-sr-only">Captures d'écran</h1>
      <Onglets
        base="captures"
        etiquette="Captures d'écran"
        onglets={onglets}
        actif={vue}
        onChange={(v) => setParams(v === "communaute" ? { tab: v } : {}, { replace: true })}
      />
      <PanneauOnglet base="captures" actif={vue} className="min-h-0 flex-1 overflow-hidden">
        {candidat ? (
          <Message
            className="px-9 pt-12"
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
          <Screenshots />
        ) : (
          <Feed />
        )}
      </PanneauOnglet>
    </div>
  );
}

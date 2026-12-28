import { useEffect, useRef } from "react";
import { useLocation } from "react-router";
import { Bell, Download, LifeBuoy, Sparkles } from "lucide-react";
import { useBadgesStore } from "../../stores/badges-store";
import { useUpdateStore } from "../../stores/update-store";
import { LignePanneau, Panneau } from "../affiches";
import { useCoque } from "./coque-store";

// La cloche de la barre de fenêtre : ce qui est vraiment nouveau, et rien d'autre
// (réponses aux tickets, patch notes non lus, mise à jour du launcher). Les compteurs
// viennent de /v1/me/badges ; ouvrir la page concernée les remet à zéro.

export function Cloche() {
  const tickets = useBadgesStore((s) => s.badges?.unreadTickets ?? 0);
  const notes = useBadgesStore((s) => s.badges?.unreadPatchnotes ?? 0);
  const majPrete = useUpdateStore((s) => s.available);
  const ouvrirMaj = useUpdateStore((s) => s.requestOpen);
  const { volet, basculer, fermer } = useCoque();
  const { pathname } = useLocation();
  const bouton = useRef<HTMLButtonElement>(null);
  const total = tickets + notes + (majPrete ? 1 : 0);
  const ouverte = volet === "cloche";

  // La cloche vit hors de la page : elle se ferme quand on change de page.
  useEffect(() => fermer("cloche"), [pathname, fermer]);

  return (
    <div className="af-cloche">
      <button
        ref={bouton}
        type="button"
        className="af-commande af-commande--cloche"
        aria-label={total > 0 ? `Nouveautés : ${total}` : "Nouveautés : rien de neuf"}
        title="Nouveautés"
        aria-expanded={ouverte}
        aria-controls="af-nouveautes"
        onClick={() => basculer("cloche")}
      >
        <Bell aria-hidden />
        {total > 0 && <b aria-hidden>{total > 99 ? "99+" : total}</b>}
      </button>
      <Panneau
        id="af-nouveautes"
        etiquette="Nouveautés"
        ouvert={ouverte}
        onFermer={() => fermer("cloche")}
        declencheur={bouton}
        className="af-nouveautes"
      >
        {majPrete && (
          <LignePanneau
            icone={Download}
            detail="Le launcher redémarre tout seul après."
            onClick={() => {
              fermer("cloche");
              ouvrirMaj();
            }}
          >
            Installer la mise à jour
          </LignePanneau>
        )}
        {tickets > 0 && (
          <LignePanneau icone={LifeBuoy} to="/tickets" onClick={() => fermer("cloche")}>
            {tickets > 1 ? `${tickets} réponses à tes tickets` : "Une réponse à ton ticket"}
          </LignePanneau>
        )}
        {notes > 0 && (
          <LignePanneau icone={Sparkles} to="/patchnotes" onClick={() => fermer("cloche")}>
            {notes > 1 ? `${notes} patch notes à lire` : "Un patch note à lire"}
          </LignePanneau>
        )}
        {total === 0 && <LignePanneau>Rien de neuf pour l'instant.</LignePanneau>}
      </Panneau>
    </div>
  );
}

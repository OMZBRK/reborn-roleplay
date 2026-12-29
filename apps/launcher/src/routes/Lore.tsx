import { useRef } from "react";
import { Navigate, useParams } from "react-router";
import { Globe } from "lucide-react";
import { Cartes, Fiche, Ouverture, Volets, useVues } from "../components/affiches";
import { TexteHtml } from "../components/Markdown";
import { emblemeClan, emblemeVillage } from "../components/personnages/identite";
import { Emblem } from "../components/whitelist/ui";
import { LORE_CATEGORIES } from "../lib/content-data";

// Lore, en trois vues : l'affiche (/lore), les huit dossiers (/lore?vue=dossiers) et un
// dossier (/lore/<dossier>), un long article à lire.

const CARTES = LORE_CATEGORIES.map((c) => {
  const embleme = emblemeVillage(c.name) ?? emblemeClan(c.name);
  const n = c.sections.length;
  return {
    id: c.id,
    nom: c.name,
    detail: n > 1 ? `${n} chapitres` : "1 chapitre",
    adresse: `/lore/${c.id}`,
    dessin: embleme ? <Emblem src={embleme} taille={140} /> : <Globe />,
  };
});

export function Lore() {
  const { slug } = useParams();
  const dossier = LORE_CATEGORIES.find((c) => c.id === slug);
  const { vue, versCartes, versOuverture, retour } = useVues({ base: "/lore", cartes: "dossiers", fiche: !!dossier });
  const dernier = useRef<string | null>(null);
  if (dossier) dernier.current = dossier.id;

  if (slug && !dossier) return <Navigate to="/lore?vue=dossiers" replace />;

  return (
    <Volets vue={vue} cle={dossier?.id ?? vue} pied="tour">
      {dossier ? (
        <Fiche
          repere={`Lore, dossier ${LORE_CATEGORIES.indexOf(dossier) + 1}`}
          titre={dossier.name}
          intro={<TexteHtml lecture html={`<p>${dossier.intro}</p>`} />}
          onRetour={retour}
        >
          <div className="af-fiche-corps">
            {dossier.sections.map((s) => (
              <section key={s.title}>
                {s.era && <p className="af-petit">{s.era}</p>}
                <h2 className="af-sous-titre">{s.title}</h2>
                <TexteHtml lecture html={s.body} />
              </section>
            ))}
          </div>
        </Fiche>
      ) : vue === "cartes" ? (
        <Cartes
          titre="Le monde Shinobi"
          cartes={CARTES}
          colonnes={4}
          monter={{ etiquette: "Revenir à l’affiche du lore", aller: versOuverture }}
          revenu={dernier.current}
        />
      ) : (
        <Ouverture
          titre="Lore"
          phrase="Le monde a une mémoire"
          pose="lore"
          photo="ouvertureLore"
          lumiere="nuit"
          className="af-ouverture--lore"
          suite={{ etiquette: "Voir les dossiers du lore", aller: versCartes }}
        />
      )}
    </Volets>
  );
}

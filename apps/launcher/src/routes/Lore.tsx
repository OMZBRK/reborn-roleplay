import { useEffect, useRef } from "react";
import { Navigate, useNavigate, useParams } from "react-router";
import { Bande, Lecture, ListeMots } from "../components/affiches";
import { TexteHtml } from "../components/Markdown";
import { LORE_CATEGORIES } from "../lib/content-data";
import { remonter } from "../lib/remonter";

// Lore : les dossiers à gauche (/lore/<dossier>), une longue page à lire à droite.

const DOSSIERS = LORE_CATEGORIES.map((c) => ({ id: c.id, label: c.name }));

export function Lore() {
  const { slug } = useParams();
  const naviguer = useNavigate();
  const page = useRef<HTMLDivElement>(null);
  const dossier = LORE_CATEGORIES.find((c) => c.id === (slug ?? LORE_CATEGORIES[0].id));

  // Un autre dossier se lit depuis le début, bande comprise.
  const ouvert = useRef(dossier?.id);
  useEffect(() => {
    if (ouvert.current === dossier?.id) return;
    ouvert.current = dossier?.id;
    remonter(page.current);
  }, [dossier?.id]);

  if (!dossier) return <Navigate to="/lore" replace />;

  return (
    <div ref={page}>
      <Bande titre="Lore" photo="lore" mascotte="lore" />
      <Lecture
        longue
        liste={
          <ListeMots
            grande
            etiquette="Dossiers du lore"
            mots={DOSSIERS}
            actif={dossier.id}
            onChoisir={(id) => void naviguer(`/lore/${id}`, { replace: true })}
          />
        }
      >
        <article key={dossier.id} className="lec-entre af-texte">
          <h2>{dossier.name}</h2>
          <TexteHtml lecture className="lec-chapeau" html={`<p>${dossier.intro}</p>`} />
          {dossier.sections.map((s) => (
            <section key={s.title} className="lec-section">
              {s.era && <small className="af-petit">{s.era}</small>}
              <h3>{s.title}</h3>
              <TexteHtml lecture html={s.body} />
            </section>
          ))}
        </article>
      </Lecture>
    </div>
  );
}

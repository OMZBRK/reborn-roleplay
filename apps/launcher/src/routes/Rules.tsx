import { useEffect, useMemo, useRef, useState } from "react";
import { Navigate, useNavigate, useParams } from "react-router";
import { Bande, Lecture, ListeMots, Message, Onglets, PanneauOnglet, PiedDecor, Recherche } from "../components/affiches";
import { TexteHtml } from "../components/Markdown";
import { RULES_CATEGORIES, type Section } from "../lib/content-data";
import { motCherche, surligner, surlignerTitre } from "../lib/surligner";

// Règlement : un onglet par thème (/rules/<thème>), la liste des règles à gauche, la
// règle à droite. Chercher regarde tous les thèmes à la fois et surligne les mots trouvés.

type Regle = { id: string; theme: string; section: Section };

const REGLES: readonly Regle[] = RULES_CATEGORIES.flatMap((c) =>
  c.sections.map((section, i) => ({ id: `${c.id}-${i}`, theme: c.id, section })),
);
const ONGLETS = RULES_CATEGORIES.map((c) => ({ id: c.id, label: c.name }));
const nomDe = (theme: string) => RULES_CATEGORIES.find((c) => c.id === theme)?.name;

export function Rules() {
  const { slug } = useParams();
  const naviguer = useNavigate();
  const theme = slug ?? RULES_CATEGORIES[0].id;
  // La règle ouverte dans chaque thème : on la retrouve en revenant dessus.
  const [ouvertes, setOuvertes] = useState<Record<string, string>>({});
  const [saisie, setSaisie] = useState("");
  const [choisie, setChoisie] = useState<string | null>(null);
  const champ = useRef<HTMLInputElement>(null);
  const texte = useRef<HTMLDivElement>(null);

  // Ctrl+F (Cmd+F) va au champ de recherche.
  useEffect(() => {
    const touche = (e: KeyboardEvent) => {
      if (!(e.ctrlKey || e.metaKey) || e.shiftKey || e.altKey || e.key.toLowerCase() !== "f") return;
      e.preventDefault();
      champ.current?.focus();
      champ.current?.select();
    };
    window.addEventListener("keydown", touche);
    return () => window.removeEventListener("keydown", touche);
  }, []);

  const mot = motCherche(saisie);
  const trouvees = useMemo(
    () =>
      mot
        ? REGLES.flatMap((r) => {
            const titre = surlignerTitre(r.section.title, mot);
            const corps = surligner(r.section.body, mot);
            return titre.compte + corps.compte ? [{ ...r, titre: titre.html, corps: corps.html }] : [];
          })
        : null,
    [mot],
  );

  const liste = trouvees ?? REGLES.filter((r) => r.theme === theme);
  const voulue = trouvees ? choisie : ouvertes[theme];
  const regle = liste.find((r) => r.id === voulue) ?? liste[0];
  const montree = trouvees?.find((r) => r.id === regle?.id);

  // Une autre règle se lit depuis son début.
  useEffect(() => {
    texte.current?.scrollTo(0, 0);
  }, [regle?.id]);

  if (!nomDe(theme)) return <Navigate to="/rules" replace />;

  return (
    <div className="lec-page">
      <PiedDecor decor="tour" />
      <Bande titre="Règlement" photo="reglement" mascotte="reglement" />
      <Onglets
        base="regles"
        etiquette="Thèmes du règlement"
        onglets={ONGLETS}
        actif={trouvees ? null : theme}
        onChange={(id) => {
          setSaisie("");
          void naviguer(`/rules/${id}`, { replace: true });
        }}
        droite={
          <Recherche
            ref={champ}
            raccourci
            valeur={saisie}
            onChange={(v) => {
              setSaisie(v);
              setChoisie(null);
            }}
            etiquette="Chercher dans tout le règlement"
          />
        }
      />
      <p className="reborn-sr-only" role="status">
        {trouvees && annonce(trouvees.length)}
      </p>
      <PanneauOnglet base="regles" actif={theme} className="lec-panneau">
        {regle ? (
          <Lecture
            className="lec-regles"
            liste={
              <>
                {trouvees && (
                  <p aria-hidden className="lec-compte">
                    {annonce(trouvees.length)}
                  </p>
                )}
                <ListeMots
                  etiquette={trouvees ? "Règles trouvées" : `Règles : ${nomDe(theme)}`}
                  mots={liste.map((r) => ({
                    id: r.id,
                    label: r.section.title,
                    detail: trouvees ? nomDe(r.theme) : undefined,
                  }))}
                  actif={regle.id}
                  onChoisir={(id) => (trouvees ? setChoisie(id) : setOuvertes((o) => ({ ...o, [theme]: id })))}
                />
              </>
            }
          >
            <div ref={texte} className="lec-regle af-defile" tabIndex={0} role="region" aria-label={regle.section.title}>
              {/* key : le texte entre à chaque changement de règle, pas à chaque lettre cherchée. */}
              <article key={regle.id} className="lec-entre af-texte">
                {montree ? (
                  <h2 dangerouslySetInnerHTML={{ __html: montree.titre }} />
                ) : (
                  <h2>{regle.section.title}</h2>
                )}
                <TexteHtml lecture html={montree?.corps ?? regle.section.body} />
              </article>
            </div>
          </Lecture>
        ) : (
          <Message className="lec-vide" pose={null} titre="Aucune règle ne contient ce mot.">
            Essaie plus court, ou demande au staff.
          </Message>
        )}
      </PanneauOnglet>
    </div>
  );
}

const annonce = (n: number) =>
  n === 0 ? "Aucune règle trouvée" : n === 1 ? "1 règle trouvée" : `${n} règles trouvées`;

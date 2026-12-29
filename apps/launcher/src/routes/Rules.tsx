import { useDeferredValue, useEffect, useMemo, useRef, useState } from "react";
import { Navigate, useParams } from "react-router";
import { BookA, Drama, Flag, Handshake, MessagesSquare, Skull, type LucideIcon } from "lucide-react";
import { Accordeon, Cartes, Fiche, Message, Ouverture, Recherche, Volets, estCtrlF, useVues, type Pli } from "../components/affiches";
import { TexteHtml } from "../components/Markdown";
import { RULES_CATEGORIES } from "../lib/content-data";
import { motCherche, surligner, surlignerTitre } from "../lib/surligner";

// Règlement, en trois vues : l'affiche (/rules), les six thèmes (/rules?vue=themes) et un
// thème (/rules/<thème>), dont les règles s'ouvrent une à une. Chercher regarde tous les
// thèmes à la fois et surligne les mots trouvés.

const DESSINS: Record<string, LucideIcon> = {
  roleplay: Drama,
  hrp: MessagesSquare,
  lexique: BookA,
  rpk: Skull,
  diplo: Handshake,
  clans: Flag,
};

const CARTES = RULES_CATEGORIES.map((c) => {
  const Dessin = DESSINS[c.id] ?? BookA;
  return { id: c.id, nom: c.name, detail: `${c.sections.length} règles`, adresse: `/rules/${c.id}`, dessin: <Dessin /> };
});

const TOUT = "Tous les règlements";

/** Les règles qui contiennent le mot, tous thèmes confondus ; null sans recherche. */
function trouver(mot: string): Pli[] | null {
  if (!mot) return null;
  return RULES_CATEGORIES.flatMap((theme) =>
    theme.sections.flatMap((regle, i) => {
      const titre = surlignerTitre(regle.title, mot);
      const corps = surligner(regle.body, mot);
      if (!titre.compte && !corps.compte) return [];
      return [
        {
          id: `${theme.id}-${i}`,
          titre: <span dangerouslySetInnerHTML={{ __html: titre.html }} />,
          detail: theme.name,
          corps: <TexteHtml lecture html={corps.html} />,
        },
      ];
    }),
  );
}

const annonce = (n: number) =>
  n === 0 ? "Aucune règle trouvée" : n === 1 ? "1 règle trouvée" : `${n} règles trouvées`;

export function Rules() {
  const { slug } = useParams();
  const theme = RULES_CATEGORIES.find((c) => c.id === slug);
  const { vue, versCartes, versOuverture, retour } = useVues({ base: "/rules", cartes: "themes", fiche: !!theme });
  const [saisie, setSaisie] = useState("");
  const champ = useRef<HTMLInputElement>(null);
  /** Ctrl+F depuis l'affiche : les cartes arrivent, le champ prend le focus. */
  const chercher = useRef(false);
  const dernier = useRef<string | null>(null);
  if (theme) dernier.current = theme.id;

  // La lettre tapée s'affiche tout de suite, la liste suit : sur un petit PC, chercher et
  // redessiner toutes les règles trouvées bloquait la frappe. Champ vidé : tout de suite aussi,
  // sinon les résultats se verraient encore en ouvrant un thème.
  const differee = useDeferredValue(saisie);
  const mot = motCherche(saisie && differee);
  const trouvees = useMemo(() => trouver(mot), [mot]);
  // Gardé tel quel d'une lettre à l'autre : React ne reparcourt pas les règles pour afficher la frappe.
  const resultats = useMemo(
    () =>
      trouvees && (
        <>
          {trouvees.length ? (
            <>
              <p aria-hidden className="af-trouve">
                {annonce(trouvees.length)}
              </p>
              <Accordeon toutOuvert lignes={trouvees} />
            </>
          ) : (
            <Message pose={null} titre="Aucune règle ne contient ce mot.">
              Essaie plus court, ou demande au staff.
            </Message>
          )}
        </>
      ),
    [trouvees],
  );

  // Une recherche ne suit pas d'une vue à l'autre.
  useEffect(() => {
    setSaisie("");
    if (vue !== "cartes") chercher.current = false;
  }, [vue, slug]);

  useEffect(() => {
    const touche = (e: KeyboardEvent) => {
      if (!estCtrlF(e)) return;
      e.preventDefault();
      if (vue === "ouverture") {
        chercher.current = true;
        versCartes();
        return;
      }
      champ.current?.focus();
      champ.current?.select();
    };
    window.addEventListener("keydown", touche);
    return () => window.removeEventListener("keydown", touche);
  });

  if (slug && !theme) return <Navigate to="/rules?vue=themes" replace />;

  const recherche = (
    <Recherche
      ref={champ}
      raccourci
      autoFocus={vue === "cartes" && chercher.current}
      valeur={saisie}
      onChange={setSaisie}
      etiquette="Chercher dans tout le règlement"
    />
  );

  return (
    <>
      <p className="reborn-sr-only" role="status">
        {trouvees && annonce(trouvees.length)}
      </p>
      <Volets vue={vue} cle={theme?.id ?? vue} pied="tour">
        {theme ? (
          <Fiche
            repere={trouvees ? "Règlement, recherche" : `Règlement, thème ${RULES_CATEGORIES.indexOf(theme) + 1}`}
            titre={trouvees ? TOUT : theme.name}
            intro={trouvees ? undefined : theme.intro}
            onRetour={retour}
            droite={recherche}
          >
            <div className="af-fiche-corps">
              {resultats}
              {/* Cachées pendant une recherche, pas retirées : les règles ouvertes le restent. */}
              <div hidden={!!trouvees}>
                <Accordeon
                  lignes={theme.sections.map((s, i) => ({
                    id: `${theme.id}-${i}`,
                    titre: s.title,
                    corps: <TexteHtml lecture html={s.body} />,
                  }))}
                />
              </div>
            </div>
          </Fiche>
        ) : vue === "cartes" ? (
          <Cartes
            titre={TOUT}
            cartes={CARTES}
            colonnes={3}
            monter={{ etiquette: "Revenir à l’affiche du règlement", aller: versOuverture }}
            revenu={chercher.current ? null : dernier.current}
            droite={recherche}
          >
            {resultats}
          </Cartes>
        ) : (
          <Ouverture
            titre="Règlement"
            phrase="Chaque action a des conséquences"
            repere="Lecture obligatoire"
            pose="reglement"
            photo="ouvertureReglement"
            className="af-ouverture--reglement"
            suite={{ etiquette: "Voir tous les règlements", aller: versCartes }}
          />
        )}
      </Volets>
    </>
  );
}

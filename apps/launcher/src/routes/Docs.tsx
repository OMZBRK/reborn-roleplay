import { useRef, type ReactNode } from "react";
import { Navigate, useSearchParams } from "react-router";
import { Footprints, Scroll, ScrollText, Swords, Ticket, Wrench, type LucideIcon } from "lucide-react";
import { Bouton, Cartes, Fiche, Ouverture, Texte, Volets, useVues } from "../components/affiches";
import { useCandidat } from "../components/coque/compte";

// Documentation, en trois vues : l'affiche (/docs), les guides (/docs?vue=guides) et un guide
// (/docs?guide=<id>). Quatre guides courts, livrés avec le launcher. Chaque touche et chaque chiffre vient des
// fiches du dépôt : docs/gameplay/COMBAT_ARMES.md §2-§5, APPRENTISSAGE.md §1-§4,
// EMPLACEMENTS_TECHNIQUES.md §2-§3, CANDIDATURE_ET_DOUANE.md §1, et du mod
// (keybind/HudKeybinds). Une règle qui change là-bas se change ici.

type Guide = {
  id: string;
  titre: string;
  /** La petite ligne de la carte. */
  resume: string;
  Dessin: LucideIcon;
  Contenu: () => ReactNode;
};

/** Une touche du clavier ou un bouton de la souris. */
const Touche = ({ children }: { children: ReactNode }) => <kbd className="af-touche">{children}</kbd>;

/** Tableau de touches : le geste à gauche, la touche à droite. */
function Touches({ lignes }: { lignes: readonly [geste: string, touche: ReactNode][] }) {
  return (
    <dl className="lec-touches">
      {lignes.map(([geste, touche]) => (
        <div key={geste}>
          <dt>{geste}</dt>
          <dd>{touche}</dd>
        </div>
      ))}
    </dl>
  );
}

function PremiersPas() {
  const candidat = useCandidat();
  return (
    <>
      <p>Le launcher installe tout&nbsp;: Java, Minecraft et les mods de Reborn.</p>
      <ol>
        <li>Écris ta candidature dans Whitelist.</li>
        <li>Quand l’écrit est accepté, réserve ta séance de douane.</li>
        <li>Passe la douane&nbsp;: un oral à la voix, en jeu.</li>
        <li>Crée ton personnage&nbsp;: village, clan, apparence et nom.</li>
      </ol>
      <div className="af-actions">
        {candidat && <Bouton to="/whitelist">Ouvrir ma candidature</Bouton>}
        <Bouton to="/rules?vue=themes" variante={candidat ? "lien" : "second"}>
          Lire le règlement
        </Bouton>
      </div>
    </>
  );
}

function SeBattre() {
  return (
    <>
      <p>
        Sors ton style de combat avec <Touche>L</Touche>, puis lance tes techniques avec les{" "}
        <span className="whitespace-nowrap">
          touches <Touche>1</Touche> à <Touche>8</Touche>.
        </span>
      </p>
      <Touches
        lignes={[
          ["Choisir ton style", <><Touche>L</Touche> maintenue</>],
          ["Enchaîner les coups", "Clic gauche"],
          ["Coup lourd", <Touche>R</Touche>],
          ["Garde", <><Touche>C</Touche> ou clic droit</>],
          ["Esquive", <><Touche>G</Touche> et une direction</>],
          ["Recharger ton chakra", <><Touche>V</Touche> maintenue</>],
          ["Course de chakra", <Touche>X</Touche>],
          ["Concentration", <Touche>Y</Touche>],
        ]}
      />
      <ul>
        <li>Lève ta garde juste avant l’impact&nbsp;: le coup est paré, tu peux riposter.</li>
        <li>Une technique ne se pare pas&nbsp;: esquive-la.</li>
        <li>En jeu, change ces touches dans Paramètres, Commandes.</li>
      </ul>
    </>
  );
}

function Apprendre() {
  return (
    <>
      <p>
        Une technique de Katon, de Suiton ou d’une autre nature s’apprend avec un parchemin, trouvé pendant un événement RP ou
        dans une bibliothèque. Il te faut l’affinité de cette nature.
      </p>
      <ol>
        <li>Prends le parchemin en main, fais un clic droit, puis «&nbsp;S’entraîner&nbsp;».</li>
        <li>Réussis l’épreuve, seul ou près d’un maître&nbsp;: avec lui, la séance compte double.</li>
        <li>Reviens 20 heures plus tard pour la séance suivante.</li>
        <li>
          Technique apprise&nbsp;: pose-la sur une touche dans ta fiche, touche <Touche>K</Touche>, onglet Techniques.
        </li>
      </ol>
      <h2 className="af-sous-titre">Séances à réussir</h2>
      <dl className="lec-rangs">
        {(
          [
            ["D", 1],
            ["C", 3],
            ["B", 6],
            ["A", 12],
            ["S", 20],
          ] as const
        ).map(([rang, n]) => (
          <div key={rang}>
            <dt>Rang {rang}</dt>
            <dd>{n}</dd>
          </div>
        ))}
      </dl>
      <p>Au rang S, le staff valide la technique à la fin.</p>
      <h2 className="af-sous-titre">Techniques de ton style</h2>
      <p>
        Elles s’ouvrent dans l’arbre de compétences, touche <Touche>F9</Touche>.
      </p>
    </>
  );
}

function Reparer() {
  return (
    <>
      <p>Si le jeu ne démarre plus, le launcher peut retélécharger les fichiers abîmés.</p>
      <ol>
        <li>Dans Paramètres, onglet Jeu, choisis «&nbsp;Réparer les fichiers du jeu&nbsp;».</li>
        <li>Relance le jeu&nbsp;: la première fois, la vérification prend un peu plus de temps.</li>
        <li>S’il se ferme encore, ouvre le Journal du jeu et copie-le.</li>
        <li>Colle-le dans un ticket&nbsp;: le staff te répond.</li>
      </ol>
      <div className="af-actions">
        <Bouton to="/settings?tab=game" icone={Wrench}>
          Réparer le jeu
        </Bouton>
        <Bouton to="/journal" icone={ScrollText}>
          Journal du jeu
        </Bouton>
        <Bouton to="/tickets" icone={Ticket}>
          Ouvrir un ticket
        </Bouton>
      </div>
    </>
  );
}

const GUIDES: readonly Guide[] = [
  { id: "debuter", titre: "Premiers pas", resume: "De la candidature au personnage", Dessin: Footprints, Contenu: PremiersPas },
  { id: "combat", titre: "Se battre", resume: "Les touches et les bons réflexes", Dessin: Swords, Contenu: SeBattre },
  { id: "apprendre", titre: "Apprendre une technique", resume: "Parchemins, épreuves et rangs", Dessin: Scroll, Contenu: Apprendre },
  { id: "reparer", titre: "Réparer le jeu", resume: "Si le jeu ne démarre plus", Dessin: Wrench, Contenu: Reparer },
];

const CARTES = GUIDES.map(({ id, titre, resume, Dessin }) => ({
  id,
  nom: titre,
  detail: resume,
  adresse: `/docs?guide=${id}`,
  dessin: <Dessin />,
}));

export function Docs() {
  const [params] = useSearchParams();
  const demande = params.get("guide");
  const guide = GUIDES.find((g) => g.id === demande);
  const { vue, versCartes, versOuverture, retour } = useVues({ base: "/docs", cartes: "guides", fiche: !!guide });
  const dernier = useRef<string | null>(null);
  if (guide) dernier.current = guide.id;

  if (demande && !guide) return <Navigate to="/docs?vue=guides" replace />;

  return (
    <Volets vue={vue} cle={guide?.id ?? vue} pied="arene">
      {guide ? (
        <Fiche repere={`Documentation, guide ${GUIDES.indexOf(guide) + 1}`} titre={guide.titre} onRetour={retour}>
          <Texte className="af-fiche-corps lec-texte lec-guide">
            <guide.Contenu />
          </Texte>
        </Fiche>
      ) : vue === "cartes" ? (
        <Cartes
          titre="Tous les guides"
          cartes={CARTES}
          colonnes={2}
          monter={{ etiquette: "Revenir à l’affiche de la documentation", aller: versOuverture }}
          revenu={dernier.current}
        />
      ) : (
        <Ouverture
          titre="Documentation"
          phrase="Tout ninja commence par apprendre"
          pose="documentation"
          photo="ouvertureDocumentation"
          className="af-ouverture--documentation"
          suite={{ etiquette: "Voir tous les guides", aller: versCartes }}
        />
      )}
    </Volets>
  );
}

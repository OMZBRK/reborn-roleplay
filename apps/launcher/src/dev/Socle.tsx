import { useState, type CSSProperties } from "react";
import { useSearchParams } from "react-router";
import { Folder } from "lucide-react";
import {
  Avis,
  Bande,
  Bascule,
  Bouton,
  Champ,
  Choix,
  Curseur,
  Etat,
  EtatPrincipal,
  Lecture,
  ListeMots,
  Mascotte,
  Message,
  Modale,
  Onglets,
  PageTravail,
  PanneauOnglet,
  Plan,
  Rang,
  Recherche,
  Scene,
  Texte,
  Voile,
  ZoneTexte,
} from "../components/affiches";

// Toutes les pièces du style « Affiches » au même endroit, dans la vraie coque.
// Développement seulement (App.tsx, import.meta.env.DEV) :
//   http://localhost:1420/socle?demo=accueil              page à lire
//   http://localhost:1420/socle?demo=accueil&vue=travail  page de travail
//   http://localhost:1420/socle?demo=accueil&vue=scene    affiche plein cadre
// Les textes sont des exemples, pas des contenus du launcher.
export function Socle() {
  const [params] = useSearchParams();
  const vue = params.get("vue");
  return vue === "travail" ? <Travail /> : vue === "scene" ? <Affiche /> : <PageALire />;
}

const CHAPITRES = ["Le respect", "La voix", "Les scènes", "Les combats", "Les sanctions"].map((label, i) => ({
  id: `c${i}`,
  label,
}));

function PageALire() {
  const [chapitre, setChapitre] = useState("c0");
  const [cherche, setCherche] = useState("");
  return (
    <>
      <Bande titre="Règlement" photo="reglement" mascotte="reglement" />
      <Lecture
        longue
        liste={
          <>
            <Recherche etiquette="Rechercher dans l'exemple" valeur={cherche} onChange={setCherche} raccourci />
            <ListeMots grande etiquette="Chapitres" mots={CHAPITRES} actif={chapitre} onChoisir={setChapitre} />
          </>
        }
      >
        <Texte>
          {CHAPITRES.map((c) => (
            <section key={c.id}>
              <h2>{c.label}</h2>
              <p>
                Un paragraphe d'exemple, avec un mot <mark>trouvé</mark> et un passage <strong>important</strong>, assez long
                pour prendre plusieurs lignes dans la colonne de lecture du launcher.
              </p>
              <ul>
                <li>Une règle courte.</li>
                <li>Une règle un peu plus longue, qui passe à la ligne pour montrer l'alignement du tiret rouge.</li>
              </ul>
            </section>
          ))}
        </Texte>
      </Lecture>
    </>
  );
}

function Travail() {
  const [onglet, setOnglet] = useState<"reglages" | "champs" | "messages">("reglages");
  const [oui, setOui] = useState(true);
  const [ram, setRam] = useState(6);
  const [choix, setChoix] = useState("b");
  const [nom, setNom] = useState("");
  const [texte, setTexte] = useState("");
  const [cherche, setCherche] = useState("");
  const [fenetre, setFenetre] = useState(false);
  return (
    <PageTravail
      titre="Page de travail"
      pied="arene"
      droite={<Recherche etiquette="Rechercher un réglage" valeur={cherche} onChange={setCherche} />}
    >
      <Onglets
        base="socle"
        etiquette="Pièces"
        actif={onglet}
        onChange={setOnglet}
        onglets={[
          { id: "reglages", label: "Réglages" },
          { id: "champs", label: "Champs", compte: 3 },
          { id: "messages", label: "Messages" },
        ]}
      />
      <PanneauOnglet base="socle" actif={onglet} className="pt-6">
        {onglet === "reglages" && (
          <>
            <Rang nom="Une bascule" explication="Une phrase au plus pour l'expliquer.">
              <Bascule active={oui} onChange={setOui} />
            </Rang>
            <Rang nom="Un curseur" suite={<Etat ton="fait">Enregistré.</Etat>}>
              <Curseur valeur={ram} min={2} max={16} onChange={setRam} affiche={(v) => `${v} Go`} />
            </Rang>
            <Rang nom="Un choix">
              <Choix
                valeur={choix}
                onChange={setChoix}
                options={[
                  { valeur: "a", label: "Premier" },
                  { valeur: "b", label: "Deuxième" },
                ]}
              />
            </Rang>
            <Rang nom="Des boutons">
              <Bouton icone={Folder}>Ouvrir le dossier</Bouton>
              <Bouton occupe>Vérification</Bouton>
              <Bouton disabled>Éteint</Bouton>
            </Rang>
            <div className="af-actions mt-8">
              <Bouton variante="principal">Jouer</Bouton>
              <EtatPrincipal>En jeu</EtatPrincipal>
              <Bouton variante="petit" onClick={() => setFenetre(true)}>
                Ouvrir une fenêtre
              </Bouton>
              <Bouton variante="lien">Un lien</Bouton>
            </div>
          </>
        )}
        {onglet === "champs" && (
          <div className="grid max-w-[640px] gap-6">
            <Champ label="Nom" droite="facultatif" aide="Tel qu'on le dira dans le village." valeur={nom} onChange={setNom} />
            <Champ label="Âge" erreur="Il faut un nombre." valeur="douze" onChange={() => {}} />
            <ZoneTexte label="Histoire" droite={`${texte.length} / 1 200`} valeur={texte} onChange={setTexte} />
          </div>
        )}
        {onglet === "messages" && (
          <>
            <Message titre="Rien ici pour l'instant" actions={<Bouton>Faire quelque chose</Bouton>}>
              Une phrase pour dire quoi faire.
            </Message>
            <Message erreur titre="Ça n'a pas marché" actions={<Bouton variante="petit">Réessayer</Bouton>}>
              La vraie cause de l'erreur.
            </Message>
            <Etat ton="attente">Chargement…</Etat>
            <Etat ton="erreur">Une erreur sur une ligne.</Etat>
            <Avis>Réglage enregistré</Avis>
          </>
        )}
      </PanneauOnglet>
      <Modale
        ouverte={fenetre}
        onFermer={() => setFenetre(false)}
        titre="Une fenêtre"
        actions={
          <>
            <Bouton onClick={() => setFenetre(false)}>Annuler</Bouton>
            <Bouton variante="petit" onClick={() => setFenetre(false)}>
              Continuer
            </Bouton>
          </>
        }
      >
        Une question en une phrase ?
      </Modale>
    </PageTravail>
  );
}

function Affiche() {
  return (
    <Scene>
      <Plan photo="accueilCiel" />
      <Plan photo="accueilDevant" />
      <Voile />
      <div style={{ position: "absolute", right: 60, bottom: 20, "--mascotte-taille": "380px" } as CSSProperties}>
        <Mascotte pose="salut" lumiere="soir" vedette />
      </div>
    </Scene>
  );
}

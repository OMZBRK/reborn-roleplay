import pkg from "../../../package.json";
import { Bouton, Rang } from "../../components/affiches";

const CREDITS = [
  { nom: "OMZ", role: "Fondateur et technique" },
  { nom: "Hikami", role: "Design et interface" },
  { nom: "Kazama", role: "Systèmes de jeu" },
  { nom: "Yumi", role: "Lore et écriture" },
];

export function AboutTab() {
  return (
    <>
      <Rang nom="Launcher" explication="Version stable.">
        <small className="out-valeur">{pkg.version}</small>
      </Rang>
      <Rang nom="Mises à jour" explication="Cherchées toutes les 30 minutes, installées au redémarrage.">
        <small>Automatiques</small>
      </Rang>
      <Rang nom="Besoin d’aide" explication="Après un crash, joins le journal du jeu à ton ticket.">
        <Bouton to="/tickets">Ouvrir un ticket</Bouton>
      </Rang>
      <Rang nom="Documentation" explication="Les guides pour bien commencer.">
        <Bouton to="/docs?vue=guides">Lire</Bouton>
      </Rang>
      <section className="out-groupe" aria-labelledby="out-credits">
        <header>
          <h2 id="out-credits">L’équipe</h2>
        </header>
        {CREDITS.map((c) => (
          <Rang key={c.nom} nom={c.nom} explication={c.role} />
        ))}
      </section>
    </>
  );
}

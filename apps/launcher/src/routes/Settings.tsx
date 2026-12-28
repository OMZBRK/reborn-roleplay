import { useEffect, useState } from "react";
import { useSearchParams } from "react-router";
import { Onglets, PageTravail, PanneauOnglet } from "../components/affiches";
import { ProfileTab } from "./settings/ProfileTab";
import { AccountTab } from "./settings/AccountTab";
import { ConnectionsTab } from "./settings/ConnectionsTab";
import { GameTab } from "./settings/GameTab";
import { AppearanceTab } from "./settings/AppearanceTab";
import { AboutTab } from "./settings/AboutTab";

// Paramètres : une ligne par réglage (<Rang>), rangées par onglets. Chaque
// onglet vit dans routes/settings/<Onglet>.tsx. Lien direct vers un onglet :
// /settings?tab=game (accueil, documentation).
//
// Le nom « Jeu » et les boutons « Réparer les fichiers du jeu » et
// « Réinstaller tout » sont cités par les messages du Rust (diagnostics.rs,
// game.rs) et par lib/errors.ts : les changer ici oblige à les changer là-bas.
//
// Un réglage n'apparaît que s'il change quelque chose. Pas encore là : les notifications
// (le serveur n'en envoie pas ; choix gardés dans settings-store) et, dans l'onglet Jeu,
// la connexion automatique (jvm.rs ouvre toujours le menu du jeu) et la langue (tout est en
// français), toutes deux gardées dans lib/prefs.ts.

const ONGLETS = [
  { id: "game", label: "Jeu", Panneau: GameTab },
  { id: "profile", label: "Profil", Panneau: ProfileTab },
  { id: "account", label: "Compte", Panneau: AccountTab },
  { id: "connections", label: "Connexions", Panneau: ConnectionsTab },
  { id: "appearance", label: "Apparence", Panneau: AppearanceTab },
  { id: "about", label: "À propos", Panneau: AboutTab },
] as const;
type IdOnglet = (typeof ONGLETS)[number]["id"];

const estOnglet = (v: string | null): v is IdOnglet => ONGLETS.some((o) => o.id === v);

export function Settings() {
  const [params] = useSearchParams();
  const demande = params.get("tab");
  const [actif, setActif] = useState<IdOnglet>(estOnglet(demande) ? demande : "game");

  // Lien interne vers /settings?tab=… alors que la page est déjà ouverte.
  useEffect(() => {
    if (estOnglet(demande)) setActif(demande);
  }, [demande]);

  const { Panneau } = ONGLETS.find((o) => o.id === actif) ?? ONGLETS[0];

  return (
    <PageTravail titre="Paramètres" pied="tour">
      <Onglets base="param" etiquette="Paramètres" onglets={ONGLETS} actif={actif} onChange={setActif} />
      <PanneauOnglet key={actif} base="param" actif={actif} className="out-param">
        <Panneau />
      </PanneauOnglet>
    </PageTravail>
  );
}

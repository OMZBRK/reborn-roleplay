import { useEffect, useState } from "react";
import { useSearchParams } from "react-router";
import { Onglets, PageTravail, PanneauOnglet } from "../components/affiches";
import { ProfileTab } from "./settings/ProfileTab";
import { AccountTab } from "./settings/AccountTab";
import { ConnectionsTab } from "./settings/ConnectionsTab";
import { GameTab } from "./settings/GameTab";
import { AppearanceTab } from "./settings/AppearanceTab";
import { NotificationsTab } from "./settings/NotificationsTab";
import { AboutTab } from "./settings/AboutTab";

// Paramètres : une ligne par réglage (<Rang>), rangées par onglets. Chaque
// onglet vit dans routes/settings/<Onglet>.tsx. Lien direct vers un onglet :
// /settings?tab=game (accueil, documentation).
//
// Le nom « Jeu » et les boutons « Réparer les fichiers du jeu » et
// « Réinstaller tout » sont cités par les messages du Rust (diagnostics.rs,
// game.rs) et par lib/errors.ts : les changer ici oblige à les changer là-bas.

const ONGLETS = [
  { id: "game", label: "Jeu", Panneau: GameTab },
  { id: "profile", label: "Profil", Panneau: ProfileTab },
  { id: "account", label: "Compte", Panneau: AccountTab },
  { id: "connections", label: "Connexions", Panneau: ConnectionsTab },
  { id: "appearance", label: "Apparence", Panneau: AppearanceTab },
  { id: "notif", label: "Notifications", Panneau: NotificationsTab },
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

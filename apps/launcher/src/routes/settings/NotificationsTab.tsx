import { Bascule, Choix, Etat, Rang } from "../../components/affiches";
import { ORDI } from "../../lib/plateforme";
import { useSettingsStore, type NotifChannel } from "../../stores/settings-store";

// Préférences gardées sur l'ordinateur (settings-store) : l'API n'a pas encore
// d'envoi à leur faire suivre, et la page le dit.

const CANAUX: { valeur: NotifChannel; label: string }[] = [
  { valeur: "push", label: "Notification" },
  { valeur: "email", label: "E-mail" },
  { valeur: "both", label: "Les deux" },
];

export function NotificationsTab() {
  const notif = useSettingsStore((s) => s.notif);
  const setNotif = useSettingsStore((s) => s.setNotif);

  return (
    <>
      <Rang nom="Candidature" explication="Les étapes et la réponse du staff.">
        <Choix
          etiquette="Canal des notifications de candidature"
          valeur={notif.whitelistChannel}
          options={CANAUX}
          disabled={!notif.whitelistEnabled}
          onChange={(v) => setNotif("whitelistChannel", v)}
        />
        <Bascule active={notif.whitelistEnabled} onChange={(v) => setNotif("whitelistEnabled", v)} />
      </Rang>
      <Rang nom="Tickets" explication="Les réponses à tes tickets.">
        <Bascule active={notif.ticketsEnabled} onChange={(v) => setNotif("ticketsEnabled", v)} />
      </Rang>
      <Rang nom="Patch Notes" explication="Un résumé à chaque nouvelle version.">
        <Bascule active={notif.patchEnabled} onChange={(v) => setNotif("patchEnabled", v)} />
      </Rang>
      <Rang nom="Événements RP" explication="Tournois, arcs et annonces en jeu.">
        <Bascule active={notif.eventsEnabled} onChange={(v) => setNotif("eventsEnabled", v)} />
      </Rang>
      <Etat className="out-note">
        Tes choix sont gardés sur ce {ORDI}, mais le serveur n’envoie pas encore ces notifications.
      </Etat>
    </>
  );
}

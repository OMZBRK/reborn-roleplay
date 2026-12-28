// Réservation d'une séance de douane (§3.3, Q5, Q12).
//
// Séances avec capacité ouvertes par le staff ; le candidat réserve une
// place, l'API lui attribue une heure de convocation (vagues de 30 min pour
// une séance longue). Règle unique : l'entrée est permise de H − 15 min à
// H + 30 min (réglages lus dans l'API). Rappel 1 h avant, dans le fil. Pas
// de limite de séances manquées pour la beta (Q12).

import { useMemo, useState } from "react";
import { annulerReservation, reserverSeance, type EtatDouane, type SeanceDouane } from "../../lib/candidature";
import { formatIpcError } from "../../lib/errors";
import { Bouton, Etat, Message, Modale } from "../affiches";
import { SyncIndicator, type ChatSync } from "../chat/ChatThread";
import { openDiscordInvite } from "../home/discord";
import { Convocation } from "./blocs";
import { cleJour, compteARebours, dateDe, heure, jourLong, jourSemaine, majuscule, MIN_MS } from "./format";
import { useMaintenant } from "./horloge";
import { tabRadio, toucheRadio } from "./ui";

/** Onglet Douane avant l'écrit accepté : il dit quand il s'ouvre. */
export function DouaneFermee() {
  return (
    <Message titre="Ton écrit d’abord" pose="veilleur">
      Une fois qu’il est accepté, tu choisis ici ta séance de douane : l’oral d’entrée, à la voix et en jeu.
    </Message>
  );
}

const pluriel = (n: number, mot: string) => `${n} ${mot}${n > 1 ? "s" : ""}`;

function LigneSeance({
  seance,
  choisie,
  bloqueeAvant,
  actuelle,
  onChoisir,
}: {
  seance: SeanceDouane;
  choisie: boolean;
  /** Séance trop tôt (douane à revoir : nouvelle séance dès le lendemain). */
  bloqueeAvant: Date | null;
  /** Séance de la place déjà réservée. */
  actuelle: boolean;
  onChoisir: () => void;
}) {
  const libres = seance.placesRestantes;
  const complet = seance.complet || libres <= 0;
  const indisponible = complet || bloqueeAvant !== null || actuelle;
  return (
    <li data-choisie={choisie || undefined} data-indisponible={indisponible || undefined}>
      <strong>
        {heure(new Date(seance.startAt))} à {heure(new Date(seance.endAt))}
      </strong>
      <span>
        {complet ? "Complet" : `${pluriel(libres, "place")} sur ${seance.placesTotal}`}, {pluriel(seance.nbExaminateurs, "examinateur")}
        {seance.vagues.length > 0 && (
          <small>
            Convocation{seance.vagues.length > 1 ? "s" : ""} à {seance.vagues.map((v) => heure(new Date(v))).join(", ")}
          </small>
        )}
      </span>
      <Bouton disabled={indisponible} onClick={onChoisir} aria-pressed={choisie}>
        {actuelle ? "Ta séance" : choisie ? "Choisie" : complet ? "Complet" : bloqueeAvant ? `Dès ${jourLong(bloqueeAvant)}` : "Choisir"}
      </Bouton>
    </li>
  );
}

type Props = {
  douane: EtatDouane | null;
  chargement: boolean;
  sync: ChatSync;
  onActualiser: () => void;
  /** Réservation, changement ou annulation faits : relire le suivi et les séances. */
  onChange: () => void;
};

export function DouaneSeances({ douane, chargement, sync, onActualiser, onChange }: Props) {
  const [changer, setChanger] = useState(false);
  const [jour, setJour] = useState<string | null>(null);
  const [choisie, setChoisie] = useState<string | null>(null);
  const [action, setAction] = useState<{ enCours: boolean; erreur: string | null }>({ enCours: false, erreur: null });
  const [confirmerAnnulation, setConfirmerAnnulation] = useState(false);

  const reservation = douane?.reservation ?? null;
  const convocation = dateDe(reservation?.convocationAt);
  const ouvre = dateDe(reservation?.fenetre.ouvreAt);
  const ferme = dateDe(reservation?.fenetre.fermeAt);
  const now = useMaintenant(30_000, [ouvre?.getTime(), ferme?.getTime()]);
  const avance = douane?.regles.avanceEntreeMin ?? 15;
  const retard = douane?.regles.retardMaxMin ?? 30;
  const enJeu = douane?.regles.douaneEnJeu ?? true;
  const prochaineDes = dateDe(douane?.prochaineSeanceDes);

  const jours = useMemo(() => {
    const m = new Map<string, { cle: string; date: Date; seances: SeanceDouane[] }>();
    for (const s of douane?.seances ?? []) {
      const d = new Date(s.startAt);
      const k = cleJour(d);
      if (!m.has(k)) m.set(k, { cle: k, date: d, seances: [] });
      m.get(k)?.seances.push(s);
    }
    return [...m.values()].sort((a, b) => a.date.getTime() - b.date.getTime());
  }, [douane?.seances]);

  const jourCourant = jours.find((j) => j.cle === jour) ?? jours[0] ?? null;
  const montrerListe = (!reservation || changer) && !!douane && (douane.peutReserver || (!!reservation && douane.peutChanger));
  // Première réservation : la première séance libre du jour affiché est
  // proposée d'emblée (maquette L9), le candidat garde la main sur le choix.
  const proposee =
    !reservation && choisie === null
      ? (jourCourant?.seances.find(
          (s) =>
            !s.complet && s.placesRestantes > 0 && !(prochaineDes && new Date(s.startAt) < prochaineDes),
        ) ?? null)
      : null;
  const idChoisi = choisie ?? proposee?.id ?? null;
  const seance = douane?.seances.find((s) => s.id === idChoisi) ?? null;
  // Heure qu'aurait une réservation maintenant ; l'API la fixe à la réservation.
  const prevue = dateDe(seance?.convocationIndicative) ?? new Date(seance?.startAt ?? 0);

  async function reserver() {
    if (!seance) return;
    setAction({ enCours: true, erreur: null });
    try {
      await reserverSeance(seance.id, !!reservation);
      setAction({ enCours: false, erreur: null });
      setChanger(false);
      setChoisie(null);
      onChange();
    } catch (err) {
      setAction({ enCours: false, erreur: formatIpcError(err, "Réservation impossible") });
      onActualiser();
    }
  }

  async function annuler() {
    if (!reservation) return;
    setAction({ enCours: true, erreur: null });
    try {
      await annulerReservation(reservation.id);
      setAction({ enCours: false, erreur: null });
      setConfirmerAnnulation(false);
      onChange();
    } catch (err) {
      setAction({ enCours: false, erreur: formatIpcError(err, "Annulation impossible") });
    }
  }

  const derniere = douane?.derniereReservation ?? null;
  const derniereLe = dateDe(derniere?.convocationAt);

  const annulee = derniere?.motifAnnulation?.trim().replace(/\.$/, "");
  const fenetre = reservation?.fenetre.etat;
  // Au bas de la liste, sinon sous l'état : la séance refusée a pu disparaître de la liste relue.
  const erreur = action.erreur && !confirmerAnnulation ? <Etat ton="erreur">{action.erreur}</Etat> : null;

  return (
    <>
      <SyncIndicator sync={sync} onRetry={onActualiser} />

      {!douane ? (
        chargement ? (
          <Etat ton="attente">Chargement des séances…</Etat>
        ) : (
          <p className="cnd-mot">Séances indisponibles pour l’instant.</p>
        )
      ) : (
        <>
          {reservation && convocation && ouvre && ferme ? (
            <section className="cnd-etat">
              <h2>
                {majuscule(jourLong(convocation))}, {heure(convocation)}
              </h2>
              <p>
                {!enJeu
                  ? `Ton oral, ${compteARebours(convocation, now)} : les consignes arrivent dans tes échanges avec le staff.`
                  : fenetre === "OUVERTE"
                    ? "L’entrée est ouverte : lance-toi depuis l’accueil."
                    : fenetre === "FERMEE"
                      ? "L’entrée est fermée : réserve une autre séance."
                      : `Convocation ${compteARebours(convocation, now)} : « Passer la douane » s’ouvre sur l’accueil ${jourLong(ouvre)} à ${heure(ouvre)}.`}
              </p>
              <Convocation convocation={convocation} ouvre={ouvre} ferme={ferme} />
              <div className="af-actions">
                {enJeu && fenetre === "OUVERTE" && (
                  <Bouton variante="petit" to="/home">
                    Aller à l’accueil
                  </Bouton>
                )}
                <Bouton disabled={!douane.peutChanger || action.enCours} onClick={() => setChanger((v) => !v)} aria-expanded={changer}>
                  {changer ? "Garder cette séance" : "Changer de séance"}
                </Bouton>
                <Bouton variante="lien" disabled={action.enCours} onClick={() => setConfirmerAnnulation(true)}>
                  Annuler ma réservation
                </Bouton>
              </div>
              {!montrerListe && erreur}
              {!changer && enJeu && (
                <p className="cnd-mot">
                  Prépare ton micro : tu entres sous ton pseudo, tu attends dans le hall ({retard} minutes au plus) et ton
                  personnage se crée après.
                </p>
              )}
            </section>
          ) : (
            <section className="cnd-etat">
              <h2>{derniere?.statut === "MISSED" ? "Séance manquée" : derniereLe && derniere ? "Place annulée" : "Choisis ta séance"}</h2>
              <p>
                {derniere && derniereLe
                  ? derniere.statut === "MISSED"
                    ? `L’entrée a fermé à ${heure(new Date(derniere.fermeAt))} ${jourLong(derniereLe)} : réserve une autre séance.`
                    : `Ta place ${jourLong(derniereLe)} à ${heure(derniereLe)} a été annulée${annulee ? ` (${annulee})` : ""} : réserve une autre séance.`
                  : enJeu
                    ? "L’oral d’entrée, à la voix et en jeu : tu seras convoqué à une heure précise, avec les autres candidats."
                    : "L’oral d’entrée, à la voix : tu seras convoqué à une heure précise, les consignes arrivent dans tes échanges."}
              </p>
              {!douane.peutReserver && douane.raison && <p className="cnd-mot">{douane.raison}</p>}
              {!montrerListe && erreur}
            </section>
          )}

          {montrerListe && (
            <section className="cnd-choix">
              {reservation && <h2 className="cnd-sous-titre">Choisir une autre séance</h2>}
              {jours.length === 0 ? (
                <>
                  <p className="cnd-mot">
                    Aucune séance ouverte pour l’instant : elles sont annoncées sur le Discord, et cette page se met à jour
                    toute seule.
                  </p>
                  <div className="af-actions">
                    <Bouton onClick={onActualiser}>Actualiser</Bouton>
                    <Bouton variante="lien" onClick={() => void openDiscordInvite().catch(() => {})}>
                      Ouvrir le Discord
                    </Bouton>
                  </div>
                </>
              ) : (
                <>
                  <div className="cnd-jours" role="radiogroup" aria-label="Jour" onKeyDown={toucheRadio}>
                    {jours.map((j, i) => (
                      <button
                        key={j.cle}
                        type="button"
                        role="radio"
                        aria-checked={jourCourant?.cle === j.cle}
                        aria-label={`${jourLong(j.date)}, ${pluriel(j.seances.length, "séance")}`}
                        tabIndex={tabRadio(jourCourant?.cle === j.cle, jourCourant === null, i)}
                        onClick={() => setJour(j.cle)}
                      >
                        <span>{jourSemaine(j.date)}</span>
                        <strong>{j.date.getDate()}</strong>
                      </button>
                    ))}
                  </div>

                  {jourCourant && (
                    <ul className="cnd-seances" aria-label={`Séances, ${jourLong(jourCourant.date)}`}>
                      {jourCourant.seances.map((s) => (
                        <LigneSeance
                          key={s.id}
                          seance={s}
                          choisie={idChoisi === s.id}
                          actuelle={reservation?.seanceId === s.id}
                          bloqueeAvant={prochaineDes && new Date(s.startAt) < prochaineDes ? prochaineDes : null}
                          onChoisir={() => {
                            setChoisie(s.id);
                            setAction({ enCours: false, erreur: null });
                          }}
                        />
                      ))}
                    </ul>
                  )}

                  {seance && (
                    <>
                      <p className="cnd-mot">
                        <b>{majuscule(jourLong(new Date(seance.startAt)))}</b>, convocation vers {heure(prevue)}, entrée de{" "}
                        {heure(new Date(prevue.getTime() - avance * MIN_MS))} à {heure(new Date(prevue.getTime() + retard * MIN_MS))} :
                        ton heure est fixée quand tu réserves.
                      </p>
                      <div className="af-actions">
                        <Bouton variante="petit" occupe={action.enCours} onClick={() => void reserver()}>
                          {reservation ? "Prendre cette séance" : "Réserver ma place"}
                        </Bouton>
                        <span className="af-champ-mot">
                          {reservation
                            ? "Ta place actuelle n’est libérée que si celle-ci est prise."
                            : "Tu pourras changer ou annuler ici, jusqu’au dernier moment."}
                        </span>
                      </div>
                    </>
                  )}
                </>
              )}
              {erreur}
            </section>
          )}
        </>
      )}

      <Modale
        ouverte={confirmerAnnulation}
        onFermer={action.enCours ? undefined : () => setConfirmerAnnulation(false)}
        titre="Annuler ta réservation ?"
        alerte
        actions={
          <>
            <Bouton onClick={() => setConfirmerAnnulation(false)} disabled={action.enCours}>
              Garder ma place
            </Bouton>
            <Bouton variante="petit" onClick={() => void annuler()} occupe={action.enCours}>
              Annuler ma place
            </Bouton>
          </>
        }
      >
        <p>
          Ta place {convocation ? `de ${jourLong(convocation)} à ${heure(convocation)} ` : ""}est libérée pour un autre candidat, tu
          pourras en réserver une autre.
        </p>
        {action.erreur && <Etat ton="erreur">{action.erreur}</Etat>}
      </Modale>
    </>
  );
}

// Suivi après l'envoi (§2.7) : l'état selon la phase calculée par l'API, le parcours en
// lignes datées, le fil avec le staff (ChatThread, sondé toutes les 5 s). Aucun délai de
// relecture promis (Q11), aucune date inventée : une étape sans date connue n'en montre pas.
//
// Phases : écrit en relecture, écrit à revoir (seules les parties visées rouvertes), écrit
// accepté (réserver la douane), place réservée, douane à revoir (nouvelle séance dès le
// lendemain), refusé (compte à rebours avant une nouvelle candidature complète), accepté.

import { useEffect, useMemo, useState, type ReactNode } from "react";
import { Lock } from "lucide-react";
import {
  demanderReprise,
  envoyerMessage,
  lireMessages,
  retirerCandidature,
  type CandidatureMe,
  type CandidatureOptions,
  type CandidatureV2,
  type EtatDouane,
  type MessageCandidature,
  type StatutDecision,
} from "../../lib/candidature";
import { formatIpcError } from "../../lib/errors";
import { fetchMesPersonnages, type PersonnageCompte } from "../../lib/personnages";
import { TOUCHE } from "../../lib/plateforme";
import { Bouton, Etat, Modale, Onglets } from "../affiches";
import { ChatThread, useChatFeed, type ChatMessage } from "../chat/ChatThread";
import { openDiscordInvite } from "../home/discord";
import { nomComplet } from "../personnages/identite";
import { Convocation, NoteStaff, Parcours, type EtapeParcours } from "./blocs";
import { compteARebours, dateDe, duree, heure, HEURE_MS, jourLong, jourMois, majuscule, quand } from "./format";
import { useMaintenant } from "./horloge";
import { ONGLETS_FORMULAIRE, partieDe } from "./regles";

export type VueSuivi = "suivi" | "dossier" | "douane";

const PHASES_DOUANE = new Set(["DOUANE_A_RESERVER", "DOUANE_RESERVEE", "DOUANE_A_REVOIR"]);
/** « Demander une reprise » possible 4 h après la prise en charge. */
const REPRISE_APRES_MS = 4 * HEURE_MS;

/** Suivi, dossier, douane. La douane fermée reste visible : son panneau dit quand elle s'ouvre ;
 *  après un refus, elle ne s'ouvrira pas pour cette candidature, l'onglet disparaît. */
export function OngletsSuivi({
  base,
  actif,
  douaneOuverte,
  avecDossier,
  avecDouane,
  onChoisir,
}: {
  base: string;
  actif: VueSuivi;
  douaneOuverte: boolean;
  avecDouane: boolean;
  avecDossier: boolean;
  onChoisir: (v: VueSuivi) => void;
}) {
  return (
    <Onglets<VueSuivi>
      base={base}
      etiquette="Ta candidature"
      actif={actif}
      onChange={onChoisir}
      onglets={[
        { id: "suivi", label: "Suivi" },
        ...(avecDossier ? [{ id: "dossier" as const, label: "Mon dossier" }] : []),
        ...(avecDouane
          ? [{ id: "douane" as const, label: "Douane", ...(douaneOuverte ? {} : { icone: Lock, precision: "pas encore ouverte" }) }]
          : []),
      ]}
    />
  );
}

export function douaneOuverte(phase: string): boolean {
  return PHASES_DOUANE.has(phase);
}

function toChatMessage(m: MessageCandidature): ChatMessage {
  return {
    id: m.id,
    author: m.authorType === "USER" ? "me" : m.authorType === "STAFF" ? "staff" : "system",
    authorName: m.authorName,
    content: m.content,
    attachments: m.attachments ?? [],
    createdAt: m.createdAt,
  };
}

// ──────────────────────────────────────────────────────
//  Le parcours
// ──────────────────────────────────────────────────────

const jourDe = (iso: string | null | undefined): string | null => {
  const d = dateDe(iso);
  return d ? jourMois(d) : null;
};

function ecritEnvoye(app: CandidatureV2): EtapeParcours {
  const sec = app.voix?.durationSec ?? null;
  return {
    date: jourDe(app.submittedAt),
    nom: "Écrit envoyé",
    detail: app.formVersion < 2 ? "Avec l’ancien formulaire." : sec !== null ? `Six étapes, une voix de ${sec} secondes.` : "Six étapes.",
    etat: "fait",
  };
}

function etapes(me: CandidatureMe, douaneEnJeu: boolean, village: string): EtapeParcours[] {
  const app = me.application;
  if (!app) return [];
  const s = me.suivi;
  const oral = douaneEnJeu ? "Douane" : "Oral";
  const envoye = ecritEnvoye(app);
  const lu: EtapeParcours = {
    date: jourDe(app.writtenApprovedAt ?? app.reviewedAt),
    nom: "Lu par le staff",
    detail: "Ton écrit est accepté.",
    etat: "fait",
  };
  const douane: EtapeParcours = { nom: oral, detail: douaneEnJeu ? "Un oral à la voix, en jeu." : "Un oral à la voix.", etat: "suite" };
  const entree: EtapeParcours = { nom: `Entrée à ${village}`, detail: "Tu crées ton personnage en jeu.", etat: "suite" };
  switch (s.phase) {
    case "ECRIT_EN_ATTENTE":
      return [envoye, { nom: "Lecture par le staff", detail: "En cours.", etat: "ici" }, douane, entree];
    case "ECRIT_A_REVOIR":
      return [
        envoye,
        { date: jourDe(app.reviewedAt), nom: "Lecture par le staff", detail: `À corriger, partie ${s.partiesRouvertes.join(" et ")}.`, etat: "ici" },
        douane,
        entree,
      ];
    case "DOUANE_A_RESERVER":
      return [envoye, lu, { ...douane, detail: "Ta séance est à réserver.", etat: "ici" }, entree];
    case "DOUANE_RESERVEE": {
      const resa = dateDe(s.reservation?.convocationAt);
      return [envoye, lu, { ...douane, date: resa && jourMois(resa), detail: "Place réservée.", etat: "ici" }, entree];
    }
    case "DOUANE_A_REVOIR":
      return [envoye, lu, { ...douane, date: jourDe(app.oralDecidedAt), detail: "À repasser, dans une nouvelle séance.", etat: "ici" }, entree];
    case "REFUSE":
      return s.refusPar === "ORAL"
        ? [envoye, lu, { ...douane, date: jourDe(app.oralDecidedAt), detail: "Refusée.", etat: "ici" }]
        : [envoye, { date: jourDe(app.reviewedAt), nom: "Lecture par le staff", detail: "Refusé.", etat: "ici" }];
    default:
      return [envoye, douane, entree];
  }
}

const AVIS_PARTIE: Record<StatutDecision, string> = {
  APPROVED: "validée",
  NEEDS_REVISION: "à revoir",
  REJECTED: "refusée",
  PENDING: "en relecture",
};

// ──────────────────────────────────────────────────────
//  Le fil avec le staff
// ──────────────────────────────────────────────────────

function Fil({ ferme, approuve, envoyeLe }: { ferme: boolean; approuve: boolean; envoyeLe: Date | null }) {
  const feed = useChatFeed(() => lireMessages(), { context: "Échanges avec le staff non synchronisés" });
  const messages = useMemo(() => (feed.data ?? []).map(toChatMessage), [feed.data]);
  return (
    <section className="cnd-fil">
      <h2 className="cnd-sous-titre">Tes échanges avec le staff</h2>
      <ChatThread
        messages={messages}
        loading={feed.loading}
        sync={feed.sync}
        onRetry={feed.refresh}
        onSend={async (content, attachmentUrls) => {
          const cree = await envoyerMessage(content, attachmentUrls);
          if (cree) feed.mutate((prev) => [...(prev ?? []), cree]);
          else feed.refresh();
        }}
        intro={envoyeLe ? `Candidature envoyée ${quand(envoyeLe)}, les réponses arrivent aussi sur Discord.` : "Les réponses arrivent aussi sur Discord."}
        meLabel="Toi"
        placeholder={`Écris au staff… (${TOUCHE}+Entrée pour envoyer)`}
        closedNotice={
          ferme ? (
            <p className="cnd-mot">
              {approuve ? "Ta candidature est acceptée, une question ? " : "Le fil est fermé avec la décision, une question ? "}
              <Bouton variante="lien" to="/tickets">
                Ouvre un ticket
              </Bouton>
            </p>
          ) : undefined
        }
      />
    </section>
  );
}

/** L'état du moment : une phrase d'affiche, une explication, quoi faire. */
function Situation({ titre, texte, children }: { titre: ReactNode; texte?: ReactNode; children?: ReactNode }) {
  return (
    <section className="cnd-etat">
      <h2>{titre}</h2>
      {texte && <p>{texte}</p>}
      {children}
    </section>
  );
}

type Props = {
  me: CandidatureMe;
  douane: EtatDouane | null;
  options: CandidatureOptions;
  onCorriger: () => void;
  onRefaire: () => void;
  onDouane: () => void;
  /** Candidature retirée : relire le suivi. */
  onRetire: () => void;
};

export function SuiviCandidature({ me, douane, options, onCorriger, onRefaire, onDouane, onRetire }: Props) {
  const app = me.application;
  const s = me.suivi;
  const douaneEnJeu = douane?.regles.douaneEnJeu ?? s.douaneEnJeu;
  const reapply = dateDe(s.canReapplyAt);
  const reservableDes = dateDe(douane?.prochaineSeanceDes ?? s.reservableDes);
  const now = useMaintenant(30_000, [reapply?.getTime(), reservableDes?.getTime()]);
  const [confirmer, setConfirmer] = useState(false);
  const [retrait, setRetrait] = useState<{ enCours: boolean; erreur: string | null }>({ enCours: false, erreur: null });
  const [reprise, setReprise] = useState<{ enCours: boolean; texte: string | null; ok: boolean }>({
    enCours: false,
    texte: null,
    ok: true,
  });

  const envoyeLe = dateDe(app?.submittedAt);
  const ferme = app?.status === "APPROVED" || app?.status === "REJECTED";
  const staff = app?.reviewerName ? `${app.reviewerName}, staff` : "Le staff";
  const nbSeances = douane?.seances.filter((x) => !x.complet).length ?? null;

  // Tant qu'aucune des deux parties n'a son avis, le titre dit déjà tout.
  const partieLue = !!app && (app.hrpStatus !== "PENDING" || app.rpStatus !== "PENDING");
  const assignee = app?.assignee?.username ?? null;
  const assigneLe = dateDe(app?.assignedAt);
  const depuis = assigneLe ? now.getTime() - assigneLe.getTime() : 0;

  async function retirer() {
    setRetrait({ enCours: true, erreur: null });
    try {
      await retirerCandidature();
      setConfirmer(false);
      setRetrait({ enCours: false, erreur: null });
      onRetire();
    } catch (err) {
      setRetrait({ enCours: false, erreur: formatIpcError(err, "Retrait de ta candidature impossible") });
    }
  }

  async function reprendre() {
    setReprise({ enCours: true, texte: null, ok: true });
    try {
      await demanderReprise();
      setReprise({ enCours: false, ok: true, texte: "Demande envoyée, un autre membre du staff peut reprendre ton dossier." });
    } catch (err) {
      setReprise({ enCours: false, ok: false, texte: formatIpcError(err, "Demande de reprise impossible") });
    }
  }

  // Place réservée : celle de la douane (fenêtre calculée par l'API), sinon celle du suivi.
  const place = douane?.reservation
    ? {
        convocation: dateDe(douane.reservation.convocationAt),
        ouvre: dateDe(douane.reservation.fenetre.ouvreAt),
        ferme: dateDe(douane.reservation.fenetre.fermeAt),
      }
    : s.reservation
      ? {
          convocation: dateDe(s.reservation.convocationAt),
          ouvre: dateDe(s.reservation.entreeOuvreAt),
          ferme: dateDe(s.reservation.entreeFermeAt),
        }
      : null;

  const village = options.villages.find((v) => v.valeur === app?.village)?.court ?? "Konoha";
  const parcours = etapes(me, douaneEnJeu, village);
  const entreeOuverte = !!place?.ouvre && !!place.ferme && place.ouvre <= now && now < place.ferme;
  const rouvertes = ONGLETS_FORMULAIRE.filter((o) => {
    const p = partieDe(o.id);
    return p !== null && s.partiesRouvertes.includes(p);
  });

  return (
    <>
      {s.phase === "ECRIT_EN_ATTENTE" && (
        <Situation
          titre="Le staff lit ton dossier"
          texte="Chaque dossier est lu en entier, par une personne : la réponse arrive ici et sur Discord."
        >
          {app && (assignee || partieLue) && (
            <p className="cnd-mot">
              {partieLue && `Partie HRP ${AVIS_PARTIE[app.hrpStatus]}, partie RP ${AVIS_PARTIE[app.rpStatus]}. `}
              {assignee && `Dossier pris par ${assignee}${assigneLe ? ` depuis ${duree(depuis)}` : ""}.`}{" "}
              {assignee && depuis >= REPRISE_APRES_MS && (
                <Bouton variante="lien" occupe={reprise.enCours} onClick={() => void reprendre()}>
                  Demander une reprise
                </Bouton>
              )}
            </p>
          )}
          {reprise.texte && <Etat ton={reprise.ok ? "fait" : "erreur"}>{reprise.texte}</Etat>}
        </Situation>
      )}

      {s.phase === "ECRIT_A_REVOIR" && (
        <Situation
          titre="Quelques points à reprendre"
          texte="Ce n’est pas un refus : corrige ce qui est rouvert et renvoie, le reste de ton dossier est gardé."
        >
          {app?.reviewNotes && <NoteStaff qui={staff} texte={app.reviewNotes} />}
          <p className="cnd-mot">
            À corriger : <b>{rouvertes.map((o) => o.libelle).join(", ")}</b>
            {!s.partiesRouvertes.includes("HRP") && ". Ta présentation est validée"}
            {!s.partiesRouvertes.includes("RP") && ". Ton personnage est validé"}.
          </p>
          <div className="af-actions">
            <Bouton variante="petit" onClick={onCorriger}>
              Corriger
            </Bouton>
          </div>
        </Situation>
      )}

      {s.phase === "DOUANE_A_RESERVER" && (
        <Situation
          titre={
            douane?.derniereReservation?.statut === "MISSED"
              ? "Séance manquée, choisis-en une autre"
              : douaneEnJeu
                ? "Ton écrit est accepté, place à la douane"
                : "Ton écrit est accepté, place à l’oral"
          }
          texte={
            douaneEnJeu
              ? "Un oral à la voix, en jeu : tu arrives dans le hall, un examinateur t’appelle dans son bureau pour une dizaine de minutes."
              : "Une dizaine de minutes à la voix, face à un examinateur ; les consignes arrivent dans tes échanges."
          }
        >
          {app?.reviewNotes && <NoteStaff qui={staff} texte={app.reviewNotes} />}
          <div className="af-actions">
            <Bouton variante="petit" onClick={onDouane}>
              Choisir une séance
            </Bouton>
            {nbSeances !== null && (
              <span className="cnd-mot">
                {nbSeances === 0
                  ? "Aucune séance ouverte pour l’instant : elles sont annoncées sur le Discord."
                  : `${nbSeances} séance${nbSeances > 1 ? "s" : ""} ouverte${nbSeances > 1 ? "s" : ""}`}
              </span>
            )}
          </div>
        </Situation>
      )}

      {s.phase === "DOUANE_RESERVEE" && place?.convocation && (
        <Situation
          titre={`${majuscule(jourLong(place.convocation))}, ${heure(place.convocation)}`}
          texte={
            douaneEnJeu
              ? entreeOuverte
                ? "L’entrée est ouverte : lance-toi depuis l’accueil."
                : `Ta douane, convocation ${compteARebours(place.convocation, now)} : « Passer la douane » s’ouvre sur l’accueil à l’heure de l’entrée.`
              : `Ton oral, convocation ${compteARebours(place.convocation, now)} : suis les consignes du staff dans tes échanges.`
          }
        >
          {place.ouvre && place.ferme && <Convocation convocation={place.convocation} ouvre={place.ouvre} ferme={place.ferme} />}
          <div className="af-actions">
            {douaneEnJeu && entreeOuverte && (
              <Bouton variante="petit" to="/home">
                Aller à l’accueil
              </Bouton>
            )}
            <Bouton onClick={onDouane}>Ma séance</Bouton>
          </div>
        </Situation>
      )}

      {s.phase === "DOUANE_A_REVOIR" && (
        <Situation
          titre={douaneEnJeu ? "Seule la douane est à repasser" : "Seul l’oral est à repasser"}
          texte={
            // La réservation est permise tout de suite, pour une séance qui commence au
            // plus tôt le lendemain (Q7) : rien n'attend minuit.
            reservableDes && reservableDes > now
              ? `Ton écrit est gardé : tu peux réserver dès maintenant, pour le ${jourLong(reservableDes)} ou plus tard.`
              : "Ton écrit est gardé : tu peux réserver une nouvelle séance."
          }
        >
          {app?.oralReason && <NoteStaff qui="L’examinateur" texte={app.oralReason} />}
          <div className="af-actions">
            <Bouton variante="petit" onClick={onDouane}>
              Choisir une séance
            </Bouton>
          </div>
        </Situation>
      )}

      {s.phase === "REFUSE" && (
        <Situation
          titre="Ta candidature n’est pas retenue"
          texte={
            app
              ? "Ton dossier est gardé : la prochaine candidature, complète, repart de lui."
              : "Tu pourras écrire une nouvelle candidature complète après le délai."
          }
        >
          {s.refusPar === "ORAL" && app?.oralReason && <NoteStaff qui="L’examinateur" texte={app.oralReason} />}
          {app?.reviewNotes && <NoteStaff qui={s.refusPar === "ORAL" ? `${staff}, sur ton écrit` : staff} texte={app.reviewNotes} />}
          <div className="af-actions">
            <Bouton variante="petit" disabled={!!reapply && reapply > now} onClick={onRefaire}>
              Recommencer
            </Bouton>
            {reapply && reapply > now && (
              <span className="cnd-mot">
                <b>{majuscule(quand(reapply))}</b>, {compteARebours(reapply, now)}
              </span>
            )}
          </div>
        </Situation>
      )}

      {app && <Parcours etapes={parcours} />}

      {app && <Fil ferme={ferme} approuve={app.status === "APPROVED"} envoyeLe={envoyeLe} />}

      <div className="af-actions cnd-pied">
        <Bouton variante="lien" onClick={() => void openDiscordInvite().catch(() => {})}>
          Ouvrir le Discord
        </Bouton>
        {/* Refusé : pas de retrait, il effacerait le dossier dont la nouvelle candidature repart. */}
        {app && app.status !== "APPROVED" && s.phase !== "REFUSE" && (
          <Bouton variante="lien" onClick={() => setConfirmer(true)}>
            Retirer ma candidature
          </Bouton>
        )}
      </div>

      <Modale
        ouverte={confirmer}
        onFermer={retrait.enCours ? undefined : () => setConfirmer(false)}
        titre="Retirer ta candidature ?"
        alerte
        actions={
          <>
            <Bouton onClick={() => setConfirmer(false)} disabled={retrait.enCours}>
              Annuler
            </Bouton>
            <Bouton variante="petit" onClick={() => void retirer()} occupe={retrait.enCours}>
              Retirer
            </Bouton>
          </>
        }
      >
        <p>Ton dossier, ta voix et ton brouillon sont effacés, ta place de douane est libérée.</p>
        {retrait.erreur && <Etat ton="erreur">{retrait.erreur}</Etat>}
      </Modale>
    </>
  );
}

// ──────────────────────────────────────────────────────
//  Accepté : l'historique
// ──────────────────────────────────────────────────────

const JOUR_AN = new Intl.DateTimeFormat("fr-FR", { day: "numeric", month: "long", year: "numeric" });

/** Tout ce que l'API sait dater, rien d'autre ; le premier personnage vient de « Personnages ». */
export function HistoriqueCandidature({ me, options, onDossier }: { me: CandidatureMe; options: CandidatureOptions; onDossier: () => void }) {
  const app = me.application;
  // undefined : pas encore lu, ou illisible (la ligne de l'entrée ne s'affiche pas).
  const [perso, setPerso] = useState<PersonnageCompte | null | undefined>(undefined);
  const [filOuvert, setFilOuvert] = useState(false);
  useEffect(() => {
    let annule = false;
    fetchMesPersonnages()
      .then(({ characters }) => {
        if (!annule) setPerso(characters.find((p) => p.fromApplication) ?? characters[0] ?? null);
      })
      .catch((e: unknown) => console.warn("[candidature] personnages non lus :", e));
    return () => {
      annule = true;
    };
  }, []);

  const envoyeLe = dateDe(app?.submittedAt);
  const accepteLe = dateDe(app?.oralDecidedAt ?? app?.writtenApprovedAt ?? app?.reviewedAt);
  const note = app?.reviewNotes?.trim();
  const motif = app?.oralReason?.trim();
  const village = options.villages.find((v) => v.valeur === (perso?.village ?? app?.village))?.court ?? "Konoha";

  const lignes: EtapeParcours[] = app
    ? [
        ecritEnvoye(app),
        {
          date: jourDe(app.writtenApprovedAt ?? app.reviewedAt),
          nom: "Lu par le staff",
          detail: note ? `« ${note} »` : "Ton écrit est accepté.",
          etat: "fait",
        },
      ]
    : [];
  if (app && (app.oralDecidedAt || !me.suivi.oralRequis)) {
    lignes.push({
      date: jourDe(app.oralDecidedAt),
      nom: app.oralVia === "DOUANE" ? "Douane passée" : "Oral passé",
      detail: motif ? `« ${motif} »` : app.oralVia === "DOUANE" ? "Un oral à la voix, en jeu." : app.oralDecidedAt ? "Un oral à la voix." : "Déjà passé sur ce compte.",
      etat: "fait",
    });
  }
  if (perso) {
    lignes.push({ date: jourDe(perso.createdAt), nom: `Entrée à ${village}`, detail: `${nomComplet(perso)} a passé la porte.`, etat: "fait" });
  } else if (perso === null) {
    lignes.push({ nom: `Entrée à ${village}`, detail: "Tu crées ton personnage en jeu.", etat: "ici" });
  }

  return (
    <>
      <p className="cnd-accepte">{accepteLe ? `Tu es accepté depuis le ${JOUR_AN.format(accepteLe).replace(/^1 /, "1er ")}.` : "Tu es accepté."}</p>
      <Parcours etapes={lignes} />
      {perso === null && (
        <p className="cnd-mot">Prénom et nom de famille sont pré-remplis et modifiables, le village et l’âge sont verrouillés.</p>
      )}
      <div className="af-actions cnd-pied">
        {perso === null && (
          <Bouton variante="petit" to="/home">
            Aller à l’accueil
          </Bouton>
        )}
        {app && (
          <Bouton variante="lien" onClick={onDossier}>
            Relire mon dossier
          </Bouton>
        )}
        {app && (
          <Bouton variante="lien" aria-expanded={filOuvert} onClick={() => setFilOuvert((v) => !v)}>
            {filOuvert ? "Replier mes échanges" : "Relire mes échanges avec le staff"}
          </Bouton>
        )}
      </div>
      {app && filOuvert && <Fil ferme approuve envoyeLe={envoyeLe} />}
    </>
  );
}

import { useEffect, useMemo, useRef, useState } from "react";
import { ImagePlus, Lock, Plus, RefreshCw, Trash2 } from "lucide-react";
import {
  createTicket,
  deleteTicket,
  fetchTicket,
  fetchTickets,
  reclaimTicket,
  postTicketMessage,
  uploadAttachment,
  type TicketCategory,
  type TicketDetail,
  type TicketMessage,
  type TicketStatus,
  type TicketSummary,
} from "../lib/content";
import { cn } from "../lib/cn";
import { moment, poids } from "../lib/moment";
import { formatIpcError } from "../lib/errors";
import { TOUCHE } from "../lib/plateforme";
import { useBadgesStore } from "../stores/badges-store";
import { Bouton, Champ, Choix, Etat, Lecture, ListeMots, Message, PageTravail, ZoneTexte } from "../components/affiches";
import { Confirmation } from "../components/system/Confirmation";
import {
  ChatThread,
  IMAGE_ACCEPT,
  InlineError,
  PieceJointe,
  isAllowedImage,
  rejectedFilesMessage,
  SyncIndicator,
  useChatFeed,
  type ChatMessage,
} from "../components/chat/ChatThread";

// Tickets : la liste à gauche, la conversation ou le nouveau ticket à droite.
// Liste et conversation sont sondées toutes les 5 s (useChatFeed : pause
// pendant une partie, erreurs visibles). Styles : .out-ticket* (affiches/outils.css).

/** Délai de prise en charge au-delà duquel le joueur peut demander une reprise. */
const RECLAIM_AFTER_MS = 4 * 60 * 60 * 1000;
const NO_TICKETS: TicketSummary[] = [];

const CATEGORIES: { valeur: TicketCategory; label: string }[] = [
  { valeur: "BUG", label: "Bug technique" },
  { valeur: "REPORT_PLAYER", label: "Signalement de joueur" },
  { valeur: "WHITELIST_APPEAL", label: "Appel whitelist" },
  { valeur: "PURCHASE_ISSUE", label: "Problème d’achat" },
  { valeur: "OTHER", label: "Autre" },
];
const nomCategorie = (c: TicketCategory) => CATEGORIES.find((x) => x.valeur === c)?.label ?? "Autre";

const STATUTS: Record<TicketStatus, string> = {
  OPEN: "Ouvert",
  IN_PROGRESS: "En cours",
  RESOLVED: "Résolu",
  CLOSED: "Fermé",
};

function summaryOf(t: TicketDetail): TicketSummary {
  return {
    id: t.id,
    category: t.category,
    subject: t.subject,
    status: t.status,
    createdAt: t.createdAt,
    updatedAt: t.updatedAt,
    lastMessagePreview: t.messages[0]?.content.slice(0, 140) ?? null,
  };
}

export function Tickets() {
  const [nouveau, setNouveau] = useState(false);
  const [choisi, setChoisi] = useState<string | null>(null);
  // Échec d'envoi des pièces jointes d'un ticket qu'on vient de créer :
  // affiché dans sa conversation (le ticket, lui, existe bien).
  const [createdNotice, setCreatedNotice] = useState<{ id: string; message: string } | null>(null);

  // Ouvrir la page tickets = tout marquer comme lu (efface le repère du menu).
  useEffect(() => {
    void useBadgesStore.getState().markRead("tickets");
  }, []);

  // Sondage de la liste : récupère aussi les changements de statut côté staff
  // et les tickets qui bougent depuis Discord.
  const listFeed = useChatFeed(() => fetchTickets());
  const list = listFeed.data ?? NO_TICKETS;
  // Sans choix : le ticket le plus récent.
  const ouvert = choisi ?? list[0]?.id ?? null;

  function handleCreated(t: TicketDetail, attachmentError?: string) {
    listFeed.mutate((prev) => [summaryOf(t), ...(prev ?? []).filter((x) => x.id !== t.id)]);
    listFeed.refresh();
    setCreatedNotice(attachmentError ? { id: t.id, message: attachmentError } : null);
    setChoisi(t.id);
    setNouveau(false);
  }

  function handleDeleted(id: string) {
    listFeed.mutate((prev) => (prev ?? []).filter((t) => t.id !== id));
    listFeed.refresh();
    setChoisi(null);
  }

  const listError = listFeed.sync.error;
  const aucunTicket = !listFeed.loading && !listError && list.length === 0;

  let contenu;
  if (nouveau) {
    contenu = <NouveauTicket onCreated={handleCreated} onCancel={() => setNouveau(false)} />;
  } else if (ouvert) {
    // key : changer de ticket remonte la conversation (brouillon, pièces
    // jointes et sondage repartent de zéro, aucun mélange possible).
    contenu = (
      <Conversation
        key={ouvert}
        ticketId={ouvert}
        notice={createdNotice?.id === ouvert ? createdNotice.message : null}
        onDismissNotice={() => setCreatedNotice(null)}
        onChanged={listFeed.refresh}
        onDeleted={() => handleDeleted(ouvert)}
      />
    );
  } else if (listFeed.loading) {
    contenu = <Etat ton="attente">Chargement de tes tickets…</Etat>;
  } else if (listError) {
    contenu = (
      <Message
        erreur
        titre="Tes tickets n’ont pas pu être chargés"
        actions={
          <Bouton icone={RefreshCw} onClick={listFeed.refresh}>
            Réessayer
          </Bouton>
        }
      >
        {listError}
      </Message>
    );
  } else {
    contenu = (
      <Message
        titre="Aucun ticket pour l’instant"
        actions={
          <Bouton icone={Plus} onClick={() => setNouveau(true)}>
            Nouveau ticket
          </Bouton>
        }
      >
        Une question, un souci{"\u00a0"}? Ouvre un ticket, le staff te répond ici sous 48{"\u00a0"}h.
      </Message>
    );
  }

  // Rien à lister : la réponse prend toute la page, sans colonne vide à gauche.
  if (list.length === 0 && !nouveau) {
    return (
      <PageTravail titre="Tickets" pied="tour">
        {contenu}
      </PageTravail>
    );
  }

  return (
    <PageTravail titre="Tickets" pied="tour" className={cn("out-tickets", !nouveau && "out-tickets--fil")}>
      <Lecture
        liste={
          <>
            {list.length > 0 && (
              <ListeMots
                className="out-tickets-liste af-defile"
                etiquette="Tes tickets"
                mots={list.map((t) => ({
                  id: t.id,
                  label: (
                    <span className="out-tickets-sujet" title={t.lastMessagePreview ?? undefined}>
                      {t.subject}
                    </span>
                  ),
                  detail: `${STATUTS[t.status]}, ${moment(t.updatedAt)}`,
                }))}
                actif={nouveau ? null : ouvert}
                onChoisir={(id) => {
                  setChoisi(id);
                  setNouveau(false);
                }}
              />
            )}
            <Bouton icone={Plus} aria-pressed={nouveau} onClick={() => setNouveau(true)}>
              Nouveau ticket
            </Bouton>
            {listError && <SyncIndicator variant="block" sync={listFeed.sync} onRetry={listFeed.refresh} />}
            {aucunTicket && <p className="af-petit">Tes tickets s’afficheront ici.</p>}
          </>
        }
      >
        {contenu}
      </Lecture>
    </PageTravail>
  );
}

// ──────────────────────────────────────────────────────────
// Nouveau ticket
// ──────────────────────────────────────────────────────────

const TITRE_MIN = 4;
const MESSAGE_MIN = 10;

function NouveauTicket({
  onCreated,
  onCancel,
}: {
  onCreated: (t: TicketDetail, attachmentError?: string) => void;
  onCancel: () => void;
}) {
  const [category, setCategory] = useState<TicketCategory>("OTHER");
  const [subject, setSubject] = useState("");
  const [message, setMessage] = useState("");
  const [files, setFiles] = useState<File[]>([]);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  // Les champs incomplets ne se plaignent qu'après un premier essai d'envoi.
  const [essaye, setEssaye] = useState(false);
  const titreRef = useRef<HTMLInputElement>(null);
  const messageRef = useRef<HTMLTextAreaElement>(null);

  useEffect(() => titreRef.current?.focus(), []);

  const titreCourt = subject.trim().length < TITRE_MIN;
  const messageCourt = message.trim().length < MESSAGE_MIN;

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (submitting) return;
    setEssaye(true);
    if (titreCourt) return titreRef.current?.focus();
    if (messageCourt) return messageRef.current?.focus();
    setError(null);
    setSubmitting(true);
    try {
      let created: TicketDetail;
      try {
        created = await createTicket({ category, subject: subject.trim(), message: message.trim() });
      } catch (err) {
        setError(formatIpcError(err, "Impossible de créer le ticket"));
        return;
      }
      // Le create n'accepte pas de pièces jointes : on les envoie puis on les
      // poste en message de suivi. Le ticket existe déjà : un échec ici ne doit
      // pas laisser le formulaire ouvert (un nouvel envoi créerait un doublon),
      // on ouvre la conversation avec l'erreur.
      let attachmentError: string | undefined;
      if (files.length > 0) {
        const s = files.length > 1 ? "s" : "";
        try {
          const urls: string[] = [];
          for (const f of files) {
            try {
              urls.push(await uploadAttachment(f));
            } catch (err) {
              throw new Error(formatIpcError(err, `Envoi de «\u00a0${f.name}\u00a0» impossible`));
            }
          }
          await postTicketMessage(created.id, `${files.length} pièce${s} jointe${s}`, urls);
        } catch (err) {
          attachmentError = `Ticket créé, mais les pièces jointes n’ont pas été envoyées. ${formatIpcError(err)} Tu peux les joindre depuis la conversation.`;
        }
      }
      onCreated(created, attachmentError);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <form onSubmit={(e) => void handleSubmit(e)} className="out-nouveau" noValidate>
      <h2 className="out-ticket-titre">Nouveau ticket</h2>
      <div className="af-champ">
        <div className="af-champ-tete">
          <label htmlFor="tk-categorie" className="af-champ-nom">
            De quoi s’agit-il{"\u00a0"}?
          </label>
        </div>
        <Choix id="tk-categorie" valeur={category} options={CATEGORIES} onChange={setCategory} disabled={submitting} />
      </div>
      <Champ
        ref={titreRef}
        label="En deux mots"
        valeur={subject}
        onChange={setSubject}
        required
        maxLength={120}
        readOnly={submitting}
        placeholder="Crash du jeu, problème de connexion…"
        erreur={essaye && titreCourt ? `Donne un titre d’au moins ${TITRE_MIN} lettres.` : undefined}
      />
      <ZoneTexte
        zoneRef={messageRef}
        label={"Que se passe-t-il\u00a0?"}
        valeur={message}
        onChange={setMessage}
        lignes={5}
        required
        maxLength={4000}
        readOnly={submitting}
        erreur={essaye && messageCourt ? `Décris le souci en ${MESSAGE_MIN} lettres au moins.` : undefined}
      />
      <Images files={files} setFiles={setFiles} onRejected={setError} disabled={submitting} />
      {error && <InlineError message={error} onDismiss={() => setError(null)} />}
      <div className="af-actions">
        <Bouton type="submit" variante="petit" occupe={submitting}>
          Envoyer
        </Bouton>
        <Bouton variante="lien" onClick={onCancel} disabled={submitting}>
          Annuler
        </Bouton>
      </div>
    </form>
  );
}

/** Images à joindre : un bouton, ou un dépôt sur la zone. */
function Images({
  files,
  setFiles,
  onRejected,
  disabled,
}: {
  files: File[];
  setFiles: React.Dispatch<React.SetStateAction<File[]>>;
  /** Fichiers refusés (pas des images acceptées par l'API) : message à afficher. */
  onRejected: (message: string) => void;
  disabled?: boolean;
}) {
  const inputRef = useRef<HTMLInputElement>(null);
  const [drag, setDrag] = useState(false);

  function add(fl: FileList | null) {
    if (!fl || fl.length === 0) return;
    const all = Array.from(fl);
    const rejected = all.filter((f) => !isAllowedImage(f));
    if (rejected.length > 0) onRejected(rejectedFilesMessage(rejected));
    const images = all.filter(isAllowedImage);
    if (images.length > 0) setFiles((prev) => [...prev, ...images]);
  }

  return (
    <div
      className={cn("out-depot", drag && "out-depot--dessus")}
      onDragOver={(e) => {
        e.preventDefault();
        if (!disabled) setDrag(true);
      }}
      onDragLeave={(e) => {
        if (!e.currentTarget.contains(e.relatedTarget as Node | null)) setDrag(false);
      }}
      onDrop={(e) => {
        e.preventDefault();
        setDrag(false);
        if (!disabled) add(e.dataTransfer.files);
      }}
    >
      <input
        ref={inputRef}
        type="file"
        accept={IMAGE_ACCEPT}
        multiple
        hidden
        disabled={disabled}
        onChange={(e) => {
          add(e.target.files);
          e.target.value = "";
        }}
      />
      <p>
        <Bouton variante="lien" icone={ImagePlus} disabled={disabled} onClick={() => inputRef.current?.click()}>
          Joindre des images
        </Bouton>
        <small>ou dépose-les ici, 8{"\u00a0"}Mo chacune au plus</small>
      </p>
      {files.length > 0 && (
        <ul className="out-pieces" aria-label="Images jointes">
          {files.map((f, i) => (
            <PieceJointe
              key={`${f.name}-${i}`}
              nom={f.name}
              detail={poids(f.size)}
              disabled={disabled}
              onRetirer={() => setFiles((prev) => prev.filter((_, j) => j !== i))}
            />
          ))}
        </ul>
      )}
    </div>
  );
}

// ──────────────────────────────────────────────────────────
// Conversation
// ──────────────────────────────────────────────────────────

function toChatMessage(m: TicketMessage): ChatMessage {
  return {
    id: m.id,
    author: m.isStaff ? "staff" : "me",
    authorName: m.authorName,
    content: m.content,
    attachments: m.attachments,
    createdAt: m.createdAt,
  };
}

/** « 12 min », « 3 h », « 3 h 20 », « 6 jours ». */
function depuis(ms: number): string {
  const minutes = Math.max(1, Math.floor(ms / 60_000));
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  if (h === 0) return `${minutes}\u00a0min`;
  if (h >= 48) return `${Math.floor(h / 24)}\u00a0jours`;
  return m > 0 ? `${h}\u00a0h\u00a0${String(m).padStart(2, "0")}` : `${h}\u00a0h`;
}

function Conversation({
  ticketId,
  notice,
  onDismissNotice,
  onChanged,
  onDeleted,
}: {
  ticketId: string;
  /** Erreur venue de la création (pièces jointes) à afficher dans le fil. */
  notice: string | null;
  onDismissNotice: () => void;
  /** Un message a été envoyé : la liste peut se rafraîchir. */
  onChanged: () => void;
  onDeleted: () => void;
}) {
  // Sondage 5 s du détail (récupère les nouveaux messages du staff).
  const feed = useChatFeed(() => fetchTicket(ticketId));
  const ticket = feed.data;
  const messages = useMemo(() => (ticket?.messages ?? []).map(toChatMessage), [ticket?.messages]);
  const [confirming, setConfirming] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const [deleteError, setDeleteError] = useState<string | null>(null);
  const [reclaiming, setReclaiming] = useState(false);
  const [reclaimMsg, setReclaimMsg] = useState<{ ok: boolean; text: string } | null>(null);
  // Un rendu par minute : la durée « depuis 3 h » reste juste sans dépendre
  // du sondage (qui ne re-rend que si le ticket change).
  const [, setTick] = useState(0);
  useEffect(() => {
    if (!ticket?.assignedAt) return;
    const t = window.setInterval(() => setTick((n) => n + 1), 60_000);
    return () => window.clearInterval(t);
  }, [ticket?.assignedAt]);

  async function handleReclaim() {
    setReclaiming(true);
    setReclaimMsg(null);
    try {
      await reclaimTicket(ticketId);
      feed.refresh();
      setReclaimMsg({ ok: true, text: "Reprise demandée\u00a0: un autre membre du staff peut maintenant prendre ton ticket." });
    } catch (err) {
      setReclaimMsg({ ok: false, text: formatIpcError(err, "Impossible de demander une reprise") });
    } finally {
      setReclaiming(false);
    }
  }

  async function handleSend(content: string, attachmentUrls?: string[]) {
    const created = await postTicketMessage(ticketId, content, attachmentUrls);
    // Le message envoyé apparaît tout de suite ; le tour relancé juste après
    // apporte la version du serveur (et les éventuelles réponses).
    feed.mutate((prev) =>
      prev && !prev.messages.some((m) => m.id === created.id)
        ? { ...prev, messages: [...prev.messages, created] }
        : prev,
    );
    feed.refresh();
    onChanged();
  }

  async function handleDelete() {
    setConfirming(false);
    setDeleting(true);
    setDeleteError(null);
    try {
      await deleteTicket(ticketId);
      onDeleted();
    } catch (err) {
      setDeleteError(formatIpcError(err, "Impossible de supprimer le ticket"));
    } finally {
      setDeleting(false);
    }
  }

  if (feed.loading && !ticket) return <Etat ton="attente">Chargement du ticket…</Etat>;

  if (!ticket) {
    return (
      <Message
        erreur
        titre="Ce ticket ne s’ouvre pas"
        actions={
          <Bouton icone={RefreshCw} onClick={feed.refresh}>
            Réessayer
          </Bouton>
        }
      >
        {feed.sync.error ?? "Ticket introuvable."} Nouvel essai tout seul toutes les 5{"\u00a0"}secondes.
      </Message>
    );
  }

  const fini = ticket.status === "CLOSED" || ticket.status === "RESOLVED";
  // « envoyé hier », mais « envoyé le 22 décembre ».
  const envoye = moment(ticket.createdAt).replace(/^(?=\d)/, "le ");
  const prisDepuis = ticket.assignedAt ? Date.now() - new Date(ticket.assignedAt).getTime() : 0;

  return (
    <div className="out-ticket">
      <header className="out-ticket-tete">
        <div>
          <h2 className="out-ticket-titre">{ticket.subject}</h2>
          <p>
            <b>{STATUTS[ticket.status]}</b>, {nomCategorie(ticket.category).toLowerCase()}, envoyé {envoye}.
          </p>
        </div>
        {!fini && (
          <Bouton variante="lien" icone={Trash2} onClick={() => setConfirming(true)} occupe={deleting}>
            Supprimer
          </Bouton>
        )}
      </header>
      {reclaimMsg && <Etat ton={reclaimMsg.ok ? "fait" : "erreur"}>{reclaimMsg.text}</Etat>}

      <ChatThread
        messages={messages}
        sync={feed.sync}
        onRetry={feed.refresh}
        onSend={handleSend}
        meLabel="Toi"
        placeholder={`${TOUCHE}+Entrée pour envoyer`}
        intro={
          ticket.assignee && ticket.assignedAt ? (
            <>
              Pris en charge par @{ticket.assignee.username ?? "?"} depuis {depuis(prisDepuis)}.{" "}
              {!fini && prisDepuis >= RECLAIM_AFTER_MS && (
                <Bouton variante="lien" onClick={() => void handleReclaim()} occupe={reclaiming}>
                  Demander une reprise
                </Bouton>
              )}
            </>
          ) : (
            "Le staff répond ici ou depuis Discord."
          )
        }
        extra={
          <>
            {notice && <InlineError message={notice} onDismiss={onDismissNotice} />}
            {deleteError && <InlineError message={deleteError} onDismiss={() => setDeleteError(null)} />}
          </>
        }
        closedNotice={
          ticket.status === "CLOSED" ? (
            <p className="out-ferme">
              <Lock aria-hidden />
              Ce ticket est fermé. Ouvre un nouveau ticket si besoin.
            </p>
          ) : undefined
        }
      />

      <Confirmation
        open={confirming}
        title={"Supprimer ce ticket\u00a0?"}
        onCancel={() => setConfirming(false)}
        onConfirm={() => void handleDelete()}
      >
        «&nbsp;{ticket.subject}&nbsp;» et tous ses messages seront supprimés pour de bon.
      </Confirmation>
    </div>
  );
}

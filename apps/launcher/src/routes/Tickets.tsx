import { useCallback, useEffect, useId, useLayoutEffect, useMemo, useRef, useState, type KeyboardEvent, type Ref } from "react";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router";
import {
  Check,
  ChevronLeft,
  CircleDot,
  Clock,
  ImagePlus,
  Loader2,
  Lock,
  MessagesSquare,
  Plus,
  RefreshCw,
  Send,
  Ticket as PictoTicket,
  Trash2,
  type LucideIcon,
} from "lucide-react";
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
import { date, heure, jour, moment, poids } from "../lib/moment";
import { formatIpcError } from "../lib/errors";
import { TOUCHE } from "../lib/plateforme";
import { insecables } from "../lib/texte";
import { useBadgesStore } from "../stores/badges-store";
import { REPONSE_VIDE, useTicketsStore, type Reponse } from "../stores/tickets-store";
import { Bouton, Champ, Choix, Etat, Mascotte, Message, Plan, ZoneTexte, indexSuivant } from "../components/affiches";
import { Confirmation } from "../components/system/Confirmation";
import { Case, CaseResponsable, Cases, LigneReprise, REPRISE_APRES_MS } from "../components/chat/Cases";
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

// Tickets : quatre écrans, chacun à son adresse (le bouton précédent marche).
//   /tickets               l'entrée : « Ouvrir un ticket » ou « Mes tickets »
//   /tickets?vue=nouveau   le formulaire
//   /tickets?vue=liste     la liste ; elle ouvre le ticket le plus récent
//   /tickets?ticket=<id>   la liste et la conversation de ce ticket
// Liste et conversation sont sondées toutes les 5 s (useChatFeed : pause
// pendant une partie, erreurs visibles). Ce qu'on écrit est gardé quand on change
// d'écran, de ticket ou de page (stores/tickets-store.ts). Styles : .out-ticket*,
// .out-cases, .out-nouveau et .out-depot (affiches/outils.css).

const NOUVEAU = "/tickets?vue=nouveau";
const LISTE = "/tickets?vue=liste";
const adresseDuTicket = (id: string) => `/tickets?ticket=${encodeURIComponent(id)}`;

/** L'écran est-il encore celui-là ? Une création ou une suppression qui se termine après le
 *  départ du joueur ne le ramène pas ici. */
function encoreIci(cle: "vue" | "ticket", valeur: string): boolean {
  const { pathname, search } = window.location;
  return pathname === "/tickets" && new URLSearchParams(search).get(cle) === valeur;
}

const NO_TICKETS: TicketSummary[] = [];

const CATEGORIES: { valeur: TicketCategory; label: string }[] = [
  { valeur: "BUG", label: "Bug technique" },
  { valeur: "REPORT_PLAYER", label: "Signalement de\u00a0joueur" },
  { valeur: "WHITELIST_APPEAL", label: "Appel whitelist" },
  { valeur: "PURCHASE_ISSUE", label: "Problème d’achat" },
  { valeur: "OTHER", label: "Autre" },
];

const STATUTS: Record<TicketStatus, { nom: string; icone: LucideIcon }> = {
  OPEN: { nom: "En attente", icone: Clock },
  IN_PROGRESS: { nom: "En cours", icone: CircleDot },
  RESOLVED: { nom: "Résolu", icone: Check },
  CLOSED: { nom: "Fermé", icone: Lock },
};

const estFini = (s: TicketStatus) => s === "RESOLVED" || s === "CLOSED";

/** Tant que le ticket n'est pas terminé, son statut dit si quelqu'un s'en occupe. L'API ne les
 *  accorde pas toujours : pris depuis Discord, il reste OPEN ; rendu, il reste IN_PROGRESS. */
const statutDe = (t: TicketDetail): TicketStatus => (estFini(t.status) ? t.status : t.assignee ? "IN_PROGRESS" : "OPEN");

const dernierMessage = (t: TicketDetail): TicketMessage | undefined => t.messages[t.messages.length - 1];

function summaryOf(t: TicketDetail): TicketSummary {
  return {
    id: t.id,
    category: t.category,
    subject: t.subject,
    status: statutDe(t),
    createdAt: t.createdAt,
    updatedAt: t.updatedAt,
    lastMessagePreview: dernierMessage(t)?.content.slice(0, 140) ?? null,
    lastMessageAt: dernierMessage(t)?.createdAt,
  };
}

/** La carte d'un ticket déjà ouvert dit la même chose que sa conversation, qui en sait plus que
 *  la liste : le responsable et la date du dernier message. */
function accorder(t: TicketSummary, lu: TicketDetail | undefined): TicketSummary {
  if (!lu || lu.updatedAt < t.updatedAt) return t;
  return { ...t, status: statutDe(lu), lastMessageAt: dernierMessage(lu)?.createdAt ?? t.lastMessageAt };
}

/** L'écran que demande l'adresse. */
function vueDe(params: URLSearchParams): "accueil" | "nouveau" | "liste" {
  if (params.get("ticket")) return "liste";
  const vue = params.get("vue");
  return vue === "nouveau" || vue === "liste" ? vue : "accueil";
}

export function Tickets() {
  const navigate = useNavigate();
  const { key } = useLocation();
  const [params] = useSearchParams();
  const vue = vueDe(params);
  const ouvert = params.get("ticket");
  const titreRef = useRef<HTMLHeadingElement>(null);

  // Sondage de la liste : récupère aussi les changements de statut côté staff
  // et les tickets qui bougent depuis Discord.
  const listFeed = useChatFeed(() => fetchTickets());
  const recus = listFeed.data ?? NO_TICKETS;
  // Les conversations déjà ouvertes, telles que lues la dernière fois.
  const [lus, setLus] = useState<Record<string, TicketDetail>>({});
  const onLu = useCallback((t: TicketDetail) => setLus((avant) => (avant[t.id] === t ? avant : { ...avant, [t.id]: t })), []);
  const list = useMemo(() => recus.map((t) => accorder(t, lus[t.id])), [recus, lus]);

  // Un rendu par minute : « depuis 3 h », « Hier » et « Aujourd'hui » restent justes sans
  // attendre un message.
  const [, setMinute] = useState(0);
  useEffect(() => {
    const t = window.setInterval(() => setMinute((n) => n + 1), 60_000);
    return () => window.clearInterval(t);
  }, []);

  // Les réponses à lire sont retenues à chaque nouvelle liste, sauf celle qu'on a sous les yeux.
  useEffect(() => {
    useTicketsStore.getState().signalerALire(recus.filter((t) => t.unread && t.id !== ouvert).map((t) => t.id));
    // Seulement quand la liste change : quitter un ticket ne le redonne pas à lire.
  }, [recus]);

  // La liste sans ticket choisi ouvre le plus récent. À la place de son adresse, et une
  // seule fois : un autre ticket qui bouge ne fait pas changer de conversation.
  const recent = list[0]?.id;
  useEffect(() => {
    if (vue === "liste" && !ouvert && recent) void navigate(adresseDuTicket(recent), { replace: true });
  }, [vue, ouvert, recent, navigate]);

  // Un écran remplace l'autre dans la même page : le focus suit, sur son titre (le
  // formulaire met le sien dans son premier champ).
  const avant = useRef(vue);
  useEffect(() => {
    if (avant.current === vue) return;
    avant.current = vue;
    if (vue !== "nouveau") titreRef.current?.focus({ preventScroll: true });
  }, [vue]);

  function handleCreated(t: TicketDetail) {
    listFeed.mutate((prev) => [summaryOf(t), ...(prev ?? []).filter((x) => x.id !== t.id)]);
    listFeed.refresh();
    if (encoreIci("vue", "nouveau")) void navigate(adresseDuTicket(t.id), { replace: true });
  }

  function handleDeleted(id: string) {
    listFeed.mutate((prev) => (prev ?? []).filter((t) => t.id !== id));
    listFeed.refresh();
    useTicketsStore.getState().oublier(id);
    if (!encoreIci("ticket", id)) return;
    void navigate(LISTE, { replace: true });
    titreRef.current?.focus({ preventScroll: true });
  }

  /** L'écran d'où l'on vient, dans cette page ou une autre ; à défaut, l'entrée. */
  function revenir() {
    if (key === "default") void navigate("/tickets", { replace: true });
    else void navigate(-1);
  }

  if (vue === "nouveau") return <NouveauTicket onCreated={handleCreated} onCancel={revenir} />;
  if (vue === "accueil") return <Entree tickets={listFeed.data} loading={listFeed.loading} titreRef={titreRef} />;

  const listError = listFeed.sync.error;
  return (
    <div className="out-tickets">
      <aside className="out-tickets-volet">
        <header>
          <div>
            <Bouton icone={ChevronLeft} to="/tickets">
              Retour
            </Bouton>
            <h1 ref={titreRef} tabIndex={-1} className="out-ticket-titre" data-titre-page>
              Mes tickets
            </h1>
          </div>
          {/* Aucun ticket : ce bouton est déjà au milieu de la page, sous la mascotte. */}
          {(list.length > 0 || ouvert) && (
            <Bouton variante="petit" icone={Plus} to={NOUVEAU}>
              Nouveau ticket
            </Bouton>
          )}
        </header>
        {/* Sans ticket ouvert ni liste, la panne et « Réessayer » sont au milieu de la page. */}
        {listError && (list.length > 0 || ouvert) && (
          <SyncIndicator variant="block" sync={listFeed.sync} onRetry={listFeed.refresh} />
        )}
        {list.length > 0 ? (
          <CartesTickets
            tickets={list}
            actif={ouvert}
            onChoisir={(id) => {
              if (id !== ouvert) void navigate(adresseDuTicket(id));
            }}
          />
        ) : (
          !(listError && ouvert) && (
            <p className="out-tickets-mot">
              {listFeed.loading ? "Chargement…" : listError ? "La liste n’a pas pu être chargée." : "Tes tickets s’afficheront ici."}
            </p>
          )
        )}
      </aside>
      <section
        className="out-tickets-fil"
        {...(ouvert ? { role: "tabpanel", id: "ticket-conversation", "aria-label": "Conversation" } : {})}
      >
        {ouvert ? (
          // key : changer de ticket remonte la conversation (sondage et défilement
          // repartent de zéro ; la réponse en cours est gardée pour chaque ticket).
          <Conversation
            key={ouvert}
            ticketId={ouvert}
            onLu={onLu}
            onChanged={listFeed.refresh}
            onDeleted={() => handleDeleted(ouvert)}
          />
        ) : listFeed.loading || list.length > 0 ? (
          <Etat ton="attente">Chargement de tes tickets…</Etat>
        ) : listError ? (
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
        ) : (
          <Message
            titre="Aucun ticket pour l’instant"
            actions={
              <Bouton variante="petit" icone={Plus} to={NOUVEAU}>
                Nouveau ticket
              </Bouton>
            }
          >
            Un souci, une question{"\u00a0"}? Ouvre un ticket, le staff te répond ici.
          </Message>
        )}
      </section>
    </div>
  );
}

function Statut({ statut }: { statut: TicketStatus }) {
  const { nom, icone: Icone } = STATUTS[statut];
  return (
    <span className="out-ticket-statut">
      <Icone aria-hidden />
      {nom}
    </span>
  );
}

// ──────────────────────────────────────────────────────────
// Entrée
// ──────────────────────────────────────────────────────────

/** Ce que dit la carte « Mes tickets » : les tickets en cours, et les réponses pas encore lues. */
function resume(tickets: TicketSummary[], aLire: number): string {
  if (tickets.length === 0) return "Aucun pour l’instant";
  const enCours = tickets.filter((t) => !estFini(t.status)).length;
  const reponses = aLire > 0 ? `, ${aLire}\u00a0réponse${aLire > 1 ? "s" : ""} à lire` : "";
  return `${enCours === 0 ? "Aucun" : enCours} en cours${reponses}`;
}

function Entree({
  tickets,
  loading,
  titreRef,
}: {
  tickets: TicketSummary[] | null;
  loading: boolean;
  titreRef: Ref<HTMLHeadingElement>;
}) {
  // Le compteur du serveur revient à zéro dès qu'un ticket est ouvert ; les cartes marquées, non.
  const compteur = useBadgesStore((s) => s.badges.unreadTickets);
  const marques = useTicketsStore((s) => s.aLire);
  const aLire = Math.max(compteur, tickets?.filter((t) => marques.includes(t.id)).length ?? 0);
  return (
    <div className="out-tickets-entree">
      <h1 ref={titreRef} tabIndex={-1} className="af-grand af-monte" data-titre-page>
        Tickets
      </h1>
      <p className="out-tickets-phrase">Un souci, une question{"\u00a0"}? Ouvre un ticket, le staff te répond ici.</p>
      <div className="out-tickets-cartes af-pose">
        <Link to={NOUVEAU} className="out-tickets-carte out-tickets-carte--ouvrir">
          <span>
            <strong>Ouvrir un ticket</strong>
            <span>Bug, achat, joueur à signaler…</span>
          </span>
          <MessagesSquare aria-hidden />
        </Link>
        <Link to={LISTE} className="out-tickets-carte">
          <span>
            <strong>Mes tickets</strong>
            <span>{tickets ? resume(tickets, aLire) : loading ? "Chargement…" : "La liste n’a pas pu être chargée"}</span>
          </span>
          <PictoTicket aria-hidden />
        </Link>
      </div>
      <Plan photo="accueilDevant" className="out-tickets-decor" />
      <Mascotte pose="salut" lumiere="couchant" vedette />
    </div>
  );
}

// ──────────────────────────────────────────────────────────
// Liste
// ──────────────────────────────────────────────────────────

/** Sur une carte : l'heure si c'est aujourd'hui, sinon le jour. */
const quand = (iso: string) => (jour(iso) === jour(new Date()) ? heure(iso) : jour(iso));

/** Les cartes de tickets, en deux groupes d'onglets verticaux : ceux en cours, puis les terminés.
 *  Les flèches passent d'une carte à l'autre, d'un groupe au suivant ; Entrée ouvre la
 *  conversation (elle se charge : pas à chaque flèche). */
function CartesTickets({
  tickets,
  actif,
  onChoisir,
}: {
  tickets: TicketSummary[];
  actif: string | null;
  onChoisir: (id: string) => void;
}) {
  const base = useId();
  const liste = useRef<HTMLDivElement>(null);
  const marques = useTicketsStore((s) => s.aLire);
  const groupes = [
    { nom: "En cours", fini: false, tickets: tickets.filter((t) => !estFini(t.status)) },
    { nom: "Terminés", fini: true, tickets: tickets.filter((t) => estFini(t.status)) },
  ].filter((g) => g.tickets.length > 0);
  // Une seule carte reçoit Tab : celle du ticket ouvert, sinon la première.
  const arret = tickets.some((t) => t.id === actif) ? actif : groupes[0]?.tickets[0]?.id;
  // La place de la carte ouverte : son groupe et son rang.
  const place = groupes.map((g) => `${g.nom} ${g.tickets.findIndex((t) => t.id === actif)}`).join(", ");

  // Un statut qui change déplace une carte d'un groupe à l'autre : son bouton est recréé, et le
  // focus qu'il avait lui est rendu.
  const focus = useRef<string | null>(null);
  useLayoutEffect(() => {
    if (!focus.current || document.activeElement !== document.body) return;
    liste.current?.querySelector<HTMLElement>(`[data-ticket="${CSS.escape(focus.current)}"]`)?.focus({ preventScroll: true });
  });

  // Le ticket ouvert reste visible dans une longue liste, même quand sa carte change de place.
  useEffect(() => {
    liste.current?.querySelector('[aria-selected="true"]')?.scrollIntoView({ block: "nearest" });
  }, [actif, place]);

  function touche(e: KeyboardEvent<HTMLElement>) {
    const cartes = Array.from(e.currentTarget.querySelectorAll<HTMLElement>('[role="tab"]'));
    const i = cartes.findIndex((el) => el === document.activeElement);
    const suivant = indexSuivant(e.key, Math.max(0, i), cartes.length, "vertical");
    if (i < 0 || suivant < 0) return;
    e.preventDefault();
    cartes[suivant].focus();
  }

  return (
    <div
      ref={liste}
      className="out-tickets-liste af-defile"
      onKeyDown={touche}
      onFocus={(e) => (focus.current = e.target.dataset.ticket ?? null)}
      onBlur={() => (focus.current = null)}
    >
      {groupes.map((g, n) => (
        <section key={g.nom} className={cn(g.fini && "out-tickets-finis")}>
          <h2 id={`${base}-${n}`}>
            {g.nom} ({g.tickets.length})
          </h2>
          <div role="tablist" aria-orientation="vertical" aria-labelledby={`${base}-${n}`}>
            {g.tickets.map((t) => (
              <button
                key={t.id}
                type="button"
                role="tab"
                data-ticket={t.id}
                aria-selected={t.id === actif}
                aria-controls="ticket-conversation"
                tabIndex={t.id === arret ? 0 : -1}
                onClick={() => onChoisir(t.id)}
              >
                <strong>{insecables(t.subject)}</strong>
                <Apercu ticket={t} aLire={t.id !== actif && marques.includes(t.id)} />
                <span className="out-tickets-pied">
                  <Statut statut={t.status} />
                  <Quand ticket={t} />
                </span>
              </button>
            ))}
          </div>
        </section>
      ))}
    </div>
  );
}

/** Le dernier message sur une ligne : qui parle, puis ce qu'il dit. Un carré laque quand c'est
 *  une réponse du staff pas encore lue. */
function Apercu({ ticket, aLire }: { ticket: TicketSummary; aLire: boolean }) {
  if (!ticket.lastMessagePreview) return null;
  // Une API plus ancienne ne dit pas qui a écrit : la ligne s'en passe.
  const auteur =
    ticket.lastMessageFromStaff == null ? null : ticket.lastMessageFromStaff ? (ticket.lastMessageAuthor ?? "Staff") : "Toi";
  return (
    <span className={cn("out-tickets-apercu", aLire && "out-tickets-apercu--nouveau")}>
      {aLire && <span className="reborn-sr-only">Réponse à lire. </span>}
      {auteur && <b>{auteur}{"\u00a0"}: </b>}
      {insecables(ticket.lastMessagePreview)}
    </span>
  );
}

/** La date du dernier message ; à défaut, celle du dernier changement. Son nom se lit au survol. */
function Quand({ ticket }: { ticket: TicketSummary }) {
  const iso = ticket.lastMessageAt ?? ticket.updatedAt;
  const nom = ticket.lastMessageAt ? "Dernier message" : "Dernier changement";
  return (
    <time dateTime={iso} title={`${nom}\u00a0: ${moment(iso)}`}>
      <span className="reborn-sr-only">{nom}{"\u00a0"}: </span>
      <span>{quand(iso)}</span>
    </time>
  );
}

// ──────────────────────────────────────────────────────────
// Nouveau ticket
// ──────────────────────────────────────────────────────────

const TITRE_MIN = 4;
const MESSAGE_MIN = 10;

function NouveauTicket({ onCreated, onCancel }: { onCreated: (t: TicketDetail) => void; onCancel: () => void }) {
  // Le formulaire est gardé si on le quitte sans l'envoyer ; « Annuler » le vide.
  const { categorie, titre, message, images, envoi, erreur, essaye } = useTicketsStore((s) => s.formulaire);
  const { majFormulaire, viderFormulaire, setAvis } = useTicketsStore.getState();
  const titreRef = useRef<HTMLInputElement>(null);
  const messageRef = useRef<HTMLTextAreaElement>(null);

  useEffect(() => titreRef.current?.focus(), []);

  const titreCourt = titre.trim().length < TITRE_MIN;
  const messageCourt = message.trim().length < MESSAGE_MIN;

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (envoi) return;
    majFormulaire({ essaye: true });
    if (titreCourt) return titreRef.current?.focus();
    if (messageCourt) return messageRef.current?.focus();
    majFormulaire({ erreur: null, envoi: true });
    let created: TicketDetail;
    try {
      created = await createTicket({ category: categorie, subject: titre.trim(), message: message.trim() });
    } catch (err) {
      majFormulaire({ erreur: formatIpcError(err, "Impossible de créer le ticket"), envoi: false });
      return;
    }
    // Le create n'accepte pas de pièces jointes : on les envoie puis on les
    // poste en message de suivi. Le ticket existe déjà : un échec ici ne doit
    // pas laisser le formulaire ouvert (un nouvel envoi créerait un doublon),
    // on ouvre la conversation avec l'erreur.
    if (images.length > 0) {
      const s = images.length > 1 ? "s" : "";
      try {
        const urls: string[] = [];
        for (const f of images) {
          try {
            urls.push(await uploadAttachment(f));
          } catch (err) {
            throw new Error(formatIpcError(err, `Envoi de «\u00a0${f.name}\u00a0» impossible`));
          }
        }
        await postTicketMessage(created.id, `${images.length} pièce${s} jointe${s}`, urls);
      } catch (err) {
        setAvis(
          created.id,
          `Ticket créé, mais les pièces jointes n’ont pas été envoyées. ${formatIpcError(err)} Tu peux les joindre depuis la conversation.`,
        );
      }
    }
    // Avant de vider le formulaire : à l'écran, il laisse la place à la conversation.
    onCreated(created);
    viderFormulaire();
  }

  return (
    <form onSubmit={(e) => void handleSubmit(e)} className="out-nouveau" noValidate>
      <header>
        <Bouton icone={ChevronLeft} onClick={onCancel} disabled={envoi}>
          Retour
        </Bouton>
        <h1 className="out-ticket-titre" data-titre-page>
          Nouveau ticket
        </h1>
      </header>
      <div className="out-nouveau-ligne">
        <div className="af-champ">
          <div className="af-champ-tete">
            <label htmlFor="tk-categorie" className="af-champ-nom">
              Catégorie
            </label>
            <span className="af-champ-mot">«{"\u00a0"}Autre{"\u00a0"}» si tu hésites</span>
          </div>
          <Choix
            id="tk-categorie"
            valeur={categorie}
            options={CATEGORIES}
            onChange={(c) => majFormulaire({ categorie: c })}
            disabled={envoi}
          />
        </div>
        <Champ
          ref={titreRef}
          label="Titre du ticket"
          valeur={titre}
          onChange={(t) => majFormulaire({ titre: t })}
          droite={<b>obligatoire</b>}
          required
          maxLength={120}
          readOnly={envoi}
          placeholder="Crash du jeu, problème de connexion…"
          erreur={essaye && titreCourt ? `Donne un titre d’au moins ${TITRE_MIN} lettres.` : undefined}
        />
      </div>
      <ZoneTexte
        zoneRef={messageRef}
        label="Message"
        valeur={message}
        onChange={(t) => majFormulaire({ message: t })}
        lignes={8}
        droite={<b>obligatoire</b>}
        required
        maxLength={4000}
        readOnly={envoi}
        placeholder="Explique ce qui se passe, et depuis quand."
        erreur={essaye && messageCourt ? `Décris le souci en ${MESSAGE_MIN} lettres au moins.` : undefined}
      />
      <Images
        files={images}
        setFiles={(maj) => majFormulaire((f) => ({ images: maj(f.images) }))}
        onRejected={(refus) => majFormulaire({ erreur: refus })}
        disabled={envoi}
      />
      {erreur && <InlineError message={erreur} onDismiss={() => majFormulaire({ erreur: null })} />}
      <div className="out-nouveau-actions">
        <Bouton
          onClick={() => {
            viderFormulaire();
            onCancel();
          }}
          disabled={envoi}
        >
          Annuler
        </Bouton>
        <Bouton type="submit" variante="principal" icone={Send} occupe={envoi}>
          Envoyer le ticket
        </Bouton>
      </div>
    </form>
  );
}

/** Images à joindre : toute la zone est un bouton nommé « Images », et accepte un dépôt. */
function Images({
  files,
  setFiles,
  onRejected,
  disabled,
}: {
  files: File[];
  setFiles: (maj: (avant: File[]) => File[]) => void;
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
    <div className="af-champ">
      <div className="af-champ-tete">
        <span id="tk-images" className="af-champ-nom">
          Images
        </span>
        <span className="af-champ-mot">facultatif</span>
      </div>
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
        <button type="button" disabled={disabled} aria-labelledby="tk-images tk-images-aide" onClick={() => inputRef.current?.click()}>
          <span id="tk-images-aide">Clique ou dépose tes images ici, 8{"\u00a0"}Mo chacune au plus</span>
          <ImagePlus aria-hidden />
        </button>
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

/** Au-delà, le sujet s'écrit moins gros : trois lignes au plus. */
const SUJET_LONG = 60;

function Conversation({
  ticketId,
  onLu,
  onChanged,
  onDeleted,
}: {
  ticketId: string;
  /** Le ticket tel qu'il vient d'être lu : sa carte dit la même chose. */
  onLu: (t: TicketDetail) => void;
  /** Un message a été envoyé : la liste peut se rafraîchir. */
  onChanged: () => void;
  onDeleted: () => void;
}) {
  // Sondage 5 s du détail (récupère les nouveaux messages du staff). Un ticket supprimé ne
  // reviendra pas : le sondage s'arrête.
  const [disparu, setDisparu] = useState(false);
  const feed = useChatFeed(() => fetchTicket(ticketId), { enabled: !disparu });
  const ticket = feed.data;
  const messages = useMemo(() => (ticket?.messages ?? []).map(toChatMessage), [ticket?.messages]);
  const [confirming, setConfirming] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const [deleteError, setDeleteError] = useState<string | null>(null);
  // Échec d'envoi des images à la création : le ticket, lui, existe bien.
  const avis = useTicketsStore((s) => s.avis[ticketId]);
  const reponse = useTicketsStore((s) => s.reponses[ticketId] ?? REPONSE_VIDE);
  const majReponse = (maj: (r: Reponse) => Reponse) => useTicketsStore.getState().majReponse(ticketId, maj);

  // Fin d'un envoi, même parti avant un détour par un autre écran : on relit le fil.
  const enEnvoi = useRef(reponse.envoi);
  useEffect(() => {
    if (enEnvoi.current && !reponse.envoi) feed.refresh();
    enEnvoi.current = reponse.envoi;
  }, [reponse.envoi, feed.refresh]);

  const { absent } = feed.sync;
  useEffect(() => {
    if (absent) setDisparu(true);
  }, [absent]);
  useEffect(() => {
    if (ticket) onLu(ticket);
  }, [ticket, onLu]);

  async function handleReclaim() {
    await reclaimTicket(ticketId);
    feed.refresh();
  }

  async function handleSend(content: string, attachmentUrls?: string[]) {
    const created = await postTicketMessage(ticketId, content, attachmentUrls);
    // Le message envoyé apparaît tout de suite ; la fin de l'envoi relance un tour, qui
    // apporte la version du serveur (et les éventuelles réponses).
    feed.mutate((prev) =>
      prev && !prev.messages.some((m) => m.id === created.id)
        ? { ...prev, messages: [...prev.messages, created] }
        : prev,
    );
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

  // Lu quand ses messages sont à l'écran, ceux qui arrivent ensuite compris : le repère du
  // menu et celui de sa carte s'effacent.
  const vus = messages.length;
  useEffect(() => {
    if (vus === 0) return;
    useTicketsStore.getState().marquerLu(ticketId);
    void useBadgesStore.getState().markRead("tickets");
  }, [vus, ticketId]);

  if (disparu) {
    return (
      <Message titre="Ce ticket n’existe plus" actions={<Bouton to={LISTE}>Mes tickets</Bouton>}>
        Il a sans doute été supprimé.
      </Message>
    );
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

  const fini = estFini(ticket.status);
  const age = (iso: string) => Date.now() - new Date(iso).getTime();
  const prisDepuis = ticket.assignedAt ? age(ticket.assignedAt) : null;
  // Une réponse du staff de moins de 4 h : ça avance, la reprise attend.
  const dernier = dernierMessage(ticket);
  const avance = !!dernier?.isStaff && age(dernier.createdAt) < REPRISE_APRES_MS;
  const reprise = !fini && !avance && prisDepuis !== null && prisDepuis >= REPRISE_APRES_MS;
  const categorie = CATEGORIES.find((c) => c.valeur === ticket.category)?.label ?? "Autre";

  return (
    <div className="out-ticket">
      <header className="out-ticket-tete">
        <h2 className={cn("out-ticket-sujet", ticket.subject.length > SUJET_LONG && "out-ticket-sujet--long")}>
          {insecables(ticket.subject)}
        </h2>
        {!fini && (
          <button
            type="button"
            className="out-ticket-supprimer"
            aria-label="Supprimer ce ticket"
            title="Supprimer ce ticket"
            disabled={deleting}
            aria-busy={deleting || undefined}
            onClick={() => setConfirming(true)}
          >
            {deleting ? <Loader2 className="animate-spin" aria-hidden /> : <Trash2 aria-hidden />}
          </button>
        )}
      </header>

      <Cases className="out-cases--ticket">
        <Case nom="Statut">
          <Statut statut={statutDe(ticket)} />
        </Case>
        <CaseResponsable responsable={ticket.assignee} depuisMs={fini ? null : prisDepuis} fini={fini} />
        <Case nom="Catégorie">{categorie}</Case>
        <Case nom="Ouvert le">
          <time dateTime={ticket.createdAt}>{date(ticket.createdAt)}</time>
        </Case>
      </Cases>
      <LigneReprise quoi="ton ticket" priseLe={ticket.assignedAt} possible={reprise} demander={handleReclaim} />

      <ChatThread
        messages={messages}
        sync={feed.sync}
        onRetry={feed.refresh}
        onSend={handleSend}
        meLabel="Toi"
        placeholder={ticket.status === "RESOLVED" ? "Toujours un souci\u00a0? Écris ici" : `Ta réponse (${TOUCHE}+Entrée pour envoyer)`}
        brouillon={[reponse, majReponse]}
        discret={ticket.status === "RESOLVED"}
        extra={
          <>
            {avis && <InlineError message={avis} onDismiss={() => useTicketsStore.getState().setAvis(ticketId, null)} />}
            {deleteError && <InlineError message={deleteError} onDismiss={() => setDeleteError(null)} />}
          </>
        }
        closedNotice={
          ticket.status === "CLOSED" ? (
            <p className="out-ticket-ferme">
              <Lock aria-hidden />
              <span>
                Ce ticket est fermé. Un nouveau souci{"\u00a0"}?{" "}
                <Bouton variante="lien" to={NOUVEAU}>
                  Ouvre un autre ticket
                </Bouton>
                .
              </span>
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

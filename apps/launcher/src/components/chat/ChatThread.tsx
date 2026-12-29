import { Fragment, useCallback, useLayoutEffect, useRef, useState, type ReactNode } from "react";
import { AlertTriangle, ImagePlus, Loader2, Paperclip, Send, WifiOff, X } from "lucide-react";
import { uploadAttachment } from "../../lib/content";
import { cn } from "../../lib/cn";
import { apostrophes, formatIpcError, ipcErrorKind } from "../../lib/errors";
import { heure, jour, poids } from "../../lib/moment";
import { insecables } from "../../lib/texte";
import { usePolling } from "../../hooks/use-polling";
import { REPONSE_VIDE, type PieceEnvoyee, type Reponse } from "../../stores/tickets-store";
import { Bouton, Etat, ZoneTexte } from "../affiches";
import { Pave } from "./Cases";

// Fil de discussion partagé entre les tickets (routes/Tickets.tsx) et la
// candidature (components/whitelist/Suivi.tsx) :
//   - useChatFeed : sondage toutes les 5 s via usePolling (pas de
//     chevauchement, pause pendant une partie, annulation au démontage).
//     Un échec n'est pas avalé : il remonte dans `sync`, le fil affiche une
//     ligne « Hors ligne, nouvel essai… » avec la vraie cause, et le tour
//     suivant reprend tout seul. Sert aussi aux autres données sondées de
//     ces pages (liste des tickets, avancement de la candidature).
//   - ChatThread : un repère par jour, puis les bulles (le joueur à droite, le
//     staff à gauche) ; les messages qui se suivent du même auteur sont sous un
//     seul nom. Réponse (Ctrl+Entrée), pièces jointes (images envoyées dès la
//     sélection), erreur d'envoi avec brouillon gardé. La page peut garder la
//     réponse en cours (`brouillon`, stores/tickets-store.ts). Seule la liste
//     des messages défile.
// Styles : .out-fil*, .out-message*, .out-reponse*, .out-alerte et .out-synchro
// (affiches/outils.css).

export const CHAT_POLL_MS = 5000;

export type ChatAuthor = "me" | "staff" | "system";

/** Message normalisé (TicketMessage et WhitelistMessage s'y ramènent). */
export type ChatMessage = {
  id: string;
  author: ChatAuthor;
  authorName: string | null;
  content: string;
  attachments: { url: string }[];
  createdAt: string;
};

// ──────────────────────────────────────────────────────────
// Sondage du fil
// ──────────────────────────────────────────────────────────

export type ChatSync = {
  /** Cause réelle du dernier échec de sondage, null si le dernier tour a réussi. */
  error: string | null;
  /** Vrai si l'échec est une coupure réseau (serveur injoignable, délai). */
  offline: boolean;
  /** Vrai si le serveur répond que cet élément n'existe pas (ou plus). */
  absent: boolean;
};

export type ChatFeed<T> = {
  data: T | null;
  /** Premier chargement en cours (ni donnée ni échec pour l'instant). */
  loading: boolean;
  sync: ChatSync;
  /** Lance un tour tout de suite (après un envoi, bouton « Réessayer »). */
  refresh: () => void;
  /** Mise à jour locale (message envoyé, ticket créé) : un tour parti avant
   *  elle est ignoré, pour ne pas faire disparaître ce qu'on vient d'ajouter. */
  mutate: (update: (prev: T | null) => T | null) => void;
};

const SYNC_OK: ChatSync = { error: null, offline: false, absent: false };
const OFFLINE_KINDS = new Set(["network", "http", "timeout"]);

function jsonOf(value: unknown): string | null {
  try {
    return JSON.stringify(value);
  } catch {
    return null;
  }
}

export type ChatFeedOptions = {
  /** Faux = pas de sondage (défaut : vrai). */
  enabled?: boolean;
  /** Intervalle entre deux tours, en ms (défaut : 5 s). */
  intervalMs?: number;
  /** Action en tête du message d'échec (« Avancement non actualisé »). */
  context?: string;
};

/**
 * Charge `load` tout de suite puis toutes les `intervalMs` ms (5 s par
 * défaut), en pause pendant une partie. Une réponse identique à la
 * précédente ne provoque aucun re-rendu.
 */
export function useChatFeed<T>(
  load: (signal: AbortSignal) => Promise<T>,
  { enabled = true, intervalMs = CHAT_POLL_MS, context }: ChatFeedOptions = {},
): ChatFeed<T> {
  const [data, setData] = useState<T | null>(null);
  const [settled, setSettled] = useState(false);
  const [sync, setSync] = useState<ChatSync>(SYNC_OK);
  // Génération : incrémentée à chaque mutation locale.
  const genRef = useRef(0);
  const lastJsonRef = useRef<string | null>(null);

  const refresh = usePolling(
    async (signal) => {
      const gen = genRef.current;
      try {
        const next = await load(signal);
        if (signal.aborted || gen !== genRef.current) return;
        const json = jsonOf(next);
        if (json === null || json !== lastJsonRef.current) {
          lastJsonRef.current = json;
          setData(next);
        }
        setSync((prev) => (prev.error === null ? prev : SYNC_OK));
      } catch (err) {
        if (signal.aborted) return;
        const error = formatIpcError(err, context);
        const kind = ipcErrorKind(err) ?? "";
        const offline = OFFLINE_KINDS.has(kind);
        const absent = kind === "not_found";
        setSync((prev) =>
          prev.error === error && prev.offline === offline && prev.absent === absent ? prev : { error, offline, absent },
        );
      } finally {
        if (!signal.aborted) setSettled(true);
      }
    },
    intervalMs,
    { enabled },
  );

  const mutate = useCallback((update: (prev: T | null) => T | null) => {
    genRef.current += 1;
    lastJsonRef.current = null;
    setData((prev) => update(prev));
  }, []);

  return { data, loading: enabled && !settled, sync, refresh, mutate };
}

// ──────────────────────────────────────────────────────────
// Pièces jointes
// ──────────────────────────────────────────────────────────

/** Types acceptés par POST /v1/upload (apps/api/src/upload/upload.config.ts). */
const IMAGE_TYPES = new Set(["image/png", "image/jpeg", "image/webp", "image/gif"]);
export const IMAGE_ACCEPT = [...IMAGE_TYPES].join(",");
/** Plafond de l'API (même fichier, DEFAULT_MAX_UPLOAD_BYTES) : 8 Mo. */
const IMAGE_MAX_BYTES = 8 * 1024 * 1024;

export function isAllowedImage(file: File): boolean {
  return IMAGE_TYPES.has(file.type) && file.size < IMAGE_MAX_BYTES;
}

/** « Fichier ignoré : « x.pdf ». Seules les images… » (3 noms au plus). */
export function rejectedFilesMessage(files: File[]): string {
  const shown = files.slice(0, 3).map((f) => `«\u00a0${f.name}\u00a0»`).join(", ");
  const more = files.length > 3 ? ` et ${files.length - 3} autre${files.length > 4 ? "s" : ""}` : "";
  const head = files.length > 1 ? "Fichiers ignorés" : "Fichier ignoré";
  return `${head}\u00a0: ${shown}${more}. Seules les images PNG, JPEG, WebP ou GIF de moins de 8 Mo peuvent être jointes.`;
}

// ──────────────────────────────────────────────────────────
// Erreur et synchronisation
// ──────────────────────────────────────────────────────────

/** Une erreur dans la page : la vraie cause, « Réessayer » et la croix au besoin. */
export function InlineError({
  message,
  onRetry,
  retrying = false,
  onDismiss,
  large = false,
  className,
}: {
  message: string;
  onRetry?: () => void;
  retrying?: boolean;
  onDismiss?: () => void;
  /** Texte plus grand (en tête de page). */
  large?: boolean;
  className?: string;
}) {
  return (
    <div role="alert" className={cn("out-alerte", large && "out-alerte--large", className)}>
      <AlertTriangle aria-hidden />
      <span>{message}</span>
      {onRetry && (
        <Bouton variante="lien" onClick={onRetry} occupe={retrying}>
          Réessayer
        </Bouton>
      )}
      {onDismiss && (
        <button type="button" onClick={onDismiss} aria-label="Masquer ce message" className="out-croix">
          <X aria-hidden />
        </button>
      )}
    </div>
  );
}

/**
 * Ligne discrète quand le dernier sondage a échoué : l'état, la vraie cause et
 * « Réessayer ». `pill` (défaut) tient en pied de fil ; `block` empile pour une
 * colonne étroite (liste des tickets).
 */
export function SyncIndicator({
  sync,
  onRetry,
  variant = "pill",
  className,
}: {
  sync: ChatSync;
  onRetry: () => void;
  variant?: "pill" | "block";
  className?: string;
}) {
  if (!sync.error) return null;
  const Icone = sync.offline ? WifiOff : AlertTriangle;
  return (
    <div role="status" aria-live="polite" className={cn("out-synchro", variant === "block" && "out-synchro--bloc", className)}>
      <Icone aria-hidden />
      <b>{sync.offline ? "Hors ligne" : "Synchronisation interrompue"}, nouvel essai…</b>
      <span title={sync.error}>{sync.error}</span>
      <Bouton variante="lien" onClick={onRetry}>
        Réessayer
      </Bouton>
    </div>
  );
}

// ──────────────────────────────────────────────────────────
// Fil + réponse
// ──────────────────────────────────────────────────────────

type ChatThreadProps = {
  messages: ChatMessage[];
  /** Premier chargement en cours. */
  loading?: boolean;
  sync: ChatSync;
  onRetry: () => void;
  /** Envoie le message. Rejette en cas d'échec : l'erreur est affichée et
   *  le brouillon (texte et pièces jointes) gardé. */
  onSend: (content: string, attachmentUrls?: string[]) => Promise<void>;
  /** Petite ligne en tête du fil. */
  intro?: ReactNode;
  /** Nom affiché sur ses propres messages (« Toi »). */
  meLabel: string;
  placeholder: string;
  /** La réponse en cours et sa mise à jour, quand la page la garde pour plus tard ; sinon
   *  elle vit et disparaît avec ce fil. */
  brouillon?: readonly [Reponse, (maj: (r: Reponse) => Reponse) => void];
  /** Rien n'est attendu du joueur : « Envoyer » reste au trait tant que rien n'est écrit. */
  discret?: boolean;
  /** Remplace la réponse (ticket fermé, décision rendue). */
  closedNotice?: ReactNode;
  /** Erreurs propres à la page (suppression…), au-dessus de la réponse. */
  extra?: ReactNode;
};

/** Distance au bas du fil (px) sous laquelle on suit les nouveaux messages. */
const STICK_PX = 80;

export function ChatThread({
  messages,
  loading = false,
  sync,
  onRetry,
  onSend,
  intro,
  meLabel,
  placeholder,
  brouillon,
  discret = false,
  closedNotice,
  extra,
}: ChatThreadProps) {
  const local = useState(REPONSE_VIDE);
  const [reponse, setReponse] = brouillon ?? local;
  const { texte, pieces, envoi, erreur } = reponse;
  // Faux quand des messages sont passés sous le haut du cadre : un dégradé les y efface.
  const [enHaut, setEnHaut] = useState(true);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const zoneRef = useRef<HTMLTextAreaElement>(null);
  const listRef = useRef<HTMLDivElement>(null);
  // Vrai tant que le joueur est en bas du fil : les nouveaux messages y font
  // défiler ; s'il remonte lire l'historique, on ne le déplace pas.
  const stickRef = useRef(true);

  useLayoutEffect(() => {
    const el = listRef.current;
    if (el && stickRef.current) el.scrollTop = el.scrollHeight;
  }, [messages.length, loading, sync.error]);

  // Menu déplié, bandeau de panne, image jointe : le cadre change de taille sans
  // nouveau message, et le dernier passerait sous la réponse.
  useLayoutEffect(() => {
    const el = listRef.current;
    if (!el) return;
    const suivi = new ResizeObserver(() => {
      if (stickRef.current) el.scrollTop = el.scrollHeight;
    });
    suivi.observe(el);
    return () => suivi.disconnect();
  }, []);

  function handleScroll() {
    const el = listRef.current;
    if (!el) return;
    stickRef.current = el.scrollHeight - el.scrollTop - el.clientHeight < STICK_PX;
    setEnHaut(el.scrollTop < 8);
  }

  const setErreur = (maj: string | null | ((avant: string | null) => string)) =>
    setReponse((r) => ({ ...r, erreur: typeof maj === "function" ? maj(r.erreur) : maj }));
  const setPieces = (maj: (avant: PieceEnvoyee[]) => PieceEnvoyee[]) => setReponse((r) => ({ ...r, pieces: maj(r.pieces) }));

  const uploading = pieces.some((a) => a.uploading);

  async function uploadOne(file: File) {
    const id = `${Date.now()}-${file.name}-${Math.random().toString(36).slice(2, 8)}`;
    setPieces((prev) => [...prev, { id, name: file.name, size: file.size, uploading: true }]);
    try {
      const url = await uploadAttachment(file);
      setPieces((prev) => prev.map((a) => (a.id === id ? { ...a, url, uploading: false } : a)));
    } catch (err) {
      // Échec : on retire la pièce et on affiche la vraie cause (cumulée
      // avec les autres refus de la même sélection).
      setPieces((prev) => prev.filter((a) => a.id !== id));
      const message = formatIpcError(err, `Envoi de «\u00a0${file.name}\u00a0» impossible`);
      setErreur((prev) => (prev ? `${prev} ${message}` : message));
    }
  }

  function handlePickFiles(e: React.ChangeEvent<HTMLInputElement>) {
    const files = Array.from(e.target.files ?? []);
    e.target.value = "";
    if (files.length === 0) return;
    const rejected = files.filter((f) => !isAllowedImage(f));
    setErreur(rejected.length > 0 ? rejectedFilesMessage(rejected) : null);
    for (const f of files) if (isAllowedImage(f)) void uploadOne(f);
  }

  async function handleSend() {
    const content = texte.trim();
    if (envoi || uploading) return;
    if (!content) {
      // L'API refuse un message sans texte : une image part avec un mot.
      if (pieces.length > 0) setErreur("Écris un mot avec ton image, puis envoie.");
      zoneRef.current?.focus();
      return;
    }
    setReponse((r) => ({ ...r, envoi: true, erreur: null }));
    stickRef.current = true;
    try {
      const urls = pieces.flatMap((a) => (a.url ? [a.url] : []));
      await onSend(content, urls.length > 0 ? urls : undefined);
      setReponse(() => REPONSE_VIDE);
    } catch (err) {
      setReponse((r) => ({ ...r, envoi: false, erreur: formatIpcError(err, "Message non envoyé") }));
    }
  }

  function handleKeyDown(e: React.KeyboardEvent<HTMLTextAreaElement>) {
    if ((e.ctrlKey || e.metaKey) && e.key === "Enter") {
      e.preventDefault();
      void handleSend();
    }
  }

  return (
    <section className="out-fil" aria-label="Conversation avec le staff">
      {intro && <p className="out-fil-intro">{intro}</p>}
      {/* Focalisable : les flèches et Page précédente font défiler les messages. */}
      <div
        className={cn("out-fil-liste af-defile", !enHaut && "out-fil-liste--descendu")}
        ref={listRef}
        onScroll={handleScroll}
        role="log"
        aria-label="Messages"
        tabIndex={0}
      >
        {loading && messages.length === 0 && <Etat ton="attente">Chargement des messages…</Etat>}
        {grouper(messages).map((g) => (
          <Fragment key={g.messages[0].id}>
            {g.jour && (
              <p className="out-fil-jour">
                <time dateTime={g.messages[0].createdAt}>{g.jour}</time>
              </p>
            )}
            <GroupeDuFil messages={g.messages} meLabel={meLabel} />
          </Fragment>
        ))}
      </div>
      <SyncIndicator sync={sync} onRetry={onRetry} />
      {extra}
      <div className="out-reponse">
        {closedNotice ?? (
          <>
            {pieces.length > 0 && (
              <ul className="out-pieces af-defile" aria-label="Images jointes">
                {pieces.map((a) => (
                  <PieceJointe
                    key={a.id}
                    nom={a.name}
                    detail={a.uploading ? "envoi…" : poids(a.size)}
                    occupe={a.uploading}
                    disabled={envoi}
                    onRetirer={() => setPieces((prev) => prev.filter((x) => x.id !== a.id))}
                  />
                ))}
              </ul>
            )}
            {erreur && <InlineError message={erreur} onDismiss={() => setErreur(null)} />}
            <div className="out-reponse-ligne">
              {/* readOnly plutôt que disabled pendant l'envoi : le champ garde le
                  focus clavier, on peut enchaîner sans recliquer. */}
              <ZoneTexte
                label="Ta réponse"
                zoneRef={zoneRef}
                lignes={1}
                placeholder={placeholder}
                valeur={texte}
                onChange={(t) => setReponse((r) => ({ ...r, texte: t }))}
                onKeyDown={handleKeyDown}
                readOnly={envoi}
              />
              <input ref={fileInputRef} type="file" accept={IMAGE_ACCEPT} multiple hidden onChange={handlePickFiles} />
              <button
                type="button"
                className="out-reponse-image"
                aria-label="Joindre une image"
                title="Joindre une image (PNG, JPEG, WebP ou GIF, moins de 8 Mo)"
                disabled={envoi}
                onClick={() => fileInputRef.current?.click()}
              >
                <ImagePlus aria-hidden />
              </button>
              <Bouton
                variante="petit"
                icone={Send}
                onClick={() => void handleSend()}
                occupe={envoi}
                disabled={uploading}
                className={cn(discret && !texte.trim() && pieces.length === 0 && "out-envoi--trait")}
              >
                Envoyer
              </Bouton>
            </div>
          </>
        )}
      </div>
    </section>
  );
}

/** Une image à envoyer : son nom, son poids, et la croix pour la retirer. */
export function PieceJointe({
  nom,
  detail,
  occupe = false,
  disabled,
  onRetirer,
}: {
  nom: string;
  detail?: string;
  occupe?: boolean;
  disabled?: boolean;
  onRetirer: () => void;
}) {
  return (
    <li className="out-piece">
      {occupe ? <Loader2 className="animate-spin" aria-hidden /> : <Paperclip aria-hidden />}
      <span>{nom}</span>
      {detail && <small>{detail}</small>}
      <button type="button" className="out-croix" disabled={disabled} onClick={onRetirer} aria-label={`Retirer ${nom}`}>
        <X aria-hidden />
      </button>
    </li>
  );
}

type Groupe = {
  /** Le repère à poser au-dessus (« hier ») ; null si le jour ne change pas. */
  jour: string | null;
  messages: ChatMessage[];
};

/** Les messages qui se suivent, du même auteur et le même jour, vont ensemble. */
function grouper(messages: ChatMessage[]): Groupe[] {
  const groupes: Groupe[] = [];
  let avant: ChatMessage | null = null;
  for (const m of messages) {
    const memeJour = avant !== null && new Date(avant.createdAt).toDateString() === new Date(m.createdAt).toDateString();
    const memeAuteur =
      avant !== null && m.author !== "system" && avant.author === m.author && (m.author === "me" || avant.authorName === m.authorName);
    if (memeJour && memeAuteur) groupes[groupes.length - 1].messages.push(m);
    else groupes.push({ jour: memeJour ? null : jour(m.createdAt), messages: [m] });
    avant = m;
  }
  return groupes;
}

/** Écart à partir duquel un message regroupé montre aussi son heure. */
const HEURE_APRES_MS = 10 * 60_000;

/** Un nom, son heure, et ses bulles : à droite pour le joueur, à gauche pour le staff, avec son
 *  pavé. Un avis du serveur est une ligne au milieu. */
function GroupeDuFil({ messages, meLabel }: { messages: ChatMessage[]; meLabel: string }) {
  const [premier, ...suite] = messages;
  if (premier.author === "system") return <p className="out-message out-message--systeme">{duServeur(premier.content)}</p>;
  const staff = premier.author === "staff";
  const nom = staff ? premier.authorName : meLabel;
  let derniere = new Date(premier.createdAt).getTime();
  return (
    <article className={cn("out-message", staff && "out-message--staff")}>
      {staff && <Pave nom={nom} />}
      <p className="out-message-tete">
        {nom && <b>{nom}</b>}
        {staff && <span>Staff</span>}
        <time dateTime={premier.createdAt}>{heure(premier.createdAt)}</time>
      </p>
      <Bulle message={premier} />
      {suite.map((m) => {
        const ici = new Date(m.createdAt).getTime();
        const visible = ici - derniere >= HEURE_APRES_MS;
        if (visible) derniere = ici;
        return (
          <Fragment key={m.id}>
            {/* Le nom n'est pas répété à l'écran ; un lecteur d'écran l'entend à chaque message. */}
            <p className={cn("out-message-heure", !visible && "reborn-sr-only")}>
              <span className="reborn-sr-only">{nom ?? "Staff"}, </span>
              <time dateTime={m.createdAt}>{heure(m.createdAt)}</time>
            </p>
            <Bulle message={m} />
          </Fragment>
        );
      })}
    </article>
  );
}

function Bulle({ message }: { message: ChatMessage }) {
  return (
    <div className="out-message-bulle">
      {message.content && <p>{insecables(message.content)}</p>}
      {message.attachments.length > 0 && (
        <div className="out-message-pieces">
          {message.attachments.map((a, i) => (
            <ImageRecue key={`${a.url}-${i}`} url={a.url} />
          ))}
        </div>
      )}
    </div>
  );
}

/** Une image reçue, ouverte en grand au clic ; son nom seul si elle ne se charge pas. */
function ImageRecue({ url }: { url: string }) {
  const [absente, setAbsente] = useState(false);
  const nom = nomDuLien(url);
  return (
    <a href={url} target="_blank" rel="noreferrer" title={nom} className={absente ? "out-message-lien" : "out-message-image"}>
      {absente ? (
        <>
          <Paperclip aria-hidden />
          <span>{nom}</span>
        </>
      ) : (
        <img
          src={url}
          alt={`Image jointe\u00a0: ${nom}`}
          decoding="async"
          referrerPolicy="no-referrer"
          draggable={false}
          onError={() => setAbsente(true)}
        />
      )}
    </a>
  );
}

/** Un avis écrit par l'API : sans son émoji de tête, avec notre typographie. */
function duServeur(texte: string): string {
  return insecables(apostrophes(texte.replace(/^(?:\p{Extended_Pictographic}\uFE0F?\s*)+/u, "")));
}

function nomDuLien(url: string): string {
  try {
    const u = new URL(url);
    return u.pathname.split("/").filter(Boolean).pop() ?? u.host;
  } catch {
    return url.slice(0, 32);
  }
}

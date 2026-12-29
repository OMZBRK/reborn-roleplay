import { useCallback, useId, useLayoutEffect, useRef, useState, type ReactNode } from "react";
import { AlertTriangle, ImagePlus, Loader2, Paperclip, WifiOff, X } from "lucide-react";
import { uploadAttachment } from "../../lib/content";
import { cn } from "../../lib/cn";
import { apostrophes, formatIpcError, ipcErrorKind } from "../../lib/errors";
import { moment, poids } from "../../lib/moment";
import { insecables } from "../../lib/texte";
import { usePolling } from "../../hooks/use-polling";
import { Bouton, Etat, ZoneTexte } from "../affiches";

// Fil de discussion partagé entre les tickets (routes/Tickets.tsx) et la
// candidature (components/whitelist/Suivi.tsx) :
//   - useChatFeed : sondage toutes les 5 s via usePolling (pas de
//     chevauchement, pause pendant une partie, annulation au démontage).
//     Un échec n'est pas avalé : il remonte dans `sync`, le fil affiche une
//     ligne « Hors ligne, nouvel essai… » avec la vraie cause, et le tour
//     suivant reprend tout seul. Sert aussi aux autres données sondées de
//     ces pages (liste des tickets, avancement de la candidature).
//   - ChatThread : messages, réponse (Ctrl+Entrée), pièces jointes (images
//     envoyées dès la sélection), erreur d'envoi avec brouillon gardé.
// Styles : .out-fil*, .out-message*, .out-alerte et .out-synchro (affiches/outils.css).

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

const SYNC_OK: ChatSync = { error: null, offline: false };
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
        const offline = OFFLINE_KINDS.has(ipcErrorKind(err) ?? "");
        setSync((prev) =>
          prev.error === error && prev.offline === offline ? prev : { error, offline },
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

type LocalAttachment = {
  id: string;
  name: string;
  size: number;
  // URL publique une fois l'upload terminé (POST /v1/upload via le backend
  // Rust). Tant que `uploading` est vrai, l'envoi du message est bloqué.
  url?: string;
  uploading?: boolean;
};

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
  intro: ReactNode;
  /** Nom affiché sur ses propres messages (« Toi »). */
  meLabel: string;
  placeholder: string;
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
  closedNotice,
  extra,
}: ChatThreadProps) {
  const [draft, setDraft] = useState("");
  const [attachments, setAttachments] = useState<LocalAttachment[]>([]);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const zoneRef = useRef<HTMLTextAreaElement>(null);
  const listRef = useRef<HTMLDivElement>(null);
  const titreId = useId();
  // Vrai tant que le joueur est en bas du fil : les nouveaux messages y font
  // défiler ; s'il remonte lire l'historique, on ne le déplace pas.
  const stickRef = useRef(true);

  useLayoutEffect(() => {
    const el = listRef.current;
    if (el && stickRef.current) el.scrollTop = el.scrollHeight;
  }, [messages.length, loading, sync.error]);

  // Menu déplié, bandeau de panne, image jointe : le cadre change de taille sans
  // nouveau message, et le dernier passerait sous « Ta réponse ».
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
    if (el) stickRef.current = el.scrollHeight - el.scrollTop - el.clientHeight < STICK_PX;
  }

  const uploading = attachments.some((a) => a.uploading);

  async function uploadOne(file: File) {
    const id = `${Date.now()}-${file.name}-${Math.random().toString(36).slice(2, 8)}`;
    setAttachments((prev) => [...prev, { id, name: file.name, size: file.size, uploading: true }]);
    try {
      const url = await uploadAttachment(file);
      setAttachments((prev) => prev.map((a) => (a.id === id ? { ...a, url, uploading: false } : a)));
    } catch (err) {
      // Échec : on retire la pièce et on affiche la vraie cause (cumulée
      // avec les autres refus de la même sélection).
      setAttachments((prev) => prev.filter((a) => a.id !== id));
      const message = formatIpcError(err, `Envoi de «\u00a0${file.name}\u00a0» impossible`);
      setError((prev) => (prev ? `${prev} ${message}` : message));
    }
  }

  function handlePickFiles(e: React.ChangeEvent<HTMLInputElement>) {
    const files = Array.from(e.target.files ?? []);
    e.target.value = "";
    if (files.length === 0) return;
    const rejected = files.filter((f) => !isAllowedImage(f));
    setError(rejected.length > 0 ? rejectedFilesMessage(rejected) : null);
    for (const f of files) if (isAllowedImage(f)) void uploadOne(f);
  }

  async function handleSend() {
    const content = draft.trim();
    if (sending || uploading) return;
    if (!content) {
      zoneRef.current?.focus();
      return;
    }
    setSending(true);
    setError(null);
    stickRef.current = true;
    try {
      const urls = attachments.flatMap((a) => (a.url ? [a.url] : []));
      await onSend(content, urls.length > 0 ? urls : undefined);
      setDraft("");
      setAttachments([]);
    } catch (err) {
      setError(formatIpcError(err, "Message non envoyé"));
    } finally {
      setSending(false);
    }
  }

  function handleKeyDown(e: React.KeyboardEvent<HTMLTextAreaElement>) {
    if ((e.ctrlKey || e.metaKey) && e.key === "Enter") {
      e.preventDefault();
      void handleSend();
    }
  }

  return (
    <section className="out-fil" aria-labelledby={titreId}>
      <p id={titreId} className="out-fil-intro">
        {intro}
      </p>
      <div className="out-fil-liste af-defile" ref={listRef} onScroll={handleScroll}>
        {loading && messages.length === 0 && <Etat ton="attente">Chargement des messages…</Etat>}
        {messages.map((m) => (
          <MessageDuFil key={m.id} message={m} meLabel={meLabel} />
        ))}
      </div>
      <SyncIndicator sync={sync} onRetry={onRetry} />
      {extra}
      {closedNotice ?? (
        <div className="out-reponse">
          {/* readOnly plutôt que disabled pendant l'envoi : le champ garde le
              focus clavier, on peut enchaîner sans recliquer. */}
          <ZoneTexte
            label="Ta réponse"
            zoneRef={zoneRef}
            lignes={2}
            placeholder={placeholder}
            valeur={draft}
            onChange={setDraft}
            onKeyDown={handleKeyDown}
            readOnly={sending}
          />
          {attachments.length > 0 && (
            <ul className="out-pieces" aria-label="Images jointes">
              {attachments.map((a) => (
                <PieceJointe
                  key={a.id}
                  nom={a.name}
                  detail={a.uploading ? "envoi…" : poids(a.size)}
                  occupe={a.uploading}
                  onRetirer={() => setAttachments((prev) => prev.filter((x) => x.id !== a.id))}
                />
              ))}
            </ul>
          )}
          {error && <InlineError message={error} onDismiss={() => setError(null)} />}
          <div className="af-actions">
            <Bouton variante="petit" onClick={() => void handleSend()} occupe={sending} disabled={uploading}>
              Envoyer
            </Bouton>
            <input ref={fileInputRef} type="file" accept={IMAGE_ACCEPT} multiple hidden onChange={handlePickFiles} />
            <Bouton
              variante="lien"
              icone={ImagePlus}
              onClick={() => fileInputRef.current?.click()}
              title="PNG, JPEG, WebP ou GIF, moins de 8 Mo"
              disabled={sending}
            >
              Joindre une image
            </Bouton>
          </div>
        </div>
      )}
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

function MessageDuFil({ message, meLabel }: { message: ChatMessage; meLabel: string }) {
  if (message.author === "system") return <p className="out-message out-message--systeme">{duServeur(message.content)}</p>;
  const staff = message.author === "staff";
  const nom = message.authorName ?? "";
  return (
    <article className={cn("out-message", staff && "out-message--staff")}>
      <p className="out-message-tete">
        <b>{staff ? (nom ? `${nom}, staff` : "Staff") : meLabel}</b>
        <small>{moment(message.createdAt)}</small>
      </p>
      {message.content && <p className="out-message-texte">{insecables(message.content)}</p>}
      {message.attachments.length > 0 && (
        <p className="out-message-pieces">
          {message.attachments.map((a, i) => (
            <a key={`${a.url}-${i}`} href={a.url} target="_blank" rel="noreferrer">
              <Paperclip aria-hidden />
              <span>{nomDuLien(a.url)}</span>
            </a>
          ))}
        </p>
      )}
    </article>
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

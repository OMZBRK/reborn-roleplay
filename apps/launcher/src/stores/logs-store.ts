import { useEffect, useMemo } from "react";
import { create } from "zustand";
import {
  getLogsSnapshot,
  LOG_BUFFER_MAX,
  onLogBatch,
  type LogLevel,
  type LogLine,
  type LogStream,
} from "../lib/logs";
import { onTauriEvent, type UnlistenFn } from "../lib/tauri";

// Tampon front des logs du jeu (LOG_BUFFER_MAX lignes, les plus anciennes
// sortent en premier) + filtres de la vue Logs. Le tampon Rust reste la
// reference et collecte tout, vue ouverte ou non. Ici, on n'écoute
// game:log-batch que tant qu'une vue du journal est ouverte (ouvrirVue) : le
// reste du temps, chaque paquet réveillait la page endormie pendant la partie
// pour recopier un tableau que personne ne regardait. À l'ouverture et à
// chaque nouvelle partie, on se recale sur launcher_logs_snapshot.

/** Ligne stockee : `id` unique et croissant, pour les cles React. */
export type LogEntry = LogLine & { id: number };

export type LogStreamFilter = LogStream | "all";

type LogsState = {
  lines: LogEntry[];
  /** Le tampon du Rust a été lu depuis l'ouverture de la vue. Avant, `lines`
   *  vide ne veut pas dire que le journal l'est. */
  pret: boolean;
  /** Lignes sorties du tampon (trop anciennes) depuis le dernier vidage. */
  dropped: number;
  levels: Record<LogLevel, boolean>;
  stream: LogStreamFilter;
  query: string;
  append: (lines: LogLine[]) => void;
  /** Remplace tout le tampon (snapshot du backend). */
  replace: (lines: LogLine[]) => void;
  clear: () => void;
  /** Se recale sur le tampon du backend sans perdre les lignes recues
   *  pendant la lecture. Silencieux en cas d'echec (on garde le tampon front). */
  hydrate: () => Promise<void>;
  setLevel: (level: LogLevel, visible: boolean) => void;
  toggleLevel: (level: LogLevel) => void;
  setStream: (stream: LogStreamFilter) => void;
  setQuery: (query: string) => void;
  resetFilters: () => void;
};

const ALL_LEVELS: Record<LogLevel, boolean> = { error: true, warn: true, info: true, debug: true };

let seq = 0;
const tag = (lines: LogLine[]): LogEntry[] => lines.map((l) => ({ ...l, id: ++seq }));

// Paquets reçus pendant un hydrate() en cours (null hors hydratation), et
// generation pour qu'un snapshot perime n'ecrase pas un plus recent.
let pending: LogLine[][] | null = null;
let hydrateGen = 0;

// Dernier snapshot affiché, tant qu'un paquet qu'il contient déjà peut encore
// arriver : les paquets et la réponse à la lecture ne prennent pas le même
// chemin, l'ordre d'arrivée n'est pas garanti.
let snapshotAffiche: LogLine[] | null = null;

// Écoute en cours (null : aucune vue ouverte), et nombre de vues ouvertes.
let ecoute: Promise<UnlistenFn> | null = null;
let vues = 0;

const memeLigne = (a: LogLine, b: LogLine) => a.t === b.t && a.stream === b.stream && a.text === b.text;

/** Ce paquet est-il dans le snapshot ? Le Rust range chaque paquet d'un bloc :
 *  on cherche sa dernière ligne, puis les précédentes juste au-dessus. Un
 *  tampon plein peut avoir perdu le début du paquet. */
function contient(snapshot: LogLine[], batch: LogLine[]): boolean {
  const plein = snapshot.length >= LOG_BUFFER_MAX;
  for (let i = snapshot.length - 1; i >= 0; i--) {
    const n = Math.min(batch.length, i + 1);
    if (n < batch.length && !plein) return false;
    let k = 0;
    while (k < n && memeLigne(snapshot[i - k], batch[batch.length - 1 - k])) k++;
    if (k === n) return true;
  }
  return false;
}

export const useLogsStore = create<LogsState>((set, get) => ({
  lines: [],
  pret: false,
  dropped: 0,
  levels: { ...ALL_LEVELS },
  stream: "all",
  query: "",

  append: (incoming) => {
    if (!incoming.length) return;
    pending?.push(incoming);
    set((s) => {
      const next = s.lines.concat(tag(incoming));
      const over = next.length - LOG_BUFFER_MAX;
      return over > 0
        ? { lines: next.slice(over), dropped: s.dropped + over }
        : { lines: next };
    });
  },

  replace: (all) => {
    const over = Math.max(0, all.length - LOG_BUFFER_MAX);
    set({ lines: tag(over ? all.slice(over) : all), dropped: 0 });
  },

  clear: () => {
    pending &&= [];
    snapshotAffiche = null;
    set({ lines: [], dropped: 0 });
  },

  hydrate: async () => {
    const gen = ++hydrateGen;
    pending ??= [];
    try {
      // L'écoute d'abord : une ligne écrite entre les deux serait perdue.
      await ecoute;
      if (gen !== hydrateGen) return;
      const snapshot = await getLogsSnapshot();
      if (gen !== hydrateGen) return;
      // Backend sans tampon (commande absente ou partie pas encore lancee) :
      // on garde ce que le front a deja recu.
      if (!snapshot.length) return;
      // Les paquets arrivent dans l'ordre : ceux qui précèdent le dernier déjà
      // lu le sont aussi, ceux qui le suivent s'ajoutent.
      const received = pending ?? [];
      let lus = received.length;
      while (lus > 0 && !contient(snapshot, received[lus - 1])) lus--;
      const suite = received.slice(lus);
      get().replace(snapshot.concat(...suite));
      snapshotAffiche = suite.length ? null : snapshot;
    } catch (e) {
      console.warn("[logs] lecture du tampon du launcher impossible :", e);
    } finally {
      if (gen === hydrateGen) {
        pending = null;
        set({ pret: true });
      }
    }
  },

  setLevel: (level, visible) => set((s) => ({ levels: { ...s.levels, [level]: visible } })),
  toggleLevel: (level) => set((s) => ({ levels: { ...s.levels, [level]: !s.levels[level] } })),
  setStream: (stream) => set({ stream }),
  setQuery: (query) => set({ query }),
  resetFilters: () => set({ levels: { ...ALL_LEVELS }, stream: "all", query: "" }),
}));

/** Lignes visibles selon les filtres (niveau, flux, texte insensible a la casse). */
export function filterLogs(
  lines: readonly LogEntry[],
  levels: Record<LogLevel, boolean>,
  stream: LogStreamFilter,
  query: string,
): LogEntry[] {
  const q = query.trim().toLowerCase();
  const allLevels = levels.error && levels.warn && levels.info && levels.debug;
  if (allLevels && stream === "all" && !q) return lines as LogEntry[];
  return lines.filter(
    (l) =>
      levels[l.level] !== false &&
      (stream === "all" || l.stream === stream) &&
      (!q || l.text.toLowerCase().includes(q)),
  );
}

function ecouter(): void {
  const moi: Promise<UnlistenFn> = onLogBatch((lines) => {
    // Une écoute arrêtée avant d'être prête peut livrer un dernier paquet.
    if (ecoute !== moi || !lines.length) return;
    if (snapshotAffiche && contient(snapshotAffiche, lines)) return;
    snapshotAffiche = null;
    useLogsStore.getState().append(lines);
  }).catch((e: unknown) => {
    console.warn("[logs] écoute impossible :", e);
    return () => {};
  });
  ecoute = moi;
  void useLogsStore.getState().hydrate();
}

function arreter(): void {
  void ecoute?.then((stop) => stop());
  ecoute = null;
  hydrateGen++;
  pending = null;
  // Le Rust garde les lignes : inutile de les tenir deux fois pendant la partie.
  useLogsStore.getState().clear();
  useLogsStore.setState({ pret: false });
}

/** Tient le tampon à jour tant qu'une vue du journal est à l'écran. Renvoie de
 *  quoi la fermer (une seule fois). */
export function ouvrirVue(): () => void {
  vues++;
  if (!ecoute) ecouter();
  return () => {
    vues--;
    // Au tour suivant : passer d'une vue à l'autre ne coupe pas l'écoute.
    setTimeout(() => {
      if (!vues) arreter();
    });
  };
}

/** Lignes filtrees, recalculees seulement quand le tampon ou un filtre change. */
export function useFilteredLogs(): LogEntry[] {
  useEffect(ouvrirVue, []);
  const lines = useLogsStore((s) => s.lines);
  const levels = useLogsStore((s) => s.levels);
  const stream = useLogsStore((s) => s.stream);
  const query = useLogsStore((s) => s.query);
  return useMemo(() => filterLogs(lines, levels, stream, query), [lines, levels, stream, query]);
}

/** Nombre de lignes par niveau dans le tampon (badges des filtres). */
export function useLogCounts(): Record<LogLevel, number> {
  useEffect(ouvrirVue, []);
  const lines = useLogsStore((s) => s.lines);
  return useMemo(() => {
    const c: Record<LogLevel, number> = { error: 0, warn: 0, info: 0, debug: 0 };
    for (const l of lines) c[l.level] = (c[l.level] ?? 0) + 1;
    return c;
  }, [lines]);
}

/**
 * Suit les nouvelles parties, pour une vue du journal déjà ouverte à leur
 * début. Appele par initGameStore() ; renvoie la fonction d'arret.
 */
export function initLogsFeed(): () => void {
  const abonnement = onTauriEvent("game:started", () => {
    if (!ecoute) return;
    // Nouvelle partie : tampon vide. game.rs vide le sien au spawn et
    // emet game:started avant le premier paquet de la partie, donc tout
    // ce que le front tient encore vient de la precedente (une marge de
    // temps ne retenait que ses dernieres lignes, crash compris). Puis on
    // se recale sur le backend : un tampon front vide laisse hydrate()
    // prendre le snapshot, ou les lignes recues pendant sa lecture.
    const st = useLogsStore.getState();
    st.clear();
    void st.hydrate();
  }).catch((e: unknown) => {
    console.warn("[logs] écoute impossible :", e);
    return () => {};
  });
  return () => void abonnement.then((stop) => stop());
}

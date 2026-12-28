import { useCallback, useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { Heart, RefreshCw } from "lucide-react";
import { fetchShotFeed, processPendingShares, toggleShotLike, type ShotView } from "../lib/screenshots";
import { formatIpcError } from "../lib/errors";
import { moment } from "../lib/moment";
import { Bouton, Etat, Message } from "../components/affiches";
import { InlineError } from "../components/chat/ChatThread";
import { Visionneuse } from "../components/screenshots/Visionneuse";

// Communauté : les captures partagées par les joueurs (POST /v1/shots depuis
// la galerie). Données par les commandes Tauri shots_feed et shots_toggle_like
// (le launcher tient la session). Pagination par curseur, « J'aime » tout de
// suite à l'écran. Toute erreur affiche sa vraie cause : page d'erreur au
// chargement, ligne dans la page ensuite, sans perdre ce qui est affiché.

const AVIS_MS = 6000;

export function Feed({ zoneBoutons }: { zoneBoutons: HTMLElement | null }) {
  const [items, setItems] = useState<ShotView[]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [moreError, setMoreError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [ouverte, setOuverte] = useState<string | null>(null);
  const likeInFlight = useRef<Set<string>>(new Set());
  const noticeTimer = useRef<number | undefined>(undefined);

  const showNotice = useCallback((msg: string) => {
    setNotice(msg);
    window.clearTimeout(noticeTimer.current);
    noticeTimer.current = window.setTimeout(() => setNotice(null), AVIS_MS);
  }, []);
  useEffect(() => () => window.clearTimeout(noticeTimer.current), []);

  const load = useCallback(
    async (reset: boolean) => {
      if (reset) {
        setLoading(true);
        setError(null);
        setMoreError(null);
        // Publie d'abord les partages mis en file depuis le jeu : un échec
        // n'empêche pas d'afficher le fil, mais il est signalé.
        try {
          const { failed } = await processPendingShares();
          if (failed > 0) {
            showNotice(
              failed > 1
                ? `${failed} captures partagées depuis le jeu n’ont pas pu être publiées\u00a0: réessaie avec «\u00a0Actualiser\u00a0».`
                : "1 capture partagée depuis le jeu n’a pas pu être publiée\u00a0: réessaie avec «\u00a0Actualiser\u00a0».",
            );
          }
        } catch (e) {
          showNotice(formatIpcError(e, "Les partages faits en jeu n’ont pas pu être publiés"));
        }
      } else {
        setLoadingMore(true);
        setMoreError(null);
      }
      try {
        const feed = await fetchShotFeed(reset ? undefined : (cursor ?? undefined));
        setItems((prev) => (reset ? feed.items : [...prev, ...feed.items]));
        setCursor(feed.nextCursor);
      } catch (e) {
        if (reset) setError(formatIpcError(e));
        else setMoreError(formatIpcError(e, "Impossible de charger la suite"));
      } finally {
        setLoading(false);
        setLoadingMore(false);
      }
    },
    [cursor, showNotice],
  );

  useEffect(() => {
    void load(true);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  function applyLike(id: string, likedByMe: boolean, likeCount: number) {
    setItems((prev) => prev.map((s) => (s.id === id ? { ...s, likedByMe, likeCount } : s)));
  }

  async function onLike(shot: ShotView) {
    if (likeInFlight.current.has(shot.id)) return;
    likeInFlight.current.add(shot.id);
    applyLike(shot.id, !shot.likedByMe, shot.likeCount + (shot.likedByMe ? -1 : 1));
    try {
      const res = await toggleShotLike(shot.id);
      applyLike(shot.id, res.liked, res.likeCount);
    } catch (e) {
      applyLike(shot.id, shot.likedByMe, shot.likeCount); // on revient en arrière
      showNotice(formatIpcError(e, `Impossible ${shot.likedByMe ? "de retirer" : "d’enregistrer"} ton J’aime`));
    } finally {
      likeInFlight.current.delete(shot.id);
    }
  }

  const shot = items.find((s) => s.id === ouverte) ?? null;
  function avancer(pas: number) {
    const i = items.findIndex((s) => s.id === ouverte);
    if (i >= 0) setOuverte(items[(i + pas + items.length) % items.length].id);
  }

  let contenu;
  if (items.length === 0) {
    contenu = loading ? (
      <Etat ton="attente">Chargement des captures…</Etat>
    ) : error ? (
      <Message
        erreur
        titre="Les captures de la communauté ne se chargent pas"
        actions={
          <Bouton icone={RefreshCw} onClick={() => void load(true)}>
            Réessayer
          </Bouton>
        }
      >
        {error}
      </Message>
    ) : (
      <Message titre="Aucune capture partagée pour l’instant">
        Sois le premier{"\u00a0"}: ouvre une de tes captures et partage-la.
      </Message>
    );
  } else {
    contenu = (
      <>
        <ul className="out-mur out-mur--partage" aria-busy={loading || undefined}>
          {items.map((s) => (
            <li key={s.id}>
              <button
                type="button"
                className="out-vignette-image"
                aria-label={`Agrandir la capture de ${s.author.name}`}
                onClick={() => setOuverte(s.id)}
              >
                <img src={s.url} alt={s.caption ?? ""} loading="lazy" decoding="async" />
              </button>
              <div className="out-partage">
                <Auteur shot={s} />
                <Jaime shot={s} onLike={onLike} />
              </div>
              {s.caption && <p className="out-partage-mot">{s.caption}</p>}
            </li>
          ))}
        </ul>
        {moreError && <InlineError message={moreError} />}
        {cursor && (
          <Bouton className="out-suite" occupe={loadingMore} onClick={() => void load(false)}>
            {moreError ? "Réessayer" : "Voir la suite"}
          </Bouton>
        )}
      </>
    );
  }

  return (
    <div className="out-communaute">
      {zoneBoutons &&
        createPortal(
          <Bouton icone={RefreshCw} occupe={loading} onClick={() => void load(true)}>
            Actualiser
          </Bouton>,
          zoneBoutons,
        )}
      {notice && !shot && <InlineError message={notice} onDismiss={() => setNotice(null)} />}
      {error && items.length > 0 && (
        <InlineError message={`Les captures affichées datent du dernier chargement. ${error}`} />
      )}
      {contenu}

      {shot && (
        <Visionneuse
          etiquette={`Capture de ${shot.author.name}`}
          src={shot.url}
          alt={shot.caption ?? `Capture de ${shot.author.name}`}
          onFermer={() => setOuverte(null)}
          onAvancer={items.length > 1 ? avancer : undefined}
        >
          <div className="out-vue-texte out-vue-texte--large">
            <Auteur shot={shot} />
            {shot.caption && <p className="out-partage-mot">{shot.caption}</p>}
          </div>
          {notice && <InlineError message={notice} onDismiss={() => setNotice(null)} />}
          <Jaime shot={shot} onLike={onLike} />
        </Visionneuse>
      )}
    </div>
  );
}

function Auteur({ shot }: { shot: ShotView }) {
  const { name, avatarUrl } = shot.author;
  return (
    <p className="out-auteur">
      <span className="out-auteur-tete" aria-hidden>
        {avatarUrl ? <img src={avatarUrl} alt="" loading="lazy" /> : name.charAt(0).toUpperCase()}
      </span>
      <b>{name}</b>
      <small>{moment(shot.createdAt)}</small>
    </p>
  );
}

function Jaime({ shot, onLike }: { shot: ShotView; onLike: (s: ShotView) => Promise<void> }) {
  return (
    <button
      type="button"
      className="out-mot"
      onClick={() => void onLike(shot)}
      aria-pressed={shot.likedByMe}
      aria-label={`J’aime, ${shot.likeCount}`}
      title={shot.likedByMe ? "Retirer ton J’aime" : "J’aime"}
    >
      <Heart aria-hidden />
      {shot.likeCount}
    </button>
  );
}

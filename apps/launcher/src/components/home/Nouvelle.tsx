import { useCallback, useEffect, useRef, useState } from "react";
import { Link } from "react-router";
import decor from "../../assets/affiches/vue_hokage.webp";
import { fetchPatchnotes, plusRecente, type PatchNoteSummary } from "../../lib/content";
import { formatIpcError } from "../../lib/errors";
import { useBadgesStore } from "../../stores/badges-store";
import { Bouton } from "../affiches";

type Etat = { kind: "chargement" } | { kind: "erreur"; message: string } | { kind: "ok"; note: PatchNoteSummary | null };

const JOUR = new Intl.DateTimeFormat("fr-FR", { day: "numeric", month: "long" });

/** L'image de la note ; un décor de Konoha si elle n'en a pas, ou si elle ne se charge pas. */
function Vue({ src }: { src: string | null }) {
  const [perdue, setPerdue] = useState<string | null>(null);
  return (
    <img
      className="acc-vue"
      src={src && src !== perdue ? src : decor}
      alt=""
      width={96}
      height={117}
      decoding="async"
      draggable={false}
      onError={() => setPerdue(src)}
    />
  );
}

/** Une seule nouvelle sur l'accueil : la dernière patch note publiée. */
export function Nouvelle() {
  const [etat, setEtat] = useState<Etat>({ kind: "chargement" });
  const nouveau = useBadgesStore((s) => (s.badges?.unreadPatchnotes ?? 0) > 0);
  const vivant = useRef(true);

  const lire = useCallback(() => {
    setEtat({ kind: "chargement" });
    fetchPatchnotes(1, 10)
      .then((r) => vivant.current && setEtat({ kind: "ok", note: plusRecente(r?.items ?? []) ?? null }))
      .catch(
        (e: unknown) =>
          vivant.current && setEtat({ kind: "erreur", message: formatIpcError(e) }),
      );
  }, []);

  useEffect(() => {
    vivant.current = true;
    lire();
    return () => {
      vivant.current = false;
    };
  }, [lire]);

  if (etat.kind === "chargement") {
    return (
      <div className="acc-nouvelle acc-nouvelle--attente" role="status">
        <Vue src={null} />
        <span>
          <small>Patch Notes</small>
          <strong>Un instant…</strong>
        </span>
      </div>
    );
  }
  if (etat.kind === "erreur") {
    return (
      <div className="acc-nouvelle" role="alert">
        <Vue src={null} />
        <span>
          <small>Dernière nouvelle indisponible</small>
          <em data-long title={etat.message}>{etat.message}</em>
          <Bouton variante="lien" onClick={lire}>
            Réessayer
          </Bouton>
        </span>
      </div>
    );
  }
  const { note } = etat;
  if (!note) {
    return (
      <div className="acc-nouvelle">
        <Vue src={null} />
        <span>
          <small>Patch Notes</small>
          <strong>Rien de publié</strong>
          <em>La prochaine nouvelle s’affichera ici.</em>
        </span>
      </div>
    );
  }
  return (
    <Link to={`/patchnotes?note=${encodeURIComponent(note.id)}`} draggable={false} className="acc-nouvelle">
      <Vue src={note.thumbnail} />
      <span>
        <small>
          {nouveau ? "Nouveau" : `Patch ${note.version}`}, {JOUR.format(new Date(note.publishedAt))}
        </small>
        <strong data-long={note.title.length > 24 || undefined}>{note.title}</strong>
        <em>{note.excerpt}</em>
      </span>
    </Link>
  );
}

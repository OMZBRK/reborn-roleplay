import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState, type ReactNode, type RefObject } from "react";
import { useSearchParams } from "react-router";
import { ChevronDown, RotateCw } from "lucide-react";
import { Bande, Bouton, Etat, Message } from "../components/affiches";
import { Markdown } from "../components/Markdown";
import { cn } from "../lib/cn";
import decor from "../assets/affiches/vue_hokage.webp";
import {
  debutDeNote,
  fetchPatchnote,
  fetchPatchnotes,
  plusRecente,
  type PatchNoteDetail,
  type PatchNoteSummary,
} from "../lib/content";
import { formatIpcError } from "../lib/errors";
import { remonter } from "../lib/remonter";
import { useBadgesStore } from "../stores/badges-store";

// Historique des mises à jour (GET /v1/patchnotes via patchnotes_list / patchnotes_detail).
// La note la plus récente est en grand : son texte sous le titre, à côté de l'image, puis en
// entier d'un clic. Un clic sur une note du bas la met à sa place, en entier
// (/patchnotes?note=<id>). Chaque erreur affiche la cause renvoyée par le
// launcher (API injoignable, session expirée…) et un bouton Réessayer.

/** Une grande note et trois rangées de trois. */
const PAR_PAGE = 10;
/** Un titre plus long s'écrit plus petit, pour laisser la place au texte. */
const TITRE_LONG = 34;
/** Hauteur montrée d'une longue note sans image, avant « Lire en entier ». */
const HAUTEUR_REPLIEE = 330;

const DATE_LONGUE = new Intl.DateTimeFormat("fr-FR", { day: "numeric", month: "long", year: "numeric" });
const DATE_COURTE = new Intl.DateTimeFormat("fr-FR", { day: "numeric", month: "long" });

function dateDe(iso: string, longue = false): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  return (longue || d.getFullYear() !== new Date().getFullYear() ? DATE_LONGUE : DATE_COURTE).format(d);
}

export function Patchnotes() {
  const [params, setParams] = useSearchParams();
  const demandee = params.get("note");
  const [notes, setNotes] = useState<PatchNoteSummary[] | null>(null);
  const [total, setTotal] = useState(0);
  const [pages, setPages] = useState(0);
  const [erreurListe, setErreurListe] = useState<string | null>(null);
  const [chargeListe, setChargeListe] = useState(true);
  const [details, setDetails] = useState<Record<string, PatchNoteDetail>>({});
  const [erreurNote, setErreurNote] = useState<{ id: string; message: string } | null>(null);
  // Seule la dernière requête compte (double clic, Réessayer pendant un chargement, page
  // quittée en cours de route).
  const demandeListe = useRef(0);
  const demandeNote = useRef(0);
  const page = useRef<HTMLDivElement>(null);
  const titre = useRef<HTMLHeadingElement>(null);

  // Ouvrir la page = marquer les patch notes comme lus (efface la pastille).
  useEffect(() => {
    void useBadgesStore.getState().markRead("patchnotes");
  }, []);

  const chargerListe = useCallback(async (numero: number) => {
    const demande = ++demandeListe.current;
    setChargeListe(true);
    setErreurListe(null);
    try {
      const res = await fetchPatchnotes(numero, PAR_PAGE);
      if (demande !== demandeListe.current) return;
      setTotal(res.total);
      setPages(numero);
      setNotes((avant) => {
        // Une note publiée entre deux pages décale la suite : jamais deux fois la même.
        const connues = new Set(numero === 1 ? [] : avant?.map((n) => n.id));
        return [...(numero === 1 ? [] : (avant ?? [])), ...res.items.filter((n) => !connues.has(n.id))];
      });
    } catch (err) {
      if (demande === demandeListe.current) {
        setErreurListe(formatIpcError(err));
      }
    } finally {
      if (demande === demandeListe.current) setChargeListe(false);
    }
  }, []);

  useEffect(() => {
    void chargerListe(1);
    return () => {
      // Page quittée : les réponses en vol sont ignorées.
      demandeListe.current += 1;
      demandeNote.current += 1;
    };
  }, [chargerListe]);

  const chargerNote = useCallback(async (id: string) => {
    const demande = ++demandeNote.current;
    setErreurNote(null);
    try {
      const detail = await fetchPatchnote(id);
      if (demande === demandeNote.current) setDetails((d) => ({ ...d, [id]: detail }));
    } catch (err) {
      if (demande === demandeNote.current) {
        setErreurNote({ id, message: formatIpcError(err, "Impossible d’ouvrir cette note") });
      }
    }
  }, []);

  const derniere = useMemo(() => plusRecente(notes ?? [])?.id, [notes]);
  const enGrand = demandee ?? derniere;
  const chargee = !!enGrand && enGrand in details;
  useEffect(() => {
    if (enGrand && !chargee) void chargerNote(enGrand);
  }, [enGrand, chargee, chargerNote]);

  // Une note du bas prend la grande place : on remonte, et le clavier la suit.
  const suivre = useRef(false);
  function ouvrir(id: string) {
    suivre.current = true;
    setParams({ note: id }, { replace: true });
    remonter(page.current);
  }
  useEffect(() => {
    if (!suivre.current) return;
    suivre.current = false;
    titre.current?.focus({ preventScroll: true });
  }, [enGrand]);

  const note = enGrand ? (details[enGrand] ?? notes?.find((n) => n.id === enGrand)) : undefined;
  const autres = notes?.filter((n) => n.id !== enGrand) ?? [];
  const erreurIci = erreurNote && erreurNote.id === enGrand ? erreurNote.message : null;

  return (
    <div ref={page} className="lec-notes">
      <Bande titre="Patch Notes" photo="patch" mascotte="nuage" />

      {notes === null ? (
        <div className="lec-etat">
          {erreurListe ? (
            <Message
              erreur
              pose={null}
              titre="Les patch notes ne sont pas arrivés"
              actions={
                <Bouton icone={RotateCw} occupe={chargeListe} onClick={() => void chargerListe(1)}>
                  Réessayer
                </Bouton>
              }
            >
              {erreurListe}
            </Message>
          ) : (
            <Etat ton="attente">Chargement des patch notes…</Etat>
          )}
        </div>
      ) : !enGrand ? (
        <div className="lec-etat">
          <Message pose={null} titre="Aucun patch note pour l’instant">
            Les prochaines mises à jour du jeu et du launcher seront ici.
          </Message>
        </div>
      ) : (
        <>
          <GrandeNote
            key={enGrand}
            refTitre={titre}
            note={note}
            contenu={enGrand ? details[enGrand]?.content : undefined}
            entiere={!!demandee}
            erreur={erreurIci}
            onReessayer={() => enGrand && void chargerNote(enGrand)}
          />

          {autres.length > 0 && (
            <section className="lec-anciennes" aria-label="Autres patch notes">
              {autres.map((n) => (
                <Ancienne key={n.id} note={n} onOuvrir={() => ouvrir(n.id)} />
              ))}
            </section>
          )}

          {/* La page suivante ; une erreur ici n'efface pas ce qui est déjà lu. */}
          {(pages * PAR_PAGE < total || erreurListe) && (
            <div className="lec-suite">
              {erreurListe && <Etat ton="erreur">La suite n’est pas arrivée. {erreurListe}</Etat>}
              <Bouton
                icone={erreurListe ? RotateCw : ChevronDown}
                occupe={chargeListe}
                onClick={() => void chargerListe(pages + 1)}
              >
                {erreurListe ? "Réessayer" : "Notes plus anciennes"}
              </Bouton>
            </div>
          )}
        </>
      )}
    </div>
  );
}

type PropsGrande = {
  refTitre: RefObject<HTMLHeadingElement | null>;
  note: PatchNoteSummary | undefined;
  /** Le texte complet, une fois arrivé. */
  contenu: string | undefined;
  /** Ouverte par un clic : montrée en entier tout de suite. */
  entiere: boolean;
  erreur: string | null;
  onReessayer: () => void;
};

function GrandeNote({ refTitre, note, contenu, entiere, erreur, onReessayer }: PropsGrande) {
  const [sansImage, setSansImage] = useState(false);
  const [ouverte, setOuverte] = useState(entiere);
  const image = sansImage ? null : (note?.thumbnail ?? null);
  // Repliée, avec une image : le texte tient à sa gauche. Sinon il prend la grande colonne.
  const cote = image !== null && !ouverte;
  const titre = note?.title ?? "Patch note";

  const texte = erreur ? (
    <div className="lec-note-erreur">
      <Etat ton="erreur">{erreur}</Etat>
      <Bouton icone={RotateCw} onClick={onReessayer}>
        Réessayer
      </Bouton>
    </div>
  ) : contenu === undefined ? (
    <div aria-busy>
      {note && <p className="lec-extrait">{debutDeNote(note)}</p>}
      {!note && <Etat ton="attente">Ouverture de la note…</Etat>}
    </div>
  ) : (
    <Repliable
      ouverte={ouverte}
      hauteur={cote ? null : HAUTEUR_REPLIEE}
      onOuvrir={() => {
        setOuverte(true);
        // Le bouton disparaît : le clavier repart du titre.
        refTitre.current?.focus({ preventScroll: true });
      }}
    >
      <Markdown lecture decalage={1} content={contenu} />
    </Repliable>
  );

  return (
    <article className={cn("lec-note", cote && "lec-note--cote")}>
      <header className="lec-entre">
        {note && (
          <small className="af-petit">
            {[note.version, dateDe(note.publishedAt, true), note.pinned && "épinglée"].filter(Boolean).join(", ")}
          </small>
        )}
        <h2 ref={refTitre} tabIndex={-1} data-long={titre.length > TITRE_LONG || undefined}>
          {titre}
        </h2>
        {cote && texte}
      </header>
      <div>
        {image && (
          <img className="lec-note-image" src={image} alt="" decoding="async" draggable={false} onError={() => setSansImage(true)} />
        )}
        {!cote && texte}
      </div>
    </article>
  );
}

type PropsRepliable = {
  ouverte: boolean;
  /** Hauteur montrée ; null : celle que la mise en page laisse, à côté de l'image. */
  hauteur: number | null;
  onOuvrir: () => void;
  children: ReactNode;
};

/** Une longue note s'arrête avant la fin de l'écran, pour laisser voir les précédentes. */
function Repliable({ ouverte, hauteur, onOuvrir, children }: PropsRepliable) {
  const boite = useRef<HTMLDivElement>(null);
  const [depasse, setDepasse] = useState(false);
  const repliee = depasse && !ouverte;

  useLayoutEffect(() => {
    const el = boite.current;
    const dedans = el?.firstElementChild;
    if (!el || !dedans) return;
    // Une marge : on ne replie pas pour cacher deux lignes.
    const mesurer = () => setDepasse(el.scrollHeight > (hauteur === null ? el.clientHeight + 2 : hauteur + 80));
    mesurer();
    const suivi = new ResizeObserver(mesurer);
    suivi.observe(dedans);
    return () => suivi.disconnect();
  }, [hauteur]);

  return (
    <>
      <div
        ref={boite}
        className="lec-repliable"
        data-repliee={repliee || undefined}
        style={repliee && hauteur !== null ? { maxHeight: hauteur } : undefined}
      >
        {children}
      </div>
      {repliee && (
        <Bouton icone={ChevronDown} className="lec-ouvrir" onClick={onOuvrir}>
          Lire en entier
        </Bouton>
      )}
    </>
  );
}

function Ancienne({ note, onOuvrir }: { note: PatchNoteSummary; onOuvrir: () => void }) {
  const [sansImage, setSansImage] = useState(false);
  const image = sansImage ? null : note.thumbnail;
  return (
    <button type="button" className="lec-ancienne" title={note.title} onClick={onOuvrir}>
      {/* Sans image, un décor de Konoha : les trois notes gardent la même forme. */}
      <img src={image ?? decor} alt="" loading="lazy" decoding="async" draggable={false} onError={() => setSansImage(true)} />
      <span>
        <small className="af-petit">{[dateDe(note.publishedAt), note.pinned && "épinglée"].filter(Boolean).join(", ")}</small>
        <strong>{note.title}</strong>
      </span>
    </button>
  );
}

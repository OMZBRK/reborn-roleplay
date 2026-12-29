import { useCallback, useEffect, useRef, useState, type RefObject } from "react";
import { useSearchParams } from "react-router";
import { ChevronDown, Loader2, Pin, RotateCw } from "lucide-react";
import { Bande, Bouton, Etat, Message, Modale, PiedDecor } from "../components/affiches";
import { Markdown } from "../components/Markdown";
import { cn } from "../lib/cn";
import { debutDeNote, fetchPatchnote, fetchPatchnotes, type PatchNoteDetail, type PatchNoteSummary } from "../lib/content";
import { formatIpcError } from "../lib/errors";
import { useBadgesStore } from "../stores/badges-store";

// Historique des mises à jour (GET /v1/patchnotes via patchnotes_list / patchnotes_detail).
// Une grille de cartes de même taille ; un clic ouvre la note en entier dans une fenêtre.
// L'adresse dit quelle note est ouverte (/patchnotes?note=<id>, lien de l'accueil) : fermer
// retire le paramètre. Chaque erreur affiche la cause renvoyée par le launcher (API
// injoignable, session expirée…) et un bouton Réessayer.

/** Quatre rangées de trois. */
const PAR_PAGE = 12;
/** Dans la fenêtre, un titre plus long s'écrit plus petit : il ne défile pas avec le texte. */
const TITRE_LONG = 70;

const DATE = new Intl.DateTimeFormat("fr-FR", { day: "numeric", month: "long", year: "numeric" });

function dateDe(iso: string): string {
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? "" : DATE.format(d);
}

/** « 0.5.0 » s'écrit « v0.5.0 » ; une version nommée reste telle quelle. */
const versionDe = ({ version }: PatchNoteSummary) => (/^\d/.test(version) ? `v${version}` : version);

const idCarte = (id: string) => `note-${id}`;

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
  const [enRoute, setEnRoute] = useState<string | null>(null);
  // Seule la dernière requête compte (double clic, Réessayer pendant un chargement, page
  // quittée en cours de route).
  const demandeListe = useRef(0);
  const demandeNote = useRef(0);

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
      if (demande === demandeListe.current) setErreurListe(formatIpcError(err));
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

  // Le bouton « Notes plus anciennes » peut disparaître : le clavier passe à la première
  // carte arrivée.
  const suite = useRef<number | null>(null);
  useEffect(() => {
    const premiere = suite.current === null ? undefined : notes?.[suite.current];
    if (!premiere) return;
    suite.current = null;
    document.getElementById(idCarte(premiere.id))?.focus();
  }, [notes]);

  // La suite n'arrive pas : le bouton, éteint pendant l'attente, reprend le focus.
  const boutonSuite = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    if (erreurListe && document.activeElement === document.body) boutonSuite.current?.focus({ preventScroll: true });
  }, [erreurListe]);

  const chargerNote = useCallback(async (id: string) => {
    const demande = ++demandeNote.current;
    setEnRoute(id);
    try {
      const detail = await fetchPatchnote(id);
      if (demande === demandeNote.current) setDetails((d) => ({ ...d, [id]: detail }));
    } catch (err) {
      if (demande === demandeNote.current) {
        setErreurNote({ id, message: formatIpcError(err, "Impossible d’ouvrir cette note") });
      }
    } finally {
      if (demande === demandeNote.current) setEnRoute(null);
    }
  }, []);

  const note = demandee ? details[demandee] : undefined;
  const chargee = note !== undefined;
  useEffect(() => {
    if (demandee && !chargee) void chargerNote(demandee);
  }, [demandee, chargee, chargerNote]);

  // La note prend le focus dès que son texte est là : les flèches la font défiler.
  const texte = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (chargee) texte.current?.focus({ preventScroll: true });
  }, [chargee]);

  function fermer() {
    demandeNote.current += 1;
    setEnRoute(null);
    setErreurNote(null);
    setParams(
      (p) => {
        p.delete("note");
        return p;
      },
      { replace: true },
    );
  }

  // Fenêtre fermée : le clavier revient à la carte, même ouverte depuis l'accueil ou sur
  // Mac, où un clic ne donne pas le focus à un bouton.
  const lue = useRef<string | null>(null);
  useEffect(() => {
    if (demandee) {
      lue.current = demandee;
      return;
    }
    const carte = lue.current && document.getElementById(idCarte(lue.current));
    lue.current = null;
    if (carte && document.activeElement !== carte) carte.focus();
  }, [demandee]);

  const resume = note ?? notes?.find((n) => n.id === demandee);
  const erreurIci = !note && erreurNote?.id === demandee ? erreurNote?.message : undefined;

  return (
    <>
      <PiedDecor decor="arene" />
      <Bande titre="Patch Notes" photo="patch" mascotte="nuage" />

      <div className="lec-notes">
        <p className="lec-notes-mot">L’historique des mises à jour du launcher et du serveur.</p>
        <p role="status" className="reborn-sr-only">
          {enRoute && "Ouverture de la note…"}
        </p>

        {notes === null ? (
          erreurListe ? (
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
          )
        ) : notes.length === 0 ? (
          <Message pose={null} titre="Aucun patch note pour l’instant">
            Les prochaines mises à jour du jeu et du launcher seront ici.
          </Message>
        ) : (
          <>
            <ul className="lec-notes-grille">
              {notes.map((n) => (
                <li key={n.id}>
                  <Carte
                    note={n}
                    enRoute={enRoute === n.id}
                    onOuvrir={() => setParams({ note: n.id }, { replace: true })}
                  />
                </li>
              ))}
            </ul>

            {/* La page suivante ; une erreur ici n'efface pas ce qui est déjà lu. */}
            {(pages * PAR_PAGE < total || erreurListe) && (
              <div className="lec-notes-suite">
                <Bouton
                  ref={boutonSuite}
                  icone={erreurListe ? RotateCw : ChevronDown}
                  occupe={chargeListe}
                  onClick={() => {
                    suite.current = notes.length;
                    void chargerListe(pages + 1);
                  }}
                >
                  {erreurListe ? "Réessayer" : "Notes plus anciennes"}
                </Bouton>
                {/* À côté du bouton : dessus, le message le pousserait sous le bas de la fenêtre. */}
                {erreurListe && <Etat ton="erreur">La suite n’est pas arrivée. {erreurListe}</Etat>}
              </div>
            )}
          </>
        )}
      </div>

      {/* Elle s'ouvre avec son texte, ou avec l'erreur : pas de fenêtre vide qui grandit. */}
      <Modale
        ouverte={chargee || erreurIci !== undefined}
        onFermer={fermer}
        large
        className={cn("lec-note-ouverte", (resume?.title.length ?? 0) > TITRE_LONG && "lec-note-ouverte--long")}
        titre={
          <>
            {resume && <small>{[versionDe(resume), dateDe(resume.publishedAt)].filter(Boolean).join(", ")}</small>}
            {resume?.title ?? "Patch note"}
          </>
        }
        actions={
          erreurIci !== undefined && (
            <Bouton icone={RotateCw} occupe={enRoute !== null} onClick={() => demandee && void chargerNote(demandee)}>
              Réessayer
            </Bouton>
          )
        }
      >
        {note ? <Contenu key={note.id} note={note} refTexte={texte} /> : <Etat ton="erreur">{erreurIci}</Etat>}
      </Modale>
    </>
  );
}

function Carte({ note, enRoute, onOuvrir }: { note: PatchNoteSummary; enRoute: boolean; onOuvrir: () => void }) {
  const debut = debutDeNote(note);
  const date = dateDe(note.publishedAt);
  return (
    <button
      type="button"
      id={idCarte(note.id)}
      className="lec-note"
      aria-haspopup="dialog"
      aria-busy={enRoute || undefined}
      onClick={onOuvrir}
    >
      <span className="lec-note-tete">
        <span>{versionDe(note)}</span>
        {enRoute ? (
          <Loader2 className="animate-spin" aria-hidden />
        ) : (
          note.pinned && (
            <b>
              <Pin aria-hidden />
              Épinglé
            </b>
          )
        )}
      </span>
      <strong>{note.title}</strong>
      {debut && <span className="lec-note-debut">{debut}</span>}
      {date && <span className="lec-note-date">Publié le {date}</span>}
    </button>
  );
}

/** La note en entier : son image s'il y en a une, puis son texte. */
function Contenu({ note, refTexte }: { note: PatchNoteDetail; refTexte: RefObject<HTMLDivElement | null> }) {
  const [sansImage, setSansImage] = useState(false);
  return (
    <div ref={refTexte} role="document" tabIndex={0} className="lec-note-texte">
      {note.thumbnail && !sansImage && (
        <img src={note.thumbnail} alt="" decoding="async" draggable={false} onError={() => setSansImage(true)} />
      )}
      <Markdown lecture decalage={1} content={note.content} />
    </div>
  );
}

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { FolderOpen, RefreshCw, Trash2, X } from "lucide-react";
import {
  listMods,
  listOptionalMods,
  openInstallDir,
  purgeIncompatibleMods,
  setModPref,
  type ModEntry,
  type OptionalMod,
} from "../lib/launcher";
import { formatIpcError } from "../lib/errors";
import { compte, poids } from "../lib/moment";
import { useTauriEvent } from "../hooks/use-tauri-event";
import { Bascule, Bouton, Etat, Message, PageTravail, Rang, Recherche } from "../components/affiches";
import { InlineError } from "../components/chat/ChatThread";
import { ficheMod } from "../components/mods/noms";
import { isStaffRole, useAuthStore } from "../stores/auth-store";
import { useGameRunning } from "../stores/game-store";

// Mods et Shaders : une ligne par mod. La liste vient du vrai dossier mods/
// (listMods lit fabric.mod.json) ; les mods au choix viennent du manifeste du
// serveur (listOptionalMods), et leur bascule est appliquée au prochain
// « Jouer » : le launcher télécharge ou retire le fichier.
//
//   - à l'arrivée : listMods() et listOptionalMods()
//   - évènement mods:purged (retrait au lancement ou à la vérification) : relecture
//   - « Retirer les mods incompatibles » : purgeIncompatibleMods() puis
//     relecture ; refusé par le Rust pendant une partie (bouton éteint).

/** Le texte du bouton, cité tel quel par les messages du Rust (diagnostics.rs). */
const RETIRER = "Retirer les mods incompatibles";

// Mods au choix réservés au staff : simple filtre d'AFFICHAGE. Axiom sans
// permission sur le serveur ne peut rien casser, on évite juste de le proposer.
const RESERVES_AU_STAFF = ["Axiom"];

export function Mods() {
  const [recherche, setRecherche] = useState("");
  const [mods, setMods] = useState<ModEntry[]>([]);
  const [optionals, setOptionals] = useState<OptionalMod[]>([]);
  const [loading, setLoading] = useState(true);
  // Lecture du dossier et action (retrait, bascule, dossier) échouent
  // séparément : le « Réessayer » de la première relit bien le dossier.
  const [error, setError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [purging, setPurging] = useState(false);
  const [toggling, setToggling] = useState<string | null>(null);
  const [optionalsError, setOptionalsError] = useState<string | null>(null);
  const isStaff = useAuthStore((s) => !!s.user && isStaffRole(s.user.role));
  const gameRunning = useGameRunning();

  const refreshSeq = useRef(0);
  const refresh = useCallback(async () => {
    const seq = ++refreshSeq.current;
    setLoading(true);
    setError(null);
    try {
      // listOptionalMods lit le manifeste du serveur : il peut échouer
      // (session, réseau) sans cacher les mods installés.
      let optError: unknown = null;
      const [list, opt] = await Promise.all([
        listMods(),
        listOptionalMods().catch((e: unknown) => {
          optError = e ?? "erreur inconnue";
          return null;
        }),
      ]);
      if (seq !== refreshSeq.current) return;
      setMods(Array.isArray(list) ? list : []);
      // Échec passager : on garde la dernière liste connue.
      if (opt) {
        setOptionals(opt);
        setOptionalsError(null);
      } else if (optError) {
        setOptionalsError(formatIpcError(optError, "Les mods au choix n’ont pas pu être lus sur le serveur"));
      }
    } catch (err) {
      if (seq !== refreshSeq.current) return;
      setError(formatIpcError(err));
    } finally {
      if (seq === refreshSeq.current) setLoading(false);
    }
  }, []);

  useEffect(() => {
    void refresh();
  }, [refresh]);
  useTauriEvent("mods:purged", () => void refresh());

  async function basculer(filename: string, enabled: boolean) {
    const poser = (valeur: boolean) =>
      setOptionals((prev) => prev.map((m) => (m.filename === filename ? { ...m, enabled: valeur } : m)));
    setToggling(filename);
    setActionError(null);
    poser(enabled);
    try {
      await setModPref(filename, enabled);
    } catch (err) {
      poser(!enabled);
      setActionError(
        formatIpcError(err, `Impossible ${enabled ? "d’activer" : "de désactiver"} ${ficheMod(filename).nom}`),
      );
    } finally {
      setToggling(null);
    }
  }

  async function retirerIncompatibles() {
    setPurging(true);
    setActionError(null);
    setNotice(null);
    try {
      const removed = await purgeIncompatibleMods();
      // Le Rust renvoie des noms de fichiers ; d'anciens renvoyaient des chemins.
      const noms = (Array.isArray(removed) ? removed : []).map((p) => p.split(/[\\/]/).pop() ?? p);
      setNotice(
        noms.length === 0
          ? "Aucun mod incompatible à retirer."
          : `${compte(noms.length, "mod retiré", "mods retirés")}\u00a0: ${noms.join(", ")}`,
      );
      await refresh();
    } catch (err) {
      setActionError(formatIpcError(err, "Les mods incompatibles n’ont pas pu être retirés"));
    } finally {
      setPurging(false);
    }
  }

  async function ouvrirDossier() {
    setActionError(null);
    try {
      await openInstallDir();
    } catch (err) {
      setActionError(formatIpcError(err, "Impossible d’ouvrir le dossier du jeu"));
    }
  }

  const { auChoix, installes, caches, abimes } = useMemo(() => {
    const q = recherche.trim().toLowerCase();
    const trouve = (fichier: string, id?: string | null) =>
      !q || `${ficheMod(fichier, id).nom} ${fichier} ${id ?? ""}`.toLowerCase().includes(q);
    const proposes = optionals.filter((m) => isStaff || !RESERVES_AU_STAFF.some((p) => m.filename.startsWith(p)));
    // Un mod au choix déjà installé n'apparaît qu'une fois, avec sa bascule.
    const noms = new Set(proposes.map((m) => m.filename));
    return {
      // Réservés à l'équipe, mais présents dans le dossier : ils ne sont pas « obligatoires ».
      caches: new Set(optionals.map((m) => m.filename).filter((f) => !noms.has(f))),
      abimes: new Map(mods.filter((m) => m.incompatibleWithTarget).map((m) => [m.fileName, m])),
      auChoix: proposes.filter((m) => trouve(m.filename)),
      installes: mods
        .filter((m) => !noms.has(m.fileName) && trouve(m.fileName, m.modId))
        // Ce qui pose problème d'abord, puis les mods Reborn.
        .sort((a, b) => rang(a) - rang(b)),
    };
  }, [mods, optionals, isStaff, recherche]);

  const incompatibles = abimes.size;
  const chercheSansResultat = recherche.trim() !== "" && auChoix.length + installes.length === 0;
  const vide = mods.length === 0 && optionals.length === 0;

  return (
    <PageTravail
      titre="Mods et Shaders"
      pied="arene"
      droite={!vide && <Recherche valeur={recherche} onChange={setRecherche} etiquette="Chercher un mod" />}
    >
      <div className="out-avertis">
        {actionError && <InlineError message={actionError} onDismiss={() => setActionError(null)} />}
        {notice && (
          <div className="out-journal-mot">
            <Etat ton="fait">{notice}</Etat>
            <button type="button" className="out-croix" aria-label="Masquer ce message" onClick={() => setNotice(null)}>
              <X aria-hidden />
            </button>
          </div>
        )}
        {optionalsError && <InlineError message={optionalsError} onRetry={() => void refresh()} retrying={loading} />}
        {error && !vide && <InlineError message={error} onRetry={() => void refresh()} retrying={loading} />}
      </div>

      {vide ? (
        loading ? (
          <Etat ton="attente">Lecture des mods…</Etat>
        ) : error ? (
          <Message
            erreur
            titre="Les mods n’ont pas pu être lus"
            actions={
              <Bouton icone={RefreshCw} onClick={() => void refresh()}>
                Réessayer
              </Bouton>
            }
          >
            {error}
          </Message>
        ) : (
          <Message titre="Aucun mod installé">Lance le jeu une fois{"\u00a0"}: le launcher les télécharge tout seul.</Message>
        )
      ) : chercheSansResultat ? (
        <Message titre="Aucun mod trouvé" actions={<Bouton onClick={() => setRecherche("")}>Tout afficher</Bouton>}>
          Rien ne correspond à «{"\u00a0"}{recherche.trim()}{"\u00a0"}».
        </Message>
      ) : (
        <>
          {auChoix.map((m) => {
            const { nom, mot, lourd } = ficheMod(m.filename);
            return (
              <Rang key={m.filename} nom={nom} explication={[mot ?? m.filename, lourd].filter(Boolean).join(" ")}>
                {abimes.has(m.filename) ? <Incompatible mod={abimes.get(m.filename)} /> : <small>{etatAuChoix(m)}</small>}
                <Bascule active={m.enabled} disabled={toggling === m.filename} onChange={(v) => void basculer(m.filename, v)} />
              </Rang>
            );
          })}
          {!recherche.trim() && (
            <>
              <Rang nom="Tes shaders" explication={"À poser dans «\u00a0shaderpacks\u00a0», dans le dossier qui s’ouvre."}>
                <Bouton icone={FolderOpen} onClick={() => void ouvrirDossier()}>
                  Ouvrir le dossier
                </Bouton>
              </Rang>
              <Rang nom="Pack de textures" explication="Celui de Reborn, posé par le serveur.">
                <small>Obligatoire</small>
              </Rang>
            </>
          )}

          {(installes.length > 0 || incompatibles > 0) && (
            <section className="out-groupe" aria-labelledby="out-mods-installes">
              <header>
                <h2 id="out-mods-installes">Installés avec le jeu</h2>
                <small>
                  {compte(mods.length, "mod")}, {poids(mods.reduce((n, m) => n + m.sizeBytes, 0))}
                </small>
                {incompatibles > 0 && (
                  <Bouton
                    icone={Trash2}
                    occupe={purging}
                    disabled={gameRunning}
                    title={gameRunning ? "Ferme le jeu d’abord\u00a0: il utilise ces fichiers." : undefined}
                    onClick={() => void retirerIncompatibles()}
                  >
                    {RETIRER}
                  </Bouton>
                )}
              </header>
              {installes.map((m) => (
                <ModInstalle key={m.absolutePath} mod={m} reserve={caches.has(m.fileName)} />
              ))}
            </section>
          )}
        </>
      )}
    </PageTravail>
  );
}

const rang = (m: ModEntry) => (m.incompatibleWithTarget ? 0 : m.fileName.startsWith("reborn-") ? 1 : 2);

function etatAuChoix(m: OptionalMod): string {
  if (m.enabled !== m.installed) return m.enabled ? "Installé au prochain lancement" : "Retiré au prochain lancement";
  return poids(m.sizeBytes);
}

function Incompatible({ mod }: { mod: ModEntry | undefined }) {
  return (
    <small className="out-incompatible">
      Incompatible{mod?.minecraftConstraint && `, prévu pour Minecraft ${mod.minecraftConstraint}`}
    </small>
  );
}

/** Un mod du dossier : son nom, sa version, son poids ; il est imposé par le serveur. */
function ModInstalle({ mod, reserve }: { mod: ModEntry; reserve: boolean }) {
  const { nom, mot } = ficheMod(mod.fileName, mod.modId);
  return (
    <Rang
      nom={nom}
      explication={
        <>
          {mot}
          <small>{[mod.modVersion ?? mod.fileName, poids(mod.sizeBytes)].join(", ")}</small>
        </>
      }
    >
      {mod.incompatibleWithTarget ? (
        <Incompatible mod={mod} />
      ) : (
        <small>{reserve ? "Réservé à l’équipe" : "Obligatoire"}</small>
      )}
    </Rang>
  );
}

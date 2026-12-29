import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { ArrowDown, FolderOpen, Image, RefreshCw, Trash2, X } from "lucide-react";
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
import { motCherche } from "../lib/surligner";
import { useTauriEvent } from "../hooks/use-tauri-event";
import { Bouton, Etat, ListeMots, Message, PageTravail, PanneauOnglet, Recherche, estCtrlF } from "../components/affiches";
import { InlineError } from "../components/chat/ChatThread";
import { CarteCategorie, CarteChoix, CarteMod, estReborn } from "../components/mods/Cartes";
import { PackTextures, TesShaders } from "../components/mods/Panneaux";
import { ficheMod } from "../components/mods/noms";
import { isStaffRole, useAuthStore } from "../stores/auth-store";
import { useGameRunning } from "../stores/game-store";

// Mods et Shaders : les catégories à gauche, une carte par mod à droite, l'état du dossier
// en bas. La liste vient du vrai dossier mods/ (listMods lit fabric.mod.json) ; les mods au
// choix viennent du manifeste du serveur (listOptionalMods), et leur bascule est appliquée
// au prochain « Jouer » : le launcher télécharge ou retire le fichier.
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

type Categorie = "mods" | "shaders" | "textures";

export function Mods() {
  const [vue, setVue] = useState<Categorie>("mods");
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
  /** Bascules en cours d'enregistrement. Éteindre la leur ferait perdre le focus au clavier. */
  const enBascule = useRef(new Set<string>());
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
    if (enBascule.current.has(filename)) return;
    enBascule.current.add(filename);
    const poser = (valeur: boolean) =>
      setOptionals((prev) => prev.map((m) => (m.filename === filename ? { ...m, enabled: valeur } : m)));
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
      enBascule.current.delete(filename);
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

  // Le bouton s'éteint pendant le retrait et le focus se perd : il va au compte rendu, ou
  // revient au bouton après une erreur. Parti ailleurs entre-temps, il y reste.
  const pied = useRef<HTMLElement>(null);
  const boutonRetirer = useRef<HTMLButtonElement>(null);
  const compteRendu = useRef<HTMLDivElement>(null);
  const retirait = useRef(false);
  useEffect(() => {
    if (retirait.current && !purging && [document.body, boutonRetirer.current].includes(document.activeElement as HTMLElement)) {
      (compteRendu.current ?? boutonRetirer.current)?.focus({ preventScroll: true });
    }
    retirait.current = purging;
  }, [purging]);

  /** La croix part avec son message : le focus reste en bas de page. */
  function masquer(effacer: (mot: null) => void) {
    effacer(null);
    pied.current?.focus({ preventScroll: true });
  }

  async function ouvrirDossier() {
    setActionError(null);
    try {
      await openInstallDir();
    } catch (err) {
      setActionError(formatIpcError(err, "Impossible d’ouvrir le dossier du jeu"));
    }
  }

  // Ctrl+F (Cmd+F) va au champ de recherche.
  const champ = useRef<HTMLInputElement>(null);
  useEffect(() => {
    const touche = (e: KeyboardEvent) => {
      if (!champ.current || !estCtrlF(e)) return;
      e.preventDefault();
      champ.current.focus();
      champ.current.select();
    };
    window.addEventListener("keydown", touche);
    return () => window.removeEventListener("keydown", touche);
  }, []);

  // Une catégorie se lit depuis le haut ; chercher regarde toutes les cartes à la fois.
  const corps = useRef<HTMLDivElement>(null);
  function ouvrir(categorie: Categorie) {
    setRecherche("");
    setVue(categorie);
    corps.current?.closest(".reborn-route-view")?.scrollTo(0, 0);
    // Choisie sur une carte de recherche, qui disparaît : le focus passe à son onglet.
    document.getElementById(`mods-onglet-${categorie}`)?.focus({ preventScroll: true });
  }

  function toutAfficher() {
    setRecherche("");
    champ.current?.focus();
  }

  // « Mods au choix » : la page descend jusqu'à eux, une fois l'onglet Mods affiché.
  const titreChoix = useRef<HTMLHeadingElement>(null);
  const [saut, setSaut] = useState(0);
  useEffect(() => {
    if (!saut) return;
    const doux = !window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    titreChoix.current?.scrollIntoView({ block: "start", behavior: doux ? "smooth" : "instant" });
    titreChoix.current?.focus({ preventScroll: true });
  }, [saut]);
  function allerAuChoix() {
    setRecherche("");
    setVue("mods");
    setSaut((n) => n + 1);
  }

  const { proposes, imposes, caches, abimes } = useMemo(() => {
    const proposes = optionals.filter((m) => isStaff || !RESERVES_AU_STAFF.some((p) => m.filename.startsWith(p)));
    // Un mod au choix déjà installé n'apparaît qu'une fois, avec sa bascule.
    const noms = new Set(proposes.map((m) => m.filename));
    const abimes = new Map(mods.filter((m) => m.incompatibleWithTarget).map((m) => [m.fileName, m]));
    return {
      abimes,
      // Réservés à l'équipe, mais présents dans le dossier : ils ne sont pas « obligatoires ».
      caches: new Set(optionals.map((m) => m.filename).filter((f) => !noms.has(f))),
      proposes: proposes.sort((a, b) => Number(abimes.has(b.filename)) - Number(abimes.has(a.filename))),
      // Ce qui pose problème d'abord, puis les mods Reborn.
      imposes: mods.filter((m) => !noms.has(m.fileName)).sort((a, b) => rang(a) - rang(b)),
    };
  }, [mods, optionals, isStaff]);

  const mot = motCherche(recherche);
  const trouve = (...textes: (string | null | undefined)[]) => !mot || motCherche(textes.filter(Boolean).join(" ")).includes(mot);
  const trouveMod = (fichier: string, id?: string | null) => {
    const { nom, mot: utilite } = ficheMod(fichier, id);
    return trouve(nom, utilite, fichier, id);
  };
  const installes = imposes.filter((m) => trouveMod(m.fileName, m.modId));
  const auChoix = proposes.filter((m) => trouveMod(m.filename));
  const versShaders = !!mot && trouve("Tes shaders", "shaderpacks");
  const versTextures = !!mot && trouve("Pack de textures de Reborn", "resource pack");
  const trouvees = installes.length + auChoix.length + Number(versShaders) + Number(versTextures);

  const incompatibles = abimes.size;
  const vide = mods.length === 0 && optionals.length === 0;
  const iris = proposes.find((m) => m.filename.toLowerCase().startsWith("iris"));

  const cartes = (
    <>
      {installes.length > 0 && (
        <section aria-labelledby="out-mods-installes">
          <h2 id="out-mods-installes" className="reborn-sr-only">
            Installés avec le jeu
          </h2>
          <ul className="out-mods-grille">
            {installes.map((m) => (
              <CarteMod key={m.absolutePath} mod={m} reserve={caches.has(m.fileName)} />
            ))}
          </ul>
        </section>
      )}
      {auChoix.length > 0 && (
        <section className="out-groupe" aria-labelledby="out-mods-choix">
          <header>
            <h2 id="out-mods-choix" ref={titreChoix} tabIndex={-1}>
              Mods au choix
            </h2>
            {!mot && (
              <small>
                {compte(proposes.filter((m) => m.enabled).length, "activé")} sur {proposes.length}, pris en compte au prochain «{"\u00a0"}Jouer{"\u00a0"}»
              </small>
            )}
          </header>
          <ul className="out-mods-grille">
            {auChoix.map((m) => (
              <CarteChoix
                key={m.filename}
                mod={m}
                casse={abimes.get(m.filename)}
                onBasculer={(v) => void basculer(m.filename, v)}
              />
            ))}
          </ul>
        </section>
      )}
    </>
  );

  return (
    <PageTravail
      titre="Mods et Shaders"
      pied="arene"
      className="out-mods"
      droite={!vide && <Recherche ref={champ} raccourci valeur={recherche} onChange={setRecherche} etiquette="Chercher un mod" />}
    >
      <p className="out-mods-mot">Les mods du serveur s’installent tout seuls. Les autres, c’est toi qui choisis.</p>
      <div className="out-avertis">
        {optionalsError && <InlineError message={optionalsError} onRetry={() => void refresh()} retrying={loading} />}
        {error && !vide && <InlineError message={error} onRetry={() => void refresh()} retrying={loading} />}
      </div>

      <div ref={corps} className="out-mods-corps">
        <aside className="out-mods-menu">
          <ListeMots
            base="mods"
            etiquette="Catégories"
            mots={[
              { id: "mods", label: <Ligne nom="Mods" nombre={vide ? undefined : mods.length} /> },
              // Le launcher ne lit pas le dossier shaderpacks : aucun nombre à donner.
              { id: "shaders", label: <Ligne nom="Shaders" /> },
              { id: "textures", label: <Ligne nom="Pack de textures" nombre={1} /> },
            ]}
            actif={mot ? null : vue}
            onChoisir={ouvrir}
          />
          {proposes.length > 0 && (
            <button type="button" className="out-mods-saut" onClick={allerAuChoix}>
              <span>
                Mods au choix <ArrowDown aria-hidden />
              </span>
              <small>{proposes.length}</small>
            </button>
          )}
        </aside>

        <p className="reborn-sr-only" role="status">
          {mot && (trouvees ? compte(trouvees, "carte trouvée", "cartes trouvées") : "Aucune carte trouvée")}
        </p>
        <PanneauOnglet key={mot ? "recherche" : vue} base="mods" actif={vue} className="af-pose">
          {mot ? (
            trouvees ? (
              <>
                {cartes}
                {(versShaders || versTextures) && (
                  <ul className="out-mods-grille out-mods-grille--suite">
                    {versShaders && (
                      <CarteCategorie icone={FolderOpen} nom="Shaders" onClick={() => ouvrir("shaders")}>
                        Comment ajouter les tiens.
                      </CarteCategorie>
                    )}
                    {versTextures && (
                      <CarteCategorie icone={Image} nom="Pack de textures" onClick={() => ouvrir("textures")}>
                        Celui de Reborn, posé par le serveur.
                      </CarteCategorie>
                    )}
                  </ul>
                )}
              </>
            ) : (
              <Message titre="Aucun mod trouvé" actions={<Bouton onClick={toutAfficher}>Tout afficher</Bouton>}>
                Rien ne correspond à «{"\u00a0"}{recherche.trim()}{"\u00a0"}».
              </Message>
            )
          ) : vue === "shaders" ? (
            <TesShaders
              iris={iris}
              onIris={(v) => iris && void basculer(iris.filename, v)}
              onDossier={() => void ouvrirDossier()}
            />
          ) : vue === "textures" ? (
            <PackTextures />
          ) : !vide ? (
            cartes
          ) : loading ? (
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
          )}
        </PanneauOnglet>
      </div>

      {(!vide || actionError || notice) && (
        <footer ref={pied} tabIndex={-1} className="out-mods-pied">
          {actionError && <InlineError message={actionError} onDismiss={() => masquer(setActionError)} />}
          {notice && (
            <div ref={compteRendu} tabIndex={-1} className="out-journal-mot">
              <Etat ton="fait">{notice}</Etat>
              <button type="button" className="out-croix" aria-label="Masquer ce message" onClick={() => masquer(setNotice)}>
                <X aria-hidden />
              </button>
            </div>
          )}
          {!vide && (
            <div className="out-mods-etat">
              <b>{compte(mods.length, "mod installé", "mods installés")}</b>
              <span>{poids(mods.reduce((n, m) => n + m.sizeBytes, 0))}</span>
              {incompatibles > 0 && (
                <span className="out-incompatible">
                  {compte(incompatibles, "incompatible")}
                  {gameRunning && ". Ferme d’abord le jeu\u00a0: il utilise ces fichiers."}
                </span>
              )}
              <Bouton
                ref={boutonRetirer}
                icone={Trash2}
                occupe={purging}
                disabled={gameRunning || incompatibles === 0}
                title={incompatibles === 0 ? "Aucun mod incompatible dans le dossier." : undefined}
                onClick={() => void retirerIncompatibles()}
              >
                {RETIRER}
              </Bouton>
            </div>
          )}
        </footer>
      )}
    </PageTravail>
  );
}

const rang = (m: ModEntry) => (m.incompatibleWithTarget ? 0 : estReborn(m.fileName) ? 1 : 2);

/** Une catégorie et son nombre, face à face. */
function Ligne({ nom, nombre }: { nom: string; nombre?: number }) {
  return (
    <>
      {nom} {nombre !== undefined && <small>{nombre}</small>}
    </>
  );
}

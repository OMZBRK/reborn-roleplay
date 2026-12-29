import { useCallback, useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router";
import type { ServerStatus } from "../../lib/content";
import { actualiserAcces, useAccesJeu } from "./acces-jeu";
import { dateDe, duree, heure, jourRelatif } from "../whitelist/format";
import { useMaintenant } from "../whitelist/horloge";
import type { AccesJeu, PhaseCandidature } from "../../lib/candidature";
import { onTauriEvent } from "../../lib/tauri";
import { Bouton, EtatPrincipal, Modale } from "../affiches";
import { partLancement, partTelechargement, useDebit } from "./avancement";
import { DeuxiemeJeu } from "./DeuxiemeJeu";
import { useStatutServeur } from "./statut-serveur";
import pkg from "../../../package.json";
import { useLaunchStore } from "../../stores/launch-store";
import { useAuthStore } from "../../stores/auth-store";
import { useDiagnosticsStore } from "../../stores/diagnostics-store";
import { useMcVersion } from "../../hooks/use-mc-version";
import { useGameRunning, useGameStore, useGameWindowReady } from "../../stores/game-store";
import { useNetworkStore } from "../../stores/network-store";
import { useUpdateStore } from "../../stores/update-store";
import { logout } from "../../lib/auth";
import { formatIpcError, ipcErrorKind } from "../../lib/errors";
import {
  applyUpdate,
  checkUpdate,
  launchGame,
  onMusiquesProgress,
  prepareGame,
  stopGame,
  type MusiquesProgress,
  type UpdatePreview,
} from "../../lib/launcher";

/** Filet de securite : si `game:started` n'arrive pas apres un lancement
 *  reussi (evenement perdu), le bouton ne reste pas bloque sur « Preparation ». */
const STARTED_EVENT_GRACE_MS = 5_000;
/** Un nouveau depart l'annule : le jeu plante aussitot, puis « Relancer », le filet
 *  de la premiere partie remettait « Jouer » en pleine preparation de la seconde. */
let filet: number | undefined;

/** « Jouer » refait une verification complete des mods si la derniere faite
 *  par ce bouton est plus vieille. En dessous, elle vient de finir. */
const DEPART_FRAIS_MS = 60_000;

function formatBytes(n: number): string {
  if (n < 1024) return `${Math.round(n)} o`;
  const [valeur, unite] = n < 1024 ** 2 ? [n / 1024, "Ko"] : n < 1024 ** 3 ? [n / 1024 ** 2, "Mo"] : [n / 1024 ** 3, "Go"];
  return `${valeur.toLocaleString("fr-FR", { maximumFractionDigits: unite === "Go" ? 2 : 1 })} ${unite}`;
}

const BUSY_PHASES = new Set(["blocked", "running", "launching", "downloading", "checking"]);

/** Refus de lancement qui tiennent a la candidature : l'acces est relu. */
const ACCES_KINDS = new Set([
  "candidature_required",
  "douane_hors_jeu",
  "douane_not_open",
  "douane_closed",
  "not_whitelisted",
  "access_check",
]);

/** Portee du jeton de la partie en cours (game:started) : « douane » = hall
 *  de la douane. Gardee hors du composant : elle survit a un aller-retour
 *  hors de l'accueil pendant la partie. */
let porteePartie: "play" | "douane" | null = null;

/** Version de Minecraft deja preparee par « Preparer le jeu » (candidat
 *  avant sa seance de douane), gardee sur ce PC. Commodite d'affichage : le
 *  lancement reverifie tout de toute facon. */
const CLE_JEU_PREPARE = "reborn:jeu-prepare";

function lireJeuPrepare(): string | null {
  try {
    return window.localStorage.getItem(CLE_JEU_PREPARE);
  } catch {
    return null;
  }
}

function ecrireJeuPrepare(version: string) {
  try {
    window.localStorage.setItem(CLE_JEU_PREPARE, version);
  } catch {
    // Stockage indisponible : « Préparer le jeu » restera proposé, sans gravité.
  }
}

/** Legende d'un candidat qui ne peut pas encore jouer, selon la phase. */
function legendePhase(phase: PhaseCandidature | null): string {
  switch (phase) {
    case "BROUILLON":
      return "Candidature à terminer";
    case "ECRIT_EN_ATTENTE":
      return "Écrit en cours de relecture";
    case "ECRIT_A_REVOIR":
      return "Candidature à corriger";
    case "DOUANE_A_RESERVER":
      return "Écrit accepté, réserve ta douane";
    case "DOUANE_A_REVOIR":
      return "Douane à revoir, choisis une nouvelle séance";
    case "REFUSE":
      return "Candidature refusée";
    case "DOUANE_RESERVEE":
      // Arrivé au hall, entrée fermée : la décision de l'examinateur suit.
      return "Douane passée, décision à venir";
    case "ACCEPTE":
      // Accès validé mais compte encore PLAYER : l'API refuserait le jeton.
      return "Accès validé, compte à mettre à jour";
    default:
      return "Candidature whitelist requise";
  }
}

/** Vue du bouton pour un candidat (compte PLAYER), d'apres l'acces lu dans l'API. */
type VueCandidat =
  | { kind: "verification" }
  | { kind: "erreur"; message: string }
  | { kind: "douane"; ferme: Date | null }
  | { kind: "avant"; convocation: Date | null; ouvre: Date | null }
  | { kind: "manquee"; convocation: Date | null; ferme: Date | null }
  | { kind: "hors-jeu" }
  | { kind: "candidature"; phase: PhaseCandidature | null };

function vueCandidat(acces: AccesJeu | null, erreur: string | null): VueCandidat | null {
  if (!acces) return erreur ? { kind: "erreur", message: erreur } : { kind: "verification" };
  const convocation = dateDe(acces.convocationAt);
  const ouvre = dateDe(acces.ouvreAt);
  const ferme = dateDe(acces.fermeAt);
  if (acces.autorise) return acces.portee === "douane" ? { kind: "douane", ferme } : null;
  switch (acces.refus?.kind) {
    case "douane_not_open":
      return { kind: "avant", convocation, ouvre };
    case "douane_closed":
      return { kind: "manquee", convocation, ferme };
    case "douane_hors_jeu":
      return { kind: "hors-jeu" };
    default:
      return { kind: "candidature", phase: acces.phase };
  }
}

/** Erreur affichee au-dessus du bouton, avec son `kind` IPC (null si ce n'est pas
 *  une erreur IPC) : il decide du bouton d'action de l'encadre. */
type ShownError = { message: string; kind: string | null };

const shownError = (err: unknown): ShownError => ({
  message: formatIpcError(err),
  kind: ipcErrorKind(err),
});

/** Erreurs qu'une reconnexion regle : l'encadre propose « Se reconnecter ». */
const RELOGIN_KINDS = new Set([
  "mc_session_expired",
  "stored_credentials_expired",
  "not_authenticated",
  "session_expired",
  "unauthorized",
]);

/** Installation abîmée : l'encadré mène à « Réparer » dans Paramètres, Jeu. */
const REPARER_KINDS = new Set(["runtime", "libraries", "assets", "fabric", "spawn"]);

// Le joueur peut quitter l'accueil pendant une longue preparation (premier
// lancement, telechargement) : l'appel continue cote Rust, mais ce bouton
// est demonte. Son issue passe alors par le launch-store (phase) et par
// cette erreur en attente, reprise par la prochaine instance du bouton.
let stashedError: ShownError | null = null;
function takeStashedError(): ShownError | null {
  const e = stashedError;
  stashedError = null;
  return e;
}

// Numero de la derniere verification, toutes instances confondues : seule
// la plus recente decide de la phase. Une verification dont le bouton a ete
// demonte (joueur parti dans Parametres) la conclut quand meme, sinon la
// phase resterait « checking » et verrouillerait l'entretien du jeu.
let lastCheckSeq = 0;

/** Une vérification plus courte que ça ne change pas le mot du bouton : il clignoterait
 *  à chaque retour sur l'accueil. */
const VERIF_VISIBLE_MS = 400;
/** Le mot du bouton avant la vérification en cours. */
let motAvant = "Jouer";

export function PlayButton() {
  const phase = useLaunchStore((s) => s.phase);
  const setPhase = useLaunchStore((s) => s.setPhase);
  const relaunchNonce = useLaunchStore((s) => s.relaunchNonce);
  const demoProgress = useLaunchStore((s) => s.demoProgress);
  // Derniers paquets de progression, tenus par le launch-store (remplis par
  // CrashStub) : ils survivent a un aller-retour hors de l'accueil.
  const progress = useLaunchStore((s) => s.downloadProgress);
  const launch = useLaunchStore((s) => s.launchProgress);
  const setSession = useAuthStore((s) => s.setSession);
  const navigate = useNavigate();
  const gameRunning = useGameRunning();
  const windowReady = useGameWindowReady();
  // Compte PLAYER : la barriere lit la PHASE de la candidature (meme
  // decision que launch_game, cf acces-jeu.ts). Whiteliste ou staff : jeu
  // normal. Candidat dans la fenetre de sa seance : « Passer la douane ».
  // Sinon le bouton est grise avec la raison (clic perdu evite).
  const { acces, erreur: erreurAcces, estCandidat } = useAccesJeu();
  const candidat = estCandidat ? vueCandidat(acces, erreurAcces) : null;
  const enDouane = candidat?.kind === "douane";
  const mcVersion = useMcVersion();
  const [versionPreparee, setVersionPreparee] = useState(lireJeuPrepare);
  const jeuPrepare = versionPreparee === mcVersion;
  // Horloge de la fenetre d'entree (compte a rebours, curseur), relue pile
  // a l'ouverture et a la fermeture.
  const now = useMaintenant(enDouane || candidat?.kind === "avant" ? 15_000 : 60_000, [
    acces?.ouvreAt ? Date.parse(acces.ouvreAt) : null,
    acces?.fermeAt ? Date.parse(acces.fermeAt) : null,
  ]);
  const [portee, setPortee] = useState(porteePartie);
  useEffect(() => {
    let off: (() => void) | null = null;
    let mort = false;
    void onTauriEvent("game:started", (g) => {
      porteePartie = g.scope ?? null;
      setPortee(porteePartie);
    }).then((u) => {
      if (mort) u();
      else off = u;
    });
    return () => {
      mort = true;
      off?.();
    };
  }, []);

  const [preview, setPreview] = useState<UpdatePreview | null>(null);
  const [error, setError] = useState<ShownError | null>(null);
  // Distingue « la verification a echoue » (reseau, session, API : le bouton
  // devient « Reessayer ») du vrai blocage « launcher trop ancien ».
  const [checkFailed, setCheckFailed] = useState(false);
  const [stopConfirm, setStopConfirm] = useState(false);
  const [stopping, setStopping] = useState(false);

  // La fenêtre d'entrée de la douane ne garde que le jeton et le démarrage
  // (quelques secondes) : un candidat peut toujours mettre ses mods à jour,
  // et, avant sa séance, « Préparer le jeu » (Java, ressources, Fabric) pour
  // ne pas tout télécharger dans les 45 min de la fenêtre.
  const hasUpdate = !!preview && preview.plan.length > 0;
  const preparer = candidat?.kind === "avant" && !jeuPrepare;
  const isWhitelistGated = candidat !== null && !enDouane && !hasUpdate && !preparer;

  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  // Partie en cours : etat du game-store (evenements du backend), ou phase
  // « running » (ex. backend qui repond already_running apres un
  // rechargement de la fenetre, quand le store a perdu la partie).
  const isRunning = gameRunning || phase === "running";

  // Fin de la derniere verification complete vue par ce bouton. Reste a zero
  // apres une reponse rapide : « Jouer » refera la vraie (cf packPret).
  const verifieA = useRef(Number.NEGATIVE_INFINITY);

  // Pre-check : manifest, signature, diff. C'est ce qui distingue « Jouer »
  // de « Mettre a jour ». `rapide` : une verification recente suffit si rien
  // n'a bouge, le bouton reste disponible. Rien pendant une partie : le disque
  // est au jeu, et sa fermeture relance une verification.
  const runCheck = useCallback(async ({ keepError = false, rapide = false } = {}) => {
    const inGame = () => useGameStore.getState().running || useLaunchStore.getState().phase === "running";
    if (inGame()) return;
    const seq = ++lastCheckSeq;
    // Bouton demonte : on ne touche a la phase que si elle est encore celle
    // de cette verification (rien d'autre ne l'a reprise entre-temps).
    const conclude = (next: "idle" | "ready" | "blocked") => {
      if (mounted.current || useLaunchStore.getState().phase === "checking") setPhase(next);
    };
    setPhase("checking");
    if (!keepError) setError(null);
    setCheckFailed(false);
    try {
      const p = await checkUpdate({ rapide });
      if (seq !== lastCheckSeq) return;
      if (mounted.current) setPreview(p ?? null);
      verifieA.current = p?.verifieMaintenant === false ? Number.NEGATIVE_INFINITY : performance.now();
      if (inGame()) return;
      if (!p) conclude("idle");
      else if (p.launcherOutdated) conclude("blocked");
      else conclude(p.plan.length === 0 ? "ready" : "idle");
    } catch (err) {
      if (seq !== lastCheckSeq || inGame()) return;
      if (mounted.current) {
        setError(shownError(err));
        setCheckFailed(true);
      }
      conclude("idle");
    }
  }, [setPhase]);

  // Launcher coupé du serveur : le bandeau le dit déjà en haut de l'écran. Au retour de la
  // connexion, la vérification repart toute seule.
  const horsLigne = useNetworkStore((s) => s.status === "offline" && !s.dismissed);
  const enLigne = useNetworkStore((s) => s.status === "online");
  const avantEnLigne = useRef(enLigne);
  useEffect(() => {
    const revenu = enLigne && !avantEnLigne.current;
    avantEnLigne.current = enLigne;
    if (revenu && checkFailed && useLaunchStore.getState().phase === "idle") void runCheck();
  }, [enLigne, checkFailed, runCheck]);

  // Montage : verification, sauf si une preparation lancee par une instance
  // precedente est encore en cours (on n'ecrase pas sa phase).
  useEffect(() => {
    const stashed = takeStashedError();
    if (stashed) setError(stashed);
    const ph = useLaunchStore.getState().phase;
    if (ph === "launching" || ph === "downloading") return;
    void runCheck({ keepError: !!stashed, rapide: true });
  }, [runCheck]);

  // Fin d'une preparation suivie par une instance precedente : on reprend
  // son erreur eventuelle et on refait la verification (pas d'apercu ici).
  const prevPhase = useRef(phase);
  useEffect(() => {
    const was = prevPhase.current;
    prevPhase.current = phase;
    if ((was !== "launching" && was !== "downloading") || (phase !== "idle" && phase !== "ready")) {
      return;
    }
    const stashed = takeStashedError();
    if (stashed) setError(stashed);
    // « Préparer le jeu » a pu finir pour elle : ne pas le proposer une seconde fois.
    setVersionPreparee(lireJeuPrepare());
    if (!preview) void runCheck({ keepError: !!stashed, rapide: true });
  }, [phase, preview, runCheck]);

  // Debut / fin de partie. La phase elle-meme est tenue par CrashStub (monte
  // en permanence) ; ici on nettoie l'affichage et, a la fin, on refait la
  // verification : le manifest a pu changer pendant la partie.
  const wasRunning = useRef(isRunning);
  useEffect(() => {
    if (isRunning) {
      useLaunchStore.getState().setLaunchProgress(null);
    } else if (wasRunning.current) {
      setStopConfirm(false);
      setStopping(false);
      void runCheck({ rapide: true });
    }
    wasRunning.current = isRunning;
  }, [isRunning, runCheck]);

  // Relance demandee depuis l'exterieur (bouton « Relancer » du modal de
  // crash, qui ramene sur l'accueil) : requestRelaunch() incremente
  // relaunchNonce, et toute valeur non nulle est une demande en attente.
  // Elle est CONSOMMEE dans le store (remise a 0) juste avant le clic, pas
  // marquee dans une ref locale : le double montage des effets de
  // StrictMode, un remontage de l'accueil ou un nouveau rendu ne relisent
  // qu'une demande deja consommee et ne relancent jamais le jeu tout seuls.
  // Une verification ou un telechargement en cours est attendu (l'effet
  // repasse a chaque changement de phase), puis on clique une seule fois.
  const handleClickRef = useRef<() => Promise<void>>(async () => {});
  const tryPendingRelaunch = useCallback(() => {
    const store = useLaunchStore.getState();
    if (store.relaunchNonce === 0) return;
    const ph = store.phase;
    if (ph === "checking" || ph === "downloading" || ph === "launching") return;
    useLaunchStore.setState({ relaunchNonce: 0 });
    void handleClickRef.current();
  }, []);

  useEffect(() => {
    tryPendingRelaunch();
  }, [relaunchNonce, phase, tryPendingRelaunch]);

  /** Le bouton passe à la préparation, à 0 %. */
  function entrerEnPreparation() {
    window.clearTimeout(filet);
    useLaunchStore.getState().setLaunchProgress(null);
    setPhase("launching");
  }

  // « Préparer le jeu » : étapes 1 à 5 du lancement, sans jeton ni démarrage.
  // Après une mise à jour, la même barre continue avec elles.
  async function preparerJeu(apresMiseAJour = false) {
    entrerEnPreparation();
    try {
      const fait = await prepareGame();
      const version = fait?.minecraftVersion || mcVersion;
      ecrireJeuPrepare(version);
      if (mounted.current) setVersionPreparee(version);
      useLaunchStore.getState().setPhase("ready");
    } catch (err) {
      let shown = shownError(err);
      if (apresMiseAJour) {
        // Les mods, eux, sont en place : ne pas laisser croire l'inverse, ni
        // proposer de « Réparer » ce qui n'est qu'à moitié reçu.
        shown = {
          message: `La mise à jour est installée, mais la préparation du jeu s’est arrêtée. ${shown.message} Elle reprendra au prochain clic.`,
          kind: shown.kind && REPARER_KINDS.has(shown.kind) ? null : shown.kind,
        };
      }
      useLaunchStore.getState().setPhase("ready");
      if (mounted.current) setError(shown);
      else stashedError = shown;
    }
  }

  // Contrôle du départ : tous les mods relus, manifest compris ; un simple
  // relevé si ce bouton vient de le faire. False : il y a quelque chose à installer d'abord.
  async function packPret(): Promise<boolean> {
    // Verifie a l'instant : un releve des tailles et des dates suffit, il relit
    // tout si un mod a bouge depuis (antivirus, fichier retire a la main).
    const rapide = performance.now() - verifieA.current < DEPART_FRAIS_MS;
    const p = await checkUpdate({ rapide });
    if (!p) return true;
    if (p.verifieMaintenant !== false) verifieA.current = performance.now();
    if (mounted.current) setPreview(p);
    if (!p.launcherOutdated && p.plan.length === 0) return true;
    useLaunchStore.getState().setPhase(p.launcherOutdated ? "blocked" : "idle");
    return false;
  }

  async function handleClick() {
    if (isWhitelistGated) return;
    if (useGameStore.getState().running || BUSY_PHASES.has(useLaunchStore.getState().phase)) return;
    if (checkFailed || !preview) {
      await runCheck();
      return;
    }
    setError(null);
    // Candidat hors de sa fenêtre, mods à jour : seulement « Préparer le jeu »
    // (le lancement, lui, attend la fenêtre d'entrée).
    if (preview.plan.length === 0 && candidat && !enDouane) {
      if (preparer) await preparerJeu();
      return;
    }
    // Nouvelle partie : on oublie le diagnostic mod d'une partie precedente
    // pour ne pas le correler par erreur a un eventuel crash de celle-ci.
    useDiagnosticsStore.getState().clear();

    if (preview.plan.length === 0) {
      // Le jeu se prepare (Java, bibliotheques, ressources, Fabric) AVANT de
      // demarrer : phase « launching » avec la progression des etapes.
      entrerEnPreparation();
      try {
        if (!(await packPret())) return;
        const lance = await launchGame();
        if (lance) {
          porteePartie = lance.scope ?? null;
          setPortee(porteePartie);
        }
        filet = window.setTimeout(() => {
          if (
            useLaunchStore.getState().phase === "launching" &&
            !useGameStore.getState().running
          ) {
            useLaunchStore.getState().setPhase("ready");
          }
        }, STARTED_EVENT_GRACE_MS);
      } catch (err) {
        const shown = shownError(err);
        const store = useLaunchStore.getState();
        // Refus lie a la candidature (fenetre fermee entre-temps…) : on relit l'acces.
        if (shown.kind && ACCES_KINDS.has(shown.kind)) actualiserAcces();
        if (shown.kind === "already_running") {
          // Le backend a deja une partie (fenetre rechargee pendant le jeu) :
          // on affiche l'etat « en jeu » pour pouvoir l'arreter.
          store.setPhase("running");
        } else if (!useGameStore.getState().running && store.phase === "launching") {
          store.setPhase("ready");
        }
        store.setLaunchProgress(null);
        if (!mounted.current) {
          stashedError = shown;
          return;
        }
        setError(shown);
      }
      return;
    }

    setPhase("downloading");
    useLaunchStore.getState().setDownloadProgress(null);
    try {
      const result = await applyUpdate();
      if (result?.kind === "launcher_outdated") {
        const outdated: ShownError = {
          message: `Ton launcher (v${result.current}) est trop ancien : la version ${result.required} minimum est requise pour jouer. Installe la mise à jour du launcher puis relance.`,
          kind: null,
        };
        useLaunchStore.getState().setPhase("blocked");
        if (mounted.current) setError(outdated);
        else stashedError = outdated;
        return;
      }
    } catch (err) {
      const shown = shownError(err);
      useLaunchStore.getState().setPhase("idle");
      if (mounted.current) setError(shown);
      else stashedError = shown;
      return;
    }

    // Mods à jour, tous vérifiés à l'instant : pas de relecture.
    const apercu = (await checkUpdate({ rapide: true }).catch(() => null)) ?? { ...preview, plan: [], bytesTotal: 0 };
    verifieA.current = performance.now();
    if (mounted.current) setPreview(apercu);
    if (apercu.launcherOutdated || apercu.plan.length > 0) {
      useLaunchStore.getState().setPhase(apercu.launcherOutdated ? "blocked" : "idle");
      return;
    }
    // Le plus long d'une première installation (Java, Minecraft, ressources)
    // suit sans attendre un second clic. Pas pour une candidature en cours de
    // lecture : ce joueur n'entrera pas aujourd'hui.
    if (!candidat || enDouane || candidat.kind === "avant") await preparerJeu(true);
    else useLaunchStore.getState().setPhase("ready");
  }
  handleClickRef.current = handleClick;

  // « Se reconnecter » : meme sortie que le menu utilisateur (deconnexion
  // puis ecran de connexion), sans que le joueur ait a la chercher.
  async function relogin() {
    try {
      await logout();
    } catch (err) {
      console.warn("[jouer] déconnexion impossible :", err);
    } finally {
      setSession(null);
      navigate("/login", { replace: true });
    }
  }

  async function confirmStop() {
    setStopping(true);
    setError(null);
    try {
      // Rend la main quand le processus est reellement termine (10 s max) ;
      // game:exited suit et remet le bouton sur « Jouer ».
      await stopGame();
      if (mounted.current) setStopConfirm(false);
    } catch (err) {
      if (!mounted.current) return;
      setStopConfirm(false);
      if (ipcErrorKind(err) === "not_running") {
        // Deja ferme (ou etat desynchronise) : on revient a l'etat normal.
        if (useLaunchStore.getState().phase === "running") setPhase("ready");
        void runCheck();
      } else {
        setError(shownError(err));
      }
    } finally {
      if (mounted.current) setStopping(false);
    }
  }

  const isBlocked = phase === "blocked" || isWhitelistGated;
  const isDownloading = phase === "downloading";
  const isLaunching = phase === "launching" && !isRunning;
  const isChecking = phase === "checking" && !isRunning;
  const [verifLongue, setVerifLongue] = useState(false);
  useEffect(() => {
    if (!isChecking) return;
    const t = window.setTimeout(() => setVerifLongue(true), VERIF_VISIBLE_MS);
    return () => {
      window.clearTimeout(t);
      setVerifLongue(false);
    };
  }, [isChecking]);

  const debit = useDebit(isDownloading);

  // Serveur muet : dit sous le bouton, et seulement quand rien d'autre ne passe avant
  // (vérification, mise à jour, erreur de session). « Jouer » reste là : l'API n'interroge
  // qu'un serveur (REBORN_SERVER_HOST), pas forcément celui où ce compte est envoyé.
  const { statut, erreur: erreurStatut, ferme } = useStatutServeur();
  const serveurFerme = ferme && !candidat && phase === "ready" && !isRunning && !checkFailed && !hasUpdate;

  // % de l'etape en cours, d'apres ses octets ; null si elle ne telecharge rien.
  const launchPercent =
    launch && launch.total
      ? Math.min(100, Math.round(((launch.current ?? 0) / Math.max(launch.total, 1)) * 100))
      : null;

  const needsRelogin = !!error?.kind && RELOGIN_KINDS.has(error.kind);

  // Entrée de la douane : jusqu'à quand. L'heure de convocation est sur la page de la séance.
  const finEntree = candidat?.kind === "douane" ? candidat.ferme : null;
  const entree = enDouane ? (finEntree ? `Entrée ouverte jusqu’à ${heure(finEntree)}` : "Entrée ouverte") : null;

  // La légende en une phrase, pour les lecteurs d'écran : sans les chiffres qui bougent.
  // Pour un candidat, c'est aussi la ligne affichée sous le bouton.
  const caption = (() => {
    if (isRunning) {
      if (!windowReady && gameRunning) return "Ouverture de Minecraft…";
      return portee === "douane" ? "Partie en cours, hall de la douane" : "Partie en cours";
    }
    // Téléchargement et préparation : leur progression d'abord, candidat compris.
    if (isDownloading) return preview?.version ? `Mise à jour vers le patch ${preview.version}` : "Mise à jour en cours";
    if (isLaunching) {
      if (!launch) return "Préparation du lancement…";
      return `Étape ${launch.step} sur ${launch.totalSteps}, ${nomEtape(launch.label)}`;
    }
    if (candidat) {
      if (hasUpdate && preview && candidat.kind !== "douane") {
        return `Mise à jour ${preview.version}, ${formatBytes(preview.bytesTotal)}`;
      }
      switch (candidat.kind) {
        case "verification":
          return "Vérification de ta candidature…";
        case "erreur":
          return "Vérification impossible";
        case "avant":
          return candidat.convocation
            ? `Ta séance : ${jourRelatif(candidat.convocation, now)} ${heure(candidat.convocation)}`
            : "Ta séance de douane";
        case "manquee":
          return candidat.convocation
            ? `Convocation de ${heure(candidat.convocation)}${candidat.ferme ? `, entrée fermée à ${heure(candidat.ferme)}` : ""}`
            : "Entrée de la séance fermée";
        case "hors-jeu":
          return "Oral hors du jeu pour le moment";
        case "candidature":
          return legendePhase(candidat.phase);
        case "douane":
          break;
      }
    }
    if (isBlocked) return "Launcher trop ancien, mise à jour requise";
    if (isChecking) return "Vérification des fichiers…";
    // Avant « prêt à lancer » ou « Vérification impossible », qui
    // contrediraient l'encadré « session expirée » juste au-dessus.
    if (needsRelogin) return "Reconnexion requise";
    if (checkFailed) return "Vérification impossible";
    if (hasUpdate && preview) return `Mise à jour ${preview.version}, ${formatBytes(preview.bytesTotal)}`;
    if (entree) return entree;
    if (serveurFerme) return "Le serveur ne répond pas";
    if (preview) return `v${preview.version}, prêt à lancer`;
    return "";
  })();

  const mot = checkFailed
    ? "Réessayer"
    : hasUpdate
      ? "Mettre à jour"
      : preparer
        ? "Préparer le jeu"
        : enDouane
          ? "Passer la douane"
          : "Jouer";
  useEffect(() => {
    if (!isChecking) motAvant = mot;
  }, [isChecking, mot]);
  const label = !isChecking ? mot : verifLongue ? "Vérification" : motAvant;

  const lockedLabel = !candidat
    ? "Inaccessible"
    : candidat.kind === "avant"
      ? "Passer la douane"
      : candidat.kind === "manquee"
        ? "Séance manquée"
        : candidat.kind === "verification"
          ? "Vérification"
          : candidat.kind === "hors-jeu"
            ? "Oral hors jeu"
            : "Whitelist requise";

  const motEntree = finEntree ? (
    <>
      Entrée ouverte jusqu’à <b>{heure(finEntree)}</b>
      {finEntree > now && `, encore ${duree(finEntree.getTime() - now.getTime())}`}.
    </>
  ) : (
    entree
  );

  // Sous la légende d'un candidat : fenêtre d'entrée, heure d'ouverture, ou le lien vers
  // sa candidature ou sa réservation.
  const suiteCandidat = (() => {
    if (!candidat || isRunning || isDownloading || isLaunching) return null;
    switch (candidat.kind) {
      case "douane":
        // Déjà dit sur la ligne du dessus, sauf si une mise à jour y est annoncée.
        return caption === entree ? null : <p>{motEntree}</p>;
      case "avant":
        return candidat.ouvre ? (
          <p>
            {jeuPrepare ? "Jeu prêt, entrée" : "Entrée"} possible à partir de <b>{heure(candidat.ouvre)}</b>
            {candidat.ouvre.getTime() > now.getTime() ? `, dans ${duree(candidat.ouvre.getTime() - now.getTime())}` : ""}.
          </p>
        ) : null;
      case "manquee":
        return (
          <Bouton variante="lien" to="/whitelist?vue=douane">
            Réserver une autre séance
          </Bouton>
        );
      case "candidature": {
        if (candidat.phase === "ACCEPTE") {
          return (
            <Bouton variante="lien" to="/tickets">
              Ouvrir un ticket
            </Bouton>
          );
        }
        const douane = candidat.phase === "DOUANE_A_RESERVER" || candidat.phase === "DOUANE_A_REVOIR";
        return (
          <Bouton variante="lien" to={douane ? "/whitelist?vue=douane" : "/whitelist"}>
            {douane ? "Réserver ma séance" : "Ma candidature"}
          </Bouton>
        );
      }
      case "hors-jeu":
        return (
          <Bouton variante="lien" to="/whitelist">
            Voir les consignes
          </Bouton>
        );
      case "erreur":
        return (
          <p role="alert">
            {candidat.message}{" "}
            <Bouton variante="lien" onClick={actualiserAcces}>
              Réessayer
            </Bouton>
          </p>
        );
      default:
        return null;
    }
  })();

  // Le grand bouton, ou l'état affiché à sa place : toujours 80 px de haut, rien ne bouge.
  const commande = (() => {
    if (demoProgress != null) return <Jauge mot="Mise à jour" part={demoProgress} />;
    if (isRunning) return <EtatPrincipal>{portee === "douane" ? "En douane" : "En jeu"}</EtatPrincipal>;
    // Avant l'état verrouillé : un candidat qui revient sur l'accueil retrouve son avancement.
    if (isDownloading) return <Jauge mot="Mise à jour" part={partTelechargement(progress)} />;
    if (isLaunching) return <Jauge mot="Préparation" part={partLancement(launch)} />;
    if (isBlocked) return <EtatPrincipal>{isWhitelistGated ? lockedLabel : "Inaccessible"}</EtatPrincipal>;
    return (
      <Bouton
        variante="principal"
        className={isChecking ? "acc-verifie" : undefined}
        data-longue={verifLongue || undefined}
        disabled={isChecking}
        aria-busy={isChecking || undefined}
        onClick={() => void handleClick()}
      >
        {label}
      </Bouton>
    );
  })();

  // La ligne sous le bouton : ce qui se passe, ou qui est en ligne.
  const ligne = (() => {
    if (isRunning) {
      return (
        <>
          {!windowReady && gameRunning ? (
            <b>Ouverture de Minecraft…</b>
          ) : portee === "douane" ? (
            <b>Hall de la douane</b>
          ) : null}
          <Bouton variante="lien" onClick={() => setStopConfirm(true)} disabled={stopping}>
            {stopping ? "Arrêt en cours…" : "Arrêter le jeu"}
          </Bouton>
          <Bouton variante="lien" to="/journal">
            Journal du jeu
          </Bouton>
          <DeuxiemeJeu />
        </>
      );
    }
    if (isDownloading) {
      const total = progress?.bytesTotal ?? preview?.bytesTotal;
      return (
        <>
          <b>{preview?.version ? `Patch ${preview.version}` : "Mise à jour"}</b>
          <span>
            {formatBytes(progress?.bytesDownloaded ?? 0)}
            {total ? ` sur ${formatBytes(total)}` : ""}
          </span>
          {debit !== null && <span className="acc-droite">{formatBytes(debit)}/s</span>}
        </>
      );
    }
    if (isLaunching) {
      return launch ? (
        <>
          <b>
            Étape {launch.step} sur {launch.totalSteps}
          </b>
          <span>{nomEtape(launch.label)}</span>
          {launchPercent != null && <span className="acc-droite">{launchPercent} %</span>}
        </>
      ) : (
        <span>Préparation du lancement…</span>
      );
    }
    if (isBlocked && !isWhitelistGated) {
      return (
        <>
          <span>{caption}</span>
          <Bouton variante="lien" onClick={() => useUpdateStore.getState().requestOpen()}>
            Mettre à jour le launcher
          </Bouton>
        </>
      );
    }
    if (candidat) return entree && caption === entree ? <span>{motEntree}</span> : <b>{caption}</b>;
    // Le temps d'une vérification courte, la ligne reste vide plutôt que de clignoter.
    if (isChecking) return verifLongue ? <span>{caption}</span> : null;
    if (checkFailed || needsRelogin) return <span>{caption}</span>;
    if (hasUpdate && preview) {
      return (
        <>
          <b>Mise à jour {preview.version}</b>
          <span>{formatBytes(preview.bytesTotal)}</span>
          {ferme && <span>Le serveur ne répond pas</span>}
        </>
      );
    }
    return (
      <>
        {serveurFerme ? <b>Le serveur ne répond pas</b> : <EnLigne statut={statut} erreur={erreurStatut} />}
        <span>Launcher {pkg.version}</span>
        <span>Minecraft {mcVersion}</span>
      </>
    );
  })();

  return (
    <div className="acc-jeu">
      {/* Au-dessus du bouton, hors du flux : le bouton reste où il est. */}
      {error && !(checkFailed && horsLigne) && (
        <div role="alert" className="acc-erreur">
          <p className="af-defile">{error.message}</p>
          <div className="af-actions">
            {needsRelogin ? (
              <Bouton onClick={() => void relogin()}>Se reconnecter</Bouton>
            ) : phase === "blocked" && !isWhitelistGated && !isRunning ? (
              <Bouton onClick={() => useUpdateStore.getState().requestOpen()}>Mettre à jour</Bouton>
            ) : isRunning ? (
              // Échec de « Arrêter le jeu » : de quoi réessayer.
              <Bouton onClick={() => setStopConfirm(true)}>Arrêter</Bouton>
            ) : error.kind && REPARER_KINDS.has(error.kind) ? (
              <Bouton to="/settings?tab=game">Réparer le jeu</Bouton>
            ) : null}
            <Bouton variante="lien" onClick={() => setError(null)} aria-label="Masquer l’erreur">
              Masquer
            </Bouton>
          </div>
        </div>
      )}

      {commande}
      <div className="acc-etat" title={!candidat && phase === "ready" && !isRunning ? caption : undefined}>
        {ligne}
        {/* Pas pour un candidat : sa phrase prend déjà toute la ligne. */}
        {!candidat && <Musiques depart={preview?.musiques ?? null} visible={phase === "ready" && !isRunning && demoProgress == null} />}
      </div>
      {suiteCandidat && <div className="acc-suite">{suiteCandidat}</div>}
      <p className="reborn-sr-only" role="status">
        {caption}
      </p>

      <Modale
        ouverte={stopConfirm}
        onFermer={stopping ? undefined : () => setStopConfirm(false)}
        titre="Arrêter le jeu ?"
        alerte
        actions={
          <>
            <Bouton onClick={() => setStopConfirm(false)} disabled={stopping}>
              Annuler
            </Bouton>
            <Bouton variante="petit" onClick={() => void confirmStop()} occupe={stopping}>
              {stopping ? "Arrêt en cours…" : "Arrêter le jeu"}
            </Bouton>
          </>
        }
      >
        Minecraft va être fermé immédiatement, comme une fermeture forcée. Quand c’est possible, préfère quitter depuis le menu
        du jeu.
      </Modale>
    </div>
  );
}

/** Les étapes de game.rs, en mots de joueur ; une étape inconnue garde son nom. */
const ETAPES: Record<string, string> = {
  "Connexion à Minecraft": "connexion à Minecraft",
  "Runtime Java": "Java",
  "Métadonnées Minecraft": "version de Minecraft",
  "Bibliothèques & natives": "bibliothèques du jeu",
  "Téléchargement des ressources": "ressources du jeu",
  "Fabric Loader": "Fabric",
  "Démarrage du jeu": "démarrage du jeu",
};
const nomEtape = (label: string) => ETAPES[label] ?? label;

/** Le bouton pendant que ça avance : la laque le remplit (transform), le pourcentage à droite. */
function Jauge({ mot, part }: { mot: string; part: number }) {
  const pourcent = Math.min(100, Math.round(part * 100));
  return (
    <div
      role="progressbar"
      aria-label={mot}
      aria-valuemin={0}
      aria-valuemax={100}
      aria-valuenow={pourcent}
      className="af-principal af-principal--calme acc-jauge"
    >
      <span className="acc-jauge-plein" style={{ transform: `scaleX(${part})` }} />
      <span>{mot}</span>
      <span>{pourcent} %</span>
    </div>
  );
}

/** Écart entre deux annonces (launcher/musiques.rs) : une plus récente vaut la réponse. */
const ANNONCE_MUSIQUES_MS = 1000;

/** Les musiques qui arrivent encore, au bout de la ligne. Son propre état : le
 *  bouton n'est pas redessiné à chaque annonce. Reste monté, même caché, pour
 *  ne pas manquer la dernière. */
function Musiques({ depart, visible }: { depart: MusiquesProgress | null; visible: boolean }) {
  const [p, setP] = useState(depart);
  // La réponse de la vérification et les annonces ne prennent pas le même chemin : arrivée
  // juste après la dernière annonce, elle laisserait « Musiques 99 % » affiché pour de bon.
  const annonceA = useRef(Number.NEGATIVE_INFINITY);
  useEffect(() => {
    if (performance.now() - annonceA.current > ANNONCE_MUSIQUES_MS) setP(depart);
  }, [depart]);
  useEffect(() => {
    let off: (() => void) | null = null;
    let mort = false;
    void onMusiquesProgress((m) => {
      annonceA.current = performance.now();
      setP(m);
    }).then((u) => {
      if (mort) u();
      else off = u;
    });
    return () => {
      mort = true;
      off?.();
    };
  }, []);
  if (!visible || !p) return null;
  // Arrondi vers le bas : jamais « 100 % » tant qu'il en manque.
  const pourcent = Math.floor((p.octetsRecus / Math.max(p.octetsTotal, 1)) * 100);
  return (
    <span className="acc-droite" title="Elles arrivent en arrière-plan : tu peux jouer sans les attendre.">
      Musiques {pourcent} %
    </span>
  );
}

/** Joueurs en ligne, d'après le vrai statut du serveur. */
function EnLigne({ statut, erreur }: { statut: ServerStatus | null; erreur: string | null }) {
  if (erreur) return <span title={erreur}>Statut du serveur indisponible</span>;
  // Première lecture en cours, ou une seule réponse manquée : on n'annonce rien de faux.
  if (!statut?.online) return <span>Connexion au serveur…</span>;
  const { online, max } = statut.players;
  const joueurs = `${online} joueur${online > 1 ? "s" : ""}`;
  const details = [statut.version && `Serveur ${statut.version}`, statut.latencyMs != null && `latence ${statut.latencyMs} ms`]
    .filter(Boolean)
    .join(", ");
  return (
    <b title={details || undefined}>
      {max > 0 ? `${joueurs} sur ${max}` : `${joueurs} en ligne`}
    </b>
  );
}

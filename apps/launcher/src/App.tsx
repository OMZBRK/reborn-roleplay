import { lazy, Suspense, useCallback, useEffect, useLayoutEffect, useState, type ComponentType } from "react";
import { Navigate, Route, Routes, useLocation, useSearchParams } from "react-router";
import { MotionConfig } from "framer-motion";
import { AuthenticatedLayout } from "./components/AuthenticatedLayout";
import { Cloche } from "./components/coque/Cloche";
import { useCandidat } from "./components/coque/compte";
import { ResumeSplash } from "./components/ResumeSplash";
import { WindowControls } from "./components/shell/WindowControls";
import { RouteErrorBoundary, RouteFallback } from "./components/shell/RouteBoundary";
import { EmplacementMac } from "./components/system/EmplacementMac";
import { UpdateController } from "./components/system/UpdateController";
import { useAuthStore } from "./stores/auth-store";
import { useSettingsStore } from "./stores/settings-store";
import { estUnePanne, resumeSession } from "./lib/auth";
import { formatIpcError, isIpcErrorKind } from "./lib/errors";
import { estMac } from "./lib/plateforme";

// Pages chargées à la demande : le bundle de démarrage ne contient plus que
// la coque (cadre, menu, ouverture). Chaque page a son chunk ; `preload`
// lance son import sans la rendre. Login + Home sont préchargés pendant la
// reprise de session (l'un des deux s'affiche juste après), le reste quand
// le navigateur est au repos, pour que chaque navigation soit instantanée.
type PageModule<K extends string> = Record<K, ComponentType>;

function page<M extends PageModule<K>, K extends string>(load: () => Promise<M>, name: K) {
  let pending: Promise<{ default: ComponentType }> | null = null;
  // Promesse partagée entre preload() et React.lazy : un seul import.
  const factory = () => (pending ??= load().then((m) => ({ default: m[name] })));
  return Object.assign(lazy(factory), { preload: factory });
}

const Login = page(() => import("./routes/Login"), "Login");
const Home = page(() => import("./routes/Home"), "Home");
const HomeCandidat = page(() => import("./routes/HomeCandidat"), "HomeCandidat");
const Whitelist = page(() => import("./routes/Whitelist"), "Whitelist");
const Personnages = page(() => import("./routes/Personnages"), "Personnages");
const Carte = page(() => import("./routes/Map"), "Map");
const Captures = page(() => import("./routes/Captures"), "Captures");
const Shop = page(() => import("./routes/Shop"), "Shop");
const Docs = page(() => import("./routes/Docs"), "Docs");
const Journal = page(() => import("./routes/Journal"), "Journal");
// Page d'essai du style : développement seulement, absente du launcher livré.
const Socle = import.meta.env.DEV ? page(() => import("./dev/Socle"), "Socle") : null;
const Mods = page(() => import("./routes/Mods"), "Mods");
const Rules = page(() => import("./routes/Rules"), "Rules");
const Lore = page(() => import("./routes/Lore"), "Lore");
const Patchnotes = page(() => import("./routes/Patchnotes"), "Patchnotes");
const Tickets = page(() => import("./routes/Tickets"), "Tickets");
const Settings = page(() => import("./routes/Settings"), "Settings");

const IDLE_PAGES = [
  Whitelist,
  Personnages,
  Carte,
  Captures,
  Shop,
  Docs,
  Journal,
  Mods,
  Rules,
  Lore,
  Patchnotes,
  Tickets,
  Settings,
];

/** Précharge les pages restantes quand le fil principal est libre. */
function preloadWhenIdle(): () => void {
  const run = () => {
    for (const p of IDLE_PAGES) {
      p.preload().catch((e: unknown) => console.warn("[ui] préchargement d’une page impossible :", e));
    }
  };
  if (typeof window.requestIdleCallback === "function") {
    const id = window.requestIdleCallback(run, { timeout: 4000 });
    return () => window.cancelIdleCallback(id);
  }
  const id = window.setTimeout(run, 1500);
  return () => window.clearTimeout(id);
}

/** L'accueil du joueur, ou celui de qui n'est pas encore accepté. */
function Accueil() {
  return useCandidat() ? <HomeCandidat /> : <Home />;
}

/** Ancienne page « RP » : chaque onglet a maintenant sa page. */
const ANCIENS_ONGLETS: Record<string, string> = {
  map: "/map",
  screenshots: "/screenshots",
  feed: "/screenshots?tab=communaute",
  character: "/personnages",
};
function AncienRp() {
  const [params] = useSearchParams();
  return <Navigate to={ANCIENS_ONGLETS[params.get("tab") ?? ""] ?? "/map"} replace />;
}

export function App() {
  const isAuthenticated = useAuthStore((s) => s.isAuthenticated);
  const isResuming = useAuthStore((s) => s.isResuming);
  const user = useAuthStore((s) => s.user);
  const discordGateSkipped = useAuthStore((s) => s.discordGateSkipped);
  const location = useLocation();
  const setSession = useAuthStore((s) => s.setSession);
  const setResuming = useAuthStore((s) => s.setResuming);
  const loadSavedAccounts = useAuthStore((s) => s.loadSavedAccounts);
  const font = useSettingsStore((s) => s.ui.font);

  // Applique la police d'affichage choisie (pref UI localStorage) sur <html>.
  // Un seul attribut data-font pilote le swap CSS de --font-sans (cf
  // globals.css :root[data-font="arcade"]). S'exécute au boot (restauration)
  // et à chaque changement du toggle (application live).
  useEffect(() => {
    const root = document.documentElement;
    if (font === "arcade") root.dataset.font = "arcade";
    else delete root.dataset.font;
  }, [font]);

  // Panne à la reprise : sa cause, à l'écran d'ouverture. `essai` relance la reprise.
  const [panne, setPanne] = useState<string | null>(null);
  const [essai, setEssai] = useState(0);
  const reessayer = useCallback(() => {
    setPanne(null);
    setEssai((n) => n + 1);
  }, []);

  useEffect(() => {
    let cancelled = false;
    // Une des deux pages s'affiche dès la fin de la reprise : on charge
    // leur code pendant que le splash est à l'écran.
    void Login.preload().catch(() => {});
    void Home.preload().catch(() => {});
    void HomeCandidat.preload().catch(() => {});
    (async () => {
      const loadAccounts = loadSavedAccounts().catch(() => {
        // Premier boot : fichier saved-accounts.json absent → on démarre
        // avec savedAccounts = []. Pas d'erreur à remonter.
      });
      let cause: string | null = null;
      try {
        const session = await resumeSession();
        if (!cancelled) setSession(session);
      } catch (e) {
        console.warn("[auth] reprise de session impossible :", e);
        if (estUnePanne(e)) {
          // Serveur ou réseau en panne : le compte est toujours bon. L'écran de
          // connexion ferait croire à une déconnexion : on reste à l'ouverture.
          cause = formatIpcError(e);
        } else if (!cancelled && !isIpcErrorKind(e, "no_stored_credentials", "stored_credentials_expired")) {
          // Session refusée : on tombe sur /login, avec la vraie cause affichée
          // à l'étape Microsoft (sinon le joueur referait tout l'OAuth pour
          // retomber dessus). Silence seulement quand il n'y a simplement rien
          // à reprendre.
          useAuthStore.getState().setError(formatIpcError(e, "Reprise de ta session impossible"));
        }
      }
      await loadAccounts;
      if (cancelled) return;
      if (cause) setPanne(cause);
      else setResuming(false);
    })();
    return () => {
      cancelled = true;
    };
  }, [essai, setSession, setResuming, loadSavedAccounts]);

  // Écran d'accueil (Player ID, cf docs/pilotage/DECISIONS.md) : comptes
  // Microsoft ET Discord requis. Tant que Discord n'est pas lié, le user
  // authentifié reste sur /login (étape 2 de la carte d'accueil).
  const needsDiscord = isAuthenticated && !user?.discord && !discordGateSkipped;
  const canEnter = isAuthenticated && !needsDiscord;
  const avecMenu = canEnter && !isResuming && location.pathname !== "/login";

  // Barre latérale réduite : sa largeur est une variable CSS de toute la fenêtre (page, zone
  // de déplacement, bandeaux). L'écran de connexion n'a pas de barre.
  const menuReduit = useSettingsStore((s) => s.ui.menuReduit);
  useLayoutEffect(() => {
    const root = document.documentElement;
    if (avecMenu && menuReduit) root.dataset.menu = "reduit";
    else delete root.dataset.menu;
  }, [avecMenu, menuReduit]);

  // Une fois dans le launcher, le reste des pages se charge au repos.
  useEffect(() => {
    if (!canEnter || isResuming) return;
    return preloadWhenIdle();
  }, [canEnter, isResuming]);

  return (
    // reducedMotion="user" : framer-motion coupe ses animations de
    // déplacement / échelle quand Windows demande moins d'animations.
    <MotionConfig reducedMotion="user">
      <div className="relative h-screen overflow-hidden bg-background">
        <div className="relative flex h-full min-h-0 flex-col">
          {isResuming ? (
            <ResumeSplash panne={panne} onReessayer={reessayer} onAutreCompte={() => setResuming(false)} />
          ) : (
            <RouteErrorBoundary resetKey={location.pathname}>
              <Suspense fallback={<RouteFallback />}>
                <Routes>
                  <Route path="/login" element={<Login />} />

                  <Route
                    element={canEnter ? <AuthenticatedLayout /> : <Navigate to="/login" replace />}
                  >
                    <Route path="/home" element={<Accueil />} />
                    <Route path="/shop" element={<Shop />} />
                    <Route path="/whitelist" element={<Whitelist />} />
                    <Route path="/personnages" element={<Personnages />} />
                    <Route path="/map" element={<Carte />} />
                    <Route path="/screenshots" element={<Captures />} />
                    <Route path="/journal" element={<Journal />} />
                    {/* Anciennes adresses. */}
                    <Route path="/character" element={<Navigate to="/personnages" replace />} />
                    <Route path="/rp" element={<AncienRp />} />
                    <Route path="/feed" element={<Navigate to="/screenshots?tab=communaute" replace />} />
                    <Route path="/mods" element={<Mods />} />
                    <Route path="/rules/:slug?" element={<Rules />} />
                    <Route path="/lore/:slug?" element={<Lore />} />
                    <Route path="/patchnotes" element={<Patchnotes />} />
                    <Route path="/tickets" element={<Tickets />} />
                    <Route path="/docs" element={<Docs />} />
                    {Socle && <Route path="/socle" element={<Socle />} />}
                    <Route path="/settings" element={<Settings />} />
                  </Route>

                  <Route path="*" element={<Navigate to={canEnter ? "/home" : "/login"} replace />} />
                </Routes>
              </Suspense>
            </RouteErrorBoundary>
          )}
        </div>

        {/* La zone qui déplace la fenêtre, puis les commandes : sur tous les écrans
            (connexion, reprise, launcher). Windows : -webkit-app-region, lue dans
            l'ordre de la page, donc les commandes (no-drag) viennent APRÈS. Sous
            l'emblème du menu, seuls les 26 premiers px déplacent la fenêtre, pour ne pas
            avaler son clic. Mac : -webkit-app-region n'existe pas, c'est
            data-tauri-drag-region, et le menu commence plus bas que la zone. */}
        <div className="af-glisse" aria-hidden>
          {avecMenu && !estMac && <div className="drag-region af-glisse-menu" />}
          <div className="drag-region flex-1" data-tauri-drag-region={estMac ? "" : undefined} />
        </div>
        <div className="af-commandes no-drag">
          {avecMenu && <Cloche />}
          <WindowControls />
        </div>

        {/* Updater monté au top-level pour poller dès le boot, même sur
            l'écran de login / resume — sinon le user qui ne se connecte
            pas tout de suite ne voit jamais la modale de MAJ. La modale
            de UpdateController est elle-même conditionnelle (rend null
            quand state.kind === 'idle'), donc zéro overhead visuel
            tant qu'aucune MAJ n'est dispo. */}
        <UpdateController />
        {estMac && <EmplacementMac />}
      </div>
    </MotionConfig>
  );
}

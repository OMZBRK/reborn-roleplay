import { useEffect, useRef, useState, type ReactNode } from "react";
import { useNavigate } from "react-router";
import pkg from "../../package.json";
import { useAuthStore } from "../stores/auth-store";
import type { LauncherUser } from "../stores/auth-store";
import {
  devLogin,
  forgetAccount,
  loginWithMicrosoft,
  loginWithSavedAccount,
  logout,
} from "../lib/auth";
import { formatIpcError, isIpcErrorKind } from "../lib/errors";
import { Bouton, EMBLEME, EtatPrincipal, Mascotte, Plan, Scene, Voile } from "../components/affiches";
import { ComptesEnregistres } from "../components/login/ComptesEnregistres";
import { useDiscordLink } from "../hooks/use-discord-link";
import type { SavedAccount } from "../lib/types";
import {
  APERCU_ACCOUNTS,
  APERCU_DISCORD,
  APERCU_USER,
  readApercu,
  type ApercuPhase,
} from "../lib/login-preview";

// La connexion : la Grande Porte la nuit et le Veilleur, comme l'accueil du candidat
// (mêmes places, classes .cnd-porte de candidat.css). Deux comptes, un seul bouton à la fois :
//   1. Compte Microsoft → auth_login_microsoft / auth_login_with_saved_account
//   2. Compte Discord   → discord_link_start + polling auth_me (useDiscordLink,
//      même logique que Paramètres > Connexions)
// Les deux faits, suite normale : whitelist pour un PLAYER, accueil sinon.
// App.tsx renvoie ici tout user authentifié sans Discord lié.

type Phase = "microsoft" | "discord" | "attente" | "fini";

export function Login() {
  const navigate = useNavigate();
  // Aperçu DEV-ONLY (?apercu=etape1|etape2|attente|fini) pour les captures
  // hors Tauri ; toujours null en release.
  const [pv, setPv] = useState<ApercuPhase | null>(readApercu);

  const storeUser = useAuthStore((s) => s.user);
  const isAuthenticated = useAuthStore((s) => s.isAuthenticated);
  const isLoading = useAuthStore((s) => s.isLoading);
  const authError = useAuthStore((s) => s.error);
  const storeAccounts = useAuthStore((s) => s.savedAccounts);
  const setSession = useAuthStore((s) => s.setSession);
  const setLoading = useAuthStore((s) => s.setLoading);
  const setError = useAuthStore((s) => s.setError);
  const addSavedAccount = useAuthStore((s) => s.addSavedAccount);
  const removeSavedAccount = useAuthStore((s) => s.removeSavedAccount);
  const setDiscordGateSkipped = useAuthStore((s) => s.setDiscordGateSkipped);
  const discord = useDiscordLink();

  const user: LauncherUser | null = pv
    ? pv === "etape1"
      ? null
      : { ...APERCU_USER, discord: pv === "fini" ? APERCU_DISCORD : null }
    : storeUser;
  const authed = pv ? pv !== "etape1" : isAuthenticated && !!storeUser;
  const accounts = pv ? APERCU_ACCOUNTS : storeAccounts;
  const waiting = pv ? pv === "attente" : discord.waiting;

  const phase: Phase = !authed
    ? "microsoft"
    : user?.discord
    ? "fini"
    : waiting
    ? "attente"
    : "discord";
  const error = phase === "microsoft" ? authError : discord.error;
  const busy = !pv && (isLoading || discord.linking);

  // Les deux comptes faits → suite normale.
  const destination = user?.role === "PLAYER" ? "/whitelist" : "/home";
  useEffect(() => {
    if (phase !== "fini" || pv) return;
    const t = window.setTimeout(() => navigate(destination, { replace: true }), 1400);
    return () => window.clearTimeout(t);
  }, [phase, pv, destination, navigate]);

  // Le bouton change avec l'étape : s'il avait le focus, le suivant le reprend.
  const action = useRef<HTMLDivElement>(null);
  const etapeVue = useRef(phase);
  useEffect(() => {
    if (etapeVue.current === phase) return;
    etapeVue.current = phase;
    if (document.activeElement === document.body) action.current?.querySelector("button")?.focus({ preventScroll: true });
  }, [phase]);

  async function runInteractiveLogin() {
    if (pv) return setPv("etape2");
    setLoading(true);
    setError(null);
    try {
      const session = await loginWithMicrosoft();
      await persistAccount(session.user, addSavedAccount);
      setSession(session);
    } catch (err) {
      // Fenêtre Microsoft fermée volontairement : pas une erreur à afficher.
      setError(
        isIpcErrorKind(err, "user_canceled")
          ? null
          : formatIpcError(err, "Connexion Microsoft impossible"),
      );
    } finally {
      setLoading(false);
    }
  }

  async function handleDevLogin() {
    setLoading(true);
    setError(null);
    try {
      const session = await devLogin("OMZ");
      await persistAccount(session.user, addSavedAccount);
      setSession(session);
    } catch (err) {
      setError(formatIpcError(err, "Connexion de développement impossible"));
    } finally {
      setLoading(false);
    }
  }

  async function handleRemoveSaved(account: SavedAccount) {
    if (pv) return;
    // Best-effort : slots keyring per-uuid (Rust) puis entrée plugin-store.
    try {
      await forgetAccount(account.minecraftUuid);
    } catch {
      // Slots déjà vides ou keyring inaccessible : on retire quand même la puce.
    }
    try {
      await removeSavedAccount(account.pseudo);
    } catch (err) {
      setError(formatIpcError(err, `Impossible de retirer ${account.pseudo} de la liste`));
    }
  }

  async function handlePickSaved(account: SavedAccount) {
    if (pv) return setPv("etape2");
    setLoading(true);
    setError(null);
    try {
      const session = await loginWithSavedAccount(account.minecraftUuid);
      await persistAccount(session.user, addSavedAccount);
      setSession(session);
    } catch (err) {
      if (isIpcErrorKind(err, "no_stored_credentials", "stored_credentials_expired")) {
        // Pas de refresh utilisable → OAuth interactif.
        setLoading(false);
        await runInteractiveLogin();
        return;
      }
      setError(formatIpcError(err, `Reconnexion de ${account.pseudo} impossible`));
    } finally {
      setLoading(false);
    }
  }

  async function handleSwitchAccount() {
    if (pv) return setPv("etape1");
    discord.cancel();
    discord.setError(null);
    try {
      await logout();
    } catch (err) {
      // Révocation côté serveur ratée (hors ligne…) : la session locale est
      // effacée quand même, on n'empêche pas de changer de compte.
      console.warn("[auth] déconnexion incomplète :", err);
    } finally {
      setSession(null);
    }
  }

  const etapes: { nom: string; mot: ReactNode; etat: "fait" | "ici" | "suite" }[] = [
    {
      nom: "Compte Microsoft",
      mot: !user ? (
        "Celui de ton Minecraft Java."
      ) : phase === "fini" ? (
        user.minecraftUsername
      ) : (
        <>
          {user.minecraftUsername}
          <Bouton variante="lien" onClick={handleSwitchAccount} title="Ce n’est pas toi ?">
            Changer de compte
          </Bouton>
        </>
      ),
      etat: phase === "microsoft" ? "ici" : "fait",
    },
    {
      nom: "Compte Discord",
      mot: user?.discord ? `@${user.discord.username}` : "Nécessaire pour rejoindre le serveur.",
      etat: phase === "fini" ? "fait" : phase === "microsoft" ? "suite" : "ici",
    },
  ];

  return (
    <Scene className="cnd-porte acc-connexion">
      <Plan photo="candidatCiel" />
      <h1 className="af-grand af-monte cnd-porte-titre">Bienvenue</h1>
      <Plan photo="candidatDevant" />
      <Voile />
      <div aria-hidden className="cnd-porte-ombre" />
      <Mascotte pose="veilleur" lumiere="nuit" vedette />
      <p className="af-lieu">Konoha, la Grande Porte</p>

      <div ref={action} className="cnd-porte-action af-pose">
        {error && (
          <div role="alert" className="acc-erreur">
            <p className="af-defile">{error}</p>
          </div>
        )}
        {phase === "microsoft" && (
          <>
            <Bouton variante="principal" occupe={busy} onClick={runInteractiveLogin} aria-label="Se connecter avec Microsoft">
              {busy ? "Connexion…" : "Se connecter"}
            </Bouton>
            <p className="cnd-porte-mot">Avec le compte Microsoft de ton Minecraft Java.</p>
          </>
        )}
        {phase === "discord" && (
          <>
            <Bouton variante="principal" occupe={busy} onClick={() => (pv ? setPv("attente") : discord.link())}>
              Lier Discord
            </Bouton>
            <p className="cnd-porte-mot">
              <span>La page de Discord s’ouvre dans ton navigateur.</span>
            </p>
          </>
        )}
        {phase === "attente" && (
          <>
            <EtatPrincipal>En attente…</EtatPrincipal>
            <p className="cnd-porte-mot acc-attente">
              <span>Autorise Reborn dans ton navigateur.</span>
              <Bouton variante="lien" onClick={() => !pv && discord.reopen()}>
                Rouvrir la page
              </Bouton>
              <Bouton variante="lien" onClick={() => (pv ? setPv("etape2") : discord.cancel())}>
                Annuler
              </Bouton>
            </p>
          </>
        )}
        {phase === "fini" && (
          <>
            <Bouton variante="principal" onClick={() => !pv && navigate(destination, { replace: true })}>
              Entrer
            </Bouton>
            <p className="cnd-porte-mot" role="status">
              Tout est prêt. Bonne aventure !
            </p>
          </>
        )}
      </div>

      <div className="acc-colonne">
        <div className="af-marque">
          <img src={EMBLEME.src} srcSet={`${EMBLEME.src} 1x, ${EMBLEME.net} 2.5x`} alt="" width={46} height={46} draggable={false} />
          <span className="af-marque-nom">Reborn</span>
        </div>
        {phase === "microsoft" && (
          <ComptesEnregistres comptes={accounts} occupe={busy} onChoisir={handlePickSaved} onOublier={handleRemoveSaved} />
        )}
        {import.meta.env.DEV && !pv && phase === "microsoft" && (
          <Bouton variante="lien" className="acc-dev" onClick={handleDevLogin} disabled={busy}>
            [DEV] Sans Microsoft
          </Bouton>
        )}
        {import.meta.env.DEV && !pv && (phase === "discord" || phase === "attente") && (
          <Bouton variante="lien" className="acc-dev" onClick={() => setDiscordGateSkipped(true)}>
            [DEV] Sans Discord
          </Bouton>
        )}
      </div>

      <ol className="cnd-porte-frise af-pose acc-etapes" aria-label="Les deux comptes à relier">
        {etapes.map((e) => (
          <li key={e.nom} data-etat={e.etat} aria-current={e.etat === "ici" ? "step" : undefined}>
            <strong>{e.nom}</strong>
            <span>{e.mot}</span>
          </li>
        ))}
      </ol>
      <p className="af-petit acc-mention">
        Launcher {pkg.version}
        <br />
        Non affilié à Microsoft, Mojang ou Discord.
      </p>
    </Scene>
  );
}

async function persistAccount(
  user: LauncherUser,
  add: (a: SavedAccount) => Promise<void>,
): Promise<void> {
  try {
    await add({
      pseudo: user.minecraftUsername,
      lastSeen: new Date().toISOString(),
      seed: user.minecraftUuid,
      minecraftUuid: user.minecraftUuid,
    });
  } catch {
    // Écriture plugin-store en échec : on ne bloque pas la connexion.
  }
}

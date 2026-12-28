import { useEffect, useRef, useState, type ReactNode } from "react";
import { Bouton, EtatPrincipal, Mascotte, Plan, Scene, Voile } from "../affiches";
import { usePolling } from "../../hooks/use-polling";
import {
  lireBrouillon,
  lireCandidature,
  lireOptions,
  type AccesJeu,
  type CandidatureMe,
  type CandidatureOptions,
  type PhaseCandidature,
} from "../../lib/candidature";
import { formatIpcError } from "../../lib/errors";
import { useAuthStore } from "../../stores/auth-store";
import { useGameRunning } from "../../stores/game-store";
import { useLaunchStore } from "../../stores/launch-store";
import { useWhitelistStore } from "../../stores/whitelist-store";
import { useAccesJeu } from "../home/acces-jeu";
import { PlayButton } from "../home/PlayButton";
import { dateDe, heure, jourLong, jourRelatif, majuscule, quand } from "./format";
import { useMaintenant } from "./horloge";
import { depuisBrouillon, formulaireVide, manques, OPTIONS_DEFAUT, type Formulaire, type OngletId } from "./regles";

// L'accueil de celui qui n'est pas encore entré : la Grande Porte la nuit, le Veilleur,
// un seul bouton selon la PHASE calculée par l'API (GET /whitelist/me › suivi.phase), et
// les quatre étapes jusqu'à Konoha. Aucun délai de lecture promis.
//
// Dès que le jeu entre en scène (séance réservée, préparation, partie en cours), c'est le
// vrai bouton de lancement (PlayButton) qui prend la place : lui seul sait préparer,
// mettre à jour, ouvrir la douane dans sa fenêtre horaire et arrêter le jeu.

const SUIVI_POLL_MS = 60_000;
const VERS_DOUANE = "/whitelist?vue=douane";

// ──────────────────────────────────────────────────────
//  Où il en est
// ──────────────────────────────────────────────────────

/** Ce qui manque au brouillon ; null : rien d'écrit pour l'instant. */
type Avancee = { reste: OngletId[]; village: string | null } | null;

const RESTE: Record<Exclude<OngletId, "envoi">, string> = {
  vous: "ta présentation",
  personnage: "ton personnage",
  village: "ton village",
  histoire: "l’histoire",
  voix: "la voix",
};

/** « l'histoire, la voix et l'envoi ». */
const enumerer = (mots: string[]) =>
  mots.length < 2 ? mots.join("") : `${mots.slice(0, -1).join(", ")} et ${mots[mots.length - 1]}`;

function phraseReste(reste: OngletId[]): string {
  if (reste.length === 0) return "Tout est rempli, il ne reste que l’envoi.";
  return `Il te reste ${enumerer([...reste.map((o) => RESTE[o as keyof typeof RESTE]), "l’envoi"])}.`;
}

/** Le brouillon le plus récent, du serveur ou de ce PC (même règle que le formulaire). */
async function lireAvancee(compte: string | null, options: CandidatureOptions): Promise<Avancee> {
  const copie = useWhitelistStore.getState().copieLocale;
  const local = copie && copie.compte === compte ? copie : null;
  const serveur = await lireBrouillon()
    .then((r) => r?.brouillon ?? null)
    .catch((e: unknown) => {
      console.warn("[accueil] brouillon non lu :", e);
      return null;
    });
  const plein = (f: Formulaire | null) => (f && !formulaireVide({ ...f, micTeste: false }) ? f : null);
  const fs = plein(serveur ? depuisBrouillon(serveur.data, options) : null);
  const fl = plein(local ? depuisBrouillon(local.data, options) : null);
  const choisi = fs && fl && serveur && local ? (Date.parse(local.majLe) > Date.parse(serveur.updatedAt) ? fl : fs) : (fs ?? fl);
  if (!choisi && !serveur?.voix) return null;
  const f = choisi ?? depuisBrouillon(serveur?.data, options);
  const d = serveur?.voix?.durationSec ?? null;
  const voixOk = !!serveur?.voix && (d === null || (d >= options.voix.dureeMinSec && d <= options.voix.dureeMaxSec));
  const liste = manques(f, { options, voixOk, editable: () => true });
  return { reste: [...new Set(liste.map((m) => m.onglet))], village: f.village };
}

type Etat =
  | { kind: "chargement" }
  | { kind: "erreur"; message: string }
  | { kind: "ok"; me: CandidatureMe | null; avancee: Avancee };

// ──────────────────────────────────────────────────────
//  Ce que l'écran montre
// ──────────────────────────────────────────────────────

type Vue = {
  /** Le grand bouton ; sans `to`, un état affiché à sa place. `jeu` : le bouton de lancement. */
  bouton: { mot: string; to?: string } | "jeu";
  phrase?: ReactNode;
  lien?: { mot: string; to: string };
};

function vuePhase(phase: PhaseCandidature, me: CandidatureMe | null, avancee: Avancee, acces: AccesJeu | null, now: Date): Vue {
  const suivi = me?.suivi ?? null;
  const enJeu = suivi?.douaneEnJeu ?? true;
  switch (phase) {
    case "BROUILLON":
      return avancee
        ? { bouton: { mot: "Reprendre", to: "/whitelist" }, phrase: phraseReste(avancee.reste) }
        : { bouton: { mot: "Candidater", to: "/whitelist" }, phrase: "Le Veilleur ouvre à ceux qui ont une histoire." };
    case "ECRIT_EN_ATTENTE":
      return {
        bouton: { mot: "Écrit envoyé" },
        phrase: "Le staff te lit, sa réponse arrive ici et sur Discord.",
        lien: { mot: "Voir le suivi", to: "/whitelist" },
      };
    case "ECRIT_A_REVOIR":
      return {
        bouton: { mot: "Corriger", to: "/whitelist" },
        phrase: "Quelques points à reprendre, le reste de ton dossier est gardé.",
      };
    case "DOUANE_A_RESERVER": {
      const ferme = acces?.refus?.kind === "douane_closed" ? dateDe(acces.fermeAt) : null;
      return {
        bouton: { mot: "Réserver", to: VERS_DOUANE },
        phrase: ferme ? (
          <>
            <b>Séance manquée.</b> L’entrée a fermé à {heure(ferme)}.
          </>
        ) : enJeu ? (
          "Ton écrit est accepté, choisis ta séance de douane."
        ) : (
          "Ton écrit est accepté, choisis ta séance d’oral."
        ),
      };
    }
    case "DOUANE_RESERVEE": {
      const convocation = dateDe(suivi?.reservation?.convocationAt ?? acces?.convocationAt);
      if (acces?.refus?.kind === "douane_hors_jeu" || (!acces && !enJeu)) {
        return {
          bouton: { mot: "Oral réservé" },
          phrase: convocation
            ? `${majuscule(quand(convocation))}, les consignes arrivent dans ton suivi.`
            : "Les consignes arrivent dans ton suivi.",
        };
      }
      if (acces?.refus?.kind === "douane_closed") {
        const ferme = dateDe(acces.fermeAt);
        return {
          bouton: { mot: "Réserver", to: VERS_DOUANE },
          phrase: (
            <>
              <b>Séance manquée.</b> {ferme ? `L’entrée a fermé à ${heure(ferme)}.` : "Choisis-en une autre."}
            </>
          ),
        };
      }
      // Arrivé au hall, entrée refermée : la décision de l'examinateur suit.
      if (acces && !acces.autorise && acces.refus?.kind !== "douane_not_open") {
        return {
          bouton: { mot: "Oral passé" },
          phrase: "La décision de l’examinateur arrive ici et sur Discord.",
          lien: { mot: "Voir le suivi", to: "/whitelist" },
        };
      }
      return { bouton: "jeu" };
    }
    case "DOUANE_A_REVOIR": {
      const des = dateDe(suivi?.reservableDes);
      return {
        bouton: { mot: "Réserver", to: VERS_DOUANE },
        phrase:
          des && des > now
            ? `Ton écrit est gardé, repasse l’oral dès ${jourLong(des)}.`
            : "Ton écrit est gardé, il te reste à repasser l’oral.",
        lien: { mot: "Lire le motif", to: "/whitelist" },
      };
    }
    case "REFUSE": {
      const des = dateDe(suivi?.canReapplyAt);
      return des && des > now
        ? {
            bouton: { mot: "Refusé" },
            phrase: `Tu pourras recommencer ${quand(des)}.`,
            lien: { mot: "Lire le commentaire", to: "/whitelist" },
          }
        : {
            bouton: { mot: "Recommencer", to: "/whitelist" },
            phrase: "Tu peux écrire une nouvelle candidature, le commentaire du staff est dans ton suivi.",
          };
    }
    // Accepté, mais le grade du compte n'a pas encore suivi (relu chaque minute, acces-jeu.ts).
    default:
      return {
        bouton: { mot: "Accepté" },
        phrase: "Bienvenue ! Ton compte se met à jour, le jeu s’ouvre juste après.",
        lien: { mot: "Un souci ? Ouvre un ticket", to: "/tickets" },
      };
  }
}

type EtatEtape = "fait" | "ici" | "refus" | "suite";

function etapes(phase: PhaseCandidature, me: CandidatureMe | null, village: string, now: Date): { nom: string; mot: ReactNode; etat: EtatEtape }[] {
  const enJeu = me?.suivi.douaneEnJeu ?? true;
  const convocation = phase === "DOUANE_RESERVEE" ? dateDe(me?.suivi.reservation?.convocationAt) : null;
  const oralRefuse = phase === "REFUSE" && me?.suivi.refusPar === "ORAL";
  const ou = {
    BROUILLON: 0,
    ECRIT_A_REVOIR: 0,
    ECRIT_EN_ATTENTE: 1,
    DOUANE_A_RESERVER: 2,
    DOUANE_RESERVEE: 2,
    DOUANE_A_REVOIR: 2,
    REFUSE: oralRefuse ? 2 : 1,
    ACCEPTE: 3,
  }[phase];
  return [
    { nom: "Ta candidature", mot: phase === "ECRIT_A_REVOIR" ? "À corriger, puis à renvoyer." : "Six étapes, un quart d’heure environ." },
    { nom: "Lecture par le staff", mot: "Une réponse ici et sur Discord." },
    {
      nom: enJeu ? "La douane" : "L’oral",
      mot:
        phase === "DOUANE_RESERVEE" ? (
          // Heure, fenêtre d'entrée, changement ou annulation : la page de la séance.
          <Bouton variante="lien" to={VERS_DOUANE}>
            {convocation ? `Ta séance, ${jourRelatif(convocation, now)} à ${heure(convocation)}` : "Ta séance"}
          </Bouton>
        ) : phase === "DOUANE_A_REVOIR" ? (
          "À repasser."
        ) : enJeu ? (
          "Un oral à la voix, en jeu."
        ) : (
          "Un oral à la voix."
        ),
    },
    { nom: village, mot: "Tu crées ton ninja et tu entres." },
  ].map((e, i) => {
    const refus = phase === "REFUSE" && i === ou;
    const etat: EtatEtape = i < ou ? "fait" : refus ? "refus" : i === ou ? "ici" : "suite";
    return { ...e, etat, mot: etat === "fait" ? "Fait." : etat === "refus" ? "Refusé." : e.mot };
  });
}

// ──────────────────────────────────────────────────────
//  La page
// ──────────────────────────────────────────────────────

export function AccueilCandidat() {
  const compte = useAuthStore((s) => s.user?.id ?? null);
  const { acces } = useAccesJeu();
  const [etat, setEtat] = useState<Etat>({ kind: "chargement" });
  const options = useRef<CandidatureOptions>(OPTIONS_DEFAUT);
  const optionsLues = useRef(false);

  const relire = usePolling(async (signal) => {
    try {
      const me = await lireCandidature();
      let avancee: Avancee = null;
      if ((me?.suivi?.phase ?? "BROUILLON") === "BROUILLON") {
        if (!optionsLues.current) {
          // Bornes et listes de l'API ; les mêmes valeurs en repli, comme le formulaire.
          const o = await lireOptions().catch(() => null);
          if (o && o.formVersion === 2 && Array.isArray(o.villages) && o.bornes) {
            options.current = o;
            optionsLues.current = true;
          }
        }
        avancee = await lireAvancee(compte, options.current);
      }
      if (!signal.aborted) setEtat({ kind: "ok", me: me?.suivi ? me : null, avancee });
    } catch (e) {
      if (signal.aborted) return;
      const message = formatIpcError(e, "État de ta candidature indisponible");
      // Déjà affiché : on garde, le tour suivant réessaie.
      setEtat((avant) => (avant.kind === "ok" ? avant : { kind: "erreur", message }));
    }
  }, SUIVI_POLL_MS);

  // L'accès au jeu, relu au retour sur la fenêtre et pile aux bornes de la séance, voit la
  // phase changer avant ce sondage : on relit aussitôt.
  const phaseLue = etat.kind === "ok" ? (etat.me?.suivi.phase ?? "BROUILLON") : null;
  const phaseAcces = acces?.phase ?? null;
  useEffect(() => {
    if (phaseLue && phaseAcces && phaseLue !== phaseAcces) relire();
  }, [phaseAcces]); // eslint-disable-line react-hooks/exhaustive-deps

  const me = etat.kind === "ok" ? etat.me : null;
  const now = useMaintenant(30_000, [
    Date.parse(me?.suivi.canReapplyAt ?? ""),
    Date.parse(me?.suivi.reservableDes ?? ""),
  ]);

  // Le jeu tourne, se prépare ou se télécharge : le bouton de lancement garde la main,
  // quelle que soit la phase (c'est lui qui montre l'avancement et sait l'arrêter).
  const enPartie = useGameRunning();
  const occupe = useLaunchStore((s) => s.phase === "running" || s.phase === "launching" || s.phase === "downloading");

  const vue: Vue | null =
    enPartie || occupe
      ? { bouton: "jeu" }
      : etat.kind === "ok"
        ? vuePhase(phaseLue ?? "BROUILLON", me, etat.avancee, acces, now)
        : null;

  // « Relancer » après un plantage ramène ici : si le jeu n'est plus permis, la demande est
  // oubliée, sinon elle partirait toute seule à la prochaine séance.
  const sansJeu = vue !== null && vue.bouton !== "jeu";
  const relance = useLaunchStore((s) => s.relaunchNonce);
  useEffect(() => {
    if (sansJeu && relance !== 0) useLaunchStore.setState({ relaunchNonce: 0 });
  }, [sansJeu, relance]);

  const valeurVillage = me?.application?.village ?? (etat.kind === "ok" ? etat.avancee?.village : null);
  const village = options.current.villages.find((v) => v.valeur === valeurVillage)?.court ?? "Konoha";

  return (
    <Scene className="cnd-porte">
      <Plan photo="candidatCiel" />
      <h1 className="af-grand af-monte cnd-porte-titre">Qui va là&nbsp;?</h1>
      <Plan photo="candidatDevant" />
      <Voile />
      <div aria-hidden className="cnd-porte-ombre" />
      <Mascotte pose="veilleur" lumiere="nuit" vedette />
      <p className="af-lieu">Konoha, la Grande Porte</p>

      <div className="cnd-porte-action af-pose">
        {etat.kind === "erreur" && !vue ? (
          <>
            <Bouton
              variante="principal"
              onClick={() => {
                setEtat({ kind: "chargement" });
                relire();
              }}
            >
              Réessayer
            </Bouton>
            <p className="cnd-porte-mot" role="alert">
              {etat.message}
            </p>
          </>
        ) : !vue ? (
          <EtatPrincipal>Un instant…</EtatPrincipal>
        ) : (
          <>
            {vue.bouton === "jeu" ? (
              <PlayButton />
            ) : vue.bouton.to ? (
              <Bouton variante="principal" to={vue.bouton.to}>
                {vue.bouton.mot}
              </Bouton>
            ) : (
              <EtatPrincipal>{vue.bouton.mot}</EtatPrincipal>
            )}
            {(vue.phrase || vue.lien) && (
              <p className="cnd-porte-mot">
                {vue.phrase && <span>{vue.phrase}</span>}
                {vue.lien && (
                  <Bouton variante="lien" to={vue.lien.to}>
                    {vue.lien.mot}
                  </Bouton>
                )}
              </p>
            )}
          </>
        )}
      </div>

      {etat.kind === "ok" && (
        <ol className="cnd-porte-frise af-pose" aria-label="Les étapes jusqu’à ton arrivée">
          {etapes(phaseLue ?? "BROUILLON", me, village, now).map((e) => (
            <li key={e.nom} data-etat={e.etat} aria-current={e.etat === "ici" ? "step" : undefined}>
              <strong>{e.nom}</strong>
              <span>{e.mot}</span>
            </li>
          ))}
        </ol>
      )}
    </Scene>
  );
}

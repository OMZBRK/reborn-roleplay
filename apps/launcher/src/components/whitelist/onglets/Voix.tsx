// Étape 5 « Voix » (partie RP), §2.3, Q2 et complément du 25/10.
//
// Obligatoire, 15 à 60 s (bornes de l'API), test du micro d'abord : la douane se passe à la
// voix. L'enregistrement part tout de suite, en corps brut, dans le brouillon du serveur
// (deposerVoix) ; il ne rejoint la candidature qu'à l'envoi, avec le consentement. Un seul
// fichier : refaire remplace le précédent.

import { useEffect, useState } from "react";
import { openUrl } from "@tauri-apps/plugin-opener";
import { AlertCircle, Check, Mic, Pause, Play, RotateCcw, Square, UploadCloud } from "lucide-react";
import { deposerVoix, ecouterMaVoix } from "../../../lib/candidature";
import { formatIpcError } from "../../../lib/errors";
import { selonOs } from "../../../lib/plateforme";
import { isTauri } from "../../../lib/tauri";
import { Bouton, Etat } from "../../affiches";
import { useFormulaire } from "../contexte";
import { dateDe, mmss, quand } from "../format";
import { MESSAGES_MICRO, useEnregistreur, useLecture, usePics, useTestMicro, type RefusMicro } from "../voix";

const BARRES_VU = 18;
const BARRES_ONDE = 84;

/** Ce que le micro entend, en direct. */
function VuMetre({ niveau }: { niveau: number }) {
  const allumees = Math.round(niveau * BARRES_VU);
  return (
    <span className="cnd-vu" aria-hidden>
      {Array.from({ length: BARRES_VU }, (_, i) => (
        <i key={i} style={{ height: `${8 + (i / BARRES_VU) * 18}px` }} data-on={i < allumees || undefined} />
      ))}
    </span>
  );
}

/** Page « Micro » des réglages du système. Chaque adresse est autorisée mot
 *  pour mot dans src-tauri/capabilities. */
const REGLAGES_MICRO = selonOs(
  "ms-settings:privacy-microphone",
  "x-apple.systempreferences:com.apple.preference.security?Privacy_Microphone",
);

async function ouvrirReglagesMicro(): Promise<boolean> {
  if (!isTauri) return false;
  try {
    await openUrl(REGLAGES_MICRO);
    return true;
  } catch {
    return false;
  }
}

function RefusDuMicro({ refus, onReessayer }: { refus: RefusMicro; onReessayer: () => void }) {
  const [reglagesKo, setReglagesKo] = useState(false);
  return (
    <>
      <Etat ton="erreur">{MESSAGES_MICRO[refus]}</Etat>
      <div className="cnd-voix-rang">
        <Bouton icone={RotateCcw} onClick={onReessayer}>
          Réessayer
        </Bouton>
        {refus === "refuse" && (
          <Bouton variante="lien" onClick={() => void ouvrirReglagesMicro().then((ok) => setReglagesKo(!ok))}>
            Ouvrir les réglages du micro
          </Bouton>
        )}
      </div>
      {reglagesKo && (
        <p className="af-champ-mot">
          {selonOs(
            "Ouvre Paramètres Windows › Confidentialité et sécurité › Microphone.",
            "Ouvre Réglages Système › Confidentialité et sécurité › Micro.",
          )}
        </p>
      )}
    </>
  );
}

type Depot =
  | { kind: "repos" }
  | { kind: "envoi" }
  | { kind: "erreur"; message: string }
  | { kind: "trop-court"; duree: number };

export function OngletVoix() {
  const { f, maj, options, voixServeur, setVoixServeur, voixLocale, setVoixLocale, voixOk, montrerErreurs, erreursApi } =
    useFormulaire();
  const min = options.voix.dureeMinSec;
  const max = options.voix.dureeMaxSec;
  const [depot, setDepot] = useState<Depot>({ kind: "repos" });
  const [lectureKo, setLectureKo] = useState<string | null>(null);

  const test = useTestMicro(() => maj("micTeste", true));
  const micOk = f.micTeste || voixOk;

  async function deposer(blob: Blob, duree: number) {
    setDepot({ kind: "envoi" });
    try {
      const { voix } = await deposerVoix(blob, duree);
      setVoixServeur({ mimeType: voix.mimeType, durationSec: voix.durationSec, uploadedAt: voix.uploadedAt });
      setVoixLocale({ blob, dureeSec: voix.durationSec, depose: true });
      setDepot({ kind: "repos" });
    } catch (err) {
      setDepot({ kind: "erreur", message: formatIpcError(err, "Envoi de l’enregistrement impossible") });
    }
  }

  const rec = useEnregistreur(max, (blob, duree) => {
    setVoixLocale({ blob, dureeSec: duree, depose: false });
    if (duree < min) {
      setDepot({ kind: "trop-court", duree });
      return;
    }
    void deposer(blob, duree);
  });

  // Enregistrement déjà sur le serveur (autre session, autre PC) : relu pour
  // la réécoute et la forme d'onde.
  useEffect(() => {
    if (!voixServeur || voixLocale) return;
    let annule = false;
    ecouterMaVoix(voixServeur.mimeType)
      .then((blob) => {
        if (!annule && blob.size > 0) {
          setVoixLocale({ blob, dureeSec: voixServeur.durationSec ?? 0, depose: true });
        }
      })
      .catch((err: unknown) => {
        if (!annule) setLectureKo(formatIpcError(err, "Réécoute de ton enregistrement impossible"));
      });
    return () => {
      annule = true;
    };
  }, [voixServeur, voixLocale, setVoixLocale]);

  const lecture = useLecture(voixLocale?.blob ?? null);
  const pics = usePics(voixLocale?.blob ?? null, BARRES_ONDE);

  const enCours = rec.etat.kind === "enregistrement" || rec.etat.kind === "ouverture";
  const secondes = rec.etat.kind === "enregistrement" ? rec.etat.secondes : 0;
  // Durée montrée : l'enregistrement local, sinon celui du serveur.
  const duree = voixLocale?.dureeSec ?? voixServeur?.durationSec ?? null;
  const aUnEnregistrement = voixLocale !== null || voixServeur !== null;
  const tropCourt = depot.kind === "trop-court";
  const refusMicro: RefusMicro | null =
    test.etat.kind === "refus" ? test.etat.refus : rec.etat.kind === "refus" ? rec.etat.refus : null;
  const deposeLe = dateDe(voixServeur?.uploadedAt);

  const erreurEnregistrement =
    erreursApi.voix ??
    (tropCourt
      ? `${min} secondes au moins. Refais un enregistrement un peu plus long.${
          voixServeur ? " Ton enregistrement précédent reste en place d’ici là." : ""
        }`
      : depot.kind === "erreur"
        ? depot.message
        : montrerErreurs && !voixOk
          ? "Enregistre ta voix : elle est obligatoire."
          : null);

  const barres = Array.from({ length: BARRES_ONDE }, (_, i) => {
    // La piste fait la durée maximale : seule la part enregistrée porte du son.
    const vide = duree === null || i / BARRES_ONDE >= duree / max;
    const h = pics && duree !== null ? pics[Math.min(pics.length - 1, Math.floor((i / BARRES_ONDE) * (max / Math.max(duree, 1)) * pics.length))] : 0.3;
    const lu = lecture.position !== null && i / BARRES_ONDE < lecture.position / max;
    return { vide, lu: !vide && lu, h: vide ? "2px" : `${(h ?? 0.3) * 100}%` };
  });

  return (
    <>
      <p className="cnd-intro">La douane se passe à la voix, en jeu : fais entendre ton personnage une première fois.</p>

      {/* ── 1. Test du micro ── */}
      <section className="cnd-voix" data-champ="micTeste">
        <h2 className="cnd-sous-titre">Ton micro</h2>
        {refusMicro ? (
          <RefusDuMicro refus={refusMicro} onReessayer={() => void test.lancer()} />
        ) : test.etat.kind === "ecoute" ? (
          <div className="cnd-voix-rang" role="status">
            <VuMetre niveau={test.niveau} />
            <span>Parle normalement, on écoute…</span>
          </div>
        ) : test.etat.kind === "silence" ? (
          <>
            <Etat ton="erreur">
              On n’entend rien : vérifie que ton micro n’est pas coupé (bouton du casque) et qu’il est choisi comme{" "}
              {selonOs("micro par défaut dans Windows.", "micro d’entrée dans Réglages Système › Son.")}
            </Etat>
            <div className="cnd-voix-rang">
              <Bouton icone={RotateCcw} onClick={() => void test.lancer()}>
                Refaire le test
              </Bouton>
            </div>
          </>
        ) : micOk ? (
          <div className="cnd-voix-rang">
            <Check aria-hidden />
            <span>
              <b>Ton micro fonctionne.</b>{" "}
              {test.etat.kind === "ok" && test.etat.appareil
                ? test.etat.appareil
                : selonOs("Micro par défaut de Windows", "Micro par défaut du Mac")}
            </span>
            <Bouton
              variante="lien"
              disabled={enCours}
              onClick={() => {
                maj("micTeste", false);
                void test.lancer();
              }}
            >
              Refaire le test
            </Bouton>
          </div>
        ) : (
          <div className="cnd-voix-rang">
            <Bouton icone={Mic} onClick={() => void test.lancer()}>
              Tester le micro
            </Bouton>
            <span>Dis une phrase, on vérifie que ça capte.</span>
          </div>
        )}
      </section>

      {/* ── 2. Enregistrement ── */}
      <section className="cnd-voix" data-champ="voix">
        <h2 className="cnd-sous-titre">Ton enregistrement</h2>
        <p className="cnd-mot">
          Qui il est, d’où il vient : entre {min} secondes et {max === 60 ? "une minute" : `${max} secondes`}, avec sa voix.
        </p>

        {enCours ? (
          <div className="cnd-voix-rang">
            <Bouton icone={Square} onClick={rec.arreter}>
              Arrêter
            </Bouton>
            <span className="cnd-piste" title={`${min} s minimum`}>
              <i style={{ transform: `scaleX(${secondes / max})` }} />
              <b style={{ left: `${(min / max) * 100}%` }} />
            </span>
            <span className="cnd-temps">
              {mmss(secondes)} <small>/ {mmss(max)}</small>
            </span>
            <VuMetre niveau={rec.niveau} />
          </div>
        ) : aUnEnregistrement && duree !== null ? (
          <>
            <div className="cnd-voix-rang">
              <Bouton icone={lecture.enLecture ? Pause : Play} disabled={!voixLocale} onClick={() => void lecture.basculer()}>
                {lecture.enLecture ? "Pause" : "Écouter"}
              </Bouton>
              <span className="cnd-onde" aria-hidden>
                {barres.map((x, i) => (
                  <i key={i} style={{ height: x.h }} data-vide={x.vide || undefined} data-lu={x.lu || undefined} />
                ))}
              </span>
              <span className="cnd-temps">
                {mmss(lecture.position ?? duree)} <small>/ {mmss(max)}</small>
              </span>
            </div>
            <div className="cnd-voix-rang">
              <Bouton variante="lien" onClick={() => void rec.demarrer()} disabled={!micOk} title="Le nouvel enregistrement remplace celui-ci">
                Refaire
              </Bouton>
              {depot.kind === "erreur" && voixLocale && !voixLocale.depose && (
                <Bouton icone={UploadCloud} onClick={() => void deposer(voixLocale.blob, voixLocale.dureeSec)}>
                  Réessayer l’envoi
                </Bouton>
              )}
              <span className="af-champ-mot" role="status">
                {depot.kind === "envoi"
                  ? "Envoi de l’enregistrement…"
                  : voixLocale && !voixLocale.depose
                    ? "Pas encore sur le serveur"
                    : deposeLe
                      ? `Enregistré ${quand(deposeLe)}`
                      : null}
              </span>
            </div>
            {(lecture.erreur || (lectureKo && !voixLocale)) && <p className="af-champ-mot">{lecture.erreur ?? lectureKo}</p>}
          </>
        ) : (
          <div className="cnd-voix-rang">
            <Bouton icone={Mic} onClick={() => void rec.demarrer()} disabled={!micOk}>
              Enregistrer
            </Bouton>
            <span>{micOk ? "Prends quelques secondes pour te préparer." : "Teste d’abord ton micro."}</span>
          </div>
        )}
        {erreurEnregistrement && (
          <p className="af-champ-erreur" role="alert">
            <AlertCircle aria-hidden />
            <span>{erreurEnregistrement}</span>
          </p>
        )}
      </section>

      <p className="af-champ-mot">
        Seule l’équipe whitelist t’écoute. L’enregistrement est effacé 30 jours après la décision finale, après 30 jours
        sans toucher à ton brouillon, ou dès que tu retires ta candidature.
      </p>
    </>
  );
}

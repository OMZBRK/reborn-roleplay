// Étape 6 « Envoi » (§2.6).
//
// 1. Ce qu'il reste à remplir, une étape par ligne ; un clic mène au premier champ fautif.
// 2. Relecture complète, repliable par étape, avec « Modifier » ; l'enregistrement se
//    réécoute.
// 3. Règlement + consentement voix (Q2, complément du 25/10), puis « Envoyer
//    ma candidature », grisé tant qu'il manque quelque chose.
// Un refus de l'API est traduit champ par champ, jamais « Erreur 400 » seul.

import { useState } from "react";
import { ecouterMaVoix } from "../../../lib/candidature";
import { Bouton } from "../../affiches";
import { openDiscordInvite } from "../../home/discord";
import { useFormulaire } from "../contexte";
import { BlocRelecture, LecteurCompact, type DonneesRelecture } from "../Relecture";
import { CHAMPS_API, ONGLETS, ONGLETS_FORMULAIRE, type Cases, type OngletId } from "../regles";
import { Case } from "../ui";

export type EtatEnvoi =
  | { kind: "repos" }
  | { kind: "envoi" }
  | { kind: "erreur"; message: string; parChamp: Record<string, string> };

function BandeauApi({ envoi }: { envoi: Extract<EtatEnvoi, { kind: "erreur" }> }) {
  const { allerA } = useFormulaire();
  const items = Object.entries(envoi.parChamp).map(([champ, texte]) => {
    const c = CHAMPS_API[champ];
    const o = c ? ONGLETS.find((x) => x.id === c.onglet) : undefined;
    return { champ, texte, onglet: c?.onglet ?? null, ou: o && c ? `${o.libelle}, ${c.libelle.toLowerCase()}` : champ };
  });
  return (
    <div className="cnd-alerte" role="alert">
      <h2 className="cnd-sous-titre">Ta candidature n’est pas partie</h2>
      <p>
        {items.length > 0
          ? "Le serveur l’a refusée, voici ce qu’il faut corriger ; ton brouillon est gardé."
          : `${envoi.message} Ton brouillon est gardé.`}
      </p>
      {items.length > 0 && (
        <ul>
          {items.map((it) => (
            <li key={it.champ}>
              <b>{it.ou}</b>
              <span>{it.texte}</span>
              {it.onglet && (
                <Bouton variante="lien" onClick={() => allerA(it.onglet as OngletId, it.champ)}>
                  Corriger
                </Bouton>
              )}
            </li>
          ))}
        </ul>
      )}
      {items.length > 0 && (
        <details>
          <summary>Réponse du serveur</summary>
          <pre>{envoi.message}</pre>
        </details>
      )}
    </div>
  );
}

export function OngletEnvoi({
  cases,
  setCases,
  envoi,
  onEnvoyer,
}: {
  cases: Cases;
  setCases: (c: Cases) => void;
  envoi: EtatEnvoi;
  onEnvoyer: () => void;
}) {
  const ctx = useFormulaire();
  const { f, options, manques, allerA, editable, mode, voixLocale, voixServeur, voixOk } = ctx;
  const parOnglet = ONGLETS_FORMULAIRE.map((o) => ({ ...o, liste: manques.filter((m) => m.onglet === o.id) })).filter(
    (o) => o.liste.length > 0,
  );
  // Ouvert au départ : le premier onglet incomplet ; dossier complet, tout
  // est ouvert (relecture complète, §2.6) ; envoi refusé, tout est replié
  // sous le bandeau.
  const [ouverts, setOuverts] = useState<Set<OngletId>>(() =>
    envoi.kind === "erreur"
      ? new Set<OngletId>()
      : manques.length === 0
        ? new Set<OngletId>(ONGLETS_FORMULAIRE.filter((o) => editable(o.id)).map((o) => o.id))
        : new Set<OngletId>([manques[0].onglet]),
  );
  const nbCases = (cases.rulesAccepted ? 0 : 1) + (cases.voiceConsent ? 0 : 1);
  const pret = manques.length === 0 && nbCases === 0 && envoi.kind !== "envoi";

  const bascule = (o: OngletId) =>
    setOuverts((s) => {
      const n = new Set(s);
      if (n.has(o)) n.delete(o);
      else n.add(o);
      return n;
    });

  const donnees: DonneesRelecture = {
    f,
    options,
    micTeste: f.micTeste,
    voix: voixOk ? (
      <LecteurCompact
        // Le fichier qui partira : celui du serveur (un essai trop court resté
        // sur ce PC ne compte pas).
        blob={voixLocale?.depose ? voixLocale.blob : null}
        charger={voixServeur ? () => ecouterMaVoix(voixServeur.mimeType) : undefined}
        dureeSec={voixServeur?.durationSec ?? (voixLocale?.depose ? voixLocale.dureeSec : null)}
        max={options.voix.dureeMaxSec}
      />
    ) : null,
  };
  const bloc = (o: OngletId) => (
    <BlocRelecture
      key={o}
      onglet={o}
      donnees={donnees}
      ouvert={ouverts.has(o)}
      onBascule={() => bascule(o)}
      manques={manques.filter((m) => m.onglet === o)}
      verrouille={!editable(o)}
      onModifier={() => allerA(o)}
    />
  );

  return (
    <>
      {envoi.kind === "erreur" && <BandeauApi envoi={envoi} />}

      {parOnglet.length > 0 ? (
        <>
          <p className="cnd-intro">Il te reste à remplir :</p>
          <ul className="cnd-reste">
            {parOnglet.map((o) => (
              <li key={o.id}>
                <button type="button" onClick={() => allerA(o.id, o.liste[0]?.champ)}>
                  <strong>{o.libelle}</strong>
                  <span>{o.liste.map((m) => m.libelle).join(", ")}</span>
                </button>
              </li>
            ))}
          </ul>
        </>
      ) : envoi.kind === "erreur" ? null : (
        <p className="cnd-intro">
          {mode === "revoir"
            ? "Relis tes corrections : seules les parties rouvertes repartent vers le staff."
            : "Relis une dernière fois : le staff lira exactement ça."}
        </p>
      )}

      {ONGLETS_FORMULAIRE.map((o) => bloc(o.id))}

      <div className="cnd-cases" data-champ="rulesAccepted">
        <Case coche={cases.rulesAccepted} onChange={(v) => setCases({ ...cases, rulesAccepted: v })}>
          J’ai lu le{" "}
          <Bouton variante="lien" to="/rules">
            règlement
          </Bouton>{" "}
          et ces réponses sont de moi.
        </Case>
        <Case
          coche={cases.voiceConsent}
          onChange={(v) => setCases({ ...cases, voiceConsent: v })}
          aide="Seule l’équipe whitelist l’écoute ; elle est effacée 30 jours après la décision finale, ou dès que tu retires ta candidature."
        >
          J’accepte que ma voix soit enregistrée pour ma candidature.
        </Case>
      </div>

      <div className="af-actions">
        <Bouton variante="petit" disabled={!pret} occupe={envoi.kind === "envoi"} onClick={onEnvoyer}>
          {envoi.kind === "envoi" ? "Envoi…" : mode === "revoir" || envoi.kind === "erreur" ? "Renvoyer" : "Envoyer"}
        </Bouton>
        <span className="af-champ-mot" role="status">
          {pret
            ? "Le staff te répond ici et sur Discord."
            : envoi.kind === "envoi"
              ? null
              : [
                  manques.length > 0 && `${manques.length} champ${manques.length > 1 ? "s" : ""} à remplir`,
                  nbCases > 0 && `${nbCases} case${nbCases > 1 ? "s" : ""} à cocher`,
                ]
                  .filter(Boolean)
                  .join(", ")}
        </span>
        <Bouton variante="lien" onClick={() => void openDiscordInvite().catch(() => {})}>
          Rejoindre le Discord
        </Bouton>
      </div>
    </>
  );
}

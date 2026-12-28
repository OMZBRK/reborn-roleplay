import { useEffect, useState } from "react";
import type { ScreenshotRecord } from "../../lib/screenshots-types";
import { Bouton, Etat, Modale, ZoneTexte } from "../affiches";

type Props = {
  shot: ScreenshotRecord | null;
  busy: boolean;
  /** Pourquoi le dernier essai a échoué. */
  erreur: string | null;
  onCancel: () => void;
  onConfirm: (legende: string) => void;
};

const MAX = 280;

/** Partager une capture avec la communauté : l'aperçu et une légende. Ctrl+Entrée envoie. */
export function ShareCaptionModal({ shot, busy, erreur, onCancel, onConfirm }: Props) {
  const [legende, setLegende] = useState("");
  const id = shot?.id;
  useEffect(() => setLegende(""), [id]);

  const envoyer = () => {
    if (!busy) onConfirm(legende.trim());
  };

  return (
    <Modale
      ouverte={shot !== null}
      onFermer={busy ? undefined : onCancel}
      titre="Partager avec la communauté"
      devant
      actions={
        <>
          <Bouton onClick={onCancel} disabled={busy}>
            Annuler
          </Bouton>
          <Bouton variante="petit" onClick={envoyer} occupe={busy}>
            Partager
          </Bouton>
        </>
      }
    >
      {shot && <img src={shot.src} alt="" decoding="async" className="out-apercu" />}
      <ZoneTexte
        className="out-legende"
        label="Légende, si tu veux"
        droite={`${legende.length} / ${MAX}`}
        lignes={2}
        maxLength={MAX}
        placeholder="Raconte ce moment…"
        valeur={legende}
        onChange={setLegende}
        onKeyDown={(e) => {
          if (e.key !== "Enter" || !(e.ctrlKey || e.metaKey)) return;
          e.preventDefault();
          envoyer();
        }}
      />
      {erreur && <Etat ton="erreur">{erreur}</Etat>}
    </Modale>
  );
}

'use client';

import { useState } from 'react';
import { Button, Mot } from '@/components/ui/Button';
import { Card } from '@/components/ui/Card';
import { Dialog } from '@/components/ui/Dialog';
import { EmptyState } from '@/components/ui/States';
import { nombre } from '@/lib/format';
import styles from './creatures.module.css';
import { LigneSuivi } from '@/components/pont/Ordres';
import { compter, compterToutes, nomEspece, type Catalogue, type EtatFaune, type Origine } from './types';
import type { Issue, Suivi } from '@/components/pont/usePont';

type Compte = { auto: number; staff: number };
const total = (c: Compte) => c.auto + c.staff;

/** « 10 apparues seules, 3 posées par le staff ». */
function provenance({ auto, staff }: Compte): string {
  const seules = `${nombre(auto)} apparue${auto > 1 ? 's' : ''} seule${auto > 1 ? 's' : ''}`;
  const posees = `${nombre(staff)} posée${staff > 1 ? 's' : ''} par le staff`;
  return [auto > 0 && seules, staff > 0 && posees].filter(Boolean).join(', ') || 'Aucune en jeu';
}

/** Créatures présentes, espèce par espèce, et leur retrait. */
export function EnJeu({
  etat,
  catalogue,
  suivi,
  onRetirer,
  ferme,
}: {
  etat: EtatFaune;
  catalogue: Catalogue | null;
  suivi: Suivi | undefined;
  /** Absent : ce compte ne retire rien. */
  onRetirer?: (donnees: { espece: string | null; origine: Origine; confirme: true }) => Promise<Issue>;
  /** Serveur hors ligne ou panel coupé : les gestes sont fermés. */
  ferme: boolean;
}) {
  /** Fenêtre ouverte : une espèce, ou toutes (null). */
  const [vise, setVise] = useState<{ espece: string | null } | null>(null);
  const especes = catalogue?.especes ?? [];
  // Tout le catalogue, puis ce qui est encore en jeu sans y être.
  const ids = [...new Set([...especes.map((e) => e.id), ...etat.especes.map((e) => e.id)])];
  const compteDe = (id: string): Compte => etat.especes.find((e) => e.id === id) ?? { auto: 0, staff: 0 };
  const enTout = total(etat.presentes);
  const occupe = suivi?.ton === 'cours';

  return (
    <Card titre="En jeu maintenant" meta={compterToutes(enTout)}>
      {ids.length === 0 ? (
        <EmptyState icone="paw-print" titre="Ce serveur ne connaît aucune créature." />
      ) : (
        <ul className={styles.presentes}>
          {ids.map((id) => {
            const c = compteDe(id);
            // Une espèce que le catalogue a perdue ne part qu'avec « Tout retirer ».
            const connue = especes.find((e) => e.id === id);
            return (
              <li key={id}>
                <b className={styles.compte}>{nombre(total(c))}</b>
                <div className="min-w-0 flex-1">
                  <div className="font-medium text-fg">{nomEspece(id, especes)}</div>
                  <div className="text-[13px] text-fg-3">{provenance(c)}</div>
                  {connue?.probleme && <div className="text-[13px] text-warning">{connue.probleme}</div>}
                </div>
                {onRetirer && connue && total(c) > 0 && (
                  <Mot
                    ton="danger"
                    disabled={ferme || occupe}
                    onClick={() => setVise({ espece: id })}
                    aria-label={`Retirer : ${nomEspece(id, especes)}`}
                  >
                    Retirer
                  </Mot>
                )}
              </li>
            );
          })}
        </ul>
      )}
      {(onRetirer && enTout > 0) || suivi ? (
        <div className={styles.piedCarte}>
          <LigneSuivi suivi={suivi} />
          {onRetirer && enTout > 0 && (
            <Button variante="danger" icone="trash-2" disabled={ferme || occupe} onClick={() => setVise({ espece: null })}>
              Tout retirer
            </Button>
          )}
        </div>
      ) : null}
      {vise && onRetirer && (
        <FenetreRetirer
          compte={vise.espece ? compteDe(vise.espece) : etat.presentes}
          dire={(n) => {
            const e = especes.find((x) => x.id === vise.espece);
            return e ? compter(n, e) : compterToutes(n);
          }}
          onFermer={() => setVise(null)}
          onRetirer={(origine) => {
            setVise(null);
            void onRetirer({ espece: vise.espece, origine, confirme: true });
          }}
        />
      )}
    </Card>
  );
}

function FenetreRetirer({
  compte,
  dire,
  onRetirer,
  onFermer,
}: {
  compte: Compte;
  dire: (n: number) => string;
  onRetirer: (origine: Origine) => void;
  onFermer: () => void;
}) {
  const mele = compte.auto > 0 && compte.staff > 0;
  const [choix, setChoix] = useState<Origine>('toutes');
  // Une seule provenance : rien à choisir. Que des créatures apparues seules : celles qu'un collègue poserait
  // le temps que l'ordre arrive ne sont pas annoncées ici, elles restent.
  const origine = mele ? choix : compte.staff > 0 ? 'toutes' : 'auto';
  const n = origine === 'toutes' ? total(compte) : compte[origine];
  const options: Array<{ valeur: Origine; titre: string; n: number }> = [
    { valeur: 'toutes', titre: 'Toutes', n: total(compte) },
    { valeur: 'staff', titre: 'Seulement celles posées par le staff', n: compte.staff },
    { valeur: 'auto', titre: 'Seulement celles apparues seules', n: compte.auto },
  ];
  return (
    <Dialog
      ouvert
      alerte
      sansGarde
      onFermer={onFermer}
      titre={`Retirer ${dire(n)} ?`}
      description="Le retrait est immédiat. Les endroits vidés attendent leur délai habituel avant de se repeupler."
      pied={
        <>
          <Button variante="ghost" onClick={onFermer}>
            Annuler
          </Button>
          <Button variante="danger-solid" disabled={n === 0} onClick={() => onRetirer(origine)}>
            Retirer {dire(n)}
          </Button>
        </>
      }
    >
      {mele && (
        <div className="flex flex-col gap-2" role="radiogroup" aria-label="Lesquelles">
          {options.map((o) => (
            <label key={o.valeur} className="gopt">
              <input type="radio" name="origine" checked={choix === o.valeur} onChange={() => setChoix(o.valeur)} />
              <b className="flex-1">{o.titre}</b>
              <span className="tabular text-fg-2">{nombre(o.n)}</span>
            </label>
          ))}
        </div>
      )}
    </Dialog>
  );
}

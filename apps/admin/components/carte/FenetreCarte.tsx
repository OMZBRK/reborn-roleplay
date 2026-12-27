'use client';

import { useEffect, useState } from 'react';
import { SansEtat } from '@/components/pont/Etats';
import { Button } from '@/components/ui/Button';
import { Dialog } from '@/components/ui/Dialog';
import { Chargement, ErrorState } from '@/components/ui/States';
import { Carte, Reperage, useCarte, useMonde, type PontCarte } from './Carte';
import styles from './carte.module.css';
import { repereCreature, type Clic, type VueCarte } from './types';

/** « Choisir sur la carte », depuis une autre page : un endroit, ou un joueur. */
export function FenetreCarte({
  serveur,
  monde,
  onChoisir,
  onFermer,
}: {
  serveur: string;
  /** Monde ouvert en premier. */
  monde: string;
  onChoisir: (monde: string, choix: Clic) => void;
  onFermer: () => void;
}) {
  const pont = useCarte(serveur);
  const [choix, setChoix] = useState<{ monde: string; clic: Clic; dit: string } | null>(null);
  const vue = pont.reponse;
  return (
    <Dialog
      ouvert
      onFermer={onFermer}
      large
      sansGarde
      titre="Choisir sur la carte"
      description="Clique sur un endroit, ou sur la tête d’un joueur."
      pied={
        <>
          <Button onClick={onFermer}>Annuler</Button>
          <Button
            variante="primary"
            disabled={!choix}
            onClick={() => {
              if (choix) onChoisir(choix.monde, choix.clic);
              onFermer();
            }}
          >
            {choix ? `Choisir ${choix.dit}` : 'Choisir'}
          </Button>
        </>
      }
    >
      {vue?.mondes.length ? (
        <Choix pont={pont} vue={vue} monde={monde} choix={choix?.clic ?? null} onChoix={setChoix} />
      ) : vue ? (
        <SansEtat module="carte" presence={vue} />
      ) : pont.erreur ? (
        <ErrorState erreur={pont.erreur} onReessayer={pont.reessayer} />
      ) : (
        <Chargement lignes={4} />
      )}
    </Dialog>
  );
}

function Choix({
  pont,
  vue,
  monde,
  choix,
  onChoix,
}: {
  pont: PontCarte;
  vue: VueCarte;
  monde: string;
  choix: Clic | null;
  onChoix: (c: { monde: string; clic: Clic; dit: string } | null) => void;
}) {
  const au = useMonde(vue, monde);
  const { nom } = au.courant;
  useEffect(() => onChoix(null), [nom, onChoix]);
  return (
    <div className={styles.fenetre}>
      <div className={styles.outils}>
        <Reperage vue={vue} au={au} />
      </div>
      <Carte
        key={nom}
        pont={pont}
        vue={vue}
        au={au}
        agit={false}
        pose
        apercu={choix?.type === 'endroit' ? repereCreature(choix.x, choix.z) : null}
        choisi={choix?.type === 'joueur' ? `joueur:${choix.uuid}` : null}
        onClic={({ x, z }, vise, direct) =>
          onChoix(
            direct && vise?.genre === 'joueur'
              ? { monde: nom, clic: { type: 'joueur', uuid: vise.cle.slice(7) }, dit: vise.nom ?? 'ce joueur' }
              : { monde: nom, clic: { type: 'endroit', x, z }, dit: `${x}, ${z}` },
          )
        }
      />
    </div>
  );
}

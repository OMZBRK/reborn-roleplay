'use client';

import { useId, useState } from 'react';
import { Button } from '@/components/ui/Button';
import { Dialog } from '@/components/ui/Dialog';
import { Field, Input, Select } from '@/components/ui/Field';
import styles from './creatures.module.css';
import { entier } from './reglages';
import type { ZoneInterdite } from './types';

const COINS = ['x1', 'z1', 'x2', 'z2'] as const;

/** Une zone interdite : un nom, un monde et deux coins, sur toute la hauteur. */
export function FenetreZone({
  zone,
  mondes,
  onValider,
  onFermer,
}: {
  /** null : nouvelle zone. */
  zone: ZoneInterdite | null;
  mondes: readonly string[];
  onValider: (z: ZoneInterdite) => void;
  onFermer: () => void;
}) {
  const formulaire = useId();
  const [nom, setNom] = useState(zone?.nom ?? '');
  const [monde, setMonde] = useState(zone?.monde ?? mondes[0] ?? '');
  const [coins, setCoins] = useState(() =>
    Object.fromEntries(COINS.map((c) => [c, zone ? String(zone[c]) : ''])) as Record<(typeof COINS)[number], string>,
  );
  const [x1, z1, x2, z2] = COINS.map((c) => entier(coins[c]));
  const mauvais = COINS.some((c) => coins[c].trim() !== '' && entier(coins[c]) === null);
  const pret = nom.trim() !== '' && monde !== '' && [x1, z1, x2, z2].every((v) => v !== null);

  function valider() {
    if (!pret) return;
    onValider({
      nom: nom.trim(),
      monde,
      x1: Math.min(x1!, x2!),
      z1: Math.min(z1!, z2!),
      x2: Math.max(x1!, x2!),
      z2: Math.max(z1!, z2!),
    });
  }

  const coin = (c: (typeof COINS)[number]) => (
    <Field key={c} label={c.charAt(0).toUpperCase()}>
      {(id) => (
        <Input
          id={id}
          autoComplete="off"
          placeholder="0"
          aria-invalid={(coins[c].trim() !== '' && entier(coins[c]) === null) || undefined}
          value={coins[c]}
          onChange={(e) => setCoins((v) => ({ ...v, [c]: e.target.value }))}
        />
      )}
    </Field>
  );

  return (
    <Dialog
      ouvert
      onFermer={onFermer}
      titre={zone ? 'Modifier la zone' : 'Nouvelle zone interdite'}
      description="Du sol au ciel : rien n’y apparaît tout seul, et la faune n’y poursuit personne."
      pied={
        <>
          <Button variante="ghost" onClick={onFermer}>
            Annuler
          </Button>
          <Button type="submit" form={formulaire} variante="primary" disabled={!pret}>
            {zone ? 'Valider' : 'Ajouter'}
          </Button>
        </>
      }
    >
      <form
        id={formulaire}
        className="flex flex-col gap-4"
        onSubmit={(e) => {
          e.preventDefault();
          valider();
        }}
      >
        <div className={styles.rang}>
          <Field label="Nom">
            {(id) => (
              <Input id={id} maxLength={40} placeholder="Village" value={nom} onChange={(e) => setNom(e.target.value)} />
            )}
          </Field>
          <Field label="Monde">
            {(id) => (
              <Select id={id} value={monde} onChange={(e) => setMonde(e.target.value)}>
                {[...new Set([...mondes, monde])].filter(Boolean).map((m) => (
                  <option key={m} value={m}>
                    {m}
                  </option>
                ))}
              </Select>
            )}
          </Field>
        </div>
        <div className={styles.rang}>
          <fieldset className={styles.coin}>
            <legend>Un coin</legend>
            {coin('x1')}
            {coin('z1')}
          </fieldset>
          <fieldset className={styles.coin}>
            <legend>Le coin opposé</legend>
            {coin('x2')}
            {coin('z2')}
          </fieldset>
        </div>
        <p className={mauvais ? 'error-text' : 'help'}>
          {mauvais ? 'Écris des nombres entiers.' : 'En jeu, F3 donne la position X et Z.'}
        </p>
      </form>
    </Dialog>
  );
}

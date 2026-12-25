'use client';

import { useQuery } from '@tanstack/react-query';
import { useDeferredValue, useId, useState } from 'react';
import { Button } from '@/components/ui/Button';
import { Dialog } from '@/components/ui/Dialog';
import { Field, Input } from '@/components/ui/Field';
import { api } from '@/lib/api';
import { useDroits } from '@/lib/droits';
import { libelleServeur } from '@/lib/libelles';
import type { PlayerListItem } from '@/lib/types';
import styles from './console.module.css';
import type { CommandeProposee } from './types';

/** « <joueur> <motif> » → les champs à remplir. */
export function champs(argument: string | null): string[] {
  return [...(argument ?? '').matchAll(/<([^>]+)>/g)].map((m) => m[1]!);
}

/** Un motif se laisse vide ; le reste est nécessaire. */
const facultatif = (champ: string) => champ === 'motif';
/** Sous la limite de l'API (256 caractères pour toute la commande). */
const LONGUEUR = 200;

/** Une commande sans la connaître : un champ par mot à remplir. */
export function FenetreCommande({
  titre,
  proposee,
  serveur,
  onEnvoyer,
  onFermer,
}: {
  titre: string;
  proposee: CommandeProposee;
  serveur: string;
  onEnvoyer: (commande: string) => Promise<void>;
  onFermer: () => void;
}) {
  const noms = champs(proposee.argument);
  const [valeurs, setValeurs] = useState<string[]>(() => noms.map(() => ''));
  const { peut } = useDroits();
  const idComptes = useId();
  const pseudo = useDeferredValue(valeurs[noms.indexOf('joueur')] ?? '');
  // Les comptes, derniers connectés d'abord : le serveur n'annonce que le nombre de présents.
  const { data: comptes } = useQuery({
    queryKey: ['admin', 'players', 'search', 'console', pseudo],
    queryFn: () => api<PlayerListItem[]>(`/admin/players/search?${new URLSearchParams({ take: '12', ...(pseudo && { q: pseudo }) })}`),
    enabled: noms.includes('joueur') && peut('joueurs.voir'),
    placeholderData: (avant) => avant,
  });
  const propres = valeurs.map((v) => v.trim());
  const pret = noms.every((n, i) => facultatif(n) || propres[i] !== '');
  let i = 0;
  const commande = `${proposee.commande} ${(proposee.argument ?? '').replace(/<[^>]+>/g, () => propres[i++] ?? '')}`.trim();

  async function envoyer() {
    if (!pret) return;
    onFermer();
    await onEnvoyer(commande);
  }

  return (
    <Dialog
      ouvert
      onFermer={onFermer}
      titre={titre}
      description={`Serveur ${libelleServeur(serveur)}`}
      pied={
        <>
          <Button variante="ghost" onClick={onFermer}>
            Annuler
          </Button>
          <Button variante={proposee.commande === 'kick' ? 'danger-solid' : 'primary'} disabled={!pret} onClick={envoyer}>
            {proposee.commande === 'kick' ? titre : 'Envoyer'}
          </Button>
        </>
      }
    >
      <form
        className="flex flex-col gap-4"
        onSubmit={(e) => {
          e.preventDefault();
          void envoyer();
        }}
      >
        {noms.map((nom, k) => (
          <Field
            key={nom}
            label={nom.charAt(0).toUpperCase() + nom.slice(1)}
            compteur={facultatif(nom) ? 'Facultatif' : undefined}
          >
            {(id) => (
              <Input
                id={id}
                data-autofocus={k === 0 ? true : undefined}
                autoComplete="off"
                list={nom === 'joueur' ? idComptes : undefined}
                placeholder={nom === 'joueur' ? 'Pseudo' : undefined}
                spellCheck={k === noms.length - 1}
                maxLength={LONGUEUR}
                value={valeurs[k]}
                onChange={(e) => {
                  // Seul le dernier champ peut contenir des espaces : la commande se découpe dessus.
                  const v = k < noms.length - 1 ? e.target.value.replace(/\s/g, '') : e.target.value;
                  setValeurs((a) => a.map((x, j) => (j === k ? v : x)));
                }}
              />
            )}
          </Field>
        ))}
        <datalist id={idComptes}>
          {comptes?.map((j) => <option key={j.id} value={j.minecraftUsername} />)}
        </datalist>
        <code className={styles.apercu}>/{commande}</code>
        {/* Entrée envoie depuis n'importe quel champ. */}
        <button type="submit" hidden />
      </form>
    </Dialog>
  );
}

'use client';

import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { toast } from 'sonner';
import { FenetreDepot } from '@/components/depot/FenetreDepot';
import { Field, InputRecherche, Textarea } from '@/components/ui/Field';
import { GradeBadge } from '@/components/ui/GradeBadge';
import { Icone } from '@/components/ui/Icone';
import { Chargement, ErrorState } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { api } from '@/lib/api';
import { nombre, plat } from '@/lib/format';
import { libelleGrade } from '@/lib/libelles';
import { Visage } from './CarteEnvoi';
import { CLE_TRANSFERTS, nommer, type Contact, type Limites } from './types';

/** « Envoyer des fichiers » : quoi, à qui, un mot. */
export function FenetreEnvoi({
  limites: l,
  onFermer,
  onEnvoye,
}: {
  limites: Limites;
  onFermer: () => void;
  onEnvoye: () => void;
}) {
  const [equipe, setEquipe] = useState(false);
  const [choisis, setChoisis] = useState<Contact[]>([]);
  const [message, setMessage] = useState('');
  const sansPersonne = !equipe && choisis.length === 0;

  return (
    <FenetreDepot
      limites={l}
      titre="Envoyer des fichiers"
      description={`Ils restent ${l.jours} jours au plus sur le panel.`}
      bouton="Envoyer"
      icone="send"
      saisie={choisis.length > 0 || message.trim() !== ''}
      complet={!sansPersonne}
      demande={{
        message: message.trim() || undefined,
        ...(equipe ? { equipe } : { destinataires: choisis.map((c) => c.id) }),
      }}
      onFermer={onFermer}
      onEnvoye={() => {
        toast.success(`Envoyé à ${equipe ? 'toute l’équipe' : nommer(choisis)}`);
        onEnvoye();
      }}
    >
      {({ tente }) => (
        <>
          <div className="field">
            <div className="label">
              <span>Pour qui ?</span>
              {!equipe && (
                <span className="help tabular">
                  {choisis.length} / {l.destinatairesMax}
                </span>
              )}
            </div>
            <Segmented
              label="Pour qui ?"
              className="self-start"
              valeur={equipe ? 'equipe' : 'membres'}
              onChange={(v) => setEquipe(v === 'equipe')}
              options={[
                { valeur: 'membres', label: 'Des membres' },
                { valeur: 'equipe', label: 'Toute l’équipe' },
              ]}
            />
            {equipe ? (
              <p className="help">
                Tout le staff peut les télécharger pendant {l.jours} jours. Personne n’est prévenu par message.
              </p>
            ) : (
              <ChoixPersonnes choisis={choisis} max={l.destinatairesMax} onChange={setChoisis} />
            )}
            {tente && sansPersonne && (
              <p className="error-text" role="alert">
                Choisis au moins une personne.
              </p>
            )}
          </div>

          <Field
            label="Message (facultatif)"
            compteur={`${nombre(message.length)} / ${nombre(l.messageMax)}`}
          >
            {(id) => (
              <Textarea id={id} rows={3} maxLength={l.messageMax} value={message} onChange={(e) => setMessage(e.target.value)} />
            )}
          </Field>
        </>
      )}
    </FenetreDepot>
  );
}

function ChoixPersonnes({
  choisis,
  max,
  onChange,
}: {
  choisis: Contact[];
  max: number;
  onChange: (l: Contact[]) => void;
}) {
  const [saisie, setSaisie] = useState('');
  const { data, error, refetch } = useQuery({
    queryKey: [...CLE_TRANSFERTS, 'destinataires'],
    queryFn: () => api<Contact[]>('/admin/transferts/destinataires'),
  });
  if (error) return <ErrorState erreur={error} onReessayer={() => void refetch()} />;
  if (!data) return <Chargement />;

  const q = plat(saisie.trim());
  const visibles = data.filter((c) => plat(`${c.pseudo} ${libelleGrade(c.grade)}`).includes(q));
  const basculer = (c: Contact) =>
    onChange(choisis.some((x) => x.id === c.id) ? choisis.filter((x) => x.id !== c.id) : [...choisis, c]);

  return (
    <>
      {choisis.length > 0 && (
        <div className="flex flex-wrap gap-2">
          {choisis.map((c) => (
            <button key={c.id} type="button" className="chip" aria-label={`Enlever ${c.pseudo}`} onClick={() => basculer(c)}>
              {c.pseudo}
              <Icone nom="x" taille={14} />
            </button>
          ))}
        </div>
      )}
      <InputRecherche
        value={saisie}
        onChange={(e) => setSaisie(e.target.value)}
        placeholder="Pseudo ou grade"
        aria-label="Rechercher un membre"
      />
      <ul className="max-h-[232px] overflow-y-auto rounded-[8px] border border-border" aria-label="Membres de l’équipe">
        {visibles.map((c) => {
          const pris = choisis.some((x) => x.id === c.id);
          return (
            <li key={c.id} className="border-b border-line last:border-0">
              <label className="flex min-h-11 cursor-pointer items-center gap-3 px-3 hover:bg-surface-2">
                <input
                  type="checkbox"
                  className="check"
                  checked={pris}
                  disabled={!pris && choisis.length >= max}
                  onChange={() => basculer(c)}
                />
                <Visage p={c} taille={24} />
                <span className="min-w-0 flex-1 truncate text-fg">{c.pseudo}</span>
                {!c.discord && (
                  <span className="help" title="Pas de Discord lié : il verra ton envoi en ouvrant le panel.">
                    sans Discord
                  </span>
                )}
                <GradeBadge role={c.grade} />
              </label>
            </li>
          );
        })}
        {visibles.length === 0 && <li className="help px-3 py-4 text-center">Personne ne correspond.</li>}
      </ul>
    </>
  );
}

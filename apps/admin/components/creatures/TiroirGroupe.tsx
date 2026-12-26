'use client';

import { useState } from 'react';
import { Button, Mot } from '@/components/ui/Button';
import { Drawer } from '@/components/ui/Dialog';
import { Field, Select } from '@/components/ui/Field';
import { Icone } from '@/components/ui/Icone';
import { EmptyState } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { GROUPES_BIOMES } from './biomes';
import styles from './creatures.module.css';
import { Pas } from './Pas';
import { BORNES, NIVEAUX, direQuantite, niveauDe, nouvelleApparition, phraseApparition } from './reglages';
import { nomEspece, type Apparition, type Espece, type Habitat } from './types';

/** « 45 min », « 2 h », « 2 h 30 ». */
function minutes(m: number): string {
  const [h, reste] = [Math.floor(m / 60), m % 60];
  return h === 0 ? `${m} min` : reste === 0 ? `${h} h` : `${h} h ${String(reste).padStart(2, '0')}`;
}

/** Les créatures d'un groupe de biomes. Chaque changement va dans la saisie de l'onglet. */
export function TiroirGroupe({
  id,
  nom,
  apparitions,
  especes,
  onChange,
  onFermer,
}: {
  id: string;
  nom: string;
  apparitions: readonly Apparition[];
  especes: readonly Espece[];
  /** Absent : lecture seule. */
  onChange?: (l: Apparition[]) => void;
  onFermer: () => void;
}) {
  const libres = especes.filter((e) => !apparitions.some((a) => a.espece === e.id));
  const plein = apparitions.length >= BORNES.parGroupe;
  return (
    <Drawer
      ouvert
      sansGarde
      onFermer={onFermer}
      titre={nom}
      description={GROUPES_BIOMES.find((g) => g.id === id)?.biomes}
      pied={
        <>
          {onChange && <span className="help mr-auto">À enregistrer ensuite, en bas de la page.</span>}
          <Button variante={onChange ? 'primary' : 'secondary'} className="ml-auto" onClick={onFermer}>
            {onChange ? 'Terminé' : 'Fermer'}
          </Button>
        </>
      }
    >
      {apparitions.length === 0 && (
        <EmptyState
          icone="paw-print"
          titre="Aucune créature n’apparaît ici."
          aide={onChange && libres.length > 0 ? 'Ajoutes-en une ci-dessous : elle commence rare.' : undefined}
        />
      )}
      {apparitions.map((a) => (
        <FicheApparition
          key={a.espece}
          apparition={a}
          espece={especes.find((e) => e.id === a.espece)}
          nom={nomEspece(a.espece, especes)}
          onChange={onChange && ((b) => onChange(apparitions.map((x) => (x === a ? b : x))))}
          onRetirer={onChange && (() => onChange(apparitions.filter((x) => x !== a)))}
        />
      ))}
      {onChange && libres.length > 0 && (
        <Field label="Ajouter une créature" aide={plein ? `${BORNES.parGroupe} au plus par groupe de biomes.` : undefined}>
          {(champ) => (
            <Select
              id={champ}
              value=""
              disabled={plein}
              onChange={(e) => onChange([...apparitions, nouvelleApparition(e.target.value)])}
            >
              <option value="" disabled>
                Choisir
              </option>
              {libres.map((e) => (
                <option key={e.id} value={e.id}>
                  {e.nom}
                </option>
              ))}
            </Select>
          )}
        </Field>
      )}
    </Drawer>
  );
}

function FicheApparition({
  apparition: a,
  espece,
  nom,
  onChange,
  onRetirer,
}: {
  apparition: Apparition;
  espece: Espece | undefined;
  nom: string;
  onChange?: (a: Apparition) => void;
  onRetirer?: () => void;
}) {
  const niveau = niveauDe(a.quantite);
  const [plus, setPlus] = useState(!niveau);
  const [minQ, maxQ] = BORNES.quantite;
  const [minG, maxG] = BORNES.groupe;
  const [minR, maxR] = BORNES.repeuplement;
  const probleme = !espece ? 'Ce serveur ne connaît plus cette créature.' : espece.probleme;

  return (
    <section className={styles.fiche} aria-label={nom}>
      <div className={styles.ficheTete}>
        <h3>{nom}</h3>
        {onRetirer && (
          <Mot ton="danger" onClick={onRetirer} aria-label={`Enlever ${nom} de ces biomes`}>
            Enlever d’ici
          </Mot>
        )}
      </div>
      {probleme && <p className="text-[13px] text-warning">{probleme}</p>}
      <p className="text-[13px] text-fg-3">
        {phraseApparition(a)} Un endroit vidé attend {minutes(a.repeuplementMin)}.
      </p>
      {!onChange ? (
        <dl className="kv">
          <dt>Fréquence</dt>
          <dd>{direQuantite(a.quantite)}</dd>
          <dt>Habitat</dt>
          <dd>{a.habitat === 'souterrain' ? 'Sous terre' : 'En surface'}</dd>
        </dl>
      ) : (
        <>
          <div className="field">
            <span className="label">Fréquence</span>
            <Segmented
              label={`Fréquence : ${nom}`}
              className="self-start"
              valeur={niveau?.cle ?? ''}
              onChange={(cle) => onChange({ ...a, quantite: NIVEAUX.find((n) => n.cle === cle)!.quantite })}
              options={NIVEAUX.map((n) => ({ valeur: n.cle as string, label: n.label }))}
            />
          </div>
          <div className={styles.rang}>
            <Field label="Groupe, au moins">
              {(id) => (
                <Pas
                  id={id}
                  label={`Groupe au moins : ${nom}`}
                  valeur={a.groupeMin}
                  min={minG}
                  max={maxG}
                  onChange={(v) => onChange({ ...a, groupeMin: v, groupeMax: Math.max(v, a.groupeMax) })}
                />
              )}
            </Field>
            <Field label="Groupe, au plus">
              {(id) => (
                <Pas
                  id={id}
                  label={`Groupe au plus : ${nom}`}
                  valeur={a.groupeMax}
                  min={minG}
                  max={maxG}
                  onChange={(v) => onChange({ ...a, groupeMax: v, groupeMin: Math.min(v, a.groupeMin) })}
                />
              )}
            </Field>
          </div>
          <button type="button" className={styles.plus} aria-expanded={plus} onClick={() => setPlus((v) => !v)}>
            <Icone nom={plus ? 'chevron-down' : 'chevron-right'} taille={16} />
            Plus de réglages
          </button>
          {plus && (
            <>
              <Field label="Délai avant d’en revoir au même endroit">
                {(id) => (
                  <Pas
                    id={id}
                    label={`Délai en minutes : ${nom}`}
                    unite="minutes"
                    pas={5}
                    valeur={a.repeuplementMin}
                    min={minR}
                    max={maxR}
                    onChange={(repeuplementMin) => onChange({ ...a, repeuplementMin })}
                  />
                )}
              </Field>
              <Field label="Fréquence exacte" aide="Rare vaut 0,2, Normal 1 et Commun 3.">
                {(id) => (
                  <Pas
                    id={id}
                    label={`Fréquence exacte : ${nom}`}
                    unite="groupes par zone"
                    decimales
                    pas={0.1}
                    valeur={a.quantite}
                    min={minQ}
                    max={maxQ}
                    onChange={(quantite) => onChange({ ...a, quantite })}
                  />
                )}
              </Field>
              <div className="field">
                <span className="label">Habitat</span>
                <Segmented<Habitat>
                  label={`Habitat : ${nom}`}
                  className="self-start"
                  valeur={a.habitat}
                  onChange={(habitat) => onChange({ ...a, habitat })}
                  options={[
                    { valeur: 'surface', label: 'En surface' },
                    { valeur: 'souterrain', label: 'Sous terre' },
                  ]}
                />
              </div>
            </>
          )}
        </>
      )}
    </section>
  );
}

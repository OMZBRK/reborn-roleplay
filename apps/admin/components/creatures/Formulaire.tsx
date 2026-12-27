'use client';

import dynamic from 'next/dynamic';
import { useEffect, useState, type FormEvent } from 'react';
import { Consigne, useApercu } from '@/components/carte/champs';
import type { Repere } from '@/components/carte/moteur';
import { repereCreature, type Clic } from '@/components/carte/types';
import { LigneSuivi } from '@/components/pont/Ordres';
import type { Issue, Suivi } from '@/components/pont/usePont';
import { Button } from '@/components/ui/Button';
import { Field, Input, Select } from '@/components/ui/Field';
import { Segmented } from '@/components/ui/Tabs';
import { useDroits } from '@/lib/droits';
import { nombre, pluriel } from '@/lib/format';
import styles from './creatures.module.css';
import { Pas } from './Pas';
import { entier } from './reglages';
import { compter, libelleCaractere, type Detail, type EtatFaune, type Lieu } from './types';

const FenetreCarte = dynamic(() => import('@/components/carte/FenetreCarte').then((m) => m.FenetreCarte), { ssr: false });

const DISTANCES = [
  { blocs: 6, label: 'Tout près (6 blocs)' },
  { blocs: 12, label: 'À côté (12 blocs)' },
  { blocs: 20, label: 'Un peu plus loin (20 blocs)' },
  { blocs: 32, label: 'Au loin (32 blocs)' },
];
const DUREES = [5, 15, 30, 60, 120];
const SANS_APERCU = () => {};

/** « Faire apparaître » : quelle créature, combien, où, et combien de temps. */
export function Formulaire({
  serveur,
  etat,
  detail,
  suivi,
  ferme,
  carte,
  onPoser,
}: {
  serveur: string;
  etat: EtatFaune;
  detail: Detail;
  suivi: Suivi | undefined;
  ferme: boolean;
  /** Page Carte : un clic choisit le lieu, et le lieu se voit sur la carte. */
  carte?: { monde: string; clic: Clic | null; onApercu: (r: Repere | null) => void };
  onPoser: (donnees: { espece: string; nombre: number; dureeMin: number; lieu: Lieu }) => Promise<Issue>;
}) {
  const { moi, peut } = useDroits();
  const { catalogue, limites } = detail;
  const [idEspece, setIdEspece] = useState(() => catalogue.especes.find((e) => !e.probleme)?.id ?? '');
  const [n, setN] = useState(1);
  const [genre, setGenre] = useState<Lieu['type']>(carte ? 'endroit' : 'joueur');
  /** null : pas encore choisi, on propose soi-même si l'on est en jeu. */
  const [joueur, setJoueur] = useState<string | null>(null);
  const [distance, setDistance] = useState(12);
  const [monde, setMonde] = useState<string | null>(null);
  const [xyz, setXyz] = useState({ x: '', y: '', z: '' });
  const [duree, setDuree] = useState(30);
  const [fenetre, setFenetre] = useState(false);

  function choisir(ou: string, c: Clic | null) {
    if (c?.type === 'joueur') {
      setGenre('joueur');
      setJoueur(c.uuid);
      return;
    }
    if (c) setGenre('endroit');
    setMonde(ou);
    setXyz({ x: c ? String(c.x) : '', y: '', z: c ? String(c.z) : '' });
  }
  useEffect(() => {
    if (carte) choisir(carte.monde, carte.clic);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [carte?.monde, carte?.clic]);

  const espece = catalogue.especes.find((e) => e.id === idEspece && !e.probleme);
  const joueurs = [...etat.joueurs].sort((a, b) => a.pseudo.localeCompare(b.pseudo, 'fr'));
  const uuid = joueur ?? joueurs.find((j) => j.pseudo === moi?.minecraftUsername)?.uuid ?? '';
  const parti = uuid !== '' && !joueurs.some((j) => j.uuid === uuid);
  const mondeChoisi = monde ?? catalogue.mondes[0] ?? '';

  const place = Math.max(0, limites.staff - etat.presentes.staff);
  const manquePlace =
    place === 0
      ? `Limite atteinte : ${limites.staff} créatures posées par le staff.`
      : n > place
        ? `Il ne reste que ${pluriel(place, 'place')} sur ${limites.staff}.`
        : null;

  const [x, y, z] = [entier(xyz.x), entier(xyz.y), entier(xyz.z)];
  const mauvais = (['x', 'y', 'z'] as const).some((c) => xyz[c].trim() !== '' && entier(xyz[c]) === null);
  const lieu: Lieu | null =
    genre === 'joueur'
      ? uuid && !parti
        ? { type: 'joueur', uuid, distance }
        : null
      : mondeChoisi && x !== null && z !== null && !mauvais
        ? { type: 'endroit', monde: mondeChoisi, x, y, z }
        : null;

  useApercu(carte?.onApercu ?? SANS_APERCU, lieu?.type === 'endroit' ? repereCreature(lieu.x, lieu.z) : null);
  const vide = !!carte && genre === 'endroit' && !xyz.x && !xyz.z;

  const occupe = suivi?.ton === 'cours';
  const pret = !!espece && !!lieu && !manquePlace && !ferme && !occupe;

  function poser(e: FormEvent) {
    e.preventDefault();
    if (pret) void onPoser({ espece: espece.id, nombre: n, dureeMin: duree, lieu });
  }

  const ou = (
    <>
      <div className="field">
        {!carte && <span className="label">Lieu</span>}
        <Segmented
          label="Lieu"
          className={carte ? '[&>*]:flex-1 [&>*]:justify-center' : 'self-start'}
          valeur={genre}
          onChange={setGenre}
          options={
            carte
              ? [
                  { valeur: 'endroit', label: 'Sur la carte' },
                  { valeur: 'joueur', label: 'Près d’un joueur' },
                ]
              : [
                  { valeur: 'joueur', label: 'Près d’un joueur' },
                  { valeur: 'endroit', label: 'À un endroit' },
                ]
          }
        />
      </div>

      {genre === 'joueur' ? (
        joueurs.length === 0 ? (
          <p className="help">Personne n’est en jeu sur ce serveur pour l’instant.</p>
        ) : (
          <div className={`${styles.rang} ${styles.rangLong}`}>
            <Field label="Joueur" erreur={parti ? 'Ce joueur n’est plus en ligne.' : null}>
              {(id) => (
                <Select id={id} value={parti ? '' : uuid} onChange={(e) => setJoueur(e.target.value)}>
                  <option value="" disabled>
                    Choisir un joueur
                  </option>
                  {joueurs.map((j) => (
                    <option key={j.uuid} value={j.uuid}>
                      {j.pseudo}
                      {j.pseudo === moi?.minecraftUsername && ' (toi)'}
                      {j.autour > 0 && `, ${pluriel(j.autour, 'créature')} autour`}
                    </option>
                  ))}
                </Select>
              )}
            </Field>
            <Field label="Distance">
              {(id) => (
                <Select id={id} value={distance} onChange={(e) => setDistance(Number(e.target.value))}>
                  {DISTANCES.map((d) => (
                    <option key={d.blocs} value={d.blocs}>
                      {d.label}
                    </option>
                  ))}
                </Select>
              )}
            </Field>
          </div>
        )
      ) : (
        <>
          {!carte && (
            <Field label="Monde">
              {(id) => (
                <div className={styles.monde}>
                  <Select id={id} value={mondeChoisi} onChange={(e) => setMonde(e.target.value)}>
                    {catalogue.mondes.map((m) => (
                      <option key={m} value={m}>
                        {m}
                      </option>
                    ))}
                  </Select>
                  {peut('carte.voir') && (
                    <Button icone="map" onClick={() => setFenetre(true)}>
                      Choisir sur la carte
                    </Button>
                  )}
                </div>
              )}
            </Field>
          )}
          {vide && <Consigne>Clique sur la carte, à l’endroit voulu.</Consigne>}
          <div>
            <div className={styles.coordonnees}>
              {(['x', 'y', 'z'] as const).map((c) => (
                <Field key={c} label={c.toUpperCase()}>
                  {(id) => (
                    <Input
                      id={id}
                      inputMode="text"
                      autoComplete="off"
                      placeholder={c === 'y' ? 'Au sol' : '0'}
                      aria-invalid={(xyz[c].trim() !== '' && entier(xyz[c]) === null) || undefined}
                      value={xyz[c]}
                      onChange={(e) => setXyz((v) => ({ ...v, [c]: e.target.value }))}
                    />
                  )}
                </Field>
              ))}
            </div>
            <p className={mauvais ? 'error-text mt-1.5' : 'help mt-1.5'}>
              {mauvais
                ? 'Écris des nombres entiers.'
                : 'Quelqu’un doit être dans les parages : le terrain doit être chargé.'}
            </p>
          </div>
        </>
      )}
    </>
  );

  return (
    <>
      <form onSubmit={poser} className={carte && styles.surCarte} data-vide={vide || undefined}>
        <fieldset disabled={ferme} className={styles.formulaire}>
          {carte && ou}
          <div className="field" role="radiogroup" aria-label="Créature">
            <span className="label">Créature</span>
            <div className={styles.especes}>
              {catalogue.especes.map((e) => (
                <label key={e.id} className="gopt" data-ferme={!!e.probleme || undefined}>
                  <input
                    type="radio"
                    name="espece"
                    checked={espece?.id === e.id}
                    disabled={!!e.probleme}
                    onChange={() => setIdEspece(e.id)}
                  />
                  <span className="min-w-0">
                    <b className="block">{e.nom}</b>
                    <span className="block text-[13px] text-fg-3">
                      {e.probleme ? 'Indisponible' : `${libelleCaractere(e.caractere)} · ${nombre(e.vie)} PV`}
                    </span>
                  </span>
                </label>
              ))}
            </div>
            {catalogue.especes.length === 0 && <p className="help">Ce serveur ne connaît aucune créature.</p>}
          </div>

          <div className={`${styles.rang} ${styles.rangNombre}`}>
            <Field label="Nombre" erreur={manquePlace} aide={`${limites.parOrdre} au plus à la fois`}>
              {(id) => <Pas id={id} label="Nombre" valeur={n} min={1} max={limites.parOrdre} onChange={setN} />}
            </Field>
            <Field label="Durée" aide="Puis elles partent.">
              {(id) => (
                <Select id={id} value={duree} onChange={(e) => setDuree(Number(e.target.value))}>
                  {DUREES.map((m) => (
                    <option key={m} value={m}>
                      {m < 60 ? `${m} min` : `${m / 60} h`}
                    </option>
                  ))}
                </Select>
              )}
            </Field>
          </div>
          {!carte && ou}
        </fieldset>
        <div className={styles.envoi}>
          <Button type="submit" variante="primary" enCours={occupe} disabled={!pret}>
            {carte ? 'Poser' : 'Faire apparaître'}
            {espece ? ` ${compter(n, espece)}` : ''}
          </Button>
          <LigneSuivi suivi={carte && lieu?.type === 'endroit' && suivi?.ton === 'succes' ? undefined : suivi} />
        </div>
      </form>
      {fenetre && (
        <FenetreCarte serveur={serveur} monde={mondeChoisi} onChoisir={choisir} onFermer={() => setFenetre(false)} />
      )}
    </>
  );
}

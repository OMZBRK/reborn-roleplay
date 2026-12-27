'use client';

import { useEffect, useState } from 'react';
import { entier } from '@/components/creatures/reglages';
import { LigneSuivi } from '@/components/pont/Ordres';
import type { Pont } from '@/components/pont/usePont';
import { Button } from '@/components/ui/Button';
import { useConfirm } from '@/components/ui/Dialog';
import { Field, Input, Select } from '@/components/ui/Field';
import { EmptyState } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { useDroits } from '@/lib/droits';
import { dateHeure, ilYa, pluriel } from '@/lib/format';
import {
  ChampNom,
  ChampsEndroit,
  Curseur,
  Entete,
  Formule,
  differe,
  nomNet,
  nomPermis,
  useApercu,
  useEndroit,
  useSaisie,
  useSuiviFiche,
  type PropsOutil,
} from './champs';
import styles from './carte.module.css';
import { nomLumiere, repereLumiere, type DetailLumieres, type Lumiere, type VueLumieres } from './types';

type Props = PropsOutil & { pont: Pont<VueLumieres>; detail: DetailLumieres };

/** Une lumière invisible : on ne voit que ce qu'elle éclaire. */
export function OutilLumiere(p: Props) {
  const lumiere = p.detail.lumieres.find((l) => l.id === p.fiche);
  if (lumiere) return <Fiche key={lumiere.id} {...p} lumiere={lumiere} />;
  return p.liste ? <Liste {...p} /> : <Poser {...p} />;
}

function Poser({ pont, detail, monde, joueurs, clic, onClic, onApercu, ferme }: Props) {
  const { moi } = useDroits();
  const [niveau, setNiveau] = useState(12);
  const [hauteur, setHauteur] = useState(3);
  const [y, setY] = useState('');
  const [nom, setNom] = useState('');
  const endroit = useEndroit(clic);
  const { x, z } = endroit;
  const parJoueur = clic?.type === 'joueur';
  const joueur = parJoueur ? joueurs.find((j) => j.uuid === clic.uuid) : undefined;
  const mauvaisY = y.trim() !== '' && entier(y) === null;

  const plein = detail.lumieres.length >= detail.limites.total;
  const lieu = parJoueur
    ? joueur && { type: 'joueur', uuid: joueur.uuid }
    : x !== null && z !== null && !mauvaisY
      ? { type: 'endroit', monde, x, z, y: entier(y), hauteur }
      : undefined;
  const point = joueur ? (joueur.monde === monde ? joueur : null) : x !== null && z !== null ? { x, z } : null;
  useApercu(onApercu, point && repereLumiere({ x: point.x, z: point.z, niveau, nom: nomNet(nom) }));

  async function poser() {
    if (!(await pont.agir('poser', 'poser', { lieu, niveau, nom: nomNet(nom) })).ok) return;
    onClic(null);
    setNom('');
  }

  return (
    <Formule
      bouton="Poser la lumière"
      pret={!!lieu && !plein && nomPermis(nom)}
      ferme={ferme}
      suivi={lieu && pont.suivis.poser?.ton === 'succes' ? undefined : pont.suivis.poser}
      vide={!parJoueur && endroit.vide}
      onEnvoyer={() => void poser()}
    >
      <Segmented
        label="Où"
        className={styles.large}
        valeur={parJoueur ? 'joueur' : 'endroit'}
        onChange={(v) => {
          const premier = joueurs.find((j) => j.pseudo === moi?.minecraftUsername) ?? joueurs[0];
          onClic(v === 'joueur' ? { type: 'joueur', uuid: premier?.uuid ?? '' } : null);
        }}
        options={[
          { valeur: 'endroit', label: 'Sur la carte' },
          { valeur: 'joueur', label: 'Près d’un joueur' },
        ]}
      />
      {plein && <p className="error-text">Limite atteinte : {detail.limites.total} lumières.</p>}
      {!parJoueur ? (
        <ChampsEndroit {...endroit} />
      ) : joueurs.length === 0 ? (
        <p className="help">Personne n’est en jeu sur ce serveur pour l’instant.</p>
      ) : (
        <Field label="Joueur" aide="Ou clique sur sa tête, sur la carte." erreur={joueur ? null : 'Ce joueur n’est plus en ligne.'}>
          {(id) => (
            <Select id={id} value={joueur?.uuid ?? ''} onChange={(e) => onClic({ type: 'joueur', uuid: e.target.value })}>
              {!joueur && <option value="">Choisir un joueur</option>}
              {joueurs.map((j) => (
                <option key={j.uuid} value={j.uuid}>
                  {j.pseudo}
                  {j.pseudo === moi?.minecraftUsername && ' (toi)'}
                </option>
              ))}
            </Select>
          )}
        </Field>
      )}
      <ChoixNiveau detail={detail} valeur={niveau} onChange={setNiveau} />
      {!parJoueur && (
        <div className={styles.hauteur}>
          <Curseur
            label="Hauteur"
            dit={y.trim() ? 'à ce Y' : `${pluriel(hauteur, 'bloc')} du sol`}
            min={1}
            max={detail.limites.hauteurMax}
            valeur={hauteur}
            onChange={(v) => {
              setHauteur(v);
              setY('');
            }}
          />
          <Field label="Y exact" erreur={mauvaisY ? 'Un nombre entier.' : null}>
            {(id) => (
              <Input id={id} autoComplete="off" placeholder="Au sol" value={y} onChange={(e) => setY(e.target.value)} />
            )}
          </Field>
        </div>
      )}
      <ChampNom valeur={nom} exemple="Porte nord" onChange={setNom} />
    </Formule>
  );
}

const ChoixNiveau = ({
  detail,
  valeur,
  onChange,
}: {
  detail: DetailLumieres;
  valeur: number;
  onChange: (n: number) => void;
}) => (
  <Curseur
    label="Niveau"
    dit={`${valeur} sur ${detail.limites.niveauMax}`}
    aide="Une torche éclaire à 14."
    min={1}
    max={detail.limites.niveauMax}
    valeur={valeur}
    onChange={onChange}
  />
);

function Fiche({ pont, detail, lumiere, monde, onApercu, onFiche, onSale, liste, permis, ferme }: Props & { lumiere: Lumiere }) {
  const { confirmer } = useConfirm();
  const { saisie, regler } = useSaisie(lumiere);
  const nom = saisie.nom ?? lumiere.nom ?? '';
  const voulue = { ...lumiere, ...saisie, nom: nomNet(nom) };
  const modifs = differe(voulue, lumiere);
  const sale = Object.keys(modifs).length > 0;
  useEffect(() => {
    onSale(sale);
    return () => onSale(false);
  }, [sale, onSale]);
  useApercu(onApercu, sale && monde === lumiere.monde ? repereLumiere(voulue) : null);

  const endroit = `lumiere:${lumiere.id}`;
  const { retour, setRetire, suivi } = useSuiviFiche(pont.suivis, endroit, liste, sale);
  function agir(action: string, donnees: object) {
    setRetire(false);
    void pont.agir(endroit, action, donnees);
  }
  const entete = (
    <Entete icone="lightbulb" titre={nomLumiere(lumiere)} onFermer={() => onFiche(null)}>
      {lumiere.allumee ? 'Allumée' : 'Éteinte'}, en {lumiere.x} {lumiere.y} {lumiere.z} ({lumiere.monde}). Posée par{' '}
      {lumiere.auteur} <span title={dateHeure(new Date(lumiere.poseeA).toISOString())}>{ilYa(new Date(lumiere.poseeA).toISOString())}</span>.
    </Entete>
  );
  if (!permis) return <div className={styles.lecture}>{entete}</div>;
  return (
    <Formule
      bouton="Enregistrer"
      pret={sale && nomPermis(nom)}
      ferme={ferme}
      suivi={suivi}
      onEnvoyer={() => agir('modifier', { id: lumiere.id, ...modifs })}
      gestes={
        <>
          <Button
            disabled={ferme}
            onClick={() => agir('allumer', { ids: [lumiere.id], allumee: !lumiere.allumee })}
          >
            {lumiere.allumee ? 'Éteindre' : 'Allumer'}
          </Button>
          <Button
            variante="danger"
            disabled={ferme}
            onClick={() =>
              void (async () => {
                if (!(await confirmer(retrait([lumiere])))) return;
                setRetire(true);
                await pont.agir(retour, 'retirer', { ids: [lumiere.id] });
              })()
            }
          >
            Retirer
          </Button>
        </>
      }
    >
      {entete}
      <ChoixNiveau detail={detail} valeur={voulue.niveau} onChange={(niveau) => regler({ niveau })} />
      <ChampNom valeur={nom} exemple="Porte nord" onChange={(n) => regler({ nom: n })} />
    </Formule>
  );
}

const retrait = (l: readonly Lumiere[]) => ({
  titre: l.length === 1 ? `Retirer « ${nomLumiere(l[0]!)} » ?` : `Retirer ${l.length} lumières ?`,
  message: 'Une lumière éteinte garde sa place et se rallume quand on veut.',
  confirmer: 'Retirer',
  danger: true,
});

const TRIS = {
  recent: { label: 'Plus récentes', sur: (a: Lumiere, b: Lumiere) => b.poseeA - a.poseeA },
  nom: { label: 'Nom', sur: (a: Lumiere, b: Lumiere) => nomLumiere(a).localeCompare(nomLumiere(b), 'fr', { numeric: true }) },
  monde: { label: 'Monde', sur: (a: Lumiere, b: Lumiere) => a.monde.localeCompare(b.monde) },
  niveau: { label: 'Niveau', sur: (a: Lumiere, b: Lumiere) => b.niveau - a.niveau },
  eteintes: { label: 'Éteintes d’abord', sur: (a: Lumiere, b: Lumiere) => Number(a.allumee) - Number(b.allumee) },
};

function Liste({ pont, detail, onFiche, onAller, permis, ferme }: Props) {
  const { confirmer } = useConfirm();
  const [tri, setTri] = useState<keyof typeof TRIS>('recent');
  const [coches, setCoches] = useState<ReadonlySet<number>>(new Set());
  const lumieres = [...detail.lumieres].sort(TRIS[tri].sur);
  const choisies = lumieres.filter((l) => coches.has(l.id));
  const suivi = pont.suivis.liste;
  const inerte = ferme || suivi?.ton === 'cours';

  async function agir(action: string, donnees: object) {
    if ((await pont.agir('liste', action, donnees)).ok && action === 'retirer') setCoches(new Set());
  }

  if (lumieres.length === 0) {
    return (
      <>
        <LigneSuivi suivi={suivi} />
        <EmptyState icone="lightbulb" titre="Aucune lumière posée." />
      </>
    );
  }
  return (
    <div className={styles.formule}>
      <div className={styles.tri}>
        {permis && (
          <label className={styles.tout}>
            <input
              type="checkbox"
              checked={choisies.length === lumieres.length}
              ref={(el) => {
                if (el) el.indeterminate = choisies.length > 0 && choisies.length < lumieres.length;
              }}
              onChange={(e) => setCoches(new Set(e.target.checked ? lumieres.map((l) => l.id) : []))}
            />
            {choisies.length > 0 ? pluriel(choisies.length, 'choisie') : 'Tout'}
          </label>
        )}
        <Select aria-label="Trier par" value={tri} onChange={(e) => setTri(e.target.value as keyof typeof TRIS)}>
          {Object.entries(TRIS).map(([c, { label }]) => (
            <option key={c} value={c}>
              {label}
            </option>
          ))}
        </Select>
      </div>
      <ul className={styles.liste}>
        {lumieres.map((l) => (
          <li key={l.id}>
            {permis && (
              <input
                type="checkbox"
                aria-label={`Choisir ${nomLumiere(l)}`}
                checked={coches.has(l.id)}
                onChange={() => {
                  const suite = new Set(coches);
                  if (!suite.delete(l.id)) suite.add(l.id);
                  setCoches(suite);
                }}
              />
            )}
            <button
              type="button"
              className={styles.ligne}
              onClick={() => {
                onAller(l.monde, l);
                onFiche(l.id);
              }}
            >
              <span className={styles.point} data-allumee={l.allumee} aria-hidden />
              <span className="min-w-0">
                <b>{nomLumiere(l)}</b>
                <span>
                  {l.allumee ? `Niveau ${l.niveau}` : 'Éteinte'}, en {l.x} {l.y} {l.z}
                </span>
              </span>
              <span className={styles.ou}>{l.monde}</span>
            </button>
          </li>
        ))}
      </ul>
      {permis && (
        <div className={styles.pied}>
          <LigneSuivi suivi={suivi} />
          <div className={styles.gestes}>
            {choisies.length === 0 ? (
              <Button
                disabled={inerte}
                title="Repose les lumières allumées qui auraient disparu"
                onClick={() => void agir('verifier', {})}
              >
                Vérifier
              </Button>
            ) : (
              <>
                {([false, true] as const).map((allumee) => {
                  const ids = choisies.filter((l) => l.allumee !== allumee).map((l) => l.id);
                  return (
                    <Button key={String(allumee)} disabled={inerte || ids.length === 0} onClick={() => void agir('allumer', { ids, allumee })}>
                      {allumee ? 'Allumer' : 'Éteindre'}
                    </Button>
                  );
                })}
                <Button
                  variante="danger"
                  disabled={inerte}
                  onClick={() =>
                    void (async () => {
                      if (await confirmer(retrait(choisies))) await agir('retirer', { ids: choisies.map((l) => l.id) });
                    })()
                  }
                >
                  Retirer
                </Button>
              </>
            )}
          </div>
        </div>
      )}
    </div>
  );
}

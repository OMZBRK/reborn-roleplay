'use client';

import { useEffect, useState, type CSSProperties } from 'react';
import { LigneSuivi } from '@/components/pont/Ordres';
import type { Pont } from '@/components/pont/usePont';
import { Button } from '@/components/ui/Button';
import { useConfirm } from '@/components/ui/Dialog';
import { Icone } from '@/components/ui/Icone';
import { EmptyState } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import {
  ChampNom,
  ChampsEndroit,
  Consigne,
  Curseur,
  DUREES,
  Entete,
  Formule,
  Puces,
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
import {
  METEOS,
  direTemps,
  nomZone,
  repereZone,
  resteDe,
  visibilite,
  type DetailMeteo,
  type TypeMeteo,
  type VueMeteo,
  type Zone,
} from './types';

type Props = PropsOutil & { pont: Pont<VueMeteo>; detail: DetailMeteo };

/** Une météo sur une zone, un monde ou tout le serveur. */
export function OutilMeteo(p: Props) {
  const zone = p.detail.zones.find((z) => z.id === p.fiche);
  if (zone) return <Fiche key={zone.id} {...p} zone={zone} />;
  return p.liste ? <Liste {...p} /> : <Poser {...p} />;
}

type Portee = 'zone' | 'monde' | 'serveur';

function Poser({ pont, detail, monde, clic, onClic, onApercu, ferme }: Props) {
  const [portee, setPortee] = useState<Portee>('zone');
  const [type, setType] = useState<TypeMeteo>('pluie');
  const [intensite, setIntensite] = useState(60);
  const [rayon, setRayon] = useState(100);
  const [dureeMin, setDuree] = useState<number | null>(30);
  const [nom, setNom] = useState('');
  const endroit = useEndroit(clic);
  const { x, z } = endroit;

  const surZone = portee === 'zone';
  // La limite ne compte pas les zones posées en jeu.
  const plein = surZone && detail.zones.filter((z) => z.source === 'panel').length >= detail.limites.zones;
  const place = surZone && x !== null && z !== null ? { x, z } : null;
  useApercu(onApercu, place && repereZone({ ...place, rayon, type, nom: nomNet(nom) }));

  async function poser() {
    const temps = { type, intensite, dureeMin };
    const { ok } = await (portee === 'serveur'
      ? pont.agir('poser', 'globale', temps)
      : portee === 'monde'
        ? pont.agir('poser', 'monde', { monde, ...temps })
        : pont.agir('poser', 'poser', { monde, ...place, rayon, ...temps, nom: nomNet(nom) }));
    if (ok && surZone) {
      onClic(null);
      setNom('');
    }
  }

  const actuelle = portee === 'monde' ? detail.mondes.find((m) => m.nom === monde)?.meteo : detail.globale;
  return (
    <Formule
      bouton={surZone ? 'Poser la zone' : `Changer la météo ${portee === 'monde' ? 'du monde' : 'du serveur'}`}
      pret={(!surZone || !!place) && !plein && nomPermis(nom)}
      ferme={ferme}
      suivi={place && pont.suivis.poser?.ton === 'succes' ? undefined : pont.suivis.poser}
      vide={surZone && endroit.vide}
      onEnvoyer={() => void poser()}
    >
      <Segmented
        label="Où"
        className={styles.large}
        valeur={portee}
        onChange={(v) => {
          setPortee(v);
          if (v === 'zone' && type === 'clair') setType('pluie');
        }}
        options={[
          { valeur: 'zone', label: 'Une zone' },
          { valeur: 'monde', label: 'Ce monde' },
          { valeur: 'serveur', label: 'Tout le serveur' },
        ]}
      />
      {plein ? (
        <p className="error-text">Limite atteinte : {detail.limites.zones} zones posées depuis le panel.</p>
      ) : surZone ? (
        <ChampsEndroit {...endroit} />
      ) : (
        <p className="help">
          En ce moment{portee === 'monde' && ` dans ${monde}`} :{' '}
          {actuelle ? direTemps(actuelle) : `celle du serveur (${direTemps(detail.globale)})`}.
        </p>
      )}
      <ChoixType detail={detail} valeur={type} clair={!surZone} onChange={setType} />
      {surZone && <ChoixRayon detail={detail} valeur={rayon} onChange={setRayon} />}
      {type !== 'clair' && <ChoixIntensite detail={detail} type={type} valeur={intensite} onChange={setIntensite} />}
      <Puces
        label="Durée"
        valeur={dureeMin}
        options={DUREES.map((d) => ({ valeur: d.min, label: d.label }))}
        onChange={setDuree}
      />
      {surZone && <ChampNom valeur={nom} exemple="Désert" onChange={setNom} />}
      {portee === 'monde' && type === 'clair' && dureeMin === null && (
        <p className="help">Ce monde suit alors de nouveau la météo du serveur.</p>
      )}
      {portee === 'serveur' && <p className="help">Remplace la météo de chaque monde. Les zones posées ici restent.</p>}
    </Formule>
  );
}

/** L'icône d'une météo prend sa couleur sur la carte. */
const teinte = (t: TypeMeteo) => ({ '--teinte': `var(${METEOS[t].couleur})` }) as CSSProperties;

function ChoixType({
  detail,
  valeur,
  clair = false,
  onChange,
}: {
  detail: DetailMeteo;
  valeur: TypeMeteo;
  /** Le beau temps se choisit pour un monde ou le serveur, pas pour une zone. */
  clair?: boolean;
  onChange: (t: TypeMeteo) => void;
}) {
  const types: TypeMeteo[] = detail.types.map((t) => t.id).filter((t) => t in METEOS);
  return (
    <div className="field" role="radiogroup" aria-label="Type de météo">
      <span className="label">Type</span>
      <div className={styles.types}>
        {(clair ? (['clair', ...types] as const) : types).map((t) => (
          <button
            key={t}
            type="button"
            role="radio"
            aria-checked={t === valeur}
            className={styles.type}
            style={teinte(t)}
            onClick={() => onChange(t)}
          >
            <Icone nom={METEOS[t].icone} />
            {METEOS[t].nom}
          </button>
        ))}
      </div>
    </div>
  );
}

/** Un cran de curseur par valeur : fin de près, large de loin. */
const RAYONS = [
  8, 10, 15, 20, 25, 30, 40, 50, 60, 80, 100, 125, 150, 200, 250, 300, 400, 500, 600, 800, 1_000, 1_250, 1_500, 2_000,
];

function ChoixRayon({ detail, valeur, onChange }: { detail: DetailMeteo; valeur: number; onChange: (r: number) => void }) {
  const crans = RAYONS.filter((r) => r >= detail.limites.rayonMin && r <= detail.limites.rayonMax);
  const cran = crans.findIndex((r) => r >= valeur);
  return (
    <Curseur
      label="Rayon"
      dit={`${valeur} blocs`}
      min={0}
      max={crans.length - 1}
      valeur={cran < 0 ? crans.length - 1 : cran}
      onChange={(i) => onChange(crans[i]!)}
    />
  );
}

function ChoixIntensite({
  detail,
  type,
  valeur,
  onChange,
}: {
  detail: DetailMeteo;
  type: TypeMeteo;
  valeur: number;
  onChange: (i: number) => void;
}) {
  const aveugle = detail.types.find((t) => t.id === type)?.visibilite;
  return (
    <Curseur
      label="Intensité"
      dit={`${valeur} %`}
      aide={aveugle && `On y voit à ${visibilite(valeur)} blocs.`}
      min={1}
      max={100}
      valeur={valeur}
      onChange={onChange}
    />
  );
}

function Fiche({
  pont,
  detail,
  zone,
  monde,
  clic,
  onClic,
  onApercu,
  onFiche,
  deplace,
  onDeplacer,
  onSale,
  liste,
  permis,
  ferme,
}: Props & { zone: Zone }) {
  const { confirmer } = useConfirm();
  const { saisie, regler } = useSaisie(zone);
  /** undefined : garder ce qu'il reste. */
  const [dureeMin, setDuree] = useState<number | null | undefined>(undefined);

  const place = clic?.type === 'endroit' && monde === zone.monde ? { x: clic.x, z: clic.z } : null;
  const arrivee = place?.x === zone.x && place.z === zone.z;
  // Ce clic a servi : gardé, il ramènerait ici une zone qu'un autre déplace ensuite.
  useEffect(() => {
    if (arrivee) onClic(null);
  }, [arrivee, onClic]);

  const nom = saisie.nom ?? zone.nom ?? '';
  const voulu = { ...zone, ...saisie, ...place, nom: nomNet(nom) };
  const modifs: Record<string, unknown> = differe(voulu, zone);
  if (dureeMin !== undefined) modifs.dureeMin = dureeMin;
  const sale = Object.keys(modifs).length > 0;
  useEffect(() => {
    onSale(sale);
    return () => onSale(false);
  }, [sale, onSale]);
  useApercu(onApercu, sale && monde === zone.monde ? repereZone(voulu) : null);

  const endroit = `zone:${zone.id}`;
  const { retour, setRetire, suivi } = useSuiviFiche(pont.suivis, endroit, liste, sale);
  async function enregistrer() {
    setRetire(false);
    if (!(await pont.agir(endroit, 'modifier', { id: zone.id, ...modifs })).ok) return;
    setDuree(undefined);
    onDeplacer(false);
  }
  async function retirer() {
    const oui = await confirmer({
      titre: `Retirer « ${nomZone(zone)} » ?`,
      message: 'La météo s’y arrête tout de suite.',
      confirmer: 'Retirer',
      danger: true,
    });
    if (!oui) return;
    // La fiche se ferme d'elle-même quand la zone n'est plus dans l'état du serveur.
    setRetire(true);
    await pont.agir(retour, 'retirer', { id: zone.id });
  }

  const { icone, nom: temps } = METEOS[zone.type];
  const entete = (
    <Entete icone={icone} titre={nomZone(zone)} onFermer={() => onFiche(null)}>
      {temps}, {resteDe(zone.finA)}. Posée {zone.source === 'jeu' ? 'en jeu ' : ''}par {zone.auteur}.
    </Entete>
  );
  if (!permis) {
    return (
      <div className={styles.lecture}>
        {entete}
        <p>
          {zone.monde}, {zone.x} {zone.z}, sur {zone.rayon} blocs, à {zone.intensite} %.
        </p>
      </div>
    );
  }
  return (
    <Formule
      bouton="Enregistrer"
      pret={sale && nomPermis(nom)}
      ferme={ferme}
      suivi={suivi}
      onEnvoyer={() => void enregistrer()}
      gestes={
        <>
          <Button
            icone="move"
            aria-pressed={deplace}
            disabled={ferme}
            onClick={() => {
              onClic(null);
              onDeplacer(!deplace);
            }}
          >
            Déplacer
          </Button>
          <Button variante="danger" disabled={ferme} onClick={() => void retirer()}>
            Retirer
          </Button>
        </>
      }
    >
      {entete}
      {deplace && !clic && <Consigne>Clique sur la carte, à son nouvel endroit.</Consigne>}
      <ChoixType detail={detail} valeur={voulu.type} onChange={(type) => regler({ type })} />
      <ChoixRayon detail={detail} valeur={voulu.rayon} onChange={(rayon) => regler({ rayon })} />
      <ChoixIntensite
        detail={detail}
        type={voulu.type}
        valeur={voulu.intensite}
        onChange={(intensite) => regler({ intensite })}
      />
      <Puces
        label="Durée, à partir de maintenant"
        valeur={dureeMin}
        options={[
          { valeur: undefined, label: 'Ne pas changer' },
          ...DUREES.map((d) => ({ valeur: d.min, label: d.label })),
        ]}
        onChange={setDuree}
      />
      <ChampNom valeur={nom} exemple="Désert" onChange={(n) => regler({ nom: n })} />
    </Formule>
  );
}

function Liste({ pont, detail, onFiche, onAller }: Props) {
  return (
    <>
      <LigneSuivi suivi={pont.suivis.liste} />
      {detail.zones.length === 0 && <EmptyState icone="cloud-rain" titre="Aucune zone de météo en place." />}
      <ul className={styles.liste}>
        {detail.zones.map((z) => (
          <li key={z.id}>
            <button
              type="button"
              className={styles.ligne}
              style={teinte(z.type)}
              onClick={() => {
                onAller(z.monde, z);
                onFiche(z.id);
              }}
            >
              <Icone nom={METEOS[z.type].icone} />
              <span className="min-w-0">
                <b>{nomZone(z)}</b>
                <span>
                  {METEOS[z.type].nom} {z.intensite} %, {resteDe(z.finA)}
                </span>
              </span>
              <span className={styles.ou}>{z.monde}</span>
            </button>
          </li>
        ))}
      </ul>
    </>
  );
}

'use client';

import { useEffect, useMemo, useRef, useState, type KeyboardEvent, type ReactNode } from 'react';
import { toast } from 'sonner';
import { adresseVisage, MCAvatar } from '@/components/MCAvatar';
import { usePont, type Pont } from '@/components/pont/usePont';
import { BoutonIcone, Button } from '@/components/ui/Button';
import { InputRecherche, Select } from '@/components/ui/Field';
import { useDroits } from '@/lib/droits';
import { plat, pluriel } from '@/lib/format';
import styles from './carte.module.css';
import { Moteur, type Repere } from './moteur';
import { garderTuiles, type VueCarte } from './types';

/** Les images du monde et les joueurs d'un serveur, relus chaque seconde. */
export const useCarte = (serveur: string) => usePont<VueCarte>('carte', serveur, garderTuiles);
export type PontCarte = Pont<VueCarte>;

/** Un endroit à montrer, avec ce qu'il couvre. */
type Point = { x: number; z: number; rayon?: number };

/** Assez près pour viser un bloc, assez loin pour tout voir. */
function rejoindre(m: Moteur, { x, z, rayon = 0 }: Point) {
  if (rayon > 100) m.cadrer(x - rayon, z - rayon, x + rayon, z + rayon);
  else m.aller(x, z, 2);
}

/** Quel monde est affiché, et comment y aller. */
export function useMonde({ mondes, joueurs, etatA }: VueCarte, premier?: string) {
  const moi = useDroits().moi?.minecraftUsername;
  const soi = joueurs.find((j) => j.pseudo === moi) ?? null;
  const [choisi, setMonde] = useState(premier);
  const monde =
    choisi ??
    soi?.monde ??
    mondes.find((m) => m.charge && m.tuiles?.length)?.nom ??
    mondes.find((m) => m.charge && m.dessinable)?.nom;
  // Avant le premier état, ni ma place ni les mondes du serveur ne sont connus : celui-ci peut encore changer.
  if (!choisi && monde && etatA !== null) setMonde(monde);
  /** Où commencer dans le monde que l'on vient d'ouvrir. */
  const [depart, setDepart] = useState<Point | null>(null);
  const moteur = useRef<Moteur | null>(null);
  const courant = mondes.find((m) => m.nom === monde) ?? mondes[0]!;

  function ouvrir(nom: string, point: Point | null = null) {
    setMonde(nom);
    if (nom === courant.nom && point) return void (moteur.current && rejoindre(moteur.current, point));
    setDepart(point);
  }
  return { courant, soi, depart, moteur, ouvrir };
}
export type VueMonde = ReturnType<typeof useMonde>;

/** Choisir le monde, trouver un joueur ou un endroit, se trouver soi-même. */
export function Reperage({ vue, au }: { vue: VueCarte; au: VueMonde }) {
  const [texte, setTexte] = useState('');
  const { soi, courant, ouvrir } = au;

  function chercher(t: string, valide: boolean) {
    // « 120 -45 », ou les trois nombres de F3, décimales comprises.
    const nombres = /^[\s\d,;/.-]+$/.test(t) ? t.match(/-?\d+(?:\.\d+)?/g)?.map((n) => Math.floor(Number(n))) : null;
    if (nombres) {
      if (valide && nombres.length >= 2) ouvrir(courant.nom, { x: nombres[0]!, z: nombres.at(-1)! });
      return;
    }
    const cherche = plat(t.trim());
    const j =
      vue.joueurs.find((x) => plat(x.pseudo) === cherche) ??
      (valide && cherche ? vue.joueurs.find((x) => plat(x.pseudo).startsWith(cherche)) : undefined);
    if (j) ouvrir(j.monde, j);
    else if (valide && cherche) toast.error('Personne de ce nom n’est en jeu ici.');
  }

  return (
    <>
      <Select aria-label="Monde" className={styles.monde} value={courant.nom} onChange={(e) => ouvrir(e.target.value)}>
        {vue.mondes.map((m) => (
          <option key={m.nom} value={m.nom}>
            {m.nom}
          </option>
        ))}
      </Select>
      <form
        className={styles.recherche}
        onSubmit={(e) => {
          e.preventDefault();
          chercher(texte, true);
        }}
      >
        <InputRecherche
          list="joueurs-en-jeu"
          aria-label="Aller à un joueur, ou à un endroit X Z"
          placeholder="Joueur, ou X Z"
          autoComplete="off"
          value={texte}
          onChange={(e) => {
            setTexte(e.target.value);
            chercher(e.target.value, false);
          }}
        />
        <datalist id="joueurs-en-jeu">
          {vue.joueurs.map((j) => (
            <option key={j.uuid} value={j.pseudo} />
          ))}
        </datalist>
      </form>
      {soi && (
        <Button className={styles.moi} onClick={() => ouvrir(soi.monde, soi)} title="Aller à mon personnage">
          <MCAvatar uuid={soi.uuid} size={18} />
          <span className="max-md:sr-only">Me trouver</span>
        </Button>
      )}
    </>
  );
}

/** Le monde vu du ciel. Tout le dessin est dans `moteur.ts`. */
export function Carte({
  pont,
  vue,
  au,
  agit,
  reperes = [],
  apercu = null,
  choisi = null,
  pose = false,
  onClic,
  children,
}: {
  pont: PontCarte;
  vue: VueCarte;
  au: VueMonde;
  /** Cette session peut envoyer un ordre (double authentification, serveur en ligne). */
  agit: boolean;
  reperes?: readonly Repere[];
  apercu?: Repere | null;
  choisi?: string | null;
  /** Un clic pose quelque chose. */
  pose?: boolean;
  /** `direct` : sur le repère lui-même, pas seulement dans sa portée. */
  onClic: (point: { x: number; z: number }, vise: Repere | null, direct: boolean) => void;
  children?: ReactNode;
}) {
  const { courant, soi, depart, moteur } = au;
  const { peut } = useDroits();
  const tuiles = courant.tuiles ?? [];
  const canvas = useRef<HTMLCanvasElement>(null);
  const bloc = useRef<HTMLOutputElement>(null);
  const [trou, setTrou] = useState(false);

  const contenu = useMemo(
    () => ({
      adresse: courant.adresse,
      tuiles,
      apercu,
      choisi,
      reperes: [
        ...reperes,
        ...vue.joueurs
          .filter((j) => j.monde === courant.nom)
          .map((j): Repere => ({
            cle: `joueur:${j.uuid}`,
            genre: 'joueur',
            x: j.x,
            z: j.z,
            rayon: 0,
            nom: j.pseudo,
            couleur: j.uuid === soi?.uuid ? '--color-gold' : '--color-fg-2',
            image: adresseVisage(j.uuid, 24),
          })),
      ],
    }),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [courant.adresse, courant.nom, courant.tuiles, reperes, vue.joueurs, apercu, choisi, soi?.uuid],
  );
  /** Le moteur vit d'un rendu à l'autre : il lit toujours la dernière version. */
  const dernier = useRef({ onClic, contenu });
  dernier.current = { onClic, contenu };

  useEffect(() => {
    const m = new Moteur(
      canvas.current!,
      {
        clic: (x, z, vise, direct) => dernier.current.onClic({ x, z }, vise, direct),
        survol: (b, vise) => {
          bloc.current!.textContent = b ? `${b.x}, ${b.z}${vise?.nom ? ` · ${vise.nom}` : ''}` : '';
        },
        trou: setTrou,
      },
      () => premiereVue(m, tuiles, depart, soi?.monde === courant.nom ? soi : null),
    );
    moteur.current = m;
    m.montrer(dernier.current.contenu);
    return () => {
      m.detruire();
      moteur.current = null;
    };
    // Un autre monde remonte le composant (`key`).
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  useEffect(() => moteur.current?.montrer(contenu), [contenu, moteur]);
  useEffect(() => {
    if (moteur.current) moteur.current.pose = pose;
  }, [pose, moteur]);

  const permis = agit && peut('carte.dessiner');
  async function ordonner(action: string, donnees?: object) {
    const { ok, texte } = await pont.agir('dessin', action, donnees);
    // Un dessin qui part se voit sur la carte ; un refus passe, il ne dit rien de l'endroit affiché.
    if (!ok) toast.error(texte);
  }
  function dessiner() {
    const { x, z } = moteur.current!.centre();
    const { rayonMin, rayonMax } = vue.limites;
    const rayon = Math.min(rayonMax, Math.max(rayonMin, moteur.current!.portee()));
    void ordonner('dessiner', { monde: courant.nom, x, z, rayon });
  }

  function touche(e: KeyboardEvent) {
    const m = moteur.current;
    const fleche = { ArrowLeft: [-96, 0], ArrowRight: [96, 0], ArrowUp: [0, -96], ArrowDown: [0, 96] }[e.key];
    if (!m || e.ctrlKey || e.metaKey) return;
    if (fleche) m.decaler(fleche[0]!, fleche[1]!);
    else if (e.key === '+' || e.key === '=') m.cran(1);
    else if (e.key === '-') m.cran(-1);
    else return;
    e.preventDefault();
  }

  return (
    <div className={styles.zone}>
      <canvas
        ref={canvas}
        className={styles.canvas}
        tabIndex={0}
        role="application"
        aria-label={`Carte de ${courant.nom}. Flèches pour se déplacer, plus et moins pour zoomer.`}
        onKeyDown={touche}
      />
      <output ref={bloc} className={styles.bloc} aria-hidden />
      <div className={styles.zoom}>
        <BoutonIcone icone="plus" variante="secondary" label="Zoomer" onClick={() => moteur.current?.cran(1)} />
        <BoutonIcone icone="minus" variante="secondary" label="Dézoomer" onClick={() => moteur.current?.cran(-1)} />
        {permis && courant.charge && courant.dessinable && !trou && !vue.travail && (
          <BoutonIcone icone="refresh-cw" variante="secondary" label="Redessiner autour d’ici" onClick={dessiner} />
        )}
      </div>
      {children}
      <Dessin
        vue={vue}
        monde={courant}
        trou={trou}
        permis={permis}
        occupe={pont.suivis.dessin?.ton === 'cours'}
        onDessiner={dessiner}
        onArreter={() => void ordonner('arreter')}
      />
    </div>
  );
}

function premiereVue(
  m: Moteur,
  tuiles: ReadonlyArray<{ x: number; z: number }>,
  depart: Point | null,
  soi: Point | null,
) {
  if (depart) return rejoindre(m, depart);
  if (tuiles.length === 0) return m.aller(soi?.x ?? 0, soi?.z ?? 0, 1);
  const [xs, zs] = [tuiles.map((t) => t.x), tuiles.map((t) => t.z)];
  m.cadrer(Math.min(...xs) * 256, Math.min(...zs) * 256, (Math.max(...xs) + 1) * 256, (Math.max(...zs) + 1) * 256, 1 / 4);
  if (soi) m.garder(soi.x, soi.z);
}

/** Une partie jamais dessinée : le dire, et proposer de la dessiner. Un dessin en cours : où il en est. */
function Dessin({
  vue: { travail, attente, enLigne },
  monde,
  trou,
  permis,
  occupe,
  onDessiner,
  onArreter,
}: {
  vue: VueCarte;
  monde: VueMonde['courant'];
  trou: boolean;
  permis: boolean;
  /** Un ordre est parti, sa réponse n'est pas revenue. */
  occupe: boolean;
  onDessiner: () => void;
  onArreter: () => void;
}) {
  // Serveur coupé : son dernier état garde un dessin qui ne tourne plus.
  if (travail && enLigne) {
    const part = Math.floor((100 * travail.fait) / Math.max(1, travail.total));
    return (
      <div className={styles.dessin} role="status">
        <span className="spin" aria-hidden />
        <span>
          Dessin{travail.monde === monde.nom ? '' : ` de ${travail.monde}`} en cours : <b className="tabular">{part} %</b>
        </span>
        {permis && (
          <Button taille="sm" enCours={occupe} onClick={onArreter}>
            Arrêter
          </Button>
        )}
      </div>
    );
  }
  if (!trou) {
    return attente > 0 && permis ? (
      <div className={styles.dessin} role="status">
        <span className="spin" aria-hidden /> {pluriel(attente, 'image')} en route
      </div>
    ) : null;
  }
  if (!monde.dessinable) {
    return <div className={styles.dessin}>Ce monde a un plafond : il ne se voit pas du ciel.</div>;
  }
  return (
    <div className={styles.dessin}>
      <span>Cette partie n’est pas encore dessinée.</span>
      {permis && monde.charge && (
        <Button taille="sm" variante="primary" enCours={occupe} onClick={onDessiner}>
          Dessiner autour d’ici
        </Button>
      )}
    </div>
  );
}

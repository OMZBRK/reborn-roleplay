'use client';

import { useEffect, useMemo, useRef, useState, type KeyboardEvent, type ReactNode } from 'react';
import { Formulaire } from '@/components/creatures/Formulaire';
import { useCreatures } from '@/components/creatures/useCreatures';
import { useGardeSortie } from '@/components/contenu/garde-sortie';
import { MCAvatar } from '@/components/MCAvatar';
import { AvisLiaison, ParServeur, SansDoubleAuth, SansEtat, useLiaison, type PageServeur } from '@/components/pont/Etats';
import { OrdresEnvoyes } from '@/components/pont/Ordres';
import { garderDetail, usePont } from '@/components/pont/usePont';
import { BoutonIcone } from '@/components/ui/Button';
import { Icone, type NomIcone } from '@/components/ui/Icone';
import { PageHeader } from '@/components/ui/PageHeader';
import { Chargement, ErrorState } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { useDroits } from '@/lib/droits';
import { Carte, Reperage, useCarte, useMonde, type PontCarte } from './Carte';
import styles from './carte.module.css';
import type { PropsOutil } from './champs';
import { OutilLumiere } from './Lumieres';
import { OutilMeteo } from './Meteo';
import type { Repere } from './moteur';
import {
  METEOS,
  direTemps,
  repereLumiere,
  repereZone,
  type Clic,
  type VueCarte,
  type VueLumieres,
  type VueMeteo,
} from './types';

/** Météo et lumières changent peu : relues moins souvent que les joueurs. */
const RYTHME_LENT_MS = 3_000;

type Outil = 'creature' | 'meteo' | 'lumiere';
const OUTILS: ReadonlyArray<{ cle: Outil; nom: string; icone: NomIcone; module: string; genre?: Repere['genre'] }> = [
  { cle: 'creature', nom: 'Créature', icone: 'paw-print', module: 'creatures' },
  { cle: 'meteo', nom: 'Météo', icone: 'cloud-rain', module: 'meteo', genre: 'zone' },
  { cle: 'lumiere', nom: 'Lumière', icone: 'lightbulb', module: 'lumieres', genre: 'lumiere' },
];

/**
 * Carte des serveurs : le monde vu du ciel, et trois outils qui marchent
 * pareil. On choisit l'outil, on clique, on règle, on pose. L'API tranche
 * tous les droits.
 */
export const PageCarte = () => <ParServeur module="carte" titre="Carte" page={UnServeur} />;

function UnServeur({ serveur, raison, choix }: PageServeur) {
  const pont = useCarte(serveur.id);
  const { reponse: vue, erreur, reessayer } = pont;
  const { presence, ferme, retardMs } = useLiaison('carte', serveur, vue, erreur);
  const sans =
    !vue?.mondes.length || presence.installation === 'absent' || presence.installation === 'console_ancienne';
  const avis = (
    <>
      {raison && <SansDoubleAuth raison={raison} geste="poser et régler depuis la carte" />}
      <AvisLiaison presence={presence} retardMs={retardMs} erreur={erreur} connu={!sans} onReessayer={reessayer} />
    </>
  );
  if (!sans) {
    return <Ouverte serveur={serveur.id} pont={pont} vue={vue} agit={raison === null} ferme={ferme} choix={choix} avis={avis} />;
  }
  return (
    <div className={`page ${styles.colonne}`}>
      <PageHeader titre="Carte" actions={choix} />
      {avis}
      {vue ? <SansEtat module="carte" presence={presence} /> : !erreur && <Chargement lignes={5} />}
    </div>
  );
}

function Ouverte({
  serveur,
  pont,
  vue,
  agit,
  ferme,
  choix,
  avis,
}: {
  serveur: string;
  pont: PontCarte;
  vue: VueCarte;
  /** Double authentification faite. */
  agit: boolean;
  ferme: boolean;
  choix: ReactNode;
  avis: ReactNode;
}) {
  const { peut } = useDroits();
  const au = useMonde(vue);
  const { nom: monde } = au.courant;
  const meteo = usePont<VueMeteo>('meteo', serveur, garderDetail, RYTHME_LENT_MS);
  const lumieres = usePont<VueLumieres>('lumieres', serveur, garderDetail, RYTHME_LENT_MS);
  const temps = meteo.reponse?.detail;
  const eclairage = lumieres.reponse?.detail;

  const [outil, setOutil] = useState<Outil | null>(null);
  const [liste, setListe] = useState(false);
  const [clic, setClic] = useState<Clic | null>(null);
  const [apercu, setApercu] = useState<Repere | null>(null);
  const [ouvert, setOuvert] = useState<number | null>(null);
  const [deplace, setDeplace] = useState(false);
  const [sale, setSale] = useState(false);
  const [volet, setVolet] = useState(false);
  const quitter = useGardeSortie(sale);

  const permis = {
    creature: agit && peut('creatures.poser'),
    meteo: agit && peut('meteo.poser'),
    lumiere: agit && peut('lumieres.poser'),
  };
  const outils = OUTILS.filter((o) => o.cle !== 'creature' || permis.creature);
  const { genre, module = 'carte' } = OUTILS.find((o) => o.cle === outil) ?? {};
  const enPlace = outil === 'meteo' ? temps?.zones : outil === 'lumiere' ? eclairage?.lumieres : undefined;
  /** La fiche ouverte, tant que ce qu'elle montre existe. */
  const fiche = enPlace?.some((e) => e.id === ouvert) ? ouvert : null;
  const enListe = liste || (outil !== null && !permis[outil]);
  /** Un clic choisit un endroit. */
  const pose = outil !== null && permis[outil] && (fiche === null ? !enListe : deplace);
  const choisi = fiche === null ? null : `${genre}:${fiche}`;

  const reperes = useMemo(
    () =>
      [
        // Les grandes zones dessous : la petite reste à portée de clic.
        ...(temps?.zones ?? [])
          .filter((z) => z.monde === monde)
          .sort((a, b) => b.rayon - a.rayon)
          .map(repereZone),
        ...(eclairage?.lumieres ?? []).filter((l) => l.monde === monde).map(repereLumiere),
      ].filter((r) => !apercu || r.cle !== choisi),
    [temps, eclairage, monde, apercu, choisi],
  );

  useEffect(() => setClic(null), [monde]);
  // Une fiche ouverte depuis le bas de la liste se lit depuis le haut.
  const panneau = useRef<HTMLElement>(null);
  useEffect(() => {
    panneau.current?.scrollTo(0, 0);
  }, [outil, fiche, enListe]);
  // Au téléphone, le formulaire vient prendre de la place : le point choisi reste en vue.
  useEffect(() => {
    if (clic?.type !== 'endroit') return;
    const t = window.setTimeout(() => au.moteur.current?.garder(clic.x, clic.z), 80);
    return () => window.clearTimeout(t);
  }, [clic, au.moteur]);

  /** Change d'outil ou de fiche, sauf si l'on tient à ses réglages. */
  async function passerA(o: Outil | null, id: number | null, voirListe = false) {
    if (!(await quitter())) return;
    setOutil(o);
    setOuvert(id);
    setListe(voirListe);
    setDeplace(false);
    setClic(null);
  }

  function cliquer(point: { x: number; z: number }, vise: Repere | null, direct: boolean) {
    // Outil en main, un clic pose : il n'ouvre que ce qu'il touche, et que ce que cet outil pose.
    const cible = OUTILS.find((o) => o.genre === vise?.genre && (!pose || (direct && o.cle === outil)));
    if (cible?.genre && vise && !deplace) void passerA(cible.cle, Number(vise.cle.split(':')[1]), liste);
    else if (!pose) void (fiche !== null && passerA(outil, null, liste));
    else if (direct && vise?.genre === 'joueur' && outil !== 'meteo') setClic({ type: 'joueur', uuid: vise.cle.slice(7) });
    else setClic({ type: 'endroit', ...point });
  }

  function echappe(e: KeyboardEvent) {
    if (e.key !== 'Escape' || e.defaultPrevented || !outil) return;
    if (deplace) {
      setDeplace(false);
      setClic(null);
    } else if (clic) setClic(null);
    else void passerA(fiche !== null ? outil : null, null, liste);
  }

  const p: PropsOutil = {
    monde,
    joueurs: vue.joueurs,
    clic,
    onClic: setClic,
    onApercu: setApercu,
    fiche,
    onFiche: (id) => void passerA(outil, id, liste),
    deplace,
    onDeplacer: setDeplace,
    onSale: setSale,
    onAller: au.ouvrir,
    permis: outil !== null && permis[outil],
    ferme,
    liste: enListe,
  };
  const ici = temps?.mondes.find((m) => m.nom === monde)?.meteo ?? temps?.globale;

  return (
    <div className={styles.page} onKeyDown={echappe}>
      <h1 className="sr-only">Carte</h1>
      <div className={styles.outils}>
        {choix}
        <Reperage vue={vue} au={au} />
      </div>
      <div className={styles.avis}>{avis}</div>
      <div className={styles.corps}>
        <Carte
          key={monde}
          pont={pont}
          vue={vue}
          au={au}
          agit={agit && !ferme}
          reperes={reperes}
          apercu={apercu}
          choisi={choisi}
          pose={pose}
          onClic={cliquer}
        >
          {ici && ici.type !== 'clair' && (
            <p className={styles.temps}>
              <Icone nom={METEOS[ici.type].icone} taille={16} />
              {direTemps(ici)}
            </p>
          )}
        </Carte>
        <section ref={panneau} className={styles.panneau} aria-label="Outils">
          <div className={styles.choix}>
            {outils.map((o) => (
              <button
                key={o.cle}
                type="button"
                className={styles.outil}
                aria-pressed={o.cle === outil}
                onClick={() => void passerA(o.cle === outil ? null : o.cle, null)}
              >
                <Icone nom={o.icone} taille={20} />
                {o.nom}
              </button>
            ))}
            <BoutonIcone icone="history" label="Ordres envoyés" onClick={() => setVolet(true)} />
          </div>
          {enPlace && fiche === null && permis[outil!] && (
            <Segmented
              label="Voir"
              className={styles.volets}
              valeur={enListe ? 'liste' : 'poser'}
              onChange={(v) => void passerA(outil, null, v === 'liste')}
              options={[
                { valeur: 'poser', label: 'Poser' },
                { valeur: 'liste', label: 'En place', n: enPlace.length },
              ]}
            />
          )}
          {outil === 'creature' ? (
            <OutilCreature {...p} serveur={serveur} />
          ) : outil === 'meteo' ? (
            <Attendu module="meteo" pont={meteo}>
              {temps && <OutilMeteo {...p} pont={meteo} detail={temps} />}
            </Attendu>
          ) : outil === 'lumiere' ? (
            <Attendu module="lumieres" pont={lumieres}>
              {eclairage && <OutilLumiere {...p} pont={lumieres} detail={eclairage} />}
            </Attendu>
          ) : (
            <Accueil vue={vue} peutPoser={Object.values(permis).some(Boolean)} onAller={au.ouvrir} />
          )}
        </section>
      </div>
      {volet && <OrdresEnvoyes module={module} serveur={serveur} onFermer={() => setVolet(false)} />}
    </div>
  );
}

/** Un module dont le premier état n'est pas encore là, ou qui n'est pas sur ce serveur. */
function Attendu({
  module,
  pont: { reponse, erreur, reessayer },
  children,
}: {
  module: 'creatures' | 'meteo' | 'lumieres';
  pont: ReturnType<typeof usePont<VueMeteo>> | ReturnType<typeof usePont<VueLumieres>> | ReturnType<typeof useCreatures>;
  children: ReactNode;
}) {
  if (children) return children;
  if (reponse) return <SansEtat module={module} presence={reponse} />;
  return erreur ? <ErrorState erreur={erreur} onReessayer={reessayer} /> : <Chargement lignes={3} />;
}

/** Les créatures ne sont relues que le temps d'en poser. */
function OutilCreature({ serveur, monde, clic, onClic, onApercu, ferme }: PropsOutil & { serveur: string }) {
  const pont = useCreatures(serveur);
  const { reponse, detail, suivis, agir } = pont;
  return (
    <Attendu module="creatures" pont={pont}>
      {reponse?.etat && detail && (
        <Formulaire
          serveur={serveur}
          etat={reponse.etat}
          detail={detail}
          ferme={ferme}
          suivi={suivis.poser}
          carte={{ monde, clic, onApercu }}
          onPoser={async (d) => {
            const issue = await agir('poser', 'apparaitre', d);
            if (issue.ok) onClic(null);
            return issue;
          }}
        />
      )}
    </Attendu>
  );
}

/** Aucun outil en main : comment faire, et qui est en jeu. */
function Accueil({
  vue: { joueurs },
  peutPoser,
  onAller,
}: {
  vue: VueCarte;
  peutPoser: boolean;
  onAller: PropsOutil['onAller'];
}) {
  return (
    <div className={styles.accueil}>
      <p className="help">
        {peutPoser
          ? 'Choisis un outil, clique sur la carte, règle, pose. Un clic sur ce qui est posé ouvre sa fiche.'
          : 'Un clic sur une zone ou une lumière ouvre sa fiche.'}
      </p>
      <h2 className="eyebrow">En jeu ({joueurs.length})</h2>
      {joueurs.length === 0 ? (
        <p className="help">Personne pour l’instant.</p>
      ) : (
        <ul className={styles.liste}>
          {[...joueurs]
            .sort((a, b) => a.pseudo.localeCompare(b.pseudo, 'fr'))
            .map((j) => (
              <li key={j.uuid}>
                <button type="button" className={styles.ligne} onClick={() => onAller(j.monde, j)}>
                  <MCAvatar uuid={j.uuid} size={24} />
                  <span className="min-w-0">
                    <b>{j.pseudo}</b>
                  </span>
                  <span className={styles.ou}>{j.monde}</span>
                </button>
              </li>
            ))}
        </ul>
      )}
    </div>
  );
}

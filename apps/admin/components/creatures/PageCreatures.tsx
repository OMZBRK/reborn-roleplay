'use client';

import { useSearchParams } from 'next/navigation';
import { useCallback, useState, type ReactNode } from 'react';
import { useGardeSortie } from '@/components/contenu/garde-sortie';
import {
  AvisLiaison,
  ParServeur,
  RETARD_FIGE_MS,
  SansDoubleAuth,
  SansEtat,
  ecrireAdresse,
  useLiaison,
  type PageServeur,
} from '@/components/pont/Etats';
import { LigneSuivi, OrdresEnvoyes } from '@/components/pont/Ordres';
import { Button } from '@/components/ui/Button';
import { Card } from '@/components/ui/Card';
import { PageHeader } from '@/components/ui/PageHeader';
import { Callout, Chargement } from '@/components/ui/States';
import { Tabs } from '@/components/ui/Tabs';
import { useDroits } from '@/lib/droits';
import { libelleServeur } from '@/lib/libelles';
import { Apparitions } from './Apparitions';
import { Bandeau } from './Bandeau';
import { GROUPES_BIOMES } from './biomes';
import styles from './creatures.module.css';
import { EnJeu } from './EnJeu';
import { Formulaire } from './Formulaire';
import { useCreatures } from './useCreatures';
import { useReglages } from './useReglages';

type Onglet = 'en-jeu' | 'apparitions';

/**
 * Créatures des serveurs (docs/technique/CREATURES.md §5.6). L'API tranche tous
 * les droits ; la page montre ce que l'on peut faire et la phrase que le
 * serveur a répondue.
 */
export const PageCreatures = () => <ParServeur module="creatures" titre="Créatures" page={UnServeur} />;

function UnServeur({ serveur, raison, choix }: PageServeur) {
  const params = useSearchParams();
  const { peut } = useDroits();
  const { reponse, detail, erreur, suivis, envoyer, agir, reessayer } = useCreatures(serveur.id);
  const [volet, setVolet] = useState(false);

  const nomGroupe = useCallback(
    (id: string) =>
      detail?.catalogue.groupes.find((g) => g.id === id)?.nom ?? GROUPES_BIOMES.find((g) => g.id === id)?.nom ?? id,
    [detail],
  );
  const reglages = useReglages(detail?.regles ?? null, nomGroupe, envoyer);
  const sale = reglages.modifs.length > 0;
  useGardeSortie(sale, reglages.abandonner);

  const { presence, ferme, retardMs } = useLiaison('creatures', serveur, reponse, erreur);
  const onglet: Onglet = params.get('onglet') === 'apparitions' ? 'apparitions' : 'en-jeu';
  const etat = reponse?.etat ?? null;
  /** Personne ne regardait : l'état gardé par l'API date, le neuf arrive. Comparé à son heure, pas à celle du téléphone. */
  const vieux =
    !!reponse?.etatA && !!reponse.derniereNouvelle && reponse.derniereNouvelle - reponse.etatA >= RETARD_FIGE_MS;
  /** Droit du grade ET double authentification : sinon le geste n'est pas montré. */
  const permis = (c: 'creatures.voir' | 'creatures.poser' | 'creatures.regler') => peut(c) && raison === null;

  function contenu(): ReactNode {
    if (!reponse) return erreur ? null : <Chargement lignes={5} />;
    if (!etat || presence.installation === 'absent' || presence.installation === 'console_ancienne') {
      return (
        <SansEtat module="creatures" presence={presence}>
          {/* Le geste d'urgence n'attend pas l'état. */}
          {presence.installation === 'oui' && permis('creatures.voir') && (
            <Button
              taille="sm"
              icone="pause"
              enCours={suivis.pause?.ton === 'cours'}
              disabled={ferme}
              onClick={() => void agir('pause', 'pause', { pause: true })}
            >
              Mettre en pause
            </Button>
          )}
        </SansEtat>
      );
    }
    return (
      <>
        <Bandeau
          etat={etat}
          detail={detail}
          etatA={reponse.etatA}
          coupe={ferme || retardMs !== null || vieux}
          attendu={vieux && !ferme && retardMs === null}
        />
        {etat.alerte && <Callout ton="attention">{etat.alerte}</Callout>}
        {detail?.regles.mondes.length === 0 && (
          <Callout>
            <div className="flex flex-wrap items-center gap-3">
              <span>
                Rien n’apparaît tout seul : aucun monde n’est choisi
                {etat.pause ? ', et les apparitions sont en pause.' : '.'}
              </span>
              {permis('creatures.regler') && (
                <Button
                  taille="sm"
                  onClick={() => {
                    ecrireAdresse('onglet', 'apparitions', true);
                    window.setTimeout(() => document.getElementById('mondes')?.scrollIntoView({ block: 'center' }), 100);
                  }}
                >
                  Choisir un monde
                </Button>
              )}
            </div>
          </Callout>
        )}
        <div>
          <Tabs
            label="Créatures"
            onglets={(
              [
                ['en-jeu', 'En jeu'],
                ['apparitions', 'Apparitions'],
              ] as const
            ).map(([cle, label]) => ({
              cle,
              label,
              actif: onglet === cle,
              onClick: () => ecrireAdresse('onglet', cle, true),
            }))}
          />
          {onglet === 'en-jeu' ? (
            <div className={styles.enJeu} data-seul={!permis('creatures.poser') || !detail}>
              {permis('creatures.poser') && detail && (
                <Card titre="Faire apparaître">
                  <Formulaire
                    serveur={serveur.id}
                    etat={etat}
                    detail={detail}
                    ferme={ferme}
                    suivi={suivis.poser}
                    onPoser={(d) => agir('poser', 'apparaitre', d)}
                  />
                </Card>
              )}
              <EnJeu
                etat={etat}
                catalogue={detail?.catalogue ?? null}
                ferme={ferme}
                suivi={suivis.retirer}
                onRetirer={permis('creatures.poser') ? (d) => agir('retirer', 'retirer', d) : undefined}
              />
            </div>
          ) : detail ? (
            <Apparitions
              regles={detail.regles}
              catalogue={detail.catalogue}
              reglages={reglages}
              peutRegler={permis('creatures.regler')}
              ferme={ferme}
            />
          ) : (
            <Chargement lignes={5} />
          )}
        </div>
      </>
    );
  }

  return (
    <div className={`page ${styles.page}`} data-choix={!!choix}>
      <PageHeader
        titre="Créatures"
        sousTitre={
          <>
            <b>Serveur {libelleServeur(serveur.id)}</b>
            {presence.versionPlugin && (
              <span className="max-md:hidden"> · ShinobiCreatures {presence.versionPlugin}</span>
            )}
          </>
        }
        actions={
          <>
            {choix}
            <Button icone="history" onClick={() => setVolet(true)}>
              <span className="max-md:sr-only">Ordres envoyés</span>
            </Button>
            {etat && permis('creatures.voir') && (
              <Button
                icone={etat.pause ? 'play' : 'pause'}
                className={styles.pause}
                enCours={suivis.pause?.ton === 'cours'}
                disabled={ferme}
                onClick={() => void agir('pause', 'pause', { pause: !etat.pause })}
              >
                {etat.pause ? (
                  'Relancer'
                ) : (
                  <>
                    <span className="max-md:hidden">Mettre en pause</span>
                    <span className="md:hidden">Pause</span>
                  </>
                )}
              </Button>
            )}
          </>
        }
      />
      {/* Réussi : le bandeau le dit déjà. */}
      {suivis.pause?.ton !== 'succes' && suivis.pause?.ton !== 'cours' && <LigneSuivi suivi={suivis.pause} />}
      {raison && <SansDoubleAuth raison={raison} geste="agir sur les créatures" />}
      <AvisLiaison presence={presence} retardMs={retardMs} erreur={erreur} connu={!!etat} onReessayer={reessayer} />
      {contenu()}
      {volet && <OrdresEnvoyes module="creatures" serveur={serveur.id} onFermer={() => setVolet(false)} />}
    </div>
  );
}

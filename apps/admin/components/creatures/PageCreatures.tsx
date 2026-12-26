'use client';

import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useRouter, useSearchParams } from 'next/navigation';
import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { nomCourt, type RaisonDoubleAuth } from '@/components/console/types';
import { demanderSortie, gardeArmee, useGardeSortie } from '@/components/contenu/garde-sortie';
import { Button, ButtonLink } from '@/components/ui/Button';
import { PageHeader } from '@/components/ui/PageHeader';
import { Callout, Chargement, EmptyState, ErrorState, messageErreur } from '@/components/ui/States';
import { Segmented, Tabs } from '@/components/ui/Tabs';
import { ApiError, api, fermerSession } from '@/lib/api';
import { useDroits } from '@/lib/droits';
import { duree } from '@/lib/format';
import { libelleServeur } from '@/lib/libelles';
import { Apparitions } from './Apparitions';
import { Bandeau, dureeCourte } from './Bandeau';
import { GROUPES_BIOMES } from './biomes';
import styles from './creatures.module.css';
import { EnJeu } from './EnJeu';
import { Formulaire } from './Formulaire';
import { LigneSuivi, OrdresEnvoyes } from './Ordres';
import type { ListeServeurs, Presence, ServeurCreatures } from './types';
import { CLE_CREATURES, useCreatures } from './useCreatures';
import { useReglages } from './useReglages';

const ORDRE = ['dev', 'build', 'prod'];
const rang = (id: string) => (ORDRE.indexOf(id) + 1 || ORDRE.length + 1);

/** Le serveur se relève chaque seconde de jeu : même à 5 images par seconde, le retard reste en dessous. */
const RETARD_FIGE_MS = 5_000;

type Onglet = 'en-jeu' | 'apparitions';

/** Change l'adresse sur place. `garder` : une saisie reste en cours, l'étape posée par la garde de sortie aussi. */
function ecrireAdresse(cle: string, valeur: string, garder: boolean) {
  const u = new URL(window.location.href);
  u.searchParams.set(cle, valeur);
  window.history.replaceState(garder && gardeArmee() ? { garde: true } : null, '', u);
}

/**
 * Créatures des serveurs (docs/technique/CREATURES.md §5.6) : un serveur à la
 * fois, choisi en tête (`?serveur=dev`). L'API tranche tous les droits ; la
 * page montre ce que l'on peut faire et la phrase que le serveur a répondue.
 */
export function PageCreatures() {
  const params = useSearchParams();
  const { data, error, refetch } = useQuery({
    queryKey: CLE_CREATURES,
    queryFn: () => api<ListeServeurs>('/admin/creatures'),
    refetchInterval: 10_000,
    staleTime: 0,
  });

  const serveurs = useMemo(
    () => [...(data?.serveurs ?? [])].sort((a, b) => rang(a.id) - rang(b.id) || a.id.localeCompare(b.id)),
    [data],
  );
  // Sans choix : le premier serveur en ligne qui a des créatures, et on n'en bouge plus.
  const defaut = useRef<string | null>(null);
  if (!defaut.current && serveurs.length > 0) {
    const allumes = serveurs.filter((s) => s.enLigne);
    defaut.current = (allumes.find((s) => s.installation === 'oui') ?? allumes[0] ?? serveurs[0]!).id;
  }
  const demande = params.get('serveur') ?? defaut.current;
  const serveur = serveurs.find((s) => s.id === demande) ?? serveurs[0];

  if (!data || !serveur) {
    return (
      <div className="page">
        <PageHeader titre="Créatures" />
        {data ? (
          <EmptyState
            icone="server"
            titre="Aucun serveur n’est relié au panel."
            aide="Les serveurs apparaissent ici dès que RebornConsole y est installé."
            action={<Button onClick={() => void refetch()}>Vérifier à nouveau</Button>}
          />
        ) : error ? (
          <ErrorState erreur={error} onReessayer={() => void refetch()} />
        ) : (
          <Chargement lignes={4} />
        )}
      </div>
    );
  }

  return (
    <UnServeur
      key={serveur.id}
      serveur={serveur}
      raison={data.raison}
      choix={
        serveurs.length > 1 && (
          <Segmented
            label="Serveur"
            valeur={serveur.id}
            onChange={(id) => {
              // Des réglages pas enregistrés sont ceux de ce serveur-ci.
              void demanderSortie().then((oui) => oui && ecrireAdresse('serveur', id, false));
            }}
            options={serveurs.map((s) => ({
              valeur: s.id,
              label: (
                <>
                  <span className="badge-dot" data-ton={error ? undefined : s.enLigne ? 'succes' : 'danger'} aria-hidden />
                  {nomCourt(s.id)}
                  {!error && <span className="sr-only">{s.enLigne ? ', en ligne' : ', hors ligne'}</span>}
                </>
              ),
            }))}
          />
        )
      }
    />
  );
}

function UnServeur({
  serveur,
  raison,
  choix,
}: {
  serveur: ServeurCreatures;
  raison: RaisonDoubleAuth | null;
  choix: ReactNode;
}) {
  const qc = useQueryClient();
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

  const presence: Presence = reponse ?? serveur;
  const { enLigne } = presence;
  // Le serveur vient de tomber ou de revenir : le sélecteur le montre tout de suite.
  useEffect(() => {
    if (enLigne !== serveur.enLigne) void qc.invalidateQueries({ queryKey: CLE_CREATURES, exact: true });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [enLigne]);

  const onglet: Onglet = params.get('onglet') === 'apparitions' ? 'apparitions' : 'en-jeu';
  const etat = reponse?.etat ?? null;
  const ferme = !enLigne || !!erreur;
  /** Le jeu ne tourne plus, alors que RebornConsole, sur son fil à part, répond toujours. */
  const retardMs = !ferme && reponse && reponse.retardMs >= RETARD_FIGE_MS ? reponse.retardMs : null;
  /** Personne ne regardait : l'état gardé par l'API date, le neuf arrive. Comparé à son heure, pas à celle du téléphone. */
  const vieux =
    !!reponse?.etatA && !!reponse.derniereNouvelle && reponse.derniereNouvelle - reponse.etatA >= RETARD_FIGE_MS;
  /** Droit du grade ET double authentification : sinon le geste n'est pas montré. */
  const permis = (c: 'creatures.voir' | 'creatures.poser' | 'creatures.regler') => peut(c) && raison === null;
  // Une panne est retentée toute seule ; un refus (grade changé, serveur retiré) dit pourquoi.
  const refus = erreur instanceof ApiError && erreur.status >= 400 && erreur.status < 500;
  const depuisMs = presence.derniereNouvelle === null ? null : Date.now() - presence.derniereNouvelle;

  function contenu(): ReactNode {
    if (!reponse) return erreur ? null : <Chargement lignes={5} />;
    if (presence.installation === 'absent') {
      return (
        <EmptyState
          icone="paw-print"
          titre="Créatures n’est pas installé sur ce serveur."
          aide="Il faut y poser le plugin ShinobiCreatures, puis redémarrer le serveur."
        />
      );
    }
    if (presence.installation === 'console_ancienne') {
      return (
        <EmptyState
          icone="refresh-cw"
          titre="RebornConsole est à mettre à jour sur ce serveur."
          aide="Sa version ne sait pas encore parler des créatures au panel."
        />
      );
    }
    if (!etat) {
      return enLigne ? (
        // Personne ne regardait : le serveur envoie son état à son prochain passage (5 s au plus).
        <div className={styles.attente} role="status">
          <span className="spin" aria-hidden /> Les créatures arrivent dans quelques secondes.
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
        </div>
      ) : (
        <EmptyState
          icone="server"
          titre="Ce serveur ne donne pas signe de vie."
          aide="Vérifie qu’il est démarré, ou préviens un administrateur."
        />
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
                <Formulaire
                  etat={etat}
                  detail={detail}
                  ferme={ferme}
                  suivi={suivis.poser}
                  onPoser={(d) => agir('poser', 'apparaitre', d)}
                />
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
      {raison && <SansDoubleAuth raison={raison} />}
      {erreur ? (
        <Callout ton="attention" icone={refus ? 'lock' : 'wifi-off'}>
          <div className="flex flex-wrap items-center gap-3">
            <span>
              {refus ? messageErreur(erreur) : 'Connexion perdue, nouvel essai en cours.'}
              {etat && ' Ce que tu vois n’est plus à jour.'}
            </span>
            <Button taille="sm" onClick={reessayer}>
              Réessayer
            </Button>
          </div>
        </Callout>
      ) : (
        etat &&
        !enLigne && (
          <Callout ton="attention" icone="server">
            Serveur hors ligne{depuisMs && depuisMs >= 60_000 ? ` depuis ${duree(depuisMs)}` : ''}. C’est son dernier
            état connu : rien ne peut lui être envoyé.
          </Callout>
        )
      )}
      {retardMs !== null && (
        <Callout ton="attention" icone="server">
          Le jeu ne répond plus depuis {dureeCourte(retardMs)} sur ce serveur : il est figé ou très ralenti.
          {etat && ' Ce que tu vois date d’avant.'} Un ordre envoyé maintenant risque de ne pas passer.
        </Callout>
      )}
      {contenu()}
      {volet && <OrdresEnvoyes serveur={serveur.id} onFermer={() => setVolet(false)} />}
    </div>
  );
}

/** Ce qui manque à cette session pour agir, et le bouton qui le règle. */
function SansDoubleAuth({ raison }: { raison: RaisonDoubleAuth }) {
  const router = useRouter();
  const qc = useQueryClient();
  return (
    <Callout ton="neutre" icone="lock">
      <div className="flex flex-wrap items-center gap-3">
        <span>
          {raison === 'a_activer'
            ? 'Active la double authentification pour agir sur les créatures.'
            : 'Reconnecte-toi avec ton code à six chiffres pour agir sur les créatures.'}
        </span>
        {raison === 'a_activer' ? (
          <ButtonLink href="/settings" variante="primary" taille="sm">
            Activer
          </ButtonLink>
        ) : (
          <Button
            variante="primary"
            taille="sm"
            onClick={() => {
              void fermerSession();
              qc.clear();
              router.replace('/');
            }}
          >
            Se reconnecter
          </Button>
        )}
      </div>
    </Callout>
  );
}

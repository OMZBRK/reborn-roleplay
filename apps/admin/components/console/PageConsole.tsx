'use client';

import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useRouter, useSearchParams } from 'next/navigation';
import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { Button, ButtonLink } from '@/components/ui/Button';
import { Icone } from '@/components/ui/Icone';
import { PageHeader } from '@/components/ui/PageHeader';
import { Chargement, EmptyState, ErrorState, messageErreur } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { ApiError, api, fermerSession } from '@/lib/api';
import { useDroits } from '@/lib/droits';
import { duree } from '@/lib/format';
import { libelleServeur } from '@/lib/libelles';
import { BandeauEtat } from './BandeauEtat';
import styles from './console.module.css';
import { Envoyees } from './Envoyees';
import { Saisie, type PoigneeSaisie } from './Saisie';
import { Terminal } from './Terminal';
import { nomCourt, type ListeServeurs, type Presence, type RaisonDoubleAuth, type ServeurConsole } from './types';
import { CLE_SERVEURS, useEnvoi } from './useEnvoi';
import { useFlux } from './useFlux';

const ORDRE = ['dev', 'build', 'prod'];
const rang = (id: string) => (ORDRE.indexOf(id) + 1 || ORDRE.length + 1);

/**
 * Console des serveurs (PANEL_V3 §6) : un serveur à la fois, choisi en tête
 * (`?serveur=build`). Les droits, serveur par serveur et commande par
 * commande, sont tranchés par l'API.
 */
export function PageConsole() {
  const router = useRouter();
  const params = useSearchParams();
  const { peut } = useDroits();
  const { data, error, refetch } = useQuery({
    queryKey: CLE_SERVEURS,
    queryFn: () => api<ListeServeurs>('/admin/console'),
    refetchInterval: 10_000,
    staleTime: 0,
  });

  const serveurs = useMemo(
    () => [...(data?.serveurs ?? [])].sort((a, b) => rang(a.id) - rang(b.id) || a.id.localeCompare(b.id)),
    [data],
  );
  // Sans choix : le premier serveur en ligne à l'ouverture, et on n'en bouge plus.
  const defaut = useRef<string | null>(null);
  if (!defaut.current && serveurs.length > 0) {
    defaut.current = (serveurs.find((s) => s.enLigne) ?? serveurs[0]!).id;
  }
  const demande = params.get('serveur') ?? defaut.current;
  const serveur = serveurs.find((s) => s.id === demande) ?? serveurs[0];

  if (!data) {
    return (
      <div className="page">
        <PageHeader titre="Console" />
        {error ? <ErrorState erreur={error} onReessayer={() => void refetch()} /> : <Chargement lignes={4} />}
      </div>
    );
  }
  if (!serveur) {
    return (
      <div className="page">
        <PageHeader titre="Console" />
        <EmptyState
          icone="server"
          titre="Aucun serveur n’est relié à la console."
          aide={
            peut('grades.changer')
              ? 'Pose le plugin RebornConsole sur le serveur et déclare son secret dans l’API.'
              : 'Préviens un administrateur.'
          }
          action={<Button onClick={() => void refetch()}>Vérifier à nouveau</Button>}
        />
      </div>
    );
  }

  function choisir(id: string) {
    const p = new URLSearchParams(params);
    p.set('serveur', id);
    router.replace(`/console?${p}`, { scroll: false });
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
            onChange={choisir}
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
  serveur: ServeurConsole;
  raison: RaisonDoubleAuth | null;
  choix: ReactNode;
}) {
  const qc = useQueryClient();
  const { peut } = useDroits();
  const { lignes, presence: recue, erreur, reessayer } = useFlux(serveur.id);
  const presence: Presence = recue ?? serveur;
  const [volet, setVolet] = useState(false);
  const saisie = useRef<PoigneeSaisie>(null);
  const envoi = useEnvoi(serveur.id, presence.enLigne ? (presence.etat?.joueurs ?? null) : null, volet);

  // Le serveur vient de tomber ou de revenir : le sélecteur le montre tout de suite.
  const { enLigne } = presence;
  useEffect(() => {
    if (enLigne !== serveur.enLigne) void qc.invalidateQueries({ queryKey: CLE_SERVEURS, exact: true });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [enLigne]);

  const peutEnvoyer = peut('console.executer') && raison === null;
  const demarreA = enLigne && !erreur ? presence.etat?.demarreA : null;
  const depuisMs = presence.derniereNouvelle === null ? null : Date.now() - presence.derniereNouvelle;
  const etatBandeau = erreur ? 'coupure' : recue && !enLigne ? 'hors-ligne' : null;
  // Une panne est retentée toute seule ; un refus (grade changé, serveur retiré) dit pourquoi.
  const refus = erreur instanceof ApiError && erreur.status >= 400 && erreur.status < 500;
  const message = refus ? messageErreur(erreur) : 'Connexion perdue, nouvel essai en cours.';
  const minutes = depuisMs === null ? null : Math.floor(depuisMs / 60_000);

  // Mémorisés : le terminal ne se redessine que si ses lignes ou son message changent.
  const bandeau = useMemo(() => {
    if (etatBandeau === 'coupure') {
      return (
        <div className={styles.bandeau} data-ton="attention" role="status">
          <Icone nom="wifi-off" taille={16} />
          <span>{message} Les lignes affichées ne sont plus à jour.</span>
          <button type="button" className="btn btn-sm" onClick={reessayer}>
            Réessayer
          </button>
        </div>
      );
    }
    if (etatBandeau === 'hors-ligne' && lignes.length > 0) {
      return (
        <div className={styles.bandeau} data-ton="danger" role="status">
          <Icone nom="server" taille={16} />
          <span>
            Serveur hors ligne{minutes ? ` depuis ${duree(minutes * 60_000)}` : ''}. Ce sont ses dernières lignes.
          </span>
        </div>
      );
    }
    return null;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [etatBandeau, message, minutes, lignes.length > 0]);

  const vide = useMemo(
    () =>
      !recue ? (
        <Chargement lignes={4} />
      ) : !enLigne ? (
        <EmptyState
          icone="server"
          titre="Ce serveur ne donne pas signe de vie."
          aide="Vérifie qu’il est démarré, ou préviens un administrateur."
        />
      ) : (
        // Personne ne regardait : le serveur envoie ses lignes à son prochain passage (5 s au plus).
        <div className={styles.attente}>
          <span className="spin" aria-hidden /> Les lignes arrivent dans quelques secondes.
        </div>
      ),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [!recue, enLigne],
  );

  return (
    <div className={`page ${styles.page}`} data-choix={!!choix}>
      <PageHeader
        titre="Console"
        sousTitre={
          <span className={styles.sousTitre}>
            <b>Serveur {libelleServeur(serveur.id)}</b>
            {presence.etat?.version && <span className="max-md:hidden"> · {presence.etat.version}</span>}
            {demarreA && ` · démarré depuis ${duree(Date.now() - demarreA)}`}
          </span>
        }
        actions={
          <>
            {choix}
            <Button icone="history" onClick={() => setVolet(true)}>
              <span className="max-md:sr-only">Commandes envoyées</span>
            </Button>
          </>
        }
      />
      <BandeauEtat presence={presence} coupe={!!erreur} />
      <section className={`card ${styles.cadre}`} aria-label={`Console du serveur ${libelleServeur(serveur.id)}`}>
        <Terminal lignes={lignes} bandeau={bandeau} vide={vide} />
        {peutEnvoyer ? (
          <Saisie
            ref={saisie}
            serveur={serveur.id}
            enLigne={enLigne}
            coupe={!!erreur}
            commandes={serveur.commandes}
            occupe={envoi.occupe}
            envoyer={envoi.envoyer}
            dernier={envoi.dernier}
            issue={envoi.issue}
          />
        ) : (
          <SansEnvoi raison={peut('console.executer') ? raison : null} />
        )}
      </section>
      <Envoyees
        ouvert={volet}
        onFermer={() => setVolet(false)}
        serveur={serveur.id}
        historique={envoi.historique}
        onReprendre={
          peutEnvoyer && enLigne
            ? (c) => {
                setVolet(false);
                // Une fois le volet fermé et son focus rendu.
                window.setTimeout(() => saisie.current?.remplir(c));
              }
            : undefined
        }
      />
    </div>
  );
}

/** À la place du champ : ce qui manque pour envoyer, et le bouton qui le règle. */
function SansEnvoi({ raison }: { raison: RaisonDoubleAuth | null }) {
  const router = useRouter();
  const qc = useQueryClient();
  return (
    <div className={styles.sansEnvoi}>
      <Icone nom="lock" taille={16} />
      <span>
        {raison === 'a_activer'
          ? 'Active la double authentification pour envoyer des commandes.'
          : raison === 'a_refaire'
            ? 'Reconnecte-toi avec ton code à six chiffres pour envoyer des commandes.'
            : 'Lecture seule : ton grade n’envoie pas de commande.'}
      </span>
      {raison === 'a_activer' && (
        <ButtonLink href="/settings" variante="primary">
          Activer
        </ButtonLink>
      )}
      {raison === 'a_refaire' && (
        <Button
          variante="primary"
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
  );
}

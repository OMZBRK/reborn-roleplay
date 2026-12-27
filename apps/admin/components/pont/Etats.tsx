'use client';

import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useRouter, useSearchParams } from 'next/navigation';
import { useEffect, useMemo, useRef, type ReactNode } from 'react';
import { nomCourt, type RaisonDoubleAuth } from '@/components/console/types';
import { demanderSortie, gardeArmee } from '@/components/contenu/garde-sortie';
import { Button, ButtonLink } from '@/components/ui/Button';
import { PageHeader } from '@/components/ui/PageHeader';
import { Callout, Chargement, EmptyState, ErrorState, messageErreur } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { ApiError, api, fermerSession } from '@/lib/api';
import { duree } from '@/lib/format';
import styles from './pont.module.css';
import type { ListeServeurs, Presence, ReponsePont, ServeurPont } from './types';
import { cleModule } from './usePont';

/** États communs aux pages du pont : quel serveur, joignable ou non, et ce qui manque pour agir. */

const ORDRE = ['dev', 'build', 'prod'];
const rang = (id: string) => (ORDRE.indexOf(id) + 1 || ORDRE.length + 1);

/** Le serveur se relève chaque seconde de jeu : même à 5 images par seconde, le retard reste en dessous. */
export const RETARD_FIGE_MS = 5_000;

/** « 8 s », « 4 min ». */
export const dureeCourte = (ms: number) => (ms < 60_000 ? `${Math.max(0, Math.floor(ms / 1_000))} s` : duree(ms));

/** Change l'adresse sur place. `garder` : une saisie reste en cours, l'étape posée par la garde de sortie aussi. */
export function ecrireAdresse(cle: string, valeur: string, garder: boolean) {
  const u = new URL(window.location.href);
  u.searchParams.set(cle, valeur);
  window.history.replaceState(garder && gardeArmee() ? { garde: true } : null, '', u);
}

export interface PageServeur {
  serveur: ServeurPont;
  raison: RaisonDoubleAuth | null;
  /** Le sélecteur, `false` s'il n'y a qu'un serveur. */
  choix: ReactNode;
}

/** Une page qui montre un serveur à la fois, choisi en tête (`?serveur=dev`). */
export function ParServeur({
  module,
  titre,
  page: Page,
}: {
  module: string;
  titre: string;
  page: (p: PageServeur) => ReactNode;
}) {
  const params = useSearchParams();
  const { data, error, refetch } = useQuery({
    queryKey: cleModule(module),
    queryFn: () => api<ListeServeurs>(`/admin/${module}`),
    refetchInterval: 10_000,
    staleTime: 0,
  });

  const serveurs = useMemo(
    () => [...(data?.serveurs ?? [])].sort((a, b) => rang(a.id) - rang(b.id) || a.id.localeCompare(b.id)),
    [data],
  );
  // Sans choix : le premier serveur en ligne qui a ce module, et on n'en bouge plus.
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
        <PageHeader titre={titre} />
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
    <Page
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

/** Où en est la liaison avec ce serveur, d'après la dernière réponse, sinon la liste. */
export function useLiaison(module: string, serveur: ServeurPont, reponse: ReponsePont | null, erreur: unknown) {
  const qc = useQueryClient();
  const presence: Presence = reponse ?? serveur;
  const { enLigne } = presence;
  // Le serveur vient de tomber ou de revenir : le sélecteur le montre tout de suite.
  useEffect(() => {
    if (enLigne !== serveur.enLigne) void qc.invalidateQueries({ queryKey: cleModule(module), exact: true });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [enLigne]);
  /** Rien ne peut partir. */
  const ferme = !enLigne || !!erreur;
  /** Le jeu ne tourne plus, alors que RebornConsole, sur son fil à part, répond toujours. */
  const retardMs = !ferme && reponse && reponse.retardMs >= RETARD_FIGE_MS ? reponse.retardMs : null;
  return { presence, ferme, retardMs };
}

/** Connexion perdue, serveur hors ligne ou jeu figé : un bandeau, rien quand tout va bien. */
export function AvisLiaison({
  presence,
  retardMs,
  erreur,
  connu,
  onReessayer,
}: {
  presence: Presence;
  retardMs: number | null;
  erreur: unknown;
  /** Un état est à l'écran. */
  connu: boolean;
  onReessayer: () => void;
}) {
  // Une panne est retentée toute seule ; un refus (grade changé, serveur retiré) dit pourquoi.
  const refus = erreur instanceof ApiError && erreur.status >= 400 && erreur.status < 500;
  const depuisMs = presence.derniereNouvelle === null ? null : Date.now() - presence.derniereNouvelle;
  return (
    <>
      {erreur ? (
        <Callout ton="attention" icone={refus ? 'lock' : 'wifi-off'}>
          <div className="flex flex-wrap items-center gap-3">
            <span>
              {refus ? messageErreur(erreur) : 'Connexion perdue, nouvel essai en cours.'}
              {connu && ' Ce que tu vois n’est plus à jour.'}
            </span>
            <Button taille="sm" onClick={onReessayer}>
              Réessayer
            </Button>
          </div>
        </Callout>
      ) : (
        connu &&
        !presence.enLigne && (
          <Callout ton="attention" icone="server">
            Serveur hors ligne{depuisMs && depuisMs >= 60_000 ? ` depuis ${duree(depuisMs)}` : ''}. C’est son dernier
            état connu : rien ne peut lui être envoyé.
          </Callout>
        )
      )}
      {retardMs !== null && (
        <Callout ton="attention" icone="server">
          Le jeu ne répond plus depuis {dureeCourte(retardMs)} sur ce serveur : il est figé ou très ralenti.
          {connu && ' Ce que tu vois date d’avant.'} Un ordre envoyé maintenant risque de ne pas passer.
        </Callout>
      )}
    </>
  );
}

const AVEC_LE_COEUR = 'Il faut mettre ShinobiCore à jour, puis redémarrer le serveur.';

const MODULES = {
  creatures: {
    icone: 'paw-print',
    absent: 'Créatures n’est pas installé sur ce serveur.',
    aide: 'Il faut y poser le plugin ShinobiCreatures, puis redémarrer le serveur.',
    sujet: 'des créatures',
    arrive: 'Les créatures arrivent',
  },
  carte: {
    icone: 'map',
    absent: 'Ce serveur ne sait pas encore dessiner sa carte.',
    aide: 'Il faut mettre RebornConsole à jour, puis redémarrer le serveur.',
    sujet: 'de la carte',
    arrive: 'La carte arrive',
  },
  meteo: {
    icone: 'cloud-rain',
    absent: 'La météo ne se règle pas encore d’ici sur ce serveur.',
    aide: AVEC_LE_COEUR,
    sujet: 'de la météo',
    arrive: 'La météo arrive',
  },
  lumieres: {
    icone: 'lightbulb',
    absent: 'Les lumières ne se posent pas encore d’ici sur ce serveur.',
    aide: AVEC_LE_COEUR,
    sujet: 'des lumières',
    arrive: 'Les lumières arrivent',
  },
} as const;

/** Rien à montrer pour ce module : pas installé, trop ancien, hors ligne, ou l'état est en route. */
export function SansEtat({
  module,
  presence,
  children,
}: {
  module: keyof typeof MODULES;
  presence: Presence;
  /** Un geste possible sans attendre l'état. */
  children?: ReactNode;
}) {
  const { icone, absent, aide, sujet, arrive } = MODULES[module];
  if (presence.installation === 'absent') {
    return <EmptyState icone={icone} titre={absent} aide={aide} />;
  }
  if (presence.installation === 'console_ancienne') {
    return (
      <EmptyState
        icone="refresh-cw"
        titre="RebornConsole est à mettre à jour sur ce serveur."
        aide={`Sa version ne sait pas encore parler ${sujet} au panel.`}
      />
    );
  }
  if (!presence.enLigne) {
    return (
      <EmptyState
        icone="server"
        titre="Ce serveur ne donne pas signe de vie."
        aide="Vérifie qu’il est démarré, ou préviens un administrateur."
      />
    );
  }
  // Personne ne regardait : le serveur envoie son état à son prochain passage (5 s au plus).
  return (
    <div className={styles.attente} role="status">
      <span className="spin" aria-hidden /> {arrive} dans quelques secondes.
      {children}
    </div>
  );
}

/** Ce qui manque à cette session pour agir, et le bouton qui le règle. */
export function SansDoubleAuth({ raison, geste }: { raison: RaisonDoubleAuth; geste: string }) {
  const router = useRouter();
  const qc = useQueryClient();
  return (
    <Callout ton="neutre" icone="lock">
      <div className="flex flex-wrap items-center gap-3">
        <span>
          {raison === 'a_activer'
            ? `Active la double authentification pour ${geste}.`
            : `Reconnecte-toi avec ton code à six chiffres pour ${geste}.`}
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

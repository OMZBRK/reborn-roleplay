'use client';

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import Link from 'next/link';
import { use, useRef } from 'react';
import { toast } from 'sonner';
import { PriseEnCharge, invaliderApresPrise, usePrise } from '@/components/AssignmentBlock';
import { ChatPanel, type ChatPanelRef } from '@/components/ChatPanel';
import { Garde } from '@/components/Garde';
import { MCAvatar } from '@/components/MCAvatar';
import { FicheEnAttente, FicheErreur, Infos } from '@/components/listes/Fiche';
import { BadgeStatut } from '@/components/ui/Badge';
import { Button, ButtonLink } from '@/components/ui/Button';
import { Card, ListeKV } from '@/components/ui/Card';
import { GradeBadge } from '@/components/ui/GradeBadge';
import { Kbd } from '@/components/ui/Kbd';
import { MenuPlus } from '@/components/ui/Menu';
import { LienRetour } from '@/components/ui/PageHeader';
import { messageErreur } from '@/components/ui/States';
import { useTicketsOuverts } from '@/lib/a-traiter';
import { api } from '@/lib/api';
import { useDroits } from '@/lib/droits';
import { dateHeure, ilYa } from '@/lib/format';
import { LIBELLE_CATEGORIE_TICKET_LONG } from '@/lib/libelles';
import { preferences } from '@/lib/preferences';
import { useRaccourcis } from '@/lib/raccourcis';
import { STATUT_TICKET } from '@/lib/statuts';
import type { TicketDetail, TicketStatus } from '@/lib/types';

/**
 * Fiche ticket : le statut en tête et ses actions, la conversation pleine hauteur avec la
 * réponse en bas (« / » ouvre les réponses types, Ctrl + Entrée envoie,
 * Ctrl + Maj + Entrée envoie et résout), et à droite qui l'a pris et le
 * joueur. La première réponse prend le ticket (préférence « Prendre
 * automatiquement »). Une fois résolu, « Ticket suivant » enchaîne.
 */
export default function FicheTicketPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  return (
    <Garde capacites={['tickets.traiter', 'tickets.bug']}>
      <Fiche id={id} />
    </Garde>
  );
}

function Fiche({ id }: { id: string }) {
  const qc = useQueryClient();
  const { moi, peut } = useDroits();
  const chat = useRef<ChatPanelRef>(null);

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['admin', 'tickets', id],
    queryFn: () => api<TicketDetail>(`/admin/tickets/${id}`),
    refetchInterval: 10_000,
  });

  const statut = useMutation({
    mutationFn: ({ s }: { s: TicketStatus; avant?: TicketStatus }) =>
      api(`/admin/tickets/${id}`, { method: 'PATCH', body: { status: s } }),
    onSuccess: (_d, { s, avant }) => {
      invaliderApresPrise(qc, 'tickets', id);
      const messages: Record<TicketStatus, string> = {
        OPEN: 'Ticket rouvert',
        IN_PROGRESS: 'Ticket en cours',
        RESOLVED: 'Ticket résolu',
        CLOSED: 'Ticket fermé',
      };
      toast.success(
        messages[s],
        avant && { action: { label: 'Annuler', onClick: () => statut.mutate({ s: avant }) } },
      );
    },
    onError: (e) => toast.error('Statut non changé', { description: messageErreur(e) }),
  });

  const { prendre } = usePrise('tickets', id, { statutTicket: data?.status });
  const file = useTicketsOuverts(true).data?.items ?? [];

  useRaccourcis(
    [
      { touche: 'r', action: () => chat.current?.repondre() },
      {
        touche: 'p',
        action: () => {
          if (data && !data.assignee && (data.status === 'OPEN' || data.status === 'IN_PROGRESS')) {
            prendre.mutate(false);
          }
        },
      },
    ],
    !!data,
  );

  const retour = { href: '/tickets', label: 'Tickets' };
  if (isLoading) return <FicheEnAttente retour={retour} />;
  // Un rafraîchissement raté ne ferme pas la fiche (réponse en cours de frappe).
  if (!data) {
    return (
      <FicheErreur
        retour={retour}
        introuvable="Ticket introuvable."
        erreur={error}
        onReessayer={() => void refetch()}
      />
    );
  }

  const ferme = data.status === 'CLOSED';
  const clos = data.status === 'CLOSED' || data.status === 'RESOLVED';
  const passer = (s: TicketStatus) => statut.mutate({ s, avant: data.status });
  // Après celui-ci : le plus ancien ticket sans personne, sinon le plus ancien des miens.
  const autres = file.filter((t) => t.id !== id).sort((a, b) => a.createdAt.localeCompare(b.createdAt));
  const suivant = autres.find((t) => !t.assignee) ?? autres.find((t) => moi && t.assignee?.id === moi.id);

  /** Première réponse : prend le ticket s'il n'est à personne, et le passe en cours. */
  async function avantEnvoi() {
    if (!data || !preferences().priseAuto) return;
    if (!data.assignee && !clos) {
      try {
        await api(`/admin/tickets/${id}/assign`, { method: 'POST', body: { force: false } });
      } catch {
        /* déjà pris entre-temps : la réponse part quand même */
      }
    }
    if (data.status === 'OPEN') {
      await api(`/admin/tickets/${id}`, { method: 'PATCH', body: { status: 'IN_PROGRESS' } });
    }
    invaliderApresPrise(qc, 'tickets', id);
  }

  async function resoudre() {
    await api(`/admin/tickets/${id}`, { method: 'PATCH', body: { status: 'RESOLVED' } });
    invaliderApresPrise(qc, 'tickets', id);
  }

  return (
    <div className="page">
      <header className="ph">
        <div className="min-w-0 flex-1">
          <LienRetour href="/tickets">Tickets</LienRetour>
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <h1 className="ph-title [overflow-wrap:anywhere]">{data.subject}</h1>
            <BadgeStatut statut={STATUT_TICKET[data.status]} />
          </div>
          <div className="ph-sub">
            <Infos>
              <span>{LIBELLE_CATEGORIE_TICKET_LONG[data.category]}</span>
              <span title={dateHeure(data.createdAt)}>
                ouvert {ilYa(data.createdAt)} par <b>{data.user.minecraftUsername}</b>
              </span>
              {data.discordThreadId && <span>fil Discord lié</span>}
            </Infos>
          </div>
        </div>
        <div className="ph-act">
          {clos && suivant && <ButtonLink href={`/tickets/${suivant.id}`}>Ticket suivant</ButtonLink>}
          {ferme ? (
            <Button onClick={() => passer('OPEN')} enCours={statut.isPending} icone="rotate-ccw">
              Rouvrir le ticket
            </Button>
          ) : (
            <>
              {data.status === 'RESOLVED' ? (
                <Button onClick={() => passer('IN_PROGRESS')} enCours={statut.isPending} icone="rotate-ccw">
                  Remettre en cours
                </Button>
              ) : (
                <Button onClick={() => passer('RESOLVED')} enCours={statut.isPending} icone="check">
                  Marquer résolu
                </Button>
              )}
              <MenuPlus
                label="Autres actions sur le ticket"
                entrees={[
                  ...(data.status === 'OPEN'
                    ? [{ cle: 'encours', label: 'Passer en cours', icone: 'clock' as const, onClick: () => passer('IN_PROGRESS') }]
                    : []),
                  { cle: 'fermer', label: 'Fermer le ticket', icone: 'lock', onClick: () => passer('CLOSED') },
                ]}
              />
            </>
          )}
        </div>
      </header>

      <div className="split">
        <section
          className="card flex flex-col max-lg:[&_.hints]:hidden max-md:max-h-[calc(100dvh-140px)] md:h-[calc(100dvh-190px)] md:min-h-[440px]"
          aria-label="Conversation"
        >
          <ChatPanel
            key={data.id}
            ref={chat}
            endpoint={`/admin/tickets/${data.id}/messages`}
            queryKey={['admin', 'tickets', data.id]}
            messages={data.messages}
            canSend={!ferme}
            playerUuid={data.user.minecraftUuid}
            playerName={data.user.minecraftUsername}
            roleJoueur="Joueur"
            reponsesTypes
            avantEnvoi={avantEnvoi}
            resoudre={data.status !== 'RESOLVED' ? resoudre : undefined}
            emptyLabel={`Aucun message : réponds à ${data.user.minecraftUsername} ci-dessous.`}
            closedLabel="Ce ticket est fermé. Rouvre-le pour répondre."
          />
        </section>

        <aside className="stack">
          <Card titre="Prise en charge">
            <PriseEnCharge
              genre="tickets"
              id={data.id}
              assignee={data.assignee}
              statutTicket={data.status}
              ferme={clos}
            />
            {moi && data.assignee && data.assignee.id !== moi.id && !clos && (
              <p className="help mt-2">Tu peux quand même répondre.</p>
            )}
          </Card>

          <Card titre="Joueur">
            <div className="flex items-center gap-3">
              <MCAvatar uuid={data.user.minecraftUuid} size={36} />
              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
                  <span className="truncate font-medium text-fg">{data.user.minecraftUsername}</span>
                  <GradeBadge role={data.user.role} />
                </div>
                {data.user.discordUsername && (
                  <div className="truncate text-[13px] text-fg-3">@{data.user.discordUsername}</div>
                )}
              </div>
              {peut('joueurs.voir') && (
                <Link href={`/players/${data.user.id}`} className="mot">
                  Fiche
                </Link>
              )}
            </div>
          </Card>

          <Card titre="Dates">
            <ListeKV
              largeur={96}
              lignes={[
                { cle: 'ouvert', label: 'Ouvert le', valeur: dateHeure(data.createdAt) },
                { cle: 'maj', label: 'Activité', valeur: <span title={dateHeure(data.updatedAt)}>{ilYa(data.updatedAt)}</span> },
              ]}
            />
          </Card>
          <div className="hints px-1 max-lg:hidden">
            <Kbd>R</Kbd> répondre · {!data.assignee && !clos && (
              <>
                <Kbd>P</Kbd> prendre ·{' '}
              </>
            )}
            <Kbd>/</Kbd> réponses types
          </div>
        </aside>
      </div>
    </div>
  );
}

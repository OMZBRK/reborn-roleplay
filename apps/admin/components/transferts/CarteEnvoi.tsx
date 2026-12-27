'use client';

import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { toast } from 'sonner';
import { taille } from '@/components/files/outils';
import { MCAvatar } from '@/components/MCAvatar';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { useConfirm } from '@/components/ui/Dialog';
import { GradeBadge } from '@/components/ui/GradeBadge';
import { Icone } from '@/components/ui/Icone';
import { messageErreur } from '@/components/ui/States';
import { api, apiBlob } from '@/lib/api';
import { useDroits } from '@/lib/droits';
import { dateHeure, duree, ilYa, pluriel } from '@/lib/format';
import {
  CLE_TRANSFERTS,
  FINS,
  estJar,
  nommer,
  poids,
  type Envoi,
  type FichierEnvoye,
  type Onglet,
  type Personne,
  type Transferts,
} from './types';

const JOUR_MS = 24 * 3_600_000;

function enregistrer(contenu: Blob, nom: string) {
  const url = URL.createObjectURL(contenu);
  Object.assign(document.createElement('a'), { href: url, download: nom }).click();
  // Un iPhone demande d'abord s'il faut télécharger : l'adresse doit encore exister à sa réponse.
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}

/** Un envoi : qui, quoi, jusqu'à quand, et ce qu'il me reste à faire. « Tous » surveille, sans télécharger. */
export function CarteEnvoi({ envoi: e, vue, maintenant }: { envoi: Envoi; vue: Onglet; maintenant: number }) {
  const qc = useQueryClient();
  const { confirmer } = useConfirm();
  const { moi } = useDroits();
  const [enTelechargement, setEnTelechargement] = useState<string | null>(null);
  /** Pris depuis l'ouverture de la page : l'API ne suit pas un envoi à toute l'équipe. */
  const [pris, setPris] = useState<string[]>([]);
  /** Plusieurs téléchargements pour un seul clic : le navigateur peut demander la permission, ou les bloquer. */
  const [enSerie, setEnSerie] = useState(false);

  const dispo = e.etat === 'DISPONIBLE';
  const telechargeable = dispo && vue !== 'tous';
  const telecharges = e.moi?.telecharges ?? pris;
  const restants = e.fichiers.filter((f) => !telecharges.includes(f.id));
  const reste = restants.length;
  const relire = () => qc.invalidateQueries({ queryKey: CLE_TRANSFERTS });

  const agir = useMutation({
    mutationFn: (geste: 'confirmer' | 'retirer') =>
      geste === 'confirmer'
        ? api(`/admin/transferts/${e.id}/confirmer`, { method: 'POST' })
        : api(`/admin/transferts/${e.id}`, { method: 'DELETE' }),
    onSuccess: (_, geste) => toast.success(geste === 'confirmer' ? 'C’est noté, merci' : 'Envoi retiré'),
    onError: (err) => toast.error('Impossible', { description: messageErreur(err) }),
    onSettled: relire,
  });

  async function telecharger(f: FichierEnvoye): Promise<boolean> {
    setEnTelechargement(f.id);
    try {
      enregistrer(await apiBlob(`/admin/transferts/${e.id}/fichiers/${f.id}`), f.nom);
      // Noté ici tout de suite ; la prochaine lecture dira ce que l'API a retenu.
      setPris((l) => [...l, f.id]);
      qc.setQueryData<Transferts>(CLE_TRANSFERTS, (d) =>
        d && {
          ...d,
          recus: d.recus.map((x) =>
            x.id === e.id && x.moi && !x.moi.telecharges.includes(f.id)
              ? { ...x, moi: { ...x.moi, telecharges: [...x.moi.telecharges, f.id] } }
              : x,
          ),
        },
      );
      return true;
    } catch (err) {
      toast.error('Téléchargement impossible', { description: `${f.nom} : ${messageErreur(err)}` });
      void relire();
      return false;
    } finally {
      setEnTelechargement(null);
    }
  }

  /** Un par un, dans l'ordre. Après une coupure, seulement ce qui manque. */
  async function toutTelecharger() {
    const suite = reste > 0 ? restants : e.fichiers;
    setEnSerie(suite.length > 1);
    for (const f of suite) if (!(await telecharger(f))) return;
  }

  async function recuperer() {
    const n = e.fichiers.length;
    const dernier = e.destinataires.every((d) => d.confirmeLe || !d.actif || d.id === moi?.id);
    const quand = dernier ? 'tout de suite' : 'quand tout le monde aura confirmé';
    const oui = await confirmer({
      titre: 'Tout est bien enregistré ?',
      message:
        n > 1
          ? `Vérifie que ces ${n} fichiers sont bien dans tes téléchargements. Ils seront effacés du panel ${quand}.`
          : `Vérifie que ce fichier est bien dans tes téléchargements. Il sera effacé du panel ${quand}.`,
      contenu: (
        <ul className="text-fg [overflow-wrap:anywhere]">
          {e.fichiers.map((f) => (
            <li key={f.id} className="border-b border-line py-1.5 last:border-0">
              {f.nom}
            </li>
          ))}
        </ul>
      ),
      confirmer: 'J’ai tout récupéré',
    });
    if (oui) agir.mutate('confirmer');
  }

  async function retirer() {
    const oui = await confirmer({
      titre: 'Retirer cet envoi ?',
      message: 'Les fichiers seront effacés tout de suite, pour tout le monde.',
      confirmer: 'Retirer',
      danger: true,
    });
    if (oui) agir.mutate('retirer');
  }

  return (
    <li className="card px-4 py-4 sm:px-5">
      <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
        {vue === 'envoyes' ? (
          <h3 className="min-w-0 font-semibold text-fg">
            Pour {e.equipe ? 'toute l’équipe' : nommer(e.destinataires)}
          </h3>
        ) : (
          <>
            <Visage p={e.expediteur} taille={28} />
            <h3 className="min-w-0 truncate font-semibold text-fg">{e.expediteur.pseudo}</h3>
            <GradeBadge role={e.expediteur.grade} />
          </>
        )}
        {e.envoyeLe && (
          <span className="text-[13px] text-fg-3" title={dateHeure(e.envoyeLe)}>
            {ilYa(e.envoyeLe)}
            {e.equipe && vue !== 'envoyes' && ' · à toute l’équipe'}
          </span>
        )}
        <span className="sm:ml-auto">
          <Echeance e={e} maintenant={maintenant} />
        </span>
      </div>

      {e.message && <p className="mt-3 max-w-[72ch] whitespace-pre-wrap [overflow-wrap:anywhere]">{e.message}</p>}

      <ul className="mt-3 border-t border-line">
        {e.fichiers.map((f) => (
          <li key={f.id} className="flex min-h-13 items-center gap-3 border-b border-line py-2">
            <Icone nom="file-text" className="flex-none text-fg-3" />
            <span className="min-w-0 flex-1 leading-[1.35]">
              <span className={`block [overflow-wrap:anywhere] ${dispo ? 'text-fg' : 'text-fg-2'}`}>{f.nom}</span>
              <span className="tabular text-[13px] text-fg-3">
                {taille(f.taille)}
                {telecharges.includes(f.id) && ' · téléchargé'}
              </span>
            </span>
            {telechargeable && (
              <Button
                taille="sm"
                icone="download"
                enCours={enTelechargement === f.id}
                disabled={enTelechargement !== null}
                aria-label={`Télécharger ${f.nom}`}
                onClick={() => void telecharger(f)}
              >
                <span className="max-sm:hidden">Télécharger</span>
              </Button>
            )}
          </li>
        ))}
      </ul>

      {telechargeable && vue === 'recus' && e.fichiers.some((f) => estJar(f.nom)) && (
        <p className="help mt-3 flex gap-2">
          <Icone nom="triangle-alert" taille={16} className="mt-0.5 flex-none text-warning" />
          Un .jar est un programme : ne l’installe que si tu l’attendais.
        </p>
      )}

      {vue !== 'recus' && !e.equipe && (
        <ul className="mt-3 flex flex-wrap gap-x-6 gap-y-2" aria-label="Destinataires">
          {e.destinataires.map((d) => (
            <li key={d.id} className="flex items-center gap-2">
              <Visage p={d} taille={22} />
              <span className="text-fg">{d.pseudo}</span>
              {d.confirmeLe ? (
                <Badge ton="succes" title={dateHeure(d.confirmeLe)}>
                  récupéré
                </Badge>
              ) : dispo && !d.actif ? (
                <Badge ton="neutre">n’est plus dans l’équipe</Badge>
              ) : d.telechargeLe ? (
                <Badge ton="info" title={dateHeure(d.telechargeLe)}>
                  téléchargé
                </Badge>
              ) : (
                <Badge ton="vide">{dispo ? 'en attente' : 'pas récupéré'}</Badge>
              )}
            </li>
          ))}
        </ul>
      )}

      {dispo && (
        <div className="mt-4 flex flex-wrap items-center gap-x-4 gap-y-3 empty:hidden">
          {vue === 'recus' && e.fichiers.length > 1 && (
            <Button
              icone="download"
              className="max-sm:w-full"
              disabled={enTelechargement !== null}
              onClick={() => void toutTelecharger()}
            >
              {reste > 0 && reste < e.fichiers.length
                ? `Télécharger le reste (${reste})`
                : `Tout télécharger (${taille(poids(e.fichiers))})`}
            </Button>
          )}
          {vue === 'recus' &&
            e.moi &&
            (e.moi.confirmeLe ? (
              <Badge ton="succes">Tu as tout récupéré {ilYa(e.moi.confirmeLe)}</Badge>
            ) : (
              <>
                <Button
                  variante="primary"
                  icone="check"
                  className="max-sm:w-full"
                  enCours={agir.isPending}
                  disabled={reste > 0}
                  onClick={() => void recuperer()}
                >
                  J’ai tout récupéré
                </Button>
                <span className="help">
                  {reste > 0
                    ? `Encore ${pluriel(reste, 'fichier')} à télécharger avant de confirmer.`
                    : `Vérifie qu’${e.fichiers.length > 1 ? 'ils s’ouvrent' : 'il s’ouvre'} bien, puis confirme.`}
                </span>
              </>
            ))}
          {vue === 'recus' && e.equipe && <span className="help">Rien à confirmer.</span>}
          {enSerie && (
            <p className="help w-full">
              Si ton navigateur demande l’autorisation de télécharger plusieurs fichiers, accepte.
            </p>
          )}
          {vue !== 'recus' && (
            <Button
              variante="danger"
              icone="trash-2"
              className="max-sm:w-full"
              enCours={agir.isPending}
              onClick={() => void retirer()}
            >
              Retirer
            </Button>
          )}
        </div>
      )}

      {telechargeable && e.fichiers.some((f) => f.sha256) && (
        <details className="mt-3 text-[13px] text-fg-3">
          <summary className="cible w-fit cursor-pointer hover:text-fg-2">Empreintes SHA-256</summary>
          <p className="mt-2">Elles prouvent qu’un fichier est arrivé intact.</p>
          <ul>
            {e.fichiers.map((f) => (
              <li key={f.id} className="mt-2">
                {f.nom}
                <code className="mono block break-all text-fg-2">{f.sha256}</code>
              </li>
            ))}
          </ul>
        </details>
      )}
    </li>
  );
}

export function Visage({ p, taille: t }: { p: Personne; taille: number }) {
  return <MCAvatar uuid={p.uuid ?? p.pseudo} size={t} />;
}

/** « expire dans 5 j 3 h », ambre le dernier jour ; ensuite, comment ça s'est fini. */
function Echeance({ e, maintenant }: { e: Envoi; maintenant: number }) {
  if (e.etat === 'EFFACE') {
    return (
      <Badge ton={e.fin === 'RECUPERE' ? 'succes' : 'neutre'} title={e.effaceLe ? dateHeure(e.effaceLe) : undefined}>
        {e.fin ? FINS[e.fin] : 'Effacé'}
        {e.effaceLe && `, effacé ${ilYa(e.effaceLe)}`}
      </Badge>
    );
  }
  if (!e.expireLe) return null;
  const ms = Date.parse(e.expireLe) - maintenant;
  return (
    <Badge ton={ms < JOUR_MS ? 'attention' : 'neutre'} title={dateHeure(e.expireLe)}>
      {ms > 0 ? `expire dans ${duree(ms)}` : 'expiré, bientôt effacé'}
    </Badge>
  );
}

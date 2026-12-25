'use client';

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useMemo, useState } from 'react';
import { toast } from 'sonner';
import { DiscordPreview } from '@/components/DiscordPreview';
import { Garde } from '@/components/Garde';
import { useGardeSortie } from '@/components/contenu/garde-sortie';
import { BlocCarte } from '@/components/discord/BlocCarte';
import { Historique, STATUT_ANNONCE } from '@/components/discord/Historique';
import {
  TITRE_BLOC,
  erreurAnnonce,
  nouveauBloc,
  versApi,
  versEditeur,
  type BlocEd,
  type TypeBloc,
} from '@/components/discord/editeur';
import { Badge } from '@/components/ui/Badge';
import { Button, ButtonLink, Mot } from '@/components/ui/Button';
import { Card } from '@/components/ui/Card';
import { Dialog, useConfirm } from '@/components/ui/Dialog';
import { Icone } from '@/components/ui/Icone';
import { PageHeader } from '@/components/ui/PageHeader';
import { Segmented } from '@/components/ui/Tabs';
import {
  CANAL_LIBELLE,
  CANAL_PING,
  CANAL_SALON,
  CANAUX,
  COULEURS,
  LIMITE_IMAGES,
  LIMITE_TEXTE,
  MAX_IMAGE_OCTETS,
  createMessage,
  ligneACompleter,
  listMessages,
  modeles,
  removeMessage,
  updateMessage,
  uploadMedia,
  type ActionMessage,
  type Canal,
  type Modele,
  type PingOption,
  type StaffDiscordMessage,
} from '@/lib/discord';
import { defilement } from '@/lib/defilement';
import { useDroits } from '@/lib/droits';

/**
 * Annonces Discord : rédiger, voir l'aperçu et publier les messages du bot sur
 * le Discord staff. Un message publié se modifie sur place ou se retire. Un
 * builder (discord.build) ne voit que build-updates, sans mention ; l'API
 * applique la même limite.
 */
export default function DiscordPage() {
  return (
    <Garde capacites={['discord.publier', 'discord.build']}>
      <Annonces />
    </Garde>
  );
}

function Annonces() {
  const qc = useQueryClient();
  const { confirmer } = useConfirm();
  const { peut } = useDroits();
  const tousSalons = peut('discord.publier');
  const canaux: readonly Canal[] = tousSalons ? CANAUX : ['build-updates'];
  const modelesPermis = useMemo(() => modeles().filter((m) => tousSalons || m.canal === 'build-updates'), [tousSalons]);
  const depart = modelesPermis[0]!;

  // ── État de l'éditeur ──
  const [editId, setEditId] = useState<string | null>(null);
  const [statut, setStatut] = useState<StaffDiscordMessage['statut'] | null>(null);
  const [discordUrl, setDiscordUrl] = useState<string | null>(null);
  const [canal, setCanal] = useState<Canal>(depart.canal);
  const [couleur, setCouleur] = useState(depart.couleur);
  const [ping, setPing] = useState<PingOption>('aucun');
  const [blocs, setBlocs] = useState<BlocEd[]>(() => versEditeur(depart.blocs));
  const [medias, setMedias] = useState<Record<string, string>>({});
  const [modifie, setModifie] = useState(false);
  const [confirmPublier, setConfirmPublier] = useState(false);
  /** Sous 1024 px, l'un ou l'autre ; au-dessus, les deux côte à côte. */
  const [vue, setVue] = useState<'rediger' | 'apercu'>('rediger');
  useGardeSortie(modifie);

  const blocsApi = useMemo(() => versApi(blocs), [blocs]);
  const nbTexte = blocsApi.reduce((n, b) => n + (b.texte?.length ?? 0), 0);
  const nbImages = blocsApi.reduce((n, b) => n + (b.images?.length ?? 0), 0);
  const publie = statut === 'publie';
  const aCompleter = ligneACompleter(blocsApi);
  const optionPing = CANAL_PING[canal];

  const historique = useQuery({
    queryKey: ['admin', 'discord', 'messages'],
    queryFn: () => listMessages(),
    refetchInterval: 30_000,
  });

  /** Demande avant d'écraser un texte modifié et pas enregistré. */
  async function peutRemplacer(par: string): Promise<boolean> {
    if (!modifie || !blocsApi.some((b) => b.texte?.trim() || b.images?.length)) return true;
    return confirmer({
      titre: `Remplacer le contenu par ${par} ?`,
      message: 'Le texte et les images en cours d’écriture sont remplacés.',
      confirmer: 'Remplacer',
    });
  }

  async function charger(m: StaffDiscordMessage) {
    if (!(await peutRemplacer(`« ${m.titre} »`))) return;
    setEditId(m.id);
    setStatut(m.statut);
    setDiscordUrl(m.discordUrl);
    setCanal(m.canal);
    setCouleur(m.couleur);
    setPing(m.ping);
    setBlocs(versEditeur(m.blocs));
    setMedias((prev) => ({ ...prev, ...m.medias }));
    setModifie(false);
    setVue('rediger');
    window.scrollTo({ top: 0, behavior: defilement() });
  }

  function nouveau() {
    setEditId(null);
    setStatut(null);
    setDiscordUrl(null);
    setPing('aucun');
  }

  async function appliquerModele(mod: Modele) {
    if (!(await peutRemplacer(`le modèle « ${mod.nom} »`))) return;
    nouveau();
    setCanal(mod.canal);
    setCouleur(mod.couleur);
    setBlocs(versEditeur(mod.blocs));
    setModifie(false);
  }

  const erreur = (err: unknown) => {
    const e = erreurAnnonce(err);
    toast.error(e.titre, { description: e.details });
  };

  const sauver = useMutation({
    mutationFn: (action: ActionMessage) => {
      const input = { canal, couleur, blocs: blocsApi, ping, action };
      return editId ? updateMessage(editId, input) : createMessage(input);
    },
    onSuccess: (m, action) => {
      qc.invalidateQueries({ queryKey: ['admin', 'discord', 'messages'] });
      setEditId(m.id);
      setStatut(m.statut);
      setDiscordUrl(m.discordUrl);
      setMedias((prev) => ({ ...prev, ...m.medias }));
      // L'aperçu d'un message publié n'enregistre rien.
      if (action !== 'apercu' || m.statut !== 'publie') setModifie(false);
      if (action === 'brouillon') toast.success('Brouillon enregistré');
      if (action === 'apercu') {
        if (m.apercu?.url) {
          toast.success('Aperçu posté dans le salon de test', {
            action: { label: 'Ouvrir', onClick: () => window.open(m.apercu!.url!, '_blank') },
          });
        } else {
          toast.success('Rendu validé par le bot', {
            description: 'Aucun salon de test configuré : rien n’a été posté sur Discord.',
          });
        }
      }
      if (action === 'publier') {
        toast.success(publie ? 'Message mis à jour sur Discord' : 'Message publié sur Discord', {
          action: m.discordUrl ? { label: 'Ouvrir', onClick: () => window.open(m.discordUrl!, '_blank') } : undefined,
        });
      }
    },
    onError: erreur,
  });

  const retirer = useMutation({
    mutationFn: (m: StaffDiscordMessage) => removeMessage(m.id),
    onSuccess: (res, m) => {
      qc.invalidateQueries({ queryKey: ['admin', 'discord', 'messages'] });
      toast.success(res.deleted ? 'Brouillon supprimé' : 'Message retiré de Discord');
      if (m.id === editId) {
        if (res.deleted) {
          nouveau();
          // Le texte reste à l'écran sans être enregistré nulle part.
          setModifie(true);
        } else {
          setStatut('retire');
          setDiscordUrl(null);
        }
      }
    },
    onError: erreur,
  });

  async function demanderRetrait(m: StaffDiscordMessage) {
    const ok = await confirmer(
      m.statut === 'publie'
        ? {
            titre: `Retirer « ${m.titre} » de Discord ?`,
            message: 'Le message est supprimé du salon et gardé ici dans l’historique.',
            confirmer: 'Retirer de Discord',
            danger: true,
          }
        : { titre: `Supprimer le brouillon « ${m.titre} » ?`, confirmer: 'Supprimer le brouillon', danger: true },
    );
    if (ok) retirer.mutate(m);
  }

  // ── Opérations sur les blocs ──
  const changerBlocs = (f: (bs: BlocEd[]) => BlocEd[]) => {
    setModifie(true);
    setBlocs(f);
  };
  const deplacer = (key: string, d: -1 | 1) =>
    changerBlocs((bs) => {
      const i = bs.findIndex((b) => b.key === key);
      const j = i + d;
      if (i < 0 || j < 0 || j >= bs.length) return bs;
      const copie = [...bs];
      [copie[i], copie[j]] = [copie[j]!, copie[i]!];
      return copie;
    });

  async function televerser(key: string, files: File[]) {
    const images = files.filter((f) => /^image\/(png|jpe?g|webp|gif)$/.test(f.type));
    if (images.length < files.length) toast.error('Images PNG, JPEG, WebP ou GIF uniquement.');
    const place = LIMITE_IMAGES - nbImages;
    if (images.length > place) toast.error(`${LIMITE_IMAGES} images maximum par message.`);
    for (const f of images.slice(0, Math.max(0, place))) {
      if (f.size > MAX_IMAGE_OCTETS) {
        toast.error(`${f.name} : plus de 8 Mo.`);
        continue;
      }
      try {
        const { id, url } = await uploadMedia(f);
        setMedias((prev) => ({ ...prev, [id]: url }));
        changerBlocs((bs) => bs.map((b) => (b.key === key ? { ...b, images: [...b.images, id] } : b)));
      } catch (err) {
        toast.error(`${f.name} : ${erreurAnnonce(err).titre}`);
      }
    }
  }

  const peutEnvoyer = blocsApi.length > 0 && nbTexte <= LIMITE_TEXTE && nbImages <= LIMITE_IMAGES && !sauver.isPending;

  return (
    <div className="page">
      <PageHeader
        titre="Annonces Discord"
        sousTitre={
          tousSalons ? 'Rédige, vérifie l’aperçu, publie' : 'Rédige pour build-updates, vérifie l’aperçu, publie'
        }
      />

      <Segmented
        label="Affichage"
        className="mb-4 lg:hidden"
        valeur={vue}
        onChange={setVue}
        options={[
          { valeur: 'rediger', label: 'Rédiger' },
          { valeur: 'apercu', label: 'Aperçu' },
        ]}
      />
      <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_minmax(0,380px)] xl:grid-cols-[minmax(0,1fr)_minmax(0,480px)]">
        {/* ── Éditeur ── */}
        <div className={`stack ${vue === 'rediger' ? '' : 'max-lg:hidden'}`}>
          <Card
            titre={
              <span className="flex flex-wrap items-center gap-3">
                {editId ? 'Modifier le message' : 'Nouveau message'}
                {statut && <Badge ton={STATUT_ANNONCE[statut].ton}>{STATUT_ANNONCE[statut].label}</Badge>}
              </span>
            }
            action={
              editId && (
                <span className="flex flex-wrap items-center justify-end gap-2">
                  {discordUrl && (
                    <ButtonLink href={discordUrl} externe taille="sm" variante="ghost" icone="external-link">
                      Voir sur Discord
                    </ButtonLink>
                  )}
                  <Button taille="sm" icone="copy" onClick={nouveau} title="Garder ce contenu pour un nouveau message">
                    Dupliquer
                  </Button>
                </span>
              )
            }
          >
            <div className="flex flex-col gap-5">
              <div role="group" aria-label="Modèles">
                <div className="label mb-2">Partir d’un modèle</div>
                <div className="grid gap-2 sm:grid-cols-2">
                  {modelesPermis.map((m) => (
                    <button
                      key={m.id}
                      type="button"
                      onClick={() => void appliquerModele(m)}
                      className="rounded-[8px] border border-border-strong px-3 py-2 text-left hover:bg-surface-2"
                    >
                      <span className="block font-medium text-fg">{m.nom}</span>
                      <span className="block text-[13px] text-fg-3">{m.description}</span>
                    </button>
                  ))}
                </div>
              </div>

              <div className="flex flex-wrap items-start gap-x-8 gap-y-5">
                <div className="min-w-0">
                  <div className="label mb-2">Salon</div>
                  {publie || canaux.length === 1 ? (
                    <div className="flex min-h-9 items-center gap-2 text-fg" title={publie ? 'Salon fixé après publication' : undefined}>
                      <Icone nom="lock" taille={14} className="text-fg-3" />
                      {CANAL_LIBELLE[canal]}
                    </div>
                  ) : (
                    <Segmented<Canal>
                      label="Salon"
                      valeur={canal}
                      onChange={(c) => {
                        setCanal(c);
                        setPing('aucun');
                      }}
                      options={canaux.map((c) => ({ valeur: c, label: CANAL_LIBELLE[c] }))}
                    />
                  )}
                </div>
                <div>
                  <div className="label mb-2">Couleur du cadre</div>
                  <div className="flex min-h-9 items-center gap-2.5">
                    {COULEURS.map((c) => (
                      <button
                        key={c.valeur}
                        type="button"
                        title={c.nom}
                        aria-label={c.nom}
                        aria-pressed={couleur.toUpperCase() === c.valeur}
                        onClick={() => setCouleur(c.valeur)}
                        className="cible size-7 rounded-full ring-offset-2 ring-offset-surface aria-pressed:ring-2 aria-pressed:ring-fg"
                        style={{ background: c.valeur }}
                      />
                    ))}
                    <input
                      type="color"
                      value={couleur}
                      onChange={(e) => setCouleur(e.target.value.toUpperCase())}
                      className="h-7 w-10 cursor-pointer rounded-[6px] border border-border-strong bg-transparent"
                      title="Autre couleur"
                      aria-label="Autre couleur"
                    />
                    <span className="mono text-fg-3">{couleur}</span>
                  </div>
                </div>
              </div>

              {optionPing && (
                <label className="flex w-fit cursor-pointer select-none items-center gap-2.5 text-fg-2">
                  <input
                    type="checkbox"
                    checked={ping === optionPing}
                    onChange={(e) => setPing(e.target.checked ? optionPing : 'aucun')}
                    className="check"
                  />
                  <span>
                    Mentionner {optionPing === 'everyone' ? '@everyone' : '@Testeur'}{' '}
                    <span className="text-fg-3">à la publication</span>
                  </span>
                </label>
              )}
            </div>
          </Card>

          {blocs.map((b, i) => (
            <BlocCarte
              key={b.key}
              bloc={b}
              index={i}
              total={blocs.length}
              medias={medias}
              imagesRestantes={LIMITE_IMAGES - nbImages}
              mentions={tousSalons}
              onChange={(patch) => changerBlocs((bs) => bs.map((x) => (x.key === b.key ? { ...x, ...patch } : x)))}
              onMove={(d) => deplacer(b.key, d)}
              onDelete={() => changerBlocs((bs) => bs.filter((x) => x.key !== b.key))}
              onUpload={(files) => televerser(b.key, files)}
            />
          ))}

          <div className="flex flex-wrap items-center gap-2 rounded-[8px] border border-dashed border-border-strong px-4 py-3">
            <span className="mr-1 text-[13px] text-fg-3">Ajouter un bloc</span>
            {(Object.keys(TITRE_BLOC) as TypeBloc[]).map((t) => (
              <Mot key={t} onClick={() => changerBlocs((bs) => [...bs, nouveauBloc(t)])}>
                <Icone nom="plus" taille={14} /> {TITRE_BLOC[t]}
              </Mot>
            ))}
          </div>

          {/* Barre d'envoi, au-dessus de la barre du bas sur téléphone */}
          <div className="pop barre-collee sticky bottom-4 z-10 flex flex-wrap items-center gap-x-3 gap-y-2 p-3 pl-4 max-md:p-2.5 max-md:bottom-[calc(72px+env(safe-area-inset-bottom))]">
            {aCompleter && (
              <p className="w-full truncate text-[13px] text-warning max-sm:px-1" title={aCompleter}>
                À compléter avant de publier : {aCompleter.replace(/^(#+|-#|\d+\.) |\*\*/g, '')}
              </p>
            )}
            <div className="tabular mr-auto flex gap-x-3 text-[13px] text-fg-3 max-sm:w-full max-sm:px-1">
              <span className={nbTexte > LIMITE_TEXTE ? 'text-danger-text' : ''}>
                {nbTexte} / {LIMITE_TEXTE} <span className="max-sm:hidden">caractères</span>
              </span>
              <span className={nbImages > LIMITE_IMAGES ? 'text-danger-text' : ''}>
                {nbImages} / {LIMITE_IMAGES} images
              </span>
            </div>
            <div className="ml-auto flex flex-wrap gap-2 max-sm:w-full max-sm:[&>*]:flex-1">
              {!publie && (
                <Button disabled={!peutEnvoyer} title="Enregistrer le brouillon" onClick={() => sauver.mutate('brouillon')}>
                  Enregistrer
                </Button>
              )}
              <Button disabled={!peutEnvoyer} title="Poster l’aperçu dans le salon de test" onClick={() => sauver.mutate('apercu')}>
                <span>
                  Tester<span className="max-sm:hidden"> sur Discord</span>
                </span>
              </Button>
              <Button variante="primary" disabled={!peutEnvoyer || !!aCompleter} enCours={sauver.isPending} onClick={() => setConfirmPublier(true)}>
                {publie ? 'Mettre à jour' : 'Publier'}
              </Button>
            </div>
          </div>
        </div>

        {/* ── Aperçu ── */}
        <aside
          className={`min-w-0 lg:sticky lg:top-[calc(var(--h-barre)+16px)] lg:max-h-[calc(100dvh-var(--h-barre)-32px)] lg:overflow-y-auto ${
            vue === 'apercu' ? '' : 'max-lg:hidden'
          }`}
          aria-label="Aperçu"
        >
          <h2 className="eyebrow mb-3 max-lg:hidden">Aperçu</h2>
          <DiscordPreview canal={canal} couleur={couleur} blocs={blocsApi} ping={ping} medias={medias} salon={CANAL_SALON[canal]} />
        </aside>
      </div>

      <Historique
        messages={historique.data}
        canaux={canaux}
        chargement={historique.isLoading}
        rafraichit={historique.isFetching}
        erreur={historique.error as Error | null}
        onRafraichir={() => void historique.refetch()}
        enEdition={editId}
        retraitEnCours={retirer.isPending}
        onModifier={(m) => void charger(m)}
        onRetirer={(m) => void demanderRetrait(m)}
      />

      <Dialog
        ouvert={confirmPublier}
        onFermer={() => setConfirmPublier(false)}
        titre={publie ? 'Mettre à jour le message sur Discord ?' : `Publier dans ${CANAL_SALON[canal]} ?`}
        description={
          publie
            ? 'Le message publié est réécrit sur place (même lien). Une modification ne renvoie aucune notification.'
            : ping !== 'aucun'
              ? `Le message mentionnera ${ping === 'everyone' ? '@everyone' : '@Testeur'} : tout le monde concerné sera notifié.`
              : 'Aucune mention : personne n’est notifié.'
        }
        pied={
          <>
            <Button variante="ghost" onClick={() => setConfirmPublier(false)}>
              Annuler
            </Button>
            <Button
              variante="primary"
              data-autofocus
              raccourci="Entrée"
              onClick={() => {
                setConfirmPublier(false);
                sauver.mutate('publier');
              }}
            >
              {publie ? 'Mettre à jour sur Discord' : `Publier dans ${CANAL_LIBELLE[canal]}`}
            </Button>
          </>
        }
      />
    </div>
  );
}

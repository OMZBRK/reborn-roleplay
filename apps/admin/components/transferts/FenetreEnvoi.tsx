'use client';

import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { toast } from 'sonner';
import { reponseSortie, useGardeSortie } from '@/components/contenu/garde-sortie';
import { taille } from '@/components/files/outils';
import { Button, BoutonIcone } from '@/components/ui/Button';
import { Dialog } from '@/components/ui/Dialog';
import { Field, InputRecherche, Textarea } from '@/components/ui/Field';
import { GradeBadge } from '@/components/ui/GradeBadge';
import { Icone } from '@/components/ui/Icone';
import { Chargement, ErrorState } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { ApiError, api, envoyerFichier } from '@/lib/api';
import { nombre, plat, pluriel } from '@/lib/format';
import { libelleGrade } from '@/lib/libelles';
import { Visage } from './CarteEnvoi';
import {
  CLE_TRANSFERTS,
  estJar,
  nommer,
  poids,
  type Contact,
  type Envoi,
  type Limites,
  type Transferts,
} from './types';

/** Refus immédiat, avant tout envoi ; l'API revérifie et regarde aussi le contenu. */
function refuser(f: File, l: Limites): string | null {
  const ext = /\.([^.]+)$/.exec(f.name)?.[1]?.toLowerCase();
  if (!ext) return 'il n’a pas d’extension, mets-le dans un .zip';
  if (!l.extensions.includes(ext)) return `les .${ext} ne sont pas acceptés`;
  if (f.size === 0) return 'il est vide';
  if (f.size > l.fichierMax) return `il dépasse ${taille(l.fichierMax)}`;
  return null;
}

/** Un dossier lâché passe pour un fichier : « dossier v1.2 » serait refusé comme un « .2 ». */
const estDossier = (o: DataTransferItem) => o.webkitGetAsEntry()?.isDirectory === true;

class FichierChange extends Error {}
/** Le navigateur refuse de lire un fichier modifié depuis son choix, et l'envoi dirait seulement « Connexion perdue ». */
const verifier = (f: File) =>
  f.slice(0, 1).arrayBuffer().catch(() => {
    throw new FichierChange(
      `${f.name} a changé ou a été déplacé depuis l’ajout. Enlève-le, puis ajoute-le à nouveau.`,
    );
  });

const effacer = (id: string) => api(`/admin/transferts/${id}`, { method: 'DELETE', keepalive: true });

/** Refusé pour de bon : réessayer tel quel n'y changera rien. */
const definitif = (e: unknown) =>
  e instanceof FichierChange ||
  (e instanceof ApiError && e.status >= 400 && e.status < 500 && ![401, 408, 429].includes(e.status));

/**
 * « Envoyer des fichiers » : quoi, à qui, un mot, puis la progression. Une
 * coupure ne perd rien : « Réessayer » reprend au fichier interrompu, dans le
 * même envoi.
 */
export function FenetreEnvoi({
  limites: l,
  onFermer,
  onEnvoye,
}: {
  limites: Limites;
  onFermer: () => void;
  onEnvoye: () => void;
}) {
  const qc = useQueryClient();
  const champ = useRef<HTMLInputElement>(null);
  const [fichiers, setFichiers] = useState<File[]>([]);
  const [refus, setRefus] = useState<string[]>([]);
  const [survol, setSurvol] = useState(false);
  const [equipe, setEquipe] = useState(false);
  const [choisis, setChoisis] = useState<Contact[]>([]);
  const [message, setMessage] = useState('');
  /** « Envoyer » a été cliqué : ce qui manque se dit. */
  const [tente, setTente] = useState(false);
  /** Envoi en cours ou interrompu : rang du fichier et octets partis en tout. */
  const [progres, setProgres] = useState<{ rang: number; octets: number } | null>(null);
  const [erreur, setErreur] = useState<unknown>(null);
  const coupe = useRef<AbortController | null>(null);
  const envoi = useRef<Envoi | null>(null);
  const arrives = useRef(new Set<string>());
  /** La conclusion a été demandée : tant que la réponse manque, l'envoi est peut-être déjà parti. */
  const conclu = useRef(false);
  const vue = useRef<HTMLDivElement>(null);

  const total = poids(fichiers);
  const sansFichier = fichiers.length === 0;
  const sansPersonne = !equipe && choisis.length === 0;

  function ajouter(nouveaux: File[], refuses: string[] = []) {
    const gardes = [...fichiers];
    const non = [...refuses];
    for (const f of nouveaux) {
      if (gardes.some((x) => x.name === f.name && x.size === f.size && x.lastModified === f.lastModified)) continue;
      const motif =
        refuser(f, l) ??
        (gardes.length >= l.fichiersMax
          ? `${l.fichiersMax} fichiers au plus par envoi`
          : poids(gardes) + f.size > l.envoiMax
            ? `l’envoi dépasserait ${taille(l.envoiMax)}`
            : null);
      if (motif) non.push(`${f.name} : ${motif}.`);
      else gardes.push(f);
    }
    setFichiers(gardes);
    setRefus(non);
    setErreur(null);
  }

  /** Retour au formulaire, tel qu'il était ; ce qui est déjà parti est effacé. */
  function annuler() {
    coupe.current?.abort();
    const prepare = envoi.current;
    const peutEtreParti = conclu.current;
    envoi.current = null;
    arrives.current.clear();
    conclu.current = false;
    setProgres(null);
    setErreur(null);
    if (!prepare) return;
    effacer(prepare.id)
      // Une préparation oubliée, l'API l'efface au bout de 24 h. Un envoi parti, il faut le retirer.
      .catch(() => {
        if (peutEtreParti)
          toast.error('L’envoi est peut-être déjà parti', { description: 'Vérifie dans Envoyés, et retire-le.' });
      })
      .finally(() => void qc.invalidateQueries({ queryKey: CLE_TRANSFERTS }));
  }

  // Page fermée, rechargée ou quittée en route : la place prise est rendue tout de suite.
  useEffect(() => {
    window.addEventListener('pagehide', annuler);
    return () => {
      window.removeEventListener('pagehide', annuler);
      annuler();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function envoyer() {
    setTente(true);
    if (sansFichier || sansPersonne) return;
    const { signal } = (coupe.current = new AbortController());
    setErreur(null);
    setProgres((p) => p ?? { rang: 0, octets: 0 });
    try {
      if (!envoi.current) {
        for (const f of fichiers) await verifier(f);
        const prepare = await api<Envoi>('/admin/transferts', {
          method: 'POST',
          body: {
            message: message.trim() || undefined,
            ...(equipe ? { equipe } : { destinataires: choisis.map((c) => c.id) }),
            fichiers: fichiers.map((f) => ({ nom: f.name, taille: f.size })),
          },
        });
        if (signal.aborted) return void effacer(prepare.id).catch(() => undefined);
        envoi.current = prepare;
      }
      const { id, fichiers: attendus } = envoi.current;
      let partis = 0;
      for (const [rang, f] of fichiers.entries()) {
        const fid = attendus[rang]!.id;
        const avant = partis;
        if (!arrives.current.has(fid)) {
          setProgres({ rang, octets: avant });
          await verifier(f);
          await envoyerFichier(`/admin/transferts/${id}/fichiers/${fid}`, f, {
            signal,
            onProgres: (n) => setProgres({ rang, octets: avant + n }),
          });
          arrives.current.add(fid);
        }
        partis += f.size;
      }
      // « Arrêter l'envoi ? » est à l'écran : rien ne se conclut avant sa réponse.
      await reponseSortie();
      if (signal.aborted) return;
      conclu.current = true;
      await api(`/admin/transferts/${id}/envoyer`, { method: 'POST' }).catch(async (e: unknown) => {
        // Réponse perdue, puis demande rejouée par « Réessayer » ou par le navigateur : si l'envoi est
        // dans la liste, où une préparation n'est jamais, il est parti.
        const rejouee = e instanceof ApiError && e.status === 409;
        if (rejouee && (await api<Transferts>('/admin/transferts')).envoyes.some((x) => x.id === id)) return;
        throw e;
      });
      // Posée entre-temps : « Arrêter » retire encore l'envoi.
      await reponseSortie();
      if (signal.aborted) return;
      envoi.current = null;
      toast.success(`Envoyé à ${equipe ? 'toute l’équipe' : nommer(choisis)}`);
      void qc.invalidateQueries({ queryKey: CLE_TRANSFERTS });
      onEnvoye();
    } catch (e) {
      if (signal.aborted) return;
      if (definitif(e)) annuler();
      setErreur(e);
    }
  }

  const quitter = useGardeSortie(
    progres !== null || !sansFichier || choisis.length > 0 || message.trim() !== '',
    annuler,
    progres
      ? {
          titre: 'Arrêter l’envoi ?',
          message: 'Personne ne recevra ces fichiers.',
          confirmer: 'Arrêter',
          annuler: 'Continuer',
        }
      : { titre: 'Fermer sans envoyer ?', message: 'Ce que tu as préparé sera perdu.', confirmer: 'Fermer' },
  );
  const fermer = async () => (await quitter()) && onFermer();

  // Toute la page prend le dépôt : à côté de la fenêtre, le navigateur ouvrirait le fichier à la place du panel.
  const lacher = useRef<typeof ajouter | null>(null);
  lacher.current = progres ? null : ajouter;
  useEffect(() => {
    const glisser = (e: DragEvent) => {
      const d = e.dataTransfer;
      if (!d?.types.includes('Files')) return;
      e.preventDefault();
      d.dropEffect = lacher.current ? 'copy' : 'none';
      setSurvol(e.type === 'dragover');
      if (e.type !== 'drop') return;
      const objets = Array.from(d.items).filter((o) => o.kind === 'file');
      lacher.current?.(
        objets.filter((o) => !estDossier(o)).flatMap((o) => o.getAsFile() ?? []),
        objets.filter(estDossier).map((o) => `${o.webkitGetAsEntry()!.name} : c’est un dossier, mets-le dans un .zip.`),
      );
    };
    const sortir = (e: DragEvent) => !e.relatedTarget && setSurvol(false);
    document.addEventListener('dragover', glisser);
    document.addEventListener('drop', glisser);
    document.addEventListener('dragleave', sortir);
    return () => {
      document.removeEventListener('dragover', glisser);
      document.removeEventListener('drop', glisser);
      document.removeEventListener('dragleave', sortir);
    };
  }, []);

  // « Envoyer » et « Réessayer » disparaissent au clic : le clavier et le lecteur d'écran suivent la progression.
  const enEnvoi = progres !== null && !erreur;
  useEffect(() => {
    if (enEnvoi) vue.current?.focus();
  }, [enEnvoi]);

  const enRoute = progres && fichiers[progres.rang];
  const pourcent = progres ? Math.min(100, Math.floor((progres.octets / total) * 100)) : 0;

  return (
    <Dialog
      ouvert
      large
      // Le second clic d'un double clic sur « Envoyer » tombe sur le voile : la fenêtre vient de rétrécir.
      voileInerte={progres !== null}
      // La question est posée par la garde de sortie : elle couvre aussi « Précédent » et les liens.
      sansGarde
      onFermer={() => void fermer()}
      titre="Envoyer des fichiers"
      description={`Ils restent ${l.jours} jours au plus sur le panel.`}
      pied={
        progres ? (
          <Button onClick={annuler}>Annuler l’envoi</Button>
        ) : (
          <>
            {!sansFichier && (
              <span className="help tabular mr-auto">
                <span className="max-sm:hidden">{pluriel(fichiers.length, 'fichier')} · </span>
                {taille(total)}
              </span>
            )}
            <Button variante="ghost" onClick={() => void fermer()}>
              Annuler
            </Button>
            {/* `tente` : la fenêtre revient de la progression, dont le bouton vient de disparaître. */}
            <Button variante="primary" icone="send" autoFocus={tente} onClick={() => void envoyer()}>
              Envoyer
            </Button>
          </>
        )
      }
    >
      {enRoute ? (
        <div ref={vue} tabIndex={-1} className="flex flex-col gap-3 py-2 outline-none">
          <div className="flex items-baseline justify-between gap-4">
            <span role="status" className="min-w-0 text-fg [overflow-wrap:anywhere]">
              {fichiers.length > 1 && (
                <span className="text-fg-3">
                  Fichier {progres.rang + 1} sur {fichiers.length} ·{' '}
                </span>
              )}
              {enRoute.name}
            </span>
            <b className="tabular font-semibold">{pourcent} %</b>
          </div>
          <div
            className="fb !block !h-2 !w-full"
            role="progressbar"
            aria-label="Envoi des fichiers"
            aria-valuemin={0}
            aria-valuemax={100}
            aria-valuenow={pourcent}
          >
            <i style={{ width: `${pourcent}%` }} />
          </div>
          <p className="help tabular">
            {taille(Math.min(progres.octets, total))} sur {taille(total)}. Garde cette page ouverte jusqu’à la fin.
          </p>
          {!!erreur && <ErrorState erreur={erreur} onReessayer={() => void envoyer()} />}
        </div>
      ) : (
        <div className="flex flex-col gap-5">
          {!!erreur && <ErrorState erreur={erreur} />}
          <div className="field">
            <button
              type="button"
              data-autofocus
              onClick={() => champ.current?.click()}
              className={`flex w-full flex-col items-center gap-1 rounded-[8px] border border-dashed px-4 py-5 ${
                survol ? 'border-gold bg-gold-soft text-fg' : 'border-border-strong text-fg-2 hover:bg-surface-2'
              }`}
            >
              <Icone nom="upload" className="text-fg-3" />
              <span className="font-medium">
                Choisis des fichiers<span className="clavier"> ou glisse-les ici</span>
              </span>
              <span className="help">
                {l.fichiersMax} au plus, {taille(l.fichierMax)} chacun, {taille(l.envoiMax)} en tout
              </span>
            </button>
            {/* Pas de `accept` : un iPhone grise les extensions qu'il ne connaît pas (.bbmodel). */}
            <input
              ref={champ}
              type="file"
              multiple
              hidden
              onChange={(e) => {
                ajouter(Array.from(e.target.files ?? []));
                e.target.value = '';
              }}
            />
            {!sansFichier && (
              <ul>
                {fichiers.map((f) => (
                  <li key={`${f.name}:${f.size}:${f.lastModified}`} className="flex items-center gap-3 border-b border-line">
                    <span className="min-w-0 flex-1 py-1.5 text-fg [overflow-wrap:anywhere]">{f.name}</span>
                    <span className="help tabular flex-none">{taille(f.size)}</span>
                    <BoutonIcone
                      icone="x"
                      label={`Enlever ${f.name}`}
                      onClick={() => setFichiers((a) => a.filter((x) => x !== f))}
                    />
                  </li>
                ))}
              </ul>
            )}
            {refus.length > 0 && (
              <div className="error-text [overflow-wrap:anywhere]" role="alert">
                {refus.map((r) => (
                  <p key={r}>{r}</p>
                ))}
              </div>
            )}
            {tente && sansFichier && (
              <p className="error-text" role="alert">
                Choisis au moins un fichier.
              </p>
            )}
            {l.jarAvecDoubleAuth && fichiers.some((f) => estJar(f.name)) && (
              <p className="help">Un .jar demande d’être connecté avec ton code à six chiffres.</p>
            )}
            <details className="help">
              <summary className="cible w-fit cursor-pointer hover:text-fg-2">Types acceptés</summary>
              <p className="mt-1">{l.extensions.join(', ')}</p>
            </details>
          </div>

          <div className="field">
            <div className="label">
              <span>Pour qui ?</span>
              {!equipe && (
                <span className="help tabular">
                  {choisis.length} / {l.destinatairesMax}
                </span>
              )}
            </div>
            <Segmented
              label="Pour qui ?"
              className="self-start"
              valeur={equipe ? 'equipe' : 'membres'}
              onChange={(v) => setEquipe(v === 'equipe')}
              options={[
                { valeur: 'membres', label: 'Des membres' },
                { valeur: 'equipe', label: 'Toute l’équipe' },
              ]}
            />
            {equipe ? (
              <p className="help">
                Tout le staff peut les télécharger pendant {l.jours} jours. Personne n’est prévenu par message.
              </p>
            ) : (
              <ChoixPersonnes choisis={choisis} max={l.destinatairesMax} onChange={setChoisis} />
            )}
            {tente && sansPersonne && (
              <p className="error-text" role="alert">
                Choisis au moins une personne.
              </p>
            )}
          </div>

          <Field
            label="Message (facultatif)"
            compteur={`${nombre(message.length)} / ${nombre(l.messageMax)}`}
          >
            {(id) => (
              <Textarea id={id} rows={3} maxLength={l.messageMax} value={message} onChange={(e) => setMessage(e.target.value)} />
            )}
          </Field>
        </div>
      )}
    </Dialog>
  );
}

function ChoixPersonnes({
  choisis,
  max,
  onChange,
}: {
  choisis: Contact[];
  max: number;
  onChange: (l: Contact[]) => void;
}) {
  const [saisie, setSaisie] = useState('');
  const { data, error, refetch } = useQuery({
    queryKey: [...CLE_TRANSFERTS, 'destinataires'],
    queryFn: () => api<Contact[]>('/admin/transferts/destinataires'),
  });
  if (error) return <ErrorState erreur={error} onReessayer={() => void refetch()} />;
  if (!data) return <Chargement />;

  const q = plat(saisie.trim());
  const visibles = data.filter((c) => plat(`${c.pseudo} ${libelleGrade(c.grade)}`).includes(q));
  const basculer = (c: Contact) =>
    onChange(choisis.some((x) => x.id === c.id) ? choisis.filter((x) => x.id !== c.id) : [...choisis, c]);

  return (
    <>
      {choisis.length > 0 && (
        <div className="flex flex-wrap gap-2">
          {choisis.map((c) => (
            <button key={c.id} type="button" className="chip" aria-label={`Enlever ${c.pseudo}`} onClick={() => basculer(c)}>
              {c.pseudo}
              <Icone nom="x" taille={14} />
            </button>
          ))}
        </div>
      )}
      <InputRecherche
        value={saisie}
        onChange={(e) => setSaisie(e.target.value)}
        placeholder="Pseudo ou grade"
        aria-label="Rechercher un membre"
      />
      <ul className="max-h-[232px] overflow-y-auto rounded-[8px] border border-border" aria-label="Membres de l’équipe">
        {visibles.map((c) => {
          const pris = choisis.some((x) => x.id === c.id);
          return (
            <li key={c.id} className="border-b border-line last:border-0">
              <label className="flex min-h-11 cursor-pointer items-center gap-3 px-3 hover:bg-surface-2">
                <input
                  type="checkbox"
                  className="check"
                  checked={pris}
                  disabled={!pris && choisis.length >= max}
                  onChange={() => basculer(c)}
                />
                <Visage p={c} taille={24} />
                <span className="min-w-0 flex-1 truncate text-fg">{c.pseudo}</span>
                {!c.discord && (
                  <span className="help" title="Pas de Discord lié : il verra ton envoi en ouvrant le panel.">
                    sans Discord
                  </span>
                )}
                <GradeBadge role={c.grade} />
              </label>
            </li>
          );
        })}
        {visibles.length === 0 && <li className="help px-3 py-4 text-center">Personne ne correspond.</li>}
      </ul>
    </>
  );
}

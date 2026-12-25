'use client';

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Suspense, useState, type ReactNode } from 'react';
import { toast } from 'sonner';
import { Garde } from '@/components/Garde';
import { useGardeSortie } from '@/components/contenu/garde-sortie';
import { useVue } from '@/components/contenu/vue';
import { Editeur } from '@/components/files/Editeur';
import { Explorateur, type Tri } from '@/components/files/Explorateur';
import { Lieux } from '@/components/files/Lieux';
import {
  dossierDe,
  ecritDans,
  nomDe,
  nommer,
  racineDe,
  useEpingles,
} from '@/components/files/outils';
import s from '@/components/files/files.module.css';
import { BoutonIcone, Button } from '@/components/ui/Button';
import { useConfirm } from '@/components/ui/Dialog';
import { Icone } from '@/components/ui/Icone';
import { Menu } from '@/components/ui/Menu';
import { PageHeader } from '@/components/ui/PageHeader';
import { Chargement, EmptyState, ErrorState, messageErreur } from '@/components/ui/States';
import { UNE_ZONE_FICHIERS } from '@/lib/droits';
import { getReloadTargets, getScopes, reload } from '@/lib/files';
import { libelleServeur } from '@/lib/libelles';

export default function PageFichiers() {
  return (
    <Garde capacites={[UNE_ZONE_FICHIERS]}>
      <Suspense>
        <Fichiers />
      </Suspense>
    </Garde>
  );
}

/**
 * Fichiers du serveur. Le périmètre et le droit d'écrire, dossier par dossier,
 * viennent de l'API (files.scopes.ts) ; le dossier et le fichier ouverts sont
 * dans l'adresse.
 */
function Fichiers() {
  const qc = useQueryClient();
  const { lire, aller } = useVue();
  const { epingles, basculer, estEpingle } = useEpingles();
  const [tri, setTri] = useState<Tri>({ cle: 'name', sens: 1 });
  const [brouillon, setBrouillon] = useState<{ chemin: string; texte: string } | null>(null);
  const quitter = useGardeSortie(brouillon !== null, () => setBrouillon(null));

  const scopes = useQuery({ queryKey: ['files', 'scopes'], queryFn: getScopes });
  const racines = scopes.data?.roots ?? [];

  const fichier = lire('fichier');
  const chemin = fichier ? dossierDe(fichier) : (lire('chemin') ?? racines[0]?.path ?? '');
  const racine = racineDe(racines, fichier ?? chemin);
  const ecriture = ecritDans(racines, chemin);

  async function ouvrir({ path, type }: { path: string; type: 'dir' | 'file' }) {
    if (path !== brouillon?.chemin && !(await quitter())) return;
    aller(type === 'file' ? { fichier: path, chemin: null } : { chemin: path, fichier: null });
  }
  function rafraichir() {
    void qc.invalidateQueries({ queryKey: ['files', 'list'] });
    void qc.invalidateQueries({ queryKey: ['files', 'read'] });
  }

  // Fil : de la racine du périmètre (seul nom que le grade connaît) au dossier ouvert.
  const etapes: { nom: string; path: string }[] = [];
  if (racine) {
    const base = racine.path;
    etapes.push({ nom: nommer(racine, racines).nom, path: base });
    let acc = base;
    for (const morceau of (fichier ?? chemin).slice(base.length).split('/').filter(Boolean)) {
      acc = acc ? `${acc}/${morceau}` : morceau;
      etapes.push({ nom: morceau, path: acc });
    }
  }
  const parent = etapes[etapes.length - 2];
  const fil = (
    <nav className={s.fil} aria-label="Dossier ouvert">
      <BoutonIcone
        icone="chevron-left"
        label="Dossier parent"
        disabled={!parent}
        onClick={() => parent && void ouvrir({ path: parent.path, type: 'dir' })}
      />
      {etapes.map((e, i) => (
        <span key={e.path}>
          {i > 0 && <Icone nom="chevron-right" taille={14} />}
          {i === etapes.length - 1 ? (
            <b aria-current="page" title={e.path}>
              {e.nom}
            </b>
          ) : (
            <button type="button" onClick={() => void ouvrir({ path: e.path, type: 'dir' })}>
              {e.nom}
            </button>
          )}
        </span>
      ))}
    </nav>
  );

  const avecLieux = racines.length > 1 || epingles.length > 0;
  const mise = (actions: ReactNode, contenu: ReactNode) => (
    <div className="page">
      <PageHeader
        titre="Fichiers"
        sousTitre={
          scopes.data && (
            <>
              Serveur <b>{libelleServeur(scopes.data.server)}</b>
            </>
          )
        }
        apresTitre={
          racines.length > 0 && !ecriture && <span className="tag">Lecture seule</span>
        }
        actions={
          <div className={s.actions}>
            <Recharger serveur={scopes.data?.server} />
            {actions}
          </div>
        }
      />
      <div className={`${s.page} ${avecLieux ? s.avecLieux : ''}`}>
        {avecLieux && (
          <Lieux
            racines={racines}
            active={racine?.path}
            epingles={epingles}
            ouvert={fichier ?? chemin}
            onOuvrir={(e) => void ouvrir(e)}
            onDetacher={basculer}
          />
        )}
        {contenu}
      </div>
    </div>
  );

  if (racines.length === 0) {
    return mise(
      null,
      <section className="card p-4">
        {scopes.error ? (
          <ErrorState erreur={scopes.error} onReessayer={() => void scopes.refetch()} />
        ) : scopes.isLoading ? (
          <Chargement lignes={5} />
        ) : (
          <EmptyState icone="lock" titre="Aucun dossier n’est ouvert à ton grade." />
        )}
      </section>,
    );
  }
  return fichier ? (
    <Editeur
      key={fichier}
      chemin={fichier}
      fil={fil}
      brouillon={brouillon?.chemin === fichier ? brouillon.texte : null}
      onBrouillon={(texte) => setBrouillon(texte === null ? null : { chemin: fichier, texte })}
      mise={mise}
      epingle={estEpingle(fichier)}
      onEpingler={() => basculer({ path: fichier, name: nomDe(fichier), type: 'file' })}
      onFermer={() => void ouvrir({ path: chemin, type: 'dir' })}
      onSupprime={() => {
        aller({ chemin, fichier: null });
        setBrouillon(null);
      }}
      onChange={rafraichir}
    />
  ) : (
    <Explorateur
      key={chemin}
      chemin={chemin}
      fil={fil}
      ecriture={ecriture}
      nexo={ecritDans(racines, 'plugins/Nexo')}
      tri={tri}
      onTri={setTri}
      mise={mise}
      estEpingle={estEpingle}
      onEpingler={basculer}
      onOuvrir={(e) => void ouvrir(e)}
      onChange={rafraichir}
    />
  );
}

/** Recharger un plugin après une modification : un bouton, ou un menu s'il y en a plusieurs. */
function Recharger({ serveur }: { serveur: string | undefined }) {
  const cibles =
    useQuery({ queryKey: ['files', 'reload-targets'], queryFn: getReloadTargets }).data ?? [];
  const recharger = useMutation({
    mutationFn: reload,
    onSuccess: (r) => toast.success(r.message ?? 'Rechargement envoyé.'),
    onError: (e) => toast.error('Rechargement impossible', { description: messageErreur(e) }),
  });
  const { confirmer } = useConfirm();
  async function demander(c: { key: string; label: string }) {
    const ok = await confirmer({
      titre: `Recharger ${c.label} sur ${libelleServeur(serveur)} ?`,
      message: 'Les joueurs connectés peuvent sentir un court arrêt.',
      confirmer: 'Recharger',
    });
    if (ok) recharger.mutate(c.key);
  }
  if (cibles.length === 0) return null;
  if (cibles.length === 1) {
    return (
      <Button
        icone="server"
        enCours={recharger.isPending}
        onClick={() => void demander(cibles[0]!)}
      >
        Recharger {cibles[0]!.label}
      </Button>
    );
  }
  return (
    <Menu
      label="Recharger un plugin"
      className="btn"
      entete={<span className="help">Recharger sur {libelleServeur(serveur)}</span>}
      entrees={cibles.map((c) => ({
        cle: c.key,
        label: c.label,
        onClick: () => void demander(c),
      }))}
    >
      {recharger.isPending ? (
        <span className="spin" aria-hidden />
      ) : (
        <Icone nom="server" taille={16} />
      )}
      Recharger
      <Icone nom="chevron-down" taille={14} />
    </Menu>
  );
}

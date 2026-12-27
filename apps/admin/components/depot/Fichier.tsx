import { taille } from '@/components/files/outils';
import { estJar, type FichierEnvoye } from '@/components/transferts/types';
import { Button } from '@/components/ui/Button';
import { Icone } from '@/components/ui/Icone';
import { apiBlob } from '@/lib/api';

/** Télécharge un fichier du dépôt, sous son nom. */
export async function telechargerFichier(envoiId: string, f: { id: string; nom: string }) {
  const url = URL.createObjectURL(await apiBlob(`/admin/transferts/${envoiId}/fichiers/${f.id}`));
  Object.assign(document.createElement('a'), { href: url, download: f.nom }).click();
  // Un iPhone demande d'abord s'il faut télécharger : l'adresse doit encore exister à sa réponse.
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}

/** Un fichier du dépôt ; sans `onTelecharger`, il se lit seulement. `enTelechargement` : celui qui arrive. */
export function LigneFichier({
  f,
  dispo = true,
  pris = false,
  enTelechargement,
  onTelecharger,
}: {
  f: Pick<FichierEnvoye, 'id' | 'nom' | 'taille'>;
  dispo?: boolean;
  pris?: boolean;
  enTelechargement?: string | null;
  onTelecharger?: () => void;
}) {
  return (
    <li className="flex min-h-13 items-center gap-3 border-b border-line py-2">
      <Icone nom="file-text" className="flex-none text-fg-3" />
      <span className="min-w-0 flex-1 leading-[1.35]">
        <span className={`block [overflow-wrap:anywhere] ${dispo ? 'text-fg' : 'text-fg-2'}`}>{f.nom}</span>
        <span className="tabular text-[13px] text-fg-3">
          {taille(f.taille)}
          {pris && ' · téléchargé'}
        </span>
      </span>
      {onTelecharger && (
        <Button
          taille="sm"
          icone="download"
          enCours={enTelechargement === f.id}
          disabled={!!enTelechargement}
          aria-label={`Télécharger ${f.nom}`}
          onClick={onTelecharger}
        >
          <span className="max-sm:hidden">Télécharger</span>
        </Button>
      )}
    </li>
  );
}

export function AvertissementJar({ fichiers }: { fichiers: ReadonlyArray<{ nom: string }> }) {
  if (!fichiers.some((f) => estJar(f.nom))) return null;
  return (
    <p className="help mt-3 flex gap-2">
      <Icone nom="triangle-alert" taille={16} className="mt-0.5 flex-none text-warning" />
      Un .jar est un programme : ne l’installe que si tu l’attendais.
    </p>
  );
}

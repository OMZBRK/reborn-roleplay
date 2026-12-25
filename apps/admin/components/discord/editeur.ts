import { ApiError } from '@/lib/api';
import type { Bloc, Lien } from '@/lib/discord';

/** Blocs d'une annonce en cours d'écriture : un bloc de l'éditeur porte un seul contenu. */

export type TypeBloc = 'texte' | 'images' | 'separateur' | 'liens';

export interface BlocEd {
  key: string;
  type: TypeBloc;
  texte: string;
  images: string[];
  liens: Lien[];
}

export const TITRE_BLOC: Record<TypeBloc, string> = {
  texte: 'Texte',
  images: 'Images',
  separateur: 'Séparateur',
  liens: 'Boutons-liens',
};

let seq = 0;
const nk = () => `b${Date.now().toString(36)}${(seq++).toString(36)}`;

export function nouveauBloc(type: TypeBloc): BlocEd {
  return { key: nk(), type, texte: '', images: [], liens: type === 'liens' ? [{ libelle: '', url: '' }] : [] };
}

/** API → éditeur : un bloc API à plusieurs clés devient plusieurs blocs, dans l'ordre du rendu. */
export function versEditeur(blocs: Bloc[]): BlocEd[] {
  const out: BlocEd[] = [];
  for (const b of blocs) {
    if (b.texte !== undefined) out.push({ ...nouveauBloc('texte'), texte: b.texte });
    if (b.images !== undefined) out.push({ ...nouveauBloc('images'), images: [...b.images] });
    if (b.separateur) out.push(nouveauBloc('separateur'));
    if (b.liens !== undefined) out.push({ ...nouveauBloc('liens'), liens: b.liens.map((l) => ({ ...l })) });
  }
  return out;
}

/** Éditeur → API : un bloc par élément, blocs vides retirés. */
export function versApi(blocs: BlocEd[]): Bloc[] {
  const out: Bloc[] = [];
  for (const b of blocs) {
    if (b.type === 'texte' && b.texte.trim()) out.push({ texte: b.texte });
    if (b.type === 'images' && b.images.length) out.push({ images: b.images });
    if (b.type === 'separateur') out.push({ separateur: true });
    if (b.type === 'liens') {
      const liens = b.liens
        .filter((l) => l.libelle.trim() || l.url.trim())
        .map((l) => ({ libelle: l.libelle.trim(), url: l.url.trim(), ...(l.emoji?.trim() ? { emoji: l.emoji.trim() } : {}) }));
      if (liens.length) out.push({ liens });
    }
  }
  return out;
}

/** Erreur de l'API ou du bot, avec le détail de chaque bloc refusé. */
export function erreurAnnonce(err: unknown): { titre: string; details?: string } {
  if (err instanceof ApiError) {
    const body = err.body as { message?: string | string[]; details?: string[] } | undefined;
    const msg = Array.isArray(body?.message) ? body?.message.join(' · ') : (body?.message ?? err.message);
    return { titre: msg, details: body?.details?.join(' · ') };
  }
  return { titre: (err as Error).message };
}

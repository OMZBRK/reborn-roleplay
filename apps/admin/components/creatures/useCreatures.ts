import { garderDetail, usePont } from '@/components/pont/usePont';
import type { ReponseServeur } from './types';

/** Les créatures d'un serveur, relues chaque seconde, et l'envoi des ordres. */
export function useCreatures(serveur: string) {
  const pont = usePont<ReponseServeur>('creatures', serveur, garderDetail);
  return { ...pont, detail: pont.reponse?.detail ?? null };
}

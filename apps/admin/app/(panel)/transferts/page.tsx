'use client';

import { Garde } from '@/components/Garde';
import { PageTransferts } from '@/components/transferts/PageTransferts';

/** Contenu › Transferts (PANEL_V3 §2) : s'envoyer des fichiers entre membres de l'équipe. */
export default function TransfertsPage() {
  return (
    <Garde capacites={['transferts.utiliser']}>
      <PageTransferts />
    </Garde>
  );
}

'use client';

import { PageConsole } from '@/components/console/PageConsole';
import { Garde } from '@/components/Garde';

/** Serveur › Console (PANEL_V3 §6) : suivre un serveur en direct, lui envoyer une commande. */
export default function ConsolePage() {
  return (
    <Garde capacites={['console.voir']}>
      <PageConsole />
    </Garde>
  );
}

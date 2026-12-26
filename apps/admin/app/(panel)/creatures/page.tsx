'use client';

import { PageCreatures } from '@/components/creatures/PageCreatures';
import { Garde } from '@/components/Garde';

/** Serveur › Créatures (CREATURES §5.6) : voir la faune, en faire apparaître, la régler. */
export default function CreaturesPage() {
  return (
    <Garde capacites={['creatures.voir']}>
      <PageCreatures />
    </Garde>
  );
}

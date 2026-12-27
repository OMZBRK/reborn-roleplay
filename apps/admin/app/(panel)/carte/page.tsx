'use client';

import { PageCarte } from '@/components/carte/PageCarte';
import { Garde } from '@/components/Garde';

/** Serveur › Carte : voir le monde du ciel, y poser une créature, une météo ou une lumière. */
export default function CartePage() {
  return (
    <Garde capacites={['carte.voir']}>
      <PageCarte />
    </Garde>
  );
}

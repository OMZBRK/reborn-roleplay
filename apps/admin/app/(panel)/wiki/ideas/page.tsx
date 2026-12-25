import { Suspense } from 'react';
import { Garde } from '@/components/Garde';
import { Idees } from '@/components/wiki/Idees';

export default function PageIdees() {
  return (
    <Garde capacites={['wiki.editer']}>
      <Suspense>
        <Idees />
      </Suspense>
    </Garde>
  );
}

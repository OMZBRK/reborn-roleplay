'use client';

import { useSearchParams } from 'next/navigation';
import { useState } from 'react';
import { Garde } from '@/components/Garde';
import { AjouterMembre } from '@/components/equipe/AjouterMembre';
import { GradesAcces } from '@/components/equipe/GradesAcces';
import { Membres } from '@/components/equipe/Membres';
import { useEquipe, useGrades } from '@/components/equipe/donnees';
import { Button } from '@/components/ui/Button';
import { PageHeader } from '@/components/ui/PageHeader';
import { Tabs } from '@/components/ui/Tabs';
import { useDroits } from '@/lib/droits';

/**
 * Équipe et grades (PANEL_V3 §5) : qui est dans l'équipe, et ce que chaque
 * grade peut faire. La table des accès vit dans l'API ; ici on la lit.
 */
export default function EquipePage() {
  return (
    <Garde capacites={['equipe.voir']}>
      <Equipe />
    </Garde>
  );
}

function Equipe() {
  const { peut } = useDroits();
  const grades = useSearchParams().get('onglet') === 'grades';
  const [ajout, setAjout] = useState(false);
  const { data: membres } = useEquipe();
  const { data: table } = useGrades();

  return (
    <div className="page">
      <PageHeader
        titre="Équipe et grades"
        sousTitre={grades ? 'Ce que chaque grade peut faire' : 'Les membres du staff et leur grade'}
        actions={
          peut('grades.changer') && (
            <Button variante="primary" icone="plus" onClick={() => setAjout(true)}>
              Ajouter un membre
            </Button>
          )
        }
      />
      <Tabs
        label="Équipe et grades"
        onglets={[
          { cle: 'membres', label: 'Membres', n: membres?.length, href: '/equipe', actif: !grades },
          { cle: 'grades', label: 'Grades et accès', n: table?.length, href: '/equipe?onglet=grades', actif: grades },
        ]}
      />
      {grades ? <GradesAcces /> : <Membres />}
      {ajout && <AjouterMembre onFermer={() => setAjout(false)} />}
    </div>
  );
}

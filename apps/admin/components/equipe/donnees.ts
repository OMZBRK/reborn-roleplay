'use client';

import { useQuery } from '@tanstack/react-query';
import { api } from '@/lib/api';
import { useDroits } from '@/lib/droits';
import { FAMILLES_GRADES, ORDRE_GRADES, familleGrade } from '@/lib/libelles';
import type { GradeEquipe, MembreEquipe, Role } from '@/lib/types';

/** Membres de l'équipe (capacité `equipe.voir`). */
export function useEquipe() {
  const { peut } = useDroits();
  return useQuery({
    queryKey: ['admin', 'equipe'],
    queryFn: () => api<MembreEquipe[]>('/admin/equipe'),
    enabled: peut('equipe.voir'),
    refetchInterval: 60_000,
  });
}

/** Grades et leurs accès (capacité `equipe.voir`). */
export function useGrades() {
  const { peut } = useDroits();
  return useQuery({
    queryKey: ['admin', 'grades'],
    queryFn: () => api<GradeEquipe[]>('/admin/grades'),
    enabled: peut('equipe.voir'),
    staleTime: 5 * 60_000,
  });
}

/** Grades rangés par famille, du plus haut au plus bas ; joueur et whitelisté à la fin. */
export function gradesParFamille(grades: readonly Role[] = ORDRE_GRADES): Array<{ code: string; label: string; grades: Role[] }> {
  const descendant = ORDRE_GRADES.filter((r) => grades.includes(r)).reverse();
  return [
    ...FAMILLES_GRADES.map((f) => ({ ...f, grades: descendant.filter((r) => familleGrade(r) === f.code) })),
    { code: 'joueurs', label: 'Hors de l’équipe', grades: descendant.filter((r) => familleGrade(r) === null) },
  ].filter((f) => f.grades.length > 0);
}

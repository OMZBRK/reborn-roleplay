'use client';

import { useQuery } from '@tanstack/react-query';
import { useCallback, useEffect, useState } from 'react';
import { ApiError } from '@/lib/api';
import { messageErreur } from '@/components/ui/States';
import { getScopes } from '@/lib/files';
import type { FileScope } from '@/lib/types';

/** Taille lisible, base 1024 : « 214 o », « 4 Ko », « 1,4 Mo ». */
export function taille(octets: number): string {
  if (octets < 1024) return `${octets} o`;
  const unites = ['Ko', 'Mo', 'Go', 'To'];
  let v = octets / 1024;
  let i = 0;
  while (v >= 1024 && i < unites.length - 1) {
    v /= 1024;
    i++;
  }
  return `${v.toLocaleString('fr-FR', { maximumFractionDigits: v < 10 ? 1 : 0 })} ${unites[i]}`;
}

/** Joint un dossier et un nom sans double barre ni barre de tête. */
export const joindre = (dossier: string, nom: string) => [dossier, nom].filter(Boolean).join('/');
export const nomDe = (chemin: string) => chemin.slice(chemin.lastIndexOf('/') + 1);
export const dossierDe = (chemin: string) => chemin.slice(0, Math.max(0, chemin.lastIndexOf('/')));

/** La racine autorisée la plus précise qui contient ce chemin. */
export function racineDe(racines: FileScope[], chemin: string): FileScope | undefined {
  return racines
    .filter((r) => r.path === '' || chemin === r.path || chemin.startsWith(`${r.path}/`))
    .sort((a, b) => b.path.length - a.path.length)[0];
}

/** Le dossier est dans une racine où le grade écrit (l'API tranche de toute façon). */
export function ecritDans(racines: FileScope[], dossier: string): boolean {
  return racines.some(
    (r) => !r.lecture && (r.path === '' || dossier === r.path || dossier.startsWith(`${r.path}/`)),
  );
}

const decouper = (r: FileScope) => r.label.replace(/\/$/, '').split(' — ') as [string, string?];

/**
 * « Nexo — modèles & items » : un nom, puis ce que le dossier contient. Quand
 * plusieurs racines ont le même nom, c'est leur contenu qui les distingue.
 */
export function nommer(r: FileScope, racines: FileScope[]): { nom: string; detail?: string } {
  const [nom, detail] = decouper(r);
  if (!detail || racines.filter((x) => decouper(x)[0] === nom).length < 2) return { nom, detail };
  return { nom: detail[0]!.toUpperCase() + detail.slice(1), detail: nom };
}

/** Message d'erreur de l'API. Un texte énorme, lui, est refusé en anglais par son lecteur JSON (1 Mo). */
export function erreurFichier(e: unknown): string {
  return e instanceof ApiError && e.message === 'request entity too large'
    ? 'Ce texte est trop long pour l’éditeur. Envoie-le comme un fichier.'
    : messageErreur(e);
}

/** Dit ce qui est trop lourd pour partir, null si tout passe. L'API contrôle aussi. */
export function useRefusEnvoi(): (fichiers: File[]) => string | null {
  const max = useQuery({ queryKey: ['files', 'scopes'], queryFn: getScopes }).data?.fichierMax;
  return (fichiers) => {
    const lourds = fichiers.filter((f) => max !== undefined && f.size > max);
    if (max === undefined || lourds.length === 0) return null;
    const noms = lourds.map((f) => `« ${f.name} »`).join(', ');
    return `${noms} ${lourds.length > 1 ? 'dépassent' : 'dépasse'} ${taille(max)}, le maximum par fichier.`;
  };
}

export const nomValable = (v: string) =>
  /[\\/]/.test(v) ? 'Un nom ne contient ni « / » ni « \\ ».' : null;

// ── Accès rapide (épinglés, gardés dans le navigateur) ────────

export interface Epingle {
  path: string;
  name: string;
  type: 'dir' | 'file';
}
const CLE_EPINGLES = 'reborn.files.pins.v1';

export function useEpingles() {
  const [epingles, setEpingles] = useState<Epingle[]>([]);
  useEffect(() => {
    try {
      setEpingles(JSON.parse(localStorage.getItem(CLE_EPINGLES) ?? '[]'));
    } catch {
      // Stockage indisponible ou abîmé : pas d'accès rapide.
    }
  }, []);
  const basculer = useCallback((e: Epingle) => {
    setEpingles((l) => {
      const suite = l.some((x) => x.path === e.path)
        ? l.filter((x) => x.path !== e.path)
        : [...l, e];
      try {
        localStorage.setItem(CLE_EPINGLES, JSON.stringify(suite));
      } catch {
        // Stockage indisponible : l'épingle dure le temps de la page.
      }
      return suite;
    });
  }, []);
  return {
    epingles,
    basculer,
    estEpingle: (chemin: string) => epingles.some((x) => x.path === chemin),
  };
}

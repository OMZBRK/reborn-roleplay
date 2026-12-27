'use client';

import { useEffect, useState, type FormEvent, type ReactNode } from 'react';
import { entier } from '@/components/creatures/reglages';
import { LigneSuivi } from '@/components/pont/Ordres';
import type { Suivi } from '@/components/pont/usePont';
import { BoutonIcone, Button } from '@/components/ui/Button';
import { Field, Input } from '@/components/ui/Field';
import { Icone, type NomIcone } from '@/components/ui/Icone';
import { Chip } from '@/components/ui/Tabs';
import styles from './carte.module.css';
import type { Repere } from './moteur';
import type { Clic, JoueurCarte } from './types';

/** Ce que la page donne à chaque outil. Les trois marchent pareil : cliquer, régler, poser. */
export interface PropsOutil {
  /** Monde affiché. */
  monde: string;
  joueurs: readonly JoueurCarte[];
  /** Dernier clic sur la carte, null tant que rien n'est choisi. */
  clic: Clic | null;
  onClic: (c: Clic | null) => void;
  /** Ce qui va être posé, à montrer sur la carte. */
  onApercu: (r: Repere | null) => void;
  /** Numéro de ce qui est ouvert. */
  fiche: number | null;
  onFiche: (id: number | null) => void;
  /** La fiche ouverte attend un clic pour changer de place. */
  deplace: boolean;
  onDeplacer: (oui: boolean) => void;
  /** Une fiche a des changements pas envoyés. */
  onSale: (oui: boolean) => void;
  onAller: (monde: string, point: { x: number; z: number; rayon?: number }) => void;
  /** Le grade et la double authentification permettent de poser. */
  permis: boolean;
  /** Rien ne peut partir : serveur hors ligne, panel coupé. */
  ferme: boolean;
  /** Ce qui est en place, plutôt que le formulaire. */
  liste: boolean;
}

/** Pousse l'aperçu vers la carte, et le retire en partant. */
export function useApercu(onApercu: (r: Repere | null) => void, repere: Repere | null) {
  const cle = JSON.stringify(repere);
  useEffect(() => {
    onApercu(JSON.parse(cle) as Repere | null);
    return () => onApercu(null);
  }, [cle, onApercu]);
}

/** X et Z : le dernier clic sur la carte, ou ce que l'on tape. */
export function useEndroit(clic: Clic | null) {
  const [xz, setXz] = useState({ x: '', z: '' });
  const point = clic?.type === 'endroit' ? clic : null;
  useEffect(() => setXz({ x: point ? String(point.x) : '', z: point ? String(point.z) : '' }), [point]);
  const [x, z] = [entier(xz.x), entier(xz.z)];
  return { xz, setXz, x, z, vide: xz.x === '' && xz.z === '' };
}

/**
 * Où s'affiche ce que devient un ordre parti d'une fiche. Un retrait la fait
 * disparaître : sa phrase attend sur le volet où l'on revient.
 */
export function useSuiviFiche(suivis: Partial<Record<string, Suivi>>, endroit: string, liste: boolean, sale: boolean) {
  const [retire, setRetire] = useState(false);
  const retour = liste ? 'liste' : 'poser';
  const suivi = suivis[retire ? retour : endroit];
  return { retour, setRetire, suivi: sale && suivi?.ton === 'succes' ? undefined : suivi };
}

export function ChampsEndroit({ xz, setXz, vide, x, z }: ReturnType<typeof useEndroit>) {
  const mauvais = (xz.x !== '' && x === null) || (xz.z !== '' && z === null);
  return (
    <div className={`field ${styles.endroit}`}>
      {vide && <Consigne>Clique sur la carte, à l’endroit voulu.</Consigne>}
      <div className={styles.xz}>
        {(['x', 'z'] as const).map((c) => (
          <Field key={c} label={c.toUpperCase()}>
            {(id) => (
              <Input
                id={id}
                autoComplete="off"
                placeholder="0"
                value={xz[c]}
                onChange={(e) => setXz((v) => ({ ...v, [c]: e.target.value }))}
              />
            )}
          </Field>
        ))}
      </div>
      {mauvais && <p className="error-text">Écris des nombres entiers.</p>}
    </div>
  );
}

/** Le haut d'une fiche. */
export function Entete({
  icone,
  titre,
  children,
  onFermer,
}: {
  icone: NomIcone;
  titre: string;
  children: ReactNode;
  onFermer: () => void;
}) {
  return (
    <div className={styles.entete}>
      <Icone nom={icone} />
      <div className="min-w-0 flex-1">
        <h2 className={styles.titre}>{titre}</h2>
        <p className="help">{children}</p>
      </div>
      <BoutonIcone icone="x" label="Fermer la fiche" onClick={onFermer} />
    </div>
  );
}

/** Ce qu'il faut faire maintenant, bien en vue. */
export const Consigne = ({ children }: { children: ReactNode }) => (
  <p className={styles.consigne}>
    <Icone nom="map-pin" taille={18} />
    <span>{children}</span>
  </p>
);

export function Curseur({
  label,
  dit,
  aide,
  valeur,
  min,
  max,
  onChange,
}: {
  label: string;
  /** La valeur en toutes lettres (« 60 % »). */
  dit: string;
  aide?: ReactNode;
  valeur: number;
  min: number;
  max: number;
  onChange: (v: number) => void;
}) {
  return (
    <Field label={label} compteur={<b className="text-fg">{dit}</b>} aide={aide}>
      {(id) => (
        <input
          id={id}
          type="range"
          className={styles.curseur}
          min={min}
          max={max}
          value={valeur}
          aria-valuetext={dit}
          onChange={(e) => onChange(Number(e.target.value))}
        />
      )}
    </Field>
  );
}

/** Les mêmes noms que le jeu accepte (`Champs.NOM`) : lettres latines, chiffres, ponctuation. */
const NOM_PERMIS = /^[ -~\u00a1-\u024f\u2019]*$/;

export function ChampNom({ valeur, exemple, onChange }: { valeur: string; exemple: string; onChange: (v: string) => void }) {
  const bon = nomPermis(valeur);
  return (
    <Field label="Nom" compteur="facultatif" erreur={bon ? null : 'Lettres, chiffres et ponctuation seulement.'}>
      {(id) => (
        <Input
          id={id}
          maxLength={32}
          autoComplete="off"
          placeholder={exemple}
          aria-invalid={!bon || undefined}
          value={valeur}
          onChange={(e) => onChange(e.target.value)}
        />
      )}
    </Field>
  );
}
export const nomPermis = (nom: string) => NOM_PERMIS.test(nom) && !nom.includes('§');
/** Un nom tel que le jeu l'enregistre (`Champs.nom`) : ’ devient ', rien autour, null s'il est vide. */
export const nomNet = (nom: string | null) => nom?.replaceAll('’', "'").trim() || null;

type Nomme = { nom: string | null };
/** Les champs de `saisie` qui ne valent pas ceux de `reel`. */
export const differe = <T extends Nomme>(saisie: Partial<T>, reel: T) =>
  Object.fromEntries(
    Object.entries(saisie).filter(([c, v]) => (c === 'nom' ? nomNet(v as string | null) : v) !== reel[c as keyof T]),
  ) as Partial<T>;

/**
 * Les champs touchés dans une fiche, et eux seuls : les autres suivent le
 * serveur, où quelqu'un règle peut-être la même chose. Enregistré, ou remis à
 * sa valeur, un champ n'est plus touché.
 */
export function useSaisie<T extends Nomme>(reel: T) {
  const [{ base, saisie }, setEtat] = useState<{ base: T; saisie: Partial<T> }>({ base: reel, saisie: {} });
  if (base !== reel) setEtat({ base: reel, saisie: differe(differe(saisie, base), reel) });
  const regler = (champs: Partial<T>) => setEtat((e) => ({ ...e, saisie: { ...e.saisie, ...champs } }));
  return { saisie, regler };
}

/** Quelques réponses toutes prêtes ; `null` : sans fin. */
export const DUREES: ReadonlyArray<{ min: number | null; label: string }> = [
  { min: 10, label: '10 min' },
  { min: 30, label: '30 min' },
  { min: 60, label: '1 h' },
  { min: 180, label: '3 h' },
  { min: null, label: 'Sans fin' },
];

export function Puces<T>({
  label,
  valeur,
  options,
  onChange,
}: {
  label: string;
  valeur: T;
  options: ReadonlyArray<{ valeur: T; label: string }>;
  onChange: (v: T) => void;
}) {
  return (
    <div className="field" role="group" aria-label={label}>
      <span className="label">{label}</span>
      <div className={styles.puces}>
        {options.map((o) => (
          <Chip key={o.label} actif={o.valeur === valeur} onClick={() => onChange(o.valeur)}>
            {o.label}
          </Chip>
        ))}
      </div>
    </div>
  );
}

/** Un formulaire d'outil : les réglages, puis le bouton toujours à l'écran. */
export function Formule({
  bouton,
  pret,
  ferme,
  suivi,
  vide = false,
  gestes,
  onEnvoyer,
  children,
}: {
  bouton: string;
  pret: boolean;
  /** Serveur hors ligne ou panel coupé. */
  ferme: boolean;
  suivi: Suivi | undefined;
  /** Rien de choisi sur la carte : au téléphone, seule la consigne reste. */
  vide?: boolean;
  /** À côté du bouton : déplacer, retirer… */
  gestes?: ReactNode;
  onEnvoyer: () => void;
  children: ReactNode;
}) {
  const occupe = suivi?.ton === 'cours';
  function envoyer(e: FormEvent) {
    e.preventDefault();
    if (pret && !ferme && !occupe) onEnvoyer();
  }
  return (
    <form onSubmit={envoyer} className={styles.formule} data-vide={vide || undefined}>
      <fieldset disabled={ferme} className={styles.champs}>
        {children}
      </fieldset>
      <div className={styles.pied}>
        <LigneSuivi suivi={suivi} />
        <div className={styles.gestes}>
          <Button type="submit" variante="primary" enCours={occupe} disabled={!pret || ferme}>
            {bouton}
          </Button>
          {gestes}
        </div>
      </div>
    </form>
  );
}

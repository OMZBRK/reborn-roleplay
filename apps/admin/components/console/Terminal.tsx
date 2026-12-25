'use client';

import {
  memo,
  useCallback,
  useDeferredValue,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type KeyboardEvent,
  type ReactNode,
} from 'react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/Button';
import { InputRecherche } from '@/components/ui/Field';
import { EmptyState } from '@/components/ui/States';
import { Segmented } from '@/components/ui/Tabs';
import { pluriel } from '@/lib/format';
import styles from './console.module.css';
import { MOT_GENRE, depuis, enBlocs, enTexte, estAlerte, type Ligne } from './lignes';

type Filtre = 'tout' | 'alertes';

/**
 * Les lignes du serveur : suivi automatique du bas, recherche, filtre, pause,
 * copie. Le texte est toujours posé comme du texte, jamais comme du HTML.
 */
export const Terminal = memo(function Terminal({
  lignes,
  bandeau,
  vide,
}: {
  lignes: readonly Ligne[];
  /** Message au-dessus des lignes (connexion perdue, serveur hors ligne). */
  bandeau?: ReactNode;
  /** Affiché tant qu'aucune ligne n'est arrivée. */
  vide: ReactNode;
}) {
  const [filtre, setFiltre] = useState<Filtre>('tout');
  const [recherche, setRecherche] = useState('');
  /** En pause : les lignes telles qu'elles étaient ; les nouvelles attendent. */
  const [figees, setFigees] = useState<readonly Ligne[] | null>(null);
  /** Dernière ligne vue avant de remonter ; null : on suit le bas. */
  const [vue, setVue] = useState<Ligne | null>(null);

  const cherche = useDeferredValue(recherche.trim().toLowerCase());
  const base = figees ?? lignes;
  const affichees = useMemo(
    () =>
      filtre === 'tout' && !cherche
        ? base
        : base.filter(
            (l) =>
              (filtre === 'tout' || estAlerte(l)) &&
              (!cherche || l.texte.toLowerCase().includes(cherche) || l.source.toLowerCase().includes(cherche)),
          ),
    [base, filtre, cherche],
  );
  const blocs = useMemo(() => enBlocs(affichees), [affichees]);
  const alertes = useMemo(() => lignes.filter((l) => estAlerte(l) && !l.suite).length, [lignes]);

  // ── Suivi du bas ──
  const boite = useRef<HTMLDivElement>(null);
  const contenu = useRef<HTMLDivElement>(null);
  const suivre = useRef(true);
  /** Dernière position connue. Plus haut que ça : c'est l'utilisateur, pas une vieille ligne qui tombe. */
  const hauteur = useRef(0);
  const derniere = useRef<Ligne | undefined>(undefined);
  derniere.current = base[base.length - 1];

  const descendre = useCallback(() => {
    const el = boite.current;
    if (!el) return;
    el.scrollTop = el.scrollHeight;
    hauteur.current = el.scrollTop;
  }, []);

  useLayoutEffect(() => {
    if (suivre.current) descendre();
  }, [blocs, descendre]);

  // Fenêtre redimensionnée, ou bloc dessiné plus haut que prévu : on reste en bas.
  useEffect(() => {
    const ro = new ResizeObserver(() => suivre.current && descendre());
    ro.observe(boite.current!);
    ro.observe(contenu.current!);
    return () => ro.disconnect();
  }, [descendre]);

  function surDefilement() {
    const el = boite.current!;
    const auBas = el.scrollHeight - el.scrollTop - el.clientHeight < 24;
    const remonte = el.scrollTop < hauteur.current - 1;
    hauteur.current = el.scrollTop;
    if (auBas) {
      suivre.current = true;
      setVue(null);
    } else if (remonte && suivre.current) {
      suivre.current = false;
      setVue(derniere.current ?? null);
    }
  }

  function revenirEnBas() {
    suivre.current = true;
    setVue(null);
    descendre();
  }

  function basculerPause() {
    setFigees(figees ? null : lignes);
    if (figees) revenirEnBas();
  }

  // ── Copie ──
  async function copier() {
    const sel = window.getSelection();
    const choisi =
      sel && !sel.isCollapsed && contenu.current?.contains(sel.anchorNode) && contenu.current.contains(sel.focusNode)
        ? sel.toString()
        : null;
    try {
      await navigator.clipboard.writeText(choisi ?? affichees.map(enTexte).join('\n'));
      toast.success(choisi ? 'Sélection copiée' : `${pluriel(affichees.length, 'ligne')} ${affichees.length > 1 ? 'copiées' : 'copiée'}`);
    } catch {
      toast.error('Copie impossible', { description: 'Sélectionne le texte, puis Ctrl C.' });
    }
  }

  function surTouche(e: KeyboardEvent) {
    // Ctrl A : les lignes, pas toute la page.
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'a' && contenu.current) {
      e.preventDefault();
      window.getSelection()?.selectAllChildren(contenu.current);
    }
  }

  /** Arrivées pendant la pause, ou depuis qu'on est remonté. */
  const nouvelles = figees ? depuis(lignes, figees[figees.length - 1]) : vue ? depuis(lignes, vue) : 0;
  const compte = nouvelles > 0 && <span className="compteur">{nouvelles > 999 ? '999+' : nouvelles}</span>;

  return (
    <>
      <div className={styles.outils}>
        <Segmented<Filtre>
          label="Lignes affichées"
          valeur={filtre}
          onChange={setFiltre}
          options={[
            { valeur: 'tout', label: 'Tout' },
            {
              valeur: 'alertes',
              label: (
                <>
                  <span className="max-md:hidden">Avertissements et erreurs</span>
                  <span className="md:hidden">Alertes</span>
                </>
              ),
              n: alertes,
            },
          ]}
        />
        <InputRecherche
          conteneur={styles.recherche}
          raccourci={recherche ? undefined : '/'}
          placeholder="Rechercher"
          aria-label="Rechercher dans les lignes"
          value={recherche}
          onChange={(e) => setRecherche(e.target.value)}
          onKeyDown={(e) => e.key === 'Escape' && setRecherche('')}
        />
        <div className={styles.gestes}>
          <Button icone={figees ? 'play' : 'pause'} aria-pressed={!!figees} onClick={basculerPause}>
            <span className="max-md:sr-only">{figees ? 'Reprendre' : 'Pause'}</span>
            {figees && compte}
          </Button>
          <Button
            icone="copy"
            title="Copier la sélection, ou toutes les lignes affichées"
            // Le clic ne doit pas défaire la sélection.
            onMouseDown={(e) => e.preventDefault()}
            onClick={copier}
            disabled={affichees.length === 0}
          >
            <span className="max-md:sr-only">Copier</span>
          </Button>
        </div>
      </div>

      {bandeau}

      <div className={styles.zone}>
        <div
          ref={boite}
          className={styles.lignes}
          tabIndex={0}
          role="log"
          aria-live="off"
          aria-label="Lignes de la console"
          data-suivi={vue === null || undefined}
          onScroll={surDefilement}
          onKeyDown={surTouche}
        >
          <div ref={contenu}>
            {blocs.map((b, i) => (
              <Bloc
                key={Math.floor(b[0]!.n / 50)}
                lignes={b}
                cherche={cherche}
                // Les deux derniers blocs sont toujours dessinés : le bas tombe juste.
                direct={i >= blocs.length - 2}
              />
            ))}
          </div>
          {affichees.length === 0 && (
            <div className={styles.vide}>
              {base.length === 0 ? (
                vide
              ) : (
                <EmptyState
                  icone="search"
                  titre={cherche ? `Aucune ligne ne contient « ${recherche.trim()} ».` : 'Aucun avertissement, aucune erreur.'}
                  action={
                    <Button
                      onClick={() => {
                        setRecherche('');
                        setFiltre('tout');
                      }}
                    >
                      Tout afficher
                    </Button>
                  }
                />
              )}
            </div>
          )}
        </div>
        {vue && (
          <Button icone="chevron-down" onClick={revenirEnBas} className={styles.retour}>
            Revenir en bas
            {!figees && compte}
          </Button>
        )}
      </div>
    </>
  );
});

const Bloc = memo(
  function Bloc({ lignes, cherche, direct }: { lignes: Ligne[]; cherche: string; direct: boolean }) {
    return (
      <div
        className={styles.bloc}
        style={direct ? { contentVisibility: 'visible' } : { containIntrinsicSize: `auto ${lignes.length * 20}px` }}
      >
        {lignes.map((l) => (
          <Rang key={l.n} ligne={l} cherche={cherche} />
        ))}
      </div>
    );
  },
  // Les lignes ne changent jamais : mêmes bouts et même nombre, même bloc.
  (a, b) =>
    a.cherche === b.cherche &&
    a.direct === b.direct &&
    a.lignes.length === b.lignes.length &&
    a.lignes[0] === b.lignes[0] &&
    a.lignes[a.lignes.length - 1] === b.lignes[b.lignes.length - 1],
);

function Rang({ ligne: l, cherche }: { ligne: Ligne; cherche: string }) {
  const mot = MOT_GENRE[l.genre];
  return (
    <>
      {l.repere && <div className={styles.repere}>{l.repere}</div>}
      <div className={styles.ligne} data-genre={l.genre} data-suite={l.suite ?? undefined}>
        {!l.suite && (
          <>
            <span className={styles.heure}>{l.heure}</span>{' '}
            {mot && (
              <>
                <span className={styles.mot}>{mot}</span>{' '}
              </>
            )}
            {l.source && (
              <span className={styles.source}>
                <Surligne texte={l.source} cherche={cherche} />{' '}
              </span>
            )}
          </>
        )}
        <Surligne texte={l.texte} cherche={cherche} />
      </div>
    </>
  );
}

function Surligne({ texte, cherche }: { texte: string; cherche: string }) {
  if (!cherche) return texte;
  const bas = texte.toLowerCase();
  const morceaux: ReactNode[] = [];
  let i = 0;
  for (let j = bas.indexOf(cherche); j >= 0; j = bas.indexOf(cherche, i)) {
    morceaux.push(texte.slice(i, j), <mark key={j}>{texte.slice(j, j + cherche.length)}</mark>);
    i = j + cherche.length;
  }
  return morceaux.length === 0 ? texte : [...morceaux, texte.slice(i)];
}

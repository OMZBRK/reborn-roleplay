'use client';

import {
  forwardRef,
  useEffect,
  useId,
  useImperativeHandle,
  useRef,
  useState,
  type FormEvent,
  type KeyboardEvent,
} from 'react';
import { Button } from '@/components/ui/Button';
import { Icone, type NomIcone } from '@/components/ui/Icone';
import { Kbd } from '@/components/ui/Kbd';
import styles from './console.module.css';
import { FenetreCommande, champs } from './FenetreCommande';
import { ISSUES, direIssue, enCours, type CommandeEnvoyee, type CommandeProposee } from './types';
import { tapees, type DernierEnvoi } from './useEnvoi';

/** Boutons sous les lignes : ceux dont la commande est permise. `envoi` : part telle quelle. */
const RACCOURCIS: Array<{ commande: string; label: string; envoi?: string }> = [
  { commande: 'list', label: 'Joueurs', envoi: 'list' },
  { commande: 'tps', label: 'TPS', envoi: 'tps' },
  { commande: 'say', label: 'Annonce' },
  { commande: 'tell', label: 'Message privé' },
  { commande: 'kick', label: 'Expulser' },
  { commande: 'time', label: 'Mettre le jour', envoi: 'time set day' },
  { commande: 'time', label: 'Mettre la nuit', envoi: 'time set night' },
  { commande: 'weather', label: 'Beau temps', envoi: 'weather clear' },
  { commande: 'mv', label: 'Mondes', envoi: 'mv list' },
  { commande: 'sa reload', label: 'Recharger les techniques', envoi: 'sa reload' },
];

export interface PoigneeSaisie {
  remplir: (commande: string) => void;
}

/**
 * Champ de commande : boutons des gestes courants, complétion parmi les
 * commandes proposées au grade, flèches pour reprendre une commande déjà
 * tapée, issue du dernier envoi.
 */
export const Saisie = forwardRef<
  PoigneeSaisie,
  {
    serveur: string;
    enLigne: boolean;
    /** Le panel ne reçoit plus la console : rien ne part à l'aveugle. */
    coupe: boolean;
    commandes: CommandeProposee[];
    occupe: boolean;
    envoyer: (commande: string) => Promise<boolean>;
    dernier: DernierEnvoi | null;
    issue: CommandeEnvoyee | null;
  }
>(function Saisie({ serveur, enLigne: allume, coupe, commandes, occupe, envoyer, dernier, issue }, ref) {
  const enLigne = allume && !coupe;
  const [texte, setTexte] = useState('');
  const [liste, setListe] = useState<'fermee' | 'frappe' | 'toutes'>('fermee');
  const [choix, setChoix] = useState(-1);
  /** Rang dans les commandes déjà tapées ; null : on écrit une commande neuve. */
  const [rang, setRang] = useState<number | null>(null);
  const [fenetre, setFenetre] = useState<{ titre: string; proposee: CommandeProposee } | null>(null);
  const champ = useRef<HTMLInputElement>(null);
  const racine = useRef<HTMLDivElement>(null);
  const idListe = useId();

  const frappe = texte.replace(/^[ /]+/, '').toLowerCase();
  const propositions =
    liste === 'toutes'
      ? commandes
      : liste === 'frappe' && frappe
        ? commandes.filter((c) => c.commande.startsWith(frappe) && c.commande !== frappe.trimEnd())
        : [];
  /** Commande reconnue : on rappelle ce qu'il reste à écrire. */
  const rappel =
    liste === 'frappe' && propositions.length === 0
      ? commandes.find((c) => frappe === c.commande || frappe.startsWith(`${c.commande} `))
      : undefined;

  function ecrire(v: string) {
    setTexte(v);
    setListe('frappe');
    setChoix(-1);
    setRang(null);
  }

  /** Met un texte dans le champ, curseur à la fin, sans ouvrir la liste. */
  function poser(v: string) {
    setTexte(v);
    setListe('fermee');
    setChoix(-1);
    champ.current?.focus();
    requestAnimationFrame(() => champ.current?.setSelectionRange(v.length, v.length));
  }

  useImperativeHandle(ref, () => ({ remplir: (v) => poser(v) }));

  function completer(c: CommandeProposee) {
    poser(c.argument ? `${c.commande} ` : c.commande);
    setListe('frappe');
  }

  async function soumettre(e?: FormEvent) {
    e?.preventDefault();
    if (!frappe || occupe || !enLigne) return;
    setListe('fermee');
    if (await envoyer(texte)) {
      setTexte('');
      setRang(null);
    }
  }

  function historique(sens: -1 | 1) {
    const t = tapees(serveur);
    const r = (rang ?? t.length) + sens;
    if (t.length === 0 || r < 0) return;
    setRang(r >= t.length ? null : r);
    poser(t[r] ?? '');
  }

  function surTouche(e: KeyboardEvent) {
    if (e.nativeEvent.isComposing) return;
    const n = propositions.length;
    if (e.key === 'ArrowUp' || e.key === 'ArrowDown') {
      e.preventDefault();
      const sens = e.key === 'ArrowUp' ? -1 : 1;
      if (n > 0) setChoix((c) => (c < 0 ? (sens < 0 ? n - 1 : 0) : (c + sens + n) % n));
      else historique(sens);
    } else if (e.key === 'Tab' && !e.shiftKey && n > 0) {
      e.preventDefault();
      completer(propositions[Math.max(0, choix)]!);
    } else if (e.key === 'Enter' && n > 0 && choix >= 0) {
      e.preventDefault();
      completer(propositions[choix]!);
    } else if (e.key === 'Escape' && liste !== 'fermee') {
      e.stopPropagation();
      setListe('fermee');
    }
  }

  // La liste se referme d'un clic ailleurs, et suit le choix fait au clavier.
  useEffect(() => {
    if (liste === 'fermee') return;
    const dehors = (e: MouseEvent) => !racine.current?.contains(e.target as Node) && setListe('fermee');
    document.addEventListener('mousedown', dehors);
    return () => document.removeEventListener('mousedown', dehors);
  }, [liste]);
  useEffect(() => {
    if (choix >= 0) document.getElementById(`${idListe}-${choix}`)?.scrollIntoView({ block: 'nearest' });
  }, [choix, idListe]);

  const raccourcis = RACCOURCIS.flatMap((r) => {
    const proposee = commandes.find((c) => c.commande === r.commande);
    return proposee ? [{ ...r, proposee }] : [];
  });

  return (
    <div className={styles.saisie} ref={racine}>
      <div className={styles.raccourcis}>
        {raccourcis.map((r) => (
          <Button
            key={r.label}
            taille="sm"
            disabled={!enLigne || occupe}
            title={r.proposee.aide}
            onClick={() =>
              r.envoi ? void envoyer(r.envoi) : setFenetre({ titre: r.label, proposee: r.proposee })
            }
          >
            {r.label}
          </Button>
        ))}
        {commandes.length > 0 && (
          <Button
            variante="ghost"
            taille="sm"
            disabled={!enLigne}
            aria-expanded={liste === 'toutes'}
            className={styles.toutes}
            onClick={() => {
              setListe((l) => (l === 'toutes' ? 'fermee' : 'toutes'));
              setChoix(-1);
              champ.current?.focus({ preventScroll: true });
            }}
          >
            Toutes les commandes
          </Button>
        )}
      </div>

      <form className={styles.champ} onSubmit={soumettre}>
        <div className={`input-icone ${styles.entree}`}>
          <Icone nom="chevron-right" taille={16} />
          <input
            ref={champ}
            className="input input-lg"
            placeholder={coupe ? 'Connexion perdue' : enLigne ? 'Écris une commande' : 'Le serveur est hors ligne'}
            aria-label="Commande"
            role="combobox"
            aria-expanded={propositions.length > 0}
            aria-controls={idListe}
            aria-autocomplete="list"
            aria-activedescendant={choix >= 0 ? `${idListe}-${choix}` : undefined}
            autoComplete="off"
            autoCapitalize="none"
            autoCorrect="off"
            spellCheck={false}
            maxLength={260}
            disabled={!enLigne}
            value={texte}
            onChange={(e) => ecrire(e.target.value)}
            onKeyDown={surTouche}
          />
        </div>
        <Button type="submit" variante="primary" icone="send" enCours={occupe} disabled={!enLigne || !frappe} className={styles.envoyer}>
          Envoyer
        </Button>

        {(propositions.length > 0 || rappel) && (
          <div className={`pop ${styles.liste}`}>
            {rappel ? (
              <div className={styles.rappel}>
                <code>
                  {rappel.commande} {rappel.argument && <i>{champs(rappel.argument).length ? rappel.argument : `(ex. ${rappel.argument})`}</i>}
                </code>
                <span>{rappel.aide}</span>
              </div>
            ) : (
              <div role="listbox" id={idListe} aria-label="Commandes">
                {propositions.map((c, i) => (
                  <button
                    key={c.commande}
                    id={`${idListe}-${i}`}
                    type="button"
                    role="option"
                    tabIndex={-1}
                    aria-selected={i === choix}
                    className={styles.proposition}
                    onMouseDown={(e) => e.preventDefault()}
                    onClick={() => completer(c)}
                  >
                    <code>
                      {c.commande} {c.argument && <i>{c.argument}</i>}
                    </code>
                    <span>{c.aide}</span>
                  </button>
                ))}
              </div>
            )}
          </div>
        )}
      </form>

      <Issue dernier={dernier} issue={issue} touches={enLigne} />

      {fenetre && (
        <FenetreCommande
          titre={fenetre.titre}
          proposee={fenetre.proposee}
          serveur={serveur}
          onEnvoyer={async (c) => {
            // Refusée ou annulée : elle reste dans le champ, rien n'est à retaper.
            if (!(await envoyer(c))) poser(c);
          }}
          onFermer={() => setFenetre(null)}
        />
      )}
    </div>
  );
});

const ICONES: Partial<Record<CommandeEnvoyee['etat'], NomIcone>> = {
  faite: 'circle-check',
  refusee: 'circle-x',
  erreur: 'circle-x',
  inconnue: 'triangle-alert',
  mal_ecrite: 'triangle-alert',
  expiree: 'clock',
  sans_reponse: 'info',
};

/** Ce qu'a donné la dernière commande ; sinon, les touches utiles. */
function Issue({
  dernier,
  issue,
  touches,
}: {
  dernier: DernierEnvoi | null;
  issue: CommandeEnvoyee | null;
  touches: boolean;
}) {
  if (!dernier) {
    return (
      <div className={`hints ${styles.issue} ${styles.touches}`} hidden={!touches}>
        <Kbd>Entrée</Kbd> envoyer <Kbd>Tab</Kbd> compléter <Kbd>↑</Kbd> reprendre une commande
      </div>
    );
  }
  const etat = issue?.etat ?? 'attente';
  const ton = dernier.refus ? 'danger' : ISSUES[etat].ton;
  return (
    <div className={styles.issue} data-ton={ton} data-refus={!!dernier.refus} role="status">
      {!dernier.refus && enCours(etat) ? (
        <span className="spin" aria-hidden />
      ) : (
        <Icone nom={dernier.refus ? 'circle-x' : (ICONES[etat] ?? 'info')} taille={16} />
      )}
      <code>/{dernier.commande.replace(/^\/+/, '')}</code>
      <span>{dernier.refus ?? (issue ? direIssue(issue) : ISSUES[etat].label)}</span>
    </div>
  );
}

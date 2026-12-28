// Pièces de formulaire de la candidature, au style « Affiches ». Les champs d'une ligne et
// les textes longs viennent du socle (components/affiches) ; ici, ce qui n'existe que là :
//   - compteur sous le texte (« 141 caractères, il en faut au moins 150 »), le texte n'est
//     jamais coupé, ce qui dépasse est dit tout de suite ;
//   - âge en simple nombre, sans calendrier ;
//   - réponses au choix, case à cocher, état de l'enregistrement automatique.
//
// `ancre` pose data-champ : « Aller au champ » (étape Envoi) y mène et y met le curseur.

import { useId, useState, type CSSProperties, type KeyboardEvent, type ReactNode } from "react";
import { AlertCircle, Check, ChevronDown, ChevronUp } from "lucide-react";
import type { Bornes } from "../../lib/candidature";
import { cn } from "../../lib/cn";
import { ORDI } from "../../lib/plateforme";
import { indexSuivant, ZoneTexte } from "../affiches";
import { Markdown } from "../Markdown";
import { heure, jourMois, memeJour } from "./format";
import { etatTexte, longueur, mots, nombre } from "./regles";

// ──────────────────────────────────────────────────────
//  Groupe : nom, commande, aide ou erreur dessous
// ──────────────────────────────────────────────────────

type GroupeProps = {
  label: ReactNode;
  /** Champ nommé par le label ; absent pour des réponses au choix. */
  htmlFor?: string;
  droite?: ReactNode;
  aide?: ReactNode;
  erreur?: string | null;
  children: ReactNode;
  className?: string;
  ancre?: string;
};

/** Même dessin que les champs du socle, autour d'une commande quelconque. */
export function Groupe({ label, htmlFor, droite, aide, erreur, children, className, ancre }: GroupeProps) {
  return (
    <div className={cn("af-champ", className)} data-champ={ancre}>
      <div className="af-champ-tete">
        {htmlFor ? (
          <label className="af-champ-nom" htmlFor={htmlFor}>
            {label}
          </label>
        ) : (
          <span className="af-champ-nom">{label}</span>
        )}
        {droite && <span className="af-champ-mot">{droite}</span>}
      </div>
      {children}
      {erreur ? (
        <p id={htmlFor && `${htmlFor}-mot`} className="af-champ-erreur" role="alert">
          <AlertCircle aria-hidden />
          <span>{erreur}</span>
        </p>
      ) : (
        aide && (
          <p id={htmlFor && `${htmlFor}-mot`} className="af-champ-mot af-champ-mot--sous">
            {aide}
          </p>
        )
      )}
    </div>
  );
}

// ──────────────────────────────────────────────────────
//  Textes longs
// ──────────────────────────────────────────────────────

/** « 141 caractères, il en faut au moins 150 », puis « 1 840 caractères sur 12 000 ». */
export function Compteur({ valeur, bornes, avecMots = false }: { valeur: string; bornes: Bornes; avecMots?: boolean }) {
  const n = longueur(valeur);
  const etat = etatTexte(valeur, bornes);
  const m = mots(valeur);
  const s = n > 1 ? "s" : "";
  return (
    <span className="cnd-compte" data-etat={etat} aria-live="polite">
      <span>
        {etat === "vide"
          ? `Entre ${nombre(bornes.min)} et ${nombre(bornes.max)} caractères`
          : etat === "court"
            ? `${nombre(n)} caractère${s}, il en faut au moins ${nombre(bornes.min)}`
            : `${nombre(n)} caractères sur ${nombre(bornes.max)}`}
      </span>
      {avecMots && m > 0 && (
        <span>
          {nombre(m)} mot{m > 1 ? "s" : ""}
        </span>
      )}
    </span>
  );
}

/** Texte long complet : nom, zone qui grandit, compteur ou erreur dessous. */
export function ChampTexte({
  label,
  valeur,
  onChange,
  bornes,
  message,
  forcer = false,
  erreurApi,
  placeholder,
  lignes,
  ancre,
}: {
  label: string;
  valeur: string;
  onChange: (v: string) => void;
  bornes: Bornes;
  /** Message calculé (messageTexte) ; affiché à la sortie du champ, ou si `forcer`. */
  message: string | null;
  /** Montrer le message même sans être passé par le champ (après un envoi refusé). */
  forcer?: boolean;
  /** Message renvoyé par l'API pour ce champ (prioritaire). */
  erreurApi?: string;
  placeholder?: string;
  lignes?: number;
  ancre?: string;
}) {
  const [quitte, setQuitte] = useState(false);
  // Trop long : signalé tout de suite, même pendant la frappe (rien n'est coupé).
  const trop = longueur(valeur) > bornes.max;
  const visible = (quitte || forcer || trop) && message !== null;
  return (
    <div data-champ={ancre}>
      <ZoneTexte
        label={label}
        valeur={valeur}
        onChange={onChange}
        onBlur={() => setQuitte(true)}
        placeholder={placeholder}
        lignes={lignes}
        aide={<Compteur valeur={valeur} bornes={bornes} />}
        erreur={erreurApi ?? (visible ? message : null)}
      />
    </div>
  );
}

// ──────────────────────────────────────────────────────
//  Nombre (âges)
// ──────────────────────────────────────────────────────

/** Deux chiffres au plus ; flèches haut et bas, ou les deux petits boutons. */
export function ChampNombre({
  id,
  valeur,
  onChange,
  min,
  max,
  invalide,
  onBlur,
  aDroite,
}: {
  id: string;
  valeur: string;
  onChange: (v: string) => void;
  min: number;
  max: number;
  invalide?: boolean;
  onBlur?: () => void;
  aDroite?: ReactNode;
}) {
  const pas = (delta: number) => {
    const n = Number(valeur);
    const base = valeur !== "" && Number.isFinite(n) ? n : delta > 0 ? min - 1 : max + 1;
    onChange(String(Math.min(max, Math.max(min, base + delta))));
  };
  return (
    <div className="cnd-nombre">
      <input
        id={id}
        className="af-saisie"
        inputMode="numeric"
        autoComplete="off"
        maxLength={2}
        value={valeur}
        aria-invalid={invalide || undefined}
        aria-describedby={`${id}-mot`}
        onChange={(e) => onChange(e.target.value.replace(/[^0-9]/g, ""))}
        onBlur={onBlur}
        onKeyDown={(e) => {
          if (e.key !== "ArrowUp" && e.key !== "ArrowDown") return;
          e.preventDefault();
          pas(e.key === "ArrowUp" ? 1 : -1);
        }}
      />
      <span className="cnd-nombre-pas">
        <button type="button" tabIndex={-1} aria-label="Plus" onClick={() => pas(1)}>
          <ChevronUp aria-hidden />
        </button>
        <button type="button" tabIndex={-1} aria-label="Moins" onClick={() => pas(-1)}>
          <ChevronDown aria-hidden />
        </button>
      </span>
      {aDroite && <span className="af-champ-mot">{aDroite}</span>}
    </div>
  );
}

// ──────────────────────────────────────────────────────
//  Réponses au choix (liste fermée : code stocké, libellé affiché)
// ──────────────────────────────────────────────────────

/** Flèches, Début et Fin entre les réponses d'un groupe role="radiogroup". */
export function toucheRadio(e: KeyboardEvent<HTMLElement>): void {
  const radios = Array.from(e.currentTarget.querySelectorAll<HTMLButtonElement>('[role="radio"]:not(:disabled)'));
  const i = radios.findIndex((el) => el === document.activeElement);
  const suivant = i < 0 ? -1 : indexSuivant(e.key, i, radios.length, "deux");
  if (suivant < 0) return;
  e.preventDefault();
  radios[suivant].focus();
  radios[suivant].click();
}

/** Seule la réponse choisie est dans l'ordre de Tab (la première si rien n'est choisi). */
export const tabRadio = (choisi: boolean, rien: boolean, i: number) => (choisi || (rien && i === 0) ? 0 : -1);

export function Segments<T extends string>({
  options,
  valeur,
  onChange,
  label,
}: {
  options: { valeur: T; libelle: string }[];
  valeur: T | null;
  onChange: (v: T) => void;
  label: string;
}) {
  return (
    <div className="cnd-segments" role="radiogroup" aria-label={label} onKeyDown={toucheRadio}>
      {options.map((o, i) => (
        <button
          key={o.valeur}
          type="button"
          role="radio"
          aria-checked={valeur === o.valeur}
          tabIndex={tabRadio(valeur === o.valeur, valeur === null, i)}
          onClick={() => onChange(o.valeur)}
        >
          {o.libelle}
        </button>
      ))}
    </div>
  );
}

// ──────────────────────────────────────────────────────
//  Case à cocher
// ──────────────────────────────────────────────────────

export function Case({ coche, onChange, children, aide }: { coche: boolean; onChange: (v: boolean) => void; children: ReactNode; aide?: ReactNode }) {
  const id = useId();
  return (
    <div className="cnd-case">
      <label>
        <input
          type="checkbox"
          checked={coche}
          aria-describedby={aide ? id : undefined}
          onChange={(e) => onChange(e.target.checked)}
        />
        <span className="cnd-case-carre" aria-hidden>
          <Check />
        </span>
        <span>{children}</span>
      </label>
      {aide && (
        <p id={id} className="af-champ-mot">
          {aide}
        </p>
      )}
    </div>
  );
}

// ──────────────────────────────────────────────────────
//  Enregistrement automatique
// ──────────────────────────────────────────────────────

/** « refuse » : l'API refuse le brouillon (texte au-delà de deux fois son
 *  maximum) ; nouvel essai à la prochaine modification seulement. */
export type EtatEnregistrement = "enregistre" | "enregistrement" | "hors-ligne" | "echec" | "refuse" | "local";

/** « Enregistré à 14 h 32 » : `le` est l'heure du brouillon que le serveur garde. */
export function Enregistrement({ etat, le }: { etat: EtatEnregistrement; le: Date | null }) {
  const texte: Record<EtatEnregistrement, string> = {
    enregistre: le
      ? `Enregistré ${memeJour(le, new Date()) ? `à ${heure(le)}` : `le ${jourMois(le)}`}`
      : "Tout s’enregistre au fil de la saisie",
    enregistrement: "Enregistrement…",
    "hors-ligne": `Hors ligne, gardé sur ce ${ORDI}`,
    echec: "Échec, nouvel essai dans 10 s",
    refuse: "Non enregistré, un texte est trop long",
    local: `Gardé sur ce ${ORDI}`,
  };
  return (
    <p className="cnd-enregistre" data-souci={["hors-ligne", "echec", "refuse"].includes(etat) || undefined} role="status" aria-live="polite">
      {texte[etat]}
    </p>
  );
}

// ──────────────────────────────────────────────────────
//  Texte du joueur mis en forme, sans lien actif
// ──────────────────────────────────────────────────────

/**
 * Markdown d'un texte du joueur (aperçu de l'histoire, relecture, « Mon
 * dossier »). Le texte passe par markdownSur (ni HTML ni lien écrit), mais le
 * Markdown devine encore les adresses nues (https://…, www.…) : un clic
 * remplacerait la fenêtre du launcher par le site. Ces clics sont bloqués.
 */
export function MarkdownSansLien({ content, className }: { content: string; className?: string }) {
  return (
    <div
      className={cn("cnd-md", className)}
      onClickCapture={(e) => {
        if ((e.target as HTMLElement).closest("a")) e.preventDefault();
      }}
    >
      <Markdown content={content} />
    </div>
  );
}

// ──────────────────────────────────────────────────────
//  Emblème du mod, teinté par la couleur du texte (masque CSS)
// ──────────────────────────────────────────────────────

/** Les emblèmes du mod sont blancs sur fond transparent : ils servent de masque et prennent
 *  la couleur du texte. */
export function Emblem({ src, taille, className }: { src: string | undefined; taille: number; className?: string }) {
  const style: CSSProperties = { width: taille, height: taille };
  if (src) style.WebkitMaskImage = style.maskImage = `url("${src}")`;
  return <span aria-hidden className={cn(src && "cnd-embleme", className)} style={style} />;
}

import {
  useId,
  useLayoutEffect,
  useRef,
  type InputHTMLAttributes,
  type KeyboardEvent,
  type ReactNode,
  type Ref,
  type RefObject,
  type TextareaHTMLAttributes,
} from "react";
import { AlertCircle, Search, X } from "lucide-react";
import { cn } from "../../lib/cn";
import { TOUCHE } from "../../lib/plateforme";

type Cadre = {
  label: ReactNode;
  /** À droite du nom : un compteur, « facultatif ». */
  droite?: ReactNode;
  aide?: ReactNode;
  /** Annoncée dès qu'elle apparaît ; elle prend la place de l'aide. */
  erreur?: ReactNode;
  className?: string;
};

function CadreChamp({ id, label, droite, aide, erreur, className, children }: Cadre & { id: string; children: ReactNode }) {
  return (
    <div className={cn("af-champ", className)}>
      <div className="af-champ-tete">
        <label htmlFor={id} className="af-champ-nom">
          {label}
        </label>
        {droite && <span className="af-champ-mot">{droite}</span>}
      </div>
      {children}
      {erreur ? (
        <p id={`${id}-mot`} role="alert" className="af-champ-erreur">
          <AlertCircle aria-hidden />
          <span>{erreur}</span>
        </p>
      ) : (
        aide && (
          <p id={`${id}-mot`} className="af-champ-mot af-champ-mot--sous">
            {aide}
          </p>
        )
      )}
    </div>
  );
}

const liens = (id: string, c: Cadre) => ({
  "aria-invalid": c.erreur ? (true as const) : undefined,
  "aria-describedby": c.erreur || c.aide ? `${id}-mot` : undefined,
});

type PropsChamp = Cadre &
  Omit<InputHTMLAttributes<HTMLInputElement>, "onChange" | "value" | "className"> & {
    valeur: string;
    onChange: (valeur: string) => void;
    ref?: Ref<HTMLInputElement>;
  };

/** Champ d'une ligne : nom, aide ou erreur dessous. */
export function Champ({ label, droite, aide, erreur, className, valeur, onChange, id, ref, ...reste }: PropsChamp) {
  const auto = useId();
  const ici = id ?? auto;
  const cadre = { label, droite, aide, erreur, className };
  return (
    <CadreChamp id={ici} {...cadre}>
      <input ref={ref} type="text" {...reste} {...liens(ici, cadre)} id={ici} className="af-saisie" value={valeur} onChange={(e) => onChange(e.target.value)} />
    </CadreChamp>
  );
}

type PropsZone = Cadre &
  Omit<TextareaHTMLAttributes<HTMLTextAreaElement>, "onChange" | "value" | "className" | "rows"> & {
    valeur: string;
    onChange: (valeur: string) => void;
    /** Hauteur de départ ; la zone grandit avec le texte, jusqu'à 60 % de la fenêtre. */
    lignes?: number;
    zoneRef?: RefObject<HTMLTextAreaElement | null>;
  };

/** Texte long : la zone grandit avec ce qu'on écrit, puis défile. */
export function ZoneTexte({ label, droite, aide, erreur, className, valeur, onChange, lignes = 4, zoneRef, id, ...reste }: PropsZone) {
  const auto = useId();
  const ici = id ?? auto;
  const local = useRef<HTMLTextAreaElement>(null);
  const ref = zoneRef ?? local;
  const cadre = { label, droite, aide, erreur, className };

  useLayoutEffect(() => {
    const el = ref.current;
    if (!el) return;
    const max = Math.round(window.innerHeight * 0.6);
    el.style.height = "auto";
    const voulu = el.scrollHeight + 2;
    el.style.height = `${Math.min(voulu, max)}px`;
    el.style.overflowY = voulu > max ? "auto" : "hidden";
  }, [valeur, ref]);

  return (
    <CadreChamp id={ici} {...cadre}>
      <textarea {...reste} {...liens(ici, cadre)} ref={ref} id={ici} rows={lignes} className="af-saisie af-defile" value={valeur} onChange={(e) => onChange(e.target.value)} />
    </CadreChamp>
  );
}

type PropsRecherche = {
  valeur: string;
  onChange: (valeur: string) => void;
  /** Ce qu'on cherche, pour les lecteurs d'écran (« Rechercher dans le règlement »). */
  etiquette: string;
  placeholder?: string;
  /** Affiche le raccourci Ctrl+F dans l'infobulle ; la page branche la touche avec `ref`. */
  raccourci?: boolean;
  /** Le champ prend le focus en arrivant à l'écran. */
  autoFocus?: boolean;
  className?: string;
  ref?: RefObject<HTMLInputElement | null>;
};

/** Champ de recherche au trait ; Échap ou la croix l'effacent. */
export function Recherche({ valeur, onChange, etiquette, placeholder = "Chercher", raccourci = false, autoFocus, className, ref }: PropsRecherche) {
  const local = useRef<HTMLInputElement>(null);
  const champ = ref ?? local;
  const touche = (e: KeyboardEvent) => {
    if (e.key !== "Escape" || !valeur) return;
    e.preventDefault();
    e.stopPropagation();
    onChange("");
  };
  return (
    <div className={cn("af-recherche", className)} title={raccourci ? `${TOUCHE}+F` : undefined}>
      <Search aria-hidden />
      <input
        ref={champ}
        type="search"
        value={valeur}
        placeholder={placeholder}
        aria-label={etiquette}
        spellCheck={false}
        autoFocus={autoFocus}
        onChange={(e) => onChange(e.target.value)}
        onKeyDown={touche}
      />
      {valeur && (
        <button
          type="button"
          aria-label="Effacer la recherche"
          onClick={() => {
            onChange("");
            champ.current?.focus();
          }}
        >
          <X aria-hidden />
        </button>
      )}
    </div>
  );
}

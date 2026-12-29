import { useEffect, useRef, type ReactNode } from "react";
import { AnimatePresence, motion } from "framer-motion";
import { useLocation, useNavigate, useSearchParams } from "react-router";
import type { NomPied } from "./images";
import { PiedDecor } from "./TitrePage";

// Une page à lire en trois vues, chacune à son adresse : l'ouverture (/rules), les cartes
// (/rules?vue=themes) et la fiche (/rules/hrp). Le bouton précédent du système passe de
// l'une à l'autre, et la barre latérale ramène à l'ouverture.

export type Vue = "ouverture" | "cartes" | "fiche";

const RANG: Record<Vue, number> = { ouverture: 0, cartes: 1, fiche: 2 };

/** La vue demandée par l'adresse, et les chemins de l'une à l'autre. */
export function useVues({ base, cartes, fiche }: { base: string; cartes: string; fiche: boolean }) {
  const [params] = useSearchParams();
  const naviguer = useNavigate();
  const lieu = useLocation();
  const venu = (lieu.state as { de?: Vue } | null)?.de;
  /** L'étape affichée, null dès qu'un pas est parti. */
  const ici = useRef<string | null>(null);
  ici.current = lieu.key;
  const adresse = `${base}?vue=${cartes}`;
  const vue: Vue = fiche ? "fiche" : params.get("vue") === cartes ? "cartes" : "ouverture";
  /** Un seul pas par vue : celle qui s'efface reste cliquable un instant (double clic, Entrée tenue). */
  const unPas = (pas: () => void) => () => {
    if (ici.current !== lieu.key) return;
    ici.current = null;
    pas();
  };
  // Remonter défait le dernier pas quand on vient de là ; sinon (lien direct), il le remplace.
  const remonter = (de: Vue, a: string) => unPas(() => void (venu === de ? naviguer(-1) : naviguer(a, { replace: true })));
  return {
    vue,
    versCartes: unPas(() => void naviguer(adresse, { state: { de: "ouverture" } })),
    versOuverture: remonter("ouverture", base),
    retour: remonter("cartes", adresse),
  };
}

const DECALAGE = 40;
const POSES = {
  entre: (sens: number) => ({ opacity: 0, y: sens * DECALAGE }),
  ici: { opacity: 1, y: 0, transition: { duration: 0.45, ease: [0.16, 1, 0.3, 1] as const } },
  sort: (sens: number) => ({ opacity: 0, y: -sens * DECALAGE, transition: { duration: 0.18, ease: "easeIn" as const } }),
};

/** Change de vue à la verticale : on descend vers les cartes et la fiche, on remonte vers l'ouverture. */
export function Volets({ vue, cle, pied, children }: { vue: Vue; cle: string; pied: NomPied; children: ReactNode }) {
  const page = useRef<HTMLDivElement>(null);
  const avant = useRef(vue);
  const sens = useRef(1);
  if (avant.current !== vue) {
    sens.current = RANG[vue] > RANG[avant.current] ? 1 : -1;
    avant.current = vue;
  }
  return (
    <div ref={page} className="af-volets">
      {vue !== "ouverture" && <PiedDecor decor={pied} />}
      {/* La vue suivante se lit depuis son début. */}
      <AnimatePresence
        mode="wait"
        initial={false}
        custom={sens.current}
        onExitComplete={() => page.current?.closest(".reborn-route-view")?.scrollTo(0, 0)}
      >
        <motion.div key={cle} custom={sens.current} variants={POSES} initial="entre" animate="ici" exit="sort" className="af-volet">
          <Arrivee>{children}</Arrivee>
        </motion.div>
      </AnimatePresence>
    </div>
  );
}

/** Après un changement de vue, le focus va au titre : le clavier et les lecteurs d'écran suivent. */
function Arrivee({ children }: { children: ReactNode }) {
  const vue = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const el = vue.current;
    // Première vue de la page, ou commande déjà choisie (recherche, carte d'où l'on revient) : rien à faire.
    if (!el || document.activeElement !== document.body || el.contains(document.activeElement)) return;
    el.querySelector<HTMLElement>("[data-titre-page]")?.focus({ preventScroll: true });
  }, []);
  return (
    <div ref={vue} className="af-arrivee">
      {children}
    </div>
  );
}

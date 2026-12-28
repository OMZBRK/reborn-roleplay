import { useEffect, useState } from "react";

// Le décor de l'accueil suit l'heure du PC : la nuit de 22 h à 6 h, le couchant sinon.

const TOMBE = 22;
const LEVE = 6;

const estNuit = (d: Date) => d.getHours() >= TOMBE || d.getHours() < LEVE;

/** Le prochain changement de décor, à l'heure du PC. */
function prochain(d: Date): Date {
  const p = new Date(d);
  const h = d.getHours();
  p.setHours(h < LEVE ? LEVE : h < TOMBE ? TOMBE : 24 + LEVE, 0, 1, 0);
  return p;
}

export function useNuit(): boolean {
  const [nuit, setNuit] = useState(() => estNuit(new Date()));
  useEffect(() => {
    let id = 0;
    const relire = () => {
      const d = new Date();
      setNuit(estNuit(d));
      window.clearTimeout(id);
      id = window.setTimeout(relire, prochain(d).getTime() - d.getTime());
    };
    // Une minuterie s'arrête pendant la veille du PC : on relit au retour.
    const retour = () => {
      if (!document.hidden) relire();
    };
    relire();
    document.addEventListener("visibilitychange", retour);
    window.addEventListener("focus", retour);
    return () => {
      window.clearTimeout(id);
      document.removeEventListener("visibilitychange", retour);
      window.removeEventListener("focus", retour);
    };
  }, []);
  return nuit;
}

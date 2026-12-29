// Les images que le launcher garde d'une page à l'autre, pour ne pas les refaire à chaque visite.

const PHOTOS = new Map<string, HTMLImageElement>();

/**
 * Retient une image du launcher, par son adresse. Sans personne pour la retenir, le navigateur
 * l'oublie avec la page et en refait une copie à la visite suivante, sans rendre l'ancienne tout de
 * suite : la mémoire montait à chaque page. Ici, une référence par adresse, et toutes les pages
 * partagent la même copie. Pas pour les captures du joueur, trop lourdes et trop nombreuses.
 */
export function garderAdresse(adresse: string): void {
  if (PHOTOS.has(adresse)) return;
  const copie = new Image();
  copie.src = adresse;
  PHOTOS.set(adresse, copie);
}

/** La même chose pour une balise, une fois chargée. Jamais la balise elle-même : elle retiendrait toute sa page. */
export function garderPhoto({ currentSrc, src }: HTMLImageElement): void {
  garderAdresse(currentSrc || src);
}

type Place<T> = { cle: string; chose: T };

/**
 * Deux places pour ce qui est long à refaire : celle de l'accueil et celle de la dernière page. Une
 * seule, l'accueil, sur un petit PC. Ce qui en est pris n'y est plus : la réserve ne jette donc
 * jamais une chose encore à l'écran.
 */
export class Reserve<T> {
  private accueil: Place<T> | null = null;
  private derniere: Place<T> | null = null;
  // Celle d'avant ne part qu'au bout d'un instant : entre deux pages, on range l'une juste avant
  // de reprendre l'autre.
  private sortante: Place<T> | null = null;
  private minuterie: ReturnType<typeof setTimeout> | undefined;
  private readonly petitPc: boolean;
  private readonly jeter: (chose: T) => void;

  constructor(petitPc: boolean, jeter: (chose: T) => void) {
    this.petitPc = petitPc;
    this.jeter = jeter;
  }

  prendre(cle: string): T | null {
    for (const place of ["accueil", "derniere", "sortante"] as const) {
      const p = this[place];
      if (p?.cle !== cle) continue;
      this[place] = null;
      return p.chose;
    }
    return null;
  }

  ranger(cle: string, chose: T, accueil: boolean): void {
    if (accueil) {
      const avant = this.accueil;
      this.accueil = { cle, chose };
      if (avant) this.jeter(avant.chose);
      return;
    }
    if (this.petitPc) return this.jeter(chose);
    this.lacher();
    this.sortante = this.derniere;
    this.derniere = { cle, chose };
    if (this.sortante) this.minuterie = setTimeout(() => this.lacher(), 1000);
  }

  vider(): void {
    const places = [this.accueil, this.derniere];
    this.lacher();
    this.accueil = this.derniere = null;
    for (const p of places) if (p) this.jeter(p.chose);
  }

  private lacher(): void {
    clearTimeout(this.minuterie);
    const p = this.sortante;
    this.sortante = null;
    if (p) this.jeter(p.chose);
  }
}

/** Moins de 6 Go : le navigateur arrondit la mémoire du PC à 2, 4 ou 8 Go, et 6 Go tombe sur 4. */
export function estPetitPc(): boolean {
  return ((navigator as { deviceMemory?: number }).deviceMemory ?? 8) < 8;
}

import { traceIcone, type NomIcone } from '@/components/ui/Icone';
import type { Tuile } from './types';

/**
 * Le dessin de la carte, sans React : un seul `<canvas>`, redessiné seulement
 * quand la vue ou ce qu'elle montre a changé. Rien ne tourne quand rien ne
 * bouge. Unités : le bloc pour le monde, le pixel CSS pour l'écran.
 */

/** Côté d'une tuile, en blocs et en pixels. */
const TUILE = 256;
/** Côté de sa réduction, gardée pour la vue de loin. */
const PETITE = 64;
/** Pixels par bloc, de loin et de près. */
const ZOOM_MIN = 1 / 16;
const ZOOM_MAX = 16;
/** Tuiles entières gardées en mémoire (256 Ko chacune) ; au-delà, celles hors de l'écran partent. */
const GRANDES_MAX = 300;
const CHARGEMENTS_MAX = 6;
const REESSAI_MS = 10_000;
const TOUR = 2 * Math.PI;

/** Une chose montrée sur la carte. */
export interface Repere {
  /** « zone:12 », « lumiere:4 », « joueur:<uuid> » ; vide pour ce qui n'est pas encore posé. */
  cle: string;
  genre: 'zone' | 'lumiere' | 'joueur' | 'creature';
  x: number;
  z: number;
  /** Portée en blocs, 0 sans portée. */
  rayon: number;
  /** Jeton de couleur du kit (app/globals.css). */
  couleur: string;
  icone?: NomIcone;
  nom: string | null;
  eteint?: boolean;
  /** Visage d'un joueur. */
  image?: string;
}

export interface Contenu {
  /** Adresse d'une tuile, avec `{x}`, `{z}` et `{v}` à remplacer. */
  adresse: string;
  tuiles: readonly Tuile[];
  /** Du fond vers le dessus. */
  reperes: readonly Repere[];
  /** Ce que l'on va poser, en pointillés. */
  apercu: Repere | null;
  /** `cle` du repère dont la fiche est ouverte. */
  choisi: string | null;
}

export interface Ecoute {
  /** `direct` : sur le repère lui-même, pas seulement dans sa portée. */
  clic(x: number, z: number, vise: Repere | null, direct: boolean): void;
  /** Bloc sous la souris, ou null si elle est partie. */
  survol(bloc: { x: number; z: number } | null, vise: Repere | null): void;
  /** Le milieu de la vue vient d'entrer dans une partie jamais dessinée, ou d'en sortir. */
  trou(oui: boolean): void;
}

interface TuileVue extends Tuile {
  petite?: { v: string; image: ImageBitmap };
  grande?: { v: string; image: ImageBitmap };
  enVol?: boolean;
}

const borner = (v: number, min: number, max: number) => Math.min(max, Math.max(min, v));

export class Moteur {
  /** Coin haut gauche en blocs, et pixels par bloc. */
  private x = 0;
  private z = 0;
  private e = 1;
  private l = 0;
  private h = 0;
  private dpr = 1;
  private readonly ctx: CanvasRenderingContext2D;
  private contenu: Contenu = { adresse: '', tuiles: [], reperes: [], apercu: null, choisi: null };
  private readonly tuiles = new Map<string, TuileVue>();
  private aCharger: TuileVue[] = [];
  private enVol = 0;
  /** Préparer une tuile occupe la page quelques millisecondes : une par image, jamais six d'un coup. */
  private tour: Promise<unknown> = Promise.resolve();
  private readonly echecs = new Set<string>();
  private readonly sprites = new Map<string, HTMLCanvasElement>();
  private readonly visages = new Map<string, HTMLImageElement | null>();
  private readonly couleurs = new Map<string, string>();
  private image = 0;
  private trou: boolean | null = null;
  private readonly fin = new AbortController();
  private readonly taille: ResizeObserver;
  /** Doigts posés, ou bouton tenu. */
  private readonly doigts = new Map<number, { x: number; y: number }>();
  private glisse = false;
  /** Un outil est pris : un clic pose, il n'ouvre que le repère touché. */
  pose = false;

  constructor(
    private readonly canvas: HTMLCanvasElement,
    private readonly ecoute: Ecoute,
    /** Appelé une fois la taille connue : à lui de choisir la première vue. */
    pret: () => void,
  ) {
    this.ctx = canvas.getContext('2d', { alpha: false })!;
    this.taille = new ResizeObserver(() => {
      const premiere = this.l === 0;
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      if (dpr !== this.dpr) this.sprites.clear();
      this.dpr = dpr;
      this.l = canvas.clientWidth;
      this.h = canvas.clientHeight;
      canvas.width = Math.round(this.l * this.dpr);
      canvas.height = Math.round(this.h * this.dpr);
      if (this.l === 0) return;
      if (premiere) pret();
      // Tout de suite : un canvas retaillé est vide jusqu'au prochain dessin.
      this.dessiner();
    });
    this.taille.observe(canvas);
    const quand = { signal: this.fin.signal };
    canvas.addEventListener('pointerdown', this.appuyer, quand);
    canvas.addEventListener('pointermove', this.bouger, quand);
    canvas.addEventListener('pointerup', this.lacher, quand);
    canvas.addEventListener('pointercancel', this.lacher, quand);
    canvas.addEventListener('pointerleave', () => this.ecoute.survol(null, null), quand);
    canvas.addEventListener('wheel', this.rouler, { ...quand, passive: false });
    void document.fonts.ready.then(() => {
      this.sprites.clear();
      this.demander();
    });
  }

  detruire() {
    this.fin.abort();
    this.taille.disconnect();
    cancelAnimationFrame(this.image);
    this.tuiles.forEach(liberer);
    this.tuiles.clear();
    this.aCharger = [];
  }

  montrer(contenu: Contenu) {
    if (contenu.tuiles !== this.contenu.tuiles) {
      const gardees = new Set<string>();
      for (const t of contenu.tuiles) {
        const cle = `${t.x},${t.z}`;
        gardees.add(cle);
        const connue = this.tuiles.get(cle);
        if (connue) Object.assign(connue, t);
        else this.tuiles.set(cle, { ...t });
      }
      for (const [cle, t] of this.tuiles) {
        if (gardees.has(cle)) continue;
        liberer(t);
        this.tuiles.delete(cle);
      }
    }
    this.contenu = contenu;
    this.demander();
  }

  // ──────────────────────────── Vue ────────────────────────────

  centre() {
    return { x: Math.floor(this.x + this.l / 2 / this.e), z: Math.floor(this.z + this.h / 2 / this.e) };
  }

  /** Demi-étendue de la vue, en blocs. */
  portee() {
    return Math.ceil(Math.max(this.l, this.h) / 2 / this.e);
  }

  aller(x: number, z: number, e = this.e) {
    this.e = borner(e, ZOOM_MIN, ZOOM_MAX);
    this.x = x - this.l / 2 / this.e;
    this.z = z - this.h / 2 / this.e;
    this.demander();
  }

  /** Toute cette étendue à l'écran, sans descendre sous `min` pixels par bloc. */
  cadrer(x1: number, z1: number, x2: number, z2: number, min = ZOOM_MIN) {
    const e = Math.min(this.l / (x2 - x1), this.h / (z2 - z1)) * 0.9;
    this.aller((x1 + x2) / 2, (z1 + z2) / 2, borner(e, min, 4));
  }

  /** Amène ce point à l'écran s'il n'y est pas ; ne bouge pas sinon. */
  garder(x: number, z: number) {
    const px = (x - this.x) * this.e;
    const py = (z - this.z) * this.e;
    if (px < 40 || py < 40 || px > this.l - 40 || py > this.h - 40) this.aller(x, z);
  }

  decaler(dx: number, dy: number) {
    this.x += dx / this.e;
    this.z += dy / this.e;
    this.demander();
  }

  /** Un cran de plus ou de moins, sur une puissance de deux : les pixels restent réguliers. */
  cran(sens: 1 | -1) {
    const n = Math.log2(this.e);
    this.zoomer(2 ** (sens > 0 ? Math.floor(n + 0.01) + 1 : Math.ceil(n - 0.01) - 1) / this.e, this.l / 2, this.h / 2);
  }

  /** Le bloc sous (px, py) y reste. */
  private zoomer(facteur: number, px: number, py: number) {
    const e = borner(this.e * facteur, ZOOM_MIN, ZOOM_MAX);
    this.x += px / this.e - px / e;
    this.z += py / this.e - py / e;
    this.e = e;
    this.demander();
  }

  // ──────────────────────────── Souris et doigts ────────────────────────────

  private readonly appuyer = (ev: PointerEvent) => {
    if (ev.button !== 0) return;
    this.canvas.setPointerCapture(ev.pointerId);
    if (this.doigts.size === 0) this.glisse = false;
    this.doigts.set(ev.pointerId, { x: ev.offsetX, y: ev.offsetY });
  };

  private readonly bouger = (ev: PointerEvent) => {
    const [px, py] = [ev.offsetX, ev.offsetY];
    const avant = this.doigts.get(ev.pointerId);
    if (!avant) return this.survoler(px, py);
    const autre = [...this.doigts].find(([id]) => id !== ev.pointerId)?.[1];
    // Un clic qui tremble reste un clic.
    if (!this.glisse && !autre && Math.hypot(px - avant.x, py - avant.y) < (ev.pointerType === 'mouse' ? 4 : 10)) return;
    this.glisse = true;
    this.canvas.style.cursor = 'grabbing';
    this.doigts.set(ev.pointerId, { x: px, y: py });
    if (!autre) return this.decaler(avant.x - px, avant.y - py);
    const [mx, my] = [(px + autre.x) / 2, (py + autre.y) / 2];
    this.decaler((avant.x - px) / 2, (avant.y - py) / 2);
    const ecart = Math.hypot(avant.x - autre.x, avant.y - autre.y);
    if (ecart > 0) this.zoomer(Math.hypot(px - autre.x, py - autre.y) / ecart, mx, my);
  };

  private readonly lacher = (ev: PointerEvent) => {
    if (!this.doigts.delete(ev.pointerId)) return;
    const [px, py] = [ev.offsetX, ev.offsetY];
    if (ev.type === 'pointerup' && !this.glisse && this.doigts.size === 0) {
      const { vise, direct } = this.viser(px, py, ev.pointerType === 'mouse' ? 14 : 22);
      this.ecoute.clic(Math.floor(this.x + px / this.e), Math.floor(this.z + py / this.e), vise, direct);
    }
    if (ev.pointerType === 'mouse') this.survoler(px, py);
  };

  private readonly rouler = (ev: WheelEvent) => {
    ev.preventDefault();
    const pas = borner(ev.deltaY * (ev.deltaMode ? 30 : 1), -240, 240);
    // `ctrlKey` : pincement sur un pavé tactile, en petits pas.
    this.zoomer(Math.exp(-pas * (ev.ctrlKey ? 0.01 : 0.002)), ev.offsetX, ev.offsetY);
    this.survoler(ev.offsetX, ev.offsetY);
  };

  private survoler(px: number, py: number) {
    const { vise, direct } = this.viser(px, py, 14);
    const ouvre = !!vise && (direct || !this.pose);
    this.canvas.style.cursor = ouvre ? 'pointer' : this.pose ? 'crosshair' : 'grab';
    this.ecoute.survol(
      { x: Math.floor(this.x + px / this.e), z: Math.floor(this.z + py / this.e) },
      ouvre ? vise : null,
    );
  }

  /** Le repère le plus proche sous ce point, sinon la plus petite zone qui le contient. */
  private viser(px: number, py: number, tolerance: number): { vise: Repere | null; direct: boolean } {
    let proche: Repere | null = null;
    let zone: Repere | null = null;
    let d = tolerance;
    for (const r of this.contenu.reperes) {
      const ecart = Math.hypot((r.x + 0.5 - this.x) * this.e - px, (r.z + 0.5 - this.z) * this.e - py);
      if (ecart <= d) [proche, d] = [r, ecart];
      if (r.genre === 'zone' && ecart <= r.rayon * this.e && (!zone || r.rayon < zone.rayon)) zone = r;
    }
    return { vise: proche ?? zone, direct: !!proche };
  }

  // ──────────────────────────── Dessin ────────────────────────────

  private demander() {
    this.image ||= requestAnimationFrame(this.dessiner);
  }

  private readonly dessiner = () => {
    cancelAnimationFrame(this.image);
    this.image = 0;
    const { ctx, l, h, dpr } = this;
    if (l === 0) return;
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.fillStyle = this.couleur('--color-background');
    ctx.fillRect(0, 0, l * dpr, h * dpr);
    this.dessinerTuiles();
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    this.dessinerReperes();

    const c = this.centre();
    const trou = !this.tuiles.has(`${Math.floor(c.x / TUILE)},${Math.floor(c.z / TUILE)}`);
    if (trou !== this.trou) this.ecoute.trou((this.trou = trou));
  };

  private dessinerTuiles() {
    const { ctx, x, z } = this;
    const [L, H] = [this.canvas.width, this.canvas.height];
    const k = this.e * this.dpr;
    const cote = TUILE * k;
    const bord = (t: number, origine: number) => Math.round((t * TUILE - origine) * k);

    // Repères de distance là où rien n'est dessiné : on voit que l'on avance.
    if (cote >= 24) {
      ctx.fillStyle = this.couleur('--color-surface-2');
      for (let i = Math.ceil(x / TUILE); bord(i, x) < L; i++) ctx.fillRect(bord(i, x), 0, 1, H);
      for (let i = Math.ceil(z / TUILE); bord(i, z) < H; i++) ctx.fillRect(0, bord(i, z), L, 1);
    }

    const entiere = cote > PETITE * 1.5;
    ctx.imageSmoothingEnabled = cote < TUILE;
    const manquantes: Array<[number, TuileVue]> = [];
    const loin: TuileVue[] = [];
    let grandes = 0;
    for (const t of this.tuiles.values()) {
      const [px, py] = [bord(t.x, x), bord(t.z, z)];
      const [lt, ht] = [bord(t.x + 1, x) - px, bord(t.z + 1, z) - py];
      if (t.grande) grandes++;
      if (px >= L || py >= H || px + lt <= 0 || py + ht <= 0) {
        if (t.grande) loin.push(t);
        continue;
      }
      const image = (entiere ? (t.grande ?? t.petite) : (t.petite ?? t.grande))?.image;
      if (image) ctx.drawImage(image, px, py, lt, ht);
      if ((entiere ? t.grande : t.petite)?.v !== t.v && !t.enVol && !this.echecs.has(this.adresseDe(t))) {
        manquantes.push([Math.hypot(px + lt / 2 - L / 2, py + ht / 2 - H / 2), t]);
      }
    }
    if (grandes > GRANDES_MAX) {
      for (const t of loin) {
        t.grande?.image.close();
        t.grande = undefined;
      }
    }
    // Du milieu vers les bords.
    this.aCharger = manquantes.sort((a, b) => a[0] - b[0]).map(([, t]) => t);
    this.charger(entiere);
  }

  private adresseDe({ x, z, v }: Tuile): string {
    return this.contenu.adresse.replace('{x}', String(x)).replace('{z}', String(z)).replace('{v}', v);
  }

  private charger(entiere: boolean) {
    while (this.enVol < CHARGEMENTS_MAX) {
      const t = this.aCharger.shift();
      if (!t) return;
      this.enVol++;
      t.enVol = true;
      void this.lireTuile(t, entiere).finally(() => {
        this.enVol--;
        t.enVol = false;
        if (this.fin.signal.aborted || this.tuiles.get(`${t.x},${t.z}`) !== t) liberer(t);
        else this.demander();
      });
    }
  }

  private async lireTuile(t: TuileVue, entiere: boolean) {
    const { v } = t;
    const url = this.adresseDe(t);
    try {
      const img = new Image();
      img.src = url;
      await img.decode();
      await (this.tour = this.tour.then(() => new Promise(requestAnimationFrame)));
      const petite = await createImageBitmap(img, { resizeWidth: PETITE, resizeHeight: PETITE, resizeQuality: 'medium' });
      const grande = entiere ? await createImageBitmap(img) : null;
      liberer(t);
      t.petite = { v, image: petite };
      t.grande = grande ? { v, image: grande } : undefined;
    } catch {
      this.echecs.add(url);
      window.setTimeout(() => {
        this.echecs.delete(url);
        if (!this.fin.signal.aborted) this.demander();
      }, REESSAI_MS);
    }
  }

  private dessinerReperes() {
    const { ctx, e, l, h } = this;
    const { reperes, apercu, choisi } = this.contenu;
    const vus: Array<{ r: Repere; px: number; py: number; vif: boolean }> = [];
    for (const r of apercu ? [...reperes, apercu] : reperes) {
      const [px, py] = [(r.x + 0.5 - this.x) * e, (r.z + 0.5 - this.z) * e];
      const m = Math.max(r.rayon * e, 60);
      if (px + m < 0 || py + m < 0 || px - m > l || py - m > h) continue;
      vus.push({ r, px, py, vif: r === apercu || r.cle === choisi });
    }
    // La portée d'abord : aucun repère n'est caché dessous.
    for (const { r, px, py, vif } of vus) if (r.rayon * e >= 3) this.cercle(r, px, py, vif, r === apercu);
    for (const { r, px, py, vif } of vus) this.repere(r, px, py, vif);

    // Les noms, du plus utile au moins utile, sans jamais se recouvrir.
    const places: Array<[number, number, number, number]> = [];
    const rang = (v: (typeof vus)[number]) => (v.vif ? 0 : v.r.genre === 'joueur' ? 1 : v.r.genre === 'zone' ? 2 : 3);
    for (const { r, px, py, vif } of vus.sort((a, b) => rang(a) - rang(b))) {
      if (!r.nom || (!vif && (r.genre === 'zone' ? r.rayon * e < 24 : r.genre === 'lumiere' && e < 2))) continue;
      const s = this.etiquette(r.nom);
      const [ls, hs] = [s.width / this.dpr, s.height / this.dpr];
      const [x1, y1] = [px - ls / 2, py + (r.genre === 'lumiere' ? 7 : 14)];
      if (places.some(([a, b, c, d]) => x1 < c && x1 + ls > a && y1 < d && y1 + hs > b)) continue;
      places.push([x1, y1, x1 + ls, y1 + hs]);
      this.coller(s, px, y1 + hs / 2);
    }
  }

  private cercle(r: Repere, px: number, py: number, vif: boolean, pointille: boolean) {
    const { ctx } = this;
    ctx.beginPath();
    ctx.arc(px, py, r.rayon * this.e, 0, TOUR);
    ctx.fillStyle = this.couleur(r.couleur);
    ctx.globalAlpha = vif ? 0.34 : r.genre === 'zone' ? 0.24 : 0.2;
    ctx.fill();
    ctx.globalAlpha = 1;
    if (r.genre !== 'zone' && !vif) return;
    // Un trait sombre dessous : la couleur se lit sur l'herbe comme sur la neige.
    if (pointille) ctx.setLineDash([9, 6]);
    ctx.strokeStyle = this.couleur('--color-background');
    ctx.lineWidth = vif ? 5 : 3.5;
    ctx.stroke();
    ctx.strokeStyle = this.couleur(vif ? '--color-fg' : r.couleur);
    ctx.lineWidth = vif ? 2.5 : 1.5;
    ctx.stroke();
    ctx.setLineDash([]);
  }

  private repere(r: Repere, px: number, py: number, vif: boolean) {
    const { ctx } = this;
    if (r.genre === 'lumiere') {
      ctx.beginPath();
      ctx.arc(px, py, vif ? 7 : borner(3 + this.e, 3, 5.5), 0, TOUR);
      ctx.fillStyle = this.couleur(r.eteint ? '--color-background' : r.couleur);
      ctx.fill();
      ctx.strokeStyle = this.couleur(vif ? '--color-fg' : r.eteint ? r.couleur : '--color-background');
      ctx.lineWidth = vif ? 2.5 : 1.5;
      ctx.stroke();
      return;
    }
    this.coller(r.genre === 'joueur' ? this.visage(r) : this.pastille(r, vif), px, py);
  }

  // ──────────────────────────── Petits dessins gardés ────────────────────────────

  private couleur(jeton: string): string {
    let c = this.couleurs.get(jeton);
    if (!c) this.couleurs.set(jeton, (c = getComputedStyle(this.canvas).getPropertyValue(jeton).trim()));
    return c;
  }

  private sprite(cle: string, l: number, h: number, peindre: (c: CanvasRenderingContext2D) => void): HTMLCanvasElement {
    const connu = this.sprites.get(cle);
    if (connu) return connu;
    if (this.sprites.size >= 800) this.sprites.clear();
    const s = document.createElement('canvas');
    s.width = Math.ceil(l * this.dpr);
    s.height = Math.ceil(h * this.dpr);
    const c = s.getContext('2d')!;
    c.scale(this.dpr, this.dpr);
    peindre(c);
    this.sprites.set(cle, s);
    return s;
  }

  /** Centré, calé sur les pixels de l'écran. */
  private coller(s: HTMLCanvasElement, px: number, py: number) {
    const { dpr } = this;
    const [ls, hs] = [s.width / dpr, s.height / dpr];
    this.ctx.drawImage(s, Math.round((px - ls / 2) * dpr) / dpr, Math.round((py - hs / 2) * dpr) / dpr, ls, hs);
  }

  private etiquette(texte: string): HTMLCanvasElement {
    const cle = `nom:${texte}`;
    const connue = this.sprites.get(cle);
    if (connue) return connue;
    const police = `600 12px ${getComputedStyle(this.canvas).fontFamily}`;
    const { ctx } = this;
    ctx.font = police;
    return this.sprite(cle, ctx.measureText(texte).width + 8, 18, (c) => {
      c.font = police;
      c.textBaseline = 'middle';
      c.lineJoin = 'round';
      c.lineWidth = 3.5;
      c.strokeStyle = this.couleur('--color-background');
      c.strokeText(texte, 4, 9.5);
      c.fillStyle = this.couleur('--color-fg');
      c.fillText(texte, 4, 9.5);
    });
  }

  private pastille({ icone, couleur }: Repere, vif: boolean): HTMLCanvasElement {
    return this.sprite(`${icone}|${couleur}|${vif}`, 28, 28, (c) => {
      c.beginPath();
      c.arc(14, 14, 12.5, 0, TOUR);
      c.fillStyle = this.couleur('--color-background');
      c.fill();
      c.lineWidth = vif ? 2 : 1.5;
      c.strokeStyle = this.couleur(vif ? '--color-fg' : couleur);
      c.stroke();
      if (!icone) return;
      c.translate(6.5, 6.5);
      c.scale(15 / 24, 15 / 24);
      c.lineWidth = 2.2;
      c.lineCap = c.lineJoin = 'round';
      c.strokeStyle = this.couleur(couleur);
      c.stroke(traceIcone(icone));
    });
  }

  private visage({ image = '', couleur }: Repere): HTMLCanvasElement {
    if (!this.visages.has(image)) {
      this.visages.set(image, null);
      const img = new Image();
      img.onload = () => {
        this.visages.set(image, img);
        this.demander();
      };
      img.src = image;
    }
    const img = this.visages.get(image);
    return this.sprite(`visage:${image}|${couleur}|${!!img}`, 28, 28, (c) => {
      c.beginPath();
      c.arc(14, 14, 11, 0, TOUR);
      c.fillStyle = this.couleur('--color-surface-3');
      c.fill();
      c.save();
      c.clip();
      c.imageSmoothingEnabled = false;
      if (img) c.drawImage(img, 3, 3, 22, 22);
      c.restore();
      c.lineWidth = 4;
      c.strokeStyle = this.couleur('--color-background');
      c.stroke();
      c.lineWidth = 2;
      c.strokeStyle = this.couleur(couleur);
      c.stroke();
    });
  }
}

function liberer(t: TuileVue) {
  t.petite?.image.close();
  t.grande?.image.close();
  t.petite = t.grande = undefined;
}

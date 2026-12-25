import type { NextFunction, Request, Response } from 'express';
import { LimiteurDebit } from '../game/game-signature';

/**
 * Requêtes par minute et par adresse sur /v1/auth/*. Large : une école ou une
 * box partagent la même, et un launcher n'en fait que quelques-unes.
 */
export const CONNEXIONS_PAR_MINUTE = 60;

const ADRESSE_LOCALE =
  /^(?:::ffff:)?(?:127\.|10\.|192\.168\.|169\.254\.|172\.(?:1[6-9]|2\d|3[01])\.)|^::1$|^f[cd]|^fe[89ab]/i;

/** Adresse de réseau local, privée ou de la machine elle-même. */
export const adresseLocale = (ip: string): boolean => ADRESSE_LOCALE.test(ip);

/** Une box IPv6 a des milliards d'adresses : on compte son réseau (/64). */
const cle = (ip: string) =>
  ip.includes('.') ? ip : ip.split(':').slice(0, 4).join(':');

/**
 * Lit l'adresse de la personne derrière Caddy (un seul proxy, port 3000 fermé
 * au dehors), puis limite le débit de /v1/auth/* par adresse. À poser avant
 * toute autre route. Ne compte pas : le profil (/auth/me, relu souvent par le
 * launcher et le panel), et une adresse de réseau local, qui serait celle du
 * proxy : mieux vaut ne pas limiter que bloquer tout le monde ensemble.
 */
export function protegerConnexions(app: {
  set(cle: string, valeur: unknown): unknown;
  use(
    chemin: string,
    f: (req: Request, res: Response, next: NextFunction) => void,
  ): unknown;
}): void {
  app.set('trust proxy', 1);
  const debit = new LimiteurDebit();
  app.use('/v1/auth', (req, res, next) => {
    const ip = req.ip;
    if (
      !ip ||
      req.method === 'OPTIONS' ||
      req.path === '/me' ||
      adresseLocale(ip)
    ) {
      return next();
    }
    const attente = debit.prendre(cle(ip), CONNEXIONS_PAR_MINUTE);
    if (attente === 0) return next();
    res.setHeader('Retry-After', String(attente));
    res.status(429).json({
      statusCode: 429,
      error: 'Too Many Requests',
      message: `Trop de connexions : réessaie dans ${attente} s.`,
    });
  });
}

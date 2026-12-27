import { NestFactory } from '@nestjs/core';
import type { NestExpressApplication } from '@nestjs/platform-express';
import express, { json } from 'express';
import { AppModule } from './app.module';
import { protegerConnexions } from './auth/debit-connexion';
import { RebornValidationPipe } from './common/pipes/validation.pipe';
import { DELAI_REQUETE_MS } from './transferts/transferts.config';
import { resolveUploadDir, UPLOADS_ROUTE } from './upload/upload.config';

async function bootstrap() {
  // CORS gere par Caddy en prod (cf infra/Caddyfile §API) : il pose
  // Access-Control-Allow-Origin avec la valeur exacte du panel.
  // Si on laisse `cors: true` ici, Nest ajoute "Access-Control-Allow-Origin: *"
  // et le browser voit DEUX valeurs dans le header (`panel, *`) → bloque
  // toutes les requetes cross-origin avec erreur "multiple values".
  //
  // En dev local (sans Caddy) on s'appuie sur Nest pour configurer le CORS
  // avec l'origin du launcher Tauri (`tauri://localhost` / `http://localhost:1420`).
  const isProd = process.env.NODE_ENV === 'production';
  const app = await NestFactory.create<NestExpressApplication>(AppModule, {
    cors: isProd
      ? false
      : {
          origin: true,
          credentials: true,
        },
    bodyParser: false,
  });

  // Adresse réelle derrière Caddy, et débit par adresse sur /v1/auth/*.
  protegerConnexions(app);

  // Capture le body brut sur req.rawBody pour les routes /v1/staff/* qui
  // verifient une signature HMAC sur les bytes avant deserialisation
  // JSON. Pour le reste, JSON.parse standard.
  app.use(
    json({
      limit: '1mb',
      verify: (req, _res, buf) => {
        (req as { rawBody?: Buffer }).rawBody = Buffer.from(buf);
      },
    }),
  );

  // Sert les images uploadées en lecture PUBLIQUE (pas de JwtAuthGuard) sous
  // /uploads, hors du préfixe global /v1 — le launcher rend l'image via l'URL
  // absolue renvoyee par POST /v1/upload. UploadService a deja cree le dossier
  // au boot (constructeur).
  // Les images des messages Discord du panel vivent dans <uploads>/.staff-media
  // (cf staff-messages/staff-media.config.ts) : jamais servies ici. express.static
  // ignore deja les dossiers a point ; on le rend explicite.
  app.use(
    `${UPLOADS_ROUTE}/.staff-media`,
    (_req: express.Request, res: express.Response) => {
      res.status(404).end();
    },
  );
  // Même règle pour les voix de la candidature (<uploads>/.voix par défaut,
  // cf whitelist/voix.config.ts) : écoute par l'API seulement (staff, et le
  // candidat pour sa propre voix). Un REBORN_VOICE_DIR servi ici est refusé.
  app.use(
    `${UPLOADS_ROUTE}/.voix`,
    (_req: express.Request, res: express.Response) => {
      res.status(404).end();
    },
  );
  // Et pour les fichiers échangés entre membres du staff (transferts/), les
  // miniatures de leurs réalisations (avancees/), et les cartes des serveurs
  // de jeu (carte/).
  app.use(
    ['.transferts', '.avancees', '.cartes'].map((d) => `${UPLOADS_ROUTE}/${d}`),
    (_req: express.Request, res: express.Response) => {
      res.status(404).end();
    },
  );
  app.use(UPLOADS_ROUTE, express.static(resolveUploadDir()));

  app.setGlobalPrefix('v1');
  // whitelist + forbidNonWhitelisted + transform ; champ inconnu signalé en
  // français, rattaché au champ (common/pipes/validation.pipe.ts).
  app.useGlobalPipes(new RebornValidationPipe());

  const port = Number(process.env.PORT ?? 3000);
  app.getHttpServer().requestTimeout = DELAI_REQUETE_MS;
  await app.listen(port);
  // eslint-disable-next-line no-console
  console.log(`[reborn-api] listening on http://localhost:${port}/v1`);
}

void bootstrap();

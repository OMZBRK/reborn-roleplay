import {
  BadRequestException,
  ConflictException,
  HttpException,
  HttpStatus,
  Injectable,
  Logger,
  NotFoundException,
} from '@nestjs/common';
import * as OTPAuth from 'otpauth';
import * as QRCode from 'qrcode';
import { AuditService } from '../audit/audit.service';
import { LimiteurDebit } from '../game/game-signature';
import { PrismaService } from '../prisma/prisma.service';
import {
  decryptSecret,
  encryptSecret,
  isEncrypted,
  loadEncryptionKey,
} from './twofa-crypto';

const ISSUER = 'Reborn Roleplay Staff';
const ALGORITHM = 'SHA1';
const DIGITS = 6;
const PERIOD = 30;
// +/- 1 step tolerance (30s avant ou apres) — couvre les drifts d'horloge
// raisonnables sans elargir trop la fenetre.
const WINDOW = 1;
/** Codes jugés au plus par compte et par quart d'heure, toutes routes confondues. */
export const ESSAIS_PAR_COMPTE = 10;
const FENETRE_ESSAIS_MS = 15 * 60_000;

/**
 * Cache RAM des secrets en attente de confirmation (enroll → confirm).
 * On ne persiste le secret en DB qu'apres confirmation reussie d'un
 * code TOTP, comme ca un enroll abandonne ne laisse pas un secret
 * orphelin pre-active.
 *
 * TTL 10 min — au-dela il faut recommencer. `famille` : la session qui l'a
 * demande, seule a pouvoir le confirmer.
 */
const PENDING_SECRETS = new Map<
  string,
  { secret: string; expiresAt: number; famille?: string }
>();
const PENDING_TTL_MS = 10 * 60_000;

function gcPending() {
  const now = Date.now();
  for (const [k, v] of PENDING_SECRETS) {
    if (v.expiresAt < now) PENDING_SECRETS.delete(k);
  }
}

@Injectable()
export class TwoFactorService {
  private readonly logger = new Logger(TwoFactorService.name);

  /**
   * Cle AES-256-GCM pour chiffrer les secrets TOTP au repos. Chargee et
   * validee a la construction (fail-fast) — en prod, une cle absente/invalide
   * fait planter le boot plutot que de stocker des secrets en clair.
   */
  private readonly encKey = loadEncryptionKey();
  private readonly essais = new LimiteurDebit(Date.now, FENETRE_ESSAIS_MS);
  /** Dernier pas TOTP accepté par compte : un code ne sert qu'une fois. */
  private readonly dernierPas = new Map<string, number>();

  constructor(
    private readonly prisma: PrismaService,
    private readonly audit: AuditService,
  ) {}

  /**
   * Genere un nouveau secret TOTP pour le user. Pas encore active —
   * il faut appeler `confirm` avec un code valide pour finaliser, depuis la
   * meme session (`famille`).
   */
  async enroll(
    userId: string,
    famille?: string,
  ): Promise<{
    secret: string;
    otpauthUri: string;
    qrDataUrl: string;
  }> {
    const user = await this.prisma.user.findUnique({
      where: { id: userId },
      select: { id: true, minecraftUsername: true, twoFactorEnabled: true },
    });
    if (!user) throw new NotFoundException('User introuvable.');
    if (user.twoFactorEnabled) {
      throw new ConflictException(
        '2FA deja active. Desactive d\'abord avant un nouveau enroll.',
      );
    }
    gcPending();
    const secret = new OTPAuth.Secret({ size: 20 }); // 160 bits
    const totp = new OTPAuth.TOTP({
      issuer: ISSUER,
      label: user.minecraftUsername,
      algorithm: ALGORITHM,
      digits: DIGITS,
      period: PERIOD,
      secret,
    });
    const base32 = secret.base32;
    PENDING_SECRETS.set(userId, {
      secret: base32,
      expiresAt: Date.now() + PENDING_TTL_MS,
      famille,
    });

    const otpauthUri = totp.toString();
    const qrDataUrl = await QRCode.toDataURL(otpauthUri, {
      errorCorrectionLevel: 'M',
      margin: 1,
      width: 256,
    });
    return { secret: base32, otpauthUri, qrDataUrl };
  }

  /**
   * Verifie un code 6-chiffres contre le secret en attente puis
   * persiste {twoFactorSecret, twoFactorEnabled=true} sur le User.
   * Le secret est chiffre au repos en AES-256-GCM (cf. twofa-crypto.ts)
   * avant d'etre ecrit en DB.
   */
  async confirm(userId: string, code: string, famille?: string): Promise<void> {
    gcPending();
    const pending = PENDING_SECRETS.get(userId);
    if (!pending || pending.famille !== famille) {
      throw new BadRequestException(
        'Activation expirée : recommence depuis Réglages.',
      );
    }
    this.exigerCode(userId, pending.secret, code);
    await this.prisma.user.update({
      where: { id: userId },
      data: {
        twoFactorSecret: encryptSecret(pending.secret, this.encKey),
        twoFactorEnabled: true,
      },
    });
    PENDING_SECRETS.delete(userId);
    this.logger.log(`2FA active pour user ${userId}`);
    await this.tracer(userId, 'player.2fa.enable');
  }

  /**
   * Desactive le 2FA apres verification d'un code (anti-takeover :
   * un attaquant qui a hijack la session ne peut pas desactiver le
   * 2FA sans le code TOTP). Les sessions du compte perdent leur preuve.
   */
  async disable(userId: string, code: string): Promise<void> {
    const user = await this.prisma.user.findUnique({
      where: { id: userId },
      select: { twoFactorSecret: true, twoFactorEnabled: true },
    });
    if (!user || !user.twoFactorEnabled || !user.twoFactorSecret) {
      throw new BadRequestException('2FA non actif.');
    }
    this.exigerCode(
      userId,
      decryptSecret(user.twoFactorSecret, this.encKey),
      code,
    );
    await this.prisma.$transaction([
      this.prisma.user.update({
        where: { id: userId },
        data: { twoFactorSecret: null, twoFactorEnabled: false },
      }),
      this.prisma.session.updateMany({
        where: { userId, doubleAuthLe: { not: null } },
        data: { doubleAuthLe: null },
      }),
    ]);
    // Le prochain secret sera neuf : ses codes n'ont jamais servi.
    this.dernierPas.delete(userId);
    this.logger.log(`2FA desactive pour user ${userId}`);
    await this.tracer(userId, 'player.2fa.disable');
  }

  /** Au journal, sans secret ni code. Un journal en panne ne bloque pas le geste. */
  private tracer(userId: string, action: string): Promise<void> {
    return this.audit.log({
      actorId: userId,
      action,
      targetUserId: userId,
      source: 'panel',
    });
  }

  /**
   * Verifie un code TOTP pour un user donne, ou leve. Utilise par le flow
   * login : apres Discord OAuth, si twoFactorEnabled, on demande le code
   * avant d'emettre les tokens.
   */
  async verifyForLogin(userId: string, code: string): Promise<void> {
    const user = await this.prisma.user.findUnique({
      where: { id: userId },
      select: { twoFactorSecret: true, twoFactorEnabled: true },
    });
    if (!user?.twoFactorEnabled || !user.twoFactorSecret) {
      throw new BadRequestException('Code invalide.');
    }
    const stored = user.twoFactorSecret;
    const plain = decryptSecret(stored, this.encKey);
    this.exigerCode(userId, plain, code);
    // Re-encryption opportuniste : si la ligne est encore en clair (legacy)
    // et que le code est valide, on la migre vers le format chiffre. Best
    // effort — une erreur de DB ne doit pas faire echouer le login.
    if (!isEncrypted(stored)) {
      try {
        await this.prisma.user.update({
          where: { id: userId },
          data: { twoFactorSecret: encryptSecret(plain, this.encKey) },
        });
        this.logger.log(`Secret 2FA migre (chiffre) pour user ${userId}`);
      } catch (err) {
        this.logger.warn(
          `Echec migration chiffrement 2FA pour user ${userId}: ${String(err)}`,
        );
      }
    }
  }

  /** Status pour la page Settings. */
  async status(userId: string): Promise<{ enabled: boolean }> {
    const user = await this.prisma.user.findUnique({
      where: { id: userId },
      select: { twoFactorEnabled: true },
    });
    return { enabled: user?.twoFactorEnabled ?? false };
  }

  /**
   * Laisse passer un code juste qui n'a jamais servi ; sinon lève 429 (trop
   * d'essais) ou 400. Jamais 401 : le panel y répond en rejouant la requête,
   * ce qui compterait deux essais. Synchrone : deux requêtes simultanées ne
   * peuvent pas passer avec le même code.
   */
  private exigerCode(userId: string, secret: string, code: string): void {
    const attente = this.essais.prendre(userId, ESSAIS_PAR_COMPTE);
    if (attente > 0) {
      this.logger.warn(`2FA : trop de codes essayes pour user ${userId}`);
      throw new HttpException(
        `Trop de codes essayés : réessaie dans ${Math.ceil(attente / 60)} min.`,
        HttpStatus.TOO_MANY_REQUESTS,
      );
    }
    const pas = this.pasDuCode(secret, code);
    if (pas === null) throw new BadRequestException('Code invalide.');
    if (pas <= (this.dernierPas.get(userId) ?? -1)) {
      throw new BadRequestException(
        'Ce code a déjà servi : attends le suivant.',
      );
    }
    this.dernierPas.set(userId, pas);
  }

  /** Pas de 30 s auquel ce code correspond, null s'il est faux. */
  private pasDuCode(base32Secret: string, rawCode: string): number | null {
    const code = rawCode.replace(/\s+/g, '');
    if (!/^\d{6}$/.test(code)) return null;
    const totp = new OTPAuth.TOTP({
      issuer: ISSUER,
      algorithm: ALGORITHM,
      digits: DIGITS,
      period: PERIOD,
      secret: OTPAuth.Secret.fromBase32(base32Secret),
    });
    // delta=null si invalide, sinon nombre de steps de drift.
    const timestamp = Date.now();
    const delta = totp.validate({ token: code, window: WINDOW, timestamp });
    return delta === null ? null : totp.counter({ timestamp }) + delta;
  }
}

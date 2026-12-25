import {
  BadRequestException,
  Body,
  Controller,
  Get,
  Headers,
  HttpCode,
  HttpStatus,
  Ip,
  Post,
  UseGuards,
} from '@nestjs/common';
import { IsString, MaxLength, MinLength } from 'class-validator';
import { randomBytes } from 'node:crypto';
import { CurrentUser } from './current-user.decorator';
import type { RequestUser } from './current-user.decorator';
import { exigerConnexionRecente } from './double-auth';
import { JwtAuthGuard } from './jwt-auth.guard';
import { TwoFactorService } from './twofa.service';
import { AuthService } from './auth.service';

class ConfirmDto {
  @IsString()
  @MinLength(6)
  @MaxLength(10)
  code!: string;
}

class VerifyChallengeDto {
  @IsString()
  @MinLength(16)
  @MaxLength(128)
  challenge!: string;

  @IsString()
  @MinLength(6)
  @MaxLength(10)
  code!: string;
}

/**
 * Endpoints 2FA TOTP staff.
 *
 *   POST /auth/2fa/enroll     (JWT, connexion au panel de moins de 10 min)
 *                                   → genere secret + QR
 *   POST /auth/2fa/confirm    (JWT, meme session) → confirme avec code → active
 *   POST /auth/2fa/disable    (JWT) → desactive (requiert code)
 *   GET  /auth/2fa/status     (JWT) → {enabled}
 *
 *   POST /auth/2fa/verify     (PUBLIC) → echange challenge + code →
 *                                        emet les vrais tokens.
 *
 * Le flow login Discord staff (cf DiscordController.staffCallback) :
 *   - si user.twoFactorEnabled : redirect admin avec
 *     #challenge=<id> au lieu de #access=...&refresh=...
 *   - le panel detecte challenge, propose la page TOTP, POSTe vers
 *     /auth/2fa/verify avec le code → recoit les tokens.
 */
@Controller('auth/2fa')
export class TwoFactorController {
  constructor(
    private readonly twofa: TwoFactorService,
    private readonly auth: AuthService,
  ) {}

  @Get('status')
  @UseGuards(JwtAuthGuard)
  status(@CurrentUser() user: RequestUser) {
    return this.twofa.status(user.sub);
  }

  @Post('enroll')
  @UseGuards(JwtAuthGuard)
  @HttpCode(HttpStatus.OK)
  enroll(@CurrentUser() user: RequestUser) {
    exigerConnexionRecente(user);
    return this.twofa.enroll(user.sub, user.famille);
  }

  @Post('confirm')
  @UseGuards(JwtAuthGuard)
  @HttpCode(HttpStatus.NO_CONTENT)
  async confirm(@CurrentUser() user: RequestUser, @Body() dto: ConfirmDto) {
    await this.twofa.confirm(user.sub, dto.code, user.famille);
  }

  @Post('disable')
  @UseGuards(JwtAuthGuard)
  @HttpCode(HttpStatus.NO_CONTENT)
  async disable(@CurrentUser() user: RequestUser, @Body() dto: ConfirmDto) {
    await this.twofa.disable(user.sub, dto.code);
  }

  /**
   * Endpoint public — echange un challenge + un code TOTP contre une
   * paire {access, refresh}. Le challenge a une TTL 5 min et juge cinq codes
   * au plus. Seule route qui marque la session « double authentification ».
   */
  @Post('verify')
  @HttpCode(HttpStatus.OK)
  async verifyChallenge(
    @Body() dto: VerifyChallengeDto,
    @Headers('user-agent') userAgent?: string,
    @Ip() ip?: string,
  ) {
    const essai = TwoFactorChallengeStore.essayer(dto.challenge);
    if (!essai) {
      throw new BadRequestException(
        'Connexion expirée : reconnecte-toi avec Discord.',
      );
    }
    try {
      await this.twofa.verifyForLogin(essai.userId, dto.code);
    } catch (err) {
      if (essai.dernier && err instanceof BadRequestException) {
        throw new BadRequestException(
          'Trop de codes faux : reconnecte-toi avec Discord.',
        );
      }
      throw err;
    }
    TwoFactorChallengeStore.clore(dto.challenge);
    // L'accès au panel est revérifié ici, au cas ou le role aurait change
    // pendant le delai du challenge.
    return this.auth.issueTokensForUserId(
      essai.userId,
      { userAgent, ip },
      { doubleAuth: true },
    );
  }
}

/** Codes jugés au plus pour un même défi. */
export const ESSAIS_PAR_DEFI = 5;

/**
 * Store en RAM des challenges 2FA en attente. Cle = challenge id
 * (random hex). TTL 5 min depuis la creation, jamais prolongee.
 */
export class TwoFactorChallengeStore {
  private static readonly TTL_MS = 5 * 60_000;
  private static store = new Map<
    string,
    { userId: string; expiresAt: number; essais: number }
  >();

  static create(userId: string): string {
    this.gc();
    const id = randomBytes(24).toString('hex');
    this.store.set(id, {
      userId,
      expiresAt: Date.now() + this.TTL_MS,
      essais: 0,
    });
    return id;
  }

  /**
   * Compte un essai avant que le code soit jugé (deux requêtes simultanées
   * comptent donc deux fois). `dernier` : le défi vient d'être effacé. Null :
   * défi inconnu, échu ou épuisé.
   */
  static essayer(
    challengeId: string,
  ): { userId: string; dernier: boolean } | null {
    this.gc();
    const defi = this.store.get(challengeId);
    if (!defi) return null;
    defi.essais += 1;
    const dernier = defi.essais >= ESSAIS_PAR_DEFI;
    if (dernier) this.store.delete(challengeId);
    return { userId: defi.userId, dernier };
  }

  /** Code bon : le défi a servi. */
  static clore(challengeId: string): void {
    this.store.delete(challengeId);
  }

  private static gc() {
    const now = Date.now();
    for (const [k, v] of this.store) {
      if (v.expiresAt < now) this.store.delete(k);
    }
  }
}

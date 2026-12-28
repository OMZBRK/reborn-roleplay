import { Injectable, Logger } from '@nestjs/common';
import { Prisma } from '@prisma/client';
import { createHash } from 'node:crypto';
import { PrismaService } from '../prisma/prisma.service';

/**
 * AuditService — log append-only avec hash chain (cf PLAN §14.5).
 *
 * Chaque entree calcule son hash comme :
 *   sha256(previousHash || actorId || action || targetUserId || targetEntity
 *          || JSON.stringify(metadata) || createdAt.toISOString())
 *
 * Le previousHash est celui de l'entree precedente la plus recente
 * (toutes actors confondues), ce qui permet de detecter toute alteration
 * historique : casser un seul row casse toute la chaine apres.
 *
 * Une entree s'ecrit a la fois, meme avec deux API (le temps d'une mise en
 * ligne) : lire la precedente et ecrire la suivante se font dans une
 * transaction, sous un verrou Postgres. L'ordre du journal est celui de
 * createdAt, toujours plus grand que celui de l'entree precedente.
 */

/**
 * Attente maximale d'une connexion, puis du verrou : une rafale passe entiere
 * (Prisma abandonne au bout de 2 et 5 s, et l'entree serait perdue).
 */
const ATTENTE = { maxWait: 10_000, timeout: 10_000 };

/** Ecart au-dela duquel deux ecritures n'ont pas pu se croiser. */
const CROISEMENT_MS = 5_000;

export type AuditSource = 'panel' | 'discord' | 'launcher' | 'system';

export interface LogInput {
  /** UUID du User Reborn auteur de l'action. Pour les actions systeme
   *  (ex: anomalie auto-detectee), on utilise un user "system" virtuel ;
   *  pour l'instant on rejette si actorId vide. */
  actorId: string;
  /** Verbe canonique en snake_case, ex: "whitelist.approve". */
  action: string;
  /** UUID du User cible quand l'action concerne un joueur. */
  targetUserId?: string;
  /** Reference textuelle (ex: "whitelist:abc123", "ticket:xyz789"). */
  targetEntity?: string;
  /** JSON libre pour le contexte (notes, reason, before/after diff). */
  metadata?: Record<string, unknown>;
  /** D'ou vient l'action — utile pour filtrer/distinguer panel vs bot. */
  source: AuditSource;
  ip?: string;
  userAgent?: string;
}

export interface EntreeReperee {
  id: string;
  action: string;
  createdAt: Date;
}

/** Resultat de `verifyChain`. */
export interface EtatJournal {
  entrees: number;
  /**
   * Contenu different de son hash, ou lien vers une entree qui n'existe plus.
   * Avant le 28/12/2026, un champ `undefined` ou une date dans `metadata`
   * donnait aussi un hash que la base ne retrouve pas : une entree ancienne et
   * isolee, dont la suivante reprend bien le hash, vient plutot de la.
   */
  alterees: EntreeReperee[];
  /**
   * Avant le verrou (28/12/2026), deux ecritures en meme temps suivaient la
   * meme entree : la chaine y bifurque, rien n'a ete change. Une seule entree
   * datee d'apres la mise en ligne du verrou est a traiter comme une alteration.
   */
  croisees: EntreeReperee[];
}

@Injectable()
export class AuditService {
  private readonly logger = new Logger(AuditService.name);

  constructor(private readonly prisma: PrismaService) {}

  /**
   * Append une entree au log. Fire-and-forget — utilise via `void this.audit.log(...)`
   * pour ne pas bloquer la transaction metier. Best-effort : en cas d'echec
   * on log un warning mais on ne throw pas (sinon une action staff
   * peut etre rollback a cause d'un side-effect d'audit).
   */
  async log(input: LogInput): Promise<void> {
    try {
      await this.logInner(input);
    } catch (err) {
      this.logger.warn(
        `audit log echec ${input.action} actor=${input.actorId} : ${(err as Error).message}`,
      );
    }
  }

  /**
   * Comme `log`, mais l'echec remonte : pour une action qui ne doit pas avoir
   * lieu sans trace (console des serveurs).
   */
  async logStrict(input: LogInput): Promise<void> {
    await this.logInner(input);
  }

  private async logInner(input: LogInput): Promise<void> {
    // Tel que la base le rendra (ni `undefined` ni objet Date), sinon le hash
    // ne se retrouverait pas a la verification.
    const metadata = JSON.parse(
      JSON.stringify(input.metadata ?? {}),
    ) as Prisma.JsonObject;
    await this.prisma.$transaction(async (tx) => {
      // Rendu a la fin de la transaction, quand l'entree est visible de tous.
      await tx.$executeRaw`SELECT pg_advisory_xact_lock(hashtext('journal'))`;
      const precedente = await tx.auditLog.findFirst({
        orderBy: [{ createdAt: 'desc' }, { id: 'desc' }],
        select: { hash: true, createdAt: true },
      });
      const previousHash = precedente?.hash ?? null;
      // Meme milliseconde, ou horloge reculee : une de plus que la precedente.
      const createdAt = new Date(
        Math.max(Date.now(), (precedente?.createdAt.getTime() ?? 0) + 1),
      );
      const hash = this.computeHash({
        previousHash,
        actorId: input.actorId,
        action: input.action,
        targetUserId: input.targetUserId ?? null,
        targetEntity: input.targetEntity ?? null,
        metadata,
        createdAtIso: createdAt.toISOString(),
      });
      await tx.auditLog.create({
        data: {
          actorId: input.actorId,
          action: input.action,
          targetUserId: input.targetUserId ?? null,
          targetEntity: input.targetEntity ?? null,
          metadata,
          ipAddress: input.ip,
          userAgent: input.userAgent,
          source: input.source,
          createdAt,
          previousHash,
          hash,
        },
      });
    }, ATTENTE);
  }

  private computeHash(parts: {
    previousHash: string | null;
    actorId: string;
    action: string;
    targetUserId: string | null;
    targetEntity: string | null;
    metadata: Record<string, unknown>;
    createdAtIso: string;
  }): string {
    const canonical = [
      parts.previousHash ?? '',
      parts.actorId,
      parts.action,
      parts.targetUserId ?? '',
      parts.targetEntity ?? '',
      // JSON.stringify avec tri des cles pour reproductibilite — on prend
      // le meme algo que packages/manifest-signer.
      stableStringify(parts.metadata),
      parts.createdAtIso,
    ].join('|');
    return createHash('sha256').update(canonical).digest('hex');
  }

  /**
   * Re-verifie l'integrite de toute la chaine, dans l'ordre ou `log` l'ecrit.
   * Ne corrige rien. Utilise par un endpoint admin de health check (sera
   * ajoute plus tard).
   */
  async verifyChain(): Promise<EtatJournal> {
    const rows = await this.prisma.auditLog.findMany({
      orderBy: [{ createdAt: 'asc' }, { id: 'asc' }],
    });
    const rangs = new Map(rows.map((row, i) => [row.hash, i]));
    const etat: EtatJournal = {
      entrees: rows.length,
      alterees: [],
      croisees: [],
    };
    for (const [i, row] of rows.entries()) {
      const { id, action, createdAt, previousHash } = row;
      const expected = this.computeHash({
        previousHash,
        actorId: row.actorId,
        action,
        targetUserId: row.targetUserId,
        targetEntity: row.targetEntity,
        metadata: (row.metadata as Record<string, unknown>) ?? {},
        createdAtIso: createdAt.toISOString(),
      });
      const suit = previousHash === (rows[i - 1]?.hash ?? null);
      if (row.hash === expected && suit) continue;
      const rangSuivie =
        previousHash === null ? -1 : (rangs.get(previousHash) ?? null);
      const croisee =
        row.hash === expected &&
        rangSuivie !== null &&
        sontCroisees(rows, i, rangSuivie);
      etat[croisee ? 'croisees' : 'alterees'].push({ id, action, createdAt });
    }
    return etat;
  }
}

/**
 * L'entree de rang `i` en suit une autre que sa voisine. Vrai si c'est qu'au
 * moment de l'ecrire, la premiere qu'elle a manquee n'etait pas encore visible,
 * ou que leur milliseconde commune ne dit pas laquelle est la derniere.
 */
function sontCroisees(
  rows: ReadonlyArray<{ createdAt: Date }>,
  i: number,
  suivie: number,
): boolean {
  const heure = (rang: number) => rows[rang]?.createdAt.getTime() ?? -Infinity;
  if (suivie > i) return heure(suivie) === heure(i);
  let manquee = suivie + 1;
  while (manquee < i && heure(manquee) === heure(suivie)) manquee++;
  return heure(i) - heure(manquee) <= CROISEMENT_MS;
}

function stableStringify(value: unknown): string {
  if (value === null || typeof value !== 'object') {
    return JSON.stringify(value);
  }
  if (Array.isArray(value)) {
    return '[' + value.map((v) => stableStringify(v)).join(',') + ']';
  }
  const obj = value as Record<string, unknown>;
  const keys = Object.keys(obj).sort();
  return (
    '{' +
    keys
      .map((k) => JSON.stringify(k) + ':' + stableStringify(obj[k]))
      .join(',') +
    '}'
  );
}

import {
  ConflictException,
  HttpException,
  HttpStatus,
  Injectable,
  Logger,
  NotFoundException,
  ServiceUnavailableException,
} from '@nestjs/common';
import { randomUUID } from 'node:crypto';
import type { Brut, EtatCommande } from '../console/console.echange';
import { LimiteurDebit } from '../game/game-signature';
import { GameSignatureService } from '../game/game-signature.service';
import { PrismaService } from '../prisma/prisma.service';
import {
  DELAI_RETOUR_MS,
  EN_LIGNE_MS,
  EXPIRATION_MS,
  REGARD_MS,
} from './pont.delais';
import {
  lirePont,
  octets,
  VERSION_PONT,
  type ModuleRecu,
  type OrdrePont,
  type ReponsePont,
} from './pont.echange';
import { JournalServeurs } from './pont.journal';

/** Ordres en attente au plus par serveur ; autant au plus dans une réponse. */
export const ORDRES_MAX = 20;
/** Taille des ordres d'une réponse : le plugin refuse une réponse de plus de 256 Ko. */
export const ORDRES_OCTETS_MAX = 128 * 1024;
/** Ordres par minute et par compte, tous serveurs et tous modules confondus. */
export const ORDRES_PAR_MINUTE = 20;
/** Ordres d'urgence (une pause) : un compteur à part, pour qu'ils restent possibles. */
export const URGENCES_PAR_MINUTE = 10;
/** Échanges de suite sans pont avant de dire que RebornConsole est trop ancien. */
export const ECHANGES_SANS_PONT = 3;
/** Ordres gardés en mémoire par serveur et par module. */
export const HISTOIRE_MAX = 100;

/** Un module du pont, tel que l'API le connaît. */
export interface ModulePont {
  /** Nom dans l'échange, et début des actions au journal (`creatures.pause`). */
  nom: string;
  /** Nom montré au staff. */
  titre: string;
  actions: readonly string[];
}

/** `oui` : branché ; `absent` : RebornConsole parle le pont, sans ce module. */
export type Installation = 'oui' | 'absent' | 'console_ancienne' | 'inconnu';

export interface PresencePont {
  enLigne: boolean;
  /** Millisecondes Unix ; null : jamais vu depuis le démarrage de l'API. */
  derniereNouvelle: number | null;
  installation: Installation;
  versionPlugin: string | null;
}

export interface VuePont extends PresencePont {
  /**
   * Retard du jeu au dernier échange, en millisecondes : âge du relevé que le
   * serveur a envoyé. Une seconde au plus quand tout va bien ; au-delà, son fil
   * principal est figé ou rame, même si les échanges continuent.
   */
  retardMs: number;
  /** Heure où le serveur a relevé le dernier état reçu ; null : aucun. */
  etatA: number | null;
  etat: Brut | null;
  /** Empreinte du détail ci-dessous, null sans détail. */
  empreinte: string | null;
  detail: Brut | null;
}

/** Un ordre montré au staff. */
export interface OrdreEnvoye {
  id: string;
  action: string;
  resume: string;
  acteur: string;
  /** Millisecondes Unix. */
  t: number;
  etat: EtatCommande;
  detail: string | null;
}

export interface NouvelOrdre {
  action: string;
  donnees: object;
  resume: string;
  acteurId: string;
  acteur: string;
  /** Ce que le journal garde en plus de l'identifiant et du résumé. */
  metadata: Record<string, unknown>;
}

interface OrdreEnFile extends OrdrePont {
  acteurId: string;
  octets: number;
  /** Remis au serveur au moins une fois. */
  remis: boolean;
  /** La même, dans l'historique : son état y suit celui de l'ordre. */
  fiche: OrdreEnvoye;
}

type ModuleVu = Pick<
  ModuleRecu,
  'version' | 'etat' | 'empreinte' | 'detail'
> & {
  etatA: number | null;
};

/** Ce que l'API sait d'un serveur depuis son démarrage : rien sur le disque. */
interface Serveur {
  session: string;
  derniereNouvelle: number;
  /** Null : le pont n'a jamais été entendu, ou ne l'est plus. */
  modules: Map<string, ModuleVu> | null;
  echangesSansPont: number;
  /** Voir `VuePont.retardMs`. */
  retardMs: number;
  file: Map<string, OrdreEnFile>;
}

/**
 * Pont entre le panel et les plugins branchés sur RebornConsole
 * (docs/technique/CREATURES.md §4) : états reçus, ordres en attente, issues. Il
 * ne sait rien du contenu d'un module. Tout tient en mémoire, une seule instance
 * de l'API ; l'historique se relit au journal après un redémarrage.
 */
@Injectable()
export class PontService {
  private readonly logger = new Logger(PontService.name);
  private readonly serveurs = new Map<string, Serveur>();
  /** Serveur → module → dernière demande ; survit à un redémarrage du serveur. */
  private readonly regards = new Map<string, Map<string, number>>();
  private readonly limiteur = new LimiteurDebit();
  /** Par cible (`creatures:dev`), du plus ancien au plus récent. */
  private readonly histoires = new Map<string, OrdreEnvoye[]>();
  /** Relecture du journal, une seule fois par cible. */
  private readonly relectures = new Map<string, Promise<void>>();

  constructor(
    private readonly prisma: PrismaService,
    private readonly journal: JournalServeurs,
    private readonly signature: GameSignatureService,
  ) {}

  // ──────────────────────────── Serveur de jeu ────────────────────────────

  /**
   * La part du pont dans un échange. `presse` : quelqu'un regarde, ou un ordre
   * attend ; le serveur revient alors dans une seconde.
   */
  echanger(
    id: string,
    session: string,
    brut: unknown,
  ): { pont: ReponsePont; presse: boolean } {
    const t = Date.now();
    const s = this.ouvrir(id, session);
    s.derniereNouvelle = t;

    const recu = lirePont(brut);
    if (recu) {
      s.echangesSansPont = 0;
      s.retardMs = recu.ageMs;
      // Sans liste, le serveur démarre encore : ce que l'on sait ne change pas.
      if (recu.modules) {
        const connus = s.modules;
        s.modules = new Map(
          recu.modules.map((m) => [
            m.module,
            fusionner(connus?.get(m.module), m, t - recu.ageMs),
          ]),
        );
      }
      for (const r of recu.resultats) {
        const ordre = s.file.get(r.id);
        if (ordre) this.solder(id, s, ordre, r.etat, r.detail);
      }
    } else if (++s.echangesSansPont >= ECHANGES_SANS_PONT) {
      s.modules = null;
    }
    this.solderEchus(id, s, t);

    const suivis = [...(this.regards.get(id) ?? [])]
      .filter(([, vu]) => t - vu < REGARD_MS)
      .map(([module]) => ({
        module,
        empreinte: s.modules?.get(module)?.empreinte ?? null,
      }));
    return {
      pont: { version: VERSION_PONT, suivis, ordres: this.aRemettre(s, t) },
      presse: suivis.length > 0 || s.file.size > 0,
    };
  }

  /**
   * Ordres à donner, du plus ancien au plus récent : redonnés jusqu'à leur
   * issue, le plugin ne rejoue pas un identifiant déjà vu. Ce qui ne tient pas
   * attend l'échange suivant.
   */
  private aRemettre(s: Serveur, t: number): OrdrePont[] {
    const ordres: OrdrePont[] = [];
    let place = ORDRES_OCTETS_MAX;
    for (const o of s.file.values()) {
      if (o.expireA <= t) continue;
      place -= o.octets;
      if (ordres.length > 0 && place < 0) break;
      if (!o.remis) {
        o.remis = true;
        o.fiche.etat = 'remise';
      }
      ordres.push({
        id: o.id,
        module: o.module,
        action: o.action,
        donnees: o.donnees,
        acteur: o.acteur,
        expireA: o.expireA,
      });
    }
    return ordres;
  }

  /** Solde les ordres échus d'un serveur muet (tâche de la console, toutes les 10 s). */
  balayer(): void {
    const t = Date.now();
    for (const [id, s] of this.serveurs) this.solderEchus(id, s, t);
  }

  /** Un redémarrage oublie états et détails, et solde la file : rien n'est exécuté après coup. */
  private ouvrir(id: string, session: string): Serveur {
    const connu = this.serveurs.get(id);
    if (connu?.session === session) return connu;
    if (connu) {
      for (const o of connu.file.values()) this.solderSansIssue(id, connu, o);
    }
    const neuf: Serveur = {
      session,
      derniereNouvelle: 0,
      modules: null,
      echangesSansPont: 0,
      retardMs: 0,
      file: new Map(),
    };
    this.serveurs.set(id, neuf);
    return neuf;
  }

  private solderEchus(id: string, s: Serveur, t: number): void {
    for (const o of s.file.values()) {
      const limite = o.expireA + (o.remis ? DELAI_RETOUR_MS : 0);
      if (t >= limite) this.solderSansIssue(id, s, o);
    }
  }

  private solderSansIssue(id: string, s: Serveur, o: OrdreEnFile): void {
    this.solder(id, s, o, o.remis ? 'sans_reponse' : 'expiree', null);
  }

  /** Issue d'un ordre : sorti de la file, écrite au journal. */
  private solder(
    id: string,
    s: Serveur,
    o: OrdreEnFile,
    etat: EtatCommande,
    detail: string | null,
  ): void {
    s.file.delete(o.id);
    o.fiche.etat = etat;
    o.fiche.detail = detail;
    void this.journal.noter({
      actorId: o.acteurId,
      action: `${o.module}.issue`,
      targetEntity: cible(o.module, id),
      metadata: {
        id: o.id,
        action: o.action,
        issue: etat,
        ...(detail && { detail }),
      },
      source: 'system',
    });
  }

  // ──────────────────────────── Panel : lire ────────────────────────────

  /** Serveurs de la configuration, et ceux qui ont déjà parlé. */
  serveursConnus(): string[] {
    return [
      ...new Set([...this.signature.serveursConnus, ...this.serveurs.keys()]),
    ];
  }

  exigerServeur(id: string): void {
    if (!this.serveurs.has(id) && !this.signature.serveursConnus.includes(id)) {
      throw new NotFoundException('Serveur introuvable.');
    }
  }

  /** À appeler quand une page montre ce module : le serveur envoie son état tant qu'elle le fait. */
  regarder(id: string, module: ModulePont): void {
    const vus = this.regards.get(id) ?? new Map<string, number>();
    vus.set(module.nom, Date.now());
    this.regards.set(id, vus);
  }

  presence(id: string, module: ModulePont): PresencePont {
    const s = this.serveurs.get(id);
    const vu = s?.modules?.get(module.nom);
    return {
      enLigne: !!s && enLigne(s),
      derniereNouvelle: s?.derniereNouvelle ?? null,
      installation: installation(s, module),
      versionPlugin: vu?.version ?? null,
    };
  }

  vue(id: string, module: ModulePont): VuePont {
    const s = this.serveurs.get(id);
    const vu = s?.modules?.get(module.nom);
    return {
      ...this.presence(id, module),
      retardMs: s?.retardMs ?? 0,
      etatA: vu?.etatA ?? null,
      etat: vu?.etat ?? null,
      empreinte: vu?.empreinte ?? null,
      detail: vu?.detail ?? null,
    };
  }

  /** Derniers ordres envoyés à ce module, du plus récent au plus ancien. */
  async ordres(
    id: string,
    module: ModulePont,
    limite: number,
  ): Promise<OrdreEnvoye[]> {
    const cle = cible(module.nom, id);
    let relecture = this.relectures.get(cle);
    if (!relecture) {
      relecture = this.relire(cle, module).catch((e: Error) => {
        // Le prochain appel réessaie ; ce qui est en mémoire se montre quand même.
        this.relectures.delete(cle);
        this.logger.warn(`historique de ${cle} illisible : ${e.message}`);
      });
      this.relectures.set(cle, relecture);
    }
    await relecture;
    return (this.histoires.get(cle) ?? [])
      .slice(-limite)
      .reverse()
      .map((o) => ({ ...o }));
  }

  /** Ordres envoyés avant le démarrage de l'API, lus au journal. */
  private async relire(cle: string, module: ModulePont): Promise<void> {
    const envois = await this.prisma.auditLog.findMany({
      where: {
        action: { in: module.actions.map((a) => `${module.nom}.${a}`) },
        targetEntity: cle,
      },
      orderBy: { createdAt: 'desc' },
      take: HISTOIRE_MAX,
      select: {
        action: true,
        metadata: true,
        createdAt: true,
        actor: { select: { minecraftUsername: true } },
      },
    });
    if (envois.length === 0) return;
    const issues = await this.prisma.auditLog.findMany({
      where: {
        action: `${module.nom}.issue`,
        targetEntity: cle,
        createdAt: { gte: envois[envois.length - 1].createdAt },
      },
      select: { metadata: true },
    });
    const parId = new Map(
      issues.map(({ metadata }) => {
        const m = metadata as unknown as MetaIssue;
        return [m.id, m] as const;
      }),
    );
    const recentes = this.histoires.get(cle) ?? [];
    const connues = new Set(recentes.map((o) => o.id));
    const anciennes = envois
      .map((e): OrdreEnvoye => {
        const m = e.metadata as unknown as MetaOrdre;
        const issue = parId.get(m.id);
        return {
          id: m.id,
          action: e.action.slice(module.nom.length + 1),
          resume: m.resume,
          acteur: e.actor.minecraftUsername,
          t: e.createdAt.getTime(),
          // Sans issue ni ordre en mémoire : l'API a redémarré entre-temps.
          etat: issue?.issue ?? 'sans_reponse',
          detail: issue?.detail ?? null,
        };
      })
      .filter((o) => !connues.has(o.id))
      .reverse();
    this.histoires.set(cle, [...anciennes, ...recentes].slice(-HISTOIRE_MAX));
  }

  private retenir(cle: string, fiche: OrdreEnvoye): void {
    // Une relecture du journal a pu passer entre l'écriture et cette ligne.
    const autres = (this.histoires.get(cle) ?? []).filter(
      (o) => o.id !== fiche.id,
    );
    this.histoires.set(cle, [...autres, fiche].slice(-HISTOIRE_MAX));
  }

  // ──────────────────────────── Panel : ordonner ────────────────────────────

  /** Compte une demande de ce compte ; lève 429 s'il en fait trop. */
  compter(compteId: string, urgence: boolean): void {
    const max = urgence ? URGENCES_PAR_MINUTE : ORDRES_PAR_MINUTE;
    const attente = this.limiteur.prendre(
      `${urgence ? 'urgence' : 'ordre'}:${compteId}`,
      max,
    );
    if (attente > 0) {
      throw tropDeDemandes(
        `${max} ordres par minute au plus : réessaie dans ${attente} s.`,
      );
    }
  }

  /** Lève 409 si l'ordre ne peut pas partir, 429 si la file est pleine ; rend la session du serveur. */
  exigerPret(id: string, module: ModulePont, session?: string): string {
    return this.pret(id, module, session).session;
  }

  private pret(id: string, module: ModulePont, session?: string): Serveur {
    const s = this.serveurs.get(id);
    if (!s || !enLigne(s)) {
      throw conflit(
        'HORS_LIGNE',
        'Ce serveur est hors ligne : rien n’est parti.',
      );
    }
    if (session !== undefined && s.session !== session) {
      throw conflit(
        'REDEMARRE',
        'Ce serveur vient de redémarrer : rien n’est parti.',
      );
    }
    const pose = installation(s, module);
    if (pose === 'inconnu') throw etatInconnu();
    if (pose !== 'oui') {
      throw conflit(
        'NON_INSTALLE',
        `${module.titre} n’est pas installé sur ce serveur.`,
      );
    }
    if (s.file.size >= ORDRES_MAX) {
      throw tropDeDemandes(
        `${ORDRES_MAX} ordres attendent déjà ce serveur : réessaie dans un instant.`,
      );
    }
    return s;
  }

  /**
   * Écrit l'ordre au journal, puis le met en file. Sans trace, il ne part pas.
   * L'appelant a déjà contrôlé le droit, la double authentification et le débit.
   */
  async envoyer(
    id: string,
    module: ModulePont,
    nouveau: NouvelOrdre,
  ): Promise<{ id: string; action: string; expireA: number }> {
    const session = this.exigerPret(id, module);
    const cle = cible(module.nom, id);
    const ordre: OrdreEnFile = {
      id: randomUUID(),
      module: module.nom,
      action: nouveau.action,
      donnees: nouveau.donnees,
      acteur: nouveau.acteur,
      acteurId: nouveau.acteurId,
      expireA: 0,
      octets: octets(nouveau.donnees),
      remis: false,
      fiche: {
        id: '',
        action: nouveau.action,
        resume: nouveau.resume,
        acteur: nouveau.acteur,
        t: Date.now(),
        etat: 'attente',
        detail: null,
      },
    };
    ordre.fiche.id = ordre.id;
    try {
      await this.journal.inscrire({
        actorId: nouveau.acteurId,
        action: `${module.nom}.${nouveau.action}`,
        targetEntity: cle,
        metadata: {
          id: ordre.id,
          resume: nouveau.resume,
          ...nouveau.metadata,
        },
        source: 'panel',
      });
    } catch (e) {
      this.logger.error(`journal indisponible : ${(e as Error).message}`);
      throw new ServiceUnavailableException({
        statusCode: 503,
        error: 'Service Unavailable',
        code: 'JOURNAL_INDISPONIBLE',
        message: 'Journal indisponible : rien n’est parti.',
      });
    }
    this.retenir(cle, ordre.fiche);
    let s: Serveur;
    try {
      // Le serveur a pu tomber, redémarrer ou se remplir pendant l'écriture.
      s = this.pret(id, module, session);
    } catch (e) {
      const connu = this.serveurs.get(id);
      if (connu) this.solder(id, connu, ordre, 'expiree', null);
      throw e;
    }
    ordre.expireA = Date.now() + EXPIRATION_MS;
    s.file.set(ordre.id, ordre);
    return { id: ordre.id, action: ordre.action, expireA: ordre.expireA };
  }
}

/** Ce que l'envoi et l'issue écrivent au journal. */
interface MetaOrdre {
  id: string;
  resume: string;
}
interface MetaIssue {
  id: string;
  issue: EtatCommande;
  detail?: string;
}

const cible = (module: string, serveur: string) => `${module}:${serveur}`;

const enLigne = (s: Serveur) => Date.now() - s.derniereNouvelle < EN_LIGNE_MS;

function installation(
  s: Serveur | undefined,
  module: ModulePont,
): Installation {
  if (s?.modules) return s.modules.has(module.nom) ? 'oui' : 'absent';
  return s && s.echangesSansPont >= ECHANGES_SANS_PONT
    ? 'console_ancienne'
    : 'inconnu';
}

/**
 * L'état et le détail ne sont pas joints à chaque échange : on garde les
 * derniers. `releveA` : heure du relevé, à l'heure de l'API.
 */
function fusionner(
  connu: ModuleVu | undefined,
  recu: ModuleRecu,
  releveA: number,
): ModuleVu {
  return {
    version: recu.version,
    etat: recu.etat ?? connu?.etat ?? null,
    etatA: recu.etat ? releveA : (connu?.etatA ?? null),
    ...(recu.detail
      ? { detail: recu.detail, empreinte: recu.empreinte }
      : {
          detail: connu?.detail ?? null,
          empreinte: connu?.empreinte ?? null,
        }),
  };
}

/** 409 que le panel reconnaît à `code`. */
export const conflit = (code: string, message: string) =>
  new ConflictException({
    statusCode: 409,
    error: 'Conflict',
    code,
    message,
  });

/** Le serveur est là, mais n'a pas encore tout dit (il vient de démarrer, ou personne ne regardait). */
export const etatInconnu = () =>
  conflit(
    'ETAT_INCONNU',
    'Les réglages de ce serveur ne sont pas encore arrivés : réessaie dans quelques secondes.',
  );

const tropDeDemandes = (message: string) =>
  new HttpException(
    {
      statusCode: 429,
      error: 'Too Many Requests',
      code: 'TROP_DE_DEMANDES',
      message,
    },
    HttpStatus.TOO_MANY_REQUESTS,
  );

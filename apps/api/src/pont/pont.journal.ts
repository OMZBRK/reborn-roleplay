import { Injectable } from '@nestjs/common';
import { AuditService, type LogInput } from '../audit/audit.service';

/**
 * Écritures au journal de la console, du pont, des transferts et des avancées,
 * l'une après l'autre dans une seule file : chaque entrée du journal porte le
 * hachage de la précédente.
 */
@Injectable()
export class JournalServeurs {
  private suite: Promise<void> = Promise.resolve();

  constructor(private readonly audit: AuditService) {}

  /** Écrit à la suite ; un échec est signalé par l'audit, jamais levé. */
  noter(entree: LogInput): Promise<void> {
    this.suite = this.suite.then(() => this.audit.log(entree));
    return this.suite;
  }

  /** Écrit à la suite, et lève si l'écriture échoue : ce qui n'est pas au journal ne part pas. */
  inscrire(entree: LogInput): Promise<void> {
    const ecriture = this.suite.then(() => this.audit.logStrict(entree));
    // La suite n'attend que la fin de cette écriture, réussie ou non.
    this.suite = ecriture.catch(() => undefined);
    return ecriture;
  }

  /** Fin des écritures déjà demandées. */
  aJour(): Promise<void> {
    return this.suite;
  }
}

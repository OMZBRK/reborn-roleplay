import { ISSUES } from '@/components/console/types';
import { dateHeure } from '@/lib/format';
import { LIBELLES_GRADES, LIBELLE_STATUT_TICKET, libelleServeur } from '@/lib/libelles';
import { STATUT_PHASE } from '@/lib/statuts';

/** Nom français des clés inscrites au journal par l'API ; une clé inconnue s'affiche telle quelle. */
const CLES: Record<string, string> = {
  annuleesSansPenalite: 'Sans pénalité',
  apres: 'Après',
  avant: 'Avant',
  calledAt: 'Appelé le',
  canal: 'Salon',
  capacite: 'Capacité',
  channel: 'Canal',
  commande: 'Commande',
  connue: 'Adresse connue',
  de: 'Ancien grade',
  decision: 'Décision',
  dejaAbsent: 'Déjà retiré de Discord',
  departAt: 'Sorti le',
  deployed: 'Techniques déployées',
  detail: 'Détail',
  discordMessageId: 'Message Discord',
  ecritForce: 'Écrit validé d’office',
  endAt: 'Fin',
  examinateurIds: 'Examinateurs',
  files: 'Fichiers',
  force: 'De force',
  from: 'Ancien grade',
  globalStatus: 'Candidature',
  hrpAvant: 'HRP, avant',
  issue: 'Résultat',
  longueur: 'Longueur',
  manquees: 'Absents',
  minecraftVersion: 'Version de Minecraft',
  motif: 'Motif',
  motifHorsJeu: 'Motif privé',
  newStatus: 'Nouveau statut',
  notesPrivees: 'Notes privées',
  oralARepasserLeve: 'Oral à repasser levé',
  oralAvant: 'Oral, avant',
  oralPassedAtAvant: 'Oral réussi le',
  partie: 'Partie',
  parties: 'Parties',
  phaseApres: 'Phase, après',
  phaseAvant: 'Phase, avant',
  ping: 'Mention',
  posteEnTest: 'Envoyée en test',
  presentAt: 'Arrivé le',
  previousAssignee: 'Pris avant par',
  previousStatus: 'Statut précédent',
  promotion: 'Whitelisté',
  refaireOral: 'Oral à refaire',
  reloaded: 'Rechargé',
  reservationId: 'Réservation',
  resultat: 'Décision',
  retardMaxMin: 'Retard admis (min)',
  reviewNotes: 'Message au candidat',
  roleApres: 'Nouveau grade',
  roleAvant: 'Ancien grade',
  roleDemoted: 'Grade retiré',
  rpAvant: 'RP, avant',
  seanceId: 'Séance',
  server: 'Serveur',
  serveur: 'Serveur',
  slugs: 'Techniques',
  staffNotes: 'Note privée',
  startAt: 'Début',
  statut: 'Statut',
  statutAvant: 'Candidature, avant',
  subject: 'Sujet',
  taille: 'Taille (octets)',
  target: 'Système',
  techniques: 'Techniques',
  ticket: 'Ticket',
  titre: 'Titre',
  to: 'Nouveau grade',
  url: 'Adresse',
  vers: 'Nouveau grade',
  version: 'Version',
  written: 'Fichiers écrits',
  writtenApproved: 'Écrit validé',
};

const VALEURS: Record<string, string> = {
  ...Object.fromEntries(Object.entries(STATUT_PHASE).map(([code, s]) => [code, s.label])),
  ...LIBELLES_GRADES,
  ...LIBELLE_STATUT_TICKET,
  ...Object.fromEntries(Object.entries(ISSUES).map(([code, i]) => [code, i.label])),
  APPROVED: 'Validé',
  NEEDS_REVISION: 'À revoir',
  REJECTED: 'Refusé',
  PENDING: 'En attente',
};

function dire(cle: string, v: unknown): string | null {
  if (typeof v === 'boolean') return v ? 'Oui' : 'Non';
  if (typeof v === 'number') return v.toLocaleString('fr-FR');
  if (typeof v !== 'string') return null;
  if (cle === 'server' || cle === 'serveur') return libelleServeur(v);
  if (/^\d{4}-\d{2}-\d{2}T[\d:.]+Z$/.test(v)) return dateHeure(v);
  return VALEURS[v] ?? v;
}

/** Détail d'une entrée du journal : nom et valeur en français, le code brut pour ce que le panel ne connaît pas. */
export function DetailJournal({ valeur }: { valeur: unknown }) {
  if (valeur !== null && typeof valeur === 'object' && !Array.isArray(valeur)) {
    const lignes = Object.entries(valeur);
    if (lignes.length > 0)
      return (
        <div>
          <div className="eyebrow mb-2">Détail</div>
          <dl className="kv" style={{ gridTemplateColumns: '140px minmax(0, 1fr)' }}>
            {lignes.map(([cle, v]) => (
              <div key={cle} className="contents">
                <dt className={Object.hasOwn(CLES, cle) ? undefined : 'mono'}>
                  {Object.hasOwn(CLES, cle) ? CLES[cle] : cle}
                </dt>
                <dd>
                  <Valeur cle={cle} v={v} />
                </dd>
              </div>
            ))}
          </dl>
        </div>
      );
  } else if (valeur !== null && valeur !== undefined) {
    return <Brut v={valeur} />;
  }
  return <p className="text-[13px] text-fg-3">Pas de détail.</p>;
}

function Valeur({ cle, v }: { cle: string; v: unknown }) {
  if (v === null || v === undefined || v === '') return <span className="text-fg-3">—</span>;
  const textes = (Array.isArray(v) ? v : [v]).map((x) => dire(cle, x));
  if (textes.every((t) => t !== null)) return <span className="whitespace-pre-wrap">{textes.join(', ') || '—'}</span>;
  return <Brut v={v} />;
}

const Brut = ({ v }: { v: unknown }) => (
  <pre className="mono m-0 whitespace-pre-wrap text-fg-2">{JSON.stringify(v, null, 2)}</pre>
);

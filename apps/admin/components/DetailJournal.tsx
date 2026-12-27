import { METEOS } from '@/components/carte/types';
import { ISSUES } from '@/components/console/types';
import { nomEspece } from '@/components/creatures/types';
import { FINS } from '@/components/transferts/types';
import { dateHeure } from '@/lib/format';
import { LIBELLES_GRADES, LIBELLE_STATUT_TICKET, libelleServeur } from '@/lib/libelles';
import { STATUT_PHASE } from '@/lib/statuts';

/** Nom français des clés inscrites au journal par l'API ; une clé inconnue s'affiche telle quelle. */
const CLES: Record<string, string> = {
  action: 'Ordre',
  allumee: 'Allumée',
  annuleesSansPenalite: 'Sans pénalité',
  apres: 'Après',
  avant: 'Avant',
  calledAt: 'Appelé le',
  canal: 'Salon',
  capacite: 'Capacité',
  cause: 'Cause',
  changements: 'Changements',
  channel: 'Canal',
  commande: 'Commande',
  connue: 'Adresse connue',
  de: 'Ancien grade',
  decision: 'Décision',
  dejaAbsent: 'Déjà retiré de Discord',
  departAt: 'Sorti le',
  deployed: 'Techniques déployées',
  destinataires: 'Destinataires',
  detail: 'Détail',
  discordMessageId: 'Message Discord',
  dureeMin: 'Durée (min)',
  ecritForce: 'Écrit validé d’office',
  endAt: 'Fin',
  equipe: 'À toute l’équipe',
  espece: 'Créature',
  examinateurIds: 'Examinateurs',
  fichiers: 'Fichiers',
  files: 'Fichiers',
  force: 'De force',
  from: 'Ancien grade',
  globalStatus: 'Candidature',
  hauteur: 'Hauteur du sol',
  hrpAvant: 'HRP, avant',
  ids: 'Numéros',
  intensite: 'Intensité (%)',
  issue: 'Résultat',
  lieu: 'Lieu',
  longueur: 'Longueur',
  manquees: 'Absents',
  minecraftVersion: 'Version de Minecraft',
  monde: 'Monde',
  motif: 'Motif',
  motifHorsJeu: 'Motif privé',
  newStatus: 'Nouveau statut',
  niveau: 'Niveau',
  nom: 'Nom',
  nombre: 'Nombre',
  notesPrivees: 'Notes privées',
  origine: 'Lesquelles',
  oralARepasserLeve: 'Oral à repasser levé',
  oralAvant: 'Oral, avant',
  oralPassedAtAvant: 'Oral réussi le',
  partie: 'Partie',
  parties: 'Parties',
  pause: 'En pause',
  phaseApres: 'Phase, après',
  phaseAvant: 'Phase, avant',
  ping: 'Mention',
  posteEnTest: 'Envoyée en test',
  presentAt: 'Arrivé le',
  previousAssignee: 'Pris avant par',
  previousStatus: 'Statut précédent',
  promotion: 'Whitelisté',
  pseudo: 'Joueur',
  raison: 'Raison',
  rayon: 'Rayon (blocs)',
  refaireOral: 'Oral à refaire',
  reloaded: 'Rechargé',
  reservationId: 'Réservation',
  resultat: 'Décision',
  resume: 'Résumé',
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
  type: 'Météo',
  url: 'Adresse',
  vers: 'Nouveau grade',
  version: 'Version',
  versionBase: 'Réglages partis de la version',
  written: 'Fichiers écrits',
  writtenApproved: 'Écrit validé',
  x: 'X',
  z: 'Z',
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

/** Codes des créatures et des transferts : des mots trop courants pour être traduits partout. */
const VALEURS_PAR_CLE: Record<string, Record<string, string>> = {
  action: {
    apparaitre: 'Faire apparaître',
    retirer: 'Retirer',
    pause: 'Pause',
    plafonds: 'Plafonds',
    mondes: 'Mondes',
    regles: 'Apparitions',
    dessiner: 'Dessiner',
    arreter: 'Arrêter le dessin',
    poser: 'Poser',
    modifier: 'Modifier',
    globale: 'Météo du serveur',
    monde: 'Météo d’un monde',
    allumer: 'Allumer ou éteindre',
    verifier: 'Vérifier',
  },
  type: Object.fromEntries(Object.entries(METEOS).map(([code, m]) => [code, m.nom])),
  origine: { toutes: 'Toutes', auto: 'Apparues seules', staff: 'Posées par le staff' },
  cause: FINS,
  raison: { a_activer: 'Sans double authentification', a_refaire: 'Session sans code à six chiffres' },
};

function dire(cle: string, v: unknown): string | null {
  if (typeof v === 'boolean') return v ? 'Oui' : 'Non';
  if (typeof v === 'number') return v.toLocaleString('fr-FR');
  if (typeof v !== 'string') return null;
  if (cle === 'server' || cle === 'serveur') return libelleServeur(v);
  if (/^\d{4}-\d{2}-\d{2}T[\d:.]+Z$/.test(v)) return dateHeure(v);
  if (cle === 'espece') return nomEspece(v);
  return VALEURS_PAR_CLE[cle]?.[v] ?? VALEURS[v] ?? v;
}

/** Détail d'une entrée du journal : nom et valeur en français, le code brut pour ce que le panel ne connaît pas. */
export function DetailJournal({ valeur }: { valeur: unknown }) {
  if (valeur !== null && typeof valeur === 'object' && !Array.isArray(valeur)) {
    // `donnees` : ce qui est parti au jeu, à plat comme le reste.
    const { donnees, ...reste } = valeur as Record<string, unknown>;
    const lignes = Object.entries({ ...reste, ...(donnees as object | undefined) });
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
  if (cle === 'espece' && v === null) return <>Toutes</>;
  if (v === null || v === undefined || v === '') return <span className="text-fg-3">—</span>;
  if (cle === 'changements' && Array.isArray(v)) return <Changements l={v as Changement[]} />;
  if (cle === 'lieu' && typeof v === 'object') return <>{direLieu(v as Record<string, unknown>)}</>;
  const textes = (Array.isArray(v) ? v : [v]).map((x) => dire(cle, x));
  if (textes.every((t) => t !== null)) return <span className="whitespace-pre-wrap">{textes.join(', ') || '—'}</span>;
  return <Brut v={v} />;
}

interface Changement {
  champ: string;
  avant: unknown;
  apres: unknown;
}

/** « Forêts, Sanglier : quantité », puis la valeur d'avant et celle d'après. */
function Changements({ l }: { l: Changement[] }) {
  const dit = (v: unknown) => (v === null || v === undefined || v === '' ? 'rien' : String(v));
  return (
    <ul className="flex w-full flex-col gap-2">
      {l.map((c, i) => (
        <li key={i}>
          <div className="text-fg-2">{c.champ}</div>
          <div>
            {dit(c.avant)} <span className="text-fg-3">→</span> {dit(c.apres)}
          </div>
        </li>
      ))}
    </ul>
  );
}

/** « Près de Lysandre, à 12 blocs », « world : 120, 70, -45 ». */
function direLieu(l: Record<string, unknown>): string {
  if (l.type === 'joueur') {
    return `Près ${l.pseudo ? `de ${String(l.pseudo)}` : 'd’un joueur'}${l.distance ? `, à ${String(l.distance)} blocs` : ''}`;
  }
  return `${String(l.monde)} : ${String(l.x)}, ${l.y === null || l.y === undefined ? 'au sol' : String(l.y)}, ${String(l.z)}`;
}

const Brut = ({ v }: { v: unknown }) => (
  <pre className="mono m-0 whitespace-pre-wrap text-fg-2">{JSON.stringify(v, null, 2)}</pre>
);

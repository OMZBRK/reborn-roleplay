import Link from 'next/link';
import { CadreConnexion } from '@/components/CadreConnexion';

export default function PageIntrouvable() {
  return (
    <CadreConnexion titre="Page introuvable">
      <p className="mt-2 text-fg-2">L’adresse a changé, ou la page n’existe pas encore.</p>
      <Link href="/dashboard" className="btn btn-block mt-6 h-11">
        Retour à l’accueil
      </Link>
    </CadreConnexion>
  );
}

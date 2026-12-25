'use client';

import { useRouter } from 'next/navigation';
import { useEffect } from 'react';
import { CadreConnexion } from '@/components/CadreConnexion';
import { API_BASE } from '@/lib/api';
import { isAuthenticated } from '@/lib/auth';

/**
 * Connexion : un bouton, une phrase. L'API refuse un compte qui n'est pas du
 * staff, avec un message en français (voir auth/callback).
 */
export default function ConnexionPage() {
  const router = useRouter();

  useEffect(() => {
    if (isAuthenticated()) router.replace('/dashboard');
  }, [router]);

  return (
    <CadreConnexion titre="Panel staff Reborn">
      <p className="mt-2 text-fg-2">Connecte-toi avec le compte Discord lié à ton compte Reborn.</p>
      <a href={`${API_BASE}/auth/discord/staff/start`} className="btn btn-primary btn-block mt-6 h-11">
        Se connecter avec Discord
      </a>
      <p className="mt-4 text-[13px] text-fg-3">Pas encore lié ? Ça se fait depuis le launcher.</p>
    </CadreConnexion>
  );
}

import { useState } from "react";
import { useNavigate } from "react-router";
import { LogOut } from "lucide-react";
import { Bouton, Etat, Rang } from "../../components/affiches";
import { logout } from "../../lib/auth";
import { useAuthStore } from "../../stores/auth-store";
import { Copier } from "./Copier";

export function AccountTab() {
  const user = useAuthStore((s) => s.user);
  const setSession = useAuthStore((s) => s.setSession);
  const navigate = useNavigate();
  const [loggingOut, setLoggingOut] = useState(false);

  async function handleLogout() {
    setLoggingOut(true);
    try {
      await logout();
    } catch (err) {
      // Même si la révocation côté API échoue (hors ligne…), on vide la
      // session locale ; le jeton expirera seul.
      console.warn("[settings] déconnexion côté API impossible :", err);
    }
    setSession(null);
    navigate("/login", { replace: true });
  }

  return (
    <>
      <Identifiant nom="UUID Minecraft" valeur={user?.minecraftUuid} />
      <Identifiant nom="Identifiant Reborn" valeur={user?.id} />
      <Rang
        nom="Déconnexion"
        explication={
          <>
            Ferme ta session sur tous tes appareils.
            <small>Ton compte reste proposé à l’écran de connexion, sa croix l’efface.</small>
          </>
        }
      >
        <Bouton icone={LogOut} occupe={loggingOut} onClick={() => void handleLogout()}>
          Se déconnecter
        </Bouton>
      </Rang>
    </>
  );
}

/** Un identifiant à donner au staff : sélectionnable, et copié d'un clic. */
function Identifiant({ nom, valeur }: { nom: string; valeur: string | undefined }) {
  const [erreur, setErreur] = useState<string | null>(null);
  return (
    <Rang
      nom={nom}
      explication={valeur ? <code className="out-code">{valeur}</code> : "Inconnu"}
      suite={erreur && <Etat ton="erreur">{erreur}</Etat>}
    >
      {valeur && <Copier texte={valeur} onErreur={setErreur} />}
    </Rang>
  );
}

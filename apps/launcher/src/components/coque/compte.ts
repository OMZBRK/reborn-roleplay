import { useAuthStore } from "../../stores/auth-store";
import { mapRole, ROLE_META } from "../sidebar/role";

/** Vrai tant que la candidature n'est pas acceptée : le grade PLAYER est celui de l'arrivée. */
export function useCandidat(): boolean {
  return useAuthStore((s) => s.user?.role === "PLAYER");
}

/** Ce que montre le bas du menu : nom, initiale, et le grade en un mot. */
export function useProfil(): { nom: string; initiale: string; grade: string } {
  const user = useAuthStore((s) => s.user);
  const nom = user?.displayName ?? user?.minecraftUsername ?? "Joueur";
  const role = mapRole(user?.role);
  const grade = role === "player" ? "Candidat" : role === "whitelisted" ? "Joueur" : ROLE_META[role].label;
  return { nom, initiale: nom.charAt(0).toUpperCase(), grade };
}

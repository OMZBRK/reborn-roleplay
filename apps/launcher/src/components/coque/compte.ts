import { useAuthStore } from "../../stores/auth-store";
import { mapRole, ROLE_META, type RoleType } from "../sidebar/role";

/** Vrai tant que la candidature n'est pas acceptée : le grade PLAYER est celui de l'arrivée. */
export function useCandidat(): boolean {
  return useAuthStore((s) => s.user?.role === "PLAYER");
}

/** Les grades qui se disent autrement dans la petite place du menu. */
const COURT: Partial<Record<RoleType, string>> = {
  player: "Candidat",
  whitelisted: "Joueur",
  communityManager: "Community",
};

/**
 * Largeur d'un nom, en lettres courantes : un « i » prend la moitié, une capitale un quart de
 * plus. La barre latérale en tire la taille qui le montre en entier (seize lettres au plus, la
 * limite de Minecraft), quelle que soit la police.
 */
export function largeurNom(nom: string): number {
  let n = 0;
  for (const c of nom) n += /[MWmw]/.test(c) ? 1.55 : /[ijlIftr]/.test(c) ? 0.55 : /[A-Z]/.test(c) ? 1.25 : 1;
  return Math.max(1, n);
}

/** Ce que montre le bas du menu : nom, initiale, et le grade en un mot. */
export function useProfil(): { nom: string; initiale: string; grade: string } {
  const user = useAuthStore((s) => s.user);
  const nom = user?.displayName ?? user?.minecraftUsername ?? "Joueur";
  const role = mapRole(user?.role);
  const grade = COURT[role] ?? ROLE_META[role].label;
  return { nom, initiale: nom.charAt(0).toUpperCase(), grade };
}

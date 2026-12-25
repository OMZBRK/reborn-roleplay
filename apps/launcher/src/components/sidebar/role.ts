import type { LauncherUser } from "../../stores/auth-store";

export type RoleType =
  | "player"
  | "whitelisted"
  | "testeur"
  | "builder"
  | "graphiste"
  | "scenariste"
  | "communityManager"
  | "animateur"
  | "gameDesigner"
  | "helper"
  | "modelisateur"
  | "developpeur"
  | "moderator"
  | "responsable"
  | "admin"
  | "owner";

export type RoleMeta = {
  label: string;
  color: string;
};

export const ROLE_META: Record<RoleType, RoleMeta> = {
  player: { label: "Joueur", color: "var(--color-role-player)" },
  whitelisted: { label: "Whitelisted", color: "var(--color-role-whitelisted)" },
  testeur: { label: "Testeur", color: "var(--color-role-helper)" },
  builder: { label: "Builder", color: "var(--color-role-helper)" },
  graphiste: { label: "Graphiste", color: "var(--color-role-helper)" },
  scenariste: { label: "Scénariste", color: "var(--color-role-helper)" },
  communityManager: { label: "Community manager", color: "var(--color-role-helper)" },
  animateur: { label: "Animateur", color: "var(--color-role-helper)" },
  gameDesigner: { label: "Game designer", color: "var(--color-role-helper)" },
  helper: { label: "Helper", color: "var(--color-role-helper)" },
  modelisateur: { label: "Modélisateur", color: "var(--color-role-helper)" },
  developpeur: { label: "Développeur", color: "var(--color-role-helper)" },
  moderator: { label: "Modérateur", color: "var(--color-role-moderator)" },
  responsable: { label: "Responsable", color: "var(--color-role-moderator)" },
  admin: { label: "Admin", color: "var(--color-role-admin)" },
  owner: { label: "Owner", color: "var(--color-role-owner)" },
};

export function mapRole(role: LauncherUser["role"] | undefined): RoleType {
  switch (role) {
    case "WHITELISTED":
      return "whitelisted";
    case "TESTEUR":
      return "testeur";
    case "BUILDER":
      return "builder";
    case "GRAPHISTE":
      return "graphiste";
    case "SCENARISTE":
      return "scenariste";
    case "COMMUNITY_MANAGER":
      return "communityManager";
    case "ANIMATEUR":
      return "animateur";
    case "GAME_DESIGNER":
      return "gameDesigner";
    case "HELPER":
      return "helper";
    case "MODELISATEUR":
      return "modelisateur";
    case "DEVELOPPEUR":
      return "developpeur";
    case "MODERATOR":
    case "WHITELIST_REVIEWER":
      return "moderator";
    case "RESPONSABLE":
      return "responsable";
    case "ADMIN":
      return "admin";
    case "OWNER":
      return "owner";
    case "PLAYER":
    default:
      return "player";
  }
}

// Les pages du launcher : leur nom, leur adresse, et où on les trouve. Seul endroit
// à changer pour déplacer une page entre le menu et le tiroir « Plus ».

export type PageId =
  | "accueil"
  | "patchnotes"
  | "personnages"
  | "reglement"
  | "lore"
  | "boutique"
  | "whitelist"
  | "documentation"
  | "tickets"
  | "carte"
  | "captures"
  | "mods"
  | "journal"
  | "parametres";

export const PAGES: Record<PageId, { nom: string; adresse: string }> = {
  accueil: { nom: "Accueil", adresse: "/home" },
  patchnotes: { nom: "Patch Notes", adresse: "/patchnotes" },
  personnages: { nom: "Personnages", adresse: "/personnages" },
  reglement: { nom: "Règlement", adresse: "/rules" },
  lore: { nom: "Lore", adresse: "/lore" },
  boutique: { nom: "Boutique", adresse: "/shop" },
  whitelist: { nom: "Whitelist", adresse: "/whitelist" },
  documentation: { nom: "Documentation", adresse: "/docs" },
  tickets: { nom: "Tickets", adresse: "/tickets" },
  carte: { nom: "Carte", adresse: "/map" },
  captures: { nom: "Captures d'écran", adresse: "/screenshots" },
  mods: { nom: "Mods et Shaders", adresse: "/mods" },
  journal: { nom: "Journal du jeu", adresse: "/journal" },
  parametres: { nom: "Paramètres", adresse: "/settings" },
};

/** Les mots du menu : le joueur accepté, et celui qui candidate. */
export const MENU: Record<"joueur" | "candidat", readonly PageId[]> = {
  joueur: ["accueil", "patchnotes", "personnages", "reglement", "lore", "boutique"],
  candidat: ["accueil", "whitelist", "reglement", "lore", "documentation", "tickets"],
};

/** Le tiroir « Plus » : ce qui est déjà dans le menu n'y est pas répété. */
export const PLUS: readonly { titre: string; pages: readonly PageId[] }[] = [
  { titre: "Le village", pages: ["carte", "captures", "patchnotes", "personnages", "boutique"] },
  { titre: "L'équipe", pages: ["whitelist", "tickets", "documentation"] },
  { titre: "Ton jeu", pages: ["mods", "journal", "parametres"] },
];

/** La page d'une adresse ; /rules/<article> reste sur le Règlement. */
export function pageDe(chemin: string): PageId | null {
  for (const id of Object.keys(PAGES) as PageId[]) {
    const { adresse } = PAGES[id];
    if (chemin === adresse || chemin.startsWith(`${adresse}/`)) return id;
  }
  return null;
}

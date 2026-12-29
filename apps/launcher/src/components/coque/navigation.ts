import {
  Book,
  BookOpen,
  Camera,
  FileQuestion,
  FileText,
  Home,
  LifeBuoy,
  Map,
  Package,
  ScrollText,
  Settings,
  ShoppingBag,
  Sparkles,
  UsersRound,
  type LucideIcon,
} from "lucide-react";

// Les pages du launcher : leur nom, leur adresse, leur pictogramme, et leur rubrique dans
// la barre latérale. Seul endroit à changer pour déplacer une page.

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

export const PAGES: Record<PageId, { nom: string; adresse: string; icone: LucideIcon }> = {
  accueil: { nom: "Accueil", adresse: "/home", icone: Home },
  patchnotes: { nom: "Patch Notes", adresse: "/patchnotes", icone: Sparkles },
  personnages: { nom: "Personnages", adresse: "/personnages", icone: UsersRound },
  reglement: { nom: "Règlement", adresse: "/rules", icone: Book },
  lore: { nom: "Lore", adresse: "/lore", icone: BookOpen },
  boutique: { nom: "Boutique", adresse: "/shop", icone: ShoppingBag },
  whitelist: { nom: "Whitelist", adresse: "/whitelist", icone: FileText },
  documentation: { nom: "Documentation", adresse: "/docs", icone: FileQuestion },
  tickets: { nom: "Tickets", adresse: "/tickets", icone: LifeBuoy },
  carte: { nom: "Carte", adresse: "/map", icone: Map },
  captures: { nom: "Captures d’écran", adresse: "/screenshots", icone: Camera },
  mods: { nom: "Mods et Shaders", adresse: "/mods", icone: Package },
  journal: { nom: "Journal du jeu", adresse: "/journal", icone: ScrollText },
  parametres: { nom: "Paramètres", adresse: "/settings", icone: Settings },
};

/** Les rubriques de la barre latérale. Toutes les pages y sont, sauf le Journal et les
 *  Paramètres : ils sont avec le compte, en bas. Discord suit les Tickets (Menu.tsx). */
export const RUBRIQUES: readonly { titre: string; pages: readonly PageId[] }[] = [
  { titre: "Principal", pages: ["accueil", "boutique", "whitelist", "personnages", "carte", "captures"] },
  { titre: "Contenu", pages: ["mods", "reglement", "lore", "patchnotes", "documentation"] },
  { titre: "Support", pages: ["tickets"] },
];

/** La page d'une adresse ; /rules/<article> reste sur le Règlement. */
export function pageDe(chemin: string): PageId | null {
  for (const id of Object.keys(PAGES) as PageId[]) {
    const { adresse } = PAGES[id];
    if (chemin === adresse || chemin.startsWith(`${adresse}/`)) return id;
  }
  return null;
}

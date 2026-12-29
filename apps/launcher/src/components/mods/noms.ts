// Le nom, la phrase et le pictogramme de chaque mod du modpack. Un mod inconnu garde le
// nom de son fichier : la liste vient toujours du disque et du serveur, jamais d'ici.

import {
  BicepsFlexed,
  Blocks,
  Eye,
  EyeOff,
  Film,
  Flame,
  Gauge,
  Hammer,
  Layers,
  LayoutDashboard,
  List,
  MemoryStick,
  MessageSquareOff,
  Mic,
  Mountain,
  Music,
  Package,
  PawPrint,
  PersonStanding,
  Puzzle,
  Rabbit,
  Settings2,
  ShieldCheck,
  Shirt,
  SlidersHorizontal,
  Smile,
  Sparkles,
  Sun,
  Swords,
  Telescope,
  Zap,
  type LucideIcon,
} from "lucide-react";

export type FicheMod = {
  nom: string;
  icone: LucideIcon;
  /** À quoi il sert, en quelques mots : la carte d'un mod installé n'a qu'une ligne. */
  mot?: string;
  /** Prévient avant d'activer un mod qui divise les images par seconde. */
  lourd?: string;
};

const FICHES: [debut: string, fiche: FicheMod][] = [
  ["reborn-hud", { nom: "Reborn HUD", icone: LayoutDashboard, mot: "Les menus et l’affichage en jeu." }],
  ["reborn-combat", { nom: "Reborn Combat", icone: Swords, mot: "Les combats." }],
  ["reborn-light", { nom: "Reborn Light", icone: Sun, mot: "La lumière améliorée." }],
  ["reborn-ost", { nom: "Reborn OST", icone: Music, mot: "Les musiques du serveur." }],
  ["reborn-integrity", { nom: "Reborn Integrity", icone: ShieldCheck, mot: "Ton entrée sur le serveur." }],
  ["reborn-affinites", { nom: "Reborn Affinités", icone: Flame, mot: "Les épreuves des éléments." }],
  ["fabric-api", { nom: "Fabric API", icone: Blocks, mot: "Le socle des mods." }],
  ["fabric-language-kotlin", { nom: "Fabric Kotlin", icone: Puzzle, mot: "Le socle de certains mods." }],
  ["yet_another_config_lib", { nom: "Config Lib", icone: SlidersHorizontal, mot: "Les réglages des mods." }],
  ["sodium-extra", { nom: "Sodium Extra", icone: Settings2, mot: "Plus de réglages d’image." }],
  ["sodium", { nom: "Sodium", icone: Zap, mot: "Plus d’images par seconde." }],
  ["lithium", { nom: "Lithium", icone: Gauge, mot: "Un jeu plus fluide." }],
  ["ferritecore", { nom: "FerriteCore", icone: MemoryStick, mot: "Moins de mémoire utilisée." }],
  ["entityculling", { nom: "Entity Culling", icone: EyeOff, mot: "Ne dessine pas ce qui est caché." }],
  ["entity_texture_features", { nom: "Entity Textures", icone: PawPrint, mot: "Des créatures plus variées." }],
  ["entity_model_features", { nom: "Entity Models", icone: Rabbit, mot: "Des modèles de créatures variés." }],
  ["plasmovoice", { nom: "Plasmo Voice", icone: Mic, mot: "La voix de proximité." }],
  ["emotecraft", { nom: "Emotecraft", icone: Smile, mot: "Les emotes de ton personnage." }],
  ["PlayerAnimationLib", { nom: "Player Animation", icone: PersonStanding, mot: "Les animations des joueurs." }],
  ["BendableCuboids", { nom: "Bendable Cuboids", icone: BicepsFlexed, mot: "Bras et jambes qui plient." }],
  ["firstperson", { nom: "First Person", icone: Eye, mot: "Tu vois ton propre corps." }],
  ["skinlayers3d", { nom: "Skin Layers", icone: Shirt, mot: "Des skins en relief." }],
  ["iris", { nom: "Iris", icone: Sparkles, mot: "Pour ajouter tes shaders.", lourd: "Pour les gros\u00a0PC." }],
  ["DistantHorizons", { nom: "Distant Horizons", icone: Mountain, mot: "Voir le village de très loin.", lourd: "Très lourd, pour les gros\u00a0PC." }],
  ["zoomify", { nom: "Zoomify", icone: Telescope, mot: "Une vraie longue-vue." }],
  ["NoChatReports", { nom: "No Chat Reports", icone: MessageSquareOff, mot: "Aucun message signalé à Mojang." }],
  ["continuity", { nom: "Continuity", icone: Layers, mot: "Des textures qui se raccordent." }],
  ["modmenu", { nom: "Mod Menu", icone: List, mot: "La liste des mods dans le jeu." }],
  ["replaymod", { nom: "Replay Mod", icone: Film, mot: "Pour revoir et filmer tes parties." }],
  ["Axiom", { nom: "Axiom", icone: Hammer, mot: "L’outil de construction du staff." }],
];

/** Fiche d'un mod d'après son fichier (« sodium-fabric-0.9.4+mc26.3.jar »), sinon d'après son identifiant. */
export function ficheMod(fichier: string, id?: string | null): FicheMod {
  const cherche = (texte: string) =>
    FICHES.find(([debut]) => texte.toLowerCase().startsWith(debut.toLowerCase()))?.[1];
  return cherche(fichier) ?? (id ? cherche(id) : undefined) ?? { nom: id ?? fichier.replace(/\.jar$/i, ""), icone: Package };
}

// Le nom et la phrase de chaque mod du modpack. Un mod inconnu garde le nom
// de son fichier et sa version : la liste vient toujours du disque et du
// serveur, jamais d'ici.

export type FicheMod = {
  nom: string;
  /** Une phrase courte ; sans elle, la page montre la version. */
  mot?: string;
  /** Prévient avant d'activer un mod qui divise les images par seconde. */
  lourd?: string;
};

const FICHES: [debut: string, fiche: FicheMod][] = [
  ["reborn-hud", { nom: "Reborn HUD" }],
  ["reborn-combat", { nom: "Reborn Combat" }],
  ["reborn-light", { nom: "Reborn Light" }],
  ["reborn-ost", { nom: "Reborn OST" }],
  ["reborn-integrity", { nom: "Reborn Integrity" }],
  ["reborn-affinites", { nom: "Reborn Affinités" }],
  ["fabric-api", { nom: "Fabric API", mot: "Le socle des mods." }],
  ["fabric-language-kotlin", { nom: "Fabric Kotlin", mot: "Le socle de certains mods." }],
  ["yet_another_config_lib", { nom: "Config Lib", mot: "Les réglages des mods." }],
  ["sodium-extra", { nom: "Sodium Extra", mot: "Plus de réglages d’image." }],
  ["sodium", { nom: "Sodium", mot: "Plus d’images par seconde." }],
  ["lithium", { nom: "Lithium", mot: "Un jeu plus fluide." }],
  ["ferritecore", { nom: "FerriteCore", mot: "Moins de mémoire utilisée." }],
  ["entityculling", { nom: "Entity Culling", mot: "Ne dessine pas ce qui est caché." }],
  ["entity_texture_features", { nom: "Entity Textures", mot: "Des textures variées pour les créatures." }],
  ["entity_model_features", { nom: "Entity Models", mot: "Des modèles variés pour les créatures." }],
  ["plasmovoice", { nom: "Plasmo Voice", mot: "La voix de proximité." }],
  ["emotecraft", { nom: "Emotecraft", mot: "Les emotes de ton personnage." }],
  ["PlayerAnimationLib", { nom: "Player Animation", mot: "Les animations des joueurs." }],
  ["BendableCuboids", { nom: "Bendable Cuboids", mot: "Des bras et des jambes qui plient." }],
  ["firstperson", { nom: "First Person", mot: "Ton corps visible en première personne." }],
  ["skinlayers3d", { nom: "Skin Layers", mot: "Des skins en relief." }],
  ["iris", { nom: "Iris", mot: "Pour ajouter tes shaders.", lourd: "Pour les gros PC." }],
  ["DistantHorizons", { nom: "Distant Horizons", mot: "Voir le village de très loin.", lourd: "Très lourd, pour les gros PC." }],
  ["zoomify", { nom: "Zoomify", mot: "Une vraie longue-vue." }],
  ["NoChatReports", { nom: "No Chat Reports", mot: "Aucun message signé ni signalé à Mojang." }],
  ["continuity", { nom: "Continuity", mot: "Des textures qui se raccordent." }],
  ["modmenu", { nom: "Mod Menu", mot: "La liste des mods dans le jeu." }],
  ["replaymod", { nom: "Replay Mod", mot: "Pour revoir et filmer tes parties." }],
  ["Axiom", { nom: "Axiom", mot: "L’outil de construction du staff." }],
];

/** Fiche d'un mod d'après son fichier (« sodium-fabric-0.9.4+mc26.3.jar »), sinon d'après son identifiant. */
export function ficheMod(fichier: string, id?: string | null): FicheMod {
  const cherche = (texte: string) =>
    FICHES.find(([debut]) => texte.toLowerCase().startsWith(debut.toLowerCase()))?.[1];
  return cherche(fichier) ?? (id ? cherche(id) : undefined) ?? { nom: id ?? fichier.replace(/\.jar$/i, "") };
}

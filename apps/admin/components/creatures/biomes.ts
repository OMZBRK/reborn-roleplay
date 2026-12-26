/**
 * Groupes de biomes (docs/technique/CREATURES.md §3.3) : nom montré et biomes
 * de Minecraft 26.3 que chacun couvre, avec leur nom français du jeu. La règle
 * de rangement est dans le plugin ; ici, rien que des mots. L'ordre est celui
 * de l'affichage : la surface de tous les jours d'abord.
 */
export const GROUPES_BIOMES: ReadonlyArray<{ id: string; nom: string; biomes: string }> = [
  {
    id: 'forets',
    nom: 'Forêts',
    biomes:
      'Forêt, forêt fleurie, forêt sombre, forêt ambrée, forêt venteuse, forêts de bouleaux, jardin pâle.',
  },
  { id: 'plaines', nom: 'Plaines', biomes: 'Plaines, plaines de tournesols.' },
  { id: 'taigas', nom: 'Taïgas', biomes: 'Taïga, taïga enneigée, taïgas anciennes de pins et de sapins.' },
  { id: 'neige', nom: 'Neige', biomes: 'Plaines enneigées, stalagmites de glace.' },
  {
    id: 'montagnes',
    nom: 'Montagnes',
    biomes:
      'Pics gelés, dentelés et rocheux, pentes enneigées, collines venteuses, prairie, bosquet, bosquet de cerisiers.',
  },
  { id: 'marais', nom: 'Marais', biomes: 'Marais, marais à mangroves.' },
  { id: 'jungles', nom: 'Jungles', biomes: 'Jungle, jungle clairsemée, jungle de bambous.' },
  { id: 'savanes', nom: 'Savanes', biomes: 'Savane, savane venteuse, plateau de savane.' },
  { id: 'deserts', nom: 'Déserts et badlands', biomes: 'Désert, badlands, badlands boisées et érodées.' },
  {
    id: 'rivieres',
    nom: 'Rivières et plages',
    biomes: 'Rivière, rivière gelée, plage, plage enneigée, côte rocheuse.',
  },
  { id: 'oceans', nom: 'Océans', biomes: 'Tous les océans : chauds, tièdes, froids, gelés et profonds.' },
  {
    id: 'grottes',
    nom: 'Grottes',
    biomes: 'Cavernes luxuriantes, de spéléothèmes et de soufre, abîmes.',
  },
  {
    id: 'nether',
    nom: 'Nether',
    biomes:
      'Terres désolées, forêt carmin, forêt biscornue, vallée des âmes, deltas de basalte.',
  },
  { id: 'end', nom: 'End', biomes: 'L’End et toutes ses îles.' },
  { id: 'autres', nom: 'Autres', biomes: 'Champs de champignons, et tout biome ajouté par un monde sur mesure.' },
];

// Les textes du Règlement et du Lore, livrés avec le launcher : ils restent lisibles
// hors ligne. L'API garde aussi un règlement et un lore (rules_current, lore_current),
// en un seul texte Markdown sans thèmes : aucune page ne les affiche.
//
// `body` et `intro` sont du HTML écrit ici, jamais par un joueur. Balises prévues par
// le style (.af-texte et .lec-texte) : p, b, ul, ol, h4, blockquote, img, table, a.
// Les identifiants sont des adresses (/rules/hrp, /lore/konoha) : ne pas les renommer.

export type Section = {
  title: string;
  body: string;
  /** Lore : date ou époque, écrite au-dessus du titre. */
  era?: string;
};

/** `intro` : une phrase, ce que couvre le thème. */
export type RulesCategory = { id: string; name: string; intro: string; sections: Section[] };
export type LoreCategory = { id: string; name: string; intro: string; sections: Section[] };

export const RULES_CATEGORIES: readonly RulesCategory[] = [
  {
    id: "roleplay",
    name: "Roleplay",
    intro: "Armes uniques, captures, guerres, masques\u00a0: ce qui encadre les scènes en jeu.",
    sections: [
      {
        title: "Armes uniques / Item unique",
        body: "<p>Une <b>arme unique</b> est un objet narratif lié à un personnage. Elle ne se vole pas en HRP, ne se loot pas par opportunisme, et nécessite une capture RP construite pour changer de main.</p><ul><li>Maximum <b>une arme unique par personnage</b>, validée par le staff.</li><li>La perte ne peut survenir qu’à l’issue d’une scène RP perdue avec témoins.</li><li>La duplication via crash, alt ou exploit entraîne un <b>retrait définitif</b> et un avertissement.</li></ul>",
      },
      {
        title: "Arnaque / Racket",
        body: "<p>L’arnaque et le racket sont autorisés dans un cadre RP cohérent. Ils doivent rester <b>réalistes</b>, justifiés par le contexte (clan, dette, territoire) et ne jamais cibler un joueur incapable de répondre.</p><ul><li>Pas plus de <b>50\u00a0000 ryos</b> par scène pour un PNJ joueur isolé.</li><li>Le racket d’un commerce nécessite 3\u00a0joueurs minimum et un préavis de 24h.</li></ul>",
      },
      {
        title: "Repli",
        body: "<p>Tout personnage a le droit de <b>se replier</b> si la scène devient injouable, déséquilibrée, ou si un crash technique survient. Le repli doit être annoncé en RP (fuite, embuscade contournée, fumigène) et non par déconnexion.</p>",
      },
      {
        title: "Batailles entre ninja (préméditée)",
        body: "<p>Une bataille préméditée se planifie <b>au moins 48h à l’avance</b> sur Discord avec un arbitre staff. Les conditions de victoire, le nombre de combattants et les enjeux sont actés par écrit avant le début de la scène.</p>",
      },
      {
        title: "Captures de Ninjas (Hors Batailles / Guerres)",
        body: "<p>Une capture hors guerre nécessite <b>3\u00a0captureurs</b> contre 1 cible isolée, ou égalité numérique +1. La cible peut être détenue <b>maximum 6h IRL</b>, après quoi un échange ou une libération RP doit avoir lieu.</p>",
      },
      {
        title: "Familles",
        body: "<p>Les <b>familles RP</b> sont validées par le staff lore. Elles donnent accès à des ressources narratives (manoir, jutsus, héritage) mais imposent des devoirs\u00a0: présence, transmission, intrigue politique active.</p>",
      },
      {
        title: "Guerres",
        body: "<p>Une <b>guerre de clans</b> ou de villages se déclare via un casus belli documenté. Durée minimale\u00a0: 2\u00a0semaines RP. Tout PK pendant guerre est <b>définitif</b> sauf clause contraire signée.</p>",
      },
      {
        title: "Haut-Gradé",
        body: "<p>L’accès aux grades <b>Jonin et au-delà</b> passe par une scène d’évaluation RP devant le Kage du village. Les hauts-gradés ont des obligations de présence en réunion (2/mois) et de mentorat (1 élève actif).</p>",
      },
      {
        title: "Masques",
        body: "<p>Le port d’un <b>masque ANBU ou clandestin</b> permet de cacher l’identité du personnage. Toutefois, des indices RP (cicatrices, voix, jutsu signature) peuvent être légitimement reconnus par les autres joueurs.</p>",
      },
      {
        title: "Naissance Clan",
        body: "<p>Un <b>nouveau clan</b> peut naître via 5\u00a0membres actifs, un dojutsu/kekkei genkai validé par le staff lore, et un patriarche/matriarche élu en RP. Délai minimum d’instruction\u00a0: 3\u00a0semaines.</p>",
      },
    ],
  },
  {
    id: "hrp",
    name: "HRP",
    intro: "Discord, comptes, informations\u00a0: ce qui se passe hors de ton personnage.",
    sections: [
      {
        title: "Discord & vocaux",
        body: "<p>Le serveur Discord est une <b>extension du jeu</b>. Toute insulte, doxxing, ou comportement toxique est sanctionné de la même manière qu’en jeu. Les vocaux RP sont distincts des vocaux HRP, ne pas mélanger.</p>",
      },
      {
        title: "Méta-game & Power-game",
        body: "<p>Le <b>méta-game</b> (utiliser des informations HRP en RP) et le <b>power-game</b> (imposer une action sans laisser de chance) sont strictement interdits. Toute action doit pouvoir être justifiée IC.</p>",
      },
      {
        title: "Multi-comptes",
        body: "<p>Un seul compte par joueur, sauf <b>dérogation staff</b> pour personnage secondaire. L’utilisation d’un alt pour contourner un PK ou influencer une scène est sanctionnée par bannissement.</p>",
      },
    ],
  },
  {
    id: "lexique",
    name: "Lexique RP",
    intro: "Les mots à connaître pour comprendre les autres règles.",
    sections: [
      {
        title: "IC / OOC / IG / HRP",
        body: "<p><b>IC</b> (In Character) = en jeu, dans la peau du personnage. <b>OOC</b> (Out Of Character) = hors-jeu. <b>IG</b> (In Game) = sur le serveur. <b>HRP</b> (Hors Roleplay) = synonyme français de OOC. Toujours préciser // HRP\u00a0: avant une remarque OOC en jeu.</p>",
      },
      {
        title: "PK / CK / KS",
        body: "<p><b>PK</b> (Player Kill) = mort RP du personnage, qui se traduit par une suppression du perso. <b>CK</b> (Character Kill) = mort narrative validée par le staff. <b>KS</b> (Kill Steal) = voler la victoire d’un combat, interdit.</p>",
      },
      {
        title: "Kekkei Genkai & Dojutsu",
        body: "<p>Un <b>Kekkei Genkai</b> est une aptitude héréditaire propre à un clan. Les dojutsu (Sharingan, Byakugan…) sont des KKG oculaires soumis à validation et quota par village.</p>",
      },
    ],
  },
  {
    id: "rpk",
    name: "RPK",
    intro: "Quand un personnage peut mourir en RP, et ce qui se passe ensuite.",
    sections: [
      {
        title: "Conditions du RPK",
        body: "<p>Un <b>RPK</b> (Roleplay Kill) doit suivre une scène équilibrée, avec témoins, et un motif RP fort (vengeance, mission, ordre supérieur). Le staff peut annuler un RPK jugé <b>abusif ou farmé</b>.</p>",
      },
      {
        title: "Conséquences",
        body: "<p>Suite à un RPK, le joueur perd son personnage. Il peut recréer un personnage après <b>72h</b>, sans lien direct avec l’ancien (pas de famille immédiate, pas de héritage automatique).</p>",
      },
      {
        title: "Refus de RPK",
        body: "<p>Un joueur peut <b>refuser un RPK</b> uniquement si les conditions ne sont pas réunies (déséquilibre, méta, contexte technique). Il doit alors ouvrir un ticket staff dans les 24h.</p>",
      },
    ],
  },
  {
    id: "diplo",
    name: "Diplomatie",
    intro: "Traités et ambassadeurs\u00a0: ce qui lie les villages entre eux.",
    sections: [
      {
        title: "Traités & Alliances",
        body: "<p>Un <b>traité officiel</b> entre villages doit être signé en cérémonie RP, archivé sur le canal #archives-diplo, et respecté sous peine de scandale narratif. Toute trahison écrite est exploitable politiquement.</p>",
      },
      {
        title: "Ambassadeurs",
        body: "<p>Chaque village peut nommer <b>1 ambassadeur</b> par village allié. L’ambassadeur a accès au territoire allié sans escorte, mais reste responsable de ses actes.</p>",
      },
    ],
  },
  {
    id: "clans",
    name: "Clans",
    intro: "Qui dirige un clan, et à qui il transmet ses techniques.",
    sections: [
      {
        title: "Hiérarchie de clan",
        body: "<p>Tout clan possède un <b>chef</b>, un <b>conseil</b> de 3\u00a0anciens, et des membres actifs. La succession se fait par tournoi RP, désignation du chef, ou vote du conseil en cas de disparition.</p>",
      },
      {
        title: "Techniques de clan",
        body: "<p>Les <b>techniques héréditaires</b> ne se transmettent qu’aux membres confirmés. Un membre exilé perd l’accès à la transmission, mais conserve les jutsus déjà appris (sauf sceau de répudiation apposé par le chef).</p>",
      },
    ],
  },
];

export const LORE_CATEGORIES: readonly LoreCategory[] = [
  {
    id: "monde",
    name: "Monde Shinobi",
    intro: "<b>Plusieurs décennies</b> se sont écoulées depuis la Quatrième Grande Guerre. Les villages cachés ont reconstruit leurs murs, leurs écoles et leurs hiérarchies, mais l’équilibre reste fragile. Une nouvelle génération grandit dans l’ombre des anciens héros, ignorante des véritables coûts de la paix.",
    sections: [
      {
        title: "L’ère du silence",
        era: "Ère actuelle, An 64 du Calendrier Shinobi",
        body: "<blockquote>Le monde shinobi se reconstruit, mais les blessures du passé saignent encore.</blockquote><p>Les <b>cinq grandes nations</b> coexistent dans une paix armée. Les traités signés au lendemain de la Grande Guerre tiennent, sur le papier. En coulisses, les services de renseignement n’ont jamais été aussi actifs, et les cellules clandestines recrutent parmi les jeunes générations désabusées.</p><p>L’Académie de Konoha forme à nouveau des cohortes complètes, et les <b>premiers Genin nés après la guerre</b> ont aujourd’hui l’âge des décisions.</p>",
      },
      {
        title: "Les cinq grandes nations",
        body: "<h4>Pays du Feu, Konohagakure</h4><p>Le village de la Feuille, autrefois fer de lance de l’alliance shinobi, traverse une période de <b>renouveau politique</b>. Le Hokage actuel cherche à moderniser les structures du village tout en préservant la Volonté du Feu.</p><h4>Pays du Vent, Sunagakure</h4><p>Suna souffre toujours d’une <b>économie fragile</b> liée au climat aride. Le Kazekage pousse une politique d’ouverture commerciale vers les autres nations, au prix de tensions internes avec les vieilles familles.</p><h4>Pays de l’Eau, Kirigakure</h4><p>Après des décennies sous la <b>Brume Sanglante</b>, Kiri a rejoint la communauté internationale. Mais des factions extrémistes persistent dans les îles du sud, refusant la réforme.</p>",
      },
      {
        title: "Les forces clandestines",
        body: "<p>L’<b>Akatsuki Réformée</b>, les Racines redevenues actives, et plusieurs groupuscules indépendants opèrent dans les zones grises entre nations. Le staff lore introduit régulièrement de nouvelles factions jouables.</p>",
      },
    ],
  },
  {
    id: "konoha",
    name: "Konoha",
    intro: "<b>Konohagakure no Sato</b>, le village caché de la feuille. Bâti par Hashirama Senju et Madara Uchiha, devenu symbole de la coexistence shinobi, aujourd’hui à la croisée de son héritage et de sa modernité.",
    sections: [
      {
        title: "Les origines",
        era: "Fondation, An -82",
        body: "<p>Hashirama et Madara, ennemis jurés devenus alliés, posent la première pierre du village au cœur du <b>Pays du Feu</b>. La Volonté du Feu, l’idée que chaque génération protège la suivante, devient la doctrine fondatrice.</p>",
      },
      {
        title: "Le Hokage actuel",
        era: "Ère contemporaine",
        body: "<p>Le <b>Septième Hokage</b> a passé le flambeau il y a peu. Son successeur, plus jeune, fait face à des défis nouveaux\u00a0: réintégration des Uchiha exilés, montée des cellules indépendantes, rivalité commerciale avec Kumo.</p>",
      },
      {
        title: "Quartiers & lieux emblématiques",
        body: "<p>Le <b>quartier Uchiha</b> a été partiellement reconstruit. L’Académie a doublé en taille. La <b>Tour du Hokage</b> domine toujours le mont des visages, où trône désormais un septième portrait.</p>",
      },
    ],
  },
  {
    id: "suna",
    name: "Suna",
    intro: "<b>Sunagakure</b>, village du sable, joyau aride du Pays du Vent. Une nation de survivants aux ressources limitées et aux marionnettistes redoutables.",
    sections: [
      {
        title: "Après le Kazekage Gaara",
        era: "Histoire récente",
        body: "<p>L’ère de Gaara a transformé Suna en <b>nation respectée</b>. Son successeur poursuit l’œuvre, mais doit gérer la raréfaction des ressources et les tensions avec les tribus du désert profond.</p>",
      },
      {
        title: "L’art des marionnettes",
        body: "<p>L’<b>école de marionnettes</b> est unique à Suna. Cinq grands maîtres actifs, dont deux acceptent des élèves étrangers sous parrainage diplomatique.</p>",
      },
    ],
  },
  {
    id: "uchiha",
    name: "Uchiha",
    intro: "<b>Le clan du brasier intérieur.</b> Descendants d’Indra, porteurs du Sharingan, marqués par une histoire de gloire et de tragédie. Leur retour à Konoha reste un sujet de tension politique majeur.",
    sections: [
      {
        title: "Le sang d’Indra",
        era: "Mythe fondateur",
        body: "<p>Les Uchiha descendent du <b>fils aîné de l’Ermite</b>, héritier de l’œil et du chakra du combat. Cette lignée explique la puissance oculaire du clan, mais aussi sa <b>malédiction de la haine</b>.</p>",
      },
      {
        title: "Le Sharingan",
        body: "<p>Le Sharingan s’éveille dans la douleur émotionnelle. Trois tomoes maximum à la naissance, le <b>Mangekyō</b> requiert la perte d’un proche, et l’Eternel Mangekyō nécessite la fusion oculaire entre frères/sœurs de sang.</p><p><b>Restrictions Reborn\u00a0:</b> 2\u00a0porteurs du Mangekyō max simultanés. Aucun Eternel Mangekyō sans validation staff lore.</p>",
      },
      {
        title: "Statut actuel à Konoha",
        body: "<p>Après l’amnistie post-guerre, les Uchiha sont <b>réintégrés progressivement</b>. Le quartier est reconstruit, mais la méfiance institutionnelle persiste. Aucun Uchiha n’a encore accédé au poste de Hokage depuis Sasuke.</p>",
      },
    ],
  },
  {
    id: "senju",
    name: "Senju",
    intro: "<b>Le clan de la forêt vivante.</b> Maîtres du Mokuton, descendants d’Asura, fondateurs historiques de Konoha aux côtés des Uchiha.",
    sections: [
      {
        title: "Le sang d’Asura",
        era: "Mythe fondateur",
        body: "<p>Les Senju descendent du <b>fils cadet de l’Ermite</b>, héritier du corps et du chakra de la vie. Leur affinité avec les cinq éléments fait d’eux les seuls capables de produire le Mokuton.</p>",
      },
      {
        title: "Le Mokuton aujourd’hui",
        body: "<p>Plus aucun Senju de naissance ne possède le Mokuton à l’état naturel. Les <b>porteurs actuels</b> sont des sujets d’expérimentations issues des cellules d’Hashirama, dont la stabilité reste fragile.</p>",
      },
    ],
  },
  {
    id: "nara",
    name: "Nara",
    intro: "<b>Le clan des stratèges.</b> Maîtres du Kage Mane, gardiens d’une forêt sacrée et d’un savoir médical millénaire.",
    sections: [
      {
        title: "Manipulation des ombres",
        body: "<p>Le <b>Kage Mane no Jutsu</b> et ses dérivés (Kage Nui, Kage Kubishibari) constituent le cœur du clan. L’apprentissage débute à 9\u00a0ans, l’éveil complet vers 18.</p>",
      },
      {
        title: "Forêt et cerfs",
        body: "<p>La <b>forêt Nara</b> est sanctuarisée. Les cerfs sacrés fournissent les bois utilisés en pharmacopée. Toute chasse non autorisée est punie d’exil.</p>",
      },
    ],
  },
  {
    id: "akimichi",
    name: "Akimichi",
    intro: "<b>Le clan de la table et du tonnerre.</b> Géants au cœur tendre, redoutés sur le champ de bataille, gardiens d’une cuisine rituelle.",
    sections: [
      {
        title: "Multiplication corporelle",
        body: "<p>Les techniques d’expansion partielle (Baika no Jutsu) puis totale culminent dans le <b>Chō Baika</b>, transformation en titan. Coût en calories massif, d’où l’importance des pilules militaires.</p>",
      },
    ],
  },
  {
    id: "hyuga",
    name: "Hyuga",
    intro: "<b>Le clan du regard pur.</b> Porteurs du Byakugan, héritiers d’une discipline martiale millénaire, le Jūken.",
    sections: [
      {
        title: "Byakugan",
        body: "<p>Le Byakugan offre une <b>vision à 359°</b>, perception du chakra et des points tenketsu. Réforme post-guerre\u00a0: <b>abolition du sceau</b> de la branche secondaire, encore en cours d’application dans les vieilles familles.</p>",
      },
      {
        title: "Jūken, le poing souple",
        body: "<p>L’art martial Hyuga vise à fermer les tenketsu, court-circuitant le réseau de chakra adverse. <b>361\u00a0points</b> au total, les maîtres en visent une quinzaine en combat réel.</p>",
      },
    ],
  },
];

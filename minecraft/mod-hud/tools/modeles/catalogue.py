"""Le catalogue : chaque modèle reçu, son identifiant de jeu, sa source, sa façon d'être porté.

Pour ajouter un modèle ou une couleur : voir docs/design/MODELES_PORTES.md. Identifiants stables (ils sont dans les sacs
des joueurs) : on en ajoute, on n'en renomme pas.

FORMES : forme → source (chemin du .bbmodel sous le dossier reçu) et options :
  corps     True = armure posée sur le corps (groupes rangés sur les os, armures.py)
  dos       source de la pose portée (affichage « _dos » : même forme, autres réglages)
  porte     source de l'affichage « head » quand la version portée a la même forme mais ses propres réglages
  demi_tour True = l'affichage « head » reçu regarde derrière la tête : on le retourne
  groupes   ne garde que ces groupes de la source (le bandeau d'une tenue, par exemple), cadrés de nouveau dans l'interface et en main
  visage    pose « head » écrite ici, le modèle reçu n'en ayant pas : (milieu, hauteur des yeux, largeur, recul), voir pose_visage
  couvre    parties de la seconde couche du skin que l'armure recouvre
  atlas     True = petit objet : modèle Minecraft ordinaire, texture dans l'atlas du jeu
  teinture  l'objet se teint (teinture.py) : tons d'origine à teindre (« teint »), tons gardés (« reste »), versions claires où lire
            l'ombrage de la couleur libre (« relief ») ; la couleur d'une version livrée se lit sur un « ton » (de la « piece » témoin,
            s'il y en a une), son accent sur le ton « accent »
OBJETS : identifiant → nom, description, rareté, forme, source de la texture, forme portée au dos…
  teintes   couleurs proposées : (nom affiché, texture, texture au dos ou None) ; la première est l'origine
"""
A, B, C_, D, E, F, H, P = ("01 - Armes/", "02 - Armures/", "03 - Masques/", "04 - Tenues et bijoux/", "05 - Sceaux/",
                           "06 - Décoration/", "07 - Main et dos/Blockbench/", "09 - Objets médicaux/")
FORMES, OBJETS = {}, {}


def forme(nom, source, **k):
    assert nom not in FORMES, nom
    FORMES[nom] = {"source": source, **k}
    return nom


def objet(id_, famille, nom, desc, rarete, forme_, texture=None, **k):
    """texture : (nom du fichier, source) ; par défaut celle de la forme."""
    assert id_ not in OBJETS, id_
    OBJETS[id_] = {"famille": famille, "nom": nom, "desc": desc, "rarete": rarete, "forme": forme_,
                   "texture": texture or (forme_, FORMES[forme_]["source"]), **k}


# ─────────── Armures ───────────
COULEURS = [
    ("01 - Obsidienne", "obsidienne", "obsidienne"), ("02 - Jade", "jade", "jade"), ("03 - Ivoire", "ivoire", "ivoire"),
    ("04 - Améthyste", "amethyste", "améthyste"), ("05 - Impérial", "imperial", "impériale"),
    ("06 - Cuivre", "cuivre", "cuivre"), ("07 - Solaire", "solaire", "solaire"), ("08 - Bambou", "bambou", "bambou"),
    ("09 - Lagon", "lagon", "lagon"), ("10 - Glacier", "glacier", "glacier"), ("11 - Saphir", "saphir", "saphir"),
    ("12 - Prune", "prune", "prune"), ("13 - Sakura", "sakura", "sakura"), ("14 - Porcelaine", "porcelaine", "porcelaine"),
    ("15 - Éclipse", "eclipse", "éclipse"), ("16 - Cendre", "cendre", "cendre"), ("17 - Acajou", "acajou", "acajou"),
    ("18 - Dune", "dune", "dune"), ("19 - Corail", "corail", "corail"), ("20 - Abricot", "abricot", "abricot"),
    ("21 - Citron", "citron", "citron"), ("22 - Wasabi", "wasabi", "wasabi"), ("23 - Sapin", "sapin", "sapin"),
    ("24 - Menthe", "menthe", "menthe"), ("25 - Pétrole", "petrole", "pétrole"), ("26 - Azur", "azur", "azur"),
    ("27 - Encre", "encre", "encre"), ("28 - Pervenche", "pervenche", "pervenche"),
    ("29 - Orchidée", "orchidee", "orchidée"), ("30 - Glycine", "glycine", "glycine"),
    ("31 - Fuchsia", "fuchsia", "fuchsia"), ("32 - Rubis", "rubis", "rubis"), ("33 - Aurore", "aurore", "aurore"),
    ("34 - Crépuscule", "crepuscule", "crépuscule"),
]
VESTE, MANCHES, JAMBES = ["veste"], ["manche_droite", "manche_gauche"], ["jambe_droite", "jambe_gauche"]
# Tons d'origine des trois armures teintables : plaques d'un côté, attaches, soie, métal et fourrure de l'autre.
CLAIRES = "ivoire porcelaine glacier"
PLAQUES = {
    "madara": dict(piece="plastron", ton="A43643", accent="CBA74E", relief=CLAIRES,
                   teint="471827 5A1828 702135 842537 932C38 A43643 AF3846 BE464D C35256 DD6966",
                   reste="613B2B 966332 CBA74E DDBA65 F2D896"),
    "hashirama": dict(ton="963340", accent="B53B44", relief=CLAIRES,
                      teint="271823 301822 431B2A 4C1C29 631E2F 6D2432 842C3B 963340 9E3740 B44948 BD514B D76A58",
                      reste="341B26 56212F 802637 B53B44 DF5F50 EC8B64"),
    "tobirama": dict(piece="cuirasse", ton="354E7E", accent="C9C8DA", relief=CLAIRES,
                     teint="161F39 151F3E 203257 263961 304572 354E7E 455F90 536F9F 7389AE 8299BD",
                     reste="494861 777591 A09EB7 C9C8DA DEDDE8 64718D 939FB8 C1CCDF E5E9F2 FAFBFC"),
}
for nom_, v1, origine, quoi in (("Hashirama", "cuirasse_erable", "Érable", "Plates laquées et longs pans de hanche."),
                                ("Madara", "madara", "Garance", "Lames laquées, large tablier et hautes épaulières."),
                                ("Tobirama", "tobirama", "Indigo", "Cuirasse à suspentes et col de fourrure.")):
    k = nom_.lower()
    noire = f"{B}{nom_}/V2 - Tunique noire/{k}_v2.bbmodel"
    forme(f"armure_{k}_v2", noire, corps=True, couvre=VESTE + MANCHES, teinture=PLAQUES[k])
    objet(f"armure_{k}", "armures", f"Armure de {nom_}", quoi, "EPIQUE", f"armure_{k}_v2", (f"armure_{k}_noire", noire),
          teintes=[(origine, (f"armure_{k}_noire", noire), None)]
          + [(fr[0].upper() + fr[1:], (f"armure_{k}_{c}", f"{B}{nom_}/V2 - Recolorations/{dossier}/{k}_v2_{c}.bbmodel"), None)
             for dossier, c, fr in COULEURS])
    forme(f"armure_{k}_v1", f"{B}{nom_}/V1/{v1}.bbmodel", corps=True, couvre=VESTE)
    objet(f"armure_{k}_v1", "armures", f"Armure de {nom_}, sans tunique", quoi, "EPIQUE", f"armure_{k}_v1")

for id_, src, nom_, quoi, rar, couvre in (
        ("armure_kakashi_tenue", "Kakashi - Gilet de jonin/V1/kakashi_tenue_v1", "Tenue de Kakashi",
         "Gilet de jônin, masque et bandeau de travers.", "EPIQUE", VESTE + MANCHES + JAMBES),
        ("armure_kakashi_gilet", "Kakashi - Gilet de jonin/V2/kakashi_gilet_v2", "Gilet de Kakashi",
         "Gilet matelassé à porte-rouleaux.", "RARE", VESTE),
        ("armure_konoha_tenue", "Konoha - Gilet de protection/V1/konoha_tenue_v1", "Tenue de Konoha",
         "Gilet de protection, pantalon et bandeau du village.", "RARE", VESTE + MANCHES + JAMBES),
        ("armure_konoha_gilet", "Konoha - Gilet de protection/V2/konoha_gilet_v2", "Gilet de Konoha",
         "Le gilet de protection des ninjas du village.", "PEU_COMMUN", VESTE)):
    forme(id_, f"{B}{src}.bbmodel", corps=True, couvre=couvre)
    objet(id_, "armures", nom_, quoi, rar, id_)

# ─────────── Armes ───────────
W, RJ = H + "01_Armes/", H + "02_Raijin/"


def arme(id_, src, nom_, quoi, rar, dossier=W, forme_id=None, tex=None, **k):
    """Arme : la version « _main » du dossier 07 ; son dos : la version « _dos » (même forme, autre pose)."""
    f_ = forme_id or id_
    if f_ not in FORMES:
        forme(f_, f"{dossier}{src}/{src}_main.bbmodel", dos=f"{dossier}{src}/{src}_dos.bbmodel")
    objet(id_, "armes", nom_, quoi, rar, f_, (id_, tex) if tex else None if f_ == id_ else
          (id_, f"{dossier}{src}/{src}_main.bbmodel"), **k)


arme("katana_classique", "katana_classique", "Katana", "Lame trempée, poignée tressée de soie.", "PEU_COMMUN")
arme("katana_equinoxe", "katana_double_lame", "Katana double Équinoxe", "Deux lames, l'aube et la nuit.", "RARE")
arme("tanto_classique", "tanto_classique", "Tantô", "Lame courte à anneau, liens d'émeraude.", "PEU_COMMUN")
arme("tanto_bande", "tanto_anime", "Tantô à manche bandé", "Lame courte, manche serré de bandages.", "PEU_COMMUN")
arme("kusanagi_orochimaru", "kusanagi_orochimaru", "Kusanagi d'Orochimaru", "Lame à double fil, garde de bronze.", "LEGENDAIRE")
forme("kusanagi_sasuke_fourreau", f"{W}kusanagi_fourreau/kusanagi_fourreau_main.bbmodel", dos=f"{W}kusanagi_fourreau/kusanagi_fourreau_dos.bbmodel")
arme("kusanagi_sasuke", "kusanagi_lame", "Kusanagi de Sasuke", "Lame droite, laque ivoire.", "EPIQUE",
     dos="kusanagi_sasuke_fourreau")
objet("kusanagi_sasuke_fourreau", "armes", "Kusanagi de Sasuke, au fourreau", "Lame rangée dans son fourreau de laque.", "EPIQUE",
      "kusanagi_sasuke_fourreau")
forme("kusanagi_noire_fourreau", f"{W}kusanagi_v2_fourreau/kusanagi_v2_fourreau_main.bbmodel", dos=f"{W}kusanagi_v2_fourreau/kusanagi_v2_fourreau_dos.bbmodel")
arme("kusanagi_noire", "kusanagi_v2_lame", "Kusanagi noire de Sasuke", "Lame droite, poignée noire.", "EPIQUE",
     dos="kusanagi_noire_fourreau")
objet("kusanagi_noire_fourreau", "armes", "Kusanagi noire, au fourreau", "Lame rangée dans son fourreau noir.", "EPIQUE",
      "kusanagi_noire_fourreau")
arme("brise_ecume", "brise_ecume", "Brise-Écume", "Lame pleine et large, liée à la garde.", "EPIQUE")
arme("brise_ecume_v2", "brise_ecume_v2", "Brise-Écume, fil courbe", "Grand plat à fil courbe.", "EPIQUE")
arme("faux_jashin", "jashin", "Faux de Jashin", "Trois croissants rouges au bout d'un câble.", "LEGENDAIRE")
arme("kusarigama", "kusarigama", "Kusarigama", "Faucille, chaîne et lest.", "RARE")
arme("lance_marlin", "lance_marlin", "Lance Marlin", "Rostre d'espadon monté sur une hampe laquée.", "RARE")
arme("bashosen", "bashosen", "Bashôsen", "Éventail de plumes des cinq natures.", "LEGENDAIRE")
arme("benihisago", "benihisago", "Benihisago", "Gourde cramoisie qui enferme les mots.", "LEGENDAIRE")
arme("kohaku_no_johei", "kohaku_no_johei", "Kohaku no Jôhei", "Jarre d'ambre qui scelle qui répond.", "LEGENDAIRE")
arme("kokinjo", "kokinjo", "Kôkinjô", "Corde d'or qui arrache l'âme des mots.", "LEGENDAIRE")
arme("shichiseiken", "shichiseiken", "Shichiseiken", "L'épée aux sept étoiles.", "LEGENDAIRE")
arme("shichiseiken_darui", "shichiseiken_darui", "Shichiseiken de Darui", "L'épée aux sept étoiles, au talisman de Darui.", "LEGENDAIRE", forme_id="shichiseiken", tex=f"{W}shichiseiken_darui/shichiseiken_darui_main.bbmodel")

# Lames d'Asuma : rangées, ce sont les deux lames sur les hanches.
for s, nom_, quoi, rar in (("", "Lames de chakra d'Asuma", "Poings de tranchée en acier conducteur.", "EPIQUE"),
                           ("_futon", "Lames d'Asuma, Fûton", "Les lames enveloppées de vent.", "EPIQUE")):
    forme(f"lames_asuma{s}_hanches", f"{W}Asuma - Hanches/asuma{s}_hanches.bbmodel")
    arme(f"lames_asuma{s}", f"asuma{s}", nom_, quoi, rar, dos=f"lames_asuma{s}_hanches")

# Raijin : trois versions, chacune dormante ou éveillée (même forme, autre animation)
for f_, src, nom_, quoi in (("raijin", "raijin", "Raijin", "La lame du dieu de la foudre."),
                            ("raijin_anneau", "raijin_anime", "Raijin à l'anneau", "Pommeau triangulaire, lame de foudre."),
                            ("raijin_foudre", "raijin_foudre", "Raijin déchaînée", "Lame de foudre aux arcs dessinés.")):
    arme(f_, src, nom_, quoi, "LEGENDAIRE", dossier=RJ)
    arme(f"{f_}_eveil", f"{src}_eveil", f"{nom_}, éveillée", quoi, "LEGENDAIRE", dossier=RJ, forme_id=f_,
         tex=f"{RJ}{src}_eveil/{src}_eveil_main.bbmodel")

# Éventail de Temari : ouvert en main, plié au dos ; la toile se teint, les lunes et l'armature gardent leur couleur
TEMARI = [("01 - Carmin", "carmin", "Carmin"), ("02 - Sakura", "sakura", "Sakura"), ("03 - Brasier", "brasier", "Brasier"),
          ("04 - Ambre", "ambre", "Ambre"), ("05 - Bambou", "bambou", "Bambou"), ("06 - Jade", "jade", "Jade"),
          ("07 - Givre", "givre", "Givre"), ("08 - Abysses", "abysses", "Abysses"), ("09 - Iris", "iris", "Iris"),
          ("10 - Crépuscule", "crepuscule", "Crépuscule"), ("11 - Éclipse", "eclipse", "Éclipse"), ("12 - Tempête", "tempete", "Tempête")]
T0 = f"{W}eventail_temari/"
ARMATURE = "1E1D29 282735 333241 38374A 414050 4B4A5F 545367 62607A 6A6A86 878599 A09EB7"
forme("eventail_temari", f"{T0}eventail_temari_main.bbmodel", dos=f"{T0}eventail_temari_dos.bbmodel",
      teinture=dict(ton="F2E5CB", accent="795191", relief="givre tempete sakura",
                    teint="CAAB91 DBC0A3 E5C4A0 DFC8A9 DDC9B3 ECD5B4 F4E3BF F2E5CB FFF3D4",
                    reste=ARMATURE + " 2A2938 383746 444358 525064 563770 5E357C 795191 8954A4"))
forme("eventail_temari_plie", f"{T0}eventail_temari_dos.bbmodel",
      teinture=dict(relief="givre tempete sakura", teint="907B71 AD927F D6B698 EED4AE FFF1CE", reste=ARMATURE + " 73418A"))
objet("eventail_temari", "armes", "Éventail de Temari", "Grand éventail de fer à trois lunes.", "EPIQUE", "eventail_temari",
      dos="eventail_temari_plie",
      teintes=[("Crème", ("eventail_temari", f"{T0}eventail_temari_main.bbmodel"),
                ("eventail_temari_plie", f"{T0}eventail_temari_dos.bbmodel"))]
      + [(fr, (f"eventail_temari_{c}", f"{T0}Recolors/{d_}/eventail_temari_{c}_main.bbmodel"),
          (f"eventail_temari_{c}_plie", f"{T0}Recolors/{d_}/eventail_temari_{c}_dos.bbmodel")) for d_, c, fr in TEMARI])

# ─────────── Masques ───────────
for animal, fr, quoi in (("sourire", "Sourire", "Masque de porcelaine au sourire figé."), ("rapace", "Rapace", "Masque de porcelaine au bec taillé."),
                         ("ours", "Ours", "Masque de porcelaine aux oreilles rondes."), ("felin", "Félin", "Masque de porcelaine aux moustaches peintes.")):
    n = {"sourire": "01 - Sourire", "rapace": "02 - Rapace", "ours": "03 - Ours", "felin": "04 - Félin"}[animal]
    forme(f"masque_anbu_{animal}", f"{C_}ANBU - Quatuor V2/{n}/anbu_{animal}_v2.bbmodel", demi_tour=True)
    objet(f"masque_anbu_{animal}", "masques", f"Masque ANBU, {fr.lower()}", quoi, "RARE", f"masque_anbu_{animal}")
    forme(f"masque_anbu_{animal}_simple", f"{C_}ANBU - Quatuor/{n}/anbu_{animal}.bbmodel", demi_tour=True)
    objet(f"masque_anbu_{animal}_simple", "masques", f"Masque ANBU simple, {fr.lower()}", quoi, "PEU_COMMUN", f"masque_anbu_{animal}_simple")
# Masques de fête : la forme « _main » (sans présentoir), portée devant le visage par une pose écrite ici.
M7 = H + "03_Masques/"
for id_, src, nom_, quoi, rar, visage in (("masque_kitsune", "kitsune_braise_seul", "Masque Kitsune Braise", "Renard de laque, cordons de soie et glands.", "EPIQUE", (8, 10.1, 10.94, 2.6)),
                                  ("masque_hibou", "hibou_eclipse", "Masque Hibou Éclipse", "Hibou de laque sombre.", "RARE", (8, 9.6, 11, 2.6)),
                                  ("masque_lievre", "lievre_jade", "Masque Lièvre Jade", "Lièvre pâle rehaussé de jade.", "RARE", (8, 9.4, 11, 2.6)),
                                  ("masque_renard", "renard_braise", "Masque Renard Braise", "Renard peint, liens rouges.", "RARE", (8, 9.4, 11, 2.6))):
    forme(id_, f"{M7}{src}/{src}_main.bbmodel", dos=f"{M7}{src}/{src}_dos.bbmodel", visage=visage, atlas=id_ != "masque_kitsune")
    objet(id_, "masques", nom_, quoi, rar, id_)

# ─────────── Tenues et bijoux ───────────
# Un collier se porte devant : sa pose « head » est celle de la version « _main » (la « _dos » pend dans le dos). Il passe par le
# mod, qui sait poser un objet sur le buste ; un modèle ordinaire y prendrait sa pose de cadre, pendentif à l'envers.
T7 = H + "05_Tenues/"
forme("cape_des_cimes", f"{T7}cape_des_cimes/cape_des_cimes_main.bbmodel", porte=f"{D}Cape des cimes/ninshu_cape_des_cimes.bbmodel")
forme("cape_des_cimes_portee", f"{T7}cape_des_cimes/cape_des_cimes_dos.bbmodel")
objet("cape_des_cimes", "tenues", "Cape des cimes", "Cape de voyage à capuche, passementerie dorée.", "RARE", "cape_des_cimes",
      dos="cape_des_cimes_portee", dos_texture=("cape_des_cimes_portee", f"{T7}cape_des_cimes/cape_des_cimes_dos.bbmodel"))
forme("collier_de_rosee", f"{T7}collier_de_rosee/collier_de_rosee_main.bbmodel", dos=f"{T7}collier_de_rosee/collier_de_rosee_main.bbmodel")
objet("collier_de_rosee", "tenues", "Collier de rosée de Tsunade", "Jade des sources et perles d'argent.", "LEGENDAIRE", "collier_de_rosee")
forme("collier_de_rosee_cristal", f"{T7}collier_rosee_v2/collier_rosee_v2_main.bbmodel", dos=f"{T7}collier_rosee_v2/collier_rosee_v2_main.bbmodel")
objet("collier_de_rosee_cristal", "tenues", "Collier de rosée, cristal", "Cordon sombre et cristal de rosée.", "EPIQUE", "collier_de_rosee_cristal")

# ─────────── Sceaux ───────────
S7 = H + "04_Sceaux/"
forme("sceau_explosif", f"{S7}sceau_bakuhatsu/sceau_bakuhatsu_main.bbmodel", dos=f"{S7}sceau_bakuhatsu/sceau_bakuhatsu_dos.bbmodel", atlas=True)
objet("sceau_explosif", "sceaux", "Sceau explosif", "Feuillet d'encre et de poudre. Objet de décor : il n'explose pas.", "PEU_COMMUN", "sceau_explosif")
forme("sceau_quatre_fleches", f"{S7}sceau_quatre_fleches/sceau_quatre_fleches_main.bbmodel", dos=f"{S7}sceau_quatre_fleches/sceau_quatre_fleches_dos.bbmodel", atlas=True)
objet("sceau_quatre_fleches", "sceaux", "Sceau aux quatre flèches", "Bande de scellement tracée au pinceau.", "RARE", "sceau_quatre_fleches")
forme("cercle_jashin", f"{E}Cercle de Jashin/cercle_jashin.bbmodel", atlas=True)
objet("cercle_jashin", "sceaux", "Cercle de Jashin", "Le tracé du rituel, à poser au sol.", "EPIQUE", "cercle_jashin", meuble="sol_plat")
forme("marque_hyuga", f"{E}Marque Hyûga/marque_hyuga.bbmodel", demi_tour=True, atlas=True)
objet("marque_hyuga", "sceaux", "Marque des Hyûga", "Le sceau de la branche secondaire, sur le front.", "RARE", "marque_hyuga")

# ─────────── Décoration ───────────
D7 = H + "06_Decoration/"
for id_, src, nom_, quoi in (("bambou_en_pot", "bambou_en_pot", "Bambou en pot", "Une touffe de bambou dans sa terre cuite."),
                             ("lanterne_du_bourg", "lanterne_du_bourg", "Lanterne du bourg", "Lanterne de bois et de papier."),
                             ("service_a_the", "service_de_the", "Service à thé", "Théière, tasses et plateau.")):
    forme(id_, f"{D7}{src}/{src}_main.bbmodel", atlas=True)
    objet(id_, "decoration", nom_, quoi, "COMMUN", id_, meuble="sol", lumiere=12 if id_ == "lanterne_du_bourg" else 0)
for id_, src, nom_ in (("presentoir_kitsune", "Kitsune Braise/kitsune_braise", "Masque Kitsune sur présentoir"),
                       ("presentoir_hibou", "Hibou Éclipse/hibou_eclipse", "Masque Hibou sur présentoir"),
                       ("presentoir_lievre", "Lièvre Jade/lievre_jade", "Masque Lièvre sur présentoir"),
                       ("presentoir_renard", "Renard Braise/renard_braise", "Masque Renard sur présentoir")):
    forme(id_, f"{C_}{src}.bbmodel", atlas=id_ != "presentoir_kitsune")
    objet(id_, "decoration", nom_, "Masque de fête posé sur son socle de bois.", "PEU_COMMUN", id_, meuble="sol", face_nord=True)

# ─────────── Soins ───────────
forme("pilules_trois_couleurs", f"{P}Pilules de trois couleurs/pilules_trois_couleurs.bbmodel", atlas=True)
objet("pilules_trois_couleurs", "soins", "Pilules de trois couleurs", "Piment, curry, épinards. Le secret des Akimichi.", "RARE",
      "pilules_trois_couleurs")

# ─────────── Objets qui existaient déjà sans modèle (leur entrée Nexo est dans reborn_cosmetiques.yml) ───────────
objet("masque_anbu", "existants", "Masque ANBU", "", "RARE", "masque_anbu_sourire", ("masque_anbu_sourire", FORMES["masque_anbu_sourire"]["source"]))
forme("bandeau_konoha", FORMES["armure_konoha_tenue"]["source"], groupes=("11   Tête  ·  Bandeau frontal",), atlas=True)
objet("bandeau_konoha", "existants", "Bandeau de Konoha", "", "COMMUN", "bandeau_konoha")

// Lit et commande l'interface du launcher sur Mac par System Events, comme un joueur : les machines de GitHub
// donnent déjà ce droit à osascript.
//
// Usage : osascript -l JavaScript fenetre.js <geste> [pid] [bouton]
//   textes <pid>                  tout ce que l'application affiche, une ligne par texte ou bouton
//   souris <pid> <bouton>         vrai clic de souris au milieu du bouton
//   accessibilite <pid> <bouton>  repli : appui par les outils d'accessibilité
//   clavier <pid>                 repli : Maj+Tab deux fois (« Installer » est l'avant-dernier bouton), puis Espace
//   quitter <pid>                 Cmd+Q
//   dialogues                     les fenêtres que macOS montre par-dessus, avec leurs textes
//   fermer                        referme ces fenêtres, jamais par « Placer dans la corbeille »
ObjC.import("Cocoa");
ObjC.import("CoreGraphics");
const evenements = Application("System Events");

// Toujours à l'écran : rien à signaler.
const ORDINAIRES = [
  "Window Server", "WindowManager", "Dock", "Finder", "SystemUIServer", "Control Center", "Centre de contrôle",
  "Spotlight", "TextInputMenuAgent", "TextInputSwitcher", "Wallpaper", "RebornLauncher", "launcher",
];
const SANS_RISQUE = /^(ok|terminé|done|annuler|cancel|refuser|ne pas autoriser|don.t allow|plus tard|later)$/i;

const processus = (pid) => evenements.processes.whose({ unixId: Number(pid) })[0];

function lire(element, propriete) {
  try {
    const valeur = element[propriete]();
    return valeur === null || valeur === undefined ? "" : String(valeur).trim();
  } catch (e) {
    return "";
  }
}

const nom = (bouton) => lire(bouton, "name") || lire(bouton, "description") || lire(bouton, "value");

// Repli quand « entire contents » ne rend rien : la page web n'est décrite qu'à partir de la deuxième demande.
function parcourir(element, liste, profondeur) {
  let enfants = [];
  try {
    enfants = element.uiElements();
  } catch (e) {
    return liste;
  }
  for (const enfant of enfants) {
    liste.push(enfant);
    if (profondeur < 30) parcourir(enfant, liste, profondeur + 1);
  }
  return liste;
}

function elements(pid) {
  let fenetres = [];
  try {
    fenetres = processus(pid).windows();
  } catch (e) {
    return [];
  }
  return fenetres.reduce((tous, fenetre) => {
    let contenu = [];
    try {
      contenu = fenetre.entireContents();
    } catch (e) {
      // lu autrement ci-dessous
    }
    return tous.concat(contenu.length > 0 ? contenu : parcourir(fenetre, [], 0));
  }, []);
}

const boutons = (pid) => elements(pid).filter((e) => lire(e, "role") === "AXButton");

function textes(pid) {
  return elements(pid)
    .map((e) => {
      const role = lire(e, "role");
      if (role === "AXStaticText") return lire(e, "value") || lire(e, "name");
      return role === "AXButton" ? `[${nom(e)}]` : "";
    })
    .filter((ligne) => ligne !== "" && ligne !== "[]");
}

function trouver(pid, libelle) {
  const bouton = boutons(pid).find((e) => nom(e).normalize() === libelle.normalize());
  if (!bouton) throw new Error(`bouton « ${libelle} » introuvable`);
  return bouton;
}

function devant(pid) {
  processus(pid).frontmost = true;
  delay(0.4);
}

function souris(bouton) {
  const [x, y] = bouton.position();
  const [largeur, hauteur] = bouton.size();
  const point = { x: x + largeur / 2, y: y + hauteur / 2 };
  // 5 : déplacer, 1 : appuyer, 2 : relâcher (CGEventType).
  for (const type of [5, 1, 2]) {
    $.CGEventPost(0, $.CGEventCreateMouseEvent($(), type, point, 0));
    delay(0.2);
  }
  return `clic en ${Math.round(point.x)},${Math.round(point.y)}`;
}

// Les programmes qui ont une fenêtre visible, d'après le système : marche même si l'un refuse d'être lu.
function dialogues() {
  let fenetres;
  try {
    fenetres = ObjC.deepUnwrap(ObjC.castRefToObject($.CGWindowListCopyWindowInfo(1, 0)));
  } catch (e) {
    return dialoguesConnus();
  }
  const vus = new Map();
  for (const f of fenetres) {
    const { Width: largeur, Height: hauteur } = f.kCGWindowBounds;
    if (ORDINAIRES.includes(f.kCGWindowOwnerName) || largeur < 150 || hauteur < 60) continue;
    vus.set(f.kCGWindowOwnerPID, f.kCGWindowOwnerName);
  }
  return Array.from(vus, ([pid, programme]) => ({ pid, programme }));
}

// Repli : les programmes de macOS qui posent des questions, un par un.
function dialoguesConnus() {
  return ["CoreServicesUIAgent", "SecurityAgent", "UserNotificationCenter", "NotificationCenter", "coreautha"]
    .map((programme) => evenements.processes.whose({ name: programme }))
    .filter((trouves) => trouves.length > 0 && trouves[0].windows.length > 0)
    .map((trouves) => ({ pid: trouves[0].unixId(), programme: trouves[0].name() }));
}

function fermer() {
  return dialogues().map(({ pid, programme }) => {
    const bouton = boutons(pid).find((e) => SANS_RISQUE.test(nom(e)));
    if (!bouton) return `${programme} : aucun bouton sans risque`;
    const libelle = nom(bouton);
    bouton.actions.byName("AXPress").perform();
    return `${programme} : ${libelle}`;
  });
}

function run([geste, pid, libelle]) {
  switch (geste) {
    case "textes":
      return textes(pid).join("\n");
    case "souris":
      devant(pid);
      return souris(trouver(pid, libelle));
    case "accessibilite":
      trouver(pid, libelle).actions.byName("AXPress").perform();
      return "appui par l'accessibilité";
    case "clavier":
      devant(pid);
      // Option : Safari et les pages du launcher ne s'arrêtent sur les boutons qu'avec elle.
      for (let i = 0; i < 2; i++) evenements.keyCode(48, { using: ["shift down", "option down"] });
      evenements.keyCode(49);
      return "Maj+Tab, Maj+Tab, Espace";
    case "quitter":
      devant(pid);
      evenements.keystroke("q", { using: "command down" });
      return "Cmd+Q";
    case "dialogues":
      return dialogues()
        .map((d) => [d.programme, ...textes(d.pid)].join(" | "))
        .join("\n");
    case "fermer":
      return fermer().join("\n");
    default:
      throw new Error(`geste inconnu : ${geste}`);
  }
}

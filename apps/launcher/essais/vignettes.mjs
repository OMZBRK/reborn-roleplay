// node essais/vignettes.mjs : la file des vignettes de « Mes captures », face à un faux launcher.
import assert from "node:assert/strict";
import { fileURLToPath } from "node:url";
import { createServer } from "vite";

const dort = (ms) => new Promise((r) => setTimeout(r, ms));
const demandees = [];
let enCours = 0;
let pire = 0;
let dossier = [];
globalThis.window = globalThis;
window.devicePixelRatio = 2;
window.__TAURI_INTERNALS__ = {
  convertFileSrc: (p) => `asset:${p}`,
  invoke: async (cmd, a) => {
    assert.equal(a.nette, window.devicePixelRatio > 1.75);
    if (cmd === "screenshots_list") return dossier;
    assert.equal(cmd, "screenshots_thumbnail");
    demandees.push(a.fileName);
    pire = Math.max(pire, ++enCours);
    await dort(10);
    enCours--;
    if (a.fileName === "abimee.png") throw { kind: "io", message: "Image illisible." };
    return a.fileName.endsWith(".jpg") ? null : `cache/${a.fileName}`;
  },
};
const vite = await createServer({
  root: fileURLToPath(new URL("..", import.meta.url)),
  configFile: false,
  logLevel: "error",
  server: { middlewareMode: true, watch: null },
  optimizeDeps: { noDiscovery: true },
  appType: "custom",
});
console.warn = () => {}; // la capture abîmée s'annonce dans la console
const { listScreenshots, toRecord, demanderVignette, renoncerVignette } = await vite.ssrLoadModule("/src/lib/screenshots.ts");
const fichier = (fileName, plus) => ({ fileName, path: `captures/${fileName}`, modifiedMs: 1, sizeBytes: 1, width: 1920, height: 1080, favorite: false, ...plus });
const lister = async (...fichiers) => ((dossier = fichiers), (await listScreenshots()).map(toRecord));

try {
  const recues = {};
  const demander = (s, nom = s.id) => demanderVignette(s, (src) => (recues[nom] = src));

  // Une à la fois, dans l'ordre ; l'originale quand il n'y a pas de vignette.
  let [a, b, photo, abimee, faite] = await lister(fichier("a.png"), fichier("b.png"), fichier("photo.jpg"), fichier("abimee.png"), fichier("faite.png", { thumbnail: "cache/deja.png" }));
  for (const s of [a, b, photo, abimee, faite]) demander(s);
  assert.deepEqual(recues, { "faite.png": "asset:cache/deja.png" }, "déjà faite : donnée tout de suite, sans demande");
  await dort(120);
  assert.deepEqual(demandees, ["a.png", "b.png", "photo.jpg", "abimee.png"]);
  assert.equal(pire, 1);
  assert.deepEqual(recues, {
    "faite.png": "asset:cache/deja.png",
    "a.png": "asset:cache/a.png",
    "b.png": "asset:cache/b.png",
    "photo.jpg": "asset:captures/photo.jpg",
    "abimee.png": "asset:captures/abimee.png",
  });

  // Connue : plus rien n'est redemandé, même après un échec.
  demandees.length = 0;
  for (const s of [a, photo, abimee]) demander(s);
  await dort(30);
  assert.deepEqual(demandees, []);

  // Défilement rapide : une carte partie ne passe pas devant celles qu'on voit.
  const cartes = await lister(...Array.from({ length: 40 }, (_, i) => fichier(`d${i}.png`)));
  const annuler = cartes.slice(0, 30).map((s) => demander(s));
  await dort(5);
  for (const f of annuler) f();
  for (const s of cartes.slice(30)) demander(s);
  await dort(250);
  assert.deepEqual(demandees, ["d0.png", ...cartes.slice(30).map((s) => s.id)]);
  assert.equal(recues["d0.png"], undefined, "annulée en route : la carte n'est plus prévenue");
  assert.equal(recues["d39.png"], "asset:cache/d39.png");

  // Deux cartes pour la même capture (grille et visionneuse) : une fabrication.
  demandees.length = 0;
  [a] = await lister(fichier("a.png", { modifiedMs: 2 }));
  demander(a, "grille");
  demander(a, "bande");
  await dort(50);
  assert.deepEqual([demandees, recues.grille, recues.bande], [["a.png"], "asset:cache/a.png", "asset:cache/a.png"]);

  // Vignette effacée entre-temps : l'originale, jusqu'à la prochaine lecture du dossier.
  assert.equal(renoncerVignette(a), a.src);
  demander(a, "apres");
  assert.equal(recues.apres, a.src);
  [a] = await lister(fichier("a.png", { modifiedMs: 2 }));
  demander(a, "relue");
  await dort(30);
  assert.equal(recues.relue, "asset:cache/a.png");
  console.log("vignettes : tout est bon");
} finally {
  await vite.close();
}
process.exit(0);

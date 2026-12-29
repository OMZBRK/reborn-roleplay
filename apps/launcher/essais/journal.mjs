// node essais/journal.mjs : le journal du jeu, ouvert et fermé au milieu d'une
// rafale, face à un faux launcher aux réponses lentes et dans le désordre.
// Aucune ligne ne doit manquer, ni venir deux fois.
import assert from "node:assert/strict";
import { fileURLToPath } from "node:url";
import { createServer } from "vite";

const dort = (ms) => new Promise((r) => setTimeout(r, ms));
let graine = 1;
const hasard = () => (graine = (graine * 48271) % 2147483647) / 2147483647;

// ── Le faux launcher : tampon de 5000 lignes, paquets, écouteurs ──
const TAMPON = 5000;
let rust = [];
let numero = 0;
let retardMax = 0;
const rappels = new Map();
const ecouteurs = new Map(); // évènement → Map(id, rappel)
const compte = { paquets: 0, lectures: 0 };

/** Comme flush() dans launcher/logs.rs : émettre, puis ranger. */
function emettre(lignes) {
  // Évènements : chacun son trajet, mais dans l'ordre entre eux.
  if (ecouteurs.get("game:log-batch")?.size) file = file.then(() => dort(hasard() * retardMax)).then(() => livrer("game:log-batch", { lines: lignes }));
  rust = rust.concat(lignes).slice(-TAMPON);
}
let file = Promise.resolve();
function livrer(event, payload) {
  for (const [id, rappel] of ecouteurs.get(event) ?? []) {
    if (event === "game:log-batch") compte.paquets++;
    rappels.get(rappel)?.({ event, id, payload });
  }
}
globalThis.window = globalThis;
window.__TAURI_INTERNALS__ = {
  transformCallback: (fn) => (rappels.set(++numero, fn), numero),
  invoke: async (cmd, a) => {
    await dort(hasard() * retardMax);
    if (cmd === "plugin:event|listen") {
      const id = ++numero;
      ecouteurs.set(a.event, (ecouteurs.get(a.event) ?? new Map()).set(id, a.handler));
      return id;
    }
    if (cmd === "plugin:event|unlisten") return void ecouteurs.get(a.event)?.delete(a.eventId);
    assert.equal(cmd, "launcher_logs_snapshot");
    compte.lectures++;
    const lu = structuredClone(rust);
    await dort(hasard() * retardMax);
    return lu;
  },
};
window.__TAURI_EVENT_PLUGIN_INTERNALS__ = { unregisterListener: (event, id) => ecouteurs.get(event)?.delete(id) };

const vite = await createServer({
  root: fileURLToPath(new URL("..", import.meta.url)),
  configFile: false,
  logLevel: "error",
  server: { middlewareMode: true, watch: null },
  optimizeDeps: { noDiscovery: true },
  appType: "custom",
});
const { useLogsStore, ouvrirVue, initLogsFeed } = await vite.ssrLoadModule("/src/stores/logs-store.ts");
const affichees = () => useLogsStore.getState().lines.map((l) => l.text);

/** Une rafale : des paquets toutes les quelques ms, heures en léger désordre et
 *  lignes répétées, comme les deux sorties d'un jeu qui démarre. */
let n = 0;
async function rafale(paquets, taille, pas) {
  for (let i = 0; i < paquets; i++) {
    const t = Math.floor(performance.now());
    emettre(Array.from({ length: 1 + Math.floor(hasard() * taille) }, () => {
      const repetee = hasard() < 0.2;
      return { t: t - Math.floor(hasard() * 3), stream: hasard() < 0.5 ? "out" : "err", level: "info", text: repetee ? "\tat java.base/…" : `ligne ${++n}` };
    }));
    await dort(pas);
  }
}
const verifier = (ou) => assert.deepEqual(affichees(), rust.map((l) => l.text), ou);

try {
  // 1. Personne ne regarde : aucun paquet n'est envoyé à la page, rien n'est gardé.
  const arreter = initLogsFeed();
  await rafale(20, 30, 1);
  assert.deepEqual([compte.paquets, compte.lectures, affichees().length], [0, 0, 0]);

  // 2. Ouvrir à un instant quelconque d'une rafale, 60 fois, réponses de 0 à 40 ms.
  for (let essai = 0; essai < 60; essai++) {
    retardMax = [0, 4, 15, 40][essai % 4];
    rust = [];
    const jeu = rafale(30, essai % 5 === 0 ? 700 : 40, 1);
    await dort(hasard() * 40);
    const fermer = ouvrirVue();
    assert.equal(useLogsStore.getState().pret, false);
    // La fenêtre du journal relit aussi le tampon en s'ouvrant, parfois au milieu.
    if (essai % 2) void useLogsStore.getState().hydrate();
    if (essai % 3 === 0) setTimeout(() => useLogsStore.getState().hydrate(), 20);
    await jeu;
    await dort(3 * retardMax + 30);
    await file;
    verifier(`essai ${essai}`);
    assert.equal(useLogsStore.getState().pret, true);
    fermer();
    await dort(retardMax + 10);
    assert.equal(affichees().length, 0, "fermé : la page rend sa copie");
    assert.equal(ecouteurs.get("game:log-batch").size, 0, "fermé : plus d'écoute");
  }

  // 3. D'une vue à l'autre (Paramètres, puis la fenêtre) : même écoute, rien de perdu.
  retardMax = 5;
  rust = [];
  const jeu = rafale(40, 20, 2);
  const fermerA = ouvrirVue();
  await dort(30);
  const lectures = compte.lectures;
  fermerA();
  const fermerB = ouvrirVue();
  assert.equal(compte.lectures, lectures);
  await jeu;
  await dort(50);
  verifier("d'une vue à l'autre");

  // 4. Nouvelle partie, vue ouverte : les lignes de l'ancienne partent.
  rust = [];
  livrer("game:started", {});
  await rafale(10, 20, 2);
  await dort(50);
  verifier("nouvelle partie");
  fermerB();
  arreter();
  console.log(`journal : tout est bon (${n} lignes, ${compte.paquets} paquets reçus, ${compte.lectures} lectures)`);
} finally {
  await vite.close();
}
process.exit(0);

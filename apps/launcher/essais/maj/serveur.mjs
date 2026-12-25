// Faux serveur de mises à jour, pour l'essai sur les machines de GitHub. Écoute 127.0.0.1 seulement et répond
// comme la vraie API (apps/api/src/releases/releases.service.ts) : 204, ou version, adresse et signature.
//
// Usage : node serveur.mjs <port> <dossier des fichiers> <fichier du mode> <journal>
// Le mode est relu à chaque demande :
//   bonne     la mise à jour telle que fabriquée ;
//   abimee    un octet changé en route, signature d'origine : la signature ne correspond plus ;
//   tronquee  archive coupée mais bien signée : l'échec arrive pendant l'installation (Mac).
import fs from "node:fs";
import http from "node:http";
import path from "node:path";

const [port, dossier, fichierMode, journal] = process.argv.slice(2);
const lire = (nom) => fs.readFileSync(path.join(dossier, nom));
const { neuve } = JSON.parse(lire("versions.json"));
const noter = (ligne) => fs.appendFileSync(journal, `${new Date().toISOString().slice(11, 19)} ${ligne}\n`);
const MORCEAUX = 12;
const PAUSE_MS = 250; // trois secondes en tout : le temps de voir la barre de téléchargement

function envoyer(res, octets) {
  res.writeHead(200, { "content-type": "application/octet-stream", "content-length": octets.length });
  const taille = Math.ceil(octets.length / MORCEAUX);
  const suite = (debut) => {
    if (debut >= octets.length) return res.end();
    res.write(octets.subarray(debut, debut + taille));
    setTimeout(suite, PAUSE_MS, debut + taille);
  };
  suite(0);
}

const serveur = http.createServer((req, res) => {
  const url = new URL(req.url, `http://127.0.0.1:${port}`);
  const json = (code, corps) => {
    res.writeHead(code, { "content-type": "application/json" });
    res.end(JSON.stringify(corps));
  };

  if (url.pathname === "/v1/launcher/update") {
    const q = url.searchParams;
    noter(`verification version=${q.get("current")} cible=${q.get("target")}-${q.get("arch")}`);
    if (q.get("current") === neuve) return res.writeHead(204).end();
    const mode = fs.readFileSync(fichierMode, "utf8").trim();
    return json(200, {
      version: neuve,
      pub_date: new Date().toISOString(),
      url: `http://127.0.0.1:${port}/fichiers/${mode}`,
      signature: lire(mode === "tronquee" ? "tronquee.sig" : "bonne.sig").toString().trim(),
      notes: "Essai de mise à jour.",
    });
  }

  const fichier = /^\/fichiers\/(bonne|abimee|tronquee)$/.exec(url.pathname)?.[1];
  if (fichier) {
    const octets = lire(fichier === "tronquee" ? "tronquee" : "bonne");
    if (fichier === "abimee") octets[octets.length >> 1] ^= 0xff;
    noter(`telechargement ${fichier} ${octets.length} octets`);
    return envoyer(res, octets);
  }

  if (url.pathname === "/v1/health") return json(200, { status: "ok" });
  // Le reste de l'API n'existe pas ici : le launcher y voit une session expirée.
  noter(`autre ${req.method} ${url.pathname}`);
  return json(401, { statusCode: 401, message: "Serveur d'essai" });
});
serveur.listen(Number(port), "127.0.0.1", () => noter("serveur pret"));

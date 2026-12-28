// Chercher un mot dans un texte HTML (Règlement) et l'entourer de <mark>, sans tenir
// compte des accents, des majuscules ni de la forme des apostrophes.

/** Une recherche plus courte trouverait presque tout : elle ne compte pas. */
export const MIN_RECHERCHE = 2;

const BLOCS = "p, li, h1, h2, h3, h4, h5, h6, blockquote, td, th, pre, figcaption";

/** Le texte ramené à ses lettres simples, avec pour chacune sa place dans l'original. */
function simplifier(texte: string): { net: string; places: number[] } {
  let net = "";
  const places: number[] = [];
  for (let i = 0; i < texte.length; i++) {
    const c = texte[i]
      .normalize("NFD")
      .replace(/[\u0300-\u036f]/g, "")
      .replace(/[\u2018\u2019]/g, "'")
      .replace(/[\u00a0\u202f]/g, " ")
      .toLowerCase()
      .replace("œ", "oe");
    net += c;
    for (let k = 0; k < c.length; k++) places.push(i);
  }
  return { net, places };
}

/** Le mot cherché, prêt à comparer ; vide s'il est trop court. */
export function motCherche(saisie: string): string {
  const { net } = simplifier(saisie.trim().replace(/\s+/g, " "));
  return net.length >= MIN_RECHERCHE ? net : "";
}

/** Débuts et fins de chaque passage trouvé, dans le texte d'origine. */
function passages(texte: string, mot: string): [number, number][] {
  const { net, places } = simplifier(texte);
  const trouves: [number, number][] = [];
  for (let i = net.indexOf(mot); i >= 0; i = net.indexOf(mot, i + mot.length)) {
    trouves.push([places[i], places[i + mot.length - 1] + 1]);
  }
  return trouves;
}

/** Le HTML avec chaque passage entouré de <mark>, et leur nombre. `mot` vient de motCherche(). */
export function surligner(html: string, mot: string): { html: string; compte: number } {
  if (!mot) return { html, compte: 0 };
  const boite = document.createElement("template");
  boite.innerHTML = html;

  // Un passage peut enjamber une balise (« une <b>arme</b> unique ») : on cherche dans le
  // texte entier, un saut de ligne séparant deux blocs, puis on découpe nœud par nœud.
  const noeuds: { noeud: Text; debut: number }[] = [];
  const parcours = document.createTreeWalker(boite.content, NodeFilter.SHOW_TEXT);
  let texte = "";
  let bloc: Element | null = null;
  while (parcours.nextNode()) {
    const noeud = parcours.currentNode as Text;
    const sien = noeud.parentElement?.closest(BLOCS) ?? null;
    if (noeuds.length && sien !== bloc) texte += "\n";
    bloc = sien;
    noeuds.push({ noeud, debut: texte.length });
    texte += noeud.data;
  }

  const trouves = passages(texte, mot);
  if (!trouves.length) return { html, compte: 0 };
  for (const { noeud, debut } of noeuds) {
    const fin = debut + noeud.data.length;
    const ici = trouves.filter(([a, b]) => a < fin && b > debut);
    if (!ici.length) continue;
    const morceaux = document.createDocumentFragment();
    let lu = debut;
    for (const [a, b] of ici) {
      const de = Math.max(a, debut);
      const jusqua = Math.min(b, fin);
      if (de > lu) morceaux.append(noeud.data.slice(lu - debut, de - debut));
      const marque = document.createElement("mark");
      marque.textContent = noeud.data.slice(de - debut, jusqua - debut);
      morceaux.append(marque);
      lu = jusqua;
    }
    if (lu < fin) morceaux.append(noeud.data.slice(lu - debut));
    noeud.replaceWith(morceaux);
  }
  return { html: boite.innerHTML, compte: trouves.length };
}

/** Un titre simple (sans balise) avec ses passages entourés. */
export function surlignerTitre(titre: string, mot: string): { html: string; compte: number } {
  const boite = document.createElement("i");
  boite.textContent = titre;
  return surligner(boite.innerHTML, mot);
}

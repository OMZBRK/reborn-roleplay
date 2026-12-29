// node --test essais/images/images-gardees.test.ts   (Node 24, sans rien installer)
// Ce que le launcher garde d'une page à l'autre : une copie par photo, deux planches de mascotte.
import assert from "node:assert/strict";
import { test } from "node:test";
import { garderPhoto, Reserve } from "../../src/lib/images-gardees.ts";
import { coin, etapes, format, imageA } from "../../src/lib/planche.ts";

const reserve = (petitPc: boolean) => {
  const jetees: string[] = [];
  return { r: new Reserve<string>(petitPc, (c) => jetees.push(c)), jetees };
};

test("une seule copie par adresse, jamais l'élément affiché", () => {
  const faites: { src: string }[] = [];
  Object.assign(globalThis, {
    Image: class {
      src = "";
      constructor() {
        faites.push(this);
      }
    },
  });
  const affichee = { currentSrc: "ciel_2x.webp", src: "ciel.webp" } as HTMLImageElement;
  garderPhoto(affichee);
  garderPhoto({ currentSrc: "ciel_2x.webp", src: "ciel.webp" } as HTMLImageElement);
  garderPhoto({ currentSrc: "", src: "ombre.webp" } as HTMLImageElement);
  assert.deepEqual(faites.map((i) => i.src), ["ciel_2x.webp", "ombre.webp"]);
  assert.ok(!faites.includes(affichee));
});

test("la réserve garde l'accueil et la dernière page", (t) => {
  t.mock.timers.enable({ apis: ["setTimeout"] });
  const { r, jetees } = reserve(false);
  r.ranger("accueil", "A", true);
  r.ranger("lore", "L", false);
  r.ranger("reglement", "R", false);
  assert.deepEqual(jetees, []);
  t.mock.timers.tick(1000);
  assert.deepEqual(jetees, ["L"]);
  assert.equal(r.prendre("lore"), null);
  assert.equal(r.prendre("reglement"), "R");
  assert.equal(r.prendre("accueil"), "A");
  // Prise, donc à l'écran : elle n'est plus à la réserve, qui ne peut pas la jeter.
  assert.equal(r.prendre("accueil"), null);
  r.vider();
  assert.deepEqual(jetees, ["L"]);
});

test("d'une page à l'autre et retour, rien n'est refait", (t) => {
  t.mock.timers.enable({ apis: ["setTimeout"] });
  const { r, jetees } = reserve(false);
  r.ranger("lore", "L", false);
  t.mock.timers.tick(5000);
  // On quitte le Règlement pour le Lore : l'une est rangée juste avant de reprendre l'autre.
  r.ranger("reglement", "R", false);
  assert.equal(r.prendre("lore"), "L");
  t.mock.timers.tick(5000);
  assert.deepEqual(jetees, []);
});

test("petit PC : l'accueil seul ; en partie : plus rien", (t) => {
  t.mock.timers.enable({ apis: ["setTimeout"] });
  const petit = reserve(true);
  petit.r.ranger("accueil", "A", true);
  petit.r.ranger("lore", "L", false);
  assert.deepEqual(petit.jetees, ["L"]);
  assert.equal(petit.r.prendre("accueil"), "A");

  const { r, jetees } = reserve(false);
  r.ranger("accueil", "A", true);
  r.ranger("lore", "L", false);
  r.ranger("reglement", "R", false);
  r.vider();
  t.mock.timers.tick(1000);
  assert.deepEqual(jetees.sort(), ["A", "L", "R"]);
});

test("la planche garde la cadence du fichier et s'arrête sur la bonne image", () => {
  const durees = Array.from({ length: 45 }, (_, i) => (i % 3 ? 67 : 66));
  const { pas, debuts, duree } = etapes(durees, 252, 0.8);
  assert.equal(duree, 3000);
  assert.equal(pas.length, 46);
  assert.equal(pas[45].offset, 1);
  for (let i = 0; i < 45; i++) {
    assert.equal(pas[i].easing, "step-end");
    assert.equal(imageA(durees, debuts[i]), i);
    assert.equal(imageA(durees, debuts[i] + durees[i] - 1), i);
    assert.equal(imageA(durees, 5 * duree + debuts[i]), i);
  }
  // Dixième image : première case de la deuxième ligne, sur un écran à 125 %.
  assert.equal(pas[9].transform, "translate(0px, -203.20000000000002px)");
});

test("les cases tiennent dans la planche et ne se touchent pas", () => {
  for (const [total, lignes] of [[45, 5], [40, 5], [2, 1]] as const) {
    const [l, h] = format(total, 252);
    assert.deepEqual([l, h], [9 * 254, lignes * 254]);
    for (let i = 0; i < total; i++) {
      const [x, y] = coin(i, 252);
      assert.ok(x + 252 < l && y + 252 < h);
    }
  }
  assert.deepEqual(coin(1, 252), [254, 0]);
});

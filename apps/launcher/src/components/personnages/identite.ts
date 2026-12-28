// « Personnages » : ce que l'affiche et la fiche disent d'un personnage
// (nom, clan, village, grade) et ses emblèmes. Les emblèmes sont les vrais logos du mod.

import { libelleGrade, type PersonnageCompte } from "../../lib/personnages";
import { OPTIONS_DEFAUT } from "../whitelist/regles";

/**
 * Emplacements de base d'un compte (le 2ᵉ personnage est libre, Q8). L'API
 * ne transmet pas ceux que le staff débloque : on n'invite à créer que sous
 * ce seuil, jamais au-delà.
 */
export const EMPLACEMENTS_DE_BASE = 2;

/** Clé de comparaison : sans accents ni casse, « gakure » final retiré. */
const cle = (s: string) =>
  s
    .normalize("NFD")
    .replace(/[̀-ͯ]/g, "")
    .trim()
    .toLowerCase()
    .replace(/gakure$/, "");

// Les mêmes silhouettes que whitelist/villages.ts (48 px), agrandies à bord net pour l'affiche.
const GRANDS = import.meta.glob<string>("./emblemes/*.webp", { eager: true, query: "?url", import: "default" });
const embleme = (nom: string): string | null => GRANDS[`./emblemes/${nom}.webp`] ?? null;

/** Emblème du village (« Konohagakure », « Konoha »…), ou null s'il est inconnu. */
export const emblemeVillage = (village: string | null): string | null => (village ? embleme(`village_${cle(village)}`) : null);

/** Blason du clan (« Hozuki », « Hōzuki »…), ou null s'il est inconnu. */
export const emblemeClan = (clan: string | null): string | null => (clan ? embleme(`clan_${cle(clan)}`) : null);

/** Nom de famille affiché : le clan acquis en session, sinon le nom libre. */
export const nomFamille = (p: PersonnageCompte): string | null => p.clan ?? p.lastName;

/** Prénom affiché ; repli si le serveur n'en a pas transmis. */
export const prenom = (p: PersonnageCompte): string => p.firstName || "Sans nom";

export const nomComplet = (p: PersonnageCompte): string =>
  [prenom(p), nomFamille(p)].filter(Boolean).join(" ");

/** Mort RP ou supprimé : l'emblème s'éteint. */
export const eteint = (p: PersonnageCompte): boolean => p.state !== "ALIVE";

/** Grade lisible, ou null (civil ou grade inconnu). */
export const grade = (p: PersonnageCompte): string | null =>
  p.type === "CIVIL" ? null : libelleGrade(p.rank);

/** « Konohagakure » → « Konoha » ; un village inconnu reste tel quel. */
export const villageCourt = (village: string): string =>
  OPTIONS_DEFAUT.villages.find((v) => cle(v.valeur) === cle(village))?.court ?? village;

// Dates passées, poids et nombres comme on les écrit : « hier, 18 h 20 »,
// « 1,8 Mo », « 3 captures ». Dates à l'heure du PC.

const JOUR = new Intl.DateTimeFormat("fr-FR", { day: "numeric", month: "long" });
const JOUR_AN = new Intl.DateTimeFormat("fr-FR", { day: "numeric", month: "long", year: "numeric" });

const minuit = (d: Date) => new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();

/** L'heure seule : « 13 h 12 ». */
export function heure(iso: string | Date): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  const m = d.getMinutes();
  return `${d.getHours()}\u00a0h${m === 0 ? "" : `\u00a0${String(m).padStart(2, "0")}`}`;
}

/** La date en toutes lettres : « 12 octobre », « 12 octobre 2025 ». */
export function date(iso: string | Date, maintenant = new Date()): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  return (d.getFullYear() === maintenant.getFullYear() ? JOUR : JOUR_AN).format(d).replace(/^1 /, "1er ");
}

/** Le jour seul : « aujourd'hui », « hier », « 12 octobre », « 12 octobre 2025 ». */
export function jour(iso: string | Date, maintenant = new Date()): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  const ecart = Math.round((minuit(maintenant) - minuit(d)) / 86_400_000);
  if (ecart === 0) return "aujourd’hui";
  if (ecart === 1) return "hier";
  return date(d, maintenant);
}

/** Le jour et l'heure ; « à l'instant » pendant la première minute. */
export function moment(iso: string | Date, maintenant = new Date()): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  const age = maintenant.getTime() - d.getTime();
  if (age > -60_000 && age < 60_000) return "à l’instant";
  return `${jour(d, maintenant)}, ${heure(d)}`;
}

/** « 412 Ko », « 1,8 Mo », « 2,4 Go ». */
export function poids(octets: number): string {
  const mo = octets / 1024 / 1024;
  if (mo < 1) return `${octets > 0 ? Math.max(1, Math.round(octets / 1024)) : 0}\u00a0Ko`;
  const [n, unite] = mo < 1024 ? [mo, "Mo"] : [mo / 1024, "Go"];
  return `${n.toLocaleString("fr-FR", { maximumFractionDigits: 1 })}\u00a0${unite}`;
}

/** « 1 capture », « 3 captures », « 1 250 captures ». */
export const compte = (n: number, un: string, plusieurs = `${un}s`) =>
  `${n.toLocaleString("fr-FR")}\u00a0${n > 1 ? plusieurs : un}`;

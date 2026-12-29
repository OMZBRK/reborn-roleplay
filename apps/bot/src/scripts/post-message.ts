/**
 * ============================================================================
 *  MESSAGE MIS EN FORME — un cadre (composants v2) décrit par un fichier JSON
 * ============================================================================
 *
 *  Poste un message « à la façon des serveurs de référence » : un seul cadre (conteneur) qui enchaîne des
 *  blocs de texte (markdown), des galeries d'images, des séparateurs et des boutons-liens. Sert aux dev
 *  updates (#dev-updates), aux annonces (installation du launcher…) et à tout message rédigé à l'avance.
 *  Le fichier de description vit HORS dépôt (Desktop\Reborn - Gestion\Discord\posts\<nom>.json).
 *
 *  Format :
 *    { "cle": "devupdate-2026-10-14", "salon": "dev-updates", "couleur": "#A0182B",
 *      "blocs": [ { "texte": "## Titre\n…" }, { "images": ["img/a.jpg", "img/b.jpg"] },
 *                 { "separateur": true }, { "liens": [ { "libelle": "Télécharger", "url": "https://…", "emoji": "⬇️" } ] } ] }
 *  Les chemins d'images sont relatifs au fichier JSON. Une mention écrite dans un bloc ne notifie personne (allowedMentions vide).
 *  Option `"mention": "everyone"` (ou le nom exact d'un rôle, `"Staff"`) : posée au-dessus du cadre, elle notifie.
 *  Option `"banniere": "img/x.png"` : bannière posée AU-DESSUS du cadre, hors barre de couleur (façon Ketto
 *  `informations` / `tuto-whitelist`, Discord joueurs : docs/operations/DISCORD_JOUEURS.md §4).
 *
 *  Option `"sondage": { "question", "reponses": [{ "texte", "emoji"? }], "heures", "plusieurs"? }` : sondage Discord
 *  posté juste après le cadre, dans un second message (un message composants v2 ne peut pas porter de sondage).
 *
 *  Garde-fous : SIMULATION par défaut (`--envoyer` pour poster) ; idempotent par `cle` (état dans
 *  Discord\posts\postes.json) ; `--refaire` supprime d'abord le message que CE script a posté pour cette clé.
 *
 *  Usage : pnpm --filter @reborn/bot post:message --guild <id> --fichier <chemin.json> [--envoyer] [--refaire]
 * ============================================================================
 */
import {
  AttachmentBuilder,
  ChannelType,
  Client,
  Events,
  GatewayIntentBits,
  MediaGalleryBuilder,
  MediaGalleryItemBuilder,
  PermissionFlagsBits,
  type ForumChannel,
  type Guild,
  type PollData,
  type TextBasedChannel,
} from "discord.js";
import { config as loadDotenv } from "dotenv";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { basename, dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { construireCadre, payloadCadre, resoudreMentions, trouverSalon, type CadreSpec } from "../messages/cadre.js";

const here = dirname(fileURLToPath(import.meta.url));
function findUp(start: string, name: string): string | null {
  let dir = start;
  for (let i = 0; i < 8; i++) {
    const c = join(dir, name);
    if (existsSync(c)) return c;
    const p = dirname(dir);
    if (p === dir) break;
    dir = p;
  }
  return null;
}
const envPath = findUp(here, ".env");
if (envPath) loadDotenv({ path: envPath });

/** Format du fichier : le cadre (`couleur`, `blocs`, cf. messages/cadre.ts) + où et sous quelle clé le poster. */
interface Spec extends CadreSpec {
  cle: string;
  salon: string;
  /** Pour un forum : titre du post créé. */
  titreForum?: string;
  /** Bannière au-dessus du cadre (hors barre de couleur), chemin relatif au fichier JSON. */
  banniere?: string;
  /** Qui prévenir : « everyone » ou le nom d'un rôle. Absent : personne. */
  mention?: string;
  /** Sondage posté à la suite du cadre. */
  sondage?: { question: string; reponses: { texte: string; emoji?: string }[]; heures: number; plusieurs?: boolean };
}

const argv = process.argv.slice(2);
let guildId = "";
let fichier = "";
let envoyer = false;
let refaire = false;
for (let i = 0; i < argv.length; i++) {
  const a = argv[i];
  if (a === "--guild") guildId = argv[++i] ?? "";
  else if (a === "--fichier") fichier = argv[++i] ?? "";
  else if (a === "--envoyer") envoyer = true;
  else if (a === "--refaire") refaire = true;
}
if (!/^\d{15,22}$/.test(guildId) || !fichier || !existsSync(fichier)) {
  console.error("Usage : post:message --guild <id> --fichier <chemin.json> [--envoyer] [--refaire]");
  process.exit(2);
}
const token = process.env.DISCORD_BOT_TOKEN;
if (!token) {
  console.error("DISCORD_BOT_TOKEN absent.");
  process.exit(2);
}
const specPath = resolve(fichier);
const spec = JSON.parse(readFileSync(specPath, "utf8")) as Spec;
const specDir = dirname(specPath);

const statePath = join(homedir(), "Desktop", "Reborn - Gestion", "Discord", "posts", "postes.json");
const state: Record<string, { channelId: string; messageId: string; sondageId?: string; thread?: boolean; at: string }> = existsSync(statePath)
  ? JSON.parse(readFileSync(statePath, "utf8"))
  : {};
const saveState = (): void => writeFileSync(statePath, JSON.stringify(state, null, 2), "utf8");

/** Images = chemins relatifs au fichier JSON ; le nom de la pièce jointe est le nom du fichier. */
function imageDepuisFichier(rel: string): { nom: string; donnees: string } {
  const p = resolve(specDir, rel);
  if (!existsSync(p)) throw new Error(`image introuvable : ${p}`);
  return { nom: basename(p), donnees: p };
}

/** Seule la cible demandée est notifiée : une autre mention du texte reste muette. */
function mentionPour(guild: Guild, cible: string): NonNullable<NonNullable<Parameters<typeof payloadCadre>[2]>["ping"]> {
  if (cible === "everyone") return { texte: "@everyone", mentions: { parse: ["everyone"] } };
  const roles = guild.roles.cache.filter((x) => x.name === cible);
  if (roles.size !== 1) throw new Error(`mention : ${roles.size} rôle(s) nommé(s) « ${cible} »`);
  const role = roles.first()!;
  return { texte: `<@&${role.id}>`, mentions: { roles: [role.id] } };
}

/** Ajoute la bannière (galerie d'une image) au-dessus du cadre. */
function avecBanniere(p: ReturnType<typeof payloadCadre>, ref: string) {
  const { nom, donnees } = imageDepuisFichier(ref);
  if (p.files.some((f) => f.name === nom)) throw new Error(`bannière « ${nom} » : nom déjà pris par une image du cadre`);
  if (p.files.length + 1 > 10) throw new Error("trop d'images (max 10 par message, bannière comprise)");
  return {
    ...p,
    components: [new MediaGalleryBuilder().addItems(new MediaGalleryItemBuilder().setURL(`attachment://${nom}`)), ...p.components],
    files: [new AttachmentBuilder(donnees, { name: nom }), ...p.files],
  };
}

/** Sondage au format de l'API, après contrôle des limites Discord (question 300, 10 réponses de 55, 32 jours). */
function construireSondage(s: NonNullable<Spec["sondage"]>): PollData {
  if (!s.question || s.question.length > 300) throw new Error("sondage : question vide ou de plus de 300 caractères");
  if (s.reponses.length < 2 || s.reponses.length > 10) throw new Error("sondage : 2 à 10 réponses");
  const longue = s.reponses.find((r) => !r.texte || r.texte.length > 55);
  if (longue) throw new Error(`sondage : réponse vide ou de plus de 55 caractères (« ${longue.texte} »)`);
  if (!Number.isInteger(s.heures) || s.heures < 1 || s.heures > 768) throw new Error("sondage : durée de 1 à 768 heures");
  return {
    question: { text: s.question },
    answers: s.reponses.map((r) => ({ text: r.texte, emoji: r.emoji })),
    duration: s.heures,
    allowMultiselect: s.plusieurs ?? false,
  };
}

// Délai REST porté à 2 min : les images partent en une requête, et 15 s (défaut) ne suffisent pas sur une
// connexion montante lente (échec « AbortError » le 26/10).
const client = new Client({ intents: [GatewayIntentBits.Guilds], rest: { timeout: 120_000 } });
client.once(Events.ClientReady, async (ready) => {
  let code = 0;
  try {
    const guild = ready.guilds.cache.get(guildId);
    if (!guild) throw new Error(`Le bot n'est pas sur ${guildId}.`);
    await guild.channels.fetch();
    await guild.roles.fetch();
    const ch = trouverSalon(guild, spec.salon);
    if (!ch) throw new Error(`salon « ${spec.salon} » introuvable`);
    const { container, files } = construireCadre(spec, {
      image: imageDepuisFichier,
      texte: (md) => resoudreMentions(guild, md),
    });
    console.log(`${envoyer ? "ENVOI" : "SIMULATION"} — « ${spec.cle} » → « ${ch.name} » (${ChannelType[ch.type]}), ${files.length} image(s)${spec.banniere ? " + bannière" : ""}`);
    const sondage = spec.sondage ? construireSondage(spec.sondage) : null;
    if (sondage) {
      const moi = await guild.members.fetchMe();
      if (!ch.permissionsFor(moi).has(PermissionFlagsBits.SendPolls)) throw new Error(`le bot n'a pas le droit « Créer des sondages » dans « ${ch.name} »`);
      console.log(`  + sondage : « ${sondage.question.text} », ${sondage.answers.length} réponses, ${sondage.duration} h`);
    }
    const ping = spec.mention ? mentionPour(guild, spec.mention) : undefined;
    if (ping) {
      const moi = await guild.members.fetchMe();
      if (!ch.permissionsFor(moi).has(PermissionFlagsBits.MentionEveryone)) throw new Error(`le bot n'a pas le droit de mentionner dans « ${ch.name} »`);
      console.log(`  + mention : ${spec.mention}`);
    }
    if (state[spec.cle] && !refaire) {
      console.log(`  = déjà posté (--refaire pour remplacer)`);
      return;
    }
    if (!envoyer) return;
    const old = state[spec.cle];
    if (old) {
      if (old.thread) {
        const th = await guild.channels.fetch(old.messageId).catch(() => null);
        if (th && th.isThread() && th.ownerId === ready.user.id) await th.delete("Message refait");
      } else {
        const oc = (await guild.channels.fetch(old.channelId).catch(() => null)) as TextBasedChannel | null;
        for (const id of [old.messageId, old.sondageId]) {
          const m = id ? await oc?.messages.fetch(id).catch(() => null) : null;
          if (m && m.author.id === ready.user.id) await m.delete();
        }
      }
    }
    const base = payloadCadre(container, files, { ping });
    const payload = spec.banniere ? avecBanniere(base, spec.banniere) : base;
    if (ch.type === ChannelType.GuildForum) {
      const th = await (ch as ForumChannel).threads.create({ name: spec.titreForum ?? spec.cle, message: payload });
      state[spec.cle] = { channelId: ch.id, messageId: th.id, thread: true, at: new Date().toISOString() };
      if (sondage) await th.send({ poll: sondage });
    } else if (ch.isTextBased()) {
      const msg = await ch.send(payload);
      state[spec.cle] = { channelId: ch.id, messageId: msg.id, at: new Date().toISOString() };
      saveState(); // le cadre est posté : l'état le sait même si le sondage échoue
      if (sondage) state[spec.cle] = { ...state[spec.cle]!, sondageId: (await ch.send({ poll: sondage })).id };
    } else throw new Error("salon non textuel");
    saveState();
    console.log("  ✔ posté");
  } catch (err) {
    console.error("[message] échec :", err);
    code = 1;
  } finally {
    await ready.destroy();
    process.exit(code);
  }
});
await client.login(token);

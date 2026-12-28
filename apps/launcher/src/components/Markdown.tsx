import { useMemo, type MouseEvent } from "react";
import { marked } from "marked";
import { openUrl } from "@tauri-apps/plugin-opener";
import { cn } from "../lib/cn";
import { insecables } from "../lib/texte";

/** Un lien d'un texte s'ouvre dans le navigateur, jamais à la place du launcher. */
function ouvrirDehors(e: MouseEvent<HTMLElement>) {
  const lien = (e.target as HTMLElement).closest?.("a");
  // Déjà retenu plus haut : le texte d'un joueur n'ouvre aucun lien (MarkdownSansLien).
  if (!lien || e.defaultPrevented) return;
  e.preventDefault();
  const adresse = lien.getAttribute("href") ?? "";
  if (!/^(https?:|mailto:)/i.test(adresse)) return;
  void openUrl(adresse).catch((err: unknown) => console.warn("[ui] lien impossible à ouvrir :", err));
}

type PropsHtml = {
  html: string;
  /** Texte de lecture (18 px). Sinon : la taille du texte autour, titres réduits. */
  lecture?: boolean;
  className?: string;
};

/** Un texte HTML du launcher ou de l'API, dans le style des pages à lire. */
export function TexteHtml({ html, lecture = false, className }: PropsHtml) {
  return (
    <div
      className={cn("af-texte lec-texte", !lecture && "lec-texte--serre", className)}
      onClickCapture={ouvrirDehors}
      dangerouslySetInnerHTML={{ __html: html }}
    />
  );
}

type Props = Omit<PropsHtml, "html"> & {
  content: string;
  /** Rang ajouté aux titres : avec 1, un « ## » devient un h3, sous le titre de la page. */
  decalage?: number;
};

/**
 * Rend un markdown serveur en HTML. On laisse `marked` faire le parsing —
 * il ne sanitize pas les `<script>`, mais nos sources de markdown viennent
 * toutes de notre API authentifiée (patch notes) ou de textes déjà échappés
 * (candidature, cf whitelist/regles.ts), donc on accepte le risque.
 */
export function Markdown({ content, decalage = 0, ...reste }: Props) {
  const html = useMemo(
    () =>
      marked.parse(content, {
        async: false,
        gfm: true,
        breaks: false,
        walkTokens: (t) => {
          if (decalage && t.type === "heading") t.depth = Math.min(6, t.depth + decalage);
          // Le bout de texte lui-même ; le code, lui, reste tel quel.
          if (t.type === "text" && !("tokens" in t && t.tokens)) t.text = insecables(t.text);
        },
      }),
    [content, decalage],
  );
  return <TexteHtml html={html} {...reste} />;
}

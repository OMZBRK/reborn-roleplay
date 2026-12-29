import type { ReactNode } from "react";
import { cn } from "../../lib/cn";

/** Texte à lire : titres, paragraphes, listes au tiret rouge et mots trouvés (<mark>). */
export function Texte({ children, className }: { children: ReactNode; className?: string }) {
  return <div className={cn("af-texte", className)}>{children}</div>;
}

import type { ReactNode } from "react";
import { createPortal } from "react-dom";

// Rend les fenêtres plein écran (visionneuse, modales) directement sous <body> :
// rendues dans la page, elles resteraient dans sa couche et passeraient SOUS le
// menu, quel que soit leur propre z-index.
export function Portal({ children }: { children: ReactNode }) {
  return createPortal(children, document.body);
}

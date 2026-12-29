import { useVignette } from "../../hooks/use-vignette";
import type { ScreenshotRecord } from "../../lib/screenshots-types";

/** Une capture en petit, qui remplit son bouton. Le bouton porte le nom : l'image se tait. */
export function Vignette({ shot }: { shot: ScreenshotRecord }) {
  const image = useVignette(shot);
  return <img {...image} alt="" decoding="async" draggable={false} className="h-full w-full object-cover" />;
}

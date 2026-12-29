import { useEffect, useState } from "react";
import { getMinecraftVersion } from "../lib/launcher";

// Version Minecraft ciblee par le launcher (REBORN_MC_VERSION cote Rust),
// lue une seule fois par session. Pas par launcher_game_info, qui interroge
// aussi tous les disques du PC : un disque externe en veille se reveillerait
// a l'ouverture du launcher.
// Fallback = defaut de game.rs tant que l'IPC n'a pas repondu.
const FALLBACK = "26.3";
let cached: Promise<string> | null = null;

export function useMcVersion(): string {
  const [version, setVersion] = useState(FALLBACK);
  useEffect(() => {
    cached ??= getMinecraftVersion()
      .then((v) => v || FALLBACK)
      .catch(() => {
        cached = null;
        return FALLBACK;
      });
    let alive = true;
    void cached.then((v) => alive && setVersion(v));
    return () => {
      alive = false;
    };
  }, []);
  return version;
}

import { useEffect, useRef, useState } from "react";
import { Bouton, Etat, Rang } from "../../components/affiches";
import { useProfil } from "../../components/coque/compte";
import { updateDisplayName } from "../../lib/content";
import { formatIpcError } from "../../lib/errors";
import { useAuthStore } from "../../stores/auth-store";

const RP_NAME_MIN = 2;
const RP_NAME_MAX = 24;

export function ProfileTab() {
  const user = useAuthStore((s) => s.user);
  const setUser = useAuthStore((s) => s.setUser);
  const { grade } = useProfil();

  const [rpName, setRpName] = useState(user?.displayName ?? "");
  const [rpSave, setRpSave] = useState<"idle" | "saving" | "saved">("idle");
  const [rpError, setRpError] = useState<string | null>(null);
  const savedTimer = useRef<number | undefined>(undefined);
  useEffect(() => () => window.clearTimeout(savedTimer.current), []);

  const unchanged = rpName.trim() === (user?.displayName ?? "");

  async function saveRpName() {
    if (rpSave === "saving" || unchanged) return;
    const trimmed = rpName.trim();
    if (trimmed.length < RP_NAME_MIN || trimmed.length > RP_NAME_MAX) {
      setRpError(`Ton nom RP doit faire entre ${RP_NAME_MIN} et ${RP_NAME_MAX} caractères.`);
      return;
    }
    setRpSave("saving");
    setRpError(null);
    try {
      const res = await updateDisplayName(trimmed);
      // Lecture fraîche du store : le compte a pu être relu pendant l'appel.
      const current = useAuthStore.getState().user;
      if (current) setUser({ ...current, displayName: res?.displayName ?? trimmed });
      setRpName(res?.displayName ?? trimmed);
      setRpSave("saved");
      window.clearTimeout(savedTimer.current);
      savedTimer.current = window.setTimeout(() => setRpSave("idle"), 1500);
    } catch (err) {
      setRpError(formatIpcError(err, "Impossible d’enregistrer ton nom RP"));
      setRpSave("idle");
    }
  }

  return (
    <>
      <Rang
        nom="Nom RP"
        explication="Affiché en jeu et dans tes messages."
        suite={rpError && <Etat ton="erreur">{rpError}</Etat>}
      >
        <input
          type="text"
          value={rpName}
          maxLength={RP_NAME_MAX}
          aria-label="Nom RP"
          aria-invalid={rpError ? true : undefined}
          placeholder={user?.minecraftUsername ?? "Nom RP"}
          onChange={(e) => {
            setRpName(e.target.value);
            setRpError(null);
          }}
          onKeyDown={(e) => e.key === "Enter" && void saveRpName()}
          className="af-saisie out-saisie"
        />
        <Bouton onClick={() => void saveRpName()} occupe={rpSave === "saving"} disabled={unchanged}>
          {rpSave === "saved" ? "Enregistré" : "Enregistrer"}
        </Bouton>
      </Rang>
      <Rang nom="Pseudo Minecraft" explication="Il vient de ton compte Microsoft.">
        <small>{user?.minecraftUsername ?? "Inconnu"}</small>
      </Rang>
      <Rang nom="Rôle" explication="Il décide de ce que tu peux faire en jeu et sur le panel.">
        <small>{grade}</small>
      </Rang>
    </>
  );
}

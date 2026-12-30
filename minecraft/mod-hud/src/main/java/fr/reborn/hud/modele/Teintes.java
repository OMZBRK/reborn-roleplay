package fr.reborn.hud.modele;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Les couleurs d'un objet, écrites dans sa fiche ({@code teintes} et {@code libre}) : celles que son auteur a peintes, chacune
 * avec son image, et la couleur libre, une image grise dessinée par-dessus celle d'origine et multipliée par la couleur.
 *
 * <p>La couleur vient du composant {@code minecraft:dyed_color} de l'objet, comme pour le bandeau.
 *
 * @param proposees la première est la couleur d'origine ; vide si la fiche n'en donne pas
 * @param libre     l'image grise (et {@code libreDos} pour la version portée) ; null = pas de couleur libre
 */
public record Teintes(List<Teinte> proposees, Identifier libre, Identifier libreDos) {

    /** Pas de couleur choisie. */
    public static final int AUCUNE = -1;
    private static final int MAX = 64;

    /** @param accent la seconde couleur, pour la pastille de l'écran Teinture */
    public record Teinte(String nom, int couleur, int accent, Identifier texture, Identifier textureDos) {}

    /** Un noir pur effacerait tout le relief peint dans l'image grise. */
    private static final int CLARTE_MIN = 32;

    /** La couleur libre telle qu'elle se peint : la même, un peu relevée si elle est presque noire. */
    static int peinte(int couleur) {
        int r = couleur >> 16 & 255, v = couleur >> 8 & 255, b = couleur & 255, plus = Math.max(0, CLARTE_MIN - Math.max(r, Math.max(v, b)));
        return r + plus << 16 | v + plus << 8 | b + plus;
    }

    /** La teinte proposée de cette couleur exacte, ou null. */
    public Teinte proposee(int couleur) {
        for (Teinte t : proposees) if (t.couleur == couleur) return t;
        return null;
    }

    /**
     * Lit les couleurs d'une fiche ; null si elle n'en a pas. Un champ faux est signalé et ignoré : l'objet garde ce qui est bon,
     * au pire sa seule couleur d'origine.
     *
     * @param dos l'image de la version portée, celle d'origine ; null si l'objet n'en a pas
     */
    static Teintes lire(JsonObject fiche, Identifier texture, Identifier dos, Consumer<String> souci) {
        if (!fiche.has("teintes") && !fiche.has("libre")) return null;
        List<Teinte> r = new ArrayList<>();
        if (fiche.has("teintes")) {
            if (fiche.get("teintes") instanceof JsonArray a && a.size() <= MAX) {
                for (int i = 0; i < a.size(); i++) {
                    try {
                        Teinte t = teinte(a.get(i), dos == null || dos.equals(texture) ? null : dos, souci, i);
                        if (doublon(r, t.couleur)) throw new FormeLecteur.Refus("couleur " + hexa(t.couleur) + " déjà prise");
                        if (i == 0 && !t.texture.equals(texture)) {
                            souci.accept("« teintes » ignorées : la première doit être la couleur d'origine (" + texture + ")");
                            break;
                        }
                        r.add(t);
                    } catch (FormeLecteur.Refus e) {
                        souci.accept("« teintes[" + i + "] » ignorée : " + e.getMessage());
                        if (i == 0) break;   // sans la couleur d'origine en tête, la liste ne veut plus rien dire
                    }
                }
            } else {
                souci.accept("« teintes » ignorées : une liste de " + MAX + " couleurs au plus est attendue");
            }
        }
        Identifier libre = null, libreDos = null;
        if (fiche.has("libre")) {
            try {
                JsonObject o = objet(fiche.get("libre"));
                libre = image(o, "texture");
                if (libre == null) throw new FormeLecteur.Refus("« texture » absente");
                libreDos = o.has("dos_texture") ? image(o, "dos_texture") : libre;
                if (dos != null && !dos.equals(texture) && !o.has("dos_texture")) {
                    souci.accept("« libre » sans « dos_texture » : porté, l'objet garde sa couleur d'origine");
                    libreDos = null;
                }
            } catch (FormeLecteur.Refus e) {
                souci.accept("« libre » ignorée : " + e.getMessage());
                libre = null;
            }
        }
        return r.isEmpty() && libre == null ? null : new Teintes(List.copyOf(r), libre, libreDos);
    }

    private static Teinte teinte(JsonElement e, Identifier dosOrigine, Consumer<String> souci, int i) throws FormeLecteur.Refus {
        JsonObject o = objet(e);
        int couleur = couleur(o, "couleur");
        if (couleur < 0) throw new FormeLecteur.Refus("« couleur » absente");
        Identifier texture = image(o, "texture"), dos = image(o, "dos_texture");
        if (texture == null) throw new FormeLecteur.Refus("« texture » absente");
        if (dos == null) {
            dos = dosOrigine == null ? texture : dosOrigine;
            if (dosOrigine != null) souci.accept("« teintes[" + i + "] » sans « dos_texture » : porté, l'objet garde sa couleur d'origine");
        }
        int accent = couleur(o, "accent");
        String nom = o.has("nom") && o.get("nom").isJsonPrimitive() ? o.get("nom").getAsString().strip() : "";
        return new Teinte(nom.isEmpty() ? hexa(couleur) : nom, couleur, accent < 0 ? couleur : accent, texture, dos);
    }

    private static boolean doublon(List<Teinte> r, int couleur) {
        for (Teinte t : r) if (t.couleur == couleur) return true;
        return false;
    }

    private static JsonObject objet(JsonElement e) throws FormeLecteur.Refus {
        if (e == null || !e.isJsonObject()) throw new FormeLecteur.Refus("objet attendu");
        return e.getAsJsonObject();
    }

    private static Identifier image(JsonObject o, String cle) throws FormeLecteur.Refus {
        if (!o.has(cle)) return null;
        Identifier id = o.get(cle).isJsonPrimitive() ? Identifier.tryParse(o.get(cle).getAsString()) : null;
        if (id == null) throw new FormeLecteur.Refus("« " + cle + " » : identifiant invalide");
        return id;
    }

    /** {@code #RRGGBB} ; −1 si le champ est absent. */
    private static int couleur(JsonObject o, String cle) throws FormeLecteur.Refus {
        if (!o.has(cle)) return -1;
        String s = o.get(cle).isJsonPrimitive() ? o.get(cle).getAsString() : "";
        if (!s.matches("#[0-9A-Fa-f]{6}")) throw new FormeLecteur.Refus("« " + cle + " » : #RRGGBB attendu, lu " + o.get(cle));
        return Integer.parseInt(s.substring(1), 16);
    }

    public static String hexa(int rgb) { return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF); }
}

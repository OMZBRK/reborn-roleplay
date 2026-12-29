package fr.reborn.outil.combat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.io.ByteArrayInputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Option {@code --sans-tiers} du mod client : plus aucun fichier d'Epic Fight ni de Nightfall, ni code qui irait les
 * chercher. Restent les styles de {@code styles.txt}, les Poings divergents et les techniques de nature. Le serveur refuse le
 * reste de son côté ({@link RefusTiers}). Un point d'accroche manquant est une erreur : mieux vaut pas de jar qu'un jar qui
 * laisserait un joueur figé. Le contrôle du résultat est dans {@link ControleTiers}.
 */
final class SansTiers implements Etape, Opcodes {

    static final String ASSETS = "assets/" + Noms.ESPACE + "/", ANIMS = ASSETS + "anims/";
    private static final String EFN = Noms.C + "efn/", CLIENT = Noms.C + "MurasamaClient", ANIM = Noms.C + "Anim",
            STYLES = Noms.C + "Styles", TRAINEES = Noms.C + "Trails", ETINCELLES = Noms.C + "Impacts", MIXINS = Noms.ESPACE + ".mixins.json";

    /** Classes qui ne servent qu'aux archives : lecture, squelette, modèles, traînées de lame, étincelles, pack généré. */
    private static final Pattern CLASSES = Pattern.compile(Noms.C
            + "(efn/(EfSource|Baker|EfArmature|MeshModels|TantoMille|ClipSaut|ClipsChaines|EfnAssets)|Trails|Impacts|anim/EfnPackSource|mixin/PackRepositoryMixin)(\\$.*)?\\.class");

    /** Fichiers retirés du dossier assets, par raison (docs/technique/INTEGRATION_COMBAT.md, §7). */
    private static final Map<String, Pattern> FICHIERS = new LinkedHashMap<>();

    static {
        FICHIERS.put("maillage(s) calculé(s) sur la lame de clips tiers", Pattern.compile("vfxmesh/lame_.*"));
        FICHIERS.put("maillage(s) d'origine inconnue, jamais joué(s)", Pattern.compile("vfxmesh/(trace_poing_.*|(coup_pied_arc|coupe_katana|poing_canon|poings_rafale)\\.bin)"));
        FICHIERS.put("son(s) de mudra repris d'ailleurs", Pattern.compile("sounds/mudra/.*"));
        FICHIERS.put("texture du sabre", Pattern.compile("textures/item/samurai\\.png"));
        FICHIERS.put("icône(s) des techniques fermées", Pattern.compile("textures/gui/technique/((chaines|claw|tanto)_.*"
                + "|(dash_y|kick_y|y_air|xx?x?y|y|(xx?x?y|y)_charge|poing_xxy|poing_phenix|poing_tornade)(_p)?\\.png(\\.mcmeta)?)"));
    }

    /** Animations du mod : début du nom de fichier → début du nom de clip. */
    private static final Map<String, String> CLIPS = Map.of("poing_", "poing/", "jambes_", "jambes/", "divergent_", "auth/div_",
            "tanto_", "auth/tanto_", "os_", "os/", "jk_", "jk/");
    /** Le mod lit lui-même ces clips-là, avec les os ou le chakra qui les accompagnent : ils ne vont pas dans liste.txt. */
    private static final List<String> LUS_A_PART = List.of("os/", "jk/");

    /**
     * Les familles de fichiers dont l'origine a été regardée. Toute autre part du jar et se signale : ce qu'une livraison
     * ajoute n'est pas publié avant d'avoir été vérifié, puis inscrit ici. Les sons « clan » (2.90) manquent exprès : origine à
     * confirmer par le développeur.
     */
    private static final Pattern CONNUS = Pattern.compile("anims/(poing|jambes|divergent|tanto|os|jk)_\\w+\\.json|lang/.*|sounds\\.json"
            + "|sounds/(black_flash\\.ogg|(chaines|chakra|ciel|devie|doton|futon|juken|kaminari|katon|ken|monde|mudra|os|poing|raiton|suiton)/.*)"
            + "|(items|models/item)/(brise_ecume|chaines|juken|kenjutsu\\w*|oeil_juken|os|tanto)\\.json|textures/item/(brise_ecume|chaines|juken|oeil_juken|os|samurai|tanto)\\.png"
            + "|textures/gui/(byakugan|clan|recharge|technique)/.*|textures/entity/oeil_juken/.*"
            + "|textures/vfx/(divergent_(encre|point)|chiffres|feu)\\.png(\\.mcmeta)?"
            + "|shaders/core/(arret_monde|chakra|degats|divergent|impact|jauge|murasama_vfx|poing)\\.[fv]sh"
            + "|vfxmesh/(black|boule|coup|coupe|double|esquive|garde|griffes|impact|lame|moulin|onde|parade|poing|poings|rassemblement"
            + "|rugissement|sang|tourbillon|trace)(_.*)?\\.bin");

    /** Empreintes de tous les fichiers des archives retirées, pour le contrôle final. */
    final Map<String, String> empreintes = new TreeMap<>();

    @Override
    public String nom() { return "Sans contenu tiers"; }

    @Override
    public void appliquer(Jar jar, Journal j) throws Exception {
        JsonObject squelette = archives(jar, j);
        if (squelette == null) return;
        inconnus(jar, j);
        fermes(jar, j);
        clips(jar, j, squelette);
        fichiers(jar, j);
        objets(jar);
        sons(jar, j);
        // Le code, une fois les animations lues : la conversion se sert des classes qui partent.
        jar.entrees.keySet().removeIf(n -> CLASSES.matcher(n).matches());
        jar.entrees.put(EFN + "EfnAssets.class", ConversionClips.greffe(EFN + "EfnAssets.class"));
        mixins(jar, j);
        client(jar, j);
        animation(jar, j);
        rendu(jar, j);
        styles(jar, j);
    }

    // ---- fichiers ----

    private JsonObject archives(Jar jar, Journal j) throws Exception {
        String squelette = null;
        List<String> noms = jar.entrees.keySet().stream().filter(n -> n.endsWith(".jar")).toList();
        for (String n : noms) {
            Jar a = Jar.lire(new ByteArrayInputStream(jar.entrees.remove(n)));
            a.entrees.forEach((k, v) -> empreintes.put(ControleTiers.empreinte(v), k));
            if (squelette == null) squelette = a.texte("assets/epicfight/animmodels/entity/biped.json");
            j.fait("archive retirée : " + a.entrees.size() + " fichiers");
        }
        if (squelette == null) {
            j.erreur("squelette de référence introuvable : partir du jar complet tel que le développeur le livre");
            return null;
        }
        return JsonParser.parseString(squelette).getAsJsonObject();
    }

    private void inconnus(Jar jar, Journal j) {
        Map<String, Integer> familles = new TreeMap<>();
        jar.entrees.keySet().removeIf(n -> {
            if (!n.startsWith(ASSETS) || CONNUS.matcher(n.substring(ASSETS.length())).matches()) return false;
            String f = n.substring(ASSETS.length()), nom = f.substring(f.lastIndexOf('/') + 1);
            familles.merge(f.substring(0, f.length() - nom.length()) + nom.split("[_.0-9]", 2)[0] + "*", 1, Integer::sum);
            return true;
        });
        familles.forEach((f, n) -> j.alerte(n + " fichier(s) « " + f + " » d'une famille jamais vue : retirés tant que leur origine n'est "
                + "pas vérifiée (puis SansTiers.CONNUS)"));
    }

    /** Un style sorti de styles.txt part avec ses animations, ses sons et son icône. */
    private void fermes(Jar jar, Journal j) {
        String ouverts = " " + jar.texte(Style.FICHIER).trim() + " ";
        for (Style s : Style.values()) {
            if (s.fichiers == null || ouverts.contains(" " + s.numero() + " ")) continue;
            int avant = jar.entrees.size();
            jar.entrees.keySet().removeIf(n -> n.startsWith(ASSETS) && s.fichiers.matcher(n.substring(ASSETS.length())).matches());
            if (jar.entrees.size() < avant) j.fait("style fermé : " + s.name().toLowerCase(java.util.Locale.ROOT) + ", " + (avant - jar.entrees.size()) + " fichiers retirés");
        }
    }

    private void clips(Jar jar, Journal j, JsonObject squelette) throws Exception {
        // Deux bibliothèques du jeu, bavardes hors du jeu.
        System.setProperty("joml.nounsafe", "true");
        System.setProperty("slf4j.internal.verbosity", "ERROR");
        ConversionClips c = new ConversionClips(jar, squelette);
        Map<String, Clip> propres = new TreeMap<>();
        StringBuilder liste = new StringBuilder();
        int convertis = 0, aPart = 0;
        for (String n : jar.entrees.keySet().stream().filter(n -> n.startsWith(ANIMS)).sorted().toList()) {
            String f = n.substring(ANIMS.length()), debut = f.substring(0, f.indexOf('_') + 1);
            String nom = CLIPS.get(debut) + f.substring(debut.length(), f.length() - 5);
            JsonObject o = JsonParser.parseString(jar.texte(n)).getAsJsonObject();
            if (o.has("poses")) {
                propres.put(nom, Clip.lire(o));
            } else {
                propres.put(nom, c.convertir(nom, o));
                JsonObject r = propres.get(nom).json();
                for (String garde : List.of("os", "sillages")) if (o.has(garde)) r.add(garde, o.get(garde));
                jar.texte(n, r.toString());
                convertis++;
            }
            if (LUS_A_PART.stream().anyMatch(nom::startsWith)) aPart++;
            else liste.append(nom).append(' ').append(f).append('\n');
        }
        if (aPart > 0) j.fait(aPart + " animations du Shikotsumyaku, du Juken et des Uchiha, lues par le mod avec leurs os");
        j.fait(convertis + " animations réécrites sans squelette (" + c.images + " images, écart " + Math.round(c.ecart * 100) / 100.0 + "° au plus)");
        Map<String, Clip> secours = ClipsDeSecours.creer(propres::get);
        secours.forEach((f, clip) -> jar.texte(ANIMS + "provisoire_" + f + ".json", clip.json().toString()));
        ClipsDeSecours.NOMS.forEach((nom, f) -> liste.append(nom).append(" provisoire_").append(f).append(".json\n"));
        jar.texte(ANIMS + "liste.txt", liste.toString());
        j.fait(ClipsDeSecours.NOMS.size() + " animations tierces remplacées par " + secours.size() + " provisoires");
        propres.putAll(secours);
        for (var e : propres.entrySet()) {
            String d = c.defaut(e.getKey(), e.getValue());
            if (d != null) j.erreur("animation " + e.getKey() + " : " + d);
        }
    }

    private void fichiers(Jar jar, Journal j) {
        FICHIERS.forEach((raison, p) -> {
            List<String> l = jar.entrees.keySet().stream().filter(n -> n.startsWith(ASSETS) && p.matcher(n.substring(ASSETS.length())).matches()).toList();
            l.forEach(jar.entrees::remove);
            if (l.isEmpty()) j.alerte(raison + " : aucun fichier (déjà retirés ?)");
            else j.fait("retirés, " + l.size() + " " + raison);
        });
    }

    /** Icônes des deux styles dans la roue : le pack fabriqué au lancement les écrivait, elles entrent dans le jar. */
    private void objets(Jar jar) {
        String objet = """
                {"model": {"type": "minecraft:select", "property": "minecraft:display_context",
                  "cases": [{"when": ["gui", "ground", "fixed", "on_shelf"],
                    "model": {"type": "minecraft:model", "model": "%s:item/poings_icon"%s}}],
                  "fallback": {"type": "minecraft:empty"}}}
                """;
        jar.texte(ASSETS + "items/poings.json", objet.formatted(Noms.ESPACE, ""));
        jar.texte(ASSETS + "items/jambes.json", objet.formatted(Noms.ESPACE, ", \"tints\": [{\"type\": \"minecraft:constant\", \"value\": -26368}]"));
        jar.texte(ASSETS + "models/item/poings_icon.json",
                "{\"parent\": \"minecraft:item/generated\", \"textures\": {\"layer0\": \"minecraft:item/leather\"}}\n");
    }

    /** Les deux sons de mudra gardent leur nom, avec des enregistrements du mod. */
    private void sons(Jar jar, Journal j) {
        JsonObject o = JsonParser.parseString(jar.texte(ASSETS + "sounds.json")).getAsJsonObject();
        if (!o.has("mudra.signe") || !o.has("mudra.jutsu") || !o.has("katon.signe") || !o.has("futon.sceau")) {
            j.erreur("sounds.json : sons de mudra ou de remplacement introuvables");
            return;
        }
        for (String[] s : new String[][] {{"mudra.signe", "katon.signe", "Un mudra se forme"}, {"mudra.jutsu", "futon.sceau", "Un jutsu est lancé"}}) {
            JsonObject r = new JsonObject();
            r.add("sounds", o.getAsJsonObject(s[1]).get("sounds").deepCopy());
            r.addProperty("subtitle", s[2]);
            o.add(s[0], r);
        }
        // Un son dont tous les fichiers sont partis (style fermé, famille inconnue) : sa ligne part aussi.
        o.keySet().removeIf(k -> {
            JsonArray l = o.getAsJsonObject(k).getAsJsonArray("sounds");
            for (var x : l) {
                String nom = x.isJsonObject() ? x.getAsJsonObject().get("name").getAsString() : x.getAsString();
                if (!nom.startsWith(Noms.ESPACE + ":") || jar.a(ASSETS + "sounds/" + nom.substring(Noms.ESPACE.length() + 1) + ".ogg")) return false;
            }
            return true;
        });
        jar.texte(ASSETS + "sounds.json", o.toString());
        j.fait("sons de mudra : signes et sceau du mod à la place");
    }

    private void mixins(Jar jar, Journal j) {
        JsonObject o = JsonParser.parseString(jar.texte(MIXINS)).getAsJsonObject();
        JsonArray l = o.getAsJsonArray("client");
        int avant = l.size();
        l.remove(new com.google.gson.JsonPrimitive("PackRepositoryMixin"));
        if (l.size() != avant - 1) j.erreur("mixin du pack généré introuvable dans " + MIXINS);
        jar.texte(MIXINS, o.toString());
    }

    // ---- code ----

    private void client(Jar jar, Journal j) {
        ClassNode c = jar.classe(CLIENT);
        int rendus = 0, etincelles = 0;
        for (MethodNode m : c.methods) {
            for (AbstractInsnNode i : Code.chercher(m, x -> x instanceof InvokeDynamicInsnNode)) {
                boolean parti = false;
                for (Object a : ((InvokeDynamicInsnNode) i).bsmArgs) {
                    parti |= a instanceof Handle h && (h.getOwner().equals(TRAINEES) || h.getOwner().equals(ETINCELLES));
                }
                AbstractInsnNode avant = Code.precedente(i), apres = Code.suivante(i);
                if (!parti || avant.getOpcode() != GETSTATIC || !(apres instanceof MethodInsnNode r) || !r.name.equals("register") || !r.desc.endsWith(")V")) continue;
                for (AbstractInsnNode x : List.of(avant, i, apres)) m.instructions.remove(x);
                rendus++;
            }
            etincelles += jeter(m, ETINCELLES);
        }
        jar.ranger(c);
        RoueDesStyles.attendu(j, "traînées et étincelles dans MurasamaClient", rendus == 2 && etincelles == 1);
    }

    private void animation(Jar jar, Journal j) {
        ClassNode c = jar.classe(ANIM);
        int n = 0, muets = 0;
        for (MethodNode m : c.methods) {
            n += jeter(m, TRAINEES) + jeter(m, ETINCELLES) + jeter(m, EFN + "ClipsChaines");
            // Un serveur qui n'a pas le réglage peut demander un clip absent : rien à l'écran, et pas une ligne de journal par coup.
            if (m.name.equals("play")) for (AbstractInsnNode i : Code.chercher(m, x -> Code.appel(x, "org/slf4j/Logger", "warn"))) {
                ((MethodInsnNode) i).name = "debug";
                muets++;
            }
        }
        jar.ranger(c);
        RoueDesStyles.attendu(j, "traînées, étincelles et chaînes dans Anim", n == 4 && muets == 1);
    }

    /** Le fourreau du katana n'a plus de modèle : répondre « comme le tantō », dont le fourreau reste vide. */
    private void rendu(Jar jar, Journal j) {
        ClassNode c = jar.classe(Noms.C + "mixin/AvatarRendererMixin");
        int n = 0;
        for (MethodNode m : c.methods) for (AbstractInsnNode i : Code.chercher(m, x -> Code.appel(x, ANIM, "tanto"))) {
            m.instructions.insertBefore(i, new InsnNode(POP));
            m.instructions.set(i, new InsnNode(ICONST_1));
            n++;
        }
        jar.ranger(c);
        RoueDesStyles.attendu(j, "fourreau dans AvatarRendererMixin", n == 1);
    }

    /** Un style sans fichiers annoncé par le serveur vaut « hors combat » : pose de Minecraft, objet en main visible. */
    private void styles(Jar jar, Journal j) {
        ClassNode c = jar.classe(STYLES);
        MethodNode m = Code.methode(c, "set");
        boolean ok = m != null && m.desc.equals("(II)V");
        if (ok) m.instructions.insert(Code.suite(Code.entier(1), Code.statique(RoueDesStyles.DISPONIBLES, "style", "(I)I"), new VarInsnNode(ISTORE, 1)));
        jar.ranger(c);
        RoueDesStyles.attendu(j, "Styles.set", ok);
    }

    /** Retire les appels statiques sans résultat vers une classe partie : leurs arguments sont calculés, puis jetés. */
    private static int jeter(MethodNode m, String classe) {
        int n = 0;
        for (AbstractInsnNode i : Code.chercher(m, x -> x.getOpcode() == INVOKESTATIC && ((MethodInsnNode) x).owner.equals(classe)
                && ((MethodInsnNode) x).desc.endsWith(")V"))) {
            for (Type t : Type.getArgumentTypes(((MethodInsnNode) i).desc)) {
                m.instructions.insert(i, new InsnNode(t.getSize() == 2 ? POP2 : POP));
            }
            m.instructions.remove(i);
            n++;
        }
        return n;
    }
}

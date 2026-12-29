package fr.reborn.hud.audit;

import fr.reborn.hud.animation.MovementAnimations;
import fr.reborn.hud.audit.ModelesDebug.Faux;
import fr.reborn.hud.modele.ModelesClient;
import fr.reborn.hud.skin.RebornSkins;
import fr.reborn.hud.skin.SkinSpec;
import io.github.kosmx.emotes.main.mixinFunctions.IPlayerEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Contrôle de <b>tous</b> les objets du pack (partie {@code planches} de {@link ModelesDebug}) et images à montrer (partie
 * {@code vitrine}). La liste vient d'un fichier, {@code REBORN_MODELES_LISTE} : une ligne « famille id » par objet, écrite par
 * {@code tools/modeles/liste.py} d'après les fichiers Nexo. Chaque objet passe en case ; les armes en main (de face, à la première
 * personne), à l'étui et au dos ; les masques et les tenues sur un joueur ; les armures sur le corps ; le reste posé et en main.
 */
final class ModelesPlanches {

    private static final int RANG = 5;
    private static final double ECART = 1.9;
    private static final Map<String, List<String>> LISTE = new LinkedHashMap<>();
    private static final String[][] TETES = {
        {"Cheveux_LongsRaides", "14110F"}, {"Cheveux_LongsRaides", "3A2416"}, {"Cheveux_Ebouriffe", "D8D8DC"}, {"Cheveux_Epi", "A9ADB4"}, {"Cheveux_Court", "3A2416"}};

    private ModelesPlanches() {}

    static void tout() {
        lire();
        studio();
        for (String famille : LISTE.keySet()) cases(famille);
        for (List<String> l : pages("armes", RANG)) {
            String n = "armes_" + LISTE.get("armes").indexOf(l.get(0)) / RANG;
            rang(l, -35, null, (f, id) -> f.setItemSlot(EquipmentSlot.MAINHAND, ModelesDebug.objet(id)));
            ModelesDebug.photo(n + "_main");
            rang(l, 150, null, (f, id) -> ModelesDebug.porter(f.getUUID(), "ARME", id));
            ModelesDebug.photo(n + "_etui");
            tourner(70);
            ModelesDebug.photo(n + "_etui_cote");
            rang(l, 150, null, (f, id) -> ModelesDebug.porter(f.getUUID(), "DOS", id, "ARMURE", "armure_madara_noire"));
            ModelesDebug.photo(n + "_dos_armure");
        }
        for (String famille : new String[] {"masques", "existants", "tenues"}) {
            for (List<String> l : pages(famille, RANG)) {
                String n = famille + "_" + LISTE.get(famille).indexOf(l.get(0)) / RANG;
                rang(l, 25, null, (f, id) -> ModelesDebug.porter(f.getUUID(), emplacement(id), id));
                ModelesDebug.photo(n + "_face");
                tourner(155);
                ModelesDebug.photo(n + "_dos");
                rang(l, -35, null, (f, id) -> f.setItemSlot(EquipmentSlot.MAINHAND, ModelesDebug.objet(id)));
                ModelesDebug.photo(n + "_main");
            }
        }
        for (String famille : new String[] {"sceaux", "decoration", "soins"}) {
            for (List<String> l : pages(famille, RANG)) {
                String n = famille + "_" + LISTE.get(famille).indexOf(l.get(0)) / RANG;
                rang(l, -35, null, (f, id) -> f.setItemSlot(EquipmentSlot.MAINHAND, ModelesDebug.objet(id)));
                ModelesDebug.photo(n + "_main");
                poses(l);
                ModelesDebug.photo(n + "_pose");
                retirer();
            }
        }
        couleurs();
        premiere();
    }

    /** Les armures, toutes, cinq par cinq, de face puis de dos. */
    private static void couleurs() {
        for (List<String> l : pages("armures", RANG)) {
            String n = String.format("armures_%02d", LISTE.get("armures").indexOf(l.get(0)) / RANG);
            rang(l, 30, null, (f, id) -> ModelesDebug.porter(f.getUUID(), "ARMURE", id));
            ModelesDebug.photo(n + "_face");
            tourner(150);
            ModelesDebug.photo(n + "_dos");
        }
    }

    /** Chaque arme dans ma main, à la première personne. */
    private static void premiere() {
        ModelesDebug.BANC.pas(null, mc -> {
            ModelesDebug.vider(mc);
            ModelesDebug.mains = true;
            mc.options.fov().set(70);
        });
        ModelesDebug.camera(0, 1.62, 0, 0);
        List<String> l = new ArrayList<>(LISTE.getOrDefault("armes", List.of()));
        for (String f : new String[] {"masques", "tenues", "sceaux", "decoration", "soins"}) l.addAll(LISTE.getOrDefault(f, List.of()));
        for (String id : l) {
            ModelesDebug.BANC.pas(null, mc -> mc.player.getInventory().setItem(mc.player.getInventory().getSelectedSlot(), ModelesDebug.objet(id)));
            textures(8);
            ModelesDebug.photo("moi_" + id);
        }
        ModelesDebug.BANC.pas(null, mc -> {
            mc.player.getInventory().setItem(mc.player.getInventory().getSelectedSlot(), ItemStack.EMPTY);
            ModelesDebug.mains = false;
            mc.options.fov().set(30);
        });
    }

    /* ================================================================ images à montrer */

    private static final List<String> CINQ = List.of("armure_madara_noire", "armure_hashirama_noire", "armure_tobirama_noire", "armure_kakashi_tenue", "armure_konoha_tenue");

    static void vitrine() {
        if (LISTE.isEmpty()) lire();
        studio();
        for (Object[] v : new Object[][] {{"1_face", 20f}, {"2_dos", 160f}, {"3_profil", 90f}}) {
            rang(CINQ, (float) v[1], null, (f, id) -> ModelesDebug.porter(f.getUUID(), "ARMURE", id));
            ModelesDebug.photo("vitrine_" + v[0]);
        }
        rang(CINQ, 40, f -> { f.setPose(Pose.CROUCHING); f.setShiftKeyDown(true); }, (f, id) -> ModelesDebug.porter(f.getUUID(), "ARMURE", id));
        ModelesDebug.photo("vitrine_4_accroupi");
        for (Object[] a : new Object[][] {{"5_garde", "block.json", 12, 35f}, {"6_coup", "strike1.emotecraft", 7, 35f}, {"7_coup_lourd", "heavy_punch.emotecraft", 9, 50f},
            {"8_meditation", "meditation.json", 30, 30f}}) {
            rang(CINQ, (float) a[3], null, (f, id) -> ModelesDebug.porter(f.getUUID(), "ARMURE", id));
            ModelesDebug.BANC.pas(null, mc -> {
                var anim = MovementAnimations.INSTANCE.asset((String) a[1]);
                if (anim != null) for (Faux f : ModelesDebug.JOUEURS) ((IPlayerEntity) (Object) f).emotecraft$playEmote(anim, 0f, true);
            });
            ModelesDebug.BANC.attendre((int) a[2]);
            ModelesDebug.photo("vitrine_" + a[0]);
        }
        for (Object[] c : new Object[][] {{"9_course", 60f, 0.27, false}, {"9_ninja", 60f, 0.4, true}}) {
            double vx = -Math.sin(Math.toRadians((float) c[1])) * (double) c[2], vz = Math.cos(Math.toRadians((float) c[1])) * (double) c[2];
            int ticks = 26;
            ModelesDebug.camera(0, 1.1, 9.2, 0);
            ModelesDebug.BANC.pas(null, mc -> {
                ModelesDebug.vider(mc);
                for (int i = 0; i < CINQ.size(); i++) {
                    Faux f = ModelesDebug.ajouter(mc, "Vitrine" + i, CINQ.get(i), ModelesDebug.x0 + (i - 2) * ECART - vx * ticks, ModelesDebug.z0 - vz * ticks, (float) c[1]);
                    habiller(f, i);
                    f.vx = vx;
                    f.vz = vz;
                    f.setSprinting(true);
                }
            });
            ModelesDebug.BANC.etape(null, (mc, t) -> {
                if ((boolean) c[3]) for (Faux f : ModelesDebug.JOUEURS) MovementAnimations.INSTANCE.onRemoteState(f.getUUID(), (byte) 3, (byte) 0);
                mc.particleEngine.clearParticles();
                if (t < ticks - 1) return false;
                ModelesDebug.photoIci(mc, "vitrine_" + c[0]);
                return true;
            });
            ModelesDebug.BANC.attendre(2);
        }
        ModelesDebug.camera(0, 1.62, 4.2, 0);
        List<String> tetes = new ArrayList<>(LISTE.getOrDefault("masques", List.of()));
        tetes.addAll(LISTE.getOrDefault("existants", List.of()));
        tetes.add("marque_hyuga");
        for (int i = 0; i < tetes.size(); i += RANG) {
            List<String> l = tetes.subList(i, Math.min(tetes.size(), i + RANG));
            rang(l, 25, null, (f, id) -> ModelesDebug.porter(f.getUUID(), emplacement(id), id), 0.85);
            ModelesDebug.photo("vitrine_masques_" + i / RANG);
        }
        ModelesDebug.camera(0, 1.1, 9.2, 0);
    }

    /* ================================================================ outils */

    private interface Geste { void sur(Faux f, String id); }

    private static void lire() {
        LISTE.clear();
        try {
            for (String s : Files.readAllLines(Path.of(BancMonde.env("REBORN_MODELES_LISTE", "modeles_liste.txt")), StandardCharsets.UTF_8)) {
                String[] a = s.strip().split("\\s+");
                if (a.length == 2) LISTE.computeIfAbsent(a[0], k -> new ArrayList<>()).add(a[1]);
            }
        } catch (IOException e) {
            ModelesDebug.BANC.log.warn("ÉCHEC : liste des objets illisible : {}", e.toString());
        }
    }

    private static List<List<String>> pages(String famille, int n) {
        List<String> l = LISTE.getOrDefault(famille, List.of());
        List<List<String>> r = new ArrayList<>();
        for (int i = 0; i < l.size(); i += n) r.add(l.subList(i, Math.min(l.size(), i + n)));
        return r;
    }

    private static String emplacement(String id) {
        return id.startsWith("cape") ? "MANTEAU" : id.startsWith("collier") ? "HAUT" : id.startsWith("masque") ? "MASQUE" : "BANDEAU";
    }

    /** Un mur uni derrière la rangée : on ne juge que l'objet. */
    private static void studio() {
        ModelesDebug.BANC.pas(null, mc -> BancMonde.cmd(mc, "fill %.0f 200 %.0f %.0f 212 %.0f minecraft:light_gray_concrete",
            ModelesDebug.x0 - 24, ModelesDebug.z0 - 14, ModelesDebug.x0 + 24, ModelesDebug.z0 - 14));
        ModelesDebug.camera(0, 1.1, 9.2, 0);
        ModelesDebug.BANC.attendre(20);
    }

    private static void habiller(Faux f, int i) {
        SkinSpec s = new SkinSpec();
        s.hairId = TETES[i % TETES.length][0];
        s.hairColor = 0xFF000000 | Integer.parseInt(TETES[i % TETES.length][1], 16);
        s.skinColor = 0xFFE2B08A;
        s.eyeColor = s.eyeColorRight = 0xFF2E2014;
        s.outfitId = "tenueh46";
        RebornSkins.applySpec(f.getUUID(), s);
    }

    private static void rang(List<String> ids, float cap, Consumer<Faux> reglage, Geste pose) { rang(ids, cap, reglage, pose, ECART); }

    private static void rang(List<String> ids, float cap, Consumer<Faux> reglage, Geste pose, double ecart) {
        ModelesDebug.BANC.pas(null, mc -> {
            ModelesDebug.vider(mc);
            for (int i = 0; i < ids.size(); i++) {
                Faux f = ModelesDebug.ajouter(mc, "Vitrine" + i, null, ModelesDebug.x0 + (i - (RANG - 1) / 2.0) * ecart, ModelesDebug.z0, cap);
                habiller(f, i);
                if (reglage != null) reglage.accept(f);
                pose.sur(f, ids.get(i));
            }
        });
        textures(8);
    }

    private static void tourner(float cap) {
        ModelesDebug.BANC.pas(null, mc -> ModelesDebug.JOUEURS.forEach(f -> {
            f.cap = cap;
            f.tourner();
        }));
        ModelesDebug.BANC.attendre(4);
    }

    private static void textures(int ticks) {
        ModelesDebug.BANC.attendre(4);
        ModelesDebug.BANC.jusqua("textures", 400, mc -> !ModelesClient.enAttente());
        ModelesDebug.BANC.attendre(ticks);
    }

    /** Posés sur la dalle comme les meubles de Nexo : objet affiché, contexte NONE, au centre du bloc. */
    private static void poses(List<String> ids) {
        ModelesDebug.BANC.pas(null, mc -> {
            ModelesDebug.vider(mc);
            for (int i = 0; i < ids.size(); i++) {
                BancMonde.cmd(mc, "summon item_display %.2f %.2f %.2f {Tags:[\"banc\"],item_display:\"none\",item:{id:\"minecraft:paper\",count:1,components:{\"minecraft:item_model\":\"reborn:%s\"}}}",
                    ModelesDebug.x0 + (i - (RANG - 1) / 2.0) * ECART, ModelesDebug.y0 + 0.5, ModelesDebug.z0 + 2, ids.get(i));
            }
        });
        ModelesDebug.camera(0, 2.6, 8.2, 16);
        textures(12);
    }

    private static void retirer() {
        ModelesDebug.BANC.pas(null, mc -> BancMonde.cmd(mc, "kill @e[tag=banc]"));
        ModelesDebug.camera(0, 1.1, 9.2, 0);
    }

    /** Les icônes d'une famille, en grand, avec leur nom de code. */
    private static void cases(String famille) {
        int page = 0;
        for (List<String> l : pages(famille, 40)) {
            ModelesDebug.BANC.pas(null, mc -> mc.setScreenAndShow(new Cases(l)));
            textures(8);
            ModelesDebug.photo("cases_" + famille + "_" + page++);
        }
        ModelesDebug.BANC.pas(null, mc -> mc.setScreenAndShow(null));
    }

    private static final class Cases extends Screen {
        private final List<String> ids;
        private final List<ItemStack> objets = new ArrayList<>();

        Cases(List<String> ids) {
            super(Component.literal("Cases"));
            this.ids = ids;
            for (String id : ids) objets.add(ModelesDebug.objet(id));
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int sourisX, int sourisY, float partiel) {
            g.fill(0, 0, width, height, 0xFF23262E);
            float pas = Math.min(width / 8f, height / 5f), taille = pas * 0.78f / 16;
            for (int i = 0; i < ids.size(); i++) {
                float x = (width - pas * 8) / 2 + i % 8 * pas, y = i / 8 * pas;
                g.pose().pushMatrix();
                g.pose().translate(x + pas * 0.11f, y + 2);
                g.pose().scale(taille, taille);
                g.item(objets.get(i), 0, 0);
                g.pose().popMatrix();
                g.pose().pushMatrix();
                g.pose().translate(x + 2, y + pas - 8);
                g.pose().scale(0.6f, 0.6f);
                g.text(font, ids.get(i), 0, 0, 0xFFE8E2D4);
                g.pose().popMatrix();
            }
        }
    }
}

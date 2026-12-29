package fr.reborn.hud.audit;

import com.mojang.authlib.GameProfile;
import com.zigythebird.bendable_cuboids.api.BendableCube;
import com.zigythebird.bendable_cuboids.api.BendableModelPart;
import fr.reborn.hud.animation.MovementAnimations;
import fr.reborn.hud.cosmetic.CosmeticFeatureRenderer;
import fr.reborn.hud.cosmetic.RemoteCosmetics;
import fr.reborn.hud.menu.inventory.CosmeticSlot;
import fr.reborn.hud.menu.inventory.InventoryData;
import fr.reborn.hud.menu.inventory.SlotItem;
import fr.reborn.hud.mixin.HudAccessor;
import fr.reborn.hud.modele.ModelesClient;
import fr.reborn.hud.skin.RebornSkins;
import io.github.kosmx.emotes.main.mixinFunctions.IPlayerEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.ClientAsset;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Banc des modèles et armures du pack ({@code fr.reborn.hud.modele}), <b>inactif en production</b> : ne fait rien sans
 * {@code REBORN_MODELES_DEBUG}. Des joueurs factices, chacun avec une armure, prennent les vraies poses et animations du jeu
 * et sont photographiés côte à côte ({@code run/screenshots/modeles/}). Demande un pack de ressources qui contient les modèles
 * et deux skins d'essai ({@code reborn-banc:entity/large} et {@code mince}), à seconde couche vert vif : elle ne doit jamais se voir.
 *
 * <ul>
 *   <li>{@code REBORN_MODELES_DEBUG} : {@code 1} (tout) ou une liste parmi {@code poses, mouvement, animations, plis, moi, objets,
 *       foule, mesure, planches, vitrine} (ces deux-là : {@link ModelesPlanches}) ;</li>
 *   <li>{@code REBORN_MODELES_ARMURES} : identifiants à montrer, séparés par des virgules ;</li>
 *   <li>{@code REBORN_MODELES_MINCE=1} : carrure fine ; {@code REBORN_MODELES_NOM} : préfixe des images.</li>
 * </ul>
 */
public final class ModelesDebug {

    private static final String QUOI = BancMonde.env("REBORN_MODELES_DEBUG", "");
    private static final String[] ARMURES = BancMonde.env("REBORN_MODELES_ARMURES",
        "armure_madara_noire,armure_hashirama_noire,armure_tobirama_noire,armure_kakashi_tenue,armure_konoha_tenue").split("[ ,]+");
    private static final boolean MINCE = BancMixins.pose("REBORN_MODELES_MINCE");
    private static final String NOM = BancMonde.env("REBORN_MODELES_NOM", MINCE ? "mince_" : "");
    private static final double PAS = 1.75;

    static final BancEtapes BANC = new BancEtapes("modeles-banc");
    private static final BancMonde MONDE = new BancMonde(BANC, null, "Banc Modeles");
    static final List<Faux> JOUEURS = new ArrayList<>();
    /** Pose imposée après les animations, par numéro d'entité ({@code ModeleBancMixin}). */
    private static Consumer<PlayerModel> imposee;
    static double x0, y0, z0;
    private static int prochain = -900_000;
    /** Le jeu ne dessine les bras à la première personne que si l'interface est affichée. */
    static boolean mains;

    private ModelesDebug() {}

    public static void init() {
        if (!BancMixins.pose("REBORN_MODELES_DEBUG")) return;
        MONDE.ouvrir(1920, 1080, 6, null, () -> { });
        BANC.chaqueTick = mc -> {
            MONDE.tenir(mc);
            if (mc.gui != null) ((HudAccessor) (Object) mc.gui.hud).reborn$setHidden(!mains);
        };
        BANC.pas("plateau", mc -> {
            x0 = Math.floor(MONDE.x);
            y0 = 200;
            z0 = Math.floor(MONDE.z);
            BancMonde.cmd(mc, "fill %.0f 199 %.0f %.0f 199 %.0f minecraft:light_gray_concrete", x0 - 24, z0 - 24, x0 + 24, z0 + 24);
            mc.options.fov().set(30);
            InventoryData.clear();
        });
        camera(0, 1.1, 9.2, 0);
        MONDE.terrain(40);
        if (joue("poses")) poses();
        if (joue("mouvement")) mouvement();
        if (joue("animations")) animations();
        if (joue("plis")) plis();
        if (joue("objets")) objets();
        if (joue("moi")) moi();
        if (joue("foule")) foule();
        if (joue("mesure")) mesure();
        if (joue("planches")) ModelesPlanches.tout();
        if (joue("vitrine")) ModelesPlanches.vitrine();
        BANC.pas("fin", mc -> {
            vider(mc);
            MONDE.rendre(mc);
        });
        BANC.attendre(10);
        BANC.pas(null, Minecraft::stop);
        BANC.demarrer();
    }

    private static boolean joue(String partie) { return QUOI.equals("1") || List.of(QUOI.split("[ ,]+")).contains(partie); }

    /* ================================================================ joueurs factices */

    /** Un autre joueur, tenu par le banc : place, cap et allure à chaque tick ; le reste est au jeu et au mod. */
    static final class Faux extends RemotePlayer {
        final PlayerSkin skin;
        double px, py, pz, vx, vz;
        float cap, tete, regard;
        boolean assis, brille;

        Faux(ClientLevel monde, String nom, boolean mince) {
            super(monde, new GameProfile(UUID.nameUUIDFromBytes(("banc" + nom).getBytes()), nom));
            skin = PlayerSkin.insecure(new ClientAsset.ResourceTexture(Identifier.fromNamespaceAndPath("reborn-banc", "entity/" + (mince ? "mince" : "large"))),
                null, null, mince ? PlayerModelType.SLIM : PlayerModelType.WIDE);
            setId(prochain--);
        }

        /** Une apparence du mod posée sur ce joueur passe devant le skin d'essai. */
        @Override public PlayerSkin getSkin() { return RebornSkins.hasOverride(getUUID()) ? super.getSkin() : skin; }
        @Override public boolean isModelPartShown(PlayerModelPart p) { return true; }
        @Override public boolean isPassenger() { return assis; }
        @Override public boolean isCurrentlyGlowing() { return brille; }
        @Override public boolean shouldShowName() { return false; }

        @Override
        public void aiStep() {
            super.aiStep();
            px += vx;
            pz += vz;
            setPos(px, py, pz);
            setDeltaMovement(vx, 0, vz);
            setOnGround(true);
        }

        @Override
        public void tick() {
            super.tick();
            setYRot(cap);
            setYBodyRot(cap);
            setYHeadRot(cap + tete);
            setXRot(regard);
        }

        void place(double x, double y, double z, float cap) {
            px = x;
            py = y;
            pz = z;
            this.cap = cap;
            setPos(x, y, z);
            tourner();
        }

        /** Tout de suite, sans attendre un tick : le jeu ne fait pas vivre un passager. */
        void tourner() {
            setYRot(cap);
            setOldPosAndRot();
            yBodyRot = yBodyRotO = cap;
            yHeadRot = yHeadRotO = cap + tete;
        }
    }

    static void porter(UUID qui, String... slots) {
        StringBuilder s = new StringBuilder(qui + "\n{");
        for (int i = 0; i < slots.length; i += 2) {
            s.append(i == 0 ? "" : ",").append('"').append(slots[i]).append("\":{\"mat\":\"minecraft:paper\",\"model\":\"reborn:").append(slots[i + 1]).append("\"}");
        }
        RemoteCosmetics.apply(s.append('}').toString());
    }

    static void vider(Minecraft mc) {
        for (Faux f : JOUEURS) if (mc.level != null) mc.level.removeEntity(f.getId(), Entity.RemovalReason.DISCARDED);
        JOUEURS.clear();
        imposee = null;
    }

    static Faux ajouter(Minecraft mc, String nom, String armure, double x, double z, float cap) {
        Faux f = new Faux(mc.level, nom, MINCE);
        f.place(x, y0, z, cap);
        mc.level.addEntity(f);
        JOUEURS.add(f);
        if (armure != null) porter(f.getUUID(), "ARMURE", armure);
        else porter(f.getUUID());
        return f;
    }

    /** Une rangée neuve, une armure par joueur, face à la caméra ({@code cap} 0). */
    private static void rangee(float cap, Consumer<Faux> reglage) {
        BANC.pas(null, mc -> {
            vider(mc);
            for (int i = 0; i < ARMURES.length; i++) {
                Faux f = ajouter(mc, "Banc" + i, ARMURES[i], x0 + (i - (ARMURES.length - 1) / 2.0) * -PAS, z0, cap);
                if (reglage != null) reglage.accept(f);
            }
        });
        BANC.attendre(4);
        BANC.jusqua("textures", 400, mc -> !ModelesClient.enAttente());
    }

    private static void tous(Consumer<Faux> a) {
        BANC.pas(null, mc -> JOUEURS.forEach(f -> {
            a.accept(f);
            f.tourner();
        }));
    }

    /** Caméra devant la rangée : décalage, hauteur, recul, inclinaison. */
    static void camera(double dx, double dy, double recul, float bas) { camera(dx, dy, recul, 180, bas); }

    static void camera(double dx, double dy, double dz, float cap, float bas) {
        BANC.pas(null, mc -> {
            double yeux = mc.player.getEyeHeight();
            MONDE.placer(mc, x0 + dx, y0 + dy - yeux, z0 + dz, cap, bas);
            mc.player.setPos(x0 + dx, y0 + dy - yeux, z0 + dz);
            mc.player.setOldPosAndRot();
            mc.player.yBodyRot = mc.player.yBodyRotO = mc.player.getYRot();   // sinon le corps garde jusqu'à 50° de retard sur le regard
        });
        BANC.attendre(4);
    }

    static void photoIci(Minecraft mc, String nom) { BANC.capture(mc, "modeles", NOM + nom); }

    static void photo(String nom) {
        BANC.pas(null, mc -> BANC.capture(mc, "modeles", NOM + nom));
        BANC.attendre(2);
    }

    /* ================================================================ poses du jeu */

    private static void poses() {
        camera(0, 1.1, 9.2, 0);
        rangee(0, null);
        BANC.attendre(10);
        photo("debout_1_face");
        for (Object[] v : new Object[][]{{"debout_2_trois_quarts", 40f}, {"debout_3_profil", 90f}, {"debout_4_dos_trois_quarts", 145f}, {"debout_5_dos", 180f}}) {
            tous(f -> f.cap = (float) v[1]);
            BANC.attendre(4);
            photo((String) v[0]);
        }
        tous(f -> f.cap = 40);
        camera(0, 4.2, 8.2, 24);
        photo("debout_6_dessus");
        camera(0, 0.25, 9, -8);
        photo("debout_7_dessous");
        camera(0, 0.9, 9.2, 0);
        rangee(35, f -> { f.setPose(Pose.CROUCHING); f.setShiftKeyDown(true); });
        BANC.attendre(10);
        photo("accroupi_1_trois_quarts");
        tous(f -> f.cap = 90);
        BANC.attendre(4);
        photo("accroupi_2_profil");
        tous(f -> f.cap = 150);
        BANC.attendre(4);
        photo("accroupi_3_dos");
        rangee(35, f -> { f.assis = true; f.py += 0.1; });
        BANC.attendre(10);
        photo("assis_1_trois_quarts");
        tous(f -> f.cap = 90);
        BANC.attendre(4);
        photo("assis_2_profil");
        tous(f -> f.cap = 160);
        BANC.attendre(4);
        photo("assis_3_dos");
        tous(f -> f.cap = 20);
        camera(0, 3.4, 7.6, 22);
        photo("assis_4_dessus");
        camera(0, 0.9, 9.2, 0);
        rangee(90, f -> { f.setPose(Pose.SWIMMING); f.setSwimming(true); f.py += 0.6; });
        BANC.attendre(20);
        photo("nage_1_profil");
        tous(f -> f.cap = 40);
        BANC.attendre(4);
        photo("nage_2_trois_quarts");
        rangee(0, f -> { f.setPose(Pose.SLEEPING); f.py += 0.2; });
        camera(0, 3.6, 7.4, 25);
        BANC.attendre(6);
        photo("allonge");
    }

    private static void mouvement() {
        double marche = 0.13, course = 0.27;
        for (int phase = 0; phase < 2; phase++) {
            marcher("marche_" + (phase + 1) + "_profil", 90, marche, 24 + phase * 5, f -> { });
            marcher("marche_" + (phase + 1) + "_trois_quarts", 30, marche, 24 + phase * 5, f -> { });
            marcher("course_" + (phase + 1) + "_profil", 90, course, 24 + phase * 3, f -> f.setSprinting(true));
            marcher("course_" + (phase + 1) + "_trois_quarts", 30, course, 24 + phase * 3, f -> f.setSprinting(true));
        }
        marcher("ninja_1_profil", 90, 0.4, 26, f -> f.setSprinting(true));
        marcher("ninja_2_trois_quarts", 30, 0.4, 26, f -> f.setSprinting(true));
        marcher("ninja_3_dos", 150, 0.4, 28, f -> f.setSprinting(true));
        marcher("accroupi_marche_profil", 90, 0.07, 25, f -> { f.setPose(Pose.CROUCHING); f.setShiftKeyDown(true); });
        marcher("accroupi_marche_trois_quarts", 30, 0.07, 30, f -> { f.setPose(Pose.CROUCHING); f.setShiftKeyDown(true); });
    }

    /** La rangée part en arrière et passe devant la caméra au moment de la photo, vraies animations en cours. */
    private static void marcher(String nom, float cap, double vitesse, int ticks, Consumer<Faux> reglage) {
        double vx = -Math.sin(Math.toRadians(cap)) * vitesse, vz = Math.cos(Math.toRadians(cap)) * vitesse;
        BANC.pas(null, mc -> mc.particleEngine.clearParticles());
        camera(0, 1.1, 9.2, 0);
        BANC.pas(nom, mc -> {
            vider(mc);
            for (int i = 0; i < ARMURES.length; i++) {
                Faux f = ajouter(mc, "Banc" + i, ARMURES[i], x0 + (i - (ARMURES.length - 1) / 2.0) * -PAS - vx * ticks, z0 - vz * ticks, cap);
                f.vx = vx;
                f.vz = vz;
                reglage.accept(f);
            }
        });
        BANC.etape(null, (mc, t) -> {
            if (nom.startsWith("ninja")) for (Faux f : JOUEURS) MovementAnimations.INSTANCE.onRemoteState(f.getUUID(), (byte) 3, (byte) 0);
            if (t < ticks - 1) return false;
            BANC.capture(mc, "modeles", NOM + nom);
            return true;
        });
        BANC.attendre(2);
    }

    /* ================================================================ animations du mod */

    private static void animations() {
        camera(0, 1.1, 9.2, 0);
        for (Object[] a : new Object[][]{{"meditation", "meditation.json", 30}, {"assis_sol", "idle_sit.emotecraft", 30}, {"bras_croises", "scene_crossed.json", 30},
            {"coup_1", "strike1.emotecraft", 7}, {"coup_2", "strike2.emotecraft", 8}, {"coup_lourd", "heavy_punch.emotecraft", 9}, {"garde", "block.json", 12},
            {"mudra", "mudra_chakratest.json", 14}}) {
            for (float cap : new float[]{30, 90}) {
                rangee(cap, null);
                BANC.pas(null, mc -> {
                    var anim = MovementAnimations.INSTANCE.asset((String) a[1]);
                    if (anim != null) for (Faux f : JOUEURS) ((IPlayerEntity) (Object) f).emotecraft$playEmote(anim, 0f, true);
                });
                BANC.attendre((int) a[2]);
                photo("anim_" + a[0] + (cap == 90 ? "_profil" : "_trois_quarts"));
            }
        }
        rangee(40, null);
        tous(f -> f.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false));
        BANC.attendre(2);
        photo("coup_du_jeu");
    }

    /* ================================================================ pliures et bras imposés */

    /** Appelé après les animations de chaque joueur ({@code ModeleBancMixin}). */
    public static void apresAnimation(PlayerModel modele, AvatarRenderState etat) {
        if (imposee != null && etat.id <= -900_000 + 1 && etat.id > -950_000) imposee.accept(modele);
    }

    private static void plier(ModelPart membre, ModelPart couche, float angle) {
        for (ModelPart p : new ModelPart[]{membre, couche}) {
            BendableCube c = ((BendableModelPart) (Object) p).bc$getCuboid(0);
            if (c != null) c.applyBend(angle);
        }
    }

    private static void plis() {
        Map<String, Consumer<PlayerModel>> poses = new java.util.LinkedHashMap<>();
        for (int d : new int[]{45, 90, 130}) {
            float a = (float) Math.toRadians(d);
            poses.put("coudes_" + d, m -> {
                m.rightArm.xRot = m.leftArm.xRot = -0.5f;
                plier(m.rightArm, m.rightSleeve, a);
                plier(m.leftArm, m.leftSleeve, a);
            });
            poses.put("genoux_" + d, m -> {
                m.rightLeg.xRot = m.leftLeg.xRot = -a / 2;
                plier(m.rightLeg, m.rightPants, a);
                plier(m.leftLeg, m.leftPants, a);
            });
        }
        poses.put("buste_35", m -> plier(m.body, m.jacket, (float) Math.toRadians(35)));
        poses.put("bras_devant", m -> m.rightArm.xRot = m.leftArm.xRot = (float) Math.toRadians(-90));
        poses.put("bras_leve", m -> m.rightArm.xRot = (float) Math.toRadians(-175));
        poses.put("bras_en_croix", m -> { m.rightArm.zRot = (float) Math.toRadians(90); m.leftArm.zRot = (float) Math.toRadians(-90); });
        poses.put("bras_en_v", m -> { m.rightArm.zRot = (float) Math.toRadians(140); m.leftArm.zRot = (float) Math.toRadians(-140); });
        poses.put("grand_ecart", m -> { m.rightLeg.xRot = (float) Math.toRadians(-75); m.leftLeg.xRot = (float) Math.toRadians(60); });
        poses.forEach((nom, pose) -> {
            camera(0, 1.1, 9.2, 0);
            rangee(35, null);
            BANC.pas(null, mc -> imposee = pose);
            BANC.attendre(12);
            photo("pli_" + nom + "_trois_quarts");
            tous(f -> f.cap = nom.startsWith("bras") ? 180 : 90);
            BANC.attendre(12);
            photo("pli_" + nom + (nom.startsWith("bras") ? "_dos" : "_profil"));
        });
        BANC.pas(null, mc -> imposee = null);
    }

    /* ================================================================ objets, première personne, foule, mesure */

    static ItemStack objet(String id) {
        ItemStack s = new ItemStack(Items.PAPER);
        s.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath("reborn", id));
        return s;
    }

    private static final String[][] TENUS = {{"katana_classique", "raijin"}, {"kusanagi_sasuke", "eventail_temari"}, {"bashosen", "lames_asuma"},
        {"kusarigama", "kokinjo"}, {"lance_marlin", "raijin_foudre"}};

    private static void objets() {
        camera(0, 1.1, 9.2, 0);
        rangee(30, null);
        BANC.pas(null, mc -> {
            for (int i = 0; i < JOUEURS.size(); i++) {
                JOUEURS.get(i).setItemSlot(EquipmentSlot.MAINHAND, objet(TENUS[i % 5][0]));
                JOUEURS.get(i).setItemSlot(EquipmentSlot.OFFHAND, objet(TENUS[i % 5][1]));
            }
        });
        BANC.attendre(4);
        BANC.jusqua("textures", 400, mc -> !ModelesClient.enAttente());
        BANC.attendre(4);
        photo("objets_1_en_main");
        tous(f -> f.brille = true);
        BANC.attendre(4);
        photo("objets_1b_contour");
        String[][] portes = {{"ARME", "katana_classique", "DOS", "eventail_temari"}, {"ARME", "kusanagi_sasuke", "MASQUE", "masque_anbu_felin"},
            {"DOS", "bashosen", "ARME", "tanto_classique"}, {"DOS", "kusanagi_orochimaru", "MASQUE", "masque_kitsune"}, {"DOS", "cape_des_cimes", "ARME", "lames_asuma"}};
        for (int avec = 0; avec < 2; avec++) {
            int k = avec;
            rangee(150, null);
            BANC.pas(null, mc -> {
                for (int i = 0; i < JOUEURS.size(); i++) {
                    String[] p = portes[i % 5];
                    if (k == 0) porter(JOUEURS.get(i).getUUID(), p);
                    else porter(JOUEURS.get(i).getUUID(), "ARMURE", ARMURES[i], p[0], p[1], p[2], p[3]);
                }
            });
            BANC.attendre(6);
            BANC.jusqua("textures", 400, mc -> !ModelesClient.enAttente());
            BANC.attendre(4);
            photo(k == 0 ? "objets_2_portes_sans_armure" : "objets_3_portes_avec_armure");
            tous(f -> f.cap = 60);
            BANC.attendre(4);
            photo(k == 0 ? "objets_2b_portes_cote" : "objets_3b_portes_cote_avec_armure");
        }
        BANC.pas("cadres et sol", mc -> {
            vider(mc);
            for (int i = 0; i < 5; i++) {
                for (int j = 0; j < 2; j++) {
                    BancMonde.cmd(mc, "setblock %.0f %.0f %.0f minecraft:white_concrete", x0 + 2 * i - 4, y0 + 1 + j, z0 - 1);
                    BancMonde.cmd(mc, "summon item_frame %.0f %.0f %.0f {Facing:3b,Tags:[\"banc\"],Item:{id:\"minecraft:paper\",count:1,components:{\"minecraft:item_model\":\"reborn:%s\"}}}",
                        x0 + 2 * i - 4, y0 + 1 + j, z0, TENUS[i][j]);
                }
                BancMonde.cmd(mc, "summon item %.1f %.0f %.1f {PickupDelay:32767,Age:-32768,Tags:[\"banc\"],Item:{id:\"minecraft:paper\",count:1,components:{\"minecraft:item_model\":\"reborn:%s\"}}}",
                    x0 + 2 * i - 3.5, y0, z0 + 2.5, i == 4 ? "armure_madara_noire" : TENUS[i][0]);
            }
            // un meuble de Nexo : objet affiché, sans contexte
            BancMonde.cmd(mc, "summon item_display %.1f %.1f %.1f {Tags:[\"banc\"],item_display:\"none\",item:{id:\"minecraft:paper\",count:1,components:{\"minecraft:item_model\":\"reborn:presentoir_kitsune\"}}}",
                x0 + 5.5, y0 + 0.5, z0 + 1.5);
        });
        BANC.attendre(10);
        BANC.jusqua("textures", 400, mc -> !ModelesClient.enAttente());
        camera(0, 1.8, 8.6, 6);
        BANC.attendre(20);
        photo("objets_4_cadres_et_sol");
        camera(5.5, 1.4, 5.5, 8);
        BANC.attendre(6);
        photo("objets_4b_presentoir");
        BANC.pas(null, mc -> {
            BancMonde.cmd(mc, "kill @e[tag=banc]");
            BancMonde.cmd(mc, "fill %.0f %.0f %.0f %.0f %.0f %.0f minecraft:air", x0 - 4, y0 + 1, z0 - 1, x0 + 4, y0 + 2, z0 - 1);
            mc.setScreenAndShow(new Vitrine());
        });
        BANC.attendre(6);
        BANC.jusqua("textures", 600, mc -> !ModelesClient.enAttente());
        BANC.attendre(6);
        photo("objets_5_interface");
        BANC.pas(null, mc -> mc.setScreenAndShow(null));
    }

    /** Les icônes, comme dans un inventaire, en grand. */
    private static final class Vitrine extends net.minecraft.client.gui.screens.Screen {
        private final List<ItemStack> tous = new ArrayList<>();

        Vitrine() {
            super(net.minecraft.network.chat.Component.literal("Vitrine"));
            for (String a : ARMURES) tous.add(objet(a));
            for (String[] t : TENUS) for (String o : t) tous.add(objet(o));
            for (String o : new String[]{"masque_kitsune", "masque_anbu_ours", "cape_des_cimes", "kusanagi_noire", "tanto_bande", "raijin_anneau"}) tous.add(objet(o));
        }

        @Override
        public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor g, int sourisX, int sourisY, float partiel) {
            g.fill(0, 0, width, height, 0xFF23262E);
            for (int i = 0; i < tous.size(); i++) {
                g.pose().pushMatrix();
                g.pose().translate(20 + i % 7 * 90, 20 + i / 7 * 90);
                g.pose().scale(5, 5);
                g.item(tous.get(i), 0, 0);
                g.pose().popMatrix();
                g.item(tous.get(i), 20 + i * 18, height - 24);
            }
        }
    }

    private static void moi() {
        BANC.pas(null, mc -> mains = true);
        for (String armure : ARMURES) {
            BANC.pas(armure, mc -> {
                vider(mc);
                mc.options.fov().set(70);
                porter(mc.player.getUUID(), "ARMURE", armure);
            });
            camera(0, 1.62, 0, 0);
            BANC.jusqua("textures", 400, mc -> !ModelesClient.enAttente());
            BANC.attendre(10);
            photo("moi_1_bras_" + armure);
            camera(0, 1.62, 0, 75);
            BANC.attendre(6);
            photo("moi_2_regard_bas_" + armure);
            camera(0, 1.62, 0, 30);
            BANC.attendre(6);
            photo("moi_3_regard_oblique_" + armure);
            camera(0, 1.62, 0, 0);
            BANC.pas(null, mc -> mc.player.getInventory().setItem(mc.player.getInventory().getSelectedSlot(), objet("katana_classique")));
            BANC.attendre(6);
            BANC.jusqua("textures", 400, mc -> !ModelesClient.enAttente());
            BANC.attendre(8);
            photo("moi_4_katana_" + armure);
            BANC.pas(null, mc -> {
                mc.player.getInventory().setItem(mc.player.getInventory().getSelectedSlot(), ItemStack.EMPTY);
                mc.setScreenAndShow(new fr.reborn.hud.menu.inventory.InventoryScreen());
            });
            BANC.attendre(14);
            photo("moi_5_sacoche_" + armure);
            BANC.pas(null, mc -> mc.setScreenAndShow(null));
        }
        // Essayage en boutique : la pièce essayée passe devant celle portée, puis s'en va avec l'écran.
        BANC.pas("essayage", mc -> CosmeticFeatureRenderer.ESSAI.put(CosmeticSlot.ARMURE,
                new SlotItem("minecraft:paper", "reborn:" + ARMURES[0], 1, null, 0.1)));
        for (String ecran : new String[] {"essai_1_porte_autre_chose", "essai_2_personnages", "essai_3_fini"}) {
            BANC.pas(null, mc -> {
                if (ecran.endsWith("fini")) CosmeticFeatureRenderer.ESSAI.clear();
                mc.setScreenAndShow(ecran.endsWith("personnages") ? new fr.reborn.hud.menu.character.CharacterSelectScreen()
                        : new fr.reborn.hud.menu.inventory.InventoryScreen());
            });
            BANC.attendre(6);
            BANC.jusqua("textures", 400, mc -> !ModelesClient.enAttente());
            BANC.attendre(8);
            photo("moi_6_" + ecran);
        }
        BANC.pas(null, mc -> {
            mc.setScreenAndShow(null);
            mains = false;
            porter(mc.player.getUUID());
            mc.options.fov().set(30);
        });
    }

    private static void foule(int combien, boolean armures) {
        BANC.pas(null, mc -> {
            vider(mc);
            mc.options.fov().set(70);
            for (int i = 0; i < combien; i++) {
                int parRang = combien <= 10 ? 5 : 10;
                Faux f = ajouter(mc, "Foule" + i, armures ? ARMURES[i % ARMURES.length] : null, x0 + (i % parRang - (parRang - 1) / 2.0) * 1.5,
                    z0 - i / parRang * 2.2, (i * 37) % 90 - 45);
                f.vz = 0;
            }
        });
        BANC.attendre(5);
        BANC.jusqua("textures", 400, mc -> !ModelesClient.enAttente());
        BANC.attendre(10);
    }

    private static void foule() {
        camera(0, 2.6, 6.5, 12);
        foule(10, true);
        photo("foule_10");
        foule(30, true);
        photo("foule_30");
        camera(0, 6, 34, 9);
        BANC.attendre(10);
        photo("foule_30_loin");
        BANC.pas(null, mc -> mc.options.fov().set(30));
    }

    private static long avant, imagesAvant;

    /** Temps par image, le même décor avec et sans armures : la différence est le coût des armures. */
    private static void mesure() {
        camera(0, 2.6, 6.5, 12);
        for (int tour = 0; tour < 2; tour++) {
            for (int n : new int[]{0, 1, 10, 30}) {
                for (boolean armures : n == 0 ? new boolean[]{false} : new boolean[]{false, true}) {
                    foule(n, armures);
                    BANC.attendre(40);
                    BANC.pas(null, mc -> {
                        avant = System.nanoTime();
                        imagesAvant = PerfImages.images;
                        ModelesClient.mesure(true);
                    });
                    BANC.attendre(160);
                    BANC.pas(null, mc -> {
                        long images = PerfImages.images - imagesAvant;
                        double ms = (System.nanoTime() - avant) / 1e6 / Math.max(1, images);
                        Runtime r = Runtime.getRuntime();
                        BANC.log.info(String.format(Locale.ROOT, "MESURE joueurs=%d armures=%s : %.3f ms par image (%d images) ; %s ; tas %d Mo", n, armures, ms, images,
                            ModelesClient.mesure(false), (r.totalMemory() - r.freeMemory()) >> 20));
                    });
                }
            }
        }
        BANC.pas(null, mc -> mc.options.fov().set(30));
    }
}

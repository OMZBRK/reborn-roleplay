package fr.reborn.hud.armes;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Seule porte de {@code reborn-hud} vers le mod <b>Reborn Combat</b> ({@code reborn-combat} : styles d'armes, gardes,
 * parades, techniques ; docs/gameplay/COMBAT_ARMES.md). Le mod est livré à part et peut être absent : rien n'est compilé
 * contre lui, ses champs et méthodes sont lus par leur nom.
 *
 * <ul>
 *   <li>{@link #present()} : le mod est installé <b>et</b> le serveur parle son canal ({@code reborn:armes}). Faux partout
 *       ailleurs (serveur build, serveur sans le plugin, solo) : {@code reborn-hud} se comporte alors comme sans lui.</li>
 *   <li>{@link #actif()} : un style est pris (« mode combat ») : ses touches, sa caméra et sa pose commandent.</li>
 * </ul>
 * Un nom qui change dans une nouvelle livraison ne fait rien planter : c'est écrit au journal une fois, et la partie
 * concernée s'éteint ({@link #complet()} faux : les affichages d'origine du mod restent). Ce qui n'existe que depuis une
 * livraison récente est facultatif : absent, une ligne au journal, et {@link #complet()} reste vrai.
 */
public final class ArmesLien {

    static final Logger LOG = LoggerFactory.getLogger("reborn-hud/armes");

    public static final String MOD = "reborn-combat";
    private static final Identifier CANAL = Identifier.fromNamespaceAndPath("reborn", "armes");
    private static final String PAQUET = "fr.reborn.combat.client.";
    /** Message « touche de recharge tenue ou relâchée ». */
    static final int RECHARGER = 17;
    /** Message « technique de clan tenue ou relâchée » (Boule de Feu, copie), depuis le mod 2.90. */
    private static final int CLAN = 18;
    /** Message « technique tenue ou relâchée » (Prison aqueuse, Sphère noire), depuis le mod 2.248. */
    private static final int TENUE = 20;
    /** Pose de la recharge et geste de la réserve pleine : dans le jar du mod, mais absentes de la liste qu'il charge. */
    private static final String[] CLIPS_RECHARGE = {"chakra_charge", "chakra_plein"};

    private static final boolean INSTALLE = FabricLoader.getInstance().isModLoaded(MOD);

    private static Acces acces;
    private static boolean cherche;
    private static boolean present;
    private static int style;
    private static boolean clipsVus;

    /** Banc sans serveur : le mod installé suffit ({@code REBORN_TECHNIQUES_DEBUG}). */
    public static boolean debugSeul;

    private ArmesLien() {}

    /* ================================================================ état, relu une fois par tick */

    /** Le mod est dans le pack (il peut être muet : {@link #present()}). */
    public static boolean installe() { return INSTALLE; }

    /** Le mod est là et le serveur fait tourner son moteur : ses coups remplacent les nôtres. */
    public static boolean present() { return present; }

    /** Un style est pris : le mode combat commande les gestes. */
    public static boolean actif() { return present && style != 0; }

    /** Style du joueur local (0 = aucun). */
    public static int style() { return present ? style : 0; }

    /** Nombre de styles de la livraison installée, lu dans le mod (0 : rien, puis 1 à n) ; tous ne sont pas ouverts à tous. */
    public static int nombre() { Acces a = acces(); return a == null ? 0 : a.noms.length - 1; }

    /** Tous les noms attendus ont été trouvés : notre HUD remplace le sien. */
    public static boolean complet() { return acces() != null; }

    static void tick(Minecraft mc) {
        if (!INSTALLE) return;
        boolean p = false;
        try {
            p = mc.player != null && mc.getConnection() != null && (debugSeul || ClientPlayNetworking.canSend(CANAL));
        } catch (RuntimeException e) {
            // hors d'une connexion de jeu
        }
        present = p;
        Acces a = p ? acces() : null;
        style = a == null ? 0 : a.entier(a.styleLocal);
        if (a != null && !clipsVus) clipsRecharge();
    }

    static void oublier() {
        present = false;
        style = 0;
    }

    /* ================================================================ lectures */

    /**
     * Ce personnage a-t-il pris le style Jūken ? Cherché par son nom : son numéro change d'une livraison à l'autre (9, puis 10
     * depuis que le Kenjutsu lourd a pris le 9).
     */
    public static boolean juken(LivingEntity e) {
        Acces a = acces();
        return a != null && a.juken > 0 && styleDe(e) == a.juken;
    }

    /** Style d'un joueur quelconque (0 = aucun). */
    public static int styleDe(LivingEntity e) {
        Acces a = acces();
        if (a == null || e == null) return 0;
        try {
            return (int) a.styleDe.invoke(e);
        } catch (Throwable t) {
            return perdu("Styles.of", t, 0);
        }
    }

    /** Ce personnage est au milieu d'un coup, d'une esquive ou d'une technique du mod. */
    public static boolean enCoup(LivingEntity e) {
        Acces a = acces();
        if (a == null || e == null) return false;
        try {
            return (boolean) a.enCoup.invoke(e);
        } catch (Throwable t) {
            return perdu("Anim.attacking", t, false);
        }
    }

    public static boolean enGarde() { Acces a = actif() ? acces() : null; return a != null && a.vrai(a.garde); }
    static boolean etourdi() { Acces a = acces(); return a != null && a.vrai(a.etourdi); }
    static boolean gardeBrisee() { Acces a = acces(); return a != null && a.vrai(a.gardeBrisee); }
    /** Tenue de la garde, 0 à 1. */
    static float tenue() { Acces a = acces(); return a == null ? 1f : Math.max(0f, Math.min(1f, a.reel(a.barreGarde) / 100f)); }
    /** Dans la fenêtre de parade du début de la garde. */
    static boolean fenetreParade() {
        Acces a = acces();
        return a != null && a.vrai(a.garde) && a.entier(a.ageGarde) <= a.entier(a.fenetre);
    }

    /** Endurance du moteur, 0 à 1 : les coups en prennent depuis le mod 2.248 ; pleine avant, ou quand le serveur la coupe. */
    static float endurance() {
        Acces a = acces();
        return a == null || a.endurance == null ? 1f : Math.max(0f, Math.min(1f, a.entier(a.endurance) / 200f));
    }

    /** À bout : plus un coup ne part avant d'avoir repris son souffle. */
    static boolean essouffle() { Acces a = acces(); return a != null && a.aBout != null && a.vrai(a.aBout); }

    /** Recharge du coup lourd et du Black Flash : {restant, total} en ms, d'après le dernier état reçu. */
    static long[] rechargeLourd() { Acces a = acces(); return a == null ? null : a.recharge(a.lourd, a.lourdMax); }
    static long[] rechargeFlash() { Acces a = acces(); return a == null ? null : a.recharge(a.flash, a.flashMax); }

    /** Recharge du double saut (0), de la garde (1) et, depuis le mod 2.90, de l'esquive (2) : {fin en ms, durée en ms}. */
    static long[] rechargeGeste(int i) {
        Acces a = acces();
        if (a == null || i >= a.fins.length || i >= a.durees.length) return null;
        return new long[] {a.fins[i], Math.round(a.durees[i] * 1000.0)};
    }

    /** Dernier retour de combat (1 parade, 2 paré, 3 bloc, 4 garde brisée, 5 bloqué, 6 garde percée) et son instant. */
    static int retour() { Acces a = acces(); return a == null ? 0 : a.entier(a.retour); }
    static long retourMs() { Acces a = acces(); return a == null ? -1L : a.long_(a.retourMs); }

    /** Instant du dernier refus « pas assez de chakra ». */
    static long refusChakraMs() { Acces a = acces(); return a == null ? 0L : a.long_(a.refusChakra); }

    static long changementMs() { Acces a = acces(); return a == null ? 0L : a.long_(a.changeMs); }

    /** Nom d'un style, écrit comme dans la roue. */
    static String nomStyle(int s) {
        Acces a = acces();
        return a == null || s < 0 || s >= a.noms.length ? "" : a.noms[s];
    }

    /** La dernière technique lancée et son instant. */
    static String derniereTechnique() { Acces a = acces(); return a == null ? null : (String) a.objet(a.dernierNom); }
    static long derniereTechniqueMs() { Acces a = acces(); return a == null ? 0L : a.long_(a.dernierMs); }

    /** Les neuf cases de la barre pour ce style (identifiants de technique ou null) ; null si la barre n'existe pas. */
    static String[] barre(int s) {
        Acces a = acces();
        if (a == null) return null;
        try {
            return (boolean) a.barreActive.invoke() ? (String[]) a.barre.invoke(s) : null;
        } catch (Throwable t) {
            return perdu("Techniques.barre", t, null);
        }
    }

    static Object technique(int s, String id) {
        Acces a = acces();
        if (a == null || id == null) return null;
        try {
            return a.technique.invoke(s, id);
        } catch (Throwable t) {
            return perdu("Techniques.tech", t, null);
        }
    }

    static boolean chakraSuffit(String id) {
        Acces a = acces();
        if (a == null) return true;
        try {
            return (boolean) a.assez.invoke(id);
        } catch (Throwable t) {
            return perdu("JaugeEnergie.assez", t, true);
        }
    }

    /** Recharges par technique : {fin, durée} en ms. */
    static Map<String, long[]> recharges() { Acces a = acces(); return a == null ? Map.of() : a.recharges; }
    static Map<String, Long> refusees() { Acces a = acces(); return a == null ? Map.of() : a.refusees; }
    static Map<String, Long> lancees() { Acces a = acces(); return a == null ? Map.of() : a.lancees; }

    /** L'image d'une technique, dessinée par le mod (ses textures restent chez lui). */
    static void dessiner(GuiGraphicsExtractor g, Font f, Object technique, int x, int y, int cote, float alpha) {
        Acces a = acces();
        if (a == null || technique == null) return;
        try {
            a.dessiner.invoke(g, f, technique, x, y, cote, alpha);
        } catch (Throwable t) {
            perdu("Images.dessine", t, null);
        }
    }

    /** Petite secousse de caméra à la parade ou à la garde brisée : {vertical, latéral} en blocs, ou null. */
    public static float[] secousse() {
        if (!actif()) return null;
        Acces a = acces();
        if (a == null) return null;
        try {
            return (float[]) a.secousse.invoke();
        } catch (Throwable t) {
            return perdu("Feedback.shake", t, null);
        }
    }

    /** Recul et hausse que le mod ajoute à sa caméra pour cadrer les deux lions du Jūken, en blocs ; null s'il n'y en a pas. */
    public static float[] cadrage() {
        Acces a = present ? acces() : null;   // style rangé compris : le recul s'efface en douceur
        if (a == null || a.hausse == null || a.recul == null) return null;
        try {
            float h = (float) a.hausse.invoke(0f), r = (float) a.recul.invoke(0f);   // cet ordre : la hausse fait avancer le recul
            return r == 0f && h == 0f ? null : new float[] {r, h};
        } catch (Throwable t) {
            a.recul = null;
            LOG.warn("{} : cadrage des lions indisponible", MOD, t);
            return null;
        }
    }

    /** Voiles plein écran des clans (Sharingan, Royaume de Tsukuyomi) : le mod les dessine dans son HUD, que nous coupons. */
    public static void ecranClan(GuiGraphicsExtractor g) {
        Acces a = acces();
        if (a == null || a.ecranClan == null) return;
        try {
            a.ecranClan.invoke(g, Minecraft.getInstance());
        } catch (Throwable t) {
            a.ecranClan = null;
            LOG.warn("{} : voiles de clan indisponibles", MOD, t);
        }
    }

    /* ================================================================ demandes (rappels, bancs) */

    /** Prend ce style (0 = ranger), comme la touche du mod : le serveur tranche. */
    public static void choisir(int s) {
        Acces a = present ? acces() : null;
        if (a == null) return;
        try {
            a.choisir.invoke(s);
        } catch (Throwable t) {
            perdu("MurasamaClient.choisirStyle", t, null);
        }
    }

    /** L'appui en cours sur la touche du style est oublié : relâchée pendant un blocage, elle changeait le style après coup. */
    public static void oublierToucheStyle() {
        Acces a = acces();
        if (a != null) a.styleTenu.set(0);
    }

    /** Le mod croit Sauter déjà enfoncée ce tick : pas de double saut, le contrôle en l'air reste. */
    public static void avalerSaut() {
        Acces a = acces();
        if (a != null) a.sautAvant.set(true);
    }

    /** Le message que le mod va envoyer dit-il « appuyé » (garde, lame) ? Lu dans ce qu'il écrit ; vrai s'il n'écrit rien. */
    static boolean appui(Object ecriture) {
        Acces a = ecriture == null ? null : acces();
        if (a == null) return true;
        try {
            ByteArrayOutputStream octets = new ByteArrayOutputStream(1);
            a.ecrire.invoke(ecriture, new DataOutputStream(octets));
            return octets.size() == 0 || octets.toByteArray()[0] != 0;
        } catch (Throwable t) {
            return perdu("Net$Writer.write", t, true);
        }
    }

    /**
     * Dit au serveur que la touche de recharge est tenue ou relâchée. Vaut aussi sans style, où le mod ne lit pas ses
     * touches ({@link RechargeChakra}, seul à l'envoyer).
     */
    static void recharger(boolean tenue) {
        Acces a = present ? acces() : null;
        if (a != null) envoyer(a, RECHARGER, tenue);
    }

    /**
     * Le mod ne lit plus ses chiffres : une technique encore tenue est relâchée pour lui, une fois, sinon le serveur la
     * croirait tenue jusqu'au bout. Celles des clans ont leur propre message.
     */
    public static void relacherTechnique() {
        Acces a = present ? acces() : null;
        if (a == null) return;
        if (a.clanTenu != null && a.vrai(a.clanTenu)) {
            a.clanTenu.set(false);
            envoyer(a, CLAN, false);
        }
        if (a.tenue != null && a.objet(a.tenue) != null) {
            a.tenue.set((KeyMapping) null);
            envoyer(a, TENUE, false);
        }
    }

    private static void envoyer(Acces a, int message, boolean tenue) {
        try {
            ClientPlayNetworking.send((CustomPacketPayload) a.paquet.invoke(new byte[] {(byte) message, (byte) (tenue ? 1 : 0)}));
        } catch (Throwable t) {
            perdu("MurasamaPayload", t, null);
        }
    }

    /**
     * Les deux animations de la recharge, lues une fois que le mod a fini de charger les siennes. Une livraison qui les
     * charge elle-même n'est pas touchée ; un échec laisse la recharge sans geste, le reste marche.
     */
    @SuppressWarnings("unchecked")
    private static void clipsRecharge() {
        try {
            Class<?> stock = Acces.classe("efn.EfnAssets");
            if (!(boolean) Acces.valeur(stock, "clipsReady")) return;   // pas encore prêt : au prochain tick
            clipsVus = true;
            Map<String, Object> clips = (Map<String, Object>) Acces.valeur(stock, "CLIPS");
            MethodHandle lire = Acces.methode(Acces.classe("efn.ClipDirect"), "lire", String.class, JsonObject.class);
            Util.backgroundExecutor().execute(() -> {
                for (String c : CLIPS_RECHARGE) {
                    String nom = "poing/" + c;
                    if (clips.containsKey(nom)) continue;
                    try (InputStream in = stock.getResourceAsStream("/assets/reborn-combat/anims/poing_" + c + ".json")) {
                        if (in == null) continue;
                        clips.put(nom, lire.invoke(nom, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject()));
                        LOG.info("{} : animation {} ajoutée", MOD, nom);
                    } catch (Throwable t) {
                        LOG.warn("{} : animation {} illisible", MOD, nom, t);
                    }
                }
            });
        } catch (ReflectiveOperationException | RuntimeException e) {
            clipsVus = true;
            LOG.warn("{} : animations de la recharge non chargées", MOD, e);
        }
    }

    /** Arbre de compétences ou techniques : écrans pleins du mod, dessinés par-dessus le jeu sans le cacher. */
    static boolean ecranPlein(Screen s) {
        Acces a = s == null ? null : acces();
        return a != null && (s.getClass() == a.ecranArbre || s.getClass() == a.ecranTechniques);
    }

    static boolean roue(Screen s) {
        Acces a = s == null ? null : acces();
        return a != null && s.getClass() == a.ecranStyle;
    }

    /** Écran du mod : « EcranStyle », « EcranTechniques », « EcranArbre » (banc de captures). */
    public static Screen ecran(String nom, Object... args) {
        try {
            for (Constructor<?> c : Class.forName(PAQUET + nom).getDeclaredConstructors()) {
                if (c.getParameterCount() != args.length) continue;
                c.setAccessible(true);
                return (Screen) c.newInstance(args);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.warn("écran {} introuvable dans {}", nom, MOD, e);
        }
        return null;
    }

    /* ================================================================ accès par nom */

    private static <T> T perdu(String quoi, Throwable t, T repli) {
        if (acces != null) {
            LOG.error("{} : {} ne répond plus, la liaison avec le combat s'éteint", MOD, quoi, t);
            acces = null;
        }
        return repli;
    }

    private static Acces acces() {
        if (!cherche && INSTALLE) {
            cherche = true;
            try {
                acces = new Acces();
                LOG.info("{} : liaison prête, {} styles", MOD, acces.noms.length - 1);
                if (!acces.absents.isEmpty()) {
                    LOG.info("{} : absent de cette version, sans gravité : {}", MOD, String.join(", ", acces.absents));
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                LOG.error("{} : un nom attendu manque dans cette version, son affichage d'origine reste", MOD, e);
            }
        }
        return acces;
    }

    /** Les noms du mod, cherchés une fois. */
    private static final class Acces {
        private static final MethodHandles.Lookup ICI = MethodHandles.lookup();

        final VarHandle styleLocal, changeMs, garde, etourdi, gardeBrisee, barreGarde, ageGarde, fenetre, lourd, lourdMax,
            flash, flashMax, etatMs, retour, retourMs, refusChakra, dernierNom, dernierMs, styleTenu, sautAvant;
        final MethodHandle styleDe, enCoup, barreActive, barre, technique, assez, dessiner, choisir, secousse, paquet, ecrire;
        final Map<String, long[]> recharges;
        final Map<String, Long> refusees, lancees;
        final String[] noms;
        final long[] fins;
        final float[] durees;
        final Class<?> ecranArbre, ecranTechniques, ecranStyle;
        /** Numéro du style Jūken, 0 s'il n'est pas dans cette livraison. */
        final int juken;
        /** Apparus avec le mod 2.90 ou 2.248 : null s'ils manquent, le reste de la liaison marche sans eux. */
        MethodHandle ecranClan, hausse, recul;
        VarHandle clanTenu, tenue, endurance, aBout;
        final List<String> absents = new ArrayList<>();

        @SuppressWarnings("unchecked")
        Acces() throws ReflectiveOperationException {
            Class<?> styles = classe("Styles"), etat = classe("ClientState"), anim = classe("Anim"),
                techniques = classe("Techniques"), tech = classe("Techniques$Tech"), images = classe("Images"),
                jauge = classe("JaugeEnergie"), gestes = classe("Recharges"), feedback = classe("Feedback"),
                client = classe("MurasamaClient");
            styleLocal = champ(styles, "local");
            changeMs = champ(styles, "changeMs");
            styleDe = methode(styles, "of", LivingEntity.class);
            noms = (String[]) valeur(styles, "NOMS");
            juken = numero("juken");
            garde = champ(etat, "guarding");
            etourdi = champ(etat, "stunned");
            gardeBrisee = champ(etat, "guardBroken");
            barreGarde = champ(etat, "guardBar");
            ageGarde = champ(etat, "guardAge");
            fenetre = champ(etat, "parryWindow");
            lourd = champ(etat, "rCooldown");
            lourdMax = champ(etat, "rCooldownMax");
            flash = champ(etat, "bfCooldown");
            flashMax = champ(etat, "bfCooldownMax");
            etatMs = champ(etat, "lastStateMs");
            enCoup = methode(anim, "attacking", LivingEntity.class);
            barreActive = methode(techniques, "active");
            barre = methode(techniques, "barre", int.class);
            technique = methode(techniques, "tech", int.class, String.class);
            recharges = (Map<String, long[]>) valeur(techniques, "RECHARGES");
            refusees = (Map<String, Long>) valeur(techniques, "REFUS");
            lancees = (Map<String, Long>) valeur(techniques, "LANCE");
            dernierNom = champ(techniques, "dernierNom");
            dernierMs = champ(techniques, "dernierMs");
            assez = methode(jauge, "assez", String.class);
            refusChakra = champ(jauge, "refus");
            dessiner = methode(images, "dessine", GuiGraphicsExtractor.class, Font.class, tech, int.class, int.class,
                int.class, float.class);
            fins = (long[]) valeur(gestes, "FIN");
            durees = (float[]) valeur(gestes, "DUREE");
            retour = champ(feedback, "kind");
            retourMs = champ(feedback, "start");
            secousse = methode(feedback, "shake");
            ecranArbre = classe("EcranArbre");
            ecranStyle = classe("EcranStyle");
            ecranTechniques = classe("EcranTechniques");
            choisir = methode(client, "choisirStyle", int.class);
            styleTenu = champ(client, "combatHeld");
            sautAvant = champ(classe("Envol"), "sautAvant");
            Constructor<?> p = classe("MurasamaPayload").getDeclaredConstructor(byte[].class);
            p.setAccessible(true);
            paquet = ICI.unreflectConstructor(p);
            ecrire = methode(classe("Net$Writer"), "write", DataOutputStream.class);
            // noms visés par nos mixins optionnels (mixin/armes) : absents, l'injection ne se ferait pas, sans un mot
            methode(client, "holdingMurasama", LocalPlayer.class);
            methode(client, "combatKey", Minecraft.class);
            methode(client, "tick", Minecraft.class);
            methode(classe("Envol"), "tick", Minecraft.class);
            methode(classe("Envol"), "entrave", LocalPlayer.class);
            methode(techniques, "tick", Minecraft.class);
            methode(classe("Net"), "send", int.class, classe("Net$Writer"));
            facultatif("voiles de clan",
                () -> ecranClan = methode(classe("Byakugan"), "ecran", GuiGraphicsExtractor.class, Minecraft.class));
            facultatif("technique de clan tenue", () -> clanTenu = champ(classe("ClanFx"), "tenu"));
            facultatif("technique tenue", () -> tenue = champ(techniques, "tenue"));
            facultatif("endurance", () -> {
                aBout = champ(classe("Endurance"), "aBout");
                endurance = champ(classe("Endurance"), "valeur");
            });
            facultatif("cadrage des lions", () -> {
                hausse = methode(classe("JukenPont"), "hausse", float.class);
                recul = methode(classe("JukenPont"), "recul", float.class);
            });
            // visés par nos mixins seulement
            facultatif("effets du Jūken", () -> valeur(classe("JukenFx"), "ETATS"));
            facultatif("aura de chakra", () -> valeur(classe("ChakraArme"), "PORTEURS"));
            facultatif("arrêt du monde", () -> methode(classe("ArretMonde"), "peins", RenderTarget.class));
            facultatif("déplacements par une technique", () -> {
                methode(classe("Prise"), "mene", LocalPlayer.class);
                methode(classe("PrisonEau"), "tient", LocalPlayer.class);
                methode(classe("Deferlante"), "porte", LocalPlayer.class);
                methode(classe("Dome"), "nage", Minecraft.class, LocalPlayer.class);
                methode(classe("Kaminari"), "tick", Minecraft.class);
                methode(classe("SpiraleNoire"), "tick", Minecraft.class, long.class);
            });
            facultatif("coup joué d'avance", () -> {
                methode(classe("CoupLocal"), "tick", LocalPlayer.class);
                methode(classe("CoupLocal"), "oublie");
            });
        }

        /** Le style de ce nom, accents et casse mis à part ; 0 s'il n'y est pas. */
        private int numero(String nom) {
            for (int i = 1; i < noms.length; i++) {
                if (Normalizer.normalize(noms[i], Normalizer.Form.NFD).replaceAll("\\p{M}", "").equalsIgnoreCase(nom)) return i;
            }
            return 0;
        }

        @FunctionalInterface private interface Recherche { void faire() throws ReflectiveOperationException; }

        private void facultatif(String quoi, Recherche r) {
            try {
                r.faire();
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                absents.add(quoi);
            }
        }

        private static Class<?> classe(String nom) throws ClassNotFoundException {
            return Class.forName(PAQUET + nom, true, ArmesLien.class.getClassLoader());
        }

        private static VarHandle champ(Class<?> c, String nom) throws ReflectiveOperationException {
            // unreflectVarHandle ne tient pas compte de setAccessible : il faut une recherche au nom de la classe visée
            return MethodHandles.privateLookupIn(c, ICI).unreflectVarHandle(c.getDeclaredField(nom));
        }

        private static Object valeur(Class<?> c, String nom) throws ReflectiveOperationException {
            Field f = c.getDeclaredField(nom);
            f.setAccessible(true);
            return f.get(null);
        }

        private static MethodHandle methode(Class<?> c, String nom, Class<?>... p) throws ReflectiveOperationException {
            Method m = c.getDeclaredMethod(nom, p);
            m.setAccessible(true);
            return ICI.unreflect(m);
        }

        int entier(VarHandle h) { return (int) h.get(); }
        long long_(VarHandle h) { return (long) h.get(); }
        float reel(VarHandle h) { return (float) h.get(); }
        boolean vrai(VarHandle h) { return (boolean) h.get(); }
        Object objet(VarHandle h) { return h.get(); }

        /** Ticks restants au dernier état reçu, ramenés à maintenant. */
        long[] recharge(VarHandle ticks, VarHandle total) {
            long reste = entier(ticks) * 50L - Math.max(0L, System.currentTimeMillis() - long_(etatMs));
            return new long[] {Math.max(0L, reste), Math.max(1, entier(total)) * 50L};
        }
    }
}

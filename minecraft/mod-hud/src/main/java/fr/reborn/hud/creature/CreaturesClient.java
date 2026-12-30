package fr.reborn.hud.creature;

import fr.reborn.hud.byakugan.ByakuganClient;
import fr.reborn.hud.concentration.ModeConcentration;
import fr.reborn.hud.mixin.EntityIdByakuganAccessor;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.packs.PackType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.function.BooleanSupplier;

/**
 * Créatures du serveur ({@code docs/technique/CREATURES.md}) : un vrai animal du jeu, dont seul le corps est remplacé par un
 * modèle du pack de ressources. Tient la table « numéro d'entité → créature » et répond aux mixins {@code *Creature*}, tous
 * sur le fil de rendu. Sans message du serveur, la table est vide et rien ne change.
 *
 * <p>Ce qui coûte est fait une fois par tick : vitesses, boîtes de visibilité, choix des créatures détaillées.
 */
public final class CreaturesClient {

    static final int ENTREES_MAX = 512;
    /** Un message sans son entité est oublié après 30 s. */
    static final int ATTENTE = 600;
    static final double PROCHE = 16, LOIN = 40;
    static final int DETAIL_MAX = 24, DETAIL_REDUIT = 8;
    private static final float LACET_MAX = 45, TANGAGE_MAX = 30;

    private static final Int2ObjectOpenHashMap<CreatureEntree> TABLE = new Int2ObjectOpenHashMap<>();
    private static final CreatureEntree.Proches PROCHES = new CreatureEntree.Proches(DETAIL_MAX);
    private static ClientLevel monde;
    private static long tick;
    private static BooleanSupplier iris = () -> false;
    private static boolean sansFacesDeDos = true;

    private CreaturesClient() {}

    public static void init() {
        PayloadTypeRegistry.clientboundPlay().register(CreaturePayload.ID, CreaturePayload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(CreaturePayload.ID,
            (payload, context) -> context.client().execute(() -> recevoir(payload)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(CreaturesClient::vider));
        ClientTickEvents.END_CLIENT_TICK.register(CreaturesClient::tick);
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
            Identifier.fromNamespaceAndPath("reborn-hud", "creatures"), new CreatureEspeces());
        if (FabricLoader.getInstance().isModLoaded("iris")) iris = iris();
    }

    /** Un pack de shaders est en cours : les faces de dos servent aux ombres. */
    public static boolean shaders() { return iris.getAsBoolean(); }

    /** Iris dessine aussi depuis le soleil, pour les ombres : avec un pack de shaders, on garde les faces de dos. */
    private static BooleanSupplier iris() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object seul = api.getMethod("getInstance").invoke(null);
            var enCours = api.getMethod("isShaderPackInUse");
            return () -> {
                try {
                    return (boolean) enCours.invoke(seul);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    return true;
                }
            };
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            CreatureEspeces.LOG.info("Iris présent, réponse illisible : toutes les faces des créatures sont envoyées");
            return () -> true;
        }
    }

    /* ================================================================ messages et ticks */

    static void recevoir(CreaturePayload p) {
        if (p.espece().isEmpty()) return;
        suivreMonde();
        if (monde == null) return;
        CreatureEntree e = TABLE.get(p.entite());
        if (e == null) {
            if (TABLE.size() >= ENTREES_MAX) return;
            TABLE.put(p.entite(), e = new CreatureEntree(p.entite()));
        }
        long debut = tick - p.age();
        // le même état redit (rechargement du suivi) garde son départ : l'animation ne saute pas
        if (e.action != p.action() || Math.abs(e.debut - debut) > 3) e.debut = debut;
        e.action = p.action();
        e.recuA = tick;
        if (!e.nom.equals(p.espece())) {
            e.nom = p.espece();
            e.lot = -1;
        }
    }

    private static void suivreMonde() {
        ClientLevel m = Minecraft.getInstance().level;
        if (m == monde) return;
        TABLE.clear();
        PROCHES.vider(0);
        monde = m;
    }

    static void vider() {
        TABLE.clear();
        PROCHES.vider(0);
        monde = null;
    }

    private static void tick(Minecraft mc) {
        suivreMonde();
        if (monde == null || mc.isPaused()) return;
        tick++;
        if (TABLE.isEmpty()) return;
        sansFacesDeDos = !iris.getAsBoolean();
        boolean reduit = mc.options.particles().get() != ParticleStatus.ALL || mc.options.graphicsPreset().get() == GraphicsPreset.FAST;
        PROCHES.vider(reduit ? DETAIL_REDUIT : DETAIL_MAX);
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        ObjectIterator<Int2ObjectMap.Entry<CreatureEntree>> i = TABLE.int2ObjectEntrySet().fastIterator();
        while (i.hasNext()) {
            CreatureEntree e = i.next().getValue();
            Entity entite = monde.getEntity(e.id);
            if (entite == null) {
                if (e.entite != null || tick - e.recuA > ATTENTE) i.remove();
                continue;
            }
            e.entite = entite;
            e.avancer(entite.getX(), entite.getZ());
            e.boite = null;
            e.detail = false;
            if (espece(e) == null) continue;
            e.distance2 = entite.distanceToSqr(camera);
            if (e.distance2 <= PROCHE * PROCHE) PROCHES.proposer(e);
        }
        PROCHES.marquer();
    }

    private static CreatureEspece espece(CreatureEntree e) {
        if (e.lot != CreatureEspeces.lot()) {
            e.lot = CreatureEspeces.lot();
            e.espece = CreatureEspeces.trouver(e.nom);
            e.boite = null;
        }
        return e.espece;
    }

    /** La créature de cette entité, si son modèle est là ; null sinon, donc presque toujours. */
    private static CreatureEntree creature(Entity entite) {
        if (TABLE.isEmpty() || !Minecraft.getInstance().isSameThread()) return null;   // un mod peut demander d'un autre fil
        CreatureEntree e = TABLE.get(((EntityIdByakuganAccessor) entite).reborn$idBrut());
        if (e == null || espece(e) == null) return null;
        if (e.entite != entite) {   // venue depuis le dernier tick, ou simple image d'un menu
            if (entite.level() != monde || monde == null || monde.getEntity(e.id) != entite) return null;
            e.entite = entite;
        }
        return e;
    }

    /* ================================================================ réponses aux mixins */

    /** Fin de l'extraction : note ce qu'il faudra dessiner. */
    public static void extraire(LivingEntity entite, LivingEntityRenderState etat, float partiel) {
        CreatureEntree e = creature(entite);
        ((CreatureRenderState) etat).reborn$creature(e);
        if (e == null) return;
        e.choisir(e.espece, tick + partiel, etat.deathTime);
        boolean mort = etat.deathTime > 0;
        e.lacet = mort ? 0 : (float) Math.toRadians(Mth.clamp(etat.yRot, -LACET_MAX, LACET_MAX));
        e.tangage = mort ? 0 : (float) Math.toRadians(Mth.clamp(etat.xRot, -TANGAGE_MAX, TANGAGE_MAX));
        // nom au-dessus de notre modèle, plus grand que l'animal d'origine
        float plusHaut = e.espece.debout * etat.scale - etat.boundingBoxHeight;
        if (etat.nameTag != null && etat.nameTagAttachment != null && plusHaut > 0) {
            etat.nameTagAttachment = etat.nameTagAttachment.add(0, plusHaut, 0);
        }
        // l'animation de mort couche déjà l'animal : le jeu ne doit pas le basculer en plus
        if (mort && e.espece.animation(CreatureAnimation.Nom.MORT) != null) etat.deathTime = 0;
    }

    /** Le corps à dessiner : le nôtre pour une créature, celui du jeu sinon. */
    public static Model<?> modele(LivingEntityRenderState etat, Model<?> duJeu) {
        return CreatureRenderState.de(etat) == null ? duJeu : CreatureModele.SEUL;
    }

    /** Texture de la créature ; null si ce n'en est pas une. */
    public static Identifier texture(LivingEntityRenderState etat) {
        CreatureEntree e = CreatureRenderState.de(etat);
        return e == null || e.espece == null ? null : e.espece.texture;
    }

    /** Trop loin pour être dessinée. Une silhouette du Byakugan ou un contour reste, en version simple. */
    public static boolean tropLoin(Entity entite, double camX, double camY, double camZ) {
        if (TABLE.isEmpty() || entite.distanceToSqr(camX, camY, camZ) <= LOIN * LOIN || creature(entite) == null) return false;
        return !(entite instanceof LivingEntity v && (ByakuganClient.isTarget(v) || ModeConcentration.halo(v)))
            && !Minecraft.getInstance().shouldEntityAppearGlowing(entite);
    }

    /** Boîte de visibilité du modèle, valable tout le tick ; celle du jeu si ce n'est pas une créature. */
    public static AABB boite(Entity entite, AABB duJeu) {
        CreatureEntree e = creature(entite);
        if (e == null) return duJeu;
        if (e.boite == null) {
            float taille = entite instanceof LivingEntity v ? v.getScale() : 1;
            double r = e.espece.rayon * taille, h = e.espece.hauteur * taille;
            e.boite = new AABB(Math.min(entite.xo, entite.getX()) - r, Math.min(entite.yo, entite.getY()) - 0.25, Math.min(entite.zo, entite.getZ()) - r,
                Math.max(entite.xo, entite.getX()) + r, Math.max(entite.yo, entite.getY()) + h, Math.max(entite.zo, entite.getZ()) + r);
        }
        return e.boite;
    }

    /** Peut-on se passer d'envoyer les faces qui tournent le dos à la caméra ? */
    static boolean sansFacesDeDos() { return sansFacesDeDos; }
}

package com.reborn.shinobicreatures;

import com.destroystokyo.paper.entity.Pathfinder;
import com.reborn.shinobicore.api.EtatService;
import com.reborn.shinobicore.api.etat.Cadre;
import com.reborn.shinobicore.api.etat.Controle;
import com.reborn.shinobicore.api.etat.Etat;
import com.reborn.shinobicore.api.etat.Vital;
import com.reborn.shinobicreatures.espece.Espece;
import com.reborn.shinobicreatures.espece.LecteurEspece;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.SoundGroup;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Un petit monde sans serveur : juste ce que les essais regardent. Toute autre question répond « rien ». */
public final class Faux {

    @FunctionalInterface
    public interface Reponse { Object a(Object[] args); }

    private Faux() {}

    /** Un objet du serveur dont seules certaines méthodes répondent. */
    @SuppressWarnings("unchecked")
    public static <T> T objet(Class<T> type, Map<String, Reponse> reponses) {
        return (T) Proxy.newProxyInstance(Faux.class.getClassLoader(), new Class<?>[] {type}, (moi, m, args) -> {
            Reponse r = reponses.get(m.getName());
            if (r != null) return r.a(args == null ? new Object[0] : args);
            return switch (m.getName()) {
                case "equals" -> moi == args[0];
                case "hashCode" -> System.identityHashCode(moi);
                case "toString" -> type.getSimpleName();
                default -> neutre(m.getReturnType());
            };
        });
    }

    private static Object neutre(Class<?> t) {
        if (!t.isPrimitive() || t == void.class) return null;
        if (t == boolean.class) return false;
        if (t == int.class) return 0;
        if (t == long.class) return 0L;
        if (t == double.class) return 0.0;
        if (t == float.class) return 0f;
        if (t == short.class) return (short) 0;
        if (t == byte.class) return (byte) 0;
        return (char) 0;
    }

    /* ================================================================ monde */

    /** Plaine d'herbe à la hauteur 64, sans fin. Les blocs posés dans {@link #pleins} s'y ajoutent. */
    public static final class Monde {
        public final String nom;
        public Difficulty difficulte = Difficulty.NORMAL;
        public Material sol = Material.GRASS_BLOCK;
        public String biome = "forest";
        public boolean charge = true;
        public final Set<String> pleins = new HashSet<>();
        public final Set<String> liquides = new HashSet<>();
        /** Galeries creusées sous la plaine. */
        public final Set<String> vides = new HashSet<>();
        public int sons;
        public final World world;

        public Monde(String nom) {
            this.nom = nom;
            Map<String, Reponse> r = new HashMap<>();
            r.put("getName", a -> nom);
            r.put("getDifficulty", a -> difficulte);
            r.put("isChunkLoaded", a -> charge);
            r.put("getMinHeight", a -> -64);
            r.put("getMaxHeight", a -> 320);
            r.put("playSound", a -> { sons++; return null; });
            r.put("getBlockAt", a -> a.length == 1
                    ? bloc(((Location) a[0]).getBlockX(), ((Location) a[0]).getBlockY(), ((Location) a[0]).getBlockZ())
                    : bloc((int) a[0], (int) a[1], (int) a[2]));
            r.put("getHighestBlockAt", a -> bloc((int) a[0], 63, (int) a[1]));
            r.put("getHighestBlockYAt", a -> 63);
            r.put("equals", a -> a[0] instanceof World w && w.getName().equals(nom));
            r.put("hashCode", a -> nom.hashCode());
            world = objet(World.class, r);
        }

        public void mur(int x, int y, int z) { pleins.add(x + "," + y + "," + z); }

        private Block bloc(int x, int y, int z) {
            String cle = x + "," + y + "," + z;
            boolean liquide = liquides.contains(cle);
            boolean plein = !liquide && !vides.contains(cle) && (y < 64 || pleins.contains(cle));
            SoundGroup groupe = objet(SoundGroup.class, Map.of());
            Map<String, Reponse> r = new HashMap<>();
            r.put("getX", a -> x);
            r.put("getY", a -> y);
            r.put("getZ", a -> z);
            r.put("getWorld", a -> world);
            r.put("isPassable", a -> !plein);
            r.put("isSolid", a -> plein);
            r.put("isLiquid", a -> liquide);
            r.put("getType", a -> liquide ? Material.WATER : plein ? sol : Material.AIR);
            r.put("getBlockData", a -> objet(BlockData.class, Map.of("getSoundGroup", b -> groupe)));
            r.put("getRelative", a -> bloc(x + (int) a[0], y + (int) a[1], z + (int) a[2]));
            return objet(Block.class, r);
        }
    }

    /* ================================================================ joueur */

    public static final class Joueur {
        public final UUID id = UUID.randomUUID();
        public String nom = "Pseudo";
        public Monde monde;
        public double x, y = 64, z;
        /** 0 : regarde vers +Z. */
        public float lacet;
        public GameMode mode = GameMode.SURVIVAL;
        public boolean enLigne = true;
        public boolean mort;
        public double vie = 300;
        public final Set<String> canaux = new HashSet<>();
        public final List<byte[]> messages = new ArrayList<>();
        public Vector projection;
        /** Ce que fait un autre plugin au moment du coup : ShinobiCore y met à terre, par exemple. */
        public Runnable quandFrappe = () -> {};
        public final Player player;

        public Joueur(Monde monde, double x, double z) {
            this.monde = monde;
            this.x = x;
            this.z = z;
            Map<String, Reponse> r = new HashMap<>();
            r.put("getUniqueId", a -> id);
            r.put("getName", a -> nom);
            r.put("getWorld", a -> this.monde.world);
            r.put("getX", a -> this.x);
            r.put("getY", a -> y);
            r.put("getZ", a -> this.z);
            r.put("getLocation", a -> new Location(this.monde.world, this.x, y, this.z, lacet, 0));
            r.put("getEyeLocation", a -> new Location(this.monde.world, this.x, y + 1.6, this.z, lacet, 0));
            r.put("getGameMode", a -> mode);
            r.put("isOnline", a -> enLigne);
            r.put("isDead", a -> mort);
            r.put("getHealth", a -> vie);
            r.put("damage", a -> { vie -= (double) a[0]; quandFrappe.run(); return null; });
            r.put("setVelocity", a -> { projection = ((Vector) a[0]).clone(); return null; });
            r.put("getListeningPluginChannels", a -> canaux);
            r.put("sendPluginMessage", a -> { messages.add((byte[]) a[2]); return null; });
            player = objet(Player.class, r);
        }
    }

    /* ================================================================ corps d'une créature */

    /** Glisse selon sa vélocité à chaque {@link #avancer}, et s'arrête contre un bloc plein. Ne suit aucun chemin. */
    public static final class Corps {
        /** Celui du jeu en l'air. */
        private static final double FROTTEMENT = 0.91;
        public final UUID id = UUID.randomUUID();
        public Monde monde;
        public double x, y = 64, z;
        public boolean aware = true;
        public boolean voit = true;
        public boolean auSol = true;
        public boolean valide = true;
        public boolean chemin;
        /** Le chemin trouvé arrive jusqu'au but. */
        public boolean mene = true;
        /** Dernier point du chemin trouvé. */
        public Location fin;
        /** Chemins cherchés : ce qui coûte le plus cher au serveur. */
        public int recherches;
        public boolean enLaisse;
        public Location but;
        public Object poursuit;
        public Player cible;
        public Vector vitesse = new Vector();
        public final Set<Player> regarde = new HashSet<>();
        public final Mob mob;

        public Corps(Monde monde, double x, double z) {
            this.monde = monde;
            this.x = x;
            this.z = z;
            Map<String, Reponse> p = new HashMap<>();
            p.put("hasPath", a -> chemin);
            p.put("stopPathfinding", a -> { chemin = false; but = null; poursuit = null; return null; });
            p.put("moveTo", a -> {
                chemin = true;
                recherches++;
                but = a[0] instanceof Location l ? l.clone() : null;
                poursuit = a[0] instanceof Player ? a[0] : null;
                return true;
            });
            p.put("getCurrentPath", a -> chemin
                    ? objet(Pathfinder.PathResult.class, Map.of("canReachFinalPoint", b -> mene, "getFinalPoint", b -> fin))
                    : null);
            Pathfinder chemins = objet(Pathfinder.class, p);
            Map<String, Reponse> r = new HashMap<>();
            r.put("getUniqueId", a -> id);
            r.put("getEntityId", a -> 7);
            r.put("getWorld", a -> this.monde.world);
            r.put("getX", a -> this.x);
            r.put("getY", a -> y);
            r.put("getZ", a -> this.z);
            r.put("getLocation", a -> new Location(this.monde.world, this.x, y, this.z));
            r.put("getPathfinder", a -> chemins);
            r.put("isAware", a -> aware);
            r.put("isValid", a -> valide);
            r.put("isOnGround", a -> auSol);
            r.put("isLeashed", a -> enLaisse);
            r.put("hasLineOfSight", a -> voit);
            r.put("getTarget", a -> cible);
            r.put("setTarget", a -> { cible = (Player) a[0]; return null; });
            r.put("getVelocity", a -> vitesse.clone());
            r.put("setVelocity", a -> { vitesse = ((Vector) a[0]).clone(); return null; });
            r.put("getTrackedBy", a -> regarde);
            r.put("remove", a -> { valide = false; return null; });
            mob = objet(Mob.class, r);
        }

        public void avancer() {
            double nx = x + vitesse.getX(), nz = z + vitesse.getZ();
            if (monde.pleins.contains((int) Math.floor(nx) + "," + (int) Math.floor(y) + "," + (int) Math.floor(nz))) return;
            x = nx;
            z = nz;
            vitesse.multiply(FROTTEMENT);
        }
    }

    /* ================================================================ états de ShinobiCore */

    public static final class Etats {
        public boolean ciblable = true;
        public Vital vital = Vital.VALIDE;
        public Controle controle = Controle.LIBRE;
        public Cadre cadre = Cadre.MONDE;
        public int lectures;
        public final EtatService service = objet(EtatService.class, Map.of(
                "peutCibler", a -> { lectures++; return ciblable; },
                "etat", a -> new Etat(null, vital, controle, cadre, null, List.of(), null)));
    }

    /* ================================================================ espèces livrées */

    public static Espece espece(String id) { return espece(id, "", ""); }

    /** L'espèce livrée, avec une ligne changée. */
    public static Espece espece(String id, String ligne, String remplace) {
        LecteurEspece.Resultat r = LecteurEspece.lire(id, ressource("creatures/" + id + ".yml").replace(ligne, remplace),
                a -> { throw new AssertionError(a); });
        if (r.probleme() != null) throw new AssertionError(r.probleme());
        return r.espece();
    }

    public static String ressource(String chemin) {
        try {
            return Files.readString(Path.of("src/main/resources").resolve(chemin), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    public static Reglages reglages() {
        return Reglages.lire(ressource("config.yml"), a -> { throw new AssertionError(a); });
    }

    /* ================================================================ serveur */

    /** Répond aux {@code Bukkit.getX()} statiques. */
    public static void serveur(List<Monde> mondes, List<Joueur> joueurs) {
        Map<String, Reponse> r = new HashMap<>();
        r.put("getWorlds", a -> mondes.stream().map(m -> m.world).toList());
        r.put("getWorld", a -> mondes.stream().filter(m -> m.nom.equals(a[0])).map(m -> m.world).findFirst().orElse(null));
        r.put("getOnlinePlayers", a -> joueurs.stream().filter(j -> j.enLigne).map(j -> j.player).toList());
        r.put("getPlayer", a -> joueurs.stream().filter(j -> j.enLigne && j.id.equals(a[0])).map(j -> j.player)
                .findFirst().orElse(null));
        try {
            Field f = Bukkit.class.getDeclaredField("server");
            f.setAccessible(true);
            f.set(null, objet(Server.class, r));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}

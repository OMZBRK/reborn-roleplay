package com.reborn.shinobicreatures.monde;

import com.reborn.shinobicreatures.Reglages;
import com.reborn.shinobicreatures.espece.Catalogue;
import com.reborn.shinobicreatures.espece.Espece;
import com.reborn.shinobicreatures.regles.Apparition;
import com.reborn.shinobicreatures.regles.Apparition.Habitat;
import com.reborn.shinobicreatures.regles.GroupeBiomes;
import com.reborn.shinobicreatures.regles.Regles;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Peuple des zones de 64 × 64 blocs autour des joueurs. Une zone est partagée par tous les joueurs proches : cent joueurs
 * au même endroit ne multiplient pas les animaux. Chaque joueur est regardé une fois par seconde, et quelques zones au plus
 * sont travaillées à chaque tick.
 */
public final class Apparitions {

    /** Une zone à cheval sur deux biomes reçoit une part de chacun : cinq sondages. */
    private static final int[][] SONDAGES = {{32, 32}, {12, 12}, {52, 12}, {12, 52}, {52, 52}};
    /** Rayon du plafond par joueur, le même que celui du nombre montré sur le panel. */
    public static final double RAYON_PLAFOND = 64;
    private static final int ZONES_REGARDEES = 60;
    /** Écart, dans chaque sens, entre le premier d'un groupe et les autres. */
    private static final int ECART = 3;

    /** Nom du biome à cet endroit, « forest » par exemple. */
    @FunctionalInterface
    public interface LecteurBiome {
        String nom(World w, int x, int y, int z);
    }

    private static final class Voeu {
        private final Apparition apparition;
        private double quantite;

        Voeu(Apparition a) { apparition = a; }
    }

    private final Registre registre;
    private final Joueurs joueurs;
    private final MemoireZones zones;
    private final Naissance naissance;
    private final Consumer<Creature> depart;
    private final Supplier<Reglages> reglages;
    private final Supplier<Catalogue> catalogue;
    private final Supplier<Regles> regles;
    private final LecteurBiome lecteur;
    /** Zone à voir → hauteur du joueur qui l'a demandée. */
    private final LinkedHashMap<Case, Integer> file = new LinkedHashMap<>();
    private final Map<String, GroupeBiomes> biomes = new HashMap<>();
    private int groupes;

    /** @param depart retire une créature du monde et prévient sa zone */
    public Apparitions(Registre registre, Joueurs joueurs, MemoireZones zones, Naissance naissance, Consumer<Creature> depart,
                       Supplier<Reglages> reglages, Supplier<Catalogue> catalogue, Supplier<Regles> regles,
                       LecteurBiome lecteur) {
        this.registre = registre;
        this.joueurs = joueurs;
        this.zones = zones;
        this.naissance = naissance;
        this.depart = depart;
        this.reglages = reglages;
        this.catalogue = catalogue;
        this.regles = regles;
        this.lecteur = lecteur;
    }

    /** Les règles viennent de changer : note seulement ce qui commence, ne réveille aucune zone. */
    public static void changement(MemoireZones zones, Regles avant, Regles apres, long maintenant) {
        if (avant.pause() && !apres.pause()) zones.relancer(maintenant);
        for (String monde : apres.mondes()) if (!avant.mondes().contains(monde)) zones.mondeAjoute(monde, maintenant);
        apres.groupes().forEach((g, liste) -> {
            for (Apparition a : liste) if (avant.de(g, a.espece()) == null) zones.especeAjoutee(a.espece(), maintenant);
        });
    }

    public void tick(long maintenant) {
        Regles r = regles.get();
        // Serveur plein : on continue quand même, car des groupes en trop peuvent s'en aller et faire de la place.
        if (r.pause() || r.mondes().isEmpty() || r.groupes().isEmpty() || r.plafondServeur() == 0
                || r.plafondJoueur() == 0) {
            file.clear();
            return;
        }
        int i = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (i++ % 20 != maintenant % 20 || p.getGameMode() == GameMode.SPECTATOR) continue;
            String monde = p.getWorld().getName();
            if (!r.mondes().contains(monde)) continue;
            int x = Case.coord(p.getX()), z = Case.coord(p.getZ());
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Case zone = new Case(monde, x + dx, z + dz);
                    if (zones.aVoir(zone, maintenant)) file.putIfAbsent(zone, (int) Math.floor(p.getY()));
                }
            }
        }
        int budget = reglages.get().zonesParTick();
        int regardees = 0;
        Iterator<Map.Entry<Case, Integer>> suite = file.entrySet().iterator();
        while (budget > 0 && regardees++ < ZONES_REGARDEES && suite.hasNext()) {
            Map.Entry<Case, Integer> e = suite.next();
            suite.remove();
            if (peupler(e.getKey(), e.getValue(), r, maintenant)) budget--;
        }
    }

    /** @return vrai si un travail coûteux (sondage, recherche de place) a été fait */
    private boolean peupler(Case zone, int hauteur, Regles r, long maintenant) {
        World w = Bukkit.getWorld(zone.monde());
        if (w == null || !zones.aVoir(zone, maintenant) || !chargee(w, zone)) return false;
        Map<String, Voeu> voeux = sonder(w, zone, hauteur, r);
        long prochain = Long.MAX_VALUE;
        for (Voeu v : voeux.values()) {
            MemoireZones.Suivi s = zones.suivi(zone, v.apparition, maintenant);
            if (s.pretA() <= maintenant) servir(w, zone, hauteur, v, s, r, maintenant);
            prochain = Math.min(prochain, s.pretA());
        }
        zones.ranger(zone, prochain, maintenant);
        return true;
    }

    private static boolean chargee(World w, Case zone) {
        for (int[] s : SONDAGES) {
            if (!w.isChunkLoaded(((zone.x() << 6) + s[0]) >> 4, ((zone.z() << 6) + s[1]) >> 4)) return false;
        }
        return true;
    }

    private Map<String, Voeu> sonder(World w, Case zone, int hauteur, Regles r) {
        Map<String, Voeu> voeux = new LinkedHashMap<>();
        Catalogue c = catalogue.get();
        for (int[] s : SONDAGES) {
            int x = (zone.x() << 6) + s[0], z = (zone.z() << 6) + s[1];
            for (Habitat h : Habitat.values()) {
                for (Apparition a : r.de(groupe(w, x, hauteur, z, h))) {
                    if (a.habitat() != h || c.trouver(a.espece()) == null) continue;
                    voeux.computeIfAbsent(a.espece(), k -> new Voeu(a)).quantite += a.quantite() / SONDAGES.length;
                }
            }
        }
        return voeux;
    }

    /** Groupe du biome : au sol pour la surface, à la hauteur du joueur pour les grottes et les mondes à plafond. */
    private GroupeBiomes groupe(World w, int x, int hauteur, int z, Habitat h) {
        int y = h == Habitat.SURFACE && !w.hasCeiling()
                ? w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1 : hauteur;
        return biomes.computeIfAbsent(lecteur.nom(w, x, y, z), GroupeBiomes::de);
    }

    private void servir(World w, Case zone, int hauteur, Voeu v, MemoireZones.Suivi s, Regles r, long maintenant) {
        Reglages reg = reglages.get();
        int faits = 0;
        boolean abandon = false;
        int enTrop = zones.enTrop(s, v.quantite);
        if (enTrop > 0) {
            faits = eclaircir(zone, v.apparition.espece(), enTrop, reg);
            abandon = faits < enTrop;
        } else {
            Espece e = catalogue.get().trouver(v.apparition.espece());
            while (zones.aPoser(s, v.quantite) > 0) {
                // Chercher une place coûte : inutile quand le serveur est plein.
                Location ou = registre.auto() >= r.plafondServeur() ? null
                        : chercher(w, zone, hauteur, v.apparition, e, r, reg);
                int n = ou == null ? 0 : poserGroupe(ou, zone, hauteur, v.apparition, e, s, r, reg);
                if (n == 0) {
                    abandon = true;
                    break;
                }
                faits += n;
            }
        }
        if (abandon && faits == 0) zones.remise(s, maintenant, reg.nouvelEssaiTicks());
        else zones.servie(s, maintenant);
    }

    /** Fait partir des groupes entiers, les plus anciens d'abord, seulement si personne ne les voit disparaître. */
    private int eclaircir(Case zone, String espece, int enTrop, Reglages reg) {
        Map<Integer, List<Creature>> groupes = new LinkedHashMap<>();
        for (Creature c : registre.toutes()) {
            if (!c.morte() && zone.equals(c.zone()) && c.espece().id().equals(espece)) {
                groupes.computeIfAbsent(c.groupe(), k -> new ArrayList<>(4)).add(c);
            }
        }
        int partis = 0;
        for (List<Creature> groupe : groupes.values()) {
            if (partis == enTrop) break;
            if (!groupe.stream().allMatch(c -> Places.departDiscret(c, joueurs, reg))) continue;
            groupe.forEach(depart);
            partis++;
        }
        return partis;
    }

    private Location chercher(World w, Case zone, int hauteur, Apparition a, Espece e, Regles r, Reglages reg) {
        ThreadLocalRandom hasard = ThreadLocalRandom.current();
        for (int i = 0; i < reg.essais(); i++) {
            int x = (zone.x() << 6) + hasard.nextInt(Case.COTE), z = (zone.z() << 6) + hasard.nextInt(Case.COTE);
            Location l = place(w, x, hauteur, z, a, e, r, reg);
            if (l != null && Places.cachee(l, joueurs, reg)) return l;
        }
        return null;
    }

    /** Une place permise pour cette apparition à cet endroit précis, ou null. */
    private Location place(World w, int x, int hauteur, int z, Apparition a, Espece e, Regles r, Reglages reg) {
        if (r.interdit(w.getName(), x + 0.5, z + 0.5) || !w.isChunkLoaded(x >> 4, z >> 4)) return null;
        Apparition ici = r.de(groupe(w, x, hauteur, z, a.habitat()), a.espece());
        if (ici == null || ici.habitat() != a.habitat()) return null;
        return switch (a.habitat()) {
            case SOUTERRAIN -> Places.dessous(w, x, hauteur, z, e, reg.solsSouterrains(), true);
            case SURFACE -> w.hasCeiling() ? Places.dessous(w, x, hauteur, z, e, reg.sols(), false)
                    : Places.surface(w, x, z, e, reg.sols());
        };
    }

    private int poserGroupe(Location ou, Case zone, int hauteur, Apparition a, Espece e, MemoireZones.Suivi s, Regles r,
                            Reglages reg) {
        int libres = libres(registre, joueurs, r, zone.monde(), ou.getX(), ou.getZ());
        if (libres <= 0) return 0;
        ThreadLocalRandom hasard = ThreadLocalRandom.current();
        int taille = Math.min(libres, hasard.nextInt(a.groupeMin(), a.groupeMax() + 1));
        int groupe = ++groupes;
        int nes = 0;
        for (int i = 0; i < taille; i++) {
            Location place = ou;
            if (i > 0) {   // les autres autour du premier, sur un sol permis, sinon au même endroit
                Location voisine = place(ou.getWorld(), ou.getBlockX() + hasard.nextInt(-ECART, ECART + 1), hauteur,
                        ou.getBlockZ() + hasard.nextInt(-ECART, ECART + 1), a, e, r, reg);
                if (voisine != null && Math.abs(voisine.getY() - ou.getY()) <= ECART
                        && Places.cachee(voisine, joueurs, reg)) place = voisine;
            }
            Location l = place.clone();
            l.setYaw(hasard.nextFloat() * 360);
            if (naissance.poser(e, l, Origine.AUTO, 0, zone, groupe) != null) nes++;
        }
        if (nes > 0) zones.pose(s, groupe, nes);
        return nes;
    }

    /**
     * Combien d'animaux on peut encore ajouter ici sans dépasser le plafond du serveur, ni celui d'un joueur : on compte
     * autour de la place (pour celui qui y viendra) et autour de chaque joueur déjà proche. Les créatures du staff ne
     * comptent pas. Seulement au moment d'une apparition, et seulement les cases voisines.
     */
    static int libres(Registre registre, Joueurs joueurs, Regles r, String monde, double x, double z) {
        int[] reste = {Math.min(r.plafondServeur() - registre.auto(),
                r.plafondJoueur() - registre.compter(monde, x, z, RAYON_PLAFOND, Origine.AUTO))};
        if (reste[0] <= 0) return 0;
        // Un peu plus loin que le rayon : un compagnon du groupe peut tomber plus près du joueur que cette place.
        joueurs.autour(monde, x, z, RAYON_PLAFOND + 2 * ECART, p -> {
            if (reste[0] <= 0 || p.getGameMode() == GameMode.SPECTATOR) return;
            int autour = registre.compter(monde, p.getX(), p.getZ(), RAYON_PLAFOND, Origine.AUTO);
            reste[0] = Math.min(reste[0], r.plafondJoueur() - autour);
        });
        return Math.max(0, reste[0]);
    }
}

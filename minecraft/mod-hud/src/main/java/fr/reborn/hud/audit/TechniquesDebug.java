package fr.reborn.hud.audit;

import com.mojang.blaze3d.platform.InputConstants;
import fr.reborn.hud.armes.ArmesLien;
import fr.reborn.hud.etat.EtatClient;
import fr.reborn.hud.keybind.Entrees;
import fr.reborn.hud.keybind.TouchesArmes;
import fr.reborn.hud.menu.fiche.FicheScreen;
import fr.reborn.hud.runtime.RebornSession;
import fr.reborn.hud.technique.TechniquesClient;
import fr.reborn.hud.technique.TechniquesDemo;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Banc des emplacements de techniques, <b>inactif en production</b> : {@code REBORN_TECHNIQUES_DEBUG=1}, en solo, avec le
 * vrai mod du combat ({@code -PcombatJar=…}). Le catalogue du mod est rempli par réflexion et le serveur simulé
 * ({@link TechniquesDemo}). Emplacements sans rang ni délai, comme en ligne : la barre imposée, les cases pâles, F8, la
 * redirection, la liste et son défilement, les gestes de la fiche, les touches tenues (par le vrai {@code KeyboardHandler}), les
 * relâchements hors image et un état qui change sous l'écran ; puis un passage en répartition par rang avec délai. Lignes
 * « [techniques] » au journal, captures dans run/screenshots/techniques_*.png, puis le jeu se ferme.
 */
public final class TechniquesDebug {

    private static final String PAQUET = "fr.reborn.combat.client.";
    private static final String[] NATURES = {"katon_souffle", "suiton_balles", "katon_boule", "suiton_canon", "doton_colosse", "futon_vide",
        "raiton_orbe", "katon_eruption", "katon_meteores", "katon_soleil", "raiton_jugement"};

    private record Pas(int apres, Consumer<Minecraft> action) {}

    private static final List<Pas> PAS = new ArrayList<>();
    private static int i, t = -200, rates, controles;
    private static Map<String, List<String>> barres;

    private TechniquesDebug() {}

    public static void init() {
        String v = System.getenv("REBORN_TECHNIQUES_DEBUG");
        if (v == null || v.isBlank()) return;
        ArmesLien.debugSeul = true;
        scenario();
        ClientTickEvents.END_CLIENT_TICK.register(TechniquesDebug::tick);
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || i >= PAS.size() || ++t < PAS.get(i).apres()) return;
        t = 0;
        try {
            PAS.get(i).action().accept(mc);
        } catch (RuntimeException e) {
            rates++;
            System.out.println("[techniques] ERREUR au pas " + i + " : " + e);
            e.printStackTrace(System.out);
        }
        i++;
    }

    private static void pas(int apres, Consumer<Minecraft> action) { PAS.add(new Pas(apres, action)); }

    private static void verifie(boolean ok, String quoi) {
        controles++;
        if (!ok) rates++;
        System.out.println("[techniques] " + (ok ? "OK    " : "RATÉ  ") + quoi);
    }

    private static void capture(String nom) {
        pas(8, mc -> Screenshot.grab(mc.gameDirectory, "techniques_" + nom + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> { }));
    }

    /* ================================================================ scénario */

    private static void scenario() {
        pas(20, mc -> {
            RebornSession.debugForceRp = true;
            mc.player.connection.sendCommand("gamemode survival");
            mc.player.connection.sendCommand("time set 6000");
            mc.gui.hud.getChat().clearMessages(false);
            catalogue();
            barres = barres();
            barres.put("1", new ArrayList<>(List.of("xxy", "", "dash_y", "", "", "", "", "", "katon_boule")));
            style(1);
        });

        /* ---- rien d'imposé : la barre du mod */
        pas(10, mc -> {
            verifie(ArmesLien.present() && ArmesLien.complet(), "combat présent, liaison complète");
            verifie(Arrays.equals(barre(1), new String[] {"xxy", null, "dash_y", null, null, null, null, null, "katon_boule"}),
                "rien d'imposé : la barre libre du mod, inchangée " + Arrays.toString(barre(1)));
            placer(1, new String[] {"xxy", "y", null, null, null, null, null, null, null});
            verifie("y".equals(barre(1)[1]), "rien d'imposé : le mod range encore sa barre");
        });
        capture("1_barre_libre");

        /* ---- imposée */
        pas(2, mc -> TechniquesDemo.charger("empl_perdue"));
        pas(5, mc -> {
            String[] b = barre(1);
            verifie(Arrays.equals(b, new String[] {"katon_souffle", null, null, "xxy", "katon_eruption", "dash_y", null, null, null}),
                "katana : autre style, perdue, vides et rang 9 à null " + Arrays.toString(b));
            verifie(b != barre(1), "un tableau neuf à chaque appel");
            verifie("poing_crit".equals(barre(3)[1]) && barre(3)[3] == null, "poings : sa technique revient, celles du katana partent");
            placer(1, new String[] {"xxxy", null, null, null, null, null, null, null, null});
            verifie(!barres.get("1").contains("xxxy"), "imposée : rien ne change la barre libre du mod");
        });
        capture("2_barre_imposee");
        pas(2, mc -> presser(mc, mc.options.keyHotbarSlots[1]));
        capture("3_autre_style");
        pas(40, mc -> presser(mc, mc.options.keyHotbarSlots[2]));
        capture("4_perdue");
        pas(40, mc -> TechniquesDemo.charger("empl_rangee"));
        capture("5_barre_pleine");

        /* ---- touche Techniques et écran du mod */
        for (int s : new int[] {1, 0}) {
            pas(5, mc -> {
                style(s);
                presser(mc, TouchesArmes.de(TouchesArmes.TECHNIQUES));
            });
            pas(5, mc -> {
                verifie(mc.gui.screen() instanceof FicheScreen f && f.debugOngletActif() == FicheScreen.TECHNIQUES,
                    "touche Techniques, style " + s + " : la fiche sur Techniques, vu " + mc.gui.screen());
                mc.setScreenAndShow(null);
            });
        }
        pas(5, mc -> presser(mc, TouchesArmes.de(TouchesArmes.TECHNIQUES)));
        pas(5, mc -> {
            int f8 = KeyMappingHelper.getBoundKeyOf(TouchesArmes.de(TouchesArmes.TECHNIQUES)).getValue();
            clavier(mc, f8, InputConstants.REPEAT);
            verifie(mc.gui.screen() instanceof FicheScreen, "touche Techniques encore tenue à l'ouverture : la fiche reste");
            clavier(mc, f8, InputConstants.RELEASE);
            clavier(mc, f8, InputConstants.PRESS);
            verifie(mc.gui.screen() == null, "touche Techniques : un second appui referme la fiche");
            clavier(mc, f8, InputConstants.REPEAT);
        });
        pas(5, mc -> {
            verifie(mc.gui.screen() == null, "touche Techniques tenue après la fermeture : la fiche ne revient pas");
            clavier(mc, KeyMappingHelper.getBoundKeyOf(TouchesArmes.de(TouchesArmes.TECHNIQUES)).getValue(), InputConstants.RELEASE);
        });
        pas(5, mc -> mc.gui.setScreen(ecranTechniques()));
        pas(3, mc -> verifie(mc.gui.screen() instanceof FicheScreen, "écran du mod (Tab depuis l'arbre) : la fiche"));

        /* ---- la rangée et la liste, sans rang */
        pas(5, mc -> {
            TechniquesDemo.charger("empl_neuf");
            fiche(mc).debugPasserIntro();
            verifie(TechniquesClient.sansRang() && TechniquesClient.cases().stream().allMatch(c -> c.vide() && c.rang().isEmpty()),
                "libre : huit cases vides, sans rang");
        });
        capture("6_rangee_vide");
        pas(2, mc -> {
            int[] a = fiche(mc).debugCase(0), b = fiche(mc).debugCase(1);
            int n = TechniquesDemo.DEMANDES.size();
            Screen s = mc.gui.screen();
            s.mouseClicked(souris(a), false);
            s.mouseDragged(souris(b), b[0] - a[0], 0);
            s.mouseReleased(souris(b));
            verifie(TechniquesDemo.DEMANDES.size() == n && !fiche(mc).debugChoix(), "deux cases vides : rien à échanger, rien n'est envoyé");
        });
        pas(2, mc -> TechniquesDemo.charger("empl_rangee"));
        capture("7_rangee");
        pas(2, mc -> {
            verifie(rangs().equals("CDSSBCCD"), "case prise : le rang de sa technique, dans n'importe quel ordre " + rangs());
            touche(mc, InputConstants.KEY_3);
            List<String> l = fiche(mc).debugListe();
            verifie(l.size() == TechniquesClient.etat().techniques().size() && ordreRangs(l).equals("SABCD"),
                "la liste montre tout ce qu'il connaît, du rang S au rang D " + l);
            verifie(l.subList(5, 13).equals(List.of("katon_boule", "suiton_canon", "tanto_brise", "raiton_orbe", "doton_colosse", "claw_prise",
                "futon_vide", "xxy")), "dans un rang, par nom " + l.subList(5, 13));
            verifie(fiche(mc).debugDefile()[0] == 0 && fiche(mc).debugDefile()[1] > 0, "ouverte en haut, et elle défile");
            int[] p = fiche(mc).debugLigne("katon_meteores");
            fiche(mc).debugSouris(p[0], p[1]);
        });
        capture("8_liste");
        pas(2, mc -> {
            int[] p = fiche(mc).debugLigne("katon_soleil");
            for (int k = 0; k < 40; k++) fiche(mc).mouseScrolled(p[0], p[1], 0, -1);
            float[] d = fiche(mc).debugDefile();
            verifie(d[0] == d[1], "molette : jusqu'en bas, pas plus loin " + Arrays.toString(d));
            fiche(mc).debugSouris(-1, -1);
        });
        capture("9_liste_fin");
        pas(2, mc -> {
            float avant = fiche(mc).debugDefile()[0];
            touche(mc, InputConstants.KEY_5);
            verifie(fiche(mc).debugChoix() && fiche(mc).debugDefile()[0] == avant, "autre case : même liste, au même endroit");
            touche(mc, InputConstants.KEY_ESCAPE);
            touche(mc, InputConstants.KEY_5);
            verifie(fiche(mc).debugDefile()[0] == 0, "choix refermé puis rouvert : la liste repart du haut");
        });
        pas(5, mc -> clic(mc, fiche(mc).debugLigne("katon_boule")));
        pas(3, mc -> {
            verifie(recu("\"a\":\"echanger\",\"c\":4,\"d\":0") && !recu("poser"), "technique déjà posée ailleurs : les touches s'échangent, sans jeton");
            verifie("B".equals(TechniquesClient.cases().get(0).rang()) && "C".equals(TechniquesClient.cases().get(4).rang()), "échange entre deux rangs : chaque rang suit sa technique");
        });

        /* ---- gestes de la fiche */
        pas(30, mc -> TechniquesDemo.charger("empl_vide"));
        pas(5, mc -> {
            touche(mc, InputConstants.KEY_ESCAPE);
            clic(mc, fiche(mc).debugCase(3));
        });
        pas(5, mc -> clic(mc, fiche(mc).debugLigne("raiton_jugement")));
        pas(3, mc -> {
            verifie(recu("\"c\":3,\"id\":\"raiton_jugement\",\"jeton\":false"), "case vide : une technique de rang S, posée sans jeton " + TechniquesDemo.DEMANDES);
            verifie("S".equals(TechniquesClient.cases().get(3).rang()) && "S".equals(TechniquesClient.cases().get(2).rang()), "deux rangs S côte à côte");
        });
        pas(30, mc -> {
            touche(mc, InputConstants.KEY_ESCAPE);
            verifie(mc.gui.screen() instanceof FicheScreen, "Échap quitte le choix, pas la fiche");
            TechniquesDemo.charger("empl_jetons");
            touche(mc, InputConstants.KEY_3);
        });
        pas(5, mc -> clic(mc, fiche(mc).debugLigne("futon_vide")));
        pas(3, mc -> verifie(!recu("futon_vide") && fiche(mc).debugConfirmation(), "case prise : rien n'est envoyé avant la confirmation"));
        capture("10_confirmation");
        pas(2, mc -> {
            touche(mc, InputConstants.KEY_ESCAPE);
            verifie(mc.gui.screen() instanceof FicheScreen, "Échap ferme d'abord la confirmation");
        });
        pas(2, mc -> clic(mc, fiche(mc).debugLigne("futon_vide")));
        pas(3, mc -> touche(mc, InputConstants.KEY_RETURN));
        pas(3, mc -> verifie(recu("\"c\":2,\"id\":\"futon_vide\",\"jeton\":true") && TechniquesClient.etat().jetons() == 1,
            "confirmée : un rang C prend la place d'un rang S, avec un jeton"));
        capture("11_remplacee");
        pas(30, mc -> clic(mc, fiche(mc).debugLigne("katon_meteores")));
        pas(3, mc -> touche(mc, InputConstants.KEY_RETURN));
        pas(3, mc -> verifie(recu("\"c\":2,\"id\":\"katon_meteores\",\"jeton\":true") && TechniquesClient.prochain() == 0 && TechniquesClient.etat().jetons() == 0,
            "sans délai : la même case change de nouveau aussitôt, tant qu'il reste un jeton"));
        pas(30, mc -> clic(mc, fiche(mc).debugLigne("suiton_canon")));
        pas(3, mc -> touche(mc, InputConstants.KEY_RETURN));
        pas(3, mc -> {
            verifie(!recu("suiton_canon") && fiche(mc).debugConfirmation(), "plus de jeton : la confirmation le dit et rien ne part");
            touche(mc, InputConstants.KEY_ESCAPE);
        });
        pas(30, mc -> {
            int[] a = fiche(mc).debugCase(0), b = fiche(mc).debugCase(1);
            Screen s = mc.gui.screen();
            s.mouseClicked(souris(a), false);
            s.mouseDragged(souris(b), b[0] - a[0], 0);
            s.mouseReleased(souris(b));
        });
        pas(3, mc -> verifie(recu("\"a\":\"echanger\",\"c\":0,\"d\":1"), "glisser une case sur une autre : échange"));
        pas(30, mc -> {
            int[] a = fiche(mc).debugCase(4), b = fiche(mc).debugCase(5);
            Screen s = mc.gui.screen();
            s.mouseClicked(souris(a), false);
            s.mouseReleased(souris(b));
            verifie(recu("\"a\":\"echanger\",\"c\":4,\"d\":5"), "glisser plus vite qu'une image : c'est le relâchement qui compte");
        });
        pas(30, mc -> {
            touche(mc, InputConstants.KEY_ESCAPE);   // le choix de la touche 3 est resté ouvert
            int[] a = fiche(mc).debugCase(0), b = fiche(mc).debugCase(1);
            int n = TechniquesDemo.DEMANDES.size();
            Screen s = mc.gui.screen();
            s.mouseClicked(souris(a), false);
            s.mouseDragged(souris(b), b[0] - a[0], 0);   // le relâchement se perd
            s.mouseClicked(souris(new int[] {2, 200}), false);
            s.mouseReleased(souris(b));
            verifie(TechniquesDemo.DEMANDES.size() == n && !fiche(mc).debugChoix(), "relâchement perdu : le clic suivant n'échange rien");
        });

        /* ---- touches tenues */
        pas(5, mc -> {
            TechniquesDemo.charger("empl_rangee");
            tenir(mc, InputConstants.KEY_3);
            verifie(fiche(mc).debugChoix(), "chiffre tenu : le choix s'ouvre une fois, et reste");
            clavier(mc, InputConstants.KEY_DOWN, InputConstants.PRESS);
            clavier(mc, InputConstants.KEY_DOWN, InputConstants.REPEAT);
            clavier(mc, InputConstants.KEY_DOWN, InputConstants.REPEAT);   // la troisième : les deux rangs S sont déjà posés
            clavier(mc, InputConstants.KEY_DOWN, InputConstants.RELEASE);
            tenir(mc, InputConstants.KEY_RETURN);
            verifie(fiche(mc).debugConfirmation() && !recu("poser"), "Entrée tenue : la confirmation s'ouvre et rien ne part");
        });
        pas(5, mc -> {
            tenir(mc, InputConstants.KEY_ESCAPE);
            verifie(mc.gui.screen() instanceof FicheScreen f && f.debugChoix() && !f.debugConfirmation(), "Échap tenu : une seule étape en arrière");
            tenir(mc, InputConstants.KEY_RETURN);
            tenir(mc, InputConstants.KEY_RETURN);
            verifie(fiche(mc).debugConfirmation() && !recu("\"jeton\":true"), "Entrée deux fois dans la même image : rien ne part avant que la question soit à l'écran");
        });
        pas(3, mc -> {
            tenir(mc, InputConstants.KEY_RETURN);
            verifie(recu("\"c\":2,\"id\":\"katon_meteores\",\"jeton\":true"), "Entrée, puis Entrée de nouveau : la dépense part");
        });

        /* ---- l'état change sous l'écran */
        pas(30, mc -> {
            TechniquesDemo.charger("empl_rangee");
            touche(mc, InputConstants.KEY_ESCAPE);
            touche(mc, InputConstants.KEY_3);
        });
        pas(5, mc -> clic(mc, fiche(mc).debugLigne("futon_vide")));
        pas(3, mc -> {
            verifie(fiche(mc).debugConfirmation(), "confirmation ouverte");
            TechniquesDemo.vider(2);
            fiche(mc).refresh();
            verifie(!fiche(mc).debugConfirmation(), "case vidée puis fiche remise en page avant l'image suivante : confirmation fermée");
        });
        pas(30, mc -> {
            TechniquesDemo.charger("empl_vide");
            touche(mc, InputConstants.KEY_ESCAPE);
            touche(mc, InputConstants.KEY_4);
        });
        pas(30, mc -> {
            TechniquesDemo.verrouiller("On te porte.");
            verifie(fiche(mc).debugOuvert(), "porté sans que l'écran le sache : les cases semblent libres");
            clic(mc, fiche(mc).debugLigne("suiton_canon"));
        });
        pas(25, mc -> verifie(!fiche(mc).debugOuvert() && "On te porte.".equals(TechniquesClient.etat().verrou()),
            "refus du serveur : l'écran est redemandé, les cases s'éteignent"));
        capture("12_refus");
        pas(90, mc -> TechniquesDemo.verrouiller(null));
        pas(80, mc -> verifie(fiche(mc).debugOuvert(), "relevé : les cases reviennent"));
        pas(25, mc -> {
            TechniquesDemo.verrouiller("Tu es à terre.");
            EtatClient.recevoir("{\"v\":1,\"p\":\"A_TERRE\",\"c\":{\"vital\":\"A_TERRE\"}}");
        });
        pas(25, mc -> {
            verifie(!fiche(mc).debugOuvert(), "mis à terre, fiche ouverte : l'écran est redemandé sans attendre un clic");
            TechniquesDemo.verrouiller(null);
            EtatClient.clear();
        });
        pas(25, mc -> {
            verifie(fiche(mc).debugOuvert(), "relevé : redemandé aussi");
            TechniquesDemo.charger("empl_aucune");
            touche(mc, InputConstants.KEY_1);
            verifie(fiche(mc).debugChoix() && fiche(mc).debugListe().isEmpty(), "rien d'appris : le choix s'ouvre et le dit");
        });
        capture("13_rien_appris");

        /* ---- répartition par rang et délai : ce qu'un serveur peut encore régler */
        pas(2, mc -> {
            TechniquesDemo.charger("empl_rang_neuf");
            verifie(!TechniquesClient.sansRang() && rangs().equals("DDCCBBAS"), "message sans « libre » : chaque case attend son rang " + rangs());
        });
        capture("14_rang_vide");
        pas(2, mc -> {
            TechniquesDemo.charger("empl_rang_rangee");
            touche(mc, InputConstants.KEY_ESCAPE);
            touche(mc, InputConstants.KEY_3);
            List<String> l = fiche(mc).debugListe();
            verifie(l.size() == 8 && ordreRangs(l).equals("C") && l.getFirst().equals("katon_boule"), "par rang : seulement le rang C, dans l'ordre du serveur " + l);
            int[] p = fiche(mc).debugLigne("futon_vide");
            fiche(mc).debugSouris(p[0], p[1]);
        });
        capture("15_rang_liste");
        pas(2, mc -> clic(mc, fiche(mc).debugLigne("futon_vide")));
        capture("16_rang_confirmation");
        pas(3, mc -> touche(mc, InputConstants.KEY_RETURN));
        pas(3, mc -> verifie(recu("\"c\":2,\"id\":\"futon_vide\",\"jeton\":true") && TechniquesClient.prochain() > 6 * 86_400_000L, "par rang : le délai court après un changement"));
        pas(30, mc -> {
            TechniquesDemo.charger("empl_rang_delai");
            touche(mc, InputConstants.KEY_ESCAPE);
            touche(mc, InputConstants.KEY_3);
        });
        pas(5, mc -> clic(mc, fiche(mc).debugLigne("suiton_canon")));
        pas(3, mc -> touche(mc, InputConstants.KEY_RETURN));
        pas(3, mc -> verifie(fiche(mc).debugConfirmation() && !recu("poser"), "sous délai : la confirmation le dit et rien ne part"));
        capture("17_rang_delai");
        pas(2, mc -> {
            touche(mc, InputConstants.KEY_ESCAPE);
            verifie(fiche(mc).debugListe().size() == 8, "encore par rang");
            TechniquesDemo.liberer();
        });
        pas(3, mc -> verifie(fiche(mc).debugChoix() && fiche(mc).debugListe().size() == TechniquesClient.etat().techniques().size() && TechniquesClient.prochain() == 0,
            "le serveur passe en libre, fiche ouverte : la liste montre tout, le délai disparaît"));
        pas(5, mc -> {
            fiche(mc).debugSouris(-1, -1);
            touche(mc, InputConstants.KEY_ESCAPE);
            if (mc.gui.screen() != null) touche(mc, InputConstants.KEY_ESCAPE);
            verifie(mc.gui.screen() == null, "Échap ferme la fiche une fois revenu à la liste");
        });

        /* ---- éteint : tout redevient comme avant */
        pas(3, mc -> {
            TechniquesDemo.eteindre();
            style(1);
        });
        pas(5, mc -> {
            verifie("y".equals(barre(1)[1]), "éteint : la barre libre d'avant est intacte " + Arrays.toString(barre(1)));
            presser(mc, TouchesArmes.de(TouchesArmes.TECHNIQUES));
        });
        pas(5, mc -> {
            verifie(mc.gui.screen() != null && mc.gui.screen().getClass().getName().equals(PAQUET + "EcranTechniques"),
                "éteint : la touche ouvre l'écran du mod, vu " + mc.gui.screen());
            mc.setScreenAndShow(null);
        });
        pas(10, mc -> {
            System.out.println("[techniques] FIN, contrôles : " + controles + ", ratés : " + rates);
            mc.stop();
        });
    }

    /**
     * Appui comme au clavier : entre deux ticks, donc avant la lecture de {@code ArmesRegles} en début de tick. Pressée ici
     * même, en fin de tick, la touche serait parfois lue d'abord par le mod du combat : en développement, Fabric mélange
     * l'ordre des mods.
     */
    private static void presser(Minecraft mc, KeyMapping km) {
        mc.schedule(mc.wrapRunnable(() -> KeyMapping.click(KeyMappingHelper.getBoundKeyOf(km))));
    }

    private static boolean recu(String extrait) { return TechniquesDemo.DEMANDES.stream().anyMatch(d -> d.contains(extrait)); }

    /** Le rang de chaque case, dans l'ordre des touches (« - » = aucun). */
    private static String rangs() {
        StringBuilder b = new StringBuilder();
        TechniquesClient.cases().forEach(c -> b.append(c.rang().isEmpty() ? "-" : c.rang()));
        return b.toString();
    }

    /** Les rangs d'une liste, dans l'ordre où ils s'ouvrent : un rang coupé en deux y serait deux fois. */
    private static String ordreRangs(List<String> ids) {
        StringBuilder b = new StringBuilder();
        for (String id : ids) {
            String r = TechniquesClient.connue(id).rang();
            if (b.isEmpty() || !r.equals(b.substring(b.length() - 1))) b.append(r);
        }
        return b.toString();
    }

    private static FicheScreen fiche(Minecraft mc) { return (FicheScreen) mc.gui.screen(); }

    private static MouseButtonEvent souris(int[] p) {
        return new MouseButtonEvent(p[0], p[1], new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
    }

    /** La souris arrive, une image la voit ; le clic part trois ticks après, avant le pas suivant. */
    private static void clic(Minecraft mc, int[] p) {
        FicheScreen f = fiche(mc);
        f.debugSouris(p[0], p[1]);
        PAS.add(i + 1, new Pas(3, m -> {
            f.mouseClicked(souris(p), false);
            f.mouseReleased(souris(p));
            f.debugSouris(-1, -1);
        }));
    }

    /** Un événement du clavier comme SDL le donne : appui, répétition ou relâche. */
    private static void clavier(Minecraft mc, int code, int action) {
        mc.keyboardHandler.keyPress(mc.getWindow().handle(), action, Entrees.evenement(code, 0));
    }

    private static void tenir(Minecraft mc, int code) {
        clavier(mc, code, InputConstants.PRESS);
        for (int r = 0; r < 4; r++) clavier(mc, code, InputConstants.REPEAT);
        clavier(mc, code, InputConstants.RELEASE);
    }

    private static void touche(Minecraft mc, int code) { mc.gui.screen().keyPressed(Entrees.evenement(code, 0)); }

    /* ================================================================ mod du combat, par réflexion */

    /** Style n° n → ses coups, suivis des natures (que tous les styles savent lancer). */
    private static void catalogue() {
        String[][] coups = {{}, {"y", "xxy", "xxxy", "dash_y"}, {"claw_prise", "claw_crit"}, {"poing_crit", "poing_phenix"}, {"jambes_crit"},
            {"tanto_brise", "tanto_crit"}};
        try {
            Constructor<?> c = Class.forName(PAQUET + "Techniques$Tech").getDeclaredConstructors()[0];
            c.setAccessible(true);
            @SuppressWarnings("unchecked") Map<Integer, List<Object>> cat = (Map<Integer, List<Object>>) champ("Techniques", "CATALOGUE").get(null);
            for (int s = 1; s < coups.length; s++) {
                List<Object> l = new ArrayList<>();
                for (String id : coups[s]) l.add(c.newInstance(id, id, 120, 2, 0, 0, 0, List.of(), ""));
                for (String id : NATURES) l.add(c.newInstance(id, id, 160, 2, 0, 0, 0, List.of(), ""));
                cat.put(s, l);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Field champ(String classe, String nom) throws ReflectiveOperationException {
        Field f = Class.forName(PAQUET + classe).getDeclaredField(nom);
        f.setAccessible(true);
        return f;
    }

    private static Object appel(String classe, String nom, Object... args) {
        try {
            for (Method m : Class.forName(PAQUET + classe).getDeclaredMethods()) {
                if (!m.getName().equals(nom) || m.getParameterCount() != args.length) continue;
                m.setAccessible(true);
                return m.invoke(null, args);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        throw new IllegalStateException(classe + "." + nom);
    }

    private static String[] barre(int style) { return (String[]) appel("Techniques", "barre", style); }

    private static void placer(int style, String[] b) { appel("Techniques", "placer", style, b); }

    private static void style(int s) {
        try {
            champ("Styles", "local").setInt(null, s);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, List<String>> barres() {
        try {
            return (Map<String, List<String>>) champ("Reglages", "barres").get(appel("Reglages", "get"));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Screen ecranTechniques() {
        try {
            Constructor<?> c = Class.forName(PAQUET + "EcranTechniques").getDeclaredConstructor();
            c.setAccessible(true);
            return (Screen) c.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}

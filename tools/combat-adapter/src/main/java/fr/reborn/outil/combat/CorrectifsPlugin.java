package fr.reborn.outil.combat;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.List;

/** Défauts prouvés du plugin, corrigés sans ses sources (docs/technique/INTEGRATION_COMBAT.md). */
final class CorrectifsPlugin implements Etape, Opcodes {

    /** Blocs de chute offerts par le double saut : saut et double saut sur sol plat restent sous les 3 blocs sans dégât. */
    private static final float HAUTEUR_DOUBLE_SAUT = 4f;

    @Override
    public String nom() { return "Correctifs du plugin"; }

    @Override
    public void appliquer(Jar jar, Journal j) {
        ClassNode combat = jar.classe(Noms.P + "Combat"), pl = jar.classe(Noms.P + "RebornCombat"),
                arme = jar.classe(Noms.P + "Weapon"), arbre = jar.classe(Noms.P + "Arbre");
        if (combat == null || pl == null || arme == null || arbre == null) {
            j.erreur("classes du moteur introuvables");
            return;
        }
        defense(combat, j);
        sprint(combat, j);
        chuteAnnulee(combat, j);
        soinComplet(combat, j);
        jar.ranger(combat);
        tanto(arme, j);
        jar.ranger(arme);
        utilitaires(pl, jar, j);
        jar.ranger(pl);
        couts(jar, j);
        maitrise(arbre, j);
        jar.ranger(arbre);
        ClassNode envol = jar.classe(Noms.P + "Envol");
        chute(envol, j);
        if (envol != null) jar.ranger(envol);
    }

    /**
     * Le double saut monte de 3,5 à 5,5 blocs et la chute repartait de zéro au départ : sauter sur place blessait, et la
     * blessure coupait la course de chakra. Sa hauteur est comptée en moins ; tomber d'une falaise fait toujours mal.
     */
    private void chute(ClassNode c, Journal j) {
        List<AbstractInsnNode> l = Code.chercher(Code.methode(c, "saut"), x -> Code.appel(x, null, "setFallDistance"));
        AbstractInsnNode zero = l.size() == 1 ? Code.precedente(l.getFirst()) : null;
        if (zero == null || zero.getOpcode() != FCONST_0) {
            j.alerte("chute du double saut : point d'accroche absent (déjà corrigé ?)");
            return;
        }
        Code.methode(c, "saut").instructions.set(zero, new LdcInsnNode(-HAUTEUR_DOUBLE_SAUT));
        j.fait("retomber de son propre double saut ne blesse plus");
    }

    /** Parade, esquive et garde se décidaient à la même priorité que le KO de ShinobiCore : ordre non garanti. */
    private void defense(ClassNode c, Journal j) {
        MethodNode m = Code.methode(c, "onDamage");
        if (m != null && m.visibleAnnotations != null) for (AnnotationNode a : m.visibleAnnotations) {
            if (!a.desc.endsWith("/EventHandler;") || a.values == null) continue;
            for (int i = 0; i < a.values.size(); i += 2) {
                if (a.values.get(i).equals("priority") && a.values.get(i + 1) instanceof String[] e && e[1].equals("HIGH")) {
                    a.values.set(i + 1, new String[] {e[0], "NORMAL"});
                    j.fait("défenses décidées avant le KO (priorité NORMAL)");
                    return;
                }
            }
        }
        j.alerte("priorité des défenses : point d'accroche absent (déjà corrigé ?)");
    }

    /** Courir bloquait gratuitement tout coup de face, sans garde ni jauge. */
    private void sprint(ClassNode c, Journal j) {
        MethodNode m = Code.methode(c, "onDamage");
        List<AbstractInsnNode> l = Code.chercher(m, x -> Code.appel(x, null, "isSprinting") || Code.appel(x, null, "sprinting"));
        if (m != null && l.isEmpty()) {
            j.fait("blocage en courant : déjà corrigé par le développeur");
            return;
        }
        if (l.size() != 1 || !Code.appel(l.getFirst(), null, "isSprinting")) {
            j.alerte("blocage en courant : point d'accroche absent (déjà corrigé ?)");
            return;
        }
        m.instructions.insertBefore(l.get(0), new InsnNode(POP));
        m.instructions.set(l.get(0), new InsnNode(ICONST_0));
        j.fait("courir ne bloque plus les coups");
    }

    /**
     * Le moteur annule toute chute d'un joueur, même sans style, pour son double saut : chez Reborn la chute blesse, et celle du
     * double saut est déjà comptée en moins ({@link #chute}). La branche ne vaut plus que pour le PNJ d'entraînement.
     */
    private void chuteAnnulee(ClassNode c, Journal j) {
        MethodNode m = Code.methode(c, "onDamage");
        List<AbstractInsnNode> chutes = Code.chercher(m, x -> Code.champ(x, GETSTATIC, "org/bukkit/event/entity/EntityDamageEvent$DamageCause", "FALL"));
        if (m != null && chutes.isEmpty()) {
            j.fait("chute des joueurs : déjà corrigé par le développeur");
            return;
        }
        AbstractInsnNode i = chutes.size() == 1 ? Code.suivante(chutes.getFirst()) : null;   // « cause != FALL » : sortie de la branche
        for (int k = 0; i != null && k < 3; k++) i = Code.suivante(i);                       // ev, getEntity(), instanceof
        if (!(i instanceof TypeInsnNode t) || t.getOpcode() != INSTANCEOF || !t.desc.equals("org/bukkit/entity/Player")
                || !(Code.suivante(i) instanceof JumpInsnNode s) || s.getOpcode() != IFNE) {
            j.erreur("chute des joueurs : code changé, un joueur ne se blesserait plus en tombant");
            return;
        }
        m.instructions.insertBefore(i, new InsnNode(POP));
        m.instructions.set(i, new InsnNode(ICONST_0));
        j.fait("la chute blesse de nouveau les joueurs");
    }

    /** La coupe finale rendait toute la vie, la faim et effaçait les effets : chez Reborn, vie et blessures durent. */
    private void soinComplet(ClassNode c, Journal j) {
        MethodNode m = Code.methode(c, "zandatsuReward");
        List<AbstractInsnNode> l = Code.chercher(m, x -> x instanceof org.objectweb.asm.tree.MethodInsnNode a
                && List.of("setHealth", "setFoodLevel", "setSaturation", "removePotionEffect").contains(a.name));
        for (AbstractInsnNode i : l) {
            // Une vie est un double (deux cases de pile), les autres arguments tiennent sur une.
            m.instructions.insertBefore(i, new InsnNode(((org.objectweb.asm.tree.MethodInsnNode) i).name.equals("setHealth") ? POP2 : POP));
            m.instructions.set(i, new InsnNode(POP));
        }
        if (l.size() == 4) j.fait("la coupe finale ne soigne plus entièrement (jauge rendue seulement)");
        else j.alerte("coupe finale : " + l.size() + " soin(s) retiré(s) sur 4");
    }

    /** Le Tantō posait le marqueur des Chaînes : il était reconnu comme l'autre arme. */
    private void tanto(ClassNode c, Journal j) {
        MethodNode m = Code.methode(c, "createTanto");
        String bon = null;
        for (MethodNode x : c.methods) if (x.name.startsWith("lambda$createTanto$")) bon = x.name;
        for (AbstractInsnNode i : Code.chercher(m, x -> x instanceof InvokeDynamicInsnNode)) {
            Object[] a = ((InvokeDynamicInsnNode) i).bsmArgs;
            for (int k = 0; k < a.length; k++) {
                if (a[k] instanceof Handle h && h.getName().startsWith("lambda$createChaines$") && bon != null) {
                    a[k] = new Handle(h.getTag(), h.getOwner(), bon, h.getDesc(), h.isInterface());
                    j.fait("le Tantō porte son propre marqueur");
                    return;
                }
            }
        }
        // Corrigé par le développeur : createTanto pose sa propre lambda, qui écrit TAG_TANTO et rien d'autre.
        for (AbstractInsnNode i : Code.chercher(m, x -> x instanceof InvokeDynamicInsnNode)) {
            for (Object a : ((InvokeDynamicInsnNode) i).bsmArgs) {
                if (!(a instanceof Handle h) || !h.getName().equals(bon)) continue;
                List<AbstractInsnNode> marques = Code.chercher(Code.methode(c, bon), x -> x instanceof org.objectweb.asm.tree.FieldInsnNode f && f.name.startsWith("TAG_"));
                if (marques.size() == 1 && Code.champ(marques.getFirst(), GETSTATIC, c.name, "TAG_TANTO")) {
                    j.fait("marqueur du Tantō : déjà corrigé par le développeur");
                    return;
                }
            }
        }
        j.alerte("marqueur du Tantō : point d'accroche absent (déjà corrigé ?)");
    }

    /**
     * Les coûts sont bornés à 100 (jauge du mod) ; en points de chakra Reborn ils se comptent en milliers. Une borne oubliée
     * rend ses techniques presque gratuites : tout écart est une erreur.
     */
    private void couts(Jar jar, Journal j) {
        int n = 0;
        for (String[] ou : new String[][] {{"RebornCombat", "loadSettings", "8"}, {"Hakke", "couts", "1"}, {"Uchiha", "borne", "1"}}) {
            ClassNode c = jar.classe(Noms.P + ou[0]);
            MethodNode m = Code.methode(c, ou[1]);
            List<AbstractInsnNode> bornes = Code.chercher(m, x -> x instanceof IntInsnNode i && i.operand == 100
                    && Code.precedente(x) != null && Code.precedente(x).getOpcode() == ICONST_0);
            if (bornes.size() != Integer.parseInt(ou[2])) {
                j.erreur("borne des coûts : " + ou[0] + "." + ou[1] + ", " + bornes.size() + " trouvée(s) au lieu de " + ou[2] + " (déjà levée ?)");
                continue;
            }
            for (AbstractInsnNode i : bornes) m.instructions.set(i, new LdcInsnNode(1_000_000));
            n += bornes.size();
            jar.ranger(c);
        }
        if (n == 10) j.fait("coûts en points de chakra Reborn (" + n + " bornes levées)");
    }

    /** /heal contourne le KO et prend le nom d'une commande Reborn ; keep-inventory change les règles de mort. */
    private void utilitaires(ClassNode c, Jar jar, Journal j) {
        MethodNode m = Code.methode(c, "onEnable");
        String util = Noms.P + "Utilitaires";
        List<AbstractInsnNode> debut = Code.chercher(m, x -> x instanceof TypeInsnNode t && t.getOpcode() == NEW && t.desc.equals(util));
        if (debut.size() != 1) {
            j.alerte("utilitaires (/heal, /keepinventory) : point d'accroche absent (déjà retirés ?)");
            return;
        }
        AbstractInsnNode fin = debut.get(0);
        while (fin != null && !Code.appel(fin, "org/bukkit/Bukkit", "getScheduler")) fin = fin.getNext();
        if (fin == null) {
            j.erreur("utilitaires : fin du bloc introuvable dans onEnable");
            return;
        }
        // Tout le bloc part, images comprises : la boucle disparaît, il ne reste qu'une suite d'instructions droite.
        for (AbstractInsnNode i = debut.get(0); i != fin; ) {
            AbstractInsnNode suivante = i.getNext();
            m.instructions.remove(i);
            i = suivante;
        }
        if (m.localVariables != null) m.localVariables.clear();
        jar.entrees.keySet().removeIf(n -> n.equals(util + ".class") || n.startsWith(util + "$"));
        j.fait("/heal, /cd, /keepinventory et la garde de l'inventaire à la mort retirés");
    }

    /** Un joueur ne meurt presque jamais chez Reborn : sa maîtrise se gagne à la mise à terre (pont), pas à la mort. */
    private void maitrise(ClassNode c, Journal j) {
        MethodNode m = Code.methode(c, "onDeath");
        List<AbstractInsnNode> l = Code.chercher(m, x -> Code.champ(x, GETFIELD, Noms.P + "RebornCombat", "arbreXpKillJoueur"));
        if (l.size() != 1) {
            j.alerte("maîtrise à la mort : point d'accroche absent (déjà corrigé ?)");
            return;
        }
        m.instructions.insertBefore(l.get(0), new InsnNode(POP));
        m.instructions.set(l.get(0), new InsnNode(ICONST_0));
        j.fait("maîtrise contre un joueur gagnée au KO, plus à la mort");
    }
}

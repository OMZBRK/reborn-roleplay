package com.reborn.shinobicreatures.ia;

import com.reborn.shinobicreatures.Reglages;
import com.reborn.shinobicreatures.monde.Joueurs;
import com.reborn.shinobicreatures.monde.Registre;
import com.reborn.shinobicreatures.regles.Regles;

import java.util.function.Supplier;

/** Ce qu'une créature connaît du monde autour d'elle. */
public record Milieu(Supplier<Reglages> reglages, Supplier<Regles> regles, Registre registre, Joueurs joueurs,
                     Cibles cibles, Coups coups) {}

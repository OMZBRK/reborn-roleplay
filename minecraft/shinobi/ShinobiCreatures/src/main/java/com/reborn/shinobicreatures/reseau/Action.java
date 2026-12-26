package com.reborn.shinobicreatures.reseau;

/** Ce que fait la créature, vu du client. L'ordre est celui du canal (docs/technique/CREATURES.md §1) : ne pas y toucher. */
public enum Action {
    RIEN, AVERTIT, ATTAQUE, PREPARE, CHARGE, BONDIT, ETOURDIE
}

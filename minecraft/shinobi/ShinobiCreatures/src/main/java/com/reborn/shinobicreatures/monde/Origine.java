package com.reborn.shinobicreatures.monde;

import java.util.Locale;

/** D'où vient une créature : apparue toute seule, ou posée par le staff (comptée à part, avec une fin). */
public enum Origine {
    AUTO, STAFF;

    public String id() { return name().toLowerCase(Locale.ROOT); }
}

package com.Ko_Combine_Catalog.hullmods.MobileFactory;

import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;

public class MobileFactoryHullMod extends BaseHullMod {

    public static final String HULLMOD_ID = "kocc_mobile_factory";


    @Override
    public void applyEffectsBeforeShipCreation(ShipAPI.HullSize hullSize,
                                              MutableShipStatsAPI stats,
                                              String id) {
        // Optional: slight maintenance/logistics trade-off if desired
    }

    @Override
    public String getDescriptionParam(int index, ShipAPI.HullSize hullSize) {
        switch (index) {
            case 0:
                return String.valueOf((int) MobileFactorySettings.getFrigateYield());
            case 1:
                return String.valueOf((int) MobileFactorySettings.getDestroyerYield());
            case 2:
                return String.valueOf((int) MobileFactorySettings.getCruiserYield());
            case 3:
                return String.valueOf((int) MobileFactorySettings.getCapitalYield());
            default:
                return null;
        }
    }

}

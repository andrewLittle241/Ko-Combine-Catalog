package com.Ko_Combine_Catalog.hullmods.MobileFactory;

import org.magiclib.util.MagicSettings;

public class MobileFactorySettings {

    public static final String MOD_ID = "ko_combine_catalog";
    //public static final String SECTION = "mobileFactory";

    public static float getFrigateYield() {
        return MagicSettings.getFloat(MOD_ID, "mobileFactory_supplies_frigate");
    }

    public static float getDestroyerYield() {
        return MagicSettings.getFloat(MOD_ID, "mobileFactory_supplies_destroyer");
    }

    public static float getCruiserYield() {
        return MagicSettings.getFloat(MOD_ID, "mobileFactory_supplies_cruiser");
    }

    public static float getCapitalYield() {
        return MagicSettings.getFloat(MOD_ID, "mobileFactory_supplies_capital");
    }

    public static float getExtraFactoryMultiplier() {
        return MagicSettings.getFloat(MOD_ID, "mobileFactory_extra_factory_multiplier");
    }

    public static boolean shouldClampToCargoSpace() {
        return MagicSettings.getBoolean(MOD_ID, "mobileFactory_clamp_to_cargo_space");
    }
}

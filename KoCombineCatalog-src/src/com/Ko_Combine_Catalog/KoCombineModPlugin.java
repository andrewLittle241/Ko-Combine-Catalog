package com.Ko_Combine_Catalog;

import com.Ko_Combine_Catalog.hullmods.MobileFactory.MobileFactoryCampaignListener;
import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorAPI;

public class KoCombineModPlugin extends BaseModPlugin {

    @Override
    public void onGameLoad(boolean newGame) {
        SectorAPI sector = Global.getSector();
        Global.getLogger(KoCombineModPlugin.class).info("MF: listener registered on game load");
        if (sector == null) {
            return;
        }

        // Attach the listener every time a game starts or a save loads
        MobileFactoryCampaignListener listener = new MobileFactoryCampaignListener();
        sector.addTransientListener(listener);
        sector.getListenerManager().addListener(listener, true);
    }
}

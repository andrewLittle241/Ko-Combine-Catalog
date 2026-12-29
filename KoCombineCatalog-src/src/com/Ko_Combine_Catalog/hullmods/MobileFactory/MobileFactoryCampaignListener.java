package com.Ko_Combine_Catalog.hullmods.MobileFactory;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCampaignEventListener;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import java.util.Map;

public class MobileFactoryCampaignListener extends BaseCampaignEventListener {

    public MobileFactoryCampaignListener() {
        super(false);
    }

    @Override
    public void reportBattleFinished(CampaignFleetAPI primaryWinner, BattleAPI battle) {
        Map<String, Object> persistent = Global.getSector().getPersistentData();

        if (battle == null || !battle.isPlayerInvolved()) {
            // Discard any stray pending tally so an unrelated AI-vs-AI fight can't leak in
            persistent.remove(MobileFactoryCombatPlugin.PERSISTENT_KEY);
            return;
        }

        awardPendingSupplies(persistent);
    }

    private void awardPendingSupplies(Map<String, Object> persistent) {
        @SuppressWarnings("unchecked")
        Map<ShipAPI.HullSize, Integer> pending =
                (Map<ShipAPI.HullSize, Integer>) persistent.remove(MobileFactoryCombatPlugin.PERSISTENT_KEY);

        CampaignFleetAPI playerFleet = Global.getSector().getPlayerFleet();
        if (playerFleet == null || pending == null || pending.isEmpty()) {
            return;
        }

        int factoryCount = countFactories(playerFleet);
        if (factoryCount <= 0) {
            return;
        }

        float totalSupplies = 0f;
        for (Map.Entry<ShipAPI.HullSize, Integer> entry : pending.entrySet()) {
            totalSupplies += entry.getValue() * yieldForSize(entry.getKey());
        }

        float extraMult = MobileFactorySettings.getExtraFactoryMultiplier();
        float multiplier = 1f + extraMult * (factoryCount - 1);
        int suppliesToAdd = Math.round(totalSupplies * multiplier);

        CargoAPI cargo = playerFleet.getCargo();
        if (MobileFactorySettings.shouldClampToCargoSpace()) {
            int freeSpace = Math.max(0, (int) Math.floor(cargo.getSpaceLeft()));
            suppliesToAdd = Math.min(suppliesToAdd, freeSpace);
        }

        if (suppliesToAdd <= 0) {
            return;
        }

        cargo.addSupplies(suppliesToAdd);

        playerFleet.addFloatingText(
                "+" + suppliesToAdd + " Supplies (Mobile Factory)",
                Global.getSettings().getColor("textFriendColor"),
                2f
        );
    }

    private int countFactories(CampaignFleetAPI fleet) {
        int count = 0;
        for (FleetMemberAPI member : fleet.getFleetData().getMembersListCopy()) {
            if (member.getVariant() != null
                    && member.getVariant().hasHullMod(MobileFactoryHullMod.HULLMOD_ID)) {
                count++;
            }
        }
        return count;
    }

    // Replace yieldForSize():
    private float yieldForSize(ShipAPI.HullSize size) {
        if (size == null) return 0f;
        switch (size) {
            case FRIGATE:
                return MobileFactorySettings.getFrigateYield();
            case DESTROYER:
                return MobileFactorySettings.getDestroyerYield();
            case CRUISER:
                return MobileFactorySettings.getCruiserYield();
            case CAPITAL_SHIP:
                return MobileFactorySettings.getCapitalYield();
            default:
                return 0f;
        }
    }

}

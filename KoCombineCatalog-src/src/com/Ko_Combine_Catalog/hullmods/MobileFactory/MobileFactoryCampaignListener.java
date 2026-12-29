package com.Ko_Combine_Catalog.hullmods.MobileFactory;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCampaignEventListener;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.listeners.ShowLootListener;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import java.util.Map;

public class MobileFactoryCampaignListener extends BaseCampaignEventListener implements ShowLootListener {

    private static final String PENDING_SUPPLIES_KEY = "$mobileFactory_pendingSupplies";

    public MobileFactoryCampaignListener() {
        super(false);
    }

    @Override
    public void reportBattleFinished(CampaignFleetAPI primaryWinner, BattleAPI battle) {
        if (battle != null && battle.isPlayerInvolved() && MobileFactoryCombatPlugin.ACTIVE_INSTANCE != null) {
            MobileFactoryCombatPlugin.ACTIVE_INSTANCE.flushToPersistentData();
            MobileFactoryCombatPlugin.ACTIVE_INSTANCE = null;
        }
        Map<String, Object> persistent = Global.getSector().getPersistentData();
        Global.getLogger(MobileFactoryCampaignListener.class)
                .info("MF: reportBattleFinished fired. playerInvolved="
                        + (battle != null && battle.isPlayerInvolved())
                        + " pending=" + persistent.get(MobileFactoryCombatPlugin.PERSISTENT_KEY));

        if (battle == null || !battle.isPlayerInvolved()) {
            // Discard any stray pending tally so an unrelated AI-vs-AI fight can't leak in
            persistent.remove(MobileFactoryCombatPlugin.PERSISTENT_KEY);
            return;
        }

        queuePendingSupplies(persistent);
    }

    private void queuePendingSupplies(Map<String, Object> persistent) {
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

        Global.getLogger(MobileFactoryCampaignListener.class)
                .info("MF: factoryCount=" + factoryCount
                        + " totalSupplies=" + totalSupplies
                        + " queuedSupplies=" + suppliesToAdd);

        if (suppliesToAdd <= 0) {
            return;
        }

        int existing = 0;
        Object currentObj = persistent.get(PENDING_SUPPLIES_KEY);
        if (currentObj instanceof Integer) {
            existing = (Integer) currentObj;
        }
        persistent.put(PENDING_SUPPLIES_KEY, existing + suppliesToAdd);
        Global.getSector().getCampaignUI().addMessage(
                "Mobile Factory queued +" + suppliesToAdd + " supplies for salvage.",
                Global.getSettings().getColor("textFriendColor")
        );
    }

    @Override
    public void reportAboutToShowLootToPlayer(CargoAPI loot, InteractionDialogAPI dialog) {
        if (loot == null) {
            return;
        }

        Map<String, Object> persistent = Global.getSector().getPersistentData();

        // Force-flush and queue right before reading so early loot screens still receive supplies
        if (MobileFactoryCombatPlugin.ACTIVE_INSTANCE != null) {
            MobileFactoryCombatPlugin.ACTIVE_INSTANCE.flushToPersistentData();
            MobileFactoryCombatPlugin.ACTIVE_INSTANCE = null;
        }
        if (persistent.containsKey(MobileFactoryCombatPlugin.PERSISTENT_KEY)) {
            queuePendingSupplies(persistent);
        }

        Object pendingObj = persistent.remove(PENDING_SUPPLIES_KEY);
        Global.getLogger(MobileFactoryCampaignListener.class)
                .info("MF: reportAboutToShowLootToPlayer fired. pending=" + pendingObj);

        if (!(pendingObj instanceof Integer)) {
            return;
        }

        int suppliesToAdd = (Integer) pendingObj;
        if (suppliesToAdd <= 0) {
            return;
        }

        loot.addSupplies(suppliesToAdd);
        Global.getLogger(MobileFactoryCampaignListener.class)
                .info("MF: added " + suppliesToAdd + " supplies to loot dialog");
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

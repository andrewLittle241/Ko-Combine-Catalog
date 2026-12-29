package com.Ko_Combine_Catalog.hullmods.MobileFactory;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import com.Ko_Combine_Catalog.hullmods.MobileFactory.MobileFactoryHullMod;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MobileFactoryCombatPlugin extends BaseEveryFrameCombatPlugin {

    public static final String PERSISTENT_KEY = "$mobileFactory_pendingKills";


    private CombatEngineAPI engine;
    private final Set<String> countedShipIds = new HashSet<>();
    private final Map<ShipAPI.HullSize, Integer> killCounts = new EnumMap<>(ShipAPI.HullSize.class);
    private boolean playerHasFactory = false;

    @Override
    public void init(CombatEngineAPI engine) {
        this.engine = engine;
        for (ShipAPI.HullSize size : ShipAPI.HullSize.values()) {
            killCounts.put(size, 0);
        }
    }

    @Override
    public void advance(float amount, List<InputEventAPI> events) {
        if (engine == null || engine.isPaused()) {
            return;
        }

        List<ShipAPI> ships = engine.getShips();
        if (ships == null) {
            return;
        }

        for (ShipAPI ship : ships) {
            if (ship == null || ship.isFighter() || ship.isDrone()) {
                continue;
            }

            if (ship.getOwner() == 0 && !playerHasFactory) {
                if (ship.getVariant() != null
                        && ship.getVariant().hasHullMod(MobileFactoryHullMod.HULLMOD_ID)) {
                    playerHasFactory = true;
                }
            }

            if (ship.getOwner() == 1 && (ship.isHulk() || ship.getHitpoints() <= 0f)) {
                String id = ship.getId();
                if (id != null && countedShipIds.add(id)) {
                    ShipAPI.HullSize size = ship.getHullSize();
                    killCounts.put(size, killCounts.getOrDefault(size, 0) + 1);
                }
            }
        }

        if (engine.getCombatUI() == null) {
            flushToPersistentData();
        }
    }

    private void flushToPersistentData() {
        if (!playerHasFactory || countedShipIds.isEmpty()) {
            return;
        }

        Map<String, Object> persistent = Global.getSector().getPersistentData();
        @SuppressWarnings("unchecked")
        Map<ShipAPI.HullSize, Integer> pending =
                (Map<ShipAPI.HullSize, Integer>) persistent.get(PERSISTENT_KEY);

        if (pending == null) {
            pending = new EnumMap<>(ShipAPI.HullSize.class);
            persistent.put(PERSISTENT_KEY, pending);
        }

        for (Map.Entry<ShipAPI.HullSize, Integer> entry : killCounts.entrySet()) {
            int current = pending.getOrDefault(entry.getKey(), 0);
            pending.put(entry.getKey(), current + entry.getValue());
        }

        killCounts.clear();
        countedShipIds.clear();
    }
}

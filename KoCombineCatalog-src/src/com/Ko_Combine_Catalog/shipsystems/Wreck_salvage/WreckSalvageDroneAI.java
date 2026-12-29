package com.Ko_Combine_Catalog.shipsystems.Wreck_Salvage;

import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipSystemAIScript;
import com.fs.starfarer.api.combat.ShipSystemAPI;
import com.fs.starfarer.api.combat.ShipwideAIFlags;
import org.lwjgl.util.vector.Vector2f;

public class WreckSalvageDroneAI implements ShipSystemAIScript {

    private ShipAPI ship;
    private ShipSystemAPI system;

    @Override
    public void init(ShipAPI ship, ShipSystemAPI system, ShipwideAIFlags flags, CombatEngineAPI engine) {
        this.ship = ship;
        this.system = system;
    }

    @Override
    public void advance(float amount, Vector2f missileDangerDir, Vector2f collisionDangerDir, ShipAPI target) {
        if (ship == null || system == null) return;
        if (system.isActive() || system.getCooldownRemaining() > 0f) return;

        ShipAPI wreck = WreckSalvageDroneSystem.findWreckInFront(
                ship,
                WreckSalvageDroneSystem.MAX_RANGE,
                WreckSalvageDroneSystem.CONE_HALF_ANGLE
        );
        if (wreck != null) {
            ship.useSystem();
        }
    }
}

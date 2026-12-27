package com.Ko_Combine_Catalog.shipsystems.Nebula_Cloud;

import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipSystemAIScript;
import com.fs.starfarer.api.combat.ShipSystemAPI;
import com.fs.starfarer.api.combat.ShipwideAIFlags;
import java.util.List;
import org.lazywizard.lazylib.MathUtils;
import org.lazywizard.lazylib.combat.AIUtils;
import org.lazywizard.lazylib.VectorUtils;

import org.lwjgl.util.vector.Vector2f;

public class NebulaDeploymentAI implements ShipSystemAIScript {

    private ShipAPI ship;
    private ShipSystemAPI system;
    private float evaluationCooldown = 0f;

    @Override
    public void init(ShipAPI ship, ShipSystemAPI system, ShipwideAIFlags flags, CombatEngineAPI engine) {
        this.ship = ship;
        this.system = system;
    }

    @Override
    public void advance(float amount, Vector2f missileDangerDir, Vector2f collisionDangerDir, ShipAPI target) {
        if (ship == null || system == null || system.isCoolingDown() || system.isActive()) {
            return;
        }

        evaluationCooldown -= amount;
        if (evaluationCooldown > 0f) return;
        evaluationCooldown = 0.5f;

        List<ShipAPI> enemies = AIUtils.getNearbyEnemies(ship, 1200f);
        if (enemies.isEmpty()) return;

        for (ShipAPI enemy : enemies) {
            if (enemy.isFighter() || enemy.isDrone()) continue;
            float angleToEnemy = Math.abs(MathUtils.getShortestRotation(
                    ship.getFacing(),
                    VectorUtils.getAngle(ship.getLocation(), enemy.getLocation())
            ));
            if (angleToEnemy <= 45f) {
                ship.useSystem();
                break;
            }
        }
    }
}

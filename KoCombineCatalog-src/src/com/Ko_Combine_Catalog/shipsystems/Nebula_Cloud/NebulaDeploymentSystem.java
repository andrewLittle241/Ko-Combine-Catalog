package com.Ko_Combine_Catalog.shipsystems.Nebula_Cloud;

import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript;
import java.awt.Color;
import org.lazywizard.lazylib.MathUtils;
import org.lwjgl.util.vector.Vector2f;

public class NebulaDeploymentSystem extends BaseShipSystemScript {

    private static final float DEPLOY_DISTANCE_AHEAD = 420f;
    private static final float CLOUD_RADIUS = 380f;
    private static final float CLOUD_DURATION = 9.0f;
    private static final float DRIFT_SPEED_FACTOR = 0.25f;

    private boolean deployedThisActivation = false;

    @Override
    public void apply(MutableShipStatsAPI stats, String id, State state, float effectLevel) {
        ShipAPI ship = (ShipAPI) stats.getEntity();
        if (ship == null) return;

        CombatEngineAPI engine = ship.getOwner() >= 0
                ? com.fs.starfarer.api.Global.getCombatEngine()
                : null;
        if (engine == null) return;

        NebulaCloudCombatPlugin plugin = NebulaCloudCombatPlugin.getOrRegister(engine);
        if (plugin == null) return;

        if (!deployedThisActivation && effectLevel >= 0.5f) {
            deployedThisActivation = true;

            float forwardDistance = ship.getCollisionRadius() + DEPLOY_DISTANCE_AHEAD;
            Vector2f spawnPos = MathUtils.getPointOnCircumference(
                    ship.getLocation(),
                    forwardDistance,
                    ship.getFacing()
            );

            Vector2f driftVel = new Vector2f(
                    ship.getVelocity().x * DRIFT_SPEED_FACTOR,
                    ship.getVelocity().y * DRIFT_SPEED_FACTOR
            );

            NebulaCloudZone zone = new NebulaCloudZone(
                    spawnPos,
                    driftVel,
                    CLOUD_RADIUS,
                    CLOUD_DURATION,
                    ship
            );
            plugin.addCloud(zone);

            engine.spawnEmpArcVisual(
                    ship.getLocation(),
                    ship,
                    spawnPos,
                    null,
                    12f,
                    new Color(120, 180, 230, 160),
                    new Color(210, 240, 255, 220)
            );
        }
    }

    @Override
    public void unapply(MutableShipStatsAPI stats, String id) {
        deployedThisActivation = false;
    }

    @Override
    public StatusData getStatusData(int index, State state, float effectLevel) {
        if (index == 0) {
            return new StatusData("projecting nebula screen ahead", false);
        }
        return null;
    }
}

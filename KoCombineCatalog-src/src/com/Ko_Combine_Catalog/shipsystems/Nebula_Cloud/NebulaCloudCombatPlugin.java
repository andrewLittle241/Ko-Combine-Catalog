package com.Ko_Combine_Catalog.shipsystems.Nebula_Cloud;

import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.util.IntervalUtil;
import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.lazywizard.lazylib.MathUtils;
import org.lwjgl.util.vector.Vector2f;

public class NebulaCloudCombatPlugin extends BaseEveryFrameCombatPlugin {

    public static final String DATA_KEY = "nebula_deployment_plugin_instance";
    public static final String STAT_SOURCE_ID = "nebula_cloud_range_debuff";

    // 0.70f = 30% weapon range reduction while inside the cloud
    private static final float RANGE_MULT = 0.70f;
    private static final float DEBUFF_LINGER_SECONDS = 0.35f;

    private static final Color CLOUD_COLOR = new Color(115, 165, 210, 85);

    private CombatEngineAPI engine;
    private final List<NebulaCloudZone> activeClouds = new ArrayList<>();
    private final Map<ShipAPI, Float> debuffedShipsRemaining = new HashMap<>();
    private final IntervalUtil checkInterval = new IntervalUtil(0.1f, 0.15f);

    public static NebulaCloudCombatPlugin getOrRegister(CombatEngineAPI engine) {
        if (engine == null) return null;
        Object existing = engine.getCustomData().get(DATA_KEY);
        if (existing instanceof NebulaCloudCombatPlugin) {
            return (NebulaCloudCombatPlugin) existing;
        }
        NebulaCloudCombatPlugin plugin = new NebulaCloudCombatPlugin();
        engine.getCustomData().put(DATA_KEY, plugin);
        engine.addPlugin(plugin);
        return plugin;
    }

    public void addCloud(NebulaCloudZone zone) {
        if (zone != null) {
            activeClouds.add(zone);
        }
    }

    @Override
    public void init(CombatEngineAPI engine) {
        this.engine = engine;
        engine.getCustomData().put(DATA_KEY, this);
    }

    @Override
    public void advance(float amount, List<InputEventAPI> events) {
        if (engine == null || engine.isPaused()) return;

        // 1. Advance clouds and emit nebula particles
        Iterator<NebulaCloudZone> cloudIter = activeClouds.iterator();
        while (cloudIter.hasNext()) {
            NebulaCloudZone zone = cloudIter.next();
            zone.elapsed += amount;
            if (zone.isExpired()) {
                cloudIter.remove();
                continue;
            }

            zone.location.x += zone.velocity.x * amount;
            zone.location.y += zone.velocity.y * amount;

            zone.particleTimer -= amount;
            if (zone.particleTimer <= 0f) {
                zone.particleTimer = 0.08f;
                spawnCloudParticles(zone);
            }
        }

        // 2. Periodically evaluate which ships are inside any active cloud
        checkInterval.advance(amount);
        if (checkInterval.intervalElapsed()) {
            refreshShipTimers(checkInterval.getElapsed());
        }

        // 3. Apply/maintain range modifiers and expire stale debuffs
        updateShipRangeModifiers(amount);
    }

    private void spawnCloudParticles(NebulaCloudZone zone) {
        float fade = Math.min(1f, zone.getRemainingRatio() * 2.5f);
        Color tint = new Color(
                CLOUD_COLOR.getRed(),
                CLOUD_COLOR.getGreen(),
                CLOUD_COLOR.getBlue(),
                Math.max(10, Math.round(CLOUD_COLOR.getAlpha() * fade))
        );

        int count = 3;
        for (int i = 0; i < count; i++) {
            Vector2f offset = MathUtils.getRandomPointInCircle(new Vector2f(), zone.radius * 0.85f);
            Vector2f pos = Vector2f.add(zone.location, offset, null);
            Vector2f vel = new Vector2f(
                    zone.velocity.x + MathUtils.getRandomNumberInRange(-18f, 18f),
                    zone.velocity.y + MathUtils.getRandomNumberInRange(-18f, 18f)
            );
            float size = MathUtils.getRandomNumberInRange(zone.radius * 0.25f, zone.radius * 0.55f);
            engine.addNebulaParticle(
                    pos,
                    vel,
                    size,
                    1.35f,
                    0.25f,
                    0.45f,
                    1.4f,
                    tint
            );
        }
    }

    private void refreshShipTimers(float dt) {
        // Decay existing timers first
        for (Map.Entry<ShipAPI, Float> entry : debuffedShipsRemaining.entrySet()) {
            entry.setValue(entry.getValue() - dt);
        }

        if (activeClouds.isEmpty()) return;

        for (ShipAPI ship : engine.getShips()) {
            if (ship == null || ship.isHulk() || !ship.isAlive()) continue;

            boolean insideAnyCloud = false;
            for (NebulaCloudZone zone : activeClouds) {
                // Optional: skip friendly/source ship if you want a one-way screen
                // if (ship == zone.sourceShip) continue;

                float dist = MathUtils.getDistance(ship.getLocation(), zone.location);
                if (dist <= zone.radius + ship.getCollisionRadius() * 0.35f) {
                    insideAnyCloud = true;
                    break;
                }
            }

            if (insideAnyCloud) {
                debuffedShipsRemaining.put(ship, DEBUFF_LINGER_SECONDS);
            }
        }
    }

    private void updateShipRangeModifiers(float amount) {
        Iterator<Map.Entry<ShipAPI, Float>> iter = debuffedShipsRemaining.entrySet().iterator();
        while (iter.hasNext()) {
            Map.Entry<ShipAPI, Float> entry = iter.next();
            ShipAPI ship = entry.getKey();
            float remaining = entry.getValue() - amount;

            if (ship == null || !engine.isEntityInPlay(ship) || remaining <= 0f) {
                clearRangeDebuff(ship);
                iter.remove();
                continue;
            }

            entry.setValue(remaining);
            applyRangeDebuff(ship);
        }
    }

    private void applyRangeDebuff(ShipAPI ship) {
        MutableShipStatsAPI stats = ship.getMutableStats();
        stats.getBallisticWeaponRangeBonus().modifyMult(STAT_SOURCE_ID, RANGE_MULT);
        stats.getEnergyWeaponRangeBonus().modifyMult(STAT_SOURCE_ID, RANGE_MULT);
        stats.getMissileWeaponRangeBonus().modifyMult(STAT_SOURCE_ID, RANGE_MULT);
    }

    private void clearRangeDebuff(ShipAPI ship) {
        if (ship == null) return;
        MutableShipStatsAPI stats = ship.getMutableStats();
        stats.getBallisticWeaponRangeBonus().unmodify(STAT_SOURCE_ID);
        stats.getEnergyWeaponRangeBonus().unmodify(STAT_SOURCE_ID);
        stats.getMissileWeaponRangeBonus().unmodify(STAT_SOURCE_ID);
    }
}

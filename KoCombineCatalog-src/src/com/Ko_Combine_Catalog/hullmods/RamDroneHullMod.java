package com.Ko_Combine_Catalog.hullmods;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.loading.DamagingExplosionSpec;
import com.fs.starfarer.api.util.Misc;
import data.scripts.util.MagicRender;
import data.scripts.util.MagicSettings;
import data.scripts.util.MagicTargeting;
import org.lwjgl.util.vector.Vector2f;

import java.awt.Color;
import java.util.Map;

public class RamDroneHullMod extends BaseHullMod {

    private static final String MOD_ID = "ko_combine_catalog";
    private static final String SETTINGS_KEY = "kocc_ramming_drone";

    private static final float DEFAULT_DETONATION_BUFFER = 18f;
    private static final float DEFAULT_ARMING_BUFFER = 220f;
    private static final float DEFAULT_MAX_DAMAGE = 600f;
    private static final float DEFAULT_MIN_DAMAGE = 300f;
    private static final float DEFAULT_CORE_RADIUS = 60f;
    private static final float DEFAULT_EXPLOSION_RADIUS = 140f;
    private static final float DEFAULT_SEARCH_RANGE = 1600f;
    private static final float DEFAULT_TURN_DEADBAND_DEG = 5f;
    private static final String DEFAULT_BEACON_SPRITE = "graphics/fx/emp_glow_128.png";
    private static final float DEFAULT_SPARK_INTERVAL_BASE = 0.14f;
    private static final float DEFAULT_SPARK_INTERVAL_MIN = 0.025f;

    private static class Config {
        final float detonationBuffer;
        final float armingBuffer;
        final float maxDamage;
        final float minDamage;
        final float coreRadius;
        final float explosionRadius;
        final float searchRange;
        final float turnDeadbandDeg;
        final String beaconSprite;
        final float sparkIntervalBase;
        final float sparkIntervalMin;

        Config(float detonationBuffer, float armingBuffer, float maxDamage, float minDamage,
               float coreRadius, float explosionRadius, float searchRange, float turnDeadbandDeg,
               String beaconSprite, float sparkIntervalBase, float sparkIntervalMin) {
            this.detonationBuffer = detonationBuffer;
            this.armingBuffer = armingBuffer;
            this.maxDamage = maxDamage;
            this.minDamage = minDamage;
            this.coreRadius = coreRadius;
            this.explosionRadius = explosionRadius;
            this.searchRange = searchRange;
            this.turnDeadbandDeg = turnDeadbandDeg;
            this.beaconSprite = beaconSprite;
            this.sparkIntervalBase = sparkIntervalBase;
            this.sparkIntervalMin = sparkIntervalMin;
        }
    }

    private volatile Config cachedConfig;
    private float sparkTimer = 0f;
    private float pulsePhase = 0f;

    private Config getConfig() {
        Config local = cachedConfig;
        if (local != null) {
            return local;
        }

        float detonationBuffer = DEFAULT_DETONATION_BUFFER;
        float armingBuffer = DEFAULT_ARMING_BUFFER;
        float maxDamage = DEFAULT_MAX_DAMAGE;
        float minDamage = DEFAULT_MIN_DAMAGE;
        float coreRadius = DEFAULT_CORE_RADIUS;
        float explosionRadius = DEFAULT_EXPLOSION_RADIUS;
        float searchRange = DEFAULT_SEARCH_RANGE;
        float turnDeadbandDeg = DEFAULT_TURN_DEADBAND_DEG;
        String beaconSprite = DEFAULT_BEACON_SPRITE;
        float sparkIntervalBase = DEFAULT_SPARK_INTERVAL_BASE;
        float sparkIntervalMin = DEFAULT_SPARK_INTERVAL_MIN;

        try {
            Map<String, Float> floats = MagicSettings.getFloatMap(MOD_ID, SETTINGS_KEY);
            if (floats != null) {
                detonationBuffer = floats.getOrDefault("detonationBuffer", detonationBuffer);
                armingBuffer = floats.getOrDefault("armingBuffer", armingBuffer);
                maxDamage = floats.getOrDefault("maxDamage", maxDamage);
                minDamage = floats.getOrDefault("minDamage", minDamage);
                coreRadius = floats.getOrDefault("coreRadius", coreRadius);
                explosionRadius = floats.getOrDefault("explosionRadius", explosionRadius);
                searchRange = floats.getOrDefault("searchRange", searchRange);
                turnDeadbandDeg = floats.getOrDefault("turnDeadbandDeg", turnDeadbandDeg);
                sparkIntervalBase = floats.getOrDefault("sparkIntervalBase", sparkIntervalBase);
                sparkIntervalMin = floats.getOrDefault("sparkIntervalMin", sparkIntervalMin);
            }
        } catch (Exception ex) {
            Global.getLogger(RamDroneHullMod.class).warn("Failed reading MagicSettings floats for " + SETTINGS_KEY, ex);
        }

        try {
            String configuredSprite = MagicSettings.getString(SETTINGS_KEY, "beaconSprite");
            if (configuredSprite != null && !configuredSprite.isEmpty()) {
                beaconSprite = configuredSprite;
            }
        } catch (Exception ignored) {
            // Keep default glow sprite if string lookup isn't present
        }

        local = new Config(
                detonationBuffer, armingBuffer, maxDamage, minDamage,
                coreRadius, explosionRadius, searchRange, turnDeadbandDeg,
                beaconSprite, sparkIntervalBase, sparkIntervalMin
        );
        cachedConfig = local;
        return local;
    }

    @Override
    public void advanceInCombat(ShipAPI ship, float amount) {
        CombatEngineAPI engine = Global.getCombatEngine();
        if (engine == null || engine.isPaused() || !ship.isAlive() || ship.isHulk()) {
            return;
        }

        Config cfg = getConfig();

        ShipAPI target = pickTarget(ship, cfg.searchRange);
        if (target == null) {
            return;
        }

        Vector2f targetLoc = target.getLocation();
        float dist = Misc.getDistance(ship.getLocation(), targetLoc);
        float angleToTarget = Misc.getAngleInDegrees(ship.getLocation(), targetLoc);
        float facing = ship.getFacing();
        float angleDiff = Misc.getAngleDiff(facing, angleToTarget);

        ship.giveCommand(ShipCommand.ACCELERATE, null, 0);

        if (angleDiff > cfg.turnDeadbandDeg) {
            float shortestTurn = Misc.getClosestTurnDirection(facing, angleToTarget);
            ship.giveCommand(shortestTurn > 0 ? ShipCommand.TURN_LEFT : ShipCommand.TURN_RIGHT, null, 0);
        }

        float impactRange = target.getCollisionRadius() + ship.getCollisionRadius() + cfg.detonationBuffer;
        float armingRange = impactRange + cfg.armingBuffer;

        if (dist <= armingRange) {
            float fuseProgress = 1f - Math.max(0f, Math.min(1f, (dist - impactRange) / Math.max(1f, cfg.armingBuffer)));
            renderArmingTelegraph(ship, engine, cfg, amount, fuseProgress);
        } else {
            sparkTimer = 0f;
            pulsePhase = 0f;
        }

        if (dist <= impactRange) {
            detonate(ship, cfg, engine);
        }
    }

    private void renderArmingTelegraph(ShipAPI drone, CombatEngineAPI engine, Config cfg, float amount, float fuseProgress) {
        // Accelerate beacon pulse as the drone gets closer to impact
        pulsePhase += amount * (8f + fuseProgress * 26f);
        float pulse = 0.5f + 0.5f * (float) Math.sin(pulsePhase);

        // Subtle physical jitter on the hull right before detonation
        float jitterMag = fuseProgress * 2.4f;
        Vector2f offset = new Vector2f(
                (float) ((Math.random() - 0.5) * 2.0 * jitterMag),
                (float) ((Math.random() - 0.5) * 2.0 * jitterMag)
        );

        // Color transitions from amber salvage warning to hot orange-red arming flash
        Color glowColor = new Color(
                255,
                Math.max(55, (int) (175 - fuseProgress * 115)),
                Math.max(20, (int) (45 - fuseProgress * 25)),
                Math.min(255, (int) (110 + pulse * 110 + fuseProgress * 35))
        );

        // 1. MagicRender arming glow / beacon overlay (single-frame lifetime so it tracks accurately)
        try {
            SpriteAPI sprite = Global.getSettings().getSprite(cfg.beaconSprite);
            if (sprite != null) {
                float baseSize = Math.max(36f, drone.getCollisionRadius() * (1.8f + fuseProgress * 1.1f + pulse * 0.35f));
                MagicRender.singleframe(
                        sprite,
                        Vector2f.add(drone.getLocation(), offset, null),
                        new Vector2f(baseSize, baseSize),
                        drone.getFacing(),
                        glowColor,
                        true,
                        CombatEngineLayers.ABOVE_SHIPS_LAYER
                );

            }
        } catch (Exception ex) {
            Global.getLogger(RamDroneHullMod.class).warn("MagicRender telegraph failed", ex);
        }

        // 2. Escalating spark bursts from the nose/fuse assembly
        sparkTimer += amount;
        float currentInterval = cfg.sparkIntervalBase - (cfg.sparkIntervalBase - cfg.sparkIntervalMin) * fuseProgress;
        if (sparkTimer >= currentInterval) {
            sparkTimer = 0f;

            float rad = (float) Math.toRadians(drone.getFacing());
            Vector2f nosePos = new Vector2f(
                    drone.getLocation().x + (float) Math.cos(rad) * drone.getCollisionRadius() * 0.7f,
                    drone.getLocation().y + (float) Math.sin(rad) * drone.getCollisionRadius() * 0.7f
            );

            int sparkCount = fuseProgress > 0.7f ? 4 : 2;
            for (int i = 0; i < sparkCount; i++) {
                float sparkAngle = drone.getFacing() + (float) ((Math.random() - 0.5) * 140.0);
                float sparkSpeed = 80f + (float) Math.random() * (180f + fuseProgress * 160f);
                Vector2f vel = Misc.getUnitVectorAtDegreeAngle(sparkAngle);
                vel.scale(sparkSpeed);

                engine.addHitParticle(
                        nosePos,
                        vel,
                        4f + fuseProgress * 5f,
                        0.9f,
                        0.18f + fuseProgress * 0.15f,
                        new Color(255, 210, 110, 255)
                );
            }
        }
    }

    private ShipAPI pickTarget(ShipAPI drone, float searchRange) {
        ShipAPI candidate = MagicTargeting.pickShipTarget(
                drone,
                MagicTargeting.targetSeeking.LOCAL_RANDOM,
                Math.round(searchRange),
                360,
                0,
                1,
                2,
                3,
                4
        );

        if (candidate != null && candidate.isAlive() && !candidate.isHulk() && !candidate.isFighter()) {
            return candidate;
        }
        return null;
    }

    private void detonate(ShipAPI drone, Config cfg, CombatEngineAPI engine) {
        Vector2f loc = drone.getLocation();

        DamagingExplosionSpec spec = new DamagingExplosionSpec(
                0.2f,
                cfg.explosionRadius,
                cfg.coreRadius,
                cfg.maxDamage,
                cfg.minDamage,
                CollisionClass.HITS_SHIPS_AND_ASTEROIDS,
                CollisionClass.HITS_SHIPS_AND_ASTEROIDS,
                5f, 10f,
                0.8f, 35,
                new Color(255, 160, 60, 220),
                new Color(255, 90, 20, 255)
        );
        spec.setDamageType(DamageType.HIGH_EXPLOSIVE);
        spec.setShowGraphic(true);
        spec.setSoundSetId("explosion_flak");

        ShipAPI source = drone;
        if (drone.getWing() != null && drone.getWing().getSourceShip() != null) {
            source = drone.getWing().getSourceShip();
        }
        engine.spawnDamagingExplosion(spec, source, loc);
        engine.applyDamage(drone, loc, drone.getMaxHitpoints() * 10f, DamageType.HIGH_EXPLOSIVE, 0f, true, false, drone);
    }
}

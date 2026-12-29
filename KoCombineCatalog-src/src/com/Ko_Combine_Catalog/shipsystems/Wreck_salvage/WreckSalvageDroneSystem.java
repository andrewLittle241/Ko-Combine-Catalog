package com.Ko_Combine_Catalog.shipsystems.Wreck_Salvage;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatEngineLayers;
import com.fs.starfarer.api.combat.CombatFleetManagerAPI;
import com.fs.starfarer.api.combat.FighterLaunchBayAPI;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.combat.ShipSystemAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript;
import com.fs.starfarer.api.loading.WeaponSlotAPI;
import java.awt.Color;
import java.util.List;
import org.lazywizard.lazylib.MathUtils;
import org.lazywizard.lazylib.VectorUtils;
import org.lwjgl.util.vector.Vector2f;
import org.magiclib.util.MagicRender;

public class WreckSalvageDroneSystem extends BaseShipSystemScript {

    public static final float MAX_RANGE = 900f;
    public static final float CONE_HALF_ANGLE = 28f; // degrees left/right of bow

    private ShipAPI lockedWreck = null;
    private HullSize lockedHullSize = null;
    private float consumeTimer = 0f;
    private boolean executedPayload = false;

    @Override
    public boolean isUsable(ShipSystemAPI system, ShipAPI ship) {
        if (ship == null || system == null) return false;
        if (system.isActive() || system.getCooldownRemaining() > 0f) return false;
        return findWreckInFront(ship, MAX_RANGE, CONE_HALF_ANGLE) != null;
    }

    @Override
    public String getInfoText(ShipSystemAPI system, ShipAPI ship) {
        if (system.isActive()) {
            if (lockedHullSize != null) {
                float duration = getConsumeDuration(lockedHullSize);
                int pct = Math.min(100, Math.round((consumeTimer / duration) * 100f));
                return "DISASSEMBLING " + pct + "%";
            }
            return "DISASSEMBLING";
        }
        ShipAPI wreck = findWreckInFront(ship, MAX_RANGE, CONE_HALF_ANGLE);
        if (wreck == null) return "NO WRECK IN ARC";
        return "TARGET: " + wreck.getHullSpec().getHullName().toUpperCase();
    }

    @Override
    public void apply(MutableShipStatsAPI stats, String id, State state, float effectLevel) {
        ShipAPI ship = (ShipAPI) stats.getEntity();
        if (ship == null) return;

        CombatEngineAPI engine = Global.getCombatEngine();
        if (engine == null || engine.isPaused()) return;

        float dt = engine.getElapsedInLastFrame();

        // 1. Lock onto a wreck on initial activation
        if (state == State.IN && lockedWreck == null) {
            lockedWreck = findWreckInFront(ship, MAX_RANGE, CONE_HALF_ANGLE);
            if (lockedWreck != null) {
                lockedHullSize = lockedWreck.getHullSize();
            }
            consumeTimer = 0f;
            executedPayload = false;
        }

        HullSize activeSize = (lockedHullSize != null)
                ? lockedHullSize
                : (lockedWreck != null ? lockedWreck.getHullSize() : HullSize.FRIGATE);
        float requiredDuration = getConsumeDuration(activeSize);

        // 2. Advance consume timer & render red/orange cutting laser while active
        if ((state == State.IN || state == State.ACTIVE) && lockedWreck != null && lockedWreck.isHulk()) {
            consumeTimer += dt;
            float progress = Math.min(1f, consumeTimer / requiredDuration);

            Vector2f origin = getBowOrigin(ship);
            Vector2f target = lockedWreck.getLocation();
            float beamIntensity = Math.max(effectLevel, 0.35f + 0.65f * progress);
            renderRedOrangeLaser(engine, origin, target, beamIntensity);
            spawnSalvageStreamParticles(engine, origin, target, lockedWreck.getCollisionRadius(), progress);

            // Sparks ramp up as the wreck nears full disassembly
            float sparkChance = 0.30f + 0.50f * progress;
            if (Math.random() < sparkChance) {
                engine.addHitParticle(
                        MathUtils.getRandomPointInCircle(target, lockedWreck.getCollisionRadius() * 0.4f),
                        MathUtils.getRandomPointInCircle(new Vector2f(), 140f),
                        MathUtils.getRandomNumberInRange(4f, 10f),
                        0.7f,
                        0.35f,
                        new Color(255, 110, 20, 230)
                );
            }
        }

        // 3. Destroy the wreck and deploy drones once scaled consume time completes (or on OUT fallback)
        boolean finishedTimer = lockedWreck != null && consumeTimer >= requiredDuration;
        if (!executedPayload && (finishedTimer || state == State.OUT)) {
            executedPayload = true;

            if (lockedWreck != null) {
                destroyWreck(engine, lockedWreck);
                deployDronesForHullSize(engine, ship, activeSize);
            }

            resetState();
        }

        if (state == State.IDLE) {
            resetState();
        }
    }

    @Override
    public void unapply(MutableShipStatsAPI stats, String id) {
        resetState();
    }

    private void resetState() {
        lockedWreck = null;
        lockedHullSize = null;
        consumeTimer = 0f;
        executedPayload = false;
    }

    public static float getConsumeDuration(HullSize size) {
        switch (size) {
            case CAPITAL_SHIP:
                return 12.0f;
            case CRUISER:
                return 7.0f;
            case DESTROYER:
                return 5f;
            case FRIGATE:
            default:
                return 5.0f;
        }
    }

    public static ShipAPI findWreckInFront(ShipAPI source, float maxRange, float coneHalfAngle) {
        CombatEngineAPI engine = Global.getCombatEngine();
        if (engine == null) return null;

        Vector2f origin = source.getLocation();
        float facing = source.getFacing();

        ShipAPI best = null;
        float bestDist = Float.MAX_VALUE;

        for (ShipAPI candidate : engine.getShips()) {
            if (!candidate.isHulk()) continue;
            if (candidate.getHullSpec() == null) continue;

            float dist = MathUtils.getDistance(origin, candidate.getLocation());
            if (dist > maxRange) continue;

            float angleToTarget = VectorUtils.getAngle(origin, candidate.getLocation());
            float diff = Math.abs(MathUtils.getShortestRotation(facing, angleToTarget));
            if (diff > coneHalfAngle) continue;

            if (dist < bestDist) {
                bestDist = dist;
                best = candidate;
            }
        }
        return best;
    }

    private static Vector2f getBowOrigin(ShipAPI ship) {
        float offset = ship.getCollisionRadius() * 0.65f;
        return MathUtils.getPointOnCircumference(ship.getLocation(), offset, ship.getFacing());
    }

    private static void renderRedOrangeLaser(CombatEngineAPI engine, Vector2f start, Vector2f end, float intensity) {
        float dx = end.x - start.x;
        float dy = end.y - start.y;
        float length = (float) Math.hypot(dx, dy);
        if (length < 1f) return;

        Vector2f mid = new Vector2f((start.x + end.x) * 0.5f, (start.y + end.y) * 0.5f);
        float angle = VectorUtils.getAngle(start, end);

        SpriteAPI outerSprite = tryGetSprite("fx", "beam_red_outer");
        SpriteAPI innerSprite = tryGetSprite("fx", "beam_orange_core");

        if (outerSprite != null) {
            MagicRender.singleframe(
                    outerSprite,
                    mid,
                    new Vector2f(length, 28f * intensity),
                    angle,
                    new Color(255, 35, 15, 170),
                    true,
                    CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER
            );
        }

        if (innerSprite != null) {
            MagicRender.singleframe(
                    innerSprite,
                    mid,
                    new Vector2f(length, 11f * intensity),
                    angle,
                    new Color(255, 165, 40, 240),
                    true,
                    CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER
            );
        }

        if (outerSprite == null || innerSprite == null) {
            engine.spawnEmpArcVisual(
                    start,
                    null,
                    end,
                    null,
                    16f * intensity,
                    new Color(255, 45, 15, 200),
                    new Color(255, 175, 50, 255)
            );
        }
    }

    private static SpriteAPI tryGetSprite(String category, String key) {
        try {
            return Global.getSettings().getSprite(category, key);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static void destroyWreck(CombatEngineAPI engine, ShipAPI wreck) {
        Vector2f loc = wreck.getLocation();
        float radius = wreck.getCollisionRadius() * 1.15f;
        engine.spawnExplosion(loc, new Vector2f(), new Color(255, 85, 20, 220), radius, 1.4f);
        Global.getSoundPlayer().playSound("explosion_ship", 1.0f, 1.0f, loc, new Vector2f());
        engine.removeEntity(wreck);
    }

    private static void deployDronesForHullSize(
            CombatEngineAPI engine,
            ShipAPI owner,
            HullSize wreckSize
    ) {
        String droneVariant;
        int count;

        switch (wreckSize) {
            case CAPITAL_SHIP:
                droneVariant = "wasp_wing";
                count = 4;
                break;
            case CRUISER:
                droneVariant = "wasp_wing";
                count = 3;
                break;
            case DESTROYER:
                droneVariant = "spark_wing";
                count = 2;
                break;
            case FRIGATE:
            default:
                droneVariant = "spark_wing";
                count = 1;
                break;
        }

        CombatFleetManagerAPI fleetManager = engine.getFleetManager(owner.getOwner());
        if (fleetManager == null) return;

        List<FighterLaunchBayAPI> bays = owner.getLaunchBaysCopy();
        boolean hasBays = bays != null && !bays.isEmpty();

        float baseRadius = owner.getCollisionRadius() + 45f;
        float facing = owner.getFacing();

        fleetManager.setSuppressDeploymentMessages(true);
        for (int i = 0; i < count; i++) {
            Vector2f pos;
            float spawnAngle;

            if (hasBays) {
                FighterLaunchBayAPI bay = bays.get(i % bays.size());
                WeaponSlotAPI slot = (bay != null) ? bay.getWeaponSlot() : null;
                if (slot != null) {
                    pos = slot.computePosition(owner);
                    spawnAngle = MathUtils.clampAngle(facing + slot.getAngle());
                } else {
                    pos = MathUtils.getPointOnCircumference(owner.getLocation(), baseRadius, facing + 180f);
                    spawnAngle = facing;
                }
            } else {
                float spreadOffset = (count == 1) ? 0f : MathUtils.getRandomNumberInRange(-65f, 65f);
                spawnAngle = MathUtils.clampAngle(facing + 180f + spreadOffset);
                pos = MathUtils.getPointOnCircumference(
                        owner.getLocation(),
                        baseRadius + MathUtils.getRandomNumberInRange(0f, 35f),
                        spawnAngle
                );
            }

            FleetMemberAPI member = Global.getFactory().createFleetMember(
                    FleetMemberType.FIGHTER_WING,
                    droneVariant
            );
            member.setOwner(owner.getOwner());
            member.getCrewComposition().setCrew(1);

            ShipAPI drone = fleetManager.spawnFleetMember(member, pos, spawnAngle, 0f);
            if (drone != null) {
                drone.setDrone(true);
                drone.setAlly(owner.isAlly());
                drone.setCaptain(owner.getCaptain());
                drone.getMutableStats().getFighterRefitTimeMult().modifyMult("wreck_salvage", 0.5f);

                Vector2f launchVel = MathUtils.getPointOnCircumference(new Vector2f(), 120f, spawnAngle);
                Vector2f.add(drone.getVelocity(), launchVel, drone.getVelocity());
            }
        }
        fleetManager.setSuppressDeploymentMessages(false);
    }

    private static void spawnSalvageStreamParticles(
            CombatEngineAPI engine,
            Vector2f bowOrigin,
            Vector2f wreckLocation,
            float wreckRadius,
            float progress
    ) {
        float dx = bowOrigin.x - wreckLocation.x;
        float dy = bowOrigin.y - wreckLocation.y;
        float dist = (float) Math.hypot(dx, dy);
        if (dist < 1f) return;

        // Unit vector pointing from wreck -> ship
        float dirX = dx / dist;
        float dirY = dy / dist;

        // Perpendicular vector for subtle stream width
        float perpX = -dirY;
        float perpY = dirX;

        int particlesThisFrame = (progress > 0.65f) ? 3 : 2;
        Color yellowCore = new Color(255, 225, 70, 240);

        for (int i = 0; i < particlesThisFrame; i++) {
            // Sample along the beam (biased slightly closer to the wreck)
            float t = MathUtils.getRandomNumberInRange(0.05f, 0.85f);
            float lateralOffset = MathUtils.getRandomNumberInRange(-18f, 18f);
            float startJitter = (t < 0.25f) ? wreckRadius * 0.25f : 0f;

            Vector2f spawnPos = new Vector2f(
                    wreckLocation.x + dx * t + perpX * lateralOffset + dirX * MathUtils.getRandomNumberInRange(-startJitter, startJitter),
                    wreckLocation.y + dy * t + perpY * lateralOffset + dirY * MathUtils.getRandomNumberInRange(-startJitter, startJitter)
            );

            float speed = MathUtils.getRandomNumberInRange(360f, 620f);
            Vector2f vel = new Vector2f(
                    dirX * speed + perpX * MathUtils.getRandomNumberInRange(-35f, 35f),
                    dirY * speed + perpY * MathUtils.getRandomNumberInRange(-35f, 35f)
            );

            float size = MathUtils.getRandomNumberInRange(5f, 11f);
            float duration = Math.min(0.65f, (dist * (1f - t)) / Math.max(speed, 1f));

            engine.addHitParticle(
                    spawnPos,
                    vel,
                    size,
                    0.85f,
                    Math.max(0.12f, duration),
                    yellowCore
            );
        }
    }

}
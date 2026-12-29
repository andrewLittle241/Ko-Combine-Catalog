package com.Ko_Combine_Catalog.shipsystems.Wreck_Salvage;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatFleetManagerAPI;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.combat.ShipSystemAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript;
import com.fs.starfarer.api.combat.FighterLaunchBayAPI;
import com.fs.starfarer.api.loading.WeaponSlotAPI;
import com.fs.starfarer.api.util.Misc;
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
    private boolean executedPayload = false;

    @Override
    public boolean isUsable(ShipSystemAPI system, ShipAPI ship) {
        if (ship == null || system == null) return false;
        if (system.isActive() || system.getCooldownRemaining() > 0f) return false;
        return findWreckInFront(ship, MAX_RANGE, CONE_HALF_ANGLE) != null;
    }

    @Override
    public String getInfoText(ShipSystemAPI system, ShipAPI ship) {
        if (system.isActive()) return "DISASSEMBLING";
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

        // 1. Lock onto a wreck on initial activation
        if (state == State.IN && lockedWreck == null) {
            lockedWreck = findWreckInFront(ship, MAX_RANGE, CONE_HALF_ANGLE);
            if (lockedWreck != null) {
                lockedHullSize = lockedWreck.getHullSize();
            }
            executedPayload = false;
        }

        // 2. Render red & orange cutting laser while active
        if ((state == State.IN || state == State.ACTIVE) && lockedWreck != null && lockedWreck.isHulk()) {
            Vector2f origin = getBowOrigin(ship);
            Vector2f target = lockedWreck.getLocation();
            renderRedOrangeLaser(origin, target, effectLevel);

            // Sparks along the wreck hull
            if (Math.random() < 0.45) {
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

        // 3. Destroy the wreck and deploy drones once the beam peaks / finishes
        if (!executedPayload && (state == State.OUT || effectLevel >= 0.95f)) {
            executedPayload = true;

            if (lockedWreck != null) {
                Vector2f wreckPos = new Vector2f(lockedWreck.getLocation());
                HullSize size = (lockedHullSize != null) ? lockedHullSize : lockedWreck.getHullSize();

                destroyWreck(engine, lockedWreck);
                deployDronesForHullSize(engine, ship, size);
            }

            lockedWreck = null;
            lockedHullSize = null;
        }

        if (state == State.IDLE) {
            lockedWreck = null;
            lockedHullSize = null;
            executedPayload = false;
        }
    }

    @Override
    public void unapply(MutableShipStatsAPI stats, String id) {
        lockedWreck = null;
        lockedHullSize = null;
        executedPayload = false;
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

    private static void renderRedOrangeLaser(Vector2f start, Vector2f end, float intensity) {
        float dx = end.x - start.x;
        float dy = end.y - start.y;
        float length = (float) Math.hypot(dx, dy);
        if (length < 1f) return;

        Vector2f mid = new Vector2f((start.x + end.x) * 0.5f, (start.y + end.y) * 0.5f);
        float angle = VectorUtils.getAngle(start, end);

        // Outer crimson/red glow
        MagicRender.singleframe(
                Global.getSettings().getSprite("fx", "beam_red_outer"), // swap to your sprite ID
                mid,
                new Vector2f(length, 28f * intensity),
                angle,
                new Color(255, 35, 15, 170),
                true,
                com.fs.starfarer.api.combat.CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER
        );

        // Inner bright orange core
        MagicRender.singleframe(
                Global.getSettings().getSprite("fx", "beam_orange_core"), // swap to your sprite ID
                mid,
                new Vector2f(length, 11f * intensity),
                angle,
                new Color(255, 165, 40, 240),
                true,
                com.fs.starfarer.api.combat.CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER
        );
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
                // Fallback: fan drones out around the hull if the ship has no launch bays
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

                // Small nudge along the bay/launch vector so drones clear the hull
                Vector2f launchVel = MathUtils.getPointOnCircumference(new Vector2f(), 120f, spawnAngle);
                Vector2f.add(drone.getVelocity(), launchVel, drone.getVelocity());
            }
        }
        fleetManager.setSuppressDeploymentMessages(false);
    }

}

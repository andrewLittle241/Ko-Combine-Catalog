package com.Ko_Combine_Catalog.shipsystems;

import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipSystemAIScript;
import com.fs.starfarer.api.combat.ShipSystemAPI;
import com.fs.starfarer.api.combat.ShipwideAIFlags;
import com.fs.starfarer.api.combat.WeaponAPI;
import java.util.List;
import org.lazywizard.lazylib.MathUtils;
import org.lazywizard.lazylib.VectorUtils;
import org.lazywizard.lazylib.combat.AIUtils;
import org.lwjgl.util.vector.Vector2f;

public class CoreSamplerStrikeAI implements ShipSystemAIScript {

    private static final float MAX_STRIKE_ARC_DEG = 32f;
    private static final float DEFAULT_MAX_RANGE = 1100f;
    private static final float EVAL_INTERVAL_DEFAULT = 0.45f;
    private static final float EVAL_INTERVAL_LOW_AMMO = 1.0f;

    private ShipAPI ship;
    private ShipSystemAPI system;
    private ShipwideAIFlags flags;
    private CombatEngineAPI engine;

    private float evalTimer = 0.25f;

    @Override
    public void init(ShipAPI ship, ShipSystemAPI system, ShipwideAIFlags flags, CombatEngineAPI engine) {
        this.ship = ship;
        this.system = system;
        this.flags = flags;
        this.engine = engine;
    }

    @Override
    public void advance(float amount, Vector2f missileDangerDir, Vector2f collisionDangerDir, ShipAPI target) {
        if (engine == null || ship == null || system == null) return;
        if (ship.isHulk() || !ship.isAlive()) return;
        if (system.isCoolingDown() || system.isActive() || system.isChargeup()) return;

        // Respect ammo counts if the system uses charges/ammo
        if (system.getMaxAmmo() > 0 && system.getAmmo() <= 0) return;

        evalTimer -= amount;
        if (evalTimer > 0f) return;

        boolean lowAmmo = system.getMaxAmmo() > 0 && system.getAmmo() <= Math.max(1, system.getMaxAmmo() / 3);
        evalTimer = lowAmmo ? EVAL_INTERVAL_LOW_AMMO : EVAL_INTERVAL_DEFAULT;

        float maxRange = resolveStrikeRange();
        ShipAPI candidate = pickBestTarget(target, maxRange);
        if (candidate == null) return;

        float dist = MathUtils.getDistance(ship.getLocation(), candidate.getLocation());
        if (dist > maxRange) return;

        float angleToTarget = Math.abs(MathUtils.getShortestRotation(
                ship.getFacing(),
                VectorUtils.getAngle(ship.getLocation(), candidate.getLocation())
        ));
        if (angleToTarget > MAX_STRIKE_ARC_DEG) return;

        if (!isGoodReaperWindow(candidate, dist, maxRange, lowAmmo)) return;

        if (flags != null) {
            flags.setFlag(ShipwideAIFlags.AIFlags.SYSTEM_TARGET_COORDS, 1.5f, candidate.getLocation());
        }
        ship.useSystem();
    }

    private float resolveStrikeRange() {
        if (system.getSpecAPI() != null && system.getSpecAPI().getWeaponDataId() != null) {
            String weaponId = system.getSpecAPI().getWeaponDataId();
            for (WeaponAPI w : ship.getAllWeapons()) {
                if (w.getSpec() != null && weaponId.equals(w.getSpec().getWeaponId())) {
                    return Math.max(400f, w.getRange() * 0.9f);
                }
            }
        }
        return DEFAULT_MAX_RANGE;
    }

    private ShipAPI pickBestTarget(ShipAPI currentTarget, float maxRange) {
        List<ShipAPI> enemies = AIUtils.getNearbyEnemies(ship, maxRange);
        if (enemies.isEmpty()) return null;

        ShipAPI best = null;
        float bestScore = Float.NEGATIVE_INFINITY;

        for (ShipAPI enemy : enemies) {
            if (enemy == null || enemy.isHulk() || !enemy.isAlive()) continue;
            if (enemy.isFighter() || enemy.isDrone() || enemy.isShuttlePod()) continue;

            float score = scoreTarget(enemy, enemy == currentTarget);
            if (score > bestScore) {
                bestScore = score;
                best = enemy;
            }
        }
        return best;
    }

    private float scoreTarget(ShipAPI enemy, boolean isCurrentTarget) {
        float score = 0f;

        switch (enemy.getHullSize()) {
            case CAPITAL_SHIP:
                score += 120f;
                break;
            case CRUISER:
                score += 85f;
                break;
            case DESTROYER:
                score += 25f;
                break;
            case FRIGATE:
                score -= 35f;
                break;
            default:
                score -= 100f;
                break;
        }

        if (enemy.isStation() || enemy.isStationModule()) {
            score += 110f;
        }

        // Reaper-style timing: reward dropped/overloaded shields and high flux
        if (enemy.getFluxTracker() != null) {
            if (enemy.getFluxTracker().isOverloadedOrVenting()) {
                score += 65f;
            } else {
                score += enemy.getFluxTracker().getFluxLevel() * 35f;
            }
        }

        if (enemy.getShield() == null || enemy.getShield().isOff()) {
            score += 35f;
        }

        // Slightly favor an already-battered hull for finishing strikes
        score += (1f - enemy.getHullLevel()) * 25f;

        if (isCurrentTarget) {
            score += 15f;
        }

        return score;
    }

    private boolean isGoodReaperWindow(ShipAPI enemy, float dist, float maxRange, boolean lowAmmo) {
        boolean isHeavy = enemy.isStation()
                || enemy.getHullSize() == ShipAPI.HullSize.CAPITAL_SHIP
                || enemy.getHullSize() == ShipAPI.HullSize.CRUISER;

        boolean shieldDownOrOverloaded = enemy.getShield() == null
                || enemy.getShield().isOff()
                || (enemy.getFluxTracker() != null && enemy.getFluxTracker().isOverloadedOrVenting());

        boolean highFlux = enemy.getFluxTracker() != null && enemy.getFluxTracker().getFluxLevel() >= 0.75f;
        boolean closeCommit = dist <= maxRange * 0.65f;

        // With low ammo, hold strictly for heavy hulls or guaranteed punish windows
        if (lowAmmo) {
            return isHeavy && (shieldDownOrOverloaded || closeCommit);
        }

        if (isHeavy) {
            return shieldDownOrOverloaded || highFlux || closeCommit;
        }

        // Destroyers/frigates: only spend a strike if heavily compromised and close
        return enemy.getHullSize() == ShipAPI.HullSize.DESTROYER
                && shieldDownOrOverloaded
                && enemy.getHullLevel() <= 0.55f
                && closeCommit;
    }
}

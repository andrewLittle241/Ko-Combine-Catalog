package com.Ko_Combine_Catalog.weapons.pusher_missile;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin;
import com.fs.starfarer.api.combat.MissileAPI;
import com.fs.starfarer.api.combat.WeaponAPI;
import org.apache.log4j.Logger;

import java.awt.Color;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

public class FoldingWingMissileEffect implements EveryFrameWeaponEffectPlugin {

    private static final Logger LOG = Global.getLogger(FoldingWingMissileEffect.class);

    private static final String RENDERER_KEY = "kocc_wing_renderer";
    private static final String LEFT_WING_SPRITE = "graphics/missiles/pusher/kocc_wing_left.png";
    private static final String RIGHT_WING_SPRITE = "graphics/missiles/pusher/kocc_wing_right.png";
    //private static final String TIP_GLOW_SPRITE = "graphics/fx/kocc_wingtip_glow.png"; // or null to skip glow

    private static final String TIP_GLOW_SPRITE = null;
    private static final float DEPLOY_DELAY = 1.5f;
    private static final float DEPLOY_DURATION = 2.5f;

    // Relative to missile facing (0 = forward/+X, +90 = port/+Y, -90 = starboard/-Y)
    private static final float PORT_STOWED_ANGLE = 0f;
    private static final float PORT_DEPLOYED_ANGLE = -100f;
    private static final float STARBOARD_STOWED_ANGLE = 0f;
    private static final float STARBOARD_DEPLOYED_ANGLE = 100f;

    private final Set<MissileAPI> trackedMissiles = new HashSet<>();
    private boolean loggedHookAlive = false;
    private float debugLogCooldown = 0f;

    @Override
    public void advance(float amount, CombatEngineAPI engine, WeaponAPI weapon) {
        if (engine == null || weapon == null) {
            LOG.warn("FoldingWingMissileEffect skipped: engine=" + engine + ", weapon=" + weapon);
            return;
        }

        if (!loggedHookAlive) {
            loggedHookAlive = true;
            String weaponId = weapon.getSpec() != null ? weapon.getSpec().getWeaponId() : "null";
            LOG.info("FoldingWingMissileEffect active on weapon=" + weaponId + " slot=" + (weapon.getSlot() != null ? weapon.getSlot().getId() : "null"));
        }

        debugLogCooldown = Math.max(0f, debugLogCooldown - amount);

        // Prune finished missiles so heavy salvos don't leak references
        Iterator<MissileAPI> it = trackedMissiles.iterator();
        while (it.hasNext()) {
            MissileAPI m = it.next();
            if (m.isExpired() || m.didDamage() || !engine.isEntityInPlay(m)) {
                it.remove();
            }
        }

        List<MissileAPI> missiles = engine.getMissiles();
        int matchedWeaponCount = 0;
        int attachedThisTick = 0;

        // Attach FoldingWingRenderer to any newly launched missile from this weapon
        for (MissileAPI missile : missiles) {
            WeaponAPI mw = missile.getWeapon();
            if (mw != weapon) continue;
            matchedWeaponCount++;

            if (trackedMissiles.contains(missile)) continue;

            boolean inPlay = engine.isEntityInPlay(missile);
            boolean leftLoaded = Global.getSettings().getSprite(LEFT_WING_SPRITE) != null;
            boolean rightLoaded = Global.getSettings().getSprite(RIGHT_WING_SPRITE) != null;
            boolean glowLoaded = TIP_GLOW_SPRITE == null || Global.getSettings().getSprite(TIP_GLOW_SPRITE) != null;

            LOG.info(String.format(
                    "Attaching wing renderer: projSpec=%s inPlay=%s expired=%s hp=%.1f sprites[L=%s,R=%s,G=%s]",
                    missile.getProjectileSpecId(),
                    inPlay,
                    missile.isExpired(),
                    missile.getHitpoints(),
                    leftLoaded,
                    rightLoaded,
                    glowLoaded
            ));

            FoldingWingRenderer renderer = FoldingWingRenderer.forCollar(
                    missile,
                    LEFT_WING_SPRITE,
                    RIGHT_WING_SPRITE,
                    TIP_GLOW_SPRITE,
                    new Color(255, 175, 90, 255),
                    DEPLOY_DELAY,
                    DEPLOY_DURATION,
                    PORT_STOWED_ANGLE,
                    PORT_DEPLOYED_ANGLE,
                    STARBOARD_STOWED_ANGLE,
                    STARBOARD_DEPLOYED_ANGLE
            );

            engine.addLayeredRenderingPlugin(renderer);
            missile.setCustomData(RENDERER_KEY, renderer);
            trackedMissiles.add(missile);
            attachedThisTick++;
        }

        if (attachedThisTick == 0 && !missiles.isEmpty() && debugLogCooldown <= 0f) {
            debugLogCooldown = 2.0f;
            LOG.info(String.format(
                    "Missile scan (weapon=%s): totalMissiles=%d, matchedWeapon=%d, tracked=%d",
                    weapon.getSpec() != null ? weapon.getSpec().getWeaponId() : "null",
                    missiles.size(),
                    matchedWeaponCount,
                    trackedMissiles.size()
            ));
        }
    }
}

package com.Ko_Combine_Catalog.weapons.pusher_missile;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseCombatLayeredRenderingPlugin;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatEngineLayers;
import com.fs.starfarer.api.combat.MissileAPI;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import org.apache.log4j.Logger;
import org.lazywizard.lazylib.MathUtils;
import org.lwjgl.util.vector.Vector2f;

import java.awt.Color;
import java.util.EnumSet;

public class FoldingWingRenderer extends BaseCombatLayeredRenderingPlugin {

    private static final Logger LOG = Global.getLogger(FoldingWingRenderer.class);

    // Aligned to the widest gold collar on kocc_wing_missile_body.png (28x72)
    public static final Vector2f COLLAR_LEFT_HINGE_OFFSET = new Vector2f(23.5f, 8f);
    public static final Vector2f COLLAR_RIGHT_HINGE_OFFSET = new Vector2f(23.5f, -8f);

    private static final float MAX_FRAME_DELTA = 0.1f;
    private static final float[] ADVANCE_MILESTONES = {0.5f, 1.0f, 1.5f, 2.0f};

    private final MissileAPI missile;
    private final SpriteAPI leftWing;
    private final SpriteAPI rightWing;
    private final SpriteAPI tipGlow; // optional additive sprite, may be null
    private final Color glowColor;   // optional override; null keeps tipGlow's existing color

    private final float deployDelay;
    private final float deployDuration;

    // Local fuselage offsets (x = forward/back along missile facing, y = port/starboard)
    private final Vector2f leftHingeOffset;
    private final Vector2f rightHingeOffset;

    // Relative angles to missile facing (degrees)
    private final float leftStowedAngle;
    private final float leftDeployedAngle;
    private final float rightStowedAngle;
    private final float rightDeployedAngle;

    private float elapsed = 0f;
    private float rawProgress = 0f;
    private float deployProgress = 0f; // 0 = folded, 1 = locked
    private int nextMilestoneIndex = 0;

    private boolean loggedFirstAdvance = false;
    private boolean loggedFirstRenderAnyLayer = false;
    private boolean loggedFirstRenderTargetLayer = false;
    private boolean loggedExpired = false;
    private float renderLogCooldown = 0f;

    public static FoldingWingRenderer forCollar(
            MissileAPI missile,
            String leftSpriteId,
            String rightSpriteId,
            String tipGlowId,
            Color glowColor,
            float deployDelay,
            float deployDuration,
            float leftStowedAngle,
            float leftDeployedAngle,
            float rightStowedAngle,
            float rightDeployedAngle
    ) {
        return new FoldingWingRenderer(
                missile,
                leftSpriteId,
                rightSpriteId,
                tipGlowId,
                glowColor,
                deployDelay,
                deployDuration,
                new Vector2f(COLLAR_LEFT_HINGE_OFFSET),
                new Vector2f(COLLAR_RIGHT_HINGE_OFFSET),
                leftStowedAngle,
                leftDeployedAngle,
                rightStowedAngle,
                rightDeployedAngle
        );
    }

    public FoldingWingRenderer(
            MissileAPI missile,
            String leftSpriteId,
            String rightSpriteId,
            String tipGlowId,
            float deployDelay,
            float deployDuration,
            Vector2f leftHingeOffset,
            Vector2f rightHingeOffset,
            float leftStowedAngle,
            float leftDeployedAngle,
            float rightStowedAngle,
            float rightDeployedAngle
    ) {
        this(
                missile,
                leftSpriteId,
                rightSpriteId,
                tipGlowId,
                null,
                deployDelay,
                deployDuration,
                leftHingeOffset,
                rightHingeOffset,
                leftStowedAngle,
                leftDeployedAngle,
                rightStowedAngle,
                rightDeployedAngle
        );
    }

    public FoldingWingRenderer(
            MissileAPI missile,
            String leftSpriteId,
            String rightSpriteId,
            String tipGlowId,
            Color glowColor,
            float deployDelay,
            float deployDuration,
            Vector2f leftHingeOffset,
            Vector2f rightHingeOffset,
            float leftStowedAngle,
            float leftDeployedAngle,
            float rightStowedAngle,
            float rightDeployedAngle
    ) {
        this.missile = missile;
        this.leftWing = resolveAndLogSprite("leftWing", leftSpriteId);
        this.rightWing = resolveAndLogSprite("rightWing", rightSpriteId);
        this.tipGlow = tipGlowId != null ? resolveAndLogSprite("tipGlow", tipGlowId) : null;
        this.glowColor = glowColor;
        this.deployDelay = deployDelay;
        this.deployDuration = Math.max(0.01f, deployDuration);
        this.leftHingeOffset = leftHingeOffset;
        this.rightHingeOffset = rightHingeOffset;
        this.leftStowedAngle = leftStowedAngle;
        this.leftDeployedAngle = leftDeployedAngle;
        this.rightStowedAngle = rightStowedAngle;
        this.rightDeployedAngle = rightDeployedAngle;

        LOG.info(String.format(
                "Constructed FoldingWingRenderer: left=%s(%s), right=%s(%s), glow=%s(%s), radius=%.1f",
                leftSpriteId, describeSprite(leftWing),
                rightSpriteId, describeSprite(rightWing),
                tipGlowId, tipGlowId != null ? describeSprite(tipGlow) : "disabled",
                getRenderRadius()
        ));
    }

    private static SpriteAPI resolveAndLogSprite(String label, String spriteId) {
        SpriteAPI initial = Global.getSettings().getSprite(spriteId);
        float initW = initial != null ? initial.getWidth() : -1f;
        float initH = initial != null ? initial.getHeight() : -1f;

        boolean loadOk = false;
        String loadError = null;
        if (initial == null || initW <= 0f || initH <= 0f) {
            try {
                Global.getSettings().loadTexture(spriteId);
                loadOk = true;
            } catch (Throwable t) {
                loadError = t.getClass().getSimpleName() + ": " + t.getMessage();
            }
        }

        SpriteAPI after = loadOk ? Global.getSettings().getSprite(spriteId) : initial;
        float afterW = after != null ? after.getWidth() : -1f;
        float afterH = after != null ? after.getHeight() : -1f;

        LOG.info(String.format(
                "Sprite check [%s] id=%s | initial=%s (%.1fx%.1f) | loadTextureAttempted=%s (ok=%s, err=%s) | after=%s (%.1fx%.1f)",
                label,
                spriteId,
                initial == null ? "NULL" : "NON-NULL",
                initW,
                initH,
                (initial == null || initW <= 0f || initH <= 0f),
                loadOk,
                loadError,
                after == null ? "NULL" : "NON-NULL",
                afterW,
                afterH
        ));

        return after;
    }

    @Override
    public EnumSet<CombatEngineLayers> getActiveLayers() {
        return EnumSet.of(CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER);
    }

    @Override
    public float getRenderRadius() {
        if (missile == null) return 500f;
        float maxWingSpan = 0f;
        if (leftWing != null) {
            maxWingSpan = Math.max(maxWingSpan, Math.max(leftWing.getWidth(), leftWing.getHeight()));
        }
        if (rightWing != null) {
            maxWingSpan = Math.max(maxWingSpan, Math.max(rightWing.getWidth(), rightWing.getHeight()));
        }
        return missile.getCollisionRadius() + maxWingSpan + 400f;
    }
    

    @Override
    public void advance(float amount) {
        if (!loggedFirstAdvance) {
            loggedFirstAdvance = true;
            LOG.info(String.format(
                    "First advance(): expired=%s didDamage=%s hp=%.1f inPlay=%s",
                    missile.isExpired(),
                    missile.didDamage(),
                    missile.getHitpoints(),
                    Global.getCombatEngine() != null && Global.getCombatEngine().isEntityInPlay(missile)
            ));
        }

        if (missile.isExpired() || missile.didDamage() || missile.getHitpoints() <= 0f) {
            return;
        }
        float clampedAmount = Math.max(0f, Math.min(amount, MAX_FRAME_DELTA));
        elapsed += clampedAmount;
        renderLogCooldown = Math.max(0f, renderLogCooldown - clampedAmount);

        if (elapsed <= deployDelay) {
            rawProgress = 0f;
            deployProgress = 0f;
        } else {
            rawProgress = Math.min(1f, (elapsed - deployDelay) / deployDuration);
            // Smooth ease-out curve so wings snap open and settle without harsh pop
            deployProgress = 1f - (1f - rawProgress) * (1f - rawProgress);
        }

        while (nextMilestoneIndex < ADVANCE_MILESTONES.length && elapsed >= ADVANCE_MILESTONES[nextMilestoneIndex]) {
            float m = ADVANCE_MILESTONES[nextMilestoneIndex++];
            LOG.info(String.format("advance() milestone %.1fs: elapsed=%.2f raw=%.2f progress=%.2f", m, elapsed, rawProgress, deployProgress));
        }
    }

    @Override
    public boolean isExpired() {
        CombatEngineAPI engine = Global.getCombatEngine();
        boolean inPlay = engine != null && engine.isEntityInPlay(missile);
        boolean expired = missile.isExpired() || !inPlay;
        if (expired && !loggedExpired) {
            loggedExpired = true;
            LOG.info(String.format(
                    "isExpired() true: missile.isExpired=%s, inPlay=%s, elapsed=%.2f",
                    missile.isExpired(), inPlay, elapsed
            ));
        }
        return expired;
    }

    @Override
    public void render(CombatEngineLayers layer, ViewportAPI viewport) {
        if (!loggedFirstRenderAnyLayer) {
            loggedFirstRenderAnyLayer = true;
            LOG.info("render() invoked on layer=" + layer);
        }

        if (isExpired() || layer != CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER) return;

        float facing = missile.getFacing();
        Vector2f origin = missile.getLocation();

        float leftRel = lerpAngle(leftStowedAngle, leftDeployedAngle, deployProgress);
        float rightRel = lerpAngle(rightStowedAngle, rightDeployedAngle, deployProgress);

        if (!loggedFirstRenderTargetLayer || renderLogCooldown <= 0f) {
            boolean firstRender = !loggedFirstRenderTargetLayer;
            loggedFirstRenderTargetLayer = true;
            renderLogCooldown = 1.5f;
            Vector2f lWorld = toWorld(origin, facing, leftHingeOffset);
            Vector2f rWorld = toWorld(origin, facing, rightHingeOffset);
            boolean visibleLeft = viewport == null || viewport.isNearViewport(lWorld, getRenderRadius());
            boolean visibleRight = viewport == null || viewport.isNearViewport(rWorld, getRenderRadius());
            LOG.info(String.format(
                    "%s: t=%.2f raw=%.2f progress=%.2f leftRel=%.1f rightRel=%.1f facing=%.1f origin=(%.1f,%.1f) L=(%.1f,%.1f)[vis=%s] R=(%.1f,%.1f)[vis=%s] sizes[L=%.1fx%.1f,R=%.1fx%.1f,G=%.1fx%.1f]",
                    firstRender ? "First draw" : "Drawing wings",
                    elapsed, rawProgress, deployProgress, leftRel, rightRel, facing, origin.x, origin.y,
                    lWorld.x, lWorld.y, visibleLeft, rWorld.x, rWorld.y, visibleRight,
                    leftWing != null ? leftWing.getWidth() : -1f, leftWing != null ? leftWing.getHeight() : -1f,
                    rightWing != null ? rightWing.getWidth() : -1f, rightWing != null ? rightWing.getHeight() : -1f,
                    tipGlow != null ? tipGlow.getWidth() : -1f, tipGlow != null ? tipGlow.getHeight() : -1f
            ));
        }

        drawWing(leftWing, origin, facing, leftHingeOffset, facing + leftRel);
        drawWing(rightWing, origin, facing, rightHingeOffset, facing + rightRel);

        if (tipGlow != null && tipGlow.getWidth() > 0f && tipGlow.getHeight() > 0f && deployProgress > 0.05f) {
            float alpha = Math.min(1f, deployProgress * 1.25f) * 0.85f;
            drawGlow(origin, facing, leftHingeOffset, facing + leftRel, alpha);
            drawGlow(origin, facing, rightHingeOffset, facing + rightRel, alpha);
        }
    }

    private void drawWing(SpriteAPI sprite, Vector2f origin, float facing, Vector2f localOffset, float worldAngle) {
        if (sprite == null || sprite.getWidth() <= 0f || sprite.getHeight() <= 0f) return;
        Vector2f hingeWorld = toWorld(origin, facing, localOffset);

        float spriteAngle = worldAngle - 90f;
        float halfSpan = sprite.getHeight() * 0.5f;
        // Negated so the root sits on hingeWorld and the blade extends outward
        Vector2f centerWorld = toWorld(hingeWorld, spriteAngle, new Vector2f(0f, -halfSpan));

        sprite.setNormalBlend();
        sprite.setAngle(spriteAngle);
        sprite.renderAtCenter(centerWorld.x, centerWorld.y);
    }

    private void drawGlow(Vector2f origin, float facing, Vector2f localOffset, float worldAngle, float alpha) {
        Vector2f hingeWorld = toWorld(origin, facing, localOffset);
        tipGlow.setAdditiveBlend();
        if (glowColor != null) {
            tipGlow.setColor(glowColor);
        }
        tipGlow.setAlphaMult(alpha);
        tipGlow.setAngle(worldAngle - 90f);
        tipGlow.renderAtCenter(hingeWorld.x, hingeWorld.y);
        tipGlow.setNormalBlend();
    }

    private static String describeSprite(SpriteAPI sprite) {
        if (sprite == null) return "NULL";
        return sprite.getWidth() + "x" + sprite.getHeight();
    }

    private static Vector2f toWorld(Vector2f origin, float facingDeg, Vector2f local) {
        float rad = (float) Math.toRadians(facingDeg);
        float cos = (float) Math.cos(rad);
        float sin = (float) Math.sin(rad);
        float wx = origin.x + local.x * cos - local.y * sin;
        float wy = origin.y + local.x * sin + local.y * cos;
        return new Vector2f(wx, wy);
    }

    private static float lerpAngle(float a, float b, float t) {
        float diff = MathUtils.getShortestRotation(a, b);
        return a + diff * t;
    }

    public float getDeployProgress() {
        return deployProgress;
    }

    public boolean isDeployed() {
        return deployProgress >= 0.999f;
    }
}

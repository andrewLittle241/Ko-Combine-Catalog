package com.Ko_Combine_Catalog.shipsystems.Nebula_Cloud;

import com.fs.starfarer.api.combat.ShipAPI;
import org.lwjgl.util.vector.Vector2f;

public class NebulaCloudZone {
    public final Vector2f location;
    public final Vector2f velocity;
    public final float radius;
    public final float duration;
    public final ShipAPI sourceShip;

    public float elapsed = 0f;
    public float particleTimer = 0f;

    public NebulaCloudZone(
            Vector2f location,
            Vector2f velocity,
            float radius,
            float duration,
            ShipAPI sourceShip
    ) {
        this.location = new Vector2f(location);
        this.velocity = new Vector2f(velocity);
        this.radius = radius;
        this.duration = duration;
        this.sourceShip = sourceShip;
    }

    public boolean isExpired() {
        return elapsed >= duration;
    }

    public float getRemainingRatio() {
        return Math.max(0f, 1f - (elapsed / duration));
    }
}

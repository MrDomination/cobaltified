package com.mrdomination80.cobaltified.client.render;

import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;

/** Everything the King's model needs to pose itself for one frame. Timers are in ticks, -1 = not playing. */
public class CobaltKingRenderState extends ArmedEntityRenderState {
    public float aggro;          // 0..1 battle stance
    public float introT = -1;    // awakening after he spawns
    public float beamT = -1;     // laser: draw back, point, fire, recoil
    public boolean beamLeft;     // which arm fires the laser
    public float teleportT = -1; // landing crouch after a teleport
    public float slashT = -1;    // overhead sword chop
    public float hurt;           // 1 right after a hit, fades to 0
    public float fly;            // 0..1 airborne
    public float glide;          // 0..1 flying forward fast
    public float dive;           // 0..1 plunging downward
    public float flyPitch;       // degrees the whole body tips forward while flying
    public float flyRoll;        // degrees of bank
    public float sit;            // 0..1 sitting on a throne
    public boolean asleep;       // the King napping: head down, slow breathing
    public boolean crouching;    // transformed player sneaking
}

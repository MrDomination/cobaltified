package com.mrdomination80.cobaltified.client.render;

/** Implemented by the vanilla player renderer (through a mixin) so it can hand transformed players over. */
public interface KingRendererHolder {
    CobaltKingPlayerRenderer cobaltified$king();
}

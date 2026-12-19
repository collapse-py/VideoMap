package com.videomap.mixin;

import com.videomap.FixedFrameAccess;
import net.minecraft.world.entity.decoration.ItemFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ItemFrame.class)
public abstract class ItemFrameMixin implements FixedFrameAccess {
    @Shadow
    private boolean fixed;

    @Override
    public void particleMap4k$setFixed(boolean value) {
        this.fixed = value;
    }
}

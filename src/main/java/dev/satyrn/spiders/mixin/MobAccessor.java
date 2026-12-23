// Gives access to the control fields of a mob.
package dev.satyrn.spiders.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.JumpControl;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Mob.class)
public interface MobAccessor {
	@Accessor("goalSelector")
	GoalSelector spiders$goalSelector();

	@Accessor("targetSelector")
	GoalSelector spiders$targetSelector();

	@Accessor("moveControl")
	void spiders$setMoveControl(MoveControl<?> control);

	@Accessor("lookControl")
	void spiders$setLookControl(LookControl control);

	@Accessor("jumpControl")
	void spiders$setJumpControl(JumpControl control);

	@Accessor("persistenceRequired")
	void spiders$setPersistence(boolean required);
}

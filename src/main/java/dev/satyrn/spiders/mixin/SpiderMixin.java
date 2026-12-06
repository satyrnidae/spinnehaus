// Holds the climb state of a spider.
package dev.satyrn.spiders.mixin;

import dev.satyrn.spiders.Climber;
import dev.satyrn.spiders.climb.ClimbPhysics;
import dev.satyrn.spiders.climb.ClimbState;
import dev.satyrn.spiders.control.ClimberJumpControl;
import dev.satyrn.spiders.control.ClimberLookControl;
import dev.satyrn.spiders.control.ClimberMoveControl;
import dev.satyrn.spiders.control.SurfaceStrollGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import dev.satyrn.spiders.path.SurfaceNavigation;
import dev.satyrn.spiders.SpidersConfig;
import dev.satyrn.spiders.climb.ClimbRules;
import dev.satyrn.spiders.control.BetterLeapAtTargetGoal;
import dev.satyrn.spiders.house.FleeToHouseGoal;
import dev.satyrn.spiders.house.IdleWebGoal;
import dev.satyrn.spiders.house.ReturnHouseGoal;
import dev.satyrn.spiders.house.SpiderHouse;
import dev.satyrn.spiders.web.WebThrowGoal;
import net.minecraft.world.entity.ai.Brain;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.spider.Spider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import dev.satyrn.spiders.house.RetreatGoal;
import dev.satyrn.spiders.house.WanderAwayGoal;

@Mixin(Spider.class)
public abstract class SpiderMixin implements Climber {
	private static final Identifier SPIDERS$FOLLOW_RANGE_ID = Identifier.fromNamespaceAndPath("spiders", "follow_range_increase");
	private static final TagKey<EntityType<?>> SPIDERS$TARGETS = TagKey.create(Registries.ENTITY_TYPE,
		Identifier.fromNamespaceAndPath("spiders", "spider_targets"));
	private static final ClimbRules SPIDERS$RULES = new ClimbRules() {
		@Override
		public boolean canAttachToSide(Mob mob, Direction side) {
			// Rain makes a spider lose its grip on walls, unless it is jumping.
			if (SpidersConfig.preventClimbingInRain && side.getAxis() != Direction.Axis.Y
				&& !((LivingEntityInvoker) mob).spiders$jumping()
				&& mob.level().isRainingAt(BlockPos.containing(mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ()))) {
				return false;
			}
			return true;
		}
	};
	private final ClimbState spiders$state = new ClimbState();
	private Brain<Spider> spiders$brain;

	@Override
	public Brain<Spider> spiders$brain() {
		return this.spiders$brain;
	}

	@Override
	public void spiders$setBrain(Brain<Spider> brain) {
		this.spiders$brain = brain;
	}

	@Override
	public ClimbRules spiders$rules() {
		return SPIDERS$RULES;
	}

	@Override
	public ClimbState spiders$state() {
		return this.spiders$state;
	}

	@Inject(method = "<init>*", at = @At("RETURN"))
	private void spiders$init(CallbackInfo ci) {
		Spider spider = (Spider) (Object) this;
		spider.getAttribute(Attributes.STEP_HEIGHT).setBaseValue(0.1);
		this.spiders$state.attachmentOffsetY = ClimbPhysics.VERTICAL_OFFSET;
		this.spiders$state.prevAttachmentOffsetY = ClimbPhysics.VERTICAL_OFFSET;
		this.spiders$state.lastAttachmentOffsetY = ClimbPhysics.VERTICAL_OFFSET;
		spider.getAttribute(Attributes.FOLLOW_RANGE).addOrUpdateTransientModifier(
			new AttributeModifier(SPIDERS$FOLLOW_RANGE_ID, 8.0, AttributeModifier.Operation.ADD_VALUE));
		spider.getNavigation().updatePathfinderMaxVisitedNodes();
		installControls((Spider & Climber) (Object) this);
		replaceGoals((Spider & Climber) (Object) this);
		// The Entity constructor reads the size from the entity type and skips getDefaultDimensions.
		spider.refreshDimensions();
		this.spiders$brain = SpiderHouse.newBrain(spider, Brain.Packed.EMPTY);
	}

	@Inject(method = "createNavigation", at = @At("HEAD"), cancellable = true)
	private void spiders$navigation(Level level, CallbackInfoReturnable<PathNavigation> cir) {
		cir.setReturnValue(createSurfaceNavigation((Spider & Climber) (Object) this, level));
	}

	private static <T extends Mob & Climber> PathNavigation createSurfaceNavigation(T mob, Level level) {
		return new SurfaceNavigation<>(mob, level);
	}

	private static <T extends Spider & Climber> void replaceGoals(T spider) {
		MobAccessor access = (MobAccessor) spider;
		for (WrappedGoal wrapped : List.copyOf(access.spiders$goalSelector().getAvailableGoals())) {
			if (wrapped.getGoal() instanceof LeapAtTargetGoal) {
				access.spiders$goalSelector().removeGoal(wrapped.getGoal());
				access.spiders$goalSelector().addGoal(wrapped.getPriority(), new BetterLeapAtTargetGoal<>(spider, 0.4F));
			}
			if (wrapped.getGoal() instanceof RandomStrollGoal) {
				// The surface stroll picks points on walls and ceilings. The vanilla stroll has the same priority and pace.
				access.spiders$goalSelector().removeGoal(wrapped.getGoal());
				access.spiders$goalSelector().addGoal(wrapped.getPriority(), new SurfaceStrollGoal(spider, 0.8));
			}
		}
		access.spiders$goalSelector().addGoal(3, new WebThrowGoal(spider));
		// The flee goal has a lower number than the attack goals, so it replaces them.
		access.spiders$goalSelector().addGoal(1, new RetreatGoal(spider));
		access.spiders$goalSelector().addGoal(2, new FleeToHouseGoal(spider));
		// A spider with a house goes home in daylight before anything else that moves it.
		access.spiders$goalSelector().addGoal(3, new ReturnHouseGoal(spider, ReturnHouseGoal.Health.DAY));
		// A hurt spider goes home with a medium priority. A spider at full health goes home when nothing else runs.
		access.spiders$goalSelector().addGoal(4, new ReturnHouseGoal(spider, ReturnHouseGoal.Health.HURT));
		access.spiders$goalSelector().addGoal(7, new ReturnHouseGoal(spider, ReturnHouseGoal.Health.FULL));
		access.spiders$goalSelector().addGoal(4, new WanderAwayGoal(spider));
		access.spiders$goalSelector().addGoal(5, new IdleWebGoal(spider));
		// A spider hunts the entity types of the spider_targets tag at any light level.
		access.spiders$targetSelector().addGoal(4, new NearestAttackableTargetGoal<>(spider, LivingEntity.class, true,
			(target, level) -> target.is(SPIDERS$TARGETS)));
		for (WrappedGoal wrapped : access.spiders$targetSelector().getAvailableGoals()) {
			if (wrapped.getGoal() instanceof TargetGoal target) {
				target.setUnseenMemoryTicks(200);
			}
		}
	}

	private static <T extends Mob & Climber> void installControls(T mob) {
		MobAccessor controls = (MobAccessor) mob;
		controls.spiders$setMoveControl(new ClimberMoveControl<>(mob));
		controls.spiders$setLookControl(new ClimberLookControl(mob));
		controls.spiders$setJumpControl(new ClimberJumpControl(mob));
	}
}

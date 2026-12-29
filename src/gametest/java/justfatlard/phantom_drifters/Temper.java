package justfatlard.phantom_drifters;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import justfatlard.pandorical.gametest.ServerSmoke;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.core.BlockPos;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Whom the herd minds, whom it goes for, and when it lets them go. */
public class Temper {

	private static final int WEEK_AWAKE = 7 * 24000;

	/** Somebody a week without sleep stands in the middle of a herd, and before that beyond where vanilla's despawn. */
	@GameTest(maxTicks = 1200)
	public void leavesPeopleBe(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(-6000, 180, 0);
		Stage.hold(end, at, 6, true);
		Herd herd = Stage.herd(end, at, 4);
		ServerPlayer player = Stage.player(helper, "awake", at.add(0, 0, 200));
		player.getStats().setValue(player, Stats.CUSTOM.get(Stats.TIME_SINCE_REST), WEEK_AWAKE);
		helper.runAfterDelay(100, () -> {
			helper.assertTrue(Stage.inWorld(end, herd).size() == 5, "with somebody 200 blocks off " + Stage.inWorld(end, herd).size() + " of 5 are left");
			Stage.put(end, player, herd.at().add(6, 3, 0));
		});
		helper.onEachTick(() -> {
			if (helper.getTick() < 101) return;
			helper.assertTrue(herd.foe() == null, "the herd is after somebody who did nothing");
			for (Drifter one : Stage.inWorld(end, herd)) {
				helper.assertTrue(one.getTarget() == null, "one of them has picked a target");
				helper.assertTrue(!one.isOnFire(), "one of them burns in the End");
			}
			helper.assertTrue(player.getHealth() == player.getMaxHealth(), "somebody who did nothing was hurt by " + player.getLastDamageSource());
		});
		helper.runAfterDelay(1100, () -> {
			helper.assertTrue(player.level() == end, "the player is not in the End");
			ServerSmoke.leave(player);
			Stage.clear(end, herd);
			Stage.hold(end, at, 6, false);
			helper.succeed();
		});
	}

	/** One of the young is hit, and every one of the herd comes for whoever did it, until time runs out on it. */
	@GameTest(maxTicks = 4000)
	public void theWholeHerdTurns(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(-6000, 180, 6000);
		Stage.hold(end, at, 6, true);
		Herd herd = Stage.herd(end, at, 3);
		ServerPlayer player = Stage.player(helper, "striker", at.add(12, 0, 0));
		Set<Drifter> struck = new HashSet<>();
		long[] hitAt = {0};
		long[] letGoAt = {0};
		helper.runAfterDelay(20, () -> {
			player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 100000, 3));
			hit(end, herd.youngOut().getFirst(), player, 1);
			hitAt[0] = helper.getTick();
			helper.assertTrue(herd.foe() == player, "the herd took no notice");
		});
		helper.onEachTick(() -> {
			if (hitAt[0] == 0) return;
			if (player.getLastDamageSource() != null && player.getLastDamageSource().getEntity() instanceof Drifter one) struck.add(one);
			player.setHealth(player.getMaxHealth());
			player.setPos(at.add(12, 0, 0));
			if (letGoAt[0] == 0 && herd.foe() == null) letGoAt[0] = helper.getTick();
		});
		helper.succeedWhen(() -> {
			helper.assertTrue(letGoAt[0] > 0, "the herd is still after them, " + struck.size() + " of 4 having struck");
			long lasted = letGoAt[0] - hitAt[0];
			helper.assertTrue(lasted >= Herd.ANGER - 5 && lasted <= Herd.ANGER + 5, "it gave up after " + lasted + " ticks");
			helper.assertTrue(struck.contains(herd.mother()), "the mother never struck: " + struck.size() + " did");
			helper.assertTrue(struck.size() == 4, "only " + struck.size() + " of 4 struck");
			ServerSmoke.leave(player);
			Stage.clear(end, herd);
			Stage.hold(end, at, 6, false);
		});
	}

	/** The mother never bites: she stops short and shrieks, and armor is no help against it. */
	@GameTest(maxTicks = 1200)
	public void sheShrieks(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(-6000, 180, 12000);
		Stage.hold(end, at, 6, true);
		Herd herd = Stage.herd(end, at, 0);
		ServerPlayer player = Stage.player(helper, "armored", at.add(12, 0, 0));
		helper.runAfterDelay(20, () -> {
			player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
			player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
			player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
			player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
			hit(end, herd.mother(), player, 1);
		});
		// The first blow, kept: the game forgets a source after two seconds.
		DamageSource[] struck = {null};
		double[] off = {0};
		float[] lost = {0};
		helper.onEachTick(() -> {
			if (struck[0] != null || player.getLastDamageSource() == null) return;
			struck[0] = player.getLastDamageSource();
			off[0] = herd.mother().distanceTo(player);
			lost[0] = player.getMaxHealth() - player.getHealth();
		});
		helper.succeedWhen(() -> {
			helper.assertTrue(struck[0] != null, "she has not struck yet");
			helper.assertTrue(struck[0].is(DamageTypes.SONIC_BOOM), "she struck with " + struck[0]);
			helper.assertTrue(off[0] > 5, "she shrieked from " + off[0] + " blocks off");
			helper.assertTrue(Math.abs(lost[0] - expected(end)) < 0.1, "in full netherite it took " + lost[0] + ", not " + expected(end));
			ServerSmoke.leave(player);
			Stage.clear(end, herd);
			Stage.hold(end, at, 6, false);
		});
	}

	/** Behind a wall by the time it has built, nobody is hurt. */
	@GameTest(maxTicks = 1200)
	public void aWallStopsTheShriek(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(-6000, 180, -12000);
		Stage.hold(end, at, 6, true);
		Herd herd = Stage.herd(end, at, 0);
		ServerPlayer player = Stage.player(helper, "sheltered", at.add(12, 0, 0));
		AABB shell = player.getBoundingBox().inflate(1);
		long[] building = {0};
		boolean[] hurt = {false};
		helper.runAfterDelay(20, () -> hit(end, herd.mother(), player, 1));
		helper.onEachTick(() -> {
			DamageSource source = player.getLastDamageSource();
			hurt[0] |= source != null && source.is(DamageTypes.SONIC_BOOM);
			if (building[0] > 0 || herd.mother() == null || !herd.mother().isBuildingShriek()) return;
			building[0] = helper.getTick();
			BlockPos.betweenClosedStream(shell).filter(p -> !new AABB(p).intersects(player.getBoundingBox()))
				.forEach(p -> end.setBlockAndUpdate(p, Blocks.OBSIDIAN.defaultBlockState()));
		});
		helper.succeedWhen(() -> {
			helper.assertTrue(building[0] > 0, "she never came to shriek");
			helper.assertTrue(helper.getTick() > building[0] + Drifter.SHRIEK_BUILDS + 20, "it is still building");
			helper.assertTrue(!hurt[0], "the shriek went through the wall");
			BlockPos.betweenClosedStream(shell).forEach(p -> end.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState()));
			ServerSmoke.leave(player);
			Stage.clear(end, herd);
			Stage.hold(end, at, 6, false);
		});
	}

	private static float expected(ServerLevel end) {
		return switch (end.getDifficulty()) {
			case EASY -> Math.min(Drifter.SHRIEK_DAMAGE / 2 + 1, Drifter.SHRIEK_DAMAGE);
			case HARD -> Drifter.SHRIEK_DAMAGE * 1.5F;
			default -> Drifter.SHRIEK_DAMAGE;
		};
	}

	/** Getting well away ends it, and so does dying. */
	@GameTest(maxTicks = 300)
	public void letsThemGo(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(-6000, 180, -6000);
		Stage.hold(end, at, 6, true);
		Herd herd = Stage.herd(end, at, 2);
		ServerPlayer player = Stage.player(helper, "runner", at.add(12, 0, 0));
		helper.runAfterDelay(20, () -> hit(end, herd.mother(), player, 1));
		helper.runAfterDelay(25, () -> {
			helper.assertTrue(herd.foe() == player, "hitting the mother did not turn the herd");
			Stage.put(end, player, at.add(12 + Herd.GIVE_UP - 6, 0, 0));
		});
		helper.runAfterDelay(30, () -> {
			helper.assertTrue(herd.foe() == player, "it gave up short of the distance");
			Stage.put(end, player, at.add(12 + Herd.GIVE_UP + 3, 0, 0));
		});
		helper.runAfterDelay(35, () -> {
			helper.assertTrue(herd.foe() == null, "it is still after somebody well away");
			Stage.put(end, player, at.add(12, 0, 0));
			hit(end, herd.mother(), player, 5);
			helper.assertTrue(herd.foe() == player, "a second blow did not turn it again");
			player.setHealth(0);
			player.die(end.damageSources().generic());
		});
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(herd.foe() == null, "it is still after the dead");
			ServerSmoke.leave(player);
			Stage.clear(end, herd);
			Stage.hold(end, at, 6, false);
			helper.succeed();
		});
	}

	/** Her young without her are vanilla's phantoms, all of them, and one of them comes for her killer. */
	@GameTest(maxTicks = 1200)
	public void herDeathScattersThem(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(-9000, 180, 0);
		Stage.hold(end, at, 6, true);
		Herd herd = Stage.herd(end, at, 5);
		ServerPlayer player = Stage.player(helper, "killer", at.add(8, 0, 0));
		AABB about = AABB.ofSize(at, 300, 300, 300);
		boolean[] dead = {false};
		helper.runAfterDelay(20, () -> {
			// Hers go to whoever killed her, there being nothing under her but the void.
			BlockPos floor = player.blockPosition().below(2);
			for (BlockPos p : BlockPos.betweenClosed(floor.offset(-2, 0, -2), floor.offset(2, 0, 2))) end.setBlockAndUpdate(p, Blocks.END_STONE.defaultBlockState());
			// The islands are wherever this run's seed put them.
			ground(end, herd.mother(), false);
			hit(end, herd.mother(), player, 1000);
			dead[0] = true;
			List<ItemEntity> scales = end.getEntitiesOfClass(ItemEntity.class, about, item -> item.getItem().is(PhantomScale.ITEM));
			helper.assertTrue(scales.size() == 1 && scales.getFirst().getItem().getCount() == 1, "she dropped " + scales.size() + " lots of scales");
			helper.assertTrue(scales.getFirst().distanceTo(player) < 1, "her scale fell into the void, " + scales.getFirst().distanceTo(player) + " blocks from her killer");
			helper.assertTrue(herd.isOver(), "the herd goes on without her");
			List<Phantom> left = end.getEntitiesOfClass(Phantom.class, about, p -> p.isAlive() && !(p instanceof Drifter));
			helper.assertTrue(left.size() == 5, left.size() + " ordinary phantoms are left of her 5 young");
			helper.assertTrue(end.getEntitiesOfClass(Drifter.class, about, Drifter::isAlive).isEmpty(), "some of them are still the herd's");
			int membranes = end.getEntitiesOfClass(ItemEntity.class, about).stream().map(ItemEntity::getItem)
				.filter(stack -> stack.is(Items.PHANTOM_MEMBRANE)).mapToInt(stack -> stack.getCount()).sum();
			helper.assertTrue(membranes >= 2 && membranes <= 4, "she dropped " + membranes + " membranes");
		});
		helper.runAfterDelay(25, () -> helper.assertTrue(!Herds.of(end).all().contains(herd), "the herd is still on the books"));
		helper.succeedWhen(() -> {
			List<Phantom> left = end.getEntitiesOfClass(Phantom.class, about, p -> p.isAlive() && !(p instanceof Drifter));
			helper.assertTrue(dead[0] && left.stream().anyMatch(p -> p.getTarget() == player), "none of the " + left.size() + " hunts her killer");
			left.forEach(Phantom::discard);
			ServerSmoke.leave(player);
			Stage.hold(end, at, 6, false);
		});
	}

	/** With an island under her, hers fall to it where she died. */
	@GameTest(maxTicks = 200)
	public void overLandHersFallWhereSheDied(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(-9000, 180, 3000);
		Stage.hold(end, at, 6, true);
		Herd herd = Stage.herd(end, at, 2);
		ServerPlayer player = Stage.player(helper, "archer", at.add(20, 0, 0));
		helper.runAfterDelay(20, () -> {
			Drifter mother = herd.mother();
			ground(end, mother, true);
			Vec3 died = mother.position();
			hit(end, mother, player, 1000);
			List<ItemEntity> scales = end.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(at, 200, 200, 200), item -> item.getItem().is(PhantomScale.ITEM));
			helper.assertTrue(scales.size() == 1 && scales.getFirst().position().distanceTo(died) < 1, "over land her scale is not where she died: " + scales);
			scales.forEach(ItemEntity::discard);
			end.getEntitiesOfClass(Phantom.class, AABB.ofSize(at, 300, 300, 300), p -> !(p instanceof Drifter)).forEach(Phantom::discard);
			ServerSmoke.leave(player);
			Stage.hold(end, at, 6, false);
			helper.succeed();
		});
	}

	/** Nothing at all below the middle of her, or one block ten down. */
	private static void ground(ServerLevel end, Drifter her, boolean some) {
		BlockPos under = her.blockPosition();
		for (int y = end.getMinY(); y <= under.getY(); y++) end.setBlock(under.atY(y), Blocks.AIR.defaultBlockState(), 2);
		if (some) end.setBlock(under.below(10), Blocks.END_STONE.defaultBlockState(), 2);
	}

	/** Two, however they are laid out, are an elytra; one is nothing. */
	@GameTest
	public void twoScalesAreAnElytra(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ItemStack scale = new ItemStack(PhantomScale.ITEM);
		for (List<ItemStack> laid : List.of(List.of(scale, scale, ItemStack.EMPTY, ItemStack.EMPTY), List.of(scale, ItemStack.EMPTY, ItemStack.EMPTY, scale))) {
			CraftingInput input = CraftingInput.of(2, 2, laid);
			ItemStack made = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).map(recipe -> recipe.value().assemble(input)).orElse(ItemStack.EMPTY);
			helper.assertTrue(made.is(Items.ELYTRA) && made.getCount() == 1, "two scales make " + made);
		}
		CraftingInput one = CraftingInput.of(1, 1, List.of(scale));
		helper.assertTrue(level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, one, level).isEmpty(), "one scale makes something");
		helper.succeed();
	}

	private static void hit(ServerLevel end, Drifter one, ServerPlayer player, float damage) {
		one.hurtServer(end, end.damageSources().playerAttack(player), damage);
	}
}

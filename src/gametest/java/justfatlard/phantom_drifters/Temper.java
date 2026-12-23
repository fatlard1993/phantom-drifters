package justfatlard.phantom_drifters;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import justfatlard.pandorical.gametest.ServerSmoke;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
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
			hit(end, herd.mother(), player, 1000);
			dead[0] = true;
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

	private static void hit(ServerLevel end, Drifter one, ServerPlayer player, float damage) {
		one.hurtServer(end, end.damageSources().playerAttack(player), damage);
	}
}

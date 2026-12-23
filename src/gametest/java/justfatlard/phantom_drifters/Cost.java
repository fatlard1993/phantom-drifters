package justfatlard.phantom_drifters;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import justfatlard.pandorical.gametest.ServerSmoke;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.phys.Vec3;

/** What a full herd takes out of a server's tick, against as many of vanilla's phantoms. A measurement, in the log. */
public class Cost {

	private static final int TICKS = 4000;

	private static long collections() {
		return java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(java.lang.management.GarbageCollectorMXBean::getCollectionCount).sum();
	}

	@GameTest(maxTicks = 200)
	public void ofAFullHerd(GameTestHelper helper) {
		if (!ServerSmoke.full()) {
			helper.succeed();
			return;
		}
		ServerLevel end = Stage.end(helper);
		BlockPos shore = Stage.shore(end, 12000, 12000);
		Vec3 at = Vec3.atCenterOf(shore).add(-20, 8, 0);
		Stage.hold(end, at, 6, true);
		Vec3 open = Stage.open(end, at);
		Herd herd = Stage.herd(end, open, Herd.MOST_YOUNG);
		List<Phantom> vanilla = new ArrayList<>();
		for (int i = 0; i < 9; i++) {
			Phantom phantom = EntityTypes.PHANTOM.create(end, EntitySpawnReason.COMMAND);
			phantom.snapTo(at.add(i, 20, 0));
			phantom.finalizeSpawn(end, end.getCurrentDifficultyAt(shore), EntitySpawnReason.COMMAND, null);
			vanilla.add(phantom);
		}
		helper.runAfterDelay(20, () -> {
			long herdNanos = 0, vanillaNanos = 0;
			long[] each = new long[TICKS];
			// Of this thread alone, which nothing else on the machine adds to.
			var threads = java.lang.management.ManagementFactory.getThreadMXBean();
			long[] worked = new long[TICKS];
			double flown = 0;
			int whole = 0;
			List<Drifter> all = new ArrayList<>(herd.youngOut());
			all.add(herd.mother());
			for (int i = 0; i < TICKS * 2; i++) {
				if (herd.isOver() || herd.young() < Herd.MOST_YOUNG) {
					StringBuilder how = new StringBuilder();
					for (Drifter one : all) {
						how.append("; ").append(one.isMother() ? "mother" : "young").append(' ').append(one.getRemovalReason()).append(" health ").append(one.getHealth())
							.append(" by ").append(one.getLastDamageSource()).append(" at ").append(one.position()).append(one.isInWall() ? " in a wall" : "")
							.append(" ticking ").append(end.isPositionEntityTicking(one.blockPosition()));
					}
					helper.fail("the herd is short at " + i + ", over " + herd.isOver() + ", books " + herd.young() + ", out " + herd.youngOut().size() + how);
				}
				// Out past what is loaded she is taken in, and there is nothing to measure: back to where she began.
				herd.tick(end);
				if (!herd.isOut()) {
					herd.moveTo(open);
					herd.tick(end);
				}
				int hunger = herd.untilHungry();
				boolean looking = herd.pasture() != null;
				long collected = collections();
				long before = threads.getCurrentThreadCpuTime();
				long start = System.nanoTime();
				herd.tick(end);
				Vec3 was = herd.at();
				herd.mother().tick();
				if (i >= TICKS) flown += herd.at().distanceTo(was);
				for (Drifter one : herd.youngOut()) one.tick();
				long middle = System.nanoTime();
				long work = threads.getCurrentThreadCpuTime() - before;
				for (Phantom one : vanilla) one.tick();
				if (i < TICKS) continue;
				if (middle - start > 2_000_000) {
					PhantomDrifters.LOGGER.info("SLOW {} us, {} of them work, at {}: {}{}{}, {} garbage collections", (middle - start) / 1000, work / 1000, i, herd.untilHungry() > hunger ? "ate" : "did not eat",
						looking ? ", with an edge in mind" : "", herd.pasture() != null && !looking ? ", found an edge" : "", collections() - collected);
				}
				herdNanos += middle - start;
				if (herd.youngOut().size() == Herd.MOST_YOUNG) whole++;
				each[i - TICKS] = middle - start;
				worked[i - TICKS] = work;
				vanillaNanos += System.nanoTime() - middle;
			}
			helper.assertTrue(!herd.isOver() && herd.young() == Herd.MOST_YOUNG, "it was no full herd that was measured: " + herd.young() + " young");
			helper.assertTrue(whole > TICKS * 0.95, "all nine were flying for only " + whole + " of " + TICKS + " ticks");
			helper.assertTrue(flown > TICKS * 0.02, "she hung still while she was measured: " + flown + " blocks in " + TICKS + " ticks");
			Arrays.sort(each);
			Arrays.sort(worked);
			PhantomDrifters.LOGGER.info("COST in work alone {} us a tick, 99 in 100 under {} us, worst three {} {} {} us", Arrays.stream(worked).sum() / TICKS / 1000.0,
				worked[TICKS * 99 / 100] / 1000, worked[TICKS - 3] / 1000, worked[TICKS - 2] / 1000, worked[TICKS - 1] / 1000);
			Herds herds = new Herds();
			long start = System.nanoTime();
			int surveys = 0;
			for (; surveys < 20; surveys++) Stage.pasture(end, herds, shore);
			long survey = System.nanoTime() - start;
			PhantomDrifters.LOGGER.info("COST a full herd, {} blocks flown, {} us a tick, 99 in 100 under {} us, worst three {} {} {} us; nine vanilla phantoms {} us; an edge found and looked over {} us in all",
				(int) flown, herdNanos / TICKS / 1000.0, each[TICKS * 99 / 100] / 1000, each[TICKS - 3] / 1000, each[TICKS - 2] / 1000, each[TICKS - 1] / 1000, vanillaNanos / TICKS / 1000.0, survey / surveys / 1000);
			Stage.clear(end, herd);
			Stage.hold(end, at, 6, false);
			helper.succeed();
		});
	}
}

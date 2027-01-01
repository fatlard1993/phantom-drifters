package justfatlard.phantom_drifters;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import justfatlard.pandorical.gametest.ServerSmoke;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

/** A herd stays whole, there are only so many, and they keep to the outer End. */
public class Keeping {

	/** Its chunks unload with one of the young off in another, and when they come back so do all of them, once each. */
	@GameTest(maxTicks = 2000)
	public void comesBackWhole(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(9000, 180, 0);
		Vec3 off = at.add(80, 0, 0);
		Stage.hold(end, at, 2, true);
		Stage.hold(end, off, 0, true);
		Herd herd = Stage.herd(end, at, 5);
		Set<UUID> all = new HashSet<>();
		UUID[] strayed = new UUID[1];
		helper.startSequence()
			.thenExecuteAfter(20, () -> {
				all.addAll(Stage.members(herd));
				helper.assertTrue(all.size() == 6, "the herd came out as " + all.size());
				herd.mother().setNoAi(true);
				herd.mother().setDeltaMovement(Vec3.ZERO);
				Drifter stray = herd.youngOut().getFirst();
				strayed[0] = stray.getUUID();
				stray.setCustomName(Component.literal("Stray"));
				stray.setNoAi(true);
				stray.setHealth(7);
				stray.setDeltaMovement(Vec3.ZERO);
				stray.snapTo(off);
			})
			.thenExecuteAfter(10, () -> {
				helper.assertTrue(Stage.inWorld(end, herd).stream().anyMatch(d -> d.getUUID().equals(strayed[0]) && d.distanceTo(herd.mother()) > 60), "the stray is not off in another chunk");
				Stage.hold(end, off, 0, false);
			})
			.thenWaitUntil(() -> helper.assertTrue(Stage.inWorld(end, herd).stream().anyMatch(d -> d.getUUID().equals(strayed[0]) && d.distanceTo(herd.mother()) < 40),
				"the stray whose chunk unloaded has not come back to her"))
			.thenExecute(() -> {
				Drifter stray = Stage.inWorld(end, herd).stream().filter(d -> d.getUUID().equals(strayed[0])).findFirst().orElseThrow();
				helper.assertTrue(stray.getHealth() == 7 && stray.hasCustomName(), "the stray came back as another phantom");
				helper.assertTrue(Stage.ids(Stage.inWorld(end, herd)).equals(all), "the herd is not who it was");
				Stage.hold(end, at, 2, false);
			})
			.thenWaitUntil(() -> helper.assertTrue(!herd.isOut(), "the herd is out where nothing is loaded"))
			.thenExecuteAfter(60, () -> {
				helper.assertTrue(Stage.inWorld(end, herd).isEmpty(), Stage.inWorld(end, herd).size() + " were left behind when it went");
				// Gone elsewhere meanwhile, as the herd furthest from anybody does.
				herd.moveTo(at.add(0, 0, 3000));
				Stage.hold(end, at, 2, true);
			})
			.thenExecuteAfter(100, () -> {
				int kept = end.getEntitiesOfClass(net.minecraft.world.entity.monster.Phantom.class, net.minecraft.world.phys.AABB.ofSize(at, 300, 300, 300)).size();
				helper.assertTrue(kept == 0, "the herd is elsewhere, and its old chunks have " + kept + " phantoms in them");
				herd.moveTo(at);
			})
			.thenWaitUntil(() -> helper.assertTrue(herd.isOut(), "the herd has not come back"))
			.thenExecuteAfter(40, () -> {
				List<Drifter> now = Stage.inWorld(end, herd);
				helper.assertTrue(now.size() == 6, now.size() + " came back of 6");
				helper.assertTrue(Stage.ids(now).equals(all), "others came back in their place");
				long phantoms = end.getEntitiesOfClass(net.minecraft.world.entity.monster.Phantom.class, net.minecraft.world.phys.AABB.ofSize(at, 300, 300, 300)).size();
				helper.assertTrue(phantoms == 6, phantoms + " phantoms are there where the herd is 6: its chunks kept some too");
				Stage.clear(end, herd);
				Stage.hold(end, at, 2, false);
			})
			.thenSucceed();
	}

	/** What the server writes to its disk while a herd is out, read back as it is when a world opens. */
	@GameTest(maxTicks = 200)
	public void isWrittenDownWhole(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(9000, 180, 6000);
		Stage.hold(end, at, 2, true);
		Herd herd = Stage.herd(end, at, 8);
		helper.runAfterDelay(20, () -> {
			end.getDataStorage().scheduleSave().join();
			CompoundTag file;
			try (var paths = java.nio.file.Files.walk(end.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT))) {
				var path = paths.filter(p -> p.endsWith("phantom-drifters-justfatlard/herds.dat")).findFirst().orElseThrow(() -> helper.assertionException("nothing was written"));
				file = NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap());
			} catch (java.io.IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
			Herds read = Herds.TYPE.codec().parse(end.registryAccess().createSerializationContext(NbtOps.INSTANCE), file.get("data")).getOrThrow();
			Set<UUID> was = Stage.members(herd);
			Herd again = read.all().stream().filter(h -> h.at().distanceTo(herd.at()) < 8).findFirst().orElseThrow(() -> helper.assertionException("the herd is not in the file"));
			herd.takeIn();
			again.tick(end);
			helper.assertTrue(again.isOut() && Stage.members(again).equals(was), "the file gives back another herd: " + again.young() + " young of 8");
			Stage.clear(end, again);
			Stage.clear(end, herd);
			Stage.hold(end, at, 2, false);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void goesAndComesWithPeaceful(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(9000, 180, -6000);
		Stage.hold(end, at, 2, true);
		Herd herd = Stage.herd(end, at, 4);
		helper.runAfterDelay(20, () -> {
			Set<UUID> was = Stage.members(herd);
			Difficulty difficulty = end.getDifficulty();
			end.getServer().setDifficulty(Difficulty.PEACEFUL, true);
			herd.tick(end);
			int left = Stage.inWorld(end, herd).size();
			end.getServer().setDifficulty(difficulty, true);
			herd.tick(end);
			helper.assertTrue(left == 0, left + " stay out in Peaceful");
			helper.assertTrue(was.size() == 5 && Stage.members(herd).equals(was), "Peaceful changed the herd");
			Stage.clear(end, herd);
			Stage.hold(end, at, 2, false);
			helper.succeed();
		});
	}

	/** Its own books, so that other tests' herds do not count: a herd at most every so far, and so many in all. */
	@GameTest(maxTicks = 1000)
	public void onlySoMany(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(0, 180, 20000);
		Stage.hold(end, at, 9, true);
		ServerPlayer player = Stage.player(helper, "watcher", at);
		// Facing this way from far out of sight of it, which is to keep nothing away.
		ServerPlayer distant = Stage.player(helper, "distant", at.add(0, 0, -5000));
		helper.startSequence().thenWaitUntil(() -> {
			for (int i = 0; i < 4; i++) {
				Vec3 out = at.add(i < 2 ? 112 * (i * 2 - 1) : 0, 0, i < 2 ? 0 : 112 * (i * 2 - 5));
				helper.assertTrue(end.isPositionEntityTicking(net.minecraft.core.BlockPos.containing(out)), "nothing ticks yet at " + out);
			}
		}).thenExecute(() -> {
			GameRules rules = end.getGameRules();
			boolean spawning = rules.get(GameRules.SPAWN_MOBS);
			rules.set(GameRules.SPAWN_MOBS, true, end.getServer());
			try {
				Herds herds = new Herds();
				wait(end, herds, player, 5900);
				helper.assertTrue(herds.all().isEmpty(), "a herd came before its time");
				wait(end, herds, player, 40000);
				helper.assertTrue(herds.all().size() == 1, herds.all().size() + " herds came to one place");
				Vec3 first = herds.all().getFirst().at();
				helper.assertTrue(Herds.isOuter(first) && Math.abs(first.subtract(at).horizontalDistance() - 88) <= 25, "it came at " + first);
				wait(end, herds, player, 200000);
				helper.assertTrue(herds.all().size() == 1, "they pile up: " + herds.all().size() + " herds round one player");

				for (int i = 1; i < Herds.MOST; i++) herds.arrive(end, at.add(i * 3000, 0, 0));
				helper.assertTrue(herds.all().size() == Herds.MOST, "there are " + herds.all().size() + " herds");
				Herd furthest = herds.all().getLast();
				int young = furthest.young();
				Herd came = herds.arrive(end, at.add(0, 0, -3000)).orElseThrow();
				helper.assertTrue(herds.all().size() == Herds.MOST, "there is no end to them: " + herds.all().size());
				helper.assertTrue(came == furthest && came.young() == young && came.at().distanceTo(at.add(0, 0, -3000)) < 1, "the furthest herd did not come, whole");

				Stage.put(end, player, new Vec3(300, 180, 0));
				Herds none = new Herds();
				wait(end, none, player, 40000);
				helper.assertTrue(none.all().isEmpty(), "a herd came to the dragon's island");
			} finally {
				rules.set(GameRules.SPAWN_MOBS, spawning, end.getServer());
			}
			ServerSmoke.leave(player);
			ServerSmoke.leave(distant);
			Stage.hold(end, at, 9, false);
		}).thenSucceed();
	}

	private static void wait(ServerLevel end, Herds herds, ServerPlayer player, int ticks) {
		for (int i = 0; i < ticks; i++) herds.arrivals(end, List.of(player));
	}

	/** From its very border, wherever she makes for is out in the outer End and clear of the next herd. */
	@GameTest(maxTicks = 200)
	public void keepsToTheOuterEnd(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(0, 180, -1130);
		Stage.hold(end, at, 2, true);
		Herd herd = Stage.herd(end, at, 0);
		Herd other = Stage.herd(end, at.add(230, 0, -60), 0);
		helper.runAfterDelay(20, () -> {
			for (int i = 0; i < 2000; i++) {
				herd.mother().setYRot(i % 360);
				Vec3 to = herd.somewhere(end, herd.mother());
				helper.assertTrue(Herds.isOuter(to), "she makes for " + to);
				helper.assertTrue(to.subtract(other.at()).horizontalDistance() >= Herds.ELBOW_ROOM, "she makes for the next herd");
			}
			Herds herds = new Herds();
			helper.assertTrue(Pasture.at(end, herds, new net.minecraft.core.BlockPos(60, 60, 0), net.minecraft.core.Direction.EAST) == null, "she may eat the dragon's island");
			Stage.clear(end, herd);
			Stage.clear(end, other);
			Stage.hold(end, at, 2, false);
			helper.succeed();
		});
	}

	/** Shut in under a bell of rock, open only below, which is every overhang at once. */
	@GameTest(maxTicks = 400)
	public void findsHerWayOut(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(16000, 180, -4000);
		Stage.hold(end, at, 6, true);
		BlockPos middle = BlockPos.containing(at);
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-8, -8, -8), middle.offset(8, 5, 8))) {
			BlockPos off = pos.subtract(middle);
			if (Math.abs(off.getX()) == 8 || Math.abs(off.getZ()) == 8 || off.getY() == 5) end.setBlock(pos, Blocks.END_STONE.defaultBlockState(), 2 | 16);
		}
		Herd herd = Stage.herd(end, at, 0);
		herd.tick(end);
		int ticks = 0;
		for (; ticks < 4000 && herd.isOut() && herd.at().distanceTo(at) < 40; ticks++) {
			herd.mother().tick();
			herd.tick(end);
		}
		helper.assertTrue(herd.at().distanceTo(at) >= 40, "she is still caught there after " + ticks + " ticks, at " + herd.at().subtract(at));
		Stage.clear(end, herd);
		Stage.hold(end, at, 6, false);
		helper.succeed();
	}

	@GameTest(maxTicks = 400)
	public void getsOutOfTheRock(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(16000, 180, -7000);
		Stage.hold(end, at, 6, true);
		BlockPos middle = BlockPos.containing(at);
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-9, -9, -9), middle.offset(9, 9, 9))) end.setBlock(pos, Blocks.END_STONE.defaultBlockState(), 2 | 16);
		Herd herd = Stage.herd(end, at, 0);
		herd.tick(end);
		Drifter her = herd.mother();
		int ticks = 0;
		for (; ticks < 2000 && herd.isOut() && !end.noCollision(her); ticks++) {
			her.tick();
			herd.tick(end);
		}
		for (int i = 0; i < 5; i++) her.tick();
		helper.assertTrue(!her.noPhysics, "she goes on passing through rock once she is out of it");
		helper.assertTrue(!herd.isOver() && end.noCollision(her), "buried, she has " + her.getHealth() + " health left after " + ticks + " ticks and is at " + her.position().subtract(at));
		Stage.clear(end, herd);
		Stage.hold(end, at, 6, false);
		helper.succeed();
	}

	/**
	 * Hours beside land with nobody near, at several shores: nothing about the world itself may hurt them. All in one tick,
	 * and land is let go between ticks only, so it has an environment to itself: no other test's land is held beside it.
	 */
	@GameTest(maxTicks = 1000, environment = "phantom-drifters-gametest:by_itself")
	public void comeToNoHarmAlone(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		for (int shore = 0; shore < (ServerSmoke.full() ? 8 : 1); shore++) {
			Vec3 at = Vec3.atCenterOf(Stage.shore(end, 16000, 4000 + shore * 1000)).add(-20, 8, 0);
			Stage.hold(end, at, 6, true);
			Herd herd = Stage.herd(end, Stage.open(end, at), Herd.MOST_YOUNG);
			herd.tick(end);
			int lived = 0;
			Drifter her = herd.mother();
			for (; lived < 8000 && herd.isOut(); lived++) {
				for (Drifter one : Stream.concat(Stream.of(herd.mother()), herd.youngOut().stream()).toList()) {
					one.tick();
					helper.assertTrue(one.getLastDamageSource() == null, (one.isMother() ? "the mother" : "a young one") + " by shore " + shore + " was hurt after " + lived + " ticks by "
						+ one.getLastDamageSource() + " at " + one.position() + ", in a wall " + one.isInWall() + ", in " + one.getInBlockState());
				}
				herd.tick(end);
			}
			PhantomDrifters.LOGGER.info("a herd by shore {} was well for {} ticks, and is now at {}", shore, lived, herd.at());
			helper.assertTrue(!herd.isOver(), "a mother nobody touched is gone after " + lived + " ticks: " + her.getRemovalReason() + ", health " + her.getHealth() + ", at " + her.position());
			helper.assertTrue(herd.young() == Herd.MOST_YOUNG, "a herd nobody touched has " + herd.young() + " young of 8");
			Stage.clear(end, herd);
			Stage.hold(end, at, 6, false);
		}
		helper.succeed();
	}
}

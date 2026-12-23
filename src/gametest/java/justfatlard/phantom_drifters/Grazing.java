package justfatlard.phantom_drifters;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import justfatlard.pandorical.gametest.ServerSmoke;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.phys.Vec3;

/** What the mother eats, what she leaves, and what comes of it. */
public class Grazing {

	private static final Direction[] WAYS = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};

	@GameTest
	public void loads(GameTestHelper helper) {
		ServerSmoke.run(helper, PhantomDrifters.MOD_ID);
	}

	/** Left to herself by an island, flying there on her own, she eats at its edge until there is another young one. */
	@GameTest(maxTicks = 40000)
	public void grazingMakesAYoungOne(GameTestHelper helper) {
		if (!ServerSmoke.full()) {
			helper.succeed();
			return;
		}
		ServerLevel end = Stage.end(helper);
		BlockPos shore = Stage.shore(end, 6000, 0);
		Vec3 at = Vec3.atCenterOf(shore).add(-20, 8, 0);
		// Four mouthfuls in she wants an edge 96 blocks from the last.
		Stage.hold(end, at, 11, true);
		Vec3 open = Stage.open(end, at);
		Herd herd = Stage.herd(end, open, 1);
		helper.onEachTick(() -> {
			// She may drift out past what ticks here, and would wait there for good.
			if (helper.getTick() > 20 && !end.isPositionEntityTicking(BlockPos.containing(herd.at()))) herd.moveTo(open);
		});
		helper.succeedWhen(() -> {
			helper.assertTrue(herd.isOut(), "the herd is not in the world");
			helper.assertTrue(herd.young() == 2, "the mother has " + herd.young() + " young and " + herd.mouthfuls() + " mouthfuls towards another, and hungers in " + herd.untilHungry() + " at " + herd.at());
			helper.assertTrue(Stage.inWorld(end, herd).size() == 3, "the young one is on the herd's books but not in the world");
			PhantomDrifters.LOGGER.info("a young one after {} ticks", helper.getTick());
			Stage.clear(end, herd);
			Stage.hold(end, at, 11, false);
		});
	}

	@GameTest(maxTicks = 200)
	public void eightAreEnough(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Vec3 at = new Vec3(0, 200, 9000);
		Stage.hold(end, at, 2, true);
		Herd herd = Stage.herd(end, at, 7);
		helper.runAfterDelay(20, () -> {
			for (int i = 0; i < Herd.MOUTHFULS_PER_YOUNG; i++) {
				helper.assertTrue(herd.young() == 7, "a young one came after only " + i + " mouthfuls");
				helper.assertTrue(i == 0 || herd.untilHungry() == Herd.BETWEEN_MOUTHFULS, "she eats every " + herd.untilHungry() + " ticks while she has room for more");
				herd.fed(end);
			}
			helper.assertTrue(herd.young() == Herd.MOST_YOUNG, "her mouthfuls made no young one: she has " + herd.young());
			for (int i = 0; i < Herd.MOUTHFULS_PER_YOUNG * 3; i++) herd.fed(end);
			helper.assertTrue(herd.young() == Herd.MOST_YOUNG, "she went on to " + herd.young() + " young");
			helper.assertTrue(herd.untilHungry() == Herd.BETWEEN_MOUTHFULS * Herd.FULL_FACTOR, "with all her young she still eats every " + herd.untilHungry() + " ticks");
			Stage.clear(end, herd);
			Stage.hold(end, at, 2, false);
			helper.succeed();
		});
	}

	/** An edge she may eat at, in country of its own, for one tick's testing. */
	private record Edge(GameTestHelper helper, ServerLevel end, Herds herds, BlockPos middle, Direction out) {

		static void test(GameTestHelper helper, int z, Consumer<Edge> body) {
			ServerLevel end = Stage.end(helper);
			Herds herds = new Herds();
			BlockPos shore = Stage.shore(end, 3000, z);
			Stage.hold(end, Vec3.atCenterOf(shore), 5, true);
			BlockPos middle = Stage.pasture(end, herds, shore).middle();
			Direction out = null;
			for (Direction way : WAYS) if (Stage.mayEat(end, herds, middle, way)) out = way;
			helper.assertTrue(out != null, "the edge she was let eat at is not to be eaten from any side");
			body.accept(new Edge(helper, end, herds, middle, out));
			Stage.hold(end, Vec3.atCenterOf(shore), 5, false);
			helper.succeed();
		}

		boolean fit() {
			return Stage.mayEat(end, herds, middle, out);
		}

		/** Unfit with a block changed, and fit again with it put back. */
		void refusedWith(BlockPos at, BlockState state, String where) {
			BlockState was = end.getBlockState(at);
			end.setBlock(at, state, 2 | 16);
			helper.assertTrue(end.getBlockState(at) == state, "could not set " + state);
			helper.assertTrue(!fit(), "she may eat " + where);
			end.setBlock(at, was, 2 | 16);
			helper.assertTrue(fit(), "she is still put off once it is as it was: " + where);
		}
	}

	@GameTest(maxTicks = 100)
	public void leavesPlacedEndStone(GameTestHelper helper) {
		Edge.test(helper, 3000, edge -> {
			BlockPos beside = edge.middle.relative(edge.out);
			edge.refusedWith(beside.above(3), Blocks.END_STONE.defaultBlockState(), "beside End stone somebody placed");
			edge.refusedWith(beside.relative(edge.out, 7), Blocks.END_STONE.defaultBlockState(), "by a walkway of End stone 8 blocks off");
		});
	}

	@GameTest(maxTicks = 100)
	public void keepsAwayFromAnythingBuilt(GameTestHelper helper) {
		Edge.test(helper, 9000, edge -> {
			edge.refusedWith(edge.middle.relative(edge.out).above(12), Blocks.TORCH.defaultBlockState(), "12 blocks from a torch");
			edge.refusedWith(edge.middle.relative(edge.out, 11), Blocks.END_STONE_BRICKS.defaultBlockState(), "11 blocks from End stone bricks");
		});
	}

	@GameTest(maxTicks = 100)
	public void leavesWhereSomebodyDug(GameTestHelper helper) {
		Edge.test(helper, 12000, edge -> edge.refusedWith(solid(edge.end, edge.middle), Blocks.AIR.defaultBlockState(), "where somebody has dug"));
	}

	@GameTest(maxTicks = 100)
	public void keepsOutOfStructures(GameTestHelper helper) {
		Edge.test(helper, 15000, edge -> {
			var chunk = edge.end.getChunkAt(edge.middle);
			var city = edge.end.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.END_CITY).value();
			chunk.addReferenceForStructure(city, chunk.getPos().pack());
			helper.assertTrue(!edge.fit(), "she may eat in an End city's chunk");
		});
	}

	/** Ore set in the edge, and more hung below it in End stone the generator never put there: a vein. */
	@GameTest(maxTicks = 100)
	public void eatsTheIslandAndLeavesItsOre(GameTestHelper helper) {
		Edge.test(helper, 18000, edge -> {
			ServerLevel end = edge.end;
			BlockPos middle = edge.middle;
			BlockPos beside = middle.relative(edge.out);
			end.setBlock(beside.above(3), Blocks.END_STONE.defaultBlockState(), 2);
			end.setBlock(beside.above(4), Blocks.DEEPSLATE_GOLD_ORE.defaultBlockState(), 2);
			BlockPos ore = middle.relative(edge.out.getOpposite());
			end.setBlock(ore, Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState(), 2);
			helper.assertTrue(edge.fit(), "a vein's own End stone puts her off");

			Map<BlockPos, BlockState> land = new HashMap<>();
			for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-8, -8, -8), middle.offset(8, 8, 8))) land.put(pos.immutable(), end.getBlockState(pos));
			Pasture meal = Pasture.at(end, edge.herds, middle, edge.out);
			Stage.survey(end, edge.herds, meal);
			helper.assertTrue(meal.eat(end, edge.herds, new Drifter(end, Herd.fresh(Vec3.atCenterOf(middle), 0), true)), "she did not eat what she may");
			int taken = 0;
			for (var was : land.entrySet()) {
				if (end.getBlockState(was.getKey()) == was.getValue()) continue;
				taken++;
				helper.assertTrue(was.getValue().is(Blocks.END_STONE), "she ate " + was.getValue());
				helper.assertTrue(end.getChunkSource().getGenerator().getBaseColumn(was.getKey().getX(), was.getKey().getZ(), end,
					end.getChunkSource().randomState()).isSolid(was.getKey().getY()), "she ate End stone that is no part of the island at " + was.getKey());
				helper.assertTrue(was.getKey().distSqr(middle) <= 4, "she ate at " + was.getKey() + ", out of reach of " + middle);
			}
			helper.assertTrue(taken >= 3 && end.getBlockState(middle).isAir(), "a mouthful took " + taken + " blocks");
			helper.assertTrue(end.getBlockState(ore).is(Blocks.DEEPSLATE_DIAMOND_ORE), "the ore is gone");
			PhantomDrifters.LOGGER.info("a mouthful of {} blocks", taken);

			boolean again = false;
			for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-3, -3, -3), middle.offset(3, 3, 3))) {
				if (end.getBlockState(pos).is(Blocks.END_STONE)) for (Direction way : WAYS) again |= Stage.mayEat(end, edge.herds, pos.immutable(), way);
			}
			helper.assertTrue(again, "she takes her own mouthful for somebody's digging, and it puts her off the whole edge");
		});
	}

	private static BlockPos solid(ServerLevel end, BlockPos middle) {
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-2, -2, -2), middle.offset(2, 2, 2))) {
			if (pos.distSqr(middle) > 3 && end.getBlockState(pos).is(Blocks.END_STONE)) return pos.immutable();
		}
		throw new AssertionError("no land round " + middle);
	}

	/** The land has only so many mouthfuls in it, and that is written down. */
	@GameTest(maxTicks = 100)
	public void neverEatenThrough(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		Herds herds = new Herds();
		BlockPos shore = Stage.shore(end, 3000, -3000);
		Stage.hold(end, Vec3.atCenterOf(shore), 5, true);
		BlockPos middle = Stage.pasture(end, herds, shore).middle();
		for (int i = 0; i < Herds.MOUTHFULS_A_PATCH; i++) {
			helper.assertTrue(herds.mayEat(middle), "only " + i + " mouthfuls to be had there");
			herds.ate(new BlockPos(middle.getX() & ~63 | i * 5, 60, middle.getZ() & ~63));
		}
		helper.assertTrue(!herds.mayEat(middle), "there is no end to what she may eat there");
		helper.assertTrue(herds.mayEat(middle.offset(64, 0, 0)), "eating one stretch out used up the next");
		var ops = end.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
		Herds after = Herds.TYPE.codec().parse(ops, Herds.TYPE.codec().encodeStart(ops, herds).getOrThrow()).getOrThrow();
		helper.assertTrue(!after.mayEat(middle), "what was eaten is forgotten over a reload");
		Stage.hold(end, Vec3.atCenterOf(shore), 5, false);
		helper.succeed();
	}

	/** She is flown on the spot, set down wherever she means to eat: with the rule off, she never means to. */
	@GameTest(maxTicks = 200)
	public void griefingOffIsRespected(GameTestHelper helper) {
		ServerLevel end = Stage.end(helper);
		BlockPos shore = Stage.shore(end, 3000, 6000);
		Vec3 at = Vec3.atCenterOf(shore).add(-16, 6, 0);
		Stage.hold(end, at, 5, true);
		Herd herd = Stage.herd(end, Stage.open(end, at), 0);
		helper.runAfterDelay(20, () -> {
			GameRules rules = end.getGameRules();
			boolean was = rules.get(GameRules.MOB_GRIEFING);
			AtomicInteger meals = new AtomicInteger();
			rules.set(GameRules.MOB_GRIEFING, false, end.getServer());
			graze(end, herd, meals);
			int off = meals.getAndSet(0);
			rules.set(GameRules.MOB_GRIEFING, true, end.getServer());
			graze(end, herd, meals);
			rules.set(GameRules.MOB_GRIEFING, was, end.getServer());
			helper.assertTrue(off == 0, "she ate " + off + " mouthfuls with mob griefing off");
			helper.assertTrue(meals.get() > 0, "she ate nothing with mob griefing on either, so this tests nothing");
			Stage.clear(end, herd);
			Stage.hold(end, at, 5, false);
			helper.succeed();
		});
	}

	private static void graze(ServerLevel end, Herd herd, AtomicInteger meals) {
		Drifter her = herd.mother();
		Vec3 start = her.position();
		for (int i = 0; i < 8000; i++) {
			int hunger = herd.untilHungry();
			herd.fly(end, her);
			if (herd.untilHungry() > hunger) meals.incrementAndGet();
			her.setPos(herd.pasture() != null ? herd.pasture().stand() : start);
			her.setDeltaMovement(Vec3.ZERO);
		}
		her.setPos(start);
	}
}

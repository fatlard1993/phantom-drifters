package justfatlard.phantom_drifters;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import justfatlard.pandorical.gametest.ServerSmoke;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** What the tests share: the real End, land in it, and a herd out there. Each keeps to country of its own. */
final class Stage {

	private Stage() {}

	static ServerLevel end(GameTestHelper helper) {
		ServerLevel end = helper.getLevel().getServer().getLevel(Level.END);
		helper.assertTrue(end != null, "the test server has no End");
		return end;
	}

	/** Loads and keeps ticking everything within {@code chunks} of a place. */
	static void hold(ServerLevel end, Vec3 at, int chunks, boolean held) {
		int cx = (int) Math.floor(at.x) >> 4;
		int cz = (int) Math.floor(at.z) >> 4;
		for (int x = -chunks; x <= chunks; x++) {
			for (int z = -chunks; z <= chunks; z++) end.setChunkForced(cx + x, cz + z, held);
		}
	}

	/** An island's edge at or after {@code x} blocks out, as the generator has it, with void to the west of it. */
	static BlockPos shore(ServerLevel end, int x, int z) {
		boolean voidBefore = false;
		for (int i = 0; i < 4000; i += 4) {
			NoiseColumn column = end.getChunkSource().getGenerator().getBaseColumn(x + i, z, end, end.getChunkSource().randomState());
			int top = column.topBlockY();
			boolean land = top > 40;
			if (land && voidBefore) return new BlockPos(x + i, top, z);
			voidBefore = column.topIndexY() < 0;
		}
		throw new AssertionError("no island anywhere past " + x + ", " + z);
	}

	/** A mouthful she may have, near a shore whose chunks are held. */
	static Pasture pasture(ServerLevel end, Herds herds, BlockPos shore) {
		int found = 0;
		for (int i = 0; i < 20000; i++) {
			Pasture pasture = Pasture.look(end, herds, Vec3.atCenterOf(shore), 40, null);
			if (pasture == null) continue;
			found++;
			if (survey(end, herds, pasture) == Pasture.State.GOOD) return pasture;
		}
		throw new AssertionError("of " + found + " stretches of edge by " + shore + " none is fit to eat");
	}

	static Pasture.State survey(ServerLevel end, Herds herds, Pasture pasture) {
		Pasture.State state = Pasture.State.LOOKING;
		while (state == Pasture.State.LOOKING) state = pasture.survey(end, herds);
		return state;
	}

	/** Whether she may eat at a block as things stand now. */
	static boolean mayEat(ServerLevel end, Herds herds, BlockPos middle, Direction out) {
		Pasture pasture = Pasture.at(end, herds, middle, out);
		return pasture != null && survey(end, herds, pasture) == Pasture.State.GOOD;
	}

	/** Clear air at or above a place: the generator's columns, which {@link #shore} goes by, know nothing of the islets hung there after. */
	static Vec3 open(ServerLevel end, Vec3 at) {
		return Herds.clearAbove(end, at);
	}

	static Herd herd(ServerLevel end, Vec3 at, int young) {
		Herd herd = Herds.of(end).add(Herd.fresh(at, young));
		return herd;
	}

	/** The phantoms of a herd that are in the world, by looking there and not at the herd. */
	static List<Drifter> inWorld(ServerLevel end, Herd herd) {
		return end.getEntitiesOfClass(Drifter.class, AABB.ofSize(herd.at(), 400, 400, 400), d -> d.herd() == herd);
	}

	static Set<UUID> ids(List<Drifter> drifters) {
		return drifters.stream().map(Entity::getUUID).collect(Collectors.toSet());
	}

	static Set<UUID> members(Herd herd) {
		return Stream.concat(Stream.of(herd.mother()), herd.youngOut().stream()).map(Entity::getUUID).collect(Collectors.toSet());
	}

	/** Somebody in the End, held in mid air. */
	static ServerPlayer player(GameTestHelper helper, String name, Vec3 at) {
		ServerPlayer player = ServerSmoke.player(helper, name, GameType.SURVIVAL);
		put(end(helper), player, at);
		return player;
	}

	static void put(ServerLevel end, ServerPlayer player, Vec3 at) {
		player.setNoGravity(true);
		player.teleportTo(end, at.x, at.y, at.z, Set.of(), 0, 0, true);
		player.setDeltaMovement(Vec3.ZERO);
		// Nothing can hurt a player whose client has not said it is there and ready, and this one has none to say so.
		player.hasChangedDimension();
		while (!player.connection.hasClientLoaded()) player.connection.tickClientLoadTimeout();
	}

	/** Struck off the world's list with its phantoms, for the next test. */
	static void clear(ServerLevel end, Herd herd) {
		Herds.of(end).remove(herd);
	}
}

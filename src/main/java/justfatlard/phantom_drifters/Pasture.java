package justfatlard.phantom_drifters;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One mouthful of an island's edge, and whether she may have it.
 *
 * <p>End stone is what the islands are made of and what people build with, so what a block is says
 * nothing about who put it there. The world's generator does: asked for a column again, it says what
 * land was there before anybody came. A mouthful is had only where the land about it is as it was
 * made, but for herds' own bites: no End stone where the generator put none, none missing where it
 * put some, and nothing at all nearby that is not the End's own. Anything else is taken for
 * somebody's, and left.
 */
final class Pasture {

	enum State { LOOKING, GOOD, BAD }

	/** A mouthful's reach from its middle, which is always a block that faced open air when the land was made: she never eats deeper than this. */
	static final double MOUTH = 1.8;
	/** The fewest blocks worth stopping for. */
	private static final int LEAST = 3;
	/** How far round a mouthful the land is held against the generator's, every column of it and then every other. */
	private static final int CLOSE = 3;
	private static final int ROUND = 9;
	private static final int TALL = 6;
	/** How near anything built, or a structure's own chunks, puts her off. */
	private static final int SHY = 16;
	/** How far out from the edge she hangs to eat. */
	private static final double REACH = 6;
	/** How far out she comes down, or up, to the height of it before she comes in: nothing but void is over or under her there. */
	private static final int RUN_UP = 14;
	private static final int COLUMNS_A_TICK = 2;

	/** Columns to look at, nearest first, as offsets. */
	private static final List<BlockPos> COLUMNS = columns();

	private final BlockPos middle;
	private final Direction outwards;
	private final Vec3 stand;
	/** What of the land close by the generator made. */
	private final LongSet made = new LongOpenHashSet();
	private int looked;
	private int age;
	private boolean comingIn;
	private State state = State.LOOKING;

	private Pasture(BlockPos middle, Direction outwards) {
		this.middle = middle;
		this.outwards = outwards;
		this.stand = Vec3.atCenterOf(middle).add(Vec3.atLowerCornerOf(outwards.getUnitVec3i()).scale(REACH)).add(0, -0.8, 0);
	}

	private static List<BlockPos> columns() {
		List<BlockPos> columns = new ArrayList<>();
		for (int x = -ROUND; x <= ROUND; x++) {
			for (int z = -ROUND; z <= ROUND; z++) {
				boolean close = Math.abs(x) <= CLOSE && Math.abs(z) <= CLOSE;
				// A chequerboard misses no wall or path, whichever way it runs.
				if (close || (x + z & 1) == 0) columns.add(new BlockPos(x, 0, z));
			}
		}
		columns.sort(Comparator.comparingInt(c -> Math.max(Math.abs(c.getX()), Math.abs(c.getZ()))));
		return List.copyOf(columns);
	}

	/** The top of whatever stands at a column, or below the world where that is void or not loaded. */
	static int top(ServerLevel level, double x, double z) {
		int bx = (int) Math.floor(x);
		int bz = (int) Math.floor(z);
		LevelChunk chunk = level.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
		return chunk == null ? level.getMinY() - 1 : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, bx & 15, bz & 15);
	}

	private static boolean isLand(ServerLevel level, BlockPos pos) {
		return top(level, pos.getX(), pos.getZ()) > level.getMinY();
	}

	/**
	 * Casts about once for an edge within {@code reach}: from a chance spot on an island, out one way
	 * until the land stops. Null for most casts, so it is called every tick until it is not.
	 */
	static @Nullable Pasture look(ServerLevel level, Herds herds, Vec3 from, int reach, @Nullable Vec3 awayFrom) {
		RandomSource random = level.getRandom();
		BlockPos pos = BlockPos.containing(from.x + random.nextInt(reach * 2 + 1) - reach, 0, from.z + random.nextInt(reach * 2 + 1) - reach);
		if (!isLand(level, pos)) return null;
		Direction out = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		int walked = 0;
		while (isLand(level, pos.relative(out))) {
			pos = pos.relative(out);
			if (++walked > 48) return null;
		}
		Direction side = out.getClockWise();
		for (int i = 1; i <= RUN_UP + 3; i++) {
			for (int j = -3; j <= 3; j += 3) {
				BlockPos ahead = pos.relative(out, i).relative(side, j);
				if (i <= 3 && j != 0) continue;
				if (!level.hasChunkAt(ahead) || isLand(level, ahead)) return null;
			}
		}
		if (awayFrom != null && Vec3.atCenterOf(pos).subtract(awayFrom).horizontalDistance() < 96) return null;
		List<BlockPos> face = new ArrayList<>();
		for (int y = top(level, pos.getX(), pos.getZ()); y > level.getMinY(); y--) {
			BlockPos at = pos.atY(y);
			if (level.getBlockState(at).is(Blocks.END_STONE)) face.add(at);
		}
		return face.isEmpty() ? null : at(level, herds, face.get(random.nextInt(face.size())), out);
	}

	/** The mouthful round one block, if she could get at it. */
	static @Nullable Pasture at(ServerLevel level, Herds herds, BlockPos middle, Direction outwards) {
		if (!Herds.isOuter(Vec3.atCenterOf(middle)) || !herds.mayEat(middle)) return null;
		Pasture pasture = new Pasture(middle.immutable(), outwards);
		return level.noCollision(AABB.ofSize(pasture.stand, 4.5, 4, 4.5)) ? pasture : null;
	}

	BlockPos middle() {
		return middle;
	}

	Vec3 stand() {
		return stand;
	}

	/** Where to make for next: out in the open beside the edge, and from there straight in. */
	Vec3 next(Vec3 her) {
		Vec3 gate = Vec3.atCenterOf(middle).add(Vec3.atLowerCornerOf(outwards.getUnitVec3i()).scale(RUN_UP)).add(0, -0.8, 0);
		if (gate.distanceTo(her) < 3) comingIn = true;
		return comingIn ? stand : gate;
	}

	int age() {
		return age;
	}

	/** Looks at a little more of the land, a few columns a tick: the generator is slow to ask. */
	State survey(ServerLevel level, Herds herds) {
		age++;
		if (state != State.LOOKING) return state;
		if (looked == 0 && somebodysNear(level)) return state = State.BAD;
		for (int i = 0; i < COLUMNS_A_TICK && looked < COLUMNS.size(); i++, looked++) {
			if (!isAsMade(level, herds, COLUMNS.get(looked))) return state = State.BAD;
		}
		if (looked < COLUMNS.size()) return state;
		boolean edge = made.contains(middle.asLong()) && !made.contains(middle.relative(outwards).asLong());
		return state = edge && mouthful(level).size() >= LEAST ? State.GOOD : State.BAD;
	}

	private boolean isAsMade(ServerLevel level, Herds herds, BlockPos off) {
		int x = middle.getX() + off.getX();
		int z = middle.getZ() + off.getZ();
		if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return false;
		NoiseColumn column = level.getChunkSource().getGenerator().getBaseColumn(x, z, level, level.getChunkSource().randomState());
		boolean close = Math.abs(off.getX()) <= CLOSE && Math.abs(off.getZ()) <= CLOSE;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int y = middle.getY() - TALL; y <= middle.getY() + TALL; y++) {
			pos.set(x, y, z);
			boolean stone = column.isSolid(y);
			BlockState there = level.getBlockState(pos);
			if (close && stone) made.add(pos.asLong());
			if (stone && there.isAir() && !herds.isBitten(pos)) return false;
			if (!stone && there.is(Blocks.END_STONE) && !byOre(level, pos)) return false;
		}
		return true;
	}

	/** Void Veins hangs its ore in End stone the generator knows nothing of, never far from some ore. */
	private static boolean byOre(ServerLevel level, BlockPos pos) {
		for (BlockPos near : BlockPos.betweenClosed(pos.offset(-3, -3, -3), pos.offset(3, 3, 3))) {
			// Not hasChunkAt: it says yes of land still being made, and reading that stops the server until it is.
			LevelChunk chunk = level.getChunkSource().getChunkNow(near.getX() >> 4, near.getZ() >> 4);
			if (chunk != null && chunk.getBlockState(near).is(ConventionalBlockTags.ORES)) return true;
		}
		return false;
	}

	/** Anything the End did not make within {@link #SHY}, or any structure in the chunks round about. */
	private boolean somebodysNear(ServerLevel level) {
		int least = SectionPos.blockToSectionCoord(Math.max(level.getMinY(), middle.getY() - SHY));
		int most = SectionPos.blockToSectionCoord(Math.min(level.getMaxY(), middle.getY() + SHY));
		for (int cx = middle.getX() - SHY >> 4; cx <= middle.getX() + SHY >> 4; cx++) {
			for (int cz = middle.getZ() - SHY >> 4; cz <= middle.getZ() + SHY >> 4; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null || chunk.getAllReferences().values().stream().anyMatch(starts -> !starts.isEmpty())) return true;
				for (int cy = least; cy <= most; cy++) {
					LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(cy));
					if (!section.hasOnlyAir() && section.maybeHas(Pasture::isForeign) && foreignIn(section, cx << 4, cy << 4, cz << 4)) return true;
				}
			}
		}
		return false;
	}

	private boolean foreignIn(LevelChunkSection section, int x, int y, int z) {
		for (int i = 0; i < 4096; i++) {
			int dx = i & 15, dy = i >> 8, dz = i >> 4 & 15;
			if (isForeign(section.getBlockState(dx, dy, dz))
				&& middle.distChessboard(new BlockPos(x + dx, y + dy, z + dz)) <= SHY) return true;
		}
		return false;
	}

	private static boolean isForeign(BlockState state) {
		return !state.isAir() && !state.is(Blocks.END_STONE) && !state.is(Blocks.CHORUS_PLANT) && !state.is(Blocks.CHORUS_FLOWER)
			&& !state.is(ConventionalBlockTags.ORES);
	}

	/** The End stone of it, and only that: ore stays, and so does what chorus grows on. */
	private List<BlockPos> mouthful(ServerLevel level) {
		List<BlockPos> blocks = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-2, -2, -2), middle.offset(2, 2, 2))) {
			if (pos.distSqr(middle) <= MOUTH * MOUTH && made.contains(pos.asLong()) && level.getBlockState(pos).is(Blocks.END_STONE)
				&& !level.getBlockState(pos.above()).is(Blocks.CHORUS_PLANT) && !level.getBlockState(pos.above()).is(Blocks.CHORUS_FLOWER)) {
				blocks.add(pos.immutable());
			}
		}
		return blocks;
	}

	/** Takes it, unless somebody has built here since it was looked over. */
	boolean eat(ServerLevel level, Herds herds, Drifter her) {
		if (state != State.GOOD || !herds.mayEat(middle) || somebodysNear(level)) return false;
		List<BlockPos> blocks = mouthful(level);
		if (blocks.size() < LEAST) return false;
		for (BlockPos pos : blocks) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			level.levelEvent(LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK, pos, Block.getId(Blocks.END_STONE.defaultBlockState()));
		}
		herds.ate(middle);
		level.playSound(null, middle, SoundEvents.PHANTOM_BITE, SoundSource.HOSTILE, 3, 0.5F);
		level.gameEvent(her, GameEvent.EAT, middle);
		return true;
	}
}

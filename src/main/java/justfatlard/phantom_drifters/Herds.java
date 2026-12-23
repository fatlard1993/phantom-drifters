package justfatlard.phantom_drifters;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Every herd in the End, and every mouthful taken out of it. */
public final class Herds extends SavedData {

	/** How many herds a world has. Past it, one nobody is near turns up elsewhere instead of another being made. */
	static final int MOST = 6;
	/** No herd arrives with another this near the player it would arrive by. */
	static final double APART = 1024;
	/** How near a herd will go to another. */
	static final double ELBOW_ROOM = 192;
	/** The dragon's island and the void round it end at 1024. */
	private static final double OUTER = 1100;

	/** Further than anybody is shown a phantom from: the game sends them out to 128 blocks. */
	private static final double IN_SIGHT = 160;

	/** Ticks somebody spends in the outer End before the first herd, and between one and the next. */
	private static final int FIRST = 6000;
	private static final int NEXT = 36000;
	private static final int TRY_EVERY = 40;

	/** The land is shared out in squares this many blocks wide, each with so many mouthfuls in it for good. */
	private static final int PATCH_BITS = 6;
	static final int MOUTHFULS_A_PATCH = 8;

	private static final Codec<Herds> CODEC = RecordCodecBuilder.create(i -> i.group(
		Herd.CODEC.listOf().fieldOf("herds").forGetter(h -> h.herds.stream().filter(herd -> !herd.isOver()).toList()),
		Codec.INT.fieldOf("next_arrival").forGetter(h -> h.untilArrival),
		BlockPos.CODEC.listOf().fieldOf("eaten").forGetter(h -> h.eaten.values().stream().flatMap(List::stream).toList())
	).apply(i, Herds::new));

	static final SavedDataType<Herds> TYPE = new SavedDataType<>(PhantomDrifters.id("herds"), Herds::new, CODEC, DataFixTypes.LEVEL);

	private final List<Herd> herds;
	private int untilArrival;
	private final Long2ObjectMap<List<BlockPos>> eaten = new Long2ObjectOpenHashMap<>();

	Herds() {
		this(List.of(), FIRST, List.of());
	}

	private Herds(List<Herd> herds, int untilArrival, List<BlockPos> eaten) {
		this.herds = new ArrayList<>(herds);
		this.untilArrival = untilArrival;
		eaten.forEach(this::remember);
	}

	/** The End's. */
	public static Herds of(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(TYPE);
	}

	public static boolean isOuter(Vec3 at) {
		return at.horizontalDistanceSqr() > OUTER * OUTER;
	}

	public List<Herd> all() {
		return List.copyOf(herds);
	}

	void tick(ServerLevel level) {
		boolean out = false;
		for (Herd herd : List.copyOf(herds)) {
			herd.tick(level);
			out |= herd.isOut();
		}
		if (herds.removeIf(Herd::isOver) || out) setDirty();
		arrivals(level, level.players());
	}

	void arrivals(ServerLevel level, List<ServerPlayer> players) {
		if (level.getDifficulty() == Difficulty.PEACEFUL || !level.getGameRules().get(GameRules.SPAWN_MOBS)) return;
		List<ServerPlayer> about = players.stream().filter(p -> !p.isSpectator() && isOuter(p.position())).toList();
		if (about.isEmpty()) return;
		if (untilArrival > 0) {
			untilArrival--;
			setDirty();
			return;
		}
		untilArrival = TRY_EVERY;
		ServerPlayer player = about.get(level.getRandom().nextInt(about.size()));
		if (nearest(player.position(), null) < APART) return;
		Vec3 at = offstage(level, player);
		if (at != null) arrive(level, at);
	}

	/** Somewhere open, a way off, that nobody is looking at. */
	private static @Nullable Vec3 offstage(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		double angle = random.nextDouble() * Math.TAU;
		double far = 64 + random.nextDouble() * 48;
		Vec3 at = new Vec3(player.getX() + Math.cos(angle) * far, 56 + random.nextInt(24), player.getZ() + Math.sin(angle) * far);
		if (!isOuter(at) || !level.isPositionEntityTicking(BlockPos.containing(at))) return null;
		for (ServerPlayer other : level.players()) {
			Vec3 to = at.subtract(other.getEyePosition());
			if (to.length() > IN_SIGHT) continue;
			if (to.length() < 48 || to.normalize().dot(other.getLookAngle()) > 0.2) return null;
		}
		return isClear(level, at) ? at : null;
	}

	private static boolean isClear(ServerLevel level, Vec3 at) {
		return level.noCollision(AABB.ofSize(at, 16, 10, 16));
	}

	/** The first room for a herd at or above a place. */
	static Vec3 clearAbove(ServerLevel level, Vec3 at) {
		while (!isClear(level, at) && at.y < level.getMaxY()) at = at.add(0, 4, 0);
		return at;
	}

	/**
	 * A herd at a place: a new one while the world has fewer than {@link #MOST}, and after that the one
	 * furthest from anybody, come here with all its young. Empty when every herd has somebody near it.
	 */
	Optional<Herd> arrive(ServerLevel level, Vec3 at) {
		Herd herd;
		if (herds.size() < MOST) {
			herd = add(Herd.fresh(at, 2 + level.getRandom().nextInt(3)));
		} else {
			herd = herds.stream().filter(h -> !h.isOut() && fromAnybody(level, h) > APART)
				.max(Comparator.comparingDouble(h -> fromAnybody(level, h))).orElse(null);
			if (herd == null) return Optional.empty();
			herd.moveTo(at);
		}
		waitAgain(level);
		setDirty();
		return Optional.of(herd);
	}

	Herd add(Herd herd) {
		herds.add(herd);
		setDirty();
		return herd;
	}

	/** Struck off, phantoms and all. */
	void remove(Herd herd) {
		herd.takeIn();
		herds.remove(herd);
		setDirty();
	}

	private static double fromAnybody(ServerLevel level, Herd herd) {
		return level.players().stream().mapToDouble(p -> flat(p.position(), herd.at())).min().orElse(Double.MAX_VALUE);
	}

	/** A herd ended with its mother: the next is as long coming as any, or killing them would call them. */
	void lost(ServerLevel level) {
		waitAgain(level);
		setDirty();
	}

	private void waitAgain(ServerLevel level) {
		untilArrival = NEXT + level.getRandom().nextInt(NEXT);
	}

	int untilArrival() {
		return untilArrival;
	}

	/** How far the nearest herd but {@code except} is from a point, on the flat. */
	double nearest(Vec3 to, @Nullable Herd except) {
		return herds.stream().filter(h -> h != except && !h.isOver()).mapToDouble(h -> flat(h.at(), to)).min().orElse(Double.MAX_VALUE);
	}

	private static double flat(Vec3 a, Vec3 b) {
		return a.subtract(b).horizontalDistance();
	}

	private static long patch(int x, int z) {
		return ((long) (x >> PATCH_BITS) << 32) | ((z >> PATCH_BITS) & 0xFFFFFFFFL);
	}

	/** Whether the land at a block has another mouthful in it. */
	boolean mayEat(BlockPos pos) {
		return eaten.getOrDefault(patch(pos.getX(), pos.getZ()), List.of()).size() < MOUTHFULS_A_PATCH;
	}

	private void remember(BlockPos middle) {
		eaten.computeIfAbsent(patch(middle.getX(), middle.getZ()), k -> new ArrayList<>()).add(middle);
	}

	void ate(BlockPos middle) {
		remember(middle.immutable());
		setDirty();
	}

	/** Whether a hole in the land is one a herd made. */
	boolean isBitten(BlockPos pos) {
		for (int x = -1; x <= 1; x += 2) {
			for (int z = -1; z <= 1; z += 2) {
				for (BlockPos middle : eaten.getOrDefault(patch(pos.getX() + x * 2, pos.getZ() + z * 2), List.of())) {
					if (middle.distSqr(pos) <= Pasture.MOUTH * Pasture.MOUTH) return true;
				}
			}
		}
		return false;
	}
}

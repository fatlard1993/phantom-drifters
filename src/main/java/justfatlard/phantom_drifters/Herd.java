package justfatlard.phantom_drifters;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A mother and her young. This is the herd, and it is what is saved; the phantoms in the world are
 * bodies it puts out while she is somewhere the world ticks and takes back in when her chunk
 * unloads. So a herd is whole whichever chunks its phantoms were over, and none is ever in the
 * world twice.
 */
public final class Herd {

	static final int MOST_YOUNG = 8;
	/** Ticks between mouthfuls. With {@link #MOUTHFULS_PER_YOUNG} it is what holds the membranes a herd yields to an hour. */
	static final int BETWEEN_MOUTHFULS = 1200;
	/** How much longer she goes between them with as many young as she has. */
	static final int FULL_FACTOR = 5;
	static final int MOUTHFULS_PER_YOUNG = 8;
	/** Mouthfuls at one stretch of edge before she moves on. */
	static final int MOUTHFULS_A_STOP = 4;

	/** How long the herd stays angry after it was last hit. */
	static final int ANGER = 1200;
	/** How far from where they last struck somebody has to get for the herd to let them go. */
	static final double GIVE_UP = 72;

	private static final double PACE = 0.14;
	/** Past this a young one that has lost her is put back beside her. */
	private static final double LOST = 96;
	private static final int CLEARANCE = 7;
	/** Ticks pressed against land before she backs out of wherever she is, and how long she goes on doing it. */
	private static final int HELD = 30;
	private static final int BACKING_OUT = 120;

	/** One phantom of the herd: as last seen, and its body while it has one. */
	static final class Member {
		static final Codec<Member> CODEC = RecordCodecBuilder.create(i -> i.group(
			Vec3.CODEC.fieldOf("at").forGetter(m -> m.seen().at),
			CompoundTag.CODEC.fieldOf("phantom").forGetter(m -> m.seen().phantom)
		).apply(i, Member::new));

		private Vec3 at;
		/** Empty for one that has never had a body. */
		private CompoundTag phantom;
		private @Nullable Drifter body;

		Member(Vec3 at, CompoundTag phantom) {
			this.at = at;
			this.phantom = phantom;
		}

		private Member seen() {
			if (body != null) {
				at = body.position();
				TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, body.registryAccess());
				body.saveWithoutId(out);
				phantom = out.buildResult();
			}
			return this;
		}

		private void takeIn() {
			if (body == null) return;
			seen();
			Drifter was = body;
			body = null;
			was.discard();
		}

		private void putOut(ServerLevel level, Herd herd, boolean mother, Vec3 where) {
			Drifter drifter = new Drifter(level, herd, mother);
			if (!phantom.isEmpty()) drifter.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), phantom));
			drifter.snapTo(where.x, where.y, where.z, phantom.isEmpty() ? level.getRandom().nextFloat() * 360 : drifter.getYRot(), drifter.getXRot());
			if (level.addFreshEntity(drifter)) body = drifter;
		}

		@Nullable Drifter body() {
			return body;
		}

		/** Where it is, or where it was when last it had a body. */
		Vec3 at() {
			return body != null ? body.position() : at;
		}
	}

	static final Codec<Herd> CODEC = RecordCodecBuilder.create(i -> i.group(
		Member.CODEC.fieldOf("mother").forGetter(h -> h.mother),
		Member.CODEC.listOf().fieldOf("young").forGetter(h -> h.young),
		Codec.INT.fieldOf("mouthfuls").forGetter(h -> h.mouthfuls),
		Codec.INT.fieldOf("hunger").forGetter(h -> h.untilHungry)
	).apply(i, Herd::new));

	private final Member mother;
	private final List<Member> young;
	/** Towards the next young one. */
	private int mouthfuls;
	private int untilHungry;
	private boolean over;

	private @Nullable Vec3 bound;
	private int boundFor;
	private @Nullable Pasture pasture;
	private int eatenHere;
	/** Where she last ate her fill, to go well away from. */
	private @Nullable Vec3 grazed;
	private int held;
	private int backingOut;
	private Vec3 wayOut = Vec3.ZERO;

	private @Nullable LivingEntity foe;
	private Vec3 struckFrom = Vec3.ZERO;
	private int anger;

	private Herd(Member mother, List<Member> young, int mouthfuls, int untilHungry) {
		this.mother = mother;
		this.young = new ArrayList<>(young);
		this.mouthfuls = mouthfuls;
		this.untilHungry = untilHungry;
	}

	static Herd fresh(Vec3 at, int young) {
		List<Member> few = new ArrayList<>();
		for (int i = 0; i < young; i++) few.add(new Member(at, new CompoundTag()));
		return new Herd(new Member(at, new CompoundTag()), few, 0, BETWEEN_MOUTHFULS / 2);
	}

	public Vec3 at() {
		return mother.at();
	}

	public int young() {
		return young.size();
	}

	/** Whether its phantoms are in the world now. */
	public boolean isOut() {
		return mother.body != null;
	}

	/** Whether it has ended with its mother. */
	public boolean isOver() {
		return over;
	}

	public @Nullable Drifter mother() {
		return mother.body;
	}

	/** Those of her young with a body now. */
	public List<Drifter> youngOut() {
		return young.stream().filter(m -> m.body != null).map(Member::body).toList();
	}

	public @Nullable LivingEntity foe() {
		return foe;
	}

	int mouthfuls() {
		return mouthfuls;
	}

	int untilHungry() {
		return untilHungry;
	}

	@Nullable Pasture pasture() {
		return pasture;
	}

	/** Sent somewhere else entirely, while nobody is by. */
	void moveTo(Vec3 where) {
		takeIn();
		mother.at = where;
		for (Member one : young) one.at = where;
	}

	void takeIn() {
		mother.takeIn();
		for (Member one : young) one.takeIn();
		settle();
	}

	/** Who still has a body, who needs one and who is gone. The flying is done from the phantoms' own ticks. */
	void tick(ServerLevel level) {
		if (over) return;
		if (level.getDifficulty() == Difficulty.PEACEFUL) {
			takeIn();
			return;
		}
		if (mother.body == null) {
			if (!level.isPositionEntityTicking(BlockPos.containing(mother.at))) return;
			mother.putOut(level, this, true, mother.at);
			if (mother.body == null) return;
		}
		if (unloaded(level, mother)) {
			takeIn();
			return;
		}
		if (!mother.body.isAlive()) {
			scatter(level);
			return;
		}
		for (Member one : List.copyOf(young)) {
			if (one.body == null) {
				putBeside(level, one);
			} else if (unloaded(level, one)) {
				one.takeIn();
			} else if (!one.body.isAlive()) {
				young.remove(one);
			} else if (foe == null && one.body.distanceToSqr(mother.body) > LOST * LOST) {
				one.takeIn();
			}
		}
	}

	/** The game leaves a phantom it does not save where it was when its chunk goes, out of the world but not removed. */
	private static boolean unloaded(ServerLevel level, Member member) {
		if (member.body.isRemoved()) return member.body.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK;
		return level.getEntity(member.body.getId()) != member.body;
	}

	/** Where it was, when that is by her and in a chunk that ticks; beside her otherwise. */
	private void putBeside(ServerLevel level, Member one) {
		Vec3 her = mother.body.position();
		boolean there = !one.phantom.isEmpty() && one.at.distanceToSqr(her) < 32 * 32 && level.isPositionEntityTicking(BlockPos.containing(one.at));
		one.putOut(level, this, false, there ? one.at : clearBeside(level, her));
	}

	/** A few blocks off her where there is no land to stifle in, or where she is herself. */
	private static Vec3 clearBeside(ServerLevel level, Vec3 her) {
		for (int i = 0; i < 8; i++) {
			double angle = level.getRandom().nextDouble() * Math.TAU;
			Vec3 to = her.add(Math.cos(angle) * 4, 2.5, Math.sin(angle) * 4);
			if (level.noCollision(AABB.ofSize(to, 2, 2, 2))) return to;
		}
		return her.add(0, 0.5, 0);
	}

	void died(ServerLevel level, Drifter drifter) {
		if (drifter == mother.body) scatter(level);
		else young.removeIf(one -> one.body == drifter);
	}

	/** Her young without her: ordinary phantoms, flung outwards, and after anybody they can see. */
	private void scatter(ServerLevel level) {
		if (over) return;
		over = true;
		Vec3 from = mother.at();
		for (Member one : young) {
			Drifter was = one.body;
			if (was == null || !was.isAlive()) continue;
			Phantom phantom = EntityTypes.PHANTOM.create(level, EntitySpawnReason.CONVERSION);
			if (phantom == null) continue;
			Vec3 away = was.position().subtract(from).multiply(1, 0, 1).normalize();
			// Set where it is flying off to first: finalizeSpawn takes the middle of its circle from where it stands.
			phantom.snapTo(was.position().add(away.scale(24)));
			phantom.finalizeSpawn(level, level.getCurrentDifficultyAt(was.blockPosition()), EntitySpawnReason.CONVERSION, null);
			phantom.snapTo(was.getX(), was.getY(), was.getZ(), was.getYRot(), was.getXRot());
			phantom.setDeltaMovement(away.scale(0.6).add(0, 0.2, 0));
			phantom.setHealth(was.getHealth());
			phantom.setCustomName(was.getCustomName());
			if (was.isPersistenceRequired()) phantom.setPersistenceRequired();
			was.discard();
			level.addFreshEntity(phantom);
		}
		young.clear();
		Herds.of(level).lost(level);
	}

	void provoke(LivingEntity who) {
		if (over || who instanceof Drifter || !who.canBeSeenAsEnemy()) return;
		if (mother.body != null) mother.body.noPhysics = false;
		foe = who;
		struckFrom = who.position();
		anger = ANGER;
		pasture = null;
	}

	private void settle() {
		foe = null;
		anger = 0;
		if (mother.body != null) mother.body.calm();
		for (Drifter one : youngOut()) one.calm();
	}

	private boolean stillAngry(ServerLevel level) {
		return foe.level() == level && foe.canBeSeenAsEnemy() && --anger > 0
			&& foe.position().distanceToSqr(struckFrom) < GIVE_UP * GIVE_UP;
	}

	/** One phantom's flying for a tick, from its own. */
	void fly(ServerLevel level, Drifter drifter) {
		Drifter her = mother.body;
		if (over || her == null) return;
		if (drifter == her && foe != null && !stillAngry(level)) settle();
		if (foe != null) drifter.fight(level, foe);
		else if (drifter == her) wander(level, her);
		else drifter.keepWith(her);
	}

	private void wander(ServerLevel level, Drifter her) {
		if (untilHungry > 0) untilHungry--;
		if (her.noPhysics && level.noCollision(her.getBoundingBox())) {
			her.noPhysics = false;
			backingOut = 0;
		}
		if (backingOut > 0) {
			if (!her.noPhysics) backingOut--;
			her.hang(wayOut, PACE * 1.5, wayOut);
			return;
		}
		held = her.horizontalCollision || her.verticalCollision ? held + 1 : Math.max(0, held - 1);
		if (held > HELD) {
			held = 0;
			backingOut = BACKING_OUT;
			wayOut = wayOut(level, her);
			bound = null;
			pasture = null;
			return;
		}
		if (graze(level, her)) return;
		if (bound == null || --boundFor <= 0 || bound.subtract(her.position()).horizontalDistance() < 10) {
			bound = somewhere(level, her);
			boundFor = 2400;
		}
		cruise(level, her, bound);
	}

	/** Whether she is about her grazing, and so not going anywhere else. */
	private boolean graze(ServerLevel level, Drifter her) {
		if (untilHungry > BETWEEN_MOUTHFULS || !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			pasture = null;
			return false;
		}
		Herds herds = Herds.of(level);
		if (pasture == null) {
			pasture = Pasture.look(level, herds, her.position(), eatenHere > 0 ? 24 : 72, eatenHere > 0 ? null : grazed);
			return false;
		}
		Pasture.State state = pasture.survey(level, herds);
		if (state == Pasture.State.BAD || pasture.age() > 4000) {
			pasture = null;
			return false;
		}
		if (state == Pasture.State.LOOKING) return false;
		Vec3 next = pasture.next(her.position());
		if (next.subtract(her.position()).horizontalDistance() > 8) {
			cruise(level, her, next);
			return true;
		}
		her.hang(next.add(0, Math.sin(her.tickCount * 0.03) * 0.6, 0), PACE, Vec3.atCenterOf(pasture.middle()));
		if (untilHungry <= 0 && pasture.stand().distanceTo(her.position()) < 2) eat(level, herds, her);
		return true;
	}

	private void eat(ServerLevel level, Herds herds, Drifter her) {
		boolean ate = pasture.eat(level, herds, her);
		pasture = null;
		if (!ate) return;
		if (++eatenHere >= MOUTHFULS_A_STOP) {
			eatenHere = 0;
			grazed = her.position();
			bound = null;
		}
		fed(level);
	}

	/** A mouthful down, and with enough of them another young one, while there is room for it. */
	void fed(ServerLevel level) {
		if (young.size() < MOST_YOUNG && ++mouthfuls >= MOUTHFULS_PER_YOUNG) {
			mouthfuls = 0;
			Member one = new Member(mother.at(), new CompoundTag());
			young.add(one);
			putBeside(level, one);
			mother.body.playSound(SoundEvents.PHANTOM_AMBIENT, 3, 1.6F);
			level.sendParticles(ParticleTypes.PORTAL, mother.at().x, mother.at().y + 1, mother.at().z, 60, 1.5, 1, 1.5, 0.4);
		}
		untilHungry = young.size() < MOST_YOUNG ? BETWEEN_MOUTHFULS : BETWEEN_MOUTHFULS * FULL_FACTOR;
	}

	/** The way she can go furthest in, of straight down and every way round. With none, she is in the rock and goes up through it. */
	private static Vec3 wayOut(ServerLevel level, Drifter her) {
		Vec3 best = her.position();
		int furthest = -1;
		for (int i = -1; i < 16; i++) {
			Vec3 way = i < 0 ? new Vec3(0, -1, 0) : new Vec3(Math.cos(i * Math.PI / 8), 0, Math.sin(i * Math.PI / 8));
			int far = 0;
			while (far < 24 && level.noCollision(her.getBoundingBox().move(way.scale(far + 1)))) far++;
			if (far > furthest) {
				furthest = far;
				best = her.position().add(way.scale(far));
			}
		}
		if (furthest == 0) return overhead(level, her);
		return best;
	}

	/** Buried, a body is held fast by the land it is in, so she passes through it. */
	private static Vec3 overhead(ServerLevel level, Drifter her) {
		her.noPhysics = true;
		return new Vec3(her.getX(), Pasture.top(level, her.getX(), her.getZ()) + CLEARANCE, her.getZ());
	}

	/** On her way at her own slow pace: over land that lies ahead, but under what hangs above her. */
	private void cruise(ServerLevel level, Drifter her, Vec3 to) {
		Vec3 way = to.subtract(her.position()).multiply(1, 0, 1);
		double far = way.length();
		Vec3 step = far < 0.01 ? Vec3.ZERO : way.scale(1 / far);
		double least = Double.NEGATIVE_INFINITY;
		boolean near = false;
		for (int ahead = 0; ahead <= 24 && ahead <= far; ahead += 4) {
			double x = her.getX() + step.x * ahead;
			double z = her.getZ() + step.z * ahead;
			int top = Pasture.top(level, x, z);
			if (top <= level.getMinY() || top > her.getY() && !isInHerWay(level, x, her.getY(), z)) continue;
			least = Math.max(least, top + CLEARANCE);
			near |= ahead <= 12 && top > her.getY() - 1;
		}
		// Up first, where going on as well would take her in under the lip of it.
		her.flyTo(near ? new Vec3(her.getX(), least, her.getZ()) : new Vec3(to.x, Math.max(to.y, least), to.z), PACE, 1.5F);
	}

	private static boolean isInHerWay(ServerLevel level, double x, double y, double z) {
		for (int off = -2; off <= 4; off += 2) {
			if (!level.getBlockState(BlockPos.containing(x, y + off, z)).isAir()) return true;
		}
		return false;
	}

	/** Out over the outer End, onwards rather than back, clear of other herds and where the world ticks if that can be had. */
	Vec3 somewhere(ServerLevel level, Drifter her) {
		RandomSource random = level.getRandom();
		Herds herds = Herds.of(level);
		Vec3 any = null;
		for (int i = 0; i < 16; i++) {
			double heading = (her.getYRot() + 90) * Math.PI / 180 + (random.nextDouble() - 0.5) * Math.PI * (i < 8 ? 0.8 : 2);
			double far = 50 + random.nextDouble() * 60;
			Vec3 to = new Vec3(her.getX() + Math.cos(heading) * far, 48 + random.nextInt(28), her.getZ() + Math.sin(heading) * far);
			if (!Herds.isOuter(to) || herds.nearest(to, this) < Herds.ELBOW_ROOM) continue;
			if (level.isPositionEntityTicking(BlockPos.containing(to))) return to;
			if (any == null) any = to;
		}
		if (any != null) return any;
		// Hemmed in: away from the middle of the End, whatever is there.
		Vec3 out = her.position().multiply(1, 0, 1).normalize().scale(60);
		return her.position().add(out);
	}
}

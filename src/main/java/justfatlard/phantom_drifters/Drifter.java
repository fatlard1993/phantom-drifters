package justfatlard.phantom_drifters;

import net.minecraft.resources.ResourceKey;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * One phantom of a herd, the mother or one of her young: a body for what {@link Herd} remembers.
 *
 * <p>It is of vanilla's own phantom type, so a client needs nothing to draw it. That is safe only
 * because a body is never written to a chunk ({@link #shouldBeSaved}): read back, it would be an
 * ordinary phantom.
 */
public final class Drifter extends Phantom {

	/** About four times the size of a phantom: each step is 0.15 of one. */
	static final int MOTHER_SIZE = 20;
	static final double MOTHER_HEALTH = 80;

	/** How near she comes to shriek, how long she hangs there first, and how far off it still reaches. */
	static final double SHRIEK_FROM = 12;
	static final int SHRIEK_BUILDS = 30;
	static final double SHRIEK_REACH = 20;
	/** Less than a bite: it goes through armor. */
	static final float SHRIEK_DAMAGE = 6;
	/** Under half of a warden's throw, over a drop with no bottom. */
	private static final double SHRIEK_THROW = 1;
	static final ResourceKey<LootTable> MOTHER_LOOT = ResourceKey.create(Registries.LOOT_TABLE, PhantomDrifters.id("entities/mother"));

	/** What is left of a tick's push once vanilla's flight has slowed it, taken back out of every push. */
	private static final double DRAG = 0.735;

	private final Herd herd;
	private final boolean mother;

	/** Which way round the mother a young one goes, how far out and how far above her. */
	private double around;
	private double out;
	private double over;

	private boolean swooping;
	private int untilShriek;
	private int untilTurn;

	Drifter(ServerLevel level, Herd herd, boolean mother) {
		super(EntityTypes.PHANTOM, level);
		this.herd = herd;
		this.mother = mother;
		// Vanilla's steers for a point only its own goals may set.
		this.moveControl = new MoveControl<>(this) {
			@Override
			public void tick() {}
		};
		if (mother) {
			setPhantomSize(MOTHER_SIZE);
			getAttribute(Attributes.MAX_HEALTH).setBaseValue(MOTHER_HEALTH);
			getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
			setHealth(getMaxHealth());
			this.xpReward = 20;
		}
		changeOrbit();
		this.untilTurn = 20 + random.nextInt(100);
	}

	public boolean isMother() {
		return mother;
	}

	public Herd herd() {
		return herd;
	}

	/** No goals: vanilla's hunt whoever has not slept. The herd flies its own. */
	@Override
	protected void registerGoals() {}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		herd.fly(level, this);
	}

	// The herd is what is saved, and what decides when a body goes.

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public void checkDespawn() {}

	/** Going through would make an ordinary phantom of it on the far side. */
	@Override
	public boolean canUsePortal(boolean ignorePassenger) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return !mother && super.isPushable();
	}

	@Override
	public float getVoicePitch() {
		return mother ? 0.45F + random.nextFloat() * 0.1F : super.getVoicePitch();
	}

	@Override
	protected float getSoundVolume() {
		return mother ? 3 : super.getSoundVolume();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		boolean hurt = super.hurtServer(level, source, damage);
		if (hurt && source.getEntity() instanceof LivingEntity who) herd.provoke(who);
		return hurt;
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (level() instanceof ServerLevel level) herd.died(level, this);
	}

	@Override
	protected void dropFromLootTable(ServerLevel level, DamageSource source, boolean playerKilled) {
		if (!mother) {
			super.dropFromLootTable(level, source, playerKilled);
			return;
		}
		// She lives over a drop with no bottom, and a scale is not a thing to watch fall down it.
		Vec3 at = source.getEntity() instanceof LivingEntity killer && !groundUnder(level) ? killer.position() : position();
		dropFromLootTable(level, source, playerKilled, MOTHER_LOOT, (ItemStack stack) -> {
			ItemEntity left = new ItemEntity(level, at.x, at.y, at.z, stack, 0, 0, 0);
			left.setDefaultPickUpDelay();
			level.addFreshEntity(left);
		});
	}

	private boolean groundUnder(ServerLevel level) {
		Vec3 bottom = new Vec3(getX(), level.getMinY(), getZ());
		return level.clip(new ClipContext(position(), bottom, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS;
	}

	/**
	 * Turns towards a point, by at most {@code turn} degrees a tick, and flies the way it then faces,
	 * climbing or sinking to the point's height.
	 */
	void flyTo(Vec3 target, double speed, float turn) {
		Vec3 to = target.subtract(position());
		double flat = to.horizontalDistance();
		if (flat > 0.5) turnTo(to, turn);
		double climb = Math.clamp(to.y / Math.max(to.length(), 0.01), -1.0, 1.0);
		float heading = (getYRot() + 90) * Mth.DEG_TO_RAD;
		double along = speed * Math.min(1, flat / Math.max(to.length(), 0.01));
		Vec3 push = new Vec3(Mth.cos(heading) * along, speed * climb, Mth.sin(heading) * along).scale(1 / DRAG);
		if (horizontalCollision) push = push.add(0, speed / DRAG, 0);
		setDeltaMovement(getDeltaMovement().lerp(push, 0.2));
		float tilt = (float) (Mth.atan2(to.y, Math.max(flat, 4)) * Mth.RAD_TO_DEG);
		setXRot(Mth.approachDegrees(getXRot(), Math.clamp(tilt, -40F, 40F), 2));
	}

	/** Eases to a point and stays about it, turned to face another. */
	void hang(Vec3 at, double speed, Vec3 facing) {
		Vec3 to = at.subtract(position());
		setDeltaMovement(getDeltaMovement().lerp(to.scale(speed / Math.max(to.length(), 6) / DRAG), 0.2));
		turnTo(facing.subtract(position()), 3);
		setXRot(Mth.approachDegrees(getXRot(), 0, 2));
	}

	private void turnTo(Vec3 way, float turn) {
		float yaw = (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90;
		setYRot(Mth.approachDegrees(getYRot(), yaw, turn));
		yBodyRot = getYRot();
		yHeadRot = getYRot();
	}

	private void changeOrbit() {
		around = random.nextInt(4) == 0 ? -1 : 1;
		out = 6 + random.nextDouble() * 6;
		over = -4 + random.nextDouble() * 9;
	}

	/** A young one's way with her: round and round, never far, now and then at another height. */
	void keepWith(Drifter her) {
		if (random.nextInt(300) == 0) changeOrbit();
		Vec3 off = position().subtract(her.position());
		double angle = Mth.atan2(off.z, off.x) + around * 0.6;
		Vec3 next = her.position().add(Math.cos(angle) * out, over, Math.sin(angle) * out);
		double behind = Math.max(0, off.length() - 18);
		flyTo(next, Math.min(1, 0.3 + behind * 0.03), 7);
	}

	/** Circles over whoever hurt the herd and comes down on them, again and again: the young to bite, the mother to shriek. */
	void fight(ServerLevel level, LivingEntity foe) {
		if (untilShriek > 0) {
			buildShriek(level, foe);
			return;
		}
		untilTurn--;
		if (!swooping) {
			double angle = Mth.atan2(getZ() - foe.getZ(), getX() - foe.getX()) + around * 0.5;
			double wide = mother ? 18 : 12;
			flyTo(foe.position().add(Math.cos(angle) * wide, mother ? 14 : 9 + over, Math.sin(angle) * wide), mother ? 0.4 : 0.6, mother ? 4 : 8);
			if (untilTurn <= 0) {
				swooping = true;
				untilTurn = 100;
				playSound(SoundEvents.PHANTOM_SWOOP, 10, mother ? 0.5F : 0.95F + random.nextFloat() * 0.1F);
			}
			return;
		}
		if (mother && distanceToSqr(foe) < SHRIEK_FROM * SHRIEK_FROM && hasLineOfSight(foe)) {
			untilShriek = SHRIEK_BUILDS;
			playSound(SoundEvents.WARDEN_SONIC_CHARGE, 3, 1.3F);
			return;
		}
		flyTo(foe.position().add(0, foe.getBbHeight() * 0.5, 0), mother ? 0.6 : 0.9, distanceToSqr(foe) < 64 ? 25 : mother ? 7 : 12);
		boolean touching = !mother && getBoundingBox().inflate(0.3).intersects(foe.getBoundingBox());
		if (touching && hasLineOfSight(foe)) {
			doHurtTarget(level, foe);
			if (!isSilent()) level.levelEvent(1039, blockPosition(), 0);
		}
		if (touching || untilTurn <= 0) circleAgain();
	}

	/** Hangs facing them while it builds, so there is time to get behind something. */
	private void buildShriek(ServerLevel level, LivingEntity foe) {
		hang(position(), 0, foe.position());
		if (--untilShriek > 0) return;
		if (distanceToSqr(foe) < SHRIEK_REACH * SHRIEK_REACH && hasLineOfSight(foe)) shriek(level, foe);
		circleAgain();
	}

	private void shriek(ServerLevel level, LivingEntity foe) {
		Vec3 from = getEyePosition();
		Vec3 to = foe.getEyePosition().subtract(from);
		Vec3 way = to.normalize();
		for (int i = 1; i < to.length(); i++) {
			Vec3 at = from.add(way.scale(i));
			level.sendParticles(ParticleTypes.SONIC_BOOM, at.x, at.y, at.z, 1, 0, 0, 0, 0);
		}
		playSound(SoundEvents.SCULK_SHRIEKER_SHRIEK, 3, 1.4F);
		playSound(SoundEvents.WARDEN_SONIC_BOOM, 3, 1.2F);
		if (!foe.hurtServer(level, level.damageSources().sonicBoom(this), SHRIEK_DAMAGE)) return;
		double push = SHRIEK_THROW * (1 - foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
		foe.push(way.x * push, 0.3 * push, way.z * push);
	}

	private void circleAgain() {
		swooping = false;
		untilTurn = (mother ? 120 : 100) + random.nextInt(80);
	}

	boolean isBuildingShriek() {
		return untilShriek > 0;
	}

	void calm() {
		swooping = false;
		untilShriek = 0;
		untilTurn = 20 + random.nextInt(100);
	}
}

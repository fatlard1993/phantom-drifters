package justfatlard.phantom_drifters;

import java.util.Set;
import java.util.UUID;
import justfatlard.pandorical.gametest.Pictures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The readme's pictures: a full herd over the void from an island and from under it, and the mother
 * at an island's edge. Then the world is closed and opened again, which a server test cannot do, and
 * the herd has to be who it was.
 */
public final class Showcase implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		TestWorldSave save;
		Set<UUID> was;
		try (TestSingleplayerContext world = Pictures.world(context, 26122212L)) {
			save = world.getWorldSave();
			TestServerContext server = world.getServer();
			var connection = world.getConnection();
			connection.waitForChunksRender();
			Pictures.stage(context, server, Pictures.MORNING);

			BlockPos shore = server.computeOnServer(s -> Stage.shore(s.getLevel(Level.END), 1500, 40));
			look(server, Vec3.atCenterOf(shore).add(-30, 24, 0), Vec3.atCenterOf(shore));
			Pictures.settle(context, connection);

			server.runOnServer(s -> {
				ServerLevel end = s.getLevel(Level.END);
				Herds herds = Herds.of(end);
				Stage.pasture(end, herds, shore);
				Vec3 at = Vec3.atCenterOf(shore).add(-26, 6, 0);
				herds.add(Herd.fresh(at, Herd.MOST_YOUNG));
			});
			context.waitTicks(160);

			// Along the shore at her, over the edge she is about.
			shoot(context, world, "island", new Vec3(-10, 4, 11), 0);
			shoot(context, world, "side", new Vec3(-13, 2, 4), 0);
			shoot(context, world, "below", new Vec3(-5, -12, 4), 0);
			shoot(context, world, "over", new Vec3(-8, 12, 9), 0);

			// Until she is at an edge with her mouth to it, which is by it and still.
			int[] waited = {0};
			while (!server.computeOnServer(s -> {
				Herd herd = Herds.of(s.getLevel(Level.END)).all().getFirst();
				return herd.pasture() != null && herd.pasture().stand().distanceTo(herd.at()) < 2;
			}) && waited[0]++ < 400) context.waitTicks(10);
			Vec3 way = server.computeOnServer(s -> {
				Herd herd = Herds.of(s.getLevel(Level.END)).all().getFirst();
				if (herd.pasture() == null) throw new AssertionError("she never came in to graze");
				return herd.at().subtract(Vec3.atCenterOf(herd.pasture().middle())).normalize();
			});
			Vec3 along = way.cross(new Vec3(0, 1, 0));
			shoot(context, world, "grazing", way.scale(6).add(along.scale(15)).add(0, 4, 0), 0);

			was = server.computeOnServer(s -> Stage.members(Herds.of(s.getLevel(Level.END)).all().getFirst()));
		}
		context.waitTicks(10);

		try (TestSingleplayerContext again = save.open()) {
			again.getConnection().waitForChunksRender();
			context.waitTicks(100);
			Set<UUID> now = again.getServer().computeOnServer(s -> {
				ServerLevel end = s.getLevel(Level.END);
				Herd herd = Herds.of(end).all().getFirst();
				Set<UUID> there = Stage.ids(Stage.inWorld(end, herd));
				int phantoms = end.getEntitiesOfClass(net.minecraft.world.entity.monster.Phantom.class, net.minecraft.world.phys.AABB.ofSize(herd.at(), 400, 400, 400)).size();
				if (phantoms != there.size()) throw new AssertionError(phantoms + " phantoms are there, and the herd is " + there.size());
				return there;
			});
			if (!now.equals(was) || now.size() != Herd.MOST_YOUNG + 1) throw new AssertionError("the herd was " + was + " and came back as " + now);
			PhantomDrifters.LOGGER.info("the world opened again with the same {} in the herd", now.size());
		}
		context.waitTicks(10);
	}

	/** A picture of the mother from where she is now, {@code from} away. */
	private static void shoot(ClientGameTestContext context, TestSingleplayerContext world, String name, Vec3 from, double above) {
		Vec3 her = world.getServer().computeOnServer(s -> Herds.of(s.getLevel(Level.END)).all().getFirst().at());
		look(world.getServer(), her.add(from), her.add(0, above, 0));
		Pictures.settle(context, world.getConnection());
		her = world.getServer().computeOnServer(s -> Herds.of(s.getLevel(Level.END)).all().getFirst().at());
		look(world.getServer(), her.add(from), her.add(0, above, 0));
		context.waitTicks(3);
		Pictures.shoot(context, world.getConnection(), name);
	}

	private static void look(TestServerContext server, Vec3 from, Vec3 at) {
		double dx = at.x - from.x;
		double dy = at.y - (from.y + 1.62);
		double dz = at.z - from.z;
		double yaw = -Math.toDegrees(Math.atan2(dx, dz));
		double pitch = -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		server.runCommand("execute in minecraft:the_end run tp @a %.2f %.2f %.2f %.1f %.1f".formatted(from.x, from.y, from.z, yaw, pitch));
	}
}

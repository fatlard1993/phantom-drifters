package justfatlard.phantom_drifters;

import com.mojang.brigadier.CommandDispatcher;
import java.util.List;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** {@code /drifters}: where the herds are, and bringing one here. */
final class HerdCommand {

	private HerdCommand() {}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("drifters")
			.requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
			.executes(context -> list(context.getSource()))
			.then(Commands.literal("call").executes(context -> call(context.getSource()))));
	}

	private static int list(CommandSourceStack source) {
		ServerLevel end = source.getServer().getLevel(Level.END);
		List<Herd> herds = end == null ? List.of() : Herds.of(end).all();
		if (herds.isEmpty()) source.sendSuccess(() -> Component.literal("No herds yet."), false);
		for (Herd herd : herds) {
			source.sendSuccess(() -> Component.literal("A mother and " + herd.young() + " young at "
				+ BlockPos.containing(herd.at()).toShortString() + (herd.isOut() ? ", drifting" : ", waiting for somebody to come near")), false);
		}
		return herds.size();
	}

	private static int call(CommandSourceStack source) {
		ServerLevel level = source.getLevel();
		Vec3 at = source.getPosition().add(source.getRotation().y == 0 ? new Vec3(0, 12, 30)
			: Vec3.directionFromRotation(0, source.getRotation().y).scale(30).add(0, 12, 0));
		if (level.dimension() != Level.END || !Herds.isOuter(at)) {
			source.sendFailure(Component.literal("Herds keep to the outer islands of the End."));
			return 0;
		}
		if (Herds.of(level).arrive(level, Herds.clearAbove(level, at)).isEmpty()) {
			source.sendFailure(Component.literal("Every herd there is has somebody near it already."));
			return 0;
		}
		source.sendSuccess(() -> Component.literal("A herd drifts in ahead of you."), true);
		return 1;
	}
}

package justfatlard.phantom_drifters;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Herds of phantoms that wander the outer End round one huge mother, who grazes on the islands' edges. */
public class PhantomDrifters implements ModInitializer {

	public static final String MOD_ID = "phantom-drifters-justfatlard";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		PhantomScale.register();
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.dimension() == Level.END) Herds.of(level).tick(level);
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> HerdCommand.register(dispatcher));
	}
}

package justfatlard.phantom_drifters;

import justfatlard.pandorical.api.ItemRegistration;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;

/** What only a mother leaves, one to a kill; two are an elytra. */
public final class PhantomScale {
	private static final ResourceKey<Item> KEY = ResourceKey.create(Registries.ITEM, PhantomDrifters.id("phantom_scale"));
	public static final Item ITEM = new Item(new Item.Properties().setId(KEY).rarity(Rarity.UNCOMMON));

	private PhantomScale() {}

	static void register() {
		Registry.register(BuiltInRegistries.ITEM, KEY, ITEM);
		PandoricalApi.content().registerItem(KEY.identifier().toString(), new ItemRegistration());
		PandoricalApi.content().registerModAssets(PhantomDrifters.MOD_ID);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> output.insertAfter(Items.PHANTOM_MEMBRANE, ITEM));
	}
}

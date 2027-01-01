package justfatlard.phantom_drifters;

import java.lang.reflect.Method;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Looking for ore beside a mouthful never stops the server to make the land next to it. */
public class LandOnItsWay {

	@GameTest
	public void isNotWaitedFor(GameTestHelper helper) throws ReflectiveOperationException {
		ServerLevel end = Stage.end(helper);
		BlockPos unmade = new BlockPos(100_000, 120, 8);
		BlockPos at = unmade.west();
		end.getChunk(at);
		end.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(unmade), 2);
		end.getChunkSource().tick(() -> false, false);
		helper.assertTrue(end.hasChunkAt(unmade) && !made(end, unmade), "the land beside it is not on its way, so this shows nothing");

		helper.assertTrue(!byOre(end, at), "ore was found where there is none");
		helper.assertTrue(!made(end, unmade), "looking for ore stopped the server to make the land beside it");
		end.setBlock(at.west(2), Blocks.DIAMOND_ORE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		helper.assertTrue(byOre(end, at), "ore two blocks off was not found");
		helper.assertTrue(!made(end, unmade), "finding ore stopped the server to make the land beside it");
		helper.succeed();
	}

	private static boolean made(ServerLevel end, BlockPos at) {
		return end.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) != null;
	}

	private static boolean byOre(ServerLevel end, BlockPos at) throws ReflectiveOperationException {
		Method look = Pasture.class.getDeclaredMethod("byOre", ServerLevel.class, BlockPos.class);
		look.setAccessible(true);
		return (boolean) look.invoke(null, end, at);
	}
}

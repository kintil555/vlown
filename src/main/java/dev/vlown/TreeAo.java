package dev.vlown;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Trees (leaves and logs) are lit flat when the Tree ambient occlusion setting is off. */
public final class TreeAo {
	private TreeAo() {
	}

	public static boolean flat(BlockState state) {
		return state != null && !Config.get().treeAo
				&& (state.getBlock() instanceof LeavesBlock || state.is(BlockTags.LOGS));
	}
}

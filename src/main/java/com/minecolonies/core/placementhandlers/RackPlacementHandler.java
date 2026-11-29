package com.minecolonies.core.placementhandlers;

import com.ldtteam.structurize.api.ItemStackUtils;
import com.ldtteam.structurize.placement.IPlacementContext;
import com.ldtteam.structurize.placement.handlers.placement.IPlacementHandler;
import com.ldtteam.structurize.placement.handlers.placement.PlacementHandlers;
import com.ldtteam.structurize.util.BlockUtils;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.util.BlockInfo;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.blocks.types.RackType;
import com.minecolonies.core.tileentities.TileEntityRack;
import com.minecolonies.core.blocks.BlockMinecoloniesRack;
import com.ldtteam.structurize.api.Tuple;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.ldtteam.structurize.placement.handlers.placement.PlacementHandlers.handleTileEntityPlacement;
import static com.minecolonies.api.util.constant.Constants.UPDATE_FLAG;

public class RackPlacementHandler implements IPlacementHandler
{
    @Override
    public boolean canHandle(@NotNull final Level world, @NotNull final BlockPos pos, @NotNull final BlockState blockState)
    {
        return blockState.getBlock() instanceof BlockMinecoloniesRack;
    }

    @Override
    public ActionProcessingResult handle(
      @NotNull final Level world,
      @NotNull final BlockPos pos,
      @NotNull final BlockState blockState,
      @Nullable final CompoundTag tileEntityData,
      @NotNull final IPlacementContext placementContext)
    {
        // Many blueprints store broken rack pairs (an invisible half whose partner is missing, a single rack or faces elsewhere), which
        // gives invisible racks that open a double inventory next to a normal single rack. Only keep the double variant when the
        // blueprint has a matching partner; the partner may not be placed yet, so check the blueprint, not the world.
        final boolean brokenPair = blockState.getValue(BlockMinecoloniesRack.VARIANT).isDoubleVariant()
                                     && !BlockMinecoloniesRack.isValidPair(blockState, getBlueprintState(placementContext, pos.relative(blockState.getValue(BlockMinecoloniesRack.FACING))));
        final BlockState placeState = brokenPair ? blockState.setValue(BlockMinecoloniesRack.VARIANT, RackType.EMPTY) : blockState;

        world.setBlock(pos, placeState, UPDATE_FLAG);
        if (tileEntityData != null)
        {
            handleTileEntityPlacement(tileEntityData, world, pos, placementContext.getRotationMirror());
        }
        if (brokenPair && world.getBlockEntity(pos) instanceof TileEntityRack rack && !rack.isEmpty())
        {
            world.setBlock(pos, placeState.setValue(BlockMinecoloniesRack.VARIANT, RackType.FULL), UPDATE_FLAG);
        }
        return ActionProcessingResult.SUCCESS;
    }

    /**
     * The blueprint's state at a world position, or null if the position is outside the blueprint.
     */
    @Nullable
    private static BlockState getBlueprintState(final IPlacementContext context, final BlockPos worldPos)
    {
        final Blueprint blueprint = context.getBluePrint();
        if (blueprint == null)
        {
            return null;
        }
        final BlockInfo info = blueprint.getBlockInfoAsMap().get(blueprint.getPrimaryBlockOffset().offset(worldPos.subtract(context.getCenterPos())));
        return info == null ? null : info.getState();
    }

    @Override
    public List<ItemStack> getRequiredItems(
      @NotNull final Level world,
      @NotNull final BlockPos pos,
      @NotNull final BlockState blockState,
      @Nullable final CompoundTag tileEntityData,
        @NotNull final IPlacementContext placementContext)
    {
        final List<ItemStack> itemList = new ArrayList<>();
        if (world.getBlockState(pos).getBlock() == ModBlocks.blockRack && placementContext.fancyPlacement())
        {
            return itemList;
        }

        itemList.add(BlockUtils.getItemStackFromBlockState(blockState));
        for (final ItemStack stack : PlacementHandlers.getItemsFromTileEntity(tileEntityData, blockState, world))
        {
            if (!ItemStackUtils.isEmpty(stack))
            {
                itemList.add(stack);
            }
        }
        return itemList;
    }

    @Override
    public boolean doesWorldStateMatchBlueprintState(
        final BlockState worldState,
        final BlockState blueprintState,
        final Tuple<BlockEntity, CompoundTag> blockEntityData,
        @NotNull final IPlacementContext structureHandler)
    {
        return worldState.getBlock() == blueprintState.getBlock();
    }
}

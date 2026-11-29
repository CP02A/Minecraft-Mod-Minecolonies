package com.minecolonies.core.blocks;

import com.ldtteam.domumornamentum.block.IMateriallyTexturedBlock;
import com.ldtteam.domumornamentum.block.IMateriallyTexturedBlockComponent;
import com.minecolonies.api.blocks.AbstractBlockMinecoloniesRack;
import com.minecolonies.api.blocks.types.RackType;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.tileentities.TileEntityRack;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Nullable;
import java.util.*;
import java.util.stream.Collectors;

import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.world.InteractionHand;

/**
 * Block for the shelves of the warehouse.
 */
public class BlockMinecoloniesRack extends AbstractBlockMinecoloniesRack<BlockMinecoloniesRack> implements IMateriallyTexturedBlock
{
    /**
     * Normal translation we use.
     */
    private static final Long2ObjectMap<Direction> BY_NORMAL = Arrays.stream(Direction.values()).collect(Collectors.toMap((p_235679_) -> {
        return BlockPos.asLong(p_235679_.getStepX(), p_235679_.getStepY(), p_235679_.getStepZ());
    }, (p_235675_) -> {
        return p_235675_;
    }, (p_235670_, p_235671_) -> {
        throw new IllegalArgumentException("Duplicate keys");
    }, Long2ObjectOpenHashMap::new));

    /**
     * The hardness this block has.
     */
    private static final float BLOCK_HARDNESS = 10.0F;

    /**
     * This blocks name.
     */
    private static final String BLOCK_NAME = "blockminecoloniesrack";

    /**
     * The resistance this block has.
     */
    private static final float RESISTANCE = Float.POSITIVE_INFINITY;

    /**
     * Smaller shape.
     */
    private static final VoxelShape SHAPE = Shapes.box(0.1, 0.1, 0.1, 0.9, 0.9, 0.9);

    public BlockMinecoloniesRack()
    {
        super(Properties.of().mapColor(MapColor.WOOD).sound(SoundType.WOOD).strength(BLOCK_HARDNESS, RESISTANCE));
        this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH).setValue(VARIANT, RackType.EMPTY));
    }

    @Override
    public Identifier getRegistryName()
    {
        return Identifier.fromNamespaceAndPath(Constants.MOD_ID, BLOCK_NAME);
    }

    @Override
    protected boolean propagatesSkylightDown(final BlockState state)
    {
        return true;
    }

    @NotNull
    @Override
    public VoxelShape getShape(final BlockState state, final BlockGetter worldIn, final BlockPos pos, final CollisionContext context)
    {
        return SHAPE;
    }

    @NotNull
    @Override
    public VoxelShape getCollisionShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext ctx)
    {
        return Shapes.block();
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(final BlockPlaceContext context)
    {
        if (context.getPlayer() != null)
        {
            return defaultBlockState().setValue(FACING, context.getPlayer().getDirection().getOpposite());
        }
        return super.getStateForPlacement(context);
    }

    /**
     * Convert the BlockState into the correct metadata value.
     *
     * @deprecated (Remove this as soon as minecraft offers anything better).
     */
    @NotNull
    @Override
    @Deprecated
    public BlockState rotate(@NotNull final BlockState state, final Rotation rot)
    {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    /**
     * @deprecated (Remove this as soon as minecraft offers anything better).
     */
    @NotNull
    @Override
    @Deprecated
    public BlockState mirror(@NotNull final BlockState state, final Mirror mirrorIn)
    {
        return state.rotate(mirrorIn.getRotation(state.getValue(FACING)));
    }

    @Override
    @NotNull
    public BlockState updateShape(final BlockState state, final net.minecraft.world.level.LevelReader level, final net.minecraft.world.level.ScheduledTickAccess scheduledTickAccess, final BlockPos pos, final Direction dir, final BlockPos neighbourPos, final BlockState neighbourState, final net.minecraft.util.RandomSource randomSource)
    {
        if (state.getBlock() != this || pos.subtract(neighbourPos).getY() != 0)
        {
            return super.updateShape(state, level, scheduledTickAccess, pos, dir, neighbourPos, neighbourState, randomSource);
        }

        final BlockEntity here = level.getBlockEntity(pos);
        if (!(here instanceof TileEntityRack hereRack))
        {
            return super.updateShape(state, level, scheduledTickAccess, pos, dir, neighbourPos, neighbourState, randomSource);
        }

        if (neighbourState.getBlock() != this)
        {
            // Reset to single
            if (state.getValue(VARIANT).isDoubleVariant() && pos.relative(state.getValue(FACING)).equals(neighbourPos))
            {
                return state.setValue(VARIANT, hereRack.isEmpty() ? RackType.EMPTY : RackType.FULL);
            }

            return super.updateShape(state, level, scheduledTickAccess, pos, dir, neighbourPos, neighbourState, randomSource);
        }


        // Connect two
        if (!state.getValue(VARIANT).isDoubleVariant() && !neighbourState.getValue(VARIANT).isDoubleVariant())
        {

            final BlockEntity neighbour = level.getBlockEntity(neighbourPos);

            if (!(neighbour instanceof TileEntityRack neighborRack))
            {
                return super.updateShape(state, level, scheduledTickAccess, pos, dir, neighbourPos, neighbourState, randomSource);
            }

            boolean isEmpty = hereRack.isEmpty() && neighborRack.isEmpty();

            if (level instanceof net.minecraft.world.level.LevelAccessor levelAccessor) levelAccessor.setBlock(neighbourPos,
              neighbourState.setValue(FACING, BY_NORMAL.get(neighbourPos.subtract(pos).asLong()).getOpposite()).setValue(VARIANT, RackType.NO_RENDER),
              1);
            return state.setValue(VARIANT, isEmpty ? RackType.EMPTY_DOUBLE : RackType.FULL_DOUBLE)
                     .setValue(FACING, BY_NORMAL.get(neighbourPos.subtract(pos).asLong()));
        }

        // Validate double variant
        if (state.getValue(VARIANT).isDoubleVariant() && pos.relative(state.getValue(FACING)).equals(neighbourPos))
        {
            if (!neighbourState.getValue(FACING).equals(state.getValue(FACING).getOpposite()) || !neighbourState.getValue(VARIANT).isDoubleVariant())
            {
                return state.setValue(VARIANT, hereRack.isEmpty() ? RackType.EMPTY : RackType.FULL);
            }

            if (neighbourState.getValue(VARIANT) != RackType.NO_RENDER && state.getValue(VARIANT) != RackType.NO_RENDER)
            {
                return state.setValue(VARIANT, RackType.NO_RENDER);
            }
        }

        return super.updateShape(state, level, scheduledTickAccess, pos, dir, neighbourPos, neighbourState, randomSource);
    }

    /**
     * Whether a double rack state is properly paired with the state in front of it (the position its FACING points at): the partner is a
     * double rack facing back, and exactly one of the two is the invisible half.
     *
     * @param state   the double rack state.
     * @param partner the state at {@code pos.relative(state FACING)}, or null if unknown.
     * @return true if the two form a valid double rack.
     */
    public static boolean isValidPair(final BlockState state, @Nullable final BlockState partner)
    {
        if (partner == null || !(state.getBlock() instanceof BlockMinecoloniesRack) || partner.getBlock() != state.getBlock())
        {
            return false;
        }
        final RackType here = state.getValue(VARIANT);
        final RackType there = partner.getValue(VARIANT);
        return here.isDoubleVariant() && there.isDoubleVariant()
                 && partner.getValue(FACING) == state.getValue(FACING).getOpposite()
                 && (here == RackType.NO_RENDER) != (there == RackType.NO_RENDER);
    }

    /**
     * Turns double racks at and around the given position that are not properly paired back into single racks (e.g. an invisible half
     * whose partner is a single rack, which happens with racks built from blueprints that store broken pairs). Adjacent single racks then
     * connect again through {@link #updateShape}.
     *
     * @param level the level (server side).
     * @param pos   the rack position.
     */
    public static void repairConnection(final Level level, final BlockPos pos)
    {
        final BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof BlockMinecoloniesRack))
        {
            return;
        }

        if (state.getValue(VARIANT).isDoubleVariant() && !isValidPair(state, level.getBlockState(pos.relative(state.getValue(FACING)))))
        {
            setSingle(level, pos, state);
        }

        // Double racks next to this one that point at it but don't pair with it.
        for (final Direction dir : Direction.Plane.HORIZONTAL)
        {
            final BlockPos otherPos = pos.relative(dir);
            final BlockState other = level.getBlockState(otherPos);
            if (other.getBlock() instanceof BlockMinecoloniesRack && other.getValue(VARIANT).isDoubleVariant() && other.getValue(FACING) == dir.getOpposite()
                  && !isValidPair(other, level.getBlockState(pos)))
            {
                setSingle(level, otherPos, other);
            }
        }
    }

    private static void setSingle(final Level level, final BlockPos pos, final BlockState state)
    {
        final boolean empty = !(level.getBlockEntity(pos) instanceof TileEntityRack rack) || rack.isEmpty();
        level.setBlock(pos, state.setValue(VARIANT, empty ? RackType.EMPTY : RackType.FULL), Block.UPDATE_ALL);
    }

    @Override
    public InteractionResult useItemOn(
      final ItemStack p_316304_,
      final BlockState state,
      final Level worldIn,
      final BlockPos pos,
      final Player player,
      final InteractionHand hand,
      final BlockHitResult ray)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(worldIn, pos);
        final BlockEntity tileEntity = worldIn.getBlockEntity(pos);

        if ((colony == null || colony.getPermissions().hasPermission(player, Action.ACCESS_HUTS))
              && tileEntity instanceof TileEntityRack)
        {
            final TileEntityRack rack = (TileEntityRack) tileEntity;
            if (!worldIn.isClientSide())
            {
                // Fix broken pairs already in the world before opening, so the menu matches what is drawn.
                repairConnection(worldIn, pos);
                com.ldtteam.shim.neoforge.common.extensions.IMenuTypeExtension.openMenu((ServerPlayer) player, rack,
                  buf -> buf.writeBlockPos(rack.getBlockPos()).writeBlockPos(rack.getOtherChest() == null ? BlockPos.ZERO : rack.getOtherChest().getBlockPos()));
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.FAIL;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(FACING, VARIANT);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(@NotNull final BlockPos blockPos, @NotNull final BlockState blockState)
    {
        return new TileEntityRack(blockPos, blockState);
    }

    @Override
    public List<ItemStack> getDrops(final BlockState state, final LootParams.Builder builder)
    {
        final List<ItemStack> drops = new ArrayList<>();
        drops.add(new ItemStack(this, 1));
        return drops;
    }

    // FABRIC-PORT: removal side effects (inventory drop / connection cleanup) moved to the block entity's preRemoveSideEffects.

    @Override
    public @NotNull Collection<IMateriallyTexturedBlockComponent> getComponents()
    {
        return Collections.emptyList();
    }

    @Override
    public void buildRecipes(final RecipeOutput recipeOutput)
    {
        // noop, for DO blocks only
    }
}

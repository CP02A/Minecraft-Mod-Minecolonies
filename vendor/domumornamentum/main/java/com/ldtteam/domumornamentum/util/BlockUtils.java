package com.ldtteam.domumornamentum.util;

import com.ldtteam.domumornamentum.block.IMateriallyTexturedBlock;
import com.ldtteam.domumornamentum.client.model.data.MaterialTextureData;
import com.ldtteam.domumornamentum.component.ModDataComponents;
import com.ldtteam.domumornamentum.entity.block.AbstractMateriallyTexturedBlockEntity;
import com.ldtteam.domumornamentum.entity.block.ModBlockEntityTypes;
import com.mojang.serialization.DynamicOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.Collections;
import java.util.List;

public class BlockUtils
{

    private BlockUtils()
    {
        throw new IllegalStateException("Can not instantiate an instance of: BlockUtils. This is a utility class");
    }

    public static Component getHoverName(final Block block) {
        return new ItemStack(block).getHoverName();
    }

    @Deprecated(forRemoval = true, since = "1.21")
    public static List<ItemStack> getMaterializedDrops(final LootParams.Builder builder, final Property<?>... blockStateProperties)
    {
        final ItemStack stack = getMaterializedItemStack(builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY), builder.getLevel().registryAccess(), blockStateProperties);
        if (!stack.isEmpty())
            return List.of(stack);

        return Collections.emptyList();
    }

    public static ItemStack getMaterializedItemStack(final BlockEntity blockEntity,
        final HolderLookup.Provider provider,
        final Property<?>... blockStateProperties)
    {
        if (!(blockEntity instanceof final AbstractMateriallyTexturedBlockEntity texturedBlockEntity))
        {
            return ItemStack.EMPTY;
        }

        //TODO: Figure out how to store this data!

        final ItemStack result = new ItemStack(blockEntity.getBlockState().getBlock());
        final CompoundTag nbt = texturedBlockEntity.saveCustomOnly(provider);

        // Use the block entity's real type: vanilla BlockItem ignores data typed for another block entity (dynamic timber frames).
        final TypedEntityData<BlockEntityType<?>> typedEntityData = TypedEntityData.of(blockEntity.getType(), nbt);
        result.set(DataComponents.BLOCK_ENTITY_DATA, typedEntityData);

        // FABRIC-PORT: also put the materials into the texture data component. Tooltips, item models and MineColonies'
        // request matching (itemnbtmatching.json checks domum_ornamentum:texture_data) only read the component, and the
        // upgrade that used to copy it out of the block entity data (SelfUpgradingBlockItem) has no hook since 26.1.
        // Without this, builder requests carry no materials and no crafted block is ever accepted.
        MaterialTextureData textureData = blockEntity.collectComponents().get(ModDataComponents.TEXTURE_DATA.get());
        if (textureData != null && !textureData.isEmpty())
        {
            // Blueprints can carry stale keys from an older component layout (e.g. MDO builder3 shingle slabs still have
            // block/acacia_planks). A crafted item only ever has the block's current keys, so an untrimmed map never matches.
            if (blockEntity.getBlockState().getBlock() instanceof final IMateriallyTexturedBlock texturedBlock)
            {
                textureData = textureData.retainComponentsFromBlock(texturedBlock);
            }
            textureData.writeToItemStack(result);
        }

        if (blockStateProperties.length > 0)
        {
            final BlockState blockState = texturedBlockEntity.getBlockState();
            result.update(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY, props -> {
                for (final Property<?> property : blockStateProperties)
                {
                    props = props.with(property, blockState);
                }
                return props;
            });
        }

        return result;
    }

    public static <T extends Comparable<T>> void putPropertyIntoBlockStateTag(final ItemStack itemStack,
        final Property<T> property,
        final T value)
    {
        if (!(itemStack.getItem() instanceof BlockItem))
        {
            throw new IllegalArgumentException("item not BlockItem: " + itemStack.getItem());
        }
        itemStack.update(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY, props -> props.with(property, value));
    }

    public static <T extends Comparable<T>> T getPropertyFromBlockStateTag(final ItemStack itemStack,
        final Property<T> property,
        final T defaultValue)
    {
        final T blockValue = itemStack.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY).get(property);
        return blockValue == null ? defaultValue : blockValue;
    }
}

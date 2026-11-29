package com.minecolonies.gametest.suites;

import com.ldtteam.domumornamentum.block.decorative.AllBrickBlock;
import com.ldtteam.domumornamentum.block.decorative.TimberFrameBlock;
import com.ldtteam.domumornamentum.client.model.data.MaterialTextureData;
import com.ldtteam.domumornamentum.entity.block.MateriallyTexturedBlockEntity;
import com.ldtteam.domumornamentum.recipe.architectscutter.ArchitectsCutterRecipe;
import com.ldtteam.domumornamentum.recipe.architectscutter.ArchitectsCutterRecipeInput;
import com.ldtteam.structurize.api.RotationMirror;
import com.minecolonies.api.colony.requestsystem.requestable.Stack;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.operations.PlaceStructureOperation;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.placement.structure.CreativeStructureHandler;
import com.minecolonies.gametest.mixin.EntitySoundInvoker;
import com.minecolonies.gametest.mixin.LivingEntitySoundInvoker;
import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Pair;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Tests for features the Fabric port had to re-implement (docs/e2e-tests/fabric-port.md, PRT-n):
 * <ul>
 *     <li>PRT-01: Structurize's solid placeholder takes the block the dimension's worldgen material (surface) rule gives at that spot.</li>
 *     <li>PRT-02: Domum Ornamentum blocks sound like their material (place, step and fall sounds).</li>
 *     <li>PRT-03: builder requests for Domum Ornamentum blocks carry their materials, and a matching cutter-made block satisfies them.</li>
 *     <li>PRT-04: racks never end up as a broken pair (repaired on use, and when pasted from blueprints that store broken pairs).</li>
 * </ul>
 */
public class PortFeatureTests
{
    // --------------------------------------------------------------------------------------------------------------------------------------
    // PRT-01 Solid placeholder follows the worldgen material rule
    // --------------------------------------------------------------------------------------------------------------------------------------

    /**
     * PRT-01: a blueprint with one solid placeholder block ({@code structurize:blocksolidsubstitution}) is pasted (creative build tool
     * placement) into the Nether, on a warped forest and a crimson forest spot. The Nether uses a noise generator with the vanilla Nether
     * material rule, so the placeholder must become what world generation would put there (nylium or wart block on top), not the
     * dimension's default block (netherrack), which was the port's fallback before. Expected blocks come from vanilla's own single-position
     * evaluation ({@code MaterialSystem#topMaterial}). A placeholder buried under netherrack must become netherrack (no top block).
     */
    @GameTest(maxTicks = 100)
    public void prt01_solidPlaceholderFollowsMaterialRule(final GameTestHelper helper)
    {
        final ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "test server has no Nether");
        helper.assertTrue(nether.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator,
          "Nether should use a noise generator, uses " + nether.getChunkSource().getGenerator().getClass().getSimpleName());

        final List<String> found = new ArrayList<>();
        found.add(checkTopPlaceholder(helper, nether, Biomes.WARPED_FOREST, new BlockPos(300_000, 80, 300_000),
          Set.of(Blocks.WARPED_NYLIUM, Blocks.WARPED_WART_BLOCK)));
        found.add(checkTopPlaceholder(helper, nether, Biomes.CRIMSON_FOREST, new BlockPos(-300_000, 80, 300_000),
          Set.of(Blocks.CRIMSON_NYLIUM, Blocks.NETHER_WART_BLOCK)));
        LoggerFactory.getLogger(PortFeatureTests.class).info("PRT-01: {}", found);
        helper.succeed();
    }

    /**
     * Finds a column in {@code biome} where vanilla's material rule puts one of {@code topBlocks} on a floating block, pastes a solid
     * placeholder there and checks the result; then buries the spot and checks again.
     */
    private static String checkTopPlaceholder(
        final GameTestHelper helper,
        final ServerLevel nether,
        final ResourceKey<Biome> biome,
        final BlockPos searchOrigin,
        final Set<Block> topBlocks)
    {
        final Pair<BlockPos, Holder<Biome>> biomePos = nether.findClosestBiome3d(h -> h.is(biome), searchOrigin, 6400, 32, 64);
        helper.assertTrue(biomePos != null, "no " + biome.identifier() + " found near " + searchOrigin);

        final BlockPos base = biomePos.getFirst().atY(searchOrigin.getY());
        BlockPos spot = null;
        BlockState expected = null;
        for (int i = 0; i < 64 && spot == null; i++)
        {
            final BlockPos candidate = base.offset((i % 8) * 2, 0, (i / 8) * 2);
            if (!nether.getBiome(candidate).is(biome))
            {
                continue;
            }
            final BlockState vanilla = vanillaTopMaterial(nether, candidate).orElse(null);
            if (vanilla != null && topBlocks.contains(vanilla.getBlock()))
            {
                spot = candidate;
                expected = vanilla;
            }
        }
        helper.assertTrue(spot != null, "no spot near " + base + " where vanilla's material rule gives " + topBlocks);

        // Floating spot: air above and below (the context vanilla's single-position evaluation assumes).
        nether.setBlockAndUpdate(spot.above(), Blocks.AIR.defaultBlockState());
        nether.setBlockAndUpdate(spot, Blocks.AIR.defaultBlockState());
        nether.setBlockAndUpdate(spot.below(), Blocks.AIR.defaultBlockState());
        pasteSolidPlaceholder(nether, spot);
        final BlockState top = nether.getBlockState(spot);
        helper.assertTrue(top.equals(expected),
          "placeholder on the surface in " + biome.identifier() + " at " + spot + " became " + top + ", expected " + expected);

        // Buried spot: netherrack above and below, so it is no longer the floor.
        for (int dy = 1; dy <= 3; dy++)
        {
            nether.setBlockAndUpdate(spot.above(dy), Blocks.NETHERRACK.defaultBlockState());
            nether.setBlockAndUpdate(spot.below(dy), Blocks.NETHERRACK.defaultBlockState());
        }
        nether.setBlockAndUpdate(spot, Blocks.AIR.defaultBlockState());
        pasteSolidPlaceholder(nether, spot);
        final BlockState buried = nether.getBlockState(spot);
        helper.assertTrue(buried.is(Blocks.NETHERRACK),
          "buried placeholder in " + biome.identifier() + " at " + spot + " became " + buried + ", expected netherrack");

        return biome.identifier().getPath() + " " + spot + " -> " + top.getBlock() + " / buried " + buried.getBlock();
    }

    /**
     * Vanilla's own evaluation of the dimension's material rule at one floating position ({@code MaterialSystem#topMaterial}, used by
     * the carvers to replace exposed dirt).
     */
    @SuppressWarnings("deprecation")
    private static Optional<BlockState> vanillaTopMaterial(final ServerLevel level, final BlockPos pos)
    {
        final NoiseBasedChunkGenerator generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        final RandomState randomState = level.getChunkSource().randomState();
        final MaterialRule rule = generator.generatorSettings().value().materialRule().value();
        return randomState.surfaceSystem().topMaterial(rule,
          randomState,
          new WorldGenerationContext(generator, level),
          level.getBiomeManager()::getBiome,
          level.getChunk(pos),
          randomState.samplersWithContext(SamplerContext.EMPTY_UNCACHED),
          pos,
          false);
    }

    /**
     * Pastes a 1x1x1 blueprint holding a solid placeholder at {@code pos}, as the creative build tool does ("pretty" placement).
     */
    private static void pasteSolidPlaceholder(final ServerLevel level, final BlockPos pos)
    {
        final Blueprint blueprint = new Blueprint((short) 1, (short) 1, (short) 1, level.registryAccess());
        blueprint.addBlockState(BlockPos.ZERO, com.ldtteam.structurize.blocks.ModBlocks.blockSolidSubstitution.get().defaultBlockState());
        blueprint.setCachePrimaryOffset(BlockPos.ZERO);
        final CreativeStructureHandler handler = new CreativeStructureHandler(level, pos, blueprint, RotationMirror.NONE, true);
        final PlaceStructureOperation operation = new PlaceStructureOperation(new StructurePlacer(handler), null);
        int steps = 0;
        while (!operation.apply(level))
        {
            if (++steps > 10_000)
            {
                throw new IllegalStateException("pasting the placeholder did not finish");
            }
        }
    }

    // --------------------------------------------------------------------------------------------------------------------------------------
    // PRT-02 Domum Ornamentum sounds follow the material
    // --------------------------------------------------------------------------------------------------------------------------------------

    private record PlayedSound(ServerLevel level, SoundEvent event, double x, double y, double z, float volume, float pitch)
    {
    }

    private static final List<PlayedSound> SOUNDS = new ArrayList<>();
    private static boolean capturing = false;

    /**
     * Called by {@code SoundCaptureMixin} for every positioned sound the server plays.
     */
    public static void recordSound(final ServerLevel level, final SoundEvent event, final double x, final double y, final double z, final float volume,
        final float pitch)
    {
        if (capturing)
        {
            SOUNDS.add(new PlayedSound(level, event, x, y, z, volume, pitch));
        }
    }

    /**
     * PRT-02: Domum Ornamentum blocks with materials are placed from their item (with the material data, as a player places them) by a fake
     * player, then the player steps on and lands on them. The place, step and fall sounds must be the sounds of the block's main material
     * (NeoForge's positional {@code getSoundType}), not the block's own sound: light brick with moss and with amethyst, and a timber frame
     * whose frame (main component) is deepslate and centre is oak planks.
     */
    @GameTest(maxTicks = 100)
    public void prt02_domumSoundFollowsMaterial(final GameTestHelper helper)
    {
        final com.ldtteam.domumornamentum.block.ModBlocks blocks = com.ldtteam.domumornamentum.block.ModBlocks.getInstance();
        final AllBrickBlock brick = blocks.getAllBrickBlocks().get(0);
        final TimberFrameBlock frame = blocks.getTimberFrames().get(0);

        checkMaterialSound(helper, brick, Map.of(AllBrickBlock.COMPONENTS.get(0).getId(), Blocks.MOSS_BLOCK), SoundType.MOSS, new BlockPos(1, 2, 1));
        checkMaterialSound(helper, brick, Map.of(AllBrickBlock.COMPONENTS.get(0).getId(), Blocks.AMETHYST_BLOCK), SoundType.AMETHYST, new BlockPos(4, 2, 1));
        checkMaterialSound(helper, frame,
          Map.of(TimberFrameBlock.COMPONENTS.get(0).getId(), Blocks.DEEPSLATE, TimberFrameBlock.COMPONENTS.get(1).getId(), Blocks.OAK_PLANKS),
          SoundType.DEEPSLATE, new BlockPos(1, 2, 4));
        helper.succeed();
    }

    private static void checkMaterialSound(
        final GameTestHelper helper,
        final Block block,
        final Map<Identifier, Block> components,
        final SoundType expected,
        final BlockPos rel)
    {
        final ServerLevel level = helper.getLevel();
        final String what = block.getDescriptionId() + " with " + components.values().stream().map(Block::getDescriptionId).collect(Collectors.toList());
        helper.assertTrue(block.defaultBlockState().getSoundType() != expected, what + ": block's own sound is already the expected one");

        helper.setBlock(rel.below(), Blocks.STONE);
        final BlockPos support = helper.absolutePos(rel.below());
        final BlockPos pos = support.above();

        final FakePlayer player = FakePlayer.get(level, new GameProfile(UUID.nameUUIDFromBytes("prt02".getBytes()), "prt02"));
        player.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 2.5);
        final ItemStack stack = new ItemStack(block);
        new MaterialTextureData(components).writeToItemStack(stack);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);

        // Place: BlockItem#place plays getPlaceSound with the sound type's volume and pitch.
        final List<PlayedSound> placed = capture(() -> {
            final InteractionResult result = stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
              new BlockHitResult(Vec3.atCenterOf(support).add(0, 0.5, 0), Direction.UP, support, false)));
            helper.assertTrue(result.consumesAction(), what + ": placing failed: " + result);
        });
        helper.assertTrue(level.getBlockState(pos).is(block), what + ": not placed, found " + level.getBlockState(pos));
        helper.assertTrue(level.getBlockEntity(pos) instanceof final MateriallyTexturedBlockEntity be
                            && be.getTextureData().components().equals(components),
          what + ": block entity has no / other material data");
        assertSound(helper, what + " place", placed, expected.getPlaceSound(), (expected.getVolume() + 1.0F) / 2.0F, expected.getPitch() * 0.8F);

        // Step: what walking over the block calls.
        player.setPos(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
        final List<PlayedSound> stepped = capture(() -> ((EntitySoundInvoker) player).minecoloniesGametest$playStepSound(pos, level.getBlockState(pos)));
        assertSound(helper, what + " step", stepped, expected.getStepSound(), expected.getVolume() * 0.15F, expected.getPitch());

        // Fall: what landing on the block calls (looks up the block 0.2 below the feet).
        final List<PlayedSound> fell = capture(() -> ((LivingEntitySoundInvoker) player).minecoloniesGametest$playBlockFallSound());
        assertSound(helper, what + " fall", fell, expected.getFallSound(), expected.getVolume() * 0.5F, expected.getPitch() * 0.75F);

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    // --------------------------------------------------------------------------------------------------------------------------------------
    // PRT-03 Builder requests for Domum Ornamentum blocks carry their materials
    // --------------------------------------------------------------------------------------------------------------------------------------

    /**
     * PRT-03: the builder's request for a timber frame from a blueprint (block entity data as in the medieval dark oak builder level 1:
     * plain timber frame, dark oak frame and centre) is the generic framed timber frame with the materials in the texture data component,
     * and a framed timber frame cut from two dark oak planks in the Architect's Cutter satisfies it. Before the fix the request had the
     * materials only in its block entity data, so its tooltip showed random materials and no crafted block was ever accepted.
     */
    @GameTest(maxTicks = 100)
    public void prt03_doBuilderRequestHasMaterials(final GameTestHelper helper)
    {
        final List<TimberFrameBlock> frames = com.ldtteam.domumornamentum.block.ModBlocks.getInstance().getTimberFrames();
        final TimberFrameBlock plain = frames.get(0);
        final TimberFrameBlock framed = frames.get(2);
        final Map<Identifier, Block> darkOak = Map.of(
          TimberFrameBlock.COMPONENTS.get(0).getId(), Blocks.DARK_OAK_PLANKS,
          TimberFrameBlock.COMPONENTS.get(1).getId(), Blocks.DARK_OAK_PLANKS);

        // Block entity data exactly as the blueprint stores it.
        final CompoundTag beTag = new CompoundTag();
        beTag.putString("id", "domum_ornamentum:materially_retexturable");
        final CompoundTag textureTag = new CompoundTag();
        darkOak.forEach((key, block) -> textureTag.putString(key.toString(), BuiltInRegistries.BLOCK.getKey(block).toString()));
        beTag.put("textureData", textureTag);
        final BlockEntity be = BlockEntity.loadStatic(BlockPos.ZERO, plain.defaultBlockState(), beTag, helper.getLevel().registryAccess());
        helper.assertTrue(be != null, "blueprint block entity did not load");

        // What DoBlockPlacementHandler#getRequiredItems requests for a normal (non fancy) builder.
        final ItemStack request = com.minecolonies.core.placementhandlers.DoBlockPlacementHandler.getCorrectDOItem(
          com.ldtteam.domumornamentum.util.BlockUtils.getMaterializedItemStack(be, helper.getLevel().registryAccess()), plain.defaultBlockState(), false);
        helper.assertTrue(request.is(framed.asItem()), "request is not the framed timber frame: " + request);
        helper.assertTrue(MaterialTextureData.readFromItemStack(request).components().equals(darkOak),
          "request has no / other materials in its texture data: " + MaterialTextureData.readFromItemStack(request));
        helper.assertTrue(java.util.Objects.equals(request.get(net.minecraft.core.component.DataComponents.ITEM_MODEL),
            new ItemStack(framed).get(net.minecraft.core.component.DataComponents.ITEM_MODEL)),
          "request took the plain timber frame's item model");

        // Cut two dark oak planks into a framed timber frame, as a player does.
        final ArchitectsCutterRecipe recipe = new ArchitectsCutterRecipe(BuiltInRegistries.BLOCK.getKey(framed), 4, DataComponentPatch.EMPTY);
        final SimpleContainer input = new SimpleContainer(new ItemStack(Blocks.DARK_OAK_PLANKS), new ItemStack(Blocks.DARK_OAK_PLANKS));
        final ItemStack crafted = recipe.assemble(new ArchitectsCutterRecipeInput(input));
        helper.assertTrue(crafted.is(framed.asItem()), "cutter made " + crafted);

        helper.assertTrue(new Stack(request, 9, 1).matches(crafted), "crafted framed dark oak timber frame does not satisfy the builder request");

        // Wrong materials must still be refused.
        final SimpleContainer oakInput = new SimpleContainer(new ItemStack(Blocks.OAK_PLANKS), new ItemStack(Blocks.DARK_OAK_PLANKS));
        helper.assertTrue(!new Stack(request, 9, 1).matches(recipe.assemble(new ArchitectsCutterRecipeInput(oakInput))),
          "a timber frame with an oak frame satisfies a dark oak request");
        helper.succeed();
    }

    // --------------------------------------------------------------------------------------------------------------------------------------
    // PRT-04 Racks never end up as a broken pair
    // --------------------------------------------------------------------------------------------------------------------------------------

    /**
     * PRT-04: double racks are only kept when properly paired. (1) A broken pair already in the world (an invisible half pointing at a
     * normal single rack, as built from crusher 5 of several styles) is repaired when a rack is used. (2) Pasting a blueprint row with
     * broken pairs (copied from medieval dark oak crusher 5) gives no invisible or half-paired rack, while a correct pair stays a double rack.
     */
    @GameTest(maxTicks = 100)
    public void prt04_rackPairsStayValid(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final BlockState rack = com.minecolonies.api.blocks.ModBlocks.blockRack.defaultBlockState();
        final net.minecraft.world.level.block.state.properties.EnumProperty<com.minecolonies.api.blocks.types.RackType> variant =
          com.minecolonies.core.blocks.BlockMinecoloniesRack.VARIANT;
        final net.minecraft.world.level.block.state.properties.EnumProperty<Direction> facing = com.minecolonies.core.blocks.BlockMinecoloniesRack.FACING;

        // (1) Broken pair in the world, set without shape updates: X invisible facing east at Y, Y a single rack facing south.
        final BlockPos x = helper.absolutePos(new BlockPos(1, 2, 1));
        final BlockPos y = x.east();
        level.setBlock(y, rack.setValue(variant, com.minecolonies.api.blocks.types.RackType.EMPTY).setValue(facing, Direction.SOUTH), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.setBlock(x, rack.setValue(variant, com.minecolonies.api.blocks.types.RackType.NO_RENDER).setValue(facing, Direction.EAST), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        helper.assertTrue(!com.minecolonies.core.blocks.BlockMinecoloniesRack.isValidPair(level.getBlockState(x), level.getBlockState(y)), "setup is not a broken pair");
        com.minecolonies.core.blocks.BlockMinecoloniesRack.repairConnection(level, x);
        assertRacksConsistent(helper, List.of(x, y), "after repair");

        // (2) Paste: row from crusher 5 (broken: double facing out of the row, invisible half facing a single rack) and a correct pair.
        final Blueprint blueprint = new Blueprint((short) 5, (short) 1, (short) 1, level.registryAccess());
        blueprint.addBlockState(new BlockPos(0, 0, 0), rack.setValue(variant, com.minecolonies.api.blocks.types.RackType.EMPTY_DOUBLE).setValue(facing, Direction.WEST));
        blueprint.addBlockState(new BlockPos(1, 0, 0), rack.setValue(variant, com.minecolonies.api.blocks.types.RackType.NO_RENDER).setValue(facing, Direction.EAST));
        blueprint.addBlockState(new BlockPos(2, 0, 0), rack.setValue(variant, com.minecolonies.api.blocks.types.RackType.EMPTY).setValue(facing, Direction.SOUTH));
        blueprint.addBlockState(new BlockPos(3, 0, 0), rack.setValue(variant, com.minecolonies.api.blocks.types.RackType.EMPTY_DOUBLE).setValue(facing, Direction.EAST));
        blueprint.addBlockState(new BlockPos(4, 0, 0), rack.setValue(variant, com.minecolonies.api.blocks.types.RackType.NO_RENDER).setValue(facing, Direction.WEST));
        blueprint.setCachePrimaryOffset(BlockPos.ZERO);
        final BlockPos origin = helper.absolutePos(new BlockPos(0, 2, 4));
        final CreativeStructureHandler handler = new CreativeStructureHandler(level, origin, blueprint, RotationMirror.NONE, true);
        final PlaceStructureOperation operation = new PlaceStructureOperation(new StructurePlacer(handler), null);
        int steps = 0;
        while (!operation.apply(level))
        {
            helper.assertTrue(++steps < 10_000, "pasting the racks did not finish");
        }
        final List<BlockPos> row = new ArrayList<>();
        for (int i = 0; i < 5; i++)
        {
            final BlockPos p = origin.east(i);
            helper.assertTrue(level.getBlockState(p).is(com.minecolonies.api.blocks.ModBlocks.blockRack), "no rack pasted at " + i + ": " + level.getBlockState(p));
            row.add(p);
        }
        assertRacksConsistent(helper, row, "after paste");
        helper.assertTrue(com.minecolonies.core.blocks.BlockMinecoloniesRack.isValidPair(level.getBlockState(row.get(3)), level.getBlockState(row.get(4))),
          "the correct pair is no longer a double rack: " + level.getBlockState(row.get(3)) + " / " + level.getBlockState(row.get(4)));
        helper.succeed();
    }

    // --------------------------------------------------------------------------------------------------------------------------------------
    // PRT-05 Stored blueprint paths always use forward slashes
    // --------------------------------------------------------------------------------------------------------------------------------------

    /**
     * PRT-05: the pack-relative path that placement stores in decoration controllers and huts (StructurePackMeta#getSubPath) uses '/' on
     * every OS. On Windows, packs loaded from a folder used to give back-slashed paths ("infrastructure\lane\roads\straight.blueprint"),
     * while packs in a jar gave '/'. The stored path must still resolve to the file through getNormalizedSubPath.
     */
    @GameTest(maxTicks = 100)
    public void prt05_subPathUsesForwardSlashes(final GameTestHelper helper)
    {
        try
        {
            final java.nio.file.Path root = java.nio.file.Files.createTempDirectory("prt05pack");
            final java.nio.file.Path file = root.resolve("infrastructure").resolve("lane").resolve("roads").resolve("straight.blueprint");
            java.nio.file.Files.createDirectories(file.getParent());
            java.nio.file.Files.writeString(file, "");

            final com.google.gson.JsonObject json = new com.google.gson.JsonObject();
            json.addProperty("name", "PRT-05 pack");
            json.addProperty("icon", "icon.png");
            json.add("authors", new com.google.gson.JsonArray());
            json.addProperty("desc", "");
            json.add("mods", new com.google.gson.JsonArray());
            json.addProperty("version", 1.0);
            json.addProperty("pack-format", 1);
            final com.ldtteam.structurize.storage.StructurePackMeta meta = new com.ldtteam.structurize.storage.StructurePackMeta(json, root, "test");

            final String sub = meta.getSubPath(file);
            helper.assertTrue("infrastructure/lane/roads/straight.blueprint".equals(sub), "stored sub path is not '/'-separated: " + sub);
            helper.assertTrue(java.nio.file.Files.exists(root.resolve(meta.getNormalizedSubPath(sub))),
              "stored sub path no longer resolves to the file: " + sub);
        }
        catch (final java.io.IOException e)
        {
            helper.fail("could not set up the test pack folder: " + e);
        }
        helper.succeed();
    }

    // --------------------------------------------------------------------------------------------------------------------------------------
    // PRT-06 Builder requests drop stale material keys from blueprints
    // --------------------------------------------------------------------------------------------------------------------------------------

    /**
     * PRT-06: a shingle slab stored with a stale third material key (block/acacia_planks, as in the medieval dark oak builder level 3 and
     * 159 other MDO blueprints) is requested with only the slab's two real materials, so a slab cut from brick extra and oak planks
     * satisfies it. Before the fix the request carried all three keys and no crafted slab was ever accepted.
     */
    @GameTest(maxTicks = 100)
    public void prt06_doRequestDropsStaleMaterialKeys(final GameTestHelper helper)
    {
        final Block slab = BuiltInRegistries.BLOCK.getValue(Identifier.parse("domum_ornamentum:shingle_slab"));
        final Block brickExtra = BuiltInRegistries.BLOCK.getValue(Identifier.parse("domum_ornamentum:brick_extra"));
        final Block redBrickExtra = BuiltInRegistries.BLOCK.getValue(Identifier.parse("domum_ornamentum:red_brick_extra"));
        final Map<Identifier, Block> expected = Map.of(
          com.ldtteam.domumornamentum.block.decorative.ShingleSlabBlock.COMPONENTS.get(0).getId(), brickExtra,
          com.ldtteam.domumornamentum.block.decorative.ShingleSlabBlock.COMPONENTS.get(1).getId(), Blocks.OAK_PLANKS);

        // Block entity data exactly as builder3.blueprint stores it.
        final CompoundTag beTag = new CompoundTag();
        beTag.putString("id", "domum_ornamentum:materially_retexturable");
        final CompoundTag textureTag = new CompoundTag();
        textureTag.putString("minecraft:block/acacia_planks", "domum_ornamentum:brick_extra");
        textureTag.putString("minecraft:block/dark_oak_planks", "minecraft:oak_planks");
        textureTag.putString("minecraft:block/oak_planks", "domum_ornamentum:brick_extra");
        beTag.put("textureData", textureTag);
        final BlockEntity be = BlockEntity.loadStatic(BlockPos.ZERO, slab.defaultBlockState(), beTag, helper.getLevel().registryAccess());
        helper.assertTrue(be != null, "blueprint block entity did not load");

        final ItemStack request = com.minecolonies.core.placementhandlers.DoBlockPlacementHandler.getCorrectDOItem(
          com.ldtteam.domumornamentum.util.BlockUtils.getMaterializedItemStack(be, helper.getLevel().registryAccess()), slab.defaultBlockState(), false);
        helper.assertTrue(request.is(slab.asItem()), "request is not the shingle slab: " + request);
        helper.assertTrue(MaterialTextureData.readFromItemStack(request).components().equals(expected),
          "request texture data still has stale / wrong keys: " + MaterialTextureData.readFromItemStack(request));

        // Cut brick extra + oak planks into a shingle slab, as a player does.
        final ArchitectsCutterRecipe recipe = new ArchitectsCutterRecipe(BuiltInRegistries.BLOCK.getKey(slab), 4, DataComponentPatch.EMPTY);
        final ItemStack crafted = recipe.assemble(new ArchitectsCutterRecipeInput(
          new SimpleContainer(new ItemStack(brickExtra), new ItemStack(Blocks.OAK_PLANKS))));
        helper.assertTrue(crafted.is(slab.asItem()), "cutter made " + crafted);
        helper.assertTrue(new Stack(request, 9, 1).matches(crafted),
          "crafted brick extra / oak shingle slab does not satisfy the builder request: " + MaterialTextureData.readFromItemStack(crafted));

        // Wrong materials must still be refused.
        final ItemStack wrong = recipe.assemble(new ArchitectsCutterRecipeInput(
          new SimpleContainer(new ItemStack(redBrickExtra), new ItemStack(Blocks.OAK_PLANKS))));
        helper.assertTrue(!new Stack(request, 9, 1).matches(wrong), "a red brick extra slab satisfies a brick extra request");
        helper.succeed();
    }

    /**
     * Every double rack among the positions pairs with the rack it faces, and both see each other as the other half of the inventory.
     */
    private static void assertRacksConsistent(final GameTestHelper helper, final List<BlockPos> positions, final String what)
    {
        final ServerLevel level = helper.getLevel();
        for (final BlockPos pos : positions)
        {
            final BlockState state = level.getBlockState(pos);
            if (!state.getValue(com.minecolonies.core.blocks.BlockMinecoloniesRack.VARIANT).isDoubleVariant())
            {
                continue;
            }
            final BlockPos partnerPos = pos.relative(state.getValue(com.minecolonies.core.blocks.BlockMinecoloniesRack.FACING));
            helper.assertTrue(com.minecolonies.core.blocks.BlockMinecoloniesRack.isValidPair(state, level.getBlockState(partnerPos)),
              what + ": broken pair at " + pos + ": " + state + " -> " + level.getBlockState(partnerPos));
            final com.minecolonies.core.tileentities.TileEntityRack here = (com.minecolonies.core.tileentities.TileEntityRack) level.getBlockEntity(pos);
            final com.minecolonies.core.tileentities.TileEntityRack partner = (com.minecolonies.core.tileentities.TileEntityRack) level.getBlockEntity(partnerPos);
            helper.assertTrue(here.getOtherChest() == partner && partner.getOtherChest() == here, what + ": racks at " + pos + " and " + partnerPos + " don't share the inventory");
        }
    }

    private static List<PlayedSound> capture(final Runnable action)
    {
        SOUNDS.clear();
        capturing = true;
        try
        {
            action.run();
        }
        finally
        {
            capturing = false;
        }
        final List<PlayedSound> result = new ArrayList<>(SOUNDS);
        SOUNDS.clear();
        return result;
    }

    private static void assertSound(
        final GameTestHelper helper,
        final String what,
        final List<PlayedSound> played,
        final SoundEvent event,
        final float volume,
        final float pitch)
    {
        final boolean ok = played.stream().anyMatch(s -> s.level() == helper.getLevel() && s.event().equals(event)
                                                           && Math.abs(s.volume() - volume) < 1e-4 && Math.abs(s.pitch() - pitch) < 1e-4);
        helper.assertTrue(ok, what + ": expected " + event.location() + " (volume " + volume + ", pitch " + pitch + "), played "
                                + played.stream().map(s -> s.event().location() + " v" + s.volume() + " p" + s.pitch()).toList());
    }
}

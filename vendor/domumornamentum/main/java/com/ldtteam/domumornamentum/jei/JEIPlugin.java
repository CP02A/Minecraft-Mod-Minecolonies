package com.ldtteam.domumornamentum.jei;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ldtteam.domumornamentum.DomumOrnamentum;
import com.ldtteam.domumornamentum.IDomumOrnamentumApi;
import com.ldtteam.domumornamentum.recipe.architectscutter.ArchitectsCutterRecipe;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.RecipeHolder;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import com.ldtteam.domumornamentum.block.IModBlocks;
import com.ldtteam.domumornamentum.client.screens.ArchitectsCutterScreen;
import com.ldtteam.domumornamentum.recipe.ModRecipeTypes;
import com.ldtteam.domumornamentum.util.Constants;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.registration.*;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

@JeiPlugin
public class JEIPlugin implements IModPlugin
{
    private IIngredientManager ingredientManager;

    @Nullable
    public IIngredientManager getIngredientManager()
    {
        return this.ingredientManager;
    }

    @NotNull
    @Override
    public Identifier getPluginUid()
    {
        return Constants.resLocDO(Constants.MOD_ID);
    }

    @Override
    public void registerItemSubtypes(@NotNull final ISubtypeRegistration registration)
    {
        final IModBlocks blocks = IDomumOrnamentumApi.getInstance().getBlocks();
        final MaterialSubtypeInterpreter interpreter = MaterialSubtypeInterpreter.getInstance();

        registration.registerSubtypeInterpreter(blocks.getDoor().asItem(), interpreter);
        registration.registerSubtypeInterpreter(blocks.getTrapdoor().asItem(), interpreter);
        registration.registerSubtypeInterpreter(blocks.getFancyDoor().asItem(), interpreter);
        registration.registerSubtypeInterpreter(blocks.getFancyTrapdoor().asItem(), interpreter);
        registration.registerSubtypeInterpreter(blocks.getPost().asItem(), interpreter);
        registration.registerSubtypeInterpreter(blocks.getPanel().asItem(), interpreter);
    }

    @Override
    public void registerCategories(@NotNull final IRecipeCategoryRegistration registration)
    {
        final ArchitectsCutterCategory category = new ArchitectsCutterCategory(registration.getJeiHelpers().getGuiHelper(), this);
        registration.addRecipeCategories(category);
    }

    @Override
    public void registerRecipes(@NotNull final IRecipeRegistration registration)
    {
        // FABRIC-PORT: since 1.21.2 the client has no recipe manager (recipes are not synced), so read the cutter
        // recipes bundled in this jar instead. Works the same in single player and on dedicated servers; recipes a
        // server data pack adds or changes are not shown.
        registration.addRecipes(ArchitectsCutterCategory.TYPE, loadBundledCutterRecipes());
    }

    private static List<RecipeHolder<ArchitectsCutterRecipe>> loadBundledCutterRecipes()
    {
        final List<RecipeHolder<ArchitectsCutterRecipe>> recipes = new ArrayList<>();
        final Optional<ModContainer> container = FabricLoader.getInstance().getModContainer(Constants.MOD_ID)
            .or(() -> FabricLoader.getInstance().getModContainer("minecolonies"));
        final Optional<Path> folder = container.flatMap(c -> c.findPath("data/" + Constants.MOD_ID + "/recipe"));
        if (folder.isEmpty())
        {
            DomumOrnamentum.LOGGER.warn("JEI: no bundled Architect's Cutter recipes found");
            return recipes;
        }

        final DynamicOps<JsonElement> ops = Minecraft.getInstance().level != null
            ? RegistryOps.create(JsonOps.INSTANCE, Minecraft.getInstance().level.registryAccess())
            : JsonOps.INSTANCE;
        final String cutterType = BuiltInRegistries.RECIPE_TYPE.getKey(ModRecipeTypes.ARCHITECTS_CUTTER.get()).toString();

        try (Stream<Path> files = Files.walk(folder.get()))
        {
            for (final Path file : files.filter(p -> p.toString().endsWith(".json")).sorted().toList())
            {
                try (Reader reader = Files.newBufferedReader(file))
                {
                    final JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                    if (!json.has("type") || !cutterType.equals(json.get("type").getAsString()))
                    {
                        continue;
                    }

                    final String name = folder.get().relativize(file).toString().replace('\\', '/');
                    final Identifier id = Constants.resLocDO(name.substring(0, name.length() - ".json".length()));
                    ArchitectsCutterRecipe.CODEC.codec().parse(ops, json)
                        .resultOrPartial(error -> DomumOrnamentum.LOGGER.warn("JEI: skipping cutter recipe {}: {}", id, error))
                        .ifPresent(recipe -> recipes.add(new RecipeHolder<>(ResourceKey.create(Registries.RECIPE, id), recipe)));
                }
                catch (final Exception e)
                {
                    DomumOrnamentum.LOGGER.warn("JEI: could not read cutter recipe {}", file, e);
                }
            }
        }
        catch (final IOException e)
        {
            DomumOrnamentum.LOGGER.warn("JEI: could not list bundled cutter recipes", e);
        }
        return recipes;
    }

    @Override
    public void registerRecipeCatalysts(@NotNull final IRecipeCatalystRegistration registration)
    {
        registration.addCraftingStation(
                ArchitectsCutterCategory.TYPE,
                new ItemStack(IDomumOrnamentumApi.getInstance().getBlocks().getArchitectsCutter()));
    }

    @Override
    public void registerGuiHandlers(@NotNull final IGuiHandlerRegistration registration)
    {
        registration.addGhostIngredientHandler(ArchitectsCutterScreen.class, new ArchitectsCutterGuiHandler());
    }

    @Override
    public void onRuntimeAvailable(@NotNull final IJeiRuntime jeiRuntime)
    {
        this.ingredientManager = jeiRuntime.getIngredientManager();
    }
}
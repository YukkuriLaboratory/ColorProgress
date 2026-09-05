# Minecraft 26.2 hook/mixin target notes

Verified from loom-cache sources jars (`minecraft-common-bfb32e66d2-26.2-sources.jar`,
`minecraft-clientOnly-bfb32e66d2-26.2-sources.jar`, loom 1.17.20) and Fabric API jars
(entity-events 5.0.5+06488ac19e, gametest-api 4.0.21+4a7fa0819e, data-generation-api 25.5.1+aed122aa9e,
fabric-loom 1.17.20). All names are Mojang-official as shipped; 26.2 is unobfuscated but has renames
(`ResourceLocation`→`Identifier`, `ResourceKey#location()`→`identifier()`, `InteractionResult` enum→sealed
interface, `FabricTagProvider`→`FabricTagsProvider`, `BlockEntityType.Builder` removed).

Every signature below was read verbatim from the extracted source or `javap` of the jar.

## 1. Crafting result recompute (ex-alt `slotChangedCraftingGrid`)

- Class: `net.minecraft.world.inventory.CraftingMenu`
- Signature: `protected static void slotChangedCraftingGrid(AbstractContainerMenu menu, ServerLevel level, Player player, CraftingContainer container, ResultContainer resultSlots, @Nullable RecipeHolder<CraftingRecipe> recipeHint)` (mixin descriptor erases generics: `RecipeHolder` = `Lnet/minecraft/world/item/crafting/RecipeHolder;`)
- **2x2 shares the same static**: `InventoryMenu.slotsChanged(Container)` calls `CraftingMenu.slotChangedCraftingGrid(this, level, this.owner, this.craftSlots, this.resultSlots, null)`. One mixin covers both tables.
- Recipe id at that site: inside, `level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level, recipeHint)` returns `Optional<RecipeHolder<CraftingRecipe>>`; the id is `holder.id()` where `net.minecraft.world.item.crafting.RecipeHolder` is `record RecipeHolder<T extends Recipe<?>>(ResourceKey<Recipe<?>> id, T value)` → convert with `ResourceKey.identifier()` (returns `net.minecraft.resources.Identifier`; `location()` no longer exists). Note the call is wrapped in `resultSlots.setRecipeUsed(serverPlayer, recipeHolder)` (boolean, `RecipeCraftingHolder#setRecipeUsed(ServerPlayer, RecipeHolder<?>)` default method) before assembling.
- Recipe id also retrievable later via `ResultContainer.getRecipeUsed()` → `@Nullable RecipeHolder<?>`.
- Mixin feasibility: **`@WrapOperation` (MixinExtras) on the `RecipeManager.getRecipeFor` INVOKE inside `slotChangedCraftingGrid`** returning `Optional.empty()` is the least invasive veto (result stays EMPTY, packet sync intact). Target for that INVOKE: `Lnet/minecraft/world/item/crafting/RecipeManager;getRecipeFor(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/resources/ResourceKey;)Ljava/util/Optional;` (exact overloads: `getRecipeFor(RecipeType<T>, I, Level, @Nullable ResourceKey<Recipe<?>>)` and `getRecipeFor(RecipeType<T>, I, Level, @Nullable RecipeHolder<T>)`). HEAD-cancel also possible but it skips the `ClientboundContainerSetSlotPacket` resend — you must `resultSlots.setItem(0, ItemStack.EMPTY)` + `menu.setRemoteSlot(0, EMPTY)` yourself.

## 2. Armor equip slot

- Class: `net.minecraft.world.inventory.ArmorSlot` — a **named public class** (not an anonymous subclass).
- Constructor: `ArmorSlot(Container inventory, LivingEntity owner, EquipmentSlot slot, int slotIndex, int x, int y, @Nullable Identifier emptyIcon)`; used by `InventoryMenu` at indices 5–8 (`new ArmorSlot(inventory, owner, slot, 39 - i, 8, 8 + i * 18, emptyIcon)`). Offhand is a separate anonymous `Slot` (index 45).
- `public boolean mayPlace(ItemStack itemStack)` → delegates to `LivingEntity.isEquippableInSlot(ItemStack, EquipmentSlot)` (`net.minecraft.world.entity.LivingEntity`, public).
- Also overrides `public boolean mayPickup(Player player)` (blocks pickup if `EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)`), `public boolean isActive()`, `public int getMaxStackSize()` (=1), `public void setByPlayer(ItemStack, ItemStack)` → `owner.onEquipItem(slot, previous, new)`.
- Mixin: `@Inject(method="mayPlace", at=@At("HEAD"), cancellable=true)` → `cir.setReturnValue(false)` to forbid equipping locked armor; alternatively hook `isEquippableInSlot` for global coverage.

## 3. Merchant trade result slot

- Class: `net.minecraft.world.inventory.MerchantResultSlot extends Slot`.
- Constructor: `MerchantResultSlot(Player player, Merchant merchant, MerchantContainer slots, int id, int x, int y)`.
- `public void onTake(Player player, ItemStack carried)` — this is where the offer is consumed: `slots.getActiveOffer()` → `offer.take(buyA, buyB)` → `merchant.notifyTrade(offer)` + `player.awardStat(Stats.TRADED_WITH_VILLAGER)` + xp. `checkTakeAchievements` runs first (`carried.onCraftedBy(player, removeCount)`).
- **No `mayPickup` override** — inherits `public boolean mayPickup(Player)` from `Slot` (returns `true`); `Slot.tryRemove`/`tryRemove` chains check `mayPickup && mayPlace`.
- Gate: `@Inject(method="onTake", at=@At("HEAD"), cancellable=true)` and early-return to block trade completion (nothing is consumed before this point); add `mayPlace`/pickup guarding only for UX.

## 4. EnchantmentMenu / AnvilMenu gates

- Class: `net.minecraft.world.inventory.EnchantmentMenu`
  - `public final int[] costs = new int[3]`, `public final int[] enchantClue = new int[]{-1, -1, -1}`, `public final int[] levelClue = new int[]{-1, -1, -1}` (all three are `DataSlot`-shared to the client).
  - `public void slotsChanged(Container container)` — recomputes costs via `EnchantmentHelper.getEnchantmentCost(...)`.
  - `public boolean clickMenuButton(Player player, int buttonId)` — the enchant-button handler. Vanilla rejects (returns `false`) when lapis count < `buttonId+1`, `costs[buttonId] <= 0`, or `player.experienceLevel` < requirement (unless `hasInfiniteMaterials()`). Returns `true` after applying (or when nothing to apply).
  - Mixin: `@Inject(method="clickMenuButton", at=@At("HEAD"), cancellable=true)` → `cir.setReturnValue(false)` locks the buttons.
- Class: `net.minecraft.world.inventory.AnvilMenu` — `public void createResult()` (override of `public abstract void createResult()` declared in `net.minecraft.world.inventory.ItemCombinerMenu`; note it is public, not protected). On rejection vanilla does `this.resultSlots.setItem(0, ItemStack.EMPTY); this.cost.set(0); return;`.
  - Mixin to clear output when inputs locked: `@Inject(method="createResult", at=@At("HEAD"), cancellable=true)` → set `resultSlots.setItem(0, ItemStack.EMPTY)`, `cost.set(0)`, cancel. The output slot itself is an anonymous `Slot` with `mayPlace=false` semantics; blocking `createResult` is the single choke point (also called from `setItemName(String)`).

## 5. EnderDragon / WitherBoss damage path

- `net.minecraft.world.entity.boss.enderdragon.EnderDragonPart extends Entity`: `public final boolean hurtServer(ServerLevel level, DamageSource source, float damage)` → `this.isInvulnerableToBase(source) ? false : this.parentMob.hurt(level, this, source, damage)`.
- **Fabric `ServerLivingEntityEvents.ALLOW_DAMAGE` does NOT reliably fire on the part path.** It is injected (fabric-entity-events-v1 5.0.5, `net.fabricmc.fabric.mixin.entity.event.LivingEntityMixin`, `@Inject(method="hurtServer", at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/LivingEntity;isSleeping()Z"), cancellable=true)`) into `LivingEntity.hurtServer`. The dragon reaches `LivingEntity.hurtServer` only via `EnderDragon.reallyHurt(...)` → `super.hurtServer(...)` (i.e. `EnderDragon.hurt` line 449), and only when `source.getEntity() instanceof Player || source.is(DamageTypeTags.ALWAYS_HURTS_ENDER_DRAGONS)`. Non-player/non-tag sources are silently zeroed by vanilla (damage dealt, but no health loss) and never reach `LivingEntity.hurtServer`.
- Correct mixin target (covers both part hits and direct entity damage): `net.minecraft.world.entity.boss.enderdragon.EnderDragon`
  - `public boolean hurt(ServerLevel level, EnderDragonPart part, DamageSource source, float damage)` — `EnderDragon.hurtServer(ServerLevel, DamageSource, float)` (line 463) just delegates `this.hurt(level, this.body, source, damage)`.
  - `@Inject(method="hurt", at=@At("HEAD"), cancellable=true)` → `cir.setReturnValue(false)` when the attacker's color is locked. Extra vanilla guard inside: damage is divided for non-head parts, `< 0.01F` ignored, DYING phase immune.
- `net.minecraft.world.entity.boss.wither.WitherBoss`: `public boolean hurtServer(ServerLevel level, DamageSource source, float damage)` (line 443; falls back to `super.hurtServer` at line 476) — normal `LivingEntity.hurtServer` flow, so `ALLOW_DAMAGE` **does** fire for the wither.

## 6. GameTest: mock players, menus, @GameTest attributes

- Class: `net.minecraft.gametest.framework.GameTestHelper`
  - `public Player makeMockPlayer(GameType gameType)` — anonymous `Player` subclass; **not** a `ServerPlayer`, cannot open container menus.
  - `public Player makeMockServerPlayer(GameType gameType)` — anonymous `ServerPlayer` subclass (declared return type `Player`); has **no network connection**, so `openMenu` NPEs (it calls `this.connection.send(ClientboundOpenScreenPacket)`).
  - `@Deprecated(forRemoval = true) public ServerPlayer makeMockServerPlayerInLevel()` — runs `placeNewPlayer` with an embedded `Connection`; the only mock that supports `openMenu`.
- Menu flow in a gametest (server-side): either `makeMockServerPlayerInLevel()` + `ServerPlayer.openMenu(@Nullable MenuProvider)` → `OptionalInt` (FQN `net.minecraft.server.level.ServerPlayer`, line 1318), or — simplest and connection-free — instantiate the menu directly (`new MyMenu(containerId, inventory, player)`) and call `AbstractContainerMenu.clickMenuButton(Player, int)` (see §8) directly on it. Avoid `ServerPlayer.initMenu` without a connection.
- `net.fabricmc.fabric.api.gametest.v1.GameTest` (annotation, RUNTIME, METHOD target) attributes + defaults: `environment()="minecraft:default"`, `structure()="fabric-gametest-api-v1:empty"`, `maxTicks()=20`, `setupTicks()=0`, `required()=true`, `rotation()=net.minecraft.world.level.block.Rotation.NONE`, `manualOnly()=false`, `maxAttempts()=1`, `requiredSuccesses()=1`, `skyAccess()=false`, `padding()=1`. It is `structure`, not `template`. `CustomTestMethodInvoker` also exists in the same package.
- Declaring gametests (verified in repo): separate test mod via loom `fabricApi.configureTests { createSourceSet = true; modId = "colorprogress-test"; enableGameTests = true; eula = true }`; `src/gametest/resources/fabric.mod.json` (id `colorprogress-test`) exposes `"entrypoints": { "fabric-gametest": ["net.yukulab.colorprogress.ColorProgressGameTest"] }`; the entry class is a plain class with `@GameTest`-annotated methods taking `GameTestHelper` (Kotlin works, see existing `ColorProgressGameTest.kt`).

## 7. Client menu screen registration

- Class: `net.minecraft.client.gui.screens.MenuScreens` (client-only sources).
- `public static <M extends AbstractContainerMenu, U extends Screen & MenuAccess<M>> void register(MenuType<? extends M> type, MenuScreens.ScreenConstructor<M, U> factory)` — source carries the comment "Access widened by fabric-transitive-access-wideners-v1 to accessible", callable from mod code. Throws `IllegalStateException` on duplicate registration.
- Where to run: safe in the **client entrypoint** `onInitializeClient` (it is a plain static map put; must happen before a menu of that type is opened, which entrypoint init guarantees). Consumer interface: `MenuScreens.ScreenConstructor<M, U>` (`U create(MenuType<M>, Minecraft, int containerId, Component title)`).

## 8. Clicking a container menu button

- Client: `net.minecraft.client.multiplayer.MultiPlayerGameMode.handleInventoryButtonClick(int containerId, int buttonId)` (void) — body: `this.connection.send(new ServerboundContainerButtonClickPacket(containerId, buttonId))`.
- Server entry: `net.minecraft.server.network.ServerGamePacketListenerImpl.handleContainerButtonClick(ServerboundContainerButtonClickPacket)` → invokes `menu.clickMenuButton(player, buttonId)`.
- Menu API: `net.minecraft.world.inventory.AbstractContainerMenu.clickMenuButton(Player player, int buttonId)` → `boolean` (public, overridden by `EnchantmentMenu`, `StonecutterMenu`, `LoomMenu`, etc.).

## 9. Block interaction short-circuit (BlockBehaviour / InteractionResult)

- `net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase`:
  - `public InteractionResult useItemOn(ItemStack itemStack, Level level, Player player, InteractionHand hand, BlockHitResult hitResult)` → delegates `this.getBlock().useItemOn(itemStack, this.asState(), level, hitResult.getBlockPos(), player, hand, hitResult)`.
  - `public InteractionResult useWithoutItem(Level level, Player player, BlockHitResult hitResult)` → delegates `this.getBlock().useWithoutItem(this.asState(), level, hitResult.getBlockPos(), player, hitResult)`.
- Block-level defaults on `net.minecraft.world.level.block.BlockBehaviour` (protected): `useWithoutItem(BlockState, Level, BlockPos, Player, BlockHitResult)` → `InteractionResult.PASS`; `useItemOn(ItemStack, BlockState, Level, BlockPos, Player, InteractionHand, BlockHitResult)` → `InteractionResult.TRY_WITH_EMPTY_HAND`.
- `net.minecraft.world.InteractionResult` in 26.2 is a **sealed interface**, not an enum: permits `InteractionResult.Success(SwingSource, ItemContext)` / `Fail` / `Pass` / `TryEmptyHandInteraction` (records). Constants: `SUCCESS`, `SUCCESS_SERVER`, `CONSUME` (all `Success` with `SwingSource.CLIENT/SERVER/NONE`), `FAIL`, `PASS`, `TRY_WITH_EMPTY_HAND`. Helpers: `consumesAction()`, `Success.withoutItem()`, `Success.heldItemTransformedTo(ItemStack)`. Old `sidedSuccess`/`ACCEPT`/`SUCCESS_CLIENT` constants do not exist.
- Mixin: `@Inject` HEAD cancellable on `BlockBehaviour$BlockStateBase.useWithoutItem`/`useItemOn` to short-circuit **all** blocks (class target string: `net/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase`). Return `InteractionResult.FAIL` to hard-block, `PASS` to fall through to item use; from `useItemOn` return `TRY_WITH_EMPTY_HAND` to keep the vanilla "empty-hand block interaction" fallback. Hooking only your own `Block` subclass (`useItemOn`/`useWithoutItem` overrides) affects just that block — use the `BlockStateBase` mixin for global gating.

## 10. Datagen (repo wiring + Fabric API shape)

- Entrypoint exists: `src/client/kotlin/net/yukulab/colorprogress/ColorProgressDataGenerator.kt` implements `net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint#onInitializeDataGenerator(FabricDataGenerator)`; registered under `"fabric-datagen"` in `src/main/resources/fabric.mod.json` (already wired).
- API (data-generation-api 25.5.1): `FabricDataGenerator.createPack()` → `FabricDataGenerator.Pack`; providers added via `pack.addProvider(FabricDataGenerator.Pack.Factory<T>)` or `addProvider(FabricDataGenerator.Pack.RegistryDependentFactory<T>)`. Old `FabricDataOutput` is now `net.fabricmc.fabric.api.datagen.v1.FabricPackOutput`.
- Tag providers: class is **`FabricTagsProvider`** (`FabricTagProvider` renamed): `net.fabricmc.fabric.api.datagen.v1.provider.FabricTagsProvider<T> extends net.minecraft.data.tags.TagsProvider<T>`; constructor `(FabricPackOutput, ResourceKey<? extends Registry<T>>, CompletableFuture<HolderLookup.Provider>)`; abstract `protected void addTags(HolderLookup.Provider)`; `protected TagAppender<T> builder(TagKey<T>)`. Item convenience subclass: nested `FabricTagsProvider.ItemTagsProvider` with ctor `(FabricPackOutput, CompletableFuture<HolderLookup.Provider>)` or `(FabricPackOutput, CompletableFuture<HolderLookup.Provider>, FabricTagsProvider.BlockTagsProvider)` + `copy(TagKey<Block>, TagKey<Item>)`; its `builder` returns `net.minecraft.data.tags.BlockItemTagAppender<Item>`.
- **Adding by Identifier**: vanilla `net.minecraft.data.tags.TagAppender.add(...)` only accepts `ResourceKey<T>` (`add(ResourceKey<T>)`, `add(ResourceKey<T>...)`, `addOptional(ResourceKey<T>)`, `addTag(TagKey<T>)`). There is **no** `add(Identifier)`. For a raw id use the Fabric mixin interface `net.fabricmc.fabric.api.datagen.v1.provider.FabricTagAppender` (TagAppender extends it): `getBuilder()` → `net.minecraft.tags.TagBuilder`, then `TagBuilder.addElement(Identifier)` / `addOptionalElement(Identifier)`. For registered objects prefer `BuiltInRegistries.X.getResourceKey(obj)` + `add(...)`.
- `DataGenerator`/saving: `FabricDataGenerator extends net.minecraft.data.DataGenerator$Cached`; `net.minecraft.data.DataProvider.saveStable(...)` statics still exist (they take a `CachedOutput` cache + path) — providers handle saving internally, no manual `Pack.saveStable` call needed in `onInitializeDataGenerator` beyond adding providers.
- Resource-root wiring: **no manual wiring needed.** `fabricApi { configureDataGeneration { client = true } }` in `build.gradle.kts` uses loom 1.17.20 `net.fabricmc.loom.api.fabricapi.DataGenerationSettings` whose defaults (verified via bytecode) are: `outputDirectory = <project>/src/main/generated`, `createRunConfiguration = true` (provides `runDatagen`), `createSourceSet = false`, `strictValidation = false`, **`addToResources = true`** (loom itself adds `src/main/generated` as a source-set resources dir), `client = false` (overridden to `true` here). Do NOT also add `sourceSets.main.resources.srcDir("src/main/generated")` manually — it would duplicate the dir.

## 11. Block registration 26.2 pattern

- `public abstract class net.minecraft.world.level.block.BaseEntityBlock extends Block implements EntityBlock`; subclass must implement `protected abstract MapCodec<? extends BaseEntityBlock> codec()` (on `BlockBehaviour`). `newBlockEntity` lives on the interface `net.minecraft.world.level.block.EntityBlock`: `@Nullable BlockEntity newBlockEntity(BlockPos worldPosition, BlockState blockState)` (Kotlin: return-type nullable). `BaseEntityBlock.getMenuProvider` returns the BE's `MenuProvider` automatically; `createTickerHelper(BlockEntityType<A>, BlockEntityType<E>, BlockEntityTicker<? super E>)` is available.
- Properties id requirement: `public BlockBehaviour.Properties setId(ResourceKey<Block> id)` (`net.minecraft.world.level.block.state.BlockBehaviour$Properties`). Without it, `effectiveDescriptionId()`/`effectiveDrops()` throw (`Objects.requireNonNull(this.id, "Block id not set")`). Vanilla helper (public, access-widened by fabric-transitive-access-wideners-v1): `net.minecraft.world.level.block.Blocks.register(ResourceKey<Block> id, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties)` → applies `properties.setId(id)` then `Registry.register(BuiltInRegistries.BLOCK, id, block)`. So: create the `ResourceKey` first, pass it to `setId` (or just use `Blocks.register`).
- `net.minecraft.world.level.block.entity.BlockEntityType<T>`: **no Builder in 26.2** — direct constructor `public BlockEntityType(BlockEntityType.BlockEntitySupplier<? extends T> factory, Set<Block> validBlocks)`; `@FunctionalInterface BlockEntitySupplier<T> { T create(BlockPos worldPosition, BlockState blockState); }`. Typical: `new BlockEntityType<>(MyBlockEntity::new, Set.of(MY_BLOCK))`.
- Menu provider: `net.minecraft.world.MenuProvider extends net.minecraft.world.inventory.MenuConstructor, net.fabricmc.fabric.api.menu.v1.FabricMenuProvider`; methods `Component getDisplayName()` and (from MenuConstructor) `@Nullable AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player)`.
- Container data: `net.minecraft.world.inventory.ContainerData` (`int get(int)`, `void set(int, int)`, `int getCount()`); ready impl `net.minecraft.world.inventory.SimpleContainerData(int count)` — unchanged pattern (`menu.addDataSlot(containerData)`).

## 12. ItemStack tool speed / correct-tool (locked tool ≈ bare hand)

- `net.minecraft.world.item.ItemStack` (both still exist, same names):
  - `public float getDestroySpeed(BlockState state)` → `this.getItem().getDestroySpeed(this, state)`.
  - `public boolean isCorrectToolForDrops(BlockState state)` → `this.getItem().isCorrectToolForDrops(this, state)`.
- `net.minecraft.world.item.Item`:
  - `public float getDestroySpeed(ItemStack itemStack, BlockState state)` → `Tool tool = itemStack.get(DataComponents.TOOL); return tool != null ? tool.getMiningSpeed(state) : 1.0F;`
  - `public boolean isCorrectToolForDrops(ItemStack itemStack, BlockState state)` → `Tool tool = itemStack.get(DataComponents.TOOL); return tool != null && tool.isCorrectForDrops(state);`
- Component: `net.minecraft.world.item.component.Tool` (`public float getMiningSpeed(BlockState)`, `public boolean isCorrectForDrops(BlockState)`).
- Mixin target decision: hook `ItemStack.getDestroySpeed(BlockState)`/`isCorrectToolForDrops(BlockState)` HEAD cancellable → return `1.0F` / `false` when the tool's color is locked. The mining-speed path funnels through `Player.getDestroySpeed(BlockState)` (`net.minecraft.world.entity.player.Player`, line 585 → `inventory.getSelectedItem().getDestroySpeed(state)`), so the ItemStack methods cover the survival mining loop. Mixining the `Item` overloads instead also covers direct `Item` callers but is a broader surface. Bare hand = speed `1.0F` + `isCorrectToolForDrops=false`, so exactly these two overrides reproduce hand behavior (a hand has no `DataComponents.TOOL`).

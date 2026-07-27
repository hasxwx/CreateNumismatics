package dev.ithundxr.createnumismatics.content.vendor;

import com.google.common.collect.ImmutableList;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.api.equipment.goggles.IHaveHoveringInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.ithundxr.createnumismatics.Numismatics;
import dev.ithundxr.createnumismatics.content.backend.BankAccount;
import dev.ithundxr.createnumismatics.content.backend.Coin;
import dev.ithundxr.createnumismatics.content.backend.Trusted;
import dev.ithundxr.createnumismatics.content.backend.behaviours.SliderStylePriceBehaviour;
import dev.ithundxr.createnumismatics.content.backend.trust_list.TrustListContainer;
import dev.ithundxr.createnumismatics.content.backend.trust_list.TrustListHolder;
import dev.ithundxr.createnumismatics.content.backend.trust_list.TrustListMenu;
import dev.ithundxr.createnumismatics.content.bank.CardItem;
import dev.ithundxr.createnumismatics.content.coins.CoinItem;
import dev.ithundxr.createnumismatics.content.coins.DiscreteCoinBag;
import dev.ithundxr.createnumismatics.events.VendorEvents;
import dev.ithundxr.createnumismatics.registry.*;
import dev.ithundxr.createnumismatics.registry.packets.OpenTrustListPacket;
import dev.ithundxr.createnumismatics.util.ItemUtil;
import dev.ithundxr.createnumismatics.util.TextUtils;
import dev.ithundxr.createnumismatics.util.UsernameUtils;
import dev.ithundxr.createnumismatics.util.Utils;
import io.netty.buffer.ByteBuf;
import net.createmod.catnip.codecs.stream.CatnipStreamCodecBuilders;
import net.createmod.catnip.data.Couple;
import net.createmod.catnip.lang.Lang;
import net.createmod.catnip.platform.CatnipServices;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public class VendorBlockEntity extends SmartBlockEntity implements Trusted, TrustListHolder, IHaveHoveringInformation, WorldlyContainer, MenuProvider {
    private static final ItemStack BARRIER_STACK = new ItemStack(Items.BARRIER);
    
    public final Container cardContainer = new SimpleContainer(1) {
        @Override
        public void setChanged() {
            super.setChanged();
            VendorBlockEntity.this.setChanged();
        }
    };

    public final Container sellingContainer = new SimpleContainer(1) {
        @Override
        public void setChanged() {
            super.setChanged();
            VendorBlockEntity.this.setChanged();
            correctStock();
        }
    };


    @Nullable
    protected UUID owner;
    protected final List<UUID> trustList = new ArrayList<>();
    public final TrustListContainer trustListContainer = new TrustListContainer(trustList, this::setChanged);

    protected final DiscreteCoinBag inventory = new DiscreteCoinBag();
    private boolean delayedDataSync = false;

    private SliderStylePriceBehaviour price;
    private Mode mode = Mode.SELL;
    public final NonNullList<ItemStack> items = NonNullList.withSize(9, ItemStack.EMPTY);


    public VendorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }


    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        price = new SliderStylePriceBehaviour(this, this::addCoin, this::getCoinCount);
        behaviours.add(price);
    }

    public int getCoinCount(Coin coin) {
        return this.inventory.getDiscrete(coin);
    }

    public @Nullable UUID getCardId() {
        ItemStack card = cardContainer.getItem(0);
        if (!(card.getItem() instanceof CardItem))
            return null;
        return CardItem.get(card);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries,boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (owner != null)
            tag.putUUID("Owner", owner);

        if (!inventory.isEmpty()) {
            tag.put("CoinInventory", inventory.save(new CompoundTag()));
        }

        if (!cardContainer.getItem(0).isEmpty()) {
            tag.put("Card", cardContainer.getItem(0).save(registries));
        }

        if (!getSellingItem().isEmpty()) {
            tag.put("Selling", getSellingItem().save(registries));
        }

        if (!trustListContainer.isEmpty()) {
            tag.put("TrustListInv", trustListContainer.save(new CompoundTag(), registries));
        }

        if (!items.isEmpty()) {
            tag.put("Inventory", ContainerHelper.saveAllItems(new CompoundTag(), items, registries));
        }

        tag.putInt("Mode", mode.ordinal());
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;

        inventory.clear();
        if (tag.contains("CoinInventory", Tag.TAG_COMPOUND)) {
            inventory.load(tag.getCompound("CoinInventory"));
        }

        cardContainer.setItem(0, ItemStack.parseOptional(registries, tag.getCompound("Card")));
        sellingContainer.setItem(0, ItemStack.parseOptional(registries, tag.getCompound("Selling")));

        trustListContainer.clearContent();
        trustList.clear();
        if (tag.contains("TrustListInv", Tag.TAG_COMPOUND)) {
            trustListContainer.load(tag.getCompound("TrustListInv"), registries);
        }

        items.clear();
        if (tag.contains("Inventory", Tag.TAG_COMPOUND)) {
            ContainerHelper.loadAllItems(tag.getCompound("Inventory"), items, registries);
        }

        mode = Mode.values()[tag.getInt("Mode")];
    }

    @Nullable
    private Boolean isCreativeVendorCached;

    public boolean isCreativeVendor() {
        if (isCreativeVendorCached == null)
            isCreativeVendorCached = getBlockState().getBlock() instanceof VendorBlock vendorBlock && vendorBlock.isCreativeVendor;
        return isCreativeVendorCached;
    }

    @Override
    public boolean isTrustedInternal(Player player) {
        // Dev convenience: golden boots always count as trusted. Normal owner/creative trust also
        // applies in dev now, so runClient testing matches production instead of *only* honouring boots.
        if (Utils.isDevEnv() && player != null && player.getItemBySlot(EquipmentSlot.FEET).is(Items.GOLDEN_BOOTS)) {
            return true;
        }
        if (isCreativeVendor()) {
            return player != null && player.isCreative();
        }
        return owner == null || owner.equals(player.getUUID()) || trustList.contains(player.getUUID());
    }

    public void addCoin(Coin coin, int count) {
        UUID depositAccount = getDepositAccount();
        if (depositAccount != null) {
            BankAccount account = Numismatics.BANK.getAccount(depositAccount);
            if (account != null) {
                account.deposit(coin, count);
                return;
            }
        }
        inventory.add(coin, count);
        setChanged();
    }

    @Nullable
    public UUID getDepositAccount() {
        ItemStack cardStack = cardContainer.getItem(0);
        if (cardStack.isEmpty())
            return null;
        if (!NumismaticsTags.AllItemTags.CARDS.matches(cardStack))
            return null;

        return CardItem.get(cardStack);
    }

    @Override
    public void lazyTick() {
        super.lazyTick();
        if (level == null || level.isClientSide)
            return;
        if (delayedDataSync) {
            delayedDataSync = false;
            sendData();
        }
        UUID depositAccount = getDepositAccount();
        if (depositAccount != null && !inventory.isEmpty()) {
            BankAccount account = Numismatics.BANK.getAccount(depositAccount);
            if (account != null) {
                for (Coin coin : Coin.values()) {
                    int count = inventory.getDiscrete(coin);
                    inventory.subtract(coin, count);
                    account.deposit(coin, count);
                    notifyUpdate();
                }
            }
        }
    }

    void notifyDelayedDataSync() {
        delayedDataSync = true;
    }

    @Override
    public ImmutableList<UUID> getTrustList() {
        return ImmutableList.copyOf(trustList);
    }

    @Override
    public Container getTrustListBackingContainer() {
        return trustListContainer;
    }

    @Override
    @Environment(EnvType.CLIENT)
    public boolean addToTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        ItemStack sellingStack = getSellingItem();
        if (sellingStack.isEmpty())
            return false;

        // Warning text if out of stock etc
        switch (mode) {
            case SELL -> {
                if (!hasStock()) {
                    Lang.builder(Numismatics.MOD_ID)
                        .add(Component.translatable("gui.numismatics.vendor.out_of_stock"))
                        .style(ChatFormatting.DARK_RED)
                        .forGoggles(tooltip);

                    String ownerName = UsernameUtils.INSTANCE.getName(owner, null);
                    if (ownerName != null) {
                        Lang.builder(Numismatics.MOD_ID)
                            .add(Component.translatable("gui.numismatics.vendor.generic_named", ownerName))
                            .style(ChatFormatting.DARK_RED)
                            .forGoggles(tooltip);
                    }
                }
            }
            case BUY -> {
                if (!hasSpace()) {
                    Lang.builder(Numismatics.MOD_ID)
                        .add(Component.translatable("gui.numismatics.vendor.full"))
                        .style(ChatFormatting.DARK_RED)
                        .forGoggles(tooltip);

                    String ownerName = UsernameUtils.INSTANCE.getName(owner, null);
                    if (ownerName != null) {
                        Lang.builder(Numismatics.MOD_ID)
                            .add(Component.translatable("gui.numismatics.vendor.generic_named", ownerName))
                            .style(ChatFormatting.DARK_RED)
                            .forGoggles(tooltip);
                    }
                } else if (!hasEnoughMoney()) {
                    Lang.builder(Numismatics.MOD_ID)
                        .add(Component.translatable("gui.numismatics.vendor.insufficient_funds"))
                        .style(ChatFormatting.DARK_RED)
                        .forGoggles(tooltip);

                    String ownerName = UsernameUtils.INSTANCE.getName(owner, null);
                    if (ownerName != null) {
                        Lang.builder(Numismatics.MOD_ID)
                            .add(Component.translatable("gui.numismatics.vendor.generic_named", ownerName))
                            .style(ChatFormatting.DARK_RED)
                            .forGoggles(tooltip);
                    }
                }
            }
        }

        Couple<Integer> cogsAndSpurs = Coin.COG.convert(getTotalPrice());
        int cogs = cogsAndSpurs.getFirst();
        int spurs = cogsAndSpurs.getSecond();
        MutableComponent balanceLabel = Component.translatable("block.numismatics.vendor.tooltip.price",
            TextUtils.formatInt(cogs), Coin.COG.getName(cogs), spurs);

        // Selling/Buying
        Lang.builder(Numismatics.MOD_ID)
            .add(Component.translatable(mode.getOpposite().getActionTranslationKey()))
            .forGoggles(tooltip);

        // Item
        // ...
        boolean isFirst = true;
        for (Component component : Screen.getTooltipFromItem(Minecraft.getInstance(), sellingStack)) {
            MutableComponent mutable = component.copy();
            if (isFirst) {
                isFirst = false;
                if (sellingStack.getCount() != 1) {
                    mutable.append(
                        Component.translatable("gui.numismatics.vendor.count", sellingStack.getCount())
                            .withStyle(ChatFormatting.GREEN)
                    );
                }
            }
            Lang.builder(Numismatics.MOD_ID)
                .add(mutable)
                .forGoggles(tooltip);
        }

        tooltip.add(CommonComponents.EMPTY);

        // For: ...

        Lang.builder(Numismatics.MOD_ID)
            .add(balanceLabel.withStyle(Coin.closest(getTotalPrice()).rarity.color()))
            .forGoggles(tooltip);

        for (MutableComponent component : price.getCondensedPriceBreakdown()) {
            Lang.builder(Numismatics.MOD_ID)
                .add(component)
                .forGoggles(tooltip);
        }
        return true;
    }

    @Override
    public ItemStack getIcon(boolean isPlayerSneaking) {
        return getSellingItem().isEmpty() ? BARRIER_STACK : getSellingItem();
    }

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable(isCreativeVendor() ? "block.numismatics.creative_vendor" : "block.numismatics.vendor");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int i, @NotNull Inventory inventory, @NotNull Player player) {
        if (!isTrusted(player))
            return null;
        return new VendorMenu(NumismaticsMenuTypes.VENDOR.get(), i, inventory, this);
    }

    public int getTotalPrice() {
        return price.getTotalPrice();
    }

    public int getPrice(Coin coin) {
        return price.getPrice(coin);
    }

    public void setPrice(Coin coin, int price) {
        this.price.setPrice(coin, price);
    }

    /**
     * Note: if mode == BUY, then this is actually the buying item - if someone has better names, please refactor :)
     */
    public ItemStack getSellingItem() {
        return sellingContainer.getItem(0);
    }

    /* Begin Container */

    @Override
    public int @NotNull [] getSlotsForFace(@NotNull Direction side) {
        return new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8};
    }

    @Override
    public boolean canPlaceItem(int index, @NotNull ItemStack stack) {
        return mode == Mode.SELL && matchesSellingItem(stack);
    }

    @Override
    public boolean canPlaceItemThroughFace(int index, @NotNull ItemStack itemStack, @Nullable Direction direction) {
        return canPlaceItem(index, itemStack);
    }

    @Override
    public boolean canTakeItemThroughFace(int index, @NotNull ItemStack stack, @NotNull Direction direction) {
        return mode == Mode.BUY;
    }

    @Override
    public int getContainerSize() {
        return 9;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : items) {
            if (!stack.isEmpty())
                return false;
        }
        return true;
    }

    @Override
    public @NotNull ItemStack getItem(int slot) {
        return slot >= 0 && slot < items.size() ? items.get(slot) : ItemStack.EMPTY;
    }

    @Override
    public @NotNull ItemStack removeItem(int slot, int amount) {
        ItemStack itemStack = ContainerHelper.removeItem(items, slot, amount);
        if (!itemStack.isEmpty()) {
            setChanged();
        }

        return itemStack;
    }

    @Override
    public @NotNull ItemStack removeItemNoUpdate(int slot) {
        ItemStack itemStack = items.get(slot);
        if (itemStack.isEmpty()) {
            return ItemStack.EMPTY;
        } else {
            items.set(slot, ItemStack.EMPTY);
            return itemStack;
        }
    }

    @Override
    public void setItem(int slot, @NotNull ItemStack stack) {
        items.set(slot, stack);
        if (!stack.isEmpty() && stack.getCount() > getMaxStackSize()) {
            stack.setCount(getMaxStackSize());
        }

        setChanged();
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        items.clear();
        cardContainer.clearContent();
        sellingContainer.clearContent();
        inventory.clear();
        setChanged();
    }

    /* End Container */

    @NotNull
    @Contract("_ -> new")
    private PatchedDataComponentMap cleanComponents(@NotNull DataComponentMap dataComponents) {
        PatchedDataComponentMap map = new PatchedDataComponentMap(dataComponents);
        map.remove(DataComponents.REPAIR_COST);
        return map;
    }

    public boolean matchesSellingItem(@NotNull ItemStack b) {
        ItemStack a = getSellingItem();
        if (a.isEmpty() || b.isEmpty())
            return false;

        if (!ItemStack.isSameItem(a, b))
            return false;

        DataComponentMap an = a.getComponents();
        DataComponentMap bn = b.getComponents();

		an = cleanComponents(an);
        bn = cleanComponents(bn);

        return an.equals(bn);
    }

    protected void condenseItems() {
        NonNullList<ItemStack> newItems = NonNullList.withSize(items.size(), ItemStack.EMPTY);
        for (int i = 0; i < items.size(); i++) {
            newItems.set(i, items.get(i));
        }
        items.clear();

        for (ItemStack stack : newItems) {
            ItemUtil.moveItemStackTo(stack, this, false);
        }
        notifyUpdate();
    }

    protected void correctStock() {
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = items.get(i);
            if (!matchesSellingItem(stack) && !stack.isEmpty() && level != null) {
                Containers.dropItemStack(level, getBlockPos().getX(), getBlockPos().getY()+1, getBlockPos().getZ(), stack);
                items.set(i, ItemStack.EMPTY);
            }
        }
        notifyUpdate();
    }

    public void dropContents(Level level, BlockPos pos) {
        Containers.dropContents(level, pos, this);
        Containers.dropContents(level, pos, cardContainer);
        Containers.dropContents(level, pos, sellingContainer);
        inventory.dropContents(level, pos);
    }

    /**
     * @return whether the vendor has enough stock for a sale when mode == SELL
     */
    private boolean hasStock() {
        if (isCreativeVendor())
            return true;

        for (ItemStack stack : items) {
            if (matchesSellingItem(stack) && stack.getCount() >= getSellingItem().getCount())
                return true;
        }

        return false;
    }

    /**
     * @return whether the vendor has space to accept items when mode == BUY
     */
    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    private boolean hasSpace() {
        if (isCreativeVendor())
            return true;

        ItemStack buying = getSellingItem();
        int space = 0;
        for (ItemStack stack : items) {
            if (stack.isEmpty()) {
                space += buying.getMaxStackSize();
                continue;
            }
            if (matchesSellingItem(stack) && stack.getCount() < stack.getMaxStackSize()) {
                space += stack.getMaxStackSize() - stack.getCount();
            }
        }

        return space >= buying.getCount();
    }

    /**
     * @return whether the vendor has enough money for a purchase when mode == BUY
     */
    private boolean hasEnoughMoney() {
        if (isCreativeVendor())
            return true;

        if (price.canPayOut())
            return true;

        if (getCardId() != null) {
            BankAccount account = Numismatics.BANK.getAccount(getCardId());
            return account != null && account.isAuthorized(owner) && account.getBalance() >= price.getTotalPrice();
        }
        return false;
    }

    public void tryTransaction(Player player, InteractionHand hand) {
        tryTransaction(player, hand, false);
    }

    /**
     * @param bulk if true, trade as many units as possible in one interaction (a full held stack of the
     *             item when selling to the vendor, or a full hand's worth of the item when buying from it),
     *             limited by stock, space, held money and available funds. If false, a single unit trade.
     */
    public void tryTransaction(Player player, InteractionHand hand, boolean bulk) {
        switch (mode) {
            case SELL -> trySellTo(player, hand, bulk);
            case BUY -> tryBuyFrom(player, hand, bulk);
        }
    }

    /**
     * Vendor SELL mode: the player buys items from the vendor.
     * <p>
     * Payment is made with coins held in {@code hand} (which are broken down as needed, with change
     * returned to the player's inventory) or with a bound bank card. When {@code bulk} is set the player
     * buys as many units as one hand can hold ({@link ItemStack#getMaxStackSize()}), capped by how much of
     * the held money can afford and by the vendor's stock (a creative vendor has unlimited stock).
     */
    private void trySellTo(Player player, InteractionHand hand, boolean bulk) {
        if (level == null) return;
        // condense stock
        // (try to) charge cost
        // dispense stock
        ItemStack selling = getSellingItem();
        if (selling.isEmpty())
            return;

        condenseItems();

        int unitCount = Math.max(1, selling.getCount());
        int unitPrice = getTotalPrice();

        // how many units we are willing to buy this interaction (a full hand of the item when bulk)
        int maxByStack = bulk ? Math.max(1, selling.getMaxStackSize() / unitCount) : 1;
        // ... capped by stock (creative vendors are unlimited)
        int maxByStock = isCreativeVendor() ? maxByStack : countMatchingStock() / unitCount;
        int desired = Math.min(maxByStack, maxByStock);

        if (desired <= 0) {
            notifyOutOfStock(player);
            return;
        }

        ItemStack handStack = player.getItemInHand(hand);
        VendorTransaction.PaymentMethod method;
        UUID accountId = null;
        int trades;

        if (NumismaticsTags.AllItemTags.CARDS.matches(handStack)) {
            method = VendorTransaction.PaymentMethod.CARD;
            UUID id = CardItem.isBound(handStack) ? CardItem.get(handStack) : null;
            BankAccount account = id == null ? null : Numismatics.BANK.getAccount(id);
            if (account == null || !account.isAuthorized(player)) {
                notifyInsufficientFunds(player);
                return;
            }
            accountId = id;
            trades = unitPrice <= 0 ? desired : Math.min(desired, account.getBalance() / unitPrice);
            if (trades <= 0) {
                notifyInsufficientFunds(player);
                return;
            }
            if (unitPrice > 0 && !account.deduct(trades * unitPrice)) {
                notifyInsufficientFunds(player);
                return;
            }
            if (!isCreativeVendor())
                depositPriceToSelf(trades);
        } else if (handStack.getItem() instanceof CoinItem coinItem) {
            method = VendorTransaction.PaymentMethod.COINS;
            int coinValue = coinItem.coin.value;
            int handValue = handStack.getCount() * coinValue;
            trades = unitPrice <= 0 ? desired : Math.min(desired, handValue / unitPrice);
            if (trades <= 0) {
                notifyInsufficientFunds(player);
                return;
            }
            int totalCost = trades * unitPrice;
            // consume the fewest coins from hand that cover the cost, then refund the change
            int coinsToConsume = coinValue <= 0 ? 0
                : Math.min(handStack.getCount(), (totalCost + coinValue - 1) / coinValue);
            int consumedValue = coinsToConsume * coinValue;
            handStack.shrink(coinsToConsume);
            player.setItemInHand(hand, handStack);
            int change = consumedValue - totalCost;
            if (change > 0)
                giveCoins(player, change);
            if (!isCreativeVendor())
                depositPriceToSelf(trades);
        } else {
            // not holding money
            notifyInsufficientFunds(player);
            return;
        }

        // dispense the goods
        if (!isCreativeVendor())
            removeStock(unitCount * trades);
        ItemStack output = selling.copyWithCount(unitCount * trades);
        ItemUtil.givePlayerItem(player, output);
        giveSellingAdvancements(player);

        level.playSound(null, getBlockPos(), SoundEvents.ARROW_HIT_PLAYER, SoundSource.BLOCKS, 0.5f, 1.0f);
        notifyUpdate();
        fireTransactionEvent(player, true, selling, unitCount, trades, unitPrice, method, accountId);
    }

    private void giveSellingAdvancements(Player player) {
        ItemStack selling = getSellingItem();

        if (selling.getItem() instanceof CoinItem coin) {
            NumismaticsAdvancements.MONEY_LAUNDERING.awardTo(player);

            int soldValue = coin.coin.toSpurs(selling.getCount());
            int paidValue = price.getTotalPrice();

            if (soldValue > paidValue) {
                NumismaticsAdvancements.IS_THIS_LEGAL.awardTo(player);
            } else if (soldValue < paidValue) {
                NumismaticsAdvancements.QUESTIONABLE_INVESTMENT.awardTo(player);
            }
        }
    }

    /**
     * Vendor BUY mode: the player sells items to the vendor.
     * <p>
     * When {@code bulk} is set, every matching item in the held stack is sold in as many unit-trades as
     * the vendor can accept (limited by its storage space) and afford (limited by its coin inventory or
     * bound account; a creative vendor is unlimited). The proceeds are paid to the player as loose coins,
     * unless the player holds a bound bank card in their off-hand, in which case the balance is deposited
     * onto that card's account instead.
     */
    private void tryBuyFrom(Player player, InteractionHand hand, boolean bulk) {
        if (level == null) return;
        ItemStack buying = getSellingItem();
        if (buying.isEmpty())
            return;

        ItemStack handStack = player.getItemInHand(hand);

        if (handStack.isEmpty()) {
            player.displayClientMessage(Component.translatable("gui.numismatics.vendor.no_item_in_hand")
                .withStyle(ChatFormatting.DARK_RED), true);
            level.playSound(null, getBlockPos(), AllSoundEvents.DENY.getMainEvent(), SoundSource.BLOCKS, 0.5f, 1.0f);
            return;
        }

        // check if the held item matches our filter
        if (!matchesSellingItem(handStack)) {
            player.displayClientMessage(Component.translatable("gui.numismatics.vendor.incorrect_item")
                .withStyle(ChatFormatting.DARK_RED), true);
            level.playSound(null, getBlockPos(), AllSoundEvents.DENY.getMainEvent(), SoundSource.BLOCKS, 0.5f, 1.0f);
            return;
        }

        int unitCount = Math.max(1, buying.getCount());
        int unitPrice = getTotalPrice();

        if (handStack.getCount() < unitCount) {
            player.displayClientMessage(Component.translatable("gui.numismatics.vendor.too_few_items")
                .withStyle(ChatFormatting.DARK_RED), true);
            level.playSound(null, getBlockPos(), AllSoundEvents.DENY.getMainEvent(), SoundSource.BLOCKS, 0.5f, 1.0f);
            return;
        }

        // how many unit-trades the player is offering
        int maxByHand = bulk ? handStack.getCount() / unitCount : 1;
        // ... capped by the vendor's free space (creative vendors are unlimited)
        int maxBySpace = isCreativeVendor() ? maxByHand : totalSpaceForBuying() / unitCount;
        int desired = Math.min(maxByHand, maxBySpace);

        if (desired <= 0) {
            notifyFull(player);
            return;
        }

        // work out how much the vendor can afford to pay out
        UUID vendorAccountId = getDepositAccount();
        BankAccount vendorAccount = vendorAccountId == null ? null : Numismatics.BANK.getAccount(vendorAccountId);
        int affordable;
        if (isCreativeVendor()) {
            affordable = desired;
        } else if (vendorAccountId != null) {
            // vendor pays from its bound account (loose coins are swept into it every tick)
            affordable = (vendorAccount == null || !vendorAccount.isAuthorized(owner)) ? 0
                : unitPrice <= 0 ? desired : Math.min(desired, vendorAccount.getBalance() / unitPrice);
        } else {
            // vendor pays from its own coin inventory, in the configured denominations
            int coinTrades = desired;
            for (Coin coin : Coin.values()) {
                int p = getPrice(coin);
                if (p > 0)
                    coinTrades = Math.min(coinTrades, getCoinCount(coin) / p);
            }
            affordable = coinTrades;
        }

        int trades = Math.min(desired, affordable);
        if (trades <= 0) {
            notifyInsufficientFundsNamed(player);
            return;
        }

        // deduct the payout from the vendor
        if (!isCreativeVendor()) {
            if (vendorAccountId != null) {
                if (unitPrice > 0 && (vendorAccount == null || !vendorAccount.deduct(trades * unitPrice))) {
                    notifyInsufficientFundsNamed(player);
                    return;
                }
            } else {
                for (int i = 0; i < trades; i++)
                    price.deductFromSelf(false);
            }
        }

        // take the goods from the player and store them
        int totalItems = unitCount * trades;
        handStack.shrink(totalItems);
        player.setItemInHand(hand, handStack);
        addBoughtItem(buying.copyWithCount(totalItems));

        // pay the player: off-hand card deposits the balance, otherwise hand out loose coins
        VendorTransaction.PaymentMethod method = VendorTransaction.PaymentMethod.COINS;
        UUID payoutAccountId = null;
        ItemStack offhand = player.getOffhandItem();
        UUID offhandCardAccount = (hand == InteractionHand.MAIN_HAND
            && NumismaticsTags.AllItemTags.CARDS.matches(offhand) && CardItem.isBound(offhand))
            ? CardItem.get(offhand) : null;
        // getAccount(uuid) returns null when the account doesn't exist yet (e.g. a freshly bound card whose
        // owner has never opened an account), so create-if-missing to actually receive the deposit.
        BankAccount offhandAccount = offhandCardAccount == null ? null
            : Numismatics.BANK.getOrCreateAccount(offhandCardAccount, BankAccount.Type.PLAYER);
        if (offhandAccount != null) {
            offhandAccount.deposit(trades * unitPrice);
            method = VendorTransaction.PaymentMethod.CARD;
            payoutAccountId = offhandCardAccount;
        } else {
            for (int i = 0; i < trades; i++)
                price.pay(player);
        }

        level.playSound(null, getBlockPos(), SoundEvents.ARROW_HIT_PLAYER, SoundSource.BLOCKS, 0.5f, 1.0f);
        notifyUpdate();
        fireTransactionEvent(player, false, buying, unitCount, trades, unitPrice, method, payoutAccountId);
    }

    private void addBoughtItem(ItemStack stack) {
        if (!matchesSellingItem(stack)) return;
        if (isCreativeVendor()) return;

        for (int i = 0; i < items.size(); i++) {
            ItemStack item = items.get(i);
            if (item.isEmpty() || matchesSellingItem(item)) {
                if (item.getCount() + stack.getCount() <= item.getMaxStackSize()) {
                    items.set(i, getSellingItem().copyWithCount(item.getCount() + stack.getCount()));
                    return;
                } else {
                    int diff = item.getMaxStackSize() - item.getCount();
                    items.set(i, getSellingItem().copyWithCount(item.getMaxStackSize()));
                    stack.shrink(diff);
                }
            }

            if (stack.isEmpty())
                break;
        }
        notifyUpdate();
    }

    /* Begin bulk / change-making helpers */

    /**
     * @return the total number of stored items matching the selling item (SELL mode stock)
     */
    private int countMatchingStock() {
        int count = 0;
        for (ItemStack stack : items) {
            if (matchesSellingItem(stack))
                count += stack.getCount();
        }
        return count;
    }

    /**
     * Remove up to {@code amount} matching items from storage.
     * @return the number actually removed
     */
    private int removeStock(int amount) {
        int remaining = amount;
        for (int i = 0; i < items.size() && remaining > 0; i++) {
            ItemStack stack = items.get(i);
            if (matchesSellingItem(stack)) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
                if (stack.isEmpty())
                    items.set(i, ItemStack.EMPTY);
            }
        }
        return amount - remaining;
    }

    /**
     * @return the total number of additional items the vendor can store for the buying item (BUY mode space)
     */
    private int totalSpaceForBuying() {
        ItemStack buying = getSellingItem();
        int space = 0;
        for (ItemStack stack : items) {
            if (stack.isEmpty()) {
                space += buying.getMaxStackSize();
            } else if (matchesSellingItem(stack) && stack.getCount() < stack.getMaxStackSize()) {
                space += stack.getMaxStackSize() - stack.getCount();
            }
        }
        return space;
    }

    /**
     * Give {@code spurs} worth of coins to the player (used to return change), largest denominations first.
     */
    private void giveCoins(Player player, int spurs) {
        for (Map.Entry<Coin, Integer> entry : Coin.coinsForSpurs(spurs).entrySet()) {
            int count = entry.getValue();
            while (count > 0) {
                int give = Math.min(count, 64);
                count -= give;
                ItemUtil.givePlayerItem(player, entry.getKey().asStack(give));
            }
        }
    }

    /**
     * Add the configured price {@code times} over to the vendor's own funds (coin inventory or bound account).
     */
    private void depositPriceToSelf(int times) {
        if (times <= 0)
            return;
        for (Coin coin : Coin.values()) {
            int count = getPrice(coin);
            if (count > 0)
                addCoin(coin, count * times);
        }
    }

    private void fireTransactionEvent(Player player, boolean playerBuying, ItemStack unitItem, int unitCount,
                                      int transactionCount, int unitPrice, VendorTransaction.PaymentMethod method,
                                      @Nullable UUID accountId) {
        if (transactionCount <= 0)
            return;
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
            VendorEvents.onVendorTransaction(new VendorTransaction(
                serverLevel, getBlockPos(), owner, isCreativeVendor(), serverPlayer,
                playerBuying, unitItem.copyWithCount(unitCount), unitCount, transactionCount, unitPrice, method, accountId));
        }
    }

    private void notifyInsufficientFunds(Player player) {
        if (level == null) return;
        player.displayClientMessage(Component.translatable("gui.numismatics.vendor.insufficient_funds")
            .withStyle(ChatFormatting.DARK_RED), true);
        level.playSound(null, getBlockPos(), AllSoundEvents.DENY.getMainEvent(), SoundSource.BLOCKS, 0.5f, 1.0f);
    }

    private void notifyInsufficientFundsNamed(Player player) {
        if (level == null) return;
        String ownerName = UsernameUtils.INSTANCE.getName(owner, null);
        if (ownerName != null) {
            player.displayClientMessage(Component.translatable("gui.numismatics.vendor.insufficient_funds.named", ownerName)
                .withStyle(ChatFormatting.DARK_RED), true);
        } else {
            player.displayClientMessage(Component.translatable("gui.numismatics.vendor.insufficient_funds")
                .withStyle(ChatFormatting.DARK_RED), true);
        }
        level.playSound(null, getBlockPos(), AllSoundEvents.DENY.getMainEvent(), SoundSource.BLOCKS, 0.5f, 1.0f);
    }

    private void notifyOutOfStock(Player player) {
        if (level == null) return;
        String ownerName = UsernameUtils.INSTANCE.getName(owner, null);
        if (ownerName != null) {
            player.displayClientMessage(Component.translatable("gui.numismatics.vendor.out_of_stock.named", ownerName)
                .withStyle(ChatFormatting.DARK_RED), true);
        } else {
            player.displayClientMessage(Component.translatable("gui.numismatics.vendor.out_of_stock")
                .withStyle(ChatFormatting.DARK_RED), true);
        }
        level.playSound(null, getBlockPos(), AllSoundEvents.DENY.getMainEvent(), SoundSource.BLOCKS, 0.5f, 1.0f);
    }

    private void notifyFull(Player player) {
        if (level == null) return;
        String ownerName = UsernameUtils.INSTANCE.getName(owner, null);
        if (ownerName != null) {
            player.displayClientMessage(Component.translatable("gui.numismatics.vendor.full.named", ownerName)
                .withStyle(ChatFormatting.DARK_RED), true);
        } else {
            player.displayClientMessage(Component.translatable("gui.numismatics.vendor.full")
                .withStyle(ChatFormatting.DARK_RED), true);
        }
        level.playSound(null, getBlockPos(), AllSoundEvents.DENY.getMainEvent(), SoundSource.BLOCKS, 0.5f, 1.0f);
    }

    /* End bulk / change-making helpers */

    @Override
    public void openTrustListMenu(ServerPlayer player) {
        TrustListMenu.openMenu(this, player, isCreativeVendor()
            ? NumismaticsBlocks.CREATIVE_VENDOR.asStack()
            : NumismaticsBlocks.VENDOR.asStack());
    }

    @Environment(EnvType.CLIENT)
    public void openTrustList() {
        if (level == null || !level.isClientSide)
            return;
        CatnipServices.NETWORK.sendToServer(new OpenTrustListPacket<>(getBlockPos()));
    }

    public Mode getMode() {
        return mode;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
        if (level != null && !level.isClientSide)
            setChanged();
    }

    public enum Mode {
        SELL,
        BUY
        ;
        
        public static final StreamCodec<ByteBuf, Mode> STREAM_CODEC = CatnipStreamCodecBuilders.ofEnum(Mode.class);

        public static List<Component> getComponents() {
            return ImmutableList.copyOf(
                Arrays.stream(values())
                    .map(Mode::getTranslationKey)
                    .map(Component::translatable)
                    .iterator()
            );
        }

        public String getTranslationKey() {
            return "gui.numismatics.vendor.mode." + name().toLowerCase(Locale.ROOT);
        }

        public String getActionTranslationKey() {
            return getTranslationKey() + ".action";
        }

        public Mode getOpposite() {
            return switch (this) {
                case SELL -> BUY;
                case BUY -> SELL;
            };
        }
    }
}
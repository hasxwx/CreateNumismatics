package dev.ithundxr.createnumismatics.content.vendor;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Immutable summary of a single completed vendor interaction.
 * <p>
 * A single right-click can perform more than one unit-transaction (e.g. a bulk "sell everything in hand"
 * click may run dozens of individual trades), so {@link #transactionCount} records how many unit-trades
 * actually happened while {@link #unitCount}/{@link #unitPriceSpurs} describe a single one of them.
 * <p>
 * Fired to listeners through {@link dev.ithundxr.createnumismatics.events.VendorEvents#onVendorTransaction}.
 */
public record VendorTransaction(
    ServerLevel level,
    BlockPos pos,
    @Nullable UUID owner,
    boolean creativeVendor,
    ServerPlayer player,
    /** {@code true} if the player bought items from the vendor, {@code false} if the player sold items to it. */
    boolean playerBuying,
    /** A copy of the traded item, its count set to {@link #unitCount}. */
    ItemStack unitStack,
    /** Number of items moved per single trade. */
    int unitCount,
    /** Number of individual trades performed by this interaction (>= 1). */
    int transactionCount,
    /** Price of a single trade, expressed in spurs. */
    int unitPriceSpurs,
    PaymentMethod paymentMethod,
    /** Bank account involved (payer's or payee's), if the money moved through a card/account; otherwise {@code null}. */
    @Nullable UUID accountId
) {
    /** Total number of items moved across all trades in this interaction. */
    public int totalItems() {
        return unitCount * transactionCount;
    }

    /** Total money moved across all trades in this interaction, in spurs. */
    public int totalPriceSpurs() {
        return unitPriceSpurs * transactionCount;
    }

    public enum PaymentMethod {
        /** Physical coins (buyer may have received change; seller received loose coins). */
        COINS,
        /** A bound bank card / account (in-hand card payment, vendor account, or off-hand deposit card). */
        CARD
    }
}

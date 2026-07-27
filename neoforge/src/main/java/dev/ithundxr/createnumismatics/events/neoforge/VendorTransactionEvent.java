package dev.ithundxr.createnumismatics.events.neoforge;

import dev.ithundxr.createnumismatics.content.vendor.VendorTransaction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Posted on {@code NeoForge.EVENT_BUS} right after a vendor (or creative vendor) trade completes on the server.
 * <p>
 * This is an informational, non-cancellable event; it fires once per interaction and reports how many
 * individual trades happened, the item and its per-trade quantity, and the money that changed hands.
 * <p>
 * Example KubeJS listener:
 * <pre>{@code
 * NativeEvents.onEvent('dev.ithundxr.createnumismatics.events.neoforge.VendorTransactionEvent', event => {
 *     let e = event.event // the java event
 *     console.info(`${e.player.username} ${e.playerBuying ? 'bought' : 'sold'} ${e.totalItems}x`
 *         + ` in ${e.transactionCount} trade(s) for ${e.totalPriceSpurs} spurs`)
 * })
 * }</pre>
 */
public class VendorTransactionEvent extends Event {
    private final VendorTransaction transaction;

    public VendorTransactionEvent(VendorTransaction transaction) {
        this.transaction = transaction;
    }

    public VendorTransaction getTransaction() {
        return transaction;
    }

    public ServerPlayer getPlayer() {
        return transaction.player();
    }

    public BlockPos getPos() {
        return transaction.pos();
    }

    /** {@code true} if the player bought from the vendor, {@code false} if the player sold to it. */
    public boolean isPlayerBuying() {
        return transaction.playerBuying();
    }

    public boolean isCreativeVendor() {
        return transaction.creativeVendor();
    }

    @Nullable
    public UUID getOwner() {
        return transaction.owner();
    }

    /** A copy of the traded item with its count set to the per-trade quantity. */
    public ItemStack getUnitStack() {
        return transaction.unitStack();
    }

    /** Items moved per single trade. */
    public int getUnitCount() {
        return transaction.unitCount();
    }

    /** Number of individual trades performed by this interaction (>= 1). */
    public int getTransactionCount() {
        return transaction.transactionCount();
    }

    /** Total items moved across all trades. */
    public int getTotalItems() {
        return transaction.totalItems();
    }

    /** Price of a single trade, in spurs. */
    public int getUnitPriceSpurs() {
        return transaction.unitPriceSpurs();
    }

    /** Total money moved across all trades, in spurs. */
    public int getTotalPriceSpurs() {
        return transaction.totalPriceSpurs();
    }

    public VendorTransaction.PaymentMethod getPaymentMethod() {
        return transaction.paymentMethod();
    }

    /** Bank account involved (if the money moved through a card/account), otherwise {@code null}. */
    @Nullable
    public UUID getAccountId() {
        return transaction.accountId();
    }
}

package dev.ithundxr.createnumismatics.events.neoforge;

import dev.ithundxr.createnumismatics.content.vendor.VendorTransaction;
import net.neoforged.neoforge.common.NeoForge;

/**
 * NeoForge implementation of {@link dev.ithundxr.createnumismatics.events.VendorEvents}.
 */
public class VendorEventsImpl {
    public static void onVendorTransaction(VendorTransaction transaction) {
        NeoForge.EVENT_BUS.post(new VendorTransactionEvent(transaction));
    }
}

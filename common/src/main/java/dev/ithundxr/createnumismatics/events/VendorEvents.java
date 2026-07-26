package dev.ithundxr.createnumismatics.events;

import dev.architectury.injectables.annotations.ExpectPlatform;
import dev.ithundxr.createnumismatics.content.vendor.VendorTransaction;

/**
 * Loader-agnostic entry point for broadcasting vendor transactions to other mods / scripts.
 * <p>
 * On NeoForge this posts a {@code VendorTransactionEvent} to {@code NeoForge.EVENT_BUS}, which can be
 * listened to from Java or KubeJS. Always call this on the logical server.
 */
public class VendorEvents {
    @ExpectPlatform
    public static void onVendorTransaction(VendorTransaction transaction) {
        throw new AssertionError();
    }
}

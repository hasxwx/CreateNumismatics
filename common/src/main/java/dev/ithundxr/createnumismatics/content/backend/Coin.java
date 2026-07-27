package dev.ithundxr.createnumismatics.content.backend;

import com.google.common.collect.ImmutableList;
import com.mojang.serialization.Codec;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.gui.AllIcons;
import dev.ithundxr.createnumismatics.registry.NumismaticsIcons;
import dev.ithundxr.createnumismatics.registry.NumismaticsItems;
import dev.ithundxr.createnumismatics.util.TextUtils;
import io.netty.buffer.ByteBuf;
import net.createmod.catnip.codecs.stream.CatnipStreamCodecBuilders;
import net.createmod.catnip.data.Couple;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static dev.ithundxr.createnumismatics.registry.NumismaticsIcons.*;

/*
Octal currency: every coin is worth 8x the previous one.
8 spurs = 1 bevel, 8 bevels = 1 sprocket, 8 sprockets = 1 cog, 8 cogs = 1 crown, 8 crowns = 1 sun
 */
public enum Coin implements INamedIconOptions {
    SPUR(1, Rarity.COMMON, I_COIN_SPUR, "\uF011"),
    BEVEL(8, Rarity.COMMON, I_COIN_BEVEL, "\uF012"), // 8 spurs
    SPROCKET(64, Rarity.COMMON, I_COIN_SPROCKET, "\uF013"), // 8 bevels
    COG(512, Rarity.UNCOMMON, I_COIN_COG, "\uF014"), // 8 sprockets
    CROWN(4096, Rarity.RARE, I_COIN_CROWN, "\uF015"), // 8 cogs
    SUN(32768, Rarity.EPIC, I_COIN_SUN, "\uF016") // 8 crowns
    ;
    
    public static final StreamCodec<ByteBuf, Coin> STREAM_CODEC = CatnipStreamCodecBuilders.ofEnum(Coin.class);

    public final int value; // in terms of spurs
    public final Rarity rarity;
    public final NumismaticsIcons icon;
    public final String fontChar;

    Coin(int value, Rarity rarity, NumismaticsIcons icon, String fontChar) {
        this.value = value;
        this.rarity = rarity;
        this.icon = icon;
        this.icon.setCoin();
        this.fontChar = fontChar;
    }

    public static List<Component> labeledComponents() {
        Component[] tmp = new Component[values().length];
        for (Coin coin : values()) {
            tmp[coin.ordinal()] = Component.literal(coin.fontChar + " "
                + Component.translatable(coin.getTranslationKey()).getString());
        }
        return ImmutableList.copyOf(tmp);
    }

    /**
     * Convert this coin to spurs
     * @param amount Number of this coin
     * @return Number of spurs
     */
    public int toSpurs(int amount) {
        return amount * value;
    }

    /**
     * Convert spurs to this coin
     * @param amount Number of spurs
     * @return Couple of (amount of this coin, remainder of spurs)
     */
    public Couple<Integer> convert(int amount) {
        if (this == SPUR) return Couple.create(amount, 0);
        int remainder = amount % value;
        int converted = (amount - remainder) / value;
        return Couple.create(converted, remainder);
    }

    public String getName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String getTranslatedName() {
        return Component.translatable(getTranslationKey()).getString().toLowerCase(Locale.ROOT);
    }

    public String getTranslatedNamePlural() {
        return Component.translatable(getTranslationKey() + ".plural").getString().toLowerCase(Locale.ROOT);
    }

    public String getName(int amount) {
        // Use a dedicated plural translation key instead of blindly appending "s",
        // which only made sense for English and produced e.g. "푼s" in other languages.
        return amount != 1 ? getTranslatedNamePlural() : getTranslatedName();
    }

    public String getDisplayName() {
        return TextUtils.titleCaseConversion(getName());
    }

    @Override
    public AllIcons getIcon() {
        return icon;
    }

    @Override
    public String getTranslationKey() {
        return "item.numismatics." + getName();
    }

    public Coin getDescription() {
        return switch (this) {
            case SPUR, BEVEL, SPROCKET -> SPUR;
            case COG, CROWN, SUN -> COG;
        };
    }

    public ItemStack asStack() {
        return asStack(1);
    }

    public ItemStack asStack(int amount) {
        return NumismaticsItems.getCoin(this).asStack(amount);
    }

    public static Coin closest(int value) {
        Coin closest = Coin.SPUR;

        for (Coin coin : values()) {
            if (Math.abs(coin.value - value) <= Math.abs(closest.value - value))
                closest = coin;
        }
        return closest;
    }

    /**
     * All coins ordered from the highest denomination to the lowest.
     */
    public static List<Coin> valuesHighToLow() {
        return Arrays.stream(values())
            .sorted(Comparator.comparingInt((Coin c) -> c.value).reversed())
            .toList();
    }

    /**
     * Greedily break a spur amount into the fewest possible coins (largest denominations first).
     * @param spurs a non-negative spur amount
     * @return a map of coin -> count whose total value equals {@code spurs} (empty map for 0)
     */
    public static Map<Coin, Integer> coinsForSpurs(int spurs) {
        EnumMap<Coin, Integer> out = new EnumMap<>(Coin.class);
        int remaining = Math.max(0, spurs);
        for (Coin coin : valuesHighToLow()) {
            int count = remaining / coin.value;
            if (count > 0) {
                out.put(coin, count);
                remaining -= count * coin.value;
            }
        }
        return out;
    }
}

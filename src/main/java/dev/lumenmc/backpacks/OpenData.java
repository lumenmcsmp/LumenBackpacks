package dev.lumenmc.backpacks;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

/**
 * What the client needs to build the backpack screen.
 *
 * @param rows        storage rows shown
 * @param powerSlot   whether the power slot exists
 * @param toolSlot    whether the tool slot exists
 * @param lockedSlot  inventory slot holding this very backpack (it cannot be touched while open), or -1 when worn
 * @param worn        the backpack is worn (so the screen offers "take off"), not carried
 * @param skin        the skin shown now
 * @param name        the custom name ("" when none)
 */
public record OpenData(int rows, boolean powerSlot, boolean toolSlot, int lockedSlot, boolean worn, Identifier skin, String name) {
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenData> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpenData::rows,
            ByteBufCodecs.BOOL, OpenData::powerSlot,
            ByteBufCodecs.BOOL, OpenData::toolSlot,
            ByteBufCodecs.VAR_INT, OpenData::lockedSlot,
            ByteBufCodecs.BOOL, OpenData::worn,
            Identifier.STREAM_CODEC, OpenData::skin,
            ByteBufCodecs.STRING_UTF8, OpenData::name,
            OpenData::new);

    public int storageSlots() {
        return rows * BackpackLayout.COLUMNS;
    }
}

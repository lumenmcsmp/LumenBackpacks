package dev.lumenmc.backpacks.power;

import dev.lumenmc.backpacks.BackpackData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * The persistent state of one power, stored on the backpack stack (custom_data key {@code lumenbackpacks_state}, one sub-tag per power id).
 * Every setter writes straight to the stack, so the state survives restarts and moves with the backpack.
 */
public final class PowerState {
    private final ItemStack backpack;
    private final String key;

    public PowerState(ItemStack backpack, Identifier powerId) {
        this.backpack = backpack;
        this.key = powerId.toString();
    }

    private CompoundTag mine() {
        return BackpackData.powerState(backpack).getCompoundOrEmpty(key);
    }

    private void store(CompoundTag mine) {
        if (backpack.isEmpty()) return; // backpack already gone (power stopping after take-off): nothing to save
        CompoundTag all = BackpackData.powerState(backpack);
        if (mine.isEmpty()) all.remove(key);
        else all.put(key, mine);
        BackpackData.setPowerState(backpack, all);
    }

    public int getInt(String name, int def) {
        return mine().getIntOr(name, def);
    }

    public void setInt(String name, int value) {
        CompoundTag t = mine();
        t.putInt(name, value);
        store(t);
    }

    public long getLong(String name, long def) {
        return mine().getLongOr(name, def);
    }

    public void setLong(String name, long value) {
        CompoundTag t = mine();
        t.putLong(name, value);
        store(t);
    }

    public boolean getBoolean(String name, boolean def) {
        return mine().getBooleanOr(name, def);
    }

    public void setBoolean(String name, boolean value) {
        CompoundTag t = mine();
        t.putBoolean(name, value);
        store(t);
    }

    public String getString(String name, String def) {
        return mine().getStringOr(name, def);
    }

    public void setString(String name, String value) {
        CompoundTag t = mine();
        t.putString(name, value);
        store(t);
    }

    public void remove(String name) {
        CompoundTag t = mine();
        t.remove(name);
        store(t);
    }

    /** Forgets everything this power stored. */
    public void clear() {
        store(new CompoundTag());
    }
}

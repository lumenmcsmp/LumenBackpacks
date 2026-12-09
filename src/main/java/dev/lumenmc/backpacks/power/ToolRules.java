package dev.lumenmc.backpacks.power;

import dev.lumenmc.backpacks.LumenBackpacks;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** How good an item is for a block or against a mob. Pure rules, no player. */
final class ToolRules {
    /** Blocks that only come out whole with Silk Touch / that Fortune multiplies (data pack tags, editable). */
    static final TagKey<Block> SILK = TagKey.create(Registries.BLOCK, LumenBackpacks.id("autoswitch_silk"));
    static final TagKey<Block> FORTUNE = TagKey.create(Registries.BLOCK, LumenBackpacks.id("autoswitch_fortune"));

    /** Compared in order: gets the drops, wanted enchantment, speed. */
    record Rank(boolean drops, int enchant, float speed) implements Comparable<Rank> {
        static final Rank NONE = new Rank(false, 0, 0);

        @Override
        public int compareTo(Rank o) {
            if (drops != o.drops) return drops ? 1 : -1;
            if (enchant != o.enchant) return Integer.compare(enchant, o.enchant);
            return Float.compare(speed, o.speed);
        }
    }

    private ToolRules() {}

    static int level(ItemStack stack, net.minecraft.resources.ResourceKey<Enchantment> key) {
        for (var e : stack.getEnchantments().entrySet()) if (e.getKey().is(key)) return e.getIntValue();
        return 0;
    }

    static boolean nearlyBroken(ItemStack stack, int minDurability) {
        return stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() <= minDurability;
    }

    static Rank rank(ItemStack stack, BlockState state, boolean enchants) {
        float speed = stack.getDestroySpeed(state);
        int efficiency = level(stack, Enchantments.EFFICIENCY);
        if (speed > 1 && efficiency > 0) speed += efficiency * efficiency + 1;
        int wanted = 0;
        if (enchants && state.is(SILK)) wanted = level(stack, Enchantments.SILK_TOUCH);
        else if (enchants && state.is(FORTUNE)) wanted = level(stack, Enchantments.FORTUNE);
        return new Rank(!state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state), wanted, speed);
    }

    /** Whether the item does anything at all for this block (so a stick is never "better" than another stick). */
    static boolean useful(ItemStack stack, BlockState state, Rank rank) {
        return !stack.isEmpty() && (rank.speed() > 1 || rank.enchant() > 0 || state.requiresCorrectToolForDrops() && rank.drops());
    }

    /** Damage per second of a sword or axe against the target, or 0 for anything else. */
    static double weapon(ItemStack stack, LivingEntity target) {
        if (!stack.is(ItemTags.SWORDS) && !stack.is(ItemTags.AXES)) return 0;
        ItemAttributeModifiers mods = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        double[] damage = {1}, speed = {4};
        mods.forEach(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (modifier.operation() != AttributeModifier.Operation.ADD_VALUE) return;
            if (attribute.is(Attributes.ATTACK_DAMAGE)) damage[0] += modifier.amount();
            else if (attribute.is(Attributes.ATTACK_SPEED)) speed[0] += modifier.amount();
        });
        int sharpness = level(stack, Enchantments.SHARPNESS);
        if (sharpness > 0) damage[0] += 0.5 * sharpness + 0.5;
        if (target.is(EntityTypeTags.UNDEAD)) damage[0] += 2.5 * level(stack, Enchantments.SMITE);
        if (target.is(EntityTypeTags.ARTHROPOD)) damage[0] += 2.5 * level(stack, Enchantments.BANE_OF_ARTHROPODS);
        return damage[0] * Math.max(0, speed[0]);
    }

    /** Weapons with their own way of being used: never swapped away from. */
    static boolean special(ItemStack stack) {
        return stack.is(Items.MACE) || stack.is(Items.TRIDENT) || stack.has(DataComponents.PIERCING_WEAPON);
    }
}

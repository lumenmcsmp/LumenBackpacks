package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SuspiciousStewEffects;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class StewRulesTest {
    @BeforeAll
    static void boot() {
        McBootstrap.init();
    }

    private static ItemStack stew(net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect) {
        ItemStack s = new ItemStack(Items.SUSPICIOUS_STEW);
        s.set(DataComponents.SUSPICIOUS_STEW_EFFECTS, new SuspiciousStewEffects(List.of(new SuspiciousStewEffects.Entry(effect, 160))));
        return s;
    }

    @Test
    void aStewWithAHarmfulEffectIsBadFood() {
        assertTrue(dev.lumenmc.backpacks.power.FoodRules.hasBadEffects(stew(MobEffects.WITHER)));
        assertTrue(dev.lumenmc.backpacks.power.FoodRules.hasBadEffects(stew(MobEffects.BLINDNESS)));
    }

    @Test
    void aStewWithAHelpfulEffectIsFine() {
        assertFalse(dev.lumenmc.backpacks.power.FoodRules.hasBadEffects(stew(MobEffects.SATURATION)));
        assertFalse(dev.lumenmc.backpacks.power.FoodRules.hasBadEffects(new ItemStack(Items.SUSPICIOUS_STEW)));
    }
}

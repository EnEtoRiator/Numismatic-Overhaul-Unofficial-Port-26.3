package com.glisco.numismaticoverhaul.client.item.money_bag;

import com.glisco.numismaticoverhaul.component.ModComponents;
import com.glisco.numismaticoverhaul.component.MoneyBagComponent;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.select.SelectItemModelProperty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public record MoneyBagTierProperty() implements SelectItemModelProperty<String> {

    public static final SelectItemModelProperty.Type<MoneyBagTierProperty, String> TYPE =
            SelectItemModelProperty.Type.create(
                    MapCodec.unit(new MoneyBagTierProperty()),
                    Codec.STRING
            );

    @Override
    public @Nullable String get(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity, int seed, ItemDisplayContext displayContext) {
        MoneyBagComponent comp = stack.getOrDefault(ModComponents.MONEY_BAG, MoneyBagComponent.EMPTY);
        if (comp.gold() > 0) return "gold";
        if (comp.silver() > 0) return "silver";
        if (comp.bronze() > 0) return "bronze";
        return "empty";
    }

    @Override
    public Codec<String> valueCodec() {
        return Codec.STRING;
    }

    @Override
    public Type<? extends SelectItemModelProperty<String>, String> type() {
        return TYPE;
    }
}

package com.glisco.numismaticoverhaul.block.shop;

import com.glisco.numismaticoverhaul.currency.CurrencyHelper;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.jetbrains.annotations.Nullable;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.List;

public class ShopMerchant implements Merchant {

    private final ShopBlockEntity shop;
    private final boolean inexhaustible;
    private MerchantOffers offers = new MerchantOffers();
    @Nullable
    private Player customer;

    public ShopMerchant(ShopBlockEntity shop, boolean inexhaustible) {
        this.shop = shop;
        this.inexhaustible = inexhaustible;
    }

    public void updateTrades() {
        this.offers.clear();
        for (ShopOffer offer : this.shop.getOffers()) {
            this.offers.add(offer.toMerchantOffer(this.shop, this.inexhaustible));
        }
    }

    @Override
    public void setTradingPlayer(@Nullable Player player) {
        this.customer = player;
        this.shop.busy = player != null;
    }

    @Nullable
    @Override
    public Player getTradingPlayer() {
        return this.customer;
    }

    @Override
    public @NonNull MerchantOffers getOffers() {
        return this.offers;
    }

    @Override
    public void overrideOffers(@NonNull MerchantOffers offers) {
        this.offers = offers;
    }

    @Override
    public void notifyTrade(MerchantOffer offer) {
        offer.increaseUses();
        if (!this.inexhaustible) {
            ShopOffer.remove(this.shop.getItems(), offer.getResult());
            // Обновляем maxUses у существующих объектов MerchantOffer без очистки списка this.offers
            List<ShopOffer> shopOffers = this.shop.getOffers();
            for (int i = 0; i < this.offers.size() && i < shopOffers.size(); i++) {
                MerchantOffer fresh = shopOffers.get(i).toMerchantOffer(this.shop, false);
                MerchantOffer existing = this.offers.get(i);
                while (existing.getUses() < existing.getMaxUses() && fresh.getMaxUses() <= 0) {
                    existing.increaseUses();
                }
            }
            this.shop.setChanged();
        }

        List<ItemStack> paidItems = new ArrayList<>(2);
        paidItems.add(offer.getCostA());
        ItemStack costB = offer.getCostB();
        if (!costB.isEmpty()) {
            paidItems.add(costB);
        }
        this.shop.addCurrency(CurrencyHelper.getValue(paidItems));
    }

    @Override
    public void notifyTradeUpdated(@NonNull ItemStack stack) {}

    @Override
    public int getVillagerXp() {
        return 0;
    }

    @Override
    public void overrideXp(int xp) {}

    @Override
    public boolean showProgressBar() {
        return false;
    }

    @Override
    public @NonNull SoundEvent getNotifyTradeSound() {
        return SoundEvents.VILLAGER_YES;
    }

    @Override
    public boolean isClientSide() {
        return false;
    }

    @Override
    public boolean stillValid(@NonNull Player player) {
        return this.shop != null
                && this.shop.getLevel() != null
                && this.shop.getLevel().getBlockEntity(this.shop.getBlockPos()) == this.shop
                && this.shop.getBlockPos().distToCenterSqr(player.position()) <= 100.0;
    }

    public ShopBlockEntity shop() {
        return this.shop;
    }
}
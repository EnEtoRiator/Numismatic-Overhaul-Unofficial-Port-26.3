package com.glisco.numismaticoverhaul.mixin;

import com.glisco.numismaticoverhaul.block.pawn.PawnShopMerchant;
import com.glisco.numismaticoverhaul.block.shop.ShopMerchant;
import com.glisco.numismaticoverhaul.currency.CurrencyHelper;
import com.glisco.numismaticoverhaul.currency.PurseHelper;
import com.glisco.numismaticoverhaul.item.CoinItem;
import com.glisco.numismaticoverhaul.item.ModItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;

@Mixin(MerchantMenu.class)
public abstract class MerchantMenuMixin {

    @Shadow
    @Final
    private Merchant trader;

    @Unique
    private long numismatic$fundedSlot0Bronze = 0L;

    @Unique
    private long numismatic$fundedSlot1Bronze = 0L;

    @Inject(method = "tryMoveItems", at = @At("TAIL"))
    private void autofillFromPurse(int index, CallbackInfo ci) {
        MerchantMenu menu = (MerchantMenu) (Object) this;
        MerchantOffers offers = menu.getOffers();
        if (index < 0 || index >= offers.size()) return;

        Player player = numismatic$getPlayer(menu);
        if (player == null || player.level().isClientSide()) return;

        MerchantOffer offer = offers.get(index);
        numismatic$autofillSlot(menu, 0, offer.getCostA(), player, 1);
        ItemStack costB = offer.getCostB();
        if (!costB.isEmpty()) {
            numismatic$autofillSlot(menu, 1, costB, player, 1);
        }
        menu.broadcastChanges();
    }

    @Inject(method = "playTradeSound", at = @At("HEAD"), cancellable = true)
    private void numismatic$playCustomShopTradeSound(CallbackInfo ci) {
        if (this.trader instanceof ShopMerchant shopMerchant) {
            var shop = shopMerchant.shop();
            numismatic$playBlockMerchantSound(shop.getLevel(), shop.getBlockPos(), shopMerchant.getNotifyTradeSound());
            ci.cancel();
        } else if (this.trader instanceof PawnShopMerchant pawnMerchant) {
            var shop = pawnMerchant.shop();
            numismatic$playBlockMerchantSound(shop.getLevel(), shop.getBlockPos(), pawnMerchant.getNotifyTradeSound());
            ci.cancel();
        }
    }

    @Unique
    private static void numismatic$playBlockMerchantSound(@Nullable Level level, BlockPos pos, SoundEvent sound) {
        if (level != null && !level.isClientSide()) {
            level.playSound(
                    null,
                    pos.getX() + 0.5,
                    pos.getY() + 0.5,
                    pos.getZ() + 0.5,
                    sound,
                    SoundSource.NEUTRAL,
                    0.1F,
                    1.0F
            );
        }
    }

    @Inject(method = "quickMoveStack", at = @At("HEAD"))
    private void numismatic$prepareShiftBuyFromPurse(Player player, int index, CallbackInfoReturnable<ItemStack> cir) {
        this.numismatic$fundedSlot0Bronze = 0L;
        this.numismatic$fundedSlot1Bronze = 0L;

        if (index != 2 || player.level().isClientSide()) return;

        MerchantMenu menu = (MerchantMenu) (Object) this;
        ItemStack resultStack = menu.getSlot(2).getItem();
        if (resultStack.isEmpty()) return;

        ItemStack slot0 = menu.getSlot(0).getItem();
        ItemStack slot1 = menu.getSlot(1).getItem();
        MerchantOffer offer = numismatic$findMatchingOffer(menu.getOffers(), slot0, slot1, resultStack);
        if (offer == null || offer.isOutOfStock()) return;

        ItemStack costA = offer.getCostA();
        ItemStack costB = offer.getCostB();
        if (!(costA.getItem() instanceof CoinItem coinA)) return;

        int maxByResultStack = Math.max(1, resultStack.getMaxStackSize() / Math.max(1, resultStack.getCount()));
        int remainingUses = Math.max(1, offer.getMaxUses() - offer.getUses());
        int maxByCoinA = Math.max(1, costA.getMaxStackSize() / Math.max(1, costA.getCount()));
        int targetTrades = Math.min(maxByResultStack, Math.min(remainingUses, maxByCoinA));

        if (!costB.isEmpty()) {
            if (costB.getItem() instanceof CoinItem) {
                int maxByCoinB = Math.max(1, costB.getMaxStackSize() / Math.max(1, costB.getCount()));
                targetTrades = Math.min(targetTrades, maxByCoinB);
            } else {
                int availableB = slot1.is(costB.getItem()) ? slot1.getCount() / Math.max(1, costB.getCount()) : 0;
                targetTrades = Math.min(targetTrades, Math.max(1, availableB));
            }
        }

        if (targetTrades <= 1) return;

        long purseBalance = PurseHelper.getBalance(player);
        long unitCostA = coinA.currency.getRawValue(costA.getCount());
        long unitCostB = (!costB.isEmpty() && costB.getItem() instanceof CoinItem coinB)
                ? coinB.currency.getRawValue(costB.getCount())
                : 0L;

        long presentA = slot0.is(coinA) ? coinA.currency.getRawValue(slot0.getCount()) : 0L;
        long presentB = (!costB.isEmpty() && costB.getItem() instanceof CoinItem coinB && slot1.is(coinB))
                ? coinB.currency.getRawValue(slot1.getCount())
                : 0L;

        while (targetTrades > 1) {
            long needA = Math.max(0L, unitCostA * targetTrades - presentA);
            long needB = Math.max(0L, unitCostB * targetTrades - presentB);
            if (needA + needB <= purseBalance) {
                break;
            }
            targetTrades--;
        }

        if (targetTrades > 1) {
            this.numismatic$fundedSlot0Bronze = numismatic$autofillSlot(menu, 0, costA, player, targetTrades);
            if (!costB.isEmpty() && costB.getItem() instanceof CoinItem) {
                this.numismatic$fundedSlot1Bronze = numismatic$autofillSlot(menu, 1, costB, player, targetTrades);
            }
        }
    }

    @Inject(method = "quickMoveStack", at = @At("RETURN"))
    private void numismatic$finishShiftBuyFromPurse(Player player, int index, CallbackInfoReturnable<ItemStack> cir) {
        if (index != 2 || player.level().isClientSide()) return;

        MerchantMenu menu = (MerchantMenu) (Object) this;
        long refund = 0L;

        if (this.numismatic$fundedSlot0Bronze > 0L) {
            ItemStack left0 = menu.getSlot(0).getItem();
            if (left0.getItem() instanceof CoinItem coin0) {
                long leftVal0 = coin0.currency.getRawValue(left0.getCount());
                long toReturn0 = Math.min(this.numismatic$fundedSlot0Bronze, leftVal0);
                if (toReturn0 > 0L) {
                    int coinsToReturn = (int) (toReturn0 / coin0.currency.getRawValue(1));
                    if (coinsToReturn > 0) {
                        left0.shrink(coinsToReturn);
                        if (left0.isEmpty()) menu.getSlot(0).set(ItemStack.EMPTY);
                        refund += coin0.currency.getRawValue(coinsToReturn);
                    }
                }
            }
            this.numismatic$fundedSlot0Bronze = 0L;
        }

        if (this.numismatic$fundedSlot1Bronze > 0L) {
            ItemStack left1 = menu.getSlot(1).getItem();
            if (left1.getItem() instanceof CoinItem coin1) {
                long leftVal1 = coin1.currency.getRawValue(left1.getCount());
                long toReturn1 = Math.min(this.numismatic$fundedSlot1Bronze, leftVal1);
                if (toReturn1 > 0L) {
                    int coinsToReturn = (int) (toReturn1 / coin1.currency.getRawValue(1));
                    if (coinsToReturn > 0) {
                        left1.shrink(coinsToReturn);
                        if (left1.isEmpty()) menu.getSlot(1).set(ItemStack.EMPTY);
                        refund += coin1.currency.getRawValue(coinsToReturn);
                    }
                }
            }
            this.numismatic$fundedSlot1Bronze = 0L;
        }

        if (refund > 0L) {
            PurseHelper.modify(player, refund);
        }

        menu.broadcastChanges();
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.inventoryMenu.sendAllDataToRemote();
        }
    }

    @Inject(method = "removed", at = @At("TAIL"))
    private void numismatic$syncInventoryOnClose(Player player, CallbackInfo ci) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.inventoryMenu.sendAllDataToRemote();
        }
    }

    @Unique
    private static @Nullable Player numismatic$getPlayer(MerchantMenu menu) {
        if (menu.slots.size() > 3 && menu.slots.get(3).container instanceof Inventory inv) {
            return inv.player;
        }
        return null;
    }

    @Unique
    private static @Nullable MerchantOffer numismatic$findMatchingOffer(
            MerchantOffers offers,
            ItemStack slot0,
            ItemStack slot1,
            ItemStack resultStack
    ) {
        for (MerchantOffer offer : offers) {
            if (!ItemStack.isSameItemSameComponents(offer.getResult(), resultStack)) continue;
            if (offer.satisfiedBy(slot0, slot1) || offer.satisfiedBy(slot1, slot0)) {
                return offer;
            }
        }
        return null;
    }

    @Unique
    private static long numismatic$autofillSlot(
            MerchantMenu menu,
            int slotIndex,
            ItemStack requiredStack,
            Player player,
            int multiplier
    ) {
        if (requiredStack.isEmpty()) return 0L;

        if (requiredStack.getItem() instanceof CoinItem coinItem) {
            int targetCount = Math.min(requiredStack.getMaxStackSize(), requiredStack.getCount() * multiplier);
            long requiredValue = coinItem.currency.getRawValue(targetCount);
            ItemStack currentInSlot = menu.getSlot(slotIndex).getItem();
            long presentValue = currentInSlot.is(coinItem)
                    ? coinItem.currency.getRawValue(currentInSlot.getCount())
                    : 0L;

            long neededValue = requiredValue - presentValue;
            if (neededValue > 0 && PurseHelper.getBalance(player) >= neededValue) {
                PurseHelper.modify(player, -neededValue);
                menu.getSlot(slotIndex).set(requiredStack.copyWithCount(targetCount));
                return neededValue;
            }
        } else if (requiredStack.is(ModItems.MONEY_BAG) && multiplier == 1) {
            ItemStack currentInSlot = menu.getSlot(slotIndex).getItem();
            if (ItemStack.isSameItemSameComponents(requiredStack, currentInSlot)) return 0L;

            long requiredValue = ModItems.MONEY_BAG.getValue(requiredStack);
            long invMoney = CurrencyHelper.getMoneyInInventory(player, false);
            long neededFromPurse = requiredValue - invMoney;

            if (neededFromPurse > PurseHelper.getBalance(player)) return 0L;

            if (neededFromPurse <= 0) {
                CurrencyHelper.deductFromInventory(player, requiredValue);
            } else {
                CurrencyHelper.deductFromInventory(player, invMoney);
                PurseHelper.modify(player, -neededFromPurse);
            }
            menu.getSlot(slotIndex).set(requiredStack.copy());
            return Math.max(0L, neededFromPurse);
        }
        return 0L;
    }

    @Inject(method = "stillValid", at = @At("HEAD"), cancellable = true)
    private void checkShopDistance(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (this.trader instanceof ShopMerchant shopMerchant) {
            var shop = shopMerchant.shop();
            if (shop.getLevel() == null
                    || shop.getLevel().getBlockEntity(shop.getBlockPos()) != shop
                    || shop.getBlockPos().distToCenterSqr(player.position()) > 100.0) {
                cir.setReturnValue(false);
            }
        } else if (this.trader instanceof PawnShopMerchant pawnMerchant) {
            var shop = pawnMerchant.shop();
            if (shop.getLevel() == null
                    || shop.getLevel().getBlockEntity(shop.getBlockPos()) != shop
                    || shop.getBlockPos().distToCenterSqr(player.position()) > 100.0) {
                cir.setReturnValue(false);
            }
        }
    }
}
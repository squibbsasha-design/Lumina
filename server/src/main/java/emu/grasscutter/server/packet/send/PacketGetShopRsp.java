package emu.grasscutter.server.packet.send;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.shop.*;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.*;
import emu.grasscutter.net.proto.ShopGoodsOuterClass.ShopGoods;
import emu.grasscutter.net.proto.ShopOuterClass.Shop;
import emu.grasscutter.utils.Utils;
import java.util.*;
import java.util.stream.Collectors;

public class PacketGetShopRsp extends BasePacket {
    public PacketGetShopRsp(Player player, int shopType) {
        super(PacketOpcodes.GetShopRsp);

        Shop.Builder shop =
                Shop.newBuilder()
                        .setShopType(shopType)
                        .setCityId(1) // mock
                        .setCityReputationLevel(10); // mock

        ShopSystem manager = Grasscutter.getGameServer().getShopSystem();
        if (manager.getShopData().get(shopType) != null) {
            List<ShopInfo> list = manager.getShopData().get(shopType);
            List<ShopGoods> goodsList = new ArrayList<>();

            for (ShopInfo info : list) {
                ShopGoods.Builder goods =
                        ShopGoods.newBuilder()
                                .setGoodsId(info.getGoodsId())
                                .setGoodsItem(
                                        ItemParamOuterClass.ItemParam.newBuilder()
                                                .setItemId(info.getGoodsItem().getId())
                                                .setCount(info.getGoodsItem().getCount())
                                                .build())
                                .setScoin(info.getScoin())
                                .setHcoin(info.getHcoin())
                                .setBeginTime(info.getBeginTime())
                                .setEndTime(info.getEndTime())
                                .setMinLevel(info.getMinLevel())
                                .setMaxLevel(info.getMaxLevel())
                                .setMcoin(info.getMcoin());

                // How many of this the player may still buy. The data carries it and the reply left
                // it at zero, which reads as "none left" - a good the client will not let you buy,
                // and no BuyGoodsReq is ever sent. Zero in the data means no limit, so it is sent as
                // it is only when the data sets one.
                if (info.getBuyLimit() > 0) {
                    goods.setSingleLimit(info.getBuyLimit());
                }

                if (info.getCostItemList() != null) {
                    goods.addAllCostItemList(
                            info.getCostItemList().stream()
                                    .map(x ->
                                            ItemParamOuterClass.ItemParam.newBuilder()
                                                    .setItemId(x.getId())
                                                    .setCount(x.getCount())
                                                    .build())
                                    .collect(Collectors.toList()));
                }

                // pre_goods_id_list is unnamed in the 7.0 ShopGoods, so it is not sent.

                int currentTs = Utils.getCurrentSeconds();
                ShopLimit currentShopLimit = player.getGoodsLimit(info.getGoodsId());
                int nextRefreshTime = ShopSystem.getShopNextRefreshTime(info);

                if (currentShopLimit != null) {
                    if (currentShopLimit.getNextRefreshTime() < currentTs) {
                        currentShopLimit.setHasBoughtInPeriod(0);
                        currentShopLimit.setNextRefreshTime(nextRefreshTime);
                    }
                    goods.setBoughtNum(currentShopLimit.getHasBoughtInPeriod());
                    goods.setNextRefreshTime(currentShopLimit.getNextRefreshTime());
                } else {
                    player.addShopLimit(goods.getGoodsId(), 0, nextRefreshTime);
                    goods.setNextRefreshTime(nextRefreshTime);
                }

                goodsList.add(goods.build());
            }

            shop.addAllGoodsList(goodsList);
        }

        player.save();
        this.setData(GetShopRspOuterClass.GetShopRsp.newBuilder().setShop(shop).build());
    }
}

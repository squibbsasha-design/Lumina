package emu.grasscutter.game.world;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.*;
import emu.grasscutter.data.excels.*;
import emu.grasscutter.data.excels.world.WorldLevelData;
import emu.grasscutter.game.entity.gadget.chest.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.InvestigationMonsterOuterClass;
import emu.grasscutter.net.proto._InvestigationMonsterConfigOuterClass;
import emu.grasscutter.net.proto._InvestigationMonsterDetailOuterClass;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.game.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.luaj.vm2.LuaError;

public class WorldDataSystem extends BaseGameSystem {
    private final Map<String, ChestInteractHandler> chestInteractHandlerMap; // chestType-Handler
    private final Map<String, SceneGroup> sceneInvestigationGroupMap; // <sceneId_groupId, Group>

    public WorldDataSystem(GameServer server) {
        super(server);
        this.chestInteractHandlerMap = new HashMap<>();
        this.sceneInvestigationGroupMap = new ConcurrentHashMap<>();

        loadChestConfig();
    }

    public synchronized void loadChestConfig() {
        // set the special chest first
        chestInteractHandlerMap.put("SceneObj_Chest_Flora", new BossChestInteractHandler());

        try {
            DataLoader.loadList("ChestReward.json", ChestReward.class)
                    .forEach(
                            reward ->
                                    reward
                                            .getObjNames()
                                            .forEach(
                                                    name ->
                                                            chestInteractHandlerMap.computeIfAbsent(
                                                                    name, x -> new NormalChestInteractHandler(reward))));
        } catch (Exception e) {
            Grasscutter.getLogger().error("Unable to load chest reward config.", e);
        }
    }

    public Map<String, ChestInteractHandler> getChestInteractHandlerMap() {
        return chestInteractHandlerMap;
    }

    public RewardPreviewData getRewardByBossId(int monsterId) {
        var investigationMonsterData =
                GameData.getInvestigationMonsterDataMap().values().parallelStream()
                        .filter(imd -> imd.getMonsterIdList() != null && !imd.getMonsterIdList().isEmpty())
                        .filter(imd -> imd.getMonsterIdList().contains(monsterId))
                        .findFirst();

        return investigationMonsterData
                .map(
                        monsterData -> GameData.getRewardPreviewDataMap().get(monsterData.getRewardPreviewId()))
                .orElse(null);
    }

    private SceneGroup getInvestigationGroup(int sceneId, int groupId) {
        var key = sceneId + "_" + groupId;
        if (!sceneInvestigationGroupMap.containsKey(key)) {
            try {
                var group = SceneGroup.of(groupId).load(sceneId);
                sceneInvestigationGroupMap.putIfAbsent(key, group);
                return group;
            } catch (LuaError luaError) {
                Grasscutter.getLogger()
                        .error("failed to get investigationGroup {} in scene{}:", groupId, sceneId, luaError);
            }
        }
        return sceneInvestigationGroupMap.get(key);
    }

    public int getMonsterLevel(SceneMonster monster, World world) {
        // Calculate level
        int level = monster.level;
        WorldLevelData worldLevelData = GameData.getWorldLevelDataMap().get(world.getWorldLevel());

        if (worldLevelData != null) {
            level = Math.max(level, worldLevelData.getMonsterLevel());
        }
        return level;
    }

    private InvestigationMonsterOuterClass.InvestigationMonster getInvestigationMonster(
            Player player, InvestigationMonsterData imd) {
        if (imd.getGroupIdList().isEmpty() || imd.getMonsterIdList().isEmpty()) {
            return null;
        }

        if (imd.getCityData() == null) {
            return null;
        }

        var sceneId = imd.getCityData().getSceneId();

        var builder = InvestigationMonsterOuterClass.InvestigationMonster.newBuilder();

        // 7.0 moved everything except id/city_id/lock_state down into a repeated detail entry, with
        // scene/group/monster ids nested one level deeper again in its config.
        builder.setId(imd.getId()).setCityId(imd.getCityId());

        // Every place this creature is found, not just the first one named. An entry lists up to
        // twenty groups and up to forty-eight monster ids, and this took group[0] with monster[0]
        // and gave up when that one pair did not line up - which it does not for half of them. Of
        // the 102 creatures in this resource set, 51 survived that lookup; searching the lists
        // properly finds 67, and each one now carries a marker for every group it lives in instead
        // of a single location. The detail list is repeated precisely because the handbook expects
        // to show all of them.
        for (var groupId : imd.getGroupIdList()) {
            var group = getInvestigationGroup(sceneId, groupId);
            if (group == null || group.monsters == null) {
                continue;
            }

            var monster =
                    group.monsters.values().stream()
                            .filter(x -> imd.getMonsterIdList().contains(x.monster_id))
                            .findFirst();
            if (monster.isEmpty()) {
                continue;
            }

            var detail =
                    _InvestigationMonsterDetailOuterClass._InvestigationMonsterDetail.newBuilder()
                            .setMonsterConfig(
                                    _InvestigationMonsterConfigOuterClass._InvestigationMonsterConfig
                                            .newBuilder()
                                            .setSceneId(sceneId)
                                            .setGroupId(groupId)
                                            .setMonsterId(monster.get().monster_id))
                            .setLevel(getMonsterLevel(monster.get(), player.getWorld()))
                            .setIsAlive(true)
                            .setNextRefreshTime(Integer.MAX_VALUE)
                            .setRefreshInterval(Integer.MAX_VALUE)
                            .setPos(monster.get().pos.toProto());

            if ("Boss".equals(imd.getMonsterCategory())) {
                var bossChest = group.searchBossChestInGroup();
                if (bossChest.isPresent()) {
                    detail.setResin(bossChest.get().resin);
                    detail.setMaxBossChestNum(bossChest.get().take_num);
                }
            }

            builder.addInvestigationMonsterDetailList(detail);
        }

        // A creature with nowhere to be found is not worth a line in the handbook.
        if (builder.getInvestigationMonsterDetailListCount() == 0) {
            return null;
        }

        return builder.build();
    }

    public List<InvestigationMonsterOuterClass.InvestigationMonster> getInvestigationMonstersByCityId(
            Player player, int cityId) {
        var cityData = GameData.getCityDataMap().get(cityId);
        if (cityData == null) {
            Grasscutter.getLogger().warn("City not exist {}", cityId);
            return List.of();
        }

        return GameData.getInvestigationMonsterDataMap().values().parallelStream()
                .filter(imd -> imd.getCityId() == cityId)
                .map(imd -> this.getInvestigationMonster(player, imd))
                .filter(Objects::nonNull)
                .toList();
    }
}

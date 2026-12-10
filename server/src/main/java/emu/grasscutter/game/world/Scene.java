package emu.grasscutter.game.world;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.GameDepot;
import emu.grasscutter.data.binout.SceneNpcBornEntry;
import emu.grasscutter.data.binout.routes.Route;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.codex.CodexAnimalData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.data.excels.world.WorldLevelData;
import emu.grasscutter.data.server.Grid;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.dungeons.DungeonManager;
import emu.grasscutter.game.dungeons.DungeonSettleListener;
import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.dungeons.enums.DungeonPassConditionType;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.managers.blossom.BlossomManager;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.TeamInfo;
import emu.grasscutter.game.props.*;
import emu.grasscutter.game.quest.QuestGroupSuite;
import emu.grasscutter.game.world.data.TeleportProperties;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.*;
import emu.grasscutter.net.proto.AttackResultOuterClass.AttackResult;
import emu.grasscutter.net.proto.ChangeHpDebtsReasonOuterClass;
import emu.grasscutter.net.proto.PropChangeReasonOuterClass;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.scripts.SceneIndexManager;
import emu.grasscutter.scripts.SceneScriptManager;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.SceneBlock;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.scripts.data.ScriptArgs;
import emu.grasscutter.server.event.entity.EntityCreationEvent;
import emu.grasscutter.server.event.player.PlayerTeleportEvent;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.server.scheduler.ServerTaskScheduler;
import emu.grasscutter.utils.algorithms.KahnsSort;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.*;
import emu.grasscutter.game.props.EnterReason;
import emu.grasscutter.net.proto.EnterTypeOuterClass;

import static emu.grasscutter.GameConstants.ENTITY_ID_BIT_SHIFT;

public class Scene {
    @Getter private final World world;
    @Getter private final SceneData sceneData;
    @Getter private final List<Player> players;
    @Getter private final Map<Integer, GameEntity> entities;
    @Getter private final Map<Integer, GameEntity> weaponEntities;
    @Getter private final Set<SpawnDataEntry> spawnedEntities;
    @Getter private final Set<SpawnDataEntry> deadSpawnedEntities;
    @Getter private final Set<SceneBlock> loadedBlocks;
    @Getter private final Set<SceneGroup> loadedGroups;
    @Getter private final BlossomManager blossomManager;
    private final HashSet<Integer> unlockedForces;
    private final long startWorldTime;
    @Getter @Setter DungeonManager dungeonManager;
    @Getter Int2ObjectMap<Route> sceneRoutes;
    private Set<SpawnDataEntry.GridBlockId> loadedGridBlocks;
    @Getter @Setter private boolean dontDestroyWhenEmpty;
    @Getter private final SceneScriptManager scriptManager;
    @Getter @Setter private WorldChallenge challenge;
    @Getter private List<DungeonSettleListener> dungeonSettleListeners;
    @Getter @Setter private int prevScene;
    @Getter @Setter private int prevScenePoint;
    @Getter @Setter private int killedMonsterCount;
    private Set<SceneNpcBornEntry> npcBornEntrySet;
    @Getter private boolean finishedLoading = false;
    @Getter protected int tickCount = 0;
    private long lastTimeNotify = 0;
    private long lastStreamCheck = 0;
    @Getter private boolean isPaused = false;

    // ---- World boss fallbacks (ported from LunaGC-Renewed) ----
	private static final int ICEWIND_SCENE_ID = 3;
	private static final int ICEWIND_GROUP_ID = 133402002;
	private static final int ICEWIND_TALK_CONFIG_ID = 2004;
	private static final int ICEWIND_PROP_CONFIG_ID = 2006;
	private static final int ICEWIND_PROP_GADGET_ID = 70330531;
	private static final int ICEWIND_BLOCK_ID = 334;
	private static final Position ICEWIND_PROP_POS = new Position(3603.317f, 438.115f, 3814.537f);
	private static final Position ICEWIND_PROP_ROT = new Position(0f, 221.7f, 0f);
	private static final Set<Integer> ICEWIND_FALLBACK_MONSTER_IDS = Set.of(24070101, 24070102, 24070201, 24070202, 24070301);
	private static final int ICEWIND_FALLBACK_REFRESH_SECONDS = 24;
	private static final int ICEWIND_FALLBACK_LOW_HP_REFRESH_SECONDS = 8;
	private static final float ICEWIND_FALLBACK_CLIMAX_HP_RATIO = 0.715f;
	private static final int ICEWIND_WEATHER_ID = 5009;
	private static final int ICEWIND_DEFAULT_WEATHER_ID = 0;
	private static final Position ICEWIND_PLAYER_START_POS =
			new Position(3588.0f, 438.2f, 3804.0f);
	private static final Position ICEWIND_PLAYER_START_ROT =
			new Position(0f, 45f, 0f);
	private static final int GOLDEN_WOLFLORD_SCENE_ID = 3;
	private static final int GOLDEN_WOLFLORD_GROUP_ID = 133225275;
	private static final int GOLDEN_WOLFLORD_CONFIG_ID = 275002;
	private static final int GOLDEN_WOLFLORD_MONSTER_ID = 22060101;
	private static final int GOLDEN_WOLFLORD_WEATHER_ID = 3321;
	private static final int GOLDEN_WOLFLORD_DEFAULT_WEATHER_ID = 0;
	private static final int GOLDEN_WOLFLORD_BLOSSOM_CONFIG_ID = 275007;
	private static final int GOLDEN_WOLFLORD_BLOSSOM_GADGET_ID = 70210106;
	private static final float GOLDEN_WOLFLORD_MIN_DISPLAY_HP_RATIO = 0.72f;
	private static final float GOLDEN_WOLFLORD_WEATHER_RADIUS = 90.0f;
	private static final Position GOLDEN_WOLFLORD_ARENA_POS =
			new Position(-6657.744f, 193.481f, -2661.123f);
	private boolean goldenWolflordWeatherActive = false;
	private final Map<Integer, Float> goldenWolflordVirtualHp = new ConcurrentHashMap<>();
	private final Map<Integer, Float> goldenWolflordVirtualMaxHp = new ConcurrentHashMap<>();
	private boolean icewindSuiteFallbackWeatherActive = false;
	private static final float ICEWIND_FALLBACK_SAFE_HP_RATIO = 0.80f;
	private static final float ICEWIND_FALLBACK_MIN_DISPLAY_HP_RATIO = 0.78f;
	private final Map<Integer, Float> icewindFallbackVirtualHp = new ConcurrentHashMap<>();
	private final Map<Integer, Float> icewindFallbackVirtualMaxHp = new ConcurrentHashMap<>();
	private final Map<Integer, Long> pendingIcewindSuiteArenaTeleports = new ConcurrentHashMap<>();
	private final Map<Integer, Integer> icewindFallbackSpawnTimes = new ConcurrentHashMap<>();
	private final Map<Integer, Float> icewindFallbackLastHpRatios = new ConcurrentHashMap<>();
	private static final int OCEANID_SCENE_ID = 3;
	private static final int OCEANID_WEATHER_DEFAULT = 0;
	private static final int OCEANID_WEATHER_ID = 2021;
	private static final Position OCEANID_ARENA_POS = new Position(1788.556f, 200.550f, 277.001f);
	private static final int OCEANID_LEGACY_MONSTER_ID = 20050101;
	private static final int OCEANID_DIRECT_MONSTER_ID = 20050102;
	private static final int OCEANID_DIRECT_MUTE_MONSTER_ID = 20050103;
	private static final Position OCEANID_DIRECT_BOSS_POS = new Position(1788.556f, 200.550f, 277.001f);
	private static final Position OCEANID_DIRECT_BOSS_ROT = new Position(0f, 180f, 0f);
	private static final Position OCEANID_BLOSSOM_POS = new Position(1788.556f, 200.5f, 277.001f);
	private static final Position OCEANID_BLOSSOM_ROT = new Position(0f, 0f, 0f);
	private static final float OCEANID_WEATHER_RADIUS = 75.0f;
	private final Map<Integer, Integer> oceanidFallbackWeatherByUid = new ConcurrentHashMap<>();
	private static final Set<Integer> OCEANID_FALLBACK_MIMIC_CONFIGS = Set.of(
			769012, 769013, 769014,
			769015, 769016, 769017, 769018, 769019, 769020,
			769021, 769022, 769023,
			769024, 769025,
			769031, 769032, 769033,
			769034, 769035, 769036, 769037, 769038, 769039,
			769040, 769041, 769042,
			769043, 769044);
	private static final int OCEANID_GROUP_ID = 133102769;
	private static final int OCEANID_BOSS_CONFIG_ID = 769026;
	private static final int OCEANID_BLOSSOM_CONFIG_ID = 769054;
	private static final float OCEANID_ENCOUNTER_RADIUS = 78.0f;
	private static final float OCEANID_ENCOUNTER_RESET_RADIUS = 135.0f;
	private static final float OCEANID_FALLBACK_MIN_DISPLAY_HP_RATIO = 0.08f;
	private static final int OCEANID_FALLBACK_WAVE_COUNT = 3;
	private static final int OCEANID_MIMICS_PER_WAVE = 5;
	private static final List<Integer> OCEANID_PLATFORM_CONFIGS = List.of(
			769001, 769002, 769003,
			769004, 769005, 769006,
			769007, 769008, 769009);
	private static final Set<Integer> OCEANID_CONTROL_GADGET_CONFIGS = Set.of(
			769010, // HP checker
			769011, 769045, 769046, 769047, // boss/operator gadgets
			769055, // anchor
			769062, 769063, 769064, 769065 // old starter worktop gadgets
	);
	private static final List<Integer> OCEANID_FALLBACK_MIMIC_POOL = List.of(
			769012, 769013, 769014,
			769015, 769016, 769017, 769018, 769019, 769020,
			769021, 769022, 769023,
			769024, 769025,
			769031, 769032, 769033,
			769034, 769035, 769036, 769037, 769038, 769039,
			769040, 769041, 769042,
			769043, 769044);
	private int oceanidFallbackBossEntityId = 0;
	private int oceanidFallbackWaveIndex = 0;
	private boolean oceanidFallbackEncounterActive = false;
	private boolean oceanidFallbackWaitingForLeave = false;
	private boolean oceanidFallbackDefeatedUntilLeave = false;
	private boolean oceanidFallbackFinishing = false;
	private long oceanidFallbackLastStartMs = 0L;
	private final Map<Integer, Float> oceanidFallbackVirtualHp = new ConcurrentHashMap<>();
	private final Map<Integer, Float> oceanidFallbackVirtualMaxHp = new ConcurrentHashMap<>();
    /** Wall-clock cadences of the boss fallback checks (Renewed keyed them on 1 s ticks). */
    private long lastBossFallbackSlowCheck = 0;
    private long lastBossFallbackFastCheck = 0;

    private final List<Runnable> afterLoadedCallbacks = new ArrayList<>();
    private final List<Runnable> afterHostInitCallbacks = new ArrayList<>();

    @Getter private GameEntity sceneEntity;
    @Getter private final ServerTaskScheduler scheduler;

    public Scene(World world, SceneData sceneData) {
        this.world = world;
        this.sceneData = sceneData;
        this.players = new CopyOnWriteArrayList<>();
        this.entities = new ConcurrentHashMap<>();
        this.weaponEntities = new ConcurrentHashMap<>();

        this.prevScene = 3;
        this.sceneRoutes = GameData.getSceneRoutes(getId());

        this.startWorldTime = world.getWorldTime();

        this.spawnedEntities = ConcurrentHashMap.newKeySet();
        this.deadSpawnedEntities = ConcurrentHashMap.newKeySet();
        this.loadedBlocks = ConcurrentHashMap.newKeySet();
        this.loadedGroups = ConcurrentHashMap.newKeySet();
        this.loadedGridBlocks = new HashSet<>();
        this.npcBornEntrySet = ConcurrentHashMap.newKeySet();
        this.scriptManager = new SceneScriptManager(this);
        this.blossomManager = new BlossomManager(this);
        this.unlockedForces = new HashSet<>();
        this.sceneEntity = new EntityScene(this);
        this.scheduler = new ServerTaskScheduler();
    }

    public int getId() {
        return sceneData.getId();
    }

    public SceneType getSceneType() {
        return getSceneData().getSceneType();
    }

    public int getPlayerCount() {
        return this.getPlayers().size();
    }

    public Player getHost() {
        return this.getWorld().getHost();
    }

    public GameEntity getEntityById(int id) {

        if (id == 0x13800001) return this.sceneEntity;
        else if (id == this.getWorld().getLevelEntityId()) return this.getWorld().getEntity();

        var teamEntityPlayer =
                players.stream().filter(p -> p.getTeamManager().getEntity().getId() == id).findAny();
        if (teamEntityPlayer.isPresent()) return teamEntityPlayer.get().getTeamManager().getEntity();

        var entity = this.entities.get(id);
        if (entity == null) entity = this.weaponEntities.get(id);
        if (entity == null && (id >> ENTITY_ID_BIT_SHIFT) == EntityIdType.AVATAR.getId()) {
            for (var player : getPlayers()) {
                for (var avatar : player.getTeamManager().getActiveTeam()) {
                    if (avatar.getId() == id) return avatar;
                }
            }
        }

        if (entity == null && (id >> ENTITY_ID_BIT_SHIFT) == EntityIdType.WEAPON.getId()) {
            for (var player : this.getPlayers()) {
                for (var avatar : player.getTeamManager().getActiveTeam()) {
                    if (avatar.getWeaponEntityId() == id) return avatar;
                }
            }
        }

        return entity;
    }

    public GameEntity getFirstEntityByConfigId(int configId) {
        return this.entities.values().stream()
                .filter(x -> x.getConfigId() == configId)
                .findFirst()
                .orElse(null);
    }

    public GameEntity getEntityByConfigId(int configId, int groupId) {
        return this.entities.values().stream()
                .filter(x -> x.getConfigId() == configId && x.getGroupId() == groupId)
                .findFirst()
                .orElse(null);
    }

    @Nullable public Route getSceneRouteById(int routeId) {
        return sceneRoutes.get(routeId);
    }

    public void setPaused(boolean paused) {
        if (this.isPaused != paused) {
            this.isPaused = paused;
            this.broadcastPacket(new PacketSceneTimeNotify(this));
        }
    }

    public int getSceneTime() {
        return (int) (this.getWorld().getWorldTime() - this.startWorldTime);
    }

    public int getSceneTimeSeconds() {
        return this.getSceneTime() / 1000;
    }

    public void addDungeonSettleObserver(DungeonSettleListener dungeonSettleListener) {
        if (dungeonSettleListeners == null) {
            dungeonSettleListeners = new ArrayList<>();
        }

        dungeonSettleListeners.add(dungeonSettleListener);
    }

    public void triggerDungeonEvent(DungeonPassConditionType conditionType, int... params) {
        if (this.dungeonManager == null) return;
        this.dungeonManager.triggerEvent(conditionType, params);
    }

    public boolean isInScene(GameEntity entity) {
        return this.entities.containsKey(entity.getId());
    }

    public synchronized void addPlayer(Player player) {

        if (getPlayers().contains(player)) {
            return;
        }

        if (player.getScene() != null) {
            player.getScene().removePlayer(player);
        }

        getPlayers().add(player);
        player.setSceneId(this.getId());
        player.setScene(this);

        this.setupPlayerAvatars(player);

        /*
         * The client only learns about ley line outcrops from the packets the server pushes, so each
         * player gets the full list of markers as soon as they enter the scene - not just the few they
         * happen to walk past.
         */
        this.blossomManager.sendBlossomIcons(player);
        this.applyOceanidFallbackWeather(player, false);
    }

    public synchronized void removePlayer(Player player) {
        if (this.getId() == ICEWIND_SCENE_ID && this.icewindSuiteFallbackWeatherActive) {
            this.resetIcewindSuiteFallbackWeather(player);
        }
        if (this.getId() == GOLDEN_WOLFLORD_SCENE_ID && this.goldenWolflordWeatherActive) {
            this.resetGoldenWolflordFallbackWeather(player);
        }
        if (this.getId() == OCEANID_SCENE_ID
                && this.oceanidFallbackWeatherByUid.remove(player.getUid()) != null) {
            player.setWeather(OCEANID_WEATHER_DEFAULT, ClimateType.CLIMATE_SUNNY);
        }

        if (this.getChallenge() != null && this.getChallenge().inProgress()) {
            player.sendPacket(new PacketDungeonChallengeFinishNotify(this.getChallenge()));
        }

        getPlayers().remove(player);
        if (getPlayers().isEmpty()) {
            this.goldenWolflordWeatherActive = false;
        }
        player.setScene(null);

        this.removePlayerAvatars(player);

        for (EntityBaseGadget gadget : player.getTeamManager().getGadgets()) {
            this.removeEntity(gadget);
        }

        this.getEntities().values().stream()
                .filter(gameEntity -> gameEntity instanceof EntityVehicle)
                .map(gameEntity -> (EntityVehicle) gameEntity)
                .filter(entityVehicle -> entityVehicle.getOwner().equals(player))
                .forEach(entityVehicle -> this.removeEntity(entityVehicle, VisionType.VisionType_VISION_REMOVE));

        if (this.getPlayerCount() <= 0 && !this.dontDestroyWhenEmpty) {
            this.getScriptManager().onDestroy();
            this.getWorld().deregisterScene(this);
        }

        this.saveGroups();
    }

    private void setupPlayerAvatars(Player player) {

        player.getTeamManager().getActiveTeam().clear();

        TeamInfo teamInfo = player.getTeamManager().getCurrentTeamInfo();
        for (int avatarId : teamInfo.getAvatars()) {
            Avatar avatar = player.getAvatars().getAvatarById(avatarId);
            if (avatar == null) {
                if (player.getTeamManager().isUsingTrialTeam()) {
                    avatar = player.getTeamManager().getTrialAvatars().get(avatarId);
                }
                if (avatar == null) continue;
            }
            player
                    .getTeamManager()
                    .getActiveTeam()
                    .add(
                            EntityCreationEvent.call(
                                    EntityAvatar.class,
                                    new Class<?>[] {Scene.class, Avatar.class},
                                    new Object[] {player.getScene(), avatar}));
        }

        if (player.getTeamManager().getCurrentCharacterIndex()
                        >= player.getTeamManager().getActiveTeam().size()
                || player.getTeamManager().getCurrentCharacterIndex() < 0) {
            player
                    .getTeamManager()
                    .setCurrentCharacterIndex(player.getTeamManager().getCurrentCharacterIndex() - 1);
        }
    }

    private synchronized void removePlayerAvatars(Player player) {
        var team = player.getTeamManager().getActiveTeam();

        team.forEach(e -> removeEntity(e, VisionType.VisionType_VISION_REMOVE));
        team.clear();
    }

    public void spawnPlayer(Player player) {
        var teamManager = player.getTeamManager();
        if (this.isInScene(teamManager.getCurrentAvatarEntity())) {
            return;
        }

        if (teamManager.getCurrentAvatarEntity().getFightProperty(FightProperty.FIGHT_PROP_CUR_HP)
                <= 0f) {
            teamManager.getCurrentAvatarEntity().setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 1f);
        }

        this.addEntity(teamManager.getCurrentAvatarEntity());
        this.applyOceanidFallbackWeather(player, false);

        teamManager.getActiveTeam().stream()
                .map(EntityAvatar::getAvatar)
                .forEach(Avatar::sendSkillExtraChargeMap);
    }

    private void addEntityDirectly(GameEntity entity) {
        getEntities().put(entity.getId(), entity);
        this.initBlossomIfNeeded(entity);
        entity.onCreate();
    }

    /**
     * Ley line outcrops (blossoms) are ordinary scene gadgets, but they only work once the blossom
     * manager installed the "start the encounter" worktop option on them.
     *
     * <p>Static spawn data does that in {@link #checkSpawns()}, while every camp that comes from its
     * own scene group (that is every camp of Sumeru, Fontaine, Natlan and Snezhnaya) is handed to the
     * scene directly. Initialising them here is what makes those outcrops usable instead of being
     * inert worktops.
     */
    private void initBlossomIfNeeded(GameEntity entity) {
        if (!(entity instanceof EntityGadget gadget)) {
            return;
        }

        if (!BlossomManager.isBlossomOperator(gadget.getGadgetId(), gadget.getGroupId())) {
            return;
        }

        this.blossomManager.initBlossom(gadget);
    }

    /**
     * Is this a ley line outcrop the host already harvested today? Such an outcrop must not return
     * before the daily reset - not through a relog, a group reload or a spawn data entry.
     */
    public boolean isHarvestedBlossom(GameEntity entity) {
        return entity instanceof EntityGadget gadget
                && BlossomManager.isBlossomOperator(gadget.getGadgetId(), gadget.getGroupId())
                && this.blossomManager.isCampHarvested(gadget.getGroupId());
    }

    public synchronized void addEntity(GameEntity entity) {
        if (this.isHarvestedBlossom(entity)) {
            return;
        }
        this.addEntityDirectly(entity);
        this.broadcastPacket(new PacketSceneEntityAppearNotify(entity));
    }

    public synchronized void addEntityToSingleClient(Player player, GameEntity entity) {
        this.addEntityDirectly(entity);
        player.sendPacket(new PacketSceneEntityAppearNotify(entity));
    }

    public void addDropEntity(GameItem item, GameEntity bornForm, Player player, boolean share) {

        ItemData itemData = GameData.getItemDataMap().get(item.getItemId());
        if (itemData == null) return;
        if (itemData.isEquip()) {
            float range = (1.5f + (.05f * item.getCount()));
            for (int j = 0; j < item.getCount(); j++) {
                Position pos = bornForm.getPosition().nearby2d(range).addY(0.5f);
                EntityItem entity = new EntityItem(this, player, itemData, pos, item.getCount(), share);
                addEntity(entity);
            }
        } else {
            EntityItem entity =
                    new EntityItem(
                            this,
                            player,
                            itemData,
                            bornForm.getPosition().clone().addY(0.5f),
                            item.getCount(),
                            share);
            addEntity(entity);
        }
    }

    public void addEntities(Collection<? extends GameEntity> entities) {
        addEntities(entities, VisionType.VisionType_VISION_BORN);
    }

    public void updateEntity(GameEntity entity) {
        this.broadcastPacket(new PacketSceneEntityUpdateNotify(entity));
    }

    public void updateEntity(GameEntity entity, VisionType type) {
        this.broadcastPacket(new PacketSceneEntityUpdateNotify(Arrays.asList(entity), type));
    }

    private static <T> List<List<T>> chopped(List<T> list, final int L) {
        List<List<T>> parts = new ArrayList<List<T>>();
        final int N = list.size();
        for (int i = 0; i < N; i += L) {
            parts.add(new ArrayList<T>(list.subList(i, Math.min(N, i + L))));
        }
        return parts;
    }

    public synchronized void addEntities(
            Collection<? extends GameEntity> entities, VisionType visionType) {
        if (entities == null || entities.isEmpty()) {
            return;
        }

        var filteredEntities =
                entities.stream().filter(entity -> !this.isHarvestedBlossom(entity)).toList();
        if (filteredEntities.isEmpty()) {
            return;
        }

        for (var entity : filteredEntities) {
            this.addEntityDirectly(entity);
        }

        for (var l : chopped(new ArrayList<>(filteredEntities), 100)) {
            this.broadcastPacket(new PacketSceneEntityAppearNotify(l, visionType));
        }
    }

    private GameEntity removeEntityDirectly(GameEntity entity) {
        var removed = getEntities().remove(entity.getId());
        if (removed != null) {
            removed.onRemoved();
        }
        return removed;
    }

    public void removeEntity(GameEntity entity) {
        this.removeEntity(entity, VisionType.VisionType_VISION_DIE);
    }

    public synchronized void removeEntity(GameEntity entity, VisionType visionType) {
        GameEntity removed = this.removeEntityDirectly(entity);
        if (removed != null) {
            this.broadcastPacket(new PacketSceneEntityDisappearNotify(removed, visionType));
        }
    }

    public void removeEntities(List<GameEntity> entity, VisionType visionType) {
        var toRemove =
                entity.stream()
                        .filter(Objects::nonNull)
                        .map(this::removeEntityDirectly)
                        .filter(Objects::nonNull)
                        .toList();
        if (!toRemove.isEmpty()) {
            this.broadcastPacket(new PacketSceneEntityDisappearNotify(toRemove, visionType));
        }
    }

    public synchronized void replaceEntity(EntityAvatar oldEntity, EntityAvatar newEntity) {
        this.removeEntityDirectly(oldEntity);
        this.addEntityDirectly(newEntity);
        this.broadcastPacket(
                new PacketSceneEntityDisappearNotify(oldEntity, VisionType.VisionType_VISION_REPLACE));
        this.broadcastPacket(
                new PacketSceneEntityAppearNotify(
                        newEntity, VisionType.VisionType_VISION_REPLACE, oldEntity.getId()));
    }

    public void showOtherEntities(Player player) {
        GameEntity currentEntity = player.getTeamManager().getCurrentAvatarEntity();
        List<GameEntity> entities =
                this.getEntities().values().stream()
                        .filter(entity -> entity != currentEntity)
                        .filter(
                                gameEntity ->
                                        !(gameEntity instanceof Rebornable rebornable) || !rebornable.isInCD())
                        .toList();

        player.sendPacket(new PacketSceneEntityAppearNotify(entities, VisionType.VisionType_VISION_MEET));
    }

    /** Hits seen, hits whose target this server does not know, and hits that dealt damage. */
    private static final java.util.concurrent.atomic.AtomicLong hitsSeen =
            new java.util.concurrent.atomic.AtomicLong();

    private static final java.util.concurrent.atomic.AtomicLong hitsNoTarget =
            new java.util.concurrent.atomic.AtomicLong();

    private static final java.util.concurrent.atomic.AtomicLong hitsApplied =
            new java.util.concurrent.atomic.AtomicLong();

    private static volatile long lastHitReport = 0;

    /**
     * Says once every few seconds how the hits arriving are turning out.
     *
     * <p>"Attacks do nothing" has three quite different causes - the client sending no hits, the
     * hits naming entities this server has never heard of, or damage being applied and ignored - and
     * from the outside they look identical. The counts separate them without the debug flood.
     */
    private static void reportHits() {
        var now = System.currentTimeMillis();
        if (now - lastHitReport < 5000) return;
        lastHitReport = now;

        var seen = hitsSeen.getAndSet(0);
        if (seen == 0) return;

        Grasscutter.getLogger()
                .info(
                        "[Combat] {} hit(s) in the last few seconds: {} applied, {} named an entity this server does"
                                + " not have.",
                        seen,
                        hitsApplied.getAndSet(0),
                        hitsNoTarget.getAndSet(0));
    }

    public void handleAttack(AttackResult result) {
        hitsSeen.incrementAndGet();
        reportHits();

        GameEntity target = getEntityById(result.getDefenseId());
        ElementType attackType = ElementType.getTypeByValue(result.getElementType());

        if (target == null) {
            hitsNoTarget.incrementAndGet();
            // 6000 lines of this in a single session, each one dumping a proto for a hit that was
            // going nowhere anyway. Behind isDebugEnabled so the dump is not built when unwanted.
            var logger = Grasscutter.getLogger();
            if (logger.isDebugEnabled()) {
                logger.debug(
                        "handleAttack: target not found defenseId={} attackerId={} damage={} unknownFields={}",
                        result.getDefenseId(),
                        result.getAttackerId(),
                        result.getDamage(),
                        result.getUnknownFields().toString().replaceAll("\\s+", " "));
            }
            return;
        }

        hitsApplied.incrementAndGet();

        if (this.isOceanidPlatformEntity(target)) {
            this.hardenOceanidPlatform((EntityGadget) target);
            return;
        }
        if (target instanceof EntityAvatar) {
            if (((EntityAvatar) target).getPlayer().isInGodMode()) {
                return;
            }
        }
        if (target instanceof EntityMonster monster && this.isGoldenWolflordMonster(monster)) {
            if (this.handleGoldenWolflordVirtualDamage(monster, result.getDamage(), result.getAttackerId())) {
                return;
            }
        }
        if (target instanceof EntityMonster monster && this.isIcewindFallbackMonster(monster)) {
            if (this.handleIcewindSuiteVirtualDamage(monster, result.getDamage(), result.getAttackerId())) {
                return;
            }
        }

        GameEntity attacker = getEntityById(result.getAttackerId());
        if (attacker instanceof EntityClientGadget && target instanceof EntityAvatar) {
            if (target.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP_DEBTS) > 0f) return;
            float curHp = target.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
            float capped = Math.min(result.getDamage(), curHp - 1f);
            if (capped > 0) target.damage(capped, result.getAttackerId(), attackType);
            return;
        }

        if (target instanceof EntityAvatar avatar) {
            if (avatar.getPlayer()
            .getAbilityManager()
            .isAbilityInvulnerable()) {
                return;
            }
        }

        target.damage(result.getDamage(), result.getAttackerId(), attackType);

        if (attacker instanceof EntityAvatar arlecAttacker
                && arlecAttacker.getAvatar().getAvatarId() == 10000096
                && !(target instanceof EntityAvatar)) {
            reduceArlecchinoBoL(arlecAttacker);
        }

        if (attacker instanceof EntityAvatar clorindeAttacker
                && clorindeAttacker.getAvatar().getAvatarId() == 10000098
                && !(target instanceof EntityAvatar)) {
            reduceClorindeBoL(clorindeAttacker);
        }
    }

    private void reduceClorindeBoL(EntityAvatar clorinde) {
        float curDebt = clorinde.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP_DEBTS);
        if (curDebt <= 0f) return;
        float reduction = curDebt * 0.015f;
        float newDebt = Math.max(0f, curDebt - reduction);
        float change = newDebt - curDebt;
        clorinde.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP_DEBTS, newDebt);
        broadcastPacket(new PacketEntityFightPropUpdateNotify(clorinde, FightProperty.FIGHT_PROP_CUR_HP_DEBTS));
        var debtsReason = newDebt <= 0f
            ? ChangeHpDebtsReasonOuterClass.ChangeHpDebtsReason.CHANGE_HP_DEBTS_REASON_CHANGE_HP_DEBTS_PAY_FINISH
            : ChangeHpDebtsReasonOuterClass.ChangeHpDebtsReason.CHANGE_HP_DEBTS_REASON_CHANGE_HP_DEBTS_PAY;
        broadcastPacket(new PacketEntityFightPropChangeReasonNotify(
            clorinde,
            FightProperty.FIGHT_PROP_CUR_HP_DEBTS,
            change,
            PropChangeReasonOuterClass.PropChangeReason.PropChangeReason_PROP_CHANGE_ABILITY,
            debtsReason
        ));
    }

    private void reduceArlecchinoBoL(EntityAvatar arlecchino) {
        float curDebt = arlecchino.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP_DEBTS);
        if (curDebt <= 0f) return;
        float reduction = curDebt * 0.024f;
        float newDebt = Math.max(0f, curDebt - reduction);
        float change = newDebt - curDebt;
        arlecchino.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP_DEBTS, newDebt);
        broadcastPacket(new PacketEntityFightPropUpdateNotify(arlecchino, FightProperty.FIGHT_PROP_CUR_HP_DEBTS));
        var debtsReason = newDebt <= 0f
            ? ChangeHpDebtsReasonOuterClass.ChangeHpDebtsReason.CHANGE_HP_DEBTS_REASON_CHANGE_HP_DEBTS_PAY_FINISH
            : ChangeHpDebtsReasonOuterClass.ChangeHpDebtsReason.CHANGE_HP_DEBTS_REASON_CHANGE_HP_DEBTS_PAY;
        broadcastPacket(new PacketEntityFightPropChangeReasonNotify(
            arlecchino,
            FightProperty.FIGHT_PROP_CUR_HP_DEBTS,
            change,
            PropChangeReasonOuterClass.PropChangeReason.PropChangeReason_PROP_CHANGE_ABILITY,
            debtsReason
        ));
    }

    public void killEntity(GameEntity target) {
        killEntity(target, 0);
    }

    public void killEntity(GameEntity target, int attackerId) {
        GameEntity attacker = null;

        if (attackerId > 0) {
            attacker = getEntityById(attackerId);
        }

        if (this.isOceanidPlatformEntity(target)) {
            this.hardenOceanidPlatform((EntityGadget) target);
            return;
        }

        if (attacker != null) {

            if (attacker instanceof EntityClientGadget gadgetAttacker) {
                var clientGadgetOwner = getEntityById(gadgetAttacker.getOwnerEntityId());
                if (clientGadgetOwner instanceof EntityAvatar) {
                    ((EntityClientGadget) attacker)
                            .getOwner()
                            .getCodex()
                            .checkAnimal(target, CodexAnimalData.CountType.CODEX_COUNT_TYPE_KILL);
                }
            } else if (attacker instanceof EntityAvatar avatarAttacker) {
                avatarAttacker
                        .getPlayer()
                        .getCodex()
                        .checkAnimal(target, CodexAnimalData.CountType.CODEX_COUNT_TYPE_KILL);
            }
        }

        this.broadcastPacket(new PacketLifeStateChangeNotify(attackerId, target, LifeState.LIFE_DEAD));

        // Activity watchers count kills. The attacker may be a summon or a client gadget, so credit
        // the avatar that actually owns it rather than the entity that landed the hit.
        if (target instanceof EntityMonster killed
                && (attacker != null ? attacker.getTrueOwner() : null)
                        instanceof EntityAvatar avatarAttacker) {
            var monsterId = String.valueOf(killed.getMonsterData().getId());
            var activityManager = avatarAttacker.getPlayer().getActivityManager();
            activityManager.triggerWatcher(WatcherTriggerType.TRIGGER_BATTLE_FOR_MONSTER_DIE_OR, monsterId);
            activityManager.triggerWatcher(
                    WatcherTriggerType.TRIGGER_KILL_MONSTERS_WITHOUT_VEHICLE, monsterId);
        }

        var world = this.getWorld();
        if (target instanceof EntityMonster monster
                && this.getSceneType() != SceneType.SCENE_DUNGEON
                && !this.isOceanidFallbackBody(monster)) {

            // For regular monsters, require an attacker to trigger drops (prevents drops on
            // script-kills of non-combat entities). Wildlife always attempts drops - it may be
            // killed by traps or scripts.
            boolean isAnimal = monster.getMonsterData().getType() == MonsterType.MONSTER_ENV_ANIMAL;
            boolean shouldDrop = attacker != null || isAnimal;

            if (shouldDrop) {
                boolean handled = false;
                var legacyDrops = world.getServer().getDropSystemLegacy().getDropData();

                // Static spawns and the Icewind fallback bosses carry no script metadata; the
                // hand-made Drop.json is the table that knows them.
                if (monster.getMetaMonster() == null
                        && (monster.getSpawnEntry() != null || this.isIcewindFallbackMonster(monster))
                        && legacyDrops.containsKey(monster.getMonsterData().getId())) {
                    world.getServer().getDropSystemLegacy().callDrop(monster);
                    handled = true;
                }

                if (!handled && !world.getServer().getDropSystem().handleMonsterDrop(monster)) {
                    if (isAnimal) {
                        Grasscutter.getLogger()
                                .debug(
                                        "No drop table entry for wildlife monster_id = {}, kill_drop_id = {}.",
                                        monster.getMonsterData().getId(),
                                        monster.getMonsterData().getKillDropId());
                    } else if (monster.getMetaMonster() != null) {
                        Grasscutter.getLogger()
                                .debug(
                                        "Can not solve monster drop: drop_id = {}, drop_tag = {}. Falling back to legacy drop system.",
                                        monster.getMetaMonster().drop_id,
                                        monster.getMetaMonster().drop_tag);
                        world.getServer().getDropSystemLegacy().callDrop(monster);
                    } else {
                        Grasscutter.getLogger()
                                .debug(
                                        "Can not solve static monster drop: monster_id = {}, kill_drop_id = {}. Falling back to legacy drop system.",
                                        monster.getMonsterData().getId(),
                                        monster.getMonsterData().getKillDropId());
                        world.getServer().getDropSystemLegacy().callDrop(monster);
                    }
                }
            }
        }

        if (target instanceof EntityGadget gadget) {
            if (gadget.getMetaGadget() != null) {
                world
                        .getServer()
                        .getDropSystem()
                        .handleChestDrop(
                                gadget.getMetaGadget().drop_id, gadget.getMetaGadget().drop_count, gadget);
            }
        }

        this.removeEntity(target);

        if (target instanceof EntityClientGadget cg && cg.getOwner() != null) {
            cg.getOwner().getTeamManager().getGadgets().remove(cg);
        }

        target.onDeath(attackerId);

        // A commission that asks for kills counts them here, by the group the monster belongs to.
        if (target instanceof EntityMonster monster) {
            this.handleOceanidFallbackMonsterDeath(monster, attackerId);

            var host = this.getWorld().getHost();
            if (host != null && host.getDailyTaskManager() != null) {
                host.getDailyTaskManager()
                        .onMonsterDeath(this, monster.getGroupId(), monster.getConfigId(), attackerId);
            }
        }

        this.triggerDungeonEvent(
                DungeonPassConditionType.DUNGEON_COND_KILL_MONSTER_COUNT, ++killedMonsterCount);
    }

    public void onTick() {

        if (this.getSceneType() == SceneType.SCENE_HOME_WORLD
                || this.getSceneType() == SceneType.SCENE_HOME_ROOM) {
            this.finishLoading();
            return;
        }

        // Every stage stands on its own. A scene whose scripts are incomplete used to throw on the
        // way in and never reach the entity loop below, so nothing in the scene moved, died or
        // despawned - and the player was left in a world that had quietly stopped.
        if (!isPaused) stage("the scheduler", () -> this.getScheduler().runTasks());

        // Streaming does not need the full tick rate - it answers "which groups are near the
        // player", and a player cannot outrun half a second of it. The timers and triggers below
        // do need it, which is why only this part is throttled.
        var nowMs = System.currentTimeMillis();
        if (nowMs - this.lastStreamCheck >= 500L) {
            this.lastStreamCheck = nowMs;
            stage(
                "loading groups",
                () -> {
                    // checkSpawns is the fallback for scenes that have no scripts, so it must not
                    // run while the scripts are merely still loading - init() runs on its own
                    // thread, and every spawn in Spawns.json/GadgetSpawns.json belongs to a scene
                    // that does have scripts. Spawning during that window duplicated those
                    // monsters and gadgets against the scripted copies, and nothing cleaned the
                    // extras up: checkSpawns owns the removal pass, and it stops running the
                    // moment checkGroups takes over.
                    if (this.getScriptManager().isInit()) this.checkGroups();
                    else if (this.getScriptManager().isInitAttempted()) this.checkSpawns();
                });
        }

        stage("checking regions", () -> this.scriptManager.checkRegions());

        if (challenge != null) stage("the challenge timer", () -> challenge.onCheckTimeOut());

        var sceneTime = getSceneTimeSeconds();

        // getEntities() is already concurrent, so it is iterated in place rather than copied
        // wholesale every tick - at a 200ms tick that copy was the scene's largest allocation.
        this.getEntities()
                .forEach(
                        (eid, e) ->
                                stage(
                                        "an entity's tick",
                                        () -> {
                                            if (!e.isAlive()) this.getEntities().remove(eid);
                                            else e.onTick(sceneTime);
                                        }));

        stage("the blossoms", () -> blossomManager.onTick());

        stage(
                "the tower",
                () -> {
                    // Ticked with nobody here this used to walk off the end of an empty list.
                    var host = this.players.isEmpty() ? null : this.players.get(0);
                    var towerManager = host != null ? host.getTowerManager() : null;
                    if (towerManager != null && towerManager.isInProgress()) towerManager.onTick();
                });

        stage(
                "the world boss fallbacks",
                () -> {
                    this.processPendingIcewindSuiteArenaTeleports();

                    var bossNow = System.currentTimeMillis();
                    if (bossNow - this.lastBossFallbackSlowCheck >= 20_000L) {
                        this.lastBossFallbackSlowCheck = bossNow;
                        this.checkIcewindSuiteFallbackAntiStall(sceneTime);
                        this.checkIcewindSuiteFallbackReset();
                        this.checkGoldenWolflordFallbackWeatherState();
                    }
                    if (bossNow - this.lastBossFallbackFastCheck >= 5_000L) {
                        this.lastBossFallbackFastCheck = bossNow;
                        this.checkOceanidFallbackWeather();
                        this.checkOceanidFallbackEncounter();
                    }
                });

        stage("the npc groups", this::checkNpcGroup);
        stage("finishing loading", this::finishLoading);
        stage("respawning players", this::checkPlayerRespawn);

        this.tickCount++;
        var now = System.currentTimeMillis();
        if (now - this.lastTimeNotify >= 10_000L) {
            this.lastTimeNotify = now;
            stage("the time notify", () -> this.broadcastPacket(new PacketSceneTimeNotify(this)));
        }
    }

    /** Stages of a tick already reported as failing, so the log says each one once. */
    private final Set<String> reportedStages = ConcurrentHashMap.newKeySet();

    /**
     * Runs one stage of the tick, keeping a failure in it from stopping the others.
     *
     * <p>Reported once per stage per scene: a scene that throws does it every second, and the log is
     * more useful with one copy of the reason than three thousand.
     */
    private void stage(String name, Runnable body) {
        try {
            body.run();
        } catch (Throwable e) {
            if (this.reportedStages.add(name)) {
                Grasscutter.getLogger()
                        .error("Scene {} threw during {}; the rest of the tick still ran.", this.getId(), name, e);
            } else {
                Grasscutter.getLogger().debug("Scene {} threw during {} again.", this.getId(), name, e);
            }
        }
    }

    protected void checkPlayerRespawn() {
        if (this.getScriptManager().getConfig() == null) return;
        var diePos = this.getScriptManager().getConfig().die_y;

        this.players.forEach(
                player -> {
                    if (this.getScriptManager().getConfig() == null) return;

                    if (diePos >= player.getPosition().getY()) {

                        this.respawnPlayer(player);
                    }
                });

        this.getEntities()
                .forEach(
                        (id, entity) -> {
                            if (diePos >= entity.getPosition().getY()) {
                                this.killEntity(entity);
                            }
                        });
    }

    public Position getDefaultLocation(Player player) {
        val defaultPosition = getScriptManager().getConfig().born_pos;
        return defaultPosition != null ? defaultPosition : player.getPosition();
    }

    public Position getDefaultRotation(Player player) {
        var defaultRotation = this.getScriptManager().getConfig().born_rot;
        return defaultRotation != null ? defaultRotation : player.getRotation();
    }

    private Position getRespawnLocation(Player player) {

        var lastCheckpointPos = dungeonManager != null ? dungeonManager.getRespawnLocation() : null;
        return lastCheckpointPos != null ? lastCheckpointPos : getDefaultLocation(player);
    }

    private Position getRespawnRotation(Player player) {
        var lastCheckpointRot =
                this.dungeonManager != null ? this.dungeonManager.getRespawnRotation() : null;
        return lastCheckpointRot != null ? lastCheckpointRot : this.getDefaultRotation(player);
    }

    public boolean respawnPlayer(Player player) {

        player.getTeamManager().applyVoidDamage();

        var targetPos = getRespawnLocation(player);
        var targetRot = getRespawnRotation(player);
        var teleportProps =
                TeleportProperties.builder()
                        .sceneId(getId())
                        .teleportTo(targetPos)
                        .teleportRot(targetRot)
                        .teleportType(PlayerTeleportEvent.TeleportType.INTERNAL)
                        .enterType(EnterTypeOuterClass.EnterType.EnterType_ENTER_GOTO)
                        .enterReason(
                                dungeonManager != null ? EnterReason.DungeonReviveOnWaypoint : EnterReason.Revival);

        return this.getWorld().transferPlayerToScene(player, teleportProps.build());
    }

    public void finishLoading() {
        if (this.finishedLoading) return;

        this.finishedLoading = true;
        this.afterLoadedCallbacks.forEach(Runnable::run);
        this.afterLoadedCallbacks.clear();
    }

    public void runWhenFinished(Runnable runnable) {
        if (this.isFinishedLoading()) {
            runnable.run();
            return;
        }

        this.afterLoadedCallbacks.add(runnable);
    }

    public void playerSceneInitialized(Player player) {

        if (!player.equals(this.getHost())) return;

        this.afterHostInitCallbacks.forEach(Runnable::run);
        this.afterHostInitCallbacks.clear();
    }

    public void runWhenHostInitialized(Runnable runnable) {
        if (this.isFinishedLoading()) {
            runnable.run();
            return;
        }

        this.afterHostInitCallbacks.add(runnable);
    }

    public int getEntityLevel(int baseLevel, int worldLevelOverride) {
        int level = worldLevelOverride > 0 ? worldLevelOverride + baseLevel - 22 : baseLevel;
        level = Math.min(level, 100);
        level = level <= 0 ? 1 : level;

        return level;
    }

    public int getLevelForMonster(int configId, int defaultLevel) {
        if (getDungeonManager() != null) {
            return getDungeonManager().getLevelForMonster(configId);
        } else if (getWorld().getWorldLevel() > 0) {
            var worldLevelData = GameData.getWorldLevelDataMap().get(getWorld().getWorldLevel());

            if (worldLevelData != null) {
                return worldLevelData.getMonsterLevel();
            }
        }
        return defaultLevel;
    }

    public void checkNpcGroup() {
        Set<SceneNpcBornEntry> npcBornEntries = ConcurrentHashMap.newKeySet();
        for (Player player : this.getPlayers()) {
            npcBornEntries.addAll(loadNpcForPlayer(player));
        }

        this.npcBornEntrySet = npcBornEntries;
    }

    public void checkSpawns() {
        Set<SpawnDataEntry.GridBlockId> loadedGridBlocks = new HashSet<>();
        for (Player player : this.getPlayers()) {
            Collections.addAll(
                    loadedGridBlocks,
                    SpawnDataEntry.GridBlockId.getAdjacentGridBlockIds(
                            player.getSceneId(), player.getPosition()));
        }

        Set<SpawnDataEntry.GridBlockId> leavingBlocks = new HashSet<>(this.loadedGridBlocks);
        leavingBlocks.removeAll(loadedGridBlocks);
        if (!leavingBlocks.isEmpty()) {
            this.getDeadSpawnedEntities().removeIf(entry -> leavingBlocks.contains(entry.getBlockId()));
        }
        if (this.loadedGridBlocks.containsAll(
                loadedGridBlocks)) {
            return;
        }
        this.loadedGridBlocks = loadedGridBlocks;
        var spawnLists = GameDepot.getSpawnLists();
        Set<SpawnDataEntry> visible = new HashSet<>();
        for (var block : loadedGridBlocks) {
            var spawns = spawnLists.get(block);
            if (spawns != null) {
                visible.addAll(spawns);
            }
        }

        // An outcrop the host already harvested today must not return before the daily reset, so
        // its spawn data entries are skipped as well.
        visible.removeIf(
                entry -> entry.getGroup() != null
                        && this.blossomManager.isCampHarvested(entry.getGroup().getGroupId()));
        visible.removeIf(this::isPrematureGoldenWolflordBlossomSpawn);

        WorldLevelData worldLevelData = GameData.getWorldLevelDataMap().get(getWorld().getWorldLevel());
        int worldLevelOverride = 0;

        if (worldLevelData != null) {
            worldLevelOverride = worldLevelData.getMonsterLevel();
        }

        List<GameEntity> toAdd = new ArrayList<>();
        List<GameEntity> toRemove = new ArrayList<>();
        var spawnedEntities = this.getSpawnedEntities();
        for (SpawnDataEntry entry : visible) {

            // A permanent pickup the host has already taken must not come back, however many times
            // the block reloads or the player relogs.
            if (entry.isPermanentPickup()) {
                var host = this.getWorld() == null ? null : this.getWorld().getHost();
                if (host != null && host.getCollectedPickups().contains(entry.getPersistentKey())) {
                    continue;
                }
            }

            if (!spawnedEntities.contains(entry) && !this.getDeadSpawnedEntities().contains(entry)) {

                GameEntity entity = null;

                if (entry.getMonsterId() > 0) {
                    MonsterData data = GameData.getMonsterDataMap().get(entry.getMonsterId());
                    if (data == null) continue;

                    int level = this.getEntityLevel(entry.getLevel(), worldLevelOverride);

                    EntityMonster monster =
                            new EntityMonster(this, data, entry.getPos(), entry.getRot(), level);
                    monster.setGroupId(entry.getGroup().getGroupId());
                    monster.setPoseId(entry.getPoseId());
                    monster.setConfigId(entry.getConfigId());
                    monster.setSpawnEntry(entry);

                    entity = monster;
                } else if (entry.getGadgetId() > 0) {
                    EntityGadget gadget =
                            new EntityGadget(this, entry.getGadgetId(), entry.getPos(), entry.getRot());
                    gadget.setGroupId(entry.getGroup().getGroupId());
                    gadget.setConfigId(entry.getConfigId());
                    gadget.setSpawnEntry(entry);
                    int state = entry.getGadgetState();
                    if (state > 0) {
                        gadget.setState(state);
                    }
                    gadget.buildContent();

                    gadget.setFightProperty(FightProperty.FIGHT_PROP_BASE_HP, Float.POSITIVE_INFINITY);
                    gadget.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, Float.POSITIVE_INFINITY);
                    gadget.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, Float.POSITIVE_INFINITY);

                    entity = gadget;
                    blossomManager.initBlossom(gadget);
                }

                if (entity == null) continue;

                toAdd.add(entity);
                spawnedEntities.add(entry);
            }
        }

        for (GameEntity entity : this.getEntities().values()) {
            var spawnEntry = entity.getSpawnEntry();
            if (spawnEntry != null
                    && !(entity instanceof EntityWeapon)
                    && !visible.contains(spawnEntry)) {
                toRemove.add(entity);
                spawnedEntities.remove(spawnEntry);
            }
        }

        if (toAdd.size() > 0) {
            toAdd.forEach(this::addEntityDirectly);
            this.broadcastPacket(new PacketSceneEntityAppearNotify(toAdd, VisionType.VisionType_VISION_BORN));
        }

        if (toRemove.size() > 0) {
            toRemove.forEach(this::removeEntityDirectly);
            this.broadcastPacket(
                    new PacketSceneEntityDisappearNotify(toRemove, VisionType.VisionType_VISION_REMOVE));
            blossomManager.recycleGadgetEntity(toRemove);
        }
    }

    public List<SceneBlock> getPlayerActiveBlocks(Player player) {

        return SceneIndexManager.queryNeighbors(
                getScriptManager().getBlocksIndex(),
                player.getPosition().toXZDoubleArray(),
                Grasscutter.getConfig().server.game.loadEntitiesForPlayerRange);
    }

    public Set<Integer> getPlayerActiveGroups(Player player) {

        Position playerPosition = player.getPosition();
        Set<Integer> activeGroups = new HashSet<>();
        for (int i = 0; i < 4; i++) {
            Grid grid = getScriptManager().getGroupGrids().get(i);

            activeGroups.addAll(grid.getNearbyGroups(i, playerPosition));
        }

        return activeGroups;
    }

    public boolean loadBlock(SceneBlock block) {
        if (this.loadedBlocks.contains(block)) return false;

        this.onLoadBlock(block, this.players);
        this.loadedBlocks.add(block);
        return true;
    }

    public void checkGroups() {
        Set<Integer> visible =
                this.players.stream()
                        .map(this::getPlayerActiveGroups)
                        .flatMap(Collection::stream)
                        .collect(Collectors.toSet());

        for (var group : this.loadedGroups) {
            if (!visible.contains(group.id) && !group.dynamic_load && !group.dontUnload)
                unloadGroup(scriptManager.getBlocks().get(group.block_id), group.id);
        }

        var toLoad =
                visible.stream()
                        .filter(g -> this.loadedGroups.stream().noneMatch(gr -> gr.id == g))
                        .map(
                                g -> {
                                    for (var b : scriptManager.getBlocks().values()) {
                                        loadBlock(b);
                                        SceneGroup group = b.groups.getOrDefault(g, null);
                                        if (group == null) continue;
                                        if (!group.dynamic_load) return group;

                                        /*
                                         * Ley line outcrop camps are flagged dynamic_load in every
                                         * region, even though they are plain overworld content.
                                         * Quests own the other dynamic groups, but the camps have
                                         * to stream in with the player - otherwise an outcrop only
                                         * exists where the hand written spawn data covers it.
                                         */
                                        if (BlossomManager.isBlossomCampGroup(group.id)) {
                                            if (!group.isLoaded()) group.load(this.getId());
                                            if (group.init_config != null && group.init_config.suite > 0) {
                                                return group;
                                            }
                                        }
                                    }

                                    return null;
                                })
                        .filter(Objects::nonNull)
                        .toList();

        this.onLoadGroup(toLoad);
        if (!toLoad.isEmpty()) this.onRegisterGroups();
    }

    public void onLoadBlock(SceneBlock block, List<Player> players) {
        this.getScriptManager().loadBlockFromScript(block);
        scriptManager.getLoadedGroupSetPerBlock().put(block.id, new HashSet<>());

        Grasscutter.getLogger().trace("Scene {} block {} loaded.", this.getId(), block.id);
    }

    public int loadDynamicGroup(int group_id) {
        SceneGroup group = getScriptManager().getGroupById(group_id);
        if (group == null) return -1;

        this.onLoadGroup(new ArrayList<>(List.of(group)));

        if (GameData.getGroupReplacements().containsKey(group_id)) onRegisterGroups();

        if (group.init_config == null) return -1;
        return group.init_config.suite;
    }

    public boolean unregisterDynamicGroup(int groupId) {
        var group = getScriptManager().getGroupById(groupId);
        if (group == null) return false;

        var block = getScriptManager().getBlocks().get(group.block_id);
        this.unloadGroup(block, groupId);
        return true;
    }

    public void onRegisterGroups() {
        var sceneGroups = this.loadedGroups;
        var sceneGroupMap =
                sceneGroups.stream().collect(Collectors.toMap(item -> item.id, item -> item));
        var sceneGroupsIds = sceneGroups.stream().map(group -> group.id).toList();
        var dynamicGroups =
                sceneGroups.stream().filter(group -> group.dynamic_load).map(group -> group.id).toList();

        var nodes = new ArrayList<KahnsSort.Node>();
        var groupList = new ArrayList<Integer>();
        GameData.getGroupReplacements().values().stream()
                .filter(replacement -> dynamicGroups.contains(replacement.id))
                .forEach(
                        replacement -> {
                            Grasscutter.getLogger().debug("Graph ordering replacement {}", replacement);
                            replacement.replace_groups.forEach(
                                    group -> {
                                        nodes.add(new KahnsSort.Node(replacement.id, group));
                                        if (!groupList.contains(group)) groupList.add(group);
                                    });

                            if (!groupList.contains(replacement.id)) groupList.add(replacement.id);
                        });

        KahnsSort.Graph graph = new KahnsSort.Graph(nodes, groupList);
        List<Integer> dynamicGroupsOrdered = KahnsSort.doSort(graph);

        dynamicGroupsOrdered.forEach(
                group -> {
                    if (GameData.getGroupReplacements().containsKey((int) group)) {
                        var data = GameData.getGroupReplacements().get((int) group);
                        var sceneGroupReplacement =
                                this.loadedGroups.stream().filter(g -> g.id == group).findFirst().orElseThrow();
                        if (sceneGroupReplacement.is_replaceable != null) {
                            var it = data.replace_groups.iterator();
                            while (it.hasNext()) {
                                var replace_group = it.next();
                                if (!sceneGroupsIds.contains(replace_group)) continue;

                                SceneGroup sceneGroup = sceneGroupMap.get(replace_group);
                                if (sceneGroup != null
                                        && sceneGroup.is_replaceable != null
                                        && ((sceneGroup.is_replaceable.value
                                                        && sceneGroup.is_replaceable.version
                                                                <= sceneGroupReplacement.is_replaceable.version)
                                                || sceneGroup.is_replaceable.new_bin_only)) {
                                    this.unloadGroup(
                                            scriptManager.getBlocks().get(sceneGroup.block_id), replace_group);
                                    it.remove();
                                    Grasscutter.getLogger().debug("Graph ordering: unloaded {}", replace_group);
                                }
                            }
                        }
                    }
                });
    }

    public void loadTriggerFromGroup(SceneGroup group, String triggerName) {

        this.getScriptManager()
                .registerTrigger(
                        group.triggers.values().stream()
                                .filter(p -> p.getName().contains(triggerName))
                                .toList());
        group.regions.values().stream()
                .filter(q -> q.config_id == Integer.parseInt(triggerName.substring(13)))
                .map(region -> new EntityRegion(this, region))
                .forEach(getScriptManager()::registerRegion);
    }

    public void onLoadGroup(List<SceneGroup> groups) {
        if (groups == null || groups.isEmpty()) {
            return;
        }

        for (var group : groups) {
            if (this.loadedGroups.contains(group)) continue;

            this.getScriptManager().loadGroupFromScript(group);
            if (!this.scriptManager.getLoadedGroupSetPerBlock().containsKey(group.block_id))
                this.onLoadBlock(scriptManager.getBlocks().get(group.block_id), players);
            this.scriptManager.getLoadedGroupSetPerBlock().get(group.block_id).add(group);
        }

        var entities = new ArrayList<GameEntity>();
        for (var group : groups) {
            if (this.loadedGroups.contains(group)) continue;

            if (group.init_config == null) {
                continue;
            }

            var groupInstance = this.getScriptManager().getGroupInstanceById(group.id);
            var cachedInstance = this.getScriptManager().getCachedGroupInstanceById(group.id);
            if (cachedInstance != null) {
                cachedInstance.setLuaGroup(group);
                groupInstance = cachedInstance;
            }

            this.getScriptManager()
                    .refreshGroup(groupInstance, 0, false);

            this.loadedGroups.add(group);

            /*
             * A ley line camp keeps its blossom operator out of its suites, because the real server
             * creates it when the camp is refreshed. Ask the blossom manager to do the same, so the
             * camps of every nation have an outcrop.
             */
            this.blossomManager.onCampGroupLoaded(group);
        }

        this.scriptManager.meetEntities(entities);
        groups.forEach(
                g -> scriptManager.callEvent(new ScriptArgs(g.id, EventType.EVENT_GROUP_LOAD, g.id)));

        Grasscutter.getLogger().trace("Scene {} loaded {} group(s)", this.getId(), groups.size());
    }

    public void unloadGroup(SceneBlock block, int group_id) {
        // Callers resolve the block via getBlocks().get(...), which yields null for a group whose
        // block was never loaded (dynamic groups in particular). Nothing below can run without it.
        if (block == null) {
            Grasscutter.getLogger()
                    .debug("unloadGroup: no block for group {} in scene {}", group_id, this.getId());
            return;
        }

        List<GameEntity> toRemove =
                this.getEntities().values().stream()
                        .filter(e -> e != null && (e.getBlockId() == block.id && e.getGroupId() == group_id))
                        .toList();

        if (toRemove.size() > 0) {
            toRemove.forEach(this::removeEntityDirectly);
            this.broadcastPacket(
                    new PacketSceneEntityDisappearNotify(toRemove, VisionType.VisionType_VISION_REMOVE));
        }

        // block.groups stays null until the block is actually loaded from script.
        var group = block.groups == null ? null : block.groups.get(group_id);
        if (group == null) {
            Grasscutter.getLogger()
                    .debug("unloadGroup: group {} is not part of block {}", group_id, block.id);
            return;
        }
        if (group.triggers != null) {
            group.triggers.values().forEach(getScriptManager()::deregisterTrigger);
        }
        if (group.regions != null) {
            group.regions.values().forEach(getScriptManager()::deregisterRegion);
        }
        if (challenge != null && group.id == challenge.getGroup().id) {
            challenge.fail();
        }

        // The per-block set is dropped from the map once it empties (below), so a later unload
        // targeting the same block finds no entry at all.
        var blockGroups = scriptManager.getLoadedGroupSetPerBlock().get(block.id);
        if (blockGroups != null) {
            blockGroups.remove(group);
            if (blockGroups.isEmpty()) {
                this.scriptManager.getLoadedGroupSetPerBlock().remove(block.id);
                Grasscutter.getLogger().trace("Scene {} block {} is unloaded.", this.getId(), block.id);
            }
        }
        this.loadedGroups.remove(group);

        this.broadcastPacket(new PacketGroupUnloadNotify(List.of(group_id)));
        this.scriptManager.unregisterGroup(group);
    }

    public void onPlayerCreateGadget(EntityClientGadget gadget) {
        var owner = gadget.getOwner();

        this.addEntityDirectly(gadget);
        owner.getTeamManager().getGadgets().add(gadget);

        for (var player : this.getPlayers()) {
            if (player != owner) {
                player.getSession().send(new PacketSceneEntityAppearNotify(gadget));
            }
        }
    }

    public void onPlayerDestroyGadget(int entityId) {
        GameEntity entity = getEntities().get(entityId);

        if (!(entity instanceof EntityClientGadget gadget)) {
            for (var player : this.getPlayers()) {
                player.getTeamManager().getGadgets().removeIf(g -> g.getId() == entityId);
            }
            return;
        }

        this.removeEntityDirectly(gadget);

        var owner = gadget.getOwner();
        owner.getTeamManager().getGadgets().remove(gadget);

        this.broadcastPacket(
                new PacketSceneEntityDisappearNotify(gadget, VisionType.VisionType_VISION_DIE));
    }

    public void broadcastPacket(BasePacket packet) {

        for (Player player : this.getPlayers()) {
            player.getSession().send(packet);
        }
    }

    public void broadcastPacketToOthers(Player excludedPlayer, BasePacket packet) {

        if (this.getPlayerCount() == 1 && this.getPlayers().get(0) == excludedPlayer) {
            return;
        }

        for (Player player : this.getPlayers()) {
            if (player == excludedPlayer) {
                continue;
            }

            player.getSession().send(packet);
        }
    }

    public void addItemEntity(int itemId, int amount, GameEntity bornForm) {
        ItemData itemData = GameData.getItemDataMap().get(itemId);
        if (itemData == null) {
            return;
        }
        if (itemData.isEquip()) {
            float range = (1.5f + (.05f * amount));
            for (int i = 0; i < amount; i++) {
                Position pos = bornForm.getPosition().nearby2d(range).addZ(.9f);
                EntityItem entity = new EntityItem(this, null, itemData, pos, 1);
                addEntity(entity);
            }
        } else {
            EntityItem entity =
                    new EntityItem(
                            this, null, itemData, bornForm.getPosition().clone().addZ(.9f), amount);
            addEntity(entity);
        }
    }

    private boolean statueGadgetsSpawned = false;

    /**
     * Spawns a gadget entity for every Statue of the Seven in this scene.
     *
     * <p>Scene points carry a gadgetId that nothing ever read, so no trans point has ever existed as
     * a server entity here. Ordinary waypoints do not need one - the client activates those by
     * itself - but statues are never offered at all, and an entity the client can see is the one
     * thing they were missing that waypoints do not need.
     */
    public synchronized void spawnStatueGadgets() {
        if (this.statueGadgetsSpawned) return;
        this.statueGadgetsSpawned = true;

        GameData.getScenePointEntryMap()
                .forEach(
                        (key, entry) -> {
                            if ((key >> 16) != this.getId()) return;

                            var point = entry.getPointData();
                            if (point.getGadgetId() <= 0) return;

                            // Two kinds of point carry a gadget the player is meant to walk up to and
                            // use: a Statue of the Seven, which maxSpringVolume marks out from an
                            // ordinary waypoint, and a doorway into an interior. Both need the gadget
                            // to exist before the client will offer the interaction at all.
                            if (point.getMaxSpringVolume() <= 0 && !point.isSceneJumpPoint()) return;
                            if (point.getPos() == null) return;

                            var gadget =
                                    new EntityGadget(
                                            this, point.getGadgetId(), point.getPos().clone(), point.getRot());
                            gadget.buildContent();

                            // Without these the gadget sits at zero HP, which the client draws as a
                            // damageable target - a red glow around the statue. The scene's own gadget
                            // spawner sets the same three, for the same reason.
                            gadget.setFightProperty(FightProperty.FIGHT_PROP_BASE_HP, Float.POSITIVE_INFINITY);
                            gadget.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, Float.POSITIVE_INFINITY);
                            gadget.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, Float.POSITIVE_INFINITY);

                            this.addEntity(gadget);
                        });
    }

    public void loadNpcForPlayerEnter(Player player) {
        this.npcBornEntrySet.addAll(loadNpcForPlayer(player));
    }

    private List<SceneNpcBornEntry> loadNpcForPlayer(Player player) {
        var pos = player.getPosition();
        var data = GameData.getSceneNpcBornData().get(getId());
        if (data == null) {
            return List.of();
        }

        var npcList =
                SceneIndexManager.queryNeighbors(
                        data.getIndex(),
                        pos.toDoubleArray(),
                        Grasscutter.getConfig().server.game.loadEntitiesForPlayerRange);

        var sceneNpcBornCanidates =
                npcList.stream().filter(i -> !this.npcBornEntrySet.contains(i)).toList();

        List<SceneNpcBornEntry> sceneNpcBornEntries = new ArrayList<>();
        sceneNpcBornCanidates.forEach(
                i -> {
                    var groupInstance = scriptManager.getGroupInstanceById(i.getGroupId());
                    if (groupInstance == null) return;
                    if (i.getSuiteIdList() != null
                            && !i.getSuiteIdList().contains(groupInstance.getActiveSuiteId())) return;
                    sceneNpcBornEntries.add(i);
                });

        if (sceneNpcBornEntries.size() > 0) {
            this.broadcastPacket(new PacketGroupSuiteNotify(sceneNpcBornEntries));
            Grasscutter.getLogger().trace("Loaded Npc Group Suite {}", sceneNpcBornEntries);
        }

        return npcList.stream()
                .filter(i -> this.npcBornEntrySet.contains(i) || sceneNpcBornEntries.contains(i))
                .toList();
    }

    public void loadGroupForQuest(List<QuestGroupSuite> sceneGroupSuite) {
        if (!scriptManager.isInit()) {
            return;
        }

        sceneGroupSuite.forEach(
                i -> {
                    var group = scriptManager.getGroupById(i.getGroup());
                    if (group == null) return;

                    var groupInstance = scriptManager.getGroupInstanceById(i.getGroup());
                    var suite = group.getSuiteByIndex(i.getSuite());
                    if (suite == null || groupInstance == null) {
                        return;
                    }

                    scriptManager.refreshGroup(groupInstance, i.getSuite(), false);
                });
    }

    public void unlockForce(int force) {
        this.unlockedForces.add(force);
        this.broadcastPacket(new PacketSceneForceUnlockNotify(force, true));
    }

    public void lockForce(int force) {
        this.unlockedForces.remove(force);
        this.broadcastPacket(new PacketSceneForceLockNotify(force));
    }

    public void selectWorktopOptionWith(SelectWorktopOptionReqOuterClass.SelectWorktopOptionReq req) {
        GameEntity entity = getEntityById(req.getGadgetEntityId());
        if (entity == null) {
            return;
        }

        if (entity instanceof EntityGadget gadget) {
            if (gadget.getContent() instanceof GadgetWorktop worktop) {
                boolean shouldDelete = worktop.onSelectWorktopOption(req);
                if (shouldDelete) {
                    entity.getScene().removeEntity(entity, VisionType.VisionType_VISION_REMOVE);
                }
            }
        }
    }

    public void saveGroups() {
        this.getScriptManager().getCachedGroupInstances().values().forEach(SceneGroupInstance::save);
    }

	// ---- World boss fallbacks (ported from LunaGC-Renewed): Icewind Suite, Golden Wolflord, Oceanid ----

	public void hideIcewindSuitePresenceProp() {
		if (this.getId() != ICEWIND_SCENE_ID) {
			return;
		}

		var prop = this.getEntityByConfigId(ICEWIND_PROP_CONFIG_ID, ICEWIND_GROUP_ID);

		if (prop != null) {
			this.removeEntity(prop, VisionType.VisionType_VISION_REMOVE);

			Grasscutter.getLogger()
					.debug(
							"[IcewindSuiteFallback] Hid Icewind Suite presence prop: entityId={}, configId={}, groupId={}",
							prop.getId(),
							prop.getConfigId(),
							prop.getGroupId());
		}
	}

	private void restoreIcewindSuitePresencePropIfMissing() {
		if (this.getId() != ICEWIND_SCENE_ID) {
			return;
		}

		if (this.getEntityByConfigId(ICEWIND_PROP_CONFIG_ID, ICEWIND_GROUP_ID) != null) {
			return;
		}

		EntityGadget prop =
				new EntityGadget(
						this,
						ICEWIND_PROP_GADGET_ID,
						ICEWIND_PROP_POS.clone(),
						ICEWIND_PROP_ROT.clone());

		prop.setGroupId(ICEWIND_GROUP_ID);
		prop.setBlockId(ICEWIND_BLOCK_ID);
		prop.setConfigId(ICEWIND_PROP_CONFIG_ID);
		prop.setState(0);

		this.addEntity(prop);

		Grasscutter.getLogger()
				.debug(
						"[IcewindSuiteFallback] Restored Icewind Suite presence prop: entityId={}, configId={}, groupId={}",
						prop.getId(),
						prop.getConfigId(),
						prop.getGroupId());
	}

	private void checkIcewindSuiteFallbackReset() {
		if (this.getId() != ICEWIND_SCENE_ID) {
			return;
		}

		boolean hasIcewindBoss =
				this.getEntities().values().stream()
						.filter(e -> e instanceof EntityMonster)
						.map(e -> (EntityMonster) e)
						.anyMatch(m -> ICEWIND_FALLBACK_MONSTER_IDS.contains(m.getMonsterData().getId()));

		boolean propMissing =
				this.getEntityByConfigId(ICEWIND_PROP_CONFIG_ID, ICEWIND_GROUP_ID) == null;

		if (!hasIcewindBoss && !propMissing) {
			return;
		}

		boolean playerNearArena =
				this.getPlayers().stream()
						.anyMatch(p -> p.getPosition().computeDistance(ICEWIND_PROP_POS) <= 120.0);

		// Do not reset while the player is still near the arena.
		if (playerNearArena) {
			return;
		}

		if (hasIcewindBoss) {
			List<GameEntity> icewindBosses =
					this.getEntities().values().stream()
							.filter(e -> e instanceof EntityMonster)
							.filter(
									e ->
											ICEWIND_FALLBACK_MONSTER_IDS.contains(
													((EntityMonster) e).getMonsterData().getId()))
							.toList();

			this.removeEntities(icewindBosses, VisionType.VisionType_VISION_REMOVE);

			Grasscutter.getLogger()
					.debug(
							"[IcewindSuiteFallback] Removed active Icewind fallback boss after player left arena.");
		}

		var talkEntity = this.getEntityByConfigId(ICEWIND_TALK_CONFIG_ID, ICEWIND_GROUP_ID);

		if (talkEntity instanceof EntityGadget talkGadget && talkGadget.getState() != 0) {
			talkGadget.updateState(0);
		}
		
		this.icewindFallbackVirtualHp.clear();
		this.icewindFallbackVirtualMaxHp.clear();
		this.icewindFallbackSpawnTimes.clear();
		this.icewindFallbackLastHpRatios.clear();
		
		this.restoreIcewindSuitePresencePropIfMissing();
		this.resetIcewindSuiteFallbackWeather();
		this.restoreIcewindSuitePresencePropIfMissing();
	}
	
	private boolean isIcewindFallbackMonster(EntityMonster monster) {
		return this.getId() == ICEWIND_SCENE_ID
				&& monster.getGroupId() == ICEWIND_GROUP_ID
				&& ICEWIND_FALLBACK_MONSTER_IDS.contains(monster.getMonsterData().getId());
	}

	private float getIcewindHpRatio(EntityMonster monster) {
		float curHp = monster.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
		float maxHp = monster.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);

		if (maxHp <= 0f) {
			return 1f;
		}

		return curHp / maxHp;
	}
	
	public void registerIcewindSuiteFallbackBoss(EntityMonster monster) {
		if (monster == null || !this.isIcewindFallbackMonster(monster)) {
			return;
		}

		float maxHp = monster.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);

		this.icewindFallbackSpawnTimes.put(monster.getId(), this.getSceneTimeSeconds());
		this.icewindFallbackLastHpRatios.put(monster.getId(), this.getIcewindHpRatio(monster));

		this.icewindFallbackVirtualMaxHp.putIfAbsent(monster.getId(), maxHp);
		this.icewindFallbackVirtualHp.putIfAbsent(monster.getId(), maxHp);

		this.setIcewindFallbackDisplayedHp(monster);
	}

	private void checkIcewindSuiteFallbackAntiStall(int sceneTime) {
		if (this.getId() != ICEWIND_SCENE_ID) {
			return;
		}

		var icewindBosses =
				this.getEntities().values().stream()
						.filter(e -> e instanceof EntityMonster)
						.map(e -> (EntityMonster) e)
						.filter(this::isIcewindFallbackMonster)
						.toList();

		if (icewindBosses.isEmpty()) {
			this.icewindFallbackVirtualHp.clear();
			this.icewindFallbackVirtualMaxHp.clear();
			this.icewindFallbackSpawnTimes.clear();
			this.icewindFallbackLastHpRatios.clear();
			return;
		}

		for (EntityMonster monster : icewindBosses) {
			if (!monster.isAlive()) {
				continue;
			}

			int bornTime =
					this.icewindFallbackSpawnTimes.computeIfAbsent(
							monster.getId(), id -> sceneTime);

			float currentRatio = this.getIcewindHpRatio(monster);
			float previousRatio =
					this.icewindFallbackLastHpRatios.getOrDefault(monster.getId(), currentRatio);

			boolean inClimaxHpZone = currentRatio <= ICEWIND_FALLBACK_CLIMAX_HP_RATIO;

			int refreshSeconds =
					inClimaxHpZone
							? ICEWIND_FALLBACK_LOW_HP_REFRESH_SECONDS
							: ICEWIND_FALLBACK_REFRESH_SECONDS;

			boolean timedRefresh = sceneTime - bornTime >= refreshSeconds;

			boolean crossedClimaxHpThreshold =
					previousRatio > ICEWIND_FALLBACK_CLIMAX_HP_RATIO
							&& currentRatio <= ICEWIND_FALLBACK_CLIMAX_HP_RATIO;

			this.icewindFallbackLastHpRatios.put(monster.getId(), currentRatio);

			if (timedRefresh || crossedClimaxHpThreshold) {
				this.refreshIcewindSuiteFallbackBoss(
						monster,
						sceneTime,
						timedRefresh
								? (inClimaxHpZone ? "low-hp-timer" : "timer")
								: "hp-threshold");
				return;
			}
		}

		var liveIds = icewindBosses.stream().map(EntityMonster::getId).collect(Collectors.toSet());
		this.icewindFallbackSpawnTimes.keySet().removeIf(id -> !liveIds.contains(id));
		this.icewindFallbackLastHpRatios.keySet().removeIf(id -> !liveIds.contains(id));
		this.icewindFallbackVirtualHp.keySet().removeIf(id -> !liveIds.contains(id));
		this.icewindFallbackVirtualMaxHp.keySet().removeIf(id -> !liveIds.contains(id));
	}
	
	private void refreshIcewindSuiteFallbackBoss(EntityMonster oldMonster, int sceneTime, String reason) {
		if (oldMonster == null || !oldMonster.isAlive()) {
			return;
		}

		int monsterId = oldMonster.getMonsterData().getId();

		var monsterData = GameData.getMonsterDataMap().get(monsterId);
		if (monsterData == null) {
			Grasscutter.getLogger()
					.warn("[IcewindSuiteFallback] Cannot refresh boss; missing monsterData for monsterId={}", monsterId);
			return;
		}

		float oldCurHp = oldMonster.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);

		if (oldCurHp <= 0f) {
			return;
		}

		float oldMaxHp = oldMonster.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
		float virtualHp = this.icewindFallbackVirtualHp.getOrDefault(oldMonster.getId(), oldMaxHp);
		float virtualMaxHp = this.icewindFallbackVirtualMaxHp.getOrDefault(oldMonster.getId(), oldMaxHp);

		Position pos = oldMonster.getBornPos().clone();
		Position rot = oldMonster.getRotation().clone();

		EntityMonster replacement =
				new EntityMonster(
						this,
						monsterData,
						pos,
						rot,
						oldMonster.getLevel());

		replacement.setGroupId(oldMonster.getGroupId());
		replacement.setBlockId(oldMonster.getBlockId());
		replacement.setConfigId(oldMonster.getConfigId());
		replacement.setCampId(oldMonster.getCampId());
		replacement.setCampType(oldMonster.getCampType());
		replacement.setPoseId(oldMonster.getPoseId());
		replacement.setAiId(oldMonster.getAiId());
		replacement.setOwnerEntityId(oldMonster.getOwnerEntityId());
		replacement.setSummonedTag(oldMonster.getSummonedTag());

		float replacementMaxHp = replacement.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);

		this.icewindFallbackVirtualHp.remove(oldMonster.getId());
		this.icewindFallbackVirtualMaxHp.remove(oldMonster.getId());
		this.icewindFallbackSpawnTimes.remove(oldMonster.getId());
		this.icewindFallbackLastHpRatios.remove(oldMonster.getId());

		this.icewindFallbackVirtualHp.put(replacement.getId(), Math.min(virtualHp, virtualMaxHp));
		this.icewindFallbackVirtualMaxHp.put(replacement.getId(), virtualMaxHp);

		replacement.setFightProperty(
				FightProperty.FIGHT_PROP_CUR_HP,
				replacementMaxHp * ICEWIND_FALLBACK_SAFE_HP_RATIO);
				
		this.removeEntity(oldMonster, VisionType.VisionType_VISION_REMOVE);
		this.addEntities(List.of(replacement), VisionType.VisionType_VISION_BORN);

		this.registerIcewindSuiteFallbackBoss(replacement);
		this.setIcewindFallbackDisplayedHp(replacement);

		Grasscutter.getLogger()
				.debug(
						"[IcewindSuiteFallback] Refreshed boss to avoid broken Climax: reason={}, oldEntityId={}, newEntityId={}, monsterId={}, virtualHp={}/{}, actualHp={}, pos={}",
						reason,
						oldMonster.getId(),
						replacement.getId(),
						monsterId,
						virtualHp,
						virtualMaxHp,
						replacement.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP),
						pos);
	}
	
	public void activateIcewindSuiteFallbackWeather() {
		if (this.getId() != ICEWIND_SCENE_ID) {
			return;
		}

		for (Player player : this.getPlayers()) {
			player.setWeather(ICEWIND_WEATHER_ID, ClimateType.CLIMATE_SUNNY);
		}

		this.icewindSuiteFallbackWeatherActive = true;

		Grasscutter.getLogger()
				.debug("[IcewindSuiteFallback] Set arena weather to {}", ICEWIND_WEATHER_ID);
	}

	public void resetIcewindSuiteFallbackWeather() {
		if (this.getId() != ICEWIND_SCENE_ID) {
			return;
		}

		if (!this.icewindSuiteFallbackWeatherActive) {
			return;
		}

		for (Player player : this.getPlayers()) {
			this.resetIcewindSuiteFallbackWeather(player);
		}
		
		this.icewindSuiteFallbackWeatherActive = false;
	}

	private void resetIcewindSuiteFallbackWeather(Player player) {
		if (player == null) {
			return;
		}

		player.setWeather(ICEWIND_DEFAULT_WEATHER_ID, ClimateType.CLIMATE_SUNNY);
	}

	public void teleportPlayerToIcewindSuiteArena(Player player) {
		if (player == null || player.getWorld() == null || player.getScene() != this) {
			return;
		}

		var teleportProps =
				TeleportProperties.builder()
						.sceneId(this.getId())
						.teleportType(PlayerTeleportEvent.TeleportType.COMMAND)
						.enterReason(EnterReason.Gm)
						.enterType(EnterTypeOuterClass.EnterType.EnterType_ENTER_GOTO)
						.teleportTo(ICEWIND_PLAYER_START_POS.clone())
						.teleportRot(ICEWIND_PLAYER_START_ROT.clone())
						.build();

		if (player.getWorld().transferPlayerToScene(player, teleportProps)) {
			player.sendPacket(new PacketScenePlayerLocationNotify(this));

			Grasscutter.getLogger()
					.debug(
							"[IcewindSuiteFallback] Teleported player {} near Icewind Suite arena: pos={}",
							player.getUid(),
							ICEWIND_PLAYER_START_POS);
		}
	}
	
	public void queueIcewindSuiteArenaTeleport(Player player, long delayMs) {
		if (player == null || player.getScene() != this || this.getId() != ICEWIND_SCENE_ID) {
			return;
		}

		this.pendingIcewindSuiteArenaTeleports.put(
				player.getUid(),
				System.currentTimeMillis() + delayMs);

		Grasscutter.getLogger()
				.debug(
						"[IcewindSuiteFallback] Queued delayed arena teleport for player {} in {}ms",
						player.getUid(),
						delayMs);
	}

	private void processPendingIcewindSuiteArenaTeleports() {
		if (this.getId() != ICEWIND_SCENE_ID || this.pendingIcewindSuiteArenaTeleports.isEmpty()) {
			return;
		}

		long now = System.currentTimeMillis();

		var iterator = this.pendingIcewindSuiteArenaTeleports.entrySet().iterator();

		while (iterator.hasNext()) {
			var entry = iterator.next();

			if (entry.getValue() > now) {
				continue;
			}

			iterator.remove();

			Player targetPlayer =
					this.getPlayers().stream()
							.filter(p -> p.getUid() == entry.getKey())
							.findFirst()
							.orElse(null);

			if (targetPlayer == null || targetPlayer.getScene() != this) {
				continue;
			}

			this.teleportPlayerToIcewindSuiteArena(targetPlayer);
		}
	}
	
	private void setIcewindFallbackDisplayedHp(EntityMonster monster) {
		if (monster == null || !this.isIcewindFallbackMonster(monster)) {
			return;
		}

		float maxHp = monster.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
		float virtualMaxHp = this.icewindFallbackVirtualMaxHp.getOrDefault(monster.getId(), maxHp);
		float virtualHp = this.icewindFallbackVirtualHp.getOrDefault(monster.getId(), virtualMaxHp);

		if (maxHp <= 0f || virtualMaxHp <= 0f) {
			return;
		}

		float virtualRatio = Math.max(0f, Math.min(1f, virtualHp / virtualMaxHp));

		// Keep the actual monster HP above the broken Climax threshold.
		// The visible HP bar will move between 100% and ~78%, then the boss dies when virtual HP reaches 0.
		float displayRatio =
				ICEWIND_FALLBACK_MIN_DISPLAY_HP_RATIO
						+ ((1f - ICEWIND_FALLBACK_MIN_DISPLAY_HP_RATIO) * virtualRatio);

		displayRatio = Math.max(ICEWIND_FALLBACK_MIN_DISPLAY_HP_RATIO, displayRatio);

		monster.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, maxHp * displayRatio);
		this.broadcastPacket(new PacketEntityFightPropUpdateNotify(monster, FightProperty.FIGHT_PROP_CUR_HP));
	}

	private boolean handleIcewindSuiteVirtualDamage(
			EntityMonster monster, float amount, int attackerId) {
		if (monster == null || !this.isIcewindFallbackMonster(monster)) {
			return false;
		}

		if (amount <= 0f || !monster.isAlive()) {
			return true;
		}

		float maxHp = monster.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
		float virtualMaxHp = this.icewindFallbackVirtualMaxHp.getOrDefault(monster.getId(), maxHp);
		float virtualHp = this.icewindFallbackVirtualHp.getOrDefault(monster.getId(), virtualMaxHp);

		virtualHp = Math.max(0f, virtualHp - amount);

		this.icewindFallbackVirtualMaxHp.put(monster.getId(), virtualMaxHp);
		this.icewindFallbackVirtualHp.put(monster.getId(), virtualHp);

		if (virtualHp <= 0f) {
			monster.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 0f);
			this.broadcastPacket(new PacketEntityFightPropUpdateNotify(monster, FightProperty.FIGHT_PROP_CUR_HP));

			this.icewindFallbackVirtualHp.remove(monster.getId());
			this.icewindFallbackVirtualMaxHp.remove(monster.getId());
			this.icewindFallbackSpawnTimes.remove(monster.getId());
			this.icewindFallbackLastHpRatios.remove(monster.getId());

			this.killEntity(monster, attackerId);
			return true;
		}

		this.setIcewindFallbackDisplayedHp(monster);

		Grasscutter.getLogger()
				.debug(
						"[IcewindSuiteFallback] Virtual damage: entityId={}, monsterId={}, damage={}, virtualHp={}/{}, actualHp={}",
						monster.getId(),
						monster.getMonsterData().getId(),
						amount,
						virtualHp,
						virtualMaxHp,
						monster.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));

		return true;
	}
	
	private boolean isGoldenWolflordMonster(EntityMonster monster) {
		return this.getId() == GOLDEN_WOLFLORD_SCENE_ID
				&& monster != null
				&& monster.getGroupId() == GOLDEN_WOLFLORD_GROUP_ID
				&& monster.getConfigId() == GOLDEN_WOLFLORD_CONFIG_ID
				&& monster.getMonsterData() != null
				&& monster.getMonsterData().getId() == GOLDEN_WOLFLORD_MONSTER_ID;
	}

	private boolean isPrematureGoldenWolflordBlossomSpawn(SpawnDataEntry entry) {
		if (entry == null || entry.getGroup() == null) {
			return false;
		}

		if (this.getId() != GOLDEN_WOLFLORD_SCENE_ID) {
			return false;
		}

		if (entry.getGroup().getGroupId() != GOLDEN_WOLFLORD_GROUP_ID) {
			return false;
		}

		return entry.getConfigId() == GOLDEN_WOLFLORD_BLOSSOM_CONFIG_ID
				&& entry.getGadgetId() == GOLDEN_WOLFLORD_BLOSSOM_GADGET_ID;
	}

	private void checkGoldenWolflordFallbackWeatherState() {
		if (this.getId() != GOLDEN_WOLFLORD_SCENE_ID) {
			return;
		}

		this.cleanupGoldenWolflordVirtualHp();

		boolean playerNearArena =
				this.getPlayers().stream()
						.anyMatch(
								player ->
										player.getPosition().computeDistance(GOLDEN_WOLFLORD_ARENA_POS)
												<= GOLDEN_WOLFLORD_WEATHER_RADIUS);

		boolean bossAlive =
				this.getEntities().values().stream()
						.anyMatch(
								entity ->
										entity instanceof EntityMonster monster
												&& this.isGoldenWolflordMonster(monster)
												&& monster.isAlive());

		if (playerNearArena && bossAlive) {
			this.activateGoldenWolflordFallbackWeather();
		} else {
			this.resetGoldenWolflordFallbackWeather();
		}
	}

	private void activateGoldenWolflordFallbackWeather() {
		if (this.getId() != GOLDEN_WOLFLORD_SCENE_ID) {
			return;
		}

		if (this.goldenWolflordWeatherActive) {
			return;
		}

		for (Player player : this.getPlayers()) {
			player.setWeather(
					GOLDEN_WOLFLORD_WEATHER_ID,
					ClimateType.CLIMATE_SUNNY);
		}

		this.goldenWolflordWeatherActive = true;

		Grasscutter.getLogger()
				.debug("[GoldenWolflordFallback] Set arena weather to {}", GOLDEN_WOLFLORD_WEATHER_ID);
	}

	private void resetGoldenWolflordFallbackWeather() {
		if (this.getId() != GOLDEN_WOLFLORD_SCENE_ID) {
			return;
		}

		if (!this.goldenWolflordWeatherActive) {
			return;
		}

		this.goldenWolflordWeatherActive = false;

		for (Player player : this.getPlayers()) {
			this.resetGoldenWolflordFallbackWeather(player);
		}
	}

	private void resetGoldenWolflordFallbackWeather(Player player) {
		if (player == null) {
			return;
		}

		player.setWeather(GOLDEN_WOLFLORD_DEFAULT_WEATHER_ID, ClimateType.CLIMATE_SUNNY);
	}

	private void cleanupGoldenWolflordVirtualHp() {
		var liveIds =
				this.getEntities().values().stream()
						.filter(entity -> entity instanceof EntityMonster)
						.map(entity -> (EntityMonster) entity)
						.filter(this::isGoldenWolflordMonster)
						.filter(EntityMonster::isAlive)
						.map(EntityMonster::getId)
						.collect(Collectors.toSet());

		this.goldenWolflordVirtualHp.keySet().removeIf(id -> !liveIds.contains(id));
		this.goldenWolflordVirtualMaxHp.keySet().removeIf(id -> !liveIds.contains(id));
	}

	private void setGoldenWolflordDisplayedHp(EntityMonster monster) {
		if (monster == null || !this.isGoldenWolflordMonster(monster)) {
			return;
		}

		float maxHp = monster.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
		float virtualMaxHp = this.goldenWolflordVirtualMaxHp.getOrDefault(monster.getId(), maxHp);
		float virtualHp = this.goldenWolflordVirtualHp.getOrDefault(monster.getId(), virtualMaxHp);

		if (maxHp <= 0f || virtualMaxHp <= 0f) {
			return;
		}

		float virtualRatio = Math.max(0f, Math.min(1f, virtualHp / virtualMaxHp));

		// Keep real HP above the broken 70% shield threshold.
		// Visible HP moves from 100% down to ~72%, then the boss dies when virtual HP reaches 0.
		float displayRatio =
				GOLDEN_WOLFLORD_MIN_DISPLAY_HP_RATIO
						+ ((1f - GOLDEN_WOLFLORD_MIN_DISPLAY_HP_RATIO) * virtualRatio);

		displayRatio = Math.max(GOLDEN_WOLFLORD_MIN_DISPLAY_HP_RATIO, displayRatio);

		monster.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, maxHp * displayRatio);
		this.broadcastPacket(new PacketEntityFightPropUpdateNotify(monster, FightProperty.FIGHT_PROP_CUR_HP));
	}

	private boolean handleGoldenWolflordVirtualDamage(
			EntityMonster monster, float amount, int attackerId) {
		if (monster == null || !this.isGoldenWolflordMonster(monster)) {
			return false;
		}

		if (!monster.isAlive()) {
			return true;
		}

		float maxHp = monster.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
		float virtualMaxHp = this.goldenWolflordVirtualMaxHp.getOrDefault(monster.getId(), maxHp);
		float virtualHp = this.goldenWolflordVirtualHp.getOrDefault(monster.getId(), virtualMaxHp);

		this.goldenWolflordVirtualMaxHp.putIfAbsent(monster.getId(), virtualMaxHp);
		this.goldenWolflordVirtualHp.putIfAbsent(monster.getId(), virtualHp);

		if (amount <= 0f) {
			this.setGoldenWolflordDisplayedHp(monster);
			return true;
		}

		virtualHp = Math.max(0f, virtualHp - amount);

		this.goldenWolflordVirtualMaxHp.put(monster.getId(), virtualMaxHp);
		this.goldenWolflordVirtualHp.put(monster.getId(), virtualHp);

		if (virtualHp <= 0f) {
			monster.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 0f);
			this.broadcastPacket(new PacketEntityFightPropUpdateNotify(monster, FightProperty.FIGHT_PROP_CUR_HP));

			this.goldenWolflordVirtualHp.remove(monster.getId());
			this.goldenWolflordVirtualMaxHp.remove(monster.getId());

			this.killEntity(monster, attackerId);
			this.resetGoldenWolflordFallbackWeather();
			return true;
		}

		this.setGoldenWolflordDisplayedHp(monster);

		Grasscutter.getLogger()
				.debug(
						"[GoldenWolflordFallback] Virtual damage: entityId={}, damage={}, virtualHp={}/{}, actualHp={}",
						monster.getId(),
						amount,
						virtualHp,
						virtualMaxHp,
						monster.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));

		return true;
	}
	
	private boolean isNear2d(Position pos, Position center, float radius) {
		return distance2d(pos, center) <= radius;
	}

	private static float distance2d(Position a, Position b) {
		float dx = a.getX() - b.getX();
		float dz = a.getZ() - b.getZ();

		return (float) Math.sqrt((dx * dx) + (dz * dz));
	}
	
	private void checkOceanidFallbackWeather() {
		if (this.getId() != OCEANID_SCENE_ID) {
			return;
		}

		for (Player player : this.getPlayers()) {
				this.applyOceanidFallbackWeather(player, true);
		}
	}

	private int getDesiredOceanidWeather(Position pos) {
		if (pos == null) {
			return OCEANID_WEATHER_DEFAULT;
		}

		// Once Oceanid is defeated and the blossom is present, keep the area sunny until the player leaves the reset radius.
		// Otherwise the normal position weather fallback would immediately reapply weather 2021.
		if (this.oceanidFallbackDefeatedUntilLeave
				|| this.oceanidFallbackWaitingForLeave
				|| this.hasOceanidRewardBlossom()) {
			return OCEANID_WEATHER_DEFAULT;
		}

		if (this.isNear2d(pos, OCEANID_ARENA_POS, OCEANID_WEATHER_RADIUS)) {
			return OCEANID_WEATHER_ID;
		}

		return OCEANID_WEATHER_DEFAULT;
	}

	private void applyOceanidFallbackWeather(Player player, boolean allowDefaultReset) {
		if (player == null || this.getId() != OCEANID_SCENE_ID) {
			return;
		}

		Position pos = player.getPosition();
		int desiredWeather = this.getDesiredOceanidWeather(pos);
		int uid = player.getUid();

		boolean hadOceanidWeather = this.oceanidFallbackWeatherByUid.containsKey(uid);
		int previousWeather = this.oceanidFallbackWeatherByUid.getOrDefault(uid, OCEANID_WEATHER_DEFAULT);

		if (desiredWeather == OCEANID_WEATHER_DEFAULT) {
			if (allowDefaultReset && hadOceanidWeather) {
				player.setWeather(OCEANID_WEATHER_DEFAULT, ClimateType.CLIMATE_SUNNY);
				this.oceanidFallbackWeatherByUid.remove(uid);
			}

			return;
		}

		if (!hadOceanidWeather || previousWeather != desiredWeather) {
			player.setWeather(desiredWeather, ClimateType.CLIMATE_SUNNY);
			this.oceanidFallbackWeatherByUid.put(uid, desiredWeather);
		}
	}

	private boolean hasActiveOceanidFallbackEncounter() {
		EntityMonster body = this.getOceanidFallbackBody();
		return body != null && body.isAlive();
	}

	private void checkOceanidFallbackEncounter() {
		if (this.getId() != OCEANID_SCENE_ID) {
			return;
		}

		boolean playerNearArena =
				this.getPlayers().stream()
						.anyMatch(
								player ->
										player != null
												&& player.getPosition() != null
												&& this.isNear2d(
														player.getPosition(),
														OCEANID_ARENA_POS,
														OCEANID_ENCOUNTER_RADIUS));

		boolean playerStillInResetArea =
				this.getPlayers().stream()
						.anyMatch(
								player ->
										player != null
												&& player.getPosition() != null
												&& this.isNear2d(
														player.getPosition(),
														OCEANID_ARENA_POS,
														OCEANID_ENCOUNTER_RESET_RADIUS));

		if (!playerStillInResetArea) {
			if (this.hasOceanidRuntimeState()) {
				this.cleanupOceanidFallbackEncounter(true);

				var group = this.getScriptManager().getGroupById(OCEANID_GROUP_ID);
				if (group != null) {
					this.resetOceanidFallbackPlatforms(group);
				}

				this.resetOceanidFallbackWeather();
				this.oceanidFallbackLastStartMs = System.currentTimeMillis();

				Grasscutter.getLogger()
						.info("[OceanidDirectFallback] Reset encounter because all players left the arena.");
			}

			return;
		}

		if (this.hasOceanidRewardBlossom()
				|| this.oceanidFallbackWaitingForLeave
				|| this.oceanidFallbackDefeatedUntilLeave) {
			this.oceanidFallbackWaitingForLeave = true;
			this.oceanidFallbackDefeatedUntilLeave = true;
			this.cleanupOceanidPostDefeatOrphans();
			this.maintainOceanidFallbackPlatforms();
			this.resetOceanidFallbackWeather();
			return;
		}

		if (this.oceanidFallbackEncounterActive) {
			EntityMonster body = this.getOceanidFallbackBody();

			if (body == null || !body.isAlive()) {
				Grasscutter.getLogger()
						.warn("[OceanidDirectFallback] Active encounter lost its boss body; cleaning up and delaying restart.");

				this.cleanupOceanidFallbackEncounter(true);
				this.oceanidFallbackLastStartMs = System.currentTimeMillis();
				return;
			}

			this.cleanupDuplicateOceanidBodies();
			this.maintainOceanidFallbackPlatforms();
			return;
		}

		if (!playerNearArena) {
			return;
		}

		long now = System.currentTimeMillis();
		if (now - this.oceanidFallbackLastStartMs < 5000L) {
			return;
		}

		this.startOceanidFallbackEncounter();
	}

	private synchronized void startOceanidFallbackEncounter() {
		if (this.getId() != OCEANID_SCENE_ID) {
			return;
		}

		if (this.oceanidFallbackEncounterActive
				|| this.oceanidFallbackWaitingForLeave
				|| this.oceanidFallbackDefeatedUntilLeave
				|| this.hasOceanidRewardBlossom()) {
			return;
		}

		long now = System.currentTimeMillis();
		this.oceanidFallbackLastStartMs = now;

		var group = this.getScriptManager().getGroupById(OCEANID_GROUP_ID);
		if (group == null) {
			Grasscutter.getLogger()
					.warn("[OceanidDirectFallback] Could not load Oceanid group {}", OCEANID_GROUP_ID);
			return;
		}

		// Important: cleanup FIRST, while the encounter is still inactive.
		// cleanupOceanidFallbackEncounter(...) resets oceanidFallbackEncounterActive, so setting the active flag before cleanup causes a 5-second respawn loop.
		this.cleanupOceanidRuntimeEntitiesBeforeStart();
		this.resetOceanidFallbackPlatforms(group);

		this.oceanidFallbackBossEntityId = 0;
		this.oceanidFallbackWaveIndex = 0;
		this.oceanidFallbackFinishing = false;
		this.oceanidFallbackWaitingForLeave = false;
		this.oceanidFallbackDefeatedUntilLeave = false;
		this.oceanidFallbackVirtualHp.clear();
		this.oceanidFallbackVirtualMaxHp.clear();

		EntityMonster body = this.spawnOceanidFallbackBody(group);
		if (body == null) {
			this.oceanidFallbackEncounterActive = false;
			Grasscutter.getLogger().warn("[OceanidDirectFallback] Failed to spawn direct-combat Oceanid");
			return;
		}

		this.oceanidFallbackBossEntityId = body.getId();
		this.oceanidFallbackEncounterActive = true;
		this.maintainOceanidFallbackPlatforms();

		this.getPlayers().forEach(player -> this.applyOceanidFallbackWeather(player, false));

		Grasscutter.getLogger()
				.info(
						"[OceanidDirectFallback] Started direct-combat Oceanid encounter with monsterId={}, entityId={}",
						OCEANID_DIRECT_MONSTER_ID,
						body.getId());
	}

	private EntityMonster spawnOceanidFallbackBody(SceneGroup group) {
		if (group == null) {
			return null;
		}

		var data = GameData.getMonsterDataMap().get(OCEANID_DIRECT_MONSTER_ID);
		if (data == null) {
			Grasscutter.getLogger()
					.warn(
							"[OceanidDirectFallback] Missing MonsterData for direct Oceanid monsterId={}",
							OCEANID_DIRECT_MONSTER_ID);
			return null;
		}

		int level = 36;
		if (group.monsters != null && group.monsters.get(OCEANID_BOSS_CONFIG_ID) != null) {
			var metaMonster = group.monsters.get(OCEANID_BOSS_CONFIG_ID);
			level = this.getLevelForMonster(OCEANID_BOSS_CONFIG_ID, metaMonster.level);
		}

		EntityMonster body =
				new EntityMonster(
						this,
						data,
						OCEANID_DIRECT_BOSS_POS.clone(),
						OCEANID_DIRECT_BOSS_ROT.clone(),
						level);

		body.setGroupId(OCEANID_GROUP_ID);
		body.setBlockId(group.block_id);
		body.setConfigId(OCEANID_BOSS_CONFIG_ID);

		/*
		 * Do not attach the retail 20050101 SceneMonster metadata to this direct-combat
		 * body. The fallback should use normal monster combat/death and spawn the reward
		 * blossom manually when the entity dies.
		 */
		body.setMetaMonster(null);

		this.addEntity(body);
		return body;
	}

	private void handleOceanidFallbackMonsterDeath(EntityMonster monster, int attackerId) {
		if (monster == null) {
			return;
		}

		if (!this.isOceanidFallbackBody(monster)) {
			if (this.isOceanidFallbackMimic(monster)) {
				this.removeOceanidFallbackMimics();
			}
			return;
		}

		if (!this.oceanidFallbackEncounterActive || this.oceanidFallbackFinishing) {
			return;
		}

		this.finishOceanidFallbackEncounter(attackerId);
	}

	private boolean handleOceanidFallbackBodyDamage(EntityMonster body, float amount, int attackerId) {
		/*
		 * Direct-combat Oceanid should be damaged normally by Scene.handleAttack().
		 * Returning false here keeps this method harmless if an old call site remains.
		 */
		return false;
	}

	private boolean shouldBlockOceanidFallbackBodyKill(EntityMonster body) {
		/*
		 * Direct-combat Oceanid should die through the normal Scene.killEntity path.
		 * Returning false keeps this method harmless if an old call site remains.
		 */
		return false;
	}

	private void finishOceanidFallbackEncounter(int attackerId) {
		if (this.oceanidFallbackFinishing) {
			return;
		}

		this.oceanidFallbackFinishing = true;

		EntityMonster body = this.getOceanidFallbackBody();
		if (body != null && body.isAlive()) {
			this.removeEntity(body, VisionType.VisionType_VISION_DIE);
		}

		this.oceanidFallbackBossEntityId = 0;
		this.oceanidFallbackWaveIndex = 0;
		this.removeOceanidFallbackMimics();
		this.cleanupOceanidControlEntities();

		this.oceanidFallbackEncounterActive = false;
		this.oceanidFallbackWaitingForLeave = true;
		this.oceanidFallbackDefeatedUntilLeave = true;

		this.spawnOceanidFallbackRewardBlossom();
		this.cleanupOceanidPostDefeatOrphans();
		this.resetOceanidFallbackWeather();

		this.oceanidFallbackFinishing = false;

		Grasscutter.getLogger().info("[OceanidDirectFallback] Finished direct-combat Oceanid encounter");
	}

	private void spawnOceanidFallbackRewardBlossom() {
		if (this.getId() != OCEANID_SCENE_ID) {
			return;
		}

		this.oceanidFallbackWaitingForLeave = true;
		this.oceanidFallbackDefeatedUntilLeave = true;

		var group = this.getScriptManager().getGroupById(OCEANID_GROUP_ID);
		if (group == null || group.gadgets == null) {
			Grasscutter.getLogger().warn("[OceanidDirectFallback] Could not load Oceanid group for reward blossom");
			return;
		}

		this.resetOceanidFallbackPlatforms(group);
		this.removeOceanidEntityByConfigId(OCEANID_BLOSSOM_CONFIG_ID);

		var blossomMeta = group.gadgets.get(OCEANID_BLOSSOM_CONFIG_ID);
		if (blossomMeta == null) {
			Grasscutter.getLogger()
					.warn(
							"[OceanidDirectFallback] Missing Oceanid reward blossom config {}",
							OCEANID_BLOSSOM_CONFIG_ID);
			return;
		}

		EntityGadget blossom = this.getScriptManager().createGadget(group.id, group.block_id, blossomMeta);
		if (blossom == null) {
			Grasscutter.getLogger().warn("[OceanidDirectFallback] Failed to create Oceanid reward blossom");
			return;
		}

		blossom.getPosition().set(OCEANID_BLOSSOM_POS);
		blossom.getRotation().set(OCEANID_BLOSSOM_ROT);
		blossom.setState(0);

		this.addEntity(blossom);
		this.resetOceanidFallbackWeather();

		Grasscutter.getLogger()
				.info(
						"[OceanidDirectFallback] Spawned Oceanid reward blossom at {}",
						OCEANID_BLOSSOM_POS);
	}

	private void cleanupOceanidRuntimeEntitiesBeforeStart() {
		this.cleanupOceanidFallbackEncounter(true);
	}

	private void cleanupOceanidFallbackEncounter(boolean removeBlossom) {
		for (GameEntity entity : new ArrayList<>(this.getEntities().values())) {
			if (entity instanceof EntityMonster monster
					&& (this.isAnyOceanidBody(monster) || this.isOceanidFallbackMimic(monster))) {
				this.removeEntity(monster, VisionType.VisionType_VISION_REMOVE);
			}
		}

		this.oceanidFallbackEncounterActive = false;
		this.oceanidFallbackFinishing = false;
		this.oceanidFallbackBossEntityId = 0;
		this.oceanidFallbackWaveIndex = 0;

		this.cleanupOceanidControlEntities();

		this.oceanidFallbackVirtualHp.clear();
		this.oceanidFallbackVirtualMaxHp.clear();

		if (removeBlossom) {
			this.removeOceanidEntityByConfigId(OCEANID_BLOSSOM_CONFIG_ID);
			this.oceanidFallbackWaitingForLeave = false;
			this.oceanidFallbackDefeatedUntilLeave = false;
		}

		this.resetOceanidFallbackWeather();
	}

	private void cleanupOceanidPostDefeatOrphans() {
		for (GameEntity entity : new ArrayList<>(this.getEntities().values())) {
			if (entity instanceof EntityMonster monster
					&& (this.isAnyOceanidBody(monster) || this.isOceanidFallbackMimic(monster))) {
				this.removeEntity(monster, VisionType.VisionType_VISION_REMOVE);
			}
		}

		this.cleanupOceanidControlEntities();
	}

	private void cleanupOceanidControlEntities() {
		for (int configId : OCEANID_CONTROL_GADGET_CONFIGS) {
			this.removeOceanidEntityByConfigId(configId);
		}
	}

	private void cleanupDuplicateOceanidBodies() {
		EntityMonster activeBody = this.getOceanidFallbackBody();

		for (GameEntity entity : new ArrayList<>(this.getEntities().values())) {
			if (!(entity instanceof EntityMonster monster)) {
				continue;
			}

			if (!this.isAnyOceanidBody(monster)) {
				continue;
			}

			if (activeBody != null && monster.getId() == activeBody.getId()) {
				continue;
			}

			this.removeEntity(monster, VisionType.VisionType_VISION_REMOVE);
			Grasscutter.getLogger()
					.warn(
							"[OceanidDirectFallback] Removed duplicate/orphan Oceanid body entityId={}, monsterId={}, configId={}",
							monster.getId(),
							monster.getMonsterData().getId(),
							monster.getConfigId());
		}
	}

	private void removeOceanidFallbackMimics() {
		List<GameEntity> mimics =
				this.getEntities().values().stream()
						.filter(entity -> entity instanceof EntityMonster)
						.map(entity -> (EntityMonster) entity)
						.filter(this::isOceanidFallbackMimic)
						.map(entity -> (GameEntity) entity)
						.toList();

		if (!mimics.isEmpty()) {
			this.removeEntities(mimics, VisionType.VisionType_VISION_REMOVE);
		}
	}

	private void resetOceanidFallbackPlatforms(SceneGroup group) {
		if (group == null || group.gadgets == null) {
			return;
		}

		for (int configId : OCEANID_PLATFORM_CONFIGS) {
			GameEntity existing = this.getEntityByConfigId(configId, OCEANID_GROUP_ID);

			if (existing instanceof EntityGadget gadget) {
				this.hardenOceanidPlatform(gadget);
				continue;
			}

			var meta = group.gadgets.get(configId);
			if (meta == null) {
				continue;
			}

			EntityGadget platform = this.getScriptManager().createGadget(group.id, group.block_id, meta);
			if (platform != null) {
				platform.setState(0);
				this.hardenOceanidPlatform(platform);
				this.addEntity(platform);
				platform.updateState(0);
			}
		}
	}
	
	private boolean isOceanidPlatformEntity(GameEntity entity) {
		return this.getId() == OCEANID_SCENE_ID
				&& entity instanceof EntityGadget
				&& entity.getGroupId() == OCEANID_GROUP_ID
				&& OCEANID_PLATFORM_CONFIGS.contains(entity.getConfigId());
	}

	private void hardenOceanidPlatform(EntityGadget platform) {
		if (platform == null || !this.isOceanidPlatformEntity(platform)) {
			return;
		}

		// Keep Oceanid arena platforms from being destroyed by the direct-combat Oceanid.
		platform.setFightProperty(FightProperty.FIGHT_PROP_BASE_HP, Float.POSITIVE_INFINITY);
		platform.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, Float.POSITIVE_INFINITY);
		platform.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, Float.POSITIVE_INFINITY);

		// State 0 is the normal raised/usable platform state.
		if (platform.getState() != 0) {
			platform.updateState(0);
		}
	}

	private void maintainOceanidFallbackPlatforms() {
		if (this.getId() != OCEANID_SCENE_ID) {
			return;
		}

		// Only force platform stability while the custom direct Oceanid encounter/reward is active.
		if (!this.oceanidFallbackEncounterActive && !this.hasOceanidRewardBlossom()) {
			return;
		}

		var group = this.getScriptManager().getGroupById(OCEANID_GROUP_ID);
		if (group == null || group.gadgets == null) {
			return;
		}

		for (int configId : OCEANID_PLATFORM_CONFIGS) {
			GameEntity existing = this.getEntityByConfigId(configId, OCEANID_GROUP_ID);

			if (existing instanceof EntityGadget platform) {
				this.hardenOceanidPlatform(platform);
				continue;
			}

			// If a platform was somehow removed anyway, recreate it.
			var metaGadget = group.gadgets.get(configId);
			if (metaGadget == null) {
				continue;
			}

			EntityGadget platform = this.getScriptManager().createGadget(group.id, group.block_id, metaGadget);
			if (platform == null) {
				continue;
			}

			this.hardenOceanidPlatform(platform);
			this.addEntity(platform);
			platform.updateState(0);
		}
	}

	private void removeOceanidEntityByConfigId(int configId) {
		List<GameEntity> toRemove =
				this.getEntities().values().stream()
						.filter(entity -> entity.getGroupId() == OCEANID_GROUP_ID)
						.filter(entity -> entity.getConfigId() == configId)
						.toList();

		if (!toRemove.isEmpty()) {
			this.removeEntities(toRemove, VisionType.VisionType_VISION_REMOVE);
		}
	}

	private boolean isAnyOceanidBody(EntityMonster monster) {
		if (monster == null || monster.getMonsterData() == null) {
			return false;
		}

		int monsterId = monster.getMonsterData().getId();
		return monster.getGroupId() == OCEANID_GROUP_ID
				&& monster.getConfigId() == OCEANID_BOSS_CONFIG_ID
				&& (monsterId == OCEANID_LEGACY_MONSTER_ID
						|| monsterId == OCEANID_DIRECT_MONSTER_ID
						|| monsterId == OCEANID_DIRECT_MUTE_MONSTER_ID);
	}

	private boolean isOceanidFallbackBody(EntityMonster monster) {
		return this.isAnyOceanidBody(monster)
				&& monster.getMonsterData() != null
				&& monster.getMonsterData().getId() == OCEANID_DIRECT_MONSTER_ID
				&& monster.getId() == this.oceanidFallbackBossEntityId;
	}

	private EntityMonster getOceanidFallbackBody() {
		GameEntity entity = this.getEntities().get(this.oceanidFallbackBossEntityId);
		if (entity instanceof EntityMonster monster && this.isOceanidFallbackBody(monster)) {
			return monster;
		}

		return this.getEntities().values().stream()
				.filter(e -> e instanceof EntityMonster)
				.map(e -> (EntityMonster) e)
				.filter(this::isOceanidFallbackBody)
				.findFirst()
				.orElse(null);
	}

	private boolean isOceanidFallbackMimic(EntityMonster monster) {
		return monster != null
				&& monster.getGroupId() == OCEANID_GROUP_ID
				&& OCEANID_FALLBACK_MIMIC_CONFIGS.contains(monster.getConfigId());
	}

	private boolean hasOceanidRewardBlossom() {
		return this.getEntityByConfigId(OCEANID_BLOSSOM_CONFIG_ID, OCEANID_GROUP_ID) instanceof EntityGadget;
	}

	private boolean hasOceanidRuntimeState() {
		return this.oceanidFallbackEncounterActive
				|| this.oceanidFallbackWaitingForLeave
				|| this.oceanidFallbackDefeatedUntilLeave
				|| this.hasOceanidRewardBlossom()
				|| this.getEntities().values().stream()
						.anyMatch(
								entity ->
										entity instanceof EntityMonster monster
												&& (this.isAnyOceanidBody(monster)
														|| this.isOceanidFallbackMimic(monster)));
	}


private void resetOceanidFallbackWeather() {
		if (this.getId() != OCEANID_SCENE_ID) {
			return;
		}

		for (Player player : this.getPlayers()) {
			if (player != null) {
				player.setWeather(OCEANID_WEATHER_DEFAULT, ClimateType.CLIMATE_SUNNY);
				this.oceanidFallbackWeatherByUid.remove(player.getUid());
			}
		}
	}
}

package lumina.backend;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.database.DatabaseManager;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.GameMainQuest;
import emu.grasscutter.game.quest.GameQuest;
import emu.grasscutter.game.quest.QuestManager;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.server.http.Router;
import io.javalin.Javalin;
import io.javalin.http.Context;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class LuminaRouter implements Router {

    /**
     * Lumina's routes can grant items, alter quests, and manage accounts. They share the public
     * game HTTP listener, so they must never be reachable through a router port-forward. Use the
     * actual socket peer address instead of X-Forwarded-For, which an Internet client can spoof.
     */
    private static boolean requireLoopback(Context ctx) {
        String remoteAddress = ctx.req().getRemoteAddr();
        try {
            if (remoteAddress != null
                    && InetAddress.getByName(remoteAddress).isLoopbackAddress()) {
                return true;
            }
        } catch (Exception ignored) {
            // An invalid address is not a local administrator.
        }

        Grasscutter.getLogger()
                .warn("[Lumina] rejected non-local control request path={} remote={}",
                        ctx.path(), remoteAddress);
        // LunaGC has a global 404 compatibility response which rewrites 404 to HTTP 200. Use an
        // explicit denial so external monitoring cannot mistake a rejected admin call for success.
        ctx.status(403).result("{\"retcode\":-1,\"message\":\"forbidden\"}");
        return false;
    }

    private Player getPlayer(String uidStr) {
        try {
            int uid = Integer.parseInt(uidStr);
            return Grasscutter.getGameServer().getPlayerByUid(uid, true);
        } catch (Exception e) {
            return null;
        }
    }

    private static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return def;
        }
    }

    /** Coordinates arrive as strings and a bad one should land the player at zero, not 500. */
    private static double parseDouble(String s) {
        try {
            return Double.parseDouble(s);
        } catch (Exception e) {
            return 0d;
        }
    }

    private static boolean isCharType(String t) {
        return "character".equalsIgnoreCase(t) || "avatar".equalsIgnoreCase(t) || "char".equalsIgnoreCase(t);
    }

    /**
     * Scene points that a Statue of the Seven unlocks, read out of the statue quests themselves
     * (main quests 303 and 352, the same pair ExecUnlockPoint treats as statues) rather than
     * hardcoded, so a resource update keeps this honest. Scene id -> point ids.
     */
    private static Map<Integer, Set<Integer>> statuePointsCache;
    private static Map<Integer, Set<Integer>> statueAreasCache;

    /** One statue: the waypoint it grants and the map area that comes with it. */
    public record Statue(int sceneId, int pointId, Set<Integer> areaIds) {}

    private static java.util.List<Statue> statueListCache;

    /**
     * Every statue, with its waypoint and area kept together.
     *
     * <p>They have to be paired per subquest: one statue's exec list grants one waypoint and one
     * area, and only by reading them from the same subquest can a single statue be re-locked
     * without disturbing the rest of the map.
     */
    private static synchronized java.util.List<Statue> statues() {
        if (statueListCache != null) return statueListCache;
        var out = new ArrayList<Statue>();
        try {
            for (var qd : GameData.getQuestDataMap().values()) {
                if (qd.getMainId() != 303 && qd.getMainId() != 352) continue;
                var execs = qd.getFinishExec();
                if (execs == null) continue;

                int scene = -1, point = -1;
                var areas = new java.util.HashSet<Integer>();
                for (var ex : execs) {
                    String[] param = ex.getParam();
                    if (param == null || param.length < 2) continue;
                    int a, b;
                    try {
                        a = Integer.parseInt(param[0].trim());
                        b = Integer.parseInt(param[1].trim());
                    } catch (NumberFormatException ignored) {
                        continue;
                    }
                    if (ex.getType() == emu.grasscutter.game.quest.enums.QuestExec.QUEST_EXEC_UNLOCK_POINT) {
                        scene = a;
                        point = b;
                    } else if (ex.getType() == emu.grasscutter.game.quest.enums.QuestExec.QUEST_EXEC_UNLOCK_AREA) {
                        if (scene < 0) scene = a;
                        areas.add(b);
                    }
                }
                if (scene >= 0 && point >= 0) out.add(new Statue(scene, point, areas));
            }
        } catch (Exception e) {
            Grasscutter.getLogger().error("[Lumina] could not read statue quests: {}", e.getMessage());
        }
        statueListCache = out;
        return out;
    }

    private static synchronized void readStatueQuests() {
        if (statuePointsCache != null) return;
        Map<Integer, Set<Integer>> points = new HashMap<>();
        Map<Integer, Set<Integer>> areas = new HashMap<>();
        try {
            for (var qd : GameData.getQuestDataMap().values()) {
                if (qd.getMainId() != 303 && qd.getMainId() != 352) continue;
                var execs = qd.getFinishExec();
                if (execs == null) continue;
                for (var ex : execs) {
                    // A statue hands over two things when worshipped: the waypoint itself and the
                    // stretch of map around it. Re-locking only the waypoint leaves the area behind,
                    // and a statue whose area is already open is one the game will not offer again.
                    Map<Integer, Set<Integer>> target;
                    if (ex.getType() == emu.grasscutter.game.quest.enums.QuestExec.QUEST_EXEC_UNLOCK_POINT) {
                        target = points;
                    } else if (ex.getType() == emu.grasscutter.game.quest.enums.QuestExec.QUEST_EXEC_UNLOCK_AREA) {
                        target = areas;
                    } else {
                        continue;
                    }

                    String[] param = ex.getParam();
                    if (param == null || param.length < 2) continue;
                    try {
                        target.computeIfAbsent(Integer.parseInt(param[0].trim()), k -> new java.util.HashSet<>())
                              .add(Integer.parseInt(param[1].trim()));
                    } catch (NumberFormatException ignored) {}
                }
            }
        } catch (Exception e) {
            Grasscutter.getLogger().error("[Lumina] could not read statue quests: {}", e.getMessage());
        }
        statuePointsCache = points;
        statueAreasCache = areas;
    }

    private static Map<Integer, Set<Integer>> statuePoints() {
        readStatueQuests();
        return statuePointsCache;
    }

    private static Map<Integer, Set<Integer>> statueAreas() {
        readStatueQuests();
        return statueAreasCache;
    }

    /** Accepts a main-quest id OR a sub-quest id; returns the parent main quest id (0 if unknown). */
    private static int resolveMainId(QuestManager qm, int id) {
        if (id <= 0) return 0;
        if (qm.getMainQuestById(id) != null) return id;
        if (GameData.getMainQuestDataMap().containsKey(id)) return id;
        var sub = GameData.getQuestDataMap().get(id);
        if (sub != null && sub.getMainId() > 0) return sub.getMainId();
        return 0;
    }

    /** Fully completes a main quest: every unfinished child sub-quest first, then the parent,
     *  then starts any follow-up quests so the story keeps moving. */
    private static String forceComplete(QuestManager qm, GameMainQuest mq) {
        int subs = 0;
        // In story order, not map order. Finishing a step publishes its state, and the step after
        // it is usually waiting on exactly that - so out of order, a later step can close before
        // the condition that would have opened it ever fires, and the quest after this one is left
        // waiting on a step nothing can reach any more.
        var children = new ArrayList<>(mq.getChildQuests().values());
        children.sort(
                java.util.Comparator.comparingInt(
                        c -> c.getQuestData() == null ? 0 : c.getQuestData().getOrder()));
        for (GameQuest child : children) {
            if (child.getState() != QuestState.QUEST_STATE_FINISHED) {
                try {
                    child.finish();
                    subs++;
                } catch (Exception e) {
                    // Say so. A step that refuses to close is the reason the next quest stalls, and
                    // swallowing it let the skip report success over a chain it had left broken.
                    Grasscutter.getLogger()
                            .warn(
                                    "[Lumina] could not finish objective {} of quest {}: {}",
                                    child.getSubQuestId(),
                                    mq.getParentQuestId(),
                                    String.valueOf(e));
                }
            }
        }
        int id = mq.getParentQuestId();
        mq.finish();

        // Chain forward: start whatever quests the game says should track next.
        int started = 0;
        StringBuilder nexts = new StringBuilder();
        var data = GameData.getMainQuestDataMap().get(id);
        if (data != null && data.getSuggestTrackMainQuestList() != null) {
            for (int next : data.getSuggestTrackMainQuestList()) {
                try {
                    if (qm.getMainQuestById(next) == null) {
                        qm.startMainQuest(next);
                        started++;
                        if (nexts.length() > 0) nexts.append(", ");
                        nexts.append(next);
                    }
                } catch (Exception ignored) {}
            }
        }
        return (subs > 0 ? subs + " objectives closed, " : "")
             + "finished main quest " + id
             + (started > 0 ? ", story continued -> started quest(s) " + nexts : "");
    }

    @Override
    public void applyRoutes(Javalin javalin) {
        // Website accounts (sign up / sign in / sign out / who am I).
        LuminaAuth.applyRoutes(javalin, LuminaRouter::requireLoopback);
        // Every other call needs a signed-in website account and acts on that account's own
        // character (LuminaAuth.uid). Listing or looking up other accounts is admin-only.
        javalin.get("/lumina/quests", ctx -> { if (requireLoopback(ctx) && LuminaAuth.require(ctx)) quests(ctx); });
        javalin.get("/lumina/grant", ctx -> { if (requireLoopback(ctx) && LuminaAuth.require(ctx)) grant(ctx); });
        javalin.get("/lumina/control", ctx -> { if (requireLoopback(ctx) && LuminaAuth.require(ctx)) control(ctx); });
        javalin.get("/lumina/account", ctx -> { if (requireLoopback(ctx) && LuminaAuth.requireAdmin(ctx)) account(ctx); });
        javalin.get("/lumina/players", ctx -> { if (requireLoopback(ctx) && LuminaAuth.requireAdmin(ctx)) players(ctx); });
        javalin.get("/lumina/places", ctx -> { if (requireLoopback(ctx) && LuminaAuth.require(ctx)) places(ctx); });
    }

    /**
     * Every interior the world has a doorway for - cathedrals, taverns, houses, shops.
     *
     * <p>Each one is a PersonalSceneJumpPoint: a point in an outdoor scene that names the scene it
     * leads to and the spot to arrive at. The list is built from the same point data the game uses,
     * so it stays right without anything being hand-maintained, and it carries the arrival position
     * because dropping into an interior at your outdoor coordinates puts you through the floor.
     *
     * <p>Names come from the target scene's script name - ChurchLobby, AngelShare - which is what
     * the resources have. Nothing in the point data carries a player-facing name for these.
     */
    private void places(Context ctx) {
        Map<String, Object> res = new HashMap<>();
        try {
            List<Map<String, Object>> list = new ArrayList<>();

            GameData.getScenePointEntryMap()
                    .forEach(
                            (key, entry) -> {
                                var point = entry.getPointData();
                                if (point == null) return;

                                // tranSceneId is set on the 126 PersonalSceneJumpPoints and on
                                // nothing else, so it identifies a doorway on its own - no need to
                                // read the point's type, which keeps this plugin buildable against
                                // a server jar that does not expose it.
                                int target = point.getTranSceneId();
                                if (target <= 0) return;

                                var scene = GameData.getSceneDataMap().get(target);
                                var arrival = point.getTranPos();

                                Map<String, Object> m = new HashMap<>();
                                m.put("fromScene", entry.getSceneId());
                                m.put("pointId", point.getId());
                                m.put("scene", target);
                                m.put("name", scene != null ? scene.getScriptData() : ("Scene " + target));
                                if (arrival != null) {
                                    m.put("x", arrival.getX());
                                    m.put("y", arrival.getY());
                                    m.put("z", arrival.getZ());
                                }
                                list.add(m);
                            });

            list.sort((a, b) -> String.valueOf(a.get("name")).compareToIgnoreCase(String.valueOf(b.get("name"))));

            res.put("ok", true);
            res.put("places", list);
        } catch (Exception e) {
            res.put("ok", false);
            res.put("error", e.getMessage());
        }
        ctx.json(res);
    }

    private void players(Context ctx) {
        Map<String, Object> res = new HashMap<>();
        try {
            List<Map<String, Object>> list = new ArrayList<>();
            for (int uid = 10000; uid <= 10015; uid++) {
                try {
                    var p = Grasscutter.getGameServer().getPlayerByUid(uid, true);
                    if (p == null) continue;
                    Map<String, Object> m = new HashMap<>();
                    m.put("uid", p.getUid());
                    m.put("nickname", p.getNickname());
                    m.put("level", p.getLevel());
                    m.put("worldLevel", p.getWorldLevel());
                    m.put("primogems", p.getPrimogems());
                    m.put("accountId", p.getAccountId());
                    list.add(m);
                } catch (Throwable t) {
                    Map<String, Object> m = new HashMap<>();
                    m.put("uid", uid);
                    m.put("error", String.valueOf(t.getMessage()));
                    list.add(m);
                }
            }
            res.put("ok", true);
            res.put("players", list);
        } catch (Exception e) {
            res.put("ok", false);
            res.put("error", e.getMessage());
        }
        ctx.json(res);
    }

    private void account(Context ctx) {
        Map<String, Object> res = new HashMap<>();
        try {
            String uidStr = LuminaAuth.uid(ctx);
            if (uidStr == null || uidStr.isEmpty()) {
                List<Map<String, Object>> list = new ArrayList<>();
                for (var a : DatabaseManager.getAccountDatastore().find(emu.grasscutter.game.Account.class)) {
                    Map<String, Object> m = new HashMap<>();
                    m.put("uid", a.getId());
                    m.put("username", a.getUsername());
                    list.add(m);
                }
                res.put("ok", true);
                res.put("accounts", list);
            } else {
                var acct = DatabaseHelper.getAccountById(uidStr);
                if (acct == null) {
                    try { acct = DatabaseHelper.getAccountByPlayerId(Integer.parseInt(uidStr)); } catch (Exception ignored) {}
                }
                if (acct == null) {
                    res.put("ok", false);
                    res.put("error", "no account found for uid " + uidStr);
                } else {
                    res.put("ok", true);
                    res.put("uid", uidStr);
                    res.put("username", acct.getUsername());
                }
            }
        } catch (Exception e) {
            res.put("ok", false);
            res.put("error", e.getMessage());
        }
        ctx.json(res);
    }

    private void quests(Context ctx) {
        Map<String, Object> res = new HashMap<>();
        try {
            String uidStr = LuminaAuth.uid(ctx);
            Grasscutter.getLogger().info("[Lumina] /quests uid={}", uidStr);
            Player p = getPlayer(uidStr);
            if (p == null) {
                res.put("ok", false);
                res.put("error", "player not found");
                ctx.json(res);
                return;
            }
            List<Map<String, Object>> list = new ArrayList<>();
            for (GameMainQuest mq : p.getQuestManager().getMainQuests().values()) {
                if (mq.isFinished()) continue;
                Map<String, Object> m = new HashMap<>();
                m.put("id", mq.getParentQuestId());
                m.put("name", String.valueOf(mq.getParentQuestId()));
                list.add(m);
            }
            res.put("ok", true);
            res.put("quests", list);
        } catch (Exception e) {
            Grasscutter.getLogger().error("[Lumina] /quests error: {}", e.getMessage(), e);
            res.put("ok", false);
            res.put("error", e.getMessage());
        }
        ctx.json(res);
    }

    private void grant(Context ctx) {
        Map<String, Object> res = new HashMap<>();
        try {
            String uidStr = LuminaAuth.uid(ctx);
            String type = ctx.queryParam("type");
            String idStr = ctx.queryParam("id");
            String countStr = ctx.queryParam("count");
            Grasscutter.getLogger().info("[Lumina] /grant uid={} type={} id={} count={}", uidStr, type, idStr, countStr);
            Player p = getPlayer(uidStr);
            if (p == null) {
                res.put("ok", false);
                res.put("error", "player not found");
                ctx.json(res);
                return;
            }
            if (!p.isOnline()) {
                res.put("ok", false);
                res.put("error", "UID " + uidStr + " is not logged in - log into the game with this account first");
                ctx.json(res);
                return;
            }
            int id = parseInt(idStr, 0);
            int count = parseInt(countStr, 1);
            if ("primogems".equalsIgnoreCase(type)) {
                int before = p.getPrimogems();
                p.setPrimogems(before + count);
                res.put("message", "Primogems " + before + " -> " + (before + count));
                Grasscutter.getLogger().info("[Lumina] /grant primogems uid={} {}->{}", uidStr, before, before + count);
            } else if (isCharType(type)) {
                p.addAvatar(id);
                res.put("message", "Character " + id + " added - check your character screen");
                Grasscutter.getLogger().info("[Lumina] /grant avatar uid={} id={}", uidStr, id);
            } else {
                p.getInventory().addItem(id, count);
                res.put("message", "Item " + id + " x" + count + " added to inventory");
                Grasscutter.getLogger().info("[Lumina] /grant item uid={} id={} count={}", uidStr, id, count);
            }
            res.put("ok", true);
        } catch (Exception e) {
            Grasscutter.getLogger().error("[Lumina] /grant error: {}", e.getMessage(), e);
            res.put("ok", false);
            res.put("error", e.getMessage());
        }
        ctx.json(res);
    }

    private void control(Context ctx) {
        Map<String, Object> res = new HashMap<>();
        try {
            String uidStr = LuminaAuth.uid(ctx);
            String action = ctx.queryParam("action");
            if ("relink".equals(action) && !LuminaAuth.isAdmin(ctx)) {
                var denied = new HashMap<String, Object>();
                denied.put("ok", false);
                denied.put("error", "Admins only");
                ctx.status(403).json(denied);
                return;
            }
            Grasscutter.getLogger().info("[Lumina] /control uid={} action={}", uidStr, action);
            Player p = getPlayer(uidStr);
            if (p == null) {
                res.put("ok", false);
                res.put("error", "player not found");
                ctx.json(res);
                return;
            }
            QuestManager qm = p.getQuestManager();
            switch (action) {
                case "quest_start": {
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    int id = parseInt(ctx.queryParam("id"), 0);
                    int mainId = resolveMainId(qm, id);
                    if (mainId > 0) {
                        qm.startMainQuest(mainId);
                        res.put("message", "Started main quest " + mainId);
                        Grasscutter.getLogger().info("[Lumina] quest_start uid={} main={}", uidStr, mainId);
                    } else {
                        res.put("ok", false);
                        res.put("error", "Unknown quest id " + id);
                    }
                    break;
                }
                case "quest_skip": {
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    int id = parseInt(ctx.queryParam("id"), 0);
                    if (id > 0) {
                        int mainId = resolveMainId(qm, id);
                        GameMainQuest mq = mainId > 0 ? qm.getMainQuestById(mainId) : null;
                        if (mq != null) {
                            res.put("message", forceComplete(qm, mq));
                            Grasscutter.getLogger().info("[Lumina] quest_skip uid={} completed main={} (asked {})", uidStr, mainId, id);
                        } else if (mainId > 0) {
                            // known quest but not active - force-start then complete it so it counts as done
                            qm.startMainQuest(mainId);
                            GameMainQuest mq2 = qm.getMainQuestById(mainId);
                            if (mq2 != null) {
                                res.put("message", "Force-completed inactive quest: " + forceComplete(qm, mq2));
                            } else {
                                res.put("ok", false);
                                res.put("error", "Could not start quest " + mainId);
                            }
                            Grasscutter.getLogger().info("[Lumina] quest_skip uid={} force-completed main={}", uidStr, mainId);
                        } else {
                            res.put("ok", false);
                            res.put("error", "No quest with id " + id + " found");
                            Grasscutter.getLogger().info("[Lumina] quest_skip uid={} id={} not found", uidStr, id);
                        }
                    } else {
                        String skipped = null;
                        for (GameMainQuest mq : new ArrayList<>(qm.getMainQuests().values())) {
                            if (!mq.isFinished()) { skipped = forceComplete(qm, mq); break; }
                        }
                        res.put("message", skipped != null ? skipped : "No active quest to skip");
                    }
                    break;
                }
                case "quest_finish_all": {
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    int done = 0;
                    for (GameMainQuest mq : new ArrayList<>(qm.getMainQuests().values())) {
                        if (!mq.isFinished()) { forceComplete(qm, mq); done++; }
                    }
                    res.put("message", "Fixed & finished " + done + " active quests (chains continued)");
                    break;
                }
                case "set_level": {
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    int v = parseInt(ctx.queryParam("value"), p.getLevel());
                    p.setLevel(v);
                    break;
                }
                case "unlock_teleports": {
                    // Statues are deliberately left out. unlockTransPoint() refuses a point that is
                    // already unlocked, so pre-unlocking a statue means pressing F on it does
                    // nothing forever and the statue quest it belongs to can never advance.
                    Map<Integer, Set<Integer>> statues = statuePoints();
                    int added = 0, skipped = 0;
                    for (Map.Entry<Integer, List<Integer>> e : GameData.getScenePointsPerScene().entrySet()) {
                        Set<Integer> unlocked = p.getUnlockedScenePoints(e.getKey());
                        if (unlocked == null) continue;
                        Set<Integer> skip = statues.getOrDefault(e.getKey(), java.util.Collections.emptySet());
                        for (Integer pid : e.getValue()) {
                            if (skip.contains(pid)) { skipped++; continue; }
                            if (unlocked.add(pid)) added++;
                        }
                    }
                    DatabaseManager.getGameDatastore().save(p);
                    res.put("added", added);
                    res.put("skippedStatues", skipped);
                    res.put("message", "Unlocked " + added + " waypoints, left " + skipped
                            + " statues alone so they can still be worshipped.");
                    break;
                }
                case "fix_statues": {
                    // Undoes an earlier unlock_teleports: takes the statues back out of the
                    // unlocked set so the game lets you walk up and worship them again.
                    // &point=3 touches just that statue; without it, every statue is freed.
                    int onlyPoint = parseInt(ctx.queryParam("point"), 0);

                    int freed = 0, areasFreed = 0;
                    var touched = new ArrayList<String>();
                    for (Statue statue : statues()) {
                        if (onlyPoint > 0 && statue.pointId() != onlyPoint) continue;

                        boolean changed = false;
                        Set<Integer> points = p.getUnlockedScenePoints(statue.sceneId());
                        if (points != null && points.remove(statue.pointId())) {
                            freed++;
                            changed = true;
                        }

                        // The area matters as much as the waypoint: a statue whose area is already
                        // unlocked will not be offered again, however locked its waypoint looks.
                        Set<Integer> areas = p.getUnlockedSceneAreas(statue.sceneId());
                        if (areas != null) {
                            for (Integer aid : statue.areaIds()) if (areas.remove(aid)) { areasFreed++; changed = true; }
                        }

                        if (changed) touched.add(statue.sceneId() + ":" + statue.pointId());
                    }

                    if (onlyPoint > 0 && touched.isEmpty()) {
                        res.put("ok", false);
                        res.put("error", "Statue at point " + onlyPoint
                                + " was already fully locked, or is not a statue waypoint");
                        ctx.json(res);
                        return;
                    }

                    DatabaseManager.getGameDatastore().save(p);
                    res.put("freed", freed);
                    res.put("areasFreed", areasFreed);
                    res.put("statues", touched);
                    res.put("message", (freed + areasFreed) > 0
                            ? "Re-locked " + touched.size() + " statue(s) - " + freed + " waypoint(s), "
                              + areasFreed + " area(s). Relog, then walk up and press F."
                            : "No statues were blocked for " + uidStr);
                    Grasscutter.getLogger().info("[Lumina] fix_statues uid={} point={} points={} areas={}",
                            uidStr, onlyPoint, freed, areasFreed);
                    break;
                }
                case "grant_statue": {
                    // Marks a statue as worshipped without the in-game ceremony, for statues the
                    // client refuses to offer. unlockTransPoint is the same call the real worship
                    // takes, so the statue subquest fires and unlocks the map area the normal way -
                    // this is the genuine progression, only without the animation.
                    // &point=3 for one statue, &point=3,7,4 for several.
                    String raw = ctx.queryParam("point");
                    if (raw == null || raw.isBlank()) {
                        res.put("ok", false);
                        res.put("error", "Pass &point=<id> (comma separated for several)");
                        ctx.json(res);
                        return;
                    }

                    var wanted = new ArrayList<Integer>();
                    for (String part : raw.split(",")) {
                        int v = parseInt(part.trim(), 0);
                        if (v > 0) wanted.add(v);
                    }

                    var done = new ArrayList<String>();
                    var already = new ArrayList<String>();
                    int areasAdded = 0;
                    for (Statue statue : statues()) {
                        if (!wanted.contains(statue.pointId())) continue;

                        boolean unlocked = p.getProgressManager()
                                .unlockTransPoint(statue.sceneId(), statue.pointId(), true);

                        // The subquest normally unlocks the area off the back of that call. Only
                        // force it when the quest did not, so a working chain is left untouched.
                        Set<Integer> areas = p.getUnlockedSceneAreas(statue.sceneId());
                        for (Integer aid : statue.areaIds()) {
                            if (areas != null && !areas.contains(aid)) {
                                p.getProgressManager().unlockSceneArea(statue.sceneId(), aid);
                                areasAdded++;
                            }
                        }

                        (unlocked ? done : already).add(statue.sceneId() + ":" + statue.pointId());
                    }

                    DatabaseManager.getGameDatastore().save(p);
                    res.put("granted", done);
                    res.put("alreadyUnlocked", already);
                    res.put("areasAdded", areasAdded);
                    res.put("message", done.isEmpty() && already.isEmpty()
                            ? "No statue matched point(s) " + raw
                            : "Granted " + done.size() + " statue(s), " + areasAdded + " area(s).");
                    Grasscutter.getLogger().info("[Lumina] grant_statue uid={} points={} granted={} areas={}",
                            uidStr, raw, done.size(), areasAdded);
                    break;
                }
                case "unlock_outfits": {
                    for (Integer cid : GameData.getAvatarCostumeDataMap().keySet()) {
                        p.addCostume(cid);
                    }
                    break;
                }
                case "set_element": {
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    String el = ctx.queryParam("element");
                    int sceneId = 3;
                    float x = -6900.0f, y = 250.0f, z = -2600.0f;
                    try {
                        p.getWorld().transferPlayerToScene(p, sceneId, new emu.grasscutter.game.world.Position(x, y, z));
                        res.put("message", "Teleported to Mondstadt (scene " + sceneId + ")");
                    } catch (Exception ex) {
                        res.put("ok", false);
                        res.put("error", "teleport failed: " + ex.getMessage());
                    }
                    Grasscutter.getLogger().info("[Lumina] teleport uid={} scene={}", uidStr, sceneId);
                    ctx.json(res);
                    return;
                }
                                case "fix_avatars": {
                    var storage = p.getAvatars();
                    List<Integer> toRemove = new ArrayList<>();
                    List<Integer> kept = new ArrayList<>();
                    for (var entry : storage.getAvatars().int2ObjectEntrySet()) {
                        int aid = entry.getIntKey();
                        if (!GameData.getAvatarDataMap().containsKey(aid)) {
                            toRemove.add(aid);
                        } else {
                            kept.add(aid);
                        }
                    }
                    for (int aid : toRemove) {
                        storage.getAvatars().remove(aid);
                    }
                    DatabaseManager.getGameDatastore().save(p);
                    res.put("ok", true);
                    res.put("message", "Removed " + toRemove.size() + " broken avatars, kept " + kept.size());
                    res.put("removed", toRemove);
                    Grasscutter.getLogger().info("[Lumina] fix_avatars uid={} removed={} kept={}", uidStr, toRemove.size(), kept.size());
                    ctx.json(res);
                    return;
                }
                case "quest_fire": {
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    int id = parseInt(ctx.queryParam("id"), 0);
                    if (id <= 0) {
                        res.put("ok", false);
                        res.put("error", "pass the trigger id, e.g. &id=1067");
                        ctx.json(res);
                        return;
                    }
                    qm.triggerEvent(emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_TRIGGER_FIRE, "", id);
                    res.put("message", "Fired trigger " + id + " - any objective waiting on it should complete");
                    Grasscutter.getLogger().info("[Lumina] quest_fire uid={} trigger={}", uidStr, id);
                    break;
                }
                case "quest_advance": {
                    // Pushes whatever the active step is waiting on, by firing that step's own
                    // finish condition back at it with its own parameters.
                    //
                    // The case this exists for: a step whose condition is QUEST_CONTENT_FINISH_PLOT
                    // is satisfied by the client reporting the plot finished - it sends
                    // AddQuestContentProgressReq and the server turns that into the event. When the
                    // cutscene never plays, or plays and the report never arrives, nothing else can
                    // ever satisfy it: the parameter is the step's own id, so no other step
                    // finishing will match it. The quest sits there with no way forward.
                    //
                    // This is not a skip. The condition is met the same way the game would meet it,
                    // so the step's finishExec still runs and the quest carries on normally.
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }

                    int id = parseInt(ctx.queryParam("id"), 0);
                    if (id <= 0) {
                        res.put("ok", false);
                        res.put("error", "pass a main quest id or a sub-quest id, e.g. &id=1000");
                        ctx.json(res);
                        return;
                    }

                    int mainId = id > 100000 ? id / 100 : resolveMainId(qm, id);
                    GameMainQuest mq = mainId > 0 ? qm.getMainQuestById(mainId) : null;
                    if (mq == null) {
                        res.put("ok", false);
                        res.put("error", "quest " + id + " is not active on this account");
                        ctx.json(res);
                        return;
                    }

                    List<String> pushed = new ArrayList<>();
                    for (GameQuest sub : mq.getChildQuests().values()) {
                        if (sub.getState() != QuestState.QUEST_STATE_UNFINISHED) continue;
                        // When a specific sub-quest was named, leave its siblings alone.
                        if (id > 100000 && sub.getSubQuestId() != id) continue;
                        if (sub.getQuestData() == null) continue;

                        for (var cond : sub.getQuestData().getFinishCond()) {
                            if (cond.getType() == null) continue;

                            int[] params = cond.getParam() != null ? cond.getParam() : new int[0];
                            String paramStr = cond.getParamStr() != null ? cond.getParamStr() : "";
                            qm.triggerEvent(cond.getType(), paramStr, params);
                            pushed.add(sub.getSubQuestId() + ":" + cond.getType().name());
                        }
                    }

                    if (pushed.isEmpty()) {
                        res.put("ok", false);
                        res.put("error", "no unfinished step found for " + id);
                    } else {
                        res.put("message", "Pushed " + pushed.size() + " condition(s): " + String.join(", ", pushed));
                        res.put("pushed", pushed);
                    }
                    Grasscutter.getLogger().info("[Lumina] quest_advance uid={} id={} pushed={}", uidStr, id, pushed);
                    ctx.json(res);
                    return;
                }
                case "quest_refresh": {
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    p.sendPacket(new emu.grasscutter.server.packet.send.PacketQuestListNotify(p));
                    p.sendPacket(new emu.grasscutter.server.packet.send.PacketFinishedParentQuestNotify(p));
                    p.sendPacket(new emu.grasscutter.server.packet.send.PacketServerCondMeetQuestListUpdateNotify(p));
                    res.put("message", "Quest book rebuilt from server state");
                    Grasscutter.getLogger().info("[Lumina] quest_refresh uid={}", uidStr);
                    break;
                }
                case "artifact_set": {
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    int setId = parseInt(ctx.queryParam("id"), 0);
                    if (setId <= 0) {
                        res.put("ok", false); res.put("error", "missing artifact set id"); ctx.json(res); return;
                    }
                    try {
                        String path = Grasscutter.getConfig().folderStructure.resources + "/ExcelBinOutput/ReliquaryExcelConfigData.json";
                        var all = emu.grasscutter.utils.JsonUtils.loadToList(path, Piece.class);
                        // find highest rankLevel present for this set
                        int maxRank = 0;
                        for (Piece pc : all) if (pc.setId == setId && pc.rankLevel > maxRank) maxRank = pc.rankLevel;
                        int added = 0;
                        StringBuilder ids = new StringBuilder();
                        for (Piece pc : all) {
                            if (pc.setId != setId || pc.rankLevel != maxRank || pc.id <= 0) continue;
                            if (!GameData.getItemDataMap().containsKey(pc.id)) continue;
                            try { p.getInventory().addItem(pc.id, 1); added++; if (ids.length()>0) ids.append(", "); ids.append(pc.id); } catch (Exception ignored) {}
                        }
                        if (added > 0) {
                            res.put("message", "Added " + added + " pieces of artifact set " + setId + " (" + maxRank + "*): [" + ids + "]");
                        } else {
                            res.put("ok", false);
                            res.put("error", "No pieces found for artifact set " + setId);
                        }
                        Grasscutter.getLogger().info("[Lumina] artifact_set uid={} set={} rank={} added={}", uidStr, setId, maxRank, added);
                    } catch (Exception ex) {
                        res.put("ok", false);
                        res.put("error", "Failed reading artifact data: " + ex.getMessage());
                    }
                    break;
                }
                case "spawn_monster": {
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    int mid = parseInt(ctx.queryParam("id"), 0);
                    var md = mid > 0 ? GameData.getMonsterDataMap().get(mid) : null;
                    if (md == null) {
                        res.put("ok", false); res.put("error", "Unknown monster id " + mid); ctx.json(res); return;
                    }
                    var pos = new emu.grasscutter.game.world.Position(p.getPosition());
                    var rot = new emu.grasscutter.game.world.Position(p.getRotation());
                    var entity = new emu.grasscutter.game.entity.EntityMonster(p.getScene(), md, pos, rot, Math.max(1, p.getLevel()));
                    p.getScene().addEntity(entity);
                    res.put("message", "Spawned " + mid + " (lvl " + Math.max(1, p.getLevel()) + ") next to you");
                    Grasscutter.getLogger().info("[Lumina] spawn_monster uid={} id={}", uidStr, mid);
                    break;
                }
                case "relink": {
                    int srcUid = parseInt(ctx.queryParam("src"), 0);
                    String targetAcct = ctx.queryParam("to");
                    if (srcUid <= 0 || targetAcct == null || targetAcct.isEmpty()) {
                        res.put("ok", false);
                        res.put("error", "usage: relink&src=<sourcePlayerUid>&to=<targetAccountId>");
                        ctx.json(res);
                        return;
                    }
                    if (srcUid <= 0 || targetAcct == null || targetAcct.isEmpty()) {
                        res.put("ok", false);
                        res.put("error", "usage: relink&uid=<sourcePlayerUid>&to=<targetAccountId>");
                        ctx.json(res);
                        return;
                    }
                    Player src = Grasscutter.getGameServer().getPlayerByUid(srcUid, true);
                    if (src == null) {
                        res.put("ok", false);
                        res.put("error", "source player " + srcUid + " not found");
                        ctx.json(res);
                        return;
                    }
                    java.lang.reflect.Field f = emu.grasscutter.game.player.Player.class.getDeclaredField("accountId");
                    f.setAccessible(true);
                    int parked = 0;
                    for (int uid = 10000; uid <= 10015; uid++) {
                        try {
                            Player other = Grasscutter.getGameServer().getPlayerByUid(uid, true);
                            if (other != null && targetAcct.equals(other.getAccountId()) && other.getUid() != srcUid) {
                                f.set(other, targetAcct + "_old");
                                DatabaseManager.getGameDatastore().save(other);
                                parked++;
                            }
                        } catch (Throwable ignored) {}
                    }
                    f.set(src, targetAcct);
                    DatabaseManager.getGameDatastore().save(src);
                    res.put("ok", true);
                    res.put("message", "player " + srcUid + " now bound to account " + targetAcct + " (parked " + parked + ")");
                    break;
                }
                case "send_investigations": {
                    // Hands the Adventurer Handbook its chapters, on demand rather than at login.
                    // The message was rebuilt from an obfuscated dump; putting it in the login burst
                    // once left the client stuck on its loading screen with no way back in. Sent
                    // from here the worst case is one confused session and a relog.
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    // &mode=none|target|investigation picks what goes in the one field of the
                    // message that could not be named from the dump, so its meaning can be settled
                    // by trying it against a live client instead of guessing again.
                    // &mode=none|target|investigation|sort|reward|<number>
                    String mode = ctx.queryParam("mode");
                    if (mode == null) mode = "none";
                    var uf = emu.grasscutter.server.packet.send.PacketPlayerInvestigationAllInfoNotify.UnknownField.class;
                    var which = Enum.valueOf(uf, "NONE");
                    int literal = 0;
                    switch (mode.toLowerCase()) {
                        case "target" -> which = Enum.valueOf(uf, "TARGET_ID");
                        case "investigation" -> which = Enum.valueOf(uf, "INVESTIGATION_ID");
                        case "sort" -> which = Enum.valueOf(uf, "SORT_ORDER");
                        case "reward" -> which = Enum.valueOf(uf, "REWARD_ID");
                        case "quest" -> which = Enum.valueOf(uf, "QUEST_ID");
                        case "none" -> {}
                        default -> {
                            literal = parseInt(mode, -1);
                            if (literal >= 0) which = Enum.valueOf(uf, "LITERAL");
                        }
                    }

                    // &total=sum|count  - what a chapter reports as the size of the job
                    // &complete=1        - hand every task back as finished
                    // &targets=inline|separate|both - which list the rows travel in
                    var totalMode =
                            "count".equalsIgnoreCase(ctx.queryParam("total"))
                                    ? emu.grasscutter.server.packet.send
                                            .PacketPlayerInvestigationAllInfoNotify.TotalMode.COUNT
                                    : emu.grasscutter.server.packet.send
                                            .PacketPlayerInvestigationAllInfoNotify.TotalMode.SUM;
                    boolean complete = parseInt(ctx.queryParam("complete"), 0) == 1;
                    String targets = ctx.queryParam("targets");
                    if (targets == null || targets.isBlank()) targets = "inline";

                    // &id=quest|target - what names a task row
                    // &id=quest|target|investigation - what field 5 carries
                    var imClass = emu.grasscutter.server.packet.send
                            .PacketPlayerInvestigationAllInfoNotify.IdentityMode.class;
                    String idParam = ctx.queryParam("id");
                    var im = Enum.valueOf(imClass, "QUEST_ID");
                    if ("target".equalsIgnoreCase(idParam)) im = Enum.valueOf(imClass, "TARGET_ID");
                    else if ("investigation".equalsIgnoreCase(idParam))
                        im = Enum.valueOf(imClass, "INVESTIGATION_ID");

                    // &chapter=10001 (comma separated) - send only those chapters and their rows
                    var only = new java.util.HashSet<Integer>();
                    String chapterParam = ctx.queryParam("chapter");
                    if (chapterParam != null && !chapterParam.isBlank()) {
                        for (String part : chapterParam.split(",")) {
                            int id = parseInt(part.trim(), 0);
                            if (id > 0) only.add(id);
                        }
                    }

                    var notify =
                            new emu.grasscutter.server.packet.send.PacketPlayerInvestigationAllInfoNotify(
                                            p, which, totalMode, complete, literal, im, only,
                                            "invalid".equalsIgnoreCase(ctx.queryParam("state"))
                                                    ? emu.grasscutter.server.packet.send
                                                            .PacketPlayerInvestigationAllInfoNotify.EntryState.INVALID
                                                    : complete
                                                            ? emu.grasscutter.server.packet.send
                                                                    .PacketPlayerInvestigationAllInfoNotify.EntryState.COMPLETE
                                                            : emu.grasscutter.server.packet.send
                                                                    .PacketPlayerInvestigationAllInfoNotify.EntryState.IN_PROGRESS,
                                            parseInt(ctx.queryParam("swap"), 0) == 1);
                    res.put("chapters", only.isEmpty() ? "all" : only.toString());
                    res.put("identity", im.name());

                    if (!"separate".equalsIgnoreCase(targets)) {
                        p.sendPacket(notify);
                    }
                    if (!"inline".equalsIgnoreCase(targets)) {
                        p.sendPacket(
                                new emu.grasscutter.server.packet.send.PacketPlayerInvestigationTargetNotify(
                                        notify.getBuiltTargets()));
                    }

                    // &update=1 - follow with PlayerInvestigationNotify (6827), the update half of
                    // the pair, which in the achievement system is what makes the client redraw.
                    if (parseInt(ctx.queryParam("update"), 0) == 1) {
                        p.sendPacket(
                                new emu.grasscutter.server.packet.send.PacketPlayerInvestigationNotify(
                                        notify.getBuiltInvestigations()));
                        res.put("update", "PlayerInvestigationNotify sent");
                    }

                    res.put("mode", which.name());
                    res.put("total", totalMode.name());
                    res.put("complete", complete);
                    res.put("targets", targets);
                    res.put("rows", notify.getBuiltTargets().size());
                    res.put("message", "Sent the handbook chapters (" + which.name() + ", total="
                            + totalMode.name() + ", complete=" + complete + ", targets=" + targets
                            + ") - open the Adventurer Handbook now");
                    Grasscutter.getLogger().info("[Lumina] send_investigations uid={}", uidStr);
                    break;
                }
                case "handbook_progress": {
                    // What the server genuinely knows about this account's progress, for the
                    // handbook page to mark things off against. Nothing here is inferred: the
                    // investigation tasks themselves cannot be tracked (their ids belong to the
                    // client's own numbering), so they are simply not reported.
                    var progress = p.getPlayerProgress();

                    var clearedDungeons = new ArrayList<Integer>();
                    if (progress != null && progress.getCompletedDungeons() != null) {
                        progress.getCompletedDungeons().forEach((int d) -> clearedDungeons.add(d));
                    }

                    var seenEnemies = new HashMap<String, Integer>();
                    if (p.getCodex() != null && p.getCodex().getUnlockedAnimal() != null) {
                        p.getCodex().getUnlockedAnimal()
                                .forEach((id, count) -> seenEnemies.put(String.valueOf(id), count));
                    }

                    res.put("adventureRank", p.getLevel());
                    res.put("worldLevel", p.getWorldLevel());
                    res.put("nickname", p.getNickname());
                    res.put("clearedDungeons", clearedDungeons);
                    res.put("seenEnemies", seenEnemies);
                    res.put("charactersOwned", p.getAvatars().getAvatarCount());
                    res.put("echoesOwned", p.getTraceEffectList().size());
                    res.put("online", p.isOnline());
                    break;
                }
                case "give_items": {
                    // Hand over a list of items in one call, so the handbook page can pay out a
                    // whole reward rather than firing one /grant per line.
                    //   &items=201:50,202:10000,104003:2
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }

                    String itemParam = ctx.queryParam("items");
                    if (itemParam == null || itemParam.isBlank()) {
                        res.put("ok", false);
                        res.put("error", "pass items, e.g. &items=201:50,202:10000");
                        ctx.json(res);
                        return;
                    }

                    var given = new ArrayList<String>();
                    var skipped = new ArrayList<String>();
                    for (String entry : itemParam.split(",")) {
                        String[] bits = entry.trim().split(":");
                        int itemId = parseInt(bits[0], 0);
                        int count = bits.length > 1 ? Math.max(1, parseInt(bits[1], 1)) : 1;
                        if (itemId <= 0) { skipped.add(entry); continue; }

                        // An id with no item behind it would otherwise throw halfway through and
                        // leave the reward half paid.
                        if (GameData.getItemDataMap().get(itemId) == null) { skipped.add(entry); continue; }

                        p.getInventory().addItem(itemId, count);
                        given.add(itemId + "x" + count);
                    }

                    res.put("given", given);
                    if (!skipped.isEmpty()) res.put("skipped", skipped);
                    res.put("message", "Gave " + given.size() + " item stack(s)"
                            + (skipped.isEmpty() ? "" : ", skipped " + skipped.size() + " unknown"));
                    Grasscutter.getLogger().info("[Lumina] give_items uid={} given={} skipped={}",
                            uidStr, given.size(), skipped.size());
                    break;
                }
                case "set_time": {
                    // The in-game clock sends its request and the world clock does move, but the
                    // menu will not accept the reply, so it sits frozen. This does the same job
                    // from outside the client: move the world clock and tell the client at once.
                    //
                    //   &time=18:30      or  &hour=18&minute=30
                    //   &days=1          whole days to skip on top (optional)
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    var world = p.getWorld();
                    if (world == null) {
                        res.put("ok", false);
                        res.put("error", "player is not in a world yet");
                        ctx.json(res);
                        return;
                    }

                    int hour = parseInt(ctx.queryParam("hour"), -1);
                    int minute = parseInt(ctx.queryParam("minute"), 0);

                    String timeParam = ctx.queryParam("time");
                    if (timeParam != null && !timeParam.isBlank()) {
                        String[] bits = timeParam.trim().split(":");
                        hour = parseInt(bits[0], -1);
                        minute = bits.length > 1 ? parseInt(bits[1], 0) : 0;
                    }

                    if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                        res.put("ok", false);
                        res.put("error", "pass a time of day, e.g. &time=18:30 or &hour=18&minute=30");
                        ctx.json(res);
                        return;
                    }

                    int days = Math.max(0, parseInt(ctx.queryParam("days"), 0));
                    int before = world.getGameTime();
                    int target = hour * 60 + minute;

                    world.changeTime(target, days);

                    // changeTime refuses outright while the world is time-locked, so say which
                    // happened rather than reporting success either way.
                    int after = world.getGameTime();
                    boolean moved = after == target;

                    // The world only syncs its clock every ten seconds; push it now so the sky and
                    // the on-screen clock follow immediately.
                    world.getPlayers().forEach(pl -> pl.sendPacket(
                            new emu.grasscutter.server.packet.send.PacketPlayerGameTimeNotify(pl)));

                    res.put("ok", moved);
                    res.put("before", String.format("%02d:%02d", before / 60, before % 60));
                    res.put("after", String.format("%02d:%02d", after / 60, after % 60));
                    res.put("daysSkipped", days);
                    res.put("message", moved
                            ? "Time set to " + String.format("%02d:%02d", after / 60, after % 60)
                              + (days > 0 ? " (+" + days + " day(s))" : "")
                            : "The world clock did not move - it is time-locked");
                    Grasscutter.getLogger().info("[Lumina] set_time uid={} {} -> {} (+{}d) moved={}",
                            uidStr, before, after, days, moved);
                    break;
                }
                case "unlock_echoes": {
                    // The per-character trace effects, named "Echo: ..." in game. A character can
                    // only be given one this account holds; picking one it does not hold is refused,
                    // which is why some characters' echoes could not be applied.
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }

                    var added = new ArrayList<Integer>();
                    for (var effect : GameData.getAvatarTraceEffectDataMap().values()) {
                        if (p.getTraceEffectList().contains(effect.getId())) continue;
                        p.addTraceEffect(effect.getId());
                        added.add(effect.getId());
                    }
                    if (!added.isEmpty()) p.save();

                    res.put("granted", added);
                    res.put("total", p.getTraceEffectList().size());
                    res.put("message", added.isEmpty()
                            ? "Every echo was already unlocked (" + p.getTraceEffectList().size() + ")"
                            : "Unlocked " + added.size() + " echo(es); " + p.getTraceEffectList().size()
                              + " in total. Reopen the character screen to see them.");
                    Grasscutter.getLogger().info("[Lumina] unlock_echoes uid={} granted={}",
                            uidStr, added.size());
                    break;
                }
                case "birthday_mail": {
                    // Runs the real birthday check against a date you choose, rather than waiting
                    // for the day to come round. Nothing is faked - this is the same call login
                    // makes, so if it delivers here it delivers on the day.
                    //
                    //   &date=2026-10-03   the date to pretend it is (default: the player's own birthday, this year)
                    //   &again=1           clear the once-a-year guard first, so it can be retried
                    var birthday = p.getBirthday();
                    if (birthday == null || birthday.getDay() <= 0) {
                        res.put("ok", false);
                        res.put("error", "Player " + uidStr + " has no birthday set - set one in game first");
                        ctx.json(res);
                        return;
                    }

                    java.time.LocalDate when;
                    String dateParam = ctx.queryParam("date");
                    if (dateParam != null && !dateParam.isBlank()) {
                        try {
                            when = java.time.LocalDate.parse(dateParam.trim());
                        } catch (Exception e) {
                            res.put("ok", false);
                            res.put("error", "date must look like 2026-10-03");
                            ctx.json(res);
                            return;
                        }
                    } else {
                        when = java.time.LocalDate.of(
                                java.time.LocalDate.now().getYear(), birthday.getMonth(), birthday.getDay());
                    }

                    if (parseInt(ctx.queryParam("again"), 0) == 1) {
                        p.setLastBirthdayMailYear(0);
                        p.save();
                    }

                    int before = p.getMailHandler().getMail().size();
                    emu.grasscutter.game.mail.BirthdayMailSystem.checkAndSend(p, when);
                    int after = p.getMailHandler().getMail().size();

                    res.put("birthday", birthday.getMonth() + "-" + birthday.getDay());
                    res.put("checkedAs", when.toString());
                    res.put("sent", after > before);
                    res.put("mailCount", after);
                    res.put("message", after > before
                            ? "Birthday mail delivered - open your mailbox"
                            : "No mail sent. Either the date is not the player's birthday, or it has"
                              + " already been sent this year (add &again=1 to retry)");
                    Grasscutter.getLogger().info("[Lumina] birthday_mail uid={} as={} sent={}",
                            uidStr, when, after > before);
                    break;
                }
                case "send_mail": {
                    // One call, one mail. The in-game /sendMail command walks through five steps in
                    // the chat box - pick a recipient, set a title, set the body, set a sender, then
                    // finish - which cannot be driven from here and is easy to abandon half-built.
                    //
                    //   &to=10001            recipient uid, or "all"
                    //   &title=Hello
                    //   &content=Some text
                    //   &sender=Server
                    //   &items=201:1000,102:5:90    itemId:count[:level], comma separated
                    String to = LuminaAuth.isAdmin(ctx) ? ctx.queryParam("to") : LuminaAuth.uid(ctx);
                    if (to == null || to.isBlank()) to = uidStr;

                    String title = ctx.queryParam("title");
                    String content = ctx.queryParam("content");
                    String from = ctx.queryParam("sender");
                    if (title == null || title.isBlank()) title = "A message";
                    if (content == null) content = "";
                    if (from == null || from.isBlank()) from = "Server";

                    // Parse the attachments once; each recipient gets their own copies below.
                    var parsed = new ArrayList<int[]>();
                    String itemParam = ctx.queryParam("items");
                    if (itemParam != null && !itemParam.isBlank()) {
                        for (String entry : itemParam.split(",")) {
                            String[] bits = entry.trim().split(":");
                            if (bits.length == 0 || bits[0].isBlank()) continue;
                            int itemId = parseInt(bits[0], 0);
                            if (itemId <= 0) {
                                res.put("ok", false);
                                res.put("error", "bad item id in: " + entry);
                                ctx.json(res);
                                return;
                            }
                            parsed.add(new int[] {
                                itemId,
                                bits.length > 1 ? Math.max(1, parseInt(bits[1], 1)) : 1,
                                bits.length > 2 ? Math.max(1, parseInt(bits[2], 1)) : 1
                            });
                        }
                    }

                    var recipients = new ArrayList<Integer>();
                    if ("all".equalsIgnoreCase(to)) {
                        // getByGameClass hands back a Stream, not a collection.
                        DatabaseHelper.getByGameClass(Player.class)
                                .forEach(stored -> recipients.add(stored.getUid()));
                    } else {
                        int target = parseInt(to, 0);
                        if (target <= 0) {
                            res.put("ok", false);
                            res.put("error", "pass a uid or \"all\", e.g. &to=10001");
                            ctx.json(res);
                            return;
                        }
                        recipients.add(target);
                    }

                    var delivered = new ArrayList<Integer>();
                    var missed = new ArrayList<Integer>();
                    for (int target : recipients) {
                        Player recipient = Grasscutter.getGameServer().getPlayerByUid(target, true);
                        if (recipient == null) {
                            missed.add(target);
                            continue;
                        }

                        // A fresh Mail per recipient. One shared instance carries a single database
                        // id and owner, so reusing it for a second recipient rewrites the first
                        // person's mail instead of writing a new one.
                        var items = new ArrayList<emu.grasscutter.game.mail.Mail.MailItem>();
                        for (int[] bits : parsed)
                            items.add(new emu.grasscutter.game.mail.Mail.MailItem(bits[0], bits[1], bits[2]));

                        var mail = new emu.grasscutter.game.mail.Mail();
                        mail.mailContent =
                                new emu.grasscutter.game.mail.Mail.MailContent(title, content, from);
                        mail.itemList = items;

                        recipient.sendMail(mail);
                        delivered.add(target);
                    }

                    res.put("delivered", delivered);
                    if (!missed.isEmpty()) res.put("noSuchPlayer", missed);
                    res.put("attachments", parsed.size());
                    res.put("message", "Sent \"" + title + "\" to " + delivered.size()
                            + " player(s) with " + parsed.size() + " attachment(s)");
                    Grasscutter.getLogger().info("[Lumina] send_mail to={} delivered={} items={}",
                            to, delivered.size(), parsed.size());
                    break;
                }
                case "open_state": {
                    // Flip one open state and tell the client straight away. The client is told
                    // about open states only in the login burst, so without the notify a change
                    // here would sit unseen until the next relog.
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    int id = parseInt(ctx.queryParam("id"), 0);
                    int v = parseInt(ctx.queryParam("value"), 1);
                    if (id <= 0) {
                        res.put("ok", false);
                        res.put("error", "pass the open state id, e.g. &id=4608&value=1");
                        ctx.json(res);
                        return;
                    }
                    p.getProgressManager().forceSetOpenState(id, v);
                    p.save();
                    res.put("message", "Open state " + id + " set to " + v);
                    Grasscutter.getLogger().info("[Lumina] open_state uid={} {}={}", uidStr, id, v);
                    break;
                }
                case "open_states_shut": {
                    // Every open state the player does not have, in one go, so a feature locked
                    // behind an unknown one can be found by trying them all and then narrowing.
                    // Range-limited on purpose: &from= &to= lets the search be bisected.
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    int from = parseInt(ctx.queryParam("from"), 0);
                    int to = parseInt(ctx.queryParam("to"), Integer.MAX_VALUE);
                    int v = parseInt(ctx.queryParam("value"), 1);
                    var changed = new ArrayList<Integer>();
                    for (var state : GameData.getOpenStateList()) {
                        int id = state.getId();
                        if (id < from || id > to) continue;
                        if (p.getProgressManager().getOpenState(id) == v) continue;
                        p.getProgressManager().forceSetOpenState(id, v);
                        changed.add(id);
                    }
                    p.save();
                    res.put("changed", changed.size());
                    res.put("ids", changed);
                    res.put("message", "Set " + changed.size() + " open state(s) to " + v
                            + " in range " + from + ".." + (to == Integer.MAX_VALUE ? "end" : to));
                    Grasscutter.getLogger().info("[Lumina] open_states_shut uid={} changed={} value={}",
                            uidStr, changed.size(), v);
                    break;
                }
                case "open_states_list": {
                    // What the player has and has not, so the search has somewhere to start.
                    var shut = new ArrayList<Integer>();
                    for (var state : GameData.getOpenStateList()) {
                        if (p.getProgressManager().getOpenState(state.getId()) == 0) shut.add(state.getId());
                    }
                    res.put("shut", shut);
                    res.put("shutCount", shut.size());
                    break;
                }
                case "teleport": {
                    // Walks the player into a scene the world has no doorway for. Interiors are
                    // entered through a PersonalSceneJumpPoint gadget, and where that gadget is not
                    // in the scene the client never offers the interaction - there is nothing to
                    // press F on, so no amount of standing in the right place gets you inside. This
                    // does the same transfer the doorway would.
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }

                    int sceneId = parseInt(ctx.queryParam("scene"), 0);
                    if (sceneId <= 0) {
                        res.put("ok", false);
                        res.put("error", "missing scene id");
                        ctx.json(res);
                        return;
                    }

                    // Coordinates are optional: with none given the player keeps their current
                    // position, which is what the overworld wants. An interior needs the point's
                    // own arrival spot or the player lands outside the room's geometry.
                    Position pos =
                            ctx.queryParam("x") != null
                                    ? new Position(
                                            (float) parseDouble(ctx.queryParam("x")),
                                            (float) parseDouble(ctx.queryParam("y")),
                                            (float) parseDouble(ctx.queryParam("z")))
                                    : p.getPosition().clone();

                    int from = p.getSceneId();
                    boolean moved = p.getWorld().transferPlayerToScene(p, sceneId, pos);
                    if (moved) p.getScene().setPrevScene(from);

                    res.put("ok", moved);
                    res.put("fromScene", from);
                    res.put("toScene", sceneId);
                    res.put("message", moved ? ("Moved to scene " + sceneId) : ("Could not enter scene " + sceneId));
                    Grasscutter.getLogger()
                            .info("[Lumina] teleport uid={} {}->{} ok={}", uidStr, from, sceneId, moved);
                    ctx.json(res);
                    return;
                }
                case "godmode": {
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    int v = parseInt(ctx.queryParam("value"), 0);
                    p.setInGodMode(v == 1);
                    break;
                }
                case "fly": {
                    if (!p.isOnline()) { offline(res, uidStr); ctx.json(res); return; }
                    int v = parseInt(ctx.queryParam("value"), -1);
                    int current = p.getProperty(PlayerProperty.PROP_IS_FLYABLE);
                    if (v == -1) v = current > 0 ? 0 : 1;
                    boolean success = p.setProperty(PlayerProperty.PROP_IS_FLYABLE, v);
                    res.put("ok", success);
                    res.put("previousValue", current);
                    res.put("newValue", v);
                    res.put("message", success ? (v == 1 ? "Fly ON" : "Fly OFF") : "Failed");
                    Grasscutter.getLogger().info("[Lumina] fly uid={} {}->{} success={}", uidStr, current, v, success);
                    ctx.json(res);
                    return;
                }
                case "quest_unfake": {
                    // Undoes forceFinishMainQuestsOnLogin: the client was told every main quest was
                    // finished, so nothing ever tracked. Quests this server has data for go back to
                    // being played normally; the rest must stay faked or their regions re-lock.
                    Set<Integer> forced = p.getForcedFinishedQuests();
                    if (forced == null || forced.isEmpty()) {
                        res.put("message", "Nothing to undo - no quests are force-finished for " + uidStr);
                        break;
                    }
                    int before = forced.size();
                    forced.removeIf(id -> GameData.getMainQuestDataMap().containsKey(id));
                    int after = forced.size();
                    DatabaseManager.getGameDatastore().save(p);
                    res.put("removed", before - after);
                    res.put("kept", after);
                    res.put("message", "Restored " + (before - after) + " quests to normal play, kept "
                            + after + " that have no server data. Relog to rebuild the quest book.");
                    Grasscutter.getLogger().info("[Lumina] quest_unfake uid={} {}->{}", uidStr, before, after);
                    break;
                }
                default:
                    res.put("ok", false);
                    res.put("error", "unknown action: " + action);
                    ctx.json(res);
                    return;
            }
            // Only the branches that did not already report a failure count as success -
            // a plain put() here would turn every "ok": false set above back into true.
            res.putIfAbsent("ok", true);
        } catch (Exception e) {
            Grasscutter.getLogger().error("[Lumina] /control error: {}", e.getMessage(), e);
            res.put("ok", false);
            res.put("error", e.getMessage());
        }
        ctx.json(res);
    }

    private void offline(Map<String, Object> res, String uid) {
        res.put("ok", false);
        res.put("error", "UID " + uid + " is not logged in - log into the game with this account first");
    }

    public static class Piece {
        public int id;
        public int setId;
        public int rankLevel;
    }
}

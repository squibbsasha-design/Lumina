package lumina.backend;

import at.favre.lib.crypto.bcrypt.BCrypt;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.Account;
import io.javalin.Javalin;
import io.javalin.http.Context;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Website accounts for Lumina.
 *
 * <p>A website account IS a game account: same username, same password. Signing up on the site
 * creates the game account; signing in to the site needs a game account that already has a
 * password (the game sets it on the first login). Every Lumina call then acts on the signed-in
 * account's own character - a "uid" sent by the browser is ignored unless the account is an
 * admin (permission "*" or "lumina.admin").
 *
 * <p>Sessions live in memory: a server restart signs everyone out.
 */
public final class LuminaAuth {
    public static final String HEADER = "Authorization";
    private static final String ATTR = "lumina.session";
    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_]{3,20}$");
    private static final long SESSION_IDLE_MS = 7L * 24 * 3600 * 1000;
    private static final int MAX_FAILS = 5;
    private static final long LOCK_MS = 60_000;
    private static final int MAX_SIGNUPS_PER_HOUR = 20;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Map<String, Session> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<String, long[]> FAILS = new ConcurrentHashMap<>(); // name -> {count, lockedUntil}
    private static final ArrayDeque<Long> SIGNUPS = new ArrayDeque<>();

    private LuminaAuth() {}

    /** One signed-in browser. */
    public static final class Session {
        final String token;
        final String accountId;
        final String username;
        volatile long lastSeen;

        Session(String token, Account account) {
            this.token = token;
            this.accountId = account.getId();
            this.username = account.getUsername();
            this.lastSeen = System.currentTimeMillis();
        }

        Account account() {
            return DatabaseHelper.getAccountById(this.accountId);
        }
    }

    /** @param local the router's same-machine check, applied before every auth call */
    public static void applyRoutes(Javalin javalin, java.util.function.Predicate<Context> local) {
        javalin.post("/lumina/auth/register", ctx -> { if (local.test(ctx)) register(ctx); });
        javalin.post("/lumina/auth/login", ctx -> { if (local.test(ctx)) login(ctx); });
        javalin.post("/lumina/auth/logout", ctx -> { if (local.test(ctx)) logout(ctx); });
        javalin.get("/lumina/auth/me", ctx -> {
            if (local.test(ctx) && require(ctx)) ctx.json(describe(session(ctx)));
        });
    }

    // ---------------------------------------------------------------- endpoints

    private static void register(Context ctx) {
        var body = body(ctx);
        String username = str(body, "username");
        String password = raw(body, "password");
        if (!USERNAME.matcher(username).matches()) {
            fail(ctx, 400, "Username must be 3-20 letters, numbers or _");
            return;
        }
        if (password.length() < 6 || password.length() > 72) {
            fail(ctx, 400, "Password must be 6-72 characters");
            return;
        }
        synchronized (SIGNUPS) {
            long now = System.currentTimeMillis();
            while (!SIGNUPS.isEmpty() && now - SIGNUPS.peekFirst() > 3_600_000) SIGNUPS.pollFirst();
            if (SIGNUPS.size() >= MAX_SIGNUPS_PER_HOUR) {
                fail(ctx, 429, "Too many new accounts right now - try again later");
                return;
            }
            if (DatabaseHelper.getAccountByName(username) != null) {
                fail(ctx, 409, "That username is taken");
                return;
            }
            String hash = BCrypt.withDefaults().hashToString(10, password.toCharArray());
            Account account = DatabaseHelper.createAccountWithPassword(username, hash);
            if (account == null) {
                fail(ctx, 409, "That username is taken");
                return;
            }
            SIGNUPS.addLast(now);
            Grasscutter.getLogger().info("[Lumina] website sign-up created account {}", username);
            startSession(ctx, account);
        }
    }

    private static void login(Context ctx) {
        var body = body(ctx);
        String username = str(body, "username");
        String password = raw(body, "password");
        String key = username.toLowerCase();
        long now = System.currentTimeMillis();
        long[] f = FAILS.get(key);
        if (f != null && f[1] > now) {
            fail(ctx, 429, "Too many wrong passwords - wait a minute and try again");
            return;
        }
        Account account = username.isEmpty() ? null : DatabaseHelper.getAccountByName(username);
        if (account != null && (account.getPassword() == null || account.getPassword().isEmpty())) {
            // Account.verifyPassword() accepts ANY password for an account without one, so never
            // let such an account in here. The game sets the password on its first login.
            fail(ctx, 403, "This account has no password yet - log into the game with it once, then sign in here");
            return;
        }
        if (account == null || !account.verifyPassword(password)) {
            long[] next = FAILS.compute(key, (k, v) -> {
                long[] r = v == null || v[1] > 0 && v[1] <= now ? new long[] {0, 0} : v;
                r[0]++;
                if (r[0] >= MAX_FAILS) r[1] = now + LOCK_MS;
                return r;
            });
            fail(ctx, 401, next[1] > now ? "Too many wrong passwords - wait a minute and try again"
                    : "Wrong username or password");
            return;
        }
        FAILS.remove(key);
        startSession(ctx, account);
    }

    private static void logout(Context ctx) {
        String token = token(ctx);
        if (token != null) SESSIONS.remove(token);
        var res = new HashMap<String, Object>();
        res.put("ok", true);
        ctx.json(res);
    }

    // ---------------------------------------------------------------- gate used by LuminaRouter

    /** Lets the request through only with a valid session; answers 401 otherwise. */
    public static boolean require(Context ctx) {
        String token = token(ctx);
        Session s = token == null ? null : SESSIONS.get(token);
        long now = System.currentTimeMillis();
        if (s != null && now - s.lastSeen > SESSION_IDLE_MS) {
            SESSIONS.remove(token);
            s = null;
        }
        if (s == null || s.account() == null) {
            fail(ctx, 401, "Please sign in");
            return false;
        }
        s.lastSeen = now;
        ctx.attribute(ATTR, s);
        return true;
    }

    /** Signed in AND an admin; answers 403 otherwise. */
    public static boolean requireAdmin(Context ctx) {
        if (!require(ctx)) return false;
        if (isAdmin(ctx)) return true;
        fail(ctx, 403, "Admins only");
        return false;
    }

    public static boolean isAdmin(Context ctx) {
        Session s = session(ctx);
        Account a = s == null ? null : s.account();
        return a != null && (a.hasPermission("*") || a.hasPermission("lumina.admin"));
    }

    /** The character this request acts on: the signed-in account's own, or ?uid= for admins. */
    public static String uid(Context ctx) {
        if (isAdmin(ctx)) {
            String asked = ctx.queryParam("uid");
            if (asked != null && !asked.isBlank()) return asked.trim();
        }
        return ownUid(session(ctx));
    }

    public static String ownUid(Session s) {
        Account a = s == null ? null : s.account();
        if (a == null) return "";
        var player = DatabaseHelper.getPlayerByAccount(a);
        if (player != null) return Integer.toString(player.getUid());
        return a.getReservedPlayerUid() > 0 ? Integer.toString(a.getReservedPlayerUid()) : "";
    }

    // ---------------------------------------------------------------- helpers

    private static Session session(Context ctx) {
        return ctx.attribute(ATTR);
    }

    private static void startSession(Context ctx, Account account) {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = HexFormat.of().formatHex(raw);
        Session s = new Session(token, account);
        SESSIONS.put(token, s);
        ctx.attribute(ATTR, s);
        var res = describe(s);
        res.put("token", token);
        ctx.json(res);
    }

    private static HashMap<String, Object> describe(Session s) {
        var res = new HashMap<String, Object>();
        Account a = s.account();
        String uid = ownUid(s);
        res.put("ok", true);
        res.put("username", s.username);
        res.put("uid", uid);
        res.put("hasCharacter", !uid.isEmpty());
        res.put("admin", a != null && (a.hasPermission("*") || a.hasPermission("lumina.admin")));
        return res;
    }

    private static String token(Context ctx) {
        String h = ctx.header(HEADER);
        if (h != null && h.regionMatches(true, 0, "Bearer ", 0, 7)) {
            String t = h.substring(7).trim();
            return t.isEmpty() ? null : t;
        }
        return null;
    }

    private static JsonObject body(Context ctx) {
        try {
            var el = JsonParser.parseString(ctx.body());
            return el.isJsonObject() ? el.getAsJsonObject() : new JsonObject();
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    private static String str(JsonObject o, String key) {
        try {
            return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString().trim() : "";
        } catch (Exception e) {
            return "";
        }
    }

    /** Exactly as typed - passwords must not be trimmed. */
    private static String raw(JsonObject o, String key) {
        try {
            return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
        } catch (Exception e) {
            return "";
        }
    }

    private static void fail(Context ctx, int status, String message) {
        var res = new HashMap<String, Object>();
        res.put("ok", false);
        res.put("error", message);
        ctx.status(status).json(res);
    }
}

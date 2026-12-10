# Lumina local production deployment

This deployment keeps LunaGC on this PC. Builds and tests use isolated ports while the current
server remains online, then the validated jar/plugin are swapped with a short restart. This is not
zero-downtime hot deployment: LunaGC is one stateful Java game process and connected sessions end
during the release swap.

## Verified network boundary (28 August 2026)

| Exposure | Protocol/port | Process | Action |
|---|---:|---|---|
| Public | TCP 8088 | LunaGC HTTP dispatch/login | Forward and allow |
| Public | UDP 22101 | LunaGC KCP game transport | Forward and allow |
| Private | TCP 27017 | MongoDB on `127.0.0.1` | Never forward |
| Private | TCP 5432 | PostgreSQL on `127.0.0.1` | Never forward |
| Private | `/lumina/*` on TCP 8088 | Lumina administration | Loopback-only in the plugin |
| Unrelated/private | TCP 443, UDP 9453/41641, RDP 3389, SSH 22, dev ports | Other/absent services | Never forward |

The PC LAN address is `192.168.1.184`. The router WAN IPv4 and an independent Internet IPv4 check
matched, so this connection was not behind CGNAT at the time of the audit. The Wi-Fi network profile
was Public and there were no existing inbound 8088/22101 rules.

## One-time setup

1. Reserve `192.168.1.184` for this PC in the router DHCP settings.
2. In the DGA0122 router, open **WAN Services / Port Forwarding** and add exactly:
   - external TCP `8088` -> `192.168.1.184`, internal TCP `8088`
   - external UDP `22101` -> `192.168.1.184`, internal UDP `22101`
3. Do not use DMZ or an "all protocols" rule. Do not forward TCP 22101 or UDP 8088.
4. From an Administrator PowerShell on this trusted home Wi-Fi, run:

   ```powershell
   .\deployment\Configure-LuminaFirewall.ps1 -SetHomeNetworkPrivate
   ```

5. Create a free DuckDNS subdomain, then configure the stable hostname and five-minute updater:

   ```powershell
   .\deployment\Initialize-LuminaDeployment.ps1
   .\deployment\Configure-LuminaDuckDns.ps1 -Domain your-subdomain -InstallScheduledTask
   ```

   The DuckDNS token is encrypted for this Windows user and is stored only under the ignored
   `deployment-runtime/shared` directory. Players use the hostname, so public-IP changes and code
   releases do not require a new address.

6. Fully stop the old `ServerStart.cmd` process once. Run `update.cmd`. From then on, use
   `update.cmd` for releases.

## Update behavior

`update.cmd` performs these gates in order:

1. Records Git commit, dirty/untracked state, and artifact SHA-256 hashes.
2. Builds a uniquely named jar without touching the active jar.
3. Builds LuminaBackend into the staged release, including the loopback-only admin guard.
4. Runs the full Gradle tests on TCP 18088, UDP 32101, and MongoDB database
   `grasscutter_staging_test`.
5. Waits briefly for online players to leave; it cancels instead of force-killing a busy server.
6. Sends LunaGC's real `stop` console command through the managed host, allowing shutdown hooks and
   database operations to finish.
7. Starts the new release and requires both `/status/server` and the KCP UDP listener to be healthy.
8. Automatically starts the previous release if health checks fail.

The MongoDB process/database, canonical config, resources, data, cache, and logs live outside each
replaceable release. Use `deployment\Rollback-Lumina.ps1` for a manual rollback. A real client
login and world-entry check remains the final release gate because a port check cannot emulate the
Genshin client protocol.

## Gradual capacity test

Start with 10 concurrent players, then 25, 50, 75, and 100. Hold each stage for at least 15 minutes
and run:

```powershell
.\deployment\Monitor-LuminaCapacity.ps1 -Minutes 15
```

Review `deployment-runtime/logs/capacity-*.csv`, server errors, latency, packet loss, and router
upload saturation before increasing the group. The measured broadband upload was about 8.7 Mbps,
so 200 simultaneous players is a target to test—not a capacity the current connection can safely
promise.

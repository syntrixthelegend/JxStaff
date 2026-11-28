# JxStaff

**Authors:** Joban, Alex  
A free, lightweight, Folia-supported Minecraft Staff & Punishment Suite (LiteBans parity+) with AxAuctions-style configurable GUIs, multi-database support, and Discord Webhooks.

## Features
- **Multi-Database + Ordered Write Queue**: H2 (default), SQLite, and MySQL 8 (`utf8mb4`) with HikariCP pooling and clean shutdown flushing.
- **LiteBans-Parity+ Punishments**: `/ban`, `/tempban`, `/ipban`, `/mute`, `/tempmute`, `/ipmute`, `/kick`, `/warn` (with auto-escalation thresholds), `/unban`, `/unmute`, `/unwarn`, `/checkban`, `/checkmute`, `/alts` (`/dupeip`), `/staffrollback`, `/note`, and `-s` silent flag.
- **AxAuctions-Style GUIs (`guis/*.yml`)**: `/punish <player>`, `/history <player>` (click to revoke), `/reports` (click to claim/teleport/punish/resolve), and `/alts <player>`.
- **Staff Tools**: `/staffmode` (`/mod` with DB-backed inventory/gamemode crash recovery), `/vanish` (`/v`), `/freeze` (`/ss` with logout auto-ban), `/invsee`, `/ecsee`, and `/report`.
- **Discord Webhooks (`discord.yml`)**: Embeds for `ban`, `mute`, `kick`, `warn`, `unban`, `unmute`, `report`, and `freeze`.

## Building
Requires **Java 17+** and **Maven 3.8+**:
```bash
mvn test && mvn clean package
```
This produces a lightweight JAR (`target/JxStaff-1.0.0.jar`) using Paper/Spigot's `libraries:` loader in `plugin.yml`.

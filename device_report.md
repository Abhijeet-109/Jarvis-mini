# Realme 7 (`RMX2151`) Storage & RAM Analysis

> **Collected:** 2026-12-26 · **Transport:** `adb -s 192.168.14.5:45097` (second transport: `adb-MV4TH6PFGQNNMZVO-8mNfCR._adb-tls-connect._tcp`)  
> **Mode:** Read-only diagnostic. **Zero changes made to the device.**  
> **Goal:** Fit a ~2.6 GB local AI model → need **≥ 5.0 GB free storage** (currently **1.8G / 1.90 GiB free**) and as much free RAM as possible.

---

## 1. Device Summary

| Field | Measured Value | Source |
|---|---|---|
| **Model** | `RMX2151` (Realme 7) | `getprop ro.product.model` |
| **Android Version** | `12` (API 31) | `getprop ro.build.version.release` |
| **Chipset / Platform** | `mt6785` (MediaTek Helio G95/G85 family) | `getprop ro.board.platform` |
| **CPU ABI** | `arm64-v8a` | `getprop ro.product.cpu.abi` |
| **Users Running** | `User 0 (Owner)` + `User 999 (multiApp)` | `pm list users` |
| **Packages** | `33` user (`-3`), `308` system (`-s`), `8` already disabled (`-d`) | `pm list packages` |
| **Total RAM** | `5,770,816 kB` (`5.50 GiB`) | `/proc/meminfo` |
| **Free RAM (kernel unused)** | `120,756 kB` (`117.9 MiB`) | `/proc/meminfo` (`MemFree`) |
| **Available RAM** | `1,835,884 kB` (`1.75 GiB`) | `/proc/meminfo` (`MemAvailable`) |
| **Free RAM (`dumpsys meminfo`)** | `1,942,510K` (`1.85 GiB` = `951M` cached pss + `890M` cached kernel + `101M` free) | `dumpsys meminfo` |
| **Used RAM (`dumpsys meminfo`)** | `5,055,456K` (`4.82 GiB` = `4,191,796K` used pss + `863,660K` kernel) | `dumpsys meminfo` |
| **ZRAM / Swap** | `3,145,724 kB` (`3.00 GiB`) total · **`2,370,148 kB` (`75.3%`) used** · `720,948K` physical RAM backing swap | `/proc/meminfo`, `dumpsys meminfo` |
| **Total `/data` Storage** | `49G` (`51,488,916K` / `49.10 GiB`) | `df -h /data`, `dumpsys diskstats` |
| **Used `/data` Storage** | `46G` (**97% used**) | `df -h /data` |
| **Free `/data` Storage** | `1.8G` (`1,990,604K` / `1.90 GiB`, **3% free**) | `df -h /data`, `dumpsys diskstats` |
| **System Partition Free** | `0K / 704,568K` (`0%` free, read-only) | `dumpsys diskstats` |
| **Disk Write Speed** | `5,715 kB/s` (1 ms latency — degraded at 97% full) | `dumpsys diskstats` |

> **Measurement notes:**
> - `scrcpy 5.1` was active during capture (`app_process` PIDs `27791` = `86.8 MiB` + `27808` = `42.3 MiB` PSS, plus encoder memory inside `media.c2`).
> - `ls /storage/emulated/` returned `Permission denied`, so User `999` (`multiApp`) internal directory sizes are **not available** over non-root ADB.
> - `dumpsys diskstats` reported `Downloads Size: 0` (MediaStore bucket missed `/sdcard/Download`); `du -sh` measured `432M`.
> - Already disabled packages (`-d`): `com.android.nfc`, `com.finshell.fin`, `com.google.android.ims`, `com.google.ar.lens`, `com.heytap.browser`, `com.heytap.market`, `com.heytap.themestore`, `com.realme.securitycheck`.

---

## 2. Storage Breakdown by Category

Used space reference: **`46G` (~`49.4 GB` decimal / `46.0 GiB`)** on `/data`.

### A. System-wide `dumpsys diskstats` (App vs Data vs Cache)
| Category | Size (Bytes) | Size (GiB) | Size (GB dec) | % of 46 GiB Used | Notes |
|---|---:|---:|---:|---:|---|
| **App Data (excl. Cache)** | `22,053,848,700` | `20.54 GiB` | `22.05 GB` | `44.7%` | User data, DBs, `WhatsApp`, `setupwizard` anomaly, `oplus.encryption` |
| **App Binaries (APK/lib/odex)** | `12,361,580,544` | `11.51 GiB` | `12.36 GB` | `25.0%` | All installed user + updated system apps |
| **App Cache** | `6,921,465,856` | `6.45 GiB` | `6.92 GB` | `14.0%` | Included inside `App Data Size` (`28.98 GB`); **0** packages have `cache > data` |
| **Subtotal: App + Data** | `41,336,895,100` | **`38.50 GiB`** | **`41.34 GB`** | **`83.7%`** | Remainder (~7.5 GiB) is system/OS overhead, multiApp, & filesystem metadata |

### B. MediaStore Buckets (`dumpsys diskstats`, overlaps with `App Data`)
| Category | Size (GiB) | Size (GB dec) | % of 46 GiB Used |
|---|---:|---:|---:|
| Photos | `5.99 GiB` | `6.43 GB` | `13.0%` |
| Videos | `0.49 GiB` | `0.53 GB` | `1.1%` |
| Audio | `0.18 GiB` | `0.20 GB` | `0.4%` |
| Downloads (MediaStore) | `0.00 GiB` | `0.00 GB` | `0.0%` (`du -sh` found `432M`) |
| Other | `7.39 GiB` | `7.93 GB` | `16.1%` |

### C. Shared Storage (`/sdcard/*`, measured by `du -sh`)
| Folder | Measured Size | % of 46 GiB Used | Key Contents |
|---|---:|---:|---|
| `/sdcard/Android` | **`7.2G`** | `15.7%` | `media/com.whatsapp` (`5.8G`), `data/com.facebook.appmanager` (`319M`), `data/com.heytap.pictorial` (`308M`), `data/com.coloros.gallery3d` (`256M`), `data/com.heytap.music` (`146M`) |
| `/sdcard/DCIM` | **`5.1G`** | `11.1%` | `Camera` (`5.0G`), `Snapchat` (`40M`), `Restored` (`23M`), `MyAlbums` (`9.0M`), `Screenshots` (`4.8M`) |
| `/sdcard/Pictures` | **`837M`** | `1.8%` | `Screenshots` (`239M`), `.thumbnails` (`213M`), `Instagram` (`119M`), `ChatGPT` (`115M`), `Picsart` (`111M`) |
| `/sdcard/Download` | **`432M`** | `0.9%` | `SendAnywhere` (`203M`), `Quick Share` (`54M`), 4× AI/earth videos (`107M`), PDFs/docs |
| `/sdcard/PLAYit` | **`415M`** | `0.9%` | Hidden/app-managed subfolder (top visible dirs total only `136K`) |
| `/sdcard/Music` | **`169M`** | `0.4%` | `Standard recording 3.mp3` (`101M`), `Standard recording 1.mp3` (`46M`) |
| `/sdcard/Snapseed` | **`149M`** | `0.3%` | Edited high-res JPGs |
| `/sdcard/documents` | **`50M`** | `0.1%` | Misc documents |
| `/sdcard/Movies` | **`39M`** | `0.1%` | Includes `WhatsApp/VID-20260328-WA0009.mp4` (`27M` duplicate) |
| `/sdcard/Snapchat` | **`23M`** | `<0.1%` | Saved snaps |
| Other small folders | `~1.1M` | `<0.1%` | `CsLog_*`, `Fonts`, `TpTestReport`, `HTOS`, etc. |
| **Total `/sdcard/*`** | **`~14.5G`** | **`~31.5%`** | Remaining ~`31.5G` is inside `/data/app`, `/data/data`, `/data/user/999`, & ART/odex |

---

## 3. Top 15 Apps (by App + Data Size)

*Note: `Data` includes `Cache` (verified against `dumpsys diskstats`). Last-used timestamps come from `dumpsys usagestats`.*

| # | Package | Type | App (MiB) | Data (MiB) | Cache (MiB) | Total (MiB) | Last Used |
|---:|---|---|---:|---:|---:|---:|---|
| 1 | `com.whatsapp` | user | 262.2 | **6,331.0** | 187.2 | **6,593.2** | `2026-12-26 12:23:59` |
| 2 | `com.google.android.setupwizard` ⚠️ | sys | 4.1 | **3,677.1** | 0.3 | **3,681.2** | `not available` |
| 3 | `com.supercell.clashofclans` | user | 948.8 | **2,189.5** | **2,181.4** | **3,138.2** | `2026-12-26 12:22:59` |
| 4 | `com.instagram.android` | user | 600.7 | 1,883.9 | **764.4** | **2,484.6** | `2026-12-26 12:38:52` |
| 5 | `com.google.android.apps.docs` | user | 68.8 | **1,535.4** | 3.2 | **1,604.2** | `2026-12-23 00:15:00` |
| 6 | `com.oplus.encryption` 🔒 | sys | 6.7 | **1,443.2** | 30.0 | **1,449.8** | `2026-09-30 14:10:10` |
| 7 | `com.google.android.youtube` | sys | 389.1 | 928.4 | **668.3** | **1,317.5** | `2026-12-25 21:42:29` |
| 8 | `com.android.chrome` | sys | 417.7 | 778.2 | **670.5** | **1,195.9** | `2026-12-26 02:11:37` |
| 9 | `com.google.android.gms` (keep) | sys | 239.4 | 920.0 | 44.9 | **1,159.4** | `2026-12-24 14:38:35` |
| 10 | `com.google.android.googlequicksearchbox` | sys | 491.4 | 400.6 | 150.0 | **892.0** | `2026-12-25 15:45:39` |
| 11 | `com.google.android.apps.messaging` (keep) | sys | 404.1 | 449.7 | 228.8 | **853.8** | `2026-12-24 14:32:44` |
| 12 | `com.google.android.apps.photos` | sys | 286.3 | 565.2 | 163.9 | **851.5** | `2026-12-21 14:09:03` |
| 13 | `com.heytap.pictorial` | sys | 108.4 | 578.0 | 4.8 | **686.4** | `not available` |
| 14 | `com.flipkart.android` | user | 106.2 | 523.8 | 151.4 | **630.0** | `2026-12-24 09:17:22` |
| 15 | `com.google.android.tts` | sys | 147.6 | 405.6 | 1.1 | **553.3** | `2026-12-25 21:08:37` |

> **Notable unused user apps (30+ days since `2026-11-26`):**
> - `com.twitter.android` — `542.6 MiB` total (`268.7` app + `273.9` data, `33.4` cache), last used `2026-11-21`
> - `com.meesho.supply` — `130.4 MiB` total (`69.3` app + `61.1` data, `33.4` cache), last used `2026-09-27`
> - `com.digilocker.android` — `129.4 MiB`, last used `2026-11-19` *(keep if needed for IDs)*
> - `com.google.android.apps.inputmethod.hindi` — `48.1 MiB`, last used `2026-10-13`
> - `com.oplus.melody` — `42.3 MiB`, last used `not available`
> - `com.google.android.play.games` — `38.8 MiB`, last used `2026-11-05`
> - `com.os.docvault` — `36.8 MiB`, last used `2026-11-19`
> - `com.google.android.apps.bard` (Gemini stub) — `11.6 MiB`, last used `2026-11-15`
> - 4× `eu.kanade.tachiyomi.extension.*` — `~1.8 MiB` combined, last used `not available`

---

## 4. Top 20 Largest Files & Folders (Duplicates Marked)

> `find /sdcard` returned empty because `/sdcard` is a symlink; re-ran on `/storage/emulated/0/` (`73` files ≥ 20 MB found; `15` files ≥ 50 MB). Duplicates were **verified with `md5sum`**.

### Largest Folders
| Rank | Path | Size | Notes |
|---:|---|---:|---|
| 1 | `/sdcard/DCIM/Camera` | **`5.0G`** | High-res JPGs (`21–28M` each) & MP4 videos |
| 2 | `/sdcard/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents` | **`3.6G`** | Uncompressed camera JPGs sent as Docs (`13–16M` each) + `1.0G` in `Sent/` |
| 3 | `/sdcard/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images` | **`727M`** | Received/sent WhatsApp photos |
| 4 | `/sdcard/Android/media/com.whatsapp/WhatsApp/Databases` | **`686M`** | 5× daily `msgstore*.db.crypt14` backups (**4 older = ~548M**) |
| 5 | `/sdcard/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video` | **`607M`** | Includes `VID-20260328-WA0009.mp4` (`27M` dup) |
| 6 | `/sdcard/PLAYit` | **`415M`** | App-managed/hidden files |
| 7 | `/sdcard/Android/data/com.facebook.appmanager` | **`319M`** | Includes **`264M` stale Aug 2026 Instagram APKs** |
| 8 | `/sdcard/Android/data/com.heytap.pictorial` | **`308M`** | Lock Screen Magazine wallpapers |
| 9 | `/sdcard/Android/data/com.coloros.gallery3d` | **`256M`** | Gallery thumbnail caches (`226M` in top 3 files) |
| 10 | `/sdcard/Pictures/Screenshots` | **`239M`** | Screenshots |

### Top 20 Largest Individual Files
| # | Size | Modified | Path | Status / Duplicate Check |
|---:|---:|---|---|---|
| 1 | `140M` | `2026-08-31 09:23` | `.../Android/data/com.facebook.appmanager/files/Download/fileDownloader/2450-3946-com.instagram.android-385010850-heliumiab-0.apk` | **Stale installer junk** |
| 2 | `140M` | `2026-06-12 22:01` | `.../WhatsApp/Media/WhatsApp Documents/Sent/DOC-20260612-WA0002.` | **DUPLICATE #1** (`md5: 39f92a96...`) |
| 3 | `140M` | `2026-06-12 22:00` | `.../Android/data/com.heytap.music/files/templocal6d334edb...` | **DUPLICATE #1** (`md5: 39f92a96...`) — temp copy |
| 4 | `138M` | `2026-12-26 02:02` | `.../WhatsApp/Databases/msgstore.db.crypt14` | Latest DB backup (keep) |
| 5 | `137M` | `2026-12-25 02:13` | `.../WhatsApp/Databases/msgstore-2026-12-26.1.db.crypt14` | Older daily DB backup |
| 6 | `137M` | `2026-12-24 04:15` | `.../WhatsApp/Databases/msgstore-2026-12-25.1.db.crypt14` | Older daily DB backup |
| 7 | `137M` | `2026-12-23 06:56` | `.../WhatsApp/Databases/msgstore-2026-12-24.1.db.crypt14` | Older daily DB backup |
| 8 | `137M` | `2026-12-21 02:03` | `.../WhatsApp/Databases/msgstore-2026-12-23.1.db.crypt14` | Older daily DB backup |
| 9 | `124M` | `2026-08-31 09:23` | `.../Android/data/com.facebook.appmanager/files/Download/fileDownloader/2450-com.instagram.android-385010850.apksuperapk_v3_1` | **Stale installer junk** |
| 10 | `101M` | `2026-03-11 12:31` | `/storage/emulated/0/Music/Recordings/Standard Recordings/Standard recording 3.mp3` | Voice recording |
| 11 | `87M` | `2026-12-26 12:44` | `.../Android/data/com.coloros.gallery3d/cache/screennailcache.0` | Cache (auto-regenerated) |
| 12 | `77M` | `2026-12-26 12:44` | `.../Android/data/com.coloros.gallery3d/cache/imgcache.0` | Cache (auto-regenerated) |
| 13 | `63M` | `2025-03-08 19:38` | `/storage/emulated/0/DCIM/Camera/VID20250308193701.mp4` | Camera video |
| 14 | `62M` | `2026-12-09 12:04` | `.../Android/data/com.coloros.gallery3d/cache/tilecache.0` | Cache (auto-regenerated) |
| 15 | `55M` | `2025-05-17 18:21` | `/storage/emulated/0/DCIM/Camera/VID20250517182012.mp4` | Camera video |
| 16 | `47M` | `2025-11-12 20:35` | `/storage/emulated/0/DCIM/Camera/VID20251112203437.mp4` | Camera video |
| 17 | `46M` | `2026-02-04 22:00` | `/storage/emulated/0/Music/Recordings/Standard Recordings/Standard recording 1.mp3` | Voice recording |
| 18 | `44M` | `2026-03-26 20:18` | `.../WhatsApp/Media/WhatsApp Video/VID-20260326-WA0004.mp4` | WhatsApp video |
| 19 | `42M` | `2026-12-24 14:38` | `.../Android/data/com.google.android.apps.maps/cache/diskcache/map_cache.db` | Cache (auto-regenerated) |
| 20 | `36M` | `2024-06-06 23:55` | `.../WhatsApp/Media/WhatsApp Video/Sent/VID-20240606-WA0013.mp4` | Sent WhatsApp video |

> **Additional confirmed duplicate:**
> - **DUPLICATE #2 (`27M`, `md5: 198e2fdf...`):** `/storage/emulated/0/Movies/WhatsApp/VID-20260328-WA0009.mp4` == `/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/VID-20260328-WA0009.mp4`.
> - **Checked & NOT duplicates:** The 7× `22–23M` files `DOC-20260102-WA0009.` through `WA0015.` all have **distinct** MD5 hashes.

---

## 5. Top 10 RAM Users & Background Restarters

### Top 10 Processes by PSS (`dumpsys meminfo`)
| # | Process | PSS (KiB) | PSS (MiB) | OOM Bucket | Keep? |
|---:|---|---:|---:|---|---|
| 1 | `system` (`system_server`, pid 1921) | `413,715K` | `404.0 MiB` | System | Keep |
| 2 | `com.truecaller` (pid 27307) | `388,689K` | `379.6 MiB` | Cached | Optional |
| 3 | `com.instagram.android` (pid 19961) | `284,881K` | `278.2 MiB` | **B Services** | Optional |
| 4 | `com.android.systemui` (pid 2431) | `282,783K` | `276.2 MiB` | Persistent | Keep |
| 5 | `com.google.android.googlequicksearchbox:googleapp` (pid 3831) | `279,012K` | `272.5 MiB` | Visible / FG | Careful |
| 6 | `surfaceflinger` (pid 1088) | `242,074K` | `236.4 MiB` | Native | Keep |
| 7 | `android.hardware.media.c2@1.2-mediatek` (pid 984) | `217,312K` | `212.2 MiB` | Native | Keep *(inflated by scrcpy)* |
| 8 | `com.android.launcher` (pid 24471) | `182,072K` | `177.8 MiB` | Foreground | Keep |
| 9 | `com.google.android.apps.messaging` (pid 28084) | `170,534K` | `166.5 MiB` | Cached | Keep |
| 10 | `com.google.android.inputmethod.latin` (pid 4287) | `145,923K` | `142.5 MiB` | Perceptible | Keep |

### Persistent / Background / Auto-Restarting Bloat (from `OOM adjustment`)
- **Visible / Always-on non-essential:**
  - `com.heytap.mcs` family (**4 processes**: main `45.3M`, `:ovads` `29.8M`, `:cloudctrl` `24.8M`, `:msp_core` `21.4M`) = **`121.3 MiB` PSS**
  - `com.glance.internet` (Lock Screen Glance) = **`70.1 MiB` PSS** (+ WebView sandbox)
  - `com.coloros.smartsidebar:edgepanel` = **`43.8 MiB` PSS**
  - `com.oplus.cosa` + `com.oplus.deepthinker` = **`55.6 MiB` PSS**
  - `com.heytap.accessory` = **`14.9 MiB` PSS**
- **A Services / B Services (restart automatically):**
  - `com.instagram.android` (`278.2 MiB` in B Services)
  - `com.heytap.cloud` (`26.1 MiB` in A Services)
  - `com.facebook.services` (`14.4 MiB` in B Services) + `com.facebook.appmanager` (2 procs = `33.4 MiB`) + `com.facebook.system` (2 procs = `12.8 MiB`) = **`60.6 MiB` total Meta bloat**
  - `com.heytap.usercenter` (`31.4 MiB`), `com.oplus.statistics.rom` (`18.6 MiB`), `com.oplus.romupdate` (`8.0 MiB`)
- **Multi-App clone overhead:** `u999_a157` (`com.google.process.gservices`) and duplicate `com.facebook.*` PIDs confirm User `999` (`multiApp`) runs duplicate background processes!

---

## 6. Five Biggest Causes of Low Storage & Low RAM

1. **Huge App Caches (`6.45 GiB` / `6.92 GB`):** Clash of Clans alone holds **`2.13 GiB`** of cache, plus Instagram (`764 MiB`), Chrome (`671 MiB`), YouTube (`668 MiB`), Gallery (`267 MiB`), and Messages (`229 MiB`).
2. **Unusual `com.google.android.setupwizard` Data (`3.59 GiB`):** A 4.1 MB system app consuming **3.68 GB** of data (exact contents **not available** without root; likely leftover OTA/migration cache). We do **not** run `pm clear` per your rules — inspect in Settings → Apps manually if desired.
3. **WhatsApp Documents & Media (`6.18 GiB` total):** `3.6 GB` of full-res camera photos sent as uncompressed Documents + `727 MB` Images + `607 MB` Videos + `686 MB` of 5 daily DB backups (`~548 MB` older than today).
4. **DCIM Camera (`5.0G`) + Leftover Junk (`~644M+`):** Heavy 21–28 MB photos and videos in `/sdcard/DCIM/Camera`, plus `264M` of stale August 2026 Instagram APKs in `com.facebook.appmanager`, `213M` in `Pictures/.thumbnails`, and `167M` of verified duplicate files (`140M` + `27M`).
5. **Memory Pressure & Heavy Background Daemons (`75%` ZRAM full):** `com.truecaller` (`380 MiB`), `com.instagram.android` (`278 MiB`), `com.heytap.mcs` ads/telemetry (`121 MiB`), `com.glance.internet` (`70 MiB`), Meta background installers (`61 MiB`), and User `999 (multiApp)` push ZRAM swap to `2.37 GB / 3.00 GB` (`75.3%`). *(Also note: at `97%` storage full, eMMC/UFS write speed dropped to `5.7 MB/s`, which slows swap and app launches.)*

---

## 7. Three Cleanup Plans (Nothing Has Been Executed)

> **Hard rules respected in all plans:**
> - Keep: **Jarvis**, launcher (`com.android.launcher`), keyboard (`com.google.android.inputmethod.latin`), dialer (`com.google.android.dialer`), messages (`com.google.android.apps.messaging`), Settings, System UI, Google Play services.
> - **No** factory reset, **no** reboot, **no** `pm clear`.
> - All user media/docs moved to **`D:\PhoneBackup`** and verified (file count + total bytes) **before** deleting from phone.
> - **Protected — do NOT touch:** `com.oplus.encryption` (`1.41 GiB` Realme Private Safe vault).

---

### Plan 1: Light (Caches & Verified Junk Only)
- **Estimated Storage Gained:** **`~4.5 – 6.2 GiB`** (total free becomes **`~6.3 – 8.0 GiB`** — meets the 5 GB goal!)
- **Estimated RAM Gained:** **`~0 – 150 MiB`** (cache trimming does not stop background services)
- **What You Lose:** App thumbnails/cached images/video previews temporarily re-download; **Clash of Clans will re-download ~1–2 GB of assets on next launch**. No personal files, logins, or chats lost.
- **Undoable?**
  - Cache trim: **Cannot undo** the purge itself, but apps automatically regenerate needed caches.
  - Deleting stale APKs / temp duplicate / `.thumbnails`: **Cannot undo** (junk only).
- **Exact Commands:**
  ```powershell
  $adb = 'D:\Android\Sdk\platform-tools\adb.exe'
  $s = '192.168.14.5:45097'

  # 1. Trim Android app caches safely (targets 15G free space)
  & $adb -s $s shell "pm trim-caches 15G"

  # 2. Remove stale Aug 2026 Instagram APKs (264M)
  & $adb -s $s shell "rm -rf '/storage/emulated/0/Android/data/com.facebook.appmanager/files/Download/fileDownloader/'"

  # 3. Remove verified 140M HeyTap Music temp duplicate (keeps WhatsApp copy)
  & $adb -s $s shell "rm -f '/storage/emulated/0/Android/data/com.heytap.music/files/templocal6d334edb6b4b77fe4b1f7cc029de8053_content.mediaitem03438e6a-c250-4d65-8784-0c6372119430'"

  # 4. Remove verified 27M duplicate video in Movies/WhatsApp (keeps WhatsApp Video copy)
  & $adb -s $s shell "rm -f '/storage/emulated/0/Movies/WhatsApp/VID-20260328-WA0009.mp4'"

  # 5. Clear regenerated thumbnail cache (213M)
  & $adb -s $s shell "rm -rf '/storage/emulated/0/Pictures/.thumbnails'"
  ```
  *(Note: On some ColorOS 12 builds, `pm trim-caches` may not clear all `2.1 GiB` of Clash of Clans cache without tapping "Clear cache" inside Settings → Apps → Clash of Clans → Storage. Will verify exact `df -h /data` after running.)*

---

### Plan 2: Medium (**Recommended**) — Light + Move Large Media to PC + Uninstall Unused 30d+ Apps
- **Estimated Storage Gained:** **`~11.5 – 14.5 GiB`** (total free becomes **`~13.3 – 16.3 GiB`** — plenty of room for the 2.6 GB model + KV cache/updates + restored write speed!)
- **Estimated RAM Gained:** **`~200 – 450 MiB`** (uninstalling unused apps + stopping background sync; higher if you also force-stop Instagram/Truecaller before running the AI model)
- **Actions (beyond Light):**
  1. **Backup to `D:\PhoneBackup` → verify count & bytes → delete from phone:**
     - `/storage/emulated/0/DCIM/Camera` (`5.0G`) — photos & videos
     - `/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents` (`3.6G`) — mostly uncompressed camera JPGs + docs
     - `/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Databases/msgstore-2026-12-*.db.crypt14` (`~548M` — 4 older daily backups; **keeps today's `msgstore.db.crypt14`**)
     - `/storage/emulated/0/Music/Recordings` (`~147M` — 2 large MP3 recordings)
     - `/storage/emulated/0/Download/SendAnywhere` (`203M`) + `Quick Share` (`54M`)
  2. **Uninstall clearly unused 30+ day apps** (user-confirmed subset):
     - `com.twitter.android` (`542.6 MiB`, last used `2026-11-21`)
     - `com.meesho.supply` (`130.4 MiB`, last used `2026-09-27`)
     - `com.google.android.apps.inputmethod.hindi` (`48.1 MiB`, last used `2026-10-13`)
     - `com.google.android.play.games` (`38.8 MiB`, last used `2026-11-05`)
     - `com.os.docvault` (`36.8 MiB`, last used `2026-11-19`)
- **What You Lose:** Moved photos/docs/videos are on PC (`D:\PhoneBackup`) instead of phone gallery until copied back; uninstalled apps need Play Store reinstall + sign-in.
- **Undoable?**
  - Moved media: **Fully undoable** via `adb push` back from `D:\PhoneBackup`.
  - Uninstalled apps: **Reinstallable** from Play Store (local unsynced app state **cannot be undone**).
  - Caches/junk: **Cannot undo** (regenerates automatically).
- **Exact Commands (run only after you approve):**
  ```powershell
  $adb = 'D:\Android\Sdk\platform-tools\adb.exe'
  $s = '192.168.14.5:45097'

  # 1. Run all Plan 1 commands first

  # 2. Backup media & older DB backups to D:\PhoneBackup
  New-Item -ItemType Directory -Force 'D:\PhoneBackup\Camera','D:\PhoneBackup\WhatsApp_Docs','D:\PhoneBackup\WhatsApp_OldDB','D:\PhoneBackup\Recordings','D:\PhoneBackup\Downloads_Share' | Out-Null
  & $adb -s $s pull '/storage/emulated/0/DCIM/Camera/.' 'D:\PhoneBackup\Camera\'
  & $adb -s $s pull '/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/.' 'D:\PhoneBackup\WhatsApp_Docs\'
  & $adb -s $s pull '/storage/emulated/0/Music/Recordings/.' 'D:\PhoneBackup\Recordings\'
  & $adb -s $s pull '/storage/emulated/0/Download/SendAnywhere/.' 'D:\PhoneBackup\Downloads_Share\SendAnywhere\'
  & $adb -s $s pull '/storage/emulated/0/Download/Quick Share/.' 'D:\PhoneBackup\Downloads_Share\QuickShare\'
  # (Older msgstore-2026-12-*.db.crypt14 pulled individually)

  # 3. Verify file count & total bytes match on PC vs phone BEFORE deleting anything!

  # 4. Uninstall approved unused 30d+ apps
  & $adb -s $s uninstall com.twitter.android
  & $adb -s $s uninstall com.meesho.supply
  & $adb -s $s uninstall com.google.android.apps.inputmethod.hindi
  & $adb -s $s uninstall com.google.android.play.games
  & $adb -s $s uninstall com.os.docvault
  ```

---

### Plan 3: Deep — Medium + Disable Preinstalled Bloatware (for Maximum RAM)
- **Important Note:** **Disabling a preinstalled app (`pm disable-user --user 0`) frees RAM and stops background wakeups, NOT storage** (APKs remain on the read-only `/system` / `/product` partition; only future updates stop).
- **Estimated Storage Gained:** Same as Medium (**`~11.5 – 14.5 GiB`**) + prevents `com.heytap.pictorial` (`308M`) from re-downloading lock-screen wallpapers.
- **Estimated RAM Gained:** **`~250 – 350 MiB` extra persistent/visible RAM** on top of Medium (total **`~450 – 800 MiB`** more free RAM!), especially helpful for a **2.6 GB model** running alongside Android + Jarvis!
- **Candidates to disable** (none are on your keep list):
  - `com.glance.internet` (`70.1 MiB` PSS — Lock Screen Glance ads)
  - `com.heytap.pictorial` (`578 MiB` data — Lock Screen Magazine)
  - `com.heytap.mcs` (`121.3 MiB` PSS across 4 procs — Realme ads/push/cloudctrl)
  - `com.facebook.appmanager` (`33.4 MiB` PSS + `264M` junk APKs)
  - `com.facebook.services` (`14.4 MiB` PSS)
  - `com.facebook.system` (`12.8 MiB` PSS)
  - `com.heytap.cloud` (`26.1 MiB` PSS)
  - `com.heytap.usercenter` (`31.4 MiB` PSS)
  - `com.oplus.statistics.rom` (`18.6 MiB` PSS)
- **What You Lose:** Lock-screen Glance/Magazine wallpapers, HeyTap Cloud sync, Realme account popups, automatic Facebook/Instagram background updates (Play Store still updates Instagram normally).
- **Undoable?** **Fully undoable** for every disabled package with `pm enable <pkg>`.
- **Exact Commands (beyond Medium):**
  ```powershell
  $adb = 'D:\Android\Sdk\platform-tools\adb.exe'
  $s = '192.168.14.5:45097'

  $bloat = @(
    'com.glance.internet',
    'com.heytap.pictorial',
    'com.heytap.mcs',
    'com.facebook.appmanager',
    'com.facebook.services',
    'com.facebook.system',
    'com.heytap.cloud',
    'com.heytap.usercenter',
    'com.oplus.statistics.rom'
  )
  foreach ($p in $bloat) { & $adb -s $s shell "pm disable-user --user 0 $p" }

  # Undo any package:
  # & $adb -s $s shell "pm enable <package_name>"
  ```

---

## Recommendation: **Plan 2 (Medium)** *(optionally add Deep's RAM disables before running the 2.6 GB model)*

**Why:**
- Plan 1 alone (`~4.5–6.2 GiB`) barely clears the `5 GB` minimum, and **Clash of Clans + Instagram + Chrome** will immediately rebuild ~2–3 GB of cache within days, dropping you back below 5 GB.
- **Plan 2 (Medium)** brings free storage to **`~13.3 – 16.3 GiB`** with zero risk to Jarvis or personal data (everything moved to `D:\PhoneBackup` and verified first), **restores healthy flash write speed** (currently throttled to `5.7 MB/s` at 97% full), and keeps your daily apps intact.
- If you want **maximum RAM headroom** for loading a 2.6 GB local LLM (on a 5.5 GiB phone where `1.75 GiB` is currently available), add the safe **`pm disable-user`** list from **Plan 3** — it's 100% reversible and immediately reclaims **~250–350 MiB** of always-on background bloat (`heytap.mcs`, `glance.internet`, `facebook.*`).
- Separately, consider **manually checking** `Settings → Apps → App Management → Show System → Android Setup (com.google.android.setupwizard) → Storage` to see why it holds **`3.59 GiB`** of data.

---

*Awaiting your choice (`Light`, `Medium`, `Deep`, or custom subset). No changes have been made to the phone.*

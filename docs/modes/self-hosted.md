# Self-hosted mode

Prefer to run everything yourself? Your server then converts the songs and hosts the pack itself. Players still don't need the mod.

```yaml
mode: self-hosted
```

- ✅ **YouTube, SoundCloud** and every site supported by yt-dlp
- ✅ **No limits** (except Minecraft's own 250 MB limit for the pack, and 512 discs)
- ✅ FFmpeg, yt-dlp and Deno are downloaded and kept up to date for you (Windows and Linux)
- ✅ Java and [Bedrock](/guide/bedrock) players

::: danger Not for most rented Minecraft hosts
Self-hosted mode **does not work on most ready-made Minecraft hosting** (the servers you rent from a panel, like Shockbyte, Apex, BisectHosting…). It needs things these hosts usually don't allow:

1. **An extra open port.** Players download the disc pack from your server, on port `8085` by default. Most hosts only open the Minecraft port, so players can't get the pack. Some sell extra ports as an option.
2. **Running programs.** The conversion uses FFmpeg and yt-dlp, which URLCustomDiscs downloads and runs. Many hosts block running programs from the server folder.
3. **YouTube access.** YouTube often blocks the addresses of hosting companies ("Sign in to confirm you're not a bot"), so YouTube links may fail even when everything else works.

Self-hosted mode is made for a **VPS, a dedicated server or a computer at home**, where you control the ports and the programs. On a regular Minecraft host, keep the default [API mode](/modes/api), or use [client mode](/modes/client) if all your players have the mod.
:::

## How players get the pack

Set `resource-pack.hosting` in `config.yml` (restart needed):

| Value | How players get the pack |
|---|---|
| `http-server` (default) | Served by the server itself on port 8085: open that port, or set `public-url` behind a proxy |
| `php-upload` | Uploaded to your website with [`extras/upload.php`](https://github.com/TheoDgb/URLCustomDiscs/blob/main/extras/upload.php) |
| `copy` | Copied to a folder served by your web server (`path` + `public-url`) |
| `none` | Not sent: merge it into your own pack (`export-path` copies it where you want) |

:::tabs
== http-server

```yaml
resource-pack:
  hosting: http-server
  http-server:
    port: 8085
    # Empty: the address each player used to join, with the port above.
    public-url: ""
```

Open port `8085` (TCP) on your firewall or router. Behind a reverse proxy or another domain, set `public-url`, for example `"http://play.example.com:8085"`.

== php-upload

```yaml
resource-pack:
  hosting: php-upload
  php-upload:
    url: "https://example.com/urlcustomdiscs/upload.php"
    token: "change-me"
    public-url: "https://example.com/urlcustomdiscs/URLCustomDiscs.zip"
```

Put [`upload.php`](https://github.com/TheoDgb/URLCustomDiscs/blob/main/extras/upload.php) on your website, and set the same secret token in both files.

== copy

```yaml
resource-pack:
  hosting: copy
  copy:
    path: "/var/www/html/URLCustomDiscs.zip"
    public-url: "https://example.com/URLCustomDiscs.zip"
```

For a web server on the same machine: the pack is copied to `path`, and players download it from `public-url`.

== none

```yaml
resource-pack:
  hosting: none
  export-path: "packs/URLCustomDiscs.zip"
```

The pack is not sent to players: you merge it into your own server pack. `export-path` copies each new pack where you want it.
:::

## The tools

URLCustomDiscs installs FFmpeg, yt-dlp and Deno in its `bin/` folder and keeps them up to date (on Windows and Linux).

- `/customdisc tools check` shows each tool's version and whether an update is available.
- `/customdisc tools update` updates them now.
- On **macOS**, install FFmpeg yourself (`brew install ffmpeg`).
- Any tool can be set to a command or a full path instead of `auto`, to use your own installation:

```yaml
tools:
  ffmpeg: /usr/bin/ffmpeg
  ffprobe: /usr/bin/ffprobe
  yt-dlp: auto
  deno: auto
  auto-update: true
```

## Privacy

In self-hosted mode, nothing is sent to the URLCustomDiscs API: your server downloads the songs and hosts the pack itself.

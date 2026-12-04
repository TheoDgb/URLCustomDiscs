<h1 align="center">
  <img src="docs/media/urlcustomdiscs-banner-1200x400.png" alt="URLCustomDiscs" width="100%">
  URL Custom Discs
</h1>

<p align="center">
  <a href="https://modrinth.com/plugin/url-custom-discs"><img src="https://img.shields.io/modrinth/dt/9dkRl54Z?style=for-the-badge&logo=modrinth&color=%2300AF5C" alt="Modrinth downloads"></a>
  <a href="https://github.com/TheoDgb/URLCustomDiscs/releases"><img src="https://img.shields.io/github/downloads/TheoDgb/URLCustomDiscs/total?label=Downloads&style=for-the-badge&logo=github&color=blue" alt="GitHub downloads"></a>
  <a href="https://discord.com/invite/tdWztKWzcm"><img src="https://img.shields.io/badge/Discord-Join-5865F2?style=for-the-badge&logo=discord&logoColor=white" alt="Discord"></a>
</p>

<p align="center"><b>Your own music discs, in game, from a simple link.</b><br>
Paper 26.1+ · Fabric & NeoForge 26.1.2 to 26.3 · Java and Bedrock players · Nothing to host</p>

---

## About

URLCustomDiscs lets you turn **any song into a real Minecraft music disc** with one command.
Paste a link to an audio file, give the disc a name, and a few seconds later it is in your inventory.

Every player online receives the new disc right away: **no resource pack to edit, no restart, no file to
upload**. Everything happens in game.

Your custom discs behave exactly like vanilla ones: they play in jukeboxes, go through hoppers, power comparators,
and can be stored in chests or given to friends.

## How it works

<table>
  <tr>
    <td width="50%"><b>1.</b> Type <code>/customdisc create</code> with an audio type, a name and a link</td>
    <td width="50%"><b>3.</b> Every player online gets the updated disc pack</td>
  </tr>
  <tr>
    <td width="50%"><b>2.</b> The song is downloaded, converted and added to the pack</td>
    <td width="50%"><b>4.</b> The disc is in your inventory: put it in a jukebox!</td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/media/create-from-link.gif" alt="Creating a disc" width="100%"></td>
    <td width="50%"><img src="docs/media/jukebox-now-playing.gif" alt="A custom disc playing" width="100%"></td>
  </tr>
</table>

## Get started in 1 minute

1. Download `URLCustomDiscs.jar` from [Modrinth](https://modrinth.com/plugin/url-custom-discs) or the
   [Releases](https://github.com/TheoDgb/URLCustomDiscs/releases) page.
2. Put it in your server's `plugins` folder and start the server. (Modded server? See Mod.)
3. In game, create your first disc:

   ```
   /customdisc create mono "My song" https://example.com/song.mp3
   ```

That's it! There is nothing to configure: the free **URLCustomDiscs API** converts your songs and hosts the
disc pack for you. When players join, Minecraft asks them to download the pack; they just click **Yes**.

> [!NOTE]
> You need **Paper 26.1 or newer** with **Java 25**. For Minecraft 1.21 to 1.21.11, use
> [URLCustomDiscs v2](https://github.com/TheoDgb/URLCustomDiscs/tree/legacy-spigot), in **self-hosted mode only**:
> the v2 API has been shut down.

## Creating discs

```
/customdisc create <mono|stereo> "<disc name>" <link>
```

**mono or stereo?**
- `mono`: the sound comes from the jukebox and fades as you walk away, like vanilla discs.
- `stereo`: keeps the original stereo sound, heard the same everywhere around the jukebox.

**Which links work?** A link to the audio file itself (`.mp3`, `.ogg`, `.wav`…):
- ✅ a file sent on Discord (right-click it, *Copy Link*)
- ✅ a Google Drive or Dropbox share link
- ✅ any direct link to an audio file
- ❌ YouTube, SoundCloud, Spotify and other music pages (see [Self-hosted mode](#self-hosted))

**Disc names** can be anything, with spaces (between quotes), accents, Japanese or emoji 🎶.
Creating a disc with a name that already exists replaces it, and the copies players already have play the new
song.

**Have the file on your computer?** Put it in `plugins/URLCustomDiscs/import/` and use its file name instead of
a link (admins only):

```
/customdisc create mono "Boss music" boss.mp3
```

## Play songs without a jukebox

The songs also work with the vanilla `/playsound` and `/stopsound` commands, for command blocks, maps,
events… Each disc has a sound named `urlcustomdiscs:slot_<number>`; `/customdisc info "<name>"` shows its
slot number.

```
/playsound urlcustomdiscs:slot_3 record @a ~ ~ ~ 1 1
/stopsound @a record urlcustomdiscs:slot_3
```

A disc keeps its slot when you replace its song. After a disc is deleted, its slot can go to a new disc.

## Commands

| Command | What it does |
|---|---|
| `/customdisc help` | Shows the commands you can use |
| `/customdisc create <mono\|stereo> "<name>" <link or file>` | Creates a disc |
| `/customdisc list` | Lists every disc: click one to get it |
| `/customdisc give "<name>" [player]` | Gives a disc |
| `/customdisc info ["<name>"]` | Shows details of the disc you hold, or of a named one |
| `/customdisc rename "<name>" <new name>` | Renames a disc |
| `/customdisc delete "<name>"` | Deletes a disc |
| `/customdisc premium` | Your limits and Premium status |
| `/customdisc reload` | Reloads the config and messages |

By default, **every player** can create discs from links and use `list` and `info`. Everything else is for
**operators**. Want to change that? See [Permissions](#permissions).

<img src="docs/media/list-command.png" alt="The list command">

## Bedrock players

Got **Geyser**? Bedrock players get their own pack automatically and hear the same discs.
When a new disc is added, they are offered a quick reconnection to load it.

<img src="docs/media/bedrock-reload-form.png" alt="The Bedrock reconnect form" width="350px">

<details>
<summary>Geyser on a proxy (Velocity, BungeeCord) or standalone</summary>

In `config.yml`, set `bedrock.enabled: on` and `bedrock.export-path` to a folder. Each time the discs change,
the plugin copies two files there:
- the Bedrock pack (`.mcpack`): put it in the `packs` folder of that Geyser, then restart Geyser;
- the item mapping (`.json`): put it once in the `custom_mappings` folder of that Geyser.

</details>

Known limit: on Bedrock, the same disc playing in two jukeboxes at once is only heard from the last one.

<a id="mod"></a>
## Mod (Fabric / NeoForge)

URLCustomDiscs also exists as a **mod**, for modded servers and singleplayer. Same commands, same discs, same
API: everything on this page applies, with the files in `config/urlcustomdiscs/` instead of
`plugins/URLCustomDiscs/`.

1. Download the file for your loader **and** your Minecraft version from
   [Modrinth](https://modrinth.com/plugin/url-custom-discs) (Fabric also needs
   [Fabric API](https://modrinth.com/mod/fabric-api)).
2. Put it in the server's `mods` folder and start the server.

In the default **API mode**, players do **not** need the mod: vanilla Java players (and Bedrock players with Geyser) get the disc pack as with the plugin. The mod adds a third mode, only for modded servers:

### Client mode

Set `mode: client` in `config.yml`. There is no resource pack at all: **every player installs the mod** too, and the server sends them the audio files directly, which their game plays as it is.

- ✅ **No pack, no API, nothing to host**: works on any host, with no extra port
- ✅ **No conversion**: `.ogg`, `.mp3`, `.wav` and `.flac` files, kept as they are
- ✅ **Singleplayer**: the mod always uses client mode in a singleplayer world (and LAN)
- ✅ The same links as the API (Discord, Google Drive, Dropbox, any link to an audio file) and `import/` files
- ❌ No YouTube, SoundCloud or other streaming sites (they need [self-hosted mode](#self-hosted))
- ❌ Players without the mod (and Bedrock players) are disconnected with a message saying to install it (`client.require-mod: false` lets them play, without hearing the discs)

Players download each new disc once, in the background (1 MB/s by default), and keep it in `.minecraft/urlcustomdiscs-cache/`. Files are limited to 100 MB (`client.max-file-size-mb`). MP3 files must be 32 kHz or more (lower is rare: low-quality files, often voice recordings), and OGG files must be Vorbis (not Opus).

<details>
<summary>Which mode for a modded server?</summary>

| | API (default) | Self-hosted | Client |
|---|---|---|---|
| Players need the mod | No | No | **Yes** |
| Works on any host | ✅ | ❌ (port, programs) | ✅ |
| YouTube, SoundCloud… | ❌ | ✅ | ❌ |
| Limits | Free / Premium | None | File size only |
| Bedrock players (Geyser) | ✅ | ✅ | ❌ |

</details>

<details>
<summary>Permissions with LuckPerms (mod)</summary>

The mod uses the same permission nodes as the plugin (see [Permissions](#permissions)), through the loader's permission API: LuckPerms and other permission mods work out of the box. Without one, the defaults apply (everyone / operators). There is no `urlcustomdiscs.admin` node in the mod: give `urlcustomdiscs.*` instead.

</details>

<details>
<summary>Good to know (mod)</summary>

- `messages.yml` supports colors, decorations, click and hover actions, but not gradients (`<gradient>`,
  `<rainbow>`): they are shown as written.
- There is no `/customdisc version` command: the version is in the file name and in your mods list.

</details>

## Free and Premium

The URLCustomDiscs API is **free**. I host it myself, so it has a few limits to stay fast and affordable for
everyone. Need more? **Premium** raises them for your server and helps keep the project alive.

| | Free | Premium |
|---|---|---|
| Discs | 10 | 50 |
| Song length | 5 min | 10 min |
| Audio file | 12 MB | 25 MB |
| Pack size | 80 MB | 200 MB |
| Waiting line | Normal | Priority |

**How to get it:**
1. Join the **Premium** membership on [Ko-fi](https://ko-fi.com/mcallium).
2. On your server, type `/customdisc premium link your@email.com` with the e-mail of your Ko-fi account.
3. Done! `/customdisc premium` now shows *Premium until…* and renews by itself.

<details>
<summary>What if I stop, or move to another server?</summary>

- **If you stop:** your discs stay. You can still play, rename and delete them, but not add more than the free
  limit.
- **New server:** type `/customdisc premium` on the new server to see its code, then
  `/customdisc premium move <code>` on the old one.
- One membership covers **one server**. Premium does not allow commercial use (see [License](#license)).

</details>

<a id="self-hosted"></a>
## Self-hosted mode (advanced)

Prefer to run everything yourself? Set `mode: self-hosted` in `config.yml` and restart. Your server then
converts the songs and hosts the pack itself:

- ✅ **YouTube, SoundCloud** and every site supported by yt-dlp
- ✅ **No limits** (except Minecraft's own 250 MB limit for the pack)
- ✅ FFmpeg, yt-dlp and Deno are downloaded and kept up to date for you (Windows and Linux)

> [!WARNING]
> **Self-hosted mode does not work on most ready-made Minecraft hosting** (the servers you rent from a panel,
> like Shockbyte, Apex, BisectHosting…). It needs things these hosts usually don't allow:
>
> 1. **An extra open port.** Players download the disc pack from your server, on port `8085` by default.
>    Most hosts only open the Minecraft port, so players can't get the pack. Some sell extra ports as an
>    option.
> 2. **Running programs.** The conversion uses FFmpeg and yt-dlp, which the plugin downloads and runs. Many
>    hosts block running programs from the server folder.
> 3. **YouTube access.** YouTube often blocks the addresses of hosting companies ("Sign in to confirm you're
>    not a bot"), so YouTube links may fail even when everything else works.
>
> Self-hosted mode is made for a **VPS, a dedicated server or a computer at home**, where you control the
> ports and the programs. On a regular Minecraft host, keep the default **API mode**: it needs none of this.

<details>
<summary>How players get the pack in self-hosted mode</summary>

Set `resource-pack.hosting` in `config.yml`:

| Value | How players get the pack |
|---|---|
| `http-server` (default) | The plugin serves it on port 8085: open that port, or set `public-url` behind a proxy |
| `php-upload` | Uploaded to your website with `extras/upload.php` |
| `copy` | Copied to a folder served by your web server (`path` + `public-url`) |
| `none` | Not sent: merge it into your own pack (`export-path` copies it where you want) |

On macOS, install FFmpeg yourself (`brew install ffmpeg`). Any tool can also be set to a command or a full path
instead of `auto`. `/customdisc tools check` and `/customdisc tools update` show and update the tools.

</details>

## Configuration

Everything is in `plugins/URLCustomDiscs/config.yml`, with comments explaining each option. Most servers never
need to touch it. The ones people change most:

| Option | Default | What it does |
|---|---|---|
| `mode` | `api` | `api` or `self-hosted` (restart needed) |
| `creation.give-to-creator` | `true` | Give the new disc to the player who created it |
| `resource-pack.required` | `false` | Kick Java players who refuse the pack (Bedrock: Geyser decides) |
| `ownership.enabled` | `false` | Players can only replace, rename or delete their own discs |
| `bedrock.enabled` | `auto` | `auto`, `on` or `off` |

All messages can be changed in `messages.yml`. When you update the plugin, your changes are kept.

<a id="permissions"></a>
<details>
<summary>Permissions</summary>

| Permission | Allows | Default |
|---|---|---|
| `urlcustomdiscs.use` | `help` and `version` | everyone |
| `urlcustomdiscs.create.url` | Creating discs from links | everyone |
| `urlcustomdiscs.list` | `list` | everyone |
| `urlcustomdiscs.info` | `info` | everyone |
| `urlcustomdiscs.create.file` | Creating discs from files in `import/` | op |
| `urlcustomdiscs.give` | `give` | op |
| `urlcustomdiscs.rename` | `rename` | op |
| `urlcustomdiscs.delete` | `delete`, and replacing a disc with `create` | op |
| `urlcustomdiscs.overwrite.others` | With `ownership`, changing other players' discs | op |
| `urlcustomdiscs.premium` | `premium` | op |
| `urlcustomdiscs.tools` | `tools` (self-hosted) | op |
| `urlcustomdiscs.reload` | `reload` | op |
| `urlcustomdiscs.admin` | Everything | op |

</details>

## Common problems

<details>
<summary>A player hears nothing</summary>

They probably refused the disc pack. They need to accept it: rejoin, or in the server list, select the server,
click *Edit* and set *Server Resource Packs* to *Enabled*.

</details>

<details>
<summary>"API mode only accepts direct links"</summary>

The link points to a web page, not to the audio file. Use a Discord, Google Drive or Dropbox link, or any link
ending in `.mp3`, `.ogg`… For YouTube, see [Self-hosted mode](#self-hosted).

</details>

<details>
<summary>Bedrock players hear nothing</summary>

They must reconnect after a new disc is added: the form does it for them. With Geyser on a proxy, restart that
Geyser.

</details>

<details>
<summary>Players don't get the pack (self-hosted)</summary>

With `http-server`, port 8085 must be open to the internet. Set `debug: true` to see the pack address in the
console. On a regular Minecraft host, read the warning in [Self-hosted mode](#self-hosted).

</details>

<details>
<summary>The pack is over 250 MB (self-hosted)</summary>

Minecraft refuses packs over 250 MB. Delete some discs or recreate them from shorter songs. A stereo disc takes
almost twice the space of the same song in mono.

</details>

Still stuck? Ask on [Discord](https://discord.com/invite/tdWztKWzcm), I'll help you there.

## Support the project

URLCustomDiscs is free, and the API runs on a server I pay for every month. If you like the plugin, a
[Premium membership on Ko-fi](https://ko-fi.com/mcallium) helps a lot ❤️. You can also leave a star on GitHub ⭐
and share the plugin with your friends!

Questions, ideas, bugs? Join the [Discord server](https://discord.com/invite/tdWztKWzcm) or open an
[issue](https://github.com/TheoDgb/URLCustomDiscs/issues).

## Third-party tools

URLCustomDiscs relies on these open-source tools. They are not included in the plugin: they are downloaded
from their official releases.

- **API mode:** nothing is installed on your server. The API server uses FFmpeg to convert your songs.
- **Self-hosted mode:** the plugin downloads the tools, keeps them up to date and runs them on your server.

| Tool | Used for | Mode | Source | License |
|---|---|---|---|---|
| FFmpeg | Converting audio to Ogg Vorbis | API and self-hosted | [Linux builds](https://johnvansickle.com/ffmpeg/), [Windows builds](https://github.com/BtbN/FFmpeg-Builds) | [GPL v3](https://www.gnu.org/licenses/gpl-3.0.html) |
| yt-dlp | Downloading audio from YouTube, SoundCloud… | Self-hosted | [yt-dlp](https://github.com/yt-dlp/yt-dlp) | [Unlicense](https://github.com/yt-dlp/yt-dlp/blob/master/LICENSE) |
| Deno | Lets yt-dlp read YouTube pages | Self-hosted | [Deno](https://github.com/denoland/deno) | [MIT](https://github.com/denoland/deno/blob/main/LICENSE.md) |

<a id="license"></a>
## License

URLCustomDiscs is made by [TheoDgb](https://github.com/TheoDgb). It is **free for non-commercial servers**
([PolyForm Noncommercial 1.0.0](LICENSE.md)).

- **Your server sells anything to players** (ranks, perks, items, cosmetics, paid access…)? That is commercial
  use: ask me first on [Discord](https://discord.com/invite/tdWztKWzcm).
- **Your server only accepts donations, with nothing given in return?** That's fine, no need to ask.
- Premium does not include permission for commercial use.

## Disclaimer

Only create discs from audio you have the right to use.
- **API mode:** by using the API, you accept its [terms](TERMS.md). The API stores your server's discs and packs and, for Premium, the e-mail of your Ko-fi account. It stores nothing about your players.
- **Self-hosted mode:** nothing is sent to the API. Your server downloads the songs and hosts the pack itself.
- **Client mode (mod):** nothing is sent to the API. Your server sends the audio files to the players, who keep a copy in their game folder.

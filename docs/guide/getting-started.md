# Installation

Download URLCustomDiscs from [Modrinth](https://modrinth.com/plugin/url-custom-discs): the plugin and the mod are on the same page.

:::tabs
== Paper (plugin)

**Needs:** Paper 1.21.6 or newer, Java 21 (Java 25 for Paper 26.x).

1. Download `URLCustomDiscs.jar`.
2. Put it in your server's `plugins/` folder.
3. Start the server.

Its files are created in `plugins/URLCustomDiscs/`: `config.yml`, `messages.yml` and the `import/` folder.

== Fabric (mod)

**Needs:** Minecraft 1.21.11 or newer, [Fabric Loader](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api).

1. Download the Fabric file **for your Minecraft version** (on Modrinth, filter by game version and loader).
2. Put it in the `mods/` folder, with Fabric API.
3. Start the server (or your game, for singleplayer).

Its files are created in `config/urlcustomdiscs/`: `config.yml`, `messages.yml` and the `import/` folder.

== NeoForge (mod)

**Needs:** Minecraft 1.21.11 or newer and [NeoForge](https://neoforged.net/).

1. Download the NeoForge file **for your Minecraft version** (on Modrinth, filter by game version and loader).
2. Put it in the `mods/` folder.
3. Start the server (or your game, for singleplayer).

Its files are created in `config/urlcustomdiscs/`: `config.yml`, `messages.yml` and the `import/` folder.
:::

::: tip Players don't need the mod
Even on a modded server, players join with a normal game, except in [client mode](/modes/client).
:::

## Create your first disc

In game:

```
/customdisc create mono "My song" https://example.com/song.mp3
```

That's it! There is nothing to configure: the free **URLCustomDiscs API** converts your songs and hosts the disc pack for you.
When players join, Minecraft asks them to download the pack; they just click **Yes**.

**Singleplayer?** Install the mod in your game and use the same command in your world: the mod uses [client mode](/modes/client) there, with nothing to set up.

Next: [Creating discs](/guide/creating-discs) explains which links work, mono or stereo, and how to use files from your computer.

::: info Minecraft 1.21 to 1.21.5
For Minecraft 1.21 to 1.21.5 (plugin), use [URLCustomDiscs v2](https://github.com/TheoDgb/URLCustomDiscs/tree/legacy-spigot), in **self-hosted mode only**: the v2 API has been shut down.
:::

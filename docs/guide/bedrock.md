# Bedrock players (Geyser)

Got **[Geyser](https://geysermc.org/)**? Bedrock players get their own pack automatically and hear the same discs, in [API](/modes/api) and [self-hosted](/modes/self-hosted) mode. There is nothing to set up when Geyser runs on the same server.

When a new disc is added, Bedrock players are offered a quick reconnection to load it (Bedrock only loads packs when joining):

<img src="../media/bedrock-reload-form.png" alt="The Bedrock reconnect form" width="350">

```yaml
bedrock:
  enabled: auto       # auto: on when Geyser or Floodgate is on this server
  export-path: ""     # for a Geyser on a proxy, see below
  reload-prompt: true # offer the quick reconnection
```

## Geyser on a proxy or standalone

When Geyser runs on Velocity, BungeeCord or on its own, set `bedrock.enabled: on` and `bedrock.export-path` to a folder.
Each time the discs change, URLCustomDiscs copies two files there:

1. the **Bedrock pack** (`.mcpack`): put it in the `packs/` folder of that Geyser, then restart Geyser;
2. the **item mapping** (`.json`): put it **once** in the `custom_mappings/` folder of that Geyser.

## Good to know

- On Bedrock, the same disc playing in two jukeboxes at once is only heard from the last one.
- [Client mode](/modes/client) doesn't support Bedrock players: they can't install the mod.
- Whether the pack is mandatory for Bedrock players is decided by Geyser (`force-resource-packs` in Geyser's config).
- After a new Minecraft version, Geyser can take a few days to be updated. Meanwhile, URLCustomDiscs keeps working for Java players and says in the console that Bedrock support is off.

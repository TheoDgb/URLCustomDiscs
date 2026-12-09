# Configuration

Everything is in `config.yml`, with comments explaining each option:

- plugin: `plugins/URLCustomDiscs/config.yml`
- mod: `config/urlcustomdiscs/config.yml`

Most servers never need to touch it. After a change, use `/customdisc reload`, except for `mode` and `resource-pack.hosting`, which need a restart.

## The options people change most

| Option | Default | What it does |
|---|---|---|
| `mode` | `api` | `api`, `self-hosted` or `client` (mod only), restart needed. See [Which mode?](/guide/which-mode) |
| `creation.give-to-creator` | `true` | Give the new disc to the player who created it |
| `resource-pack.required` | `false` | Kick Java players who refuse the pack (Bedrock: Geyser decides) |
| `ownership.enabled` | `false` | Players can only replace, rename or delete their own discs |
| `bedrock.enabled` | `auto` | `auto`, `on` or `off`. See [Bedrock players](/guide/bedrock) |
| `client.require-mod` | `true` | Client mode: disconnect players who don't have the mod |
| `client.max-file-size-mb` | `100` | Client mode: largest audio file accepted |
| `debug` | `false` | Print extra information to the console |

The options of each mode are explained on their page: [API](/modes/api), [self-hosted](/modes/self-hosted) and [client](/modes/client).

## The full file

Your changes are kept when you update URLCustomDiscs: new options are added with their default value.

:::tabs
== Plugin

<<< @/../plugin/src/main/resources/config.yml{yaml}

== Mod

<<< @/../mod/common/src/main/resources/defaults/config.yml{yaml}
:::

# Which mode should I use?

URLCustomDiscs has three modes. They decide **where songs are converted** and **how players get them**. Answer a few questions:

<ModeChooser />

## The three modes side by side

| | API (default) | Self-hosted | Client (mod only) |
|---|---|---|---|
| Players need the mod | No | No | **Yes** |
| Works on any host | ✅ | ❌ (needs a port and programs) | ✅ |
| YouTube, SoundCloud… | ❌ | ✅ | ❌ |
| Limits | [Free / Premium](/modes/api#free-and-premium) | None | File size only |
| Bedrock players (Geyser) | ✅ | ✅ | ❌ |

- **[API mode](/modes/api)**: the free URLCustomDiscs API does everything. Best for most servers.
- **[Self-hosted mode](/modes/self-hosted)**: your server does everything. For a VPS, a dedicated server or a computer at home.
- **[Client mode](/modes/client)**: no resource pack; every player has the mod and gets the audio files directly. For modpacks, and always used in singleplayer.

## Changing the mode

Set `mode` in `config.yml` to `api`, `self-hosted` or `client`, then **restart** the server<br>(`/customdisc reload` is not enough for this option).

```yaml
mode: api
```

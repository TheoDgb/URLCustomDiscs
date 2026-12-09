# Client mode (mod only)

There is no resource pack at all: **every player installs the mod** too, and the server sends them the audio files directly, which their game plays as they are. Made for modded servers and modpacks.

```yaml
mode: client
```

- ✅ **No pack, no API, nothing to host**: works on any host, with no extra port
- ✅ **No conversion**: `.ogg`, `.mp3`, `.wav` and `.flac` files, kept as they are
- ✅ **Singleplayer**: the mod always uses client mode in a singleplayer world (and LAN)
- ✅ The same links as the API (Discord, Google Drive, Dropbox, any link to an audio file) and `import/` files
- ❌ No YouTube, SoundCloud or other streaming sites (they need [self-hosted mode](/modes/self-hosted))
- ❌ Players without the mod, and Bedrock players, are disconnected with a message saying to install it

::: tip Letting vanilla players in
With `client.require-mod: false`, players without the mod can play, but they don't hear the custom discs.
:::

## How players get the songs

Players download each new disc **once**, in the background, while they keep playing. A message above their hotbar shows the progress. The files are kept in `.minecraft/urlcustomdiscs-cache/`.

| Option | Default | What it does |
|---|---|---|
| `client.require-mod` | `true` | Disconnect players who don't have the mod |
| `client.max-file-size-mb` | `100` | Largest audio file accepted for a disc (0: no limit) |
| `client.upload-speed-kb` | `1024` | How fast new disc files are sent to each player, in KB per second |

## Supported files

- **MP3**: almost every MP3 works. Only some very low-quality ones (often voice recordings) are refused, with a message explaining what to do.
- **OGG**: must be Ogg Vorbis, the usual kind (Opus files are refused).
- **WAV** and **FLAC**: work as they are.

::: warning Same version everywhere
Players must have the same mod version as the server.
:::

## Privacy

In client mode, nothing is sent to the URLCustomDiscs API: your server sends the audio files to the players, who keep a copy in their game folder.

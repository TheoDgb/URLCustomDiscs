# Third-party tools

URLCustomDiscs relies on these open-source tools. They are not included in the plugin or the mod: they are downloaded from their official releases.

- **API mode:** nothing is installed on your server. The API server uses FFmpeg to convert your songs.
- **Self-hosted mode:** URLCustomDiscs downloads the tools, keeps them up to date and runs them on your server.
- **Client mode (mod):** none of these tools is used.

| Tool | Used for | Mode | Source | License |
|---|---|---|---|---|
| FFmpeg | Converting audio to Ogg Vorbis | API and self-hosted | [Linux builds](https://johnvansickle.com/ffmpeg/), [Windows builds](https://github.com/BtbN/FFmpeg-Builds) | [GPL v3](https://www.gnu.org/licenses/gpl-3.0.html) |
| yt-dlp | Downloading audio from YouTube, SoundCloud… | Self-hosted | [yt-dlp](https://github.com/yt-dlp/yt-dlp) | [Unlicense](https://github.com/yt-dlp/yt-dlp/blob/master/LICENSE) |
| Deno | Lets yt-dlp read YouTube pages | Self-hosted | [Deno](https://github.com/denoland/deno) | [MIT](https://github.com/denoland/deno/blob/main/LICENSE.md) |

The mod also includes [JavaMP3](https://github.com/delthas/JavaMP3) ([MIT](https://github.com/delthas/JavaMP3/blob/master/LICENSE)), which reads MP3 files in client mode (OGG, WAV and FLAC need no extra library). It is part of the mod: nothing is downloaded.

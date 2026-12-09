# Common problems

## A player hears nothing (API or self-hosted mode)

They probably refused the disc pack. They need to accept it: rejoin, or in the server list, select the server, click *Edit* and set *Server Resource Packs* to *Enabled*.

To make the pack mandatory, set `resource-pack.required: true`.

## A player hears nothing (client mode)

A new disc is still downloading: a message above their hotbar shows it. Once it says the discs are ready, put the disc in the jukebox again.

Players must have the same mod version as the server.

## "API mode only accepts direct links"

The link points to a web page, not to the audio file. Use a Discord, Google Drive or Dropbox link, or any link ending in `.mp3`, `.ogg`… For YouTube, see [self-hosted mode](/modes/self-hosted).

## The file is too large / the song is too long (API mode)

The free API has [limits](/modes/api#free-and-premium): 12 MB per file, 5 minutes per song. Use a shorter song or an MP3 instead of a WAV (WAV files are much bigger), or get [Premium](/modes/api#getting-premium).

## Bedrock players hear nothing

They must reconnect after a new disc is added: the form does it for them. With Geyser on a proxy, put the new pack in its `packs/` folder and restart that Geyser (see [Bedrock players](/guide/bedrock)).

## Players don't get the pack (self-hosted)

With `http-server`, port 8085 must be open to the internet. Set `debug: true` to see the pack address in the console. On a regular Minecraft host, read the warning in [self-hosted mode](/modes/self-hosted).

## The pack is over 250 MB (self-hosted)

Minecraft refuses packs over 250 MB. Delete some discs or recreate them from shorter songs. A stereo disc takes almost twice the space of the same song in mono.

## Still stuck?

Ask on [Discord](https://discord.com/invite/tdWztKWzcm), I'll help you there. You can also open an [issue on GitHub](https://github.com/TheoDgb/URLCustomDiscs/issues).

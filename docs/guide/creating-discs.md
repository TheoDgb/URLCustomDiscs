# Creating discs

```
/customdisc create <mono|stereo> "<disc name>" <link>
```

The disc is created, every player online receives it, and it goes to your inventory (you can turn that off with [`creation.give-to-creator`](/guide/configuration)).

## Mono or stereo?

- `mono`: the sound comes from the jukebox and fades as you walk away, like vanilla discs.
- `stereo`: keeps the original stereo sound, heard the same everywhere around the jukebox.

When in doubt, use `mono`: it feels like a real jukebox, and it takes about half the space in the pack.

## Which links work?

A link to the **audio file itself** (`.mp3`, `.ogg`, `.wav`…):

- ✅ a file sent on Discord (right-click it, *Copy Link*)
- ✅ a Google Drive or Dropbox share link
- ✅ any direct link to an audio file
- ❌ YouTube, SoundCloud, Spotify and other music pages: they need [self-hosted mode](/modes/self-hosted)

::: tip
If a link opens a web page with a player instead of downloading the file, it won't work in API or client mode. Download the song and share the file on Discord, Google Drive or Dropbox instead.
:::

## Disc names

Names can be anything: spaces (between quotes), accents, Japanese or emoji 🎶.

```
/customdisc create stereo "Lo-fi beats 🎧" https://example.com/lofi.ogg
```

Creating a disc with a name that **already exists replaces it**, and the copies players already have play the new song. This needs the right to delete discs (see [Permissions](/guide/permissions)).

## Files from your computer

Have the file on your computer? Put it in the `import/` folder (`plugins/URLCustomDiscs/import/` for the plugin, `config/urlcustomdiscs/import/` for the mod) and use its file name instead of a link:

```
/customdisc create mono "Boss music" boss.mp3
```

By default, this is for operators only (`urlcustomdiscs.create.file`). Press <kbd>Tab</kbd> after the name to see the files in `import/`.

## Managing your discs

| To… | Use |
|---|---|
| See all discs (click one to get it) | `/customdisc list` |
| Give a disc to someone | `/customdisc give "<name>" [player]` |
| See a disc's details | `/customdisc info ["<name>"]` |
| Rename a disc | `/customdisc rename "<name>" <new name>` |
| Delete a disc | `/customdisc delete "<name>"` |

![The list command](../media/list-command.png)

With [`ownership.enabled`](/guide/configuration), players can only replace, rename or delete the discs they created themselves.

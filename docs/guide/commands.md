# Commands

Every command starts with `/customdisc`. Press <kbd>Tab</kbd> to complete disc names.

| Command | What it does | Default |
|---|---|---|
| `/customdisc help` | Shows the commands you can use | everyone |
| `/customdisc create <mono\|stereo> "<name>" <link or file>` | Creates a disc ([details](/guide/creating-discs)) | everyone (links), op (files) |
| `/customdisc list [page]` | Lists every disc: click one to get it | everyone |
| `/customdisc info ["<name>"]` | Shows details of the disc you hold, or of a named one | everyone |
| `/customdisc give "<name>" [player]` | Gives a disc | op |
| `/customdisc rename "<name>" <new name>` | Renames a disc | op |
| `/customdisc delete "<name>"` | Deletes a disc | op |
| `/customdisc premium` | Your limits and Premium status ([API mode](/modes/api)) | op |
| `/customdisc tools <check\|update>` | Shows and updates the tools ([self-hosted mode](/modes/self-hosted)) | op |
| `/customdisc reload` | Reloads `config.yml` and `messages.yml` | op |
| `/customdisc version` | Shows the version (plugin; for the mod, see your mods list) | everyone |

Commands only appear when they exist in your mode: `premium` in API mode, `tools` in self-hosted mode.

"op" means operators (level 2, like `/give`). Want to change who can do what? See [Permissions](/guide/permissions).

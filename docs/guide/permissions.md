# Permissions

Without a permission plugin or mod, the defaults below apply: **every player** can create discs from links and use `list` and `info`; everything else is for **operators** (level 2, like `/give`).

With a permission plugin or mod such as **[LuckPerms](https://luckperms.net/)**, you can change each permission for any player or group. The mod goes through the Fabric and NeoForge permission APIs, so it works the same way.

| Permission | Allows | Default |
|---|---|---|
| `urlcustomdiscs.use` | `help` and `version` | everyone |
| `urlcustomdiscs.create.url` | Creating discs from links | everyone |
| `urlcustomdiscs.create.mono` | Creating mono discs (with `create.url` or `create.file`) | everyone |
| `urlcustomdiscs.create.stereo` | Creating stereo discs (with `create.url` or `create.file`) | everyone |
| `urlcustomdiscs.list` | `list` | everyone |
| `urlcustomdiscs.info` | `info` | everyone |
| `urlcustomdiscs.create.file` | Creating discs from files in `import/` | op |
| `urlcustomdiscs.give` | `give` | op |
| `urlcustomdiscs.rename` | `rename` | op |
| `urlcustomdiscs.delete` | `delete`, and replacing a disc with `create` | op |
| `urlcustomdiscs.overwrite.others` | With [`ownership`](/guide/configuration), changing other players' discs | op |
| `urlcustomdiscs.premium` | `premium` | op |
| `urlcustomdiscs.tools` | `tools` (self-hosted) | op |
| `urlcustomdiscs.reload` | `reload` | op |
| `urlcustomdiscs.admin` | Everything (plugin only) | op |

`urlcustomdiscs.*` gives everything, with the plugin and the mod.

## Examples with LuckPerms

Let your VIP group rename and delete discs:

```
/lp group vip permission set urlcustomdiscs.rename true
/lp group vip permission set urlcustomdiscs.delete true
```

Stop regular players from creating discs:

```
/lp group default permission set urlcustomdiscs.create.url false
```

Only allow mono discs (stereo files are about twice as big, and the resource pack has a size limit):

```
/lp group default permission set urlcustomdiscs.create.stereo false
```

Give everything to an admin:

```
/lp user Steve permission set urlcustomdiscs.* true
```

::: tip
Players only see the commands they are allowed to use, in `/customdisc help` and in the <kbd>Tab</kbd> completion.
:::

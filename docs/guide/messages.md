# Messages

Every message can be changed in `messages.yml`, next to `config.yml`. Your changes are kept on updates: new messages are added, yours stay as they are. Use `/customdisc reload` to apply them.

Messages use the [MiniMessage](https://docs.advntr.dev/minimessage/format.html) format:

```yaml
prefix: "<gray>[<gold>URLCustomDiscs</gold>]</gray>"
```

- Colors: `<red>`, `<gold>`, `<#ff66cc>`…
- Styles: `<bold>`, `<italic>`, `<u>`…
- Clicks and hovers: `<click:open_url:'https://…'>`, `<hover:show_text:'…'>`
- `<prefix>` can be used in any message, and many messages have their own placeholders (`<name>`, `<slot>`…), listed in the comments of the file.

::: info Mod
The mod supports colors, styles, clicks, hovers and line breaks, but not advanced tags like gradients and rainbows.
:::

## The default file

The plugin's file below; the mod's has the same messages, plus a few for client mode.

<<< @/../plugin/src/main/resources/messages.yml{yaml}

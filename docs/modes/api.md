# API mode

**The default mode.** The free URLCustomDiscs API converts your songs and hosts the disc pack: there is nothing to install or configure on your server, and it works on any host. Players don't need the mod.

```yaml
mode: api
```

- ✅ Works everywhere, even on the cheapest Minecraft host
- ✅ Java and [Bedrock](/guide/bedrock) players
- ✅ Links to audio files and files from `import/`
- ❌ No YouTube or SoundCloud (see [self-hosted mode](/modes/self-hosted))

## Free and Premium

The URLCustomDiscs API is **free**. I host it myself, so it has a few limits to stay fast and affordable for everyone. Need more? **Premium** raises them for your server and helps keep the project alive.

| | Free | Premium |
|---|---|---|
| Discs | 10 | 50 |
| Song length | 5 min | 10 min |
| Audio file | 12 MB | 25 MB |
| Pack size | 80 MB | 200 MB |
| Waiting line | Normal | Priority |

`/customdisc premium` shows your server's plan and limits.

<div class="pictures">
  <figure>
    <img src="../media/premium-command-free.png" alt="/customdisc premium on a free server">
    <figcaption>A free server</figcaption>
  </figure>
  <figure>
    <img src="../media/premium-command-paid.png" alt="/customdisc premium on a Premium server">
    <figcaption>A Premium server</figcaption>
  </figure>
</div>

### Getting Premium

1. Join the **Premium** membership on [Ko-fi](https://ko-fi.com/mcallium).
2. On your server, type `/customdisc premium link your@email.com` with the e-mail of your Ko-fi account, within 7 days of the payment.
3. Done! `/customdisc premium` now shows *Premium until…* and renews by itself.

### If you stop, or move to another server

- **If you stop:** your discs stay. You can still play, rename and delete them, but not add more than the free limit.
- **New server:** type `/customdisc premium` on the new server to see its code, then `/customdisc premium move <code>` on the old one.
- One membership covers **one server**. Premium does not allow commercial use (see [License](/about/license)).

## What the API stores

The API stores your server's discs and packs and, for Premium, the e-mail of your Ko-fi account. It stores nothing about your players. By using the API, you accept its [terms](https://github.com/TheoDgb/URLCustomDiscs/blob/main/TERMS.md).

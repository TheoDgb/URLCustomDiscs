# Playing songs without a jukebox

The songs also work with the vanilla `/playsound` and `/stopsound` commands, for command blocks, adventure maps, events…

Each disc has a sound named `urlcustomdiscs:slot_<number>`. `/customdisc info "<name>"` shows its slot number.

```
/playsound urlcustomdiscs:slot_3 record @a ~ ~ ~ 1 1
/stopsound @a record urlcustomdiscs:slot_3
```

- A disc **keeps its slot** when you replace its song.
- After a disc is deleted, its slot can go to a new disc later. Slots that were never used are given first, so this only happens once many discs have been created.

::: warning Client mode
In [client mode](/modes/client), players hear the sound once their game has downloaded the disc.
:::

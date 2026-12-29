# Development

For what the mod is and how it plays, see [README.md](README.md).

## Building and testing

```
./gradlew build
./gradlew runGameTest -Ptest.level=full
xvfb-run -a -s "-screen 0 2048x1152x24" ./gradlew runClientGameTest -Ppictures
```

The behaviour is tested on a headless server (`src/gametest`), in the real End (the test server's own is a flat one, so `src/gametest` puts the ordinary one back). The client run is `Showcase`: the readme's pictures (run `mc-shots` over them before they are committed), and a world closed and opened again with a herd in it. Pandorical is a sibling folder: it brings the phantom scale to a player's client, and the test kit. Version targets live in `gradle.properties`.

`python3 generate_icon.py` writes the icon out of vanilla's own phantom, and `python3 generate_scale.py` the phantom scale's texture in her colours.

## How it works

- `Herds` is saved with the End: every herd, the wait until the next arrival, and the middle of every mouthful ever taken.
- `Herd` is the herd itself. The phantoms in the world are only bodies for it. They are put out when the mother's place starts ticking, never written to a chunk, and taken back in when hers unloads, each with everything vanilla would have saved of it. So a herd cannot be split by a chunk border, lose a young one in an unloaded chunk, or be there twice.
- `Drifter` is a phantom's body, mother or young: a subclass of vanilla's `Phantom` under **vanilla's own entity type**. A new type would need a stand-in or a client mod to be seen at all, and a new type's one advantage, being read back from a chunk as itself, is not wanted here. Vanilla's phantom goals and the point they steer for are private, so it registers none of them and flies by `flyTo`. It has no cat fear: a cat does nothing to a herd.
- `Pasture` is one mouthful: finding an edge, holding the land against the generator's (`getBaseColumn`), and eating. It looks at two columns a tick, since asking the generator is the one slow thing here.

There are no mixins.

- **Size.** `setPhantomSize(20)` is exactly four times; the renderer scales by the same sum as the hitbox. Vanilla sets attack damage from size whenever it is synced, so `Drifter` puts hers back.
- **Fire.** Phantoms are in `burn_in_daylight`, but what burns them is the `monsters_burn` attribute, which only the Overworld's day timeline sets. Nothing burns in the End.
- **Peaceful and despawning.** Both go through `checkDespawn`, which does nothing for a `Drifter`; the herd takes its bodies in for Peaceful.
- **Portals.** Crossing to another dimension copies an entity through its type, which would leave an ordinary phantom behind it, so they cannot use one.
- **Void Veins' End stone** is where the generator put none. Within three blocks of ore it is taken for a vein's and not a player's. She does not eat it either way.

## What it costs

On a small six-core server with other builds running beside it, over 4,000 ticks of a full herd of nine drifting and grazing:

- The herd takes about 0.2 ms of a tick, where nine of vanilla's phantoms take 0.1 to 0.2. 99 ticks in 100 are under 1.4 ms, and the most work she made in any one was 3 ms.
- The dearest thing she does is look an edge over, which is 65 to 100 ms in all, spread two columns a tick over about a hundred ticks.
- A herd that nobody is near takes nothing: it is only a record then.

`Cost` prints these, and every tick over 2 ms with what she was doing in it. A tick can take far longer than its work: that is a garbage collection, or whatever else the machine was at.

## Tests

Each but `Cost` was seen to fail with the thing it is about broken, and so was `Showcase`'s reload, with phantoms let be saved in their chunks.

- `Grazing`: a mother left to herself has a young one; eight is the most; each thing that puts her off, put there and taken away again at one edge; ore, and a vein's own stone; the land's allowance, and that it is saved; mob griefing off.
- `Temper`: somebody a week awake in the middle of a herd; one hit turning all of it, each of them striking; giving up by time, distance and death; the mother's death, and her scale left within reach over the void and where she died over land; two scales an elytra.
- `Keeping`: a stray in a chunk that unloads, then the whole herd's; the file on disk; Peaceful; arrivals and the cap; keeping to the outer End; finding her way out from under an overhang, and up out of rock; coming to no harm left alone.
- `Cost` measures and checks nothing.

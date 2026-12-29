# Phantom Drifters

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/phantom-drifters"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Whales of the void.

Out past the dragon's island, a phantom four times the size of any you have met drifts between the islands of the End, her young in a cloud about her. She is in no hurry. Now and then she comes in to an island's edge and takes a mouthful of it, and in time there is another young one. None of them minds you at all, however long you have gone without sleep.

![A huge phantom gliding beside an End island, with a cloud of ordinary-sized ones around her](screenshots/herd.jpg)

## The few things worth knowing

- **They are rare**, and only on the outer islands. A herd comes by after you have been out there a while.
- **They leave you be.** You can stand among them. Hit any one of them, though, and **the whole herd turns on you, mother and all.** The young bite. She swoops in and shrieks, and armor does not stop it.
- **It ends** when you get 72 blocks from where you struck, when a minute passes without another blow, or when you die.
- **She eats End stone, and nothing else.** She leaves ore where it is, so an edge she has been at is worth a look. She stays away from anything anybody has built.
- **Kill her and her young scatter** as ordinary phantoms, and ordinary phantoms hunt.
- **The young drop membranes** as any phantom does. She drops a few more, the End stone she had in her, and **a phantom scale. Two scales make an elytra.**

![The mother close in against an island's edge to graze, her young circling behind her](screenshots/grazing.jpg)

## Learn more

- [The herd](docs/herd.md): when one comes, how it lives, how it fights and gives up, and what it drops.
- [Her grazing](docs/grazing.md): what she eats, how she tells an island from what you built, and how much of one she takes.

## For server owners

Phantom Drifters goes on the server only, with [Fabric API](https://modrinth.com/mod/fabric-api), and **[Pandorical](https://github.com/fatlard1993/pandorical) is required there and on every player's client**: the phantom scale is a new item, and a client without Pandorical has no entry for it.

- `/drifters` lists every herd and where it is, and `/drifters call` brings one in ahead of you, both for ops. Called herds count as any other.
- With `mob_griefing` off a mother eats nothing, so she has no more young.
- With `spawn_mobs` off no new herd comes. Those there are stay.
- In Peaceful the herds are gone, and they come back as they were when it ends.
- Phantoms in the Overworld, and `spawn_phantoms`, are as they always were.

### Compatibility

Targets the versions in this mod's `gradle.properties`. She keeps clear of End cities, and of the dens and warrens of [Endermen Nests](https://github.com/fatlard1993/endermen-nests).

### Development

Building, the tests and how it works are in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).

# Tower Catch

Launch a Starship, and catch both of its stages with the arms of the tower. Java flies them, thousands of times at once, and draws every ray of light, live, on a web page.

[![Liftoff, staging, the booster in the arms, the Ship glowing in the air, flip and catch](media/film.gif)](media/film.mp4)

[The film](media/film.mp4), 87 seconds without sound, is drawn by the kernels of the demo, but not at their live speed; the picture above runs faster still.

It is all Java, in one process:

- [TornadoVM](https://github.com/beehive-lab/TornadoVM) compiles two things for the GPU while the program runs: the flight, 4,096 at a time, and the picture, with its air, clouds, fire and stars
- [jitNN](https://github.com/beestream-ai/jitNN) trained the two pilots: small neural networks that first copied a classic program, and then got better on many millions of flights by TornadoVM. In the demo they run inside the kernel that flies
- [jinfer](https://github.com/qxoticai/qxotic) runs a language model on the CPU: it turns "launch at dusk, strong sea wind, lose two engines" into settings, and says afterwards how it went
- [Quarkus](https://quarkus.io) puts it on a page

## Run it

```bash
jbang catch@mikepapadim/tower-catch
```

Then open http://localhost:8106. You need Linux x86-64, an NVIDIA GPU with its driver, and the CUDA toolkit. TornadoVM comes from Maven Central. The code has a Metal driver for Macs with it, but nobody has tested it there.
`PORT` changes the port. The server listens on localhost only.

The language model is a download of 2.7 GB, and only when you press the button for it. The sliders do the same without it.

In a clone of this repository, `./run.sh` starts it with a Leyden [AOT cache](https://openjdk.org/jeps/514), which the first run records.

| RTX 4090, i9-13900K, JDK 25.0.2 | `jbang catch` | `./run.sh` |
|---|---:|---:|
| The page answers | 0.35 s | 0.16 s |
| The first picture is there | 1.5 s | 1.2 s |

Median, and best case for the picture: when the driver has to compile the kernels again, it takes about 2.5 s more. That happens more often than it should, because the compiler of TornadoVM 8.3.1 does not write the same kernel in each run; [a fix](https://github.com/beehive-lab/TornadoVM/pull/1540) is in review.

## On the page

![The booster in its landing burn with three dead engines, a gust of 27 m/s, and its possible futures](media/page.jpg)

- **Two stages, six places to begin.** The booster is caught 6 and a half minutes after liftoff, like that of Flight 16. The Ship goes to orbit, comes back a day later, glows, falls on its belly, turns upright and is caught too. Dull parts go by faster.
- **Sound**, if you press the button or `M`. The browser makes it from the numbers of the flight: the thrust, the speed, the distance to the camera and the air in between. From outside, the Ship is almost silent in space; aboard, you hear its engines through the hull.
- **Make it hard.** Set wind and gusts, click an engine to switch it off, or drag from the rocket to hit it with a gust.
- **The green lines** are possible futures. Several times a second, the GPU flies the rest of the way 4,096 times, each with other gusts, and the page shows how many end in the arms.
- **Fly it yourself**: the last 450 metres, on three engines. `W` brakes, `S` lets it sink faster, and the arrow keys move the point that it flies to. The network flies the same from the same place in the same wind, for comparison. A stand-in for a person, which sees everything 0.2 to 0.7 s late and can only hold keys, caught 41 of 50 at the wind that the demo starts with. Strong wind from the sea pushes towards the tower: at 11 m/s it was 6 of 50. Without the arrow keys it never caught one. [`Person`](src/test/java/demo/tower/Person.java)
- **The sky** is that of the day and hour you choose: 15,597 stars, the Milky Way, the Sun, the Moon and the planets where they stand.

## How well it flies

4,096 days that neither pilot has seen, for each number. The pilot by hand is a classic program, and a search over many flights chose its numbers.

| Caught | Booster: network | by hand | Ship: network | by hand |
|---|---:|---:|---:|---:|
| Normal wind | **100.0 %** | 99.2 % | **100.0 %** | 97.4 % |
| Strong wind, gusts, up to three lost engines | **99.7 %** | 94.2 % | **94.9 %** | 73.4 % |
| Storm, up to five lost engines | **89.3 %** | 68.7 % | **69.0 %** | 40.6 % |

The Ship lands with three engines; in the last two rows, one of them is dead on every third day. The limits were set before the training: 95 % in normal wind, and better than the pilot by hand in the rest.

These are catches in this model, not a claim about the real vehicle. SpaceX does not publish its mass when empty, its aerodynamics or what the arms can hold. [All numbers, and which of them are guesses](docs/numbers.md)

## How fast it is

| 4,096 whole landings with the network, steps of 1/50 s | GPU, RTX 4090 | The same Java on the CPU, i9-13900K, 32 threads |
|---|---:|---:|
| Booster, 54 s each | 21 ms | 612 ms |
| Ship, 105 s each | 41 ms | 1,182 ms |

The median of 15. All 8,192 flights end the same way on both. A picture of 1280 x 720 takes 2 to 4 ms.

[`Flight`](src/main/java/demo/tower/Flight.java) and [`Dive`](src/main/java/demo/tower/Dive.java) are plain Java classes: six degrees of freedom, engines that lag and fail, fins and flaps, wind in layers, the turning Earth. The tests, the CPU and the kernel all use the same methods.

## How it was checked

- **Physics:** against the standard atmosphere, free fall, the rocket equation, a spin in empty space, and the energy of the orbit
- **Sky:** Sun, Moon and planets against JPL Horizons, ten bright stars against their published places
- **GPU:** 512 flights in hard weather with each stage, against plain Java
- **Sentences:** 19 of 20 right that were written before and asked once, in five languages, about 1 s each on the i9-13900K. The first version of the form got 12 of another 20; it was improved with those. The one it missed is in Spanish: it lost the west wind. [`Sentences`](src/test/java/demo/tower/Sentences.java)
- **The comment** gets only what was measured, and is checked by code: a number must have been measured and stand in a sentence about the same thing, the end must be the right one, and causes and opinions are not let through. For ten flights, six of them caught, all ten comments passed, and reading them found no error. This check cannot catch everything, so the page says that a language model wrote it. [`Report`](src/main/java/demo/tower/Report.java)

`./mvnw package` runs the tests.

## Licences

The code is under the [Apache License 2.0](LICENSE). The stars are an extract of the HYG database, under CC BY-SA 4.0; the Milky Way is from NASA's Deep Star Maps 2020. See [NOTICE](NOTICE).

This project has no connection to SpaceX, and SpaceX does not endorse it. Starship is a trademark of its owner.

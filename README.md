# Tower Catch

> **Work in progress.** The booster flies from the pad back to the arms, on a page. The Ship's return and the language model are not here yet.

Launch a Starship, and catch both of its stages with the arms of the tower. All in Java, in one process: [TornadoVM](https://github.com/beehive-lab/TornadoVM) flies and draws on the GPU,
[jitNN](https://github.com/beestream-ai/jitNN) trains the pilot, [jinfer](https://github.com/qxoticai/qxotic) listens, and [Quarkus](https://quarkus.io) puts it on a page.

## What works

- **The flight** of the booster from 25 km down to the arms: six degrees of freedom, 13 engines that can fail, three fins, wind and gusts, the turning Earth. [`Flight`](src/main/java/demo/tower/Flight.java) is one Java class; the GPU and the CPU run the same methods.
- **4,096 flights at once** take 5 ms on an RTX 4090, each about 50 seconds long, in steps of 1/50 s. 512 of them compared with plain Java: all end the same way.
- **Two pilots.** A neural network, [`Brain`](src/main/java/demo/tower/Brain.java), and one by hand, [`Pilot`](src/main/java/demo/tower/Pilot.java), whose numbers a search over many flights chose. Neither knows the wind.
- **The picture**, one ray for each dot and more, with the real stars, Sun, Moon and planets of the hour.

| 4,096 flights that neither has seen, each | Neural network | Pilot by hand |
|---|---:|---:|
| Normal wind | 100.0 % | 99.2 % |
| Strong wind, gusts, up to three lost engines | 99.7 % | 94.2 % |
| Storm, up to five lost engines | 89.3 % | 68.7 % |

These are catches in this model, not a claim about the real vehicle. SpaceX does not publish its mass when empty, its aerodynamics or what the arms can hold; [docs/numbers.md](docs/numbers.md) says what is known and what is a guess.

## Build

You need Linux x86-64, JDK 25, an NVIDIA GPU with its driver, and the CUDA toolkit.

```bash
./mvnw package
java --enable-native-access=ALL-UNNAMED --add-modules=jdk.incubator.vector -jar target/quarkus-app/quarkus-run.jar
```

Then open http://localhost:8106. The first command also runs the tests: against the standard atmosphere, free fall, the rocket equation, a spin in empty space, JPL Horizons, and the GPU against Java.

## License

[Apache License 2.0](LICENSE). This project has no connection to SpaceX, and SpaceX does not endorse it. Starship is a trademark of its owner.

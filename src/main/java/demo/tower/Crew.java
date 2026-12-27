package demo.tower;

import java.time.Instant;

/** Stands around the flight and takes its pictures: where the camera is, which light there is, what is in the scene. */
final class Crew {

    final Eye eye;
    final Director director = new Director();
    private final Scene scene;
    private double gone; // s since it hit the ground

    Crew(Eye eye) {
        this.eye = eye;
        scene = new Scene(eye);
    }

    /** For the next flight. */
    void begin() {
        scene.clear();
        gone = 0;
    }

    /** @param seconds since the last picture, of the flight. @return the milliseconds that the GPU took */
    double draw(Mission mission, Instant liftoff, double seconds) {
        var real = mission.main();
        var place = Place.below(real.middle());
        var main = place.pose(real);
        var other = mission.other();
        var sky = Sky.at(liftoff.plusMillis((long) (mission.time * 1000)));
        if (place != Place.TOWER) {
            sky = sky.seen(place.m());
        }
        boolean ship = mission.ship;
        boolean stack = mission.time < Ascent.APART && !ship;
        director.follow(main, stack ? Flight.LENGTH + Shapes.SHIP : ship ? Shapes.SHIP : Flight.LENGTH, mission.time, seconds, mission.state != null, ship);
        scene.place(place);
        scene.eye(director.eye(), director.to(), director.degrees());
        scene.light(sky, Math.max(main.middle()[2], director.eye()[2]));
        if (mission.gone()) {
            gone += seconds;
            double fire = 160 * Math.exp(-gone * 0.9);
            scene.put(0, 3, new double[] {main.middle()[0], main.middle()[1], 32}, new double[] {1, 0, 0, 0, 1, 0, 0, 0, 1}, fire, 33, 0);
            scene.steam(seconds, 33 * Math.exp(-gone * 0.4), 0, main.middle());
            scene.nothing(1);
        } else {
            put(scene, mission, ship ? 1 : 0, main, ship);
            scene.steam(seconds, place == Place.TOWER ? main.fire() : 0, main.foot()[2], new double[] {0, 0, 0});
            if (other == null) {
                scene.nothing(ship ? 0 : 1);
            } else {
                put(scene, mission, ship ? 0 : 1, place.pose(other), !ship);
            }
        }
        scene.time(mission.time + 100, (int) (System.nanoTime() >> 20), arms(mission));
        long start = System.nanoTime();
        eye.look();
        return (System.nanoTime() - start) / 1e6;
    }

    private static void put(Scene scene, Mission mission, int which, Mission.Pose pose, boolean ship) {
        float[] s = mission.state;
        double height = pose.middle()[2];
        double speed = Ascent.length(mission.velocity());
        double heat = Math.sqrt(Ascent.density(Math.max(height, 0))) * speed * speed * speed;
        if (ship) {
            scene.put(which, 2, pose.foot(), pose.axes(), pose.fire(), pose.engines(), mission.entry() ? Math.clamp(heat / 2.6e9 - 0.03, 0, 1) : 0, mission.flaps());
        } else {
            boolean live = s != null && !mission.ship;
            boolean back = mission.time > Ascent.APART && height < 60_000 && !mission.ship;
            scene.put(which, 1, pose.foot(), pose.axes(), pose.fire(), pose.engines(), back ? Math.clamp(heat / 1e9 - 0.05, 0, 0.5) : 0, live ? 0.4f * s[Flight.FIN_Y] : 0, live ? -0.4f * s[Flight.FIN_X] : 0,
                    live ? 0.4f * s[Flight.FIN_X] : 0);
        }
    }

    /** How far the arms are open: they close when it is between them. */
    private static double arms(Mission mission) {
        if (mission.state == null) {
            return mission.time < 300 ? 0.62 : 0.4;
        }
        if (mission.end() == Flight.CAUGHT) {
            return 0;
        }
        double above = mission.state[Flight.Z] + (mission.ship ? 17 : 30) - Flight.ARMS;
        return 0.4 * Ascent.smooth((above - 2) / 45);
    }
}

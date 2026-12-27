package demo.tower;

import java.awt.image.BufferedImage;
import java.io.File;
import java.time.Instant;

import javax.imageio.ImageIO;

/** By hand: single pictures, to look at. */
final class Stills {
    static final int W = 1280;
    static final int H = 720;

    public static void main(String[] args) throws Exception {
        var sky = new Sky();
        try (var eye = new Eye(sky, W, H)) {
            var scene = new Scene(eye);
            double[] up = Scene.axes(new double[] {0, 0, 1});
            // 1: catch by day
            var day = Sky.at(Instant.parse("2026-12-28T21:00:00Z"));
            scene.eye(new double[] {150, -190, 40}, new double[] {-5, 0, 78}, 48);
            scene.light(day, 0);
            scene.put(0, 1, new double[] {4, 1, 62}, Scene.axes(unit(0.05, 0.02, 1)), 1.4, 3, 0, 0.1f, 0.2f, -0.1f);
            shot(eye, scene, 3, 0.35, args[0] + "/1.png");
            // 2: stack before launch at night
            var night = Sky.at(Instant.parse("2026-07-15T07:00:00Z"));
            scene.eye(new double[] {260, -230, 12}, new double[] {0, 0, 95}, 60);
            scene.light(night, 0);
            scene.put(0, 1, new double[] {0, 0, 20}, up, 0, 0, 0, 0, 0, 0);
            scene.put(1, 2, new double[] {0, 0, 20 + Flight.LENGTH}, up, 0, 0, 0, 0.2f, 0.2f, 0.2f, 0.2f);
            shot(eye, scene, 1, 0.6, args[0] + "/2.png");
            // 3: liftoff at dusk with steam
            var dusk = Sky.at(Instant.parse("2026-12-28T00:02:00Z"));
            scene.eye(new double[] {420, -380, 18}, new double[] {0, 0, 120}, 55);
            scene.light(dusk, 0);
            scene.put(0, 1, new double[] {0, 0, 90}, up, 32, 33, 0, 0, 0, 0);
            scene.put(1, 2, new double[] {0, 0, 90 + Flight.LENGTH}, up, 0, 0, 0, 0.2f, 0.2f, 0.2f, 0.2f);
            scene.smoke(1.1f, 220);
            shot(eye, scene, 6, 0.6, args[0] + "/3.png");
            scene.smoke(0, 60);
            // 4: high up, the round Earth
            scene.eye(new double[] {50_000 - 150, -7000 - 160, 62_000 + 60}, new double[] {50_000, -7000, 62_000 + 30}, 60);
            scene.light(day, 62_000);
            scene.put(0, 1, new double[] {50_000, -7000, 62_000}, Scene.axes(unit(-0.95, 0.1, 0.2)), 8, 13, 0, 0, 0, 0);
            scene.put(1, 2, new double[] {50_060, -7010, 62_110}, Scene.axes(unit(0.87, -0.12, 0.47)), 6, 6, 0, 0.2f, 0.2f, 0.2f, 0.2f);
            shot(eye, scene, 9, 0.6, args[0] + "/4.png");
            // 5: Milky Way
            scene.nothing(0);
            scene.nothing(1);
            scene.eye(new double[] {900, -500, 5}, new double[] {200, -1500, 700}, 85);
            scene.light(night, 0);
            shot(eye, scene, 9, 0.6, args[0] + "/5.png");
            long t = System.nanoTime();
            for (int i = 0; i < 50; i++) {
                eye.look();
            }
            System.out.printf("%.1f ms a picture of the sky%n", (System.nanoTime() - t) / 5e7);
        }
        System.exit(0);
    }

    static double[] unit(double... a) {
        double s = Ascent.length(a);
        return new double[] {a[0] / s, a[1] / s, a[2] / s};
    }

    static void shot(Eye eye, Scene scene, double time, double open, String file) throws Exception {
        scene.time(time, 1, open);
        eye.look();
        long t = System.nanoTime();
        for (int i = 0; i < 10; i++) {
            eye.look();
        }
        System.out.printf("%s %.1f ms%n", file, (System.nanoTime() - t) / 1e7);
        var image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < W * H; i++) {
            int c = eye.picture.get(i);
            image.setRGB(i % W, i / W, (c & 255) << 16 | c & 0xff00 | c >> 16 & 255);
        }
        ImageIO.write(image, "png", new File(file));
    }
}

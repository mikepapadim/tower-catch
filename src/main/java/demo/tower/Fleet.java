package demo.tower;

import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.TornadoExecutionResult;
import uk.ac.manchester.tornado.api.WorkerGrid1D;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.exceptions.TornadoExecutionPlanException;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** Many flights at once on the GPU, one thread each, from wherever they start to the arms. Number k of flight i is at k * flights + i. */
final class Fleet implements AutoCloseable {

    // what is in the shape
    static final int FLIGHTS = 0;
    static final int STEPS = 1; // at most
    static final int TRAIL = 2; // steps between two points of a trail, 0 for none
    static final int BRAIN = 3; // 1 if the neural pilot flies
    static final int NEURONS = 4; // Brain.NEURONS, where the compiler does not see it
    static final int SHAPE = 5;
    static final int POINTS = 128; // of a trail

    final int flights;
    final IntArray shape = new IntArray(SHAPE);
    final FloatArray start;
    final FloatArray days;
    final FloatArray end;
    final FloatArray off;
    final FloatArray trail;
    final FloatArray brain = new FloatArray(Brain.WEIGHTS);
    final FloatArray noise;
    final IntArray from; // where in the noise the brain of a flight takes its difference
    final FloatArray spread;
    private final FloatArray numbers = new FloatArray(Pilot.COUNT);
    private final TornadoExecutionPlan plan;
    private TornadoExecutionResult last;

    Fleet(int flights) {
        this(flights, zeros(), false);
    }

    Fleet(int flights, boolean ship) {
        this(flights, zeros(), ship);
    }

    private static FloatArray zeros() {
        var noise = new FloatArray(Brain.WEIGHTS);
        noise.init(0);
        return noise;
    }

    /** @param noise the differences between brains, for training */
    Fleet(int flights, FloatArray noise) {
        this(flights, noise, false);
    }

    /** @param ship whose pilot by hand flies */
    Fleet(int flights, FloatArray noise, boolean ship) {
        this.flights = flights;
        this.noise = noise;
        from = new IntArray(flights);
        spread = new FloatArray(flights);
        from.init(0);
        spread.init(0);
        brain.init(0);
        start = new FloatArray(Flight.STATE * flights);
        days = new FloatArray(Flight.DAY * flights);
        end = new FloatArray(Flight.STATE * flights);
        off = new FloatArray(flights);
        trail = new FloatArray(3 * POINTS * flights);
        shape.set(FLIGHTS, flights);
        shape.set(STEPS, 7500);
        shape.set(TRAIL, 0);
        shape.set(BRAIN, 0);
        shape.set(NEURONS, Brain.NEURONS);
        for (int i = 0; i < Pilot.COUNT; i++) {
            numbers.set(i, ship ? Dive.NUMBERS[i] : Pilot.NUMBERS[i]);
        }
        var graph = new TaskGraph("fleet")
                .transferToDevice(DataTransferMode.FIRST_EXECUTION, numbers, noise)
                .transferToDevice(DataTransferMode.EVERY_EXECUTION, shape, start, days, brain, from, spread)
                .task("fly", Fleet::fly, new KernelContext(), shape, numbers, brain, noise, from, spread, start, days, end, off, trail)
                .transferToHost(DataTransferMode.EVERY_EXECUTION, end, off)
                .transferToHost(DataTransferMode.UNDER_DEMAND, trail);
        var grid = new WorkerGrid1D(flights);
        grid.setLocalWork(64, 1, 1);
        plan = new TornadoExecutionPlan(graph.snapshot()).withGridScheduler(new GridScheduler("fleet.fly", grid));
    }

    void put(int i, float[] state, float[] day) {
        for (int k = 0; k < Flight.STATE; k++) {
            start.set(k * flights + i, state[k]);
        }
        for (int k = 0; k < Flight.DAY; k++) {
            days.set(k * flights + i, day[k]);
        }
    }

    void fly() {
        last = plan.execute();
    }

    /** Fetches the trails of the last flights, which are not needed for training. */
    void trails() {
        last.transferToHost(trail);
    }

    float[] end(int i) {
        var state = new float[Flight.STATE];
        for (int k = 0; k < Flight.STATE; k++) {
            state[k] = end.get(k * flights + i);
        }
        return state;
    }

    // tag::kernel[]
    /** On the GPU: one whole flight, with one of the two pilots. */
    static void fly(KernelContext context, IntArray shape, FloatArray numbers, FloatArray brain, FloatArray noise, IntArray from, FloatArray spread, FloatArray start,
            FloatArray days, FloatArray end, FloatArray off, FloatArray trail) {
        int i = context.globalIdx;
        int flights = shape.get(FLIGHTS);
        float[] s = new float[Flight.STATE];
        float[] day = new float[Flight.DAY];
        float[] ask = new float[Flight.ASK];
        float[] n = new float[Pilot.COUNT];
        float[] in = new float[Brain.INPUTS];
        float[] one = new float[Brain.NEURONS];
        float[] two = new float[Brain.NEURONS];
        for (int k = 0; k < Flight.STATE; k++) {
            s[k] = start.get(k * flights + i);
        }
        for (int k = 0; k < Flight.DAY; k++) {
            day[k] = days.get(k * flights + i);
        }
        for (int k = 0; k < Pilot.COUNT; k++) {
            n[k] = numbers.get(k);
        }
        boolean neural = shape.get(BRAIN) == 1;
        int neurons = shape.get(NEURONS);
        int mine = from.get(i);
        float wide = spread.get(i);
        int every = shape.get(TRAIL);
        int steps = shape.get(STEPS);
        for (int step = 0; step < steps && s[Flight.END] == 0; step++) {
            if (step % Flight.THINK == 0) {
                if (neural) {
                    Craft.see(s, day, in);
                    Brain.think(brain, noise, neurons, mine, wide, in, one, two, ask);
                } else {
                    Craft.classic(s, day, n, ask);
                }
            }
            if (every > 0 && step % every == 0 && step / every < POINTS) {
                int point = 3 * (step / every) * flights + i;
                trail.set(point, s[Flight.X]);
                trail.set(point + flights, s[Flight.Y]);
                trail.set(point + 2 * flights, s[Flight.Z]);
            }
            Craft.step(s, day, ask);
            Craft.judge(s, day);
        }
        for (int k = 0; k < Flight.STATE; k++) {
            end.set(k * flights + i, s[k]);
        }
        off.set(i, Craft.off(s, day));
    }
    // end::kernel[]

    @Override
    public void close() {
        try {
            plan.close();
        } catch (TornadoExecutionPlanException e) {
            throw new IllegalStateException(e);
        }
    }
}

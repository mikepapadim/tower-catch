package demo.tower;

import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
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
    static final int SHAPE = 3;
    static final int POINTS = 128; // of a trail

    final int flights;
    final IntArray shape = new IntArray(SHAPE);
    final FloatArray start;
    final FloatArray days;
    final FloatArray end;
    final FloatArray off;
    final FloatArray trail;
    private final FloatArray numbers = new FloatArray(Pilot.COUNT);
    private final TornadoExecutionPlan plan;

    Fleet(int flights) {
        this.flights = flights;
        start = new FloatArray(Flight.STATE * flights);
        days = new FloatArray(Flight.DAY * flights);
        end = new FloatArray(Flight.STATE * flights);
        off = new FloatArray(flights);
        trail = new FloatArray(3 * POINTS * flights);
        shape.set(FLIGHTS, flights);
        shape.set(STEPS, 7500);
        shape.set(TRAIL, 0);
        for (int i = 0; i < Pilot.COUNT; i++) {
            numbers.set(i, Pilot.NUMBERS[i]);
        }
        var graph = new TaskGraph("fleet")
                .transferToDevice(DataTransferMode.FIRST_EXECUTION, numbers)
                .transferToDevice(DataTransferMode.EVERY_EXECUTION, shape, start, days)
                .task("classic", Fleet::classic, new KernelContext(), shape, numbers, start, days, end, off, trail)
                .transferToHost(DataTransferMode.EVERY_EXECUTION, end, off);
        var grid = new WorkerGrid1D(flights);
        grid.setLocalWork(64, 1, 1);
        plan = new TornadoExecutionPlan(graph.snapshot()).withGridScheduler(new GridScheduler("fleet.classic", grid));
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
        plan.execute();
    }

    float[] end(int i) {
        var state = new float[Flight.STATE];
        for (int k = 0; k < Flight.STATE; k++) {
            state[k] = end.get(k * flights + i);
        }
        return state;
    }

    // tag::kernel[]
    /** On the GPU: one whole flight with the pilot by hand. */
    static void classic(KernelContext context, IntArray shape, FloatArray numbers, FloatArray start, FloatArray days, FloatArray end, FloatArray off, FloatArray trail) {
        int i = context.globalIdx;
        int flights = shape.get(FLIGHTS);
        float[] s = new float[Flight.STATE];
        float[] day = new float[Flight.DAY];
        float[] ask = new float[Flight.ASK];
        float[] n = new float[Pilot.COUNT];
        for (int k = 0; k < Flight.STATE; k++) {
            s[k] = start.get(k * flights + i);
        }
        for (int k = 0; k < Flight.DAY; k++) {
            day[k] = days.get(k * flights + i);
        }
        for (int k = 0; k < Pilot.COUNT; k++) {
            n[k] = numbers.get(k);
        }
        int steps = shape.get(STEPS);
        for (int step = 0; step < steps && s[Flight.END] == 0; step++) {
            if (step % Flight.THINK == 0) {
                Pilot.classic(s, day, n, ask);
            }
            Flight.step(s, day, ask);
            Flight.judge(s, day);
        }
        for (int k = 0; k < Flight.STATE; k++) {
            end.set(k * flights + i, s[k]);
        }
        off.set(i, Flight.off(s, day));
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

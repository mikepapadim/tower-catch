package demo.tower;

import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.WorkerGrid2D;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.exceptions.TornadoExecutionPlanException;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** Takes the pictures. The stars go to the GPU once; for each picture only the view and the two stages do. */
final class Eye implements AutoCloseable {

    final int width;
    final int height;
    final FloatArray view = new FloatArray(Picture.VIEW);
    final FloatArray things = new FloatArray(Shapes.THINGS * Shapes.THING);
    final IntArray picture;
    private final TornadoExecutionPlan plan;

    Eye(Sky sky, int width, int height) {
        this.width = width;
        this.height = height;
        picture = new IntArray(width * height);
        view.init(0);
        things.init(0);
        var context = new KernelContext();
        var seen = new FloatArray(3 * width * height);
        int wide = width / 8;
        int high = height / 8;
        var small = new FloatArray(3 * wide * high);
        var glow = new FloatArray(3 * wide * high);
        var wider = new FloatArray(3 * wide * high);
        // tag::plan[]
        var graph = new TaskGraph("look")
                .transferToDevice(DataTransferMode.FIRST_EXECUTION, sky.stars, sky.first, sky.list, sky.milky, seen, small, glow, wider)
                .transferToDevice(DataTransferMode.EVERY_EXECUTION, view, things)
                .task("rays", Picture::rays, context, view, things, sky.stars, sky.first, sky.list, sky.milky, seen, width, height)
                .task("shrink", Picture::shrink, context, view, seen, small, width, height)
                .task("glow", Picture::spread, context, small, glow, 1, wide, high)
                .task("wider", Picture::spread, context, glow, wider, 4, wide, high)
                .task("print", Picture::print, context, view, seen, glow, wider, picture, width, height)
                .transferToHost(DataTransferMode.EVERY_EXECUTION, picture);
        // end::plan[]
        var grids = new GridScheduler();
        for (String task : new String[] {"rays", "print"}) {
            var screen = new WorkerGrid2D(width, height);
            screen.setLocalWork(8, 8, 1);
            grids.addWorkerGrid("look." + task, screen);
        }
        for (String task : new String[] {"shrink", "glow", "wider"}) {
            var cells = new WorkerGrid2D(wide, high);
            cells.setLocalWork(8, 6, 1);
            grids.addWorkerGrid("look." + task, cells);
        }
        plan = new TornadoExecutionPlan(graph.snapshot()).withGridScheduler(grids);
    }

    void look() {
        plan.execute();
    }

    String device() {
        return plan.getDevice(0).getPhysicalDevice().getDeviceName();
    }

    @Override
    public void close() {
        try {
            plan.close();
        } catch (TornadoExecutionPlanException e) {
            throw new IllegalStateException("could not release the GPU", e);
        }
    }
}

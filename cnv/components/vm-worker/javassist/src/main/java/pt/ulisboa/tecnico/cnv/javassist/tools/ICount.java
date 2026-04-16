package pt.ulisboa.tecnico.cnv.javassist.tools;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javassist.CannotCompileException;
import javassist.CtBehavior;

public class ICount extends CodeDumper {

    public static final Map<Long, Long> nblocks = new HashMap<>();
    public static final Map<Long, Long> nmethods = new HashMap<>();
    public static final Map<Long, Long> ninsts = new HashMap<>();

    public ICount(List<String> packageNameList, String writeDestination) {
        super(packageNameList, writeDestination);
    }

    public static void incBasicBlock(int position, int length) {
        long threadId = Thread.currentThread().getId();
        nblocks.put(threadId, nblocks.getOrDefault(threadId, 0L) + 1);
        ninsts.put(threadId, ninsts.getOrDefault(threadId, 0L) + length);
    }

    public static void resetCounters() {
        long threadId = Thread.currentThread().getId();
        nblocks.remove(threadId);
        nmethods.remove(threadId);
        ninsts.remove(threadId);
    }

    public static void incBehavior(String name) {
        long threadId = Thread.currentThread().getId();
        nmethods.put(threadId, nmethods.getOrDefault(threadId, 0L) + 1);
    }

    public static Map<Long, Long> getNBlocks() {
        return nblocks;
    }

    public static Map<Long, Long> getNMethods() {
        return nmethods;
    }

    public static Map<Long, Long> getNInsts() {
        return ninsts;
    }

    public static void printStatistics() {
        for (Map.Entry<Long, Long> entry : nmethods.entrySet()) {
            long threadId = entry.getKey();
            long methods = entry.getValue();
            long blocks = nblocks.getOrDefault(threadId, 0L);
            long instructions = ninsts.getOrDefault(threadId, 0L);

            System.out.println(String.format("[%s] Thread ID: %s, Number of executed methods: %s, Number of executed basic blocks: %s, Number of executed instructions: %s",
                    ICount.class.getSimpleName(), threadId, methods, blocks, instructions));
        }
    }

    @Override
    protected void transform(CtBehavior behavior) throws Exception {
        super.transform(behavior);
        behavior.insertAfter(String.format("%s.incBehavior(\"%s\");", ICount.class.getName(), behavior.getLongName()));

        if (behavior.getName().equals("main")) {
            behavior.insertAfter(String.format("%s.printStatistics();", ICount.class.getName()));
        }
    }

    @Override
    protected void transform(BasicBlock block) throws CannotCompileException {
        super.transform(block);
        block.behavior.insertAt(block.line, String.format("%s.incBasicBlock(%s, %s);", ICount.class.getName(), block.getPosition(), block.getLength()));
    }
}

package energy.readers;

import static java.lang.foreign.MemoryLayout.PathElement.groupElement;
import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_INT;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;

public final class AdaJoularReader implements EnergyReader {
    // struct joularcore_measurement { double value; int available; int unit; }
    private static final StructLayout MEASUREMENT = MemoryLayout.structLayout(
            JAVA_DOUBLE.withName("value"),
            JAVA_INT.withName("available"),
            JAVA_INT.withName("unit"));

    // struct joularcore_reading { joularcore_measurement cpu; joularcore_measurement gpu; }
    private static final StructLayout READING = MemoryLayout.structLayout(
            MEASUREMENT.withName("cpu"),
            MEASUREMENT.withName("gpu"));

    private static final long CPU_VALUE     = READING.byteOffset(groupElement("cpu"), groupElement("value"));
    private static final long CPU_AVAILABLE = READING.byteOffset(groupElement("cpu"), groupElement("available"));
    private static final long CPU_UNIT      = READING.byteOffset(groupElement("cpu"), groupElement("unit"));

    private final Arena arena = Arena.ofConfined();   // single thread, as the library requires
    private final MethodHandle open;
    private final MethodHandle read;
    private final MethodHandle close;
    private final MemorySegment reading;

    public AdaJoularReader(String libPath) {
        if (libPath == null) {
            throw new IllegalArgumentException("set -Djoularcore.lib=/path/to/libjoularcore.so");
        }
        Linker linker = Linker.nativeLinker();
        SymbolLookup lib = SymbolLookup.libraryLookup(Path.of(libPath), arena);
        open  = linker.downcallHandle(lib.find("joularcore_open").orElseThrow(),
                FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT));
        read  = linker.downcallHandle(lib.find("joularcore_read").orElseThrow(),
                FunctionDescriptor.ofVoid(ADDRESS));
        close = linker.downcallHandle(lib.find("joularcore_close").orElseThrow(),
                FunctionDescriptor.ofVoid());
        reading = arena.allocate(READING);
    }

    @Override
    public void open() throws Exception {
        try {
            open.invokeExact(1, 0);                    // cpu = yes, gpu = no
            read.invokeExact(reading);                 // baseline + availability check
        } catch (Throwable t) {
            throw new Exception("joularcore_open failed", t);
        }
        if (reading.get(JAVA_INT, CPU_AVAILABLE) != 1) {
            throw new Exception("Joular Core: CPU not available (permissions?)");
        }
        if (reading.get(JAVA_INT, CPU_UNIT) != 0) {
            throw new Exception("Joular Core: CPU reports watts, expected joules");
        }
    }

    @Override
    public double readJoules() throws Exception {
        try {
            read.invokeExact(reading);
        } catch (Throwable t) {
            throw new Exception("joularcore_read failed", t);
        }
        return reading.get(JAVA_DOUBLE, CPU_VALUE);    // joules since previous read
    }

    @Override
    public void close() {
        try {
            close.invokeExact();
        } catch (Throwable ignored) {
        } finally {
            arena.close();
        }
    }
}
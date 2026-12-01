package energy.sampler;

import energy.readers.AdaJoularReader;
import energy.readers.EnergyReader;
import energy.readers.JavaRaplReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.locks.LockSupport;

public final class Sampler {
    public static void main(String[] args) throws Exception {
        if (args.length != 4) {
            System.err.println("usage: Sampler <reader> <intervalMs> <durationS> <out.csv>");
            System.exit(1);
        }
        long intervalNs = (long) (Double.parseDouble(args[1]) * 1_000_000L);
        long durationNs = Long.parseLong(args[2]) * 1_000_000_000L;
        Path out = Path.of(args[3]);

        int n = (int) (durationNs / intervalNs);
        long[] t = new long[n];      // preallocated: no I/O or allocation while sampling
        double[] j = new double[n];

        try (EnergyReader reader = create(args[0])) {
            reader.open();
            long next = System.nanoTime();
            for (int i = 0; i < n; i++) {
                next += intervalNs;                          // fixed schedule, no drift
                long wait;
                while ((wait = next - System.nanoTime()) > 0) LockSupport.parkNanos(wait);
                t[i] = System.nanoTime();
                j[i] = reader.readJoules();
            }
        }

        Files.createDirectories(out.toAbsolutePath().getParent());
        try (var w = Files.newBufferedWriter(out)) {
            w.write("t_ns,joules\n");
            for (int i = 0; i < n; i++) w.write(t[i] + "," + j[i] + "\n");
        }
    }

    private static EnergyReader create(String name) {
        return switch (name) {
            case "java" -> new JavaRaplReader();
            case "ada" -> new AdaJoularReader(System.getProperty("joularcore.lib"));
            default -> throw new IllegalArgumentException("unknown reader: " + name);
        };
    }
}
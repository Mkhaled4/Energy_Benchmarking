package energy.readers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class JavaRaplReader implements EnergyReader {
    private static final String POWERCAP = "/sys/class/powercap/intel-rapl:";
    private static final int MAX_DOMAINS = 16;

    private static final class Domain {
        final Path energyFile;
        final long wrapAt;
        long last;
        Domain(Path energyFile, long wrapAt, long last) {
            this.energyFile = energyFile;
            this.wrapAt = wrapAt;
            this.last = last;
        }
    }

    private final List<Domain> domains = new ArrayList<>();

    @Override
    public void open() throws IOException {
        domains.clear();
        for (int i = 0; i < MAX_DOMAINS; i++) {
            Path dir = Path.of(POWERCAP + i);
            Path name = dir.resolve("name");
            if (!Files.exists(name)) continue;
            if (!Files.readString(name).trim().startsWith("package")) continue; // same as Ada

            Path energy = dir.resolve("energy_uj");
            long last = readLong(energy);
            long wrapAt = readLong(dir.resolve("max_energy_range_uj"));
            if (last > 0 && wrapAt > 0) {                                      // same filter as Ada
                domains.add(new Domain(energy, wrapAt, last));
            }
        }
        if (domains.isEmpty()) throw new IOException("No RAPL package domains found (permissions?)");
    }

    @Override
    public double readJoules() throws IOException {
        double joules = 0.0;
        for (Domain d : domains) {
            long now = readLong(d.energyFile);
            long delta = now - d.last;
            if (delta < 0) delta += d.wrapAt;   // counter wrapped
            if (delta < 0) delta = 0;           // wrap point unknown -> 0, like Ada
            d.last = now;
            joules += delta / 1_000_000.0;      // µJ -> J
        }
        return joules;
    }

    @Override
    public void close() {
        domains.clear();
    }

    private static long readLong(Path p) throws IOException {
        return Long.parseLong(Files.readString(p).trim()); // reopens each time, like Ada
    }
}
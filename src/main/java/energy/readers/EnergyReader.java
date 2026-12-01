package energy.readers;

public interface EnergyReader extends AutoCloseable {
    void open() throws Exception;
    /** Joules consumed since the previous read (summed over all CPU packages). */
    double readJoules() throws Exception;
    @Override void close();
}
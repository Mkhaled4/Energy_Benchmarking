#define _GNU_SOURCE
#include <stdio.h>
#include <stdlib.h>
#include <stdint.h>
#include <time.h>
#include <fcntl.h>
#include <unistd.h>
#include <errno.h>
#include <sys/prctl.h>

#define RAPL_FILE  "/sys/class/powercap/intel-rapl:0/energy_uj"
#define RAPL_RANGE "/sys/class/powercap/intel-rapl:0/max_energy_range_uj"

static int rapl_fd = -1;
static int64_t wrap_at = 0;

typedef struct {
    int64_t time_ns;   // absolute CLOCK_MONOTONIC, comparable with Java's System.nanoTime()
    double  joules;    // energy since the previous stored sample
} sample_t;

static inline struct timespec get_time_stamp(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts;
}

static inline int64_t to_ns(struct timespec ts) {
    return (int64_t)ts.tv_sec * 1000000000LL + ts.tv_nsec;
}

static inline int64_t diff_ns(struct timespec a, struct timespec b) {
    return to_ns(a) - to_ns(b);
}

static inline void add_ns(struct timespec *ts, int64_t ns) {
    ts->tv_sec  += ns / 1000000000LL;
    ts->tv_nsec += ns % 1000000000LL;
    if (ts->tv_nsec >= 1000000000L) {
        ts->tv_nsec -= 1000000000L;
        ts->tv_sec++;
    }
}

int open_file(void) {
    rapl_fd = open(RAPL_FILE, O_RDONLY);
    if (rapl_fd < 0) {
        perror("open energy_uj (run enable-rapl.sh)");
        return -1;
    }
    FILE *r = fopen(RAPL_RANGE, "r");           // wrap point, like Ada's Wrap_At
    if (r == NULL || fscanf(r, "%lld", (long long *)&wrap_at) != 1) wrap_at = 0;
    if (r) fclose(r);
    return 0;
}

int64_t read_cpu_file(void) {
    char buf[32];
    ssize_t n = pread(rapl_fd, buf, sizeof(buf) - 1, 0);
    if (n <= 0) {
        perror("pread energy_uj");
        return -1;
    }
    buf[n] = '\0';
    return (int64_t)strtoull(buf, NULL, 10);
}

void reader_close(void) {
    if (rapl_fd >= 0) {
        close(rapl_fd);
        rapl_fd = -1;
    }
}

int write_csv(const char *path, const sample_t *samples, size_t count) {
    FILE *f = fopen(path, "w");
    if (f == NULL) {
        perror("fopen csv");
        return -1;
    }
    fprintf(f, "t_ns,joules\n");
    for (size_t i = 0; i < count; i++)
        fprintf(f, "%lld,%.17g\n", (long long)samples[i].time_ns, samples[i].joules);
    fclose(f);
    return 0;
}

int main(int argc, char **argv) {
    if (argc != 4) {
        fprintf(stderr, "usage: %s <intervalMs> <durationS> <out.csv>\n", argv[0]);
        return 1;
    }
    int64_t period_ns   = (int64_t)(atof(argv[1]) * 1e6);   // 0.25 -> 250 µs
    int64_t duration_ns = (int64_t)(atof(argv[2]) * 1e9);
    const char *out     = argv[3];
    if (period_ns <= 0 || duration_ns <= 0) {
        fprintf(stderr, "interval and duration must be > 0\n");
        return 1;
    }

    size_t max_samples = (size_t)(duration_ns / period_ns) + 2;
    sample_t *samples = malloc(max_samples * sizeof *samples);
    if (samples == NULL) {
        perror("malloc");
        return 1;
    }

    if (open_file() < 0) {
        free(samples);
        return 1;
    }

    prctl(PR_SET_TIMERSLACK, 1UL);   // ask the kernel to wake us close to the deadline

    int64_t last = read_cpu_file();  // baseline, so the first delta is correct
    if (last < 0) {
        reader_close();
        free(samples);
        return 1;
    }

    struct timespec start = get_time_stamp();
    struct timespec end = start;
    add_ns(&end, duration_ns);

    struct timespec next = start;
    struct timespec now = start;
    size_t i = 0;
    size_t reads = 0;

    while (i < max_samples && diff_ns(end, now) > 0) {
        int64_t e = read_cpu_file();
        now = get_time_stamp();
        if (e < 0) break;
        reads++;

        if (e != last) {                              // counter updated: keep it
            int64_t delta = e - last;
            if (delta < 0) delta += wrap_at;          // counter wrapped
            if (delta < 0) delta = 0;                 // wrap point unknown -> 0, like Ada
            samples[i].time_ns = to_ns(now);
            samples[i].joules  = delta / 1e6;         // µJ -> J
            i++;
            last = e;
        }

        add_ns(&next, period_ns);
        while (clock_nanosleep(CLOCK_MONOTONIC, TIMER_ABSTIME, &next, NULL) == EINTR)
            ;
    }

    if (i == max_samples)
        fprintf(stderr, "warning: buffer full, stopped early\n");

    printf("c: %zu reads, %zu distinct energy values in %.3f s\n",
           reads, i, diff_ns(now, start) / 1e9);

    int rc = write_csv(out, samples, i);
    reader_close();
    free(samples);
    return rc == 0 ? 0 : 1;
}

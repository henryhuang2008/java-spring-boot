import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A closed-loop HTTP/1.1 load generator. Each virtual client worker has one request
 * in flight. Client implementation and connection reuse stay the same for all server modes.
 */
public class HttpLoadBenchmark {
    private record WorkerResult(List<Long> latencies, long errors) {}
    private record Result(long successes, long errors, double seconds, double p50, double p95, double p99) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 4) {
            throw new IllegalArgumentException("Usage: HttpLoadBenchmark URL concurrency warmupSeconds measurementSeconds");
        }
        String token = System.getenv("BENCHMARK_TOKEN");
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("BENCHMARK_TOKEN is required");
        }

        URI url = URI.create(args[0]);
        int concurrency = Integer.parseInt(args[1]);
        int warmup = Integer.parseInt(args[2]);
        int measurement = Integer.parseInt(args[3]);
        if (concurrency < 1 || warmup < 1 || measurement < 1) {
            throw new IllegalArgumentException("Concurrency and durations must be positive");
        }
        try (HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .proxy(HttpClient.Builder.NO_PROXY)
                .build()) {
            HttpRequest request = HttpRequest.newBuilder(url)
                    .header("Authorization", "Bearer " + token)
                    .timeout(Duration.ofSeconds(30))
                    .GET().build();

            Result warmed = measure(client, request, concurrency, warmup);
            if (warmed.errors() > 0 || warmed.successes() == 0) {
                throw new IllegalStateException("Warm-up failed: " + warmed.errors() + " errors");
            }
            Result result = measure(client, request, concurrency, measurement);
            System.out.printf(Locale.ROOT, "%d,%d,%.3f,%.2f,%.2f,%.2f,%.2f%n",
                    result.successes(), result.errors(), result.seconds(),
                    result.successes() / result.seconds(), result.p50(), result.p95(), result.p99());
        }
    }

    private static Result measure(HttpClient client, HttpRequest request, int concurrency, int seconds)
            throws Exception {
        CountDownLatch ready = new CountDownLatch(concurrency);
        CountDownLatch begin = new CountDownLatch(1);
        AtomicLong deadline = new AtomicLong();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<WorkerResult>> futures = new ArrayList<>();
            for (int i = 0; i < concurrency; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    begin.await();
                    List<Long> latencies = new ArrayList<>();
                    long errors = 0;
                    while (System.nanoTime() < deadline.get()) {
                        long start = System.nanoTime();
                        try {
                            var response = client.send(request, HttpResponse.BodyHandlers.discarding());
                            if (response.statusCode() == 200) {
                                latencies.add(System.nanoTime() - start);
                            } else {
                                errors++;
                            }
                        } catch (java.io.IOException exception) {
                            errors++;
                        }
                    }
                    return new WorkerResult(latencies, errors);
                }));
            }

            ready.await();
            long start = System.nanoTime();
            deadline.set(start + Duration.ofSeconds(seconds).toNanos());
            begin.countDown();
            List<Long> latencies = new ArrayList<>();
            long errors = 0;
            for (Future<WorkerResult> future : futures) {
                WorkerResult worker = future.get();
                latencies.addAll(worker.latencies());
                errors += worker.errors();
            }
            double elapsed = (System.nanoTime() - start) / 1_000_000_000.0;
            latencies.sort(Long::compareTo);
            return new Result(latencies.size(), errors, elapsed, percentile(latencies, 0.50),
                    percentile(latencies, 0.95), percentile(latencies, 0.99));
        }
    }

    private static double percentile(List<Long> sorted, double percentile) {
        if (sorted.isEmpty()) {
            return Double.NaN;
        }
        int index = (int) Math.ceil(sorted.size() * percentile) - 1;
        return sorted.get(index) / 1_000_000.0;
    }
}

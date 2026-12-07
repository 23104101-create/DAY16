
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class ServerLogAnalytics {

    // LogEntry record
    record LogEntry(
            LocalDateTime timestamp,
            String service,
            String level,
            double responseTimeMs,
            String message) {
    }

    public static void main(String[] args) {

        Path logPath = args.length > 0
                ? Path.of(args[0])
                : Path.of("sample.log");

        try {
            analyseLogFile(logPath);
            runPerformanceComparison();

        } catch (IOException e) {
            System.out.println("File error: " + e.getMessage());
        }
    }

    // TASK 1: Read and parse log file
    private static void analyseLogFile(Path logPath)
            throws IOException {

        System.out.println("===== SERVER LOG ANALYTICS =====");

        long malformedCount;

        try (Stream<String> lines = Files.lines(logPath)) {

            malformedCount = lines
                    .filter(line -> parseLine(line).isEmpty())
                    .count();
        }

        List<LogEntry> entries;

        try (Stream<String> lines = Files.lines(logPath)) {

            entries = lines
                    .flatMap(line -> parseLine(line).stream())
                    .toList();
        }

        System.out.println("Valid entries: " + entries.size());
        System.out.println("Malformed entries: " + malformedCount);


        // TASK 2: First 10 distinct error messages

        System.out.println("\nFirst 10 distinct error messages:");

        try (Stream<String> lines = Files.lines(logPath)) {

            lines.flatMap(line -> parseLine(line).stream())

                    .filter(entry ->
                            entry.level().equalsIgnoreCase("ERROR"))

                    .map(LogEntry::message)

                    .flatMap(message -> Stream.of(message))

                    .distinct()

                    .sorted()

                    .limit(10)

                    .forEach(System.out::println);
        }


        // TASK 3: Errors per hour using groupingBy and counting

        Map<LocalDateTime, Long> errorsPerHour =
                entries.stream()

                        .filter(entry ->
                                entry.level().equalsIgnoreCase("ERROR"))

                        .collect(Collectors.groupingBy(

                                entry -> entry.timestamp()
                                        .truncatedTo(ChronoUnit.HOURS),

                                TreeMap::new,

                                Collectors.counting()
                        ));

        System.out.println("\nErrors per hour:");

        errorsPerHour.forEach((hour, count) ->
                System.out.println(hour + " -> " + count));


        // Average response time per service

        Map<String, Double> averageResponse =
                entries.stream()

                        .collect(Collectors.groupingBy(

                                LogEntry::service,

                                TreeMap::new,

                                Collectors.averagingDouble(
                                        LogEntry::responseTimeMs)
                        ));

        System.out.println("\nAverage response time per service:");

        averageResponse.forEach((service, average) ->
                System.out.printf("%s -> %.2f ms%n",
                        service, average));


        // TASK 4: Maximum response time using reduce()

        OptionalDouble maximumUsingReduce =
                entries.stream()

                        .mapToDouble(LogEntry::responseTimeMs)

                        .reduce(Math::max);

        // Maximum response time using max()

        OptionalDouble maximumUsingMax =
                entries.stream()

                        .mapToDouble(LogEntry::responseTimeMs)

                        .max();

        System.out.println("\nMaximum using reduce(): "
                + maximumUsingReduce.orElse(0));

        System.out.println("Maximum using max(): "
                + maximumUsingMax.orElse(0));


        // joining() to print service list

        String serviceList =
                entries.stream()

                        .map(LogEntry::service)

                        .distinct()

                        .sorted()

                        .collect(Collectors.joining(", "));

        System.out.println("Services: " + serviceList);
    }


    // Parse each log line safely

    private static Optional<LogEntry> parseLine(String line) {

        try {

            String[] fields = line.split("\\|", 5);

            if (fields.length != 5) {
                return Optional.empty();
            }

            LocalDateTime timestamp =
                    LocalDateTime.parse(fields[0].trim());

            String service = fields[1].trim();

            String level = fields[2].trim();

            double responseTime =
                    Double.parseDouble(fields[3].trim());

            String message = fields[4].trim();

            if (service.isEmpty()
                    || level.isEmpty()
                    || message.isEmpty()
                    || responseTime < 0) {

                return Optional.empty();
            }

            return Optional.of(new LogEntry(
                    timestamp,
                    service,
                    level,
                    responseTime,
                    message
            ));

        } catch (RuntimeException e) {

            return Optional.empty();
        }
    }


    // TASK 5: Performance comparison

    private static void runPerformanceComparison()
            throws IOException {

        Path benchmarkFile =
                Path.of("benchmark-100000.log");

        createBenchmarkFile(benchmarkFile, 100000);

        System.out.println("\n===== PERFORMANCE COMPARISON =====");

        long start = System.nanoTime();

        long loopCount =
                countErrorsWithLoop(benchmarkFile);

        long loopTime = System.nanoTime() - start;


        start = System.nanoTime();

        long streamCount =
                countErrorsWithStream(benchmarkFile, false);

        long streamTime = System.nanoTime() - start;


        start = System.nanoTime();

        long parallelCount =
                countErrorsWithStream(benchmarkFile, true);

        long parallelTime = System.nanoTime() - start;


        System.out.println("Loop count: " + loopCount);

        System.out.println("Stream count: " + streamCount);

        System.out.println("Parallel count: " + parallelCount);

        System.out.printf("Loop time: %.2f ms%n",
                loopTime / 1_000_000.0);

        System.out.printf("Stream time: %.2f ms%n",
                streamTime / 1_000_000.0);

        System.out.printf("Parallel time: %.2f ms%n",
                parallelTime / 1_000_000.0);

        System.out.println("All three counts should match.");

        Files.deleteIfExists(benchmarkFile);
    }


    // Generate 100000 sample log records

    private static void createBenchmarkFile(
            Path path, int numberOfLines) throws IOException {

        List<String> data = new ArrayList<>();

        for (int i = 0; i < numberOfLines; i++) {

            String level = (i % 5 == 0)
                    ? "ERROR" : "INFO";

            data.add(
                    "2026-12-07T09:00:00|Service"
                            + (i % 4)
                            + "|" + level
                            + "|" + (100 + (i % 900))
                            + "|Generated message "
                            + (i % 20)
            );
        }

        Files.write(path, data);
    }


    // Loop version

    private static long countErrorsWithLoop(Path path)
            throws IOException {

        long count = 0;

        for (String line : Files.readAllLines(path)) {

            Optional<LogEntry> entry = parseLine(line);

            if (entry.isPresent()
                    && entry.get().level()
                    .equalsIgnoreCase("ERROR")) {

                count++;
            }
        }

        return count;
    }


    // Stream and Parallel Stream version

    private static long countErrorsWithStream(
            Path path, boolean parallel) throws IOException {

        try (Stream<String> source = Files.lines(path)) {

            Stream<String> lines =
                    parallel ? source.parallel() : source;

            return lines

                    .map(ServerLogAnalytics::parseLine)

                    .flatMap(Optional::stream)

                    .filter(entry ->
                            entry.level().equalsIgnoreCase("ERROR"))

                    .count();
        }
    }
}

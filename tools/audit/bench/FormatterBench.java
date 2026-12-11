// Доказательство для §13 / чанк C7: сколько стоит сконструировать DateTimeFormatter.
//
// Рендер чата до C7 звал ChatMessage.timestamp(...) на каждую видимую первую строку
// каждый кадр, а тот метод каждый раз делал DateTimeFormatter.ofPattern(...). Этот
// замер измеряет ровно одну спорную операцию — стоимость конструирования форматтера,
// — на той же JVM, на которой собирается клиент. Никаких игровых чисел тут нет и быть
// не может: это микрозамер чистой JDK-операции, а не benchmark клиента.
//
// Запуск: java tools/audit/bench/FormatterBench.java
public final class FormatterBench {

    private static final int WARMUP = 200_000;
    private static final int ROUNDS = 2_000_000;

    public static void main(String[] args) {
        java.time.LocalTime now = java.time.LocalTime.of(14, 3, 27);

        long constructOnly = measure("ofPattern(\"HH:mm\") конструирование", ROUNDS,
                i -> java.time.format.DateTimeFormatter.ofPattern("HH:mm").hashCode());
        long cachedFormat = measure("format уже готовым форматтером", ROUNDS,
                i -> CACHED.format(now));
        long patternFormat = measure("ofPattern(...).format(...) — как в прежнем коде", ROUNDS,
                i -> java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(now));

        System.out.printf("JVM: %s%n", System.getProperty("java.version"));
        System.out.printf("конструирование форматтера:      %,d нс/оп%n", constructOnly);
        System.out.printf("format готовым форматтером:      %,d нс/оп%n", cachedFormat);
        System.out.printf("ofPattern + format (прежний путь): %,d нс/оп%n", patternFormat);
    }

    private static final java.time.format.DateTimeFormatter CACHED =
            java.time.format.DateTimeFormatter.ofPattern("HH:mm");

    private interface Body {
        Object run(int iteration);
    }

    private static long measure(String label, int rounds, Body body) {
        long sink = 0;
        for (int i = 0; i < WARMUP; i++) sink += hash(body, i);
        long best = Long.MAX_VALUE;
        for (int attempt = 0; attempt < 3; attempt++) {
            long start = System.nanoTime();
            for (int i = 0; i < rounds; i++) sink += hash(body, i);
            long elapsed = System.nanoTime() - start;
            best = Math.min(best, elapsed / rounds);
        }
        if (sink == 42) System.out.println(label);   // не дать JIT выбросить цикл
        return best;
    }

    private static int hash(Body body, int i) {
        Object r = body.run(i);
        return r == null ? 0 : System.identityHashCode(r) & 1;
    }
}

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;

/** Run with: java exercises/stage0/JavaFoundations.java */
public class JavaFoundations {
    record Expense(long id, String category, BigDecimal amount, LocalDate date) {
        Expense {
            Objects.requireNonNull(category);
            Objects.requireNonNull(amount);
            Objects.requireNonNull(date);
            if (category.isBlank() || amount.signum() <= 0) {
                throw new IllegalArgumentException("Category and amount must be valid");
            }
        }
    }

    static <T> Optional<T> findById(Collection<T> items, long id, ToLongFunction<T> idOf) {
        return items.stream().filter(item -> idOf.applyAsLong(item) == id).findFirst();
    }

    static BigDecimal totalForMonth(Collection<Expense> expenses, YearMonth month) {
        return expenses.stream()
                .filter(expense -> YearMonth.from(expense.date()).equals(month))
                .map(Expense::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public static void main(String[] args) {
        List<Expense> expenses = List.of(
                new Expense(1, "Food", new BigDecimal("12.40"), LocalDate.of(2026, 12, 21)),
                new Expense(2, "Food", new BigDecimal("3.10"), LocalDate.of(2026, 12, 22)),
                new Expense(3, "Travel", new BigDecimal("8.00"), LocalDate.of(2027, 1, 1)));

        BigDecimal decemberTotal = totalForMonth(expenses, YearMonth.of(2026, 12));
        if (decemberTotal.compareTo(new BigDecimal("15.50")) != 0) {
            throw new AssertionError("Incorrect December total: " + decemberTotal);
        }

        Map<String, BigDecimal> totalsByCategory = expenses.stream().collect(Collectors.groupingBy(
                Expense::category,
                Collectors.reducing(BigDecimal.ZERO, Expense::amount, BigDecimal::add)));

        Expense selected = findById(expenses, 2, Expense::id)
                .orElseThrow(() -> new IllegalArgumentException("Expense not found"));
        Object value = selected;
        if (value instanceof Expense expense) {
            System.out.println("Selected: " + expense.category() + " " + expense.amount());
        }

        System.out.println("December total: " + decemberTotal);
        System.out.println("Totals by category: " + totalsByCategory);
        System.out.println("Recorded at: " + Instant.parse("2026-12-22T00:00:00Z"));
    }
}

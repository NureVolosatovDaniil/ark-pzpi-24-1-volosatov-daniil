package ua.nure.leaktrack.service;

import jakarta.persistence.criteria.Path;
import java.time.Instant;
import java.util.Collection;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import ua.nure.leaktrack.exception.ApiException;

public final class QueryFilters {
    private QueryFilters() { }
    private static Path<?> path(Path<?> root, String name) {
        for (String part : name.split("\\.")) root = root.get(part);
        return root;
    }
    public static <T> Specification<T> all() { return (r, q, b) -> b.conjunction(); }
    public static <T> Specification<T> eq(String name, Object value) {
        return (r, q, b) -> value == null ? b.conjunction() : b.equal(path(r, name), value);
    }
    public static <T> Specification<T> in(String name, Collection<?> values) {
        return (r, q, b) -> path(r, name).in(values);
    }
    public static <T> Specification<T> range(String name, Instant from, Instant to) {
        if (from != null && to != null && !from.isBefore(to)) throw ApiException.invalid("INVALID_TIME_RANGE");
        return (r, q, b) -> b.and(from == null ? b.conjunction()
                : b.greaterThanOrEqualTo(path(r, name).as(Instant.class), from),
                to == null ? b.conjunction() : b.lessThan(path(r, name).as(Instant.class), to));
    }
    public static PageRequest page(int page, int size, String field, String id, boolean newest) {
        if (page < 0 || size < 1 || size > 100) throw ApiException.invalid("INVALID_PAGINATION");
        return PageRequest.of(page, size, Sort.by(newest ? Sort.Direction.DESC : Sort.Direction.ASC, field)
                .and(Sort.by(id)));
    }
}
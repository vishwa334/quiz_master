package com.project.quizmasterbackend.reports;

import java.util.ArrayList;
import java.util.List;

/** A tiny WHERE builder: conditions joined with AND, their positional parameters kept in the same order. Values never enter the SQL text. */
final class Sql {

    private final List<String> conditions = new ArrayList<>();
    private final List<Object> args = new ArrayList<>();

    Sql and(String condition, Object... params) {
        conditions.add(condition);
        for (Object p : params) args.add(p);
        return this;
    }

    /** "col in (?, ?, ?)" for a non-empty collection, "false" for an empty one. */
    Sql in(String column, java.util.Collection<?> values) {
        if (values.isEmpty()) return and("false");
        String marks = String.join(", ", java.util.Collections.nCopies(values.size(), "?"));
        return and(column + " in (" + marks + ")", values.toArray());
    }

    String where() {
        return conditions.isEmpty() ? "true" : String.join(" and ", conditions);
    }

    List<Object> args() {
        return args;
    }
}

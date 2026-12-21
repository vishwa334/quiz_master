package com.project.quizmasterbackend.reports;

import java.util.List;
import java.util.Set;

/**
 * One report: its columns, who may run it, which filters it uses, and how to build its query. A query returns one row per report row,
 * newest key first; the first selected column is the row key (the cursor), the others are the report columns in order.
 */
public record ReportDef(String key, String title, String description, List<ReportColumn> columns, Set<ReportScope.Kind> allowed,
                        Set<String> filters, Set<String> statuses, QueryBuilder builder) {

    /** Builds the query of one request. Implementations must apply the scope first and never read the scope from the filters. */
    @FunctionalInterface
    public interface QueryBuilder {
        Built build(ReportScope scope, ReportFilters filters);
    }

    /**
     * How a grouped report finds the keys of one page before adding anything up (see {@link Built#pageSql}).
     *
     * @param expr  the key as the cheap query sees it (it must have the same values as the report key)
     * @param from  only the tables the where condition needs (no tables that are there to show names)
     * @param table null: the keys are the distinct values of {@code expr} among the matching rows, found with one hash aggregate (best
     *              when the scope is narrow). A table name without {@code link} (for example "department"): the keys are the rows of that
     *              table (alias k, column id) that have at least one matching row, checked one by one in key order and stopped early.
     *              A table with {@code link}: the table is the driver of the check (for example "quizzes q"): each of its rows is tested
     *              for one matching row, and the distinct {@code expr} of the rows that pass are the keys (best when the driver table is
     *              small and the matching rows are many, as for a platform-wide report)
     * @param link  the join condition between the driver table and {@code from}, or null
     */
    public record KeyPage(String expr, String from, String table, String link) {
        public KeyPage(String expr, String from, String table) {
            this(expr, from, table, null);
        }
    }

    /**
     * @param keyExpr the row key (a unique number per row: used for paging)
     * @param select  the columns after the key
     * @param from    FROM clause without the word FROM
     * @param where   WHERE condition (always present)
     * @param groupBy GROUP BY list or null
     * @param keyPage how a grouped report finds the keys of a page; null uses the plain form (the same query once for the keys)
     */
    public record Built(String keyExpr, String select, String from, String where, String groupBy, List<Object> args, KeyPage keyPage) {

        public Built(String keyExpr, String select, String from, String where, String groupBy, List<Object> args) {
            this(keyExpr, select, from, where, groupBy, args, null);
        }

        /**
         * One page: rows with a key below the cursor, newest first, at most limit of them. A grouped report first picks the keys of the
         * page and then adds up only those groups, so a page of a report over millions of attempts does not add up every attempt of the
         * platform (a plain "group by, order by key, limit" makes the database add up everything first). Arguments: {@link #pageArgs}.
         */
        String pageSql(boolean withCursor) {
            if (groupBy == null) {
                return "select " + keyExpr + " as _key, " + select + " from " + from + " where " + where
                        + (withCursor ? " and " + keyExpr + " < ?" : "")
                        + " order by _key desc limit ?";
            }
            return "select " + keyExpr + " as _key, " + select + " from " + from + " where " + where
                    + " and " + keyExpr + " in (" + keySql(withCursor) + ")"
                    + " group by " + groupBy + " order by _key desc limit ?";
        }

        /** The query that returns the (at most limit) keys of the page, newest first. */
        private String keySql(boolean withCursor) {
            KeyPage k = keyPage;
            if (k == null) {
                return "select " + keyExpr + " from " + from + " where " + where + (withCursor ? " and " + keyExpr + " < ?" : "")
                        + " group by " + keyExpr + " order by " + keyExpr + " desc limit ?";
            }
            if (k.link() != null) {
                return "select " + k.expr() + " from " + k.table() + " where exists (select 1 from " + k.from() + " where " + k.link() + " and " + where + ")"
                        + (withCursor ? " and " + k.expr() + " < ?" : "") + " group by " + k.expr() + " order by " + k.expr() + " desc limit ?";
            }
            if (k.table() == null) {
                return "with k as materialized (select " + k.expr() + " as v from " + k.from() + " where " + where
                        + (withCursor ? " and " + k.expr() + " < ?" : "") + " group by " + k.expr() + ") select v from k order by v desc limit ?";
            }
            return "select k.id from " + k.table() + " k where exists (select 1 from " + k.from() + " where " + where + " and " + k.expr() + " = k.id)"
                    + (withCursor ? " and k.id < ?" : "") + " order by k.id desc limit ?";
        }

        /** The arguments of {@link #pageSql}, in the order its question marks appear. */
        List<Object> pageArgs(Long cursor, int limit) {
            List<Object> out = new java.util.ArrayList<>(args);
            if (groupBy != null) out.addAll(args);
            if (cursor != null) out.add(cursor);
            if (groupBy != null) out.add(limit);
            out.add(limit);
            return out;
        }

        /** Counts the rows, but reads at most cap of them. */
        String countSql() {
            if (groupBy != null && keyPage != null) {
                KeyPage k = keyPage;
                if (k.link() != null) {
                    return "select count(*) from (select " + k.expr() + " from " + k.table() + " where exists (select 1 from " + k.from() + " where " + k.link()
                            + " and " + where + ") group by " + k.expr() + " limit ?) c";
                }
                if (k.table() == null) {
                    return "select count(*) from (select " + k.expr() + " from " + k.from() + " where " + where + " group by " + k.expr() + " limit ?) c";
                }
                return "select count(*) from (select 1 from " + k.table() + " k where exists (select 1 from " + k.from() + " where " + where
                        + " and " + k.expr() + " = k.id) limit ?) c";
            }
            return "select count(*) from (select 1 from " + from + " where " + where
                    + (groupBy == null ? "" : " group by " + groupBy) + " limit ?) c";
        }
    }

    public boolean usesFilter(String name) {
        return filters.contains(name);
    }
}

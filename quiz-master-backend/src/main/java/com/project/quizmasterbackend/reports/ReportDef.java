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
     * @param keyExpr the row key (a unique number per row: used for paging)
     * @param select  the columns after the key
     * @param from    FROM clause without the word FROM
     * @param where   WHERE condition (always present)
     * @param groupBy GROUP BY list or null
     */
    public record Built(String keyExpr, String select, String from, String where, String groupBy, List<Object> args) {

        /** One page: rows with a key below the cursor, newest first, at most limit of them. */
        String pageSql(boolean withCursor) {
            return "select " + keyExpr + " as _key, " + select + " from " + from + " where " + where
                    + (withCursor ? " and " + keyExpr + " < ?" : "")
                    + (groupBy == null ? "" : " group by " + groupBy)
                    + " order by _key desc limit ?";
        }

        /** Counts the rows, but reads at most cap of them. */
        String countSql() {
            return "select count(*) from (select 1 from " + from + " where " + where
                    + (groupBy == null ? "" : " group by " + groupBy) + " limit ?) c";
        }
    }

    public boolean usesFilter(String name) {
        return filters.contains(name);
    }
}

package com.apirat.shop.support.persistence;

import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.Set;

/** Failures that say nothing about the request or the event: the same thing can work a moment later. */
public final class DatabaseFailure {

    /** Waited too long for a row or for the result, or was the one to give way in a deadlock. */
    private static final Set<String> BUSY = Set.of("55P03", "57014", "40P01", "40001");

    private DatabaseFailure() {}

    /** PostgreSQL cannot be reached, is starting or ending, or has no connection left. */
    public static boolean isUnreachable(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            // The pool had no connection to give in time
            if (cause instanceof SQLTransientConnectionException) {
                return true;
            }
            String state = stateOf(cause);
            if (state.startsWith("08") || state.startsWith("57P") || state.equals("53300")) {
                return true;
            }
        }
        return false;
    }

    public static boolean isTemporary(Throwable failure) {
        if (isUnreachable(failure)) {
            return true;
        }
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (BUSY.contains(stateOf(cause))) {
                return true;
            }
        }
        return false;
    }

    private static String stateOf(Throwable cause) {
        return cause instanceof SQLException sql && sql.getSQLState() != null ? sql.getSQLState() : "";
    }
}

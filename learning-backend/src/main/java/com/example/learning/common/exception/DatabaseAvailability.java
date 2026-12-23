package com.example.learning.common.exception;

import org.springframework.jdbc.CannotGetJdbcConnectionException;

import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientConnectionException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Recognizes connection outages even when MyBatis wraps the JDBC exception. */
public final class DatabaseAvailability {
    private DatabaseAvailability() {
    }

    public static boolean isConnectionUnavailable(Throwable failure) {
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable cause = failure; cause != null && visited.add(cause); cause = cause.getCause()) {
            if (cause instanceof CannotGetJdbcConnectionException
                || cause instanceof SQLTransientConnectionException
                || cause instanceof SQLNonTransientConnectionException
                || cause instanceof SQLRecoverableException) {
                return true;
            }
            if (cause instanceof SQLException sql) {
                String state = sql.getSQLState();
                // SQL connection errors and PostgreSQL shutdown/cannot-connect states.
                if (state != null && (state.startsWith("08") || Set.of("57P01", "57P02", "57P03").contains(state))) {
                    return true;
                }
            }
        }
        return false;
    }
}

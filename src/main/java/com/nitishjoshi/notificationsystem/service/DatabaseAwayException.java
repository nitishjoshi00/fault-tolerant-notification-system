package com.nitishjoshi.notificationsystem.service;

import org.springframework.dao.DataAccessResourceFailureException;

import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;

/** Postgres doesn't answer. That says nothing about the message that was in our hands at that moment. */
public class DatabaseAwayException extends RuntimeException {

    public DatabaseAwayException(Throwable cause) {
        super("The database is away", cause);
    }

    /**
     * The same broken line arrives as different exceptions of Spring: no connection to be had, a query that got no
     * answer, a transaction that could not even be rolled back. So this looks at what the driver said inside of them.
     * A query that is wrong stays what it is, a mistake of ours.
     */
    public static boolean isReasonOf(Throwable problem) {
        for (Throwable t = problem; t != null; t = t.getCause()) {
            if (t instanceof DataAccessResourceFailureException || t instanceof SQLTransientConnectionException) {
                return true;
            }
            if (t instanceof SQLException sql && (isLineBroken(sql.getSQLState()) || "Connection is closed".equals(sql.getMessage()))) {
                return true;
            }
        }
        return false;
    }

    /** 08 is the class for connections in the SQL standard, and 57P is Postgres shutting down or starting up. */
    private static boolean isLineBroken(String state) {
        return state != null && (state.startsWith("08") || state.startsWith("57P"));
    }
}

package com.suxberger.jira.exception;

public class JiraException extends IntegracaoException {

    public JiraException(String message) {
        super(message);
    }

    public JiraException(String message, Throwable cause) {
        super(message, cause);
    }
}

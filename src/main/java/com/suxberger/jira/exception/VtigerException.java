package com.suxberger.jira.exception;

public class VtigerException extends IntegracaoException {

    public VtigerException(String message) {
        super(message);
    }

    public VtigerException(String message, Throwable cause) {
        super(message, cause);
    }
}

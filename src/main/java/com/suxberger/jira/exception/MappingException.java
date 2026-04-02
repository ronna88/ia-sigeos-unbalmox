package com.suxberger.jira.exception;

public class MappingException extends IntegracaoException {

    public MappingException(String message) {
        super(message);
    }

    public MappingException(String message, Throwable cause) {
        super(message, cause);
    }
}

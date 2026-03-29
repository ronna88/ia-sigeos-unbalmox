package com.suxberger.jira.exception;

public class WhatsappException extends IntegracaoException {

    public WhatsappException(String message) {
        super(message);
    }

    public WhatsappException(String message, Throwable cause) {
        super(message, cause);
    }
}

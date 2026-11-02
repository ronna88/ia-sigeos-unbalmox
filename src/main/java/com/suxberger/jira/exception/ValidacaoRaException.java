package com.suxberger.jira.exception;

/** A RA/grid não passou numa validação de conteúdo (SIPAC, grid em branco); a mensagem é segura para o operador. */
public class ValidacaoRaException extends JiraException {

    public ValidacaoRaException(String message) {
        super(message);
    }
}

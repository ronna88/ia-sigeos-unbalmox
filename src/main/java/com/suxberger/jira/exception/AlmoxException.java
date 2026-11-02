package com.suxberger.jira.exception;

public class AlmoxException extends IntegracaoException {

    public enum Tipo {
        CONFIGURACAO_AUSENTE,
        SOLICITANTE_NAO_ENCONTRADO,
        PRODUTO_NAO_ENCONTRADO,
        PAYLOAD_INVALIDO,
        ESTOQUE_INSUFICIENTE,
        NAO_AUTORIZADO,
        LIMITE_REQUISICOES,
        INDISPONIVEL,
        RESPOSTA_INESPERADA
    }

    private final Tipo tipo;

    public AlmoxException(Tipo tipo, String message) {
        super(message);
        this.tipo = tipo;
    }

    public AlmoxException(Tipo tipo, String message, Throwable cause) {
        super(message, cause);
        this.tipo = tipo;
    }

    public Tipo getTipo() {
        return tipo;
    }
}

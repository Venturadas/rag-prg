package br.com.condominio.rag.exception;

/** Muitas perguntas em pouco tempo. Vira HTTP 429 (Too Many Requests). */
public class LimiteExcedidoException extends RuntimeException {

    public LimiteExcedidoException(String mensagem) {
        super(mensagem);
    }
}

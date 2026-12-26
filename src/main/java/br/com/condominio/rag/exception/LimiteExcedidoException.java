package br.com.condominio.rag.exception;

import java.time.Duration;

/** Muitos pedidos em pouco tempo. Vira HTTP 429 (Too Many Requests). */
public class LimiteExcedidoException extends RuntimeException {

    /** Quanto falta para poder tentar de novo. */
    private final Duration espera;

    public LimiteExcedidoException(String mensagem, Duration espera) {
        super(mensagem);
        this.espera = espera;
    }

    public Duration getEspera() {
        return espera;
    }
}

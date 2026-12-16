package br.com.condominio.rag.exception;

/** Os dados enviados quebram uma regra de negócio (ex.: ata sem data). Vira HTTP 400. */
public class DadosInvalidosException extends RuntimeException {

    public DadosInvalidosException(String mensagem) {
        super(mensagem);
    }
}

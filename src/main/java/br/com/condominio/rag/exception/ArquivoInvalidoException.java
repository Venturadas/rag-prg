package br.com.condominio.rag.exception;

/**
 * O arquivo chegou, mas não dá para usar: não é PDF, está protegido por senha ou não tem texto
 * (PDF escaneado). Vira HTTP 422 (a requisição está bem formada, o conteúdo é que não serve).
 */
public class ArquivoInvalidoException extends RuntimeException {

    public ArquivoInvalidoException(String mensagem) {
        super(mensagem);
    }
}

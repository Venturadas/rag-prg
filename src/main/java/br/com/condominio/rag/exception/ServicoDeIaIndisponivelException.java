package br.com.condominio.rag.exception;

/**
 * A chamada para a IA (embeddings ou chat) falhou: rede, chave inválida, limite do provedor...
 * Vira HTTP 503. O detalhe técnico fica no log; o usuário recebe uma mensagem simples.
 */
public class ServicoDeIaIndisponivelException extends RuntimeException {

    public ServicoDeIaIndisponivelException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}

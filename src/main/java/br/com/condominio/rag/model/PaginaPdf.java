package br.com.condominio.rag.model;

/**
 * O texto de uma página do PDF. Guardamos o número para poder citar "pág. 7" na resposta.
 *
 * @param numero número da página, começando em 1
 * @param texto  texto extraído da página, com as quebras de linha originais
 */
public record PaginaPdf(int numero, String texto) {
}

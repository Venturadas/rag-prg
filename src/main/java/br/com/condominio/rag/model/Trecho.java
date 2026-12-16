package br.com.condominio.rag.model;

/**
 * Um pedaço do documento que faz sentido sozinho: um artigo, um parágrafo de artigo longo
 * ou um bloco de texto de uma ata. É a unidade que vira embedding e que aparece na citação.
 *
 * @param texto         o texto exato do documento (é ele que o morador vê na citação)
 * @param rotulo        onde o trecho está, por exemplo "Art. 34" ou "Art. 34, § 2º"; {@code null} em atas
 * @param secao         capítulo ou seção do documento, por exemplo "CAPÍTULO V – DAS OBRAS"; pode ser {@code null}
 * @param paginaInicial página onde o trecho começa
 * @param paginaFinal   página onde o trecho termina (igual à inicial na maioria dos casos)
 */
public record Trecho(String texto, String rotulo, String secao, int paginaInicial, int paginaFinal) {
}

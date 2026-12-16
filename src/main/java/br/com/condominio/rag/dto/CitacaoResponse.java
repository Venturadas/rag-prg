package br.com.condominio.rag.dto;

import br.com.condominio.rag.model.TipoDocumento;

import java.time.LocalDate;

/**
 * Uma fonte citada na resposta.
 *
 * <p>O campo {@code trecho} vem do banco, nunca do texto gerado pela IA. É isso que garante que
 * a citação mostrada é exatamente o que está escrito no documento.
 *
 * @param numero        o número que aparece na resposta entre colchetes, por exemplo [1]
 * @param documentoId   id do documento de origem
 * @param documento     título do documento
 * @param tipo          convenção, regimento ou ata
 * @param dataDocumento data do documento, se informada
 * @param rotulo        artigo/parágrafo, por exemplo "Art. 34"; {@code null} em atas
 * @param secao         capítulo do documento; pode ser {@code null}
 * @param paginaInicial página onde o trecho começa
 * @param paginaFinal   página onde o trecho termina
 * @param trecho        texto original do documento
 */
public record CitacaoResponse(
        int numero,
        Long documentoId,
        String documento,
        TipoDocumento tipo,
        LocalDate dataDocumento,
        String rotulo,
        String secao,
        int paginaInicial,
        int paginaFinal,
        String trecho) {
}

package br.com.condominio.rag.dto;

import java.util.List;

/**
 * Resposta do POST /api/perguntas.
 *
 * @param resposta  texto da resposta, com marcadores como [1] apontando para as citações
 * @param encontrou {@code false} quando os documentos não trazem a informação
 * @param citacoes  só as fontes que a resposta realmente usou, na ordem dos marcadores
 */
public record RespostaResponse(String resposta, boolean encontrou, List<CitacaoResponse> citacoes) {
}

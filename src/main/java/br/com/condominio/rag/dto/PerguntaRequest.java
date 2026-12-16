package br.com.condominio.rag.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Corpo do POST /api/perguntas.
 *
 * <p>O limite de tamanho não é só estética: cada caractere vira token pago na chamada da IA,
 * então uma "pergunta" de 50 mil caracteres seria um jeito fácil de gastar o orçamento.
 */
public record PerguntaRequest(
        @NotBlank(message = "Escreva uma pergunta.")
        @Size(max = 500, message = "A pergunta pode ter no máximo 500 caracteres.")
        String pergunta) {
}

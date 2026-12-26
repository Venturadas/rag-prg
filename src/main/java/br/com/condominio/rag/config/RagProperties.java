package br.com.condominio.rag.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configurações próprias do projeto (prefixo "rag" no application.yml).
 *
 * <p>Ler as configurações num objeto tipado, em vez de espalhar {@code @Value} pelo código, dá
 * autocompletar na IDE e permite validar tudo na inicialização: se um limite vier zerado,
 * a aplicação nem sobe (falha cedo, com uma mensagem clara, em vez de falhar no meio do uso).
 *
 * <p>Qualquer valor pode vir de variável de ambiente: {@code RAG_LIMITE_ENVIOSPORHORA} vira
 * {@code rag.limite.envios-por-hora} (o Spring faz essa conversão sozinho).
 */
@Validated
@ConfigurationProperties(prefix = "rag")
public record RagProperties(
        @NotNull @Valid Busca busca,
        @NotNull @Valid Limite limite) {

    /**
     * @param quantidadeTrechos  quantos trechos parecidos com a pergunta vão para a IA
     * @param similaridadeMinima de 0 a 1; trechos abaixo disso são considerados sem relação com a pergunta
     */
    public record Busca(
            @Min(1) @Max(20) int quantidadeTrechos,
            @DecimalMin("0.0") @DecimalMax("1.0") double similaridadeMinima) {
    }

    /**
     * @param perguntasPorMinuto teto de perguntas por minuto, somando todos os visitantes
     * @param enviosPorHora      teto de documentos enviados por hora, somando todos os visitantes
     */
    public record Limite(@Min(1) int perguntasPorMinuto, @Min(1) int enviosPorHora) {
    }
}

package br.com.condominio.rag.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configurações próprias do projeto (prefixo "rag" no application.yml).
 *
 * <p>Ler as configurações num objeto tipado, em vez de espalhar {@code @Value} pelo código, dá
 * autocompletar na IDE e permite validar tudo na inicialização: se faltar a senha do síndico,
 * a aplicação nem sobe (falha cedo, com uma mensagem clara, em vez de falhar no meio do uso).
 *
 * <p>Qualquer valor pode vir de variável de ambiente: {@code RAG_ADMIN_SENHA} vira
 * {@code rag.admin.senha} (o Spring faz essa conversão sozinho).
 */
@Validated
@ConfigurationProperties(prefix = "rag")
public record RagProperties(
        @NotNull @Valid Busca busca,
        @NotNull @Valid Limite limite,
        @NotNull @Valid Admin admin) {

    /**
     * @param quantidadeTrechos  quantos trechos parecidos com a pergunta vão para a IA
     * @param similaridadeMinima de 0 a 1; trechos abaixo disso são considerados sem relação com a pergunta
     */
    public record Busca(
            @Min(1) @Max(20) int quantidadeTrechos,
            @DecimalMin("0.0") @DecimalMax("1.0") double similaridadeMinima) {
    }

    /** @param perguntasPorMinuto teto de perguntas por minuto, somando todos os usuários */
    public record Limite(@Min(1) int perguntasPorMinuto) {
    }

    /** Usuário do síndico, o único que pode enviar e apagar documentos. */
    public record Admin(
            @NotBlank String usuario,
            @NotBlank(message = "defina a variável de ambiente RAG_ADMIN_SENHA")
            @Size(min = 8, message = "a senha do síndico (RAG_ADMIN_SENHA) precisa ter pelo menos 8 caracteres")
            String senha) {
    }
}

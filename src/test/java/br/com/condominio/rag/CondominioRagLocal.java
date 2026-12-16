package br.com.condominio.rag;

import br.com.condominio.rag.suporte.ChatDeDemonstracao;
import br.com.condominio.rag.suporte.EmbeddingFalso;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Modo demonstração: sobe a aplicação inteira sem Supabase e sem chaves de API.
 *
 * <ul>
 *   <li>O banco é um PostgreSQL com pgvector num container Docker (criado e apagado sozinho).</li>
 *   <li>Os modelos de IA são falsos: os embeddings vêm de trigramas de letras e a "resposta" só
 *       repete a primeira frase do trecho encontrado.</li>
 * </ul>
 *
 * <p>Como rodar (precisa do Docker aberto): {@code ./mvnw spring-boot:test-run}
 * e abra http://localhost:8080. Usuário do síndico: {@code sindico}, senha: {@code demonstracao}.
 */
public class CondominioRagLocal {

    public static void main(String[] args) {
        SpringApplication.from(CondominioRagApplication::main)
                .with(ConfiguracaoDeDemonstracao.class)
                .run(argumentosDeDemonstracao(args));
    }

    /** Valores padrão do modo demonstração; argumentos passados na linha de comando vêm depois e valem mais. */
    private static String[] argumentosDeDemonstracao(String[] args) {
        String[] padrao = {
                "--spring.ai.model.chat=none",
                "--spring.ai.model.embedding=none",
                "--rag.admin.senha=demonstracao",
                "--rag.busca.similaridade-minima=0.05"
        };
        String[] todos = new String[padrao.length + args.length];
        System.arraycopy(padrao, 0, todos, 0, padrao.length);
        System.arraycopy(args, 0, todos, padrao.length, args.length);
        return todos;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ConfiguracaoDeDemonstracao {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer(
                    DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"))
                    .withInitScript("supabase-local.sql");
        }

        @Bean
        EmbeddingFalso embeddingFalso() {
            return new EmbeddingFalso();
        }

        @Bean
        ChatDeDemonstracao chatDeDemonstracao() {
            return new ChatDeDemonstracao();
        }
    }
}

package br.com.condominio.rag.integracao;

import br.com.condominio.rag.suporte.ChatFalso;
import br.com.condominio.rag.suporte.EmbeddingFalso;
import br.com.condominio.rag.suporte.PdfDeTeste;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Teste de ponta a ponta: aplicação inteira + PostgreSQL com pgvector de verdade (num container
 * Docker, configurado como o Supabase). Só os modelos de IA são falsos, para não depender de chave
 * nem gastar dinheiro.
 *
 * <p>Sem Docker na máquina, o teste é pulado (não falha).
 */
@SpringBootTest(properties = {
        "spring.ai.model.chat=none",
        "spring.ai.model.embedding=none",
        // O embedding falso dá notas de similaridade mais baixas que um modelo de verdade.
        "rag.busca.similaridade-minima=0.05"
})
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class FluxoCompletoIT {

    private static final UUID VISITANTE = UUID.randomUUID();

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"))
            .withInitScript("supabase-local.sql");

    /** Troca os modelos de IA por versões falsas, que rodam localmente. */
    @TestConfiguration
    static class ModelosDeIaFalsos {

        @Bean
        EmbeddingFalso embeddingFalso() {
            return new EmbeddingFalso();
        }

        @Bean
        ChatFalso chatFalso() {
            return new ChatFalso();
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ChatFalso chat;

    @Autowired
    private EmbeddingFalso embedding;

    @BeforeEach
    void limparBanco() {
        jdbc.execute("TRUNCATE condominio.trecho, condominio.documento RESTART IDENTITY");
        chat.reiniciar();
        embedding.voltarAoNormal();
    }

    @Test
    void enviaORegimentoPerguntaERecebeACitacaoDoArtigoCerto() throws Exception {
        String corpo = mvc.perform(envioDoRegimento())
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/documentos/1")))
                .andExpect(jsonPath("$.titulo").value("Regimento Interno"))
                .andExpect(jsonPath("$.paginas").value(2))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        // Cada trecho virou uma linha na tabela do pgvector, com embedding.
        int trechosInformados = JsonPath.read(corpo, "$.quantidadeTrechos");
        assertThat(contar("condominio.trecho")).isEqualTo(trechosInformados).isEqualTo(4);

        mvc.perform(get("/api/documentos").header("X-Visitante", VISITANTE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tipo").value("REGIMENTO"));

        mvc.perform(post("/api/perguntas")
                        .header("X-Visitante", VISITANTE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pergunta\": \"Pode fazer obra no sábado?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.encontrou").value(true))
                .andExpect(jsonPath("$.resposta").value("Sim [1]."))
                // A busca por similaridade trouxe o artigo das obras em primeiro lugar.
                .andExpect(jsonPath("$.citacoes[0].rotulo").value("Art. 34"))
                .andExpect(jsonPath("$.citacoes[0].secao").value("CAPÍTULO III – DAS OBRAS E REFORMAS"))
                .andExpect(jsonPath("$.citacoes[0].documento").value("Regimento Interno"))
                .andExpect(jsonPath("$.citacoes[0].dataDocumento").value("2019-05-10"))
                .andExpect(jsonPath("$.citacoes[0].paginaInicial").value(2))
                .andExpect(jsonPath("$.citacoes[0].trecho").value(containsString("aos sábados, das 8h às 12h")));

        // A IA recebeu as regras (prompt do sistema) e os trechos numerados.
        assertThat(chat.textoDoUltimoPrompt())
                .contains("Você é o assistente de regras de um condomínio")
                .contains("<trecho numero=\"1\"")
                .contains("Art. 34. As obras nas unidades");

        // As tabelas ficam no schema próprio, fora do "public" que o Supabase expõe na API REST.
        Integer tabelasNoPublic = jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name IN ('documento', 'trecho')""", Integer.class);
        assertThat(tabelasNoPublic).isZero();
    }

    @Test
    void umVisitanteNaoVeNemConsultaNemApagaODocumentoDeOutro() throws Exception {
        mvc.perform(envioDoRegimento()).andExpect(status().isCreated());
        UUID outro = UUID.randomUUID();

        mvc.perform(get("/api/documentos").header("X-Visitante", outro))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(post("/api/perguntas").header("X-Visitante", outro)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pergunta\": \"Pode fazer obra no sábado?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.encontrou").value(false));
        mvc.perform(delete("/api/documentos/1").header("X-Visitante", outro))
                .andExpect(status().isNotFound());

        assertThat(contar("condominio.documento")).isEqualTo(1);
    }

    @Test
    void ataSemDataERecusada() throws Exception {
        mvc.perform(multipart("/api/documentos")
                        .file(new MockMultipartFile("arquivo", "ata.pdf", "application/pdf", PdfDeTeste.regimentoDeExemplo()))
                        .param("tipo", "ATA")
                        .header("X-Visitante", VISITANTE))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("data da assembleia")));
    }

    @Test
    void arquivoQueNaoEPdfERecusadoCom422() throws Exception {
        mvc.perform(multipart("/api/documentos")
                        .file(new MockMultipartFile("arquivo", "foto.pdf", "application/pdf", "não sou um PDF".getBytes()))
                        .param("tipo", "REGIMENTO")
                        .header("X-Visitante", VISITANTE))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(containsString("não é um PDF")));
    }

    @Test
    void excluirApagaODocumentoETodosOsTrechos() throws Exception {
        mvc.perform(envioDoRegimento()).andExpect(status().isCreated());

        mvc.perform(delete("/api/documentos/1").header("X-Visitante", VISITANTE))
                .andExpect(status().isNoContent());

        assertThat(contar("condominio.documento")).isZero();
        assertThat(contar("condominio.trecho")).isZero();

        mvc.perform(delete("/api/documentos/1").header("X-Visitante", VISITANTE))
                .andExpect(status().isNotFound());
    }

    @Test
    void seOEmbeddingFalharNadaFicaGravadoPelaMetade() throws Exception {
        embedding.falharQuandoTextoContiver("piscina");

        mvc.perform(envioDoRegimento())
                .andExpect(status().isServiceUnavailable());

        // A transação desfez também a linha do documento, que já tinha sido inserida.
        assertThat(contar("condominio.documento")).isZero();
        assertThat(contar("condominio.trecho")).isZero();
    }

    @Test
    void semDocumentosRespondeQueNaoEncontrouSemChamarAIa() throws Exception {
        mvc.perform(post("/api/perguntas")
                        .header("X-Visitante", VISITANTE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pergunta\": \"Pode ter cachorro?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.encontrou").value(false));

        assertThat(chat.quantidadeDeChamadas()).isZero();
    }

    private static MockMultipartHttpServletRequestBuilder envioDoRegimento() {
        return (MockMultipartHttpServletRequestBuilder) multipart("/api/documentos")
                .file(new MockMultipartFile("arquivo", "Regimento_Interno.pdf", "application/pdf",
                        PdfDeTeste.regimentoDeExemplo()))
                .param("tipo", "REGIMENTO")
                .param("dataDocumento", "2019-05-10")
                .header("X-Visitante", VISITANTE);
    }

    private int contar(String tabela) {
        return jdbc.queryForObject("SELECT count(*) FROM " + tabela, Integer.class);
    }
}

package br.com.condominio.rag.controller;

import br.com.condominio.rag.config.RagProperties;
import br.com.condominio.rag.config.SegurancaConfig;
import br.com.condominio.rag.dto.DocumentoResponse;
import br.com.condominio.rag.dto.NovoDocumento;
import br.com.condominio.rag.dto.RespostaResponse;
import br.com.condominio.rag.exception.DadosInvalidosException;
import br.com.condominio.rag.model.TipoDocumento;
import br.com.condominio.rag.service.DocumentoService;
import br.com.condominio.rag.service.PerguntaService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testa só a camada web (controllers + segurança + tratamento de erros), com os services falsos.
 * Roda rápido e sem Docker; o fluxo completo com banco está no FluxoCompletoIT.
 */
@WebMvcTest(controllers = {PerguntaController.class, DocumentoController.class, AdminController.class})
@Import(SegurancaConfig.class)
@EnableConfigurationProperties(RagProperties.class)
@TestPropertySource(properties = "rag.admin.senha=senha-de-teste")
class ApiWebTest {

    private static final MockMultipartFile PDF =
            new MockMultipartFile("arquivo", "ata.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.7".getBytes());

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PerguntaService perguntaService;

    @MockitoBean
    private DocumentoService documentoService;

    @Test
    void perguntarEPublicoEDevolveARespostaDoService() throws Exception {
        when(perguntaService.responder(anyString()))
                .thenReturn(new RespostaResponse("Sim [1].", true, List.of()));

        mvc.perform(post("/api/perguntas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pergunta\": \"Pode fazer obra no sábado?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resposta").value("Sim [1]."))
                .andExpect(jsonPath("$.encontrou").value(true));
    }

    @Test
    void perguntaVaziaVolta400ComMensagemEmPortugues() throws Exception {
        mvc.perform(post("/api/perguntas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pergunta\": \"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Dados inválidos"))
                .andExpect(jsonPath("$.detail").value("Escreva uma pergunta."));
        verifyNoInteractions(perguntaService);
    }

    @Test
    void enviarDocumentoSemSenhaVolta401SemAbrirAJanelaDeLoginDoNavegador() throws Exception {
        mvc.perform(multipart("/api/documentos").file(PDF).param("tipo", "ATA"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("WWW-Authenticate"));
        verifyNoInteractions(documentoService);
    }

    @Test
    void senhaErradaTambemVolta401() throws Exception {
        mvc.perform(get("/api/admin/acesso").with(httpBasic("sindico", "senha-errada")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sindicoComSenhaCertaTemAcesso() throws Exception {
        mvc.perform(get("/api/admin/acesso").with(httpBasic("sindico", "senha-de-teste")))
                .andExpect(status().isNoContent());
    }

    @Test
    void listarDocumentosEPublicoETemCabecalhoDeSeguranca() throws Exception {
        mvc.perform(get("/api/documentos"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")));
    }

    @Test
    void regraDeNegocioQuebradaVolta400ComOMotivo() throws Exception {
        when(documentoService.cadastrar(any())).thenThrow(new DadosInvalidosException("Informe a data da assembleia."));

        mvc.perform(multipart("/api/documentos").file(PDF).param("tipo", "ATA")
                        .with(httpBasic("sindico", "senha-de-teste")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Informe a data da assembleia."));
    }

    @Test
    void camposOpcionaisVaziosDoFormularioChegamComoNulos() throws Exception {
        // O formulário da tela manda título e data vazios quando o síndico não preenche.
        when(documentoService.cadastrar(any())).thenReturn(new DocumentoResponse(
                1L, "ata", TipoDocumento.REGIMENTO, null, "ata.pdf", 1, 1, Instant.now()));

        mvc.perform(multipart("/api/documentos").file(PDF)
                        .param("tipo", "REGIMENTO")
                        .param("titulo", "")
                        .param("dataDocumento", "")
                        .with(httpBasic("sindico", "senha-de-teste")))
                .andExpect(status().isCreated());

        ArgumentCaptor<NovoDocumento> enviado = ArgumentCaptor.forClass(NovoDocumento.class);
        verify(documentoService).cadastrar(enviado.capture());
        assertThat(enviado.getValue().dataDocumento()).isNull();
        assertThat(enviado.getValue().nomeArquivo()).isEqualTo("ata.pdf");
    }

    @Test
    void tipoDeDocumentoInexistenteVolta400() throws Exception {
        mvc.perform(multipart("/api/documentos").file(PDF).param("tipo", "BOLETO")
                        .with(httpBasic("sindico", "senha-de-teste")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(documentoService);
    }
}

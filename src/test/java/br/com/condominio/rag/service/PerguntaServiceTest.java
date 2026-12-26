package br.com.condominio.rag.service;

import br.com.condominio.rag.config.RagProperties;
import br.com.condominio.rag.dto.CitacaoResponse;
import br.com.condominio.rag.dto.RespostaResponse;
import br.com.condominio.rag.exception.ServicoDeIaIndisponivelException;
import br.com.condominio.rag.model.MetadadosTrecho;
import br.com.condominio.rag.model.TipoDocumento;
import br.com.condominio.rag.suporte.ChatFalso;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Testes do fluxo de pergunta sem banco e sem IA de verdade: o VectorStore é um mock do Mockito
 * e o modelo de chat é o {@link ChatFalso}.
 */
class PerguntaServiceTest {

    private static final UUID VISITANTE = UUID.randomUUID();

    private static final Document ART_34 = trecho(1L, "Regimento Interno", "REGIMENTO", "2019-05-10",
            "Art. 34", 7, 7, "Art. 34. As obras podem ser feitas aos sábados, das 8h às 12h.");
    private static final Document ART_35 = trecho(1L, "Regimento Interno", "REGIMENTO", "2019-05-10",
            "Art. 35", 7, 8, "Art. 35. É proibido fazer obras aos domingos.");
    private static final Document ATA = trecho(2L, "AGO de março", "ATA", "2024-03-10",
            null, 2, 2, "A assembleia aprovou obras aos sábados até as 14h.");

    private final VectorStore vectorStore = mock(VectorStore.class);
    private final ChatFalso chat = new ChatFalso();
    private PerguntaService service;

    @BeforeEach
    void preparar() {
        RagProperties propriedades = new RagProperties(
                new RagProperties.Busca(6, 0.3),
                new RagProperties.Limite(100, 100));
        LimiteDeUso limite = new LimiteDeUso(propriedades.limite(), Clock.systemUTC());
        service = new PerguntaService(vectorStore, ChatClient.builder(chat).build(), propriedades, limite);
    }

    @Test
    void semTrechoParecidoRespondeNaoEncontreiSemChamarAIa() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        RespostaResponse resposta = service.responder(VISITANTE, "Qual a cor do portão?");

        assertThat(resposta.encontrou()).isFalse();
        assertThat(resposta.resposta()).isEqualTo(PerguntaService.SEM_RESPOSTA);
        assertThat(chat.quantidadeDeChamadas()).isZero();
    }

    @Test
    void citacoesTrazemOTextoDoBancoESoOsTrechosCitados() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(ART_34, ART_35, ATA));
        chat.responderCom("Sim, até as 14h [3]. Antes da assembleia era até as 12h [1, 3]. Fonte inventada [9].");

        RespostaResponse resposta = service.responder(VISITANTE, "Pode fazer obra no sábado?");

        assertThat(resposta.encontrou()).isTrue();
        // Marcadores padronizados para um formato só, e o número inventado some.
        assertThat(resposta.resposta())
                .isEqualTo("Sim, até as 14h [3]. Antes da assembleia era até as 12h [1][3]. Fonte inventada .");
        // Só os trechos citados, na ordem em que aparecem; o 2 não foi citado.
        assertThat(resposta.citacoes()).extracting(CitacaoResponse::numero).containsExactly(3, 1);

        CitacaoResponse ata = resposta.citacoes().getFirst();
        assertThat(ata.trecho()).isEqualTo(ATA.getText());
        assertThat(ata.tipo()).isEqualTo(TipoDocumento.ATA);
        assertThat(ata.dataDocumento()).isEqualTo(LocalDate.of(2024, 3, 10));
        assertThat(ata.rotulo()).isNull();

        CitacaoResponse artigo = resposta.citacoes().get(1);
        assertThat(artigo.documentoId()).isEqualTo(1L);
        assertThat(artigo.rotulo()).isEqualTo("Art. 34");
        assertThat(artigo.paginaInicial()).isEqualTo(7);
    }

    @Test
    void respostaSemNenhumaCitacaoNaoEMostrada() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(ART_34));
        chat.responderCom("Pode sim, sem problema nenhum.");

        RespostaResponse resposta = service.responder(VISITANTE, "Pode fazer obra no sábado?");

        assertThat(resposta.encontrou()).isFalse();
        assertThat(resposta.resposta()).isEqualTo(PerguntaService.SEM_RESPOSTA);
        assertThat(resposta.citacoes()).isEmpty();
    }

    @Test
    void mensagemParaAIaTrazTrechosNumeradosComOrigemEAPergunta() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(ART_34, ART_35));

        service.responder(VISITANTE, "Pode fazer obra no sábado?");

        assertThat(chat.textoDoUltimoPrompt())
                .contains("<trecho numero=\"1\" origem=\"Regimento Interno (Regimento Interno, 10/05/2019) · Art. 34 · pág. 7\">")
                .contains("<trecho numero=\"2\" origem=\"Regimento Interno (Regimento Interno, 10/05/2019) · Art. 35 · págs. 7–8\">")
                .contains(ART_34.getText())
                .contains("Pergunta do morador: Pode fazer obra no sábado?");
    }

    @Test
    void falhaNaChamadaDaIaViraServicoIndisponivel() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(ART_34));
        chat.falharCom(new IllegalStateException("401 invalid x-api-key"));

        assertThatThrownBy(() -> service.responder(VISITANTE, "Pode fazer obra no sábado?"))
                .isInstanceOf(ServicoDeIaIndisponivelException.class)
                .hasMessageContaining("não respondeu");
    }

    private static Document trecho(Long documentoId, String titulo, String tipo, String data, String rotulo,
                                   int paginaInicial, int paginaFinal, String texto) {
        var metadados = new java.util.HashMap<String, Object>(Map.of(
                MetadadosTrecho.DOCUMENTO_ID, documentoId,
                MetadadosTrecho.TITULO, titulo,
                MetadadosTrecho.TIPO, tipo,
                MetadadosTrecho.DATA_DOCUMENTO, data,
                MetadadosTrecho.PAGINA_INICIAL, paginaInicial,
                MetadadosTrecho.PAGINA_FINAL, paginaFinal));
        if (rotulo != null) {
            metadados.put(MetadadosTrecho.ROTULO, rotulo);
        }
        return Document.builder().text(texto).metadata(metadados).build();
    }
}

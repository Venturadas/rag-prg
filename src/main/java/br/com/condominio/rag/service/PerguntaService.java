package br.com.condominio.rag.service;

import br.com.condominio.rag.config.RagProperties;
import br.com.condominio.rag.dto.CitacaoResponse;
import br.com.condominio.rag.dto.RespostaResponse;
import br.com.condominio.rag.exception.ServicoDeIaIndisponivelException;
import br.com.condominio.rag.model.MetadadosTrecho;
import br.com.condominio.rag.model.TipoDocumento;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.FinishReasonCategory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Responde perguntas sobre as regras do condomínio (o "RAG": Retrieval-Augmented Generation).
 *
 * <ol>
 *   <li><b>Busca</b>: encontra no pgvector os trechos do visitante mais parecidos com a pergunta (por significado,
 *       não por palavra exata: "reforma" encontra "obras").</li>
 *   <li><b>Geração</b>: envia só esses trechos, numerados, para a IA, que responde citando os números: [1], [2].</li>
 *   <li><b>Citações</b>: o texto de cada citação sai do banco, não da IA. Assim o morador vê exatamente
 *       o que está no documento, mesmo que a IA resuma com outras palavras.</li>
 * </ol>
 */
@Service
public class PerguntaService {

    private static final Logger log = LoggerFactory.getLogger(PerguntaService.class);

    static final String SEM_RESPOSTA = "Não encontrei essa informação nos documentos do condomínio.";

    /** Marcadores de fonte que a IA escreve: "[1]", "[2][3]" ou "[1, 3]". */
    private static final Pattern MARCADOR_DE_FONTE = Pattern.compile("\\[(\\d{1,2}(?:\\s*[,;]\\s*\\d{1,2})*)]");

    private static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final VectorStore vectorStore;
    private final ChatClient chatClient;
    private final RagProperties propriedades;
    private final LimiteDeUso limite;

    public PerguntaService(VectorStore vectorStore, ChatClient chatClient, RagProperties propriedades,
                           LimiteDeUso limite) {
        this.vectorStore = vectorStore;
        this.chatClient = chatClient;
        this.propriedades = propriedades;
        this.limite = limite;
    }

    public RespostaResponse responder(UUID visitante, String pergunta) {
        limite.registrarPergunta();

        List<Document> trechos = buscarTrechosParecidos(visitante, pergunta);
        if (trechos.isEmpty()) {
            // Nada parecido nos documentos: nem chama a IA (economiza e evita resposta inventada).
            return new RespostaResponse(SEM_RESPOSTA, false, List.of());
        }

        String textoDaIa = perguntarParaIa(pergunta, trechos);
        Set<Integer> fontesUsadas = numerosCitados(textoDaIa, trechos.size());

        // Regra de ouro: resposta sem fonte não é mostrada. Se a IA não citou nenhum trecho válido,
        // ou ela disse que não encontrou, ou respondeu "de cabeça" — nos dois casos, "não encontrei".
        if (fontesUsadas.isEmpty()) {
            return new RespostaResponse(SEM_RESPOSTA, false, List.of());
        }

        List<CitacaoResponse> citacoes = fontesUsadas.stream()
                .map(numero -> paraCitacao(numero, trechos.get(numero - 1)))
                .toList();
        return new RespostaResponse(padronizarMarcadores(textoDaIa, trechos.size()), true, citacoes);
    }

    private List<Document> buscarTrechosParecidos(UUID visitante, String pergunta) {
        SearchRequest busca = SearchRequest.builder()
                .query(pergunta)
                .topK(propriedades.busca().quantidadeTrechos())
                .similarityThreshold(propriedades.busca().similaridadeMinima())
                // Só procura nos documentos de quem perguntou.
                .filterExpression(new FilterExpressionBuilder()
                        .eq(MetadadosTrecho.VISITANTE, visitante.toString()).build())
                .build();
        try {
            // Gera o embedding da pergunta (API externa) e compara com os trechos no banco.
            return vectorStore.similaritySearch(busca);
        } catch (DataAccessException erroDeBanco) {
            throw erroDeBanco;
        } catch (RuntimeException erroDaIa) {
            throw new ServicoDeIaIndisponivelException(
                    "Não consegui consultar os documentos agora. Tente novamente em instantes.", erroDaIa);
        }
    }

    private String perguntarParaIa(String pergunta, List<Document> trechos) {
        ChatResponse resposta;
        try {
            // O prompt do sistema (as regras) já está configurado no ChatClient (veja IaConfig).
            resposta = chatClient.prompt()
                    .user(montarMensagem(pergunta, trechos))
                    .call()
                    .chatResponse();
        } catch (RuntimeException erro) {
            throw new ServicoDeIaIndisponivelException(
                    "O assistente não respondeu agora. Tente novamente em instantes.", erro);
        }

        Generation geracao = resposta != null ? resposta.getResult() : null;
        if (geracao == null || geracao.getOutput().getText() == null) {
            return "";
        }
        // FILTERED = o provedor recusou responder (filtro de segurança). Tratamos como "sem resposta".
        if (geracao.getMetadata().getFinishReasonCategory() == FinishReasonCategory.FILTERED) {
            log.warn("A IA recusou responder a pergunta: {}", pergunta);
            return "";
        }
        return geracao.getOutput().getText().strip();
    }

    /**
     * Monta a mensagem com os trechos numerados e a pergunta. As tags deixam claro para a IA onde
     * começa e termina cada documento, e o cabeçalho traz tipo e data para ela aplicar a hierarquia
     * (convenção acima do regimento; ata recente pode mudar regra antiga).
     */
    private static String montarMensagem(String pergunta, List<Document> trechos) {
        StringBuilder mensagem = new StringBuilder("Trechos encontrados nos documentos do condomínio:\n\n");
        for (int i = 0; i < trechos.size(); i++) {
            Document trecho = trechos.get(i);
            Map<String, Object> meta = trecho.getMetadata();
            mensagem.append("<trecho numero=\"").append(i + 1).append("\" origem=\"")
                    .append(descreverOrigem(meta).replace('"', '\''))
                    .append("\">\n")
                    .append(trecho.getText())
                    .append("\n</trecho>\n\n");
        }
        mensagem.append("Pergunta do morador: ").append(pergunta);
        return mensagem.toString();
    }

    /** Ex.: "Regimento Interno (Regimento Interno, 10/05/2019) · Art. 34 · pág. 7". */
    private static String descreverOrigem(Map<String, Object> meta) {
        TipoDocumento tipo = TipoDocumento.valueOf((String) meta.get(MetadadosTrecho.TIPO));
        LocalDate data = lerData(meta);
        StringBuilder origem = new StringBuilder()
                .append(meta.get(MetadadosTrecho.TITULO))
                .append(" (").append(tipo.getDescricao());
        if (data != null) {
            origem.append(", ").append(DATA_BR.format(data));
        }
        origem.append(")");
        if (meta.get(MetadadosTrecho.ROTULO) != null) {
            origem.append(" · ").append(meta.get(MetadadosTrecho.ROTULO));
        }
        origem.append(" · ").append(descreverPaginas(meta));
        return origem.toString();
    }

    private static String descreverPaginas(Map<String, Object> meta) {
        int inicial = inteiro(meta, MetadadosTrecho.PAGINA_INICIAL);
        int fim = inteiro(meta, MetadadosTrecho.PAGINA_FINAL);
        return inicial == fim ? "pág. " + inicial : "págs. " + inicial + "–" + fim;
    }

    /**
     * Números de trecho citados na resposta, na ordem em que aparecem e sem repetição.
     * Números inventados (ex.: [9] quando só existem 6 trechos) são ignorados.
     */
    private static Set<Integer> numerosCitados(String texto, int quantidadeDeTrechos) {
        Set<Integer> numeros = new LinkedHashSet<>();
        Matcher marcador = MARCADOR_DE_FONTE.matcher(texto);
        while (marcador.find()) {
            numeros.addAll(numerosValidos(marcador.group(1), quantidadeDeTrechos));
        }
        return numeros;
    }

    /** Reescreve "[1, 3]" como "[1][3]" e apaga marcadores inválidos, para a tela tratar um formato só. */
    private static String padronizarMarcadores(String texto, int quantidadeDeTrechos) {
        return MARCADOR_DE_FONTE.matcher(texto).replaceAll(marcador ->
                numerosValidos(marcador.group(1), quantidadeDeTrechos).stream()
                        .map(numero -> "[" + numero + "]")
                        .collect(Collectors.joining()));
    }

    private static List<Integer> numerosValidos(String numerosSeparados, int quantidadeDeTrechos) {
        return Arrays.stream(numerosSeparados.split("[,;]"))
                .map(String::strip)
                .map(Integer::valueOf)
                .filter(numero -> numero >= 1 && numero <= quantidadeDeTrechos)
                .toList();
    }

    private static CitacaoResponse paraCitacao(int numero, Document trecho) {
        Map<String, Object> meta = trecho.getMetadata();
        return new CitacaoResponse(
                numero,
                ((Number) meta.get(MetadadosTrecho.DOCUMENTO_ID)).longValue(),
                (String) meta.get(MetadadosTrecho.TITULO),
                TipoDocumento.valueOf((String) meta.get(MetadadosTrecho.TIPO)),
                lerData(meta),
                (String) meta.get(MetadadosTrecho.ROTULO),
                (String) meta.get(MetadadosTrecho.SECAO),
                inteiro(meta, MetadadosTrecho.PAGINA_INICIAL),
                inteiro(meta, MetadadosTrecho.PAGINA_FINAL),
                trecho.getText());
    }

    private static LocalDate lerData(Map<String, Object> meta) {
        Object data = meta.get(MetadadosTrecho.DATA_DOCUMENTO);
        return data != null ? LocalDate.parse(data.toString()) : null;
    }

    /** O JSON pode devolver Integer ou Long; Number cobre os dois. */
    private static int inteiro(Map<String, Object> meta, String chave) {
        return ((Number) meta.get(chave)).intValue();
    }
}

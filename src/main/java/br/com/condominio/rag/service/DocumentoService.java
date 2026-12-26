package br.com.condominio.rag.service;

import br.com.condominio.rag.dto.DocumentoResponse;
import br.com.condominio.rag.dto.NovoDocumento;
import br.com.condominio.rag.exception.ArquivoInvalidoException;
import br.com.condominio.rag.exception.DadosInvalidosException;
import br.com.condominio.rag.exception.RecursoNaoEncontradoException;
import br.com.condominio.rag.exception.ServicoDeIaIndisponivelException;
import br.com.condominio.rag.model.Documento;
import br.com.condominio.rag.model.MetadadosTrecho;
import br.com.condominio.rag.model.PaginaPdf;
import br.com.condominio.rag.model.TipoDocumento;
import br.com.condominio.rag.model.Trecho;
import br.com.condominio.rag.repository.DocumentoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.DefaultContentFormatter;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Regras de negócio dos documentos: envio (ingestão), listagem e exclusão.
 *
 * <p>Fluxo do envio:
 * <pre>PDF → texto por página (LeitorPdf) → trechos por artigo (DivisorJuridico) → embeddings + pgvector</pre>
 */
@Service
public class DocumentoService {

    private static final Logger log = LoggerFactory.getLogger(DocumentoService.class);

    /**
     * Na hora de gerar o embedding, o Spring AI junta os metadados ao texto do trecho. Título, tipo,
     * capítulo e rótulo ajudam a busca ("obras" no nome do capítulo aproxima o artigo de uma pergunta
     * sobre obras). Já ids, visitante, páginas e datas só atrapalhariam, então ficam de fora do embedding.
     * O texto gravado no banco continua sendo só o do documento.
     */
    private static final DefaultContentFormatter FORMATO_DO_EMBEDDING = DefaultContentFormatter.builder()
            .withExcludedEmbedMetadataKeys(MetadadosTrecho.DOCUMENTO_ID, MetadadosTrecho.VISITANTE, MetadadosTrecho.DATA_DOCUMENTO,
                    MetadadosTrecho.PAGINA_INICIAL, MetadadosTrecho.PAGINA_FINAL)
            .build();

    private final DocumentoRepository repositorio;
    private final VectorStore vectorStore;
    private final LeitorPdf leitorPdf;
    private final DivisorJuridico divisor;
    private final TransactionTemplate transacao;
    private final LimiteDeUso limite;

    // Injeção pelo construtor: as dependências ficam explícitas e o teste pode passar versões falsas.
    public DocumentoService(DocumentoRepository repositorio, VectorStore vectorStore, LeitorPdf leitorPdf,
                            DivisorJuridico divisor, TransactionTemplate transacao, LimiteDeUso limite) {
        this.repositorio = repositorio;
        this.vectorStore = vectorStore;
        this.leitorPdf = leitorPdf;
        this.divisor = divisor;
        this.transacao = transacao;
        this.limite = limite;
    }

    public DocumentoResponse cadastrar(NovoDocumento novo) {
        if (novo.tipo() == TipoDocumento.ATA && novo.dataDocumento() == null) {
            throw new DadosInvalidosException(
                    "Informe a data da assembleia: é ela que diz se a ata mudou alguma regra mais antiga.");
        }

        limite.registrarEnvio();

        // 1. Trabalho pesado fora da transação: não segura conexão do banco enquanto lê o PDF.
        List<PaginaPdf> paginas = leitorPdf.lerPaginas(novo.conteudo());
        List<Trecho> trechos = divisor.dividir(paginas);
        if (trechos.isEmpty()) {
            throw new ArquivoInvalidoException("Não encontramos texto aproveitável no PDF.");
        }
        String nomeArquivo = limparNomeDoArquivo(novo.nomeArquivo());
        String titulo = StringUtils.hasText(novo.titulo()) ? novo.titulo().strip() : tituloPeloNomeDoArquivo(nomeArquivo);

        // 2. Documento e trechos são gravados juntos: ou entra tudo, ou nada (se o embedding falhar,
        //    o documento não fica "pela metade" na lista).
        //    Os embeddings são gerados dentro da transação. Aceitável aqui porque o limite
        //    de envios por hora mantém o volume baixo; se virasse gargalo, daria para gerar os embeddings antes e só gravar aqui dentro.
        Documento documento = transacao.execute(status -> {
            Documento salvo = repositorio.save(new Documento(novo.visitante(), titulo, novo.tipo(), novo.dataDocumento(),
                    nomeArquivo, paginas.size(), trechos.size()));
            gravarTrechos(salvo, trechos);
            return salvo;
        });

        log.info("Documento {} ('{}') cadastrado: {} páginas, {} trechos",
                documento.getId(), documento.getTitulo(), paginas.size(), trechos.size());
        return DocumentoResponse.de(documento);
    }

    public List<DocumentoResponse> listar(UUID visitante) {
        return repositorio.findByVisitanteOrderByEnviadoEmDesc(visitante).stream()
                .map(DocumentoResponse::de)
                .toList();
    }

    /**
     * Apaga o documento e todos os trechos dele, na mesma transação.
     * Documento de outro visitante responde "não encontrado", para nem revelar que ele existe.
     */
    @Transactional
    public void excluir(UUID visitante, Long id) {
        Documento documento = repositorio.findByIdAndVisitante(id, visitante)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Documento " + id + " não encontrado."));

        vectorStore.delete(new FilterExpressionBuilder().eq(MetadadosTrecho.DOCUMENTO_ID, id).build());
        repositorio.delete(documento);
        log.info("Documento {} ('{}') excluído", id, documento.getTitulo());
    }

    /** Converte cada trecho num Document do Spring AI (texto + metadados) e grava no pgvector. */
    private void gravarTrechos(Documento documento, List<Trecho> trechos) {
        List<Document> documentos = trechos.stream()
                .map(trecho -> paraDocumentoDoVectorStore(documento, trecho))
                .toList();
        try {
            vectorStore.add(documentos); // chama a API de embeddings e depois insere no banco
        } catch (DataAccessException erroDeBanco) {
            throw erroDeBanco; // problema no banco não é culpa da IA: segue para o tratador genérico
        } catch (RuntimeException erroDaIa) {
            throw new ServicoDeIaIndisponivelException(
                    "Não foi possível processar o documento agora (falha ao gerar os embeddings). "
                            + "Tente novamente em instantes.", erroDaIa);
        }
    }

    private static Document paraDocumentoDoVectorStore(Documento documento, Trecho trecho) {
        Map<String, Object> metadados = new HashMap<>();
        metadados.put(MetadadosTrecho.DOCUMENTO_ID, documento.getId());
        metadados.put(MetadadosTrecho.VISITANTE, documento.getVisitante().toString());
        metadados.put(MetadadosTrecho.TITULO, documento.getTitulo());
        metadados.put(MetadadosTrecho.TIPO, documento.getTipo().name());
        metadados.put(MetadadosTrecho.PAGINA_INICIAL, trecho.paginaInicial());
        metadados.put(MetadadosTrecho.PAGINA_FINAL, trecho.paginaFinal());
        // Campos opcionais só entram se existirem (JSON sem "null" espalhado).
        if (documento.getDataDocumento() != null) {
            metadados.put(MetadadosTrecho.DATA_DOCUMENTO, documento.getDataDocumento().toString());
        }
        if (trecho.rotulo() != null) {
            metadados.put(MetadadosTrecho.ROTULO, trecho.rotulo());
        }
        if (trecho.secao() != null) {
            metadados.put(MetadadosTrecho.SECAO, trecho.secao());
        }

        Document documentoDoVectorStore = Document.builder().text(trecho.texto()).metadata(metadados).build();
        documentoDoVectorStore.setContentFormatter(FORMATO_DO_EMBEDDING);
        return documentoDoVectorStore;
    }

    /** Remove caminhos ("C:\pasta\arquivo.pdf" vira "arquivo.pdf") e limita o tamanho. */
    private static String limparNomeDoArquivo(String nomeOriginal) {
        String nome = StringUtils.getFilename(StringUtils.cleanPath(nomeOriginal == null ? "" : nomeOriginal));
        if (!StringUtils.hasText(nome)) {
            return "documento.pdf";
        }
        return nome.length() > 255 ? nome.substring(nome.length() - 255) : nome;
    }

    /** "Regimento_Interno-2019.pdf" vira "Regimento Interno 2019". */
    private static String tituloPeloNomeDoArquivo(String nomeArquivo) {
        String semExtensao = nomeArquivo.replaceFirst("(?i)\\.pdf$", "");
        String titulo = semExtensao.replaceAll("[_\\-]+", " ").strip();
        if (titulo.isEmpty()) {
            return "Documento sem título";
        }
        return titulo.length() > 200 ? titulo.substring(0, 200) : titulo;
    }
}

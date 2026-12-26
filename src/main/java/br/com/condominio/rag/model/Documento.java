package br.com.condominio.rag.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Entidade JPA: cada PDF enviado vira uma linha da tabela "documento".
 *
 * <p>Os trechos do documento (com os embeddings) ficam em outra tabela, "trecho", gerenciada pelo
 * {@code VectorStore} do Spring AI. A ligação entre os dois é o id do documento, guardado nos
 * metadados de cada trecho.
 */
@Entity
@Table(name = "documento")
public class Documento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Código do navegador que enviou o documento. Só ele pode ver, consultar e apagar. */
    @Column(nullable = false)
    private UUID visitante;

    @Column(nullable = false, length = 200)
    private String titulo;

    // EnumType.STRING grava "REGIMENTO" em vez de um número: o banco fica legível
    // e reordenar o enum no futuro não bagunça os dados.
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoDocumento tipo;

    /** Data da assembleia (atas) ou da aprovação do documento. Ajuda a IA a saber qual regra é mais recente. */
    @Column(name = "data_documento")
    private LocalDate dataDocumento;

    @Column(name = "nome_arquivo", nullable = false)
    private String nomeArquivo;

    @Column(nullable = false)
    private int paginas;

    @Column(name = "quantidade_trechos", nullable = false)
    private int quantidadeTrechos;

    @Column(name = "enviado_em", nullable = false)
    private Instant enviadoEm;

    /** Construtor vazio exigido pelo JPA. "protected" para ninguém usar por engano. */
    protected Documento() {
    }

    public Documento(UUID visitante, String titulo, TipoDocumento tipo, LocalDate dataDocumento,
                     String nomeArquivo, int paginas, int quantidadeTrechos) {
        this.visitante = visitante;
        this.titulo = titulo;
        this.tipo = tipo;
        this.dataDocumento = dataDocumento;
        this.nomeArquivo = nomeArquivo;
        this.paginas = paginas;
        this.quantidadeTrechos = quantidadeTrechos;
        this.enviadoEm = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public UUID getVisitante() {
        return visitante;
    }

    public String getTitulo() {
        return titulo;
    }

    public TipoDocumento getTipo() {
        return tipo;
    }

    public LocalDate getDataDocumento() {
        return dataDocumento;
    }

    public String getNomeArquivo() {
        return nomeArquivo;
    }

    public int getPaginas() {
        return paginas;
    }

    public int getQuantidadeTrechos() {
        return quantidadeTrechos;
    }

    public Instant getEnviadoEm() {
        return enviadoEm;
    }
}

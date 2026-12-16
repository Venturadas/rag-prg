package br.com.condominio.rag.model;

/**
 * Os três tipos de documento que o condomínio usa.
 *
 * <p>O tipo importa para a resposta: a Convenção vale mais que o Regimento Interno, e uma ata
 * recente pode ter mudado uma regra antiga. Essa hierarquia é explicada para a IA no prompt.
 */
public enum TipoDocumento {

    CONVENCAO("Convenção"),
    REGIMENTO("Regimento Interno"),
    ATA("Ata de assembleia");

    /** Nome amigável, usado no texto que vai para a IA. */
    private final String descricao;

    TipoDocumento(String descricao) {
        this.descricao = descricao;
    }

    public String getDescricao() {
        return descricao;
    }
}

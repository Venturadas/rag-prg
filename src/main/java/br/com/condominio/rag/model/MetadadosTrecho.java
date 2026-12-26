package br.com.condominio.rag.model;

/**
 * Nomes dos metadados guardados junto de cada trecho no pgvector (coluna "metadata", em JSON).
 *
 * <p>Ficam num lugar só porque são escritos no envio do documento ({@code DocumentoService})
 * e lidos na hora de montar a citação ({@code PerguntaService}). Um nome digitado diferente
 * em cada lado seria um bug silencioso.
 */
public final class MetadadosTrecho {

    public static final String DOCUMENTO_ID = "documentoId";
    public static final String VISITANTE = "visitante";
    public static final String TITULO = "titulo";
    public static final String TIPO = "tipo";
    public static final String DATA_DOCUMENTO = "dataDocumento";
    public static final String ROTULO = "rotulo";
    public static final String SECAO = "secao";
    public static final String PAGINA_INICIAL = "paginaInicial";
    public static final String PAGINA_FINAL = "paginaFinal";

    private MetadadosTrecho() {
        // Só constantes: não faz sentido criar objetos desta classe.
    }
}

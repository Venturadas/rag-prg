package br.com.condominio.rag.suporte;

import org.springframework.ai.document.Document;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Modelo de embeddings falso e determinístico: não chama API nenhuma nem gasta dinheiro.
 *
 * <p>Cada palavra vira trigramas de letras ("obras" → "#ob", "obr", "bra", "ras", "as#") e cada
 * trigrama soma 1 numa posição do vetor. Textos que compartilham pedaços de palavras ("obra" e
 * "obras", "sábado" e "sábados") ficam parecidos. É bem mais simples que um modelo de verdade, mas
 * basta para testar a busca por similaridade no pgvector de ponta a ponta.
 */
public class EmbeddingFalso implements EmbeddingModel {

    public static final int DIMENSOES = 1536;

    private volatile String textoQueFazFalhar;

    /** Simula a API fora do ar quando algum texto a embutir contiver a palavra informada. */
    public void falharQuandoTextoContiver(String texto) {
        this.textoQueFazFalhar = texto;
    }

    public void voltarAoNormal() {
        this.textoQueFazFalhar = null;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest requisicao) {
        List<String> textos = requisicao.getInstructions();
        List<Embedding> embeddings = new ArrayList<>();
        for (int i = 0; i < textos.size(); i++) {
            String texto = textos.get(i);
            if (textoQueFazFalhar != null && texto.contains(textoQueFazFalhar)) {
                throw new IllegalStateException("API de embeddings fora do ar (simulação)");
            }
            embeddings.add(new Embedding(vetor(texto), i));
        }
        return new EmbeddingResponse(embeddings);
    }

    @Override
    public float[] embed(Document documento) {
        return vetor(getEmbeddingContent(documento));
    }

    /** Igual ao modelo da OpenAI: o texto embutido inclui os metadados permitidos. */
    @Override
    public String getEmbeddingContent(Document documento) {
        return documento.getFormattedContent(MetadataMode.EMBED);
    }

    @Override
    public int dimensions() {
        return DIMENSOES;
    }

    static float[] vetor(String texto) {
        float[] vetor = new float[DIMENSOES];
        String semAcentos = Normalizer.normalize(texto.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        for (String palavra : semAcentos.split("[^a-z0-9]+")) {
            if (palavra.length() < 3) {
                continue;
            }
            String comBordas = "#" + palavra + "#";
            for (int i = 0; i + 3 <= comBordas.length(); i++) {
                vetor[Math.floorMod(comBordas.substring(i, i + 3).hashCode(), DIMENSOES)] += 1;
            }
        }
        return normalizarTamanho(vetor);
    }

    /** Vetor de tamanho 1 (a distância de cosseno não aceita vetor zerado). */
    private static float[] normalizarTamanho(float[] vetor) {
        double soma = 0;
        for (float valor : vetor) {
            soma += valor * valor;
        }
        if (soma == 0) {
            vetor[0] = 1;
            return vetor;
        }
        float norma = (float) Math.sqrt(soma);
        for (int i = 0; i < vetor.length; i++) {
            vetor[i] /= norma;
        }
        return vetor;
    }
}

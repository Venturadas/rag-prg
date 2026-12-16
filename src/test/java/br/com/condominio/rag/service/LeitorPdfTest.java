package br.com.condominio.rag.service;

import br.com.condominio.rag.exception.ArquivoInvalidoException;
import br.com.condominio.rag.model.PaginaPdf;
import br.com.condominio.rag.suporte.PdfDeTeste;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LeitorPdfTest {

    private final LeitorPdf leitor = new LeitorPdf();

    @Test
    void lePaginaPorPaginaComAcentosESimbolos() {
        List<PaginaPdf> paginas = leitor.lerPaginas(PdfDeTeste.regimentoDeExemplo());

        assertThat(paginas).extracting(PaginaPdf::numero).containsExactly(1, 2);
        assertThat(paginas.get(0).texto()).contains("Art. 20. É permitida a permanência de animais");
        assertThat(paginas.get(1).texto()).contains("§ 1º É proibida a realização de obras barulhentas");
    }

    @Test
    void recusaArquivoQueNaoEPdf() {
        byte[] planilha = "nome;valor\nportão;10".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> leitor.lerPaginas(planilha))
                .isInstanceOf(ArquivoInvalidoException.class)
                .hasMessageContaining("não é um PDF");
    }

    @Test
    void recusaPdfSemTextoComoUmaDigitalizacao() {
        assertThatThrownBy(() -> leitor.lerPaginas(PdfDeTeste.semTexto()))
                .isInstanceOf(ArquivoInvalidoException.class)
                .hasMessageContaining("não tem texto selecionável");
    }
}

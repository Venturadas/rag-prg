package br.com.condominio.rag.suporte;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * Gera PDFs de verdade, em memória, para os testes (assim não precisamos versionar arquivos binários).
 */
public final class PdfDeTeste {

    private PdfDeTeste() {
    }

    /** Cada item da lista é uma página; cada "\n" dentro dele é uma linha. */
    public static byte[] criar(List<String> paginas) {
        try (PDDocument pdf = new PDDocument(); ByteArrayOutputStream saida = new ByteArrayOutputStream()) {
            PDType1Font fonte = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String textoDaPagina : paginas) {
                PDPage pagina = new PDPage(PDRectangle.A4);
                pdf.addPage(pagina);
                try (PDPageContentStream conteudo = new PDPageContentStream(pdf, pagina)) {
                    conteudo.beginText();
                    conteudo.setFont(fonte, 10);
                    conteudo.setLeading(14);
                    conteudo.newLineAtOffset(50, 800);
                    for (String linha : textoDaPagina.split("\n")) {
                        conteudo.showText(linha);
                        conteudo.newLine();
                    }
                    conteudo.endText();
                }
            }
            pdf.save(saida);
            return saida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Um PDF com uma página em branco: simula um documento escaneado (só imagem, sem texto). */
    public static byte[] semTexto() {
        try (PDDocument pdf = new PDDocument(); ByteArrayOutputStream saida = new ByteArrayOutputStream()) {
            pdf.addPage(new PDPage(PDRectangle.A4));
            pdf.save(saida);
            return saida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Um regimento curto e realista, usado em vários testes. */
    public static byte[] regimentoDeExemplo() {
        return criar(List.of(
                """
                REGIMENTO INTERNO DO CONDOMÍNIO EDIFÍCIO SOLAR DAS FLORES
                CAPÍTULO I
                DOS ANIMAIS DE ESTIMAÇÃO
                Art. 20. É permitida a permanência de animais de estimação nas unidades,
                desde que não perturbem o sossego dos vizinhos.
                Parágrafo único. Os animais devem circular no colo ou na coleira nas áreas comuns.
                CAPÍTULO II
                DA PISCINA
                Art. 21. A piscina funciona de terça a domingo, das 9h às 21h.""",
                """
                CAPÍTULO III
                DAS OBRAS E REFORMAS
                Art. 34. As obras nas unidades somente poderão ser realizadas de segunda a sexta-feira,
                das 8h às 17h, e aos sábados, das 8h às 12h.
                § 1º É proibida a realização de obras barulhentas aos domingos e feriados.
                § 2º O condômino deverá avisar a administração com 48 horas de antecedência."""));
    }
}

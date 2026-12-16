package br.com.condominio.rag.service;

import br.com.condominio.rag.exception.ArquivoInvalidoException;
import br.com.condominio.rag.model.PaginaPdf;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Extrai o texto de um PDF, página por página, usando o Apache PDFBox.
 *
 * <p>Separar por página é o que permite citar "pág. 7" depois.
 */
@Component
public class LeitorPdf {

    /** Todo PDF começa com esses bytes. Conferir isso é mais confiável que confiar no Content-Type enviado. */
    private static final byte[] ASSINATURA_PDF = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    /** Convenção e regimento raramente passam de 100 páginas; o limite evita arquivos abusivos. */
    private static final int LIMITE_DE_PAGINAS = 300;

    /** Menos que isso, no documento inteiro, indica PDF escaneado (imagem sem texto). */
    private static final int MINIMO_DE_CARACTERES = 50;

    public List<PaginaPdf> lerPaginas(byte[] conteudo) {
        if (!comecaComAssinaturaPdf(conteudo)) {
            throw new ArquivoInvalidoException("O arquivo enviado não é um PDF válido.");
        }

        // try-with-resources: o PDDocument é fechado mesmo se der erro no meio (libera memória).
        try (PDDocument pdf = Loader.loadPDF(conteudo)) {
            int totalDePaginas = pdf.getNumberOfPages();
            if (totalDePaginas > LIMITE_DE_PAGINAS) {
                throw new ArquivoInvalidoException(
                        "O PDF tem " + totalDePaginas + " páginas; o limite é " + LIMITE_DE_PAGINAS + ".");
            }

            PDFTextStripper extrator = new PDFTextStripper();
            List<PaginaPdf> paginas = new ArrayList<>(totalDePaginas);
            for (int numero = 1; numero <= totalDePaginas; numero++) {
                extrator.setStartPage(numero);
                extrator.setEndPage(numero);
                paginas.add(new PaginaPdf(numero, extrator.getText(pdf)));
            }

            garantirQueTemTexto(paginas);
            return paginas;
        } catch (InvalidPasswordException e) {
            throw new ArquivoInvalidoException("O PDF está protegido por senha. Envie uma versão sem senha.");
        } catch (IOException e) {
            throw new ArquivoInvalidoException("Não foi possível ler o PDF. O arquivo pode estar corrompido.");
        }
    }

    private static boolean comecaComAssinaturaPdf(byte[] conteudo) {
        return conteudo != null
                && conteudo.length >= ASSINATURA_PDF.length
                && Arrays.equals(conteudo, 0, ASSINATURA_PDF.length, ASSINATURA_PDF, 0, ASSINATURA_PDF.length);
    }

    private static void garantirQueTemTexto(List<PaginaPdf> paginas) {
        long caracteres = paginas.stream()
                .mapToLong(pagina -> pagina.texto().chars().filter(c -> !Character.isWhitespace(c)).count())
                .sum();
        if (caracteres < MINIMO_DE_CARACTERES) {
            throw new ArquivoInvalidoException(
                    "O PDF não tem texto selecionável (provavelmente é uma digitalização). "
                            + "Esta versão ainda não faz OCR: envie um PDF gerado a partir do documento de texto.");
        }
    }
}

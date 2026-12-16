package br.com.condominio.rag.service;

import br.com.condominio.rag.model.PaginaPdf;
import br.com.condominio.rag.model.Trecho;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Testes do divisor de documentos. Cada teste descreve um comportamento esperado com um texto
 * parecido com o de um regimento ou ata real.
 */
class DivisorJuridicoTest {

    private final DivisorJuridico divisor = new DivisorJuridico();

    @Test
    void cadaArtigoViraUmTrechoComOCapituloAQuePertence() {
        List<Trecho> trechos = dividir("""
                REGIMENTO INTERNO DO CONDOMÍNIO EDIFÍCIO SOLAR
                CAPÍTULO I
                DAS DISPOSIÇÕES GERAIS
                Art. 1º Este Regimento disciplina o uso das áreas comuns.
                Art. 2º Todos os moradores devem cumprir este Regimento.
                Parágrafo único. Os inquilinos também estão sujeitos a ele.
                CAPÍTULO II - DAS OBRAS E REFORMAS
                Art. 3º As obras nas unidades só podem ser feitas de segunda a sexta,
                das 8h às 17h, e aos sábados, das 8h às 12h.
                § 1º É proibido fazer obras aos domingos e feriados.""");

        assertThat(trechos).extracting(Trecho::rotulo)
                .containsExactly(null, "Art. 1º", "Art. 2º", "Art. 3º");

        // O título do documento (antes do primeiro artigo) vira um trecho sem rótulo.
        assertThat(trechos.get(0).texto()).isEqualTo("REGIMENTO INTERNO DO CONDOMÍNIO EDIFÍCIO SOLAR");

        // Capítulo com o nome na linha de baixo e capítulo com o nome na mesma linha.
        assertThat(trechos.get(1).secao()).isEqualTo("CAPÍTULO I – DAS DISPOSIÇÕES GERAIS");
        assertThat(trechos.get(3).secao()).isEqualTo("CAPÍTULO II – DAS OBRAS E REFORMAS");

        // Artigo curto fica inteiro, com o parágrafo único junto; os títulos de capítulo não entram no texto.
        assertThat(trechos.get(2).texto()).isEqualTo(
                "Art. 2º Todos os moradores devem cumprir este Regimento.\n"
                        + "Parágrafo único. Os inquilinos também estão sujeitos a ele.");

        // Linhas quebradas pela largura da página são juntadas; o § começa em linha nova.
        assertThat(trechos.get(3).texto()).isEqualTo(
                "Art. 3º As obras nas unidades só podem ser feitas de segunda a sexta, "
                        + "das 8h às 17h, e aos sábados, das 8h às 12h.\n"
                        + "§ 1º É proibido fazer obras aos domingos e feriados.");
    }

    @Test
    void referenciaALeiNoComecoDaLinhaNaoViraArtigoNovo() {
        List<Trecho> trechos = dividir("""
                Art. 5º São deveres do condômino, além dos previstos no
                Art. 1.336 do Código Civil, os seguintes:
                I - respeitar o horário de silêncio, conforme o
                Art. 6º, § 2º, deste Regimento;
                II - manter a fachada, como diz o
                art. 7º da Convenção.
                Transcrição da lei:
                Art. 1.336. São deveres do condômino contribuir para as despesas.
                Art. 6º O horário de silêncio vai das 22h às 8h.""");

        assertThat(trechos).extracting(Trecho::rotulo).containsExactly("Art. 5º", "Art. 6º");
        assertThat(trechos.get(0).texto())
                .contains("Art. 1.336 do Código Civil")
                .contains("Art. 6º, § 2º, deste Regimento")
                .contains("art. 7º da Convenção")
                .contains("Art. 1.336. São deveres do condômino")
                // Itens de lista começam em linha nova para a citação ficar legível.
                .contains("\nI - respeitar")
                .contains("\nII - manter");
    }

    @Test
    void documentoQueNaoComecaNoArtigoPrimeiroEComNumeracaoPuladaTambemEDividido() {
        // Ex.: um extrato do regimento só com os artigos que interessam.
        List<Trecho> trechos = dividir("""
                Art. 20. É permitido ter animais de estimação.
                Art. 21. A piscina funciona de terça a domingo.
                Art. 34. As obras só podem ser feitas em dias úteis.""");

        assertThat(trechos).extracting(Trecho::rotulo).containsExactly("Art. 20", "Art. 21", "Art. 34");
    }

    @Test
    void artigoQueContinuaNaProximaPaginaGuardaAsDuasPaginas() {
        List<Trecho> trechos = divisor.dividir(List.of(
                new PaginaPdf(1, "Art. 1º O salão de festas pode ser reservado\ncom 7 dias de antecedência,"),
                new PaginaPdf(2, "mediante pagamento da taxa de limpeza.\nArt. 2º A reserva é pessoal.")));

        assertThat(trechos).hasSize(2);
        assertThat(trechos.get(0).texto()).isEqualTo("Art. 1º O salão de festas pode ser reservado "
                + "com 7 dias de antecedência, mediante pagamento da taxa de limpeza.");
        assertThat(trechos.get(0).paginaInicial()).isEqualTo(1);
        assertThat(trechos.get(0).paginaFinal()).isEqualTo(2);
        assertThat(trechos.get(1).paginaInicial()).isEqualTo(2);
    }

    @Test
    void removeCabecalhoERodapeQueSeRepetemEmTodasAsPaginas() {
        List<PaginaPdf> paginas = IntStream.rangeClosed(1, 4)
                .mapToObj(numero -> new PaginaPdf(numero, """
                        Condomínio Edifício Solar – Regimento Interno
                        Art. %dº Regra número %d do condomínio.
                        Página %d de 4""".formatted(numero, numero, numero)))
                .toList();

        List<Trecho> trechos = divisor.dividir(paginas);

        assertThat(trechos).extracting(Trecho::rotulo).containsExactly("Art. 1º", "Art. 2º", "Art. 3º", "Art. 4º");
        assertThat(trechos).allSatisfy(trecho -> {
            assertThat(trecho.texto()).doesNotContain("Página");
            assertThat(trecho.texto()).doesNotContain("Condomínio Edifício Solar");
        });
    }

    @Test
    void artigoLongoEDivididoPelosParagrafos() {
        String frase = "O condômino deve observar as normas de segurança e de convivência. ";
        List<Trecho> trechos = dividir("Art. 10. Caput do artigo. " + frase.repeat(12) + "\n"
                + "§ 1º Primeiro parágrafo. " + frase.repeat(12) + "\n"
                + "§ 2º Segundo parágrafo. " + frase.repeat(12));

        assertThat(trechos).extracting(Trecho::rotulo)
                .containsExactly("Art. 10", "Art. 10, § 1º", "Art. 10, § 2º");
        assertThat(trechos).allSatisfy(trecho ->
                assertThat(trecho.texto().length()).isLessThanOrEqualTo(DivisorJuridico.TAMANHO_MAXIMO));
        assertThat(trechos.get(1).texto()).startsWith("§ 1º Primeiro parágrafo.");
    }

    @Test
    void textoSemArtigosNemItensViraBlocosQueTerminamNoFimDeUmaFrase() {
        List<String> frases = new ArrayList<>();
        for (int i = 1; i <= 60; i++) {
            frases.add("Em seguida, a assembleia discutiu o assunto número " + i + " e aprovou a proposta por maioria.");
        }
        List<Trecho> trechos = dividir(String.join("\n", frases));

        assertThat(trechos).hasSizeGreaterThan(1);
        assertThat(trechos).allSatisfy(trecho -> {
            assertThat(trecho.rotulo()).isNull();
            assertThat(trecho.texto().length()).isLessThanOrEqualTo(DivisorJuridico.TAMANHO_MAXIMO);
            assertThat(trecho.texto()).endsWith(".");
        });
        // Nada se perde na divisão: todas as frases aparecem em algum trecho.
        String tudo = String.join(" ", trechos.stream().map(Trecho::texto).toList());
        assertThat(frases).allSatisfy(frase -> assertThat(tudo).contains(frase));
    }

    @Test
    void ataEDivididaPelosItensDaPauta() {
        List<Trecho> trechos = dividir("""
                ATA DA ASSEMBLEIA GERAL EXTRAORDINÁRIA
                Aos doze dias do mês de março de 2024 reuniram-se os condôminos para deliberar sobre
                1) horário de obras; 2) carregadores para carros elétricos.
                Item 1. Horário de obras aos sábados. A assembleia aprovou o horário das 8h às 14h,
                alterando o Art. 10 do Regimento Interno.
                Item 2. Carregadores para carros elétricos. A instalação foi autorizada.""");

        assertThat(trechos).extracting(Trecho::rotulo).containsExactly(null, "Item 1", "Item 2");
        assertThat(trechos.get(1).texto()).isEqualTo("Item 1. Horário de obras aos sábados. A assembleia aprovou "
                + "o horário das 8h às 14h, alterando o Art. 10 do Regimento Interno.");
    }

    @Test
    void numeroDaPaginaSaiMesmoEmDocumentoDeUmaPaginaSo() {
        List<Trecho> trechos = dividir("""
                Art. 1º A garagem tem uma vaga por unidade.
                Página 1 de 1""");

        assertThat(trechos).singleElement()
                .extracting(Trecho::texto)
                .isEqualTo("Art. 1º A garagem tem uma vaga por unidade.");
    }

    @Test
    void palavraComHifenPartidaEntreLinhasEColadaSemEspaco() {
        List<Trecho> trechos = dividir("Art. 1º A coleta de lixo acontece toda segunda-\nfeira à noite.");

        assertThat(trechos.getFirst().texto()).isEqualTo("Art. 1º A coleta de lixo acontece toda segunda-feira à noite.");
    }

    private List<Trecho> dividir(String textoDeUmaPagina) {
        return divisor.dividir(List.of(new PaginaPdf(1, textoDeUmaPagina)));
    }
}

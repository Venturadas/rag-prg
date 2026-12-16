package br.com.condominio.rag.service;

import br.com.condominio.rag.model.PaginaPdf;
import br.com.condominio.rag.model.Trecho;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Divide o texto de um documento em trechos que fazem sentido sozinhos. É o coração da ingestão.
 *
 * <p><b>Por que não cortar a cada N caracteres?</b> Convenção e regimento são organizados em artigos
 * ("Art. 34", "§ 1º"). Um corte cego parte um artigo ao meio: a busca encontra metade da regra e a
 * citação perde o sentido. Por isso o texto é dividido seguindo a estrutura jurídica:
 * <ol>
 *   <li>Remove cabeçalhos e rodapés que se repetem em todas as páginas ("Página 3 de 12").</li>
 *   <li>Cada artigo vira um trecho, guardando o capítulo a que pertence. Nas atas, cada item da
 *       pauta ("Item 1.") faz o papel do artigo.</li>
 *   <li>Artigo longo demais é dividido pelos parágrafos (§).</li>
 *   <li>Texto sem essa estrutura (preâmbulo, abertura da ata) é agrupado em blocos de tamanho
 *       parecido, cortando no fim de uma frase.</li>
 * </ol>
 */
@Component
public class DivisorJuridico {

    /** Teto de um trecho. Acima disso ele mistura assuntos demais e a busca fica imprecisa. */
    static final int TAMANHO_MAXIMO = 2000;

    /** Tamanho que buscamos ao agrupar texto sem estrutura (atas). */
    static final int TAMANHO_ALVO = 1200;

    /** A partir daqui o número é de artigo de lei (o Código Civil vai até o Art. 2.046), não do condomínio. */
    private static final int NUMERO_DE_ARTIGO_DE_LEI = 1000;

    /** Quantas linhas do topo e do pé de cada página são candidatas a cabeçalho/rodapé. */
    private static final int LINHAS_DE_BORDA = 2;

    /**
     * Início de artigo: "Art. 1º O condômino...", "Art 2 - ...", "ARTIGO 3° ...", "Art. 10. ...".
     * Grupo 1 = número (aceita "1.336"); grupo 2 = o resto da linha.
     * Só aceita "Art" com A maiúsculo: no meio de uma frase a referência costuma vir como "art. 5º".
     */
    private static final Pattern ARTIGO = Pattern.compile(
            "^(?:Art\\.?|ART\\.?|Artigo|ARTIGO)\\s*(\\d{1,4}(?:\\.\\d{3})?)\\s*[º°ªo]?\\s*(.*)$");

    /** Parágrafo de artigo: "§ 1º", "§2º", "Parágrafo único", "PARÁGRAFO ÚNICO", "Parágrafo 2º". */
    private static final Pattern PARAGRAFO = Pattern.compile(
            "^(?:§\\s*(\\d{1,3})|(?:Par[áa]grafo|PAR[ÁA]GRAFO)\\s+(?:(\\d{1,3})|[ÚúU][Nn][Ii][Cc][Oo]))");

    /** Item de lista dentro de um artigo: "I -", "II –", "a)", "1)". */
    private static final Pattern ITEM = Pattern.compile(
            "^(?:[IVXLC]{1,6}\\s*[-–—.)]\\s|[a-z]\\)\\s|\\d{1,2}\\)\\s)");

    /** Título de seção: "CAPÍTULO V", "Capítulo II - Das Obras", "TÍTULO I", "SEÇÃO ÚNICA". */
    private static final Pattern SECAO = Pattern.compile(
            "^((?:CAP[ÍI]TULO|Cap[íi]tulo|T[ÍI]TULO|T[íi]tulo|SE[ÇC][ÃA]O|Se[çc][ãa]o)\\s+"
                    + "(?:[IVXLCDM]+|\\d+|[ÚU]NIC[OA]|[Úú]nic[oa]))\\b\\s*[-–—:.]?\\s*(.*)$");

    /** Item da pauta de uma ata: "Item 1.", "ITEM 2 -", "Item 03:". */
    private static final Pattern ITEM_DE_PAUTA = Pattern.compile("^(?:Item|ITEM)\\s+(\\d{1,2})\\s*[.:)\\-–—]");

    /** Linha que é só o número da página: "7", "- 7 -", "Página 7 de 12", "pág. 7/12". */
    private static final Pattern NUMERO_DE_PAGINA = Pattern.compile(
            "(?i)^[-–—]?\\s*(?:p[áa]g(?:ina)?\\.?\\s*)?\\d{1,4}(?:\\s*(?:de|/)\\s*\\d{1,4})?\\s*[-–—]?$");

    /** Uma linha do PDF e a página de onde ela veio. */
    private record Linha(int pagina, String texto) {
    }

    /**
     * Linhas seguidas que pertencem à mesma unidade numerada (artigo ou item de pauta), ou ao
     * mesmo texto corrido sem numeração (rótulo {@code null}).
     */
    private static final class Bloco {
        private final String rotulo;
        private final String secao;
        private final List<Linha> linhas = new ArrayList<>();

        private Bloco(String rotulo, String secao) {
            this.rotulo = rotulo;
            this.secao = secao;
        }

        private boolean ehNumerado() {
            return rotulo != null;
        }
    }

    public List<Trecho> dividir(List<PaginaPdf> paginas) {
        List<Linha> linhas = removerCabecalhosERodapes(paginas);

        List<Trecho> trechos = new ArrayList<>();
        for (Bloco bloco : agruparEmBlocos(linhas)) {
            if (bloco.ehNumerado()) {
                trechos.addAll(dividirBlocoNumerado(bloco));
            } else {
                trechos.addAll(agruparPorTamanho(bloco.linhas, null, bloco.secao));
            }
        }
        return trechos;
    }

    // ===== Etapa 1: cabeçalhos e rodapés =====

    private static List<Linha> removerCabecalhosERodapes(List<PaginaPdf> paginas) {
        List<List<String>> linhasPorPagina = paginas.stream()
                .map(pagina -> pagina.texto().lines().map(String::strip).toList())
                .toList();
        Set<String> repetidas = linhasRepetidasNasBordas(linhasPorPagina);

        List<Linha> resultado = new ArrayList<>();
        for (int i = 0; i < paginas.size(); i++) {
            List<String> linhasDaPagina = linhasPorPagina.get(i);
            Set<Integer> bordas = indicesDasBordas(linhasDaPagina);
            for (int j = 0; j < linhasDaPagina.size(); j++) {
                String texto = linhasDaPagina.get(j);
                // Número de página sai sempre; o resto, só se repetir em várias páginas.
                boolean cabecalhoOuRodape = bordas.contains(j)
                        && (NUMERO_DE_PAGINA.matcher(texto).matches() || repetidas.contains(normalizar(texto)));
                if (!cabecalhoOuRodape) {
                    resultado.add(new Linha(paginas.get(i).numero(), texto));
                }
            }
        }
        return resultado;
    }

    /**
     * Linhas que aparecem no topo ou no pé de boa parte das páginas. Só olhamos as bordas da página
     * para não apagar por engano um texto que se repete no corpo. Linhas que abrem artigo, parágrafo
     * ou capítulo nunca contam: como os números viram "#", "Art. 2º Regra..." e "Art. 3º Regra..."
     * pareceriam a mesma linha repetida numa página curta.
     */
    private static Set<String> linhasRepetidasNasBordas(List<List<String>> linhasPorPagina) {
        if (linhasPorPagina.size() < 3) {
            return Set.of(); // com poucas páginas não dá para distinguir repetição de coincidência
        }
        Map<String, Integer> paginasEmQueAparece = new HashMap<>();
        for (List<String> linhas : linhasPorPagina) {
            Set<String> daPagina = new HashSet<>();
            for (int indice : indicesDasBordas(linhas)) {
                String linha = linhas.get(indice);
                if (!ehLinhaEstrutural(linha)) {
                    daPagina.add(normalizar(linha));
                }
            }
            daPagina.forEach(linha -> paginasEmQueAparece.merge(linha, 1, Integer::sum));
        }
        int minimoDePaginas = Math.max(3, (int) Math.ceil(linhasPorPagina.size() * 0.6));
        return paginasEmQueAparece.entrySet().stream()
                .filter(entrada -> entrada.getValue() >= minimoDePaginas)
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    /** Posições das primeiras e últimas linhas com texto da página. */
    private static Set<Integer> indicesDasBordas(List<String> linhas) {
        List<Integer> comTexto = IntStream.range(0, linhas.size())
                .filter(i -> !linhas.get(i).isEmpty())
                .boxed()
                .toList();
        Set<Integer> bordas = new HashSet<>();
        int quantidade = comTexto.size();
        for (int k = 0; k < Math.min(LINHAS_DE_BORDA, quantidade); k++) {
            bordas.add(comTexto.get(k));
            bordas.add(comTexto.get(quantidade - 1 - k));
        }
        return bordas;
    }

    private static boolean ehLinhaEstrutural(String linha) {
        return numeroDoArtigo(linha) != null
                || PARAGRAFO.matcher(linha).lookingAt()
                || SECAO.matcher(linha).matches()
                || ITEM_DE_PAUTA.matcher(linha).lookingAt();
    }

    /** "Página 3 de 12" e "Página 4 de 12" viram a mesma coisa: "página # de #". */
    private static String normalizar(String linha) {
        return linha.toLowerCase(Locale.ROOT).replaceAll("\\d+", "#").replaceAll("\\s+", " ").strip();
    }

    // ===== Etapa 2: blocos por artigo (ou item de pauta) e por seção =====

    private static List<Bloco> agruparEmBlocos(List<Linha> linhas) {
        List<Bloco> blocos = new ArrayList<>();
        String secaoAtual = null;
        Bloco atual = new Bloco(null, null);
        int ultimoArtigo = 0;
        int ultimoItemDePauta = 0;

        for (int i = 0; i < linhas.size(); i++) {
            String texto = linhas.get(i).texto();

            Matcher secao = SECAO.matcher(texto);
            if (secao.matches()) {
                String titulo = secao.group(2).strip();
                // O nome da seção costuma vir na linha de baixo: "CAPÍTULO V" + "DAS OBRAS E REFORMAS".
                int proxima = proximaLinhaComTexto(linhas, i + 1);
                if (titulo.isEmpty() && proxima >= 0 && pareceTituloDeSecao(linhas.get(proxima).texto())) {
                    titulo = linhas.get(proxima).texto();
                    i = proxima;
                }
                secaoAtual = titulo.isEmpty() ? secao.group(1) : secao.group(1) + " – " + titulo;
                // O título da seção não entra em nenhum trecho, mas encerra o bloco anterior:
                // o que vier depois pertence à seção nova.
                adicionarSeTiverTexto(blocos, atual);
                atual = new Bloco(null, secaoAtual);
                continue;
            }

            Integer numero = numeroDoArtigo(texto);
            if (numero != null && continuaANumeracao(numero, ultimoArtigo)) {
                adicionarSeTiverTexto(blocos, atual);
                atual = new Bloco("Art. " + ordinal(numero), secaoAtual);
                ultimoArtigo = numero;
            }

            // Nas atas, cada item da pauta é uma deliberação: vira um trecho próprio, como um artigo.
            Matcher item = ITEM_DE_PAUTA.matcher(texto);
            if (item.lookingAt() && Integer.parseInt(item.group(1)) > ultimoItemDePauta) {
                ultimoItemDePauta = Integer.parseInt(item.group(1));
                adicionarSeTiverTexto(blocos, atual);
                atual = new Bloco("Item " + ultimoItemDePauta, secaoAtual);
            }
            atual.linhas.add(linhas.get(i));
        }
        adicionarSeTiverTexto(blocos, atual);
        return blocos;
    }

    /**
     * Se a linha começa um artigo, devolve o número dele; senão, {@code null}.
     *
     * <p>Depois do número, um artigo de verdade continua com pontuação ou com texto em maiúscula
     * ("Art. 34. As obras...", "Art. 34 - O condômino..."). Já "Art. 1.336 do Código Civil" e
     * "Art. 35, § 2º" são referências no meio de uma frase que caíram no começo da linha.
     */
    private static Integer numeroDoArtigo(String linha) {
        Matcher artigo = ARTIGO.matcher(linha);
        if (!artigo.matches()) {
            return null;
        }
        String resto = artigo.group(2);
        boolean comecaOTexto = resto.isEmpty()
                || ".-–—:)".indexOf(resto.charAt(0)) >= 0
                || Character.isUpperCase(resto.charAt(0));
        return comecaOTexto ? Integer.valueOf(artigo.group(1).replace(".", "")) : null;
    }

    /**
     * Aceita o artigo se a numeração sobe (ou recomeça em 1, quando há dois documentos no mesmo PDF).
     * Números de 4 dígitos nunca abrem artigo: em convenção e regimento eles são artigos de lei
     * transcritos no texto, como "Art. 1.336. São deveres do condômino..." (Código Civil).
     * Uma referência a um artigo anterior ("Art. 5º. ...") também não, porque o número desce.
     */
    private static boolean continuaANumeracao(int numero, int ultimoArtigo) {
        return numero == 1 || (numero > ultimoArtigo && numero < NUMERO_DE_ARTIGO_DE_LEI);
    }

    private static boolean pareceTituloDeSecao(String linha) {
        if (linha.length() > 150 || numeroDoArtigo(linha) != null) {
            return false;
        }
        boolean tudoEmMaiusculas = linha.equals(linha.toUpperCase(Locale.ROOT))
                && linha.chars().anyMatch(Character::isLetter);
        return tudoEmMaiusculas || linha.matches("^(?:Da|Do|Das|Dos|De)\\s.*");
    }

    private static int proximaLinhaComTexto(List<Linha> linhas, int inicio) {
        for (int i = inicio; i < linhas.size(); i++) {
            if (!linhas.get(i).texto().isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    private static void adicionarSeTiverTexto(List<Bloco> blocos, Bloco bloco) {
        if (temTexto(bloco.linhas)) {
            blocos.add(bloco);
        }
    }

    // ===== Etapa 3: blocos viram trechos =====

    /** Artigo ou item de pauta: cabe num trecho só, ou é dividido pelos parágrafos (§) e pelo tamanho. */
    private static List<Trecho> dividirBlocoNumerado(Bloco bloco) {
        if (juntarLinhas(bloco.linhas).length() <= TAMANHO_MAXIMO) {
            return List.of(criarTrecho(bloco.linhas, bloco.rotulo, bloco.secao));
        }

        // Bloco longo: o caput fica com o rótulo do artigo e cada parágrafo (§) vira um trecho.
        List<Trecho> trechos = new ArrayList<>();
        List<Linha> parte = new ArrayList<>();
        String rotuloDaParte = bloco.rotulo;
        for (Linha linha : bloco.linhas) {
            String paragrafo = rotuloDoParagrafo(linha.texto());
            if (paragrafo != null && temTexto(parte)) {
                trechos.addAll(agruparPorTamanho(parte, rotuloDaParte, bloco.secao));
                parte = new ArrayList<>();
                rotuloDaParte = bloco.rotulo + ", " + paragrafo;
            }
            parte.add(linha);
        }
        trechos.addAll(agruparPorTamanho(parte, rotuloDaParte, bloco.secao));
        return trechos;
    }

    /**
     * Junta linhas em trechos de até {@link #TAMANHO_MAXIMO} caracteres. Depois de passar de
     * {@link #TAMANHO_ALVO}, corta no primeiro fim de frase ou de parágrafo, para não partir uma frase.
     * Se um texto com rótulo render mais de um trecho, as partes são numeradas: "Art. 40 (parte 2)".
     */
    private static List<Trecho> agruparPorTamanho(List<Linha> linhas, String rotulo, String secao) {
        List<List<Linha>> grupos = new ArrayList<>();
        List<Linha> grupo = new ArrayList<>();
        int tamanho = 0;
        for (Linha linha : quebrarLinhasLongas(linhas)) {
            String texto = linha.texto();
            if (tamanho + texto.length() > TAMANHO_MAXIMO && temTexto(grupo)) {
                grupos.add(grupo);
                grupo = new ArrayList<>();
                tamanho = 0;
            }
            grupo.add(linha);
            tamanho += texto.length() + 1;
            if (tamanho >= TAMANHO_ALVO && terminaFraseOuParagrafo(texto)) {
                grupos.add(grupo);
                grupo = new ArrayList<>();
                tamanho = 0;
            }
        }
        grupos.add(grupo);

        List<List<Linha>> gruposComTexto = grupos.stream().filter(DivisorJuridico::temTexto).toList();
        List<Trecho> trechos = new ArrayList<>();
        for (int i = 0; i < gruposComTexto.size(); i++) {
            String rotuloDaParte = rotulo != null && gruposComTexto.size() > 1
                    ? rotulo + " (parte " + (i + 1) + ")"
                    : rotulo;
            trechos.add(criarTrecho(gruposComTexto.get(i), rotuloDaParte, secao));
        }
        return trechos;
    }

    /** Uma linha gigante (PDF sem quebras de linha) é cortada entre palavras. */
    private static List<Linha> quebrarLinhasLongas(List<Linha> linhas) {
        List<Linha> resultado = new ArrayList<>();
        for (Linha linha : linhas) {
            String restante = linha.texto();
            while (restante.length() > TAMANHO_ALVO) {
                int corte = restante.lastIndexOf(' ', TAMANHO_ALVO);
                if (corte <= 0) {
                    corte = TAMANHO_ALVO;
                }
                resultado.add(new Linha(linha.pagina(), restante.substring(0, corte).strip()));
                restante = restante.substring(corte).strip();
            }
            resultado.add(new Linha(linha.pagina(), restante));
        }
        return resultado;
    }

    private static Trecho criarTrecho(List<Linha> linhas, String rotulo, String secao) {
        List<Linha> comTexto = linhas.stream().filter(linha -> !linha.texto().isEmpty()).toList();
        return new Trecho(juntarLinhas(linhas), rotulo, secao,
                comTexto.getFirst().pagina(), comTexto.getLast().pagina());
    }

    /**
     * Junta as linhas do PDF num texto corrido. O PDF quebra a linha por causa da largura da página,
     * não do sentido; então juntamos com espaço, mas mantemos a quebra antes de artigo, de parágrafo
     * (§), de item de lista ("I -", "a)") e depois de uma linha em branco.
     */
    private static String juntarLinhas(List<Linha> linhas) {
        StringBuilder texto = new StringBuilder();
        boolean quebraPendente = false;
        for (Linha linha : linhas) {
            String atual = linha.texto();
            if (atual.isEmpty()) {
                quebraPendente = true;
                continue;
            }
            if (!texto.isEmpty()) {
                if (quebraPendente || comecaNovoItem(atual)) {
                    texto.append('\n');
                } else if (!terminaComHifenDePalavra(texto)) {
                    // Palavra com hífen partida entre linhas ("segunda-" + "feira") é colada sem espaço.
                    texto.append(' ');
                }
            }
            texto.append(atual);
            quebraPendente = false;
        }
        return texto.toString();
    }

    private static boolean comecaNovoItem(String linha) {
        return numeroDoArtigo(linha) != null
                || PARAGRAFO.matcher(linha).lookingAt()
                || ITEM.matcher(linha).lookingAt()
                || ITEM_DE_PAUTA.matcher(linha).lookingAt();
    }

    private static boolean terminaComHifenDePalavra(StringBuilder texto) {
        int tamanho = texto.length();
        return tamanho >= 2 && texto.charAt(tamanho - 1) == '-' && Character.isLetter(texto.charAt(tamanho - 2));
    }

    private static boolean terminaFraseOuParagrafo(String linha) {
        return linha.isEmpty() || linha.endsWith(".") || linha.endsWith(";") || linha.endsWith(":")
                || linha.endsWith("!") || linha.endsWith("?");
    }

    /** "§ 2º" ou "parágrafo único", se a linha começa um parágrafo de artigo; senão, {@code null}. */
    private static String rotuloDoParagrafo(String linha) {
        Matcher paragrafo = PARAGRAFO.matcher(linha);
        if (!paragrafo.lookingAt()) {
            return null;
        }
        String numero = paragrafo.group(1) != null ? paragrafo.group(1) : paragrafo.group(2);
        return numero != null ? "§ " + ordinal(Integer.parseInt(numero)) : "parágrafo único";
    }

    /** Padrão da redação de leis: ordinal até o nono ("Art. 9º"), cardinal a partir do décimo ("Art. 10"). */
    private static String ordinal(int numero) {
        return numero < 10 ? numero + "º" : String.valueOf(numero);
    }

    private static boolean temTexto(List<Linha> linhas) {
        return linhas.stream().anyMatch(linha -> !linha.texto().isEmpty());
    }
}

package br.com.condominio.rag;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Ponto de entrada do assistente de documentos do condomínio.
 *
 * <p>Como o código está organizado (cada pacote tem um papel só):
 * <ul>
 *   <li><b>controller</b>: recebe as requisições HTTP e devolve as respostas. Não tem regra de negócio.</li>
 *   <li><b>service</b>: as regras de negócio. Lê o PDF, divide em trechos, busca os trechos parecidos
 *       com a pergunta e conversa com a IA.</li>
 *   <li><b>repository</b>: acesso ao banco via JPA.</li>
 *   <li><b>model</b>: a entidade do banco e os objetos do domínio (página, trecho).</li>
 *   <li><b>dto</b>: o formato de entrada e saída da API. A entidade nunca é exposta diretamente.</li>
 *   <li><b>config</b> e <b>exception</b>: configurações (segurança, IA) e tratamento de erros num lugar só.</li>
 * </ul>
 *
 * <p>{@code @ConfigurationPropertiesScan} encontra e carrega o {@code RagProperties} (as configurações "rag.*").
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class CondominioRagApplication {

    public static void main(String[] args) {
        SpringApplication.run(CondominioRagApplication.class, args);
    }
}

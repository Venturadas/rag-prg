package br.com.condominio.rag.service;

import br.com.condominio.rag.config.RagProperties;
import br.com.condominio.rag.exception.LimiteExcedidoException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Teto de perguntas por minuto, somando todos os usuários.
 *
 * <p>Por que existe: cada pergunta custa dinheiro na API da IA, e o link é público. Sem um teto,
 * um script fazendo perguntas em loop gastaria todo o orçamento (OWASP API4: consumo de recursos
 * sem limite). É uma janela fixa de 1 minuto: simples de entender e suficiente para um condomínio.
 *
 * <p>Limitação consciente: o teto é global, então um abusador também bloqueia os outros por até um
 * minuto. Para separar por usuário seria preciso identificar cada um (login ou IP).
 */
@Component
public class LimiteDePerguntas {

    private static final Duration JANELA = Duration.ofMinutes(1);

    private final int limitePorMinuto;
    private final Clock relogio;

    private Instant inicioDaJanela;
    private int perguntasNaJanela;

    @Autowired
    public LimiteDePerguntas(RagProperties propriedades) {
        this(propriedades.limite().perguntasPorMinuto(), Clock.systemUTC());
    }

    /** Construtor usado nos testes, com um relógio controlado. */
    LimiteDePerguntas(int limitePorMinuto, Clock relogio) {
        this.limitePorMinuto = limitePorMinuto;
        this.relogio = relogio;
        this.inicioDaJanela = relogio.instant();
    }

    /**
     * Conta uma pergunta ou lança {@link LimiteExcedidoException}.
     * {@code synchronized}: várias requisições chegam ao mesmo tempo, e sem isso duas threads
     * poderiam ler e somar o contador juntas, perdendo contagens.
     */
    public synchronized void registrarPergunta() {
        Instant agora = relogio.instant();
        if (!agora.isBefore(inicioDaJanela.plus(JANELA))) {
            inicioDaJanela = agora;
            perguntasNaJanela = 0;
        }
        if (perguntasNaJanela >= limitePorMinuto) {
            throw new LimiteExcedidoException("Muitas perguntas agora. Espere um minuto e tente de novo.");
        }
        perguntasNaJanela++;
    }
}

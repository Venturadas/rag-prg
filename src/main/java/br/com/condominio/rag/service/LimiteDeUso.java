package br.com.condominio.rag.service;

import br.com.condominio.rag.config.RagProperties;
import br.com.condominio.rag.exception.LimiteExcedidoException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Teto de perguntas por minuto e de envios por hora, somando todos os visitantes.
 *
 * <p>Por que existe: cada pergunta e cada envio custam dinheiro na API da IA, e o site é aberto, sem
 * login. Sem um teto, um script em loop gastaria todo o orçamento e encheria o banco (OWASP API4:
 * consumo de recursos sem limite).
 *
 * <p>Limitação consciente: o teto é global, então um abusador também bloqueia os outros por um tempo.
 */
@Component
public class LimiteDeUso {

    private final Janela perguntas;
    private final Janela envios;

    @Autowired
    public LimiteDeUso(RagProperties propriedades) {
        this(propriedades.limite(), Clock.systemUTC());
    }

    /** Construtor usado nos testes, com um relógio controlado. */
    LimiteDeUso(RagProperties.Limite limite, Clock relogio) {
        this.perguntas = new Janela(limite.perguntasPorMinuto(), Duration.ofMinutes(1), relogio);
        this.envios = new Janela(limite.enviosPorHora(), Duration.ofHours(1), relogio);
    }

    public void registrarPergunta() {
        perguntas.contar("Muitas perguntas agora. Espere um minuto e tente de novo.");
    }

    public void registrarEnvio() {
        envios.contar("Muitos documentos enviados na última hora. Tente de novo mais tarde.");
    }

    /** Conta os usos num intervalo fixo; quando o intervalo acaba, a contagem volta a zero. */
    private static final class Janela {

        private final int maximo;
        private final Duration duracao;
        private final Clock relogio;

        private Instant inicio;
        private int usos;

        Janela(int maximo, Duration duracao, Clock relogio) {
            this.maximo = maximo;
            this.duracao = duracao;
            this.relogio = relogio;
            this.inicio = relogio.instant();
        }

        /**
         * Conta um uso ou lança {@link LimiteExcedidoException}.
         * {@code synchronized}: várias requisições chegam ao mesmo tempo, e sem isso duas threads
         * poderiam ler e somar o contador juntas, perdendo contagens.
         */
        synchronized void contar(String mensagemDeLimite) {
            Instant agora = relogio.instant();
            Instant fim = inicio.plus(duracao);
            if (!agora.isBefore(fim)) {
                inicio = agora;
                usos = 0;
            } else if (usos >= maximo) {
                throw new LimiteExcedidoException(mensagemDeLimite, Duration.between(agora, fim));
            }
            usos++;
        }
    }
}

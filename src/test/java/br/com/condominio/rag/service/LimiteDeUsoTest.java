package br.com.condominio.rag.service;

import br.com.condominio.rag.config.RagProperties;
import br.com.condominio.rag.exception.LimiteExcedidoException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LimiteDeUsoTest {

    private final RelogioDeTeste relogio = new RelogioDeTeste();
    private final LimiteDeUso limite = new LimiteDeUso(new RagProperties.Limite(3, 1), relogio);

    @Test
    void bloqueiaDepoisDoLimiteELiberaQuandoOMinutoPassa() {
        limite.registrarPergunta();
        limite.registrarPergunta();
        limite.registrarPergunta();

        assertThatThrownBy(limite::registrarPergunta).isInstanceOf(LimiteExcedidoException.class);

        relogio.avancar(Duration.ofSeconds(61));
        assertThatCode(limite::registrarPergunta).doesNotThrowAnyException();
    }

    @Test
    void enviosTemContagemPropriaQueSoLiberaDepoisDeUmaHora() {
        limite.registrarEnvio();
        assertThatThrownBy(limite::registrarEnvio).isInstanceOf(LimiteExcedidoException.class);
        // O limite de envios não atrapalha quem só quer perguntar.
        assertThatCode(limite::registrarPergunta).doesNotThrowAnyException();

        relogio.avancar(Duration.ofMinutes(61));
        assertThatCode(limite::registrarEnvio).doesNotThrowAnyException();
    }

    /** Relógio que só anda quando o teste manda: deixa o teste rápido e previsível. */
    private static final class RelogioDeTeste extends Clock {
        private Instant agora = Instant.parse("2026-01-01T10:00:00Z");

        void avancar(Duration tempo) {
            agora = agora.plus(tempo);
        }

        @Override
        public Instant instant() {
            return agora;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zona) {
            return this;
        }
    }
}

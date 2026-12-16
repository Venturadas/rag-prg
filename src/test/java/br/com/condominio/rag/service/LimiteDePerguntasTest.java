package br.com.condominio.rag.service;

import br.com.condominio.rag.exception.LimiteExcedidoException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LimiteDePerguntasTest {

    private final RelogioDeTeste relogio = new RelogioDeTeste();
    private final LimiteDePerguntas limite = new LimiteDePerguntas(3, relogio);

    @Test
    void bloqueiaDepoisDoLimiteELiberaQuandoOMinutoPassa() {
        limite.registrarPergunta();
        limite.registrarPergunta();
        limite.registrarPergunta();

        assertThatThrownBy(limite::registrarPergunta).isInstanceOf(LimiteExcedidoException.class);

        relogio.avancar(Duration.ofSeconds(61));
        assertThatCode(limite::registrarPergunta).doesNotThrowAnyException();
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

package br.com.condominio.rag.suporte;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Modelo de chat falso: devolve uma resposta pronta e guarda o último prompt recebido,
 * para o teste conferir o que seria enviado à IA de verdade.
 */
public class ChatFalso implements ChatModel {

    private final AtomicInteger chamadas = new AtomicInteger();
    private volatile String respostaPronta = "Sim [1].";
    private volatile RuntimeException erroASimular;
    private volatile Prompt ultimoPrompt;

    @Override
    public ChatResponse call(Prompt prompt) {
        chamadas.incrementAndGet();
        ultimoPrompt = prompt;
        if (erroASimular != null) {
            throw erroASimular;
        }
        return new ChatResponse(List.of(new Generation(new AssistantMessage(respostaPronta))));
    }

    public void responderCom(String resposta) {
        this.respostaPronta = resposta;
    }

    public void falharCom(RuntimeException erro) {
        this.erroASimular = erro;
    }

    public void reiniciar() {
        chamadas.set(0);
        ultimoPrompt = null;
        erroASimular = null;
        respostaPronta = "Sim [1].";
    }

    public int quantidadeDeChamadas() {
        return chamadas.get();
    }

    /** Todo o texto do último prompt (sistema + usuário), para buscas simples nos testes. */
    public String textoDoUltimoPrompt() {
        return ultimoPrompt == null ? "" : ultimoPrompt.getContents();
    }
}

package br.com.condominio.rag.suporte;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * IA "de mentira" do modo demonstração: não entende a pergunta, só devolve a primeira frase do
 * trecho mais parecido, citando a fonte. Serve para ver as telas funcionando sem chave de API.
 */
public class ChatDeDemonstracao implements ChatModel {

    private static final Pattern PRIMEIRO_TRECHO =
            Pattern.compile("<trecho numero=\"1\"[^>]*>\\s*(.+?)\\s*</trecho>", Pattern.DOTALL);

    /** Ponto final seguido de espaço, ignorando o de "Art." e o de "Art. 10." (depois de número). */
    private static final Pattern FIM_DE_FRASE = Pattern.compile("(?<!\\bArt)(?<!\\d)\\.\\s");

    @Override
    public ChatResponse call(Prompt prompt) {
        Matcher trecho = PRIMEIRO_TRECHO.matcher(prompt.getUserMessage().getText());
        String resposta = trecho.find()
                ? "Modo demonstração (sem IA de verdade). O trecho mais parecido com a sua pergunta diz: \""
                        + primeiraFrase(trecho.group(1)) + "\" [1]"
                : "Não encontrei essa informação nos documentos do condomínio.";
        return new ChatResponse(List.of(new Generation(new AssistantMessage(resposta))));
    }

    private static String primeiraFrase(String texto) {
        String umaLinha = texto.replaceAll("\\s+", " ").strip();
        Matcher fimDaFrase = FIM_DE_FRASE.matcher(umaLinha);
        return fimDaFrase.find() ? umaLinha.substring(0, fimDaFrase.start() + 1) : umaLinha;
    }
}

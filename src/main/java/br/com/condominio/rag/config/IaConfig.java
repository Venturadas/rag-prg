package br.com.condominio.rag.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

/**
 * Configuração do cliente de chat do Spring AI.
 *
 * <p>O {@code ChatClient.Builder} vem pronto do Spring AI, já ligado ao modelo escolhido em
 * {@code spring.ai.model.chat} (Claude, por padrão). Aqui só deixamos fixo o prompt do sistema:
 * as regras que a IA segue em toda pergunta. Ele mora num arquivo .txt para ser lido e ajustado
 * sem mexer em código Java.
 */
@Configuration
public class IaConfig {

    @Bean
    ChatClient chatClient(ChatClient.Builder construtor,
                          @Value("classpath:prompts/sistema.txt") Resource promptDoSistema) {
        return construtor.defaultSystem(promptDoSistema).build();
    }
}

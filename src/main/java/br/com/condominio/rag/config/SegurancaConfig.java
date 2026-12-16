package br.com.condominio.rag.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * Quem pode fazer o quê.
 *
 * <ul>
 *   <li>Perguntar e listar documentos: qualquer pessoa (é a parte que os moradores usam).</li>
 *   <li>Enviar e apagar documentos: só o síndico, com usuário e senha (autenticação HTTP Basic).</li>
 * </ul>
 *
 * <p>Por que não JWT, login com sessão etc.? Existe um único administrador e a API não guarda
 * estado. HTTP Basic sobre HTTPS resolve o problema real com o mínimo de código (KISS). Se um dia
 * existirem vários condomínios e usuários, aí sim vale trocar por um provedor de identidade.
 */
@Configuration
public class SegurancaConfig {

    @Bean
    SecurityFilterChain filtroDeSeguranca(HttpSecurity http) throws Exception {
        http
                // CSRF é um ataque que usa a sessão/cookie que o navegador envia sozinho. Aqui não há
                // sessão nem cookie: a tela manda a senha no cabeçalho Authorization a cada requisição.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sessao -> sessao.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(regras -> regras
                        .requestMatchers(HttpMethod.POST, "/api/documentos").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/documentos/**").hasRole("ADMIN")
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().permitAll())
                // Responde 401 sem o cabeçalho "WWW-Authenticate". Assim o navegador não abre aquela
                // janela nativa de login; quem pede a senha é a nossa tela.
                .httpBasic(basic -> basic.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                // Content-Security-Policy: o navegador só executa scripts e estilos servidos por este
                // próprio site. Se algum dia um texto malicioso escapar para a página (XSS), ele não roda.
                .headers(cabecalhos -> cabecalhos.contentSecurityPolicy(csp -> csp.policyDirectives(
                        "default-src 'self'; img-src 'self' data:; object-src 'none'; frame-ancestors 'none'; base-uri 'self'")));
        return http.build();
    }

    /** Guarda o síndico em memória, com a senha já criptografada (BCrypt). */
    @Bean
    UserDetailsService usuarios(RagProperties propriedades, PasswordEncoder codificador) {
        var sindico = User.withUsername(propriedades.admin().usuario())
                .password(codificador.encode(propriedades.admin().senha()))
                .roles("ADMIN")
                .build();
        return new InMemoryUserDetailsManager(sindico);
    }

    /** Codificador padrão do Spring Security: BCrypt, com prefixo {bcrypt} para permitir trocar no futuro. */
    @Bean
    PasswordEncoder codificadorDeSenha() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}

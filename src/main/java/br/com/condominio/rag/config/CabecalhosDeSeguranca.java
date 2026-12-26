package br.com.condominio.rag.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Filtro que coloca cabeçalhos de proteção em todas as respostas.
 *
 * <p>O site não tem login, então não precisa do Spring Security. Mas o navegador ainda deve receber
 * estas instruções, que protegem quem está usando a tela.
 */
@Component
public class CabecalhosDeSeguranca extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest requisicao, HttpServletResponse resposta,
                                    FilterChain proximo) throws ServletException, IOException {
        // Só roda script e estilo servidos por este site. Se um texto malicioso escapar para a
        // página (XSS), ele não executa.
        resposta.setHeader("Content-Security-Policy",
                "default-src 'self'; img-src 'self' data:; object-src 'none'; frame-ancestors 'none'; base-uri 'self'");
        // O navegador não tenta "adivinhar" o tipo de um arquivo.
        resposta.setHeader("X-Content-Type-Options", "nosniff");
        // Depois da primeira visita, o navegador só usa HTTPS neste site.
        resposta.setHeader("Strict-Transport-Security", "max-age=31536000");
        // Confere com o servidor antes de reaproveitar um arquivo: depois de um deploy, a tela nova aparece.
        resposta.setHeader("Cache-Control", "no-cache");

        proximo.doFilter(requisicao, resposta);
    }
}

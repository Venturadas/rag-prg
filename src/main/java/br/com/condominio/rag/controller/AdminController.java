package br.com.condominio.rag.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/admin/acesso: a tela de documentos usa para conferir usuário e senha do síndico
 * antes de liberar o envio. Quem barra o acesso é o Spring Security (veja SegurancaConfig):
 * se a requisição chegou até aqui, a senha está certa, então basta responder 204.
 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    @GetMapping("/acesso")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verificarAcesso() {
        // Intencionalmente vazio: a verificação acontece no filtro de segurança.
    }
}

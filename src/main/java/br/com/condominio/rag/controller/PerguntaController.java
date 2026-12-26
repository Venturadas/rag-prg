package br.com.condominio.rag.controller;

import br.com.condominio.rag.dto.PerguntaRequest;
import br.com.condominio.rag.dto.RespostaResponse;
import br.com.condominio.rag.service.PerguntaService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * POST /api/perguntas: recebe a pergunta e responde com base nos documentos do próprio visitante.
 * O {@code @Valid} aplica as regras do {@link PerguntaRequest} (não vazia, até 500 caracteres).
 */
@RestController
@RequestMapping("/api/perguntas")
public class PerguntaController {

    private final PerguntaService perguntaService;

    public PerguntaController(PerguntaService perguntaService) {
        this.perguntaService = perguntaService;
    }

    @PostMapping
    public RespostaResponse perguntar(@RequestHeader("X-Visitante") UUID visitante,
                                      @Valid @RequestBody PerguntaRequest requisicao) {
        return perguntaService.responder(visitante, requisicao.pergunta());
    }
}

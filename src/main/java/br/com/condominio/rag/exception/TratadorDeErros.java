package br.com.condominio.rag.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Transforma qualquer erro numa resposta JSON padronizada (formato "Problem Details", RFC 9457):
 * <pre>{ "status": 404, "title": "Não encontrado", "detail": "Documento 7 não encontrado." }</pre>
 *
 * <p>Por que centralizar aqui? Os controllers e services só lançam exceções com uma mensagem clara;
 * a tradução para status HTTP fica num lugar só. E nenhum stack trace vaza para quem chamou a API.
 *
 * <p>Herdar de {@link ResponseEntityExceptionHandler} já resolve os erros padrão do Spring MVC
 * (JSON malformado, parâmetro faltando, rota inexistente...). Sobrescrevemos só os que o usuário da
 * tela pode provocar, para a mensagem sair em português.
 */
@RestControllerAdvice
public class TratadorDeErros extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(TratadorDeErros.class);

    @ExceptionHandler(RecursoNaoEncontradoException.class)
    ProblemDetail tratarNaoEncontrado(RecursoNaoEncontradoException erro) {
        return problema(HttpStatus.NOT_FOUND, "Não encontrado", erro.getMessage());
    }

    @ExceptionHandler(DadosInvalidosException.class)
    ProblemDetail tratarDadosInvalidos(DadosInvalidosException erro) {
        return problema(HttpStatus.BAD_REQUEST, "Dados inválidos", erro.getMessage());
    }

    @ExceptionHandler(ArquivoInvalidoException.class)
    ProblemDetail tratarArquivoInvalido(ArquivoInvalidoException erro) {
        return problema(HttpStatus.UNPROCESSABLE_CONTENT, "Arquivo inválido", erro.getMessage());
    }

    /** 429 com o cabeçalho Retry-After, que diz ao cliente quantos segundos esperar. */
    @ExceptionHandler(LimiteExcedidoException.class)
    ResponseEntity<ProblemDetail> tratarLimiteExcedido(LimiteExcedidoException erro) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(erro.getEspera().toSeconds() + 1))
                .body(problema(HttpStatus.TOO_MANY_REQUESTS, "Limite atingido", erro.getMessage()));
    }

    @ExceptionHandler(ServicoDeIaIndisponivelException.class)
    ProblemDetail tratarIaIndisponivel(ServicoDeIaIndisponivelException erro) {
        // O detalhe técnico (chave inválida, timeout...) vai só para o log.
        log.error("Falha ao chamar o serviço de IA", erro);
        return problema(HttpStatus.SERVICE_UNAVAILABLE, "Serviço de IA indisponível", erro.getMessage());
    }

    /** Rede de segurança: qualquer erro não previsto vira 500 sem expor detalhes internos. */
    @ExceptionHandler(Exception.class)
    ProblemDetail tratarErroInesperado(Exception erro) {
        log.error("Erro inesperado", erro);
        return problema(HttpStatus.INTERNAL_SERVER_ERROR, "Erro inesperado",
                "Algo deu errado do nosso lado. Tente novamente em instantes.");
    }

    // ===== Erros padrão do Spring com mensagem em português =====

    /** Corpo JSON que não passou no @Valid (ex.: pergunta vazia). */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException erro,
            HttpHeaders headers, HttpStatusCode status, WebRequest requisicao) {
        String mensagem = erro.getBindingResult().getAllErrors().stream()
                .map(e -> e.getDefaultMessage())
                .findFirst()
                .orElse("Dados inválidos.");
        return ResponseEntity.badRequest().body(problema(HttpStatus.BAD_REQUEST, "Dados inválidos", mensagem));
    }

    /** Parâmetro de formulário que não passou na validação (ex.: título longo demais). */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException erro,
            HttpHeaders headers, HttpStatusCode status, WebRequest requisicao) {
        String mensagem = erro.getAllErrors().stream()
                .map(e -> e.getDefaultMessage())
                .findFirst()
                .orElse("Dados inválidos.");
        return ResponseEntity.badRequest().body(problema(HttpStatus.BAD_REQUEST, "Dados inválidos", mensagem));
    }

    /** Arquivo maior que o limite configurado em spring.servlet.multipart.max-file-size. */
    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException erro,
            HttpHeaders headers, HttpStatusCode status, WebRequest requisicao) {
        return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE)
                .body(problema(HttpStatus.CONTENT_TOO_LARGE, "Arquivo grande demais",
                        "O arquivo passa do limite de 20 MB."));
    }

    private static ProblemDetail problema(HttpStatus status, String titulo, String detalhe) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(status, detalhe);
        problema.setTitle(titulo);
        return problema;
    }
}

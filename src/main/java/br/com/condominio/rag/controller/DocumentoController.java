package br.com.condominio.rag.controller;

import br.com.condominio.rag.dto.DocumentoResponse;
import br.com.condominio.rag.dto.NovoDocumento;
import br.com.condominio.rag.model.TipoDocumento;
import br.com.condominio.rag.service.DocumentoService;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Camada web dos documentos. Só traduz HTTP ↔ Java; as regras ficam no {@link DocumentoService}.
 *
 * <ul>
 *   <li>GET    /api/documentos       lista os documentos do visitante</li>
 *   <li>POST   /api/documentos       envia um PDF → 201 Created</li>
 *   <li>DELETE /api/documentos/{id}  apaga o documento e os trechos → 204 No Content</li>
 * </ul>
 *
 * <p>Não há login. O navegador cria um código aleatório e o manda no cabeçalho X-Visitante; é ele que
 * diz de quem é cada documento.
 */
@RestController
@RequestMapping("/api/documentos")
public class DocumentoController {

    private final DocumentoService documentoService;

    public DocumentoController(DocumentoService documentoService) {
        this.documentoService = documentoService;
    }

    @GetMapping
    public List<DocumentoResponse> listar(@RequestHeader("X-Visitante") UUID visitante) {
        return documentoService.listar(visitante);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentoResponse> enviar(
            @RequestHeader("X-Visitante") UUID visitante,
            @RequestParam("arquivo") MultipartFile arquivo,
            @RequestParam("tipo") TipoDocumento tipo,
            @RequestParam(value = "titulo", required = false)
            @Size(max = 200, message = "O título pode ter no máximo 200 caracteres.") String titulo,
            @RequestParam(value = "dataDocumento", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataDocumento) throws IOException {

        NovoDocumento novo = new NovoDocumento(visitante, titulo, tipo, dataDocumento,
                arquivo.getOriginalFilename(), arquivo.getBytes());
        DocumentoResponse criado = documentoService.cadastrar(novo);

        // 201 + cabeçalho Location apontando para o recurso criado: o padrão REST para "criei algo".
        URI endereco = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(criado.id())
                .toUri();
        return ResponseEntity.created(endereco).body(criado);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@RequestHeader("X-Visitante") UUID visitante, @PathVariable Long id) {
        documentoService.excluir(visitante, id);
    }
}

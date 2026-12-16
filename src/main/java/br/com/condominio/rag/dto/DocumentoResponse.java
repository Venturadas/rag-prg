package br.com.condominio.rag.dto;

import br.com.condominio.rag.model.Documento;
import br.com.condominio.rag.model.TipoDocumento;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Como um documento aparece na API (lista e resposta do envio).
 */
public record DocumentoResponse(
        Long id,
        String titulo,
        TipoDocumento tipo,
        LocalDate dataDocumento,
        String nomeArquivo,
        int paginas,
        int quantidadeTrechos,
        Instant enviadoEm) {

    /** Converte a entidade em DTO. Fica aqui para a conversão existir num lugar só. */
    public static DocumentoResponse de(Documento documento) {
        return new DocumentoResponse(
                documento.getId(),
                documento.getTitulo(),
                documento.getTipo(),
                documento.getDataDocumento(),
                documento.getNomeArquivo(),
                documento.getPaginas(),
                documento.getQuantidadeTrechos(),
                documento.getEnviadoEm());
    }
}

package br.com.condominio.rag.dto;

import br.com.condominio.rag.model.TipoDocumento;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Dados de um documento enviado, já tirados da requisição HTTP pelo controller.
 *
 * <p>Por que não passar o {@code MultipartFile} direto para o service? Porque assim o service não
 * depende de nada da web e pode ser testado só com bytes.
 *
 * @param visitante     código do navegador que enviou: é o dono do documento
 * @param titulo        título informado (opcional; sem ele usamos o nome do arquivo)
 * @param tipo          convenção, regimento ou ata
 * @param dataDocumento data da assembleia ou da aprovação (obrigatória para atas)
 * @param nomeArquivo   nome original do arquivo enviado
 * @param conteudo      bytes do PDF
 */
public record NovoDocumento(UUID visitante, String titulo, TipoDocumento tipo, LocalDate dataDocumento,
                            String nomeArquivo, byte[] conteudo) {
}

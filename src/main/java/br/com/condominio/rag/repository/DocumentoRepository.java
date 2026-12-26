package br.com.condominio.rag.repository;

import br.com.condominio.rag.model.Documento;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Camada de acesso ao banco da tabela "documento".
 *
 * <p>O Spring Data cria a implementação sozinho: o SQL é gerado a partir do nome do método.
 */
public interface DocumentoRepository extends JpaRepository<Documento, Long> {

    /** Lista os documentos do visitante, do mais recente para o mais antigo (ordem usada na tela). */
    List<Documento> findByVisitanteOrderByEnviadoEmDesc(UUID visitante);

    /** Só encontra o documento se ele for do visitante. */
    Optional<Documento> findByIdAndVisitante(Long id, UUID visitante);
}

package br.com.condominio.rag.repository;

import br.com.condominio.rag.model.Documento;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Camada de acesso ao banco da tabela "documento".
 *
 * <p>O Spring Data cria a implementação sozinho: o SQL é gerado a partir do nome do método.
 */
public interface DocumentoRepository extends JpaRepository<Documento, Long> {

    /** Lista os documentos do mais recente para o mais antigo (ordem usada na tela). */
    List<Documento> findAllByOrderByEnviadoEmDesc();
}

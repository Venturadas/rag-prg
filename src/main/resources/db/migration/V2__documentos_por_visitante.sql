-- V2: o site deixou de ter login. Cada documento passa a pertencer ao navegador que o enviou.

-- Código aleatório (UUID) que o navegador cria e manda no cabeçalho X-Visitante.
-- NOT NULL sem valor padrão só funciona com a tabela vazia, como ela estava quando o login saiu.
ALTER TABLE documento ADD COLUMN visitante UUID NOT NULL;
CREATE INDEX documento_visitante_idx ON documento (visitante);

-- O índice HNSW procura os vizinhos mais próximos entre os trechos de TODOS os visitantes e só depois
-- aplica o filtro. Com muitos visitantes, poderia não sobrar nenhum trecho de quem perguntou.
-- Sem ele a busca compara todos os trechos: é exata, e rápida para o volume deste projeto.
DROP INDEX trecho_embedding_idx;

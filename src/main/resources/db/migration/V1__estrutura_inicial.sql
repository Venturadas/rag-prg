-- V1: estrutura inicial do assistente de documentos.
-- O Flyway roda este arquivo uma única vez, no schema "condominio" (veja application.yml),
-- e anota isso na tabela flyway_schema_history. Mudanças futuras viram V2__..., V3__...

-- pgvector: traz o tipo "vector" e os operadores de distância usados na busca por similaridade.
-- No Supabase a extensão já está ativa (schema "extensions") e este comando não faz nada.
-- Num PostgreSQL local ela é criada no schema public, que está no caminho de busca padrão.
CREATE EXTENSION IF NOT EXISTS vector SCHEMA public;

-- Cada PDF enviado vira uma linha aqui.
CREATE TABLE documento (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    titulo             VARCHAR(200) NOT NULL,
    tipo               VARCHAR(20)  NOT NULL CHECK (tipo IN ('CONVENCAO', 'REGIMENTO', 'ATA')),
    data_documento     DATE,
    nome_arquivo       VARCHAR(255) NOT NULL,
    paginas            INTEGER      NOT NULL,
    quantidade_trechos INTEGER      NOT NULL,
    enviado_em         TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Cada trecho (artigo, parágrafo ou bloco de ata) com o seu embedding.
-- As colunas seguem o formato que o PgVectorStore do Spring AI lê e grava.
-- O id do documento de origem fica dentro de "metadata" (JSON), junto com página, artigo etc.
CREATE TABLE trecho (
    id        UUID PRIMARY KEY,
    content   TEXT         NOT NULL,
    metadata  JSONB        NOT NULL,
    embedding VECTOR(1536) NOT NULL -- 1536 = tamanho dos vetores do modelo text-embedding-3-small
);

-- Índice HNSW: busca aproximada e rápida pelos vizinhos mais próximos usando distância de cosseno
-- (o operador <=> que o Spring AI usa). Sem ele, cada pergunta compararia com todos os trechos.
CREATE INDEX trecho_embedding_idx ON trecho USING hnsw (embedding vector_cosine_ops);
